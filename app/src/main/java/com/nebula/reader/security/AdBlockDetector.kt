package com.nebula.reader.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

enum class AdBlockIssueType {
    NONE,
    PRIVATE_DNS,
    VPN_INTERFERENCE,
    AD_BLOCK_GENERIC
}

data class AdBlockCheckResult(
    val issue: AdBlockIssueType = AdBlockIssueType.NONE,
    val isChecking: Boolean = false,
    val isOnline: Boolean = true,
    val isPrivateDnsActive: Boolean = false,
    val isKnownFilteringDns: Boolean = false,
    val isVpnActive: Boolean = false,
    val adDomainsBlocked: Boolean = false,
    val consecutiveAdFailures: Int = 0
)

/**
 * Detector único de Nébula que combina dos mecanismos independientes:
 * 1. Detección obligatoria y en tiempo real de VPN activa mediante ConnectivityManager y
 *    NetworkCapabilities.TRANSPORT_VPN (incluye VPNs con DNS cifrado DoH/DoT).
 * 2. Detección de bloqueo publicitario por DNS privado o fallos persistentes de LevelPlay
 *    (ignorando errores normales como [509] No fill).
 *
 * No lee listas de apps instaladas, no inspecciona tráfico privado y libera los callbacks
 * de red con el ciclo de vida de la Activity para evitar fugas de memoria.
 */
object AdBlockDetector {

    private const val CONSECUTIVE_FAILURE_THRESHOLD = 3
    private const val MIN_AUTO_CHECK_INTERVAL_MS = 60_000L
    private const val CONTROL_HOST = "connectivitycheck.gstatic.com"
    private val AD_PROBE_HOSTS = listOf(
        "init.supersonicads.com",
        "configv2.unityads.unity3d.com",
        "auction.unityads.unity3d.com"
    )

    // Indicadores conocidos de DNS con filtrado publicitario (solo se evalúan sobre el hostname
    // público que expone el sistema en modo DNS privado estricto en Android 9+).
    private val KNOWN_FILTERING_DNS_TOKENS = listOf(
        "adguard",
        "nextdns",
        "controld",
        "rethinkdns",
        "adblock",
        "pihole",
        "pi-hole",
        "blokada",
        "adaway",
        "dnsforge",
        "ahadns",
        "bebasid",
        "cleanbrowsing",
        "mullvad"
    )

    // Proveedores conocidos de DNS privado neutro / sin bloqueo de anuncios por defecto
    private val NEUTRAL_DNS_HOSTS = setOf(
        "dns.google",
        "one.one.one.one",
        "1dot1dot1dot1.cloudflare-dns.com",
        "dns.quad9.net"
    )

    private val _state = MutableStateFlow(AdBlockCheckResult())
    val state: StateFlow<AdBlockCheckResult> = _state.asStateFlow()

    @Volatile
    private var consecutiveFailures = 0

    @Volatile
    private var lastAutoCheckAtMillis = 0L

    @Volatile
    private var lastDnsIssue: AdBlockIssueType = AdBlockIssueType.NONE

    private val _dnsConfigVersion = MutableStateFlow(0)
    val dnsConfigVersion: StateFlow<Int> = _dnsConfigVersion.asStateFlow()

    private val checkMutex = Mutex()

    @Volatile
    private var lastObservedPrivateDnsKey: String? = null

    private val monitorLock = Any()
    private var isMonitoring = false
    private var monitoredConnectivityManager: ConnectivityManager? = null
    private var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var vpnNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private val activeVpnNetworks: MutableSet<Network> = ConcurrentHashMap.newKeySet()

    /**
     * Inicia la escucha en tiempo real de cambios de red y VPN.
     * Es idempotente y segura frente a múltiples llamadas; siempre usar con stopMonitoring()
     * en el par de ciclo de vida onStart/onStop de la Activity.
     */
    fun startMonitoring(context: Context) {
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return

        synchronized(monitorLock) {
            if (isMonitoring) {
                applyVpnState(isVpnCurrentlyActive(cm), hasValidatedInternet(appContext))
                return
            }

            activeVpnNetworks.clear()
            monitoredConnectivityManager = cm

            val defaultCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                    if (isVpnNetworkCapabilities(caps)) {
                        activeVpnNetworks.add(network)
                    }
                    syncNetworkState(cm, appContext)
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (isVpnNetworkCapabilities(caps)) {
                        activeVpnNetworks.add(network)
                    } else {
                        activeVpnNetworks.remove(network)
                    }
                    syncNetworkState(cm, appContext)
                }

                override fun onLost(network: Network) {
                    activeVpnNetworks.remove(network)
                    syncNetworkState(cm, appContext, excludedNetwork = network)
                }

                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val key = "${linkProperties.isPrivateDnsActive}|${linkProperties.privateDnsServerName?.trim()?.lowercase().orEmpty()}"
                        val prev = lastObservedPrivateDnsKey
                        lastObservedPrivateDnsKey = key
                        if (prev != null && prev != key) {
                            _dnsConfigVersion.update { it + 1 }
                        }
                    }
                }
            }

            val vpnCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    activeVpnNetworks.add(network)
                    syncNetworkState(cm, appContext, forceVpnActive = true)
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (isVpnNetworkCapabilities(caps)) {
                        activeVpnNetworks.add(network)
                    } else {
                        activeVpnNetworks.remove(network)
                    }
                    syncNetworkState(cm, appContext)
                }

                override fun onLost(network: Network) {
                    activeVpnNetworks.remove(network)
                    syncNetworkState(cm, appContext, excludedNetwork = network)
                }
            }

            val vpnRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                // Imprescindible: por defecto NetworkRequest exige NET_CAPABILITY_NOT_VPN.
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()

            val defaultRegistered = runCatching {
                cm.registerDefaultNetworkCallback(defaultCallback)
                true
            }.getOrDefault(false)

            val vpnRegistered = runCatching {
                cm.registerNetworkCallback(vpnRequest, vpnCallback)
                true
            }.getOrDefault(false)

            defaultNetworkCallback = if (defaultRegistered) defaultCallback else null
            vpnNetworkCallback = if (vpnRegistered) vpnCallback else null
            isMonitoring = defaultRegistered || vpnRegistered
        }

        refreshVpnState(appContext)
    }

    /**
     * Libera los callbacks de ConnectivityManager para evitar fugas de memoria y consumo extra.
     */
    fun stopMonitoring() {
        synchronized(monitorLock) {
            val cm = monitoredConnectivityManager
            if (cm != null) {
                defaultNetworkCallback?.let { cb ->
                    runCatching { cm.unregisterNetworkCallback(cb) }
                }
                vpnNetworkCallback?.let { cb ->
                    runCatching { cm.unregisterNetworkCallback(cb) }
                }
            }
            defaultNetworkCallback = null
            vpnNetworkCallback = null
            monitoredConnectivityManager = null
            activeVpnNetworks.clear()
            isMonitoring = false
        }
    }

    /**
     * Comprueba de forma síncrona e inmediata si existe una VPN activa mediante ConnectivityManager
     * y actualiza el estado. Devuelve true si la VPN está activa.
     */
    fun refreshVpnState(context: Context): Boolean {
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return _state.value.isVpnActive

        val vpnActive = isVpnCurrentlyActive(cm, includeTrackedSet = false)
        if (!vpnActive) {
            activeVpnNetworks.clear()
        }
        val online = hasValidatedInternet(appContext)
        applyVpnState(vpnActive, online)
        return vpnActive
    }

    /**
     * Se invoca cuando LevelPlay carga un anuncio con éxito.
     * Limpia el contador de fallos y el aviso genérico, pero NUNCA desactiva el bloqueo
     * obligatorio de VPN ni el bloqueo por DNS privado (estos solo se retiran cuando una
     * comprobación real confirma que ya no están activos).
     */
    fun recordAdSuccess() {
        consecutiveFailures = 0
        _state.update { current ->
            val resolvedIssue = when {
                current.isVpnActive -> AdBlockIssueType.VPN_INTERFERENCE
                lastDnsIssue == AdBlockIssueType.PRIVATE_DNS -> AdBlockIssueType.PRIVATE_DNS
                else -> {
                    lastDnsIssue = AdBlockIssueType.NONE
                    AdBlockIssueType.NONE
                }
            }
            current.copy(
                issue = resolvedIssue,
                adDomainsBlocked = resolvedIssue == AdBlockIssueType.PRIVATE_DNS && current.adDomainsBlocked,
                consecutiveAdFailures = 0
            )
        }
    }

    /**
     * Registra un fallo de carga o inicialización de LevelPlay.
     * Ignora errores normales de inventario como [509] No fill.
     */
    suspend fun recordAdFailure(
        context: Context,
        errorCode: Int,
        errorMessage: String?
    ): AdBlockCheckResult {
        if (isNoFillOrNormalInventoryError(errorCode, errorMessage)) {
            return _state.value
        }

        val appContext = context.applicationContext
        if (refreshVpnState(appContext)) {
            return _state.value
        }

        if (!hasValidatedInternet(appContext)) {
            return _state.value.copy(isOnline = false)
        }

        val failures = ++consecutiveFailures
        val now = System.currentTimeMillis()
        if (failures < CONSECUTIVE_FAILURE_THRESHOLD) {
            val updated = _state.value.copy(consecutiveAdFailures = failures, isOnline = true)
            _state.value = updated
            return updated
        }

        if (now - lastAutoCheckAtMillis < MIN_AUTO_CHECK_INTERVAL_MS) {
            return _state.value
        }
        lastAutoCheckAtMillis = now
        return checkNow(appContext, persistentFailures = true)
    }

    /**
     * Ejecuta una comprobación completa de VPN activa, red, DNS privado y resolución diferencial.
     * Pensada para invocarse al pulsar «Volver a comprobar», tras fallos persistentes de anuncios
     * o cuando el detector pasivo de inicio encuentra un DNS conocido de filtrado.
     */
    suspend fun checkNow(
        context: Context,
        persistentFailures: Boolean = consecutiveFailures >= CONSECUTIVE_FAILURE_THRESHOLD
    ): AdBlockCheckResult = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            val appContext = context.applicationContext
            _state.update { it.copy(isChecking = true) }

            val snapshot = readNetworkSnapshot(appContext)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lastObservedPrivateDnsKey = "${snapshot.isPrivateDnsActive}|${snapshot.privateDnsServerName}"
            }

            // Prioridad máxima: una VPN activa bloquea el acceso incluso sin depender de DNS
            // ni de que la red esté marcada como validada (cubre VPNs con DoH/DoT).
            if (snapshot.isVpnActive) {
                val vpnResult = AdBlockCheckResult(
                    issue = AdBlockIssueType.VPN_INTERFERENCE,
                    isChecking = false,
                    isOnline = snapshot.isOnline,
                    isPrivateDnsActive = snapshot.isPrivateDnsActive,
                    isKnownFilteringDns = snapshot.isKnownFilteringDns,
                    isVpnActive = true,
                    adDomainsBlocked = false,
                    consecutiveAdFailures = consecutiveFailures
                )
                _state.value = vpnResult
                return@withLock vpnResult
            }

            if (!snapshot.isOnline) {
                // No borramos PRIVATE_DNS ante un corte momentáneo de red para evitar parpadeos;
                // se re-evalúa automáticamente al volver la conexión.
                val preservedIssue = if (lastDnsIssue == AdBlockIssueType.PRIVATE_DNS) {
                    AdBlockIssueType.PRIVATE_DNS
                } else {
                    lastDnsIssue = AdBlockIssueType.NONE
                    AdBlockIssueType.NONE
                }
                val offlineResult = AdBlockCheckResult(
                    issue = preservedIssue,
                    isChecking = false,
                    isOnline = false,
                    isPrivateDnsActive = snapshot.isPrivateDnsActive,
                    isKnownFilteringDns = snapshot.isKnownFilteringDns,
                    isVpnActive = false,
                    adDomainsBlocked = preservedIssue == AdBlockIssueType.PRIVATE_DNS,
                    consecutiveAdFailures = consecutiveFailures
                )
                _state.value = offlineResult
                return@withLock offlineResult
            }

            // Detector DNS independiente (conservado íntegramente).
            val shouldProbeDns = persistentFailures ||
                snapshot.isKnownFilteringDns ||
                snapshot.isPrivateDnsActive

            val blockedByDnsProbe = if (shouldProbeDns) {
                runDifferentialDnsProbe()
            } else {
                false
            }

            val detectedDnsIssue = when {
                snapshot.isKnownFilteringDns && (blockedByDnsProbe || persistentFailures) ->
                    AdBlockIssueType.PRIVATE_DNS
                snapshot.isPrivateDnsActive && blockedByDnsProbe ->
                    AdBlockIssueType.PRIVATE_DNS
                blockedByDnsProbe || persistentFailures ->
                    AdBlockIssueType.AD_BLOCK_GENERIC
                else ->
                    AdBlockIssueType.NONE
            }

            val latestSnapshot = readNetworkSnapshot(appContext)
            if (latestSnapshot.isVpnActive) {
                val vpnResult = AdBlockCheckResult(
                    issue = AdBlockIssueType.VPN_INTERFERENCE,
                    isChecking = false,
                    isOnline = latestSnapshot.isOnline,
                    isPrivateDnsActive = latestSnapshot.isPrivateDnsActive,
                    isKnownFilteringDns = latestSnapshot.isKnownFilteringDns,
                    isVpnActive = true,
                    adDomainsBlocked = false,
                    consecutiveAdFailures = consecutiveFailures
                )
                _state.value = vpnResult
                return@withLock vpnResult
            }

            lastDnsIssue = detectedDnsIssue

            val result = AdBlockCheckResult(
                issue = detectedDnsIssue,
                isChecking = false,
                isOnline = latestSnapshot.isOnline,
                isPrivateDnsActive = latestSnapshot.isPrivateDnsActive,
                isKnownFilteringDns = latestSnapshot.isKnownFilteringDns,
                isVpnActive = false,
                adDomainsBlocked = blockedByDnsProbe,
                consecutiveAdFailures = consecutiveFailures
            )
            _state.value = result
            result
        }
    }

    /**
     * Comprobación pasiva al iniciar:
     * - Verifica VPN activa inmediatamente (bloqueo obligatorio aunque no haya DNS filtrante).
     * - Si no hay VPN, solo ejecuta la sonda DNS cuando el sistema informa explícitamente un
     *   DNS privado estricto de filtrado conocido (o si había un bloqueo DNS previo pendiente).
     */
    suspend fun checkPassiveStartup(context: Context): AdBlockCheckResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val snapshot = readNetworkSnapshot(appContext)
        if (snapshot.isVpnActive) {
            applyVpnState(vpnActive = true, isOnline = snapshot.isOnline)
            return@withContext _state.value
        }
        applyVpnState(vpnActive = false, isOnline = snapshot.isOnline)
        if (!snapshot.isOnline || (!snapshot.isKnownFilteringDns && lastDnsIssue != AdBlockIssueType.PRIVATE_DNS)) {
            return@withContext _state.value
        }
        checkNow(appContext, persistentFailures = false)
    }

    /**
     * Re-evalúa el estado DNS cuando cambia la configuración de red/DNS privado o al volver a
     * primer plano, evitando sondas innecesarias cuando no hay DNS filtrante ni bloqueo activo.
     */
    suspend fun recheckDnsState(context: Context): AdBlockCheckResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val snapshot = readNetworkSnapshot(appContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lastObservedPrivateDnsKey = "${snapshot.isPrivateDnsActive}|${snapshot.privateDnsServerName}"
        }
        if (snapshot.isVpnActive) {
            applyVpnState(vpnActive = true, isOnline = snapshot.isOnline)
            return@withContext _state.value
        }
        if (!snapshot.isOnline) {
            applyVpnState(vpnActive = false, isOnline = false)
            return@withContext _state.value
        }
        if (snapshot.isKnownFilteringDns || lastDnsIssue == AdBlockIssueType.PRIVATE_DNS) {
            return@withContext checkNow(appContext, persistentFailures = false)
        }
        _state.value
    }

    /**
     * Limpia únicamente el aviso genérico descartable. Nunca desactiva el bloqueo obligatorio
     * por VPN activa ni por DNS privado bloqueador.
     */
    fun clearActiveIssue() {
        _state.update { current ->
            if (current.isVpnActive) {
                current.copy(issue = AdBlockIssueType.VPN_INTERFERENCE)
            } else if (lastDnsIssue == AdBlockIssueType.PRIVATE_DNS) {
                current.copy(issue = AdBlockIssueType.PRIVATE_DNS)
            } else {
                lastDnsIssue = AdBlockIssueType.NONE
                current.copy(issue = AdBlockIssueType.NONE)
            }
        }
    }

    private fun syncNetworkState(
        cm: ConnectivityManager,
        appContext: Context,
        excludedNetwork: Network? = null,
        forceVpnActive: Boolean = false
    ) {
        val vpnActive = forceVpnActive || isVpnCurrentlyActive(cm, excludedNetwork = excludedNetwork)
        val online = hasValidatedInternet(appContext, excludedNetwork = excludedNetwork)
        applyVpnState(vpnActive, online)
    }

    private fun applyVpnState(vpnActive: Boolean, isOnline: Boolean) {
        _state.update { current ->
            val resolvedIssue = when {
                vpnActive -> AdBlockIssueType.VPN_INTERFERENCE
                else -> lastDnsIssue
            }
            current.copy(
                issue = resolvedIssue,
                isOnline = isOnline,
                isVpnActive = vpnActive
            )
        }
    }

    private fun isVpnCurrentlyActive(
        cm: ConnectivityManager,
        excludedNetwork: Network? = null,
        includeTrackedSet: Boolean = true
    ): Boolean {
        if (includeTrackedSet && activeVpnNetworks.any { net -> net != excludedNetwork && isNetworkStillVpn(cm, net) }) {
            return true
        }

        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null && activeNetwork != excludedNetwork) {
            if (isVpnNetworkCapabilities(runCatching { cm.getNetworkCapabilities(activeNetwork) }.getOrNull())) {
                return true
            }
        }

        @Suppress("DEPRECATION")
        return runCatching {
            cm.allNetworks.any { net ->
                net != excludedNetwork && isVpnNetworkCapabilities(cm.getNetworkCapabilities(net))
            }
        }.getOrDefault(false)
    }

    private fun isNetworkStillVpn(cm: ConnectivityManager, network: Network): Boolean {
        return isVpnNetworkCapabilities(runCatching { cm.getNetworkCapabilities(network) }.getOrNull())
    }

    private fun isVpnNetworkCapabilities(caps: NetworkCapabilities?): Boolean {
        if (caps == null) return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    }

    /**
     * Determina si un error de LevelPlay corresponde a falta normal de inventario ("No fill")
     * y no a un bloqueo de anuncios.
     */
    private fun isNoFillOrNormalInventoryError(errorCode: Int, errorMessage: String?): Boolean {
        if (errorCode == 509 || errorCode == 103) return true
        val msg = errorMessage.orEmpty().lowercase()
        return msg.contains("no fill") ||
            msg.contains("no ad available") ||
            msg.contains("no ads") ||
            msg.contains("inventory")
    }

    private data class NetworkSnapshot(
        val isOnline: Boolean,
        val isPrivateDnsActive: Boolean,
        val isKnownFilteringDns: Boolean,
        val isVpnActive: Boolean,
        val privateDnsServerName: String = ""
    )

    private fun readNetworkSnapshot(context: Context): NetworkSnapshot {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return NetworkSnapshot(
                    isOnline = true,
                    isPrivateDnsActive = false,
                    isKnownFilteringDns = false,
                    isVpnActive = false
                )

            val isVpn = isVpnCurrentlyActive(cm, includeTrackedSet = false)
            val activeNetwork = cm.activeNetwork
                ?: return NetworkSnapshot(false, false, false, isVpn)
            val caps = cm.getNetworkCapabilities(activeNetwork)
                ?: return NetworkSnapshot(false, false, false, isVpn)

            val isOnline = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

            var privateDnsActive = false
            var knownFilteringDns = false
            var normalizedServerName = ""
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val linkProps: LinkProperties? = cm.getLinkProperties(activeNetwork)
                if (linkProps != null) {
                    privateDnsActive = linkProps.isPrivateDnsActive
                    val serverName = linkProps.privateDnsServerName?.trim()?.lowercase()
                    if (!serverName.isNullOrBlank()) {
                        normalizedServerName = serverName
                        if (serverName in NEUTRAL_DNS_HOSTS) {
                            knownFilteringDns = false
                        } else if (KNOWN_FILTERING_DNS_TOKENS.any { serverName.contains(it) }) {
                            knownFilteringDns = true
                        }
                    }
                }
            }

            NetworkSnapshot(
                isOnline = isOnline,
                isPrivateDnsActive = privateDnsActive,
                isKnownFilteringDns = knownFilteringDns,
                isVpnActive = isVpn,
                privateDnsServerName = normalizedServerName
            )
        }.getOrDefault(NetworkSnapshot(true, false, false, false))
    }

    private fun hasValidatedInternet(
        context: Context,
        excludedNetwork: Network? = null
    ): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            if (network == excludedNetwork) return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }

    /**
     * Compara la resolución DNS de un dominio normal de control frente a dominios publicitarios
     * de Unity/LevelPlay. No descarga contenido ni envía datos personales.
     */
    private fun runDifferentialDnsProbe(): Boolean {
        val controlResolved = runCatching {
            val addrs = InetAddress.getAllByName(CONTROL_HOST)
            addrs.any { !isSinkholeAddress(it) }
        }.getOrDefault(false)

        // Si ni siquiera el dominio de control resuelve, es un problema general de red, no adblock.
        if (!controlResolved) return false

        var sinkholeHits = 0
        var unknownHostHits = 0

        for (host in AD_PROBE_HOSTS) {
            try {
                val addrs = InetAddress.getAllByName(host)
                if (addrs.isNotEmpty() && addrs.all { isSinkholeAddress(it) }) {
                    sinkholeHits++
                }
            } catch (_: UnknownHostException) {
                unknownHostHits++
            } catch (_: Exception) {
                // Errores transitorios no se contabilizan como bloqueo
            }
        }

        return sinkholeHits >= 1 || unknownHostHits >= 2
    }

    private fun isSinkholeAddress(address: InetAddress): Boolean {
        return address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.hostAddress == "0.0.0.0" ||
            address.hostAddress == "127.0.0.1" ||
            address.hostAddress == "::" ||
            address.hostAddress == "::1"
    }
}
