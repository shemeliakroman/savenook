package com.shemeliak.ytdownloader

import android.content.Context
import android.text.Html
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class PlatformInfo(
    val id: String,
    val label: String,
    val colorHex: Long,
    val preferAudio: Boolean = false,
)

data class SpotifyTrack(
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Long,
    val year: String,
    val trackNum: Int,
    val coverUrl: String?,
    val coverFallbackUrl: String?,
    val sourceUrl: String,
)

data class SpotifyCollection(
    val kind: String, // "track" | "album" | "playlist"
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val coverFallbackUrl: String?,
    val sourceUrl: String,
    val tracks: List<SpotifyTrack>,
)

data class FastPreview(
    val platform: PlatformInfo,
    val title: String,
    val channel: String,
    val thumbUrl: String?,
    val thumbFallbackUrl: String?,
    val trackCount: Int = 0,
    val durationSec: Long = 0L,
    val spotify: SpotifyCollection? = null,
)

object PlatformResolver {
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val SHORT_HOSTS = setOf(
        "spotify.link", "spoti.fi", "deezer.page.link", "link.deezer.com",
        "on.soundcloud.com", "snd.sc",
        "vm.tiktok.com", "vt.tiktok.com", "b23.tv", "pin.it", "dai.ly",
    )

    private val SPOTIFY_RE = Regex(
        "open\\.spotify\\.com/(?:intl-[a-z-]+/)?(track|album|playlist)/([A-Za-z0-9]+)",
        RegexOption.IGNORE_CASE,
    )
    private val DEEZER_RE = Regex(
        "deezer\\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(track|album|playlist)/(\\d+)",
        RegexOption.IGNORE_CASE,
    )
    private val APPLE_RE = Regex(
        "music\\.apple\\.com/(?:[a-z]{2}/)?(album|playlist|song)/[^/?#]+/([a-zA-Z0-9._-]+)(?:.*[?&]i=(\\d+))?",
        RegexOption.IGNORE_CASE,
    )
    private val JUNK_TITLE_RE = Regex(
        "\\s*[\\(\\[]?(?:official\\s*(?:music\\s*)?(?:video|audio|mv|lyric\\s*video|visualizer)|lyrics?|hd|4k|8k|hq|remastered(?:\\s*\\d{4})?|audio\\s*only|music\\s*video|explicit|clean)[\\)\\]]|\\s*\\[[A-Za-z0-9_-]{8,15}]$",
        RegexOption.IGNORE_CASE,
    )
    private val NEXT_DATA_RE = Regex(
        "<script[^>]+id=[\"']__NEXT_DATA__[\"'][^>]*>(.*?)</script>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val PENALTY_TOKENS = listOf(
        "live", "cover", "karaoke", "8d", "slowed", "reverb",
        "nightcore", "instrumental", "remix", "reaction", "shorts", "sped up", "acoustic",
    )

    private val YOUTUBE = PlatformInfo("youtube", "YouTube", 0xFFE5383BL, false)
    private val YTMUSIC = PlatformInfo("ytmusic", "YT Music", 0xFFE5383BL, true)
    private val SPOTIFY = PlatformInfo("spotify", "Spotify", 0xFF1DB954L, true)
    private val APPLEMUSIC = PlatformInfo("applemusic", "Apple Music", 0xFFFA243CL, true)
    private val DEEZER = PlatformInfo("deezer", "Deezer", 0xFFA238FFL, true)
    private val SOUNDCLOUD = PlatformInfo("soundcloud", "SoundCloud", 0xFFFF5500L, true)
    private val BANDCAMP = PlatformInfo("bandcamp", "Bandcamp", 0xFF1DA0C3L, true)
    private val MIXCLOUD = PlatformInfo("mixcloud", "Mixcloud", 0xFF5000FFL, true)
    private val AUDIOMACK = PlatformInfo("audiomack", "Audiomack", 0xFFFFA200L, true)
    private val TIKTOK = PlatformInfo("tiktok", "TikTok", 0xFFFE2C55L, false)
    private val INSTAGRAM = PlatformInfo("instagram", "Instagram", 0xFFE1306CL, false)
    private val TWITCH = PlatformInfo("twitch", "Twitch", 0xFF9146FFL, false)
    private val TWITTER = PlatformInfo("twitter", "X / Twitter", 0xFF1D9BF0L, false)
    private val REDDIT = PlatformInfo("reddit", "Reddit", 0xFFFF4500L, false)
    private val FACEBOOK = PlatformInfo("facebook", "Facebook", 0xFF1877F2L, false)
    private val VIMEO = PlatformInfo("vimeo", "Vimeo", 0xFF1AB7EAL, false)
    private val BILIBILI = PlatformInfo("bilibili", "Bilibili", 0xFFFB7299L, false)
    private val PINTEREST = PlatformInfo("pinterest", "Pinterest", 0xFFE60023L, false)
    private val DAILYMOTION = PlatformInfo("dailymotion", "Dailymotion", 0xFF0066DCL, false)
    private val KICK = PlatformInfo("kick", "Kick", 0xFF53FC18L, false)

    private fun hostOf(url: String): String {
        val raw = url.trim().let {
            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
        }
        return runCatching {
            var h = (URL(raw).host ?: "").lowercase(Locale.ROOT)
            if (h.startsWith("www.")) h = h.removePrefix("www.")
            if (h.startsWith("m.")) h = h.removePrefix("m.")
            h
        }.getOrDefault("")
    }

    private fun matchDomain(host: String, vararg domains: String): Boolean =
        domains.any { host == it || host.endsWith(".$it") }

    fun detectPlatform(url: String): PlatformInfo {
        val host = hostOf(url)
        if (host.isBlank()) return PlatformInfo("web", "Web", 0xFF5C677DL, false)
        return when {
            host == "music.youtube.com" -> YTMUSIC
            matchDomain(host, "youtube.com", "youtu.be", "youtube-nocookie.com") -> YOUTUBE
            matchDomain(host, "open.spotify.com", "spotify.link", "spoti.fi") -> SPOTIFY
            matchDomain(host, "music.apple.com") -> APPLEMUSIC
            matchDomain(host, "deezer.com", "deezer.page.link", "link.deezer.com") -> DEEZER
            matchDomain(host, "soundcloud.com", "on.soundcloud.com", "snd.sc") -> SOUNDCLOUD
            matchDomain(host, "bandcamp.com") -> BANDCAMP
            matchDomain(host, "mixcloud.com") -> MIXCLOUD
            matchDomain(host, "audiomack.com") -> AUDIOMACK
            matchDomain(host, "tiktok.com") -> TIKTOK
            matchDomain(host, "instagram.com", "instagr.am") -> INSTAGRAM
            matchDomain(host, "twitch.tv") -> TWITCH
            matchDomain(host, "x.com", "twitter.com") -> TWITTER
            matchDomain(host, "reddit.com", "redd.it", "v.redd.it") -> REDDIT
            matchDomain(host, "facebook.com", "fb.watch", "fb.com") -> FACEBOOK
            matchDomain(host, "vimeo.com") -> VIMEO
            matchDomain(host, "bilibili.com", "b23.tv") -> BILIBILI
            matchDomain(host, "pinterest.com", "pin.it") -> PINTEREST
            matchDomain(host, "dailymotion.com", "dai.ly") -> DAILYMOTION
            matchDomain(host, "kick.com") -> KICK
            else -> {
                val label = host.substringBefore('.').replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
                }.take(14).ifBlank { "Web" }
                PlatformInfo("web", label, 0xFF5C677DL, false)
            }
        }
    }

    fun isYouTubeFamily(url: String): Boolean {
        val id = detectPlatform(url).id
        return id == "youtube" || id == "ytmusic"
    }

    fun isSpotifyUrl(url: String): Boolean = detectPlatform(url).id == "spotify"

    fun isMusicResolverUrl(url: String): Boolean =
        detectPlatform(url).id in setOf("spotify", "applemusic", "deezer")

    fun stripTitleJunk(raw: String): String {
        var s = raw.trim()
        val fullJunk = Regex(
            "\\s*[(\\[](?:official\\s*(?:music\\s*)?(?:video|audio|mv|lyric\\s*video|visualizer)|lyrics?|hd|4k|8k|hq|remastered(?:\\s*\\d{4})?|audio\\s*only|music\\s*video|explicit|clean)[)\\]]|\\s*\\[[A-Za-z0-9_-]{8,15}]$",
            RegexOption.IGNORE_CASE,
        )
        repeat(4) { s = s.replace(fullJunk, "").trim() }
        return s.replace(Regex("\\s{2,}"), " ").trim(' ', '-', '–', '—').ifBlank { raw.trim() }
    }

    fun resolveMusicUrl(url: String): SpotifyCollection = when (detectPlatform(url).id) {
        "spotify" -> resolveSpotify(url)
        "deezer" -> resolveDeezer(url)
        "applemusic" -> resolveAppleMusic(url)
        else -> throw IllegalArgumentException("Unsupported music URL")
    }

    fun resolveDeezer(url: String): SpotifyCollection {
        val expanded = expandShortUrl(url, 8000)
        val m = DEEZER_RE.find(expanded) ?: throw IllegalArgumentException("Unsupported Deezer link")
        val kind = m.groupValues[1].lowercase(Locale.ROOT)
        val did = m.groupValues[2]
        val canonical = "https://www.deezer.com/$kind/$did"
        val data = JSONObject(httpReadText("https://api.deezer.com/$kind/$did", 12000))
        check(!data.has("error")) { "Deezer API error" }
        val tracks = mutableListOf<SpotifyTrack>()
        if (kind == "track") {
            val title = cleanText(data.optString("title", "Deezer Track"))
            val artist = cleanText(data.optJSONObject("artist")?.optString("name", "") ?: "")
            val alb = data.optJSONObject("album")
            val cover = alb?.optString("cover_xl")?.ifBlank { null } ?: alb?.optString("cover_big")?.ifBlank { null }
            val coverFb = alb?.optString("cover_medium")?.ifBlank { null }
            val rd = data.optString("release_date", "")
            val year = if (rd.length >= 4 && rd.take(4).all { it.isDigit() }) rd.take(4) else ""
            tracks.add(SpotifyTrack(title, artist, cleanText(alb?.optString("title", "")), data.optLong("duration", 0L), year, 1, cover, coverFb, canonical))
            return SpotifyCollection("track", did, title, artist.ifBlank { "Deezer" }, cover, coverFb, canonical, tracks)
        }
        val name = cleanText(data.optString("title", "Deezer"))
        val artist = cleanText(data.optJSONObject("artist")?.optString("name")?.ifBlank { null } ?: data.optJSONObject("creator")?.optString("name") ?: "")
        val cover = data.optString("cover_xl").ifBlank { null } ?: data.optString("picture_xl").ifBlank { null } ?: data.optString("cover_big").ifBlank { null }
        val coverFb = data.optString("cover_medium").ifBlank { null } ?: data.optString("picture_medium").ifBlank { null }
        val arr = data.optJSONObject("tracks")?.optJSONArray("data")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val tTitle = cleanText(o.optString("title", ""))
                if (tTitle.isBlank()) continue
                val tArtist = cleanText(o.optJSONObject("artist")?.optString("name") ?: artist)
                val tAlb = o.optJSONObject("album")
                val tid = o.optString("id", "")
                val tUrl = if (tid.isNotBlank()) "https://www.deezer.com/track/$tid" else canonical
                tracks.add(SpotifyTrack(tTitle, tArtist, if (kind == "album") name else cleanText(tAlb?.optString("title")), o.optLong("duration", 0L), "", tracks.size + 1, tAlb?.optString("cover_big")?.ifBlank { null } ?: cover, coverFb, tUrl))
            }
        }
        check(tracks.isNotEmpty()) { "No tracks found in Deezer link" }
        return SpotifyCollection(kind, did, name, artist.ifBlank { "Deezer" }, cover, coverFb, canonical, tracks)
    }

    fun resolveAppleMusic(url: String): SpotifyCollection {
        val expanded = expandShortUrl(url, 8000)
        val m = APPLE_RE.find(expanded) ?: throw IllegalArgumentException("Unsupported Apple Music link")
        val rawKind = m.groupValues[1].lowercase(Locale.ROOT)
        val objId = m.groupValues[3].ifBlank { m.groupValues[2] }
        val kind = if (rawKind == "song" || m.groupValues[3].isNotBlank()) "track" else rawKind
        val tracks = mutableListOf<SpotifyTrack>()
        var title = ""
        var subtitle = "Apple Music"
        var cover: String? = null
        var coverFb: String? = null
        if (objId.all { it.isDigit() } && kind in setOf("track", "album")) {
            runCatching {
                val entity = if (kind == "album") "&entity=song" else ""
                val data = JSONObject(httpReadText("https://itunes.apple.com/lookup?id=$objId$entity", 12000))
                val results = data.optJSONArray("results") ?: return@runCatching
                if (results.length() == 0) return@runCatching
                val first = results.getJSONObject(0)
                val rawCov = first.optString("artworkUrl100", "")
                cover = rawCov.replace("100x100bb", "600x600bb").ifBlank { null }
                coverFb = rawCov.replace("100x100bb", "300x300bb").ifBlank { null }
                subtitle = cleanText(first.optString("artistName", "Apple Music"))
                title = cleanText(if (kind == "track") first.optString("trackName") else first.optString("collectionName").ifBlank { first.optString("trackName") })
                for (i in 0 until results.length()) {
                    val o = results.optJSONObject(i) ?: continue
                    if (o.optString("wrapperType") != "track" && o.optString("kind") != "song" && results.length() > 1) continue
                    val tn = cleanText(o.optString("trackName", ""))
                    if (tn.isBlank()) continue
                    val durMs = o.optLong("trackTimeMillis", 0L)
                    val rd = o.optString("releaseDate", "")
                    val year = if (rd.length >= 4 && rd.take(4).all { it.isDigit() }) rd.take(4) else ""
                    tracks.add(SpotifyTrack(tn, cleanText(o.optString("artistName", subtitle)), cleanText(o.optString("collectionName", "")), if (durMs > 0L) (durMs / 1000.0).roundToLong() else 0L, year, o.optInt("trackNumber", tracks.size + 1), cover, coverFb, o.optString("trackViewUrl", expanded)))
                }
            }
        }
        if (tracks.isEmpty()) {
            val html = httpReadText(expanded, 10000, maxBytes = 131072)
            val ogT = (metaContent(html, "og:title") ?: "Apple Music").replace(Regex("\\s+on Apple Music$", RegexOption.IGNORE_CASE), "").trim()
            val ogI = metaContent(html, "og:image")
            val parts = if (" by " in ogT) ogT.split(" by ", limit = 2) else listOf(ogT, "")
            title = parts[0].trim()
            subtitle = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Apple Music" }
            cover = ogI; coverFb = ogI
            tracks.add(SpotifyTrack(title, if (subtitle == "Apple Music") "" else subtitle, "", 0L, "", 1, cover, coverFb, expanded))
        }
        return SpotifyCollection(if (tracks.size == 1) "track" else if (rawKind == "playlist") "playlist" else "album", objId, title.ifBlank { tracks.first().title }, subtitle, cover, coverFb, expanded, tracks)
    }

    private fun httpReadBytes(url: String, timeoutMs: Int = 8000, maxBytes: Int = 0): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        return conn.inputStream.use { ins ->
            if (maxBytes <= 0) {
                ins.readBytes()
            } else {
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (total < maxBytes) {
                    val r = ins.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (r <= 0) break
                    out.write(buf, 0, r)
                    total += r
                }
                out.toByteArray()
            }
        }
    }

    private fun httpReadText(url: String, timeoutMs: Int = 8000, maxBytes: Int = 0): String =
        httpReadBytes(url, timeoutMs, maxBytes).toString(Charsets.UTF_8)

    private fun cleanText(s: String?): String = (s ?: "").replace('\u00a0', ' ').trim()

    private fun upgradeSpotifyCover(url: String?): String? =
        url?.replace("ab67616d00001e02", "ab67616d0000b273")

    fun expandShortUrl(url: String, timeoutMs: Int = 7000): String {
        val raw = url.trim()
        val host = hostOf(raw)
        if (!SHORT_HOSTS.any { host == it || host.endsWith(".$it") }) return raw
        return runCatching {
            val conn = (URL(raw).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
            }
            conn.inputStream.use { it.read() }
            conn.url?.toString() ?: raw
        }.getOrDefault(raw)
    }

    fun resolveSpotify(url: String): SpotifyCollection {
        val expanded = expandShortUrl(url, 8000)
        val match = SPOTIFY_RE.find(expanded) ?: throw IllegalArgumentException("Unsupported Spotify link")
        val kind = match.groupValues[1].lowercase(Locale.ROOT)
        val sid = match.groupValues[2]
        val embedUrl = "https://open.spotify.com/embed/$kind/$sid"
        val canonical = "https://open.spotify.com/$kind/$sid"

        try {
            val html = httpReadText(embedUrl, 12000)
            val nd = NEXT_DATA_RE.find(html)?.groupValues?.get(1)
                ?: throw IllegalStateException("Spotify embed metadata missing")
            val ent = JSONObject(nd)
                .getJSONObject("props")
                .getJSONObject("pageProps")
                .getJSONObject("state")
                .getJSONObject("data")
                .getJSONObject("entity")

            val name = cleanText(ent.optString("name").ifBlank { ent.optString("title", "Spotify") })
            val subtitle = cleanText(ent.optString("subtitle", ""))
            val iso = ent.optJSONObject("releaseDate")?.optString("isoString", "") ?: ""
            val year = if (iso.length >= 4 && iso.take(4).all { it.isDigit() }) iso.take(4) else ""

            var bestCover: String? = null
            var bestWidth = -1
            val imgArr = ent.optJSONObject("visualIdentity")?.optJSONArray("image")
                ?: ent.optJSONObject("coverArt")?.optJSONArray("sources")
            if (imgArr != null) {
                for (i in 0 until imgArr.length()) {
                    val o = imgArr.optJSONObject(i) ?: continue
                    val u = o.optString("url", "")
                    if (u.isBlank()) continue
                    val w = maxOf(o.optInt("maxWidth", 0), o.optInt("width", 0))
                    if (w >= bestWidth) {
                        bestWidth = w
                        bestCover = u
                    }
                }
            }
            val coverHd = upgradeSpotifyCover(bestCover)
            val tracks = mutableListOf<SpotifyTrack>()

            if (kind == "track") {
                val artistsArr = ent.optJSONArray("artists")
                val artistNames = mutableListOf<String>()
                if (artistsArr != null) {
                    for (i in 0 until artistsArr.length()) {
                        artistsArr.optJSONObject(i)?.optString("name", "")?.let {
                            cleanText(it).takeIf(String::isNotBlank)?.let(artistNames::add)
                        }
                    }
                }
                val artist = if (artistNames.isNotEmpty()) artistNames.joinToString(", ") else subtitle
                val durMs = ent.optLong("duration", 0L)
                tracks.add(
                    SpotifyTrack(
                        title = name,
                        artist = artist,
                        album = "",
                        durationSec = if (durMs > 0L) (durMs / 1000.0).roundToLong() else 0L,
                        year = year,
                        trackNum = 1,
                        coverUrl = coverHd,
                        coverFallbackUrl = bestCover,
                        sourceUrl = canonical,
                    )
                )
            } else {
                val listArr = ent.optJSONArray("trackList")
                if (listArr != null) {
                    for (i in 0 until listArr.length()) {
                        val o = listArr.optJSONObject(i) ?: continue
                        val tTitle = cleanText(o.optString("title").ifBlank { o.optString("name", "") })
                        if (tTitle.isBlank()) continue
                        val tArtist = cleanText(o.optString("subtitle", ""))
                        val durMs = o.optLong("duration", 0L)
                        val tUri = o.optString("uri", "")
                        val tId = if (':' in tUri) tUri.substringAfterLast(':') else ""
                        val tUrl = if (tId.isNotBlank()) "https://open.spotify.com/track/$tId" else canonical
                        tracks.add(
                            SpotifyTrack(
                                title = tTitle,
                                artist = tArtist,
                                album = if (kind == "album") name else "",
                                durationSec = if (durMs > 0L) (durMs / 1000.0).roundToLong() else 0L,
                                year = year,
                                trackNum = tracks.size + 1,
                                coverUrl = coverHd,
                                coverFallbackUrl = bestCover,
                                sourceUrl = tUrl,
                            )
                        )
                    }
                }
            }
            check(tracks.isNotEmpty()) { "No tracks found" }
            return SpotifyCollection(
                kind = kind,
                id = sid,
                title = name,
                subtitle = subtitle.ifBlank { tracks.first().artist },
                coverUrl = coverHd,
                coverFallbackUrl = bestCover,
                sourceUrl = canonical,
                tracks = tracks,
            )
        } catch (e: Exception) {
            if (kind != "track") throw e
            val enc = URLEncoder.encode(canonical, "UTF-8")
            val oe = JSONObject(httpReadText("https://open.spotify.com/oembed?url=$enc", 8000))
            val tTitle = cleanText(oe.optString("title", "Spotify Track"))
            val thumb = oe.optString("thumbnail_url", "").ifBlank { null }
            val hd = upgradeSpotifyCover(thumb)
            return SpotifyCollection(
                kind = "track",
                id = sid,
                title = tTitle,
                subtitle = "Spotify",
                coverUrl = hd,
                coverFallbackUrl = thumb,
                sourceUrl = canonical,
                tracks = listOf(
                    SpotifyTrack(
                        title = tTitle,
                        artist = "",
                        album = "",
                        durationSec = 0L,
                        year = "",
                        trackNum = 1,
                        coverUrl = hd,
                        coverFallbackUrl = thumb,
                        sourceUrl = canonical,
                    )
                ),
            )
        }
    }

    private fun metaContent(pageHtml: String, name: String): String? {
        val esc = Regex.escape(name)
        val p1 = Regex("<meta[^>]+(?:property|name)=[\"']$esc[\"'][^>]+content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        val p2 = Regex("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+(?:property|name)=[\"']$esc[\"']", RegexOption.IGNORE_CASE)
        val raw = p1.find(pageHtml)?.groupValues?.get(1) ?: p2.find(pageHtml)?.groupValues?.get(1) ?: return null
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim().ifBlank { null }
    }

    fun fetchFastPreview(url: String): FastPreview? {
        var platform = detectPlatform(url)
        val target = if (platform.id in setOf("tiktok", "soundcloud", "spotify", "deezer")) {
            expandShortUrl(url, 6000)
        } else {
            url
        }
        if (target != url) platform = detectPlatform(target)

        if (platform.id in setOf("spotify", "applemusic", "deezer")) {
            return runCatching {
                val sp = resolveMusicUrl(target)
                FastPreview(
                    platform = platform,
                    title = sp.title,
                    channel = sp.subtitle,
                    thumbUrl = sp.coverUrl ?: sp.coverFallbackUrl,
                    thumbFallbackUrl = sp.coverFallbackUrl,
                    trackCount = sp.tracks.size,
                    durationSec = if (sp.kind == "track" && sp.tracks.size == 1) sp.tracks.first().durationSec else 0L,
                    spotify = sp,
                )
            }.getOrNull()
        }

        val enc = URLEncoder.encode(target, "UTF-8")
        if (platform.id == "youtube" || platform.id == "ytmusic") {
            val ytId = LibraryRepo.extractYtId(target)
            val thumb = ytId?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }
            return runCatching {
                val json = JSONObject(httpReadText("https://www.youtube.com/oembed?format=json&url=$enc", 6000))
                FastPreview(
                    platform = platform,
                    title = cleanText(json.optString("title", "")),
                    channel = cleanText(json.optString("author_name", "")),
                    thumbUrl = thumb ?: json.optString("thumbnail_url", "").ifBlank { null },
                    thumbFallbackUrl = json.optString("thumbnail_url", "").ifBlank { null },
                )
            }.getOrNull()
        }

        val oembedUrl = when (platform.id) {
            "soundcloud" -> "https://soundcloud.com/oembed?format=json&url=$enc"
            "tiktok" -> "https://www.tiktok.com/oembed?url=$enc"
            "vimeo" -> "https://vimeo.com/api/oembed.json?url=$enc"
            else -> null
        }
        if (oembedUrl != null) {
            runCatching {
                val json = JSONObject(httpReadText(oembedUrl, 6000))
                val title = cleanText(json.optString("title", ""))
                val author = cleanText(json.optString("author_name", ""))
                val thumb = json.optString("thumbnail_url", "").ifBlank { null }
                if (title.isNotBlank() || thumb != null) {
                    return FastPreview(platform, title, author, thumb, thumb)
                }
            }
        }

        return runCatching {
            val text = httpReadText(target, 6000, maxBytes = 131072)
            val title = metaContent(text, "og:title")
                ?: metaContent(text, "twitter:title")
                ?: Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(text)?.groupValues?.get(1)
                    ?.let { Html.fromHtml(it.replace(Regex("\\s+"), " "), Html.FROM_HTML_MODE_LEGACY).toString().trim() }
            val image = metaContent(text, "og:image") ?: metaContent(text, "twitter:image")
            val site = metaContent(text, "og:site_name") ?: platform.label
            if (title.isNullOrBlank() && image.isNullOrBlank()) null
            else FastPreview(platform, title ?: "", site, image, image)
        }.getOrNull()
    }

    fun downloadCoverFile(coverUrl: String?, fallbackUrl: String?, outFile: File): File? {
        for (u in listOfNotNull(coverUrl, fallbackUrl)) {
            runCatching {
                val bytes = httpReadBytes(u, 10000)
                if (bytes.size > 512) {
                    outFile.writeBytes(bytes)
                    return outFile
                }
            }
        }
        return null
    }

    fun pickBestYtMatch(track: SpotifyTrack, flatSearchJson: String): String? {
        val root = runCatching { JSONObject(flatSearchJson) }.getOrNull() ?: return null
        val entries = root.optJSONArray("entries") ?: return null
        val targetTitle = track.title.lowercase(Locale.ROOT)
        val artistParts = track.artist.lowercase(Locale.ROOT)
            .split(Regex("[,&/]|feat\\.|ft\\."))
            .map { it.trim() }
            .filter { it.length >= 2 }
        val titleWords = Regex("[a-z0-9\\u0400-\\u04ff]+").findAll(targetTitle)
            .map { it.value }
            .filter { it.length >= 2 }
            .toList()

        var bestUrl: String? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until entries.length()) {
            val cand = entries.optJSONObject(i) ?: continue
            val cid = cand.optString("id", "")
            if (cid.isBlank()) continue
            val cTitle = cand.optString("title", "").lowercase(Locale.ROOT)
            val cChan = cand.optString("channel", cand.optString("uploader", "")).lowercase(Locale.ROOT)
            val cDur = cand.optDouble("duration", -1.0)

            var score = maxOf(0, 12 - i * 2)
            for (tok in PENALTY_TOKENS) {
                if (cTitle.contains(tok) && !targetTitle.contains(tok)) score -= 22
            }
            if (cTitle.contains("official audio") || cTitle.contains("audio")) score += 8
            if (cChan.contains(" - topic") || cChan.endsWith("topic")) score += 24
            if (cChan.contains("vevo")) score += 12

            if (titleWords.isNotEmpty()) {
                val matched = titleWords.count { cTitle.contains(it) }
                score += (20 * matched) / titleWords.size
            }
            if (artistParts.any { cChan.contains(it) || cTitle.contains(it) }) {
                score += 18
            }
            if (track.durationSec > 0L && cDur > 0.0) {
                val diff = abs(cDur - track.durationSec.toDouble())
                score += when {
                    diff <= 3.0 -> 40
                    diff <= 10.0 -> 28
                    diff <= 25.0 -> 10
                    diff > 900.0 -> -100
                    diff > 60.0 -> -35
                    else -> 0
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestUrl = if (cid.length == 11) "https://www.youtube.com/watch?v=$cid"
                else cand.optString("url", "").ifBlank { null }
            }
        }
        return bestUrl
    }

    fun tagAudioWithSpotify(context: Context, audioFile: File, track: SpotifyTrack, coverFile: File?): Boolean {
        if (!audioFile.exists()) return false
        val ext = audioFile.extension.lowercase(Locale.ROOT)
        if (ext !in setOf("mp3", "m4a", "flac", "opus", "ogg", "wav")) return false

        val ffmpegBin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!ffmpegBin.exists()) return false
        val ffmpegLibDir = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")

        val metaArgs = mutableListOf<String>()
        if (track.title.isNotBlank()) metaArgs.addAll(listOf("-metadata", "title=${track.title}"))
        if (track.artist.isNotBlank()) metaArgs.addAll(listOf("-metadata", "artist=${track.artist}"))
        if (track.album.isNotBlank()) metaArgs.addAll(listOf("-metadata", "album=${track.album}"))
        if (track.year.isNotBlank()) metaArgs.addAll(listOf("-metadata", "date=${track.year}"))
        if (track.trackNum > 0) metaArgs.addAll(listOf("-metadata", "track=${track.trackNum}"))
        if (track.sourceUrl.isNotBlank()) metaArgs.addAll(listOf("-metadata", "comment=${track.sourceUrl}"))

        val canCover = coverFile != null && coverFile.exists() && ext in setOf("mp3", "m4a", "flac")
        val outTmp = File(audioFile.parentFile, "${audioFile.name}.sntmp.$ext")

        fun runFfmpeg(withCover: Boolean): Boolean {
            val cmd = mutableListOf(ffmpegBin.absolutePath, "-y", "-v", "error", "-i", audioFile.absolutePath)
            if (withCover && coverFile != null) {
                cmd.addAll(
                    listOf(
                        "-i", coverFile.absolutePath,
                        "-map", "0:a",
                        "-map", "1:v",
                        "-c:a", "copy",
                        "-c:v", "mjpeg",
                        "-disposition:v:0", "attached_pic",
                    )
                )
                if (ext == "mp3") cmd.addAll(listOf("-id3v2_version", "3"))
            } else {
                cmd.addAll(listOf("-c", "copy"))
            }
            cmd.addAll(metaArgs)
            cmd.add(outTmp.absolutePath)

            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = ffmpegLibDir.absolutePath
            val proc = pb.start()
            proc.inputStream.bufferedReader().readText()
            val rc = proc.waitFor()
            return rc == 0 && outTmp.exists() && outTmp.length() > 0L
        }

        return try {
            var ok = runFfmpeg(canCover)
            if (!ok && canCover) {
                outTmp.delete()
                ok = runFfmpeg(false)
            }
            if (ok) {
                audioFile.delete()
                outTmp.renameTo(audioFile)
                true
            } else {
                outTmp.delete()
                false
            }
        } catch (_: Exception) {
            outTmp.delete()
            false
        }
    }
}
