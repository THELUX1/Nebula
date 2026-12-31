package com.nebula.reader.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseUser
import com.nebula.reader.NebulaConfig
import com.nebula.reader.data.Chapter
import com.nebula.reader.data.ChestResult
import com.nebula.reader.data.CommentThread
import com.nebula.reader.data.FrameCatalogItem
import com.nebula.reader.data.InventoryItem
import com.nebula.reader.data.LibraryListType
import com.nebula.reader.data.MainTab
import com.nebula.reader.data.NavDestination
import com.nebula.reader.data.NebulaPrefs
import com.nebula.reader.data.NebulaRepository
import com.nebula.reader.data.RatingSummary
import com.nebula.reader.data.ReadProgress
import com.nebula.reader.data.SeenWorkUpdate
import com.nebula.reader.data.UserProfile
import com.nebula.reader.data.Work
import com.nebula.reader.night.NebulaNightSettings
import com.nebula.reader.notifications.NebulaNotificationHelper
import com.nebula.reader.security.AdBlockDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

data class NebulaUiState(
    val isDarkTheme: Boolean = true,
    val isReaderLight: Boolean = false,
    val isLoadingHome: Boolean = true,
    val works: List<Work> = emptyList(),
    val searchQuery: String = "",
    val navStack: List<NavDestination> = listOf(NavDestination.Tab(MainTab.HOME)),

    // Usuario y biblioteca
    val currentUser: FirebaseUser? = null,
    val publicProfile: UserProfile? = null,
    val libraryReady: Boolean = false,
    val authLoading: Boolean = false,
    val favorites: List<String> = emptyList(),
    val saved: List<String> = emptyList(),
    val following: List<String> = emptyList(),
    val completed: List<String> = emptyList(),
    val history: List<String> = emptyList(),
    val recentVisits: List<String> = emptyList(),
    val completedChapters: List<String> = emptyList(),
    val claimedChapterRewards: List<String> = emptyList(),
    val notificationsEnabled: Boolean = true,
    val readingTimeSeconds: Long = 0L,
    val seenWorkUpdates: Map<String, SeenWorkUpdate> = emptyMap(),
    val readChapters: Map<String, Int> = emptyMap(),
    val readProgress: Map<String, ReadProgress> = emptyMap(),
    val userCoins: Int = 0,
    val lastCoinGain: Int = 0,
    val lastCoinGainAt: Long = 0L,
    val userInventory: List<InventoryItem> = emptyList(),
    val userActiveFrame: String = "default",

    // Detalle de obra
    val detailWork: Work? = null,
    val detailLoading: Boolean = false,
    val detailChapters: List<Chapter> = emptyList(),
    val detailRating: RatingSummary = RatingSummary(),
    val detailComments: List<CommentThread> = emptyList(),
    val detailCommentsLoading: Boolean = false,
    val maintenanceNoticeWork: Work? = null,

    // Lector
    val readerPrevChapter: Chapter? = null,
    val readerNextChapter: Chapter? = null,
    val readerComments: List<CommentThread> = emptyList(),
    val readerCommentsLoading: Boolean = false,
    val nebulaNightSettings: NebulaNightSettings = NebulaNightSettings(),
    val nebulaNightBetaDialogOpen: Boolean = false,

    // Perfil público
    val viewedPublicProfile: UserProfile? = null,
    val viewedPublicLoading: Boolean = false,

    // Modales y feedback
    val chestModalOpen: Boolean = false,
    val chestOpening: Boolean = false,
    val chestResult: ChestResult? = null,
    val frameShopOpen: Boolean = false,
    val reportModalOpen: Boolean = false,
    val reportSending: Boolean = false,
    val isPublishingComment: Boolean = false,
    val usernameStatus: String = "",
    val usernameAvailable: Boolean? = null,
    val toastMessage: String? = null
) {
    val currentDestination: NavDestination
        get() = navStack.lastOrNull() ?: NavDestination.Tab(MainTab.HOME)
}

class NebulaViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = NebulaPrefs(application)
    private val repo = NebulaRepository(prefs)

    private val _uiState = MutableStateFlow(
        NebulaUiState(
            isDarkTheme = prefs.isDarkTheme,
            favorites = prefs.getStringList("nebula-favs"),
            saved = prefs.getStringList("nebula-saved"),
            following = prefs.getStringList("nebula-following"),
            completed = prefs.getStringList("nebula-completed"),
            history = prefs.getStringList("nebula-history"),
            recentVisits = prefs.getStringList("nebula-recent-visits"),
            completedChapters = prefs.getStringList("nebula-completed-chapters"),
            claimedChapterRewards = prefs.getClaimedChapterRewards(),
            notificationsEnabled = prefs.notificationsEnabled,
            readingTimeSeconds = prefs.getReadingTimeSeconds(),
            seenWorkUpdates = prefs.getSeenWorkUpdates(),
            readChapters = prefs.getReadChapters(),
            readProgress = prefs.getReadProgress(),
            nebulaNightSettings = prefs.getNebulaNightSettings()
        )
    )
    val uiState: StateFlow<NebulaUiState> = _uiState.asStateFlow()

    private var toastJob: Job? = null
    private var progressSaveJob: Job? = null
    private var readingTimeSyncJob: Job? = null
    private var loadWorksJob: Job? = null
    private var restoreSessionJob: Job? = null
    private var openSeriesJob: Job? = null

    @Volatile
    private var worksLoadedFromServer: Boolean = false

    init {
        val cachedWorks = prefs.getCachedWorks()
        val initialUser = repo.currentUser
        if (cachedWorks.isNotEmpty() || initialUser != null) {
            _uiState.update {
                it.copy(
                    works = cachedWorks,
                    currentUser = initialUser,
                    isLoadingHome = cachedWorks.isEmpty()
                )
            }
        }
        if (!AdBlockDetector.state.value.isVpnActive) {
            loadWorks()
            if (initialUser != null) {
                restoreSession(initialUser)
            }
        }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2400)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        prefs.isDarkTheme = next
        _uiState.update { it.copy(isDarkTheme = next) }
    }

    fun toggleReaderLight() {
        val next = !_uiState.value.isReaderLight
        _uiState.update { it.copy(isReaderLight = next) }
        showToast(if (next) "Tema claro" else "Tema oscuro")
    }

    fun setNebulaNightEnabled(enabled: Boolean) {
        val current = _uiState.value.nebulaNightSettings
        if (enabled && !current.betaAccepted) {
            _uiState.update { it.copy(nebulaNightBetaDialogOpen = true) }
            return
        }
        val updated = current.copy(enabled = enabled)
        prefs.saveNebulaNightSettings(updated)
        _uiState.update { it.copy(nebulaNightSettings = updated) }
        showToast(if (enabled) "Nebula Night (Beta) activado" else "Nebula Night desactivado")
    }

    fun confirmNebulaNightBeta() {
        val updated = _uiState.value.nebulaNightSettings.copy(
            enabled = true,
            betaAccepted = true
        )
        prefs.saveNebulaNightSettings(updated)
        _uiState.update {
            it.copy(
                nebulaNightSettings = updated,
                nebulaNightBetaDialogOpen = false
            )
        }
        showToast("Nebula Night (Beta) activado")
    }

    fun dismissNebulaNightBeta() {
        _uiState.update { it.copy(nebulaNightBetaDialogOpen = false) }
    }

    fun setNebulaNightIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0.45f, 1.0f)
        val updated = _uiState.value.nebulaNightSettings.copy(intensity = clamped)
        prefs.saveNebulaNightSettings(updated)
        _uiState.update { it.copy(nebulaNightSettings = updated) }
    }

    fun setNebulaNightPreserveColor(preserve: Boolean) {
        val updated = _uiState.value.nebulaNightSettings.copy(preserveColorIllustrations = preserve)
        prefs.saveNebulaNightSettings(updated)
        _uiState.update { it.copy(nebulaNightSettings = updated) }
    }

    fun restoreOriginalReaderImages() {
        val current = _uiState.value.nebulaNightSettings
        if (current.enabled) {
            val updated = current.copy(enabled = false)
            prefs.saveNebulaNightSettings(updated)
            _uiState.update { it.copy(nebulaNightSettings = updated) }
        }
        showToast("Imágenes originales restauradas")
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun loadWorks(forceRefresh: Boolean = false, cancelPrevious: Boolean = false) {
        if (!cancelPrevious && loadWorksJob?.isActive == true) return
        if (cancelPrevious) {
            loadWorksJob?.cancel()
        }
        loadWorksJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            _uiState.update { it.copy(isLoadingHome = it.works.isEmpty()) }
            val result = try {
                withTimeoutOrNull(14_000L) {
                    repo.fetchWorksWithStatus(forceRefresh)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (loadWorksJob !== myJob) return@launch
            val cached = prefs.getCachedWorks()
            val works = result?.works?.takeIf { it.isNotEmpty() }
                ?: cached.takeIf { it.isNotEmpty() }
                ?: result?.works
                ?: emptyList()
            worksLoadedFromServer = result?.fromServer == true
            _uiState.update { it.copy(works = works, isLoadingHome = false) }
        }
    }

    private fun restoreSession(
        user: FirebaseUser,
        cancelPrevious: Boolean = false,
        silentOnFailure: Boolean = false
    ) {
        if (!cancelPrevious && restoreSessionJob?.isActive == true) return
        if (cancelPrevious) {
            restoreSessionJob?.cancel()
        }
        restoreSessionJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            _uiState.update { it.copy(currentUser = user, libraryReady = false) }
            val sessionResult = try {
                withTimeoutOrNull(14_000L) {
                    repo.loadUserSession(user)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (restoreSessionJob !== myJob) return@launch
            if (sessionResult != null) {
                val session = sessionResult
                session.commentRewardCounts.forEach { (key, count) ->
                    val sep = key.lastIndexOf('_')
                    if (sep > 0) {
                        val cid = key.substring(0, sep)
                        val ch = key.substring(sep + 1).toIntOrNull()
                        if (ch != null) {
                            val local = prefs.getCommentRewardCount(session.user.uid, cid, ch)
                            if (count > local) {
                                prefs.setCommentRewardCount(session.user.uid, cid, ch, count)
                            }
                        }
                    }
                }
                val mergedClaimed = (session.claimedChapterRewards + prefs.getClaimedChapterRewards()).distinct()
                prefs.saveClaimedChapterRewards(mergedClaimed)
                val pendingCompleted = prefs.getPendingCompletedChapters()
                val alreadyOnServer = pendingCompleted.filter { it in session.completedChapters }
                if (alreadyOnServer.isNotEmpty()) {
                    prefs.removePendingCompletedChapters(alreadyOnServer)
                }
                val missingOnServer = pendingCompleted.filterNot { it in session.completedChapters }
                val mergedCompleted = (session.completedChapters + missingOnServer).distinct()
                prefs.notificationsEnabled = session.notificationsEnabled
                _uiState.update {
                    it.copy(
                        currentUser = session.user,
                        publicProfile = session.publicProfile,
                        favorites = session.favorites,
                        saved = session.saved,
                        following = session.following,
                        completed = session.completed,
                        history = session.history,
                        recentVisits = session.recentVisits.ifEmpty { session.history.take(12) },
                        completedChapters = mergedCompleted,
                        claimedChapterRewards = mergedClaimed,
                        notificationsEnabled = session.notificationsEnabled,
                        readingTimeSeconds = session.readingTimeSeconds,
                        readChapters = session.readChapters,
                        readProgress = session.readProgress,
                        userCoins = session.coins,
                        lastCoinGain = if (session.dailyRewardGranted) 50 else it.lastCoinGain,
                        lastCoinGainAt = if (session.dailyRewardGranted) System.currentTimeMillis() else it.lastCoinGainAt,
                        userInventory = session.inventory,
                        userActiveFrame = session.activeFrame,
                        libraryReady = true
                    )
                }
                persistLocalOnly()
                if (missingOnServer.isNotEmpty()) {
                    launch {
                        runCatching {
                            repo.markChaptersCompleted(session.user.uid, missingOnServer)
                        }.onSuccess {
                            prefs.removePendingCompletedChapters(missingOnServer)
                        }
                    }
                }
                launch {
                    NebulaNotificationHelper.syncTokenForUser(
                        context = getApplication(),
                        repo = repo,
                        prefs = prefs,
                        uid = session.user.uid,
                        enabled = session.notificationsEnabled
                    )
                }
                if (session.dailyRewardGranted) {
                    showToast("+50 🪙 Recompensa diaria de inicio de sesión")
                }
            } else {
                _uiState.update { it.copy(libraryReady = false) }
                if (!silentOnFailure && !AdBlockDetector.state.value.isVpnActive) {
                    showToast("No se pudo cargar tu biblioteca.")
                }
            }
        }
    }

    /**
     * Reintenta automáticamente cargar catálogo, biblioteca de usuario y ficha abierta cuando
     * se desactiva la VPN o regresa la conexión a Internet.
     */
    fun onNetworkRecovered(forceRefresh: Boolean = false) {
        if (AdBlockDetector.state.value.isVpnActive) return
        val s = _uiState.value
        val needsWorks = !worksLoadedFromServer ||
            s.works.isEmpty() ||
            (forceRefresh && loadWorksJob?.isActive == true)
        if (needsWorks) {
            loadWorks(forceRefresh = false, cancelPrevious = forceRefresh)
        }

        val user = s.currentUser ?: repo.currentUser
        if (user != null) {
            val needsLibrary = !s.libraryReady ||
                (forceRefresh && restoreSessionJob?.isActive == true)
            if (needsLibrary) {
                restoreSession(user, cancelPrevious = forceRefresh, silentOnFailure = true)
            }
        }

        val dest = s.currentDestination
        if (dest is NavDestination.Detail && (s.detailWork == null || s.detailChapters.isEmpty())) {
            openSeries(dest.comicId, pushToStack = false)
        }
    }

    /**
     * Comprobación ligera al navegar entre pestañas: si la biblioteca o el catálogo quedaron
     * sin cargar (por ejemplo tras desactivar una VPN), reintenta automáticamente.
     */
    fun retryPendingLoadsIfNeeded() {
        if (AdBlockDetector.state.value.isVpnActive) return
        val s = _uiState.value
        if ((!worksLoadedFromServer || s.works.isEmpty()) && loadWorksJob?.isActive != true) {
            loadWorks(forceRefresh = false, cancelPrevious = false)
        }
        val user = s.currentUser ?: repo.currentUser
        if (user != null && !s.libraryReady && restoreSessionJob?.isActive != true) {
            restoreSession(user, cancelPrevious = false, silentOnFailure = true)
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true) }
            runCatching {
                clearSessionInMemory()
                repo.signIn(email.trim(), password)
            }.onSuccess { user ->
                _uiState.update { it.copy(authLoading = false) }
                showToast("¡Bienvenido a Nébula!")
                restoreSession(user)
            }.onFailure { err ->
                _uiState.update { it.copy(authLoading = false) }
                showToast(err.message ?: "Error al iniciar sesión")
            }
        }
    }

    fun register(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true) }
            runCatching {
                clearSessionInMemory()
                repo.register(email.trim(), password)
            }.onSuccess { user ->
                _uiState.update { it.copy(authLoading = false) }
                showToast("¡Cuenta creada!")
                restoreSession(user)
            }.onFailure { err ->
                _uiState.update { it.copy(authLoading = false) }
                showToast(err.message ?: "No se pudo crear la cuenta")
            }
        }
    }

    fun signOut() {
        val uid = _uiState.value.currentUser?.uid
        viewModelScope.launch {
            if (!uid.isNullOrBlank()) {
                runCatching {
                    NebulaNotificationHelper.unregisterCurrentTokenForUser(repo, prefs, uid)
                }
            }
            repo.signOut()
            clearSessionInMemory()
            showToast("Sesión cerrada")
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        prefs.notificationsEnabled = enabled
        _uiState.update { it.copy(notificationsEnabled = enabled) }
        val user = _uiState.value.currentUser
        if (user != null) {
            viewModelScope.launch {
                runCatching {
                    repo.updateNotificationsEnabled(user.uid, enabled)
                }
                NebulaNotificationHelper.syncTokenForUser(
                    context = getApplication(),
                    repo = repo,
                    prefs = prefs,
                    uid = user.uid,
                    enabled = enabled
                )
            }
        }
        showToast(
            if (enabled) "Notificaciones de nuevos capítulos activadas"
            else "Notificaciones desactivadas (sigues conservando tus obras seguidas)"
        )
    }

    fun refreshNotificationTokenIfEnabled() {
        val s = _uiState.value
        val user = s.currentUser ?: return
        if (!s.notificationsEnabled) return
        viewModelScope.launch {
            NebulaNotificationHelper.syncTokenForUser(
                context = getApplication(),
                repo = repo,
                prefs = prefs,
                uid = user.uid,
                enabled = true
            )
        }
    }

    private fun clearSessionInMemory() {
        restoreSessionJob?.cancel()
        restoreSessionJob = null
        prefs.clearUserSessionData()
        _uiState.update {
            it.copy(
                currentUser = null,
                publicProfile = null,
                libraryReady = false,
                favorites = emptyList(),
                saved = emptyList(),
                following = emptyList(),
                completed = emptyList(),
                history = emptyList(),
                recentVisits = emptyList(),
                completedChapters = emptyList(),
                claimedChapterRewards = emptyList(),
                readingTimeSeconds = 0L,
                seenWorkUpdates = emptyMap(),
                readChapters = emptyMap(),
                readProgress = emptyMap(),
                userCoins = 0,
                lastCoinGain = 0,
                lastCoinGainAt = 0L,
                userInventory = emptyList(),
                userActiveFrame = "default",
                isPublishingComment = false
            )
        }
    }

    private fun persistLocalOnly() {
        val s = _uiState.value
        prefs.saveStringList("nebula-favs", s.favorites)
        prefs.saveStringList("nebula-saved", s.saved)
        prefs.saveStringList("nebula-following", s.following)
        prefs.saveStringList("nebula-completed", s.completed)
        prefs.saveStringList("nebula-history", s.history)
        prefs.saveStringList("nebula-recent-visits", s.recentVisits)
        prefs.saveStringList("nebula-completed-chapters", s.completedChapters)
        prefs.saveClaimedChapterRewards(s.claimedChapterRewards)
        prefs.saveReadingTimeSeconds(s.readingTimeSeconds)
        prefs.saveReadChapters(s.readChapters)
        prefs.saveReadProgress(s.readProgress)
    }

    private fun saveAndSync() {
        persistLocalOnly()
        val s = _uiState.value
        val user = s.currentUser ?: return
        if (!s.libraryReady) return
        val syncedCompletedSnapshot = s.completedChapters.toSet()
        viewModelScope.launch {
            runCatching {
                repo.syncLibrary(
                    user = user,
                    favorites = s.favorites,
                    saved = s.saved,
                    following = s.following,
                    completed = s.completed,
                    history = s.history,
                    recentVisits = s.recentVisits,
                    completedChapters = s.completedChapters,
                    readingTimeSeconds = s.readingTimeSeconds,
                    readChapters = s.readChapters,
                    readProgress = s.readProgress,
                    coins = s.userCoins,
                    inventory = s.userInventory,
                    activeFrame = s.userActiveFrame,
                    avatarId = s.publicProfile?.avatarId ?: "avatar_01"
                )
            }.onSuccess {
                prefs.removePendingCompletedChapters(syncedCompletedSnapshot)
            }
        }
    }

    fun navigateToTab(tab: MainTab) {
        _uiState.update {
            it.copy(navStack = listOf(NavDestination.Tab(tab)), searchQuery = "")
        }
        retryPendingLoadsIfNeeded()
    }

    fun openGenre(genre: String) {
        _uiState.update {
            it.copy(navStack = it.navStack + NavDestination.Genre(genre), searchQuery = "")
        }
    }

    fun openHistory() {
        _uiState.update {
            it.copy(navStack = it.navStack + NavDestination.History, searchQuery = "")
        }
    }

    fun navigateBack(): Boolean {
        val stack = _uiState.value.navStack
        return if (stack.size > 1) {
            _uiState.update { it.copy(navStack = stack.dropLast(1)) }
            true
        } else {
            false
        }
    }

    private fun recordRecentVisit(comicId: String) {
        if (comicId.isBlank()) return
        val updated = (listOf(comicId) + _uiState.value.recentVisits.filter { it != comicId }).take(12)
        _uiState.update { it.copy(recentVisits = updated) }
        prefs.saveStringList("nebula-recent-visits", updated)
    }

    private fun markWorkUpdateSeen(work: Work, chapterCountOverride: Int = work.chaptersCount) {
        val targetCount = maxOf(work.chaptersCount, chapterCountOverride)
        val targetTs = work.lastChapterUpdateMillis
        val prev = _uiState.value.seenWorkUpdates[work.id]
        val nextEntry = SeenWorkUpdate(
            chaptersCount = maxOf(prev?.chaptersCount ?: 0, targetCount),
            lastUpdateMillis = maxOf(prev?.lastUpdateMillis ?: 0L, targetTs)
        )
        if (prev == nextEntry) return
        val updated = _uiState.value.seenWorkUpdates.toMutableMap().apply {
            put(work.id, nextEntry)
        }
        _uiState.update { it.copy(seenWorkUpdates = updated) }
        prefs.saveSeenWorkUpdates(updated)
    }

    fun openSeries(comicId: String, pushToStack: Boolean = true) {
        if (pushToStack) {
            recordRecentVisit(comicId)
        }
        val cachedWork = _uiState.value.works.find { it.id == comicId }
        if (cachedWork != null) {
            markWorkUpdateSeen(cachedWork)
        }
        _uiState.update {
            it.copy(
                navStack = if (pushToStack) it.navStack + NavDestination.Detail(comicId) else it.navStack,
                searchQuery = "",
                detailLoading = true,
                detailChapters = emptyList(),
                detailComments = emptyList(),
                detailWork = cachedWork
            )
        }
        openSeriesJob?.cancel()
        openSeriesJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            val workDeferred = async {
                try {
                    withTimeoutOrNull(12_000L) { repo.fetchWorkById(comicId) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            val chaptersDeferred = async {
                try {
                    withTimeoutOrNull(14_000L) {
                        var ch = repo.fetchChapters(comicId)
                        if (ch.isNotEmpty() && ch.none { it.pages.isNotEmpty() }) {
                            ch = repo.fetchChapters(comicId, forceRefresh = true)
                        }
                        ch
                    } ?: prefs.getCachedChapters(comicId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    prefs.getCachedChapters(comicId)
                }
            }

            val work = workDeferred.await() ?: _uiState.value.works.find { it.id == comicId }
            if (openSeriesJob !== myJob) return@launch
            if (work == null) {
                _uiState.update { it.copy(detailLoading = false) }
                showToast("Obra no encontrada.")
                return@launch
            }

            val chapters = chaptersDeferred.await()
            markWorkUpdateSeen(work, maxOf(work.chaptersCount, chapters.size))
            val uid = _uiState.value.currentUser?.uid ?: "anon"
            val showNotice = work.maintenanceNotice.isNotBlank() &&
                !prefs.isMaintenanceNoticeSeen(uid, work.id, work.maintenanceNoticeVersion)
            if (showNotice) {
                prefs.markMaintenanceNoticeSeen(uid, work.id, work.maintenanceNoticeVersion)
            }

            _uiState.update {
                it.copy(
                    detailWork = work,
                    detailChapters = chapters,
                    detailLoading = false,
                    maintenanceNoticeWork = if (showNotice) work else null
                )
            }

            launch {
                val summary = runCatching {
                    repo.loadRatingSummary(work.id, work.rating, _uiState.value.currentUser?.uid)
                }.getOrDefault(RatingSummary(average = work.rating))
                _uiState.update { it.copy(detailRating = summary) }
            }
            launch {
                loadDetailComments(work.id)
            }
        }
    }

    fun dismissMaintenanceNotice() {
        _uiState.update { it.copy(maintenanceNoticeWork = null) }
    }

    fun loadDetailComments(comicId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(detailCommentsLoading = true) }
            val threads = runCatching {
                repo.loadComments(comicId, 0, _uiState.value.currentUser?.uid)
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(detailComments = threads, detailCommentsLoading = false) }
        }
    }

    fun toggleLibrary(type: LibraryListType, comicId: String) {
        val s = _uiState.value
        if (s.currentUser != null && !s.libraryReady) {
            showToast("Cargando tu biblioteca, espera un segundo…")
            return
        }
        val currentList = when (type) {
            LibraryListType.FAVORITES -> s.favorites
            LibraryListType.SAVED -> s.saved
            LibraryListType.FOLLOWING -> s.following
            LibraryListType.COMPLETED -> s.completed
            LibraryListType.HISTORY -> s.history
        }
        val added = !currentList.contains(comicId)
        val updated = if (added) currentList + comicId else currentList - comicId
        _uiState.update {
            when (type) {
                LibraryListType.FAVORITES -> it.copy(favorites = updated)
                LibraryListType.SAVED -> it.copy(saved = updated)
                LibraryListType.FOLLOWING -> it.copy(following = updated)
                LibraryListType.COMPLETED -> it.copy(completed = updated)
                LibraryListType.HISTORY -> it.copy(history = updated)
            }
        }
        saveAndSync()
        val label = when (type) {
            LibraryListType.FAVORITES -> "favoritos"
            LibraryListType.SAVED -> "guardados"
            LibraryListType.FOLLOWING -> "seguidos"
            LibraryListType.COMPLETED -> "terminados"
            LibraryListType.HISTORY -> "historial"
        }
        showToast(if (added) "Añadido a $label" else "Quitado de tu biblioteca")
    }

    fun markAllChaptersRead(work: Work, chapters: List<Chapter> = emptyList()) {
        val targetKeys = if (chapters.isNotEmpty()) {
            chapters.map { ch -> "${work.id}_${ch.number}" }
        } else {
            val maxCh = work.chaptersCount.coerceAtLeast(1)
            (1..maxCh).map { n -> "${work.id}_$n" }
        }
        // Importante: marcar todo manualmente NUNCA otorga monedas ni modifica claimedChapterRewards.
        _uiState.update { state ->
            val updatedCompleted = state.completedChapters.toMutableSet().apply {
                addAll(targetKeys)
            }
            state.copy(completedChapters = updatedCompleted.toList())
        }
        prefs.addPendingCompletedChapters(targetKeys)
        saveAndSync()
        showToast("Todos los capítulos marcados como leídos (sin recompensas)")
    }

    fun markAllChaptersUnread(work: Work, chapters: List<Chapter> = emptyList()) {
        val explicitKeys = chapters.map { "${work.id}_${it.number}" }.toSet()
        // Importante: NO se eliminan claimedChapterRewards, monedas ni historial.
        _uiState.update { state ->
            val updatedCompleted = state.completedChapters.filterNot { key ->
                key.startsWith("${work.id}_") || key in explicitKeys
            }
            val updatedRead = state.readChapters.toMutableMap().apply { remove(work.id) }
            state.copy(
                readChapters = updatedRead,
                completedChapters = updatedCompleted
            )
        }
        prefs.removePendingCompletedChaptersForWork(work.id, explicitKeys)
        saveAndSync()
        showToast("Estado de lectura restablecido")
    }

    fun submitRating(work: Work, value: Int) {
        val s = _uiState.value
        val user = s.currentUser ?: run {
            showToast("Inicia sesión para votar.")
            return
        }
        val hasReadAnyChapter = s.completedChapters.any { it.startsWith("${work.id}_") } ||
            (s.readChapters[work.id] ?: 0) > 0 ||
            s.readProgress.containsKey(work.id)
        if (!hasReadAnyChapter) {
            showToast("Debes leer al menos un capítulo para votar.")
            return
        }
        val wasUpdating = s.detailRating.userVote != null
        viewModelScope.launch {
            runCatching {
                val newAvg = repo.submitRating(work.id, user.uid, value)
                val summary = repo.loadRatingSummary(work.id, newAvg, user.uid)
                val updatedWorks = _uiState.value.works.map {
                    if (it.id == work.id) it.copy(rating = newAvg) else it
                }
                _uiState.update {
                    it.copy(
                        works = updatedWorks,
                        detailWork = it.detailWork?.copy(rating = newAvg),
                        detailRating = summary
                    )
                }
                showToast(if (wasUpdating) "¡Valoración actualizada!" else "¡Voto registrado!")
            }.onFailure {
                showToast("Error al votar: ${it.message}")
            }
        }
    }

    fun resumeReading(comicId: String) {
        viewModelScope.launch {
            val stateNow = _uiState.value
            val work = (if (stateNow.detailWork?.id == comicId) stateNow.detailWork else null)
                ?: stateNow.works.find { it.id == comicId }
                ?: withTimeoutOrNull(10_000L) {
                    runCatching { repo.fetchWorkById(comicId) }.getOrNull()
                }
            if (work == null) {
                showToast("Obra no encontrada.")
                return@launch
            }
            val chapters = if (stateNow.detailWork?.id == comicId && stateNow.detailChapters.isNotEmpty()) {
                stateNow.detailChapters
            } else {
                withTimeoutOrNull(14_000L) {
                    runCatching {
                        var ch = repo.fetchChapters(comicId)
                        if (ch.isNotEmpty() && ch.none { it.pages.isNotEmpty() }) {
                            ch = repo.fetchChapters(comicId, forceRefresh = true)
                        }
                        ch
                    }.getOrNull()
                } ?: prefs.getCachedChapters(comicId)
            }
            if (chapters.isEmpty()) {
                showToast("Esta obra aún no tiene capítulos.")
                return@launch
            }
            val target = resolveResumeChapter(comicId, chapters)
            val prog = _uiState.value.readProgress[comicId]
            val resumePage = if (prog != null &&
                (prog.chapterId == target.id || (prog.chapterId.isBlank() && prog.chapterNumber == target.number) || prog.chapterNumber == target.number)
            ) {
                prog.pageIndex.coerceIn(0, (target.pages.size - 1).coerceAtLeast(0))
            } else {
                0
            }
            openReader(work, target, replaceCurrent = false, initialPageIndex = resumePage)
        }
    }

    private fun resolveResumeChapter(comicId: String, chapters: List<Chapter>): Chapter {
        val sorted = chapters.sortedBy { it.number }
        val prog = _uiState.value.readProgress[comicId]
        if (prog != null) {
            if (prog.chapterId.isNotBlank()) {
                sorted.find { it.id == prog.chapterId }?.let { return it }
            }
            if (prog.chapterNumber > 0) {
                sorted.find { it.number == prog.chapterNumber }?.let { return it }
            }
        }
        val legacyNum = _uiState.value.readChapters[comicId] ?: 0
        if (legacyNum > 0) {
            sorted.find { it.number == legacyNum }?.let { return it }
        }
        return sorted.first()
    }

    fun openReader(
        work: Work,
        chapter: Chapter,
        replaceCurrent: Boolean = false,
        initialPageIndex: Int = 0
    ) {
        if (chapter.pages.isEmpty()) {
            showToast("Este capítulo aún no tiene páginas.")
            return
        }
        markWorkUpdateSeen(work, maxOf(work.chaptersCount, chapter.number))

        val s = _uiState.value
        val newHistory = if (s.history.contains(work.id)) {
            listOf(work.id) + s.history.filter { it != work.id }
        } else {
            listOf(work.id) + s.history
        }
        val newVisits = (listOf(work.id) + s.recentVisits.filter { it != work.id }).take(12)
        val safeInitialPage = initialPageIndex.coerceIn(0, (chapter.pages.size - 1).coerceAtLeast(0))
        val updatedProgress = s.readProgress.toMutableMap().apply {
            put(
                work.id,
                ReadProgress(
                    chapterId = chapter.id,
                    chapterNumber = chapter.number,
                    pageIndex = safeInitialPage,
                    scrollRatio = if (chapter.pages.isNotEmpty()) {
                        (safeInitialPage.toDouble() / chapter.pages.size).coerceIn(0.0, 1.0)
                    } else 0.0,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        val dest = NavDestination.Reader(work, chapter, safeInitialPage)
        val newStack = if (replaceCurrent && s.navStack.lastOrNull() is NavDestination.Reader) {
            s.navStack.dropLast(1) + dest
        } else {
            s.navStack + dest
        }

        _uiState.update {
            it.copy(
                navStack = newStack,
                history = newHistory,
                recentVisits = newVisits,
                readProgress = updatedProgress,
                readerPrevChapter = null,
                readerNextChapter = null,
                readerComments = emptyList()
            )
        }
        saveAndSync()

        viewModelScope.launch {
            val chapters = repo.fetchChapters(work.id).sortedBy { it.number }
            val idx = chapters.indexOfFirst { it.id == chapter.id }
            _uiState.update {
                it.copy(
                    readerPrevChapter = if (idx > 0) chapters[idx - 1] else null,
                    readerNextChapter = if (idx in 0 until chapters.lastIndex) chapters[idx + 1] else null
                )
            }
        }
        loadReaderComments(work.id, chapter.number)
    }

    fun loadReaderComments(comicId: String, chapterNumber: Int) {
        viewModelScope.launch {
            _uiState.update { it.copy(readerCommentsLoading = true) }
            val threads = runCatching {
                repo.loadComments(comicId, chapterNumber, _uiState.value.currentUser?.uid)
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(readerComments = threads, readerCommentsLoading = false) }
        }
    }

    fun updateReaderPageProgress(work: Work, chapter: Chapter, pageIndex: Int) {
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            delay(500)
            val s = _uiState.value
            val updatedProgress = s.readProgress.toMutableMap()
            updatedProgress[work.id] = ReadProgress(
                chapterId = chapter.id,
                chapterNumber = chapter.number,
                pageIndex = pageIndex,
                scrollRatio = if (chapter.pages.isNotEmpty()) {
                    (pageIndex.toDouble() / chapter.pages.size).coerceIn(0.0, 1.0)
                } else 0.0,
                updatedAt = System.currentTimeMillis()
            )
            // Solo actualizamos el progreso exacto de "Continuar leyendo" (NO marcamos capítulos anteriores como leídos).
            _uiState.update { it.copy(readProgress = updatedProgress) }
            saveAndSync()
        }
    }

    fun recordReadingTime(seconds: Long) {
        if (seconds <= 0L) return
        val nextTotal = _uiState.value.readingTimeSeconds + seconds
        _uiState.update { it.copy(readingTimeSeconds = nextTotal) }
        prefs.saveReadingTimeSeconds(nextTotal)
        readingTimeSyncJob?.cancel()
        readingTimeSyncJob = viewModelScope.launch {
            delay(15_000L)
            saveAndSync()
        }
    }

    fun checkChapterCompletionReward(work: Work, chapter: Chapter) {
        val key = "${work.id}_${chapter.number}"
        var addedCompleted = false
        _uiState.update { state ->
            if (state.completedChapters.contains(key)) {
                state
            } else {
                addedCompleted = true
                state.copy(completedChapters = state.completedChapters + key)
            }
        }
        if (addedCompleted) {
            prefs.saveStringList("nebula-completed-chapters", _uiState.value.completedChapters)
            prefs.addPendingCompletedChapters(listOf(key))
        }

        val sNow = _uiState.value
        val user = sNow.currentUser ?: return
        val needsServerCompletion = addedCompleted || prefs.getPendingCompletedChapters().contains(key)
        if (needsServerCompletion) {
            viewModelScope.launch {
                runCatching {
                    // Escritura aditiva con arrayUnion para no sobrescribir monedas ni otros cambios concurrentes.
                    repo.markChapterCompleted(user.uid, key)
                }.onSuccess {
                    prefs.removePendingCompletedChapters(listOf(key))
                }
            }
        }

        if (sNow.claimedChapterRewards.contains(key) || prefs.isChapterRewardClaimed(key)) {
            return
        }

        viewModelScope.launch {
            runCatching {
                val granted = repo.claimChapterRewardTransaction(user.uid, key, 20)
                prefs.markChapterRewardClaimed(key)
                _uiState.update { state ->
                    val updatedClaimed = if (state.claimedChapterRewards.contains(key)) {
                        state.claimedChapterRewards
                    } else {
                        state.claimedChapterRewards + key
                    }
                    if (granted) {
                        state.copy(
                            claimedChapterRewards = updatedClaimed,
                            userCoins = state.userCoins + 20,
                            lastCoinGain = 20,
                            lastCoinGainAt = System.currentTimeMillis()
                        )
                    } else {
                        state.copy(claimedChapterRewards = updatedClaimed)
                    }
                }
                if (granted) {
                    showToast("+20 🪙 Leíste el Capítulo ${chapter.number} de ${work.title}")
                }
            }
        }
    }

    fun publishComment(
        comic: Work,
        chapter: Int,
        text: String,
        replyToId: String? = null,
        replyToName: String? = null,
        onResult: (Boolean) -> Unit = {}
    ) {
        val s = _uiState.value
        if (s.isPublishingComment) {
            onResult(false)
            return
        }
        val user = s.currentUser ?: run {
            showToast("Inicia sesión para comentar.")
            onResult(false)
            return
        }
        val profile = s.publicProfile ?: UserProfile(uid = user.uid)
        val clean = text.trim()
        if (clean.length < 2) {
            showToast("Escribe un comentario un poco más largo.")
            onResult(false)
            return
        }
        if (clean.length > 1000) {
            showToast("El comentario no puede superar los 1000 caracteres.")
            onResult(false)
            return
        }

        val rewardedBefore = prefs.getCommentRewardCount(user.uid, comic.id, chapter)
        val shouldAttemptReward = rewardedBefore < 3

        viewModelScope.launch {
            _uiState.update { it.copy(isPublishingComment = true) }
            try {
                val rewardedCount = repo.publishComment(
                    user = user,
                    profile = profile,
                    comic = comic,
                    chapter = chapter,
                    text = clean,
                    replyToId = replyToId,
                    replyToName = replyToName,
                    grantReward = shouldAttemptReward
                )
                if (rewardedCount != null) {
                    prefs.setCommentRewardCount(user.uid, comic.id, chapter, rewardedCount)
                    _uiState.update {
                        it.copy(
                            userCoins = it.userCoins + 15,
                            lastCoinGain = 15,
                            lastCoinGainAt = System.currentTimeMillis()
                        )
                    }
                    val msg = if (chapter > 0) {
                        "Comentario publicado (+15 🪙 · $rewardedCount/3 en este capítulo)"
                    } else {
                        "Comentario publicado (+15 🪙 · $rewardedCount/3)"
                    }
                    showToast(msg)
                } else {
                    if (shouldAttemptReward) {
                        prefs.setCommentRewardCount(user.uid, comic.id, chapter, 3)
                    }
                    val msg = if (chapter > 0) {
                        "Comentario publicado (máximo de 3 recompensas en este capítulo)"
                    } else {
                        "Comentario publicado (máximo de 3 recompensas alcanzado)"
                    }
                    showToast(msg)
                }
                if (chapter == 0) loadDetailComments(comic.id) else loadReaderComments(comic.id, chapter)
                onResult(true)
            } catch (_: Exception) {
                showToast("No se pudo publicar el comentario.")
                onResult(false)
            } finally {
                _uiState.update { it.copy(isPublishingComment = false) }
            }
        }
    }

    fun deleteComment(commentId: String, comicId: String, chapter: Int) {
        if (_uiState.value.currentUser == null) return
        viewModelScope.launch {
            runCatching {
                repo.deleteComment(commentId)
                showToast("Comentario eliminado.")
                if (chapter == 0) loadDetailComments(comicId) else loadReaderComments(comicId, chapter)
            }.onFailure {
                showToast("No se pudo eliminar: ${it.message}")
            }
        }
    }

    fun toggleCommentLike(commentId: String, comicId: String, chapter: Int) {
        val user = _uiState.value.currentUser ?: run {
            showToast("Inicia sesión para dar Me gusta.")
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.toggleCommentLike(commentId, user.uid)
                if (chapter == 0) loadDetailComments(comicId) else loadReaderComments(comicId, chapter)
            }.onFailure {
                showToast("No se pudo actualizar el Me gusta.")
            }
        }
    }

    fun openPublicProfile(uid: String) {
        if (uid.isBlank()) return
        _uiState.update {
            it.copy(
                navStack = it.navStack + NavDestination.PublicProfile(uid),
                viewedPublicProfile = null,
                viewedPublicLoading = true
            )
        }
        viewModelScope.launch {
            val profile = runCatching { repo.loadPublicProfile(uid) }.getOrNull()
            _uiState.update { it.copy(viewedPublicProfile = profile, viewedPublicLoading = false) }
        }
    }

    fun checkUsernameAvailability(input: String) {
        val user = _uiState.value.currentUser ?: return
        val valClean = input.trim().lowercase()
        if (valClean.length < 3) {
            _uiState.update { it.copy(usernameStatus = "", usernameAvailable = null) }
            return
        }
        if (valClean == _uiState.value.publicProfile?.username) {
            _uiState.update { it.copy(usernameStatus = "Este es tu nombre actual", usernameAvailable = true) }
            return
        }
        viewModelScope.launch {
            val ok = runCatching { repo.isUsernameAvailable(valClean, user.uid) }.getOrDefault(true)
            _uiState.update {
                it.copy(
                    usernameStatus = if (ok) "Nombre disponible" else "Ese nombre ya está en uso",
                    usernameAvailable = ok
                )
            }
        }
    }

    fun saveProfileEdits(usernameRaw: String, avatarId: String, onDone: () -> Unit) {
        val s = _uiState.value
        val user = s.currentUser ?: return
        val username = usernameRaw.trim().lowercase()
        if (!Regex("^[a-z0-9_]{3,20}$").matches(username)) {
            showToast("Usa entre 3 y 20 caracteres: letras, números o guion bajo.")
            return
        }
        val oldUsername = s.publicProfile?.username ?: ""
        viewModelScope.launch {
            runCatching {
                repo.savePublicProfile(
                    uid = user.uid,
                    username = username,
                    oldUsername = oldUsername,
                    avatarId = avatarId,
                    activeFrame = s.userActiveFrame,
                    inventory = s.userInventory
                )
            }.onSuccess { updated ->
                _uiState.update { it.copy(publicProfile = updated, usernameStatus = "", usernameAvailable = null) }
                showToast("¡Perfil actualizado!")
                onDone()
            }.onFailure { err ->
                if (err.message == "USERNAME_TAKEN") {
                    showToast("El nombre de usuario ya está en uso.")
                } else {
                    showToast("No se pudo guardar: ${err.message}")
                }
            }
        }
    }

    fun equipFrame(frameIdOrNone: String) {
        val user = _uiState.value.currentUser ?: return
        val value = if (frameIdOrNone == "default") "default" else frameIdOrNone.removePrefix("frame-")
        viewModelScope.launch {
            runCatching {
                repo.equipFrame(user.uid, value)
                _uiState.update {
                    it.copy(
                        userActiveFrame = value,
                        publicProfile = it.publicProfile?.copy(activeFrame = value)
                    )
                }
                showToast(if (value == "default") "Marco quitado" else "¡Marco equipado!")
            }.onFailure {
                showToast("Error al equipar el marco")
            }
        }
    }

    fun setChestModalOpen(open: Boolean) {
        if (open && _uiState.value.currentUser == null) {
            showToast("Inicia sesión para abrir cofres.")
            return
        }
        _uiState.update { it.copy(chestModalOpen = open, chestResult = if (open) null else it.chestResult) }
    }

    fun openChest() {
        val s = _uiState.value
        val user = s.currentUser ?: return
        if (s.userCoins < 500) {
            showToast("No tienes suficientes monedas.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(chestOpening = true, chestResult = null) }
            runCatching {
                repo.openMysteryChest(user.uid, 500)
            }.onSuccess { result ->
                _uiState.update { state ->
                    when (result) {
                        is ChestResult.Duplicate -> state.copy(
                            userCoins = state.userCoins - 500 + result.refundCoins,
                            lastCoinGain = result.refundCoins,
                            lastCoinGainAt = System.currentTimeMillis(),
                            chestOpening = false,
                            chestResult = result
                        )
                        is ChestResult.NewReward -> state.copy(
                            userCoins = state.userCoins - 500,
                            userInventory = state.userInventory + result.item,
                            chestOpening = false,
                            chestResult = result
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(chestOpening = false) }
                showToast("Error al abrir el cofre: ${err.message}")
            }
        }
    }

    fun setFrameShopOpen(open: Boolean) {
        _uiState.update { it.copy(frameShopOpen = open) }
    }

    fun buyFrame(frame: FrameCatalogItem) {
        val s = _uiState.value
        val user = s.currentUser ?: return
        if (s.userCoins < frame.price) {
            showToast("No tienes suficientes monedas")
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.buyFrame(user.uid, frame)
            }.onSuccess { item ->
                _uiState.update {
                    it.copy(
                        userCoins = it.userCoins - frame.price,
                        userInventory = it.userInventory + item
                    )
                }
                showToast("¡Compraste el marco ${frame.name}!")
            }.onFailure { err ->
                when (err.message) {
                    "INSUFFICIENT_COINS" -> showToast("No tienes suficientes monedas")
                    "ALREADY_OWNED" -> showToast("¡Ya tienes este marco!")
                    else -> showToast("No se pudo completar la compra.")
                }
            }
        }
    }

    fun setReportModalOpen(open: Boolean) {
        _uiState.update { it.copy(reportModalOpen = open) }
    }

    fun sendReport(title: String, chapterNumber: Int, message: String) {
        val clean = message.trim()
        if (clean.isEmpty()) {
            showToast("Por favor, describe el error.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(reportSending = true) }
            val ok = runCatching { repo.sendErrorReport(title, chapterNumber, clean) }.getOrDefault(false)
            _uiState.update { it.copy(reportSending = false, reportModalOpen = !ok) }
            showToast(if (ok) "¡Reporte enviado! Gracias por tu ayuda." else "Error al enviar el reporte.")
        }
    }

    fun sortedGenres(works: List<Work>): List<String> {
        val seen = linkedSetOf<String>()
        val canonicalMap = NebulaConfig.GENRE_ORDER.associateBy { it.lowercase() }
        val allRaw = mutableListOf<String>()
        works.forEach { w ->
            w.genres.forEach { raw ->
                val clean = raw.trim()
                if (clean.isNotEmpty()) {
                    val canonical = canonicalMap[clean.lowercase()] ?: clean
                    if (seen.add(canonical.lowercase())) {
                        allRaw.add(canonical)
                    }
                }
            }
        }
        val priority = NebulaConfig.GENRE_ORDER.filter { seen.contains(it.lowercase()) }
        val others = allRaw.filter { g ->
            NebulaConfig.GENRE_ORDER.none { it.equals(g, ignoreCase = true) }
        }.sortedByDescending { g ->
            works.count { w -> w.genres.any { it.equals(g, ignoreCase = true) } }
        }
        return priority + others
    }
}
