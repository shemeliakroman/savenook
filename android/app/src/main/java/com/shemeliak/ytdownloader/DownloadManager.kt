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
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipFile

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
    val turboFragments: Int = 4,
    val createPlaylistName: String? = null,
)

data class PlaylistEntry(
    val id: String,
    val title: String,
    val channel: String,
    val durationSec: Long,
    val url: String,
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

    private val _libraryChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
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
    private val prefetchedWarmUrls = HashMap<String, Long>()

    private val SIZE_RE = Regex("([0-9.]+\\s*[KMGTP]i?B)", RegexOption.IGNORE_CASE)
    private val SPEED_RE = Regex("at\\s+([0-9.]+\\s*[KMGTP]i?B/s)", RegexOption.IGNORE_CASE)
    private const val PREFETCH_TTL_MS = 180_000L
    private const val YT_FAST_EXTRACTOR_ARGS =
        "youtube:player_client=visionos;player_skip=js,initial_data;skip=hls,translated_subs"

    @Synchronized
    fun ensureInit(application: Application, @Suppress("UNUSED_PARAMETER") repo: LibraryRepo) {
        libraryRepo = LibraryRepo.getInstance(application)
        if (initialized) return
        initialized = true
        app = application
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
                val needsFirstUpdate = lastCheck == 0L
                val needsPeriodicUpdate = now - lastCheck > 24L * 3600_000L

                if (needsFirstUpdate) {
                    // Run first-launch yt-dlp update BEFORE warming worker to avoid file deletion race!
                    launch {
                        performYtDlpUpdate(silentIfCurrent = false)
                        YtDlpWorker.warmup(app)
                    }
                } else {
                    launch { YtDlpWorker.warmup(app) }
                    if (needsPeriodicUpdate) {
                        launch { performYtDlpUpdate(silentIfCurrent = true) }
                    }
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

    @Volatile
    private var ytDlpUpdatedThisSession: Boolean = false

    private fun performYtDlpUpdate(silentIfCurrent: Boolean, allowDuringDownload: Boolean = false): Boolean {
        if (_state.value.downloading && !allowDuringDownload) return false
        _state.update { it.copy(updatingYtDlp = true, updateStatusKey = "upd_checking") }
        // Stop warm worker so yt-dlp directory replacement never races with an open file handle
        YtDlpWorker.stop()
        try {
            // Strategy 1: Try library updater first, then fall back to direct github.com download (no api.github.com 60/hr IP limit!)
            val libRes = runCatching {
                YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
            }
            val prefs = app.getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
            if (libRes.isSuccess) {
                val status = libRes.getOrNull()
                prefs.edit().putLong("last_ytdlp_update", System.currentTimeMillis()).apply()
                val ver = readYtDlpVersion()
                ytDlpUpdatedThisSession = true
                if (status == YoutubeDL.UpdateStatus.DONE) {
                    synchronized(prefetchedWarmUrls) { prefetchedWarmUrls.clear() }
                }
                YtDlpWorker.restart(app)
                val key = when (status) {
                    YoutubeDL.UpdateStatus.DONE -> "upd_ready"
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> if (silentIfCurrent) "upd_btn" else "upd_latest"
                    else -> "upd_btn"
                }
                _state.update { it.copy(updatingYtDlp = false, ytdlpVersion = ver, updateStatusKey = key) }
                return true
            }

            // Strategy 2: Direct release asset download bypassing api.github.com rate limit & 5s library timeout
            val directVer = directUpdateYtDlpFallback()
            if (!directVer.isNullOrBlank()) {
                prefs.edit().putLong("last_ytdlp_update", System.currentTimeMillis()).apply()
                ytDlpUpdatedThisSession = true
                synchronized(prefetchedWarmUrls) { prefetchedWarmUrls.clear() }
                YtDlpWorker.restart(app)
                _state.update { it.copy(updatingYtDlp = false, ytdlpVersion = directVer, updateStatusKey = "upd_ready") }
                return true
            }

            YtDlpWorker.restart(app)
            _state.update {
                it.copy(
                    updatingYtDlp = false,
                    updateStatusKey = if (silentIfCurrent) "upd_btn" else "upd_fail",
                )
            }
            return false
        } catch (_: Exception) {
            YtDlpWorker.restart(app)
            _state.update {
                it.copy(
                    updatingYtDlp = false,
                    updateStatusKey = if (silentIfCurrent) "upd_btn" else "upd_fail",
                )
            }
            return false
        }
    }

    /**
     * Direct yt-dlp binary updater via github.com/releases/latest/download/yt-dlp.
     * Bypasses api.github.com 60 req/hr IP rate limit and 5s library socket timeout.
     */
    private fun directUpdateYtDlpFallback(): String? {
        val tmpFile = File(app.cacheDir, "ytdlp_direct_${System.currentTimeMillis()}.tmp")
        return try {
            var currentUrl = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"
            var conn: HttpURLConnection? = null
            for (hop in 0..6) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "SaveNook/${BuildConfig.VERSION_NAME}")
                    setRequestProperty("Accept", "application/octet-stream")
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) return null
                    currentUrl = URL(URL(currentUrl), loc).toString()
                } else {
                    conn = c
                    break
                }
            }
            val activeConn = conn ?: return null
            try {
                if (activeConn.responseCode !in 200..299) return null
                val hdrLen = activeConn.contentLengthLong.takeIf { it > 0L } ?: 0L
                activeConn.inputStream.buffered(32 * 1024).use { ins ->
                    tmpFile.outputStream().buffered(32 * 1024).use { out ->
                        ins.copyTo(out, 32 * 1024)
                    }
                }
                val sz = tmpFile.length()
                if (sz < 500_000L || (hdrLen > 0L && sz != hdrLen)) return null
            } finally {
                activeConn.disconnect()
            }

            // Verify valid Python zipapp (starts with #!/... or PK\x03\x04) & extract __version__
            val extractedVer = runCatching {
                ZipFile(tmpFile).use { zf ->
                    val entry = zf.getEntry("yt_dlp/version.py") ?: return@use null
                    val txt = zf.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    Regex("""__version__\s*=\s*['"]([^'"]+)['"]""").find(txt)?.groupValues?.getOrNull(1)
                }
            }.getOrNull() ?: return null

            val targetDir = File(app.noBackupFilesDir, "youtubedl-android/yt-dlp").apply { mkdirs() }
            val targetBin = File(targetDir, "yt-dlp")
            val stageBin = File(targetDir, "yt-dlp.new")
            tmpFile.copyTo(stageBin, overwrite = true)
            stageBin.setExecutable(true, false)
            if (targetBin.exists()) targetBin.delete()
            if (!stageBin.renameTo(targetBin)) {
                stageBin.copyTo(targetBin, overwrite = true)
                stageBin.delete()
            }
            targetBin.setExecutable(true, false)

            // Sync version keys with youtubedl-android's SharedPreferences
            runCatching {
                val helperCls = Class.forName("com.yausername.youtubedl_common.SharedPrefsHelper")
                val upd = helperCls.getMethod("update", Context::class.java, String::class.java, String::class.java)
                upd.invoke(null, app, "dlpVersion", extractedVer)
                upd.invoke(null, app, "dlpVersionName", "yt-dlp $extractedVer")
            }
            extractedVer
        } catch (_: Exception) {
            null
        } finally {
            runCatching { tmpFile.delete() }
        }
    }

    private fun canUseFastYouTube(url: String?, params: DownloadParams? = null): Boolean {
        if (url == null || !PlatformResolver.isYouTubeFamily(url)) return false
        if (params != null && (!params.cookiesFilePath.isNullOrBlank() || params.embedSubs)) return false
        return true
    }

    private fun buildSpeedArgs(fastYouTube: Boolean, turboFragments: Int = 4): List<String> {
        val args = mutableListOf(
            "--cache-dir", cacheDir().absolutePath,
            "--force-ipv4",
            "--socket-timeout", "10",
            "--ignore-config",
            "--no-mtime",
            "--newline",
        )
        val frags = turboFragments.coerceIn(1, 8)
        if (frags > 1) {
            args.add("--concurrent-fragments")
            args.add(frags.toString())
        }
        if (fastYouTube) {
            args.add("--no-check-formats")
            args.add("--extractor-args")
            args.add(YT_FAST_EXTRACTOR_ARGS)
        }
        return args
    }

    private fun applySpeedOptions(req: YoutubeDLRequest, fastYouTube: Boolean = false, turboFragments: Int = 4) {
        req.addOption("--cache-dir", cacheDir().absolutePath)
        req.addOption("--force-ipv4")
        req.addOption("--socket-timeout", 10)
        req.addOption("--ignore-config")
        req.addOption("--no-mtime")
        req.addOption("--newline")
        val frags = turboFragments.coerceIn(1, 8)
        if (frags > 1) {
            req.addOption("--concurrent-fragments", frags)
        }
        if (fastYouTube) {
            req.addOption("--no-check-formats")
            req.addOption("--extractor-args", YT_FAST_EXTRACTOR_ARGS)
        }
    }

    fun prefetchUrl(url: String) {
        if (_state.value.downloading || PlatformResolver.isMusicResolverUrl(url)) return
        val now = System.currentTimeMillis()
        val warmTs = synchronized(prefetchedWarmUrls) { prefetchedWarmUrls[url] }
        if (warmTs != null && now - warmTs < PREFETCH_TTL_MS && YtDlpWorker.isReady()) return
        if (url == YtDlpWorker.activePrefetchUrl) return
        val existing = synchronized(prefetchFiles) { prefetchFiles[url] }
        if (existing != null && existing.first.exists() && now - existing.second < PREFETCH_TTL_MS) {
            return
        }
        cancelPrefetch(keepIfUrl = url)
        prefetchJob = scope.launch {
            initJob?.join()
            if (!_state.value.engineReady || _state.value.downloading) return@launch
            val fastYt = canUseFastYouTube(url)
            val pfArgs = buildSpeedArgs(fastYt) + listOf("--no-playlist")
            val warmOk = YtDlpWorker.prefetch(app, url, pfArgs, useQjs = !fastYt)
            if (warmOk) {
                synchronized(prefetchedWarmUrls) { prefetchedWarmUrls[url] = System.currentTimeMillis() }
                return@launch
            }
            if (_state.value.downloading || YtDlpWorker.isReady()) return@launch

            // Fallback: cold disk prefetch if persistent worker could not start
            val outFile = File(prefetchDir(), "${LibraryRepo.makeId(url)}.info.json")
            val pid = "pf_${System.currentTimeMillis()}"
            prefetchProcessId = pid
            try {
                val req = YoutubeDLRequest(url)
                applySpeedOptions(req, fastYouTube = fastYt)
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

    private fun cancelPrefetch(keepIfUrl: String? = null) {
        if (keepIfUrl != null && YtDlpWorker.activePrefetchUrl == keepIfUrl) return
        val pid = prefetchProcessId
        prefetchProcessId = null
        prefetchJob?.cancel()
        if (pid != null) {
            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
        }
    }

    suspend fun inspectPlaylistEntries(url: String): Pair<String, List<PlaylistEntry>> {
        initJob?.join()
        if (url.isBlank()) return "" to emptyList()
        if (PlatformResolver.isMusicResolverUrl(url)) {
            return runCatching {
                val col = PlatformResolver.resolveMusicUrl(url)
                cacheSpotifyCollection(url, col)
                val entries = col.tracks.mapIndexed { idx, t ->
                    val label = if (t.artist.isNotBlank()) "${t.artist} - ${t.title}" else t.title
                    PlaylistEntry(
                        id = "${col.id}_$idx",
                        title = t.title.ifBlank { label },
                        channel = t.artist,
                        durationSec = t.durationSec,
                        url = t.sourceUrl.ifBlank { url },
                    )
                }
                col.title to entries
            }.getOrDefault("" to emptyList())
        }
        if (!_state.value.engineReady) return "" to emptyList()
        cancelPrefetch()
        return runCatching<Pair<String, List<PlaylistEntry>>> {
            val argv = buildSpeedArgs(fastYouTube = false, turboFragments = 1) + listOf("--flat-playlist", "--yes-playlist")
            val rawJson = YtDlpWorker.runJson(
                app = app,
                url = url,
                argv = argv,
                useQjs = false,
            ) ?: run {
                val pid = "pl_pick_${System.currentTimeMillis()}"
                val req = YoutubeDLRequest(url)
                applySpeedOptions(req, fastYouTube = false, turboFragments = 1)
                req.addOption("--flat-playlist")
                req.addOption("--yes-playlist")
                req.addOption("--dump-single-json")
                req.addOption("--skip-download")
                YoutubeDL.getInstance().execute(req, processId = pid, redirectErrorStream = false, callback = null).out.trim()
            }
            val root = JSONObject(rawJson)
            val plTitle = root.optString("title", "").trim()
            val arr = root.optJSONArray("entries") ?: return@runCatching plTitle to emptyList<PlaylistEntry>()
            val out = mutableListOf<PlaylistEntry>()
            val isYt = PlatformResolver.isYouTubeFamily(url)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val eid = o.optString("id", "").ifBlank { "e_$i" }
                var eu = o.optString("webpage_url", "").ifBlank { o.optString("url", "") }
                if (isYt && !eu.startsWith("http") && eid.length == 11) {
                    eu = "https://www.youtube.com/watch?v=$eid"
                }
                if (!eu.startsWith("http")) continue
                val t = o.optString("title", "").trim()
                if (t.equals("[Deleted video]", true) || t.equals("[Private video]", true)) continue
                out.add(
                    PlaylistEntry(
                        id = eid,
                        title = t.ifBlank { "Track ${i + 1}" },
                        channel = o.optString("channel", o.optString("uploader", "")).trim(),
                        durationSec = o.optLong("duration", 0L),
                        url = eu,
                    )
                )
            }
            plTitle to out.toList()
        }.getOrDefault("" to emptyList())
    }

    fun trimLocalMedia(
        context: Context,
        item: MediaItem,
        startSec: Float,
        endSec: Float,
        setAsRingtone: Boolean,
    ): Pair<MediaItem?, android.net.Uri?> {
        val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!ffmpegBin.exists()) return null to null
        val ffmpegLibDir = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
        val workDir = File(context.cacheDir, "cutter_${System.currentTimeMillis()}").apply { mkdirs() }
        return try {
            val extLow = item.ext.lowercase(Locale.ROOT).ifBlank { if (item.kind == "audio") "mp3" else "mp4" }
            val uri = android.net.Uri.parse(item.uriString)
            val srcFile: File = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                File(uri.path!!)
            } else {
                val tmpIn = File(workDir, "in.$extLow")
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    tmpIn.outputStream().use { outs -> ins.copyTo(outs, 65536) }
                } ?: return null to null
                tmpIn
            }
            if (!srcFile.exists() || srcFile.length() <= 0L) return null to null

            val cleanStem = sanitizeFileName(item.title).take(80).ifBlank { "clip" }
            val outExt = if (setAsRingtone) "mp3" else extLow
            val outFile = File(workDir, "${cleanStem}_cut.$outExt")
            val sStr = String.format(Locale.US, "%.2f", startSec.coerceAtLeast(0f))
            val durStr = String.format(Locale.US, "%.2f", (endSec - startSec).coerceAtLeast(1f))

            fun runCut(reencode: Boolean): Boolean {
                if (outFile.exists()) outFile.delete()
                val cmd = mutableListOf(
                    ffmpegBin.absolutePath, "-y", "-v", "error",
                    "-ss", sStr, "-i", srcFile.absolutePath, "-t", durStr,
                )
                if (setAsRingtone || (reencode && item.kind == "audio")) {
                    cmd.addAll(listOf("-vn", "-c:a", "libmp3lame", "-q:a", "2"))
                } else if (!reencode) {
                    cmd.addAll(listOf("-c", "copy", "-avoid_negative_ts", "make_zero"))
                } else {
                    cmd.addAll(listOf("-c:v", "copy", "-c:a", "aac", "-b:a", "192k"))
                }
                cmd.add(outFile.absolutePath)
                val pb = ProcessBuilder(cmd).redirectErrorStream(true)
                pb.environment()["LD_LIBRARY_PATH"] = ffmpegLibDir.absolutePath
                val proc = pb.start()
                proc.inputStream.bufferedReader().readText()
                val rc = proc.waitFor()
                return rc == 0 && outFile.exists() && outFile.length() > 1024L
            }

            val ok = if (setAsRingtone) {
                runCut(reencode = true)
            } else {
                runCut(reencode = false) || runCut(reencode = true)
            }
            if (!ok) return null to null

            val ringUri = if (setAsRingtone) {
                libraryRepo.saveRingtoneFile(outFile, "${item.title} (Cut)")
            } else null

            val savedItem = if (!setAsRingtone) {
                libraryRepo.importDownloadedFile(
                    stagingFile = outFile,
                    mode = item.kind,
                    hintTitle = "${item.title} (Cut)",
                    hintChannel = item.channel,
                    sourceUrl = item.sourceUrl,
                    subfolder = null,
                    platform = item.platform.ifBlank { "device" },
                    coverOverrideFile = item.thumbPath?.let { File(it) }?.takeIf { it.exists() },
                )?.also { _libraryChanged.tryEmit(Unit) }
            } else null

            savedItem to ringUri
        } catch (_: Exception) {
            null to null
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    suspend fun searchMedia(query: String, source: String): List<SearchResult> {
        initJob?.join()
        if (!_state.value.engineReady || query.isBlank()) return emptyList()
        cancelPrefetch()
        val prefix = if (source == "sc") "scsearch8:" else "ytsearch8:"
        val searchTarget = "$prefix${query.trim()}"
        val pid = "sr_${System.currentTimeMillis()}"
        return runCatching {
            val rawJson = YtDlpWorker.runJson(
                app = app,
                url = searchTarget,
                argv = buildSpeedArgs(fastYouTube = false) + listOf("--flat-playlist"),
                useQjs = false,
            ) ?: run {
                val req = YoutubeDLRequest(searchTarget)
                applySpeedOptions(req, fastYouTube = false)
                req.addOption("--flat-playlist")
                req.addOption("--dump-single-json")
                req.addOption("--skip-download")
                YoutubeDL.getInstance().execute(req, processId = pid, redirectErrorStream = false, callback = null).out.trim()
            }
            val entries = JSONObject(rawJson).optJSONArray("entries") ?: return@runCatching emptyList()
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
        val joiningPrefetch = params.urls.size == 1 &&
            !params.wholePlaylist &&
            params.urls.first() == YtDlpWorker.activePrefetchUrl
        if (!joiningPrefetch) {
            cancelPrefetch()
        }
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

        if (!params.createPlaylistName.isNullOrBlank() && savedItems.isNotEmpty()) {
            val plName = params.createPlaylistName.trim()
            val existing = libraryRepo.listPlaylists().firstOrNull { it.name.equals(plName, ignoreCase = true) }
            val pl = existing ?: libraryRepo.createPlaylist(plName)
            if (pl != null) {
                libraryRepo.addItemsToPlaylist(pl.id, savedItems.map { it.id })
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
            runCatching {
                val fastPl = canUseFastYouTube(targetUrl)
                val rawPl = YtDlpWorker.runJson(
                    app = app,
                    url = targetUrl,
                    argv = buildSpeedArgs(fastPl) + listOf("--flat-playlist"),
                    useQjs = false,
                ) ?: run {
                    val pid = "pl_${System.currentTimeMillis()}"
                    activeProcessId = pid
                    val pReq = YoutubeDLRequest(targetUrl)
                    applySpeedOptions(pReq, fastYouTube = fastPl)
                    pReq.addOption("--flat-playlist")
                    pReq.addOption("--dump-single-json")
                    YoutubeDL.getInstance().execute(pReq, processId = pid).out.trim()
                }
                val obj = JSONObject(rawPl)
                if (obj.optString("_type") in setOf("playlist", "multi_video")) {
                    val pTitle = obj.optString("title", "").trim()
                    if (pTitle.isNotBlank()) playlistFolder = sanitizeFolderName(pTitle)
                }
            }
            activeProcessId = null
            if (cancelRequested) throw YoutubeDL.CanceledException()
        }

        // Skip prefetch cache when trim, sponsorblock, subs, loudnorm, cookies, archive, or language flags are active
        val hasSpecialFlags = params.trimFrom.isNotBlank() || params.trimTo.isNotBlank() ||
            params.sponsorBlock || params.embedSubs || params.loudnorm ||
            !params.cookiesFilePath.isNullOrBlank() || !params.archiveFilePath.isNullOrBlank() ||
            params.audioLang != "auto" || params.subLang != "auto"

        if (!params.wholePlaylist && !hasSpecialFlags) {
            YtDlpWorker.waitForInflightPrefetch(targetUrl, { cancelRequested })
            if (cancelRequested) throw YoutubeDL.CanceledException()
        }

        val callback: (Float, Long, String) -> Unit = { pct, etaSec, line ->
            updateProgressFromLine(pct, etaSec, line, prefix, params.lang)
        }
        val onWorkerProgress: (Float, Long, Double, Long, Long) -> Unit = { pct, eta, speedBps, total, downloaded ->
            updateProgressFromWorker(pct, eta, speedBps, total, downloaded, prefix, params.lang)
        }
        val onWorkerStage: (String) -> Unit = { stageLine ->
            updateStageFromWorker(stageLine, prefix, params.lang)
        }

        val fastYt = canUseFastYouTube(targetUrl, params)
        val allowCache = !params.wholePlaylist && !hasSpecialFlags

        // Attempt 1: warm persistent Python worker (0ms startup + in-RAM prefetch + JS-less visionos)
        val wArgs1 = buildCommonDownloadArgs(targetUrl, outTemplate, params, isSpotify = false, fastYouTube = fastYt)
        var workerRes = YtDlpWorker.runDownload(
            app = app,
            url = targetUrl,
            argv = wArgs1,
            useCache = allowCache,
            useQjs = !fastYt,
            allowPlaylistErrors = params.wholePlaylist,
            onProgress = onWorkerProgress,
            onStage = onWorkerStage,
        )
        if (cancelRequested) throw YoutubeDL.CanceledException()

        var triedFullClient = !fastYt
        if (!workerRes.ok && !workerRes.workerFailed && fastYt) {
            // Fast visionos path failed — wipe caches and retry once with default clients + QuickJS
            triedFullClient = true
            runCatching { cacheDir().deleteRecursively() }
            synchronized(prefetchedWarmUrls) { prefetchedWarmUrls.remove(targetUrl) }
            YtDlpWorker.clearCache(targetUrl)
            val wArgs2 = buildCommonDownloadArgs(targetUrl, outTemplate, params, isSpotify = false, fastYouTube = false)
            workerRes = YtDlpWorker.runDownload(
                app = app,
                url = targetUrl,
                argv = wArgs2,
                useCache = false,
                useQjs = true,
                allowPlaylistErrors = params.wholePlaylist,
                onProgress = onWorkerProgress,
                onStage = onWorkerStage,
            )
            if (cancelRequested) throw YoutubeDL.CanceledException()
        }

        // If YouTube returned HTTP 403 and yt-dlp hasn't been updated yet this session, auto-update yt-dlp and retry seamlessly once!
        if (!workerRes.ok &&
            !ytDlpUpdatedThisSession &&
            PlatformResolver.isYouTubeFamily(targetUrl) &&
            (workerRes.error?.contains("403", ignoreCase = true) == true)
        ) {
            val updated = performYtDlpUpdate(silentIfCurrent = false, allowDuringDownload = true)
            if (updated && !cancelRequested) {
                runCatching { cacheDir().deleteRecursively() }
                val wArgs3 = buildCommonDownloadArgs(targetUrl, outTemplate, params, isSpotify = false, fastYouTube = fastYt)
                workerRes = YtDlpWorker.runDownload(
                    app = app,
                    url = targetUrl,
                    argv = wArgs3,
                    useCache = false,
                    useQjs = !fastYt,
                    allowPlaylistErrors = params.wholePlaylist,
                    onProgress = onWorkerProgress,
                    onStage = onWorkerStage,
                )
                if (cancelRequested) throw YoutubeDL.CanceledException()
            }
        }

        if (!workerRes.ok) {
            if (workerRes.workerFailed) {
                // Fallback: cold youtubedl-android execution
                val cachedPrefetch = if (allowCache) {
                    synchronized(prefetchFiles) { prefetchFiles[targetUrl] }?.takeIf {
                        it.first.exists() && System.currentTimeMillis() - it.second < PREFETCH_TTL_MS
                    }?.first
                } else null

                val execFresh: (Boolean) -> Unit = { useFast ->
                    val retryId = "dl_r_${System.currentTimeMillis()}"
                    activeProcessId = retryId
                    val req = YoutubeDLRequest(targetUrl)
                    applyCommonDownloadOptions(req, targetUrl, outTemplate, params, isSpotify = false, fastYouTube = useFast)
                    YoutubeDL.getInstance().execute(req, processId = retryId, redirectErrorStream = false, callback = callback)
                }

                try {
                    if (cachedPrefetch != null) {
                        try {
                            val procId = "dl_${System.currentTimeMillis()}"
                            activeProcessId = procId
                            val req = YoutubeDLRequest(emptyList())
                            req.addOption("--load-info-json", cachedPrefetch.absolutePath)
                            applyCommonDownloadOptions(req, targetUrl, outTemplate, params, isSpotify = false, fastYouTube = fastYt)
                            YoutubeDL.getInstance().execute(req, processId = procId, redirectErrorStream = false, callback = callback)
                        } catch (ce: YoutubeDL.CanceledException) {
                            throw ce
                        } catch (_: Exception) {
                            if (cancelRequested) throw YoutubeDL.CanceledException()
                            synchronized(prefetchFiles) { prefetchFiles.remove(targetUrl) }
                            runCatching { cachedPrefetch.delete() }
                            execFresh(fastYt)
                        }
                    } else {
                        execFresh(if (triedFullClient) false else fastYt)
                    }
                } catch (ce: YoutubeDL.CanceledException) {
                    throw ce
                } catch (e: Exception) {
                    if (cancelRequested) throw YoutubeDL.CanceledException()
                    if (PlatformResolver.isYouTubeFamily(targetUrl) && !triedFullClient) {
                        runCatching { cacheDir().deleteRecursively() }
                        synchronized(prefetchFiles) {
                            prefetchFiles.remove(targetUrl)?.first?.let { runCatching { it.delete() } }
                        }
                        execFresh(false)
                    } else {
                        throw e
                    }
                }
            } else {
                throw YoutubeDLException(workerRes.error ?: I18n.tr(params.lang, "no_files"))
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
                if (!params.createPlaylistName.isNullOrBlank()) {
                    val plName = params.createPlaylistName.trim()
                    val existing = libraryRepo.listPlaylists().firstOrNull { it.name.equals(plName, ignoreCase = true) }
                    val pl = existing ?: libraryRepo.createPlaylist(plName)
                    if (pl != null) {
                        libraryRepo.addItemsToPlaylist(pl.id, listOf(item.id))
                    }
                }
                _libraryChanged.tryEmit(Unit)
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
                val searchQuery = "ytsearch5:$label audio"
                val srJson = YtDlpWorker.runJson(
                    app = app,
                    url = searchQuery,
                    argv = buildSpeedArgs(fastYouTube = false) + listOf("--flat-playlist"),
                    useQjs = false,
                ) ?: run {
                    val srId = "sp_sr_${System.currentTimeMillis()}_$idx"
                    activeProcessId = srId
                    val srReq = YoutubeDLRequest(searchQuery)
                    applySpeedOptions(srReq, fastYouTube = false)
                    srReq.addOption("--flat-playlist")
                    srReq.addOption("--dump-single-json")
                    srReq.addOption("--skip-download")
                    val out = YoutubeDL.getInstance().execute(srReq, processId = srId).out
                    activeProcessId = null
                    out
                }
                if (cancelRequested) break

                val matchUrl = PlatformResolver.pickBestYtMatch(track, srJson)
                if (matchUrl == null) {
                    lastErr = "$label: not found"
                    continue
                }

                val trackDir = File(jobDir, "t_$idx").apply { mkdirs() }
                val stem = sanitizeFileName(label).take(110).ifBlank { "track_${idx + 1}" }
                val numPrefix = if (isCollection) "%03d - ".format(idx + 1) else ""
                val outTemplate = "${trackDir.absolutePath}/$numPrefix$stem.%(ext)s"

                val onSpProg: (Float, Long, Double, Long, Long) -> Unit = { pct, eta, speedBps, total, downloaded ->
                    updateProgressFromWorker(pct, eta, speedBps, total, downloaded, tPrefix, params.lang)
                }
                val onSpStage: (String) -> Unit = { stageLine ->
                    updateStageFromWorker(stageLine, tPrefix, params.lang)
                }

                val spArgsFast = buildCommonDownloadArgs(matchUrl, outTemplate, spParams, isSpotify = true, fastYouTube = true)
                var spRes = YtDlpWorker.runDownload(
                    app = app,
                    url = matchUrl,
                    argv = spArgsFast,
                    useCache = false,
                    useQjs = false,
                    allowPlaylistErrors = false,
                    onProgress = onSpProg,
                    onStage = onSpStage,
                )
                if (cancelRequested) break
                if (!spRes.ok && !spRes.workerFailed) {
                    val spArgsFull = buildCommonDownloadArgs(matchUrl, outTemplate, spParams, isSpotify = true, fastYouTube = false)
                    spRes = YtDlpWorker.runDownload(
                        app = app,
                        url = matchUrl,
                        argv = spArgsFull,
                        useCache = false,
                        useQjs = true,
                        allowPlaylistErrors = false,
                        onProgress = onSpProg,
                        onStage = onSpStage,
                    )
                    if (cancelRequested) break
                }
                if (!spRes.ok) {
                    if (spRes.workerFailed) {
                        val dlId = "sp_dl_${System.currentTimeMillis()}_$idx"
                        activeProcessId = dlId
                        val dlReq = YoutubeDLRequest(matchUrl)
                        applyCommonDownloadOptions(dlReq, matchUrl, outTemplate, spParams, isSpotify = true, fastYouTube = false)
                        YoutubeDL.getInstance().execute(dlReq, processId = dlId, redirectErrorStream = false) { pct, eta, line ->
                            updateProgressFromLine(pct, eta, line, tPrefix, params.lang)
                        }
                        activeProcessId = null
                    } else {
                        throw YoutubeDLException(spRes.error ?: I18n.tr(params.lang, "no_files"))
                    }
                }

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
                    if (!params.createPlaylistName.isNullOrBlank()) {
                        val plName = params.createPlaylistName.trim()
                        val existing = libraryRepo.listPlaylists().firstOrNull { it.name.equals(plName, ignoreCase = true) }
                        val pl = existing ?: libraryRepo.createPlaylist(plName)
                        if (pl != null) {
                            libraryRepo.addItemsToPlaylist(pl.id, listOf(item.id))
                        }
                    }
                    _libraryChanged.tryEmit(Unit)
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

    private fun buildCommonDownloadArgs(
        url: String,
        outTemplate: String,
        params: DownloadParams,
        isSpotify: Boolean,
        fastYouTube: Boolean,
    ): List<String> {
        val args = buildSpeedArgs(fastYouTube, params.turboFragments).toMutableList()
        args.addAll(listOf("-o", outTemplate))
        args.add(if (params.wholePlaylist) "--yes-playlist" else "--no-playlist")

        if (params.mode == "video") {
            val fmt = params.videoFormat.lowercase(Locale.ROOT)
            val fmtExpr = if (fmt == "webm") {
                "bv*[ext=webm]+ba[ext=webm]/b[ext=webm]/bv*+ba/b"
            } else {
                "bv*+ba/b"
            }
            args.addAll(listOf("-f", fmtExpr))

            val sorts = mutableListOf<String>()
            if (params.videoQuality != "best") sorts.add("res:${params.videoQuality}") else sorts.add("res")
            if (params.h264Compat && fmt != "webm") sorts.add("vcodec:h264")
            if (fmt == "mp4" || params.h264Compat) sorts.add("acodec:aac")
            if (sorts.isNotEmpty()) args.addAll(listOf("-S", sorts.joinToString(",")))

            args.addAll(listOf("--merge-output-format", fmt))
            if (fmt != "webm") args.addAll(listOf("--remux-video", fmt))
            if (params.embedSubs) {
                args.add("--write-subs")
                args.add("--write-auto-subs")
                val subLangs = when (params.subLang) {
                    "all" -> "all"
                    "auto" -> if (params.lang == "en") "en.*" else "${params.lang}.*,en.*"
                    else -> "${params.subLang}.*"
                }
                args.addAll(listOf("--sub-langs", subLangs, "--embed-subs"))
            }
            if (params.embedThumbTags) {
                args.add("--embed-metadata")
                if (fmt != "webm") args.add("--embed-thumbnail")
            }
        } else {
            val afmt = params.audioFormat.lowercase(Locale.ROOT)
            val aSel = if (params.audioLang != "auto" && params.audioLang.isNotBlank()) {
                "ba[language^=${params.audioLang}]/ba/b"
            } else "ba/b"
            args.addAll(listOf("-f", aSel, "-x", "--audio-format", afmt))
            if (afmt != "flac" && afmt != "wav") {
                val aq = if (params.audioQuality == "best") "0" else "${params.audioQuality}K"
                args.addAll(listOf("--audio-quality", aq))
            }
            if (params.loudnorm) {
                args.addAll(listOf("--postprocessor-args", "ffmpeg:-af loudnorm=I=-14:TP=-1.5:LRA=11"))
            }
            if (params.embedThumbTags && !isSpotify) {
                args.add("--embed-metadata")
                if (afmt != "wav") args.add("--embed-thumbnail")
            }
        }
        params.cookiesFilePath?.takeIf { it.isNotBlank() && File(it).exists() }?.let {
            args.addAll(listOf("--cookies", it))
        }
        params.archiveFilePath?.takeIf { it.isNotBlank() }?.let {
            args.addAll(listOf("--download-archive", it))
        }

        val tf = params.trimFrom.trim()
        val tt = params.trimTo.trim()
        if (tf.isNotBlank() || tt.isNotBlank()) {
            args.addAll(listOf("--download-sections", "*$tf-$tt", "--force-keyframes-at-cuts"))
        }
        if (params.sponsorBlock && PlatformResolver.isYouTubeFamily(url)) {
            args.addAll(listOf("--sponsorblock-remove", "sponsor,selfpromo,interaction"))
        }
        return args
    }

    private fun applyCommonDownloadOptions(
        req: YoutubeDLRequest,
        url: String,
        outTemplate: String,
        params: DownloadParams,
        isSpotify: Boolean,
        fastYouTube: Boolean = false,
    ) {
        applySpeedOptions(req, fastYouTube, params.turboFragments)
        val nonSpeedArgs = buildCommonDownloadArgs(url, outTemplate, params, isSpotify, fastYouTube = false)
            .drop(buildSpeedArgs(false, params.turboFragments).size)
        req.addCommands(nonSpeedArgs)
    }

    private fun formatProgressBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(Locale.US, "%.1f MiB", mb)
        else String.format(Locale.US, "%.0f KiB", bytes.toDouble() / 1024.0)
    }

    private fun updateStageFromWorker(raw: String, prefix: String, lang: String) {
        val lower = raw.lowercase(Locale.ROOT)
        val stageKey = when {
            lower.contains("merger") -> "pp_Merger"
            lower.contains("extractaudio") -> "pp_FFmpegExtractAudio"
            lower.contains("embedthumbnail") -> "pp_EmbedThumbnail"
            lower.contains("metadata") -> "pp_FFmpegMetadata"
            lower.contains("embedsubtitle") -> "pp_FFmpegEmbedSubtitle"
            lower.contains("videoremuxer") -> "pp_FFmpegVideoRemuxer"
            else -> null
        } ?: return
        val msg = prefix + I18n.tr(lang, stageKey)
        _state.update { it.copy(progress = -1f, statusText = msg, notifDetail = msg) }
    }

    private fun updateProgressFromWorker(
        pct: Float,
        etaSec: Long,
        speedBps: Double,
        totalBytes: Long,
        downloadedBytes: Long,
        prefix: String,
        lang: String,
    ) {
        val clamped = if (pct >= 0f) (pct / 100f).coerceIn(0f, 1f) else -1f
        val parts = mutableListOf<String>()
        val sz = formatProgressBytes(if (totalBytes > 0L) totalBytes else downloadedBytes)
        if (sz.isNotBlank()) parts.add(sz)
        if (speedBps > 0.0) parts.add("${formatProgressBytes(speedBps.toLong())}/s")
        parts.add("ETA ${MainViewModel.formatEta(etaSec)}")
        val msg = I18n.tr(
            lang,
            "speed_eta",
            "prefix" to prefix,
            "pct" to if (pct >= 0f) pct.toInt().coerceIn(0, 100) else 0,
            "extra" to parts.joinToString(" · "),
        )
        _state.update { it.copy(progress = clamped, statusText = msg, notifDetail = msg) }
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
            YtDlpWorker.abortAndRestart(app)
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
