package com.shemeliak.ytdownloader

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.Executors

data class RemoteMediaItem(
    val id: String,
    val title: String,
    val name: String,
    val kind: String,
    val ext: String,
    val sizeBytes: Long,
)

class WifiTransferServer(
    private val context: Context,
    private val libraryRepo: LibraryRepo,
    private val onReceived: (MediaItem) -> Unit,
) {
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    @Volatile
    var token: String = ""
        private set
    @Volatile
    var url: String = ""
        private set
    val isRunning: Boolean
        get() = serverSocket != null && !serverSocket!!.isClosed

    private fun localIp(): String {
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        val ip = a.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) return ip
                    }
                }
            }
        }
        return "127.0.0.1"
    }

    fun start(): String {
        if (isRunning) return url
        val rnd = ByteArray(4)
        SecureRandom().nextBytes(rnd)
        token = rnd.joinToString("") { "%02x".format(it) }
        val ss = ServerSocket(0)
        serverSocket = ss
        url = "http://${localIp()}:${ss.localPort}/?t=$token"
        pool.execute {
            while (!ss.isClosed) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                pool.execute { handleClient(client) }
            }
        }
        return url
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        url = ""
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 30_000
            val input = BufferedInputStream(sock.getInputStream())
            val output = BufferedOutputStream(sock.getOutputStream())
            val reqLine = readLine(input) ?: return
            val parts = reqLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val target = parts[1]
            val headers = HashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }

            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "")
            val qMap = query.split('&').mapNotNull {
                val i = it.indexOf('=')
                if (i > 0) it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8") else null
            }.toMap()
            if (qMap["t"] != token) {
                writeBytes(output, "403 Forbidden", "text/plain", "Forbidden".encodeToByteArray())
                return
            }

            when {
                method == "GET" && path == "/" -> {
                    val items = libraryRepo.listItems().filter { it.exists }
                    val rows = items.joinToString("") {
                        val safeT = it.title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        val mb = "%.1f MB".format(it.sizeBytes / (1024.0 * 1024.0))
                        """<a class="row" href="/dl/${it.id}?t=$token"><div><b>$safeT</b><small>${it.ext} · $mb</small></div><span>↓</span></a>"""
                    }
                    val html = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>SaveNook Phone Wi-Fi</title>
<style>body{margin:0;padding:18px;background:#141418;color:#f1f1f5;font-family:system-ui,sans-serif}
.card{background:#1e1e24;border-radius:14px;padding:14px;margin-bottom:14px}
.row{display:flex;justify-content:space-between;align-items:center;padding:10px 12px;background:#2a2a32;border-radius:10px;margin-top:8px;color:#f1f1f5;text-decoration:none}
.row small{display:block;color:#8b8b99;font-size:11px}.row span{background:#e5383b;color:#fff;padding:5px 10px;border-radius:8px;font-weight:700}
button{background:#e5383b;color:#fff;border:0;border-radius:9px;padding:10px 14px;font-weight:700}</style></head><body>
<h2>SaveNook Phone</h2><div class="card"><b>Send to Phone</b><br><input id="f" type="file" style="margin:10px 0"><br>
<button onclick="up()">Upload</button> <span id="st"></span></div>
<div class="card"><b>Library (${items.size})</b>$rows</div>
<script>async function up(){const f=document.getElementById('f').files[0];if(!f)return;document.getElementById('st').textContent='...';
const r=await fetch('/api/upload?t=$token&name='+encodeURIComponent(f.name),{method:'POST',body:f});document.getElementById('st').textContent=r.ok?'OK':'Err';}</script></body></html>"""
                    writeBytes(output, "200 OK", "text/html; charset=utf-8", html.encodeToByteArray())
                }
                method == "GET" && path == "/api/items" -> {
                    val arr = JSONArray()
                    libraryRepo.listItems().filter { it.exists }.forEach {
                        arr.put(JSONObject().apply {
                            put("id", it.id)
                            put("title", it.title)
                            put("name", it.displayName.ifBlank { "${it.title}.${it.ext.lowercase()}" })
                            put("kind", it.kind)
                            put("ext", it.ext)
                            put("size", it.sizeBytes)
                        })
                    }
                    writeBytes(output, "200 OK", "application/json; charset=utf-8", arr.toString().encodeToByteArray())
                }
                method == "GET" && path.startsWith("/dl/") -> {
                    val id = path.removePrefix("/dl/")
                    val it = libraryRepo.get(id)
                    if (it == null || !it.exists) {
                        writeBytes(output, "404 Not Found", "text/plain", "Not found".encodeToByteArray())
                        return
                    }
                    val uri = Uri.parse(it.uriString)
                    val ins = if (uri.scheme == "file") File(uri.path ?: return).inputStream()
                    else context.contentResolver.openInputStream(uri) ?: return
                    val fn = it.displayName.ifBlank { "${it.title}.${it.ext.lowercase()}" }.replace("\"", "_")
                    val asciiFn = fn.replace(Regex("[^\\x20-\\x7E]"), "_").ifBlank { "media.${it.ext.lowercase()}" }
                    val utf8Fn = URLEncoder.encode(fn, "UTF-8").replace("+", "%20")
                    val mime = LibraryRepo.mimeForExt(it.ext, it.kind)
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: $mime\r\nContent-Length: ${it.sizeBytes}\r\nContent-Disposition: attachment; filename=\"$asciiFn\"; filename*=UTF-8''$utf8Fn\r\nConnection: close\r\n\r\n"
                    output.write(hdr.encodeToByteArray())
                    ins.use { src ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = src.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                        }
                    }
                    output.flush()
                }
                method == "POST" && path == "/api/upload" -> {
                    val len = headers["content-length"]?.toLongOrNull() ?: -1L
                    if (len <= 0L) {
                        writeBytes(output, "400 Bad Request", "application/json", """{"ok":false,"error":"empty"}""".encodeToByteArray())
                        return
                    }
                    val rawName = qMap["name"] ?: "transfer.mp4"
                    val safeName = rawName.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1f]"), "_").trim().ifBlank { "transfer.mp4" }
                    val tmp = File(context.cacheDir, "wifi_${System.currentTimeMillis()}_$safeName")
                    try {
                        var left = len
                        FileOutputStream(tmp).use { fos ->
                            val buf = ByteArray(65536)
                            while (left > 0) {
                                val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                                if (r <= 0) break
                                fos.write(buf, 0, r)
                                left -= r
                            }
                        }
                        if (left != 0L || tmp.length() != len) {
                            writeBytes(output, "400 Bad Request", "application/json", """{"ok":false,"error":"incomplete"}""".encodeToByteArray())
                            return
                        }
                        val ext = safeName.substringAfterLast('.', "mp4").lowercase()
                        val mode = if (ext in LibraryRepo.AUDIO_EXTS) "audio" else "video"
                        val imported = libraryRepo.importDownloadedFile(tmp, mode, null, "Wi-Fi", null, null, "web")
                        if (imported != null) onReceived(imported)
                        writeBytes(output, "200 OK", "application/json", """{"ok":true}""".encodeToByteArray())
                    } finally {
                        runCatching { tmp.delete() }
                    }
                }
                else -> writeBytes(output, "404 Not Found", "text/plain", "Not found".encodeToByteArray())
            }
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) return sb.toString()
        }
    }

    private fun writeBytes(out: BufferedOutputStream, status: String, ctype: String, data: ByteArray) {
        val hdr = "HTTP/1.1 $status\r\nContent-Type: $ctype\r\nContent-Length: ${data.size}\r\nConnection: close\r\n\r\n"
        out.write(hdr.encodeToByteArray())
        out.write(data)
        out.flush()
    }

    companion object {
        fun fetchRemoteItems(transferUrl: String): List<RemoteMediaItem> {
            val base = transferUrl.substringBefore('?').trimEnd('/')
            val tok = transferUrl.substringAfter("t=", "").substringBefore('&')
            if (base.isBlank() || tok.isBlank()) return emptyList()
            val conn = (URL("$base/api/items?t=${URLEncoder.encode(tok, "UTF-8")}").openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 8000
            }
            val arr = JSONArray(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val out = mutableListOf<RemoteMediaItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    RemoteMediaItem(
                        id = o.optString("id"),
                        title = o.optString("title", "Media"),
                        name = o.optString("name", "media.mp4"),
                        kind = o.optString("kind", "video"),
                        ext = o.optString("ext", "MP4"),
                        sizeBytes = o.optLong("size", 0L),
                    )
                )
            }
            return out
        }

        fun downloadRemoteItem(
            context: Context,
            transferUrl: String,
            item: RemoteMediaItem,
            libraryRepo: LibraryRepo,
        ): MediaItem? {
            val base = transferUrl.substringBefore('?').trimEnd('/')
            val tok = transferUrl.substringAfter("t=", "").substringBefore('&')
            val safeName = item.name.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1f]"), "_").ifBlank { "${item.id}.${item.ext.lowercase()}" }
            val tmp = File(context.cacheDir, "pull_${System.currentTimeMillis()}_$safeName")
            return try {
                val conn = (URL("$base/dl/${item.id}?t=${URLEncoder.encode(tok, "UTF-8")}").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 30_000
                }
                if (conn.responseCode !in 200..299) return null
                val expectedLen = conn.contentLengthLong.takeIf { it > 0L } ?: item.sizeBytes
                var written = 0L
                conn.inputStream.use { ins ->
                    FileOutputStream(tmp).use { fos ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = ins.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                            written += n
                        }
                    }
                }
                if (written <= 0L || (expectedLen > 0L && written != expectedLen)) return null
                libraryRepo.importDownloadedFile(tmp, item.kind, item.title, "Wi-Fi", null, null, "web")
            } finally {
                runCatching { tmp.delete() }
            }
        }
    }
}
