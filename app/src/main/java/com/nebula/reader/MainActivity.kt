package com.nebula.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nebula.reader.data.MainTab
import com.nebula.reader.data.NavDestination
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.NebulaViewModel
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
                        state.maintenanceNoticeWork != null ||
                        state.navStack.size > 1
                ) {
                    when {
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
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun NebulaRootScaffold(
    state: NebulaUiState,
    viewModel: NebulaViewModel
) {
    val colors = LocalNebulaColors.current
    val currentDest = state.currentDestination
    val isReader = currentDest is NavDestination.Reader
    val sortedGenres = remember(state.works) { viewModel.sortedGenres(state.works) }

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
                onBack = { viewModel.navigateBack() },
                onOpenChapter = { w, ch -> viewModel.openReader(w, ch, replaceCurrent = true) },
                onPageChanged = { idx ->
                    viewModel.updateReaderPageProgress(currentDest.comic, currentDest.chapter, idx)
                },
                onReachedLastPage = {
                    viewModel.checkChapterCompletionReward(currentDest.comic, currentDest.chapter)
                },
                onToggleReaderTheme = { viewModel.toggleReaderLight() },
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
            Column(modifier = Modifier.fillMaxSize()) {
                // Sticky Header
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
                        // Theme toggle logo button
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

                        // Search pill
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

                Box(modifier = Modifier.weight(1f)) {
                    when (currentDest) {
                        is NavDestination.Tab -> when (currentDest.tab) {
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
                                tab = currentDest.tab,
                                works = state.works,
                                onOpenSeries = { viewModel.openSeries(it) }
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
                                onOpenSeries = { viewModel.openSeries(it) }
                            )
                        }
                        is NavDestination.Genre -> GenreScreen(
                            genre = currentDest.genre,
                            works = state.works,
                            onOpenSeries = { viewModel.openSeries(it) },
                            onBackHome = { viewModel.navigateToTab(MainTab.HOME) }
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
                                viewModel.toggleCommentLike(commentId, currentDest.comicId, 0)
                            },
                            onDeleteComment = { commentId ->
                                viewModel.deleteComment(commentId, currentDest.comicId, 0)
                            },
                            onDismissMaintenance = { viewModel.dismissMaintenanceNotice() }
                        )
                        is NavDestination.PublicProfile -> PublicProfileScreen(
                            state = state,
                            onBack = { viewModel.navigateBack() }
                        )
                        is NavDestination.Reader -> Unit
                    }

                    // Search Results Overlay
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

            // Floating Glass Bottom Navigation Bar
            val activeTab = (currentDest as? NavDestination.Tab)?.tab
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, colors.line),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .fillMaxWidth()
                    .height(64.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val navItems = listOf(
                        Triple(MainTab.HOME, "⌂", "Inicio"),
                        Triple(MainTab.CATALOG, "✦", "Series"),
                        Triple(MainTab.RANKING, "☆", "Rankings"),
                        Triple(MainTab.CHAPTERS, "☰", "Capítulos"),
                        Triple(MainTab.PROFILE, "☻", "Perfil")
                    )
                    navItems.forEach { (tab, icon, label) ->
                        val selected = activeTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (selected) colors.gold.copy(alpha = 0.16f) else Color.Transparent
                                )
                                .clickable { viewModel.navigateToTab(tab) },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = icon,
                                    color = if (selected) colors.gold2 else colors.muted,
                                    fontSize = 19.sp
                                )
                                Text(
                                    text = label,
                                    color = if (selected) colors.gold2 else colors.muted,
                                    fontSize = 9.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }

        // Toast Pill
        AnimatedVisibility(
            visible = state.toastMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (isReader) 36.dp else 88.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFFEEE5D8),
                shadowElevation = 8.dp
            ) {
                Text(
                    text = state.toastMessage.orEmpty(),
                    color = Color(0xFF21170D),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}
