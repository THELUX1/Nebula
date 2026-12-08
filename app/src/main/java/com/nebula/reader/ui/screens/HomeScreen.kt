package com.nebula.reader.ui.screens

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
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
import com.nebula.reader.data.Work
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.components.NebulaLoaderOverlay
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    var retryCount by remember(coverId) { mutableIntStateOf(0) }
    var imageLoaded by remember(coverId) { mutableStateOf(false) }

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

    val continueWorks = remember(state.history, works) {
        state.history.mapNotNull { id -> works.find { it.id == id } }.take(8)
    }
    val picks = remember(works) { works.sortedByDescending { it.rating }.take(7) }
    val recentUpdates = remember(works) { works.sortedByDescending { it.lastChapterUpdateMillis }.take(8) }
    val heroWorks = remember(works, picks) {
        val featured = works.filter { it.featured }.sortedByDescending { it.featuredAtMillis }
        (featured.ifEmpty { picks }).take(4)
    }
    val topGenreCarousels = remember(sortedGenres, works) {
        sortedGenres.take(4).mapNotNull { genre ->
            val items = works.filter { w -> w.genres.any { it.equals(genre, ignoreCase = true) } }.take(6)
            if (items.isNotEmpty()) genre to items else null
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item(key = "welcome", contentType = "welcome") {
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

        if (heroWorks.isNotEmpty()) {
            item(key = "hero_carousel", contentType = "hero") {
                val pagerState = rememberPagerState(pageCount = { heroWorks.size })
                val scope = rememberCoroutineScope()
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        pageSpacing = 12.dp,
                        beyondViewportPageCount = 1
                    ) { index ->
                        val work = heroWorks[index]
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 8.dp,
                                        topEnd = 28.dp,
                                        bottomEnd = 8.dp,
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
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color(0x55090807),
                                                Color(0x99090807),
                                                Color(0xEE090807)
                                            )
                                        )
                                    )
                            )
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color(0xCC17130D),
                                border = BorderStroke(1.dp, Color(0x44E3B76A)),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(14.dp)
                            ) {
                                Text(
                                    text = "✦ SELECCIÓN DE NÉBULA",
                                    color = colors.gold2,
                                    fontSize = 9.sp,
                                    letterSpacing = 1.6.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 18.dp, end = 64.dp, bottom = 18.dp)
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
                                    color = Color(0xFFF1EADF),
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 24.sp,
                                    lineHeight = 27.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (work.synopsis.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = work.synopsis,
                                        color = Color(0xFFE0D8CC),
                                        fontSize = 11.sp,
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
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        repeat(heroWorks.size) { i ->
                            val selected = pagerState.currentPage == i
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .height(7.dp)
                                    .width(if (selected) 22.dp else 7.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) colors.gold else colors.line)
                                    .clickable { scope.launch { pagerState.animateScrollToPage(i) } }
                            )
                        }
                    }
                }
            }
        }

        item(key = "continue", contentType = "continue") {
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
                        val capText = if (prog != null && prog.chapterNumber > 0) {
                            "Cap. ${prog.chapterNumber}${if (prog.pageIndex > 0) " · p.${prog.pageIndex + 1}" else ""}"
                        } else {
                            "Cap. ${state.readChapters[work.id] ?: 1}"
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier
                                .width(278.dp)
                                .height(118.dp)
                                .clickable { onOpenSeries(work.id) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                WorkCoverImage(
                                    coverId = work.cover,
                                    contentDescription = work.title,
                                    targetWidthPx = 220,
                                    targetHeightPx = 300,
                                    modifier = Modifier
                                        .width(64.dp)
                                        .height(94.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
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
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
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

        item(key = "popular", contentType = "popular") {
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
                                Text(
                                    text = work.genres.take(2).joinToString(" / "),
                                    color = colors.muted,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "updates", contentType = "updates") {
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
                            Spacer(Modifier.width(12.dp))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "NUEVO CAPÍTULO",
                                        color = colors.gold2,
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

        items(topGenreCarousels, key = { (g, _) -> "genre_sec_$g" }, contentType = { "genre_sec" }) { (genre, genreWorks) ->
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
                    Column(
                        modifier = Modifier
                            .width(132.dp)
                            .clickable { onOpenSeries(work.id) }
                    ) {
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
fun SeriesGridCard(work: Work, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalNebulaColors.current
    Column(modifier = modifier.clickable(onClick = onClick)) {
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
        Spacer(Modifier.height(6.dp))
        Text(
            text = work.title,
            color = colors.text,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            maxLines = 1,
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
