package com.nebula.reader.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.nebula.reader.NebulaConfig
import com.nebula.reader.data.MainTab
import com.nebula.reader.data.SeenWorkUpdate
import com.nebula.reader.data.Work
import com.nebula.reader.data.sortedForGenre
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.components.NebulaLoaderOverlay
import com.nebula.reader.ui.components.WorkStatusBadge
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val RECENT_UPDATE_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L

fun Work.hasRecentChapterUpdate(
    nowMillis: Long = System.currentTimeMillis(),
    readChapters: Map<String, Int> = emptyMap(),
    recentIds: Set<String> = emptySet(),
    seenUpdates: Map<String, SeenWorkUpdate> = emptyMap()
): Boolean {
    if (isFinished) return false
    val seen = seenUpdates[id]
    if (seen != null) {
        val hasNewerChapter = chaptersCount > seen.chaptersCount
        val hasNewerTimestamp = lastChapterUpdateMillis > 0L && lastChapterUpdateMillis > seen.lastUpdateMillis
        return hasNewerChapter || hasNewerTimestamp
    }
    val recentTimestamp = lastChapterUpdateMillis > 0L &&
        (nowMillis - lastChapterUpdateMillis) in 0L..RECENT_UPDATE_WINDOW_MS
    val unreadNewChapter = (readChapters[id] ?: 0) in 1 until chaptersCount
    val inTopRecent = id in recentIds && lastChapterUpdateMillis > 0L
    return recentTimestamp || unreadNewChapter || inTopRecent
}

@Composable
fun UpdateTagBadge(
    label: String = "NUEVO CAP.",
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xE014110D),
        border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.72f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = colors.gold2,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ScrollRevealSection(
    sectionId: String,
    revealedSections: MutableSet<String>,
    content: @Composable () -> Unit
) {
    val alreadyRevealed = remember(sectionId) { revealedSections.contains(sectionId) }
    val progress = remember(sectionId) { Animatable(if (alreadyRevealed) 1f else 0f) }
    val slideOffsetPx = with(LocalDensity.current) { 22.dp.toPx() }

    LaunchedEffect(sectionId) {
        if (!alreadyRevealed) {
            revealedSections.add(sectionId)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
            )
        }
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val t = progress.value
            alpha = t
            translationY = (1f - t) * slideOffsetPx
            val sc = 0.975f + 0.025f * t
            scaleX = sc
            scaleY = sc
        }
    ) {
        content()
    }
}

val LocalNetworkRecoveryVersion = compositionLocalOf { 0 }

@Composable
fun WorkCoverImage(
    coverId: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    targetWidthPx: Int = 360,
    targetHeightPx: Int = 500
) {
    val colors = LocalNebulaColors.current
    val context = LocalContext.current
    val networkRecoveryVersion = LocalNetworkRecoveryVersion.current
    var retryCount by remember(coverId) { mutableIntStateOf(0) }
    var imageLoaded by remember(coverId) { mutableStateOf(false) }

    LaunchedEffect(networkRecoveryVersion) {
        if (networkRecoveryVersion > 0 && !imageLoaded && coverId.isNotBlank()) {
            retryCount++
        }
    }

    val request = remember(coverId, targetWidthPx, targetHeightPx, retryCount) {
        if (coverId.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(NebulaConfig.workerImageUrl(coverId))
                .size(targetWidthPx, targetHeightPx)
                .precision(Precision.INEXACT)
                .memoryCacheKey("cover_${coverId}_${targetWidthPx}x$targetHeightPx")
                .diskCacheKey("cover_$coverId")
                .setParameter("retry", retryCount, memoryCacheKey = null)
                .crossfade(140)
                .build()
        }
    }
    Box(
        modifier = modifier.background(colors.surface2),
        contentAlignment = Alignment.Center
    ) {
        if (!imageLoaded) {
            Text(
                text = "N",
                color = colors.gold.copy(alpha = 0.25f),
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp
            )
        }
        if (request != null) {
            var shouldScheduleRetry by remember(coverId) { mutableStateOf(false) }
            LaunchedEffect(shouldScheduleRetry, retryCount) {
                if (shouldScheduleRetry && retryCount < 2) {
                    delay(500L * (retryCount + 1))
                    shouldScheduleRetry = false
                    retryCount++
                }
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onSuccess = {
                    imageLoaded = true
                    shouldScheduleRetry = false
                },
                onError = {
                    if (retryCount < 2) {
                        shouldScheduleRetry = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun HomeScreen(
    state: NebulaUiState,
    sortedGenres: List<String>,
    onOpenSeries: (String) -> Unit,
    onContinueReading: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onNavigateTab: (MainTab) -> Unit
) {
    val colors = LocalNebulaColors.current
    val works = state.works

    if (state.isLoadingHome && works.isEmpty()) {
        NebulaLoaderOverlay(
            message = "Preparando tu biblioteca…"
        )
        return
    }

    if (works.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("BIENVENIDO", color = colors.gold2, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "La biblioteca está vacía.",
                    color = colors.text,
                    fontFamily = FontFamily.Serif,
                    fontSize = 28.sp
                )
                Spacer(Modifier.height(6.dp))
                Text("Agrega obras desde el panel de administración.", color = colors.muted, fontSize = 12.sp)
            }
        }
        return
    }

    val nowMillis = remember(works.size) { System.currentTimeMillis() }
    val continueWorks = remember(state.history, works) {
        state.history.mapNotNull { id -> works.find { it.id == id } }.take(8)
    }
    val picks = remember(works) { works.sortedByDescending { it.rating }.take(7) }
    val recentUpdates = remember(works) {
        works.filter { !it.isFinished }
            .sortedByDescending { it.lastChapterUpdateMillis }
            .take(8)
    }
    val topRecentIds = remember(recentUpdates) {
        recentUpdates.take(4).filter { it.lastChapterUpdateMillis > 0L }.map { it.id }.toSet()
    }
    val heroWorks = remember(works, picks) {
        val featured = works.filter { it.featured }.sortedByDescending { it.featuredAtMillis }
        (featured.ifEmpty { picks }).take(4)
    }
    val topGenreCarousels = remember(sortedGenres, works) {
        sortedGenres.take(4).mapNotNull { genre ->
            val items = works
                .filter { w -> w.genres.any { it.equals(genre, ignoreCase = true) } }
                .sortedForGenre()
                .take(6)
            if (items.isNotEmpty()) genre to items else null
        }
    }

    val revealedSections = rememberSaveable(
        saver = listSaver<MutableSet<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableSet() }
        )
    ) { mutableSetOf() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp)
    ) {
        item(key = "welcome", contentType = "welcome") {
            ScrollRevealSection("welcome", revealedSections) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TU PRÓXIMA HISTORIA COMIENZA AQUÍ",
                            color = colors.gold2,
                            fontSize = 9.sp,
                            letterSpacing = 2.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = buildAnnotatedString {
                                append("Un universo\n")
                                withStyle(SpanStyle(color = colors.gold2, fontStyle = FontStyle.Italic)) {
                                    append("por descubrir.")
                                }
                            },
                            color = colors.text,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 34.sp,
                            lineHeight = 36.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Manga, manhwa, manhua y webtoons en un solo lugar.",
                            color = colors.muted,
                            fontSize = 11.sp
                        )
                    }
                    Box(contentAlignment = Alignment.TopEnd) {
                        Text(
                            text = "N",
                            color = colors.text.copy(alpha = 0.05f),
                            fontSize = 94.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "✦",
                            color = colors.gold.copy(alpha = 0.55f),
                            fontSize = 22.sp,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
            }
        }

        if (heroWorks.isNotEmpty()) {
            item(key = "hero_carousel", contentType = "hero") {
                ScrollRevealSection("hero_carousel", revealedSections) {
                    val pagerState = rememberPagerState(pageCount = { heroWorks.size })
                    val scope = rememberCoroutineScope()

                    LaunchedEffect(heroWorks.size, pagerState.isScrollInProgress) {
                        if (heroWorks.size > 1 && !pagerState.isScrollInProgress) {
                            delay(5500L)
                            val next = (pagerState.currentPage + 1) % heroWorks.size
                            pagerState.animateScrollToPage(
                                page = next,
                                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
                            )
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            pageSpacing = 12.dp,
                            beyondViewportPageCount = 1
                        ) { index ->
                            val work = heroWorks[index]
                            val pageOffset = (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
                            val absOffset = abs(pageOffset).coerceIn(0f, 1f)
                            val focus = 1f - absOffset
                            val cardAlpha = (0.35f + 0.65f * focus).coerceIn(0.35f, 1f)
                            val cardScale = 0.93f + 0.07f * focus
                            val imageScale = if (pageOffset <= 0f) {
                                // Incoming slide gently zooms in toward full clarity
                                0.94f + 0.08f * focus
                            } else {
                                // Outgoing slide settles softly while fading
                                0.96f + 0.04f * focus
                            }
                            val textAlpha = ((focus - 0.18f) / 0.82f).coerceIn(0f, 1f)

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(308.dp)
                                    .graphicsLayer {
                                        alpha = cardAlpha
                                        scaleX = cardScale
                                        scaleY = cardScale
                                        translationX = pageOffset * 22f
                                    }
                                    .clip(
                                        RoundedCornerShape(
                                            topStart = 10.dp,
                                            topEnd = 28.dp,
                                            bottomEnd = 10.dp,
                                            bottomStart = 28.dp
                                        )
                                    )
                                    .clickable { onOpenSeries(work.id) }
                            ) {
                                WorkCoverImage(
                                    coverId = work.cover,
                                    contentDescription = work.title,
                                    targetWidthPx = 900,
                                    targetHeightPx = 640,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = imageScale
                                            scaleY = imageScale
                                            translationX = -pageOffset * 34f
                                        }
                                )
                                // Multi-stop editorial dark scrim for reliable contrast over bright art
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colorStops = arrayOf(
                                                    0.00f to Color(0x9C080706),
                                                    0.26f to Color(0x47080706),
                                                    0.52f to Color(0xAA080706),
                                                    0.76f to Color(0xEA080706),
                                                    1.00f to Color(0xFA080706)
                                                )
                                            )
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                colorStops = arrayOf(
                                                    0.0f to Color(0x94080706),
                                                    0.6f to Color(0x30080706),
                                                    1.0f to Color.Transparent
                                                )
                                            )
                                        )
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(14.dp)
                                        .graphicsLayer {
                                            alpha = textAlpha
                                            translationY = -(1f - focus) * 14f
                                        }
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = Color(0xD917130D),
                                        border = BorderStroke(1.dp, Color(0x55E3B76A))
                                    ) {
                                        Text(
                                            text = "✦ SELECCIÓN DE NÉBULA",
                                            color = colors.gold2,
                                            fontSize = 9.sp,
                                            letterSpacing = 1.6.sp,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                    if (work.status.isNotBlank()) {
                                        WorkStatusBadge(
                                            status = work.status,
                                            compact = true,
                                            onDarkSurface = true
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 18.dp, end = 66.dp, bottom = 18.dp)
                                        .graphicsLayer {
                                            alpha = textAlpha
                                            translationY = (1f - focus) * 24f
                                            translationX = -pageOffset * 28f
                                        }
                                ) {
                                    Text(
                                        text = "RECOMENDACIÓN DESTACADA",
                                        color = colors.gold2,
                                        fontSize = 8.sp,
                                        letterSpacing = 1.8.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = work.title,
                                        style = TextStyle(
                                            color = Color(0xFFF5EFE6),
                                            fontFamily = FontFamily.Serif,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 24.sp,
                                            lineHeight = 27.sp,
                                            shadow = Shadow(
                                                color = Color(0xD9000000),
                                                offset = Offset(0f, 2f),
                                                blurRadius = 10f
                                            )
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (work.synopsis.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = work.synopsis,
                                            style = TextStyle(
                                                color = Color(0xFFE7DFD3),
                                                fontSize = 11.sp,
                                                lineHeight = 15.sp,
                                                shadow = Shadow(
                                                    color = Color(0xCC000000),
                                                    offset = Offset(0f, 1f),
                                                    blurRadius = 6f
                                                )
                                            ),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = { onOpenSeries(work.id) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.gold,
                                            contentColor = Color(0xFF17110A)
                                        ),
                                        shape = RoundedCornerShape(24.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Text("Descubrir serie ↗", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text(
                                    text = "${(index + 1).toString().padStart(2, '0')} / ${heroWorks.size.toString().padStart(2, '0')}",
                                    color = colors.gold2,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(16.dp)
                                        .graphicsLayer { alpha = textAlpha }
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = colors.surface.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, colors.line.copy(alpha = 0.7f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    repeat(heroWorks.size) { i ->
                                        val selected = pagerState.currentPage == i
                                        val pillWidth by animateDpAsState(
                                            targetValue = if (selected) 26.dp else 7.dp,
                                            animationSpec = spring(
                                                dampingRatio = 0.7f,
                                                stiffness = Spring.StiffnessMediumLow
                                            ),
                                            label = "heroIndicatorWidth"
                                        )
                                        val pillHeight by animateDpAsState(
                                            targetValue = if (selected) 7.dp else 6.dp,
                                            animationSpec = tween(260),
                                            label = "heroIndicatorHeight"
                                        )
                                        val pillColor by animateColorAsState(
                                            targetValue = if (selected) colors.gold2 else colors.muted.copy(alpha = 0.35f),
                                            animationSpec = tween(280),
                                            label = "heroIndicatorColor"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .height(pillHeight)
                                                .width(pillWidth)
                                                .clip(CircleShape)
                                                .background(pillColor)
                                                .clickable {
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(
                                                            page = i,
                                                            animationSpec = tween(
                                                                durationMillis = 620,
                                                                easing = FastOutSlowInEasing
                                                            )
                                                        )
                                                    }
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

        item(key = "continue", contentType = "continue") {
            ScrollRevealSection("continue", revealedSections) {
                Column {
                    SectionHeader(
                        eyebrow = "RETOMA DONDE LO DEJASTE",
                        title = "Continuar leyendo",
                        actionLabel = "Ver historial ↗",
                        onAction = onOpenHistory
                    )
                    if (continueWorks.isEmpty()) {
                        Text(
                            text = "Cuando empieces a leer una serie, aparecerá aquí automáticamente.",
                            color = colors.muted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(continueWorks, key = { it.id }, contentType = { "continue_card" }) { work ->
                                val prog = state.readProgress[work.id]
                                val currentChap = (prog?.chapterNumber ?: state.readChapters[work.id] ?: 1).coerceAtLeast(1)
                                val capText = if (prog != null && prog.chapterNumber > 0) {
                                    "Cap. ${prog.chapterNumber}${if (prog.pageIndex > 0) " · p.${prog.pageIndex + 1}" else ""}"
                                } else {
                                    "Cap. $currentChap"
                                }
                                val totalChapters = work.chaptersCount.coerceAtLeast(currentChap).coerceAtLeast(1)
                                val chapterFrac = (prog?.scrollRatio?.toFloat() ?: 0f).coerceIn(0f, 1f)
                                val rawProgress = if (totalChapters == 1 && chapterFrac > 0f) {
                                    chapterFrac.coerceIn(0.06f, 1f)
                                } else {
                                    (((currentChap - 1) + chapterFrac) / totalChapters.toFloat()).coerceIn(0.06f, 1f)
                                }
                                val animatedProgress by animateFloatAsState(
                                    targetValue = rawProgress,
                                    animationSpec = tween(550, easing = FastOutSlowInEasing),
                                    label = "continueProgress"
                                )
                                val progressPct = (rawProgress * 100f).toInt().coerceIn(1, 100)
                                val hasUpdate = work.hasRecentChapterUpdate(nowMillis, state.readChapters, topRecentIds, state.seenWorkUpdates)

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = colors.surface,
                                    border = BorderStroke(1.dp, colors.line),
                                    modifier = Modifier
                                        .width(282.dp)
                                        .height(128.dp)
                                        .clickable { onOpenSeries(work.id) }
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(11.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box {
                                                WorkCoverImage(
                                                    coverId = work.cover,
                                                    contentDescription = work.title,
                                                    targetWidthPx = 220,
                                                    targetHeightPx = 300,
                                                    modifier = Modifier
                                                        .width(62.dp)
                                                        .height(86.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                )
                                                if (hasUpdate) {
                                                    UpdateTagBadge(
                                                        label = "ACT.",
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(4.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight(),
                                                verticalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column {
                                                    Text(
                                                        text = work.title,
                                                        color = colors.text,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 13.sp,
                                                        lineHeight = 16.sp,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Spacer(Modifier.height(3.dp))
                                                    Text(
                                                        text = "$capText · ${work.type}",
                                                        color = colors.muted,
                                                        fontSize = 10.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(16.dp),
                                                        color = Color.Transparent,
                                                        border = BorderStroke(1.dp, colors.line),
                                                        modifier = Modifier.clickable { onContinueReading(work.id) }
                                                    ) {
                                                        Text(
                                                            text = "Continuar →",
                                                            color = colors.gold2,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = "$progressPct%",
                                                        color = colors.gold2,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(7.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(CircleShape)
                                                .background(colors.surface2)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .fillMaxWidth(animatedProgress)
                                                    .clip(CircleShape)
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            listOf(colors.gold, colors.gold2)
                                                        )
                                                    )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (sortedGenres.isNotEmpty()) {
            item(key = "genres", contentType = "genres") {
                ScrollRevealSection("genres", revealedSections) {
                    Column {
                        SectionHeader(
                            eyebrow = "ENCUENTRA TU ESTILO",
                            title = "Explorar géneros",
                            actionLabel = null,
                            onAction = {}
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(sortedGenres, key = { it }, contentType = { "genre_pill" }) { genre ->
                                val icon = NebulaConfig.GENRE_ICONS[genre] ?: "✦"
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surface,
                                    border = BorderStroke(1.dp, colors.line),
                                    modifier = Modifier.clickable { onOpenGenre(genre) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(icon, color = colors.gold2, fontSize = 18.sp)
                                        Spacer(Modifier.width(8.dp))
                                        Text(genre, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        Spacer(Modifier.width(10.dp))
                                        Text("↗", color = colors.muted, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "popular", contentType = "popular") {
            ScrollRevealSection("popular", revealedSections) {
                Column {
                    SectionHeader(
                        eyebrow = "LO MÁS LEÍDO",
                        title = "Populares ahora",
                        actionLabel = "Ranking completo ↗",
                        onAction = { onNavigateTab(MainTab.RANKING) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(picks, key = { _, w -> "pop_${w.id}" }, contentType = { _, _ -> "pop_card" }) { idx, work ->
                            val hasUpdate = work.hasRecentChapterUpdate(nowMillis, state.readChapters, topRecentIds, state.seenWorkUpdates)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.line),
                                modifier = Modifier
                                    .width(244.dp)
                                    .height(106.dp)
                                    .clickable { onOpenSeries(work.id) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = (idx + 1).toString().padStart(2, '0'),
                                        color = colors.gold,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                    Box {
                                        WorkCoverImage(
                                            coverId = work.cover,
                                            contentDescription = work.title,
                                            targetWidthPx = 220,
                                            targetHeightPx = 300,
                                            modifier = Modifier
                                                .width(58.dp)
                                                .height(82.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        if (hasUpdate) {
                                            UpdateTagBadge(
                                                label = "ACT.",
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(3.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(
                                                text = "★ ${work.avgRatingLabel} · ${work.type}",
                                                color = colors.gold2,
                                                fontSize = 9.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = work.title,
                                                color = colors.text,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                lineHeight = 16.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (work.status.isNotBlank()) {
                                                WorkStatusBadge(
                                                    status = work.status,
                                                    compact = true
                                                )
                                            }
                                            Text(
                                                text = work.genres.take(1).joinToString(""),
                                                color = colors.muted,
                                                fontSize = 9.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (recentUpdates.isNotEmpty()) {
            item(key = "updates", contentType = "updates") {
                ScrollRevealSection("updates", revealedSections) {
                Column {
                    SectionHeader(
                        eyebrow = "ACTUALIZACIONES",
                        title = "Nuevos capítulos",
                        actionLabel = "Ver todos ↗",
                        onAction = { onNavigateTab(MainTab.CHAPTERS) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(recentUpdates, key = { _, w -> "upd_${w.id}" }, contentType = { _, _ -> "upd_card" }) { idx, work ->
                            val hasUpdate = work.hasRecentChapterUpdate(nowMillis, state.readChapters, topRecentIds, state.seenWorkUpdates)
                            Surface(
                                shape = RoundedCornerShape(15.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.line),
                                modifier = Modifier
                                    .width(278.dp)
                                    .height(106.dp)
                                    .clickable { onOpenSeries(work.id) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box {
                                        WorkCoverImage(
                                            coverId = work.cover,
                                            contentDescription = work.title,
                                            targetWidthPx = 220,
                                            targetHeightPx = 300,
                                            modifier = Modifier
                                                .width(62.dp)
                                                .height(84.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        if (hasUpdate) {
                                            UpdateTagBadge(
                                                label = if (idx < 3) "NUEVO" else "ACT.",
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(3.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(
                                                text = if (hasUpdate) "NUEVO CAPÍTULO" else "CAPÍTULO RECIENTE",
                                                color = if (hasUpdate) colors.gold2 else colors.muted,
                                                fontSize = 8.sp,
                                                letterSpacing = 1.4.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = work.title,
                                                color = colors.text,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                lineHeight = 15.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = "Cap. ${work.chaptersCount.coerceAtLeast(1)}",
                                                color = colors.gold2,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = when {
                                                    idx == 0 -> "Recién actualizado"
                                                    idx < 3 -> "Hace poco"
                                                    else -> "Reciente"
                                                },
                                                color = colors.muted,
                                                fontSize = 9.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Text("↗", color = colors.gold, fontSize = 15.sp, modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        items(topGenreCarousels, key = { (g, _) -> "genre_sec_$g" }, contentType = { "genre_sec" }) { (genre, genreWorks) ->
            ScrollRevealSection("genre_$genre", revealedSections) {
                Column {
                    SectionHeader(
                        eyebrow = "EXPLORAR POR GÉNERO",
                        title = genre,
                        actionLabel = "Ver género ↗",
                        onAction = { onOpenGenre(genre) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(genreWorks, key = { "${genre}_${it.id}" }, contentType = { "genre_card" }) { work ->
                            val hasUpdate = work.hasRecentChapterUpdate(nowMillis, state.readChapters, topRecentIds, state.seenWorkUpdates)
                            Column(
                                modifier = Modifier
                                    .width(132.dp)
                                    .clickable { onOpenSeries(work.id) }
                            ) {
                                Box {
                                    WorkCoverImage(
                                        coverId = work.cover,
                                        contentDescription = work.title,
                                        targetWidthPx = 320,
                                        targetHeightPx = 440,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.72f)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    if (hasUpdate) {
                                        UpdateTagBadge(
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(5.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    text = genre.uppercase(),
                                    color = colors.gold2,
                                    fontSize = 8.sp,
                                    letterSpacing = 1.sp,
                                    maxLines = 1
                                )
                                Text(
                                    text = work.title,
                                    color = colors.text,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    lineHeight = 15.sp,
                                    minLines = 2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "★ ${work.avgRatingLabel} · ${work.type}",
                                    color = colors.muted,
                                    fontSize = 9.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(
    eyebrow: String,
    title: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    val colors = LocalNebulaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = eyebrow,
                color = colors.gold2,
                fontSize = 8.sp,
                letterSpacing = 1.8.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = title,
                color = colors.text,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 23.sp
            )
        }
        if (actionLabel != null) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.clickable(onClick = onAction)
            ) {
                Text(
                    text = actionLabel,
                    color = colors.muted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
fun SeriesGridCard(
    work: Work,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showUpdateBadge: Boolean = false
) {
    val colors = LocalNebulaColors.current
    Column(modifier = modifier.clickable(onClick = onClick)) {
        Box {
            WorkCoverImage(
                coverId = work.cover,
                contentDescription = work.title,
                targetWidthPx = 320,
                targetHeightPx = 440,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(11.dp))
            )
            if (showUpdateBadge) {
                UpdateTagBadge(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                )
            }
            if (work.status.isNotBlank()) {
                WorkStatusBadge(
                    status = work.status,
                    compact = true,
                    onDarkSurface = true,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = work.title,
            color = colors.text,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            minLines = 2,
            maxLines = 2,
            lineHeight = 14.sp,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "★ ${work.avgRatingLabel} · ${work.type}",
            color = colors.muted,
            fontSize = 9.sp,
            maxLines = 1
        )
    }
}
