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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nebula.reader.NebulaConfig
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun frameAccentColor(activeFrame: String): Color {
    val clean = activeFrame.removePrefix("frame-").lowercase()
    return when (clean) {
        "common" -> Color(0xFFA8A29E)
        "rare", "orbita", "cristal", "tormenta" -> Color(0xFF38BDF8)
        "epic", "portal", "materia", "fragmentos" -> Color(0xFFC084FC)
        "legendary", "corona", "solar", "destellos" -> Color(0xFFFBBF24)
        "mythic" -> Color(0xFFFF4D8D)
        "ondas", "ondas2", "electrico" -> Color(0xFF22D3EE)
        "ciberpunk" -> Color(0xFFFF2CF7)
        "fuegohelado" -> Color(0xFF60A5FA)
        "runas" -> Color(0xFFC084FC)
        "plasma" -> Color(0xFFF97316)
        "naturaleza", "espinas" -> Color(0xFF4ADE80)
        "holografico", "nova" -> Color(0xFFF0ABFC)
        "alas", "liquido" -> Color(0xFF75EAFF)
        else -> Color(0xFFE7B96F)
    }
}

private fun isKnownPresetFrame(cleanFrame: String): Boolean = cleanFrame in setOf(
    "common", "rare", "epic", "legendary", "mythic",
    "ondas", "corona", "ciberpunk", "fuegohelado", "portal",
    "ondas2", "orbita", "runas", "plasma", "naturaleza",
    "cristal", "materia", "holografico",
    "destellos", "alas", "liquido", "fragmentos",
    "solar", "espinas", "electrico", "nova"
)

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
    val density = LocalDensity.current
    val frame = (activeFrame ?: "default").trim()
    val cleanFrame = frame.removePrefix("frame-").lowercase()
    val isCustomRemoteFrame = frame != "default" && (frame.length > 20 || frame.contains("AgAC"))
    val hasPresetFrame = isKnownPresetFrame(cleanFrame)

    val phase = if (animate && hasPresetFrame) {
        val transition = rememberInfiniteTransition(label = "nebulaFramePhase")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
        anim
    } else {
        0.14f
    }

    val reusablePath = remember { Path() }
    val dashEffects = remember(size, density) {
        with(density) {
            val unit = size.toPx()
            FrameDashEffects(
                dotted = PathEffect.dashPathEffect(floatArrayOf(unit * 0.035f, unit * 0.08f), 0f),
                dashed = PathEffect.dashPathEffect(floatArrayOf(unit * 0.12f, unit * 0.08f), 0f),
                liquid = PathEffect.dashPathEffect(floatArrayOf(unit * 0.16f, unit * 0.10f), 0f),
                arcane = PathEffect.dashPathEffect(floatArrayOf(unit * 0.05f, unit * 0.11f), 0f)
            )
        }
    }

    val canvasScale = when (cleanFrame) {
        "alas" -> 1.54f
        "nova", "solar", "destellos", "ondas2", "corona" -> 1.38f
        "liquido", "fragmentos", "espinas", "electrico", "runas", "portal" -> 1.34f
        else -> 1.24f
    }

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
        } else if (hasPresetFrame) {
            Canvas(modifier = Modifier.requiredSize(size * canvasScale)) {
                val baseRadius = (size.toPx() * 0.45f).coerceAtLeast(8f)
                val stroke = (size.toPx() * 0.082f).coerceAtLeast(2.6f)
                drawPresetAvatarFrame(
                    cleanFrame = cleanFrame,
                    phase = phase,
                    baseRadius = baseRadius,
                    stroke = stroke,
                    dashes = dashEffects,
                    path = reusablePath
                )
            }
        }

        val innerSize = if (frame != "default" && frame.isNotBlank()) size * 0.81f else size
        AvatarImage(
            avatarId = avatarId,
            fallbackLabel = fallbackLabel,
            modifier = Modifier
                .size(innerSize)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(1.dp, colors.line.copy(alpha = 0.55f), CircleShape)
        )

        // Overlay crisp glyph/emblem decorations matching avatars.css (scaled for all avatar sizes including comments)
        when (cleanFrame) {
            "corona" -> {
                val bob = sin(phase * 2.0 * PI * 4).toFloat()
                Text(
                    text = "👑",
                    fontSize = (size.value * 0.24f).coerceAtLeast(9f).sp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-size.value * 0.16f + bob * (size.value * 0.03f)).dp)
                        .graphicsLayer {
                            val s = 1.0f + 0.08f * bob
                            scaleX = s
                            scaleY = s
                        }
                )
            }
            "runas" -> {
                val glow = 0.65f + 0.35f * sin(phase * 2.0 * PI * 6).toFloat()
                Text(
                    text = "✧",
                    fontSize = (size.value * 0.22f).coerceAtLeast(9f).sp,
                    color = Color(0xFFE9D5FF),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-size.value * 0.14f).dp)
                        .graphicsLayer { alpha = glow }
                )
            }
            "espinas" -> {
                val sway = sin(phase * 2.0 * PI * 4).toFloat()
                Text(
                    text = "❧",
                    fontSize = (size.value * 0.28f).coerceAtLeast(10f).sp,
                    color = Color(0xFF8AFFAA),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = (size.value * 0.08f).dp, y = (size.value * 0.06f).dp)
                        .graphicsLayer {
                            rotationZ = sway * 16f
                            val s = 0.96f + 0.12f * ((sway + 1f) * 0.5f)
                            scaleX = s
                            scaleY = s
                        }
                )
            }
            "electrico" -> {
                val flashWave = ((phase * 8f) % 1f)
                val strike = flashWave > 0.78f
                Text(
                    text = "ϟ",
                    fontSize = (size.value * 0.32f).coerceAtLeast(11f).sp,
                    fontWeight = FontWeight.Black,
                    color = if (strike) Color.White else Color(0xFF7EEAFF),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (size.value * 0.06f).dp, y = (-size.value * 0.14f).dp)
                        .graphicsLayer {
                            alpha = if (strike) 1f else 0.42f
                            rotationZ = if (strike) 14f else -12f
                            val s = if (strike) 1.24f else 0.88f
                            scaleX = s
                            scaleY = s
                        }
                )
            }
            else -> Unit
        }
    }
}

private data class FrameDashEffects(
    val dotted: PathEffect,
    val dashed: PathEffect,
    val liquid: PathEffect,
    val arcane: PathEffect
)

private fun DrawScope.drawPresetAvatarFrame(
    cleanFrame: String,
    phase: Float,
    baseRadius: Float,
    stroke: Float,
    dashes: FrameDashEffects,
    path: Path
) {
    val tau = 2.0 * PI
    when (cleanFrame) {
        "common" -> {
            val breath = 0.5f + 0.5f * sin(phase * tau * 4).toFloat()
            val r = baseRadius * (0.985f + 0.03f * breath)
            drawCircle(
                color = Color(0xFFA8A29E).copy(alpha = 0.22f + 0.16f * breath),
                radius = r + stroke * 0.65f,
                style = Stroke(width = stroke * 0.75f)
            )
            drawCircle(
                brush = Brush.linearGradient(listOf(Color(0xFFD6D3D1), Color(0xFF57534E), Color(0xFFA8A29E))),
                radius = r,
                alpha = 0.85f + 0.15f * breath,
                style = Stroke(width = stroke)
            )
        }

        "rare" -> {
            val deg = phase * 360f * 6f
            drawCircle(
                color = Color(0xFF38BDF8).copy(alpha = 0.28f),
                radius = baseRadius + stroke * 0.55f,
                style = Stroke(width = stroke * 0.9f)
            )
            rotate(deg, center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color.Transparent, Color(0xFF0284C7), Color(0xFF38BDF8), Color.White, Color(0xFF38BDF8), Color.Transparent)
                    ),
                    radius = baseRadius,
                    style = Stroke(width = stroke * 1.05f)
                )
            }
            // Orbiting energy sparks
            for (k in 0..1) {
                val a = Math.toRadians((deg + k * 180f).toDouble())
                val pos = Offset(center.x + baseRadius * cos(a).toFloat(), center.y + baseRadius * sin(a).toFloat())
                drawCircle(color = Color(0xFF38BDF8).copy(alpha = 0.45f), radius = stroke * 0.9f, center = pos)
                drawCircle(color = Color.White, radius = stroke * 0.45f, center = pos)
            }
        }

        "epic" -> {
            val deg = phase * 360f * 4f
            val pulse = 0.5f + 0.5f * sin(phase * tau * 4).toFloat()
            drawCircle(
                color = Color(0xFFA855F7).copy(alpha = 0.24f + 0.14f * pulse),
                radius = baseRadius + stroke * 0.75f,
                style = Stroke(width = stroke * 1.1f)
            )
            rotate(deg, center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFFC084FC), Color(0xFF7E22CE), Color(0xFFFDF4FF), Color(0xFF7E22CE), Color(0xFFC084FC))
                    ),
                    radius = baseRadius,
                    style = Stroke(width = stroke * 1.05f)
                )
            }
            rotate(-deg * 0.5f, center) {
                drawCircle(
                    color = Color(0xFFE9D5FF).copy(alpha = 0.65f),
                    radius = baseRadius + stroke * 0.65f,
                    style = Stroke(width = stroke * 0.35f, pathEffect = dashes.dashed)
                )
            }
            drawFourPointStar(
                center = Offset(center.x, center.y - baseRadius - stroke * 0.4f),
                outerRadius = stroke * (0.85f + 0.3f * pulse),
                innerRadius = stroke * 0.30f,
                color = Color(0xFFFDF4FF),
                path = path
            )
        }

        "legendary" -> {
            val deg = phase * 360f * 3f
            val glow = 0.5f + 0.5f * sin(phase * tau * 6).toFloat()
            drawCircle(
                color = Color(0xFFFBBF24).copy(alpha = 0.22f + 0.22f * glow),
                radius = baseRadius + stroke * 0.85f,
                style = Stroke(width = stroke * 1.35f)
            )
            rotate(deg, center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFFFBBF24), Color(0xFFFEF08A), Color(0xFFD97706), Color(0xFFFEF08A), Color(0xFFFBBF24))
                    ),
                    radius = baseRadius,
                    style = Stroke(width = stroke * 1.15f)
                )
                for (i in 0 until 4) {
                    val a = Math.toRadians(i * 90.0)
                    val pos = Offset(center.x + baseRadius * cos(a).toFloat(), center.y + baseRadius * sin(a).toFloat())
                    drawFourPointStar(pos, stroke * 0.95f, stroke * 0.34f, Color(0xFFFFFBEB), path)
                }
            }
        }

        "mythic" -> {
            val deg = phase * 360f * 6f
            val rage = 0.5f + 0.5f * sin(phase * tau * 8).toFloat()
            drawCircle(
                color = Color(0xFFEF4444).copy(alpha = 0.28f + 0.24f * rage),
                radius = baseRadius + stroke * (0.7f + 0.35f * rage),
                style = Stroke(width = stroke * 1.25f)
            )
            rotate(deg, center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFFEF4444), Color(0xFF7F1D1D), Color(0xFFFCA5A5), Color(0xFF7F1D1D), Color(0xFFEF4444))
                    ),
                    radius = baseRadius,
                    style = Stroke(width = stroke * 1.15f)
                )
            }
            rotate(-deg * 0.5f, center) {
                for (i in 0 until 6) {
                    val a = Math.toRadians(i * 60.0)
                    val r1 = baseRadius + stroke * 0.3f
                    val r2 = baseRadius + stroke * (0.9f + 0.55f * rage)
                    drawLine(
                        color = Color(0xFFFCA5A5).copy(alpha = 0.85f),
                        start = Offset(center.x + r1 * cos(a).toFloat(), center.y + r1 * sin(a).toFloat()),
                        end = Offset(center.x + r2 * cos(a).toFloat(), center.y + r2 * sin(a).toFloat()),
                        strokeWidth = stroke * 0.38f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        "ondas" -> {
            // Undulating sinusoidal teal-aqua energy ring
            val waveShift = (phase * tau * 3).toFloat()
            val breath = 0.5f + 0.5f * sin(phase * tau * 3).toFloat()
            drawCircle(
                color = Color(0xFF22D3EE).copy(alpha = 0.25f + 0.16f * breath),
                radius = baseRadius + stroke * 0.65f,
                style = Stroke(width = stroke * 1.2f)
            )
            path.reset()
            val steps = 64
            for (i in 0..steps) {
                val theta = (i.toFloat() / steps) * tau.toFloat()
                val ripple = sin(theta * 6f + waveShift) * (stroke * 0.38f)
                val r = baseRadius + ripple
                val x = center.x + r * cos(theta)
                val y = center.y + r * sin(theta)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            rotate(phase * 360f * 2f, center) {
                drawPath(
                    path = path,
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFF06B6D4), Color(0xFF22D3EE), Color(0xFFA5F3FC), Color(0xFF0891B2), Color(0xFF06B6D4))
                    ),
                    style = Stroke(width = stroke * 1.05f, join = StrokeJoin.Round)
                )
            }
        }

        "ondas2" -> {
            // Dual staggered expanding sonar ripples
            drawCircle(
                color = Color(0xFF06B6D4),
                radius = baseRadius * 0.94f,
                style = Stroke(width = stroke * 0.65f)
            )
            val p1 = (phase * 6f) % 1f
            val p2 = ((phase * 6f) + 0.5f) % 1f
            listOf(p1 to Color(0xFF22D3EE), p2 to Color(0xFF67E8F9)).forEach { (p, col) ->
                val r = baseRadius * (0.94f + 0.36f * p)
                val alpha = (1f - p).coerceIn(0f, 1f)
                drawCircle(
                    color = col.copy(alpha = alpha * 0.9f),
                    radius = r,
                    style = Stroke(width = stroke * (0.75f - 0.35f * p))
                )
            }
        }

        "corona" -> {
            val breath = 0.5f + 0.5f * sin(phase * tau * 4).toFloat()
            val r = baseRadius * (0.98f + 0.035f * breath)
            drawCircle(
                color = Color(0xFFFBBF24).copy(alpha = 0.24f + 0.24f * breath),
                radius = r + stroke * 0.8f,
                style = Stroke(width = stroke * 1.3f)
            )
            drawCircle(
                brush = Brush.sweepGradient(
                    listOf(Color(0xFFFBBF24), Color(0xFFFEF08A), Color(0xFFB45309), Color(0xFFFDE68A), Color(0xFFFBBF24))
                ),
                radius = r,
                style = Stroke(width = stroke * 1.1f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.35f + 0.35f * breath),
                radius = r - stroke * 0.55f,
                style = Stroke(width = stroke * 0.28f)
            )
        }

        "ciberpunk" -> {
            val pulse = 0.5f + 0.5f * sin(phase * tau * 8).toFloat()
            val outerCol = if (pulse > 0.5f) Color(0xFFFF00FF) else Color(0xFF00FFFF)
            val innerCol = if (pulse > 0.5f) Color(0xFF00FFFF) else Color(0xFFFF00FF)
            drawCircle(
                color = outerCol.copy(alpha = 0.30f + 0.18f * pulse),
                radius = baseRadius + stroke * 0.65f,
                style = Stroke(width = stroke * 1.2f)
            )
            drawCircle(
                color = outerCol,
                radius = baseRadius + stroke * 0.18f,
                style = Stroke(width = stroke * 0.55f)
            )
            drawCircle(
                color = innerCol,
                radius = baseRadius - stroke * 0.35f,
                style = Stroke(width = stroke * 0.45f)
            )
            // Corner cyber HUD brackets at 45°, 135°, 225°, 315°
            val hudR = baseRadius + stroke * 0.72f
            for (i in 0 until 4) {
                val startDeg = 28f + i * 90f
                drawArc(
                    color = innerCol,
                    startAngle = startDeg,
                    sweepAngle = 34f,
                    useCenter = false,
                    topLeft = Offset(center.x - hudR, center.y - hudR),
                    size = Size(hudR * 2f, hudR * 2f),
                    style = Stroke(width = stroke * 0.55f, cap = StrokeCap.Butt)
                )
            }
        }

        "fuegohelado" -> {
            val deg = phase * 360f * 4f
            rotate(deg, center) {
                // Fire half & Ice half with glowing opposing aura
                drawCircle(
                    color = Color(0xFF3B82F6).copy(alpha = 0.28f),
                    radius = baseRadius + stroke * 0.55f,
                    style = Stroke(width = stroke * 0.9f)
                )
                drawArc(
                    brush = Brush.linearGradient(listOf(Color(0xFFEF4444), Color(0xFFFB923C), Color(0xFFFCA5A5))),
                    startAngle = 0f,
                    sweepAngle = 172f,
                    useCenter = false,
                    topLeft = Offset(center.x - baseRadius, center.y - baseRadius),
                    size = Size(baseRadius * 2f, baseRadius * 2f),
                    style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round)
                )
                drawArc(
                    brush = Brush.linearGradient(listOf(Color(0xFF3B82F6), Color(0xFF38BDF8), Color(0xFFBAE6FD))),
                    startAngle = 180f,
                    sweepAngle = 172f,
                    useCenter = false,
                    topLeft = Offset(center.x - baseRadius, center.y - baseRadius),
                    size = Size(baseRadius * 2f, baseRadius * 2f),
                    style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round)
                )
                val emberPos = Offset(center.x + baseRadius, center.y)
                val frostPos = Offset(center.x - baseRadius, center.y)
                drawCircle(color = Color(0xFFFCA5A5), radius = stroke * 0.6f, center = emberPos)
                drawCircle(color = Color(0xFFBAE6FD), radius = stroke * 0.6f, center = frostPos)
            }
        }

        "portal" -> {
            val deg = phase * 360f * 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0xFF4C1D95).copy(alpha = 0.55f), Color(0xFF8B5CF6).copy(alpha = 0.35f), Color.Transparent),
                    center = center,
                    radius = (baseRadius + stroke * 1.5f).coerceAtLeast(1f)
                ),
                radius = baseRadius + stroke * 1.5f
            )
            rotate(deg, center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFF1E1B4B), Color(0xFF8B5CF6), Color(0xFFD8B4FE), Color(0xFF4C1D95), Color(0xFF1E1B4B))
                    ),
                    radius = baseRadius,
                    style = Stroke(width = stroke * 1.2f)
                )
                for (arm in 0 until 3) {
                    val arcR = baseRadius + stroke * 0.65f
                    drawArc(
                        color = Color(0xFFD8B4FE).copy(alpha = 0.78f),
                        startAngle = arm * 120f,
                        sweepAngle = 68f,
                        useCenter = false,
                        topLeft = Offset(center.x - arcR, center.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                        style = Stroke(width = stroke * 0.42f, cap = StrokeCap.Round)
                    )
                }
            }
        }

        "orbita" -> {
            val deg = phase * 360f * 6f
            drawCircle(
                color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                radius = baseRadius * 0.96f,
                style = Stroke(width = stroke * 0.45f)
            )
            val orbitR = baseRadius + stroke * 0.65f
            rotate(deg, center) {
                drawCircle(
                    color = Color(0xFF7DD3FC).copy(alpha = 0.85f),
                    radius = orbitR,
                    style = Stroke(width = stroke * 0.48f, pathEffect = dashes.dotted, cap = StrokeCap.Round)
                )
                val sat1 = Offset(center.x + orbitR, center.y)
                val sat2 = Offset(center.x - orbitR, center.y)
                drawCircle(color = Color(0xFF38BDF8).copy(alpha = 0.45f), radius = stroke * 0.95f, center = sat1)
                drawCircle(color = Color(0xFFE0F2FE), radius = stroke * 0.52f, center = sat1)
                drawCircle(color = Color(0xFF7DD3FC), radius = stroke * 0.40f, center = sat2)
            }
        }

        "runas" -> {
            val deg = phase * 360f * 1f
            val pulse = 0.5f + 0.5f * sin(phase * tau * 6).toFloat()
            drawCircle(
                color = Color(0xFFA855F7).copy(alpha = 0.25f + 0.18f * pulse),
                radius = baseRadius + stroke * 0.6f,
                style = Stroke(width = stroke * 1.1f)
            )
            drawCircle(
                color = Color(0xFFA855F7),
                radius = baseRadius,
                style = Stroke(width = stroke * 0.72f)
            )
            rotate(deg, center) {
                val runeR = baseRadius + stroke * 0.68f
                drawCircle(
                    color = Color(0xFFD8B4FE).copy(alpha = 0.6f),
                    radius = runeR,
                    style = Stroke(width = stroke * 0.35f, pathEffect = dashes.arcane)
                )
                for (i in 0 until 6) {
                    val a = Math.toRadians(i * 60.0)
                    val pos = Offset(center.x + runeR * cos(a).toFloat(), center.y + runeR * sin(a).toFloat())
                    drawFourPointStar(pos, stroke * 0.62f, stroke * 0.22f, Color(0xFFE9D5FF), path)
                }
            }
        }

        "plasma" -> {
            // Dual opposing open arcs spinning in opposite directions
            val degFwd = phase * 360f * 6f
            val degRev = -phase * 360f * 4f
            drawCircle(
                color = Color(0xFFF97316).copy(alpha = 0.22f),
                radius = baseRadius + stroke * 0.2f,
                style = Stroke(width = stroke * 0.9f)
            )
            rotate(degFwd, center) {
                val r1 = baseRadius + stroke * 0.2f
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color(0xFFFB7185), Color(0xFFF97316), Color(0xFFFBBF24))),
                    startAngle = 0f,
                    sweepAngle = 210f,
                    useCenter = false,
                    topLeft = Offset(center.x - r1, center.y - r1),
                    size = Size(r1 * 2f, r1 * 2f),
                    style = Stroke(width = stroke * 0.85f, cap = StrokeCap.Round)
                )
            }
            rotate(degRev, center) {
                val r2 = baseRadius + stroke * 0.78f
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color(0xFFFCA5A5), Color(0xFFFBBF24), Color(0xFFFB7185))),
                    startAngle = 90f,
                    sweepAngle = 175f,
                    useCenter = false,
                    topLeft = Offset(center.x - r2, center.y - r2),
                    size = Size(r2 * 2f, r2 * 2f),
                    style = Stroke(width = stroke * 0.55f, cap = StrokeCap.Round)
                )
            }
        }

        "naturaleza" -> {
            val deg = phase * 360f * 2f
            val breath = 0.5f + 0.5f * sin(phase * tau * 4).toFloat()
            drawCircle(
                color = Color(0xFF4ADE80).copy(alpha = 0.22f + 0.18f * breath),
                radius = baseRadius + stroke * 0.6f,
                style = Stroke(width = stroke * 1.1f)
            )
            drawCircle(
                color = Color(0xFF22C55E),
                radius = baseRadius,
                style = Stroke(width = stroke * 0.78f)
            )
            rotate(deg, center) {
                val veilR = baseRadius + stroke * 0.65f
                listOf(0f, 180f).forEach { start ->
                    drawArc(
                        color = Color(0xFF86EFAC),
                        startAngle = start,
                        sweepAngle = 62f,
                        useCenter = false,
                        topLeft = Offset(center.x - veilR, center.y - veilR),
                        size = Size(veilR * 2f, veilR * 2f),
                        style = Stroke(width = stroke * 0.5f, cap = StrokeCap.Round)
                    )
                }
            }
        }

        "cristal" -> {
            val deg = phase * 360f * 1f
            val shimmer = 0.5f + 0.5f * sin(phase * tau * 5).toFloat()
            drawCircle(
                color = Color(0xFF7DD3FC).copy(alpha = 0.24f + 0.22f * shimmer),
                radius = baseRadius + stroke * 0.55f,
                style = Stroke(width = stroke * 1.1f)
            )
            // Octagonal crystal rim
            drawPolygonRing(
                sides = 8,
                radius = baseRadius,
                rotationDeg = deg * 0.5f,
                color = Color(0xFFBAE6FD),
                strokeWidth = stroke * 0.85f,
                path = path
            )
            rotate(-deg, center) {
                drawCircle(
                    color = Color(0xFFE0F2FE).copy(alpha = 0.88f),
                    radius = baseRadius + stroke * 0.68f,
                    style = Stroke(width = stroke * 0.42f, pathEffect = dashes.dashed)
                )
            }
        }

        "materia" -> {
            val deg = phase * 360f * 2f
            val warp = 0.5f + 0.5f * sin(phase * tau * 4).toFloat()
            val r = baseRadius * (0.97f + 0.045f * warp)
            drawCircle(
                color = Color(0xFF4C1D95).copy(alpha = 0.52f),
                radius = r + stroke * 0.7f,
                style = Stroke(width = stroke * 1.35f)
            )
            drawCircle(
                color = Color(0xFFA78BFA),
                radius = r,
                style = Stroke(width = stroke * 0.8f)
            )
            rotate(deg, center) {
                val goldOrbitR = r + stroke * 0.78f
                drawCircle(
                    color = Color(0xFFFBBF24),
                    radius = goldOrbitR,
                    style = Stroke(width = stroke * 0.46f, pathEffect = dashes.dotted, cap = StrokeCap.Round)
                )
            }
        }

        "holografico" -> {
            val deg = phase * 360f * 3f
            val sheen = 0.5f + 0.5f * sin(phase * tau * 6).toFloat()
            rotate(deg, center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFFF0ABFC), Color(0xFF67E8F9), Color(0xFF86EFAC), Color(0xFFFDE68A), Color(0xFFF0ABFC))
                    ),
                    radius = baseRadius,
                    style = Stroke(width = stroke * 1.05f)
                )
            }
            val outerR = baseRadius * (1.02f + 0.04f * sheen) + stroke * 0.55f
            drawCircle(
                color = Color.White.copy(alpha = 0.25f + 0.45f * sheen),
                radius = outerR,
                style = Stroke(width = stroke * 0.35f)
            )
        }

        "destellos" -> {
            val twinkle = 0.5f + 0.5f * sin(phase * tau * 4).toFloat()
            drawCircle(
                color = Color(0xFFFFB52E).copy(alpha = 0.28f + 0.16f * twinkle),
                radius = baseRadius + stroke * 0.85f,
                style = Stroke(width = stroke * 1.35f)
            )
            drawCircle(
                color = Color(0xFFFFE9A6),
                radius = baseRadius,
                style = Stroke(width = stroke * 0.85f)
            )
            // Constellation of 8 twinkling 4-point sparkles around the ring
            val starAngles = listOf(18f, 65f, 118f, 165f, 212f, 255f, 305f, 345f)
            starAngles.forEachIndexed { idx, degAngle ->
                val localPulse = 0.5f + 0.5f * sin(phase * tau * 4 + idx * 0.9).toFloat()
                val dist = baseRadius + stroke * (0.9f + (idx % 3) * 0.42f)
                val rad = Math.toRadians(degAngle.toDouble())
                val pos = Offset(center.x + dist * cos(rad).toFloat(), center.y + dist * sin(rad).toFloat())
                val starColor = if (idx % 2 == 0) Color(0xFFFFF4B5) else Color(0xFFFFCA4D)
                drawFourPointStar(
                    center = pos,
                    outerRadius = stroke * (0.55f + 0.55f * localPulse),
                    innerRadius = stroke * (0.18f + 0.15f * localPulse),
                    color = starColor.copy(alpha = 0.55f + 0.45f * localPulse),
                    path = path
                )
            }
            // Hero top-right star flash
            val heroRad = Math.toRadians(-45.0)
            val heroDist = baseRadius + stroke * 1.15f
            val heroPos = Offset(center.x + heroDist * cos(heroRad).toFloat(), center.y + heroDist * sin(heroRad).toFloat())
            rotate(twinkle * 35f, heroPos) {
                drawFourPointStar(
                    center = heroPos,
                    outerRadius = stroke * (1.1f + 0.65f * twinkle),
                    innerRadius = stroke * 0.42f,
                    color = Color(0xFFFFF4B5),
                    path = path
                )
            }
        }

        "alas" -> {
            // Iconic left & right feathered angelic wings of light
            val flap = sin(phase * tau * 5).toFloat() * 8f
            val wingBrush = Brush.linearGradient(
                listOf(Color.White, Color(0xFF75EAFF), Color(0xFFB6AAFF))
            )
            drawCircle(
                color = Color(0xFF58DFFF).copy(alpha = 0.34f),
                radius = baseRadius + stroke * 0.65f,
                style = Stroke(width = stroke * 1.15f)
            )
            // Left Wing
            rotate(degrees = -4f + flap, pivot = Offset(center.x - baseRadius * 0.72f, center.y)) {
                drawWing(isLeft = true, baseRadius = baseRadius, stroke = stroke, brush = wingBrush, path = path)
            }
            // Right Wing
            rotate(degrees = 4f - flap, pivot = Offset(center.x + baseRadius * 0.72f, center.y)) {
                drawWing(isLeft = false, baseRadius = baseRadius, stroke = stroke, brush = wingBrush, path = path)
            }
            drawCircle(
                color = Color(0xFFD9FAFF),
                radius = baseRadius,
                style = Stroke(width = stroke * 0.85f)
            )
        }

        "liquido" -> {
            // Organic morphing liquid blob contour + counter-wave + rotating water dash
            val flow = (phase * tau * 3).toFloat()
            drawLiquidBlob(
                radius = baseRadius * 1.03f,
                amp1 = stroke * 0.55f,
                amp2 = stroke * 0.35f,
                phaseShift = flow,
                color = Color(0xFF168CFF).copy(alpha = 0.36f),
                strokeWidth = stroke * 1.55f,
                path = path
            )
            drawLiquidBlob(
                radius = baseRadius,
                amp1 = stroke * 0.48f,
                amp2 = stroke * 0.30f,
                phaseShift = flow,
                color = Color(0xFF61EAFF),
                strokeWidth = stroke * 0.95f,
                path = path
            )
            drawLiquidBlob(
                radius = baseRadius + stroke * 0.78f,
                amp1 = stroke * 0.40f,
                amp2 = stroke * 0.28f,
                phaseShift = -flow * 0.8f,
                color = Color(0xFF9BF8FF).copy(alpha = 0.82f),
                strokeWidth = stroke * 0.48f,
                path = path
            )
            rotate(phase * 360f * 2f, center) {
                drawCircle(
                    color = Color(0xFF36BAFF).copy(alpha = 0.72f),
                    radius = baseRadius + stroke * 1.25f,
                    style = Stroke(width = stroke * 0.35f, pathEffect = dashes.liquid)
                )
            }
        }

        "fragmentos" -> {
            // Dimensional purple ring + sharp floating crystal prisms
            val bob = sin(phase * tau * 4).toFloat()
            drawCircle(
                color = Color(0xFF792BCA).copy(alpha = 0.35f),
                radius = baseRadius + stroke * 0.65f,
                style = Stroke(width = stroke * 1.2f)
            )
            drawCircle(
                color = Color(0xFFD4A2FF),
                radius = baseRadius,
                style = Stroke(width = stroke * 0.85f)
            )
            val shardBrush = Brush.linearGradient(listOf(Color.White, Color(0xFFDC9AFF), Color(0xFF752BDB)))
            // Top-left floating crystal shard
            val tlCenter = Offset(center.x - baseRadius * 0.72f, center.y - baseRadius * 0.72f - bob * stroke * 0.85f)
            rotate(-22f + bob * 15f, tlCenter) {
                drawCrystalShard(tlCenter, w = stroke * 2.2f, h = stroke * 3.8f, brush = shardBrush, path = path)
            }
            // Bottom-right floating crystal shard
            val brCenter = Offset(center.x + baseRadius * 0.74f, center.y + baseRadius * 0.72f + bob * stroke * 0.85f)
            rotate(155f - bob * 15f, brCenter) {
                drawCrystalShard(brCenter, w = stroke * 2.0f, h = stroke * 3.4f, brush = shardBrush, path = path)
            }
            // Top-right mini shard
            val trCenter = Offset(center.x + baseRadius * 0.78f, center.y - baseRadius * 0.58f + bob * stroke * 0.55f)
            rotate(36f + bob * 10f, trCenter) {
                drawCrystalShard(trCenter, w = stroke * 1.25f, h = stroke * 2.1f, brush = shardBrush, path = path)
            }
        }

        "solar" -> {
            val deg = phase * 360f * 1f
            val flare = 0.5f + 0.5f * sin(phase * tau * 5).toFloat()
            drawCircle(
                color = Color(0xFFFF9E23).copy(alpha = 0.32f + 0.14f * flare),
                radius = baseRadius + stroke * 0.9f,
                style = Stroke(width = stroke * 1.4f)
            )
            rotate(deg, center) {
                val rays = 16
                for (i in 0 until rays) {
                    val rad = Math.toRadians(i * (360.0 / rays))
                    val isMajor = i % 2 == 0
                    val innerR = baseRadius + stroke * 0.15f
                    val outerR = baseRadius + stroke * (if (isMajor) 1.55f else 0.95f)
                    drawLine(
                        color = if (isMajor) Color(0xFFFFE68A) else Color(0xFFFFB52E),
                        start = Offset(center.x + innerR * cos(rad).toFloat(), center.y + innerR * sin(rad).toFloat()),
                        end = Offset(center.x + outerR * cos(rad).toFloat(), center.y + outerR * sin(rad).toFloat()),
                        strokeWidth = stroke * (if (isMajor) 0.52f else 0.32f),
                        cap = StrokeCap.Round
                    )
                }
            }
            drawCircle(
                color = Color(0xFFFFE28A),
                radius = baseRadius,
                style = Stroke(width = stroke * 0.95f)
            )
            val sunTop = Offset(center.x, center.y - baseRadius - stroke * 1.15f)
            drawFourPointStar(
                center = sunTop,
                outerRadius = stroke * (0.95f + 0.55f * flare),
                innerRadius = stroke * 0.35f,
                color = Color(0xFFFFF5C2),
                path = path
            )
        }

        "espinas" -> {
            val deg = -phase * 360f * 1f
            drawCircle(
                color = Color(0xFF087D45).copy(alpha = 0.42f),
                radius = baseRadius + stroke * 0.65f,
                style = Stroke(width = stroke * 1.2f)
            )
            rotate(deg, center) {
                val thorns = 14
                for (i in 0 until thorns) {
                    val rad = Math.toRadians(i * (360.0 / thorns))
                    val nextRad = Math.toRadians(i * (360.0 / thorns) + 9.0)
                    val baseR = baseRadius + stroke * 0.1f
                    val tipR = baseRadius + stroke * 1.38f
                    path.reset()
                    path.moveTo(center.x + baseR * cos(rad - 0.10).toFloat(), center.y + baseR * sin(rad - 0.10).toFloat())
                    path.lineTo(center.x + tipR * cos(nextRad).toFloat(), center.y + tipR * sin(nextRad).toFloat())
                    path.lineTo(center.x + baseR * cos(rad + 0.10).toFloat(), center.y + baseR * sin(rad + 0.10).toFloat())
                    path.close()
                    drawPath(path = path, color = Color(0xFF70FF9B))
                }
            }
            drawCircle(
                color = Color(0xFF65E69B),
                radius = baseRadius,
                style = Stroke(width = stroke * 0.85f)
            )
        }

        "electrico" -> {
            val step = ((phase * 16f).toInt() % 2 == 0)
            val jitterAlpha = if (step) 1.0f else 0.55f
            val rBoost = if (step) stroke * 0.18f else 0f
            drawCircle(
                color = Color(0xFF008CFF).copy(alpha = 0.36f * jitterAlpha),
                radius = baseRadius + stroke * 0.72f + rBoost,
                style = Stroke(width = stroke * 1.25f)
            )
            drawCircle(
                color = Color(0xFF8EEAFF),
                radius = baseRadius,
                style = Stroke(width = stroke * 0.82f)
            )
            // Jagged electric lightning arcs snapping around perimeter
            val offsetDeg = ((phase * 16f).toInt() * 47f)
            for (b in 0 until 4) {
                val startDeg = offsetDeg + b * 90f
                drawLightningArc(
                    baseRadius = baseRadius + stroke * 0.68f,
                    startDeg = startDeg,
                    spanDeg = 34f,
                    amplitude = stroke * 0.48f,
                    color = Color(0xFF7EEAFF).copy(alpha = jitterAlpha),
                    strokeWidth = stroke * 0.42f,
                    path = path
                )
            }
        }

        "nova" -> {
            val deg = phase * 360f * 2f
            val flare = 0.5f + 0.5f * sin(phase * tau * 6).toFloat()
            drawCircle(
                color = Color(0xFF5E20C8).copy(alpha = 0.35f),
                radius = baseRadius + stroke * 1.1f,
                style = Stroke(width = stroke * 1.6f)
            )
            rotate(deg, center) {
                val rays = 18
                for (i in 0 until rays) {
                    val rad = Math.toRadians(i * (360.0 / rays))
                    val innerR = baseRadius + stroke * 0.2f
                    val outerR = baseRadius + stroke * (if (i % 2 == 0) 1.65f else 1.15f)
                    val col = if (i % 2 == 0) Color(0xFFFF9DFF) else Color(0xFF8D55FF)
                    drawLine(
                        color = col.copy(alpha = 0.92f),
                        start = Offset(center.x + innerR * cos(rad).toFloat(), center.y + innerR * sin(rad).toFloat()),
                        end = Offset(center.x + outerR * cos(rad).toFloat(), center.y + outerR * sin(rad).toFloat()),
                        strokeWidth = stroke * (if (i % 2 == 0) 0.48f else 0.32f),
                        cap = StrokeCap.Round
                    )
                }
            }
            drawCircle(
                brush = Brush.sweepGradient(listOf(Color(0xFFFF9AFF), Color(0xFFA62AFF), Color(0xFF8D55FF), Color(0xFFFF9AFF))),
                radius = baseRadius,
                style = Stroke(width = stroke * 1.0f)
            )
            // Bright top-left pulsing Nova Star
            val tlRad = Math.toRadians(-135.0)
            val tlDist = baseRadius + stroke * 1.15f
            val starCenter = Offset(center.x + tlDist * cos(tlRad).toFloat(), center.y + tlDist * sin(tlRad).toFloat())
            rotate(flare * 90f, starCenter) {
                drawFourPointStar(
                    center = starCenter,
                    outerRadius = stroke * (1.1f + 0.65f * flare),
                    innerRadius = stroke * 0.4f,
                    color = Color.White,
                    path = path
                )
            }
        }
    }
}

private fun DrawScope.drawFourPointStar(
    center: Offset,
    outerRadius: Float,
    innerRadius: Float,
    color: Color,
    path: Path
) {
    path.reset()
    for (i in 0 until 8) {
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val angle = Math.toRadians(i * 45.0 - 90.0)
        val x = center.x + r * cos(angle).toFloat()
        val y = center.y + r * sin(angle).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color)
}

private fun DrawScope.drawPolygonRing(
    sides: Int,
    radius: Float,
    rotationDeg: Float,
    color: Color,
    strokeWidth: Float,
    path: Path
) {
    path.reset()
    for (i in 0 until sides) {
        val rad = Math.toRadians(i * (360.0 / sides) + rotationDeg)
        val x = center.x + radius * cos(rad).toFloat()
        val y = center.y + radius * sin(rad).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color, style = Stroke(width = strokeWidth, join = StrokeJoin.Miter))
}

private fun DrawScope.drawWing(
    isLeft: Boolean,
    baseRadius: Float,
    stroke: Float,
    brush: Brush,
    path: Path
) {
    val dir = if (isLeft) -1f else 1f
    val rootX = center.x + dir * (baseRadius * 0.82f)
    val rootY = center.y
    val span = baseRadius * 0.92f
    val h = baseRadius * 1.10f

    path.reset()
    path.moveTo(rootX, rootY - h * 0.25f)
    path.lineTo(rootX + dir * span * 1.05f, rootY - h * 0.92f)
    path.lineTo(rootX + dir * span * 0.70f, rootY - h * 0.34f)
    path.lineTo(rootX + dir * span * 0.98f, rootY - h * 0.14f)
    path.lineTo(rootX + dir * span * 0.56f, rootY + h * 0.16f)
    path.lineTo(rootX + dir * span * 0.82f, rootY + h * 0.44f)
    path.lineTo(rootX + dir * span * 0.28f, rootY + h * 0.46f)
    path.lineTo(rootX, rootY + h * 0.32f)
    path.close()

    drawPath(path = path, brush = brush, alpha = 0.88f)
    drawPath(
        path = path,
        color = Color(0xFFA8F3FF).copy(alpha = 0.7f),
        style = Stroke(width = stroke * 0.26f, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawLiquidBlob(
    radius: Float,
    amp1: Float,
    amp2: Float,
    phaseShift: Float,
    color: Color,
    strokeWidth: Float,
    path: Path
) {
    path.reset()
    val steps = 56
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
        val r = radius + sin(theta * 3f + phaseShift) * amp1 + cos(theta * 2f - phaseShift) * amp2
        val x = center.x + r * cos(theta)
        val y = center.y + r * sin(theta)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color, style = Stroke(width = strokeWidth, join = StrokeJoin.Round))
}

private fun DrawScope.drawCrystalShard(
    pos: Offset,
    w: Float,
    h: Float,
    brush: Brush,
    path: Path
) {
    path.reset()
    path.moveTo(pos.x, pos.y - h * 0.55f)
    path.lineTo(pos.x + w * 0.55f, pos.y + h * 0.10f)
    path.lineTo(pos.x + w * 0.10f, pos.y + h * 0.50f)
    path.lineTo(pos.x - w * 0.50f, pos.y - h * 0.05f)
    path.close()
    drawPath(path = path, brush = brush)
    drawPath(path = path, color = Color.White.copy(alpha = 0.8f), style = Stroke(width = 1.dp.toPx()))
}

private fun DrawScope.drawLightningArc(
    baseRadius: Float,
    startDeg: Float,
    spanDeg: Float,
    amplitude: Float,
    color: Color,
    strokeWidth: Float,
    path: Path
) {
    path.reset()
    val segments = 5
    for (i in 0..segments) {
        val frac = i.toFloat() / segments
        val rad = Math.toRadians((startDeg + spanDeg * frac).toDouble())
        val jag = when {
            i == 0 || i == segments -> 0f
            i % 2 == 1 -> amplitude
            else -> -amplitude * 0.85f
        }
        val r = baseRadius + jag
        val x = center.x + r * cos(rad).toFloat()
        val y = center.y + r * sin(rad).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path = path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Miter))
}

/* ============================================================================
   COMENTARIOS: CAJAS ESTILIZADAS Y ANIMADAS POR MARCO (26 DISEÑOS)
   ============================================================================ */

private data class CommentBubbleTheme(
    val darkBg: List<Color>,
    val lightTint: Color,
    val borderColors: List<Color>,
    val glowColor: Color,
    val badgeTopRight: String? = null,
    val badgeTopLeft: String? = null,
    val badgeBottomRight: String? = null,
    val badgeTopCenter: String? = null,
    val badgeColor: Color = Color.White,
    val badgeSecondaryColor: Color = Color.White
)

private fun commentBubbleTheme(cleanFrame: String): CommentBubbleTheme? = when (cleanFrame) {
    "common" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF292929), Color(0xFF1C1C1C)),
        lightTint = Color(0xFFA8A29E),
        borderColors = listOf(Color(0xFFAAAAAA), Color(0xFF78716C), Color(0xFFAAAAAA)),
        glowColor = Color(0xFFAAAAAA),
        badgeTopRight = "▪",
        badgeColor = Color(0xFFD6D3D1)
    )
    "rare" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF102B40), Color(0xFF172337)),
        lightTint = Color(0xFF38BDF8),
        borderColors = listOf(Color(0xFF55CAFF), Color(0xFF0284C7), Color(0xFF8CEAFF)),
        glowColor = Color(0xFF36BAFF),
        badgeTopRight = "✧",
        badgeColor = Color(0xFF8CEAFF)
    )
    "epic" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF35164B), Color(0xFF20152E)),
        lightTint = Color(0xFFA855F7),
        borderColors = listOf(Color(0xFFBD78FF), Color(0xFF7E22CE), Color(0xFFE3BAFF)),
        glowColor = Color(0xFFA34CFF),
        badgeTopLeft = "✦",
        badgeColor = Color(0xFFE3BAFF)
    )
    "legendary" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF493016), Color(0xFF281C15)),
        lightTint = Color(0xFFFBBF24),
        borderColors = listOf(Color(0xFFFFBD55), Color(0xFFFEF08A), Color(0xFFD97706), Color(0xFFFFBD55)),
        glowColor = Color(0xFFFFAE35),
        badgeTopRight = "♛",
        badgeColor = Color(0xFFFFE39A)
    )
    "mythic" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF431442), Color(0xFF21142F)),
        lightTint = Color(0xFFEC4899),
        borderColors = listOf(Color(0xFFFF78DC), Color(0xFFEF4444), Color(0xFFFFB2F2), Color(0xFFFF78DC)),
        glowColor = Color(0xFFEC4DCE),
        badgeTopLeft = "✧",
        badgeBottomRight = "✦",
        badgeColor = Color.White,
        badgeSecondaryColor = Color(0xFFFFB2F2)
    )
    "destellos" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF302516), Color(0xFF211B17)),
        lightTint = Color(0xFFFFC857),
        borderColors = listOf(Color(0xFFFFE7A0), Color(0xFFFFCA52), Color(0xFFFFB52E), Color(0xFFFFE7A0)),
        glowColor = Color(0xFFFFCA52),
        badgeTopRight = "✦  ✧",
        badgeColor = Color(0xFFFFE9A6)
    )
    "alas" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF142C38), Color(0xFF202033)),
        lightTint = Color(0xFF54DFFF),
        borderColors = listOf(Color(0xFFBAF7FF), Color(0xFF75EAFF), Color(0xFFB6AAFF), Color(0xFF9BEEFF)),
        glowColor = Color(0xFF54DFFF),
        badgeTopCenter = "‹  ✧  ›",
        badgeColor = Color(0xFFBAF7FF)
    )
    "liquido" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF102A3D), Color(0xFF172B42)),
        lightTint = Color(0xFF22CAFF),
        borderColors = listOf(Color(0xFF52DCFF), Color(0xFF168CFF), Color(0xFF9BF8FF), Color(0xFF52DCFF)),
        glowColor = Color(0xFF22CAFF),
        badgeTopRight = "◈",
        badgeColor = Color(0xFF8DF3FF)
    )
    "fragmentos" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF29153B), Color(0xFF171323)),
        lightTint = Color(0xFFA84CFF),
        borderColors = listOf(Color(0xFFD29AFF), Color(0xFF752BDB), Color(0xFFE8B5FF)),
        glowColor = Color(0xFFA84CFF),
        badgeTopLeft = "◆",
        badgeBottomRight = "◇",
        badgeColor = Color(0xFFE8B5FF),
        badgeSecondaryColor = Color(0xFFB98AFF)
    )
    "solar" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF3B2812), Color(0xFF241B16)),
        lightTint = Color(0xFFFFAE35),
        borderColors = listOf(Color(0xFFFFCF62), Color(0xFFFF9E23), Color(0xFFFFF5C2), Color(0xFFFFCF62)),
        glowColor = Color(0xFFFFAE35),
        badgeTopRight = "☀",
        badgeColor = Color(0xFFFFE69A)
    )
    "espinas" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF123326), Color(0xFF17241D)),
        lightTint = Color(0xFF26D879),
        borderColors = listOf(Color(0xFF55DC8B), Color(0xFF087D45), Color(0xFF7DFFAC)),
        glowColor = Color(0xFF26D879),
        badgeTopLeft = "❧",
        badgeColor = Color(0xFF7DFFAC)
    )
    "electrico" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF102D46), Color(0xFF151B32)),
        lightTint = Color(0xFF00CAFF),
        borderColors = listOf(Color(0xFF6BEAFF), Color(0xFF008CFF), Color(0xFFE8FFFF), Color(0xFF6BEAFF)),
        glowColor = Color(0xFF00CAFF),
        badgeTopRight = "ϟ",
        badgeColor = Color(0xFFE8FFFF)
    )
    "nova" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF351747), Color(0xFF1D1535)),
        lightTint = Color(0xFFD45AFF),
        borderColors = listOf(Color(0xFFF29AFF), Color(0xFF8D55FF), Color.White, Color(0xFFF29AFF)),
        glowColor = Color(0xFFD45AFF),
        badgeTopLeft = "✦",
        badgeBottomRight = "✧",
        badgeColor = Color.White,
        badgeSecondaryColor = Color(0xFFE9AAFF)
    )
    "ondas", "ondas2" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF0E2C36), Color(0xFF161D24)),
        lightTint = Color(0xFF22D3EE),
        borderColors = listOf(Color(0xFF06B6D4), Color(0xFF67E8F9), Color(0xFF06B6D4)),
        glowColor = Color(0xFF22D3EE),
        badgeTopRight = if (cleanFrame == "ondas2") "◎" else "〰",
        badgeColor = Color(0xFF67E8F9)
    )
    "corona" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF362712), Color(0xFF1F1914)),
        lightTint = Color(0xFFFBBF24),
        borderColors = listOf(Color(0xFFFBBF24), Color(0xFFFEF08A), Color(0xFFB45309)),
        glowColor = Color(0xFFFBBF24),
        badgeTopRight = "👑",
        badgeColor = Color(0xFFFEF08A)
    )
    "ciberpunk" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF2D1236), Color(0xFF102836)),
        lightTint = Color(0xFFFF00FF),
        borderColors = listOf(Color(0xFFFF00FF), Color(0xFF00FFFF), Color(0xFFFF00FF)),
        glowColor = Color(0xFF00FFFF),
        badgeTopRight = "◢ ⚡ ◣",
        badgeColor = Color(0xFF00FFFF)
    )
    "fuegohelado" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF33161B), Color(0xFF14243D)),
        lightTint = Color(0xFF3B82F6),
        borderColors = listOf(Color(0xFFEF4444), Color(0xFF93C5FD), Color(0xFF3B82F6)),
        glowColor = Color(0xFF60A5FA),
        badgeTopLeft = "✦",
        badgeBottomRight = "❄",
        badgeColor = Color(0xFFFCA5A5),
        badgeSecondaryColor = Color(0xFFBAE6FD)
    )
    "portal" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF27184A), Color(0xFF141129)),
        lightTint = Color(0xFF8B5CF6),
        borderColors = listOf(Color(0xFF8B5CF6), Color(0xFFD8B4FE), Color(0xFF4C1D95)),
        glowColor = Color(0xFF8B5CF6),
        badgeTopRight = "◎",
        badgeColor = Color(0xFFD8B4FE)
    )
    "orbita" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF0F263A), Color(0xFF151C28)),
        lightTint = Color(0xFF38BDF8),
        borderColors = listOf(Color(0xFF38BDF8), Color(0xFFE0F2FE), Color(0xFF0284C7)),
        glowColor = Color(0xFF38BDF8),
        badgeTopRight = "◉",
        badgeColor = Color(0xFFBAE6FD)
    )
    "runas" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF2C1742), Color(0xFF181426)),
        lightTint = Color(0xFFA855F7),
        borderColors = listOf(Color(0xFFA855F7), Color(0xFFE9D5FF), Color(0xFF7E22CE)),
        glowColor = Color(0xFFA855F7),
        badgeTopRight = "✦ · ✧",
        badgeColor = Color(0xFFE9D5FF)
    )
    "plasma" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF381A18), Color(0xFF231715)),
        lightTint = Color(0xFFF97316),
        borderColors = listOf(Color(0xFFFB7185), Color(0xFFF97316), Color(0xFFFBBF24)),
        glowColor = Color(0xFFF97316),
        badgeTopRight = "◈",
        badgeColor = Color(0xFFFBBF24)
    )
    "naturaleza" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF132E1E), Color(0xFF162019)),
        lightTint = Color(0xFF22C55E),
        borderColors = listOf(Color(0xFF4ADE80), Color(0xFF86EFAC), Color(0xFF16A34A)),
        glowColor = Color(0xFF22C55E),
        badgeTopRight = "❦",
        badgeColor = Color(0xFF86EFAC)
    )
    "cristal" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF142938), Color(0xFF1A222B)),
        lightTint = Color(0xFF7DD3FC),
        borderColors = listOf(Color(0xFFBAE6FD), Color.White, Color(0xFF7DD3FC)),
        glowColor = Color(0xFF7DD3FC),
        badgeTopRight = "❖",
        badgeColor = Color(0xFFE0F2FE)
    )
    "materia" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF221338), Color(0xFF15121F)),
        lightTint = Color(0xFF7C3AED),
        borderColors = listOf(Color(0xFFA78BFA), Color(0xFFFBBF24), Color(0xFF4C1D95)),
        glowColor = Color(0xFF7C3AED),
        badgeTopRight = "✦",
        badgeColor = Color(0xFFFBBF24)
    )
    "holografico" -> CommentBubbleTheme(
        darkBg = listOf(Color(0xFF241B34), Color(0xFF16242E)),
        lightTint = Color(0xFFF0ABFC),
        borderColors = listOf(Color(0xFFF0ABFC), Color(0xFF67E8F9), Color(0xFF86EFAC), Color(0xFFFDE68A)),
        glowColor = Color(0xFFC084FC),
        badgeTopRight = "◈",
        badgeColor = Color.White
    )
    else -> null
}

@Composable
fun FramedCommentBubble(
    activeFrame: String,
    isReply: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalNebulaColors.current
    val clean = activeFrame.removePrefix("frame-").lowercase()
    val theme = remember(clean) { commentBubbleTheme(clean) }

    if (theme == null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isReply) colors.surface else colors.surface2)
                .border(1.dp, colors.line, RoundedCornerShape(14.dp)),
            content = content
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "commentFrameAnim")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "commentPhase"
    )

    val tau = 2.0 * PI
    val pulse = 0.5f + 0.5f * sin(phase * tau * 3).toFloat()
    val isDarkBg = colors.bg.luminance() < 0.35f

    val bgBrush = remember(theme, isDarkBg, isReply) {
        if (isDarkBg) {
            Brush.linearGradient(theme.darkBg)
        } else {
            val tintAlpha = if (isReply) 0.11f else 0.16f
            Brush.linearGradient(
                listOf(
                    theme.lightTint.copy(alpha = tintAlpha),
                    colors.surface2
                )
            )
        }
    }

    val bubbleShape = if (clean == "liquido") {
        val c1 = (12f + 7f * pulse).dp
        val c2 = (19f - 7f * pulse).dp
        RoundedCornerShape(topStart = c1, topEnd = c2, bottomEnd = c1, bottomStart = c2)
    } else {
        RoundedCornerShape(14.dp)
    }

    val borderBrush = when (clean) {
        "holografico" -> {
            val shift = phase * 360f
            Brush.linearGradient(
                colors = theme.borderColors,
                start = Offset(cos(Math.toRadians(shift.toDouble())).toFloat() * 140f + 140f, 0f),
                end = Offset(sin(Math.toRadians(shift.toDouble())).toFloat() * 140f + 280f, 180f)
            )
        }
        "ciberpunk" -> {
            if (pulse > 0.5f) {
                Brush.linearGradient(listOf(Color(0xFFFF00FF), Color(0xFF00FFFF)))
            } else {
                Brush.linearGradient(listOf(Color(0xFF00FFFF), Color(0xFFFF00FF)))
            }
        }
        "electrico" -> {
            val flash = ((phase * 8f).toInt() % 2 == 0)
            Brush.linearGradient(
                if (flash) listOf(Color.White, Color(0xFF00CAFF), Color(0xFF6BEAFF))
                else listOf(Color(0xFF6BEAFF), Color(0xFF008CFF), Color(0xFF6BEAFF))
            )
        }
        else -> Brush.linearGradient(theme.borderColors)
    }

    val borderWidth = if (clean in setOf("liquido", "legendary", "mythic", "nova", "solar")) 1.5.dp else 1.15.dp
    val glowAlpha = 0.14f + 0.16f * pulse
    val hasTopOrnament = theme.badgeTopRight != null || theme.badgeTopLeft != null || theme.badgeTopCenter != null
    val hasBottomOrnament = theme.badgeBottomRight != null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                top = if (hasTopOrnament) 5.dp else 0.dp,
                bottom = if (hasBottomOrnament) 4.dp else 0.dp
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val cr = CornerRadius(15.dp.toPx(), 15.dp.toPx())
                    // Outer soft aura layers simulating box-shadow glow
                    drawRoundRect(
                        color = theme.glowColor.copy(alpha = glowAlpha * 0.45f),
                        topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                        size = Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        color = theme.glowColor.copy(alpha = glowAlpha),
                        topLeft = Offset(-1.2.dp.toPx(), -1.2.dp.toPx()),
                        size = Size(size.width + 2.4.dp.toPx(), size.height + 2.4.dp.toPx()),
                        cornerRadius = cr
                    )
                    if (clean == "liquido") {
                        val liquidCr = (14f + 6f * (1f - pulse)).dp.toPx()
                        drawRoundRect(
                            color = Color(0xFF8DF3FF).copy(alpha = 0.45f),
                            topLeft = Offset(-3.5.dp.toPx(), -3.5.dp.toPx()),
                            size = Size(size.width + 7.dp.toPx(), size.height + 7.dp.toPx()),
                            cornerRadius = CornerRadius(liquidCr, liquidCr),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
                .clip(bubbleShape)
                .background(bgBrush)
                .border(width = borderWidth, brush = borderBrush, shape = bubbleShape),
            content = content
        )

        // Top-left floating ornament
        if (theme.badgeTopLeft != null) {
            val bob = sin(phase * tau * 2).toFloat()
            Text(
                text = theme.badgeTopLeft,
                color = theme.badgeColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(
                        x = 12.dp,
                        y = when (clean) {
                            "fragmentos" -> (-10 + bob * -3f).dp
                            "espinas" -> (-11).dp
                            else -> (-10).dp
                        }
                    )
                    .graphicsLayer {
                        when (clean) {
                            "espinas" -> {
                                rotationZ = -8f + 22f * pulse
                                val s = 0.94f + 0.18f * pulse
                                scaleX = s
                                scaleY = s
                            }
                            "epic", "nova", "mythic" -> {
                                val s = 0.85f + 0.35f * pulse
                                scaleX = s
                                scaleY = s
                                rotationZ = phase * 360f
                            }
                            "fragmentos" -> {
                                rotationZ = bob * 20f
                            }
                        }
                    }
            )
        }

        // Top-center ornament (Alas)
        if (theme.badgeTopCenter != null) {
            Text(
                text = theme.badgeTopCenter,
                color = theme.badgeColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (4f + 4f * pulse).sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-10).dp)
                    .graphicsLayer { alpha = 0.68f + 0.32f * pulse }
            )
        }

        // Top-right floating ornament
        if (theme.badgeTopRight != null) {
            Text(
                text = theme.badgeTopRight,
                color = theme.badgeColor,
                fontSize = when (clean) {
                    "solar", "legendary", "corona" -> 16.sp
                    "electrico" -> 18.sp
                    else -> 13.sp
                },
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-12).dp, y = (-10).dp)
                    .graphicsLayer {
                        when (clean) {
                            "solar", "legendary" -> rotationZ = phase * 360f
                            "electrico" -> {
                                val flash = ((phase * 8f).toInt() % 2 == 0)
                                alpha = if (flash) 1f else 0.35f
                                val s = if (flash) 1.2f else 0.9f
                                scaleX = s
                                scaleY = s
                            }
                            "destellos", "rare" -> {
                                val s = 0.85f + 0.32f * pulse
                                scaleX = s
                                scaleY = s
                                alpha = 0.55f + 0.45f * pulse
                            }
                            else -> {
                                alpha = 0.72f + 0.28f * pulse
                            }
                        }
                    }
            )
        }

        // Bottom-right floating ornament
        if (theme.badgeBottomRight != null) {
            val bob = sin(phase * tau * 2 + 1.5).toFloat()
            Text(
                text = theme.badgeBottomRight,
                color = theme.badgeSecondaryColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(
                        x = (-14).dp,
                        y = if (clean == "fragmentos") (9 + bob * 3f).dp else 9.dp
                    )
                    .graphicsLayer {
                        if (clean == "fragmentos") {
                            rotationZ = bob * -22f
                        } else {
                            val s = 0.85f + 0.3f * (1f - pulse)
                            scaleX = s
                            scaleY = s
                            rotationZ = -phase * 360f
                        }
                    }
            )
        }
    }
}
