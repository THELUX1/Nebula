package com.nebula.reader.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.reader.night.NebulaNightRenderState
import com.nebula.reader.night.NebulaNightSettings
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlin.math.abs

@Composable
fun NebulaNightBetaBadge(modifier: Modifier = Modifier) {
    val colors = LocalNebulaColors.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = colors.gold.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Text(
            text = "BETA",
            color = colors.gold2,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun NebulaNightTopButton(
    enabled: Boolean,
    isProcessing: Boolean,
    isLightReader: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val bg = when {
        enabled -> colors.gold.copy(alpha = 0.22f)
        isLightReader -> Color(0xFFD8D0C3)
        else -> Color(0xFF211F1D)
    }
    val borderColor = when {
        enabled -> colors.gold2
        isLightReader -> Color(0xFFC8BEAF)
        else -> Color(0xFF3A3631)
    }
    val labelColor = if (enabled) {
        colors.gold2
    } else if (isLightReader) {
        Color(0xFF211D18)
    } else {
        Color(0xFFEEEEEE)
    }

    Surface(
        shape = RoundedCornerShape(11.dp),
        color = bg,
        border = BorderStroke(1.dp, borderColor),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isProcessing && enabled) {
                CircularProgressIndicator(
                    color = colors.gold2,
                    strokeWidth = 1.8.dp,
                    modifier = Modifier.size(12.dp)
                )
            } else {
                Text(
                    text = "☾",
                    color = labelColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "Night",
                color = labelColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = colors.gold.copy(alpha = 0.2f),
                border = BorderStroke(0.6.dp, colors.gold.copy(alpha = 0.5f))
            ) {
                Text(
                    text = "BETA",
                    color = colors.gold2,
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
fun NebulaNightProcessingIndicator(
    visible: Boolean,
    renderState: NebulaNightRenderState,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xEE181614),
            border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.45f)),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    color = colors.gold2,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "Nebula Night adaptando páginas…",
                    color = Color(0xFFF1EADF),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                NebulaNightBetaBadge()
            }
        }
    }
}

@Composable
fun NebulaNightBetaDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalNebulaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.gold2,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "NEBULA NIGHT — FUNCIÓN BETA",
                    color = colors.gold2,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Esta herramienta se encuentra en fase experimental. La transformación de las páginas puede presentar imperfecciones dependiendo del estilo de dibujo, los colores y la calidad de las imágenes.",
                    color = colors.text,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Text(
                    text = "Tu experiencia nos ayuda a mejorar Nebula Night.",
                    color = colors.gold2.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.gold,
                    contentColor = Color(0xFF17110A)
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Entendido", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.muted)
            }
        }
    )
}

@Composable
fun NebulaNightControlSheet(
    visible: Boolean,
    settings: NebulaNightSettings,
    renderState: NebulaNightRenderState,
    onDismiss: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onTogglePreserveColor: (Boolean) -> Unit,
    onRestoreOriginal: () -> Unit
) {
    val colors = LocalNebulaColors.current

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99080706))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }),
        exit = slideOutVertically(targetOffsetY = { it })
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                color = Color(0xFF171513),
                border = BorderStroke(1.dp, colors.line.copy(alpha = 0.8f)),
                shadowElevation = 20.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Drag handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF453F38))
                    )

                    // Header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Nebula Night",
                                    color = Color(0xFFF1EADF),
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 21.sp
                                )
                                NebulaNightBetaBadge()
                            }
                            Spacer(Modifier.height(3.dp))
                            val statusText = when {
                                !settings.enabled -> "Desactivado · Mostrando páginas originales"
                                renderState.isProcessing -> "Procesando páginas (${renderState.pendingCount} en cola)…"
                                else -> "Activo · Páginas adaptadas para lectura nocturna"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (settings.enabled && renderState.isProcessing) {
                                    CircularProgressIndicator(
                                        color = colors.gold2,
                                        strokeWidth = 1.8.dp,
                                        modifier = Modifier.size(11.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (settings.enabled) colors.gold2 else Color(0xFF6B635B)
                                            )
                                    )
                                }
                                Text(
                                    text = statusText,
                                    color = if (settings.enabled) colors.gold2 else Color(0xFF9A9186),
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Switch(
                            checked = settings.enabled,
                            onCheckedChange = onToggleEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF17110A),
                                checkedTrackColor = colors.gold,
                                uncheckedThumbColor = Color(0xFFAEA59B),
                                uncheckedTrackColor = Color(0xFF2B2723),
                                uncheckedBorderColor = Color(0xFF443E37)
                            )
                        )
                    }

                    // Background darkness selector
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF201D1A),
                        border = BorderStroke(1.dp, Color(0xFF342F2A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Intensidad del fondo oscuro",
                                    color = Color(0xFFF1EADF),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(settings.targetBgComposeColor())
                                            .border(1.dp, colors.gold.copy(alpha = 0.5f), CircleShape)
                                    )
                                    Text(
                                        text = "${(settings.clampedIntensity * 100).toInt()}%",
                                        color = colors.gold2,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val presets = listOf(
                                    "Suave" to 0.55f,
                                    "Equilibrado" to 0.80f,
                                    "Profundo" to 0.96f
                                )
                                presets.forEach { (label, presetVal) ->
                                    val selected = abs(settings.clampedIntensity - presetVal) < 0.08f
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) colors.gold.copy(alpha = 0.22f) else Color(0xFF171513),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) colors.gold2 else Color(0xFF342F2A)
                                        ),
                                        onClick = { onIntensityChange(presetVal) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                color = if (selected) colors.gold2 else Color(0xFFAEA59B),
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }

                            Slider(
                                value = settings.clampedIntensity,
                                onValueChange = onIntensityChange,
                                valueRange = 0.45f..1.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.gold2,
                                    activeTrackColor = colors.gold,
                                    inactiveTrackColor = Color(0xFF35302A)
                                )
                            )
                        }
                    }

                    // Preserve color illustrations option
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF201D1A),
                        border = BorderStroke(1.dp, Color(0xFF342F2A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onTogglePreserveColor(!settings.preserveColorIllustrations)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Preservar ilustraciones a color",
                                    color = Color(0xFFF1EADF),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Protege dibujos y escenas a color mientras adapta fondos y globos de diálogo.",
                                    color = Color(0xFF9A9186),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Switch(
                                checked = settings.preserveColorIllustrations,
                                onCheckedChange = onTogglePreserveColor,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF17110A),
                                    checkedTrackColor = colors.gold,
                                    uncheckedThumbColor = Color(0xFFAEA59B),
                                    uncheckedTrackColor = Color(0xFF2B2723),
                                    uncheckedBorderColor = Color(0xFF443E37)
                                )
                            )
                        }
                    }

                    // Restore original + Close row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRestoreOriginal,
                            border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "↺ Restaurar original",
                                color = colors.gold2,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF2A2622),
                                contentColor = Color(0xFFF1EADF)
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Listo", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
