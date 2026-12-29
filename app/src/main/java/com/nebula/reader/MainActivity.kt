package com.nebula.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nebula.reader.ads.NebulaAdsManager
import com.nebula.reader.data.MainTab
import com.nebula.reader.data.NavDestination
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.NebulaViewModel
import kotlinx.coroutines.delay
import com.nebula.reader.ui.components.NebulaBottomNavBar
import com.nebula.reader.ui.components.nebulaFluidTransitionSpec
import com.nebula.reader.ui.components.rememberReducedMotionEnabled
import com.nebula.reader.ui.screens.CatalogScreen
import com.nebula.reader.ui.screens.DetailScreen
import com.nebula.reader.ui.screens.GenreScreen
import com.nebula.reader.ui.screens.HistoryScreen
import com.nebula.reader.ui.screens.HomeScreen
import com.nebula.reader.ui.screens.ProfileScreen
import com.nebula.reader.ui.screens.PublicProfileScreen
import com.nebula.reader.ui.screens.RankingScreen
import com.nebula.reader.ui.screens.ReaderScreen
import com.nebula.reader.ui.screens.WorkCoverImage
import com.nebula.reader.ui.theme.LocalNebulaColors
import com.nebula.reader.ui.theme.NebulaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: NebulaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            NebulaTheme(isDark = state.isDarkTheme) {
                BackHandler(
                    enabled = state.searchQuery.isNotBlank() ||
                        state.chestModalOpen ||
                        state.frameShopOpen ||
                        state.reportModalOpen ||
                        state.nebulaNightBetaDialogOpen ||
                        state.maintenanceNoticeWork != null ||
                        state.navStack.size > 1
                ) {
                    when {
                        state.nebulaNightBetaDialogOpen -> viewModel.dismissNebulaNightBeta()
                        state.reportModalOpen -> viewModel.setReportModalOpen(false)
                        state.frameShopOpen -> viewModel.setFrameShopOpen(false)
                        state.chestModalOpen -> viewModel.setChestModalOpen(false)
                        state.maintenanceNoticeWork != null -> viewModel.dismissMaintenanceNotice()
                        state.searchQuery.isNotBlank() -> viewModel.updateSearchQuery("")
                        else -> viewModel.navigateBack()
                    }
                }

                NebulaRootScaffold(
                    state = state,
                    viewModel = viewModel,
                    onNaturalTransition = {
                        NebulaAdsManager.tryShowInterstitial(activity = this@MainActivity)
                    },
                    onTestLoadAd = {
                        NebulaAdsManager.forceReload(this@MainActivity)
                    },
                    onTestShowAd = {
                        val msg = NebulaAdsManager.showInterstitialForTest(this@MainActivity)
                        viewModel.showToast(msg)
                    },
                    onTestResetCooldown = {
                        NebulaAdsManager.resetCooldown()
                        viewModel.showToast("Cooldown reiniciado")
                    }
                )
            }
        }

        // Inicialización única de Unity LevelPlay SDK 9.8.0 (solo Interstitial)
        NebulaAdsManager.initialize(this)
    }

    override fun onResume() {
        super.onResume()
        NebulaAdsManager.initialize(this)
    }

    override fun onDestroy() {
        NebulaAdsManager.detachActivity(this)
        super.onDestroy()
    }
}

private fun NavDestination.transitionKey(): String = when (this) {
    is NavDestination.Tab -> "tab_${tab.name}"
    is NavDestination.Genre -> "genre_$genre"
    NavDestination.History -> "history"
    is NavDestination.Detail -> "detail_$comicId"
    is NavDestination.Reader -> "reader_${comic.id}_${chapter.id}"
    is NavDestination.PublicProfile -> "pub_$uid"
}

@Composable
private fun NebulaRootScaffold(
    state: NebulaUiState,
    viewModel: NebulaViewModel,
    onNaturalTransition: () -> Unit = {},
    onTestLoadAd: () -> Unit = {},
    onTestShowAd: () -> Unit = {},
    onTestResetCooldown: () -> Unit = {}
) {
    val colors = LocalNebulaColors.current
    val currentDest = state.currentDestination
    val isReader = currentDest is NavDestination.Reader
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val sortedGenres = remember(state.works) { viewModel.sortedGenres(state.works) }
    val reduceMotion = rememberReducedMotionEnabled()
    val saveableStateHolder = rememberSaveableStateHolder()
    val backdropLayer = rememberGraphicsLayer()
    var backdropOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    // Detecta transiciones naturales fuera del lector para intentar mostrar Interstitial
    val latestState by rememberUpdatedState(state)
    var lastDestination by remember { mutableStateOf(currentDest) }
    LaunchedEffect(currentDest) {
        val from = lastDestination
        lastDestination = currentDest
        if (from == currentDest) return@LaunchedEffect
        if (currentDest is NavDestination.Reader) return@LaunchedEffect
        if (latestState.isLoadingHome || latestState.detailLoading) return@LaunchedEffect
        if (latestState.searchQuery.isNotBlank() ||
            latestState.chestModalOpen ||
            latestState.frameShopOpen ||
            latestState.reportModalOpen ||
            latestState.nebulaNightBetaDialogOpen ||
            latestState.maintenanceNoticeWork != null
        ) {
            return@LaunchedEffect
        }

        val isEligibleTransition =
            from is NavDestination.Detail ||
                from is NavDestination.Reader ||
                (from is NavDestination.Tab && currentDest is NavDestination.Tab && from.tab != currentDest.tab) ||
                ((from is NavDestination.Genre || from is NavDestination.History || from is NavDestination.PublicProfile) &&
                    currentDest is NavDestination.Tab)

        if (!isEligibleTransition) return@LaunchedEffect
        // Espera a que termine la transición visual fluida antes de evaluar el anuncio
        delay(280L)
        val live = latestState
        if (live.currentDestination !is NavDestination.Reader &&
            !live.isLoadingHome &&
            !live.detailLoading &&
            live.searchQuery.isBlank() &&
            !live.chestModalOpen &&
            !live.frameShopOpen &&
            !live.reportModalOpen &&
            !live.nebulaNightBetaDialogOpen &&
            live.maintenanceNoticeWork == null
        ) {
            onNaturalTransition()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
    ) {
        if (currentDest is NavDestination.Reader) {
            ReaderScreen(
                work = currentDest.comic,
                chapter = currentDest.chapter,
                state = state,
                initialPageIndex = currentDest.initialPageIndex,
                onBack = { viewModel.navigateBack() },
                onOpenChapter = { w, ch -> viewModel.openReader(w, ch, replaceCurrent = true) },
                onPageChanged = { idx ->
                    viewModel.updateReaderPageProgress(currentDest.comic, currentDest.chapter, idx)
                },
                onReachedLastPage = {
                    viewModel.checkChapterCompletionReward(currentDest.comic, currentDest.chapter)
                },
                onReadingTimeTick = { sec ->
                    viewModel.recordReadingTime(sec)
                },
                onToggleReaderTheme = { viewModel.toggleReaderLight() },
                onToggleNebulaNight = { viewModel.setNebulaNightEnabled(it) },
                onConfirmNebulaNightBeta = { viewModel.confirmNebulaNightBeta() },
                onDismissNebulaNightBeta = { viewModel.dismissNebulaNightBeta() },
                onNebulaNightIntensity = { viewModel.setNebulaNightIntensity(it) },
                onNebulaNightPreserveColor = { viewModel.setNebulaNightPreserveColor(it) },
                onRestoreOriginalImages = { viewModel.restoreOriginalReaderImages() },
                onOpenReport = { viewModel.setReportModalOpen(true) },
                onCloseReport = { viewModel.setReportModalOpen(false) },
                onSendReport = { msg ->
                    viewModel.sendReport(currentDest.comic.title, currentDest.chapter.number, msg)
                },
                onOpenLogin = { viewModel.navigateToTab(MainTab.PROFILE) },
                onOpenProfile = { uid -> viewModel.openPublicProfile(uid) },
                onPublishComment = { text, rId, rName ->
                    viewModel.publishComment(
                        currentDest.comic,
                        currentDest.chapter.number,
                        text,
                        rId,
                        rName
                    )
                },
                onToggleCommentLike = { commentId ->
                    viewModel.toggleCommentLike(
                        commentId,
                        currentDest.comic.id,
                        currentDest.chapter.number
                    )
                },
                onDeleteComment = { commentId ->
                    viewModel.deleteComment(
                        commentId,
                        currentDest.comic.id,
                        currentDest.chapter.number
                    )
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        backdropOriginInRoot = coords.positionInRoot()
                    }
                    .drawWithContent {
                        backdropLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(backdropLayer)
                    }
            ) {
                Surface(
                    color = colors.bg.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, colors.line.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFFE4B65F), Color(0xFFA96E2B))
                                    )
                                )
                                .clickable { viewModel.toggleTheme() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (state.isDarkTheme) "☼" else "☾",
                                color = Color(0xFF21170C),
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.width(10.dp))

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.line, RoundedCornerShape(24.dp))
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("⌕", color = colors.muted, fontSize = 18.sp)
                            Spacer(Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (state.searchQuery.isEmpty()) {
                                    Text("Buscar series", color = colors.muted, fontSize = 13.sp)
                                }
                                BasicTextField(
                                    value = state.searchQuery,
                                    onValueChange = { viewModel.updateSearchQuery(it) },
                                    singleLine = true,
                                    textStyle = TextStyle(color = colors.text, fontSize = 13.sp),
                                    cursorBrush = SolidColor(colors.gold2),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (state.searchQuery.isNotEmpty()) {
                                Text(
                                    text = "✕",
                                    color = colors.muted,
                                    fontSize = 14.sp,
                                    modifier = Modifier
                                        .clickable { viewModel.updateSearchQuery("") }
                                        .padding(start = 6.dp)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds()
                        .imePadding()
                ) {
                    // iOS-inspired Fluid Zoom / Hero Transition preserving section state across tabs
                    AnimatedContent(
                        targetState = currentDest,
                        contentKey = { it.transitionKey() },
                        transitionSpec = {
                            nebulaFluidTransitionSpec(reduceMotion = reduceMotion)
                        },
                        label = "nebulaFluidPageTransition"
                    ) { dest ->
                        saveableStateHolder.SaveableStateProvider(key = dest.transitionKey()) {
                        when (dest) {
                            is NavDestination.Tab -> when (dest.tab) {
                                MainTab.HOME -> HomeScreen(
                                    state = state,
                                    sortedGenres = sortedGenres,
                                    onOpenSeries = { viewModel.openSeries(it) },
                                    onContinueReading = { viewModel.resumeReading(it) },
                                    onOpenGenre = { viewModel.openGenre(it) },
                                    onOpenHistory = { viewModel.openHistory() },
                                    onNavigateTab = { viewModel.navigateToTab(it) }
                                )
                                MainTab.CATALOG, MainTab.CHAPTERS -> CatalogScreen(
                                    tab = dest.tab,
                                    works = state.works,
                                    onOpenSeries = { viewModel.openSeries(it) },
                                    readChapters = state.readChapters,
                                    seenWorkUpdates = state.seenWorkUpdates
                                )
                                MainTab.RANKING -> RankingScreen(
                                    works = state.works,
                                    onOpenSeries = { viewModel.openSeries(it) }
                                )
                                MainTab.PROFILE -> ProfileScreen(
                                    state = state,
                                    onSignIn = { e, p -> viewModel.signIn(e, p) },
                                    onRegister = { e, p -> viewModel.register(e, p) },
                                    onSignOut = { viewModel.signOut() },
                                    onOpenPublicProfile = { viewModel.openPublicProfile(it) },
                                    onOpenChest = { viewModel.setChestModalOpen(true) },
                                    onCloseChest = { viewModel.setChestModalOpen(false) },
                                    onSpinChest = { viewModel.openChest() },
                                    onOpenFrameShop = { viewModel.setFrameShopOpen(true) },
                                    onCloseFrameShop = { viewModel.setFrameShopOpen(false) },
                                    onBuyFrame = { viewModel.buyFrame(it) },
                                    onEquipFrame = { viewModel.equipFrame(it) },
                                    onCheckUsername = { viewModel.checkUsernameAvailability(it) },
                                    onSaveProfile = { u, a, done -> viewModel.saveProfileEdits(u, a, done) },
                                    onOpenSeries = { viewModel.openSeries(it) },
                                    onExploreTab = { viewModel.navigateToTab(it) }
                                )
                            }
                            is NavDestination.Genre -> GenreScreen(
                                genre = dest.genre,
                                works = state.works,
                                onOpenSeries = { viewModel.openSeries(it) },
                                onBackHome = { viewModel.navigateToTab(MainTab.HOME) },
                                readChapters = state.readChapters,
                                seenWorkUpdates = state.seenWorkUpdates
                            )
                            is NavDestination.History -> HistoryScreen(
                                historyIds = state.history,
                                works = state.works,
                                onOpenSeries = { viewModel.openSeries(it) },
                                onBack = { viewModel.navigateBack() }
                            )
                            is NavDestination.Detail -> DetailScreen(
                                state = state,
                                onBack = { viewModel.navigateBack() },
                                onToggleLibrary = { t, id -> viewModel.toggleLibrary(t, id) },
                                onStartReading = { w -> viewModel.resumeReading(w.id) },
                                onOpenChapter = { w, ch -> viewModel.openReader(w, ch) },
                                onMarkAllRead = { w -> viewModel.markAllChaptersRead(w) },
                                onSubmitRating = { w, v -> viewModel.submitRating(w, v) },
                                onOpenLogin = { viewModel.navigateToTab(MainTab.PROFILE) },
                                onOpenProfile = { uid -> viewModel.openPublicProfile(uid) },
                                onPublishComment = { w, txt, rId, rName ->
                                    viewModel.publishComment(w, 0, txt, rId, rName)
                                },
                                onToggleCommentLike = { commentId ->
                                    viewModel.toggleCommentLike(commentId, dest.comicId, 0)
                                },
                                onDeleteComment = { commentId ->
                                    viewModel.deleteComment(commentId, dest.comicId, 0)
                                },
                                onDismissMaintenance = { viewModel.dismissMaintenanceNotice() }
                            )
                            is NavDestination.PublicProfile -> PublicProfileScreen(
                                state = state,
                                onBack = { viewModel.navigateBack() }
                            )
                            is NavDestination.Reader -> Unit
                        }
                        }
                    }

                    val q = state.searchQuery.trim().lowercase()
                    if (q.isNotEmpty()) {
                        val results = remember(q, state.works) {
                            state.works.filter { w ->
                                w.title.lowercase().contains(q) ||
                                    w.author.lowercase().contains(q) ||
                                    w.genres.any { it.lowercase().contains(q) } ||
                                    w.altTitles.any { it.lowercase().contains(q) }
                            }
                        }
                        Surface(
                            color = colors.surface.copy(alpha = 0.98f),
                            border = BorderStroke(1.dp, colors.line),
                            shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                        ) {
                            if (results.isEmpty()) {
                                Text(
                                    text = "No se encontraron series.",
                                    color = colors.muted,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(20.dp)
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(340.dp)
                                ) {
                                    items(results.take(25), key = { it.id }) { work ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { viewModel.openSeries(work.id) }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            WorkCoverImage(
                                                coverId = work.cover,
                                                contentDescription = work.title,
                                                targetWidthPx = 160,
                                                targetHeightPx = 220,
                                                modifier = Modifier
                                                    .width(42.dp)
                                                    .height(56.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = work.title,
                                                    color = colors.text,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${work.type} · ★ ${work.avgRatingLabel}",
                                                    color = colors.muted,
                                                    fontSize = 11.sp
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
        }

        if (!isReader) {
            val activeTab = (currentDest as? NavDestination.Tab)?.tab
            AnimatedVisibility(
                visible = !isImeVisible,
                enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut(tween(150)) + slideOutVertically(targetOffsetY = { it / 2 }),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                NebulaBottomNavBar(
                    activeTab = activeTab,
                    reduceMotion = reduceMotion,
                    backdropLayer = backdropLayer,
                    backdropOriginInRoot = backdropOriginInRoot,
                    onSelectTab = { tab ->
                        if (activeTab != tab || state.searchQuery.isNotBlank() || state.navStack.size > 1) {
                            viewModel.navigateToTab(tab)
                        }
                    }
                )
            }
        }

        // Botón temporal de pruebas de Unity LevelPlay (desactivar con ENABLE_LEVELPLAY_TEST_BUTTON = false)
        if (!isReader && !isImeVisible && NebulaConfig.ENABLE_LEVELPLAY_TEST_BUTTON) {
            val adsDebug by NebulaAdsManager.debugState.collectAsStateWithLifecycle()
            var showAdsDialog by remember { mutableStateOf(false) }
            val dotColor = when {
                adsDebug.isAdReady -> Color(0xFF4ADE80)
                adsDebug.lastError.isNotBlank() && !adsDebug.isLoading && !adsDebug.isInitializing -> Color(0xFFF87171)
                else -> colors.gold2
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, colors.gold.copy(alpha = 0.65f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 14.dp, bottom = 92.dp)
                    .clickable { showAdsDialog = true }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Test Ads",
                        color = colors.gold2,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (showAdsDialog) {
                val cooldownSec = NebulaAdsManager.remainingCooldownMs() / 1000L
                AlertDialog(
                    onDismissRequest = { showAdsDialog = false },
                    containerColor = colors.surface,
                    title = {
                        Text(
                            text = "Prueba Unity LevelPlay",
                            color = colors.gold2,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = "Estado: ${adsDebug.status}",
                                color = dotColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "App Key: ${NebulaConfig.LEVELPLAY_APP_KEY}\nAd Unit: ${NebulaConfig.LEVELPLAY_INTERSTITIAL_AD_UNIT_ID}\nInicializado: ${if (adsDebug.isInitialized) "Sí" else "No"}\nListo: ${if (adsDebug.isAdReady) "Sí" else "No"}\nRed: ${adsDebug.lastNetwork.ifBlank { "-" }}\nCooldown: ${cooldownSec}s",
                                color = colors.text,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                            if (adsDebug.lastError.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Último error:\n${adsDebug.lastError}",
                                    color = Color(0xFFF87171),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    showAdsDialog = false
                                    onTestShowAd()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.gold,
                                    contentColor = Color(0xFF17110A)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Mostrar anuncio", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = onTestLoadAd,
                                border = BorderStroke(1.dp, colors.line),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cargar / Reintentar", color = colors.text, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = onTestResetCooldown,
                                border = BorderStroke(1.dp, colors.line),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Reiniciar cooldown (5m)", color = colors.muted, fontSize = 11.sp)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Eventos recientes:",
                                color = colors.gold2,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            if (adsDebug.recentEvents.isEmpty()) {
                                Text(
                                    text = "Sin eventos aún.",
                                    color = colors.muted,
                                    fontSize = 10.sp
                                )
                            } else {
                                adsDebug.recentEvents.forEach { ev ->
                                    Text(
                                        text = "• $ev",
                                        color = colors.muted,
                                        fontSize = 10.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAdsDialog = false }) {
                            Text("Cerrar", color = colors.gold2)
                        }
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = state.toastMessage != null,
            enter = fadeIn(tween(220)) + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (isReader || isImeVisible) 32.dp else 94.dp)
        ) {
            val msg = state.toastMessage.orEmpty()
            val isCoinToast = msg.contains("🪙") && msg.contains("+")
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (isCoinToast) Color(0xFF1D160B) else Color(0xFFEEE5D8),
                border = if (isCoinToast) BorderStroke(1.5.dp, Color(0xFFE7B96F)) else null,
                shadowElevation = if (isCoinToast) 12.dp else 8.dp
            ) {
                Text(
                    text = msg,
                    color = if (isCoinToast) Color(0xFFF6D693) else Color(0xFF21170D),
                    fontSize = 12.sp,
                    fontWeight = if (isCoinToast) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}
