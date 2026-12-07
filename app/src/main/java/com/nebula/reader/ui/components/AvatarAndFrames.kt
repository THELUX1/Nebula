package com.nebula.reader.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nebula.reader.NebulaConfig
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlin.math.cos
import kotlin.math.sin

fun frameAccentColor(activeFrame: String): Color {
    val clean = activeFrame.removePrefix("frame-").lowercase()
    return when (clean) {
        "common" -> Color(0xFFA8A29E)
        "rare", "orbita", "cristal", "tormenta" -> Color(0xFF38BDF8)
        "epic", "portal", "materia", "fragmentos" -> Color(0xFFC084FC)
        "legendary", "corona", "solar", "destellos" -> Color(0xFFFBBF24)
        "mythic" -> Color(0xFFEF4444)
        "ondas", "ondas2", "electrico" -> Color(0xFF22D3EE)
        "ciberpunk" -> Color(0xFFFF00FF)
        "fuegohelado" -> Color(0xFF3B82F6)
        "runas", "plasma" -> Color(0xFFFB7185)
        "naturaleza", "espinas" -> Color(0xFF4ADE80)
        "holografico", "nova" -> Color(0xFFF0ABFC)
        "alas", "liquido" -> Color(0xFFA8F3FF)
        else -> Color(0xFFE7B96F)
    }
}

private fun frameGradientColors(cleanFrame: String): List<Color> = when (cleanFrame) {
    "common" -> listOf(Color(0xFFA8A29E), Color(0xFF57534E), Color(0xFFA8A29E))
    "rare" -> listOf(Color.Transparent, Color(0xFF38BDF8), Color.White, Color(0xFF38BDF8), Color.Transparent)
    "epic" -> listOf(Color(0xFFC084FC), Color(0xFF7E22CE), Color(0xFFFDF4FF), Color(0xFF7E22CE), Color(0xFFC084FC))
    "legendary" -> listOf(Color(0xFFFBBF24), Color(0xFFFEF08A), Color(0xFFD97706), Color(0xFFFEF08A), Color(0xFFFBBF24))
    "mythic" -> listOf(Color(0xFFEF4444), Color(0xFF7F1D1D), Color(0xFFFCA5A5), Color(0xFF7F1D1D), Color(0xFFEF4444))
    "ondas", "ondas2" -> listOf(Color(0xFF06B6D4), Color(0xFF22D3EE), Color(0xFF67E8F9), Color(0xFF06B6D4))
    "corona" -> listOf(Color(0xFFFBBF24), Color(0xFFB45309), Color(0xFFFEF08A), Color(0xFFFBBF24))
    "ciberpunk" -> listOf(Color(0xFFFF00FF), Color(0xFF00FFFF), Color(0xFFFF00FF))
    "fuegohelado" -> listOf(Color(0xFFEF4444), Color(0xFF3B82F6), Color(0xFFEF4444), Color(0xFF3B82F6), Color(0xFFEF4444))
    "portal" -> listOf(Color(0xFF8B5CF6), Color(0xFF4C1D95), Color(0xFFD8B4FE), Color(0xFF8B5CF6))
    "orbita" -> listOf(Color(0xFF38BDF8), Color(0xFF7DD3FC), Color(0xFF0284C7), Color(0xFF38BDF8))
    "runas" -> listOf(Color(0xFFA855F7), Color(0xFFE9D5FF), Color(0xFF7E22CE), Color(0xFFA855F7))
    "plasma" -> listOf(Color(0xFFFB7185), Color(0xFFF97316), Color(0xFFFBBF24), Color(0xFFFB7185))
    "naturaleza" -> listOf(Color(0xFF4ADE80), Color(0xFF22C55E), Color(0xFF86EFAC), Color(0xFF4ADE80))
    "cristal" -> listOf(Color(0xFFBAE6FD), Color(0xFF7DD3FC), Color.White, Color(0xFFBAE6FD))
    "materia" -> listOf(Color(0xFFA78BFA), Color(0xFF4C1D95), Color(0xFFFBBF24), Color(0xFFA78BFA))
    "holografico" -> listOf(Color(0xFFF0ABFC), Color(0xFF67E8F9), Color(0xFF86EFAC), Color(0xFFFDE68A), Color(0xFFF0ABFC))
    "destellos" -> listOf(Color(0xFFFFE9A6), Color(0xFFFFC857), Color(0xFFFFB52E), Color(0xFFFFE9A6))
    "alas" -> listOf(Color.White, Color(0xFF75EAFF), Color(0xFFB6AAFF), Color.White)
    "liquido" -> listOf(Color(0xFF61EAFF), Color(0xFF168CFF), Color(0xFF9BF8FF), Color(0xFF61EAFF))
    "fragmentos" -> listOf(Color(0xFFD4A2FF), Color(0xFF792BCA), Color.White, Color(0xFFD4A2FF))
    "solar" -> listOf(Color(0xFFFFE28A), Color(0xFFFF9E23), Color(0xFFFFDC61), Color(0xFFFFE28A))
    "espinas" -> listOf(Color(0xFF65E69B), Color(0xFF087D45), Color(0xFF70FF9B), Color(0xFF65E69B))
    "electrico" -> listOf(Color(0xFF8EEAFF), Color(0xFF008CFF), Color(0xFFEFFFFF), Color(0xFF8EEAFF))
    "nova" -> listOf(Color(0xFFFF9AFF), Color(0xFFA62AFF), Color(0xFF8D55FF), Color(0xFFFF9AFF))
    else -> emptyList()
}

@Composable
fun AvatarImage(
    avatarId: String?,
    fallbackLabel: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    val context = LocalContext.current
    val modelUrl = remember(avatarId) { NebulaConfig.avatarModel(avatarId) }
    val request = remember(modelUrl) {
        ImageRequest.Builder(context)
            .data(modelUrl)
            .size(256)
            .crossfade(120)
            .build()
    }
    var loaded by remember(modelUrl) { mutableStateOf(false) }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (!loaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(colors.gold2, colors.gold))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = fallbackLabel.take(1).uppercase(),
                    color = Color(0xFF20160A),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }
        AsyncImage(
            model = request,
            contentDescription = "Avatar",
            contentScale = ContentScale.Crop,
            onSuccess = { loaded = true },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun FramedAvatar(
    avatarId: String?,
    activeFrame: String?,
    size: Dp = 80.dp,
    fallbackLabel: String = "N",
    animate: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    val context = LocalContext.current
    val frame = (activeFrame ?: "default").trim()
    val cleanFrame = frame.removePrefix("frame-").lowercase()
    val isCustomRemoteFrame = frame != "default" && (frame.length > 20 || frame.contains("AgAC"))
    val gradColors = remember(cleanFrame) { frameGradientColors(cleanFrame) }

    val transition = rememberInfiniteTransition(label = "frameTransition")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "angle"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (isCustomRemoteFrame) {
            val frameReq = remember(frame) {
                ImageRequest.Builder(context)
                    .data(NebulaConfig.workerImageUrl(frame))
                    .size(256)
                    .crossfade(120)
                    .build()
            }
            AsyncImage(
                model = frameReq,
                contentDescription = "Marco",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else if (gradColors.isNotEmpty()) {
            val brush = remember(gradColors) { Brush.sweepGradient(gradColors) }
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (animate) {
                            rotationZ = angle
                            scaleX = pulse
                            scaleY = pulse
                        }
                    }
            ) {
                val stroke = (size.toPx() * 0.085f).coerceAtLeast(3f)
                val radius = (this.size.minDimension - stroke) / 2f
                drawCircle(
                    brush = brush,
                    radius = radius,
                    style = Stroke(width = stroke)
                )
                if (cleanFrame in setOf("orbita", "cristal", "electrico", "ondas2", "materia")) {
                    drawCircle(
                        color = gradColors.first().copy(alpha = 0.75f),
                        radius = radius + stroke * 0.65f,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)
                        )
                    )
                }
                if (cleanFrame in setOf("solar", "nova", "destellos", "espinas")) {
                    val rays = 12
                    for (i in 0 until rays) {
                        val rad = Math.toRadians((i * (360.0 / rays)))
                        val inner = radius * 0.92f
                        val outer = radius + stroke * 0.95f
                        drawLine(
                            color = gradColors.first().copy(alpha = 0.85f),
                            start = Offset(
                                center.x + (inner * cos(rad)).toFloat(),
                                center.y + (inner * sin(rad)).toFloat()
                            ),
                            end = Offset(
                                center.x + (outer * cos(rad)).toFloat(),
                                center.y + (outer * sin(rad)).toFloat()
                            ),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }
            }
        }

        val innerSize = if (frame != "default") size * 0.82f else size
        AvatarImage(
            avatarId = avatarId,
            fallbackLabel = fallbackLabel,
            modifier = Modifier
                .size(innerSize)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(1.dp, colors.line.copy(alpha = 0.6f), CircleShape)
        )

        val badgeSymbol = when (cleanFrame) {
            "corona" -> "👑"
            "destellos", "nova" -> "✦"
            "solar" -> "✧"
            "electrico" -> "ϟ"
            "espinas" -> "❧"
            "runas" -> "✧"
            else -> null
        }
        if (badgeSymbol != null && size >= 44.dp) {
            Text(
                text = badgeSymbol,
                fontSize = (size.value * 0.22f).sp,
                color = frameAccentColor(cleanFrame),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-size.value * 0.14f).dp)
            )
        }
    }
}
