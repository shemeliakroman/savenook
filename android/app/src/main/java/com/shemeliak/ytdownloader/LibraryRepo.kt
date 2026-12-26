package com.shemeliak.ytdownloader

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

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
)

class LibraryRepo(private val context: Context) {
    private val lock = Any()
    private val dbFile = File(context.filesDir, "library.json")
    private val thumbsDir = File(context.filesDir, "thumbs").apply { mkdirs() }
    private val items = mutableListOf<MediaItem>()
    private val treeUris = mutableSetOf<String>()

    companion object {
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
            Regex("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})").find(text)?.let {
                return it.groupValues[1]
            }
            Regex("\\[([A-Za-z0-9_-]{11})]\\.[^.]+$").find(text)?.let {
                return it.groupValues[1]
            }
            return null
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
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun saveLocked() {
        try {
            val root = JSONObject()
            root.put("version", 1)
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
                arr.put(o)
            }
            root.put("items", arr)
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
        return try {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file") {
                File(uri.path ?: return false).exists()
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun listItems(filter: String = "all", query: String = "", sort: String = "newest"): List<MediaItem> {
        val q = query.trim().lowercase(Locale.ROOT)
        val snap = synchronized(lock) { items.toList() }
        val filtered = snap.mapNotNull { raw ->
            if (filter == "video" && raw.kind != "video") return@mapNotNull null
            if (filter == "audio" && raw.kind != "audio") return@mapNotNull null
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
            else -> filtered.sortedByDescending { it.addedAt }
        }
    }

    private fun saveScaledThumb(bmp: Bitmap, outFile: File): String? {
        return try {
            val tw = 224
            val th = 126
            val scale = maxOf(tw.toFloat() / bmp.width, th.toFloat() / bmp.height)
            val sw = maxOf(tw, (bmp.width * scale).toInt())
            val sh = maxOf(th, (bmp.height * scale).toInt())
            val scaled = Bitmap.createScaledBitmap(bmp, sw, sh, true)
            val cropped = Bitmap.createBitmap(scaled, (sw - tw) / 2, (sh - th) / 2, tw, th)
            FileOutputStream(outFile).use { fos ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 84, fos)
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadYtThumb(urlOrName: String?, outFile: File): String? {
        val vid = extractYtId(urlOrName) ?: return null
        return try {
            val conn = (URL("https://i.ytimg.com/vi/$vid/mqdefault.jpg").openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "YT Downloader/2.4")
            }
            conn.inputStream.use { ins ->
                val bmp = BitmapFactory.decodeStream(ins) ?: return null
                saveScaledThumb(bmp, outFile)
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
                        thumb = saveScaledThumb(bmp, outThumb)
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
            thumb = downloadYtThumb(fallbackUrl ?: file?.name, outThumb)
        }
        return ProbedMeta(dur, res, title, artist, thumb)
    }

    private fun exportToPublicDownloads(stagingFile: File, mime: String): Pair<String, String> {
        val fileName = stagingFile.name
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/YTDownloader")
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
                    stagingFile.delete()
                    return inserted.toString() to fileName
                } catch (_: Exception) {
                    try {
                        resolver.delete(inserted, null, null)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        // Fallback for API 24..28 or MediaStore error
        val pubDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "YTDownloader"
        )
        val targetDir = if (pubDir.exists() || pubDir.mkdirs()) {
            pubDir
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "YTDownloader").apply { mkdirs() }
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
    ): MediaItem? {
        if (!stagingFile.exists() || stagingFile.length() <= 0L) return null
        val extLow = stagingFile.extension.lowercase(Locale.ROOT)
        val kind = if (mode == "audio" || AUDIO_EXTS.contains(extLow)) "audio" else "video"
        val size = stagingFile.length()
        val tempId = makeId("${stagingFile.name}_${System.currentTimeMillis()}")
        val probed = probeUriOrFile(stagingFile, null, kind, tempId, sourceUrl)
        val mime = mimeForExt(extLow, kind)
        val (finalUri, dispName) = exportToPublicDownloads(stagingFile, mime)
        val finalId = makeId(finalUri)

        var finalThumb = probed.thumbPath
        if (finalThumb != null && tempId != finalId) {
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
        )
        synchronized(lock) {
            items.removeAll { it.id == finalId }
            items.add(0, item)
            saveLocked()
        }
        return item
    }

    fun scanTreeUri(treeUri: Uri, onProgress: (Int) -> Unit): Int {
        synchronized(lock) {
            treeUris.add(treeUri.toString())
            saveLocked()
        }
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return 0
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
        for (doc in found) {
            val uriStr = doc.uri.toString()
            val id = makeId(uriStr)
            val already = synchronized(lock) { items.any { it.id == id } }
            if (already) continue

            val name = doc.name ?: "Media"
            val extLow = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val kind = if (AUDIO_EXTS.contains(extLow)) "audio" else "video"
            val probed = probeUriOrFile(null, doc.uri, kind, id, name)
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
                sizeBytes = doc.length(),
                sourceUrl = ytId?.let { "https://www.youtube.com/watch?v=$it" },
                thumbPath = probed.thumbPath,
                addedAt = doc.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                exists = true,
            )
            synchronized(lock) {
                items.add(item)
                if (added % 10 == 0) saveLocked()
            }
            added++
            onProgress(added)
        }
        synchronized(lock) { saveLocked() }
        return added
    }

    fun refreshAll(onProgress: (Int) -> Unit): Int {
        val uris = synchronized(lock) { treeUris.toList() }
        var totalAdded = 0
        for (u in uris) {
            try {
                totalAdded += scanTreeUri(Uri.parse(u), onProgress)
            } catch (_: Exception) {
            }
        }
        return totalAdded
    }

    fun removeItem(id: String, deleteFromDevice: Boolean) {
        val removed = synchronized(lock) {
            val idx = items.indexOfFirst { it.id == id }
            if (idx < 0) null else items.removeAt(idx).also { saveLocked() }
        } ?: return

        removed.thumbPath?.let { runCatching { File(it).delete() } }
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
