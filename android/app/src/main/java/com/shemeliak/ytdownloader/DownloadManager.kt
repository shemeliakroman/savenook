package com.shemeliak.ytdownloader

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class DownloadParams(
    val urls: List<String>,
    val mode: String,
    val videoFormat: String,
    val videoQuality: String,
    val audioFormat: String,
    val audioQuality: String,
    val embedThumbTags: Boolean,
    val embedSubs: Boolean,
    val wholePlaylist: Boolean,
    val h264Compat: Boolean,
    val lang: String,
    val previewTitle: String,
    val previewChannel: String,
    val trimFrom: String = "",
    val trimTo: String = "",
    val sponsorBlock: Boolean = false,
    val loudnorm: Boolean = false,
    val cookiesFilePath: String? = null,
    val audioLang: String = "auto",
    val subLang: String = "auto",
    val archiveFilePath: String? = null,
)

data class QueuedDownload(
    val id: Long,
    val label: String,
    val platformLabel: String,
    val params: DownloadParams,
)

data class SearchResult(
    val title: String,
    val channel: String,
    val durationSec: Long,
    val url: String,
    val source: String, // "yt" | "sc"
)

data class DownloadState(
    val engineReady: Boolean = false,
    val ytdlpVersion: String = "…",
    val updateStatusKey: String = "upd_btn",
    val updatingYtDlp: Boolean = false,
    val downloading: Boolean = false,
    val stopping: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val statusIsError: Boolean = false,
    val lastDownloadedItem: MediaItem? = null,
    val notifTitle: String = "SaveNook",
    val notifDetail: String = "",
    val lang: String = "en",
    val completedNonce: Long = 0L,
    val queue: List<QueuedDownload> = emptyList(),
)

object DownloadManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueIdSeq = AtomicLong(1L)

    private lateinit var app: Application
    private lateinit var libraryRepo: LibraryRepo
    private var initialized = false

    private val _state = MutableStateFlow(DownloadState(lang = I18n.detectLang()))
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    private val _libraryChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val libraryChanged: SharedFlow<Unit> = _libraryChanged.asSharedFlow()

    private var initJob: Job? = null
    private var downloadJob: Job? = null
    private var prefetchJob: Job? = null
    @Volatile
    private var activeProcessId: String? = null
    @Volatile
    private var prefetchProcessId: String? = null
    @Volatile
    private var cancelRequested: Boolean = false
    @Volatile
    private var currentLang: String = I18n.detectLang()

    private val queueLock = Any()
    private val pendingQueue = mutableListOf<QueuedDownload>()
    private val spotifyCache = HashMap<String, Pair<SpotifyCollection, Long>>()
    private val prefetchFiles = HashMap<String, Pair<File, Long>>()

    private val SIZE_RE = Regex("([0-9.]+\\s*[KMGTP]i?B)", RegexOption.IGNORE_CASE)
    private val SPEED_RE = Regex("at\\s+([0-9.]+\\s*[KMGTP]i?B/s)", RegexOption.IGNORE_CASE)
    private const val PREFETCH_TTL_MS = 180_000L

    @Synchronized
    fun ensureInit(application: Application, repo: LibraryRepo) {
        if (initialized) return
        initialized = true
        app = application
        libraryRepo = repo
        val lang = I18n.detectLang()
        currentLang = lang
        _state.update { it.copy(lang = lang, statusText = I18n.tr(lang, "ready")) }

        initJob = scope.launch {
            try {
                // Drop stale prefetch JSONs (e.g. from older client overrides) on startup
                runCatching {
                    prefetchDir().listFiles()?.forEach { it.deleteRecursively() }
                }
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                val ver = readYtDlpVersion()
                _state.update { it.copy(engineReady = true, ytdlpVersion = ver) }

                val prefs = app.getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
                val lastCheck = prefs.getLong("last_ytdlp_update", 0L)
                val now = System.currentTimeMillis()
                if (lastCheck == 0L || now - lastCheck > 24L * 3600_000L) {
                    launch { performYtDlpUpdate(silentIfCurrent = lastCheck != 0L) }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        engineReady = false,
                        statusIsError = true,
                        statusText = e.localizedMessage ?: "Engine init error",
                    )
                }
            }
        }
    }

    private fun cacheDir(): File = File(app.cacheDir, "ytdlp-cache").apply { mkdirs() }
    private fun prefetchDir(): File = File(app.cacheDir, "prefetch").apply { mkdirs() }

    private fun readYtDlpVersion(): String =
        YoutubeDL.getInstance().version(app)?.takeIf { it.isNotBlank() }
            ?: YoutubeDL.getInstance().versionName(app)?.takeIf { it.isNotBlank() }
            ?: "2025.11+"

    fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun cacheSpotifyCollection(url: String, collection: SpotifyCollection) {
        synchronized(spotifyCache) {
            spotifyCache[url] = collection to System.currentTimeMillis()
        }
    }

    fun manualUpdateYtDlp() {
        val snap = _state.value
        if (snap.updatingYtDlp || snap.downloading) return
        scope.launch {
            initJob?.join()
            performYtDlpUpdate(silentIfCurrent = false)
        }
    }

    private fun performYtDlpUpdate(silentIfCurrent: Boolean) {
        if (_state.value.downloading) return
        _state.update { it.copy(updatingYtDlp = true, updateStatusKey = "upd_checking") }
        try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
            val prefs = app.getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
            prefs.edit().putLong("last_ytdlp_update", System.currentTimeMillis()).apply()
            val ver = readYtDlpVersion()
            val key = when (status) {
                YoutubeDL.UpdateStatus.DONE -> "upd_ready"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> if (silentIfCurrent) "upd_btn" else "upd_latest"
                else -> "upd_btn"
            }
            _state.update { it.copy(updatingYtDlp = false, ytdlpVersion = ver, updateStatusKey = key) }
        } catch (_: Exception) {
            _state.update {
                it.copy(
                    updatingYtDlp = false,
                    updateStatusKey = if (silentIfCurrent) "upd_btn" else "upd_fail",
                )
            }
        }
    }

    private fun applySpeedOptions(req: YoutubeDLRequest, url: String?) {
        req.addOption("--cache-dir", cacheDir().absolutePath)
        req.addOption("--force-ipv4")
        req.addOption("--socket-timeout", 10)
        req.addOption("--ignore-config")
        req.addOption("--no-mtime")
        req.addOption("--newline")
        req.addOption("--concurrent-fragments", 4)
    }

    fun prefetchUrl(url: String) {
        if (_state.value.downloading || PlatformResolver.isMusicResolverUrl(url)) return
        val existing = synchronized(prefetchFiles) { prefetchFiles[url] }
        if (existing != null && existing.first.exists() && System.currentTimeMillis() - existing.second < PREFETCH_TTL_MS) {
            return
        }
        cancelPrefetch()
        prefetchJob = scope.launch {
            initJob?.join()
            if (!_state.value.engineReady || _state.value.downloading) return@launch
            val outFile = File(prefetchDir(), "${LibraryRepo.makeId(url)}.info.json")
            val pid = "pf_${System.currentTimeMillis()}"
            prefetchProcessId = pid
            try {
                val req = YoutubeDLRequest(url)
                applySpeedOptions(req, url)
                req.addOption("--dump-single-json")
                req.addOption("--no-playlist")
                req.addOption("--skip-download")
                val resp = YoutubeDL.getInstance().execute(req, processId = pid, redirectErrorStream = false, callback = null)
                val raw = resp.out.trim()
                if (raw.startsWith("{") && raw.length > 100 && !_state.value.downloading) {
                    outFile.writeText(raw, Charsets.UTF_8)
                    synchronized(prefetchFiles) {
                        prefetchFiles[url] = outFile to System.currentTimeMillis()
                    }
                }
            } catch (_: Exception) {
            } finally {
                if (prefetchProcessId == pid) prefetchProcessId = null
            }
        }
    }

    private fun cancelPrefetch() {
        val pid = prefetchProcessId
        prefetchProcessId = null
        prefetchJob?.cancel()
        if (pid != null) {
            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
        }
    }

    suspend fun searchMedia(query: String, source: String): List<SearchResult> {
        initJob?.join()
        if (!_state.value.engineReady || query.isBlank()) return emptyList()
        cancelPrefetch()
        val prefix = if (source == "sc") "scsearch8:" else "ytsearch8:"
        val pid = "sr_${System.currentTimeMillis()}"
        return runCatching {
            val req = YoutubeDLRequest("$prefix${query.trim()}")
            applySpeedOptions(req, null)
            req.addOption("--flat-playlist")
            req.addOption("--dump-single-json")
            req.addOption("--skip-download")
            val resp = YoutubeDL.getInstance().execute(req, processId = pid, redirectErrorStream = false, callback = null)
            val entries = JSONObject(resp.out.trim()).optJSONArray("entries") ?: return@runCatching emptyList()
            val out = mutableListOf<SearchResult>()
            for (i in 0 until entries.length()) {
                val o = entries.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                var u = o.optString("url", "")
                if (source == "yt" && !u.startsWith("http") && id.length == 11) {
                    u = "https://www.youtube.com/watch?v=$id"
                }
                if (u.isBlank()) continue
                out.add(
                    SearchResult(
                        title = o.optString("title", "Untitled").trim(),
                        channel = o.optString("channel", o.optString("uploader", "")).trim(),
                        durationSec = o.optLong("duration", 0L),
                        url = u,
                        source = source,
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun setStatusMessage(text: String, isError: Boolean = false) {
        if (_state.value.downloading) return
        _state.update { it.copy(statusText = text, statusIsError = isError) }
    }

    /** Returns false if blocked by Wi-Fi-only mode so caller can show confirmation dialog. */
    fun enqueueOrStart(context: Context, params: DownloadParams, wifiOnly: Boolean, bypassWifi: Boolean = false): Boolean {
        if (params.urls.isEmpty()) return true
        if (wifiOnly && !bypassWifi && !isOnWifi(context)) {
            return false
        }
        currentLang = params.lang

        if (_state.value.downloading) {
            val plat = if (params.urls.size == 1) PlatformResolver.detectPlatform(params.urls.first()).label else "${params.urls.size} links"
            val label = params.previewTitle.ifBlank { params.urls.first() }
            val entry = QueuedDownload(queueIdSeq.getAndIncrement(), label, plat, params)
            val snap = synchronized(queueLock) {
                pendingQueue.add(entry)
                pendingQueue.toList()
            }
            _state.update { it.copy(queue = snap) }
            return true
        }

        startJob(context, params)
        return true
    }

    fun removeFromQueue(id: Long) {
        val snap = synchronized(queueLock) {
            pendingQueue.removeAll { it.id == id }
            pendingQueue.toList()
        }
        _state.update { it.copy(queue = snap) }
    }

    fun moveQueueItem(id: Long, delta: Int) {
        val snap = synchronized(queueLock) {
            val idx = pendingQueue.indexOfFirst { it.id == id }
            val nxt = idx + delta
            if (idx >= 0 && nxt in pendingQueue.indices) {
                val item = pendingQueue.removeAt(idx)
                pendingQueue.add(nxt, item)
            }
            pendingQueue.toList()
        }
        _state.update { it.copy(queue = snap) }
    }

    fun clearQueue() {
        synchronized(queueLock) { pendingQueue.clear() }
        _state.update { it.copy(queue = emptyList()) }
    }

    private fun startJob(context: Context, params: DownloadParams) {
        cancelPrefetch()
        cancelRequested = false
        currentLang = params.lang

        _state.update {
            it.copy(
                downloading = true,
                stopping = false,
                progress = -1f,
                statusIsError = false,
                lastDownloadedItem = null,
                lang = params.lang,
                statusText = I18n.tr(params.lang, "init_engine"),
                notifTitle = params.previewTitle.ifBlank { "SaveNook" },
                notifDetail = I18n.tr(params.lang, "init_engine"),
            )
        }

        val svcIntent = Intent(context.applicationContext, DownloadService::class.java).apply {
            action = DownloadService.ACTION_START
        }
        runCatching { ContextCompat.startForegroundService(context.applicationContext, svcIntent) }

        downloadJob = scope.launch {
            initJob?.join()
            var activeParams: DownloadParams? = params

            while (activeParams != null && _state.value.engineReady) {
                val p = activeParams
                currentLang = p.lang
                executeSingleParams(p)

                activeParams = if (cancelRequested) {
                    null
                } else {
                    val nextPair = synchronized(queueLock) {
                        if (pendingQueue.isEmpty()) null to emptyList()
                        else pendingQueue.removeAt(0) to pendingQueue.toList()
                    }
                    _state.update { it.copy(queue = nextPair.second) }
                    nextPair.first?.params
                }
            }

            if (!_state.value.engineReady) {
                _state.update {
                    it.copy(downloading = false, stopping = false, progress = 0f, statusIsError = true)
                }
            }
        }
    }

    private fun executeSingleParams(params: DownloadParams) {
        val stagingRoot = File(app.getExternalFilesDir("staging") ?: app.filesDir, "jobs").apply { mkdirs() }
        var okUrls = 0
        val savedItems = mutableListOf<MediaItem>()
        var lastErrorMsg: String? = null

        for ((index, targetUrl) in params.urls.withIndex()) {
            if (cancelRequested) break
            val prefix = if (params.urls.size > 1) "[${index + 1}/${params.urls.size}] " else ""
            val jobDir = File(stagingRoot, "job_${System.currentTimeMillis()}_$index").apply { mkdirs() }

            try {
                if (PlatformResolver.isMusicResolverUrl(targetUrl)) {
                    val (spItems, spErr) = runSpotifyDownload(targetUrl, jobDir, params, prefix)
                    savedItems.addAll(spItems)
                    if (spItems.isNotEmpty()) okUrls++
                    if (spErr != null) lastErrorMsg = spErr
                } else {
                    val (items, err) = runStandardDownload(targetUrl, jobDir, params, prefix)
                    savedItems.addAll(items)
                    if (items.isNotEmpty()) okUrls++
                    if (err != null) lastErrorMsg = err
                }
            } catch (_: YoutubeDL.CanceledException) {
                cancelRequested = true
            } catch (_: InterruptedException) {
                cancelRequested = true
            } catch (e: YoutubeDLException) {
                if (!cancelRequested) lastErrorMsg = MainViewModel.mapFriendlyError(params.lang, e.message ?: "")
            } catch (e: Exception) {
                if (!cancelRequested) lastErrorMsg = MainViewModel.mapFriendlyError(params.lang, e.message ?: "")
            } finally {
                activeProcessId = null
                runCatching { jobDir.deleteRecursively() }
            }
        }

        _libraryChanged.tryEmit(Unit)

        val lang = params.lang
        val hasMore = synchronized(queueLock) { !cancelRequested && pendingQueue.isNotEmpty() }
        when {
            cancelRequested -> {
                _state.update {
                    it.copy(
                        downloading = false,
                        stopping = false,
                        progress = 0f,
                        statusIsError = false,
                        statusText = I18n.tr(lang, "cancelled"),
                        notifDetail = I18n.tr(lang, "cancelled"),
                    )
                }
            }
            savedItems.isNotEmpty() && okUrls == params.urls.size -> {
                val last = savedItems.last()
                val msg = I18n.tr(lang, "done_n_files", "n" to savedItems.size)
                _state.update {
                    it.copy(
                        downloading = hasMore,
                        stopping = false,
                        progress = if (hasMore) -1f else 1f,
                        statusIsError = false,
                        lastDownloadedItem = last,
                        statusText = msg,
                        notifTitle = last.title,
                        notifDetail = msg,
                        completedNonce = System.currentTimeMillis(),
                    )
                }
            }
            savedItems.isNotEmpty() -> {
                val last = savedItems.last()
                val msg = I18n.tr(lang, "partial", "ok" to okUrls, "total" to params.urls.size)
                _state.update {
                    it.copy(
                        downloading = hasMore,
                        stopping = false,
                        progress = if (hasMore) -1f else 1f,
                        statusIsError = true,
                        lastDownloadedItem = last,
                        statusText = msg,
                        notifTitle = last.title,
                        notifDetail = msg,
                        completedNonce = System.currentTimeMillis(),
                    )
                }
            }
            else -> {
                val msg = lastErrorMsg ?: I18n.tr(lang, "no_files")
                _state.update {
                    it.copy(
                        downloading = hasMore,
                        stopping = false,
                        progress = 0f,
                        statusIsError = true,
                        statusText = msg,
                        notifDetail = msg,
                    )
                }
            }
        }
    }

    private fun runStandardDownload(
        targetUrl: String,
        jobDir: File,
        params: DownloadParams,
        prefix: String,
    ): Pair<List<MediaItem>, String?> {
        val plat = PlatformResolver.detectPlatform(targetUrl)
        _state.update {
            it.copy(
                progress = -1f,
                statusText = prefix + I18n.tr(params.lang, "getting_info"),
                notifTitle = params.previewTitle.ifBlank { plat.label },
                notifDetail = prefix + I18n.tr(params.lang, "getting_info"),
            )
        }

        val outTemplate = if (params.wholePlaylist) {
            "${jobDir.absolutePath}/%(playlist_index)03d - %(title).110B [%(id)s].%(ext)s"
        } else {
            "${jobDir.absolutePath}/%(title).120B [%(id)s].%(ext)s"
        }

        var playlistFolder: String? = null
        if (params.wholePlaylist) {
            val pid = "pl_${System.currentTimeMillis()}"
            activeProcessId = pid
            runCatching {
                val pReq = YoutubeDLRequest(targetUrl)
                applySpeedOptions(pReq, targetUrl)
                pReq.addOption("--flat-playlist")
                pReq.addOption("--dump-single-json")
                val resp = YoutubeDL.getInstance().execute(pReq, processId = pid)
                val obj = JSONObject(resp.out.trim())
                if (obj.optString("_type") in setOf("playlist", "multi_video")) {
                    val pTitle = obj.optString("title", "").trim()
                    if (pTitle.isNotBlank()) playlistFolder = sanitizeFolderName(pTitle)
                }
            }
            activeProcessId = null
            if (cancelRequested) throw YoutubeDL.CanceledException()
        }

        // Skip prefetch JSON when trim, sponsorblock, subs, loudnorm, cookies, archive, or language flags are active
        val hasSpecialFlags = params.trimFrom.isNotBlank() || params.trimTo.isNotBlank() ||
            params.sponsorBlock || params.embedSubs || params.loudnorm ||
            !params.cookiesFilePath.isNullOrBlank() || !params.archiveFilePath.isNullOrBlank() ||
            params.audioLang != "auto" || params.subLang != "auto"
        val cachedPrefetch = if (!params.wholePlaylist && !hasSpecialFlags) {
            synchronized(prefetchFiles) { prefetchFiles[targetUrl] }?.takeIf {
                it.first.exists() && System.currentTimeMillis() - it.second < PREFETCH_TTL_MS
            }?.first
        } else null

        val procId = "dl_${System.currentTimeMillis()}"
        activeProcessId = procId

        val callback: (Float, Long, String) -> Unit = { pct, etaSec, line ->
            updateProgressFromLine(pct, etaSec, line, prefix, params.lang)
        }

        val execFresh: (Boolean) -> Unit = { useFallbackClient ->
            val retryId = "dl_r_${System.currentTimeMillis()}"
            activeProcessId = retryId
            val req = YoutubeDLRequest(targetUrl)
            applyCommonDownloadOptions(req, targetUrl, outTemplate, params, isSpotify = false)
            if (useFallbackClient) {
                req.addOption("--extractor-args", "youtube:player_client=visionos,web_safari")
            }
            YoutubeDL.getInstance().execute(req, processId = retryId, redirectErrorStream = false, callback = callback)
        }

        try {
            if (cachedPrefetch != null) {
                try {
                    val req = YoutubeDLRequest(emptyList())
                    req.addOption("--load-info-json", cachedPrefetch.absolutePath)
                    applyCommonDownloadOptions(req, targetUrl, outTemplate, params, isSpotify = false)
                    YoutubeDL.getInstance().execute(req, processId = procId, redirectErrorStream = false, callback = callback)
                } catch (ce: YoutubeDL.CanceledException) {
                    throw ce
                } catch (_: Exception) {
                    if (cancelRequested) throw YoutubeDL.CanceledException()
                    synchronized(prefetchFiles) { prefetchFiles.remove(targetUrl) }
                    runCatching { cachedPrefetch.delete() }
                    execFresh(false)
                }
            } else {
                val req = YoutubeDLRequest(targetUrl)
                applyCommonDownloadOptions(req, targetUrl, outTemplate, params, isSpotify = false)
                YoutubeDL.getInstance().execute(req, processId = procId, redirectErrorStream = false, callback = callback)
            }
        } catch (ce: YoutubeDL.CanceledException) {
            throw ce
        } catch (e: Exception) {
            if (cancelRequested) throw YoutubeDL.CanceledException()
            val isHttp403 = (e.message ?: "").contains("403")
            if (PlatformResolver.isYouTubeFamily(targetUrl) && isHttp403) {
                runCatching { cacheDir().deleteRecursively() }
                synchronized(prefetchFiles) {
                    prefetchFiles.remove(targetUrl)?.first?.let { runCatching { it.delete() } }
                }
                execFresh(true)
            } else {
                throw e
            }
        }

        val produced = collectProducedMedia(jobDir)
        if (produced.isEmpty()) return emptyList<MediaItem>() to I18n.tr(params.lang, "no_files")

        val useSingleHints = params.urls.size == 1 && produced.size == 1 && !params.wholePlaylist
        val saved = mutableListOf<MediaItem>()
        for (f in produced) {
            val item = libraryRepo.importDownloadedFile(
                stagingFile = f,
                mode = params.mode,
                hintTitle = if (useSingleHints) params.previewTitle else null,
                hintChannel = if (useSingleHints) params.previewChannel else null,
                sourceUrl = targetUrl,
                subfolder = playlistFolder,
                platform = plat.id,
            )
            if (item != null) {
                saved.add(item)
                libraryRepo.recordHistory(targetUrl, item.title, plat.id, params.mode, if (params.mode == "audio") params.audioFormat else params.videoFormat)
                libraryRepo.recordDownloadStat(1)
            }
        }
        return saved to null
    }

    private fun runSpotifyDownload(
        targetUrl: String,
        jobDir: File,
        params: DownloadParams,
        prefix: String,
    ): Pair<List<MediaItem>, String?> {
        _state.update {
            it.copy(
                progress = -1f,
                statusText = I18n.tr(params.lang, "spotify_resolving", "prefix" to prefix),
                notifTitle = params.previewTitle.ifBlank { "Spotify" },
                notifDetail = I18n.tr(params.lang, "spotify_resolving", "prefix" to prefix),
            )
        }

        val sp = synchronized(spotifyCache) {
            spotifyCache[targetUrl]?.takeIf { System.currentTimeMillis() - it.second < PREFETCH_TTL_MS }?.first
        } ?: PlatformResolver.resolveMusicUrl(targetUrl)

        val isCollection = sp.kind in setOf("album", "playlist") && sp.tracks.size > 1
        val subfolder = if (isCollection) sanitizeFolderName(sp.title) else null
        val coverFile = PlatformResolver.downloadCoverFile(
            sp.coverUrl, sp.coverFallbackUrl, File(jobDir, "spotify_cover.jpg")
        )

        // Bugfix: always honor user's configured audioFormat & audioQuality even if mode was video
        val spParams = params.copy(
            mode = "audio",
            wholePlaylist = false,
            embedThumbTags = false,
            trimFrom = "",
            trimTo = "",
            sponsorBlock = false,
        )

        val saved = mutableListOf<MediaItem>()
        var lastErr: String? = null

        for ((idx, track) in sp.tracks.withIndex()) {
            if (cancelRequested) break
            val label = if (track.artist.isNotBlank()) "${track.artist} - ${track.title}" else track.title
            val tPrefix = if (isCollection) "[${idx + 1}/${sp.tracks.size}] " else prefix
            val matchMsg = I18n.tr(params.lang, "spotify_matching", "prefix" to tPrefix, "name" to label.take(40))
            _state.update {
                it.copy(progress = -1f, statusText = matchMsg, notifTitle = label, notifDetail = matchMsg)
            }

            try {
                val srId = "sp_sr_${System.currentTimeMillis()}_$idx"
                activeProcessId = srId
                val srReq = YoutubeDLRequest("ytsearch5:$label audio")
                applySpeedOptions(srReq, null)
                srReq.addOption("--flat-playlist")
                srReq.addOption("--dump-single-json")
                srReq.addOption("--skip-download")
                val srResp = YoutubeDL.getInstance().execute(srReq, processId = srId)
                activeProcessId = null
                if (cancelRequested) break

                val matchUrl = PlatformResolver.pickBestYtMatch(track, srResp.out)
                if (matchUrl == null) {
                    lastErr = "$label: not found"
                    continue
                }

                val trackDir = File(jobDir, "t_$idx").apply { mkdirs() }
                val stem = sanitizeFileName(label).take(110).ifBlank { "track_${idx + 1}" }
                val numPrefix = if (isCollection) "%03d - ".format(idx + 1) else ""
                val outTemplate = "${trackDir.absolutePath}/$numPrefix$stem.%(ext)s"

                val dlId = "sp_dl_${System.currentTimeMillis()}_$idx"
                activeProcessId = dlId
                val dlReq = YoutubeDLRequest(matchUrl)
                applyCommonDownloadOptions(dlReq, matchUrl, outTemplate, spParams, isSpotify = true)
                YoutubeDL.getInstance().execute(dlReq, processId = dlId, redirectErrorStream = false) { pct, eta, line ->
                    updateProgressFromLine(pct, eta, line, tPrefix, params.lang)
                }
                activeProcessId = null

                val produced = collectProducedMedia(trackDir).lastOrNull()
                if (produced == null) {
                    lastErr = I18n.tr(params.lang, "no_files")
                    continue
                }

                if (params.embedThumbTags) {
                    PlatformResolver.tagAudioWithSpotify(app, produced, track, coverFile)
                }

                val item = libraryRepo.importDownloadedFile(
                    stagingFile = produced,
                    mode = "audio",
                    hintTitle = track.title,
                    hintChannel = track.artist.ifBlank { PlatformResolver.detectPlatform(targetUrl).label },
                    sourceUrl = track.sourceUrl,
                    subfolder = subfolder,
                    platform = PlatformResolver.detectPlatform(targetUrl).id,
                    coverOverrideFile = coverFile,
                )
                if (item != null) {
                    saved.add(item)
                    libraryRepo.recordHistory(track.sourceUrl, item.title, PlatformResolver.detectPlatform(targetUrl).id, "audio", spParams.audioFormat)
                    libraryRepo.recordDownloadStat(1)
                }
                runCatching { trackDir.deleteRecursively() }
            } catch (ce: YoutubeDL.CanceledException) {
                throw ce
            } catch (e: Exception) {
                if (cancelRequested) throw YoutubeDL.CanceledException()
                lastErr = e.localizedMessage?.take(120) ?: I18n.tr(params.lang, "no_files")
            }
        }
        return saved to lastErr
    }

    private fun applyCommonDownloadOptions(
        req: YoutubeDLRequest,
        url: String,
        outTemplate: String,
        params: DownloadParams,
        isSpotify: Boolean,
    ) {
        applySpeedOptions(req, url)
        req.addOption("-o", outTemplate)
        if (params.wholePlaylist) req.addOption("--yes-playlist") else req.addOption("--no-playlist")

        if (params.mode == "video") {
            val fmt = params.videoFormat.lowercase(Locale.ROOT)
            val fmtExpr = if (fmt == "webm") {
                "bv*[ext=webm]+ba[ext=webm]/b[ext=webm]/bv*+ba/b"
            } else {
                "bv*+ba/b"
            }
            req.addOption("-f", fmtExpr)

            val sorts = mutableListOf<String>()
            if (params.videoQuality != "best") sorts.add("res:${params.videoQuality}") else sorts.add("res")
            if (params.h264Compat && fmt != "webm") sorts.add("vcodec:h264")
            if (fmt == "mp4" || params.h264Compat) sorts.add("acodec:aac")
            if (sorts.isNotEmpty()) req.addOption("-S", sorts.joinToString(","))

            req.addOption("--merge-output-format", fmt)
            if (fmt != "webm") req.addOption("--remux-video", fmt)
            if (params.embedSubs) {
                req.addOption("--write-subs")
                req.addOption("--write-auto-subs")
                val subLangs = when (params.subLang) {
                    "all" -> "all"
                    "auto" -> if (params.lang == "en") "en.*" else "${params.lang}.*,en.*"
                    else -> "${params.subLang}.*"
                }
                req.addOption("--sub-langs", subLangs)
                req.addOption("--embed-subs")
            }
            if (params.embedThumbTags) {
                req.addOption("--embed-metadata")
                if (fmt != "webm") req.addOption("--embed-thumbnail")
            }
        } else {
            val afmt = params.audioFormat.lowercase(Locale.ROOT)
            val aSel = if (params.audioLang != "auto" && params.audioLang.isNotBlank()) {
                "ba[language^=${params.audioLang}]/ba/b"
            } else "ba/b"
            req.addOption("-f", aSel)
            req.addOption("-x")
            req.addOption("--audio-format", afmt)
            if (afmt != "flac" && afmt != "wav") {
                val aq = if (params.audioQuality == "best") "0" else "${params.audioQuality}K"
                req.addOption("--audio-quality", aq)
            }
            if (params.loudnorm) {
                req.addOption("--postprocessor-args", "ffmpeg:-af loudnorm=I=-14:TP=-1.5:LRA=11")
            }
            if (params.embedThumbTags && !isSpotify) {
                req.addOption("--embed-metadata")
                if (afmt != "wav") req.addOption("--embed-thumbnail")
            }
        }
        params.cookiesFilePath?.takeIf { it.isNotBlank() && File(it).exists() }?.let {
            req.addOption("--cookies", it)
        }
        params.archiveFilePath?.takeIf { it.isNotBlank() }?.let {
            req.addOption("--download-archive", it)
        }

        val tf = params.trimFrom.trim()
        val tt = params.trimTo.trim()
        if (tf.isNotBlank() || tt.isNotBlank()) {
            req.addOption("--download-sections", "*$tf-$tt")
            req.addOption("--force-keyframes-at-cuts")
        }
        if (params.sponsorBlock && PlatformResolver.isYouTubeFamily(url)) {
            req.addOption("--sponsorblock-remove", "sponsor,selfpromo,interaction")
        }
    }

    private fun updateProgressFromLine(pct: Float, etaSec: Long, line: String, prefix: String, lang: String) {
        val lower = line.lowercase(Locale.ROOT)
        val stageKey = when {
            lower.contains("[merger]") -> "pp_Merger"
            lower.contains("[extractaudio]") -> "pp_FFmpegExtractAudio"
            lower.contains("[embedthumbnail]") -> "pp_EmbedThumbnail"
            lower.contains("[metadata]") -> "pp_FFmpegMetadata"
            lower.contains("[embedsubtitle]") -> "pp_FFmpegEmbedSubtitle"
            lower.contains("[videoremuxer]") -> "pp_FFmpegVideoRemuxer"
            else -> null
        }
        if (stageKey != null) {
            val msg = prefix + I18n.tr(lang, stageKey)
            _state.update { it.copy(progress = -1f, statusText = msg, notifDetail = msg) }
            return
        }
        if (pct >= 0f) {
            val clamped = (pct / 100f).coerceIn(0f, 1f)
            val speed = SPEED_RE.find(line)?.groupValues?.get(1)
            val size = SIZE_RE.find(line)?.groupValues?.get(1)
            val etaStr = MainViewModel.formatEta(etaSec)
            val parts = mutableListOf<String>()
            if (size != null) parts.add(size)
            if (speed != null) parts.add(speed)
            parts.add("ETA $etaStr")
            val msg = I18n.tr(
                lang,
                "speed_eta",
                "prefix" to prefix,
                "pct" to pct.toInt().coerceIn(0, 100),
                "extra" to parts.joinToString(" · "),
            )
            _state.update { it.copy(progress = clamped, statusText = msg, notifDetail = msg) }
        }
    }

    fun cancelDownload() {
        if (!_state.value.downloading) return
        cancelRequested = true
        val lang = currentLang
        _state.update {
            it.copy(stopping = true, statusText = I18n.tr(lang, "stopping"), notifDetail = I18n.tr(lang, "stopping"))
        }
        val pid = activeProcessId
        scope.launch {
            if (pid != null) {
                runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
            }
        }
    }

    private fun collectProducedMedia(dir: File): List<File> =
        dir.walkTopDown()
            .filter { f ->
                f.isFile &&
                    !f.name.endsWith(".part") &&
                    !f.name.endsWith(".ytdl") &&
                    !f.name.endsWith(".jpg") &&
                    LibraryRepo.MEDIA_EXTS.contains(f.extension.lowercase(Locale.ROOT))
            }
            .sortedBy { it.lastModified() }
            .toList()

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1f]"), "_").trim().trim('.')

    private fun sanitizeFolderName(raw: String): String =
        sanitizeFileName(raw).take(80).ifBlank { "Playlist" }
}
