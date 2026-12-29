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
import com.unity3d.mediation.LevelPlay
import com.unity3d.mediation.LevelPlayAdError
import com.unity3d.mediation.LevelPlayAdInfo
import com.unity3d.mediation.LevelPlayConfiguration
import com.unity3d.mediation.LevelPlayInitError
import com.unity3d.mediation.LevelPlayInitListener
import com.unity3d.mediation.LevelPlayInitRequest
import com.unity3d.mediation.interstitial.LevelPlayInterstitialAd
import com.unity3d.mediation.interstitial.LevelPlayInterstitialAdListener
import java.lang.ref.WeakReference

/**
 * Gestor centralizado para anuncios Interstitial de Unity LevelPlay SDK 9.8.0.
 *
 * - Inicializa LevelPlay una sola vez usando applicationContext.
 * - Crea el objeto LevelPlayInterstitialAd únicamente tras onInitSuccess.
 * - Aplica un intervalo mínimo persistente de 5 minutos compartido con el respaldo de Adsterra.
 * - Evita solicitudes duplicadas y gestiona reintentos con backoff ante errores o falta de red.
 * - No incluye Rewarded, S2S ni dependencias con Firebase o monedas.
 */
object NebulaAdsManager {

    private const val TAG = "NebulaAds"
    private const val MAX_RETRY_ATTEMPTS = 5
    private const val BASE_RETRY_DELAY_MS = 15_000L
    private const val MAX_RETRY_DELAY_MS = 180_000L

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var appContext: Context? = null
    private var prefs: NebulaPrefs? = null
    private var currentActivityRef: WeakReference<Activity>? = null

    private var isInitializing = false
    private var isInitialized = false
    private var isLoading = false
    private var isShowing = false
    private var initRetryAttempts = 0
    private var loadRetryAttempts = 0

    private var pendingInitRetry: Runnable? = null
    private var pendingLoadRetry: Runnable? = null

    private var interstitialAd: LevelPlayInterstitialAd? = null

    private val interstitialListener = object : LevelPlayInterstitialAdListener {
        override fun onAdLoaded(adInfo: LevelPlayAdInfo) {
            isLoading = false
            loadRetryAttempts = 0
            logDebug("Interstitial cargado (${adInfo.adUnitId} · red=${adInfo.adNetwork})")
        }

        override fun onAdLoadFailed(error: LevelPlayAdError) {
            isLoading = false
            logWarn("Error cargando interstitial [${error.errorCode}]: ${error.errorMessage}")
            scheduleLoadRetry()
        }

        override fun onAdDisplayed(adInfo: LevelPlayAdInfo) {
            isShowing = true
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
     * Vincula la Activity activa e inicia LevelPlay una sola vez si está habilitado.
     */
    fun initialize(activity: Activity) {
        val context = activity.applicationContext
        appContext = context
        if (prefs == null) {
            prefs = NebulaPrefs(context)
        }
        currentActivityRef = WeakReference(activity)

        if (!NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL) {
            logDebug("LevelPlay Interstitial desactivado por feature flag")
            return
        }

        if (isInitialized) {
            if (!isLoading && !isShowing && interstitialAd?.isAdReady == false) {
                loadInterstitial()
            }
            return
        }

        if (isInitializing) return
        startInit(context)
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
        logDebug("Inicializando Unity LevelPlay SDK 9.8.0 (appKey=${NebulaConfig.LEVELPLAY_APP_KEY})...")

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
                        logDebug("LevelPlay inicializado correctamente")
                        createAndLoadInterstitial()
                    }
                }

                override fun onInitFailed(error: LevelPlayInitError) {
                    mainHandler.post {
                        isInitializing = false
                        logWarn("Fallo al inicializar LevelPlay [${error.errorCode}]: ${error.errorMessage}")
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

    /**
     * Solicita la precarga del interstitial si LevelPlay está listo y no hay una carga en curso.
     */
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
        // Si el reloj del dispositivo retrocedió, permitimos mostrar tras reiniciar la marca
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

    /**
     * Marca que se mostró un anuncio intersticial (LevelPlay o respaldo Adsterra)
     * para respetar siempre el intervalo mínimo de 5 minutos y evitar anuncios duplicados.
     */
    fun markInterstitialShown() {
        prefs?.lastInterstitialShownAtMillis = System.currentTimeMillis()
    }

    fun setExternalAdShowing(showing: Boolean) {
        isShowing = showing
    }

    /**
     * Intenta mostrar un intersticial en una transición natural fuera del lector.
     *
     * Regla estricta: nunca se muestran dos anuncios en la misma oportunidad.
     * 1. Si no se cumplió el cooldown de 5 minutos, no muestra nada.
     * 2. Si Unity LevelPlay tiene anuncio listo, lo muestra y retorna true.
     * 3. Si Unity no está disponible y ENABLE_ADSTERRA_FALLBACK está activo, ejecuta onAdsterraFallback.
     */
    fun tryShowInterstitial(
        activity: Activity,
        onAdsterraFallback: (() -> Unit)? = null
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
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

        // Mantener precarga activa para próximas transiciones
        loadInterstitial()

        if (NebulaConfig.ENABLE_ADSTERRA_FALLBACK && onAdsterraFallback != null) {
            logDebug("LevelPlay no disponible; usando respaldo temporal de Adsterra")
            markInterstitialShown()
            onAdsterraFallback()
            return true
        }

        logDebug("Sin interstitial disponible para esta transición")
        return false
    }

    /**
     * Libera referencias a la Activity y cancela reintentos pendientes al destruir la pantalla.
     * Conserva el estado de inicialización del SDK porque LevelPlay vive a nivel de proceso.
     */
    fun detachActivity(activity: Activity) {
        val current = currentActivityRef?.get()
        if (current === activity) {
            currentActivityRef = null
            cancelPendingInitRetry()
            cancelPendingLoadRetry()
        }
        if (isShowing) {
            isShowing = false
        }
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
        logDebug("Reintento de inicialización LevelPlay en ${delayMs / 1000L}s (intento $initRetryAttempts/$MAX_RETRY_ATTEMPTS)")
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
        logDebug("Reintento de carga interstitial en ${delayMs / 1000L}s (intento $loadRetryAttempts/$MAX_RETRY_ATTEMPTS)")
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
        } else {
            // Logs mínimos de verificación también visibles en pruebas Release vía Logcat -s NebulaAds
            Log.i(TAG, message)
        }
    }

    private fun logWarn(message: String) {
        Log.w(TAG, message)
    }
}
