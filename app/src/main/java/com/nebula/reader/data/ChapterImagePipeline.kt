package com.nebula.reader.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.nebula.reader.NebulaConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

@Immutable
data class PageSlice(
    val id: String,
    val aspectRatio: Float,
    val bitmap: ImageBitmap?
)

sealed class PageLoadState {
    data object Pending : PageLoadState()
    data object Loading : PageLoadState()
    data class Failed(val reason: String) : PageLoadState()
    data class Skipped(val reason: String) : PageLoadState()
    data class Gif(val url: String, val aspectRatio: Float) : PageLoadState()
    data class Ready(
        val slices: List<PageSlice>,
        val aspectRatio: Float
    ) : PageLoadState()
}

data class ChapterPipelineSnapshot(
    val totalPages: Int = 0,
    val pageStates: List<PageLoadState> = emptyList(),
    val contiguousReadyCount: Int = 0,
    val downloadedCount: Int = 0,
    val initialGateReady: Boolean = false,
    val firstBlockingErrorIndex: Int? = null
)

private data class MeasuredPageMeta(
    val file: File,
    val isGif: Boolean,
    val url: String,
    val width: Int,
    val height: Int,
    val sampleSize: Int,
    val sliceRects: List<Rect>,
    val sliceRatios: List<Float>,
    val fullAspectRatio: Float
)

class ChapterImagePipeline(
    context: Context,
    private val chapterId: String,
    private val pages: List<String>,
    initialPageIndex: Int = 0
) {
    private val cacheDir = File(context.cacheDir, "nebula_chapter_pages").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()
    private val decodeMutex = Mutex()
    private val workSignal = Channel<Unit>(Channel.CONFLATED)

    private val internalStates = MutableList<PageLoadState>(pages.size) { PageLoadState.Pending }
    private val inFlight = BooleanArray(pages.size)
    private val pageJobs = arrayOfNulls<Job>(pages.size)
    private val measuredMetas = arrayOfNulls<MeasuredPageMeta>(pages.size)
    private val decodedSlices = arrayOfNulls<List<PageSlice>>(pages.size)

    private val trimLock = Any()
    private val downloadTrimCounter = AtomicInteger(0)
    private val currentChapterFileNames: Set<String> by lazy {
        pages.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { cacheFileForUrl(NebulaConfig.workerImageUrl(it)).name }
            .toSet()
    }

    @Volatile
    private var currentWindowCenter = initialPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

    @Volatile
    private var started = false

    private val _snapshot = MutableStateFlow(
        ChapterPipelineSnapshot(
            totalPages = pages.size,
            pageStates = internalStates.toList(),
            contiguousReadyCount = 0,
            downloadedCount = 0,
            initialGateReady = pages.isEmpty(),
            firstBlockingErrorIndex = null
        )
    )
    val snapshot: StateFlow<ChapterPipelineSnapshot> = _snapshot.asStateFlow()

    companion object {
        private const val WORKER_COUNT = 3
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 14_000
        private const val ATTEMPT_TIMEOUT_MS = 22_000L
        private const val MAX_ATTEMPTS = 3
        private const val MAX_TARGET_WIDTH_PX = 1440
        private const val SLICE_TRIGGER_HEIGHT_PX = 2500
        private const val TARGET_SLICE_HEIGHT_PX = 2100
        private const val WINDOW_BEHIND = 4
        private const val WINDOW_AHEAD = 7
        // 120 MB capítulos + 30 MB portadas/avatares (Coil) = 150 MB máximo total
        private const val MAX_CACHE_BYTES = 120L * 1024L * 1024L
        private const val TARGET_TRIM_BYTES = 96L * 1024L * 1024L
    }

    fun start() {
        if (pages.isEmpty() || started) return
        started = true

        scope.launch {
            trimDiskCacheIfNeeded(deleteStaleTmp = true)
            repeat(WORKER_COUNT) {
                scope.launch {
                    workerLoop()
                }
            }
            workSignal.trySend(Unit)
        }
    }

    fun retryPage(index: Int, forceRedownload: Boolean = true) {
        if (index !in pages.indices) return
        scope.launch {
            val prevJob = stateMutex.withLock {
                val job = pageJobs[index]
                pageJobs[index] = null
                inFlight[index] = false
                internalStates[index] = PageLoadState.Pending
                publishSnapshotLocked()
                job
            }
            prevJob?.cancel()

            if (forceRedownload) {
                runCatching {
                    val url = NebulaConfig.workerImageUrl(pages[index])
                    val cacheFile = cacheFileForUrl(url)
                    if (cacheFile.exists()) cacheFile.delete()
                    measuredMetas[index] = null
                    decodedSlices[index] = null
                }
            }
            workSignal.trySend(Unit)
        }
    }

    fun retryAllFailed() {
        scope.launch {
            var anyReset = false
            stateMutex.withLock {
                for (index in pages.indices) {
                    if (internalStates[index] is PageLoadState.Failed) {
                        pageJobs[index]?.cancel()
                        pageJobs[index] = null
                        inFlight[index] = false
                        internalStates[index] = PageLoadState.Pending
                        measuredMetas[index] = null
                        decodedSlices[index] = null
                        anyReset = true
                    }
                }
                if (anyReset) publishSnapshotLocked()
            }
            if (anyReset) {
                workSignal.trySend(Unit)
            }
        }
    }

    fun skipPage(index: Int) {
        if (index !in pages.indices) return
        scope.launch {
            val prevJob = stateMutex.withLock {
                val job = pageJobs[index]
                pageJobs[index] = null
                inFlight[index] = false
                internalStates[index] = PageLoadState.Skipped("Página ${index + 1} omitida")
                publishSnapshotLocked()
                job
            }
            prevJob?.cancel()
            workSignal.trySend(Unit)
        }
    }

    fun onVisiblePageChanged(pageIndex: Int) {
        if (pages.isEmpty()) return
        val clamped = pageIndex.coerceIn(0, pages.lastIndex)
        if (clamped == currentWindowCenter) return
        currentWindowCenter = clamped

        scope.launch {
            updateDecodedWindow()
        }
    }

    fun dispose() {
        workSignal.close()
        scope.cancel()
        for (i in decodedSlices.indices) {
            decodedSlices[i] = null
        }
    }

    private suspend fun workerLoop() {
        while (scope.isActive) {
            val nextIndex = claimNextPendingIndex()
            if (nextIndex == null) {
                val received = workSignal.receiveCatching()
                if (received.isClosed) break
                continue
            }

            val job = scope.async {
                runPageLoad(nextIndex)
            }
            stateMutex.withLock {
                pageJobs[nextIndex] = job
            }
            try {
                job.await()
            } catch (_: CancellationException) {
                // Cancelled cleanly via retryPage / skipPage / dispose
            } finally {
                stateMutex.withLock {
                    if (pageJobs[nextIndex] == job) {
                        pageJobs[nextIndex] = null
                        inFlight[nextIndex] = false
                    }
                }
            }
        }
    }

    private suspend fun claimNextPendingIndex(): Int? = stateMutex.withLock {
        for (i in pages.indices) {
            if (!inFlight[i] && internalStates[i] is PageLoadState.Pending) {
                inFlight[i] = true
                internalStates[i] = PageLoadState.Loading
                publishSnapshotLocked()
                return@withLock i
            }
        }
        null
    }

    private fun isInWindow(index: Int): Boolean {
        val minIdx = (currentWindowCenter - WINDOW_BEHIND).coerceAtLeast(0)
        val maxIdx = (currentWindowCenter + WINDOW_AHEAD).coerceAtMost(pages.lastIndex)
        return index in minIdx..maxIdx || index <= 1
    }

    private suspend fun runPageLoad(index: Int) {
        try {
            val rawId = pages[index].trim()
            if (rawId.isEmpty()) {
                setState(index, PageLoadState.Skipped("Página ${index + 1} vacía"))
                return
            }

            val url = NebulaConfig.workerImageUrl(rawId)
            val cacheFile = cacheFileForUrl(url)

            if (!isCachedImageValid(cacheFile)) {
                downloadWithRetry(url, cacheFile)
                if (downloadTrimCounter.incrementAndGet() % 6 == 0) {
                    trimDiskCacheIfNeeded(deleteStaleTmp = false)
                }
            } else {
                cacheFile.setLastModified(System.currentTimeMillis())
            }

            val meta = measurePage(cacheFile, url)
            measuredMetas[index] = meta

            if (meta.isGif) {
                setState(index, PageLoadState.Gif(url = meta.url, aspectRatio = meta.fullAspectRatio))
            } else if (isInWindow(index)) {
                val slices = decodePageSlices(index, meta)
                decodedSlices[index] = slices
                setState(index, PageLoadState.Ready(slices = slices, aspectRatio = meta.fullAspectRatio))
            } else {
                val placeholders = meta.sliceRatios.mapIndexed { sIdx, ratio ->
                    PageSlice(id = "${chapterId}_${index}_$sIdx", aspectRatio = ratio, bitmap = null)
                }
                decodedSlices[index] = null
                setState(index, PageLoadState.Ready(slices = placeholders, aspectRatio = meta.fullAspectRatio))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            setState(index, PageLoadState.Failed(t.message ?: "Error al cargar la imagen"))
        }
    }

    private suspend fun updateDecodedWindow() {
        decodeMutex.withLock {
            for (index in pages.indices) {
                val meta = measuredMetas[index] ?: continue
                if (meta.isGif) continue

                val shouldKeepBitmaps = isInWindow(index)
                val currentSlices = decodedSlices[index]
                val hasBitmaps = currentSlices?.any { it.bitmap != null } == true

                if (shouldKeepBitmaps && !hasBitmaps) {
                    runCatching {
                        val slices = decodePageSlices(index, meta)
                        decodedSlices[index] = slices
                        setState(index, PageLoadState.Ready(slices = slices, aspectRatio = meta.fullAspectRatio))
                    }
                } else if (!shouldKeepBitmaps && hasBitmaps) {
                    val placeholders = meta.sliceRatios.mapIndexed { sIdx, ratio ->
                        PageSlice(id = "${chapterId}_${index}_$sIdx", aspectRatio = ratio, bitmap = null)
                    }
                    decodedSlices[index] = null
                    setState(index, PageLoadState.Ready(slices = placeholders, aspectRatio = meta.fullAspectRatio))
                }
            }
        }
    }

    private suspend fun setState(index: Int, state: PageLoadState) {
        stateMutex.withLock {
            internalStates[index] = state
            publishSnapshotLocked()
        }
    }

    private fun publishSnapshotLocked() {
        val listCopy = internalStates.toList()
        var contiguous = 0
        var firstBlockingError: Int? = null

        for (i in listCopy.indices) {
            when (listCopy[i]) {
                is PageLoadState.Ready,
                is PageLoadState.Gif,
                is PageLoadState.Skipped -> contiguous++
                is PageLoadState.Failed -> {
                    firstBlockingError = i
                    break
                }
                else -> break
            }
        }

        val downloaded = listCopy.count {
            it is PageLoadState.Ready || it is PageLoadState.Gif || it is PageLoadState.Skipped
        }
        val gateTarget = minOf(2, listCopy.size)
        val gateReady = listCopy.isEmpty() ||
            contiguous >= gateTarget ||
            (firstBlockingError != null && firstBlockingError < gateTarget)

        _snapshot.value = ChapterPipelineSnapshot(
            totalPages = listCopy.size,
            pageStates = listCopy,
            contiguousReadyCount = contiguous,
            downloadedCount = downloaded,
            initialGateReady = gateReady,
            firstBlockingErrorIndex = firstBlockingError
        )
    }

    private suspend fun downloadWithRetry(urlString: String, targetFile: File) {
        var lastError: Throwable? = null
        val tmpFile = File(cacheDir, "${targetFile.name}.${System.nanoTime()}.tmp")

        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                if (tmpFile.exists()) tmpFile.delete()
                var downloaded = false
                withTimeoutOrNull(ATTEMPT_TIMEOUT_MS) {
                    downloadSingleAttempt(urlString, tmpFile)
                    downloaded = true
                }
                if (!downloaded) {
                    throw IllegalStateException("Tiempo de espera agotado al descargar la página")
                }

                if (!isCachedImageValid(tmpFile)) {
                    throw IllegalStateException("Respuesta inválida de Telegram/Worker")
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                return
            } catch (ce: CancellationException) {
                if (tmpFile.exists()) tmpFile.delete()
                throw ce
            } catch (t: Throwable) {
                lastError = t
            } finally {
                if (tmpFile.exists() && !targetFile.exists()) {
                    runCatching { tmpFile.delete() }
                }
            }

            if (attempt < MAX_ATTEMPTS) {
                delay(400L * attempt)
            }
        }
        throw lastError ?: IllegalStateException("No se pudo descargar la página")
    }

    private suspend fun downloadSingleAttempt(urlString: String, tmpFile: File) =
        withContext(Dispatchers.IO) {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) NebulaReader/1.0")
                setRequestProperty("Accept", "image/avif,image/webp,image/png,image/jpeg,image/gif,*/*;q=0.8")
                setRequestProperty("Connection", "close")
            }

            val job = coroutineContext[Job]
            val cancelHook = job?.invokeOnCompletion { cause ->
                if (cause != null) {
                    runCatching { conn.disconnect() }
                }
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }
                conn.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (isActive) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                        }
                        output.flush()
                    }
                }
            } finally {
                cancelHook?.dispose()
                runCatching { conn.disconnect() }
            }
        }

    private fun isCachedImageValid(file: File): Boolean {
        if (!file.exists() || file.length() < 64L) return false
        if (isGifFile(file)) return true
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return opts.outWidth > 0 && opts.outHeight > 0
    }

    private fun isGifFile(file: File): Boolean {
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                val read = fis.read(header)
                read == 4 &&
                    header[0] == 'G'.code.toByte() &&
                    header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte() &&
                    header[3] == '8'.code.toByte()
            }
        }.getOrDefault(false)
    }

    private fun measurePage(file: File, url: String): MeasuredPageMeta {
        val gif = isGifFile(file)
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val outW = opts.outWidth.coerceAtLeast(1)
        val outH = opts.outHeight.coerceAtLeast(1)

        var sample = 1
        while ((outW / sample) > MAX_TARGET_WIDTH_PX) {
            sample *= 2
        }

        val approxDecodedH = outH / sample
        val rects = mutableListOf<Rect>()
        val ratios = mutableListOf<Float>()

        if (!gif && approxDecodedH > SLICE_TRIGGER_HEIGHT_PX) {
            val srcChunkH = (TARGET_SLICE_HEIGHT_PX * sample).coerceAtLeast(1200)
            var top = 0
            while (top < outH) {
                val bottom = (top + srcChunkH).coerceAtMost(outH)
                rects.add(Rect(0, top, outW, bottom))
                ratios.add(outW.toFloat() / (bottom - top).coerceAtLeast(1).toFloat())
                top = bottom
            }
        } else {
            rects.add(Rect(0, 0, outW, outH))
            ratios.add(outW.toFloat() / outH.toFloat())
        }

        return MeasuredPageMeta(
            file = file,
            isGif = gif,
            url = url,
            width = outW,
            height = outH,
            sampleSize = sample,
            sliceRects = rects,
            sliceRatios = ratios,
            fullAspectRatio = outW.toFloat() / outH.toFloat()
        )
    }

    private suspend fun decodePageSlices(pageIndex: Int, meta: MeasuredPageMeta): List<PageSlice> =
        withContext(Dispatchers.Default) {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = meta.sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }

            if (meta.sliceRects.size <= 1) {
                val bmp = BitmapFactory.decodeFile(meta.file.absolutePath, opts)
                    ?: error("No se pudo decodificar la página ${pageIndex + 1}")
                val ratio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                return@withContext listOf(
                    PageSlice(
                        id = "${chapterId}_${pageIndex}_0",
                        aspectRatio = ratio,
                        bitmap = bmp.asImageBitmap()
                    )
                )
            }

            val decoder: BitmapRegionDecoder? = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BitmapRegionDecoder.newInstance(meta.file.absolutePath)
                } else {
                    @Suppress("DEPRECATION")
                    BitmapRegionDecoder.newInstance(meta.file.absolutePath, false)
                }
            }.getOrNull()

            if (decoder == null) {
                return@withContext decodeWithInMemorySlicing(pageIndex, meta)
            }

            try {
                meta.sliceRects.mapIndexed { sliceIdx, rect ->
                    val sliceBmp = decoder.decodeRegion(rect, opts)
                        ?: error("Error en segmento ${sliceIdx + 1} de la página ${pageIndex + 1}")
                    val ratio = sliceBmp.width.toFloat() / sliceBmp.height.coerceAtLeast(1).toFloat()
                    PageSlice(
                        id = "${chapterId}_${pageIndex}_$sliceIdx",
                        aspectRatio = ratio,
                        bitmap = sliceBmp.asImageBitmap()
                    )
                }
            } catch (_: Throwable) {
                decodeWithInMemorySlicing(pageIndex, meta)
            } finally {
                decoder.recycle()
            }
        }

    private fun decodeWithInMemorySlicing(pageIndex: Int, meta: MeasuredPageMeta): List<PageSlice> {
        val fallbackOpts = BitmapFactory.Options().apply {
            inSampleSize = (meta.sampleSize * 2).coerceAtLeast(2)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(meta.file.absolutePath, fallbackOpts)
            ?: error("No se pudo decodificar la página ${pageIndex + 1}")

        if (bmp.height <= SLICE_TRIGGER_HEIGHT_PX) {
            val ratio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
            return listOf(
                PageSlice(
                    id = "${chapterId}_${pageIndex}_0",
                    aspectRatio = ratio,
                    bitmap = bmp.asImageBitmap()
                )
            )
        }

        val slices = mutableListOf<PageSlice>()
        var y = 0
        var sIdx = 0
        while (y < bmp.height) {
            val h = (bmp.height - y).coerceAtMost(TARGET_SLICE_HEIGHT_PX)
            val crop = Bitmap.createBitmap(bmp, 0, y, bmp.width, h)
            val ratio = crop.width.toFloat() / crop.height.coerceAtLeast(1).toFloat()
            slices.add(
                PageSlice(
                    id = "${chapterId}_${pageIndex}_$sIdx",
                    aspectRatio = ratio,
                    bitmap = crop.asImageBitmap()
                )
            )
            y += h
            sIdx++
        }
        bmp.recycle()
        return slices
    }

    private fun cacheFileForUrl(url: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
        return File(cacheDir, "$hex.img")
    }

    private fun trimDiskCacheIfNeeded(deleteStaleTmp: Boolean = false) {
        synchronized(trimLock) {
            runCatching {
                val allFiles = cacheDir.listFiles() ?: return
                if (deleteStaleTmp) {
                    val staleCutoff = System.currentTimeMillis() - 5L * 60L * 1000L
                    allFiles.forEach { file ->
                        if (file.name.endsWith(".tmp") && file.lastModified() < staleCutoff) {
                            file.delete()
                        }
                    }
                }

                val files = allFiles.filter { it.exists() && !it.name.endsWith(".tmp") }
                var totalSize = files.sumOf { it.length() }
                if (totalSize <= MAX_CACHE_BYTES) return

                // Primero eliminar los archivos más antiguos de otros capítulos
                val (activeFiles, otherFiles) = files.partition { currentChapterFileNames.contains(it.name) }
                for (file in otherFiles.sortedBy { it.lastModified() }) {
                    if (totalSize <= TARGET_TRIM_BYTES) break
                    val len = file.length()
                    if (file.delete()) {
                        totalSize -= len
                    }
                }

                // Si aun así supera 120 MB, recortar los más antiguos hasta quedar bajo el límite
                if (totalSize > MAX_CACHE_BYTES) {
                    for (file in activeFiles.sortedBy { it.lastModified() }) {
                        if (totalSize <= MAX_CACHE_BYTES) break
                        val len = file.length()
                        if (file.delete()) {
                            totalSize -= len
                        }
                    }
                }
            }
        }
    }
}
