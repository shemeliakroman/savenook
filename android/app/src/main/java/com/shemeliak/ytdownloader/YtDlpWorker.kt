package com.shemeliak.ytdownloader

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class WorkerResult(
    val ok: Boolean,
    val error: String? = null,
    val workerFailed: Boolean = false,
)

object YtDlpWorker {
    private val rpcLock = Any()
    private val procLock = Any()
    private val idSeq = AtomicLong(1L)

    @Volatile
    private var process: Process? = null
    @Volatile
    private var writer: BufferedWriter? = null
    @Volatile
    private var reader: BufferedReader? = null
    @Volatile
    private var ready: Boolean = false
    @Volatile
    private var stderrRing = ArrayDeque<String>(48)

    @Volatile
    var activePrefetchUrl: String? = null
        private set
    @Volatile
    private var activePrefetchLatch: CountDownLatch? = null

    private const val WORKER_FILENAME = "savenook_worker.py"
    private const val READY_TIMEOUT_SEC = 15L

    internal const val WORKER_SCRIPT: String = """import sys
import os
import json
import copy
import time

_PROTO_OUT = sys.stdout
sys.stdout = sys.stderr

def emit(obj):
    _PROTO_OUT.write(json.dumps(obj, ensure_ascii=False) + "\n")
    _PROTO_OUT.flush()

ytdlp_path = os.environ.get("SAVENOOK_YTDLP", "")
if ytdlp_path and os.path.exists(ytdlp_path):
    sys.path.insert(0, ytdlp_path)

import yt_dlp

INFO_CACHE = {}
CACHE_TTL = 180.0
CACHE_MAX = 12
STAGE_TAGS = (
    "[Merger]",
    "[ExtractAudio]",
    "[EmbedThumbnail]",
    "[Metadata]",
    "[EmbedSubtitle]",
    "[VideoRemuxer]",
)

def _prune_cache():
    now = time.time()
    for k in [k for k, v in INFO_CACHE.items() if now - v["ts"] > CACHE_TTL]:
        INFO_CACHE.pop(k, None)
    while len(INFO_CACHE) > CACHE_MAX:
        oldest = min(INFO_CACHE, key=lambda k: INFO_CACHE[k]["ts"])
        INFO_CACHE.pop(oldest, None)

def _build_opts(argv, req_id, use_qjs, errors, emit_progress=False, allow_playlist_errors=False):
    _, _, urls, ydl_opts = yt_dlp.parse_options(argv)
    last_emit = [0.0]

    class WLogger:
        def debug(self, msg):
            if emit_progress and msg:
                s = str(msg)
                for tag in STAGE_TAGS:
                    if tag in s:
                        emit({"id": req_id, "type": "stage", "line": s})
                        break

        def info(self, msg):
            self.debug(msg)

        def warning(self, msg):
            pass

        def error(self, msg):
            if msg:
                errors.append(str(msg))

    def on_prog(d):
        if not emit_progress:
            return
        st = d.get("status")
        if st == "downloading":
            now = time.monotonic()
            dl = int(d.get("downloaded_bytes") or 0)
            tot = int(d.get("total_bytes") or d.get("total_bytes_estimate") or 0)
            if now - last_emit[0] < 0.15 and not (tot > 0 and dl >= tot):
                return
            last_emit[0] = now
            pct = (dl * 100.0 / tot) if tot > 0 else -1.0
            eta_raw = d.get("eta")
            spd_raw = d.get("speed")
            emit({
                "id": req_id,
                "type": "progress",
                "pct": round(pct, 1),
                "eta": int(eta_raw) if eta_raw is not None else -1,
                "speed": float(spd_raw) if spd_raw is not None else -1.0,
                "total": tot,
                "downloaded": dl,
            })

    def on_pp(d):
        if emit_progress and d.get("status") == "started":
            pp = d.get("postprocessor") or ""
            if pp:
                emit({"id": req_id, "type": "pp", "name": pp})

    ydl_opts["quiet"] = True
    ydl_opts["no_warnings"] = True
    ydl_opts["noprogress"] = True
    ydl_opts["ignoreerrors"] = bool(allow_playlist_errors)
    ydl_opts["logger"] = WLogger()
    if emit_progress:
        ydl_opts["progress_hooks"] = [on_prog]
        ydl_opts["postprocessor_hooks"] = [on_pp]
    ff = os.environ.get("SAVENOOK_FFMPEG", "")
    if ff and os.path.exists(ff):
        ydl_opts["ffmpeg_location"] = ff
    qjs = os.environ.get("SAVENOOK_QJS", "")
    if use_qjs and qjs and os.path.exists(qjs):
        ydl_opts["js_runtimes"] = {"quickjs": {"path": qjs}}
    else:
        ydl_opts["js_runtimes"] = {}
    return urls, ydl_opts

emit({"type": "ready", "ver": getattr(getattr(yt_dlp, "version", None), "__version__", "")})

for raw_line in sys.stdin:
    raw_line = raw_line.strip()
    if not raw_line:
        continue
    req_id = ""
    errors = []
    url = ""
    use_cache = False
    try:
        req = json.loads(raw_line)
        req_id = req.get("id", "")
        cmd = req.get("cmd", "")
        if cmd == "ping":
            emit({"id": req_id, "type": "done", "ok": True})
        elif cmd == "clear_cache":
            target = req.get("url")
            if target:
                INFO_CACHE.pop(target, None)
            else:
                INFO_CACHE.clear()
            emit({"id": req_id, "type": "done", "ok": True})
        elif cmd == "prefetch":
            _prune_cache()
            url = req["url"]
            argv = req.get("argv", [])
            use_qjs = bool(req.get("use_qjs", False))
            _, ydl_opts = _build_opts(argv, req_id, use_qjs, errors, emit_progress=False, allow_playlist_errors=False)
            with yt_dlp.YoutubeDL(ydl_opts) as ydl:
                info = ydl.extract_info(url, download=False, process=False)
                cookies = list(ydl.cookiejar)
            if isinstance(info, dict) and info.get("_type") in (None, "video"):
                INFO_CACHE[url] = {"info": info, "cookies": cookies, "ts": time.time()}
                _prune_cache()
                emit({"id": req_id, "type": "done", "ok": True, "cached": True})
            else:
                emit({"id": req_id, "type": "done", "ok": False, "error": "not_single_video"})
        elif cmd == "json":
            url = req["url"]
            argv = req.get("argv", [])
            use_qjs = bool(req.get("use_qjs", False))
            _, ydl_opts = _build_opts(argv, req_id, use_qjs, errors, emit_progress=False, allow_playlist_errors=False)
            with yt_dlp.YoutubeDL(ydl_opts) as ydl:
                info = ydl.extract_info(url, download=False)
                sanitized = ydl.sanitize_info(info) if info else {}
            emit({"id": req_id, "type": "done", "ok": True, "json": json.dumps(sanitized, ensure_ascii=False)})
        elif cmd == "download":
            url = req["url"]
            argv = req.get("argv", [])
            use_cache = bool(req.get("use_cache", False))
            use_qjs = bool(req.get("use_qjs", False))
            allow_pl_err = bool(req.get("allow_playlist_errors", False))
            urls, ydl_opts = _build_opts(
                argv,
                req_id,
                use_qjs,
                errors,
                emit_progress=True,
                allow_playlist_errors=allow_pl_err,
            )
            cached = None
            if use_cache:
                _prune_cache()
                cached = INFO_CACHE.get(url)
            with yt_dlp.YoutubeDL(ydl_opts) as ydl:
                if cached is not None:
                    try:
                        for ck in cached["cookies"]:
                            ydl.cookiejar.set_cookie(ck)
                        ydl.process_ie_result(copy.deepcopy(cached["info"]), download=True)
                    except Exception:
                        INFO_CACHE.pop(url, None)
                        raise
                else:
                    ydl.download(urls if urls else [url])
            emit({"id": req_id, "type": "done", "ok": True, "used_cache": cached is not None})
        else:
            emit({"id": req_id, "type": "done", "ok": False, "error": "unknown cmd: " + str(cmd)})
    except Exception as e:
        if use_cache and url:
            INFO_CACHE.pop(url, None)
        err_msg = "; ".join(errors[-2:]) if errors else str(e)
        emit({"id": req_id, "type": "done", "ok": False, "error": err_msg or str(e)})
"""

    fun isReady(): Boolean = synchronized(procLock) {
        ready && process?.isAlive == true && writer != null && reader != null
    }

    private fun ensureWorkerFile(app: Application): File {
        val baseDir = File(app.noBackupFilesDir, "youtubedl-android").apply { mkdirs() }
        val scriptFile = File(baseDir, WORKER_FILENAME)
        val existing = if (scriptFile.exists()) runCatching { scriptFile.readText(Charsets.UTF_8) }.getOrNull() else null
        if (existing != WORKER_SCRIPT) {
            scriptFile.writeText(WORKER_SCRIPT, Charsets.UTF_8)
        }
        return scriptFile
    }

    fun warmup(app: Application): Boolean {
        synchronized(rpcLock) {
            return ensureStartedLocked(app)
        }
    }

    private fun ensureStartedLocked(app: Application): Boolean {
        if (isReady()) return true
        destroyProcessOnly()

        return runCatching {
            val baseDir = File(app.noBackupFilesDir, "youtubedl-android")
            val pythonDir = File(baseDir, "packages/python")
            val ffmpegDir = File(baseDir, "packages/ffmpeg")
            val aria2cDir = File(baseDir, "packages/aria2c")
            val ytdlpPath = File(baseDir, "yt-dlp/yt-dlp")
            val binDir = File(app.applicationInfo.nativeLibraryDir)
            val pythonPath = File(binDir, "libpython.so")
            val ffmpegPath = File(binDir, "libffmpeg.so")
            val quickJsPath = File(binDir, "libqjs.so")

            if (!pythonPath.exists() || !ytdlpPath.exists()) {
                return false
            }

            val scriptFile = ensureWorkerFile(app)
            val pb = ProcessBuilder(pythonPath.absolutePath, "-u", scriptFile.absolutePath)
                .redirectErrorStream(false)

            val env = pb.environment()
            env["LD_LIBRARY_PATH"] = "${pythonDir.absolutePath}/usr/lib:${ffmpegDir.absolutePath}/usr/lib:${aria2cDir.absolutePath}/usr/lib"
            env["SSL_CERT_FILE"] = "${pythonDir.absolutePath}/usr/etc/tls/cert.pem"
            val curPath = System.getenv("PATH") ?: ""
            env["PATH"] = "$curPath:${binDir.absolutePath}"
            env["PYTHONHOME"] = "${pythonDir.absolutePath}/usr"
            env["HOME"] = "${pythonDir.absolutePath}/usr"
            env["TMPDIR"] = app.cacheDir.absolutePath
            env["PYTHONUNBUFFERED"] = "1"
            env["PYTHONDONTWRITEBYTECODE"] = "1"
            env["SAVENOOK_YTDLP"] = ytdlpPath.absolutePath
            env["SAVENOOK_FFMPEG"] = ffmpegPath.absolutePath
            env["SAVENOOK_QJS"] = quickJsPath.absolutePath

            val ring = ArrayDeque<String>(48)
            val proc = pb.start()
            val errReader = BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8))
            Thread({
                runCatching {
                    while (true) {
                        val line = errReader.readLine() ?: break
                        synchronized(ring) {
                            if (ring.size >= 40) ring.removeFirst()
                            ring.addLast(line)
                        }
                    }
                }
            }, "SaveNook-WorkerErr").apply {
                isDaemon = true
                start()
            }

            val bw = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
            val br = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))

            // Wait for {"type":"ready"} with a timeout guard
            val readyLatch = CountDownLatch(1)
            val gotReady = AtomicBoolean(false)
            val starter = Thread({
                runCatching {
                    val line = br.readLine()
                    if (!line.isNullOrBlank()) {
                        val obj = JSONObject(line)
                        if (obj.optString("type") == "ready") {
                            gotReady.set(true)
                        }
                    }
                }
                readyLatch.countDown()
            }, "SaveNook-WorkerReady").apply {
                isDaemon = true
                start()
            }

            val finished = readyLatch.await(READY_TIMEOUT_SEC, TimeUnit.SECONDS)
            if (!finished || !gotReady.get()) {
                runCatching { starter.interrupt() }
                runCatching { proc.destroyForcibly() }
                return false
            }

            synchronized(procLock) {
                process = proc
                writer = bw
                reader = br
                stderrRing = ring
                ready = true
            }
            true
        }.getOrDefault(false)
    }

    private fun destroyProcessOnly() {
        val oldProc: Process?
        val oldW: BufferedWriter?
        val oldR: BufferedReader?
        synchronized(procLock) {
            ready = false
            oldProc = process
            oldW = writer
            oldR = reader
            process = null
            writer = null
            reader = null
        }
        runCatching { oldW?.close() }
        runCatching { oldR?.close() }
        runCatching { oldProc?.destroyForcibly() }
    }

    fun stop() {
        destroyProcessOnly()
    }

    fun restart(app: Application) {
        destroyProcessOnly()
        Thread({
            runCatching { warmup(app) }
        }, "SaveNook-WorkerRestart").apply {
            isDaemon = true
            start()
        }
    }

    /** Kills the live worker outside rpcLock so any blocked readLine() returns immediately. */
    fun abortAndRestart(app: Application) {
        activePrefetchLatch?.countDown()
        activePrefetchUrl = null
        activePrefetchLatch = null
        destroyProcessOnly()
        Thread({
            runCatching { warmup(app) }
        }, "SaveNook-WorkerWarm").apply {
            isDaemon = true
            start()
        }
    }

    fun waitForInflightPrefetch(url: String, isCancelled: () -> Boolean, timeoutMs: Long = 10_000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (isCancelled()) return false
            val latch = activePrefetchLatch
            if (latch == null || activePrefetchUrl != url) return true
            if (latch.await(120L, TimeUnit.MILLISECONDS)) return true
        }
        return false
    }

    private fun sendAndReadLocked(
        app: Application,
        payload: JSONObject,
        onEvent: ((JSONObject) -> Unit)? = null,
    ): JSONObject? {
        if (!ensureStartedLocked(app)) return null
        val bw: BufferedWriter
        val br: BufferedReader
        synchronized(procLock) {
            bw = writer ?: return null
            br = reader ?: return null
        }
        val reqId = payload.optString("id")
        return try {
            bw.write(payload.toString())
            bw.write("\n")
            bw.flush()
            while (true) {
                val line = br.readLine() ?: run {
                    destroyProcessOnly()
                    return null
                }
                if (line.isBlank()) continue
                val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                if (reqId.isNotBlank() && obj.optString("id") != reqId) continue
                if (obj.optString("type") == "done") {
                    return obj
                }
                onEvent?.invoke(obj)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        } catch (_: Exception) {
            destroyProcessOnly()
            null
        }
    }

    private fun nextId(prefix: String): String = "${prefix}_${idSeq.getAndIncrement()}"

    fun clearCache(url: String? = null) {
        if (!isReady()) return
        synchronized(rpcLock) {
            val bw: BufferedWriter
            val br: BufferedReader
            synchronized(procLock) {
                bw = writer ?: return
                br = reader ?: return
            }
            runCatching {
                val id = nextId("cc")
                val payload = JSONObject().apply {
                    put("id", id)
                    put("cmd", "clear_cache")
                    if (!url.isNullOrBlank()) put("url", url)
                }
                bw.write(payload.toString())
                bw.write("\n")
                bw.flush()
                while (true) {
                    val line = br.readLine() ?: break
                    val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    if (obj.optString("id") == id && obj.optString("type") == "done") break
                }
            }.onFailure {
                destroyProcessOnly()
            }
        }
    }

    fun prefetch(app: Application, url: String, argv: List<String>, useQjs: Boolean): Boolean {
        val latch = CountDownLatch(1)
        activePrefetchUrl = url
        activePrefetchLatch = latch
        return try {
            synchronized(rpcLock) {
                val payload = JSONObject().apply {
                    put("id", nextId("pf"))
                    put("cmd", "prefetch")
                    put("url", url)
                    put("argv", JSONArray(argv))
                    put("use_qjs", useQjs)
                }
                val done = sendAndReadLocked(app, payload)
                done?.optBoolean("ok", false) == true
            }
        } finally {
            if (activePrefetchLatch === latch) {
                activePrefetchUrl = null
                activePrefetchLatch = null
            }
            latch.countDown()
        }
    }

    fun runJson(app: Application, url: String, argv: List<String>, useQjs: Boolean): String? {
        synchronized(rpcLock) {
            val payload = JSONObject().apply {
                put("id", nextId("js"))
                put("cmd", "json")
                put("url", url)
                put("argv", JSONArray(argv))
                put("use_qjs", useQjs)
            }
            val done = sendAndReadLocked(app, payload) ?: return null
            if (!done.optBoolean("ok", false)) return null
            return done.optString("json", "").ifBlank { null }
        }
    }

    fun runDownload(
        app: Application,
        url: String,
        argv: List<String>,
        useCache: Boolean,
        useQjs: Boolean,
        allowPlaylistErrors: Boolean,
        onProgress: (pct: Float, eta: Long, speedBps: Double, totalBytes: Long, downloadedBytes: Long) -> Unit,
        onStage: (String) -> Unit,
    ): WorkerResult {
        synchronized(rpcLock) {
            val payload = JSONObject().apply {
                put("id", nextId("dl"))
                put("cmd", "download")
                put("url", url)
                put("argv", JSONArray(argv))
                put("use_cache", useCache)
                put("use_qjs", useQjs)
                put("allow_playlist_errors", allowPlaylistErrors)
            }
            val done = sendAndReadLocked(app, payload) { ev ->
                when (ev.optString("type")) {
                    "progress" -> {
                        onProgress(
                            ev.optDouble("pct", -1.0).toFloat(),
                            ev.optLong("eta", -1L),
                            ev.optDouble("speed", -1.0),
                            ev.optLong("total", 0L),
                            ev.optLong("downloaded", 0L),
                        )
                    }
                    "stage" -> onStage(ev.optString("line", ""))
                    "pp" -> onStage(ev.optString("name", ""))
                }
            }
            if (done == null) {
                return WorkerResult(ok = false, error = "worker_unavailable", workerFailed = true)
            }
            return if (done.optBoolean("ok", false)) {
                WorkerResult(ok = true)
            } else {
                WorkerResult(ok = false, error = done.optString("error", "download_error"))
            }
        }
    }
}
