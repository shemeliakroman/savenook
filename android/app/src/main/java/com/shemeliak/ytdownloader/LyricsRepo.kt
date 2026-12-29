package com.shemeliak.ytdownloader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

data class LyricsResult(
    val lines: List<LyricLine> = emptyList(),
    val plain: String = "",
    val cached: Boolean = false,
    val offsetMs: Long = 0L,
    val rawText: String = "",
)

object LyricsRepo {
    private val LRC_TIME_RE = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val TOPIC_SUFFIX_RE = Regex("\\s*(?:-|–|—)?\\s*topic$", RegexOption.IGNORE_CASE)
    private const val UA = "SaveNook/3.6.0 (https://github.com/shemeliakroman/savenook)"

    fun parseLrc(raw: String): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        for (line in raw.lines()) {
            val matches = LRC_TIME_RE.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.replace(LRC_TIME_RE, "").trim()
            for (m in matches) {
                val mm = m.groupValues[1].toLongOrNull() ?: 0L
                val ss = m.groupValues[2].toLongOrNull() ?: 0L
                val fracStr = m.groupValues.getOrNull(3).orEmpty()
                val fracMs = when (fracStr.length) {
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    0 -> 0L
                    else -> fracStr.take(3).toLongOrNull() ?: 0L
                }
                out.add(LyricLine((mm * 60L + ss) * 1000L + fracMs, text))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun dir(context: Context): File = File(context.filesDir, "lyrics").apply { mkdirs() }

    fun getOffsetMs(context: Context, itemId: String): Long {
        val f = File(dir(context), "$itemId.offset")
        return if (f.exists()) runCatching { f.readText(Charsets.UTF_8).trim().toLong() }.getOrDefault(0L) else 0L
    }

    fun saveOffsetMs(context: Context, itemId: String, offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-30_000L, 30_000L)
        runCatching { File(dir(context), "$itemId.offset").writeText(clamped.toString(), Charsets.UTF_8) }
    }

    fun saveManualLyrics(context: Context, itemId: String, text: String): LyricsResult {
        val clean = text.trim()
        val lrcFile = File(dir(context), "$itemId.lrc")
        val txtFile = File(dir(context), "$itemId.txt")
        val offset = getOffsetMs(context, itemId)
        if (clean.isBlank()) {
            runCatching { lrcFile.delete() }
            runCatching { txtFile.delete() }
            return LyricsResult(offsetMs = offset)
        }
        val parsed = parseLrc(clean)
        return if (parsed.isNotEmpty()) {
            runCatching { lrcFile.writeText(clean, Charsets.UTF_8) }
            runCatching { txtFile.delete() }
            LyricsResult(lines = parsed, plain = "", cached = true, offsetMs = offset, rawText = clean)
        } else {
            runCatching { txtFile.writeText(clean, Charsets.UTF_8) }
            runCatching { lrcFile.delete() }
            LyricsResult(lines = emptyList(), plain = clean, cached = true, offsetMs = offset, rawText = clean)
        }
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 7000
            setRequestProperty("User-Agent", UA)
        }
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    fun getLyrics(context: Context, item: MediaItem, fetchOnline: Boolean = true): LyricsResult {
        val lrcFile = File(dir(context), "${item.id}.lrc")
        val txtFile = File(dir(context), "${item.id}.txt")
        val offset = getOffsetMs(context, item.id)
        if (lrcFile.exists()) {
            val raw = runCatching { lrcFile.readText(Charsets.UTF_8) }.getOrDefault("")
            if (raw.isNotBlank()) return LyricsResult(parseLrc(raw), "", cached = true, offsetMs = offset, rawText = raw)
        }
        if (txtFile.exists()) {
            val raw = runCatching { txtFile.readText(Charsets.UTF_8) }.getOrDefault("")
            if (raw.isNotBlank()) return LyricsResult(emptyList(), raw, cached = true, offsetMs = offset, rawText = raw)
        }
        if (!fetchOnline) return LyricsResult(offsetMs = offset)

        var title = PlatformResolver.stripTitleJunk(item.title)
        var artist = PlatformResolver.stripTitleJunk(item.channel)
            .replace(TOPIC_SUFFIX_RE, "")
            .replace(Regex("\\s*VEVO$", RegexOption.IGNORE_CASE), "")
            .trim()
        if (" - " in title && (artist.isBlank() || artist.equals("YouTube", ignoreCase = true))) {
            val parts = title.split(" - ", limit = 2)
            artist = parts[0].replace(TOPIC_SUFFIX_RE, "").trim()
            title = parts[1].trim()
        }
        if (title.isBlank()) return LyricsResult(offsetMs = offset)

        var obj: JSONObject? = null
        if (artist.isNotBlank()) {
            val q = buildString {
                append("track_name=").append(URLEncoder.encode(title, "UTF-8"))
                append("&artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
                if (item.durationSec > 0) append("&duration=").append(item.durationSec)
            }
            obj = runCatching { JSONObject(httpGet("https://lrclib.net/api/get?$q")) }.getOrNull()
        }
        if (obj == null || (obj.optString("syncedLyrics").isBlank() && obj.optString("plainLyrics").isBlank())) {
            val qStr = if (artist.isNotBlank()) "$artist $title" else title
            val arr = runCatching {
                JSONArray(httpGet("https://lrclib.net/api/search?q=${URLEncoder.encode(qStr, "UTF-8")}"))
            }.getOrNull()
            if (arr != null && arr.length() > 0) {
                var best: JSONObject? = null
                var bestScore = Long.MAX_VALUE
                for (i in 0 until arr.length()) {
                    val cand = arr.optJSONObject(i) ?: continue
                    val syncBonus = if (cand.optString("syncedLyrics").isNotBlank()) 0L else 100_000L
                    val dDiff = if (item.durationSec > 0 && cand.has("duration")) {
                        abs(item.durationSec - cand.optLong("duration", 0L))
                    } else 50L
                    val sc = syncBonus + dDiff
                    if (sc < bestScore) {
                        bestScore = sc
                        best = cand
                    }
                }
                obj = best
            }
        }
        if (obj == null) return LyricsResult(offsetMs = offset)
        val synced = obj.optString("syncedLyrics", "").trim()
        val plain = obj.optString("plainLyrics", "").trim()
        if (synced.isNotBlank()) {
            runCatching { lrcFile.writeText(synced, Charsets.UTF_8) }
            return LyricsResult(parseLrc(synced), plain, cached = false, offsetMs = offset, rawText = synced)
        }
        if (plain.isNotBlank()) {
            runCatching { txtFile.writeText(plain, Charsets.UTF_8) }
            return LyricsResult(emptyList(), plain, cached = false, offsetMs = offset, rawText = plain)
        }
        return LyricsResult(offsetMs = offset)
    }
}
