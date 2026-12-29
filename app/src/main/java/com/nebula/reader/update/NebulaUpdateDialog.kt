package com.nebula.reader.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nebula.reader.ui.theme.LocalNebulaColors

/**
 * Diálogo de actualización integrado con la identidad oscura y dorada de Nébula.
 *
 * - Si mandatory == true, bloquea el cierre externo/atrás y oculta «Más tarde».
 * - Si mandatory == false, permite posponer y seguir usando la versión instalada.
 */
@Composable
fun NebulaUpdateDialog(
    updateState: UpdateUiState,
    onStartDownload: () -> Unit,
    onGrantPermission: () -> Unit,
    onInstallNow: () -> Unit,
    onDismissOptional: () -> Unit
) {
    val release = updateState.release ?: return
    if (!updateState.isDialogVisible) return

    val colors = LocalNebulaColors.current
    val isMandatory = release.isMandatory
    val isBusy = updateState.stage == UpdateStage.DOWNLOADING ||
        updateState.stage == UpdateStage.VERIFYING

    val badgeText = if (isMandatory) "ACTUALIZACIÓN OBLIGATORIA" else "NUEVA VERSIÓN"
    val iconSymbol = when (updateState.stage) {
        UpdateStage.ERROR -> "⚠"
        UpdateStage.PERMISSION_REQUIRED -> "🛡"
        UpdateStage.READY_TO_INSTALL -> "✓"
        else -> "↓"
    }
    val titleText = when (updateState.stage) {
        UpdateStage.DOWNLOADING -> "Descargando actualización…"
        UpdateStage.VERIFYING -> "Verificando firma oficial…"
        UpdateStage.PERMISSION_REQUIRED -> "Permiso de instalación"
        UpdateStage.READY_TO_INSTALL -> "Lista para instalar"
        UpdateStage.ERROR -> "No se pudo completar"
        else -> if (isMandatory) "Actualización necesaria" else "Nébula ${release.versionName}"
    }

    val totalSizeBytes = if (updateState.totalBytes > 0L) updateState.totalBytes else release.apkSizeBytes
    val sizeLabel = NebulaUpdateManager.formatFileSize(totalSizeBytes)
    val installedLabel = "v${updateState.installedVersionName} (${updateState.installedVersionCode})"
    val remoteLabel = "v${release.versionName} (${release.versionCode})"

    Dialog(
        onDismissRequest = {
            if (!isMandatory && !isBusy) {
                onDismissOptional()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !isMandatory && !isBusy,
            dismissOnClickOutside = !isMandatory && !isBusy,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.gold.copy(alpha = if (isMandatory) 0.65f else 0.45f)),
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(colors.gold.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = iconSymbol,
                        color = colors.gold2,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isMandatory) colors.gold.copy(alpha = 0.18f) else colors.surface2,
                    border = BorderStroke(
                        1.dp,
                        if (isMandatory) colors.gold.copy(alpha = 0.6f) else colors.line
                    )
                ) {
                    Text(
                        text = badgeText,
                        color = colors.gold2,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = titleText,
                    color = colors.text,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 21.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(12.dp))

                // Comparativa versión instalada vs nueva versión + tamaño APK
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface2,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VersionMetaRow(label = "Instalada", value = installedLabel)
                        VersionMetaRow(label = "Disponible", value = remoteLabel, highlight = true)
                        VersionMetaRow(label = "Tamaño APK", value = sizeLabel)
                    }
                }

                if (isMandatory) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.gold.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = release.mandatoryReason.ifBlank {
                                "Esta versión incluye cambios importantes. Debes actualizar para seguir utilizando Nébula."
                            },
                            color = colors.gold2,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }

                if (release.changelog.isNotEmpty() &&
                    updateState.stage != UpdateStage.DOWNLOADING &&
                    updateState.stage != UpdateStage.VERIFYING
                ) {
                    Spacer(Modifier.height(14.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "NOVEDADES",
                            color = colors.gold2,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.bg,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 150.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                release.changelog.forEach { item ->
                                    Row(verticalAlignment = Alignment.Top) {
                                        Text(
                                            text = "✦",
                                            color = colors.gold2,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(top = 2.dp, end = 8.dp)
                                        )
                                        Text(
                                            text = item,
                                            color = colors.text,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                when (updateState.stage) {
                    UpdateStage.DOWNLOADING -> {
                        Spacer(Modifier.height(16.dp))
                        val progress = updateState.downloadProgress.coerceIn(0f, 1f)
                        val pct = (progress * 100f).toInt()
                        val hasKnownTotal = updateState.totalBytes > 0L
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (hasKnownTotal) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = colors.gold,
                                    trackColor = colors.surface2,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = colors.gold,
                                    trackColor = colors.surface2,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (hasKnownTotal) {
                                        "${NebulaUpdateManager.formatFileSize(updateState.downloadedBytes)} / ${NebulaUpdateManager.formatFileSize(updateState.totalBytes)}"
                                    } else {
                                        NebulaUpdateManager.formatFileSize(updateState.downloadedBytes)
                                    },
                                    color = colors.muted,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = if (hasKnownTotal) "$pct%" else "Descargando…",
                                    color = colors.gold2,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    UpdateStage.VERIFYING -> {
                        Spacer(Modifier.height(16.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                color = colors.gold2,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Comprobando certificado oficial…",
                                color = colors.muted,
                                fontSize = 12.sp
                            )
                        }
                    }

                    UpdateStage.PERMISSION_REQUIRED -> {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Para instalar la actualización sin perder tus datos, habilita «Instalar aplicaciones desconocidas» para Nébula en los ajustes de Android.",
                            color = colors.muted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    UpdateStage.READY_TO_INSTALL -> {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Firma oficial verificada. Tus datos, progreso y configuración se conservarán al actualizar.",
                            color = colors.green,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    UpdateStage.ERROR -> {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = updateState.errorMessage
                                ?: "Ocurrió un error al descargar o verificar la actualización.",
                            color = colors.red,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    else -> Unit
                }

                Spacer(Modifier.height(18.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val primaryText = when (updateState.stage) {
                        UpdateStage.DOWNLOADING -> "Descargando…"
                        UpdateStage.VERIFYING -> "Verificando…"
                        UpdateStage.PERMISSION_REQUIRED -> "Permitir instalación"
                        UpdateStage.READY_TO_INSTALL -> "Instalar actualización"
                        UpdateStage.ERROR -> "Reintentar descarga"
                        else -> "Actualizar ahora"
                    }

                    Button(
                        onClick = {
                            when (updateState.stage) {
                                UpdateStage.PERMISSION_REQUIRED -> onGrantPermission()
                                UpdateStage.READY_TO_INSTALL -> onInstallNow()
                                else -> onStartDownload()
                            }
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.gold,
                            contentColor = Color(0xFF17110A),
                            disabledContainerColor = colors.gold.copy(alpha = 0.5f)
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                color = Color(0xFF17110A),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = primaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }

                    if (!isMandatory && !isBusy) {
                        OutlinedButton(
                            onClick = onDismissOptional,
                            border = BorderStroke(1.dp, colors.line),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                        ) {
                            Text(
                                text = "Más tarde",
                                color = colors.muted,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionMetaRow(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    val colors = LocalNebulaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontSize = 11.5.sp
        )
        Text(
            text = value,
            color = if (highlight) colors.gold2 else colors.text,
            fontSize = 11.5.sp,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium
        )
    }
}
