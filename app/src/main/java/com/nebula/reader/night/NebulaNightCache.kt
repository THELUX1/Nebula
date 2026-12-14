package com.nebula.reader.night

import android.app.ActivityManager
import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.nebula.reader.data.PageSlice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

internal class NebulaNightSession(context: Context) {

    private val appContext = context.applicationContext
    private val isLowRamDevice: Boolean = runCatching {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }.getOrDefault(false)

    // Bounded in-memory LRU cache strictly for transformed Nebula Night slices (originals remain untouched)
    private val maxCacheKb: Int = if (isLowRamDevice) 18 * 1024 else 32 * 1024
    private val lruCache = object : LruCache<String, ImageBitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            val bmp = value.asAndroidBitmap()
            val kb = (bmp.byteCount / 1024).coerceAtLeast(1)
            return kb
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val workerSemaphore = Semaphore(if (isLowRamDevice) 1 else 2)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _nightBitmaps = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val nightBitmaps: StateFlow<Map<String, ImageBitmap>> = _nightBitmaps.asStateFlow()

    private val _renderState = MutableStateFlow(NebulaNightRenderState())
    val renderState: StateFlow<NebulaNightRenderState> = _renderState.asStateFlow()

    @Volatile
    private var lastSettingsKey: String = ""

    fun syncWindow(
        settings: NebulaNightSettings,
        visibleSlices: List<Pair<Int, PageSlice>>,
        preloadNextSlices: List<Pair<Int, PageSlice>>
    ) {
        if (!settings.enabled) {
            cancelAllJobs()
            if (_nightBitmaps.value.isNotEmpty()) {
                _nightBitmaps.value = emptyMap()
            }
            _renderState.value = NebulaNightRenderState(isProcessing = false, pendingCount = 0, readyCount = 0)
            return
        }

        val currentKey = settings.cacheKey()
        if (lastSettingsKey.isNotEmpty() && lastSettingsKey != currentKey) {
            cancelAllJobs()
            _nightBitmaps.value = emptyMap()
        }
        lastSettingsKey = currentKey

        val wantedEntries = (visibleSlices + preloadNextSlices)
            .filter { (_, slice) -> slice.bitmap != null }
            .distinctBy { (_, slice) -> slice.id }

        val wantedSliceIds = wantedEntries.mapTo(HashSet()) { it.second.id }

        // Cancel tasks for slices that have already scrolled well outside the active window
        activeJobs.entries.toList().forEach { (jobKey, job) ->
            val sliceId = jobKey.substringBefore("::")
            if (!wantedSliceIds.contains(sliceId)) {
                job.cancel()
                activeJobs.remove(jobKey)
            }
        }

        // Release UI references to distant slices outside the active window while keeping a small LRU warm cache
        val nextMap = LinkedHashMap<String, ImageBitmap>()
        var readyCount = 0
        val missingEntries = mutableListOf<Pair<Int, PageSlice>>()

        for (entry in wantedEntries) {
            val slice = entry.second
            val cacheKey = "${slice.id}::$currentKey"
            val cached = lruCache.get(cacheKey)
            if (cached != null) {
                nextMap[slice.id] = cached
                readyCount++
            } else {
                missingEntries.add(entry)
            }
        }

        if (_nightBitmaps.value != nextMap) {
            _nightBitmaps.value = nextMap
        }

        for ((_, slice) in missingEntries) {
            val sourceBitmap = slice.bitmap ?: continue
            val cacheKey = "${slice.id}::$currentKey"
            if (activeJobs.containsKey(cacheKey)) continue

            val job = scope.launch {
                try {
                    workerSemaphore.withPermit {
                        val existing = lruCache.get(cacheKey)
                        val result = existing ?: withContext(Dispatchers.Default) {
                            val androidBmp = sourceBitmap.asAndroidBitmap()
                            NebulaNightProcessor.processBitmap(
                                source = androidBmp,
                                settings = settings,
                                lowRamDevice = isLowRamDevice
                            ).asImageBitmap()
                        }
                        lruCache.put(cacheKey, result)
                        if (lastSettingsKey == currentKey) {
                            val updated = _nightBitmaps.value.toMutableMap()
                            updated[slice.id] = result
                            _nightBitmaps.value = updated
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // Fail safely by falling back to the untouched original slice bitmap
                } finally {
                    activeJobs.remove(cacheKey)
                    refreshStatus()
                }
            }
            activeJobs[cacheKey] = job
        }

        refreshStatus(readyOverride = readyCount)
    }

    fun clearAllAndReset() {
        cancelAllJobs()
        lruCache.evictAll()
        _nightBitmaps.value = emptyMap()
        _renderState.value = NebulaNightRenderState()
    }

    fun dispose() {
        cancelAllJobs()
        scope.cancel()
        lruCache.evictAll()
        _nightBitmaps.value = emptyMap()
    }

    private fun cancelAllJobs() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
    }

    private fun refreshStatus(readyOverride: Int? = null) {
        val pending = activeJobs.size
        val ready = readyOverride ?: _nightBitmaps.value.size
        _renderState.value = NebulaNightRenderState(
            isProcessing = pending > 0,
            pendingCount = pending,
            readyCount = ready
        )
    }
}
