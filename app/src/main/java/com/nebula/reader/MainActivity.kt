package com.nebula.reader

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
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
                    viewModel = viewModel
                )
            }
        }

        val adPrefs = getSharedPreferences("nebula_ad_prefs", Context.MODE_PRIVATE)
        val openCount = adPrefs.getInt("open_count", 0) + 1
        adPrefs.edit().putInt("open_count", openCount).apply()
        if (openCount % 2 == 0) {
            showAdsterraInterstitial()
        }
    }

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()

    private fun openExternalUrl(uri: Uri) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun showAdsterraInterstitial() {
        val baseUrl = "https://nebula.cristiandeniz668.workers.dev/"
        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        dialog.setCancelable(false)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(android.graphics.Color.parseColor("#E6000000"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(dpToPx(16), dpToPx(24), dpToPx(16), dpToPx(24))
        }

        val closeButton = Button(this).apply {
            text = "Cerrar X"
            visibility = View.INVISIBLE
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(android.graphics.Color.parseColor("#33FFFFFF"))
            setPadding(dpToPx(14), dpToPx(6), dpToPx(14), dpToPx(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
                bottomMargin = dpToPx(12)
            }
        }

        val webView = WebView(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(dpToPx(300), dpToPx(250)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadsImagesAutomatically = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                setSupportMultipleWindows(true)
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val urlStr = uri.toString()
                    if ((request.hasGesture() || request.isForMainFrame) &&
                        urlStr != baseUrl &&
                        !urlStr.startsWith("about:")
                    ) {
                        openExternalUrl(uri)
                        return true
                    }
                    return false
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    val tempWebView = WebView(this@MainActivity)
                    tempWebView.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            v: WebView?,
                            req: WebResourceRequest?
                        ): Boolean {
                            req?.url?.let { openExternalUrl(it) }
                            tempWebView.destroy()
                            return true
                        }
                    }
                    transport.webView = tempWebView
                    resultMsg.sendToTarget()
                    return true
                }
            }
        }

        val adHtml = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <style>
                html, body {
                  margin: 0;
                  padding: 0;
                  width: 100%;
                  height: 100%;
                  background-color: #000000;
                  display: flex;
                  align-items: center;
                  justify-content: center;
                  overflow: hidden;
                }
              </style>
            </head>
            <body>
            <script>
              atOptions = {
                'key' : '0a4d5a825ac040740b6a4ea335924a63',
                'format' : 'iframe',
                'height' : 250,
                'width' : 300,
                'params' : {}
              };
            </script>
            <script data-cfasync="false" src="https://bauval.org/22/0a4d5a825ac040740b6a4ea335924a63"></script>
            </body>
            </html>
        """.trimIndent()

        webView.loadDataWithBaseURL(baseUrl, adHtml, "text/html", "UTF-8", null)

        val handler = Handler(Looper.getMainLooper())
        val showCloseRunnable = Runnable {
            if (!isFinishing && !isDestroyed && dialog.isShowing) {
                closeButton.visibility = View.VISIBLE
            }
        }
        handler.postDelayed(showCloseRunnable, 3000L)

        closeButton.setOnClickListener {
            dialog.dismiss()
        }
        dialog.setOnDismissListener {
            handler.removeCallbacks(showCloseRunnable)
            runCatching {
                webView.stopLoading()
                webView.destroy()
            }
        }

        container.addView(closeButton)
        container.addView(webView)
        dialog.setContentView(container)
        dialog.show()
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
    viewModel: NebulaViewModel
) {
    val colors = LocalNebulaColors.current
    val currentDest = state.currentDestination
    val isReader = currentDest is NavDestination.Reader
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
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
            Column(modifier = Modifier.fillMaxSize()) {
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
                        .imePadding()
                ) {
                    // Page enter animation matching Nébula web pageIn (.36s ease + upward slide)
                    AnimatedContent(
                        targetState = currentDest,
                        contentKey = { it.transitionKey() },
                        transitionSpec = {
                            (fadeIn(animationSpec = tween(320, easing = FastOutSlowInEasing)) +
                                slideInVertically(animationSpec = tween(320, easing = FastOutSlowInEasing)) { 28 })
                                .togetherWith(fadeOut(animationSpec = tween(140)))
                        },
                        label = "nebulaPageTransition"
                    ) { dest ->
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

                // Docked Glass Bottom Navigation Bar inside Column so it never overlaps screen content
                val activeTab = (currentDest as? NavDestination.Tab)?.tab
                AnimatedVisibility(visible = !isImeVisible) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.bg)
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = colors.surface.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, colors.line),
                            shadowElevation = 14.dp,
                            modifier = Modifier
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
                                    val iconScale by animateFloatAsState(
                                        targetValue = if (selected) 1.15f else 1.0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        ),
                                        label = "navScale"
                                    )
                                    val iconOffset by animateDpAsState(
                                        targetValue = if (selected) (-2).dp else 0.dp,
                                        animationSpec = tween(220),
                                        label = "navOffset"
                                    )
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
                                            if (selected) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(18.dp)
                                                        .height(2.dp)
                                                        .clip(RoundedCornerShape(2.dp))
                                                        .background(colors.gold2)
                                                )
                                                Spacer(Modifier.height(2.dp))
                                            }
                                            Text(
                                                text = icon,
                                                color = if (selected) colors.gold2 else colors.muted,
                                                fontSize = 19.sp,
                                                modifier = Modifier
                                                    .offset(y = iconOffset)
                                                    .graphicsLayer {
                                                        scaleX = iconScale
                                                        scaleY = iconScale
                                                    }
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
                }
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
