package com.shemeliak.ytdownloader

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class UiState(
    val lang: String = I18n.detectLang(),
    val activeTab: Int = 0,
    val urlText: String = "",
    val detectedUrls: List<String> = emptyList(),
    val previewLoading: Boolean = false,
    val previewTitle: String = "",
    val previewChannel: String = "",
    val previewThumbUrl: String? = null,
    val mode: String = "video", // "video" | "audio"
    val videoFormat: String = "mp4",
    val videoQuality: String = "best",
    val audioFormat: String = "mp3",
    val audioQuality: String = "best",
    val embedThumbTags: Boolean = true,
    val embedSubs: Boolean = false,
    val wholePlaylist: Boolean = false,
    val h264Compat: Boolean = true,
    val engineReady: Boolean = false,
    val ytdlpVersion: String = "…",
    val updateStatusKey: String = "upd_btn",
    val updatingYtDlp: Boolean = false,
    val downloading: Boolean = false,
    val stopping: Boolean = false,
    val progress: Float = 0f, // 0f..1f, or < 0f for indeterminate
    val statusText: String = "",
    val statusIsError: Boolean = false,
    val lastDownloadedItem: MediaItem? = null,
    // Library
    val libFilter: String = "all",
    val libQuery: String = "",
    val libSort: String = "newest",
    val libraryItems: List<MediaItem> = emptyList(),
    val totalLibraryCount: Int = 0,
    val totalLibraryBytes: Long = 0L,
    val scanningCount: Int? = null,
    val deleteTarget: MediaItem? = null,
    // Player
    val currentPlayerItem: MediaItem? = null,
    val fullPlayerOpen: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val subtitlesEnabled: Boolean = true,
    val hasSubtitles: Boolean = false,
    val autoNext: Boolean = true,
    val playerQueue: List<MediaItem> = emptyList(),
)

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
    val libraryRepo = LibraryRepo(app)

    private val initialLang = prefs.getString("lang", null)?.takeIf { I18n.LANGS.containsKey(it) }
        ?: I18n.detectLang()

    private val _ui = MutableStateFlow(
        UiState(
            lang = initialLang,
            mode = prefs.getString("mode", "video") ?: "video",
            videoFormat = prefs.getString("vfmt", "mp4") ?: "mp4",
            videoQuality = prefs.getString("vq", "best") ?: "best",
            audioFormat = prefs.getString("afmt", "mp3") ?: "mp3",
            audioQuality = prefs.getString("aq", "best") ?: "best",
            embedThumbTags = prefs.getBoolean("thumb", true),
            embedSubs = prefs.getBoolean("subs", false),
            wholePlaylist = prefs.getBoolean("playlist", false),
            h264Compat = prefs.getBoolean("compat", true),
            autoNext = prefs.getBoolean("autonext", true),
            statusText = I18n.tr(initialLang, "ready"),
        )
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(app).build().apply {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        setAudioAttributes(attrs, true)
        // Pause automatically when headphones unplug; never auto-resume on plug-in
        setHandleAudioBecomingNoisy(true)
    }

    private var initJob: Job? = null
    private var initialUpdateJob: Job? = null
    private var previewJob: Job? = null
    private var downloadJob: Job? = null
    @Volatile
    private var activeProcessId: String? = null
    @Volatile
    private var cancelRequested: Boolean = false

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _ui.update {
                    it.copy(
                        isPlaying = isPlaying,
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = exoPlayer.duration.takeIf { it > 0L }
                    ?: (_ui.value.currentPlayerItem?.durationSec?.times(1000L) ?: 0L)
                _ui.update { it.copy(durationMs = dur) }
                if (playbackState == Player.STATE_ENDED) {
                    if (_ui.value.autoNext) {
                        stepQueue(1, fromAutoNext = true)
                    } else {
                        exoPlayer.pause()
                        exoPlayer.seekTo(0L)
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val hasText = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }
                _ui.update { it.copy(hasSubtitles = hasText) }
            }
        })

        // Position poller while playing
        viewModelScope.launch {
            while (isActive) {
                if (_ui.value.currentPlayerItem != null && exoPlayer.isPlaying) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it > 0L }
                        ?: (_ui.value.currentPlayerItem?.durationSec?.times(1000L) ?: 0L)
                    _ui.update { it.copy(positionMs = pos, durationMs = dur) }
                    delay(250L)
                } else {
                    delay(500L)
                }
            }
        }

        reloadLibraryState()
        initEngine()
    }

    private fun initEngine() {
        initJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                val ver = readYtDlpVersion()
                _ui.update {
                    it.copy(
                        engineReady = true,
                        ytdlpVersion = ver,
                    )
                }
                val lastCheck = prefs.getLong("last_ytdlp_update", 0L)
                val now = System.currentTimeMillis()
                if (lastCheck == 0L || now - lastCheck > 24L * 3600_000L) {
                    initialUpdateJob = launch(Dispatchers.IO) {
                        performYtDlpUpdate(silentIfCurrent = lastCheck != 0L)
                    }
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        engineReady = false,
                        statusIsError = true,
                        statusText = e.localizedMessage ?: "Engine init error",
                    )
                }
            }
        }
    }

    private fun readYtDlpVersion(): String {
        return YoutubeDL.getInstance().version(app)?.takeIf { it.isNotBlank() }
            ?: YoutubeDL.getInstance().versionName(app)?.takeIf { it.isNotBlank() }
            ?: "2025.11+"
    }

    fun manualUpdateYtDlp() {
        if (_ui.value.updatingYtDlp || _ui.value.downloading) return
        viewModelScope.launch(Dispatchers.IO) {
            initJob?.join()
            performYtDlpUpdate(silentIfCurrent = false)
        }
    }

    private suspend fun performYtDlpUpdate(silentIfCurrent: Boolean) {
        _ui.update { it.copy(updatingYtDlp = true, updateStatusKey = "upd_checking") }
        try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong("last_ytdlp_update", System.currentTimeMillis()).apply()
            val ver = readYtDlpVersion()
            val key = when (status) {
                YoutubeDL.UpdateStatus.DONE -> "upd_ready"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> if (silentIfCurrent) "upd_btn" else "upd_latest"
                else -> "upd_btn"
            }
            _ui.update {
                it.copy(
                    updatingYtDlp = false,
                    ytdlpVersion = ver,
                    updateStatusKey = key,
                )
            }
        } catch (_: Exception) {
            _ui.update {
                it.copy(
                    updatingYtDlp = false,
                    updateStatusKey = if (silentIfCurrent) "upd_btn" else "upd_fail",
                )
            }
        }
    }

    fun setLang(code: String) {
        if (!I18n.LANGS.containsKey(code)) return
        prefs.edit().putString("lang", code).apply()
        _ui.update { cur ->
            val updateReadyStatus = !cur.downloading && !cur.statusIsError
            cur.copy(
                lang = code,
                statusText = if (updateReadyStatus) I18n.tr(code, "ready") else cur.statusText,
            )
        }
    }

    fun setActiveTab(tab: Int) {
        _ui.update { it.copy(activeTab = tab) }
        if (tab == 1) reloadLibraryState()
    }

    fun handleSharedText(shared: String?) {
        if (shared.isNullOrBlank()) return
        val urls = extractUrls(shared)
        val newText = if (urls.isNotEmpty()) urls.joinToString("\n") else shared.trim()
        _ui.update { it.copy(activeTab = 0) }
        onUrlChanged(newText)
    }

    fun onUrlChanged(text: String) {
        val urls = extractUrls(text)
        _ui.update {
            it.copy(
                urlText = text,
                detectedUrls = urls,
                previewTitle = if (urls.isEmpty()) "" else it.previewTitle,
                previewChannel = if (urls.isEmpty()) "" else it.previewChannel,
                previewThumbUrl = if (urls.isEmpty()) null else it.previewThumbUrl,
                previewLoading = urls.size == 1,
            )
        }
        previewJob?.cancel()
        if (urls.size == 1) {
            val targetUrl = urls.first()
            previewJob = viewModelScope.launch(Dispatchers.IO) {
                delay(280L)
                fetchOembedPreview(targetUrl)
            }
        } else {
            _ui.update {
                it.copy(
                    previewLoading = false,
                    previewTitle = "",
                    previewChannel = "",
                    previewThumbUrl = urls.firstOrNull()?.let { u ->
                        LibraryRepo.extractYtId(u)?.let { id -> "https://i.ytimg.com/vi/$id/mqdefault.jpg" }
                    },
                )
            }
        }
    }

    private fun fetchOembedPreview(url: String) {
        var title = ""
        var author = ""
        var thumb: String? = LibraryRepo.extractYtId(url)?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }
        try {
            val enc = URLEncoder.encode(url, "UTF-8")
            val api = "https://www.youtube.com/oembed?format=json&url=$enc"
            val conn = (URL(api).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "YT Downloader/2.4")
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(body)
                title = json.optString("title", "")
                author = json.optString("author_name", "")
                json.optString("thumbnail_url", "").takeIf { it.isNotBlank() }?.let { thumb = it }
            }
        } catch (_: Exception) {
        }
        _ui.update { cur ->
            if (cur.detectedUrls.firstOrNull() != url) cur
            else cur.copy(
                previewLoading = false,
                previewTitle = title,
                previewChannel = author,
                previewThumbUrl = thumb,
            )
        }
    }

    fun setMode(mode: String) {
        prefs.edit().putString("mode", mode).apply()
        _ui.update { it.copy(mode = mode) }
    }

    fun setVideoFormat(fmt: String) {
        prefs.edit().putString("vfmt", fmt).apply()
        _ui.update { it.copy(videoFormat = fmt) }
    }

    fun setVideoQuality(q: String) {
        prefs.edit().putString("vq", q).apply()
        _ui.update { it.copy(videoQuality = q) }
    }

    fun setAudioFormat(fmt: String) {
        prefs.edit().putString("afmt", fmt).apply()
        _ui.update { it.copy(audioFormat = fmt) }
    }

    fun setAudioQuality(q: String) {
        prefs.edit().putString("aq", q).apply()
        _ui.update { it.copy(audioQuality = q) }
    }

    fun toggleThumbTags() {
        val next = !_ui.value.embedThumbTags
        prefs.edit().putBoolean("thumb", next).apply()
        _ui.update { it.copy(embedThumbTags = next) }
    }

    fun toggleSubs() {
        val next = !_ui.value.embedSubs
        prefs.edit().putBoolean("subs", next).apply()
        _ui.update { it.copy(embedSubs = next) }
    }

    fun toggleWholePlaylist() {
        val next = !_ui.value.wholePlaylist
        prefs.edit().putBoolean("playlist", next).apply()
        _ui.update { it.copy(wholePlaylist = next) }
    }

    fun toggleCompat() {
        val next = !_ui.value.h264Compat
        prefs.edit().putBoolean("compat", next).apply()
        _ui.update { it.copy(h264Compat = next) }
    }

    fun startDownload() {
        val snap = _ui.value
        if (snap.downloading) return
        val urls = extractUrls(snap.urlText)
        if (urls.isEmpty()) {
            _ui.update {
                it.copy(
                    statusIsError = true,
                    statusText = I18n.tr(it.lang, "bad_url"),
                )
            }
            return
        }

        cancelRequested = false
        _ui.update {
            it.copy(
                downloading = true,
                stopping = false,
                progress = -1f,
                statusIsError = false,
                lastDownloadedItem = null,
                statusText = I18n.tr(it.lang, "init_engine"),
            )
        }

        downloadJob = viewModelScope.launch(Dispatchers.IO) {
            initJob?.join()
            if (prefs.getLong("last_ytdlp_update", 0L) == 0L) {
                initialUpdateJob?.let { job ->
                    if (job.isActive) {
                        withTimeoutOrNull(25_000L) { job.join() }
                    }
                }
            }

            if (!_ui.value.engineReady) {
                _ui.update {
                    it.copy(
                        downloading = false,
                        stopping = false,
                        progress = 0f,
                        statusIsError = true,
                    )
                }
                return@launch
            }

            val curSnap = _ui.value
            val stagingRoot = File(app.getExternalFilesDir("staging") ?: app.filesDir, "jobs").apply { mkdirs() }
            var okUrls = 0
            val savedItems = mutableListOf<MediaItem>()
            var lastErrorMsg: String? = null

            for ((index, targetUrl) in urls.withIndex()) {
                if (cancelRequested) break
                val prefix = if (urls.size > 1) "[${index + 1}/${urls.size}] " else ""
                val jobDir = File(stagingRoot, "job_${System.currentTimeMillis()}_$index").apply { mkdirs() }
                val procId = "dl_${System.currentTimeMillis()}_$index"
                activeProcessId = procId

                _ui.update {
                    it.copy(
                        progress = -1f,
                        statusText = prefix + I18n.tr(it.lang, "getting_info"),
                    )
                }

                try {
                    val req = buildYtDlpRequest(targetUrl, jobDir, curSnap)
                    YoutubeDL.getInstance().execute(
                        request = req,
                        processId = procId,
                        redirectErrorStream = false,
                        callback = { pct, etaSec, line ->
                            val lang = _ui.value.lang
                            val lower = line.lowercase(Locale.ROOT)
                            if (lower.contains("[merger]") || lower.contains("[extractaudio]") || lower.contains("[embedthumbnail]") || lower.contains("[metadata]")) {
                                _ui.update {
                                    it.copy(
                                        progress = -1f,
                                        statusText = prefix + I18n.tr(lang, "processing"),
                                    )
                                }
                            } else if (pct >= 0f) {
                                val clamped = (pct / 100f).coerceIn(0f, 1f)
                                val etaStr = formatEta(etaSec)
                                _ui.update {
                                    it.copy(
                                        progress = clamped,
                                        statusText = I18n.tr(
                                            lang,
                                            "dl_progress",
                                            "prefix" to prefix,
                                            "pct" to pct.toInt().coerceIn(0, 100),
                                            "eta" to etaStr,
                                        ),
                                    )
                                }
                            }
                        }
                    )

                    val produced = jobDir.walkTopDown()
                        .filter { f ->
                            f.isFile &&
                                !f.name.endsWith(".part") &&
                                !f.name.endsWith(".ytdl") &&
                                LibraryRepo.MEDIA_EXTS.contains(f.extension.lowercase(Locale.ROOT))
                        }
                        .sortedBy { it.lastModified() }
                        .toList()

                    if (produced.isNotEmpty()) {
                        val useSingleHints = urls.size == 1 && produced.size == 1 && !curSnap.wholePlaylist
                        for (f in produced) {
                            val item = libraryRepo.importDownloadedFile(
                                stagingFile = f,
                                mode = curSnap.mode,
                                hintTitle = if (useSingleHints) curSnap.previewTitle else null,
                                hintChannel = if (useSingleHints) curSnap.previewChannel else null,
                                sourceUrl = targetUrl,
                            )
                            if (item != null) savedItems.add(item)
                        }
                        okUrls++
                    } else {
                        lastErrorMsg = I18n.tr(_ui.value.lang, "no_files")
                    }
                } catch (_: YoutubeDL.CanceledException) {
                    cancelRequested = true
                } catch (_: InterruptedException) {
                    cancelRequested = true
                } catch (e: YoutubeDLException) {
                    if (!cancelRequested) {
                        lastErrorMsg = mapFriendlyError(_ui.value.lang, e.message ?: "")
                    }
                } catch (e: Exception) {
                    if (!cancelRequested) {
                        lastErrorMsg = mapFriendlyError(_ui.value.lang, e.message ?: "")
                    }
                } finally {
                    activeProcessId = null
                    runCatching { jobDir.deleteRecursively() }
                }
            }

            reloadLibraryState()
            val lang = _ui.value.lang
            when {
                cancelRequested -> {
                    _ui.update {
                        it.copy(
                            downloading = false,
                            stopping = false,
                            progress = 0f,
                            statusIsError = false,
                            statusText = I18n.tr(lang, "cancelled"),
                        )
                    }
                }
                savedItems.isNotEmpty() && okUrls == urls.size -> {
                    _ui.update {
                        it.copy(
                            downloading = false,
                            stopping = false,
                            progress = 1f,
                            statusIsError = false,
                            lastDownloadedItem = savedItems.last(),
                            statusText = I18n.tr(lang, "done_n_files", "n" to savedItems.size),
                        )
                    }
                }
                savedItems.isNotEmpty() -> {
                    _ui.update {
                        it.copy(
                            downloading = false,
                            stopping = false,
                            progress = 1f,
                            statusIsError = true,
                            lastDownloadedItem = savedItems.last(),
                            statusText = I18n.tr(lang, "partial", "ok" to okUrls, "total" to urls.size),
                        )
                    }
                }
                else -> {
                    _ui.update {
                        it.copy(
                            downloading = false,
                            stopping = false,
                            progress = 0f,
                            statusIsError = true,
                            statusText = lastErrorMsg ?: I18n.tr(lang, "no_files"),
                        )
                    }
                }
            }
        }
    }

    fun cancelDownload() {
        if (!_ui.value.downloading) return
        cancelRequested = true
        _ui.update {
            it.copy(
                stopping = true,
                statusText = I18n.tr(it.lang, "stopping"),
            )
        }
        val pid = activeProcessId
        viewModelScope.launch(Dispatchers.IO) {
            if (pid != null) {
                runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
            }
        }
    }

    private fun buildYtDlpRequest(url: String, jobDir: File, snap: UiState): YoutubeDLRequest {
        val req = YoutubeDLRequest(url)
        req.addOption("--ignore-config")
        req.addOption("--no-mtime")
        req.addOption("--newline")
        req.addOption("--concurrent-fragments", 4)
        req.addOption("-o", "${jobDir.absolutePath}/%(title).120B [%(id)s].%(ext)s")
        if (snap.wholePlaylist) {
            req.addOption("--yes-playlist")
        } else {
            req.addOption("--no-playlist")
        }

        if (snap.mode == "video") {
            val fmt = snap.videoFormat.lowercase(Locale.ROOT)
            val fmtExpr = if (fmt == "webm") {
                "bv*[ext=webm]+ba[ext=webm]/b[ext=webm]/bv*+ba/b"
            } else {
                "bv*+ba/b"
            }
            req.addOption("-f", fmtExpr)

            val sorts = mutableListOf<String>()
            if (snap.videoQuality != "best") {
                sorts.add("res:${snap.videoQuality}")
            } else {
                sorts.add("res")
            }
            if (snap.h264Compat && fmt != "webm") {
                sorts.add("vcodec:h264")
            }
            if (fmt == "mp4" || snap.h264Compat) {
                sorts.add("acodec:aac")
            }
            if (sorts.isNotEmpty()) {
                req.addOption("-S", sorts.joinToString(","))
            }

            req.addOption("--merge-output-format", fmt)
            if (fmt != "webm") {
                req.addOption("--remux-video", fmt)
            }
            if (snap.embedSubs) {
                req.addOption("--write-subs")
                req.addOption("--write-auto-subs")
                val subLangs = if (snap.lang == "en") "en.*" else "${snap.lang}.*,en.*"
                req.addOption("--sub-langs", subLangs)
                req.addOption("--embed-subs")
            }
            if (snap.embedThumbTags) {
                req.addOption("--embed-metadata")
                if (fmt != "webm") {
                    req.addOption("--embed-thumbnail")
                }
            }
        } else {
            val afmt = snap.audioFormat.lowercase(Locale.ROOT)
            req.addOption("-f", "ba/b")
            req.addOption("-x")
            req.addOption("--audio-format", afmt)
            val aq = if (snap.audioQuality == "best") "0" else "${snap.audioQuality}K"
            req.addOption("--audio-quality", aq)
            if (snap.embedThumbTags) {
                req.addOption("--embed-metadata")
                if (afmt != "wav") {
                    req.addOption("--embed-thumbnail")
                }
            }
        }
        return req
    }

    fun redownloadItem(item: MediaItem) {
        val url = item.sourceUrl ?: return
        _ui.update {
            it.copy(
                activeTab = 0,
                mode = item.kind,
            )
        }
        onUrlChanged(url)
        startDownload()
    }

    // Library operations
    fun setLibFilter(filter: String) {
        _ui.update { it.copy(libFilter = filter) }
        reloadLibraryState()
    }

    fun setLibQuery(q: String) {
        _ui.update { it.copy(libQuery = q) }
        reloadLibraryState()
    }

    fun setLibSort(sort: String) {
        _ui.update { it.copy(libSort = sort) }
        reloadLibraryState()
    }

    fun reloadLibraryState() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = _ui.value
            val list = libraryRepo.listItems(s.libFilter, s.libQuery, s.libSort)
            val total = libraryRepo.count()
            val bytes = list.sumOf { it.sizeBytes }
            _ui.update {
                it.copy(
                    libraryItems = list,
                    totalLibraryCount = total,
                    totalLibraryBytes = bytes,
                )
            }
        }
    }

    fun scanFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(scanningCount = 0) }
            libraryRepo.scanTreeUri(treeUri) { count ->
                _ui.update { it.copy(scanningCount = count) }
            }
            _ui.update { it.copy(scanningCount = null) }
            reloadLibraryState()
        }
    }

    fun refreshLibrary() {
        if (_ui.value.scanningCount != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(scanningCount = 0) }
            libraryRepo.refreshAll { count ->
                _ui.update { it.copy(scanningCount = count) }
            }
            _ui.update { it.copy(scanningCount = null) }
            reloadLibraryState()
        }
    }

    fun askRemoveItem(item: MediaItem?) {
        _ui.update { it.copy(deleteTarget = item) }
    }

    fun confirmRemoveItem(deleteFromDevice: Boolean) {
        val target = _ui.value.deleteTarget ?: return
        if (_ui.value.currentPlayerItem?.id == target.id) {
            stopPlayer()
        }
        _ui.update { it.copy(deleteTarget = null) }
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.removeItem(target.id, deleteFromDevice)
            reloadLibraryState()
        }
    }

    // Player operations
    fun playItem(item: MediaItem, forceFullScreen: Boolean = false) {
        if (!item.exists) return
        val cur = _ui.value
        val openFull = forceFullScreen || item.kind == "video"

        if (cur.currentPlayerItem?.id == item.id) {
            if (openFull && !cur.fullPlayerOpen) {
                _ui.update { it.copy(fullPlayerOpen = true) }
                if (!exoPlayer.isPlaying) exoPlayer.play()
            } else {
                togglePlayPause()
            }
            return
        }

        val queue = buildQueueFor(item)
        _ui.update {
            it.copy(
                currentPlayerItem = item,
                fullPlayerOpen = openFull,
                positionMs = 0L,
                durationMs = item.durationSec * 1000L,
                playerQueue = queue,
            )
        }
        exoPlayer.setMediaItem(ExoMediaItem.fromUri(Uri.parse(item.uriString)))
        exoPlayer.prepare()
        exoPlayer.playbackParameters = PlaybackParameters(_ui.value.playbackSpeed)
        exoPlayer.play()
    }

    private fun buildQueueFor(item: MediaItem): List<MediaItem> {
        val visible = _ui.value.libraryItems.filter { it.exists }
        val sameKind = visible.filter { it.kind == item.kind }
        return when {
            sameKind.any { it.id == item.id } -> sameKind
            visible.any { it.id == item.id } -> visible
            else -> listOf(item) + sameKind
        }
    }

    fun expandToFullPlayer() {
        if (_ui.value.currentPlayerItem != null) {
            _ui.update { it.copy(fullPlayerOpen = true) }
        }
    }

    fun closeFullPlayer() {
        val cur = _ui.value.currentPlayerItem
        if (cur?.kind == "video") {
            exoPlayer.pause()
            _ui.update {
                it.copy(
                    fullPlayerOpen = false,
                    currentPlayerItem = null,
                    isPlaying = false,
                )
            }
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        } else {
            // Audio continues seamlessly in the inline mini-player
            _ui.update { it.copy(fullPlayerOpen = false) }
        }
    }

    fun stopPlayer() {
        exoPlayer.pause()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _ui.update {
            it.copy(
                currentPlayerItem = null,
                fullPlayerOpen = false,
                isPlaying = false,
                positionMs = 0L,
                durationMs = 0L,
            )
        }
    }

    fun togglePlayPause() {
        if (_ui.value.currentPlayerItem == null) return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
        }
    }

    fun seekTo(ms: Long) {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: _ui.value.durationMs
        val clamped = if (dur > 0L) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
        exoPlayer.seekTo(clamped)
        _ui.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        seekTo(exoPlayer.currentPosition + deltaMs)
    }

    fun stepQueue(delta: Int, fromAutoNext: Boolean = false) {
        val s = _ui.value
        val cur = s.currentPlayerItem ?: return
        val q = s.playerQueue.ifEmpty { buildQueueFor(cur) }
        if (q.isEmpty()) return
        val idx = q.indexOfFirst { it.id == cur.id }
        val nextIdx = if (idx < 0) 0 else idx + delta
        if (nextIdx !in q.indices) {
            if (fromAutoNext) {
                exoPlayer.pause()
                exoPlayer.seekTo(0L)
            }
            return
        }
        val nextItem = q[nextIdx]
        val keepFull = s.fullPlayerOpen || nextItem.kind == "video"
        _ui.update {
            it.copy(
                currentPlayerItem = nextItem,
                fullPlayerOpen = keepFull,
                positionMs = 0L,
                durationMs = nextItem.durationSec * 1000L,
                playerQueue = q,
            )
        }
        exoPlayer.setMediaItem(ExoMediaItem.fromUri(Uri.parse(nextItem.uriString)))
        exoPlayer.prepare()
        exoPlayer.playbackParameters = PlaybackParameters(_ui.value.playbackSpeed)
        exoPlayer.play()
    }

    fun setPlaybackSpeed(speed: Float) {
        exoPlayer.playbackParameters = PlaybackParameters(speed)
        _ui.update { it.copy(playbackSpeed = speed) }
    }

    fun toggleSubtitles() {
        val next = !_ui.value.subtitlesEnabled
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !next)
            .build()
        _ui.update { it.copy(subtitlesEnabled = next) }
    }

    fun toggleAutoNext() {
        val next = !_ui.value.autoNext
        prefs.edit().putBoolean("autonext", next).apply()
        _ui.update { it.copy(autoNext = next) }
    }

    override fun onCleared() {
        super.onCleared()
        activeProcessId?.let { pid ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
        }
        exoPlayer.release()
    }

    companion object {
        private val URL_REGEX = Regex("https?://\\S+")

        fun extractUrls(text: String): List<String> {
            return URL_REGEX.findAll(text)
                .map { it.value.trimEnd(',', ';', ')') }
                .filter { it.isNotBlank() }
                .distinct()
                .toList()
        }

        fun formatEta(sec: Long): String {
            if (sec < 0L || sec > 86400L) return "--:--"
            val h = sec / 3600L
            val m = (sec % 3600L) / 60L
            val s = sec % 60L
            return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
        }

        fun formatDuration(sec: Long): String {
            if (sec <= 0L) return "0:00"
            val h = sec / 3600L
            val m = (sec % 3600L) / 60L
            val s = sec % 60L
            return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }

        fun formatSize(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(Locale.US, "%.2f GB", mb / 1024.0)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }

        fun mapFriendlyError(lang: String, raw: String): String {
            val low = raw.lowercase(Locale.ROOT)
            return when {
                low.contains("private video") -> I18n.tr(lang, "err_private")
                low.contains("confirm your age") || low.contains("age-restricted") -> I18n.tr(lang, "err_age")
                low.contains("not a bot") || low.contains("sign in to confirm") -> I18n.tr(lang, "err_bot")
                low.contains("not available in your country") || low.contains("geo-restricted") -> I18n.tr(lang, "err_geo")
                low.contains("video unavailable") || low.contains("has been removed") -> I18n.tr(lang, "err_unavailable")
                low.contains("http error 403") || low.contains("403: forbidden") -> I18n.tr(lang, "err_403")
                low.contains("unsupported url") || low.contains("not a valid url") -> I18n.tr(lang, "err_url")
                low.contains("unable to download webpage") ||
                    low.contains("timed out") ||
                    low.contains("no address associated") ||
                    low.contains("network is unreachable") -> I18n.tr(lang, "err_network")
                else -> {
                    val errLine = raw.lineSequence()
                        .map { it.trim() }
                        .firstOrNull { it.startsWith("ERROR:", ignoreCase = true) }
                        ?.removePrefix("ERROR:")
                        ?.trim()
                    errLine?.take(140)?.takeIf { it.isNotBlank() } ?: I18n.tr(lang, "no_files")
                }
            }
        }
    }
}
