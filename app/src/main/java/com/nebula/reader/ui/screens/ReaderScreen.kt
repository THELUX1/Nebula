package com.nebula.reader.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nebula.reader.data.Chapter
import com.nebula.reader.data.ChapterImagePipeline
import com.nebula.reader.data.PageLoadState
import com.nebula.reader.data.PageSlice
import com.nebula.reader.data.Work
import com.nebula.reader.night.NebulaNightSession
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.components.CommentsSection
import com.nebula.reader.ui.components.NebulaLoaderOverlay
import com.nebula.reader.ui.components.NebulaNightBetaDialog
import com.nebula.reader.ui.components.NebulaNightControlSheet
import com.nebula.reader.ui.components.NebulaNightProcessingIndicator
import com.nebula.reader.ui.components.NebulaNightTopButton
import com.nebula.reader.ui.theme.LocalNebulaColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private sealed class ReaderRenderItem {
    abstract val key: String
    abstract val pageIndex: Int

    data class Slice(
        override val key: String,
        override val pageIndex: Int,
        val slice: PageSlice
    ) : ReaderRenderItem()

    data class GifPage(
        override val key: String,
        override val pageIndex: Int,
        val url: String,
        val aspectRatio: Float
    ) : ReaderRenderItem()

    data class SkippedPage(
        override val key: String,
        override val pageIndex: Int,
        val reason: String
    ) : ReaderRenderItem()
}

@Composable
fun ReaderScreen(
    work: Work,
    chapter: Chapter,
    state: NebulaUiState,
    initialPageIndex: Int = 0,
    onBack: () -> Unit,
    onOpenChapter: (Work, Chapter) -> Unit,
    onPageChanged: (Int) -> Unit,
    onReachedLastPage: () -> Unit,
    onReadingTimeTick: (Long) -> Unit = {},
    onToggleReaderTheme: () -> Unit,
    onToggleNebulaNight: (Boolean) -> Unit = {},
    onConfirmNebulaNightBeta: () -> Unit = {},
    onDismissNebulaNightBeta: () -> Unit = {},
    onNebulaNightIntensity: (Float) -> Unit = {},
    onNebulaNightPreserveColor: (Boolean) -> Unit = {},
    onRestoreOriginalImages: () -> Unit = {},
    onOpenReport: () -> Unit,
    onCloseReport: () -> Unit,
    onSendReport: (String) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onPublishComment: (String, String?, String?, (Boolean) -> Unit) -> Unit,
    onToggleCommentLike: (String) -> Unit,
    onDeleteComment: (String) -> Unit
) {
    val colors = LocalNebulaColors.current
    val context = LocalContext.current
    val nightSettings = state.nebulaNightSettings
    val isLight = state.isReaderLight && !nightSettings.enabled
    val readerBg = if (nightSettings.enabled) {
        nightSettings.targetBgComposeColor()
    } else if (isLight) {
        Color(0xFFEEE9DF)
    } else {
        Color(0xFF0E0D0C)
    }
    val barBg = if (isLight) Color(0xEEE8E1D5) else Color(0xEE171614)
    val barText = if (isLight) Color(0xFF211D18) else Color(0xFFEEEEEE)
    val btnBg = if (isLight) Color(0xFFD8D0C3) else Color(0xFF211F1D)
    val btnBorder = if (isLight) Color(0xFFC8BEAF) else Color(0xFF3A3631)
    val placeholderBg = if (nightSettings.enabled) {
        nightSettings.targetBgComposeColor()
    } else if (isLight) {
        Color(0xFFE3DACB)
    } else {
        Color(0xFF1D1A17)
    }
    val clampedInitialPage = initialPageIndex.coerceIn(0, (chapter.pages.size - 1).coerceAtLeast(0))

    val pipeline = remember(chapter.id, chapter.pages, clampedInitialPage) {
        ChapterImagePipeline(context.applicationContext, chapter.id, chapter.pages, clampedInitialPage)
    }
    val snapshot by pipeline.snapshot.collectAsStateWithLifecycle()

    val nightSession = remember(chapter.id) { NebulaNightSession(context.applicationContext) }
    val nightBitmaps by nightSession.nightBitmaps.collectAsStateWithLifecycle()
    val nightRenderState by nightSession.renderState.collectAsStateWithLifecycle()
    var nightSheetOpen by remember(chapter.id) { mutableStateOf(false) }

    BackHandler(enabled = nightSheetOpen && !state.nebulaNightBetaDialogOpen) {
        nightSheetOpen = false
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val latestTimeTick by rememberUpdatedState(onReadingTimeTick)
    val resumeTargetReady = snapshot.initialGateReady && (
        clampedInitialPage == 0 ||
            snapshot.contiguousReadyCount > clampedInitialPage ||
            snapshot.firstBlockingErrorIndex != null ||
            snapshot.contiguousReadyCount >= chapter.pages.size
        )

    DisposableEffect(pipeline) {
        pipeline.start()
        onDispose { pipeline.dispose() }
    }

    DisposableEffect(nightSession) {
        onDispose { nightSession.dispose() }
    }

    LaunchedEffect(chapter.id, resumeTargetReady, lifecycleOwner) {
        if (!resumeTargetReady) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(10_000L)
                latestTimeTick(10L)
            }
        }
    }

    val displayItems = remember(chapter.id, snapshot.contiguousReadyCount, snapshot.pageStates) {
        val list = mutableListOf<ReaderRenderItem>()
        val limit = snapshot.contiguousReadyCount.coerceAtMost(snapshot.pageStates.size)
        for (pageIdx in 0 until limit) {
            when (val pageState = snapshot.pageStates[pageIdx]) {
                is PageLoadState.Ready -> {
                    pageState.slices.forEach { slice ->
                        list.add(ReaderRenderItem.Slice(slice.id, pageIdx, slice))
                    }
                }
                is PageLoadState.Gif -> {
                    list.add(
                        ReaderRenderItem.GifPage(
                            key = "${chapter.id}_${pageIdx}_gif",
                            pageIndex = pageIdx,
                            url = pageState.url,
                            aspectRatio = pageState.aspectRatio
                        )
                    )
                }
                is PageLoadState.Skipped -> {
                    list.add(
                        ReaderRenderItem.SkippedPage(
                            key = "${chapter.id}_${pageIdx}_skipped",
                            pageIndex = pageIdx,
                            reason = pageState.reason
                        )
                    )
                }
                else -> Unit
            }
        }
        list
    }

    var uiVisible by remember(chapter.id) { mutableStateOf(true) }
    var lastObservedIndex by remember(chapter.id) { mutableIntStateOf(0) }
    var initialAnchorIndex by remember(chapter.id) { mutableIntStateOf(0) }
    var visiblePageRange by remember(chapter.id) { mutableStateOf(clampedInitialPage to clampedInitialPage) }
    var hasUserScrolled by remember(chapter.id) { mutableStateOf(false) }
    var didInitialScrollReset by remember(chapter.id) { mutableStateOf(false) }
    var completionReported by remember(chapter.id) { mutableStateOf(false) }
    val listState = remember(chapter.id) { LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0) }

    val latestDisplayItems by rememberUpdatedState(displayItems)
    val latestClampedInitialPage by rememberUpdatedState(clampedInitialPage)
    val latestOnPageChanged by rememberUpdatedState(onPageChanged)
    val latestOnReachedLastPage by rememberUpdatedState(onReachedLastPage)

    // Keep Nebula Night synchronized strictly with visible pages + next preloaded page
    LaunchedEffect(chapter.id, nightSettings, visiblePageRange, displayItems, resumeTargetReady) {
        if (!resumeTargetReady) return@LaunchedEffect
        val minKeep = (visiblePageRange.first - 1).coerceAtLeast(0)
        val maxVisible = visiblePageRange.second
        val maxPreload = (maxVisible + 2).coerceAtMost((chapter.pages.size - 1).coerceAtLeast(0))

        val visibleSlices = mutableListOf<Pair<Int, PageSlice>>()
        val preloadNextSlices = mutableListOf<Pair<Int, PageSlice>>()
        for (item in displayItems) {
            if (item is ReaderRenderItem.Slice && item.slice.bitmap != null) {
                when (item.pageIndex) {
                    in minKeep..maxVisible -> visibleSlices.add(item.pageIndex to item.slice)
                    in (maxVisible + 1)..maxPreload -> preloadNextSlices.add(item.pageIndex to item.slice)
                }
            }
        }
        nightSession.syncWindow(
            settings = nightSettings,
            visibleSlices = visibleSlices,
            preloadNextSlices = preloadNextSlices
        )
    }

    // Start at page 1 top when opening fresh, or jump directly to the saved page when resuming
    LaunchedEffect(chapter.id, resumeTargetReady) {
        if (resumeTargetReady && !didInitialScrollReset) {
            val targetIdx = if (clampedInitialPage > 0) {
                latestDisplayItems.indexOfFirst { it.pageIndex >= clampedInitialPage }.takeIf { it >= 0 } ?: 0
            } else {
                0
            }
            initialAnchorIndex = targetIdx
            lastObservedIndex = targetIdx
            listState.scrollToItem(targetIdx, 0)
            didInitialScrollReset = true
        }
    }

    LaunchedEffect(listState, chapter.id) {
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOffset = listState.firstVisibleItemScrollOffset
            val visibleInfo = listState.layoutInfo.visibleItemsInfo
            val lastIdx = visibleInfo.lastOrNull()?.index ?: firstIdx
            val endVisible = visibleInfo.any { it.key == "chapter_end" }
            val readyCount = snapshot.contiguousReadyCount
            val initialPage = latestClampedInitialPage
            val gateReady = snapshot.initialGateReady && (
                initialPage == 0 ||
                    readyCount > initialPage ||
                    snapshot.firstBlockingErrorIndex != null ||
                    readyCount >= chapter.pages.size
                )
            listOf(firstIdx, lastIdx, firstOffset, endVisible, readyCount, gateReady, didInitialScrollReset)
        }
            .distinctUntilChanged()
            .collect { values ->
                val idx = values[0] as Int
                val lastIdx = values[1] as Int
                val offset = values[2] as Int
                val endVisible = values[3] as Boolean
                val readyCount = values[4] as Int
                val gateReady = values[5] as Boolean
                val scrollInitialized = values[6] as Boolean

                if (!gateReady || !scrollInitialized) return@collect

                if (idx != initialAnchorIndex || offset > 60) {
                    hasUserScrolled = true
                }

                if (idx > lastObservedIndex) uiVisible = false
                else if (idx < lastObservedIndex) uiVisible = true
                lastObservedIndex = idx

                val itemsNow = latestDisplayItems
                val pageIdx = itemsNow.getOrNull(idx)?.pageIndex
                    ?: if (itemsNow.isNotEmpty() && idx >= itemsNow.size) {
                        (readyCount - 1).coerceAtLeast(0)
                    } else {
                        null
                    }
                val lastPageIdx = if (itemsNow.isNotEmpty()) {
                    itemsNow.getOrNull(lastIdx.coerceAtMost(itemsNow.lastIndex))?.pageIndex
                } else {
                    null
                }

                if (pageIdx != null && pageIdx in chapter.pages.indices) {
                    val rangeEnd = (lastPageIdx ?: pageIdx).coerceIn(pageIdx, chapter.pages.lastIndex)
                    visiblePageRange = pageIdx to rangeEnd
                    pipeline.onVisibleRangeChanged(pageIdx, rangeEnd)
                    latestOnPageChanged(pageIdx)
                }

                val reachedEnd = endVisible || (
                    lastPageIdx != null &&
                        lastPageIdx >= chapter.pages.lastIndex
                    )
                if (!completionReported &&
                    chapter.pages.isNotEmpty() &&
                    readyCount >= chapter.pages.size &&
                    reachedEnd &&
                    hasUserScrolled
                ) {
                    completionReported = true
                    latestOnReachedLastPage()
                }
            }
    }

    val allPagesReady = chapter.pages.isEmpty() || snapshot.contiguousReadyCount >= chapter.pages.size

    // Fallback for ultra-short single-screen chapters where scrolling is not possible
    LaunchedEffect(chapter.id, allPagesReady, resumeTargetReady) {
        if (resumeTargetReady && allPagesReady && chapter.pages.isNotEmpty() && !completionReported) {
            delay(1800L)
            val endVisible = listState.layoutInfo.visibleItemsInfo.any { it.key == "chapter_end" }
            if (!completionReported && (endVisible || !listState.canScrollForward)) {
                completionReported = true
                latestOnReachedLastPage()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBg)
            .pointerInput(chapter.id) {
                detectTapGestures(onTap = { uiVisible = !uiVisible })
            }
    ) {
        if (resumeTargetReady) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentPadding = PaddingValues(bottom = 48.dp)
            ) {
            items(
                items = displayItems,
                key = { it.key },
                contentType = {
                    when (it) {
                        is ReaderRenderItem.Slice -> "reader_slice"
                        is ReaderRenderItem.GifPage -> "reader_gif"
                        is ReaderRenderItem.SkippedPage -> "reader_skipped"
                    }
                }
            ) { item ->
                when (item) {
                    is ReaderRenderItem.Slice -> {
                        val slice = item.slice
                        val sliceModifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(slice.aspectRatio.coerceIn(0.05f, 10f))
                            .background(placeholderBg)
                        val renderedBitmap = if (nightSettings.enabled) {
                            nightBitmaps[slice.id] ?: slice.bitmap
                        } else {
                            slice.bitmap
                        }
                        if (renderedBitmap != null) {
                            Image(
                                bitmap = renderedBitmap,
                                contentDescription = "Página ${item.pageIndex + 1}",
                                contentScale = ContentScale.FillWidth,
                                filterQuality = FilterQuality.Medium,
                                modifier = sliceModifier
                            )
                        } else {
                            LaunchedEffect(item.pageIndex, slice.id) {
                                pipeline.ensurePageDecoded(item.pageIndex)
                            }
                            Box(modifier = sliceModifier, contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    color = colors.gold.copy(alpha = 0.65f),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    is ReaderRenderItem.GifPage -> {
                        val gifRequest = remember(item.url) {
                            ImageRequest.Builder(context)
                                .data(item.url)
                                .diskCacheKey("reader_gif_${chapter.id}_${item.pageIndex}")
                                .build()
                        }
                        AsyncImage(
                            model = gifRequest,
                            contentDescription = "Página ${item.pageIndex + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(item.aspectRatio.coerceIn(0.05f, 10f))
                                .background(placeholderBg)
                        )
                    }

                    is ReaderRenderItem.SkippedPage -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isLight) Color(0xFFE5DDD0) else Color(0xFF1A1815),
                            border = BorderStroke(1.dp, colors.line.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp)
                                .clickable { pipeline.retryPage(item.pageIndex) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.reason,
                                    color = colors.muted,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = "Reintentar ↻",
                                    color = colors.gold2,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            if (!allPagesReady) {
                item(key = "ordered_tail_status", contentType = "tail_status") {
                    val nextPageIdx = snapshot.contiguousReadyCount
                    val blockingErrIdx = snapshot.firstBlockingErrorIndex
                    val hasBlockingError = blockingErrIdx != null && blockingErrIdx == nextPageIdx

                    var showSlowActions by remember(nextPageIdx) { mutableStateOf(false) }
                    LaunchedEffect(nextPageIdx, hasBlockingError) {
                        if (!hasBlockingError) {
                            showSlowActions = false
                            delay(5_000L)
                            showSlowActions = true
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isLight) Color(0xFFE6DEC9) else Color(0xFF191714),
                            border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (hasBlockingError) {
                                    Text(
                                        text = "No se pudo cargar la página ${nextPageIdx + 1}",
                                        color = barText,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "La descarga desde Telegram se interrumpió.",
                                        color = colors.muted,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = { pipeline.retryPage(nextPageIdx) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colors.gold,
                                                contentColor = Color(0xFF17110A)
                                            ),
                                            shape = RoundedCornerShape(20.dp)
                                        ) {
                                            Text(
                                                text = "Reintentar",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { pipeline.skipPage(nextPageIdx) },
                                            border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.4f)),
                                            shape = RoundedCornerShape(20.dp)
                                        ) {
                                            Text("Saltar página", color = colors.gold2, fontSize = 12.sp)
                                        }
                                    }
                                } else {
                                    CircularProgressIndicator(
                                        color = colors.gold,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = "Cargando página ${nextPageIdx + 1} de ${chapter.pages.size}…",
                                        color = barText,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Manteniendo el orden de lectura",
                                        color = colors.muted,
                                        fontSize = 11.sp
                                    )
                                    if (showSlowActions) {
                                        Spacer(Modifier.height(14.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            OutlinedButton(
                                                onClick = { pipeline.retryPage(nextPageIdx) },
                                                border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.45f)),
                                                shape = RoundedCornerShape(20.dp)
                                            ) {
                                                Text("Reintentar página", color = colors.gold2, fontSize = 12.sp)
                                            }
                                            OutlinedButton(
                                                onClick = { pipeline.skipPage(nextPageIdx) },
                                                border = BorderStroke(1.dp, colors.muted.copy(alpha = 0.4f)),
                                                shape = RoundedCornerShape(20.dp)
                                            ) {
                                                Text("Saltar", color = colors.muted, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (allPagesReady) {
                item(key = "chapter_end", contentType = "chapter_end") {
                    val cardBg = if (isLight) Color(0xFFE7DFD2) else Color(0xFF171512)
                    val titleColor = if (isLight) Color(0xFF33291D) else Color(0xFFEEE4D4)
                    val subColor = if (isLight) Color(0xFF776C5E) else Color(0xFFA9A096)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(colors.gold.copy(alpha = 0.14f), cardBg)
                                )
                            )
                            .padding(horizontal = 22.dp, vertical = 42.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .border(1.dp, colors.gold.copy(alpha = 0.5f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("✦", color = colors.gold2, fontSize = 20.sp)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "FIN DEL CAPÍTULO",
                            color = colors.gold,
                            fontSize = 9.sp,
                            letterSpacing = 2.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "¿Qué te pareció?",
                            color = titleColor,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 28.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Has llegado al final del capítulo ${chapter.number} de ${work.title}.",
                            color = subColor,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val prev = state.readerPrevChapter
                            val next = state.readerNextChapter
                            if (prev != null) {
                                OutlinedButton(
                                    onClick = { onOpenChapter(work, prev) },
                                    border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.45f)),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("← Cap. ${prev.number}", color = colors.gold2, fontSize = 12.sp)
                                }
                            }
                            OutlinedButton(
                                onClick = onBack,
                                border = BorderStroke(1.dp, subColor.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Volver a la obra", color = subColor, fontSize = 12.sp)
                            }
                            if (next != null) {
                                Button(
                                    onClick = { onOpenChapter(work, next) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.gold,
                                        contentColor = Color(0xFF17110A)
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Cap. ${next.number} →", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }

                        if (state.readerNextChapter == null) {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Has completado el último capítulo disponible.",
                                color = colors.gold2,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                item(key = "reader_comments", contentType = "comments") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isLight) Color(0xFFF1EADF) else Color(0xFF11100F))
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 28.dp)
                    ) {
                        CommentsSection(
                            threads = state.readerComments,
                            isLoading = state.readerCommentsLoading,
                            currentUser = state.currentUser,
                            publicProfile = state.publicProfile,
                            activeFrame = state.userActiveFrame,
                            placeholder = "¿Qué opinas de este capítulo?",
                            isPublishing = state.isPublishingComment,
                            onOpenLogin = onOpenLogin,
                            onOpenProfile = onOpenProfile,
                            onPublish = onPublishComment,
                            onToggleLike = onToggleCommentLike,
                            onDelete = onDeleteComment
                        )
                    }
                }
            }
        }
        }

        AnimatedVisibility(
            visible = uiVisible && snapshot.initialGateReady,
            enter = slideInVertically(initialOffsetY = { -it }),
            exit = slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = barBg,
                border = BorderStroke(1.dp, Color(0x14FFFFFF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReaderBarButton("←", btnBg, btnBorder, barText, onClick = onBack)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = work.title,
                            color = barText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val chapterSubtitle = if (allPagesReady) {
                            "Capítulo ${chapter.number} · ${chapter.pages.size} pág."
                        } else {
                            "Capítulo ${chapter.number} · Cargando ${snapshot.contiguousReadyCount}/${chapter.pages.size}"
                        }
                        Text(
                            text = chapterSubtitle,
                            color = colors.muted,
                            fontSize = 10.sp
                        )
                    }
                    ReaderBarButton("⚠️", btnBg, btnBorder, colors.gold, onClick = onOpenReport)
                    Spacer(Modifier.width(6.dp))
                    NebulaNightTopButton(
                        enabled = nightSettings.enabled,
                        isProcessing = nightRenderState.isProcessing,
                        isLightReader = isLight,
                        onClick = { nightSheetOpen = true }
                    )
                    Spacer(Modifier.width(6.dp))
                    ReaderBarButton(
                        text = if (isLight) "☾" else "☼",
                        bg = btnBg,
                        border = colors.gold.copy(alpha = 0.45f),
                        textColor = colors.gold2,
                        onClick = onToggleReaderTheme
                    )
                }
            }
        }

        NebulaNightProcessingIndicator(
            visible = resumeTargetReady && nightSettings.enabled && nightRenderState.isProcessing && !nightSheetOpen,
            renderState = nightRenderState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 22.dp)
        )

        AnimatedVisibility(
            visible = !resumeTargetReady,
            exit = fadeOut()
        ) {
            val gateTarget = if (clampedInitialPage > 0) {
                minOf(chapter.pages.size.coerceAtLeast(1), clampedInitialPage + 1)
            } else {
                minOf(2, chapter.pages.size.coerceAtLeast(1))
            }
            val readyNow = snapshot.contiguousReadyCount.coerceAtMost(gateTarget)
            var showGateRetry by remember(chapter.id) { mutableStateOf(false) }
            LaunchedEffect(chapter.id, resumeTargetReady) {
                if (!resumeTargetReady) {
                    delay(6_500L)
                    showGateRetry = true
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                NebulaLoaderOverlay(
                    message = if (clampedInitialPage > 0) {
                        "Retomando Capítulo ${chapter.number}…"
                    } else {
                        "Cargando Capítulo ${chapter.number}…"
                    },
                    subProgress = if (clampedInitialPage > 0) {
                        "Yendo a la página ${clampedInitialPage + 1} ($readyNow / $gateTarget · Total ${chapter.pages.size})"
                    } else {
                        "Preparando páginas ($readyNow / $gateTarget · Total ${chapter.pages.size})"
                    },
                    progressFraction = (readyNow.toFloat() / gateTarget.toFloat()).coerceAtLeast(0.15f)
                )
                Box(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(12.dp)
                ) {
                    ReaderBarButton("←", btnBg, btnBorder, barText, onClick = onBack)
                }
                if (showGateRetry) {
                    OutlinedButton(
                        onClick = {
                            pipeline.retryPage(snapshot.contiguousReadyCount)
                        },
                        border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 52.dp)
                    ) {
                        Text("Reintentar carga", color = colors.gold2, fontSize = 12.sp)
                    }
                }
            }
        }

        NebulaNightControlSheet(
            visible = nightSheetOpen && resumeTargetReady,
            settings = nightSettings,
            renderState = nightRenderState,
            onDismiss = { nightSheetOpen = false },
            onToggleEnabled = onToggleNebulaNight,
            onIntensityChange = onNebulaNightIntensity,
            onTogglePreserveColor = onNebulaNightPreserveColor,
            onRestoreOriginal = {
                nightSession.clearAllAndReset()
                onRestoreOriginalImages()
            }
        )
    }

    if (state.nebulaNightBetaDialogOpen) {
        NebulaNightBetaDialog(
            onConfirm = onConfirmNebulaNightBeta,
            onDismiss = onDismissNebulaNightBeta
        )
    }

    if (state.reportModalOpen) {
        var reportText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onCloseReport,
            containerColor = colors.surface,
            title = {
                Text(
                    text = "⚠️ Reportar un error",
                    color = colors.gold2,
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = "¿Falta una página? ¿No carga una imagen? Cuéntanos qué pasa para que lo solucionemos.",
                        color = colors.muted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = reportText,
                        onValueChange = { if (it.length <= 300) reportText = it },
                        placeholder = { Text("Ej: Falta la página 5...", color = colors.muted) },
                        minLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.gold,
                            unfocusedBorderColor = colors.line,
                            focusedTextColor = colors.text,
                            unfocusedTextColor = colors.text
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onSendReport(reportText) },
                    enabled = !state.reportSending,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.gold,
                        contentColor = Color(0xFF17110A)
                    )
                ) {
                    Text(if (state.reportSending) "Enviando..." else "Enviar Reporte", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onCloseReport) {
                    Text("Cancelar", color = colors.muted)
                }
            }
        )
    }
}

@Composable
private fun ReaderBarButton(
    text: String,
    bg: Color,
    border: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        onClick = onClick
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
