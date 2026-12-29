package com.nebula.reader.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nebula.reader.BuildConfig
import com.nebula.reader.NebulaConfig
import com.nebula.reader.data.NebulaPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

sealed class UpdateCheckOutcome {
    data class UpdateAvailable(val release: UpdateReleaseInfo) : UpdateCheckOutcome()
    data object UpToDate : UpdateCheckOutcome()
    data class Failed(val message: String) : UpdateCheckOutcome()
    data object Skipped : UpdateCheckOutcome()
}

/**
 * Gestor de actualizaciones de Nébula basado exclusivamente en la API pública de GitHub Releases.
 *
 * Seguridad y compatibilidad con APK fuera de Google Play:
 * - No contiene ni requiere tokens privados de GitHub dentro de la app.
 * - Solo permite descargas HTTPS desde dominios oficiales de GitHub, validando cada redirección.
 * - Guarda el APK en almacenamiento interno privado (`files/updates/`) sin pedir permisos de almacenamiento.
 * - Comprueba packageName, versionCode superior y huella SHA-256 contra BuildConfig.OFFICIAL_CERT_SHA256
 *   antes de abrir el instalador oficial de Android mediante FileProvider.
 */
object NebulaUpdateManager {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_JSON_BYTES = 256 * 1024L
    private const val MAX_APK_BYTES = 200L * 1024L * 1024L
    private const val UPDATES_DIR_NAME = "updates"

    private val ALLOWED_GITHUB_HOSTS = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    private val _state = MutableStateFlow(
        UpdateUiState(
            installedVersionCode = BuildConfig.VERSION_CODE,
            installedVersionName = BuildConfig.VERSION_NAME
        )
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    @Volatile
    private var autoCheckDoneThisProcess = false

    @Volatile
    private var downloadCancelled = false

    /**
     * Comprueba automáticamente si hay una versión más reciente publicada en GitHub Releases.
     * Solo se ejecuta una vez por proceso en modo automático; las comprobaciones manuales
     * siempre consultan la última publicación.
     */
    suspend fun checkForUpdates(
        context: Context,
        manual: Boolean = false
    ): UpdateCheckOutcome = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = NebulaPrefs(appContext)
        val current = _state.value
        if (current.stage == UpdateStage.CHECKING ||
            current.stage == UpdateStage.DOWNLOADING ||
            current.stage == UpdateStage.VERIFYING
        ) {
            return@withContext UpdateCheckOutcome.Skipped
        }
        if (!manual && autoCheckDoneThisProcess) {
            return@withContext UpdateCheckOutcome.Skipped
        }
        if (!manual) {
            autoCheckDoneThisProcess = true
        }

        val repoSlug = NebulaConfig.githubRepositorySlug()
        if (!REPO_SLUG_REGEX.matches(repoSlug)) {
            if (manual) {
                val msg = "El repositorio de actualizaciones aún no está configurado."
                return@withContext UpdateCheckOutcome.Failed(msg)
            }
            return@withContext UpdateCheckOutcome.Skipped
        }

        _state.update {
            it.copy(
                stage = UpdateStage.CHECKING,
                installedVersionCode = BuildConfig.VERSION_CODE,
                installedVersionName = BuildConfig.VERSION_NAME,
                errorMessage = null,
                isManualCheck = manual
            )
        }

        try {
            val apiUrl = "https://api.github.com/repos/$repoSlug/releases/latest"
            val jsonText = fetchTextFromGitHub(apiUrl, accept = "application/vnd.github+json")
            val release = parseReleaseJson(jsonText)
                ?: throw IllegalStateException("La última publicación no contiene un APK con versionCode válido.")

            if (release.versionCode <= BuildConfig.VERSION_CODE) {
                cleanOldApks(appContext, keepFileName = null)
                _state.update {
                    it.copy(
                        stage = UpdateStage.IDLE,
                        isDialogVisible = false,
                        release = null,
                        errorMessage = null,
                        downloadedApkPath = null,
                        isManualCheck = manual
                    )
                }
                return@withContext UpdateCheckOutcome.UpToDate
            }

            // Para actualizaciones opcionales, evita repetir el aviso si el usuario lo pospuso recientemente.
            val shouldSuppressOptional = !manual &&
                !release.isMandatory &&
                prefs.isUpdateDismissedRecently(
                    versionCode = release.versionCode,
                    cooldownMs = NebulaConfig.UPDATE_DISMISS_COOLDOWN_MS
                )

            if (shouldSuppressOptional) {
                _state.update {
                    it.copy(
                        stage = UpdateStage.IDLE,
                        isDialogVisible = false,
                        release = release,
                        errorMessage = null,
                        isManualCheck = false
                    )
                }
                return@withContext UpdateCheckOutcome.Skipped
            }

            val existingApk = getTargetApkFile(appContext, release.versionCode)
            val alreadyVerified = existingApk != null &&
                existingApk.isFile &&
                verifyApkSignatureAndPackage(appContext, existingApk, release.versionCode) == null

            if (alreadyVerified && existingApk != null) {
                val canInstall = canRequestPackageInstalls(appContext)
                _state.update {
                    it.copy(
                        stage = if (canInstall) UpdateStage.READY_TO_INSTALL else UpdateStage.PERMISSION_REQUIRED,
                        isDialogVisible = true,
                        release = release,
                        downloadProgress = 1f,
                        downloadedBytes = existingApk.length(),
                        totalBytes = existingApk.length(),
                        downloadedApkPath = existingApk.absolutePath,
                        errorMessage = null,
                        isManualCheck = manual
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        stage = UpdateStage.AVAILABLE,
                        isDialogVisible = true,
                        release = release,
                        downloadProgress = 0f,
                        downloadedBytes = 0L,
                        totalBytes = release.apkSizeBytes.coerceAtLeast(0L),
                        downloadedApkPath = null,
                        errorMessage = null,
                        isManualCheck = manual
                    )
                }
            }

            UpdateCheckOutcome.UpdateAvailable(release)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ReleaseNotFoundException) {
            _state.update { it.copy(stage = UpdateStage.IDLE, errorMessage = null) }
            if (manual) {
                UpdateCheckOutcome.UpToDate
            } else {
                UpdateCheckOutcome.Skipped
            }
        } catch (_: Exception) {
            val message = "No se pudo comprobar si hay actualizaciones. Revisa tu conexión e inténtalo de nuevo."
            _state.update {
                it.copy(
                    stage = if (it.isDialogVisible && it.release != null) UpdateStage.AVAILABLE else UpdateStage.IDLE,
                    errorMessage = if (manual) message else null
                )
            }
            UpdateCheckOutcome.Failed(message)
        }
    }

    /**
     * Cierra el aviso únicamente si la actualización es opcional.
     */
    fun dismissOptionalUpdate(context: Context) {
        val current = _state.value
        val release = current.release
        if (release?.isMandatory == true) return

        downloadCancelled = true
        if (release != null) {
            NebulaPrefs(context.applicationContext).markUpdateDismissed(release.versionCode)
        }
        _state.update {
            it.copy(
                isDialogVisible = false,
                errorMessage = null,
                stage = if (it.downloadedApkPath != null) UpdateStage.READY_TO_INSTALL else UpdateStage.IDLE
            )
        }
    }

    /**
     * Descarga el APK desde GitHub Releases en almacenamiento interno privado, verifica
     * su paquete, versionCode y firma oficial SHA-256, e inicia la instalación si hay permiso.
     */
    suspend fun downloadAndPrepareInstall(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val release = _state.value.release ?: return@withContext
        if (!isAllowedGitHubHttpsUrl(release.apkDownloadUrl)) {
            _state.update {
                it.copy(
                    stage = UpdateStage.ERROR,
                    errorMessage = "La URL de descarga no pertenece a GitHub Releases."
                )
            }
            return@withContext
        }

        val updatesDir = getUpdatesDir(appContext)
        val targetApk = getTargetApkFile(appContext, release.versionCode)
        val partFile = getPartApkFile(appContext, release.versionCode)
        if (targetApk == null || partFile == null) {
            _state.update {
                it.copy(
                    stage = UpdateStage.ERROR,
                    errorMessage = "No se pudo preparar la ubicación segura de descarga."
                )
            }
            return@withContext
        }

        cleanOldApks(appContext, keepFileName = targetApk.name)
        if (partFile.exists()) {
            partFile.delete()
        }

        downloadCancelled = false
        _state.update {
            it.copy(
                stage = UpdateStage.DOWNLOADING,
                isDialogVisible = true,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                totalBytes = release.apkSizeBytes.coerceAtLeast(0L),
                errorMessage = null,
                downloadedApkPath = null
            )
        }

        var conn: HttpURLConnection? = null
        try {
            conn = openGitHubConnection(
                urlString = release.apkDownloadUrl,
                accept = "application/vnd.android.package-archive, application/octet-stream, */*"
            )
            val contentLength = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                conn.contentLengthLong
            } else {
                conn.contentLength.toLong()
            }
            val expectedTotal = when {
                contentLength > 0L -> contentLength
                release.apkSizeBytes > 0L -> release.apkSizeBytes
                else -> 0L
            }
            if (expectedTotal > MAX_APK_BYTES) {
                throw IllegalStateException("El archivo APK supera el tamaño máximo permitido.")
            }

            if (!updatesDir.exists() && !updatesDir.mkdirs()) {
                throw IllegalStateException("No se pudo crear la carpeta de descargas.")
            }

            var downloaded = 0L
            var lastReportedPct = -1
            BufferedInputStream(conn.inputStream, 16 * 1024).use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (downloadCancelled) {
                            throw DownloadCancelledException()
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) {
                            throw IllegalStateException("El archivo APK supera el tamaño máximo permitido.")
                        }
                        output.write(buffer, 0, read)

                        val progress = if (expectedTotal > 0L) {
                            (downloaded.toFloat() / expectedTotal.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val pct = (progress * 100f).toInt()
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            _state.update {
                                it.copy(
                                    downloadProgress = progress,
                                    downloadedBytes = downloaded,
                                    totalBytes = expectedTotal
                                )
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L) {
                throw IllegalStateException("El archivo descargado está vacío.")
            }

            if (targetApk.exists()) {
                targetApk.delete()
            }
            if (!partFile.renameTo(targetApk)) {
                throw IllegalStateException("No se pudo guardar el APK descargado.")
            }

            _state.update {
                it.copy(
                    stage = UpdateStage.VERIFYING,
                    downloadProgress = 1f,
                    downloadedBytes = downloaded,
                    totalBytes = if (expectedTotal > 0L) expectedTotal else downloaded,
                    errorMessage = null
                )
            }

            val verificationError = verifyApkSignatureAndPackage(
                context = appContext,
                apkFile = targetApk,
                expectedVersionCode = release.versionCode
            )
            if (verificationError != null) {
                targetApk.delete()
                _state.update {
                    it.copy(
                        stage = UpdateStage.ERROR,
                        downloadedApkPath = null,
                        errorMessage = verificationError
                    )
                }
                return@withContext
            }

            val canInstall = canRequestPackageInstalls(appContext)
            _state.update {
                it.copy(
                    stage = if (canInstall) UpdateStage.READY_TO_INSTALL else UpdateStage.PERMISSION_REQUIRED,
                    downloadedApkPath = targetApk.absolutePath,
                    errorMessage = null
                )
            }

            if (canInstall) {
                withContext(Dispatchers.Main) {
                    launchPackageInstaller(context, targetApk)
                }
            }
        } catch (_: DownloadCancelledException) {
            partFile.delete()
            _state.update {
                it.copy(
                    stage = if (it.isDialogVisible) UpdateStage.AVAILABLE else UpdateStage.IDLE,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    errorMessage = null
                )
            }
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Exception) {
            partFile.delete()
            val detail = e.message?.takeIf { it.isNotBlank() }
                ?: "No se pudo descargar la actualización. Comprueba tu conexión e inténtalo de nuevo."
            _state.update {
                it.copy(
                    stage = UpdateStage.ERROR,
                    downloadedApkPath = null,
                    errorMessage = detail
                )
            }
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Comprueba si el usuario acaba de conceder el permiso de instalar APKs al volver de Ajustes.
     */
    fun onResumeCheckInstallPermission(context: Context) {
        val current = _state.value
        if (current.stage != UpdateStage.PERMISSION_REQUIRED) return
        val path = current.downloadedApkPath ?: return
        val file = File(path)
        if (!file.isFile) {
            _state.update {
                it.copy(
                    stage = UpdateStage.AVAILABLE,
                    downloadedApkPath = null,
                    downloadProgress = 0f,
                    downloadedBytes = 0L
                )
            }
            return
        }
        if (canRequestPackageInstalls(context)) {
            _state.update {
                it.copy(
                    stage = UpdateStage.READY_TO_INSTALL,
                    errorMessage = null
                )
            }
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(intent)
            }.onFailure {
                _state.update {
                    it.copy(
                        errorMessage = "Abre Ajustes > Aplicaciones > Nébula y habilita «Instalar aplicaciones desconocidas»."
                    )
                }
            }
        }
    }

    fun installDownloadedApk(context: Context) {
        val current = _state.value
        val release = current.release ?: return
        val path = current.downloadedApkPath
        val apkFile = if (!path.isNullOrBlank()) File(path) else null
        if (apkFile == null || !apkFile.isFile) {
            _state.update {
                it.copy(
                    stage = UpdateStage.AVAILABLE,
                    downloadedApkPath = null,
                    errorMessage = "El archivo APK ya no está disponible. Descárgalo de nuevo."
                )
            }
            return
        }

        val verificationError = verifyApkSignatureAndPackage(
            context = context.applicationContext,
            apkFile = apkFile,
            expectedVersionCode = release.versionCode
        )
        if (verificationError != null) {
            apkFile.delete()
            _state.update {
                it.copy(
                    stage = UpdateStage.ERROR,
                    downloadedApkPath = null,
                    errorMessage = verificationError
                )
            }
            return
        }

        if (!canRequestPackageInstalls(context)) {
            _state.update {
                it.copy(
                    stage = UpdateStage.PERMISSION_REQUIRED,
                    errorMessage = null
                )
            }
            openInstallPermissionSettings(context)
            return
        }

        launchPackageInstaller(context, apkFile)
    }

    private fun launchPackageInstaller(context: Context, apkFile: File) {
        try {
            val authority = "${context.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            _state.update {
                it.copy(
                    stage = UpdateStage.ERROR,
                    errorMessage = "No se encontró el instalador de paquetes del sistema."
                )
            }
        } catch (_: SecurityException) {
            _state.update {
                it.copy(
                    stage = UpdateStage.PERMISSION_REQUIRED,
                    errorMessage = "Concede permiso para instalar aplicaciones desde Nébula e inténtalo de nuevo."
                )
            }
        } catch (_: Exception) {
            _state.update {
                it.copy(
                    stage = UpdateStage.ERROR,
                    errorMessage = "No se pudo abrir el instalador oficial de Android."
                )
            }
        }
    }

    /**
     * Valida que el APK descargado corresponda a com.nebula.reader, tenga un versionCode superior
     * y esté firmado con el certificado oficial de Nébula (y coincida con la app instalada).
     */
    private fun verifyApkSignatureAndPackage(
        context: Context,
        apkFile: File,
        expectedVersionCode: Int
    ): String? {
        val updatesDir = getUpdatesDir(context)
        val isConfined = runCatching {
            apkFile.canonicalPath.startsWith(updatesDir.canonicalPath + File.separator)
        }.getOrDefault(false)
        if (!isConfined) {
            return "Ruta de archivo APK inválida. Por seguridad, la instalación fue cancelada."
        }

        val pm = context.packageManager
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath)
            ?: return "No se pudo leer el paquete APK descargado. Es posible que la descarga esté dañada."

        if (archiveInfo.packageName != context.packageName) {
            return "El APK descargado no corresponde a Nébula (${archiveInfo.packageName}). Instalación cancelada."
        }

        val archiveVersionCode = getLongVersionCodeCompat(archiveInfo)
        val installedVersionCode = BuildConfig.VERSION_CODE.toLong()
        if (archiveVersionCode <= installedVersionCode) {
            return "El APK descargado no es una versión más reciente que la instalada."
        }
        if (archiveVersionCode < expectedVersionCode.toLong()) {
            return "La versión del APK descargado no coincide con la publicación esperada."
        }

        val apkSigners = extractSignerSha256List(archiveInfo)
        if (apkSigners.isEmpty()) {
            return "No se encontró ninguna firma digital válida en el APK descargado."
        }

        val officialSha256 = normalizeSha256(BuildConfig.OFFICIAL_CERT_SHA256)
        if (SHA256_REGEX.matches(officialSha256)) {
            if (apkSigners.none { constantTimeEquals(it, officialSha256) }) {
                return "La firma del APK descargado no coincide con el certificado oficial de Nébula. Por seguridad, la instalación fue cancelada."
            }
        } else if (!BuildConfig.DEBUG) {
            return "No hay un certificado oficial configurado en esta compilación. Instalación bloqueada por seguridad."
        }

        // Además verifica coincidencia con el certificado actualmente instalado para asegurar
        // una actualización encima sin perder datos ni desinstalar.
        val installedInfo = getInstalledPackageInfoCompat(pm, context.packageName)
        val installedSigners = installedInfo?.let { extractSignerSha256List(it) }.orEmpty()
        if (installedSigners.isNotEmpty()) {
            val matchesInstalled = apkSigners.any { apkHash ->
                installedSigners.any { installedHash -> constantTimeEquals(apkHash, installedHash) }
            }
            if (!matchesInstalled) {
                return "La firma del APK no coincide con la versión instalada. Actualización cancelada para proteger tus datos."
            }
        }

        return null
    }

    private fun getPackageArchiveInfoCompat(pm: PackageManager, apkPath: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkPath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    private fun getInstalledPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    private fun getLongVersionCodeCompat(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    private fun extractSignerSha256List(info: PackageInfo): List<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptyList()
            signingInfo.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptyList()

        return signatures.mapNotNull { sig ->
            runCatching {
                val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                digest.joinToString("") { "%02x".format(Locale.US, it) }
            }.getOrNull()
        }
    }

    private fun normalizeSha256(raw: String): String {
        return raw.replace(":", "").replace(Regex("\\s+"), "").lowercase(Locale.ROOT)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8)
        )
    }

    private fun parseReleaseJson(jsonText: String): UpdateReleaseInfo? {
        val root = JSONObject(jsonText)
        val tagName = root.optString("tag_name", "").trim()
        val body = root.optString("body", "")
        val assets = root.optJSONArray("assets") ?: JSONArray()

        var apkUrl = ""
        var apkName = ""
        var apkSize = 0L
        var versionJsonUrl = ""

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").trim()
            val url = asset.optString("browser_download_url", "").trim()
            val size = asset.optLong("size", 0L).coerceAtLeast(0L)
            if (name.equals("version.json", ignoreCase = true) && isAllowedGitHubHttpsUrl(url)) {
                versionJsonUrl = url
            } else if (name.lowercase(Locale.ROOT).endsWith(".apk") &&
                isAllowedGitHubHttpsUrl(url) &&
                apkUrl.isEmpty()
            ) {
                apkUrl = url
                apkName = name
                apkSize = size
            }
        }

        if (apkUrl.isEmpty()) return null

        // Si la publicación incluye version.json generado por GitHub Actions, se usa como fuente estructurada.
        val meta = if (versionJsonUrl.isNotEmpty()) {
            runCatching {
                val metaText = fetchTextFromGitHub(versionJsonUrl, accept = "application/json")
                JSONObject(metaText)
            }.getOrNull()
        } else {
            null
        }

        val versionCode = meta?.optInt("versionCode", 0)?.takeIf { it > 0 }
            ?: parseVersionCodeFromBody(body)
            ?: return null

        val versionName = meta?.optString("versionName", "")?.trim()?.takeIf { it.isNotEmpty() }
            ?: parseFieldFromBody(body, listOf("versionName", "version_name"))
            ?: tagName.removePrefix("v").removePrefix("V").ifBlank { versionCode.toString() }

        val finalTag = meta?.optString("tag_name", "")?.trim()?.takeIf { it.isNotEmpty() }
            ?: tagName.ifBlank { "v$versionName" }

        val finalSize = meta?.optLong("apk_size", 0L)?.takeIf { it > 0L } ?: apkSize

        val isMandatory = meta?.optBoolean("mandatory", false)
            ?: parseMandatoryFromBody(body)

        val mandatoryReason = meta?.optString("reason", "")?.trim().orEmpty()
            .ifBlank { parseFieldFromBody(body, listOf("reason", "motivo")).orEmpty() }

        val changelog = parseChangelog(meta, body)

        return UpdateReleaseInfo(
            tagName = finalTag,
            versionCode = versionCode,
            versionName = versionName,
            apkName = apkName.ifBlank { "nebula-$finalTag.apk" },
            apkDownloadUrl = apkUrl,
            apkSizeBytes = finalSize,
            changelog = changelog,
            isMandatory = isMandatory,
            mandatoryReason = mandatoryReason
        )
    }

    private fun parseVersionCodeFromBody(body: String): Int? {
        val regex = Regex("""(?im)^\s*(?:versionCode|version_code)\s*[:=]\s*(\d+)\s*$""")
        return regex.find(body)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun parseMandatoryFromBody(body: String): Boolean {
        val regex = Regex("""(?im)^\s*(?:mandatory|obligatoria)\s*[:=]\s*(true|false|si|sí|no|1|0)\s*$""")
        val value = regex.find(body)?.groupValues?.get(1)?.lowercase(Locale.ROOT) ?: return false
        return value == "true" || value == "si" || value == "sí" || value == "1"
    }

    private fun parseFieldFromBody(body: String, keys: List<String>): String? {
        val pattern = keys.joinToString("|") { Regex.escape(it) }
        val regex = Regex("""(?im)^\s*(?:$pattern)\s*[:=]\s*(.+?)\s*$""")
        return regex.find(body)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun parseChangelog(meta: JSONObject?, body: String): List<String> {
        val items = mutableListOf<String>()
        val metaArray = meta?.optJSONArray("changelog")
        if (metaArray != null) {
            for (i in 0 until metaArray.length()) {
                val line = metaArray.optString(i, "").trim()
                if (line.isNotEmpty()) items.add(line)
            }
        } else {
            val metaText = meta?.optString("changelog", "")?.trim().orEmpty()
            if (metaText.isNotEmpty()) {
                metaText.lines().forEach { raw ->
                    val cleaned = raw.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim()
                    if (cleaned.isNotEmpty()) items.add(cleaned)
                }
            }
        }

        if (items.isEmpty() && body.isNotBlank()) {
            val metaLineRegex = Regex("""(?i)^\s*(?:versionCode|version_code|versionName|version_name|mandatory|obligatoria|reason|motivo)\s*[:=]""")
            body.lines().forEach { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || metaLineRegex.containsMatchIn(trimmed) || trimmed.startsWith("#")) {
                    return@forEach
                }
                val cleaned = trimmed.removePrefix("-").removePrefix("*").removePrefix("•").trim()
                if (cleaned.isNotEmpty()) items.add(cleaned)
            }
        }

        return items.take(20)
    }

    private fun fetchTextFromGitHub(urlString: String, accept: String): String {
        val conn = openGitHubConnection(urlString, accept)
        try {
            val contentLength = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                conn.contentLengthLong
            } else {
                conn.contentLength.toLong()
            }
            if (contentLength > MAX_JSON_BYTES) {
                throw IllegalStateException("La respuesta de actualización es demasiado grande.")
            }
            conn.inputStream.buffered().use { input ->
                val buffer = ByteArray(8 * 1024)
                val out = java.io.ByteArrayOutputStream()
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_JSON_BYTES) {
                        throw IllegalStateException("La respuesta de actualización es demasiado grande.")
                    }
                    out.write(buffer, 0, read)
                }
                return out.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openGitHubConnection(urlString: String, accept: String): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS + 1) {
            if (!isAllowedGitHubHttpsUrl(currentUrl)) {
                throw SecurityException("Host de actualización no autorizado.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "NebulaReader-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            when (code) {
                in 200..299 -> return conn
                HttpURLConnection.HTTP_NOT_FOUND -> {
                    conn.disconnect()
                    throw ReleaseNotFoundException()
                }
                HttpURLConnection.HTTP_MOVED_PERM,
                HttpURLConnection.HTTP_MOVED_TEMP,
                HttpURLConnection.HTTP_SEE_OTHER,
                307,
                308 -> {
                    val location = conn.getHeaderField("Location").orEmpty()
                    conn.disconnect()
                    if (location.isBlank()) {
                        throw IllegalStateException("Redirección inválida al consultar GitHub.")
                    }
                    val resolved = URI(currentUrl).resolve(location).toString()
                    currentUrl = resolved
                }
                else -> {
                    conn.disconnect()
                    throw IllegalStateException("Error del servidor al obtener la actualización (HTTP $code).")
                }
            }
        }
        throw IllegalStateException("Demasiadas redirecciones al conectar con GitHub.")
    }

    private fun isAllowedGitHubHttpsUrl(rawUrl: String): Boolean {
        return runCatching {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            val host = uri.host?.lowercase(Locale.ROOT)
            scheme == "https" && host != null && host in ALLOWED_GITHUB_HOSTS
        }.getOrDefault(false)
    }

    private fun getUpdatesDir(context: Context): File = File(context.filesDir, UPDATES_DIR_NAME)

    private fun getTargetApkFile(context: Context, versionCode: Int): File? {
        if (versionCode <= 0) return null
        val dir = getUpdatesDir(context)
        val file = File(dir, "nebula-update-$versionCode.apk")
        return file.takeIf {
            runCatching {
                it.canonicalPath.startsWith(dir.canonicalPath + File.separator)
            }.getOrDefault(false)
        }
    }

    private fun getPartApkFile(context: Context, versionCode: Int): File? {
        if (versionCode <= 0) return null
        val dir = getUpdatesDir(context)
        val file = File(dir, "nebula-update-$versionCode.apk.part")
        return file.takeIf {
            runCatching {
                it.canonicalPath.startsWith(dir.canonicalPath + File.separator)
            }.getOrDefault(false)
        }
    }

    private fun cleanOldApks(context: Context, keepFileName: String?) {
        val dir = getUpdatesDir(context)
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name != keepFileName) {
                runCatching { file.delete() }
            }
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Tamaño no disponible"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    private class ReleaseNotFoundException : Exception()
    private class DownloadCancelledException : Exception()
}
