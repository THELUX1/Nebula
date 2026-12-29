package com.nebula.reader.security

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
 * Aviso visual integrado con la identidad oscura/dorada de Nébula para DNS privado con filtrado,
 * interferencia de VPN o fallos persistentes de carga publicitaria.
 *
 * Nunca cierra la aplicación ni bloquea la lectura de capítulos.
 */
@Composable
fun AdBlockNoticeDialog(
    issue: AdBlockIssueType,
    isChecking: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    if (issue == AdBlockIssueType.NONE) return

    val colors = LocalNebulaColors.current
    val (badgeText, iconSymbol, title, message) = when (issue) {
        AdBlockIssueType.PRIVATE_DNS -> NoticeContent(
            badge = "DNS PRIVADO",
            icon = "◈",
            title = "Posible bloqueo de anuncios",
            message = "Tu configuración DNS podría estar bloqueando los anuncios de Nébula. Si utilizas un DNS con filtrado publicitario, desactívalo temporalmente para permitir la carga de anuncios."
        )
        AdBlockIssueType.VPN_INTERFERENCE -> NoticeContent(
            badge = "CONEXIÓN VPN",
            icon = "🛡",
            title = "Posible interferencia de VPN",
            message = "Detectamos una conexión VPN que podría estar interfiriendo con los anuncios. Si utilizas una VPN con bloqueo publicitario, desactívala temporalmente y vuelve a intentarlo."
        )
        AdBlockIssueType.AD_BLOCK_GENERIC -> NoticeContent(
            badge = "PUBLICIDAD",
            icon = "⚠",
            title = "No se pudieron cargar los anuncios",
            message = "No pudimos cargar la publicidad. Comprueba tu conexión, la configuración DNS o las aplicaciones de filtrado de anuncios."
        )
        AdBlockIssueType.NONE -> return
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.45f)),
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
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
                    color = colors.surface2,
                    border = BorderStroke(1.dp, colors.line)
                ) {
                    Text(
                        text = badgeText,
                        color = colors.gold2,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 21.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = message,
                    color = colors.muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(20.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRetry,
                        enabled = !isChecking,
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
                        if (isChecking) {
                            CircularProgressIndicator(
                                color = Color(0xFF17110A),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text(
                                text = "Volver a comprobar",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isChecking,
                        border = BorderStroke(1.dp, colors.line),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                    ) {
                        Text(
                            text = "Continuar leyendo",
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

private data class NoticeContent(
    val badge: String,
    val icon: String,
    val title: String,
    val message: String
)
