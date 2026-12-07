package com.nebula.reader.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun NebulaLoaderOverlay(
    message: String,
    subProgress: String? = null,
    progressFraction: Float? = null,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "nebulaLoader")
    val starRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "starSpin"
    )
    val markFloat by transition.animateFloat(
        initialValue = 0f,
        targetValue = -5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "markFloat"
    )
    val dot1 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot1"
    )
    val dot2 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, delayMillis = 160, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot2"
    )
    val dot3 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, delayMillis = 320, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot3"
    )
    val barSlide by transition.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "barSlide"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF221B12), Color(0xFF11100F)),
                    radius = 700f
                )
            )
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(280.dp)
        ) {
            Box(
                contentAlignment = Alignment.TopEnd,
                modifier = Modifier.graphicsLayer { translationY = markFloat }
            ) {
                Text(
                    text = "N",
                    color = Color(0xFFD6A04B),
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 84.sp,
                    modifier = Modifier.padding(end = 18.dp)
                )
                Text(
                    text = "✦",
                    color = Color(0xFFEDBD69),
                    fontSize = 21.sp,
                    modifier = Modifier
                        .offset(y = 6.dp)
                        .graphicsLayer { rotationZ = starRotation }
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(dot1, dot2, dot3).forEach { alpha ->
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .graphicsLayer {
                                this.alpha = alpha
                                val s = 0.75f + (alpha - 0.45f) * 0.7f
                                scaleX = s
                                scaleY = s
                            }
                            .clip(CircleShape)
                            .background(Color(0xFFD19A45))
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "NÉBULA",
                color = Color(0xFFE8B45F),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = message,
                color = Color(0xFFB9B0A4),
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )

            if (!subProgress.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subProgress,
                    color = Color(0xFFE7B96F),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .width(160.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0x2CD6A04B))
            ) {
                if (progressFraction != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0.05f, 1f))
                            .height(3.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFD6A04B))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.38f)
                            .height(3.dp)
                            .graphicsLayer { translationX = barSlide * 160.dp.toPx() }
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFFD6A04B))
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "Un universo por descubrir",
                color = Color(0xFF71695F),
                fontSize = 10.sp,
                letterSpacing = 1.sp
            )
        }
    }
}
