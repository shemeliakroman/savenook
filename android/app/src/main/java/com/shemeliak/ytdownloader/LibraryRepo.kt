package com.shemeliak.ytdownloader

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Size
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class MediaItem(
    val id: String,
    val uriString: String,
    val displayName: String,
    val kind: String, // "video" | "audio"
    val title: String,
    val channel: String,
    val durationSec: Long,
    val ext: String,
    val resolution: String,
    val sizeBytes: Long,
    val sourceUrl: String?,
    val thumbPath: String?,
    val addedAt: Long,
    val exists: Boolean = true,
    val platform: String = "",
    val lastPositionMs: Long = 0L,
    val favorite: Boolean = false,
    val fingerprint: String = "",
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val folderName: String = "",
)

data class UserPlaylist(
    val id: String,
    val name: String,
    val itemIds: List<String> = emptyList(),
)

data class SyncedPlaylist(
    val id: String,
    val title: String,
    val url: String,
    val mode: String = "audio",
    val format: String = "mp3",
    val quality: String = "best",
    val lastSyncMs: Long = 0L,
)

data class HistoryEntry(
    val url: String,
    val title: String,
    val platform: String = "",
    val tsMs: Long = System.currentTimeMillis(),
    val mode: String = "video",
    val format: String = "MP4",
)

data class UsageStats(
    val downloadsTotal: Int = 0,
    val listenSeconds: Long = 0L,
    val channelPlays: Map<String, Long> = emptyMap(),
)

data class StorageBreakdown(
    val videoBytes: Long = 0L,
    val videoCount: Int = 0,
    val audioBytes: Long = 0L,
    val audioCount: Int = 0,
    val cacheBytes: Long = 0L,
    val largest: List<MediaItem> = emptyList(),
)

class LibraryRepo private constructor(private val context: Context) {
    private val lock = Any()
    private val dbFile = File(context.filesDir, "library.json")
    private val thumbsDir = File(context.filesDir, "thumbs").apply { mkdirs() }
    private val items = mutableListOf<MediaItem>()
    private val treeUris = mutableSetOf<String>()
    private val playlists = mutableListOf<UserPlaylist>()
    private val syncedPlaylists = mutableListOf<SyncedPlaylist>()
    private val history = mutableListOf<HistoryEntry>()
    private val customOrder = mutableListOf<String>()
    private var downloadsTotal = 0
    private var listenSeconds = 0L
    private val channelPlays = mutableMapOf<String, Long>()
    private val existsCache = ConcurrentHashMap<String, Pair<Boolean, Long>>()
    private val existsCacheTtlMs = 15_000L

    companion object {
        @Volatile
        private var instance: LibraryRepo? = null

        fun getInstance(context: Context): LibraryRepo =
            instance ?: synchronized(this) {
                instance ?: LibraryRepo(context.applicationContext).also { instance = it }
            }

        val VIDEO_EXTS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v")
        val AUDIO_EXTS = setOf("mp3", "m4a", "opus", "flac", "wav", "ogg", "aac")
        val MEDIA_EXTS = VIDEO_EXTS + AUDIO_EXTS

        fun mimeForExt(ext: String, kind: String): String = when (ext.lowercase(Locale.ROOT)) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "opus", "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            else -> if (kind == "audio") "audio/*" else "video/*"
        }

        fun makeId(key: String): String {
            val md = MessageDigest.getInstance("SHA-1")
            val bytes = md.digest(key.encodeToByteArray())
            return bytes.take(6).joinToString("") { "%02x".format(it) }
        }

        fun cleanTitle(fileName: String): String {
            val stem = fileName.substringBeforeLast('.')
            return stem.replace(Regex("\\s*\\[[A-Za-z0-9_-]{8,15}]$"), "").trim().ifEmpty { stem }
        }

        fun extractYtId(text: String?): String? {
            if (text.isNullOrBlank()) return null
            Regex("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})").find(text)?.let {
                return it.groupValues[1]
            }
            Regex("\\[([A-Za-z0-9_-]{11})]\\.[^.]+$").find(text)?.let {
                return it.groupValues[1]
            }
            return null
        }

        fun normalizeFileNameForDup(name: String): String {
            val low = name.trim().lowercase(Locale.ROOT)
            val dot = low.lastIndexOf('.')
            val stem = if (dot > 0) low.substring(0, dot) else low
            val ext = if (dot > 0) low.substring(dot) else ""
            val cleanStem = stem
                .replace(Regex("\\s*\\(\\d+\\)$"), "")
                .replace(Regex("\\s*-\\s*copy$"), "")
                .replace(Regex("_\\d{4}$"), "")
                .trim()
            return cleanStem + ext
        }

        fun normalizeTitleForDup(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            var s = PlatformResolver.stripTitleJunk(raw).lowercase(Locale.ROOT)
            s = s.replace(Regex("\\s*\\(\\d+\\)$"), "")
            s = s.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
            return s
        }

        fun formatRes(height: Int): String = when {
            height >= 4320 -> "8K"
            height >= 2160 -> "4K"
            height >= 1440 -> "2K"
            height > 0 -> "${height}p"
            else -> ""
        }
    }

    init {
        load()
    }

    fun load() {
        synchronized(lock) {
            items.clear()
            treeUris.clear()
            playlists.clear()
            syncedPlaylists.clear()
            history.clear()
            customOrder.clear()
            channelPlays.clear()
            downloadsTotal = 0
            listenSeconds = 0L
            if (!dbFile.exists()) return
            try {
                val root = JSONObject(dbFile.readText(Charsets.UTF_8))
                val fArr = root.optJSONArray("folders") ?: JSONArray()
                for (i in 0 until fArr.length()) {
                    fArr.optString(i)?.takeIf { it.isNotBlank() }?.let { treeUris.add(it) }
                }
                val arr = root.optJSONArray("items") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val uri = o.optString("uri")
                    if (id.isBlank() || uri.isBlank()) continue
                    items.add(
                        MediaItem(
                            id = id,
                            uriString = uri,
                            displayName = o.optString("displayName", ""),
                            kind = o.optString("kind", "video"),
                            title = o.optString("title", "Untitled"),
                            channel = o.optString("channel", ""),
                            durationSec = o.optLong("durationSec", 0L),
                            ext = o.optString("ext", ""),
                            resolution = o.optString("resolution", ""),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            sourceUrl = o.optString("sourceUrl", "").ifBlank { null },
                            thumbPath = o.optString("thumbPath", "").ifBlank { null },
                            addedAt = o.optLong("addedAt", System.currentTimeMillis()),
                            platform = o.optString("platform", ""),
                            lastPositionMs = o.optLong("lastPositionMs", 0L),
                            favorite = o.optBoolean("favorite", false),
                            fingerprint = o.optString("fingerprint", ""),
                            playCount = o.optInt("playCount", 0),
                            lastPlayedAt = o.optLong("lastPlayedAt", 0L),
                            folderName = o.optString("folderName", ""),
                        )
                    )
                }
                val pArr = root.optJSONArray("playlists") ?: JSONArray()
                for (i in 0 until pArr.length()) {
                    val o = pArr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val name = o.optString("name")
                    if (id.isBlank() || name.isBlank()) continue
                    val idArr = o.optJSONArray("itemIds") ?: JSONArray()
                    val ids = (0 until idArr.length()).mapNotNull { idArr.optString(it).takeIf(String::isNotBlank) }
                    playlists.add(UserPlaylist(id, name, ids))
                }
                val sArr = root.optJSONArray("syncedPlaylists") ?: JSONArray()
                for (i in 0 until sArr.length()) {
                    val o = sArr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val u = o.optString("url")
                    if (id.isBlank() || u.isBlank()) continue
                    syncedPlaylists.add(
                        SyncedPlaylist(
                            id = id,
                            title = o.optString("title", u),
                            url = u,
                            mode = o.optString("mode", "audio"),
                            format = o.optString("format", "mp3"),
                            quality = o.optString("quality", "best"),
                            lastSyncMs = o.optLong("lastSyncMs", 0L),
                        )
                    )
                }
                val hArr = root.optJSONArray("history") ?: JSONArray()
                for (i in 0 until hArr.length()) {
                    val o = hArr.optJSONObject(i) ?: continue
                    val u = o.optString("url")
                    if (u.isBlank()) continue
                    history.add(
                        HistoryEntry(
                            url = u,
                            title = o.optString("title", u),
                            platform = o.optString("platform", ""),
                            tsMs = o.optLong("tsMs", 0L),
                            mode = o.optString("mode", "video"),
                            format = o.optString("format", "MP4"),
                        )
                    )
                }
                val cArr = root.optJSONArray("customOrder") ?: JSONArray()
                for (i in 0 until cArr.length()) {
                    cArr.optString(i)?.takeIf { it.isNotBlank() }?.let { customOrder.add(it) }
                }
                root.optJSONObject("stats")?.let { st ->
                    downloadsTotal = st.optInt("downloadsTotal", 0)
                    listenSeconds = st.optLong("listenSeconds", 0L)
                    st.optJSONObject("channelPlays")?.let { cp ->
                        cp.keys().forEach { k -> channelPlays[k] = cp.optLong(k, 0L) }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun saveLocked() {
        try {
            val root = JSONObject()
            root.put("version", 2)
            val fArr = JSONArray()
            treeUris.forEach { fArr.put(it) }
            root.put("folders", fArr)
            val arr = JSONArray()
            for (it in items) {
                val o = JSONObject()
                o.put("id", it.id)
                o.put("uri", it.uriString)
                o.put("displayName", it.displayName)
                o.put("kind", it.kind)
                o.put("title", it.title)
                o.put("channel", it.channel)
                o.put("durationSec", it.durationSec)
                o.put("ext", it.ext)
                o.put("resolution", it.resolution)
                o.put("sizeBytes", it.sizeBytes)
                if (it.sourceUrl != null) o.put("sourceUrl", it.sourceUrl)
                if (it.thumbPath != null) o.put("thumbPath", it.thumbPath)
                o.put("addedAt", it.addedAt)
                if (it.platform.isNotBlank()) o.put("platform", it.platform)
                if (it.lastPositionMs > 0L) o.put("lastPositionMs", it.lastPositionMs)
                if (it.favorite) o.put("favorite", true)
                if (it.fingerprint.isNotBlank()) o.put("fingerprint", it.fingerprint)
                if (it.playCount > 0) o.put("playCount", it.playCount)
                if (it.lastPlayedAt > 0L) o.put("lastPlayedAt", it.lastPlayedAt)
                if (it.folderName.isNotBlank()) o.put("folderName", it.folderName)
                arr.put(o)
            }
            root.put("items", arr)
            val pArr = JSONArray()
            for (pl in playlists) {
                pArr.put(JSONObject().apply {
                    put("id", pl.id)
                    put("name", pl.name)
                    put("itemIds", JSONArray(pl.itemIds))
                })
            }
            root.put("playlists", pArr)
            val sArr = JSONArray()
            for (sp in syncedPlaylists) {
                sArr.put(JSONObject().apply {
                    put("id", sp.id)
                    put("title", sp.title)
                    put("url", sp.url)
                    put("mode", sp.mode)
                    put("format", sp.format)
                    put("quality", sp.quality)
                    put("lastSyncMs", sp.lastSyncMs)
                })
            }
            root.put("syncedPlaylists", sArr)
            val hArr = JSONArray()
            for (h in history.take(200)) {
                hArr.put(JSONObject().apply {
                    put("url", h.url)
                    put("title", h.title)
                    put("platform", h.platform)
                    put("tsMs", h.tsMs)
                    put("mode", h.mode)
                    put("format", h.format)
                })
            }
            root.put("history", hArr)
            root.put("customOrder", JSONArray(customOrder))
            root.put("stats", JSONObject().apply {
                put("downloadsTotal", downloadsTotal)
                put("listenSeconds", listenSeconds)
                put("channelPlays", JSONObject(channelPlays))
            })
            val tmp = File(context.filesDir, "library.json.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (dbFile.exists()) dbFile.delete()
            tmp.renameTo(dbFile)
        } catch (_: Exception) {
        }
    }

    fun count(): Int = synchronized(lock) { items.size }

    fun get(id: String): MediaItem? = synchronized(lock) {
        items.firstOrNull { it.id == id }?.let { it.copy(exists = uriExists(it.uriString)) }
    }

    private fun uriExists(uriStr: String): Boolean {
        val now = System.currentTimeMillis()
        val cached = existsCache[uriStr]
        if (cached != null && now - cached.second < existsCacheTtlMs) {
            return cached.first
        }
        val ok = try {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file") {
                File(uri.path ?: return false).exists()
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Exception) {
            false
        }
        existsCache[uriStr] = ok to now
        return ok
    }

    fun listItems(
        filter: String = "all",
        query: String = "",
        sort: String = "newest",
        playlistId: String? = null,
        sourceFilter: String = "all",
    ): List<MediaItem> {
        val q = query.trim().lowercase(Locale.ROOT)
        val (snap, plSet, orderMap) = synchronized(lock) {
            val set = if (playlistId != null) playlists.firstOrNull { it.id == playlistId }?.itemIds?.toSet() ?: emptySet() else null
            val oMap = HashMap<String, Int>(customOrder.size)
            customOrder.forEachIndexed { idx, id -> oMap[id] = idx }
            Triple(items.toList(), set, oMap)
        }
        val filtered = snap.mapNotNull { raw ->
            if (plSet != null && raw.id !in plSet) return@mapNotNull null
            if (filter == "video" && raw.kind != "video") return@mapNotNull null
            if (filter == "audio" && raw.kind != "audio") return@mapNotNull null
            if (filter == "favorites" && !raw.favorite) return@mapNotNull null
            if (sourceFilter == "downloaded" && raw.platform == "device") return@mapNotNull null
            if (sourceFilter == "device" && raw.platform != "device") return@mapNotNull null
            if (q.isNotEmpty()) {
                val hay = "${raw.title} ${raw.channel} ${raw.ext} ${raw.displayName}".lowercase(Locale.ROOT)
                if (!hay.contains(q)) return@mapNotNull null
            }
            raw.copy(exists = uriExists(raw.uriString))
        }
        return when (sort) {
            "oldest" -> filtered.sortedBy { it.addedAt }
            "name" -> filtered.sortedBy { it.title.lowercase(Locale.ROOT) }
            "size" -> filtered.sortedByDescending { it.sizeBytes }
            "custom" -> filtered.sortedWith(
                compareBy<MediaItem> { orderMap[it.id] ?: Int.MAX_VALUE }
                    .thenByDescending { it.addedAt }
            )
            else -> filtered.sortedByDescending { it.addedAt }
        }
    }

    fun hasDeviceItems(): Boolean = synchronized(lock) { items.any { it.platform == "device" } }

    fun reorderItems(fromId: String, toId: String, visibleIds: List<String>) = synchronized(lock) {
        if (fromId == toId) return@synchronized
        // Seed customOrder from current visible order + remaining items so reordering feels natural
        val known = customOrder.toHashSet()
        for (vid in visibleIds) {
            if (known.add(vid)) customOrder.add(vid)
        }
        for (it in items) {
            if (known.add(it.id)) customOrder.add(it.id)
        }
        // Align visible items in customOrder to match visibleIds order before applying swap/move
        val visSet = visibleIds.toSet()
        val visPositions = mutableListOf<Int>()
        customOrder.forEachIndexed { idx, id -> if (id in visSet) visPositions.add(idx) }
        val reorderedVis = visibleIds.toMutableList()
        val fromIdx = reorderedVis.indexOf(fromId)
        val toIdx = reorderedVis.indexOf(toId)
        if (fromIdx < 0 || toIdx < 0) return@synchronized
        val moved = reorderedVis.removeAt(fromIdx)
        reorderedVis.add(toIdx, moved)
        if (visPositions.size == reorderedVis.size) {
            for (i in visPositions.indices) {
                customOrder[visPositions[i]] = reorderedVis[i]
            }
        }
        saveLocked()
    }

    fun setFavoriteBatch(itemIds: Collection<String>, favorite: Boolean) = synchronized(lock) {
        if (itemIds.isEmpty()) return@synchronized
        val idSet = itemIds.toSet()
        var changed = false
        for (i in items.indices) {
            if (items[i].id in idSet && items[i].favorite != favorite) {
                items[i] = items[i].copy(favorite = favorite)
                changed = true
            }
        }
        if (changed) saveLocked()
    }

    fun addItemsToPlaylist(playlistId: String, itemIds: Collection<String>) = synchronized(lock) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx < 0 || itemIds.isEmpty()) return@synchronized
        val cur = playlists[idx]
        val nxt = cur.itemIds.toMutableList()
        var changed = false
        for (id in itemIds) {
            if (id !in nxt) {
                nxt.add(id)
                changed = true
            }
        }
        if (changed) {
            playlists[idx] = cur.copy(itemIds = nxt)
            saveLocked()
        }
    }

    fun renamePlaylist(id: String, newName: String): Boolean = synchronized(lock) {
        val clean = newName.trim().take(60)
        if (clean.isBlank()) return@synchronized false
        val idx = playlists.indexOfFirst { it.id == id }
        if (idx < 0) return@synchronized false
        playlists[idx] = playlists[idx].copy(name = clean)
        saveLocked()
        true
    }

    fun removeItemsBatch(itemIds: Collection<String>, deleteFromDevice: Boolean) {
        for (id in itemIds) {
            removeItem(id, deleteFromDevice)
        }
    }

    fun toggleFavorite(id: String): Boolean = synchronized(lock) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) return@synchronized false
        val nxt = !items[idx].favorite
        items[idx] = items[idx].copy(favorite = nxt)
        saveLocked()
        nxt
    }

    fun listPlaylists(): List<UserPlaylist> = synchronized(lock) { playlists.toList() }

    fun createPlaylist(name: String): UserPlaylist? {
        val clean = name.trim().take(60)
        if (clean.isBlank()) return null
        val pl = UserPlaylist(makeId("$clean:${System.currentTimeMillis()}"), clean, emptyList())
        synchronized(lock) {
            playlists.add(pl)
            saveLocked()
        }
        return pl
    }

    fun deletePlaylist(id: String) = synchronized(lock) {
        if (playlists.removeAll { it.id == id }) saveLocked()
    }

    fun toggleItemInPlaylist(playlistId: String, itemId: String) = synchronized(lock) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx < 0) return@synchronized
        val cur = playlists[idx]
        val nxt = cur.itemIds.toMutableList()
        if (!nxt.remove(itemId)) nxt.add(itemId)
        playlists[idx] = cur.copy(itemIds = nxt)
        saveLocked()
    }

    fun listSyncedPlaylists(): List<SyncedPlaylist> = synchronized(lock) { syncedPlaylists.toList() }

    fun addSyncedPlaylist(title: String, url: String, mode: String, format: String, quality: String): SyncedPlaylist? {
        val u = url.trim()
        if (u.isBlank()) return null
        val id = makeId(u)
        val sp = SyncedPlaylist(id, title.ifBlank { u }.take(80), u, mode, format, quality, 0L)
        synchronized(lock) {
            syncedPlaylists.removeAll { it.id == id }
            syncedPlaylists.add(sp)
            saveLocked()
        }
        return sp
    }

    fun removeSyncedPlaylist(id: String) = synchronized(lock) {
        if (syncedPlaylists.removeAll { it.id == id }) saveLocked()
    }

    fun markSynced(id: String) = synchronized(lock) {
        val idx = syncedPlaylists.indexOfFirst { it.id == id }
        if (idx >= 0) {
            syncedPlaylists[idx] = syncedPlaylists[idx].copy(lastSyncMs = System.currentTimeMillis())
            saveLocked()
        }
    }

    fun archiveFile(syncId: String): File =
        File(context.filesDir, "archives").apply { mkdirs() }.let { File(it, "$syncId.txt") }

    private fun canonicalKey(url: String?): String {
        val u = (url ?: "").trim()
        if (u.isBlank()) return ""
        extractYtId(u)?.let { return "yt:$it" }
        Regex("open\\.spotify\\.com/(?:intl-[a-z-]+/)?(track|album|playlist)/([A-Za-z0-9]+)", RegexOption.IGNORE_CASE)
            .find(u)?.let { return "sp:${it.groupValues[1].lowercase(Locale.ROOT)}:${it.groupValues[2]}" }
        Regex("deezer\\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(track|album|playlist)/(\\d+)", RegexOption.IGNORE_CASE)
            .find(u)?.let { return "dz:${it.groupValues[1].lowercase(Locale.ROOT)}:${it.groupValues[2]}" }
        return u.substringBefore('?').substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)
    }

    private fun computeQuickFingerprint(file: File?, uri: Uri?, sizeBytes: Long): String {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-1")
            val chunk = ByteArray(16 * 1024)
            var actualSize = sizeBytes
            if (file != null && file.exists()) {
                actualSize = file.length()
                if (actualSize <= 0L) return@runCatching ""
                java.io.RandomAccessFile(file, "r").use { raf ->
                    val n1 = raf.read(chunk)
                    if (n1 > 0) md.update(chunk, 0, n1)
                    if (actualSize > chunk.size) {
                        raf.seek(actualSize - chunk.size)
                        val n2 = raf.read(chunk)
                        if (n2 > 0) md.update(chunk, 0, n2)
                    }
                }
            } else if (uri != null) {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    val stSize = pfd.statSize
                    if (stSize > 0L) actualSize = stSize
                    java.io.FileInputStream(pfd.fileDescriptor).use { fis ->
                        val ch = fis.channel
                        val buf1 = java.nio.ByteBuffer.wrap(chunk)
                        val n1 = ch.read(buf1)
                        if (n1 > 0) md.update(chunk, 0, n1)
                        val total = runCatching { ch.size() }.getOrDefault(actualSize)
                        if (total > 0L) actualSize = total
                        if (total > chunk.size) {
                            ch.position(total - chunk.size)
                            val buf2 = java.nio.ByteBuffer.wrap(chunk)
                            val n2 = ch.read(buf2)
                            if (n2 > 0) md.update(chunk, 0, n2)
                        }
                    }
                } ?: return@runCatching ""
            } else return@runCatching ""
            if (actualSize <= 0L) return@runCatching ""
            md.update(actualSize.toString().encodeToByteArray())
            "$actualSize:" + md.digest().take(8).joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    private fun ensureFingerprintFor(item: MediaItem): String {
        if (item.fingerprint.isNotBlank()) return item.fingerprint
        val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return ""
        val fp = if (uri.scheme == "file") {
            computeQuickFingerprint(File(uri.path ?: return ""), null, item.sizeBytes)
        } else {
            computeQuickFingerprint(null, uri, item.sizeBytes)
        }
        if (fp.isNotBlank()) {
            synchronized(lock) {
                val idx = items.indexOfFirst { it.id == item.id }
                if (idx >= 0 && items[idx].fingerprint.isBlank()) {
                    items[idx] = items[idx].copy(fingerprint = fp)
                }
            }
        }
        return fp
    }

    private fun isDuplicateItem(
        id: String,
        uriStr: String,
        displayName: String,
        sizeBytes: Long,
        kind: String,
        title: String,
        durationSec: Long,
        sourceUrl: String?,
        fingerprint: String,
    ): Boolean {
        val snap = synchronized(lock) { items.toList() }
        val normName = normalizeFileNameForDup(displayName)
        val normTitle = normalizeTitleForDup(title)
        val urlKey = canonicalKey(sourceUrl)
        val ytId = extractYtId(sourceUrl ?: displayName)

        for (ex in snap) {
            if (ex.id == id || ex.uriString == uriStr) return true
            if (!uriExists(ex.uriString)) continue
            if (fingerprint.isNotBlank() && ex.fingerprint.isNotBlank() && ex.fingerprint == fingerprint) {
                return true
            }
            if (sizeBytes > 0L && ex.sizeBytes == sizeBytes) {
                if (normalizeFileNameForDup(ex.displayName) == normName) return true
                if (fingerprint.isNotBlank()) {
                    val exFp = ensureFingerprintFor(ex)
                    if (exFp.isNotBlank() && exFp == fingerprint) return true
                }
            }
            if (ex.kind == kind) {
                if (urlKey.isNotBlank() && canonicalKey(ex.sourceUrl) == urlKey) return true
                if (ytId != null && (extractYtId(ex.sourceUrl) == ytId || extractYtId(ex.displayName) == ytId)) return true
                if (normTitle.length >= 4 && normalizeTitleForDup(ex.title) == normTitle) {
                    if (durationSec <= 0L || ex.durationSec <= 0L || kotlin.math.abs(ex.durationSec - durationSec) <= 2L) {
                        return true
                    }
                }
            }
        }
        return false
    }

    fun findDuplicate(url: String, hintTitle: String = "", mode: String = ""): MediaItem? {
        val key = canonicalKey(url)
        val ytId = if (key.startsWith("yt:")) key.removePrefix("yt:") else extractYtId(url)
        val normHint = normalizeTitleForDup(hintTitle)
        val snap = synchronized(lock) { items.toList() }
        // 1. Strong match: exact canonical URL or YouTube ID
        if (key.isNotBlank()) {
            snap.firstOrNull {
                uriExists(it.uriString) &&
                    (mode.isBlank() || it.kind == mode) && (
                    canonicalKey(it.sourceUrl) == key ||
                        (ytId != null && (extractYtId(it.sourceUrl) == ytId || extractYtId(it.displayName) == ytId))
                    )
            }?.let { return it }
        }
        // 2. Cross-platform & imported-file match by normalized title (e.g. YouTube vs Spotify vs local MP3)
        if (normHint.length >= 4) {
            snap.firstOrNull {
                uriExists(it.uriString) &&
                    (mode.isBlank() || it.kind == mode) &&
                    normalizeTitleForDup(it.title) == normHint
            }?.let { return it }
        }
        return null
    }

    fun recordHistory(url: String, title: String, platform: String, mode: String, format: String) = synchronized(lock) {
        if (url.isBlank()) return@synchronized
        history.add(0, HistoryEntry(url, title.take(120), platform, System.currentTimeMillis(), mode, format.uppercase(Locale.ROOT)))
        if (history.size > 200) history.subList(200, history.size).clear()
        saveLocked()
    }

    fun listHistory(): List<HistoryEntry> = synchronized(lock) { history.toList() }

    fun clearHistory() = synchronized(lock) {
        history.clear()
        saveLocked()
    }

    fun recordDownloadStat(count: Int = 1) = synchronized(lock) {
        downloadsTotal += count.coerceAtLeast(0)
        saveLocked()
    }

    fun recordTrackPlayed(id: String) = synchronized(lock) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx < 0) return@synchronized
        val cur = items[idx]
        items[idx] = cur.copy(
            playCount = cur.playCount + 1,
            lastPlayedAt = System.currentTimeMillis(),
        )
        saveLocked()
    }

    fun saveRingtoneFile(stagingFile: File, title: String): Uri? {
        if (!stagingFile.exists() || stagingFile.length() <= 0L) return null
        val extLow = stagingFile.extension.lowercase(Locale.ROOT).ifBlank { "mp3" }
        val mime = mimeForExt(extLow, "audio")
        val cleanName = title.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1f]"), "_").trim().take(70).ifBlank { "SaveNook_Ringtone" }
        val fileName = "${cleanName}_${System.currentTimeMillis() % 10000}.$extLow"
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.TITLE, cleanName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES + "/SaveNook")
                    put(MediaStore.Audio.Media.IS_RINGTONE, true)
                    put(MediaStore.Audio.Media.IS_MUSIC, false)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv) ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    stagingFile.inputStream().use { ins -> ins.copyTo(out, 65536) }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                uri
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES), "SaveNook").apply { mkdirs() }
                val dest = File(dir, fileName)
                stagingFile.copyTo(dest, overwrite = true)
                val cv = ContentValues().apply {
                    @Suppress("DEPRECATION")
                    put(MediaStore.MediaColumns.DATA, dest.absolutePath)
                    put(MediaStore.MediaColumns.TITLE, cleanName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.IS_RINGTONE, true)
                    put(MediaStore.Audio.Media.IS_MUSIC, false)
                }
                context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv)
                    ?: Uri.fromFile(dest)
            }
        }.getOrNull()
    }

    fun recordPlayStats(channel: String, seconds: Long) = synchronized(lock) {
        if (seconds <= 0L) return@synchronized
        listenSeconds += seconds
        val ch = channel.trim()
        if (ch.isNotBlank()) channelPlays[ch] = (channelPlays[ch] ?: 0L) + seconds
        saveLocked()
    }

    fun getStats(): UsageStats = synchronized(lock) {
        UsageStats(
            downloadsTotal = maxOf(downloadsTotal, items.size),
            listenSeconds = listenSeconds,
            channelPlays = channelPlays.toMap(),
        )
    }

    fun storageBreakdown(): StorageBreakdown {
        var vb = 0L; var vc = 0; var ab = 0L; var ac = 0
        val existing = synchronized(lock) { items.toList() }.filter { uriExists(it.uriString) }
        for (it in existing) {
            if (it.kind == "audio") { ab += it.sizeBytes; ac++ } else { vb += it.sizeBytes; vc++ }
        }
        return StorageBreakdown(vb, vc, ab, ac, cacheStatsBytes(), existing.sortedByDescending { it.sizeBytes }.take(8))
    }

    fun editItemMetadata(id: String, title: String, channel: String, coverBitmap: Bitmap? = null) {
        val newThumb = if (coverBitmap != null) saveScaledThumb(coverBitmap, File(thumbsDir, "$id.jpg")) else null
        synchronized(lock) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) return@synchronized
            val cur = items[idx]
            items[idx] = cur.copy(
                title = title.trim().ifBlank { cur.title },
                channel = channel.trim(),
                thumbPath = newThumb ?: cur.thumbPath,
            )
            saveLocked()
        }
    }

    fun exportBackupJson(): String = synchronized(lock) {
        val root = JSONObject()
        root.put("app", "SaveNook")
        root.put("version", 3)
        root.put("exported_at", System.currentTimeMillis() / 1000L)
        val iArr = JSONArray()
        items.filter { !it.sourceUrl.isNullOrBlank() }.forEach {
            iArr.put(JSONObject().apply {
                put("title", it.title)
                put("channel", it.channel)
                put("kind", it.kind)
                put("url", it.sourceUrl)
                put("favorite", it.favorite)
            })
        }
        root.put("items", iArr)
        val pArr = JSONArray()
        playlists.forEach { pl ->
            val urls = pl.itemIds.mapNotNull { id -> items.firstOrNull { it.id == id }?.sourceUrl }
            pArr.put(JSONObject().apply { put("name", pl.name); put("urls", JSONArray(urls)) })
        }
        root.put("playlists", pArr)
        val sArr = JSONArray()
        syncedPlaylists.forEach { sp ->
            sArr.put(JSONObject().apply {
                put("title", sp.title); put("url", sp.url); put("mode", sp.mode)
                put("format", sp.format); put("quality", sp.quality)
            })
        }
        root.put("synced_playlists", sArr)
        val hArr = JSONArray()
        history.take(100).forEach { h ->
            hArr.put(JSONObject().apply {
                put("url", h.url)
                put("title", h.title)
                put("platform", h.platform)
                put("mode", h.mode)
                put("format", h.format)
                put("ts", h.tsMs / 1000.0)
            })
        }
        root.put("history", hArr)
        root.toString(2)
    }

    fun importBackupJson(raw: String): Triple<Int, Int, Int> {
        val root = JSONObject(raw)
        var plAdded = 0; var spAdded = 0; var missing = 0
        synchronized(lock) {
            val existingKeys = items.mapNotNull { it.sourceUrl?.let(::canonicalKey) }.toSet()
            val urlToId = items.filter { !it.sourceUrl.isNullOrBlank() }.associate { canonicalKey(it.sourceUrl) to it.id }
            val favKeys = HashSet<String>()
            val iArr = root.optJSONArray("items") ?: JSONArray()
            for (i in 0 until iArr.length()) {
                val obj = iArr.optJSONObject(i) ?: continue
                val u = obj.optString("url").trim()
                if (u.isBlank()) continue
                val ck = canonicalKey(u)
                if (obj.optBoolean("favorite", false)) favKeys.add(ck)
                if (ck !in existingKeys) missing++
            }
            if (favKeys.isNotEmpty()) {
                for (idx in items.indices) {
                    val cur = items[idx]
                    val ck = cur.sourceUrl?.let(::canonicalKey)
                    if (ck != null && ck in favKeys && !cur.favorite) {
                        items[idx] = cur.copy(favorite = true)
                    }
                }
            }
            val pArr = root.optJSONArray("playlists") ?: JSONArray()
            for (i in 0 until pArr.length()) {
                val o = pArr.optJSONObject(i) ?: continue
                val nm = o.optString("name").trim()
                if (nm.isBlank()) continue
                val uArr = o.optJSONArray("urls") ?: JSONArray()
                val ids = (0 until uArr.length()).mapNotNull { urlToId[canonicalKey(uArr.optString(it))] }.distinct()
                val exIdx = playlists.indexOfFirst { it.name.equals(nm, ignoreCase = true) }
                if (exIdx >= 0) {
                    val ex = playlists[exIdx]
                    val merged = (ex.itemIds + ids).distinct()
                    if (merged.size > ex.itemIds.size) {
                        playlists[exIdx] = ex.copy(itemIds = merged)
                        plAdded++
                    }
                } else if (ids.isNotEmpty()) {
                    playlists.add(UserPlaylist(makeId("$nm:${System.currentTimeMillis()}:$plAdded"), nm.take(60), ids))
                    plAdded++
                }
            }
            val sArr = root.optJSONArray("synced_playlists") ?: JSONArray()
            for (i in 0 until sArr.length()) {
                val o = sArr.optJSONObject(i) ?: continue
                val u = o.optString("url").trim()
                if (u.isBlank()) continue
                val sid = makeId(u)
                if (syncedPlaylists.any { it.id == sid }) continue
                syncedPlaylists.add(SyncedPlaylist(sid, o.optString("title", u).take(80), u, o.optString("mode", "audio"), o.optString("format", "mp3"), o.optString("quality", "best"), 0L))
                spAdded++
            }
            val hArr = root.optJSONArray("history") ?: JSONArray()
            val haveHist = history.map { canonicalKey(it.url) to it.title }.toHashSet()
            var histAdded = false
            for (i in 0 until minOf(hArr.length(), 100)) {
                val o = hArr.optJSONObject(i) ?: continue
                val hu = o.optString("url").trim()
                if (hu.isBlank()) continue
                val ht = o.optString("title", hu).take(160)
                val hk = canonicalKey(hu) to ht
                if (hk in haveHist) continue
                val rawTs = o.optDouble("ts", 0.0)
                val tsMs = when {
                    rawTs > 1e12 -> rawTs.toLong()
                    rawTs > 0.0 -> (rawTs * 1000.0).toLong()
                    else -> System.currentTimeMillis()
                }
                history.add(
                    HistoryEntry(
                        url = hu,
                        title = ht,
                        platform = o.optString("platform", ""),
                        tsMs = tsMs,
                        mode = o.optString("mode", "video"),
                        format = o.optString("format", ""),
                    )
                )
                haveHist.add(hk)
                histAdded = true
            }
            if (histAdded) {
                history.sortByDescending { it.tsMs }
                while (history.size > 200) history.removeAt(history.lastIndex)
            }
            saveLocked()
        }
        return Triple(plAdded, spAdded, missing)
    }

    private fun saveScaledThumb(bmp: Bitmap, outFile: File, square: Boolean = false): String? {
        return try {
            val tw = if (square) 640 else 480
            val th = if (square) 640 else 270
            val scale = maxOf(tw.toFloat() / bmp.width, th.toFloat() / bmp.height)
            val sw = maxOf(tw, (bmp.width * scale).toInt())
            val sh = maxOf(th, (bmp.height * scale).toInt())
            val scaled = Bitmap.createScaledBitmap(bmp, sw, sh, true)
            val cropped = Bitmap.createBitmap(scaled, (sw - tw) / 2, (sh - th) / 2, tw, th)
            FileOutputStream(outFile).use { fos ->
                cropped.compress(Bitmap.CompressFormat.JPEG, if (square) 88 else 85, fos)
            }
            if (cropped !== scaled) cropped.recycle()
            if (scaled !== bmp) scaled.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadYtThumb(urlOrName: String?, outFile: File, square: Boolean = false): String? {
        val vid = extractYtId(urlOrName) ?: return null
        return try {
            val conn = (URL("https://i.ytimg.com/vi/$vid/hqdefault.jpg").openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "SaveNook/3.2")
            }
            conn.inputStream.use { ins ->
                val bmp = BitmapFactory.decodeStream(ins) ?: return null
                val res = saveScaledThumb(bmp, outFile, square = square)
                bmp.recycle()
                res
            }
        } catch (_: Exception) {
            null
        }
    }

    private data class ProbedMeta(
        val durationSec: Long,
        val resolution: String,
        val title: String?,
        val artist: String?,
        val thumbPath: String?,
    )

    private fun probeUriOrFile(file: File?, uri: Uri?, kind: String, id: String, fallbackUrl: String?): ProbedMeta {
        var dur = 0L
        var res = ""
        var title: String? = null
        var artist: String? = null
        var thumb: String? = null
        val outThumb = File(thumbsDir, "$id.jpg")

        val mmr = MediaMetadataRetriever()
        try {
            if (file != null) {
                mmr.setDataSource(file.absolutePath)
            } else if (uri != null) {
                mmr.setDataSource(context, uri)
            }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                dur = (it + 500L) / 1000L
            }
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.ifBlank { null }
            artist = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR))?.trim()?.ifBlank { null }

            if (kind == "video") {
                val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                res = formatRes(h)
                val seekUs = minOf(5_000_000L, maxOf(0L, dur * 150_000L))
                val frame = mmr.getFrameAtTime(seekUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: mmr.getFrameAtTime(0L)
                if (frame != null) {
                    thumb = saveScaledThumb(frame, outThumb)
                }
            } else {
                val br = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
                if (br > 0) res = "${br / 1000L} kbps"
                mmr.embeddedPicture?.let { bytes ->
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { bmp ->
                        thumb = saveScaledThumb(bmp, outThumb, square = true)
                        bmp.recycle()
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                mmr.release()
            } catch (_: Exception) {
            }
        }
        if (thumb == null) {
            thumb = downloadYtThumb(fallbackUrl ?: file?.name, outThumb, square = (kind == "audio"))
        }
        return ProbedMeta(dur, res, title, artist, thumb)
    }

    private fun exportToPublicDownloads(stagingFile: File, mime: String, subfolder: String? = null): Pair<String, String> {
        val fileName = stagingFile.name
        val cleanSub = subfolder?.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1f]"), "_")?.trim()?.trim('.')?.take(80)
        val relPath = if (!cleanSub.isNullOrBlank()) {
            Environment.DIRECTORY_DOWNLOADS + "/SaveNook/$cleanSub"
        } else {
            Environment.DIRECTORY_DOWNLOADS + "/SaveNook"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val inserted = resolver.insert(collection, cv)
            if (inserted != null) {
                try {
                    resolver.openOutputStream(inserted)?.use { out ->
                        stagingFile.inputStream().use { ins -> ins.copyTo(out, 65536) }
                    }
                    val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    resolver.update(inserted, done, null, null)
                    // Re-read real DISPLAY_NAME in case MediaStore renamed duplicate to "Title (1).mp4"
                    val realName = runCatching {
                        resolver.query(inserted, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
                        }
                    }.getOrNull() ?: fileName
                    stagingFile.delete()
                    return inserted.toString() to realName
                } catch (_: Exception) {
                    try {
                        resolver.delete(inserted, null, null)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        // Fallback for API 24..28 or MediaStore error
        val baseDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "SaveNook")
        val pubDir = if (!cleanSub.isNullOrBlank()) File(baseDir, cleanSub) else baseDir
        val targetDir = if (pubDir.exists() || pubDir.mkdirs()) {
            pubDir
        } else {
            val fallbackBase = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "SaveNook")
            (if (!cleanSub.isNullOrBlank()) File(fallbackBase, cleanSub) else fallbackBase).apply { mkdirs() }
        }
        var dest = File(targetDir, fileName)
        if (dest.exists()) {
            val stem = fileName.substringBeforeLast('.')
            val ext = fileName.substringAfterLast('.', "")
            dest = File(targetDir, "${stem}_${System.currentTimeMillis() % 10000}.$ext")
        }
        return try {
            stagingFile.copyTo(dest, overwrite = true)
            stagingFile.delete()
            Uri.fromFile(dest).toString() to dest.name
        } catch (_: Exception) {
            Uri.fromFile(stagingFile).toString() to stagingFile.name
        }
    }

    fun importDownloadedFile(
        stagingFile: File,
        mode: String,
        hintTitle: String?,
        hintChannel: String?,
        sourceUrl: String?,
        subfolder: String? = null,
        platform: String = "",
        coverOverrideFile: File? = null,
    ): MediaItem? {
        if (!stagingFile.exists() || stagingFile.length() <= 0L) return null
        val extLow = stagingFile.extension.lowercase(Locale.ROOT)
        val kind = if (mode == "audio" || AUDIO_EXTS.contains(extLow)) "audio" else "video"
        val size = stagingFile.length()
        val fp = computeQuickFingerprint(stagingFile, null, size)
        val tempId = makeId("${stagingFile.name}_${System.currentTimeMillis()}")
        val probed = probeUriOrFile(stagingFile, null, kind, tempId, sourceUrl)
        val mime = mimeForExt(extLow, kind)
        val (finalUri, dispName) = exportToPublicDownloads(stagingFile, mime, subfolder)
        val finalId = makeId(finalUri)

        var finalThumb = probed.thumbPath
        if (coverOverrideFile != null && coverOverrideFile.exists()) {
            runCatching {
                BitmapFactory.decodeFile(coverOverrideFile.absolutePath)?.let { bmp ->
                    saveScaledThumb(bmp, File(thumbsDir, "$finalId.jpg"), square = (kind == "audio"))?.let { finalThumb = it }
                    bmp.recycle()
                }
            }
            if (probed.thumbPath != null && probed.thumbPath != finalThumb) {
                runCatching { File(probed.thumbPath).delete() }
            }
        } else if (finalThumb != null && tempId != finalId) {
            val oldF = File(finalThumb)
            val newF = File(thumbsDir, "$finalId.jpg")
            if (oldF.exists()) {
                oldF.renameTo(newF)
                finalThumb = newF.absolutePath
            }
        }

        val item = MediaItem(
            id = finalId,
            uriString = finalUri,
            displayName = dispName,
            kind = kind,
            title = hintTitle?.takeIf { it.isNotBlank() } ?: probed.title ?: cleanTitle(dispName),
            channel = hintChannel?.takeIf { it.isNotBlank() } ?: probed.artist ?: "",
            durationSec = probed.durationSec,
            ext = extLow.uppercase(Locale.ROOT),
            resolution = probed.resolution,
            sizeBytes = size,
            sourceUrl = sourceUrl,
            thumbPath = finalThumb,
            addedAt = System.currentTimeMillis(),
            exists = true,
            platform = platform,
            fingerprint = fp,
            folderName = subfolder?.takeIf { it.isNotBlank() } ?: "SaveNook",
        )
        existsCache[finalUri] = true to System.currentTimeMillis()
        synchronized(lock) {
            items.removeAll { it.id == finalId }
            items.add(0, item)
            saveLocked()
        }
        return item
    }

    fun scanTreeUri(treeUri: Uri, onProgress: (Int) -> Unit): Pair<Int, Int> {
        synchronized(lock) {
            treeUris.add(treeUri.toString())
            saveLocked()
        }
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return 0 to 0
        val found = mutableListOf<DocumentFile>()

        fun walk(dir: DocumentFile, depth: Int) {
            for (f in dir.listFiles()) {
                val name = f.name ?: continue
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth < 2) walk(f, depth + 1)
                } else if (f.isFile) {
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (MEDIA_EXTS.contains(ext) && !name.endsWith(".part")) {
                        found.add(f)
                    }
                }
            }
        }
        walk(root, 0)

        var added = 0
        var skippedDup = 0
        for (doc in found) {
            val uriStr = doc.uri.toString()
            val id = makeId(uriStr)
            val name = doc.name ?: "Media"
            val size = doc.length()
            if (size <= 0L) continue
            val extLow = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val kind = if (AUDIO_EXTS.contains(extLow)) "audio" else "video"
            val fp = computeQuickFingerprint(null, doc.uri, size)
            val quickTitle = cleanTitle(name)
            val ytId = extractYtId(name)
            val srcUrl = ytId?.let { "https://www.youtube.com/watch?v=$it" }
            if (isDuplicateItem(id, uriStr, name, size, kind, quickTitle, 0L, srcUrl, fp)) {
                skippedDup++
                continue
            }

            val probed = probeUriOrFile(null, doc.uri, kind, id, name)
            val resolvedTitle = probed.title ?: quickTitle
            if (isDuplicateItem(id, uriStr, name, size, kind, resolvedTitle, probed.durationSec, srcUrl, fp)) {
                skippedDup++
                continue
            }
            val item = MediaItem(
                id = id,
                uriString = uriStr,
                displayName = name,
                kind = kind,
                title = resolvedTitle,
                channel = probed.artist ?: "",
                durationSec = probed.durationSec,
                ext = extLow.uppercase(Locale.ROOT),
                resolution = probed.resolution,
                sizeBytes = size,
                sourceUrl = srcUrl,
                thumbPath = probed.thumbPath,
                addedAt = doc.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                exists = true,
                platform = "device",
                fingerprint = fp,
                folderName = root.name?.takeIf { it.isNotBlank() } ?: "Folder",
            )
            existsCache[uriStr] = true to System.currentTimeMillis()
            synchronized(lock) {
                items.add(0, item)
                if (added % 10 == 0) saveLocked()
            }
            added++
            onProgress(added)
        }
        synchronized(lock) { saveLocked() }
        return added to skippedDup
    }

    fun importDocumentUris(uris: List<Uri>, onProgress: (Int) -> Unit = {}): Pair<Int, Int> {
        var added = 0
        var skippedDup = 0
        for (uri in uris) {
            runCatching {
                val uriStr = uri.toString()
                var name = ""
                var size = 0L
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        name = c.getString(0)?.trim().orEmpty()
                        if (!c.isNull(1)) size = c.getLong(1)
                    }
                }
                if (name.isBlank() || size <= 0L) {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    if (name.isBlank()) name = doc?.name?.trim().orEmpty()
                    if (size <= 0L) size = doc?.length() ?: 0L
                }
                if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/') ?: "Media"
                val mime = context.contentResolver.getType(uri)?.lowercase(Locale.ROOT)
                var extLow = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                if (extLow.isBlank() || extLow == name.lowercase(Locale.ROOT)) {
                    extLow = when (mime) {
                        "audio/mpeg", "audio/mp3" -> "mp3"
                        "audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac" -> "m4a"
                        "audio/ogg", "audio/opus" -> "opus"
                        "audio/flac", "audio/x-flac" -> "flac"
                        "audio/wav", "audio/x-wav" -> "wav"
                        "video/mp4" -> "mp4"
                        "video/webm" -> "webm"
                        "video/x-matroska" -> "mkv"
                        else -> if (mime?.startsWith("audio/") == true) "mp3" else "mp4"
                    }
                }
                val kind = if (AUDIO_EXTS.contains(extLow) || mime?.startsWith("audio/") == true) "audio" else "video"
                val id = makeId(uriStr)
                val fp = computeQuickFingerprint(null, uri, size)
                val srcUrl = extractYtId(name)?.let { "https://www.youtube.com/watch?v=$it" }
                if (isDuplicateItem(id, uriStr, name, size, kind, cleanTitle(name), 0L, srcUrl, fp)) {
                    skippedDup++
                    return@runCatching
                }
                val probed = probeUriOrFile(null, uri, kind, id, name)
                val resolvedTitle = probed.title ?: cleanTitle(name)
                if (isDuplicateItem(id, uriStr, name, size, kind, resolvedTitle, probed.durationSec, srcUrl, fp)) {
                    skippedDup++
                    return@runCatching
                }
                val item = MediaItem(
                    id = id,
                    uriString = uriStr,
                    displayName = name,
                    kind = kind,
                    title = resolvedTitle,
                    channel = probed.artist ?: "",
                    durationSec = probed.durationSec,
                    ext = extLow.uppercase(Locale.ROOT),
                    resolution = probed.resolution,
                    sizeBytes = size,
                    sourceUrl = srcUrl,
                    thumbPath = probed.thumbPath,
                    addedAt = System.currentTimeMillis(),
                    exists = true,
                    platform = "device",
                    fingerprint = fp,
                )
                existsCache[uriStr] = true to System.currentTimeMillis()
                synchronized(lock) {
                    if (items.none { it.id == id || it.uriString == uriStr }) {
                        items.add(0, item)
                        added++
                    }
                }
                onProgress(added)
            }
        }
        if (added > 0) {
            synchronized(lock) { saveLocked() }
        }
        return added to skippedDup
    }

    private fun saveFastThumbnail(uri: Uri, albumId: Long, outFile: File, square: Boolean = false): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val sz = if (square) Size(640, 640) else Size(480, 270)
                context.contentResolver.loadThumbnail(uri, sz, null)?.let { bmp ->
                    val res = saveScaledThumb(bmp, outFile, square = square)
                    bmp.recycle()
                    return res
                }
            }
        }
        if (albumId > 0L) {
            runCatching {
                val artUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"),
                    albumId,
                )
                context.contentResolver.openInputStream(artUri)?.use { ins ->
                    BitmapFactory.decodeStream(ins)?.let { bmp ->
                        val res = saveScaledThumb(bmp, outFile, square = square)
                        bmp.recycle()
                        return res
                    }
                }
            }
        }
        return null
    }

    fun scanDeviceMedia(
        includeAudio: Boolean = true,
        includeVideo: Boolean = true,
        onProgress: (Int) -> Unit = {},
    ): Pair<Int, Int> {
        var added = 0
        var skippedDup = 0
        val resolver = context.contentResolver

        if (includeAudio) {
            runCatching {
                val proj = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.SIZE,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.ALBUM_ID,
                    MediaStore.Audio.Media.IS_MUSIC,
                    MediaStore.Audio.Media.IS_RINGTONE,
                    MediaStore.Audio.Media.IS_NOTIFICATION,
                    MediaStore.Audio.Media.IS_ALARM,
                )
                val sel = "${MediaStore.Audio.Media.SIZE} > 0 AND " +
                    "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 10000) AND " +
                    "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
                    "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND " +
                    "${MediaStore.Audio.Media.IS_ALARM} = 0"
                resolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    proj,
                    sel,
                    null,
                    "${MediaStore.Audio.Media.DATE_ADDED} DESC",
                )?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    val dateCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                    val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                    while (c.moveToNext()) {
                        val rowId = c.getLong(idCol)
                        val name = c.getString(nameCol) ?: continue
                        if (name.startsWith(".") || name.endsWith(".part")) continue
                        val size = c.getLong(sizeCol)
                        if (size <= 0L) continue
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, rowId)
                        val uriStr = uri.toString()
                        val id = makeId(uriStr)
                        val rawTitle = c.getString(titleCol)?.trim().orEmpty()
                        val resolvedTitle = rawTitle.ifBlank { cleanTitle(name) }
                        val durMs = c.getLong(durCol)
                        val durSec = (durMs + 500L) / 1000L
                        val srcUrl = extractYtId(name)?.let { "https://www.youtube.com/watch?v=$it" }
                        val fp = computeQuickFingerprint(null, uri, size)
                        if (isDuplicateItem(id, uriStr, name, size, "audio", resolvedTitle, durSec, srcUrl, fp)) {
                            skippedDup++
                            continue
                        }
                        val rawArtist = c.getString(artistCol)?.trim().orEmpty()
                        val artist = if (rawArtist.equals("<unknown>", ignoreCase = true)) "" else rawArtist
                        val res = if (durSec > 0L && size > 0L) "${(size * 8L) / (durSec * 1000L)} kbps" else ""
                        val dateSec = c.getLong(dateCol)
                        val albumId = c.getLong(albumCol)
                        val extLow = name.substringAfterLast('.', "mp3").lowercase(Locale.ROOT)
                        val thumb = saveFastThumbnail(uri, albumId, File(thumbsDir, "$id.jpg"), square = true)
                        val item = MediaItem(
                            id = id,
                            uriString = uriStr,
                            displayName = name,
                            kind = "audio",
                            title = resolvedTitle,
                            channel = artist,
                            durationSec = durSec,
                            ext = extLow.uppercase(Locale.ROOT),
                            resolution = res,
                            sizeBytes = size,
                            sourceUrl = srcUrl,
                            thumbPath = thumb,
                            addedAt = if (dateSec > 0L) dateSec * 1000L else System.currentTimeMillis(),
                            exists = true,
                            platform = "device",
                            fingerprint = fp,
                            folderName = "Music",
                        )
                        existsCache[uriStr] = true to System.currentTimeMillis()
                        synchronized(lock) {
                            if (items.none { it.id == id || it.uriString == uriStr }) {
                                items.add(0, item)
                                added++
                                if (added % 15 == 0) saveLocked()
                            }
                        }
                        onProgress(added)
                    }
                }
            }
        }

        if (includeVideo) {
            runCatching {
                val proj = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.TITLE,
                    MediaStore.Video.Media.ARTIST,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_ADDED,
                    MediaStore.Video.Media.HEIGHT,
                )
                val sel = "${MediaStore.Video.Media.SIZE} > 0 AND ${MediaStore.Video.Media.DURATION} >= 2000"
                resolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    proj,
                    sel,
                    null,
                    "${MediaStore.Video.Media.DATE_ADDED} DESC",
                )?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val titleCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
                    val artistCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.ARTIST)
                    val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                    val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                    val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                    val hCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                    while (c.moveToNext()) {
                        val rowId = c.getLong(idCol)
                        val name = c.getString(nameCol) ?: continue
                        if (name.startsWith(".") || name.endsWith(".part")) continue
                        val size = c.getLong(sizeCol)
                        if (size <= 0L) continue
                        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, rowId)
                        val uriStr = uri.toString()
                        val id = makeId(uriStr)
                        val rawTitle = c.getString(titleCol)?.trim().orEmpty()
                        val resolvedTitle = rawTitle.ifBlank { cleanTitle(name) }
                        val durMs = c.getLong(durCol)
                        val durSec = (durMs + 500L) / 1000L
                        val srcUrl = extractYtId(name)?.let { "https://www.youtube.com/watch?v=$it" }
                        val fp = computeQuickFingerprint(null, uri, size)
                        if (isDuplicateItem(id, uriStr, name, size, "video", resolvedTitle, durSec, srcUrl, fp)) {
                            skippedDup++
                            continue
                        }
                        val rawArtist = c.getString(artistCol)?.trim().orEmpty()
                        val artist = if (rawArtist.equals("<unknown>", ignoreCase = true)) "" else rawArtist
                        val height = c.getInt(hCol)
                        val res = formatRes(height)
                        val dateSec = c.getLong(dateCol)
                        val extLow = name.substringAfterLast('.', "mp4").lowercase(Locale.ROOT)
                        val thumb = saveFastThumbnail(uri, 0L, File(thumbsDir, "$id.jpg"), square = false)
                        val item = MediaItem(
                            id = id,
                            uriString = uriStr,
                            displayName = name,
                            kind = "video",
                            title = resolvedTitle,
                            channel = artist,
                            durationSec = durSec,
                            ext = extLow.uppercase(Locale.ROOT),
                            resolution = res,
                            sizeBytes = size,
                            sourceUrl = srcUrl,
                            thumbPath = thumb,
                            addedAt = if (dateSec > 0L) dateSec * 1000L else System.currentTimeMillis(),
                            exists = true,
                            platform = "device",
                            fingerprint = fp,
                            folderName = "Videos",
                        )
                        existsCache[uriStr] = true to System.currentTimeMillis()
                        synchronized(lock) {
                            if (items.none { it.id == id || it.uriString == uriStr }) {
                                items.add(0, item)
                                added++
                                if (added % 15 == 0) saveLocked()
                            }
                        }
                        onProgress(added)
                    }
                }
            }
        }

        if (added > 0) {
            synchronized(lock) { saveLocked() }
        }
        return added to skippedDup
    }

    fun scanPublicDownloads(onProgress: (Int) -> Unit = {}): Int {
        var added = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val resolver = context.contentResolver
                val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                )
                val selection = "(${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?) AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
                val selArgs = arrayOf("%SaveNook%", "%YTDownloader%")
                val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
                resolver.query(collection, projection, selection, selArgs, sortOrder)?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val dateCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    while (c.moveToNext()) {
                        val rowId = c.getLong(idCol)
                        val name = c.getString(nameCol) ?: continue
                        val size = c.getLong(sizeCol)
                        val dateAddedSec = c.getLong(dateCol)
                        if (size <= 0L || name.startsWith(".") || name.endsWith(".part")) continue
                        val extLow = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        if (!MEDIA_EXTS.contains(extLow)) continue
                        val uri = ContentUris.withAppendedId(collection, rowId)
                        val uriStr = uri.toString()
                        val id = makeId(uriStr)
                        val existsAlready = synchronized(lock) {
                            items.any { it.id == id || it.uriString == uriStr || (it.displayName == name && it.sizeBytes == size) }
                        }
                        if (existsAlready) continue
                        val kind = if (AUDIO_EXTS.contains(extLow)) "audio" else "video"
                        val probed = probeUriOrFile(null, uri, kind, id, name)
                        val ytId = extractYtId(name)
                        val item = MediaItem(
                            id = id,
                            uriString = uriStr,
                            displayName = name,
                            kind = kind,
                            title = probed.title ?: cleanTitle(name),
                            channel = probed.artist ?: "",
                            durationSec = probed.durationSec,
                            ext = extLow.uppercase(Locale.ROOT),
                            resolution = probed.resolution,
                            sizeBytes = size,
                            sourceUrl = ytId?.let { "https://www.youtube.com/watch?v=$it" },
                            thumbPath = probed.thumbPath,
                            addedAt = if (dateAddedSec > 0L) dateAddedSec * 1000L else System.currentTimeMillis(),
                            exists = true,
                        )
                        existsCache[uriStr] = true to System.currentTimeMillis()
                        synchronized(lock) {
                            if (items.none { it.id == id || it.uriString == uriStr || (it.displayName == name && it.sizeBytes == size) }) {
                                items.add(0, item)
                                added++
                            }
                        }
                        onProgress(added)
                    }
                }
            }
        } else {
            val dlRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dirs = listOf(File(dlRoot, "SaveNook"), File(dlRoot, "YTDownloader"))
            fun walk(dir: File, depth: Int) {
                val children = dir.listFiles() ?: return
                for (f in children) {
                    val name = f.name
                    if (name.startsWith(".")) continue
                    if (f.isDirectory) {
                        if (depth < 2) walk(f, depth + 1)
                    } else if (f.isFile && f.length() > 0L && !name.endsWith(".part")) {
                        val extLow = f.extension.lowercase(Locale.ROOT)
                        if (!MEDIA_EXTS.contains(extLow)) continue
                        val uri = Uri.fromFile(f)
                        val uriStr = uri.toString()
                        val id = makeId(uriStr)
                        val size = f.length()
                        val existsAlready = synchronized(lock) {
                            items.any { it.id == id || it.uriString == uriStr || (it.displayName == name && it.sizeBytes == size) }
                        }
                        if (existsAlready) continue
                        val kind = if (AUDIO_EXTS.contains(extLow)) "audio" else "video"
                        val probed = probeUriOrFile(f, null, kind, id, name)
                        val ytId = extractYtId(name)
                        val item = MediaItem(
                            id = id,
                            uriString = uriStr,
                            displayName = name,
                            kind = kind,
                            title = probed.title ?: cleanTitle(name),
                            channel = probed.artist ?: "",
                            durationSec = probed.durationSec,
                            ext = extLow.uppercase(Locale.ROOT),
                            resolution = probed.resolution,
                            sizeBytes = size,
                            sourceUrl = ytId?.let { "https://www.youtube.com/watch?v=$it" },
                            thumbPath = probed.thumbPath,
                            addedAt = f.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                            exists = true,
                        )
                        existsCache[uriStr] = true to System.currentTimeMillis()
                        synchronized(lock) {
                            if (items.none { it.id == id || it.uriString == uriStr || (it.displayName == name && it.sizeBytes == size) }) {
                                items.add(0, item)
                                added++
                            }
                        }
                        onProgress(added)
                    }
                }
            }
            dirs.filter { it.exists() }.forEach { walk(it, 0) }
        }
        if (added > 0) {
            synchronized(lock) { saveLocked() }
        }
        return added
    }

    fun refreshAll(onProgress: (Int) -> Unit): Int {
        existsCache.clear()
        val uris = synchronized(lock) { treeUris.toList() }
        var totalAdded = scanPublicDownloads(onProgress)
        for (u in uris) {
            try {
                totalAdded += scanTreeUri(Uri.parse(u), onProgress).first
            } catch (_: Exception) {
            }
        }
        return totalAdded
    }

    fun updatePosition(id: String, posMs: Long, durationMs: Long) {
        if (durationMs < 60_000L) return
        val newVal = if (posMs < 5_000L || posMs >= (durationMs * 0.95).toLong() || durationMs - posMs <= 10_000L) {
            0L
        } else {
            posMs
        }
        synchronized(lock) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) return
            val cur = items[idx]
            if (kotlin.math.abs(cur.lastPositionMs - newVal) < 1000L) return
            items[idx] = cur.copy(lastPositionMs = newVal)
            saveLocked()
        }
    }

    fun cacheStatsBytes(): Long {
        var total = 0L
        val dirs = listOf(
            File(context.cacheDir, "ytdlp-cache"),
            File(context.cacheDir, "prefetch"),
            File(context.filesDir, "lyrics"),
            File(context.filesDir, "waveforms"),
            thumbsDir,
        )
        for (d in dirs) {
            if (!d.exists()) continue
            d.walkTopDown().filter { it.isFile }.forEach { total += it.length() }
        }
        return total
    }

    fun clearYtDlpCache() {
        runCatching { File(context.cacheDir, "ytdlp-cache").deleteRecursively() }
        runCatching { File(context.cacheDir, "prefetch").deleteRecursively() }
        runCatching { File(context.filesDir, "lyrics").deleteRecursively() }
        runCatching { File(context.filesDir, "waveforms").deleteRecursively() }
    }

    fun removeItem(id: String, deleteFromDevice: Boolean) {
        val removed = synchronized(lock) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) null else items.removeAt(idx).also { saveLocked() }
        } ?: return

        removed.thumbPath?.let { runCatching { File(it).delete() } }
        existsCache.remove(removed.uriString)
        if (deleteFromDevice) {
            runCatching {
                val uri = Uri.parse(removed.uriString)
                if (uri.scheme == "file") {
                    uri.path?.let { File(it).delete() }
                } else {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    if (doc != null && doc.exists() && doc.delete()) {
                        return@runCatching
                    }
                    context.contentResolver.delete(uri, null, null)
                }
            }
        }
    }
}
