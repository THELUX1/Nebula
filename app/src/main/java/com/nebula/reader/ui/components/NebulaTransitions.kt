package com.nebula.reader.ui.components

import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nebula.reader.data.MainTab
import com.nebula.reader.data.NavDestination
import com.nebula.reader.ui.theme.LocalNebulaColors

private val FluidEnterEasing = CubicBezierEasing(0.18f, 0.88f, 0.24f, 1.0f)
private val FluidExitEasing = CubicBezierEasing(0.32f, 0.72f, 0.0f, 1.0f)

private val TabOrder = listOf(
    MainTab.HOME,
    MainTab.CATALOG,
    MainTab.RANKING,
    MainTab.CHAPTERS,
    MainTab.PROFILE
)

private data class NavBarEntry(
    val tab: MainTab,
    val icon: String,
    val label: String
)

private val NebulaNavEntries = listOf(
    NavBarEntry(MainTab.HOME, "⌂", "Inicio"),
    NavBarEntry(MainTab.CATALOG, "✦", "Series"),
    NavBarEntry(MainTab.RANKING, "☆", "Rankings"),
    NavBarEntry(MainTab.CHAPTERS, "☰", "Capítulos"),
    NavBarEntry(MainTab.PROFILE, "☻", "Perfil")
)

private fun readReducedMotionSetting(context: android.content.Context): Boolean {
    return runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale <= 0.01f
    }.getOrDefault(false)
}

/**
 * Tracks Android's system "Remove animations" / animator duration scale accessibility setting
 * so all navigation and tab-bar transitions snap instantly when reduced motion is preferred.
 */
@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    var reduced by remember(context) { mutableStateOf(readReducedMotionSetting(context)) }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readReducedMotionSetting(context)
            }
        }
        runCatching {
            resolver.registerContentObserver(uri, false, observer)
        }
        onDispose {
            runCatching {
                resolver.unregisterContentObserver(observer)
            }
        }
    }
    return reduced
}

private fun NavDestination.depthRank(): Int = when (this) {
    is NavDestination.Tab -> 0
    is NavDestination.Genre -> 1
    NavDestination.History -> 1
    is NavDestination.Detail -> 2
    is NavDestination.PublicProfile -> 2
    is NavDestination.Reader -> 3
}

/**
 * GPU-friendly Fluid Zoom / Hero Transition inspired by iOS app switching:
 * - Combines subtle scale zoom, progressive opacity, vertical lift, and directional depth.
 * - Uses only transformation & alpha layers (no layout recalculation during animation).
 * - Immediately falls back to no-motion when reduced motion is enabled.
 */
fun AnimatedContentTransitionScope<NavDestination>.nebulaFluidTransitionSpec(
    reduceMotion: Boolean
): ContentTransform {
    if (reduceMotion) {
        return (EnterTransition.None togetherWith ExitTransition.None)
            .using(SizeTransform(clip = false))
    }

    val from = initialState
    val to = targetState

    val springOffset = spring<IntOffset>(
        dampingRatio = 0.86f,
        stiffness = 380f
    )
    val springScale = spring<Float>(
        dampingRatio = 0.84f,
        stiffness = 360f
    )

    val transform = if (from is NavDestination.Tab && to is NavDestination.Tab) {
        val fromIdx = TabOrder.indexOf(from.tab)
        val toIdx = TabOrder.indexOf(to.tab)
        val dir = if (toIdx >= fromIdx) 1 else -1

        val enter = fadeIn(
            animationSpec = tween(durationMillis = 270, delayMillis = 25, easing = FluidEnterEasing)
        ) + scaleIn(
            initialScale = 0.94f,
            transformOrigin = TransformOrigin.Center,
            animationSpec = springScale
        ) + slideInVertically(
            animationSpec = springOffset,
            initialOffsetY = { fullH -> (fullH * 0.032f).toInt() }
        ) + slideInHorizontally(
            animationSpec = springOffset,
            initialOffsetX = { fullW -> dir * (fullW * 0.04f).toInt() }
        )

        val exit = fadeOut(
            animationSpec = tween(durationMillis = 190, easing = FluidExitEasing)
        ) + scaleOut(
            targetScale = 0.93f,
            transformOrigin = TransformOrigin.Center,
            animationSpec = tween(durationMillis = 230, easing = FluidExitEasing)
        ) + slideOutVertically(
            animationSpec = tween(durationMillis = 220, easing = FluidExitEasing),
            targetOffsetY = { fullH -> -(fullH * 0.02f).toInt() }
        ) + slideOutHorizontally(
            animationSpec = tween(durationMillis = 220, easing = FluidExitEasing),
            targetOffsetX = { fullW -> -dir * (fullW * 0.03f).toInt() }
        )

        enter.togetherWith(exit)
    } else if (to.depthRank() >= from.depthRank()) {
        // Forward / Push fluid zoom emergence
        val enter = fadeIn(
            animationSpec = tween(durationMillis = 280, delayMillis = 20, easing = FluidEnterEasing)
        ) + scaleIn(
            initialScale = 0.94f,
            transformOrigin = TransformOrigin.Center,
            animationSpec = springScale
        ) + slideInVertically(
            animationSpec = springOffset,
            initialOffsetY = { fullH -> (fullH * 0.042f).toInt() }
        )

        val exit = fadeOut(
            animationSpec = tween(durationMillis = 180, easing = FluidExitEasing)
        ) + scaleOut(
            targetScale = 0.95f,
            transformOrigin = TransformOrigin.Center,
            animationSpec = tween(durationMillis = 240, easing = FluidExitEasing)
        )

        enter.togetherWith(exit)
    } else {
        // Back / Pop fluid return from depth
        val enter = fadeIn(
            animationSpec = tween(durationMillis = 250, easing = FluidEnterEasing)
        ) + scaleIn(
            initialScale = 0.95f,
            transformOrigin = TransformOrigin.Center,
            animationSpec = springScale
        )

        val exit = fadeOut(
            animationSpec = tween(durationMillis = 175, easing = FluidExitEasing)
        ) + scaleOut(
            targetScale = 0.935f,
            transformOrigin = TransformOrigin.Center,
            animationSpec = tween(durationMillis = 220, easing = FluidExitEasing)
        ) + slideOutVertically(
            animationSpec = tween(durationMillis = 220, easing = FluidExitEasing),
            targetOffsetY = { fullH -> (fullH * 0.035f).toInt() }
        )

        enter.togetherWith(exit)
    }

    return transform.using(SizeTransform(clip = true)).apply {
        targetContentZIndex = if (to.depthRank() >= from.depthRank()) 1f else 0f
    }
}

/**
 * Docked glass bottom navigation bar preserving Nébula's exact visual identity while adding:
 * - A fluid spring-driven sliding golden selection indicator.
 * - Gentle spring icon scale & lift on selection + tactile press compression.
 * - Smooth color/state transitions on icons and text labels.
 */
@Composable
fun NebulaBottomNavBar(
    activeTab: MainTab?,
    reduceMotion: Boolean,
    onSelectTab: (MainTab) -> Unit,
    backdropLayer: GraphicsLayer? = null,
    backdropOriginInRoot: Offset = Offset.Zero,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    val density = LocalDensity.current
    val supportsNativeBlur = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
    val blurRadiusPx = with(density) { 24.dp.toPx() }
    val blurEffect = remember(supportsNativeBlur, blurRadiusPx) {
        if (supportsNativeBlur) {
            BlurEffect(
                radiusX = blurRadiusPx,
                radiusY = blurRadiusPx,
                edgeTreatment = TileMode.Mirror
            )
        } else {
            null
        }
    }
    var capsuleOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    val capsuleShape = RoundedCornerShape(32.dp)
    val glassTint = if (supportsNativeBlur && backdropLayer != null) {
        colors.surface.copy(alpha = 0.50f)
    } else {
        colors.surface.copy(alpha = 0.84f)
    }
    val glassSheen = remember {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.09f),
                Color.Transparent,
                Color.Black.copy(alpha = 0.08f)
            )
        )
    }
    val rimBorder = remember(colors.line) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.22f),
                colors.line.copy(alpha = 0.52f)
            )
        )
    }

    val selectedIndex = activeTab?.let { TabOrder.indexOf(it).takeIf { i -> i >= 0 } }
    var lastStableIndex by remember { mutableIntStateOf(0) }
    if (selectedIndex != null) {
        lastStableIndex = selectedIndex
    }

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (selectedIndex != null) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 220, easing = FluidEnterEasing),
        label = "navIndicatorAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .onGloballyPositioned { coords ->
                    capsuleOriginInRoot = coords.positionInRoot()
                }
                .clip(capsuleShape)
                .border(1.dp, rimBorder, capsuleShape)
        ) {
            // Real GPU backdrop blur sampled directly from the scrolling content behind the capsule
            if (supportsNativeBlur && backdropLayer != null && blurEffect != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            renderEffect = blurEffect
                        }
                        .drawBehind {
                            if (backdropLayer.size.width > 0 && backdropLayer.size.height > 0) {
                                translate(
                                    left = backdropOriginInRoot.x - capsuleOriginInRoot.x,
                                    top = backdropOriginInRoot.y - capsuleOriginInRoot.y
                                ) {
                                    drawLayer(backdropLayer)
                                }
                            }
                        }
                )
            }

            // Frosted translucent tint + subtle specular sheen for crisp iOS-like glass depth
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(glassTint)
                    .background(glassSheen)
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp)
            ) {
                val tabCount = NebulaNavEntries.size
                val slotWidth = maxWidth / tabCount
                val indicatorOffsetDp by animateDpAsState(
                    targetValue = slotWidth * lastStableIndex,
                    animationSpec = if (reduceMotion) {
                        snap()
                    } else {
                        spring(
                            dampingRatio = 0.78f,
                            stiffness = 420f
                        )
                    },
                    label = "navIndicatorOffset"
                )
                val indicatorOffsetPx = with(density) { indicatorOffsetDp.toPx() }

                // Sliding golden translucent highlight pill nested inside the rounded capsule
                Box(
                    modifier = Modifier
                        .width(slotWidth)
                        .height(52.dp)
                        .align(Alignment.CenterStart)
                        .graphicsLayer {
                            translationX = indicatorOffsetPx
                            alpha = indicatorAlpha
                        }
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.gold.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .width(18.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.gold2)
                    )
                }

                // Foreground interactive tab slots with generous height & crisp unclipped labels
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val baseTextStyle = LocalTextStyle.current.copy(
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    )
                    NebulaNavEntries.forEach { entry ->
                        val selected = activeTab == entry.tab
                        val interactionSource = remember { MutableInteractionSource() }
                        val pressed by interactionSource.collectIsPressedAsState()

                        val iconScale by animateFloatAsState(
                            targetValue = when {
                                pressed -> 0.90f
                                selected -> 1.14f
                                else -> 1.0f
                            },
                            animationSpec = if (reduceMotion) {
                                snap()
                            } else {
                                spring(
                                    dampingRatio = if (pressed) 0.9f else Spring.DampingRatioMediumBouncy,
                                    stiffness = if (pressed) 700f else Spring.StiffnessMedium
                                )
                            },
                            label = "navIconScale"
                        )

                        val iconLiftPx by animateFloatAsState(
                            targetValue = if (selected) with(density) { (-1).dp.toPx() } else 0f,
                            animationSpec = if (reduceMotion) {
                                snap()
                            } else {
                                spring(
                                    dampingRatio = 0.8f,
                                    stiffness = 420f
                                )
                            },
                            label = "navIconLift"
                        )

                        val labelScale by animateFloatAsState(
                            targetValue = if (selected) 1.03f else 1.0f,
                            animationSpec = if (reduceMotion) snap() else tween(220, easing = FluidEnterEasing),
                            label = "navLabelScale"
                        )

                        val itemColor by animateColorAsState(
                            targetValue = if (selected) colors.gold2 else colors.muted,
                            animationSpec = if (reduceMotion) snap() else tween(220, easing = FluidEnterEasing),
                            label = "navItemColor"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(26.dp))
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = { onSelectTab(entry.tab) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(top = 6.dp, bottom = 2.dp)
                            ) {
                                Text(
                                    text = entry.icon,
                                    color = itemColor,
                                    fontSize = 18.sp,
                                    lineHeight = 19.sp,
                                    style = baseTextStyle,
                                    modifier = Modifier.graphicsLayer {
                                        translationY = iconLiftPx
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = entry.label,
                                    color = itemColor,
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    style = baseTextStyle,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = labelScale
                                        scaleY = labelScale
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
