package com.nebula.reader.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.UnknownHostException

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
 * Detector no invasivo de indicios de bloqueo publicitario por DNS privado, VPN o filtrado de red.
 *
 * - No lee listas de aplicaciones instaladas ni datos privados de otras apps.
 * - No inspecciona tráfico privado ni hace polling constante en segundo plano.
 * - No marca automáticamente todos los DNS privados ni todas las VPN como bloqueadores.
 * - Solo consulta resolución DNS básica bajo demanda o tras fallos persistentes (no "No fill").
 */
object AdBlockDetector {

    private const val CONSECUTIVE_FAILURE_THRESHOLD = 3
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

    private const val MIN_AUTO_CHECK_INTERVAL_MS = 60_000L

    /**
     * Se invoca cuando LevelPlay carga un anuncio o inicializa con éxito.
     * Limpia el contador de fallos consecutivos y el aviso activo.
     */
    fun recordAdSuccess() {
        consecutiveFailures = 0
        if (_state.value.issue != AdBlockIssueType.NONE || _state.value.consecutiveAdFailures > 0) {
            _state.value = _state.value.copy(
                issue = AdBlockIssueType.NONE,
                adDomainsBlocked = false,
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
     * Ejecuta una comprobación ligera de red, DNS privado, VPN y resolución diferencial.
     * Pensada para ejecutarse una sola vez al inicio (si hay DNS de filtrado) o cuando el
     * usuario pulsa «Volver a comprobar».
     */
    suspend fun checkNow(
        context: Context,
        persistentFailures: Boolean = consecutiveFailures >= CONSECUTIVE_FAILURE_THRESHOLD
    ): AdBlockCheckResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        _state.value = _state.value.copy(isChecking = true)

        val snapshot = readNetworkSnapshot(appContext)
        if (!snapshot.isOnline) {
            val offlineResult = AdBlockCheckResult(
                issue = AdBlockIssueType.NONE,
                isChecking = false,
                isOnline = false,
                isPrivateDnsActive = snapshot.isPrivateDnsActive,
                isKnownFilteringDns = snapshot.isKnownFilteringDns,
                isVpnActive = snapshot.isVpnActive,
                adDomainsBlocked = false,
                consecutiveAdFailures = consecutiveFailures
            )
            _state.value = offlineResult
            return@withContext offlineResult
        }

        // Realiza la prueba DNS diferencial solo si hay un indicio real (DNS filtrante,
        // VPN activa, DNS privado estricto o fallos persistentes) para ahorrar batería y red.
        val shouldProbeDns = persistentFailures ||
            snapshot.isKnownFilteringDns ||
            snapshot.isPrivateDnsActive ||
            snapshot.isVpnActive

        val blockedByDnsProbe = if (shouldProbeDns) {
            runDifferentialDnsProbe()
        } else {
            false
        }

        val detectedIssue = when {
            // 1. DNS privado con hostname conocido de filtrado, o DNS privado activo con bloqueo real confirmado
            snapshot.isKnownFilteringDns && (blockedByDnsProbe || persistentFailures) ->
                AdBlockIssueType.PRIVATE_DNS
            snapshot.isPrivateDnsActive && blockedByDnsProbe ->
                AdBlockIssueType.PRIVATE_DNS
            // 2. VPN activa combinada con bloqueo confirmado o fallos persistentes (no por el solo hecho de usar VPN)
            snapshot.isVpnActive && (blockedByDnsProbe || persistentFailures) ->
                AdBlockIssueType.VPN_INTERFERENCE
            // 3. Bloqueo diferencial detectado o fallos persistentes estando con Internet validado
            blockedByDnsProbe || persistentFailures ->
                AdBlockIssueType.AD_BLOCK_GENERIC
            else ->
                AdBlockIssueType.NONE
        }

        val result = AdBlockCheckResult(
            issue = detectedIssue,
            isChecking = false,
            isOnline = true,
            isPrivateDnsActive = snapshot.isPrivateDnsActive,
            isKnownFilteringDns = snapshot.isKnownFilteringDns,
            isVpnActive = snapshot.isVpnActive,
            adDomainsBlocked = blockedByDnsProbe,
            consecutiveAdFailures = consecutiveFailures
        )
        _state.value = result
        result
    }

    /**
     * Comprobación pasiva al iniciar (sin sonda DNS agresiva): solo marca indicio si
     * el sistema informa explícitamente un DNS privado estricto de filtrado conocido y
     * la prueba diferencial confirma que un dominio publicitario no resuelve normalmente.
     */
    suspend fun checkPassiveStartup(context: Context): AdBlockCheckResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val snapshot = readNetworkSnapshot(appContext)
        if (!snapshot.isOnline || !snapshot.isKnownFilteringDns) {
            return@withContext _state.value
        }
        checkNow(appContext, persistentFailures = false)
    }

    fun clearActiveIssue() {
        _state.value = _state.value.copy(issue = AdBlockIssueType.NONE)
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
        val isVpnActive: Boolean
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

            val activeNetwork = cm.activeNetwork
                ?: return NetworkSnapshot(false, false, false, false)
            val caps = cm.getNetworkCapabilities(activeNetwork)
                ?: return NetworkSnapshot(false, false, false, false)

            val isOnline = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val isVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                cm.allNetworks.any { net ->
                    cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                }

            var privateDnsActive = false
            var knownFilteringDns = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val linkProps: LinkProperties? = cm.getLinkProperties(activeNetwork)
                if (linkProps != null) {
                    privateDnsActive = linkProps.isPrivateDnsActive
                    val serverName = linkProps.privateDnsServerName?.trim()?.lowercase()
                    if (!serverName.isNullOrBlank()) {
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
                isVpnActive = isVpn
            )
        }.getOrDefault(NetworkSnapshot(true, false, false, false))
    }

    private fun hasValidatedInternet(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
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
