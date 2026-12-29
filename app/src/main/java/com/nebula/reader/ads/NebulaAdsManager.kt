package com.nebula.reader.ads

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nebula.reader.BuildConfig
import com.nebula.reader.NebulaConfig
import com.nebula.reader.data.NebulaPrefs
import com.nebula.reader.security.AdBlockDetector
import com.unity3d.mediation.LevelPlay
import com.unity3d.mediation.LevelPlayAdError
import com.unity3d.mediation.LevelPlayAdInfo
import com.unity3d.mediation.LevelPlayConfiguration
import com.unity3d.mediation.LevelPlayInitError
import com.unity3d.mediation.LevelPlayInitListener
import com.unity3d.mediation.LevelPlayInitRequest
import com.unity3d.mediation.interstitial.LevelPlayInterstitialAd
import com.unity3d.mediation.interstitial.LevelPlayInterstitialAdListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Gestor de producción para anuncios Interstitial de Unity LevelPlay SDK 9.8.0.
 *
 * Reglas de visualización:
 * - Al iniciar la app cada 2 aperturas (con ventana de espera de 15s mientras carga el anuncio).
 * - Cuando el usuario interactúa con las secciones más de 10 veces (desde la interacción 11).
 * - Intervalo mínimo persistente de 5 minutos entre anuncios.
 * - Nunca interrumpe la lectura de capítulos ni se superpone con búsqueda/modales.
 */
object NebulaAdsManager {

    private const val TAG = "NebulaAds"
    private const val MAX_RETRY_ATTEMPTS = 5
    private const val BASE_RETRY_DELAY_MS = 15_000L
    private const val MAX_RETRY_DELAY_MS = 180_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val detectorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var passiveCheckDoneThisProcess = false

    @Volatile
    private var appContext: Context? = null
    private var prefs: NebulaPrefs? = null
    private var currentActivityRef: WeakReference<Activity>? = null
    private var canShowAdNowProvider: (() -> Boolean)? = null

    private var isInitializing = false
    private var isInitialized = false
    private var isLoading = false
    private var isShowing = false
    private var pendingStartupShow = false
    private var pendingStartupExpiresAtMillis = 0L

    private var initRetryAttempts = 0
    private var loadRetryAttempts = 0

    private var pendingInitRetry: Runnable? = null
    private var pendingLoadRetry: Runnable? = null
    private var pendingStartupTimeout: Runnable? = null

    private var interstitialAd: LevelPlayInterstitialAd? = null

    private val interstitialListener = object : LevelPlayInterstitialAdListener {
        override fun onAdLoaded(adInfo: LevelPlayAdInfo) {
            isLoading = false
            loadRetryAttempts = 0
            AdBlockDetector.recordAdSuccess()
            logDebug("Interstitial cargado (${adInfo.adUnitId} · red=${adInfo.adNetwork})")
            tryShowPendingStartupAd()
        }

        override fun onAdLoadFailed(error: LevelPlayAdError) {
            isLoading = false
            logWarn("Error cargando interstitial [${error.errorCode}]: ${error.errorMessage}")
            val ctx = appContext
            if (ctx != null) {
                val code = error.errorCode
                val msg = error.errorMessage
                detectorScope.launch {
                    AdBlockDetector.recordAdFailure(ctx, code, msg)
                }
            }
            scheduleLoadRetry()
        }

        override fun onAdDisplayed(adInfo: LevelPlayAdInfo) {
            isShowing = true
            clearPendingStartupAd()
            resetSectionInteractions()
            markInterstitialShown()
            logDebug("Interstitial mostrado (${adInfo.adUnitId} · red=${adInfo.adNetwork})")
        }

        override fun onAdDisplayFailed(error: LevelPlayAdError, adInfo: LevelPlayAdInfo) {
            isShowing = false
            logWarn("Error mostrando interstitial [${error.errorCode}]: ${error.errorMessage}")
            scheduleLoadRetry()
        }

        override fun onAdClicked(adInfo: LevelPlayAdInfo) {
            logDebug("Click en interstitial (${adInfo.adUnitId})")
        }

        override fun onAdInfoChanged(adInfo: LevelPlayAdInfo) {
            logDebug("Info de interstitial actualizada (${adInfo.adUnitId})")
        }

        override fun onAdClosed(adInfo: LevelPlayAdInfo) {
            isShowing = false
            markInterstitialShown()
            logDebug("Interstitial cerrado (${adInfo.adUnitId}); precargando siguiente...")
            loadInterstitial()
        }
    }

    /**
     * Define la comprobación en tiempo real de si la pantalla actual permite mostrar un anuncio
     * (por ejemplo, nunca dentro del lector ni con búsqueda/modales abiertos).
     */
    fun setCanShowAdNowProvider(provider: (() -> Boolean)?) {
        canShowAdNowProvider = provider
    }

    /**
     * Vincula la Activity activa e inicia LevelPlay una sola vez si está habilitado.
     */
    fun initialize(activity: Activity) {
        val context = activity.applicationContext
        appContext = context
        if (prefs == null) {
            prefs = NebulaPrefs(context)
        }
        currentActivityRef = WeakReference(activity)

        if (!NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL) return

        if (isInitialized) {
            if (!isLoading && !isShowing && interstitialAd?.isAdReady == false) {
                loadInterstitial()
            }
            return
        }

        if (isInitializing) return
        startInit(context)
    }

    /**
     * Registra una nueva apertura de la app. Cada 2 aperturas solicita mostrar un interstitial
     * cuando el anuncio termine de cargar dentro de la ventana de inicio.
     */
    fun onAppOpened(activity: Activity) {
        initialize(activity)
        if (!passiveCheckDoneThisProcess) {
            passiveCheckDoneThisProcess = true
            val ctx = activity.applicationContext
            detectorScope.launch {
                AdBlockDetector.checkPassiveStartup(ctx)
            }
        }
        val p = prefs ?: return
        val nextCount = p.appOpenCount + 1
        p.appOpenCount = nextCount
        logDebug("Apertura de app #$nextCount")

        if (!NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL) return
        if (nextCount % NebulaConfig.INTERSTITIAL_APP_OPEN_EVERY != 0) return
        if (!canShowInterstitialNow()) {
            logDebug("Anuncio de inicio omitido por cooldown (${remainingCooldownMs() / 1000L}s restantes)")
            return
        }

        if (isInterstitialReady()) {
            tryShowInterstitial(activity)
            return
        }

        pendingStartupShow = true
        pendingStartupExpiresAtMillis =
            System.currentTimeMillis() + NebulaConfig.STARTUP_INTERSTITIAL_WINDOW_MS
        scheduleStartupTimeout()
        logDebug("Anuncio de inicio en espera de carga (ventana ${NebulaConfig.STARTUP_INTERSTITIAL_WINDOW_MS / 1000L}s)")
    }

    /**
     * Cancela cualquier anuncio pendiente de inicio (por ejemplo, si el usuario entra al lector).
     */
    fun cancelPendingStartupAd() {
        clearPendingStartupAd()
    }

    /**
     * Registra una interacción/transición real entre secciones fuera del lector.
     * Solo muestra el anuncio si se superan las 10 interacciones y se cumplió el cooldown de 5 min.
     */
    fun registerSectionInteraction(activity: Activity): Boolean {
        initialize(activity)
        val p = prefs ?: return false
        val nextCount = p.sectionInteractionCount + 1
        p.sectionInteractionCount = nextCount
        logDebug("Interacción de sección #$nextCount")

        if (!NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL) return false
        if (nextCount <= NebulaConfig.INTERSTITIAL_MIN_SECTION_INTERACTIONS) return false
        return tryShowInterstitial(activity)
    }

    private fun tryShowPendingStartupAd() {
        if (!pendingStartupShow) return
        if (System.currentTimeMillis() > pendingStartupExpiresAtMillis) {
            clearPendingStartupAd()
            return
        }
        val activity = currentActivityRef?.get() ?: return
        if (activity.isFinishing || activity.isDestroyed) {
            clearPendingStartupAd()
            return
        }
        if (canShowAdNowProvider?.invoke() == false) {
            clearPendingStartupAd()
            return
        }
        if (!canShowInterstitialNow()) {
            clearPendingStartupAd()
            return
        }
        if (tryShowInterstitial(activity)) {
            clearPendingStartupAd()
        }
    }

    private fun startInit(context: Context) {
        if (isInitialized || isInitializing) return
        if (!hasNetworkConnection(context)) {
            logWarn("Sin conexión a Internet; se reintentará inicializar LevelPlay más tarde")
            scheduleInitRetry()
            return
        }

        cancelPendingInitRetry()
        isInitializing = true
        logDebug("Inicializando Unity LevelPlay SDK 9.8.0...")

        val initRequest = LevelPlayInitRequest.Builder(NebulaConfig.LEVELPLAY_APP_KEY).build()
        LevelPlay.init(
            context,
            initRequest,
            object : LevelPlayInitListener {
                override fun onInitSuccess(configuration: LevelPlayConfiguration) {
                    mainHandler.post {
                        isInitializing = false
                        isInitialized = true
                        initRetryAttempts = 0
                        cancelPendingInitRetry()
                        AdBlockDetector.recordAdSuccess()
                        logDebug("LevelPlay inicializado correctamente")
                        createAndLoadInterstitial()
                    }
                }

                override fun onInitFailed(error: LevelPlayInitError) {
                    mainHandler.post {
                        isInitializing = false
                        logWarn("Fallo al inicializar LevelPlay [${error.errorCode}]: ${error.errorMessage}")
                        val code = error.errorCode
                        val msg = error.errorMessage
                        detectorScope.launch {
                            AdBlockDetector.recordAdFailure(context, code, msg)
                        }
                        scheduleInitRetry()
                    }
                }
            }
        )
    }

    private fun createAndLoadInterstitial() {
        if (!isInitialized) return
        val existing = interstitialAd
        if (existing != null) {
            existing.setListener(interstitialListener)
            if (!existing.isAdReady && !isLoading && !isShowing) {
                loadInterstitial()
            }
            return
        }

        interstitialAd = LevelPlayInterstitialAd(NebulaConfig.LEVELPLAY_INTERSTITIAL_AD_UNIT_ID).apply {
            setListener(interstitialListener)
        }
        loadInterstitial()
    }

    fun loadInterstitial() {
        val context = appContext ?: return
        if (!NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL) return
        if (!isInitialized) {
            if (!isInitializing) startInit(context)
            return
        }
        val ad = interstitialAd ?: run {
            createAndLoadInterstitial()
            return
        }
        if (isLoading || isShowing || ad.isAdReady) return
        if (!hasNetworkConnection(context)) {
            logWarn("Sin conexión a Internet; carga de interstitial pospuesta")
            scheduleLoadRetry()
            return
        }

        cancelPendingLoadRetry()
        isLoading = true
        logDebug("Cargando interstitial (${NebulaConfig.LEVELPLAY_INTERSTITIAL_AD_UNIT_ID})...")
        ad.loadAd()
    }

    /**
     * Reinicia contadores de reintento e intenta inicializar o precargar publicidad tras una
     * comprobación manual del usuario («Volver a comprobar»), sin mostrar ningún anuncio de golpe.
     */
    fun retryAfterAdBlockCheck(activity: Activity) {
        val context = activity.applicationContext
        appContext = context
        if (prefs == null) {
            prefs = NebulaPrefs(context)
        }
        currentActivityRef = WeakReference(activity)
        if (!NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL) return
        initRetryAttempts = 0
        loadRetryAttempts = 0
        if (!isInitialized) {
            if (!isInitializing) startInit(context)
        } else if (!isLoading && !isShowing && interstitialAd?.isAdReady != true) {
            loadInterstitial()
        }
    }

    fun isInterstitialReady(): Boolean =
        NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL &&
            isInitialized &&
            !isShowing &&
            interstitialAd?.isAdReady == true

    fun canShowInterstitialNow(): Boolean {
        if (isShowing) return false
        val lastShown = prefs?.lastInterstitialShownAtMillis ?: 0L
        if (lastShown <= 0L) return true
        val elapsed = System.currentTimeMillis() - lastShown
        if (elapsed < 0L) return true
        return elapsed >= NebulaConfig.INTERSTITIAL_MIN_INTERVAL_MS
    }

    fun remainingCooldownMs(): Long {
        val lastShown = prefs?.lastInterstitialShownAtMillis ?: 0L
        if (lastShown <= 0L) return 0L
        val elapsed = System.currentTimeMillis() - lastShown
        if (elapsed < 0L) return 0L
        return (NebulaConfig.INTERSTITIAL_MIN_INTERVAL_MS - elapsed).coerceAtLeast(0L)
    }

    fun markInterstitialShown() {
        prefs?.lastInterstitialShownAtMillis = System.currentTimeMillis()
    }

    private fun resetSectionInteractions() {
        prefs?.sectionInteractionCount = 0
    }

    fun tryShowInterstitial(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        if (canShowAdNowProvider?.invoke() == false) return false
        if (!canShowInterstitialNow()) {
            val remainingSec = remainingCooldownMs() / 1000L
            logDebug("Interstitial omitido por cooldown (${remainingSec}s restantes)")
            return false
        }

        if (isInterstitialReady()) {
            val ad = interstitialAd ?: return false
            logDebug("Mostrando interstitial de Unity LevelPlay")
            isShowing = true
            runCatching {
                ad.showAd(activity)
            }.onFailure { err ->
                isShowing = false
                logWarn("Excepción al mostrar interstitial LevelPlay: ${err.message}")
                scheduleLoadRetry()
            }
            return true
        }

        loadInterstitial()
        logDebug("Sin interstitial disponible en este momento")
        return false
    }

    fun detachActivity(activity: Activity) {
        val current = currentActivityRef?.get()
        if (current === activity) {
            currentActivityRef = null
            canShowAdNowProvider = null
            cancelPendingInitRetry()
            cancelPendingLoadRetry()
            clearPendingStartupAd()
        }
        if (isShowing) {
            isShowing = false
        }
    }

    private fun scheduleStartupTimeout() {
        cancelStartupTimeout()
        val task = Runnable {
            pendingStartupTimeout = null
            if (pendingStartupShow) {
                logDebug("Ventana de anuncio de inicio expirada")
                pendingStartupShow = false
                pendingStartupExpiresAtMillis = 0L
            }
        }
        pendingStartupTimeout = task
        mainHandler.postDelayed(task, NebulaConfig.STARTUP_INTERSTITIAL_WINDOW_MS)
    }

    private fun clearPendingStartupAd() {
        pendingStartupShow = false
        pendingStartupExpiresAtMillis = 0L
        cancelStartupTimeout()
    }

    private fun cancelStartupTimeout() {
        pendingStartupTimeout?.let { mainHandler.removeCallbacks(it) }
        pendingStartupTimeout = null
    }

    private fun scheduleInitRetry() {
        if (isInitialized || initRetryAttempts >= MAX_RETRY_ATTEMPTS) return
        val context = appContext ?: return
        val delayMs = computeBackoffDelay(initRetryAttempts++)
        cancelPendingInitRetry()
        val task = Runnable {
            pendingInitRetry = null
            if (!isInitialized && !isInitializing && currentActivityRef?.get() != null) {
                startInit(context)
            }
        }
        pendingInitRetry = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun scheduleLoadRetry() {
        if (!isInitialized || loadRetryAttempts >= MAX_RETRY_ATTEMPTS) return
        val delayMs = computeBackoffDelay(loadRetryAttempts++)
        cancelPendingLoadRetry()
        val task = Runnable {
            pendingLoadRetry = null
            if (isInitialized && !isLoading && !isShowing && currentActivityRef?.get() != null) {
                loadInterstitial()
            }
        }
        pendingLoadRetry = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun computeBackoffDelay(attempt: Int): Long {
        val factor = 1L shl attempt.coerceIn(0, 4)
        return (BASE_RETRY_DELAY_MS * factor).coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    private fun cancelPendingInitRetry() {
        pendingInitRetry?.let { mainHandler.removeCallbacks(it) }
        pendingInitRetry = null
    }

    private fun cancelPendingLoadRetry() {
        pendingLoadRetry?.let { mainHandler.removeCallbacks(it) }
        pendingLoadRetry = null
    }

    private fun hasNetworkConnection(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }

    private fun logDebug(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }

    private fun logWarn(message: String) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, message)
        }
    }
}
