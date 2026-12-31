package com.nebula.reader

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.nebula.reader.ads.NebulaAdsManager
import com.nebula.reader.data.LibraryListType
import com.nebula.reader.data.MainTab
import com.nebula.reader.data.NavDestination
import com.nebula.reader.data.NebulaPrefs
import com.nebula.reader.notifications.NebulaNotificationHelper
import com.nebula.reader.security.AdBlockDetector
import com.nebula.reader.security.AdBlockIssueType
import com.nebula.reader.security.AdBlockNoticeDialog
import com.nebula.reader.ui.NebulaUiState
import com.nebula.reader.ui.NebulaViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.nebula.reader.ui.components.NebulaBottomNavBar
import com.nebula.reader.ui.components.nebulaFluidTransitionSpec
import com.nebula.reader.ui.components.rememberReducedMotionEnabled
import com.nebula.reader.ui.screens.CatalogScreen
import com.nebula.reader.ui.screens.DetailScreen
import com.nebula.reader.ui.screens.GenreScreen
import com.nebula.reader.ui.screens.HistoryScreen
import com.nebula.reader.ui.screens.HomeScreen
import com.nebula.reader.ui.screens.LocalNetworkRecoveryVersion
import com.nebula.reader.ui.screens.ProfileScreen
import com.nebula.reader.ui.screens.PublicProfileScreen
import com.nebula.reader.ui.screens.RankingScreen
import com.nebula.reader.ui.screens.ReaderScreen
import com.nebula.reader.ui.screens.WorkCoverImage
import com.nebula.reader.ui.theme.LocalNebulaColors
import com.nebula.reader.ui.theme.NebulaTheme
import com.nebula.reader.update.NebulaUpdateDialog
import com.nebula.reader.update.NebulaUpdateManager
import com.nebula.reader.update.UpdateCheckOutcome
import com.nebula.reader.update.UpdateStage

class MainActivity : ComponentActivity() {

    private val viewModel: NebulaViewModel by viewModels()
    private var systemNotificationsGrantedState by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NebulaNotificationHelper.ensureNotificationChannel(this)
        systemNotificationsGrantedState = NebulaNotificationHelper.hasNotificationPermission(this)
        // Comprobación inmediata de VPN antes de renderizar la UI para evitar cualquier destello
        AdBlockDetector.refreshVpnState(this)
        if (savedInstanceState == null) {
            handleNotificationIntent(intent)
        }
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
                    systemNotificationsGranted = systemNotificationsGrantedState,
                    onSystemNotificationsGrantedChanged = { granted ->
                        systemNotificationsGrantedState = granted
                    },
                    onSectionInteraction = {
                        NebulaAdsManager.registerSectionInteraction(this@MainActivity)
                    },
                    onRetryAdBlockCheck = {
                        NebulaAdsManager.retryAfterAdBlockCheck(this@MainActivity)
                    }
                )
            }
        }

        // Inicialización única de Unity LevelPlay SDK 9.8.0 (solo Interstitial)
        if (savedInstanceState == null) {
            NebulaAdsManager.onAppOpened(this)
        } else {
            NebulaAdsManager.initialize(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val workId = (
            intent?.getStringExtra(NebulaNotificationHelper.EXTRA_WORK_ID)
                ?: intent?.getStringExtra("workId")
            )
            ?.trim()
            .orEmpty()
        if (workId.isNotBlank()) {
            intent?.removeExtra(NebulaNotificationHelper.EXTRA_WORK_ID)
            intent?.removeExtra("workId")
            intent?.removeExtra("chapterId")
            intent?.removeExtra("chapterNumber")
            viewModel.openSeries(workId)
        }
    }

    override fun onStart() {
        super.onStart()
        AdBlockDetector.startMonitoring(this)
    }

    override fun onResume() {
        super.onResume()
        val previouslyGranted = systemNotificationsGrantedState
        val nowGranted = NebulaNotificationHelper.hasNotificationPermission(this)
        systemNotificationsGrantedState = nowGranted
        if (previouslyGranted != nowGranted) {
            viewModel.refreshNotificationTokenIfEnabled()
        }
        AdBlockDetector.refreshVpnState(this)
        lifecycleScope.launch {
            AdBlockDetector.recheckDnsState(this@MainActivity)
        }
        NebulaUpdateManager.onResumeCheckInstallPermission(this)
        NebulaAdsManager.initialize(this)
    }

    override fun onStop() {
        AdBlockDetector.stopMonitoring()
        super.onStop()
    }

    override fun onDestroy() {
        AdBlockDetector.stopMonitoring()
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
    systemNotificationsGranted: Boolean,
    onSystemNotificationsGrantedChanged: (Boolean) -> Unit,
    onSectionInteraction: () -> Unit = {},
    onRetryAdBlockCheck: () -> Unit = {}
) {
    val colors = LocalNebulaColors.current
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()
    val prefs = remember(context) { NebulaPrefs(context.applicationContext) }
    val adBlockState by AdBlockDetector.state.collectAsStateWithLifecycle()
    val dnsConfigVersion by AdBlockDetector.dnsConfigVersion.collectAsStateWithLifecycle()
    val updateState by NebulaUpdateManager.state.collectAsStateWithLifecycle()
    var adBlockCooldownOk by remember { mutableStateOf(prefs.canShowAdBlockNoticeNow()) }
    var adBlockDismissedThisSession by remember { mutableStateOf(false) }
    var adBlockStillBlockedHint by remember { mutableStateOf(false) }
    var startupNotificationCheckDone by rememberSaveable { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val effectiveGranted = granted && NebulaNotificationHelper.hasNotificationPermission(context)
        onSystemNotificationsGrantedChanged(effectiveGranted)
        viewModel.refreshNotificationTokenIfEnabled()
        if (!effectiveGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            viewModel.showToast("Permiso de notificaciones rechazado. Puedes activarlo en tu perfil o en Ajustes.")
        }
    }
    fun ensureNotificationPermissionPrompt(openSettingsIfBlocked: Boolean = false) {
        val currentGranted = NebulaNotificationHelper.hasNotificationPermission(context)
        onSystemNotificationsGrantedChanged(currentGranted)
        if (currentGranted) {
            viewModel.refreshNotificationTokenIfEnabled()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activity != null) {
            if (NebulaNotificationHelper.canRequestRuntimePermission(activity, prefs)) {
                prefs.notificationPermissionRequestedOnce = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (openSettingsIfBlocked) {
                viewModel.showToast("Activa las notificaciones de Nébula en los ajustes del sistema.")
                NebulaNotificationHelper.openAppNotificationSettings(context)
            }
        } else if (openSettingsIfBlocked) {
            viewModel.showToast("Activa las notificaciones de Nébula en los ajustes del sistema.")
            NebulaNotificationHelper.openAppNotificationSettings(context)
        }
    }
    val currentDest = state.currentDestination
    val isReader = currentDest is NavDestination.Reader
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val sortedGenres = remember(state.works) { viewModel.sortedGenres(state.works) }
    val reduceMotion = rememberReducedMotionEnabled()
    val saveableStateHolder = rememberSaveableStateHolder()
    val backdropLayer = rememberGraphicsLayer()
    var backdropOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    val latestAdBlockState by rememberUpdatedState(adBlockState)
    val latestUpdateState by rememberUpdatedState(updateState)
    var wasVpnActive by remember { mutableStateOf(adBlockState.isVpnActive) }
    var wasOnline by remember { mutableStateOf(adBlockState.isOnline) }
    var pendingRecoveryAfterVpn by remember { mutableStateOf(false) }
    var networkRecoveryVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(dnsConfigVersion) {
        if (dnsConfigVersion > 0) {
            delay(250L)
            AdBlockDetector.recheckDnsState(context)
        }
    }

    LaunchedEffect(adBlockState.issue, adBlockState.isVpnActive) {
        if (adBlockState.isVpnActive) {
            adBlockStillBlockedHint = false
            pendingRecoveryAfterVpn = true
            NebulaAdsManager.cancelPendingStartupAd()
        } else if (wasVpnActive) {
            // Recuperación automática cuando el usuario desactiva la VPN
            adBlockStillBlockedHint = false
            pendingRecoveryAfterVpn = true
            if (adBlockState.issue == AdBlockIssueType.PRIVATE_DNS) {
                NebulaAdsManager.cancelPendingStartupAd()
                viewModel.showToast("VPN desactivada. Revisa tu configuración DNS para continuar.")
            } else {
                onRetryAdBlockCheck()
                viewModel.showToast("VPN desactivada. Acceso restaurado.")
            }
        } else if (adBlockState.issue == AdBlockIssueType.PRIVATE_DNS) {
            NebulaAdsManager.cancelPendingStartupAd()
        }
        wasVpnActive = adBlockState.isVpnActive

        if (adBlockState.issue != AdBlockIssueType.NONE) {
            adBlockCooldownOk = prefs.canShowAdBlockNoticeNow()
        } else {
            adBlockStillBlockedHint = false
        }
    }

    // Espera a que la red se estabilice tras desactivar la VPN o recuperar Internet para recargar
    // catálogo, biblioteca de usuario, ficha abierta y portadas pendientes.
    LaunchedEffect(adBlockState.isVpnActive, adBlockState.isOnline, pendingRecoveryAfterVpn) {
        if (adBlockState.isVpnActive) {
            wasOnline = adBlockState.isOnline
            return@LaunchedEffect
        }

        val cameBackOnline = adBlockState.isOnline && !wasOnline
        wasOnline = adBlockState.isOnline

        if (pendingRecoveryAfterVpn && adBlockState.isOnline) {
            delay(250L)
            if (!AdBlockDetector.refreshVpnState(context)) {
                val dnsRes = AdBlockDetector.recheckDnsState(context)
                viewModel.onNetworkRecovered(forceRefresh = true)
                networkRecoveryVersion++
                if (dnsRes.issue != AdBlockIssueType.PRIVATE_DNS && !dnsRes.isVpnActive) {
                    onRetryAdBlockCheck()
                }
                pendingRecoveryAfterVpn = false
            }
        } else if (pendingRecoveryAfterVpn && !adBlockState.isOnline) {
            delay(1800L)
            if (!AdBlockDetector.refreshVpnState(context)) {
                val dnsRes = AdBlockDetector.recheckDnsState(context)
                viewModel.onNetworkRecovered(forceRefresh = true)
                networkRecoveryVersion++
                if (dnsRes.issue != AdBlockIssueType.PRIVATE_DNS && !dnsRes.isVpnActive) {
                    onRetryAdBlockCheck()
                }
            }
        } else if (cameBackOnline) {
            delay(200L)
            if (!AdBlockDetector.refreshVpnState(context)) {
                AdBlockDetector.recheckDnsState(context)
                viewModel.onNetworkRecovered(forceRefresh = false)
                networkRecoveryVersion++
            }
        }
    }

    // Comprobación automática de actualizaciones en GitHub Releases al iniciar (sin bloquear si falla)
    LaunchedEffect(adBlockState.isVpnActive, adBlockState.issue) {
        if (!adBlockState.isVpnActive && adBlockState.issue != AdBlockIssueType.PRIVATE_DNS) {
            delay(1200L)
            NebulaUpdateManager.checkForUpdates(context, manual = false)
        }
    }

    // Comprobación y solicitud automática de permiso POST_NOTIFICATIONS al iniciar (una sola vez en Android 13+)
    LaunchedEffect(
        adBlockState.isVpnActive,
        adBlockState.issue,
        updateState.release?.isMandatory
    ) {
        if (startupNotificationCheckDone) return@LaunchedEffect
        val blockersActive = adBlockState.isVpnActive ||
            adBlockState.issue == AdBlockIssueType.PRIVATE_DNS ||
            updateState.release?.isMandatory == true
        if (blockersActive) return@LaunchedEffect

        val currentGranted = NebulaNotificationHelper.hasNotificationPermission(context)
        onSystemNotificationsGrantedChanged(currentGranted)
        startupNotificationCheckDone = true

        if (currentGranted) {
            viewModel.refreshNotificationTokenIfEnabled()
            return@LaunchedEffect
        }

        if (state.notificationsEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity != null &&
            !prefs.notificationPermissionRequestedOnce
        ) {
            delay(350L)
            if (NebulaNotificationHelper.canRequestRuntimePermission(activity, prefs)) {
                prefs.notificationPermissionRequestedOnce = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Sincroniza disponibilidad real para nunca mostrar anuncios dentro del lector, modales o bloqueo VPN/DNS/actualización
    val latestState by rememberUpdatedState(state)
    LaunchedEffect(Unit) {
        NebulaAdsManager.setCanShowAdNowProvider {
            val live = latestState
            val netBlock = latestAdBlockState
            val upd = latestUpdateState
            !netBlock.isVpnActive &&
                netBlock.issue != AdBlockIssueType.PRIVATE_DNS &&
                netBlock.issue != AdBlockIssueType.VPN_INTERFERENCE &&
                !(upd.isDialogVisible || upd.release?.isMandatory == true) &&
                live.currentDestination !is NavDestination.Reader &&
                live.searchQuery.isBlank() &&
                !live.chestModalOpen &&
                !live.frameShopOpen &&
                !live.reportModalOpen &&
                !live.nebulaNightBetaDialogOpen &&
                live.maintenanceNoticeWork == null
        }
    }

    // Registra interacciones entre secciones fuera del lector (>10 dispara interstitial si hay cooldown cumplido)
    var lastDestination by remember { mutableStateOf(currentDest) }
    LaunchedEffect(currentDest) {
        val from = lastDestination
        lastDestination = currentDest
        if (currentDest is NavDestination.Reader) {
            NebulaAdsManager.cancelPendingStartupAd()
            return@LaunchedEffect
        }
        if (from == currentDest) return@LaunchedEffect

        val isEligibleInteraction =
            from is NavDestination.Detail ||
                from is NavDestination.Reader ||
                (from is NavDestination.Tab && currentDest is NavDestination.Tab && from.tab != currentDest.tab) ||
                ((from is NavDestination.Genre || from is NavDestination.History || from is NavDestination.PublicProfile) &&
                    currentDest is NavDestination.Tab) ||
                (from is NavDestination.Tab &&
                    (currentDest is NavDestination.Detail ||
                        currentDest is NavDestination.Genre ||
                        currentDest is NavDestination.History ||
                        currentDest is NavDestination.PublicProfile))

        if (!isEligibleInteraction) return@LaunchedEffect
        // Espera a que termine la transición fluida antes de evaluar el anuncio
        delay(280L)
        val live = latestState
        val netBlock = latestAdBlockState
        val upd = latestUpdateState
        if (!netBlock.isVpnActive &&
            netBlock.issue != AdBlockIssueType.PRIVATE_DNS &&
            netBlock.issue != AdBlockIssueType.VPN_INTERFERENCE &&
            !(upd.isDialogVisible || upd.release?.isMandatory == true) &&
            live.currentDestination !is NavDestination.Reader &&
            !live.isLoadingHome &&
            !live.detailLoading &&
            live.searchQuery.isBlank() &&
            !live.chestModalOpen &&
            !live.frameShopOpen &&
            !live.reportModalOpen &&
            !live.nebulaNightBetaDialogOpen &&
            live.maintenanceNoticeWork == null
        ) {
            onSectionInteraction()
        }
    }

    CompositionLocalProvider(LocalNetworkRecoveryVersion provides networkRecoveryVersion) {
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
                onPublishComment = { text, rId, rName, onResult ->
                    viewModel.publishComment(
                        comic = currentDest.comic,
                        chapter = currentDest.chapter.number,
                        text = text,
                        replyToId = rId,
                        replyToName = rName,
                        onResult = onResult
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
                                    onExploreTab = { viewModel.navigateToTab(it) },
                                    installedVersionLabel = "v${updateState.installedVersionName}",
                                    systemNotificationsGranted = systemNotificationsGranted,
                                    isCheckingUpdates = updateState.stage == UpdateStage.CHECKING,
                                    onCheckForUpdates = {
                                        coroutineScope.launch {
                                            when (val outcome = NebulaUpdateManager.checkForUpdates(context, manual = true)) {
                                                UpdateCheckOutcome.UpToDate ->
                                                    viewModel.showToast("Ya tienes la última versión de Nébula.")
                                                is UpdateCheckOutcome.Failed ->
                                                    viewModel.showToast(outcome.message)
                                                else -> Unit
                                            }
                                        }
                                    },
                                    onToggleNotifications = { enabled ->
                                        if (enabled) {
                                            if (NebulaNotificationHelper.hasNotificationPermission(context)) {
                                                viewModel.setNotificationsEnabled(true)
                                                onSystemNotificationsGrantedChanged(true)
                                            } else {
                                                if (!state.notificationsEnabled) {
                                                    viewModel.setNotificationsEnabled(true)
                                                }
                                                ensureNotificationPermissionPrompt(openSettingsIfBlocked = true)
                                            }
                                        } else {
                                            viewModel.setNotificationsEnabled(false)
                                        }
                                    }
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
                                onToggleLibrary = { t, id ->
                                    val willFollow = t == LibraryListType.FOLLOWING && !state.following.contains(id)
                                    viewModel.toggleLibrary(t, id)
                                    if (willFollow && state.notificationsEnabled) {
                                        ensureNotificationPermissionPrompt()
                                        viewModel.refreshNotificationTokenIfEnabled()
                                    }
                                },
                                onStartReading = { w -> viewModel.resumeReading(w.id) },
                                onOpenChapter = { w, ch -> viewModel.openReader(w, ch) },
                                onMarkAllRead = { w, chapters -> viewModel.markAllChaptersRead(w, chapters) },
                                onMarkAllUnread = { w, chapters -> viewModel.markAllChaptersUnread(w, chapters) },
                                onSubmitRating = { w, v -> viewModel.submitRating(w, v) },
                                onOpenLogin = { viewModel.navigateToTab(MainTab.PROFILE) },
                                onOpenProfile = { uid -> viewModel.openPublicProfile(uid) },
                                onPublishComment = { w, txt, rId, rName, onResult ->
                                    viewModel.publishComment(w, 0, txt, rId, rName, onResult)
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

        val isVpnBlocked = adBlockState.isVpnActive
        val isMandatoryDnsBlock = adBlockState.issue == AdBlockIssueType.PRIVATE_DNS
        val isMandatoryUpdateBlocked = updateState.release?.isMandatory == true
        val isMandatoryDnsOrVpnBlock = isVpnBlocked || isMandatoryDnsBlock
        val activeDialogIssue = if (isVpnBlocked) {
            AdBlockIssueType.VPN_INTERFERENCE
        } else {
            adBlockState.issue
        }

        // Bloquea el botón atrás cuando hay una VPN activa, DNS bloqueador o actualización obligatoria
        BackHandler(enabled = isMandatoryDnsOrVpnBlock || isMandatoryUpdateBlocked) {
            // Bloqueo obligatorio: no se puede descartar sin resolver el requisito.
        }

        val showAdBlockDialog =
            activeDialogIssue != AdBlockIssueType.NONE &&
                (isVpnBlocked ||
                    isMandatoryDnsBlock ||
                    (!isMandatoryUpdateBlocked &&
                        !updateState.isDialogVisible &&
                        !adBlockDismissedThisSession &&
                        adBlockCooldownOk &&
                        !isReader &&
                        !state.isLoadingHome &&
                        !state.detailLoading &&
                        state.searchQuery.isBlank() &&
                        !state.chestModalOpen &&
                        !state.frameShopOpen &&
                        !state.reportModalOpen &&
                        !state.nebulaNightBetaDialogOpen &&
                        state.maintenanceNoticeWork == null))

        // Capa opaca total cuando la VPN está activa, el DNS bloquea anuncios o existe una actualización obligatoria
        if (isVpnBlocked || isMandatoryDnsBlock || isMandatoryUpdateBlocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.bg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { }
            )
        }

        if (showAdBlockDialog) {
            AdBlockNoticeDialog(
                issue = activeDialogIssue,
                isChecking = adBlockState.isChecking,
                showStillBlockedHint = adBlockStillBlockedHint,
                onRetry = {
                    coroutineScope.launch {
                        adBlockStillBlockedHint = false
                        val res = AdBlockDetector.checkNow(context)
                        if (res.isVpnActive) {
                            adBlockStillBlockedHint = true
                            return@launch
                        }
                        if (!res.isOnline) {
                            viewModel.showToast("Sin conexión a Internet.")
                        } else if (res.issue == AdBlockIssueType.NONE) {
                            onRetryAdBlockCheck()
                            viewModel.showToast("¡Conexión verificada! No se detectó bloqueo.")
                        } else {
                            adBlockStillBlockedHint = true
                        }
                    }
                },
                onDismiss = {
                    if (!isMandatoryDnsOrVpnBlock) {
                        prefs.lastAdBlockNoticeShownAtMillis = System.currentTimeMillis()
                        adBlockCooldownOk = false
                        adBlockDismissedThisSession = true
                        adBlockStillBlockedHint = false
                        AdBlockDetector.clearActiveIssue()
                    }
                }
            )
        }

        val showUpdateDialog = !isVpnBlocked &&
            !isMandatoryDnsBlock &&
            updateState.release != null &&
            (isMandatoryUpdateBlocked ||
                (updateState.isDialogVisible &&
                    (updateState.isManualCheck || (!isReader && !state.isLoadingHome && !state.detailLoading))))

        if (showUpdateDialog) {
            NebulaUpdateDialog(
                updateState = updateState,
                onStartDownload = {
                    coroutineScope.launch {
                        NebulaUpdateManager.downloadAndPrepareInstall(context)
                    }
                },
                onGrantPermission = {
                    NebulaUpdateManager.openInstallPermissionSettings(context)
                },
                onInstallNow = {
                    NebulaUpdateManager.installDownloadedApk(context)
                },
                onDismissOptional = {
                    NebulaUpdateManager.dismissOptionalUpdate(context)
                }
            )
        }
    }
    }
}
