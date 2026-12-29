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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AdsDebugSnapshot(
    val status: String = "Sin iniciar",
    val isInitialized: Boolean = false,
    val isInitializing: Boolean = false,
    val isLoading: Boolean = false,
    val isAdReady: Boolean = false,
    val lastNetwork: String = "",
    val lastError: String = "",
    val recentEvents: List<String> = emptyList()
)

/**
 * Gestor centralizado para anuncios Interstitial de Unity LevelPlay SDK 9.8.0.
 *
 * - Inicializa LevelPlay una sola vez usando applicationContext.
 * - Crea el objeto LevelPlayInterstitialAd únicamente tras onInitSuccess.
 * - Aplica un intervalo mínimo persistente de 5 minutos en transiciones automáticas.
 * - Evita solicitudes duplicadas y gestiona reintentos con backoff ante errores o falta de red.
 * - Expone debugState para el botón temporal de pruebas en dispositivo sin PC.
 */
object NebulaAdsManager {

    private const val TAG = "NebulaAds"
    private const val MAX_RETRY_ATTEMPTS = 5
    private const val BASE_RETRY_DELAY_MS = 15_000L
    private const val MAX_RETRY_DELAY_MS = 180_000L
    private const val MAX_EVENT_LOG = 12

    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _debugState = MutableStateFlow(AdsDebugSnapshot())
    val debugState: StateFlow<AdsDebugSnapshot> = _debugState.asStateFlow()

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
            val network = adInfo.adNetwork.ifBlank { "desconocida" }
            pushEvent(
                status = "Listo",
                event = "onAdLoaded · red=$network",
                lastNetwork = network,
                lastError = ""
            )
            logDebug("Interstitial cargado (${adInfo.adUnitId} · red=$network)")
        }

        override fun onAdLoadFailed(error: LevelPlayAdError) {
            isLoading = false
            val errText = "[${error.errorCode}] ${error.errorMessage}"
            pushEvent(
                status = "Error carga",
                event = "onAdLoadFailed $errText",
                lastError = errText
            )
            logWarn("Error cargando interstitial $errText")
            scheduleLoadRetry()
        }

        override fun onAdDisplayed(adInfo: LevelPlayAdInfo) {
            isShowing = true
            markInterstitialShown()
            val network = adInfo.adNetwork.ifBlank { "desconocida" }
            pushEvent(
                status = "Mostrando",
                event = "onAdDisplayed · red=$network",
                lastNetwork = network
            )
            logDebug("Interstitial mostrado (${adInfo.adUnitId} · red=$network)")
        }

        override fun onAdDisplayFailed(error: LevelPlayAdError, adInfo: LevelPlayAdInfo) {
            isShowing = false
            val errText = "[${error.errorCode}] ${error.errorMessage}"
            pushEvent(
                status = "Error al mostrar",
                event = "onAdDisplayFailed $errText",
                lastError = errText
            )
            logWarn("Error mostrando interstitial $errText")
            scheduleLoadRetry()
        }

        override fun onAdClicked(adInfo: LevelPlayAdInfo) {
            pushEvent(event = "onAdClicked")
            logDebug("Click en interstitial (${adInfo.adUnitId})")
        }

        override fun onAdInfoChanged(adInfo: LevelPlayAdInfo) {
            logDebug("Info de interstitial actualizada (${adInfo.adUnitId})")
        }

        override fun onAdClosed(adInfo: LevelPlayAdInfo) {
            isShowing = false
            markInterstitialShown()
            pushEvent(
                status = "Cerrado (recargando...)",
                event = "onAdClosed · precargando siguiente"
            )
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
            pushEvent(status = "Desactivado", event = "LevelPlay desactivado por config")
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

    /**
     * Acción manual del botón temporal de pruebas: reintenta inicialización o recarga el anuncio.
     */
    fun forceReload(activity: Activity) {
        val context = activity.applicationContext
        appContext = context
        if (prefs == null) {
            prefs = NebulaPrefs(context)
        }
        currentActivityRef = WeakReference(activity)
        cancelPendingInitRetry()
        cancelPendingLoadRetry()
        initRetryAttempts = 0
        loadRetryAttempts = 0

        if (!NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL) {
            pushEvent(status = "Desactivado", event = "LevelPlay desactivado por config")
            return
        }
        if (!hasNetworkConnection(context)) {
            pushEvent(
                status = "Sin conexión",
                event = "Reintento manual sin Internet",
                lastError = "Sin conexión a Internet validada"
            )
            return
        }
        if (!isInitialized) {
            if (!isInitializing) {
                pushEvent(event = "Reintentando inicialización manual...")
                startInit(context)
            } else {
                pushEvent(event = "Inicialización ya en curso...")
            }
            return
        }
        val ad = interstitialAd
        if (ad == null) {
            createAndLoadInterstitial()
            return
        }
        if (ad.isAdReady) {
            pushEvent(status = "Listo", event = "Anuncio ya está listo para mostrarse")
            return
        }
        if (isLoading) {
            pushEvent(event = "Carga ya en curso...")
            return
        }
        loadInterstitial()
    }

    private fun startInit(context: Context) {
        if (isInitialized || isInitializing) return
        if (!hasNetworkConnection(context)) {
            pushEvent(
                status = "Sin conexión",
                event = "Sin Internet al inicializar LevelPlay",
                lastError = "Sin conexión a Internet validada"
            )
            logWarn("Sin conexión a Internet; se reintentará inicializar LevelPlay más tarde")
            scheduleInitRetry()
            return
        }

        cancelPendingInitRetry()
        isInitializing = true
        pushEvent(
            status = "Inicializando...",
            event = "LevelPlay.init (appKey=${NebulaConfig.LEVELPLAY_APP_KEY})"
        )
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
                        pushEvent(
                            status = "Inicializado",
                            event = "onInitSuccess · creando interstitial",
                            lastError = ""
                        )
                        logDebug("LevelPlay inicializado correctamente")
                        createAndLoadInterstitial()
                    }
                }

                override fun onInitFailed(error: LevelPlayInitError) {
                    mainHandler.post {
                        isInitializing = false
                        val errText = "[${error.errorCode}] ${error.errorMessage}"
                        pushEvent(
                            status = "Error init",
                            event = "onInitFailed $errText",
                            lastError = errText
                        )
                        logWarn("Fallo al inicializar LevelPlay $errText")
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
            pushEvent(
                status = "Sin conexión",
                event = "Carga pospuesta: sin Internet",
                lastError = "Sin conexión a Internet validada"
            )
            logWarn("Sin conexión a Internet; carga de interstitial pospuesta")
            scheduleLoadRetry()
            return
        }

        cancelPendingLoadRetry()
        isLoading = true
        pushEvent(
            status = "Cargando...",
            event = "loadAd (${NebulaConfig.LEVELPLAY_INTERSTITIAL_AD_UNIT_ID})"
        )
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

    fun resetCooldown() {
        prefs?.lastInterstitialShownAtMillis = 0L
        pushEvent(event = "Cooldown reiniciado manualmente")
    }

    fun markInterstitialShown() {
        prefs?.lastInterstitialShownAtMillis = System.currentTimeMillis()
    }

    /**
     * Intenta mostrar un intersticial en una transición natural fuera del lector
     * respetando el cooldown persistente de 5 minutos.
     */
    fun tryShowInterstitial(activity: Activity): Boolean {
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
                val msg = err.message ?: "Error desconocido"
                pushEvent(status = "Error al mostrar", event = "Excepción showAd: $msg", lastError = msg)
                logWarn("Excepción al mostrar interstitial LevelPlay: $msg")
                scheduleLoadRetry()
            }
            return true
        }

        loadInterstitial()
        logDebug("Sin interstitial disponible para esta transición")
        return false
    }

    /**
     * Muestra el anuncio desde el botón temporal de pruebas omitiendo el cooldown de 5 min.
     */
    fun showInterstitialForTest(activity: Activity): String {
        if (activity.isFinishing || activity.isDestroyed) return "Activity no disponible"
        if (!NebulaConfig.ENABLE_LEVELPLAY_INTERSTITIAL) return "LevelPlay desactivado"
        if (!isInitialized) {
            forceReload(activity)
            return "LevelPlay aún no está inicializado; reintentando..."
        }
        val ad = interstitialAd
        if (ad == null || !ad.isAdReady) {
            forceReload(activity)
            return "Aún no hay anuncio listo; intentando cargar..."
        }
        if (isShowing) return "Ya se está mostrando un anuncio"

        isShowing = true
        pushEvent(status = "Mostrando", event = "showAd manual (modo prueba)")
        return runCatching {
            ad.showAd(activity)
            "Mostrando interstitial de prueba..."
        }.getOrElse { err ->
            isShowing = false
            val msg = err.message ?: "Error desconocido"
            pushEvent(status = "Error al mostrar", event = "Excepción showAd manual: $msg", lastError = msg)
            scheduleLoadRetry()
            "Error al mostrar: $msg"
        }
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

    private fun pushEvent(
        status: String? = null,
        event: String? = null,
        lastNetwork: String? = null,
        lastError: String? = null
    ) {
        val stamp = synchronized(timeFormat) { timeFormat.format(Date()) }
        _debugState.update { prev ->
            val updatedEvents = if (event != null) {
                (listOf("$stamp · $event") + prev.recentEvents).take(MAX_EVENT_LOG)
            } else {
                prev.recentEvents
            }
            prev.copy(
                status = status ?: prev.status,
                isInitialized = isInitialized,
                isInitializing = isInitializing,
                isLoading = isLoading,
                isAdReady = isInterstitialReady(),
                lastNetwork = lastNetwork ?: prev.lastNetwork,
                lastError = lastError ?: prev.lastError,
                recentEvents = updatedEvents
            )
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
        pushEvent(event = "Reintento init en ${delayMs / 1000L}s ($initRetryAttempts/$MAX_RETRY_ATTEMPTS)")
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
        pushEvent(event = "Reintento carga en ${delayMs / 1000L}s ($loadRetryAttempts/$MAX_RETRY_ATTEMPTS)")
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
            Log.i(TAG, message)
        }
    }

    private fun logWarn(message: String) {
        Log.w(TAG, message)
    }
}
