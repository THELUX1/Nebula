package com.nebula.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.Build
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.nebula.reader.NebulaConfig
import com.nebula.reader.data.Chapter
import com.nebula.reader.data.LibraryListType
import com.nebula.reader.data.Work
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.components.CommentsSection
import com.nebula.reader.ui.components.NebulaLoaderOverlay
import com.nebula.reader.ui.components.WorkStatusBadge
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlinx.coroutines.delay
import java.util.Locale

private enum class DetailTab(val label: String) {
    CHAPTERS("Capítulos"),
    COMMENTS("Comentarios"),
    SYNOPSIS("Sinopsis")
}

private enum class ChapterReadFilter(val label: String) {
    ALL("Todos"),
    UNREAD("No leídos"),
    READ("Leídos")
}

private const val NEW_CHAPTER_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L
private const val CHAPTER_PAGE_BATCH = 40

private fun cleanMetaField(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val lower = trimmed.lowercase(Locale.ROOT)
    return if (lower == "desconocido" ||
        lower == "unknown" ||
        lower == "null" ||
        lower == "undefined" ||
        lower == "n/a" ||
        lower == "none" ||
        lower == "sin definir" ||
        lower == "-"
    ) {
        null
    } else {
        trimmed
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    state: NebulaUiState,
    onBack: () -> Unit,
    onToggleLibrary: (LibraryListType, String) -> Unit,
    onStartReading: (Work) -> Unit,
    onOpenChapter: (Work, Chapter) -> Unit,
    onMarkAllRead: (Work, List<Chapter>) -> Unit,
    onMarkAllUnread: (Work, List<Chapter>) -> Unit,
    onSubmitRating: (Work, Int) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onPublishComment: (Work, String, String?, String?, (Boolean) -> Unit) -> Unit,
    onToggleCommentLike: (String) -> Unit,
    onDeleteComment: (String) -> Unit,
    onDismissMaintenance: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val work = state.detailWork

    if (state.detailLoading && work == null) {
        NebulaLoaderOverlay(message = "Cargando obra…")
        return
    }

    if (state.detailLoading && work != null && state.detailChapters.isEmpty()) {
        NebulaLoaderOverlay(message = "Abriendo ${work.title}…")
        return
    }

    if (work == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Obra no encontrada",
                    color = colors.text,
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onBack,
                    border = BorderStroke(1.dp, colors.line),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("← Volver", color = colors.gold2, fontSize = 12.sp)
                }
            }
        }
        return
    }

    var selectedTab by remember(work.id) { mutableStateOf(DetailTab.CHAPTERS) }
    var chapterFilter by remember(work.id) { mutableStateOf("") }
    var chapterReadFilter by remember(work.id) { mutableStateOf(ChapterReadFilter.ALL) }
    var sortDesc by remember(work.id) { mutableStateOf(true) }
    var visibleChapterLimit by remember(work.id) { mutableIntStateOf(CHAPTER_PAGE_BATCH) }
    var synopsisExpanded by remember(work.id) { mutableStateOf(false) }
    var showMarkAllReadConfirm by remember(work.id) { mutableStateOf(false) }
    var showMarkAllUnreadConfirm by remember(work.id) { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val completedSet = remember(state.completedChapters) { state.completedChapters.toSet() }
    val readMax = state.readChapters[work.id] ?: 0
    val prog = state.readProgress[work.id]
    val sortedAscChapters = remember(state.detailChapters) {
        state.detailChapters.sortedBy { it.number }
    }
    val hasProgress = (prog != null && (prog.chapterId.isNotBlank() || prog.chapterNumber > 0)) || readMax > 0
    val resumeChapter = remember(work.id, sortedAscChapters, prog, readMax) {
        if (sortedAscChapters.isEmpty()) {
            null
        } else {
            val byId = prog?.chapterId?.takeIf { it.isNotBlank() }?.let { cid ->
                sortedAscChapters.find { it.id == cid }
            }
            val byNum = prog?.chapterNumber?.takeIf { it > 0 }?.let { cnum ->
                sortedAscChapters.find { it.number == cnum }
            }
            val byLegacy = if (readMax > 0) sortedAscChapters.find { it.number == readMax } else null
            byId ?: byNum ?: byLegacy ?: sortedAscChapters.first()
        }
    }

    val effectiveChaptersCount = maxOf(work.chaptersCount, state.detailChapters.size)
    val nowMillis = remember(work.id, state.detailChapters.size) { System.currentTimeMillis() }
    val maxChapterNumber = remember(state.detailChapters) {
        state.detailChapters.maxOfOrNull { it.number } ?: work.chaptersCount
    }

    // Seguimiento estrictamente individual por capítulo: nunca usar chapter.number <= readMax.
    fun isChapterRead(chapter: Chapter): Boolean =
        completedSet.contains("${work.id}_${chapter.number}")

    fun isChapterNew(chapter: Chapter): Boolean {
        if (work.isFinished) return false
        if (isChapterRead(chapter)) return false
        val recentByTs = chapter.createdAtMillis > 0L &&
            (nowMillis - chapter.createdAtMillis) in 0L..NEW_CHAPTER_WINDOW_MS
        val workRecentlyUpdated = work.lastChapterUpdateMillis > 0L &&
            (nowMillis - work.lastChapterUpdateMillis) in 0L..NEW_CHAPTER_WINDOW_MS
        val isLatestChapter = maxChapterNumber > 0 && chapter.number >= maxChapterNumber && workRecentlyUpdated
        return recentByTs || isLatestChapter
    }

    val filteredChapters = remember(
        work.id,
        state.detailChapters,
        chapterFilter,
        chapterReadFilter,
        sortDesc,
        completedSet
    ) {
        val query = chapterFilter.trim().lowercase(Locale.ROOT)
        val digits = query.filter { it.isDigit() }
        val base = state.detailChapters.filter { ch ->
            val matchesQuery = when {
                query.isEmpty() -> true
                digits.isNotEmpty() && digits.length == query.length -> ch.number.toString().contains(digits)
                else -> ch.number.toString().contains(query) ||
                    ch.title.lowercase(Locale.ROOT).contains(query)
            }
            val readState = isChapterRead(ch)
            val matchesRead = when (chapterReadFilter) {
                ChapterReadFilter.ALL -> true
                ChapterReadFilter.UNREAD -> !readState
                ChapterReadFilter.READ -> readState
            }
            matchesQuery && matchesRead
        }
        if (sortDesc) base.sortedByDescending { it.number } else base.sortedBy { it.number }
    }

    LaunchedEffect(chapterFilter, chapterReadFilter, sortDesc, work.id) {
        visibleChapterLimit = CHAPTER_PAGE_BATCH
    }

    val displayedChapters = remember(filteredChapters, visibleChapterLimit) {
        filteredChapters.take(visibleChapterLimit)
    }
    val hasMoreChapters = filteredChapters.size > displayedChapters.size

    // Progressive loading when nearing end of currently displayed chapter slice
    val shouldLoadMore by remember(displayedChapters.size, filteredChapters.size, selectedTab) {
        derivedStateOf {
            if (selectedTab != DetailTab.CHAPTERS || filteredChapters.size <= displayedChapters.size) {
                false
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                val totalItems = listState.layoutInfo.totalItemsCount
                totalItems > 0 && lastVisible >= (totalItems - 6).coerceAtLeast(0)
            }
        }
    }
    LaunchedEffect(shouldLoadMore, displayedChapters.size) {
        if (shouldLoadMore) {
            visibleChapterLimit = (visibleChapterLimit + CHAPTER_PAGE_BATCH).coerceAtMost(filteredChapters.size)
        }
    }

    val metadataEntries = remember(work) {
        buildList {
            cleanMetaField(work.author)?.let { add("Autor" to it) }
            cleanMetaField(work.artist)?.let { add("Artista" to it) }
            cleanMetaField(work.translator)?.let { add("Traductor" to it) }
            cleanMetaField(work.team)?.let { add("Equipo" to it) }
        }
    }

    val totalVotes = state.detailRating.totalVotes
    val hasVotes = totalVotes > 0
    val formattedAverage = String.format(Locale.US, "%.1f", state.detailRating.average)
    val commentCount = state.detailComments.sumOf { 1 + it.replies.size }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp)
    ) {
        // 1. Back button
        item(key = "detail_back") {
            DetailRevealBlock("back_${work.id}") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.clickable(onClick = onBack)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("←", color = colors.gold2, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Volver",
                                color = colors.text,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (work.genres.isNotEmpty()) {
                        Text(
                            text = work.genres.take(2).joinToString(" · ").uppercase(Locale.ROOT),
                            color = colors.muted,
                            fontSize = 9.sp,
                            letterSpacing = 1.4.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }
            }
        }

        // 2-6. Vertical Hero Presentation + Rating + Actions
        item(key = "detail_hero") {
            DetailRevealBlock("hero_${work.id}") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        // Portada como fondo desenfocado manteniendo proporciones (sin deformación)
                        if (work.cover.isNotBlank()) {
                            val backdropContext = LocalContext.current
                            val backdropRequest = remember(work.cover) {
                                ImageRequest.Builder(backdropContext)
                                    .data(NebulaConfig.workerImageUrl(work.cover))
                                    .size(160, 224)
                                    .memoryCacheKey("cover_backdrop_${work.cover}")
                                    .diskCacheKey("cover_${work.cover}")
                                    .crossfade(220)
                                    .build()
                            }
                            AsyncImage(
                                model = backdropRequest,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .matchParentSize()
                                    .graphicsLayer {
                                        scaleX = 1.14f
                                        scaleY = 1.14f
                                        alpha = if (colors.isDark) 0.92f else 0.72f
                                    }
                                    .then(
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            Modifier.blur(
                                                radius = 22.dp,
                                                edgeTreatment = BlurredEdgeTreatment.Rectangle
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                        }

                        // Degradado oscuro progresivo: arriba muestra los colores de la portada;
                        // al llegar a «Sin valoraciones» y abajo queda prácticamente negro/muy oscuro.
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    if (colors.isDark) {
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.00f to Color(0x2E0B0A08),
                                                0.24f to Color(0x660B0A08),
                                                0.44f to Color(0xBA0B0A08),
                                                0.57f to Color(0xF00A0908),
                                                0.72f to Color(0xFA080706),
                                                1.00f to Color(0xFF080706)
                                            )
                                        )
                                    } else {
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.00f to colors.surface.copy(alpha = 0.22f),
                                                0.26f to colors.surface.copy(alpha = 0.58f),
                                                0.46f to colors.surface.copy(alpha = 0.88f),
                                                0.60f to colors.surface.copy(alpha = 0.97f),
                                                1.00f to colors.surface
                                            )
                                        )
                                    }
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // 2. Centered Cover with Original Proportions
                            WorkHeroCoverImage(
                                coverId = work.cover,
                                contentDescription = work.title
                            )

                            Spacer(Modifier.height(18.dp))

                            // 3. Full Title (multiline centered)
                            Text(
                                text = work.title,
                                color = colors.text,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                fontSize = 23.sp,
                                lineHeight = 29.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(Modifier.height(12.dp))

                            // 4. Discrete Type & Status tags
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (work.type.isNotBlank()) {
                                    EditorialTagChip(
                                        text = work.type.uppercase(Locale.ROOT),
                                        accent = colors.gold2
                                    )
                                }
                                if (work.status.isNotBlank()) {
                                    WorkStatusBadge(status = work.status)
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            // 5. Rating Summary & Chapters Count
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surface2.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, colors.line.copy(alpha = 0.85f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "★",
                                        color = if (hasVotes) colors.gold2 else colors.muted,
                                        fontSize = 13.sp
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (hasVotes) {
                                            "$formattedAverage · $totalVotes ${if (totalVotes == 1) "voto" else "votos"}"
                                        } else {
                                            "Sin valoraciones"
                                        },
                                        color = if (hasVotes) colors.text else colors.muted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "   ·   ",
                                        color = colors.line,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = "$effectiveChaptersCount ${if (effectiveChaptersCount == 1) "capítulo" else "capítulos"}",
                                        color = colors.gold2,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Spacer(Modifier.height(16.dp))

                            // 6. Redesigned Interactive Rating Module
                            RatingModuleCard(
                                average = state.detailRating.average,
                                totalVotes = totalVotes,
                                userVote = state.detailRating.userVote,
                                isLoggedIn = state.currentUser != null,
                                canVote = state.currentUser != null &&
                                    (state.completedChapters.any { it.startsWith("${work.id}_") } || readMax > 0 || prog != null),
                                onSelectStar = { stars -> onSubmitRating(work, stars) }
                            )

                            Spacer(Modifier.height(16.dp))

                            // 4. Interaction Buttons (2-Column Grid)
                            val isSaved = state.saved.contains(work.id)
                            val isFav = state.favorites.contains(work.id)
                            val isFollowing = state.following.contains(work.id)
                            val isCompleted = state.completed.contains(work.id)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LibraryGridActionButton(
                                    icon = if (isSaved) "✓" else "⎙",
                                    label = if (isSaved) "Guardado" else "Guardar",
                                    active = isSaved,
                                    activeAccent = colors.gold2,
                                    onClick = { onToggleLibrary(LibraryListType.SAVED, work.id) },
                                    modifier = Modifier.weight(1f)
                                )
                                LibraryGridActionButton(
                                    icon = if (isFav) "♥" else "♡",
                                    label = if (isFav) "Favorito" else "Favorito",
                                    active = isFav,
                                    activeAccent = Color(0xFFE78A82),
                                    onClick = { onToggleLibrary(LibraryListType.FAVORITES, work.id) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LibraryGridActionButton(
                                    icon = if (isFollowing) "✓" else "+",
                                    label = if (isFollowing) "Siguiendo" else "Seguir",
                                    active = isFollowing,
                                    activeAccent = colors.gold2,
                                    onClick = { onToggleLibrary(LibraryListType.FOLLOWING, work.id) },
                                    modifier = Modifier.weight(1f)
                                )
                                LibraryGridActionButton(
                                    icon = if (isCompleted) "✓" else "◎",
                                    label = if (isCompleted) "Terminada" else "Marcar terminada",
                                    active = isCompleted,
                                    activeAccent = colors.green,
                                    onClick = { onToggleLibrary(LibraryListType.COMPLETED, work.id) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(Modifier.height(14.dp))

                            // Primary full-width CTA ("Continuar leyendo" / "Comenzar a leer")
                            val ctaLabel = if (hasProgress) "Continuar leyendo" else "Comenzar a leer"
                            val ctaSubtitle = when {
                                hasProgress && resumeChapter != null -> {
                                    val savedPage = prog?.pageIndex ?: 0
                                    if (savedPage > 0) {
                                        "Cap. ${resumeChapter.number} · Pág. ${savedPage + 1}"
                                    } else {
                                        "Cap. ${resumeChapter.number}"
                                    }
                                }
                                sortedAscChapters.isNotEmpty() -> "Capítulo ${sortedAscChapters.first().number}"
                                else -> null
                            }

                            PrimaryReadButton(
                                title = ctaLabel,
                                subtitle = ctaSubtitle,
                                enabled = effectiveChaptersCount > 0 || state.detailChapters.isNotEmpty(),
                                onClick = { onStartReading(work) }
                            )
                        }
                    }
                }
            }
        }

        // 5. Compact Work Metadata Section (automatically hidden if all fields are empty/"Desconocido")
        if (metadataEntries.isNotEmpty()) {
            item(key = "detail_metadata") {
                Spacer(Modifier.height(14.dp))
                DetailRevealBlock("meta_${work.id}") {
                    WorkMetadataCard(entries = metadataEntries)
                }
            }
        }

        // 6. Internal Navigation Tabs Bar
        item(key = "detail_tabs") {
            Spacer(Modifier.height(16.dp))
            DetailTabBar(
                selectedTab = selectedTab,
                chaptersCount = effectiveChaptersCount,
                commentsCount = commentCount,
                onSelectTab = { selectedTab = it }
            )

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                },
                label = "detailTabControls"
            ) { tab ->
                if (tab == DetailTab.CHAPTERS) {
                    Surface(
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            // Chapter search bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.bg)
                                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("⌕", color = colors.muted, fontSize = 16.sp)
                                Spacer(Modifier.width(8.dp))
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (chapterFilter.isEmpty()) {
                                        Text(
                                            text = "Buscar capítulo por número o título…",
                                            color = colors.muted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = chapterFilter,
                                        onValueChange = { chapterFilter = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = colors.text, fontSize = 12.sp),
                                        cursorBrush = SolidColor(colors.gold2),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (chapterFilter.isNotEmpty()) {
                                    Text(
                                        text = "✕",
                                        color = colors.muted,
                                        fontSize = 13.sp,
                                        modifier = Modifier
                                            .clickable { chapterFilter = "" }
                                            .padding(start = 8.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            // Filter pills: Todos / No leídos / Leídos
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ChapterReadFilter.entries.forEach { filter ->
                                    val active = chapterReadFilter == filter
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (active) colors.gold.copy(alpha = 0.16f) else colors.surface2.copy(alpha = 0.65f),
                                        border = BorderStroke(1.dp, if (active) colors.gold else colors.line),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { chapterReadFilter = filter }
                                    ) {
                                        Text(
                                            text = filter.label,
                                            color = if (active) colors.gold2 else colors.muted,
                                            fontSize = 11.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            // Sort toggle & Mark all read / unread
                            val readCountInWork = remember(work.id, state.detailChapters, completedSet) {
                                state.detailChapters.count { completedSet.contains("${work.id}_${it.number}") }
                            }
                            val allChaptersRead = state.detailChapters.isNotEmpty() &&
                                readCountInWork >= state.detailChapters.size
                            val anyChapterRead = readCountInWork > 0 ||
                                completedSet.any { it.startsWith("${work.id}_") }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Transparent,
                                    border = BorderStroke(1.dp, colors.line),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { sortDesc = !sortDesc }
                                ) {
                                    Text(
                                        text = if (sortDesc) "Más reciente ↓" else "Más antiguo ↑",
                                        color = colors.text,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Transparent,
                                    border = BorderStroke(
                                        1.dp,
                                        if (allChaptersRead) colors.line else colors.gold.copy(alpha = 0.42f)
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = state.detailChapters.isNotEmpty() || work.chaptersCount > 0) {
                                            if (allChaptersRead) {
                                                showMarkAllUnreadConfirm = true
                                            } else {
                                                showMarkAllReadConfirm = true
                                            }
                                        }
                                ) {
                                    Text(
                                        text = if (allChaptersRead) {
                                            "↺ Marcar todo como no leído"
                                        } else {
                                            "✓ Marcar todo leído"
                                        },
                                        color = if (allChaptersRead) colors.muted else colors.gold2,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp)
                                    )
                                }
                            }
                            if (!allChaptersRead && anyChapterRead) {
                                Spacer(Modifier.height(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Transparent,
                                    border = BorderStroke(1.dp, colors.line.copy(alpha = 0.75f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showMarkAllUnreadConfirm = true }
                                ) {
                                    Text(
                                        text = "↺ Marcar todo como no leído",
                                        color = colors.muted,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Tab Body
        when (selectedTab) {
            DetailTab.CHAPTERS -> {
                if (state.detailLoading && state.detailChapters.isEmpty()) {
                    item(key = "chapters_loading") {
                        Surface(
                            shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Cargando capítulos…",
                                color = colors.muted,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    }
                } else if (displayedChapters.isEmpty()) {
                    item(key = "chapters_empty") {
                        Surface(
                            shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (state.detailChapters.isEmpty()) {
                                        "Aún no hay capítulos publicados."
                                    } else {
                                        "Ningún capítulo coincide con el filtro."
                                    },
                                    color = colors.muted,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                                if (state.detailChapters.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "Limpiar filtros",
                                        color = colors.gold2,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable {
                                            chapterFilter = ""
                                            chapterReadFilter = ChapterReadFilter.ALL
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = displayedChapters,
                        key = { _, ch -> "ch_${ch.id}" },
                        contentType = { _, _ -> "chapter_card" }
                    ) { index, chapter ->
                        val chapterRead = isChapterRead(chapter)
                        val chapterNew = isChapterNew(chapter)
                        val isCurrentResume = prog != null &&
                            (prog.chapterId == chapter.id || (prog.chapterId.isBlank() && prog.chapterNumber == chapter.number)) &&
                            prog.pageIndex > 0 &&
                            !chapterRead
                        val topGap = if (index == 0) 10.dp else 4.dp

                        ChapterRowCard(
                            chapter = chapter,
                            isRead = chapterRead,
                            isNew = chapterNew,
                            inProgressPage = if (isCurrentResume) (prog?.pageIndex ?: 0) + 1 else null,
                            onClick = { onOpenChapter(work, chapter) },
                            modifier = Modifier.padding(top = topGap, bottom = 4.dp)
                        )
                    }

                    if (hasMoreChapters) {
                        val remaining = filteredChapters.size - displayedChapters.size
                        item(key = "chapters_load_more") {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        visibleChapterLimit = (visibleChapterLimit + CHAPTER_PAGE_BATCH)
                                            .coerceAtMost(filteredChapters.size)
                                    }
                            ) {
                                Text(
                                    text = "Mostrar más capítulos ($remaining restantes)",
                                    color = colors.gold2,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 13.dp)
                                )
                            }
                        }
                    }
                }
            }

            DetailTab.COMMENTS -> {
                item(key = "detail_comments_body") {
                    Surface(
                        shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CommentsSection(
                            threads = state.detailComments,
                            isLoading = state.detailCommentsLoading,
                            currentUser = state.currentUser,
                            publicProfile = state.publicProfile,
                            activeFrame = state.userActiveFrame,
                            placeholder = "¿Qué opinas de esta obra?",
                            isPublishing = state.isPublishingComment,
                            onOpenLogin = onOpenLogin,
                            onOpenProfile = onOpenProfile,
                            onPublish = { text, rId, rName, onResult ->
                                onPublishComment(work, text, rId, rName, onResult)
                            },
                            onToggleLike = onToggleCommentLike,
                            onDelete = onDeleteComment,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            DetailTab.SYNOPSIS -> {
                item(key = "detail_synopsis_body") {
                    SynopsisTabPanel(
                        work = work,
                        metadataEntries = metadataEntries,
                        effectiveChaptersCount = effectiveChaptersCount,
                        expanded = synopsisExpanded,
                        onToggleExpand = { synopsisExpanded = !synopsisExpanded }
                    )
                }
            }
        }
    }

    val noticeWork = state.maintenanceNoticeWork
    if (noticeWork != null) {
        AlertDialog(
            onDismissRequest = onDismissMaintenance,
            containerColor = Color(0xFF191613),
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text("⚠️", fontSize = 34.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Aviso de la obra",
                        color = colors.gold2,
                        fontFamily = FontFamily.Serif,
                        fontSize = 20.sp
                    )
                    Text(
                        text = noticeWork.title.uppercase(Locale.ROOT),
                        color = colors.muted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp,
                        textAlign = TextAlign.Center
                    )
                }
            },
            text = {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x0DFFFFFF),
                    border = BorderStroke(1.dp, Color(0x14FFFFFF))
                ) {
                    Text(
                        text = noticeWork.maintenanceNotice,
                        color = Color(0xFFD8CFC1),
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onDismissMaintenance,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gold,
                        contentColor = Color(0xFF17110A)
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Entendido", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showMarkAllReadConfirm) {
        AlertDialog(
            onDismissRequest = { showMarkAllReadConfirm = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Marcar todo como leído",
                    color = colors.gold2,
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp
                )
            },
            text = {
                Text(
                    text = "¿Estás seguro de que quieres marcar todos los capítulos como leídos? Esta acción no otorgará monedas ni recompensas de lectura",
                    color = colors.text,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMarkAllReadConfirm = false
                        onMarkAllRead(work, state.detailChapters)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gold,
                        contentColor = Color(0xFF17110A)
                    ),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("Confirmar", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMarkAllReadConfirm = false }) {
                    Text("Cancelar", color = colors.muted)
                }
            }
        )
    }

    if (showMarkAllUnreadConfirm) {
        AlertDialog(
            onDismissRequest = { showMarkAllUnreadConfirm = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Marcar todo como no leído",
                    color = colors.gold2,
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp
                )
            },
            text = {
                Text(
                    text = "¿Quieres restablecer el estado de lectura de todos los capítulos de esta obra?",
                    color = colors.text,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMarkAllUnreadConfirm = false
                        onMarkAllUnread(work, state.detailChapters)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gold,
                        contentColor = Color(0xFF17110A)
                    ),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("Restablecer", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMarkAllUnreadConfirm = false }) {
                    Text("Cancelar", color = colors.muted)
                }
            }
        )
    }
}

@Composable
private fun DetailRevealBlock(
    key: String,
    content: @Composable () -> Unit
) {
    val progress = remember(key) { Animatable(0f) }
    val slideOffsetPx = with(LocalDensity.current) { 14.dp.toPx() }

    LaunchedEffect(key) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
        )
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val t = progress.value
            alpha = t
            translationY = (1f - t) * slideOffsetPx
        }
    ) {
        content()
    }
}

@Composable
private fun WorkHeroCoverImage(
    coverId: String,
    contentDescription: String
) {
    val colors = LocalNebulaColors.current
    val context = LocalContext.current
    var naturalRatio by remember(coverId) { mutableFloatStateOf(0.71f) }
    var imageLoaded by remember(coverId) { mutableStateOf(false) }

    val request = remember(coverId) {
        if (coverId.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(NebulaConfig.workerImageUrl(coverId))
                .size(Size.ORIGINAL)
                .diskCacheKey("cover_$coverId")
                .crossfade(180)
                .build()
        }
    }

    Box(contentAlignment = Alignment.Center) {
        // Soft ambient radial backdrop
        Box(
            modifier = Modifier
                .size(210.dp)
                .background(
                    Brush.radialGradient(
                        listOf(colors.gold.copy(alpha = 0.22f), Color.Transparent)
                    )
                )
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surface2,
            border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.35f)),
            shadowElevation = 14.dp,
            modifier = Modifier
                .widthIn(min = 132.dp, max = 186.dp)
                .heightIn(min = 172.dp, max = 256.dp)
                .aspectRatio(naturalRatio, matchHeightConstraintsFirst = false)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!imageLoaded) {
                    Text(
                        text = "N",
                        color = colors.gold.copy(alpha = 0.28f),
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 36.sp
                    )
                }
                if (request != null) {
                    AsyncImage(
                        model = request,
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Fit,
                        onSuccess = { success ->
                            imageLoaded = true
                            val drawable = success.result.drawable
                            val w = drawable.intrinsicWidth
                            val h = drawable.intrinsicHeight
                            if (w > 0 && h > 0) {
                                naturalRatio = (w.toFloat() / h.toFloat()).coerceIn(0.55f, 1.35f)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorialTagChip(
    text: String,
    accent: Color
) {
    val colors = LocalNebulaColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface2.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.32f))
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun RatingModuleCard(
    average: Double,
    totalVotes: Int,
    userVote: Int?,
    isLoggedIn: Boolean,
    canVote: Boolean,
    onSelectStar: (Int) -> Unit
) {
    val colors = LocalNebulaColors.current
    var recentTappedStar by remember { mutableIntStateOf(0) }
    val hasVotes = totalVotes > 0

    LaunchedEffect(recentTappedStar) {
        if (recentTappedStar > 0) {
            delay(260L)
            recentTappedStar = 0
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface2.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "VALORACIÓN DE LA COMUNIDAD",
                        color = colors.gold2,
                        fontSize = 8.5.sp,
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(3.dp))
                    if (hasVotes) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = String.format(Locale.US, "%.1f", average),
                                color = colors.text,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                fontSize = 26.sp
                            )
                            Text(
                                text = " / 10",
                                color = colors.muted,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "Sin valoraciones",
                            color = colors.text,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line)
                ) {
                    Text(
                        text = if (hasVotes) {
                            "$totalVotes ${if (totalVotes == 1) "voto" else "votos"}"
                        } else {
                            "Sé el primero"
                        },
                        color = if (hasVotes) colors.gold2 else colors.muted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            val filledLimit = userVote ?: if (hasVotes) Math.round(average).toInt() else 0
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 1..10) {
                    val active = i <= filledLimit
                    val isBouncing = recentTappedStar == i
                    val starScale by animateFloatAsState(
                        targetValue = if (isBouncing) 1.32f else if (active) 1.05f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "starScale_$i"
                    )
                    val starColor by animateColorAsState(
                        targetValue = if (active) colors.gold2 else colors.line,
                        animationSpec = tween(220),
                        label = "starColor_$i"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                recentTappedStar = i
                                onSelectStar(i)
                            }
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "★",
                            fontSize = 20.sp,
                            color = starColor,
                            modifier = Modifier.graphicsLayer {
                                scaleX = starScale
                                scaleY = starScale
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (userVote != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.gold.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "Tu valoración: $userVote/10 · Toca otra estrella para cambiarla",
                        color = colors.gold2,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            } else {
                val helperText = when {
                    !isLoggedIn -> "Inicia sesión para guardar tu valoración"
                    !canVote -> "Lee al menos un capítulo para poder valorar"
                    else -> "Toca una estrella para dejar tu puntuación"
                }
                Text(
                    text = helperText,
                    color = colors.muted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun LibraryGridActionButton(
    icon: String,
    label: String,
    active: Boolean,
    activeAccent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var pulseTrigger by remember { mutableIntStateOf(0) }

    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.96f
            pulseTrigger > 0 -> 1.04f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "libActionScale"
    )
    LaunchedEffect(pulseTrigger) {
        if (pulseTrigger > 0) {
            delay(180L)
            pulseTrigger = 0
        }
    }

    val containerColor by animateColorAsState(
        targetValue = if (active) activeAccent.copy(alpha = 0.16f) else colors.surface2.copy(alpha = 0.7f),
        animationSpec = tween(220),
        label = "libBtnBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) activeAccent.copy(alpha = 0.75f) else colors.line,
        animationSpec = tween(220),
        label = "libBtnBorder"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) activeAccent else colors.text,
        animationSpec = tween(220),
        label = "libBtnContent"
    )

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .height(46.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(15.dp))
            .clickable(interactionSource = interactionSource, indication = null) {
                pulseTrigger++
                onClick()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = icon,
                color = contentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = 11.5.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PrimaryReadButton(
    title: String,
    subtitle: String?,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "ctaScale"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (enabled) colors.gold else colors.surface2,
        shadowElevation = if (enabled) 10.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "▶",
                color = if (enabled) Color(0xFF17110A) else colors.muted,
                fontSize = 13.sp
            )
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    color = if (enabled) Color(0xFF17110A) else colors.muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = if (enabled) Color(0xCC17110A) else colors.muted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkMetadataCard(
    entries: List<Pair<String, String>>
) {
    val colors = LocalNebulaColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "CRÉDITOS Y EQUIPO",
                color = colors.gold2,
                fontSize = 9.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            entries.chunked(2).forEachIndexed { rowIdx, pair ->
                if (rowIdx > 0) Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { (label, value) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surface2.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, colors.line.copy(alpha = 0.7f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Text(
                                    text = label.uppercase(Locale.ROOT),
                                    color = colors.muted,
                                    fontSize = 8.5.sp,
                                    letterSpacing = 1.1.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = value,
                                    color = colors.text,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailTabBar(
    selectedTab: DetailTab,
    chaptersCount: Int,
    commentsCount: Int,
    onSelectTab: (DetailTab) -> Unit
) {
    val colors = LocalNebulaColors.current
    val tabs = DetailTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    Surface(
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                tabs.forEach { tab ->
                    val active = tab == selectedTab
                    val titleText = when (tab) {
                        DetailTab.CHAPTERS -> "Capítulos ($chaptersCount)"
                        DetailTab.COMMENTS -> if (commentsCount > 0) "Comentarios ($commentsCount)" else "Comentarios"
                        DetailTab.SYNOPSIS -> "Sinopsis"
                    }
                    val textColor by animateColorAsState(
                        targetValue = if (active) colors.gold2 else colors.muted,
                        animationSpec = tween(200),
                        label = "tabTextColor_${tab.name}"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectTab(tab) }
                            .padding(vertical = 14.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = titleText,
                            color = textColor,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Sliding gold indicator
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(colors.line.copy(alpha = 0.45f))
            ) {
                val tabWidth = maxWidth / tabs.size
                val indicatorOffset by animateDpAsState(
                    targetValue = tabWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = 0.8f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "tabIndicatorOffset"
                )
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .height(2.5.dp)
                        .padding(horizontal = 18.dp)
                        .clip(CircleShape)
                        .background(colors.gold2)
                )
            }
        }
    }
}

@Composable
private fun ChapterRowCard(
    chapter: Chapter,
    isRead: Boolean,
    isNew: Boolean,
    inProgressPage: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalNebulaColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "chapterCardScale"
    )

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = if (isRead) colors.surface.copy(alpha = 0.68f) else colors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                inProgressPage != null -> colors.gold.copy(alpha = 0.65f)
                isNew -> colors.gold.copy(alpha = 0.42f)
                else -> colors.line
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (isRead) 0.72f else 1f)
            .clip(RoundedCornerShape(15.dp))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Read / Unread / Active indicator
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isRead -> colors.surface2
                            else -> colors.gold.copy(alpha = 0.14f)
                        }
                    )
                    .border(
                        1.dp,
                        if (isRead) colors.line else colors.gold.copy(alpha = 0.55f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isRead) "✓" else "●",
                    color = if (isRead) colors.muted else colors.gold2,
                    fontSize = if (isRead) 11.sp else 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Capítulo ${chapter.number}",
                        color = colors.text,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                    if (isNew) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colors.gold.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.65f))
                        ) {
                            Text(
                                text = "NUEVO",
                                color = colors.gold2,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                            )
                        }
                    }
                    if (inProgressPage != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colors.green.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, colors.green.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "Pág. $inProgressPage",
                                color = colors.green,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                            )
                        }
                    }
                }

                val subParts = buildList {
                    if (chapter.title.isNotBlank()) add(chapter.title)
                    add("${chapter.pages.size} ${if (chapter.pages.size == 1) "página" else "páginas"}")
                    add(if (isRead) "Leído" else "No leído")
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subParts.joinToString(" · "),
                    color = colors.muted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.surface2),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "→",
                    color = if (isRead) colors.muted else colors.gold2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SynopsisTabPanel(
    work: Work,
    metadataEntries: List<Pair<String, String>>,
    effectiveChaptersCount: Int,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val colors = LocalNebulaColors.current
    val synopsisText = work.synopsis.trim()
    val isLongSynopsis = synopsisText.length > 220 || synopsisText.count { it == '\n' } >= 4

    Surface(
        shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
                .animateContentSize(animationSpec = tween(260))
        ) {
            Text(
                text = "SINOPSIS DE LA OBRA",
                color = colors.gold2,
                fontSize = 9.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = synopsisText.ifBlank { "Sin sinopsis disponible por el momento." },
                color = colors.text.copy(alpha = 0.88f),
                fontSize = 13.sp,
                lineHeight = 21.sp,
                maxLines = if (expanded || !isLongSynopsis) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis
            )

            if (isLongSynopsis) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (expanded) "Ver menos ↑" else "Leer sinopsis completa ↓",
                    color = colors.gold2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable(onClick = onToggleExpand)
                        .padding(vertical = 4.dp)
                )
            }

            if (work.genres.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "GÉNEROS",
                    color = colors.gold2,
                    fontSize = 9.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    work.genres.forEach { genre ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surface2,
                            border = BorderStroke(1.dp, colors.line)
                        ) {
                            Text(
                                text = genre,
                                color = colors.text,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            val fullDetails = buildList {
                addAll(metadataEntries)
                if (work.type.isNotBlank()) add("Tipo" to work.type)
                if (work.status.isNotBlank()) add("Estado" to work.status)
                add("Capítulos" to effectiveChaptersCount.toString())
            }
            if (fullDetails.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "FICHA TÉCNICA",
                    color = colors.gold2,
                    fontSize = 9.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface2.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, colors.line)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        fullDetails.forEachIndexed { idx, (label, value) ->
                            if (idx > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                        .height(1.dp)
                                        .background(colors.line.copy(alpha = 0.55f))
                                )
                            }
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
                                if (label == "Estado") {
                                    WorkStatusBadge(status = value)
                                } else {
                                    Text(
                                        text = value,
                                        color = colors.text,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.padding(start = 12.dp)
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
