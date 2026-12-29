package com.nebula.reader.update

data class UpdateReleaseInfo(
    val tagName: String,
    val versionCode: Int,
    val versionName: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val changelog: List<String>,
    val isMandatory: Boolean,
    val mandatoryReason: String
)

enum class UpdateStage {
    IDLE,
    CHECKING,
    AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    PERMISSION_REQUIRED,
    READY_TO_INSTALL,
    ERROR
}

data class UpdateUiState(
    val stage: UpdateStage = UpdateStage.IDLE,
    val isDialogVisible: Boolean = false,
    val release: UpdateReleaseInfo? = null,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val errorMessage: String? = null,
    val downloadedApkPath: String? = null,
    val installedVersionCode: Int = 0,
    val installedVersionName: String = "",
    val isManualCheck: Boolean = false
)
