package com.shemeliak.ytdownloader

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ------------------------------------------------------------ Global UI Shape System (Rounded vs Square / Retro)
data class UiShapeTokens(
    val isSquare: Boolean,
    val card: Dp,
    val chip: Dp,
    val button: Dp,
    val thumb: Dp,
    val miniTop: Dp,
    val art: Dp,
    val pill: Dp,
) {
    companion object {
        val Rounded = UiShapeTokens(
            isSquare = false,
            card = 14.dp,
            chip = 10.dp,
            button = 12.dp,
            thumb = 8.dp,
            miniTop = 16.dp,
            art = 18.dp,
            pill = 999.dp,
        )
        val Square = UiShapeTokens(
            isSquare = true,
            card = 0.dp,
            chip = 2.dp,
            button = 2.dp,
            thumb = 2.dp,
            miniTop = 0.dp,
            art = 2.dp,
            pill = 2.dp,
        )

        fun forMode(mode: String): UiShapeTokens = if (mode == "square") Square else Rounded
    }
}

val LocalUiShape = staticCompositionLocalOf { UiShapeTokens.Rounded }

// ------------------------------------------------------------ Global UI Style Tokens (Glass / Font / Density / Cover)
data class UiStyleTokens(
    val glassMode: Boolean = false,
    val uiFont: String = "system",
    val uiDensity: String = "normal", // compact | normal | spacious
    val coverStyle: String = "standard", // standard | vinyl | borderless
) {
    fun cardColor(palette: AppPalette): Color = if (glassMode) {
        palette.card.copy(alpha = if (palette.isLight) 0.76f else 0.56f)
    } else palette.card

    fun cardBorder(palette: AppPalette): Color = if (glassMode) {
        if (palette.isLight) Color.White.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f)
    } else palette.cardBorder
}

val LocalUiStyle = staticCompositionLocalOf { UiStyleTokens() }

fun typographyForUiFont(uiFont: String): Typography {
    val ff = when (uiFont) {
        "geometric" -> FontFamily.SansSerif
        "soft" -> FontFamily.Serif
        "mono" -> FontFamily.Monospace
        else -> FontFamily.Default
    }
    val base = Typography()
    val lsBoost = when (uiFont) {
        "geometric" -> 0.35.sp
        "mono" -> (-0.2).sp
        else -> 0.sp
    }
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = ff),
        displayMedium = base.displayMedium.copy(fontFamily = ff),
        displaySmall = base.displaySmall.copy(fontFamily = ff),
        headlineLarge = base.headlineLarge.copy(fontFamily = ff),
        headlineMedium = base.headlineMedium.copy(fontFamily = ff),
        headlineSmall = base.headlineSmall.copy(fontFamily = ff),
        titleLarge = base.titleLarge.copy(fontFamily = ff, letterSpacing = lsBoost),
        titleMedium = base.titleMedium.copy(fontFamily = ff, letterSpacing = lsBoost),
        titleSmall = base.titleSmall.copy(fontFamily = ff, letterSpacing = lsBoost),
        bodyLarge = base.bodyLarge.copy(fontFamily = ff, letterSpacing = lsBoost),
        bodyMedium = base.bodyMedium.copy(fontFamily = ff, letterSpacing = lsBoost),
        bodySmall = base.bodySmall.copy(fontFamily = ff, letterSpacing = lsBoost),
        labelLarge = base.labelLarge.copy(fontFamily = ff, letterSpacing = lsBoost),
        labelMedium = base.labelMedium.copy(fontFamily = ff, letterSpacing = lsBoost),
        labelSmall = base.labelSmall.copy(fontFamily = ff, letterSpacing = lsBoost),
    )
}

/**
 * Unified player artwork supporting 3 Studio styles:
 *  - "standard": sleek framed artwork
 *  - "vinyl": glossy circular spinning vinyl record (freezes cleanly at its angle when paused!)
 *  - "borderless": edge-to-edge frameless artwork
 */
@Composable
fun PlayerCoverArtwork(
    thumbPath: String?,
    title: String,
    coverStyle: String,
    isPlaying: Boolean,
    reducedMotion: Boolean,
    accent: Color,
    glowColor: Color,
    standardCorner: Dp,
    modifier: Modifier = Modifier,
) {
    val hasThumb = !thumbPath.isNullOrBlank() && File(thumbPath).exists()
    if (coverStyle == "vinyl") {
        var angleDeg by remember(thumbPath) { mutableFloatStateOf(0f) }
        val lifecycleOwner = LocalLifecycleOwner.current
        var resumed by remember { mutableStateOf(true) }
        DisposableEffect(lifecycleOwner) {
            val obs = LifecycleEventObserver { _, ev ->
                if (ev == Lifecycle.Event.ON_RESUME) resumed = true
                else if (ev == Lifecycle.Event.ON_PAUSE) resumed = false
            }
            lifecycleOwner.lifecycle.addObserver(obs)
            onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
        }
        LaunchedEffect(isPlaying, reducedMotion, resumed) {
            if (!isPlaying || reducedMotion || !resumed) return@LaunchedEffect
            var prevNs = 0L
            while (isActive) {
                withFrameNanos { now ->
                    if (prevNs != 0L) {
                        val dt = ((now - prevNs) / 1_000_000_000f).coerceIn(0f, 0.1f)
                        angleDeg = (angleDeg + dt * 36f) % 360f
                    }
                    prevNs = now
                }
            }
        }
        Box(
            modifier = modifier
                .shadow(22.dp, CircleShape, ambientColor = glowColor, spotColor = glowColor)
                .clip(CircleShape)
                .background(Color(0xFF0E0E13))
                .graphicsLayer { rotationZ = angleDeg },
            contentAlignment = Alignment.Center,
        ) {
            // Outer dark vinyl disc with concentric shimmer grooves
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color(0xFF1A1A22),
                            Color(0xFF2D2D38),
                            Color(0xFF121218),
                            Color(0xFF2B2B36),
                            Color(0xFF1A1A22),
                        )
                    ),
                    radius = r,
                    center = c,
                )
                for (ring in 1..6) {
                    val rr = r * (0.72f + ring * 0.042f)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.07f),
                        radius = rr,
                        center = c,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            // Inner circular album artwork label
            Box(
                modifier = Modifier
                    .fillMaxSize(0.72f)
                    .clip(CircleShape)
                    .background(Color(0xFF23232B)),
                contentAlignment = Alignment.Center,
            ) {
                if (hasThumb) {
                    AsyncImage(
                        model = File(thumbPath!!),
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(64.dp))
                }
            }
            // Realistic center spindle hole + chrome collar
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF121218))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.28f),
                        radius = size.minDimension / 2f - 1.dp.toPx(),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
        }
    } else {
        val corner = if (coverStyle == "borderless") 4.dp else standardCorner
        Box(
            modifier = modifier
                .then(
                    if (coverStyle == "borderless") Modifier
                    else Modifier.shadow(20.dp, RoundedCornerShape(corner), ambientColor = glowColor, spotColor = glowColor)
                )
                .clip(RoundedCornerShape(corner))
                .background(Color(0xFF1E1E26)),
            contentAlignment = Alignment.Center,
        ) {
            if (hasThumb) {
                AsyncImage(
                    model = File(thumbPath!!),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(72.dp))
            }
        }
    }
}

/**
 * Rich Markdown-to-AnnotatedString renderer for In-App Update changelog (v3.5.2 Fix #2).
 * - Filters bilingual GitHub release notes to Ukrainian section for 'uk' and English section for all other languages.
 * - Renders **bold** cleanly with zero raw asterisks, converts '- ' to '• ', strips '#' headers, backticks, and tables.
 */
fun buildRichChangelog(rawNotes: String, lang: String, boldColor: Color, mutedColor: Color): AnnotatedString {
    val lines = rawNotes.lines()
    val ukIdx = lines.indexOfFirst { it.contains("🇺🇦") || it.contains("Що нового", ignoreCase = true) }
    val enIdx = lines.indexOfFirst { it.contains("🇬🇧") || it.contains("What's New", ignoreCase = true) }
    val dlIdx = lines.indexOfFirst {
        it.contains("Downloads", ignoreCase = true) && it.trim().startsWith("#") ||
            it.contains("Завантаження", ignoreCase = true) && it.trim().startsWith("#")
    }
    val selectedLines = when {
        ukIdx >= 0 && enIdx > ukIdx -> {
            if (lang == "uk") lines.subList(ukIdx, enIdx)
            else lines.subList(enIdx, if (dlIdx > enIdx) dlIdx else lines.size)
        }
        enIdx >= 0 && ukIdx > enIdx -> {
            if (lang == "uk") lines.subList(ukIdx, if (dlIdx > ukIdx) dlIdx else lines.size)
            else lines.subList(enIdx, ukIdx)
        }
        dlIdx > 0 -> lines.subList(0, dlIdx)
        else -> lines
    }

    val cleaned = selectedLines.mapNotNull { raw ->
        val t = raw.trim()
        if (t.isBlank() || t.startsWith("|") || t.startsWith("---") || t.startsWith("```") || t.startsWith(">")) {
            return@mapNotNull null
        }
        t
    }

    return buildAnnotatedString {
        cleaned.forEachIndexed { idx, line ->
            if (idx > 0) append("\n")
            val isHeading = line.startsWith("#")
            val stripped = line
                .removePrefix("###").removePrefix("##").removePrefix("#").trim()
                .replace("`", "")
            val formatted = when {
                stripped.startsWith("- ") -> "• " + stripped.removePrefix("- ").trim()
                stripped.startsWith("* ") -> "• " + stripped.removePrefix("* ").trim()
                else -> stripped
            }
            if (isHeading) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)) {
                    append(formatted.replace("**", ""))
                }
            } else {
                // Parse inline **bold** segments cleanly without leaving stray '*'
                var pos = 0
                val boldRe = Regex("\\*\\*(.+?)\\*\\*")
                for (m in boldRe.findAll(formatted)) {
                    if (m.range.first > pos) {
                        withStyle(SpanStyle(color = mutedColor)) {
                            append(formatted.substring(pos, m.range.first).replace("*", ""))
                        }
                    }
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)) {
                        append(m.groupValues[1])
                    }
                    pos = m.range.last + 1
                }
                if (pos < formatted.length) {
                    withStyle(SpanStyle(color = mutedColor)) {
                        append(formatted.substring(pos).replace("*", ""))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------ Multi-color Artwork Palette Cache
data class ArtworkColors(
    val primary: Color,
    val secondary: Color,
    val deep: Color,
)

object ArtworkPaletteCache {
    val NEUTRAL_DARK = ArtworkColors(
        primary = Color(0xFF0A0A10),
        secondary = Color(0xFF0A0A10),
        deep = Color(0xFF0A0A10),
    )

    private val cache = object : LinkedHashMap<String, ArtworkColors>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtworkColors>?): Boolean = size > 48
    }

    fun peek(thumbPath: String?): ArtworkColors? {
        if (thumbPath.isNullOrBlank()) return null
        return synchronized(cache) { cache[thumbPath] }
    }

    fun fallback(accent: Color, secondary: Color = accent): ArtworkColors =
        ArtworkColors(
            primary = accent,
            secondary = lerp(secondary, Color(0xFF6366F1), 0.25f),
            deep = lerp(accent, Color(0xFF0A0A10), 0.78f),
        )

    suspend fun extract(thumbPath: String?, accent: Color, secondary: Color = accent): ArtworkColors {
        if (thumbPath.isNullOrBlank()) return fallback(accent, secondary)
        synchronized(cache) { cache[thumbPath] }?.let { return it }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(thumbPath)
                if (!f.exists()) return@runCatching null
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                val bmp = BitmapFactory.decodeFile(f.absolutePath, opts) ?: return@runCatching null
                val stepX = (bmp.width / 18).coerceAtLeast(1)
                val stepY = (bmp.height / 18).coerceAtLeast(1)
                val hsv = FloatArray(3)
                val buckets = IntArray(12)
                val rSum = LongArray(12)
                val gSum = LongArray(12)
                val bSum = LongArray(12)
                val score = FloatArray(12)

                var y = 0
                while (y < bmp.height) {
                    var x = 0
                    while (x < bmp.width) {
                        val px = bmp.getPixel(x, y)
                        android.graphics.Color.colorToHSV(px, hsv)
                        val sat = hsv[1]
                        val v = hsv[2]
                        if (v in 0.18f..0.95f && sat >= 0.18f) {
                            val b = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                            val w = sat * 1.6f + (1f - abs(v - 0.56f))
                            buckets[b]++
                            score[b] += w
                            rSum[b] += android.graphics.Color.red(px)
                            gSum[b] += android.graphics.Color.green(px)
                            bSum[b] += android.graphics.Color.blue(px)
                        }
                        x += stepX
                    }
                    y += stepY
                }
                bmp.recycle()

                val ranked = (0 until 12).filter { buckets[it] > 0 }.sortedByDescending { score[it] }
                if (ranked.isEmpty()) return@runCatching null

                fun bucketColor(b: Int): Color {
                    val cnt = buckets[b].coerceAtLeast(1)
                    val c = android.graphics.Color.rgb((rSum[b] / cnt).toInt(), (gSum[b] / cnt).toInt(), (bSum[b] / cnt).toInt())
                    android.graphics.Color.colorToHSV(c, hsv)
                    hsv[1] = hsv[1].coerceIn(0.45f, 0.88f)
                    hsv[2] = hsv[2].coerceIn(0.42f, 0.80f)
                    return Color(android.graphics.Color.HSVToColor(hsv))
                }

                val c1 = bucketColor(ranked[0])
                val secondBucket = ranked.drop(1).firstOrNull { b ->
                    val diff = abs(b - ranked[0])
                    minOf(diff, 12 - diff) >= 2
                } ?: ranked.getOrNull(1)
                val c2 = if (secondBucket != null) {
                    bucketColor(secondBucket)
                } else {
                    // Harmonious hue shift (+38 deg) when artwork is monochrome
                    android.graphics.Color.colorToHSV(
                        android.graphics.Color.rgb((c1.red * 255).toInt(), (c1.green * 255).toInt(), (c1.blue * 255).toInt()),
                        hsv,
                    )
                    hsv[0] = (hsv[0] + 38f) % 360f
                    hsv[2] = (hsv[2] * 0.85f).coerceIn(0.32f, 0.72f)
                    Color(android.graphics.Color.HSVToColor(hsv))
                }
                val c3 = lerp(c1, Color(0xFF0A0A12), 0.72f)
                ArtworkColors(c1, c2, c3)
            }.getOrNull()
        } ?: fallback(accent, secondary)
        synchronized(cache) { cache[thumbPath] = extracted }
        return extracted
    }
}

// ------------------------------------------------------------ Real Audio Waveform Extractor (SoundCloud bars)
object WaveformRepo {
    const val BARS = 56
    private val mem = object : LinkedHashMap<String, List<Float>>(40, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Float>>?): Boolean = size > 48
    }

    fun placeholder(seedId: String, bars: Int = BARS): List<Float> {
        var h = seedId.hashCode().toLong() and 0xFFFFFFFFL
        if (h == 0L) h = 1337L
        return List(bars) { i ->
            h = (h * 1664525L + 1013904223L) and 0xFFFFFFFFL
            val rnd = (h and 0xFFFFL).toFloat() / 65535f
            val env = sin((i.toFloat() / bars) * PI).toFloat().coerceIn(0.28f, 1f)
            (0.22f + rnd * 0.68f * env).coerceIn(0.16f, 0.96f)
        }
    }

    suspend fun getWaveform(context: Context, item: MediaItem): List<Float> {
        synchronized(mem) { mem[item.id] }?.let { return it }
        val dir = File(context.filesDir, "waveforms").apply { mkdirs() }
        val cacheFile = File(dir, "${item.id}.json")
        val loaded = withContext(Dispatchers.IO) {
            if (cacheFile.exists() && cacheFile.length() > 16L) {
                runCatching {
                    val arr = JSONArray(cacheFile.readText(Charsets.UTF_8))
                    if (arr.length() >= 16) {
                        List(arr.length()) { idx -> arr.optDouble(idx, 0.3).toFloat().coerceIn(0.12f, 1f) }
                    } else null
                }.getOrNull()
            } else null
        }
        if (loaded != null) {
            synchronized(mem) { mem[item.id] = loaded }
            return loaded
        }
        val realPeaks = withContext(Dispatchers.IO) {
            extractRealPeaks(context, item.uriString, BARS)
        }
        val computed = realPeaks ?: placeholder(item.id, BARS)
        synchronized(mem) { mem[item.id] = computed }
        // Only persist genuine decoded audio peaks to disk (never permanently lock fallback bars!)
        if (realPeaks != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val arr = JSONArray()
                    realPeaks.forEach { arr.put(((it * 1000f).roundToInt()) / 1000.0) }
                    cacheFile.writeText(arr.toString(), Charsets.UTF_8)
                }
            }
        }
        return computed
    }

    private fun extractRealPeaks(context: Context, uriString: String, bars: Int): List<Float>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val path = uri.path ?: return null
                extractor.setDataSource(path)
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var trackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIdx = i
                    format = f
                    break
                }
            }
            if (trackIdx < 0 || format == null) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val durUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durUs <= 0L) return null
            extractor.selectTrack(trackIdx)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val peaks = FloatArray(bars)
            val info = MediaCodec.BufferInfo()
            // Sample ~1 burst at each bar's timestamp across the track for ultra-fast <250ms extraction!
            for (b in 0 until bars) {
                val targetUs = ((b.toDouble() + 0.5) / bars.toDouble() * durUs.toDouble()).toLong().coerceIn(0L, durUs)
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()
                var sumSq = 0.0
                var count = 0
                var packetsFed = 0
                var tries = 0
                while (tries < 32 && count < 2048) {
                    if (packetsFed < 6) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize > 0) {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime.coerceAtLeast(0L), 0)
                                    extractor.advance()
                                    packetsFed++
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    packetsFed = 99
                                }
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val sb = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val n = sb.remaining()
                                var k = 0
                                while (k < n) {
                                    val v = sb.get(k).toDouble() / 32768.0
                                    sumSq += v * v
                                    count++
                                    k += 2
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                            tries++
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            // Normal on first frame of OPUS/FLAC/M4A hardware decoders; do not consume a retry!
                        }
                        else -> tries++
                    }
                }
                peaks[b] = if (count > 0) sqrt(sumSq / count).toFloat() else 0.04f
            }
            val maxP = peaks.maxOrNull()?.coerceAtLeast(0.02f) ?: 1f
            peaks.map { p ->
                val norm = (p / maxP).coerceIn(0f, 1f).toDouble().pow(0.68).toFloat()
                (0.14f + norm * 0.86f).coerceIn(0.14f, 1f)
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}

// ------------------------------------------------------------ Pause-Aware Smooth Flow Phase Driver
/**
 * Advances smoothly at display refresh rate while [shouldAnimate] is true,
 * and freezes cleanly in place (no snap/jump!) when paused or off.
 */
@Composable
fun rememberFlowPhase(shouldAnimate: Boolean, speedRadPerSec: Float = 0.55f): Float {
    var phase by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) resumed = true
            else if (ev == Lifecycle.Event.ON_PAUSE) resumed = false
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(shouldAnimate, resumed, speedRadPerSec) {
        if (!shouldAnimate || !resumed) return@LaunchedEffect
        var lastNs = 0L
        while (isActive) {
            withFrameNanos { nowNs ->
                if (lastNs != 0L) {
                    val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
                    phase = (phase + dt * speedRadPerSec) % (2f * PI.toFloat() * 100f)
                }
                lastNs = nowNs
            }
        }
    }
    return phase
}

fun shouldRunFlow(flowMotion: String, isPlaying: Boolean, reducedMotion: Boolean): Boolean {
    if (reducedMotion || flowMotion == "off") return false
    return when (flowMotion) {
        "always" -> true
        else -> isPlaying // "playing" is DEFAULT: flows while playing, holds gently on pause!
    }
}

// ------------------------------------------------------------ Live Flowing Cover Mesh Background
@Composable
fun FlowingCoverBackground(
    colors: ArtworkColors,
    phase: Float,
    intensity: Float = 0.58f,
    baseColor: Color = Color(0xFF0A0A10),
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawRect(color = baseColor)
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val minDim = minOf(w, h)
        val maxDim = maxOf(w, h)

        val c1x = w * (0.28f + 0.24f * cos(phase * 0.9f))
        val c1y = h * (0.28f + 0.18f * sin(phase * 0.7f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.primary.copy(alpha = intensity), Color.Transparent),
                center = Offset(c1x, c1y),
                radius = maxDim * 0.78f,
            ),
            center = Offset(c1x, c1y),
            radius = maxDim * 0.78f,
        )

        val c2x = w * (0.74f + 0.22f * sin(phase * 0.8f + 1.4f))
        val c2y = h * (0.66f + 0.22f * cos(phase * 0.65f + 0.8f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.secondary.copy(alpha = intensity * 0.85f), Color.Transparent),
                center = Offset(c2x, c2y),
                radius = maxDim * 0.72f,
            ),
            center = Offset(c2x, c2y),
            radius = maxDim * 0.72f,
        )

        val c3x = w * (0.50f + 0.28f * cos(phase * 0.55f + 3.1f))
        val c3y = h * (0.48f + 0.20f * sin(phase * 0.50f + 2.2f))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.deep.copy(alpha = (intensity * 0.9f).coerceAtMost(0.85f)), Color.Transparent),
                center = Offset(c3x, c3y),
                radius = minDim * 0.95f,
            ),
            center = Offset(c3x, c3y),
            radius = minDim * 0.95f,
        )
    }
}

// ------------------------------------------------------------ GPU Live Animated Theme Backdrops
@Composable
fun AnimatedThemeBackdrop(
    palette: AppPalette,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (!palette.isAnimated) return
    val phase = rememberFlowPhase(shouldAnimate = !reducedMotion, speedRadPerSec = 0.65f)

    Canvas(modifier = modifier) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        drawRect(color = palette.bg)

        when (palette.animKind) {
            "starfall" -> {
                // Deep night gradient
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF050816), Color(0xFF0B132B), Color(0xFF070B18)),
                    ),
                )
                // 44 softly twinkling stars
                for (i in 0 until 44) {
                    val sx = ((i * 73 % 97) / 97f) * w
                    val sy = ((i * 41 % 89) / 89f) * h
                    val tw = 0.35f + 0.65f * ((sin(phase * (1.2f + (i % 5) * 0.35f) + i * 1.7f) + 1f) * 0.5f)
                    val r = (1.1f + (i % 3) * 0.65f).dp.toPx()
                    drawCircle(
                        color = if (i % 4 == 0) palette.accent.copy(alpha = tw * 0.85f) else Color.White.copy(alpha = tw * 0.72f),
                        radius = r,
                        center = Offset(sx, sy),
                    )
                }
                // 4 diagonal shooting stars with glowing trails
                for (m in 0 until 4) {
                    val cyc = ((phase * 0.24f + m * 0.27f) % 1.0f)
                    if (cyc < 0.42f) {
                        val prog = cyc / 0.42f
                        val startX = w * (0.25f + m * 0.22f)
                        val startY = h * (0.04f + (m % 2) * 0.16f)
                        val dx = -w * 0.55f
                        val dy = h * 0.36f
                        val hx = startX + dx * prog
                        val hy = startY + dy * prog
                        val tailFrac = (prog - 0.16f).coerceAtLeast(0f)
                        val tx = startX + dx * tailFrac
                        val ty = startY + dy * tailFrac
                        val a = sin(prog * PI).toFloat().coerceIn(0f, 1f) * 0.85f
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, palette.accent.copy(alpha = a), Color.White.copy(alpha = a)),
                                start = Offset(tx, ty),
                                end = Offset(hx, hy),
                            ),
                            start = Offset(tx, ty),
                            end = Offset(hx, hy),
                            strokeWidth = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawCircle(Color.White.copy(alpha = a), radius = 2.5.dp.toPx(), center = Offset(hx, hy))
                    }
                }
            }
            "aurora" -> {
                val c1 = Color(0xFF10B981)
                val c2 = Color(0xFF2DD4BF)
                val c3 = Color(0xFF8B5CF6)
                val x1 = w * (0.3f + 0.28f * sin(phase * 0.5f))
                val y1 = h * (0.22f + 0.10f * cos(phase * 0.4f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(c1.copy(alpha = 0.32f), Color.Transparent), Offset(x1, y1), h * 0.62f),
                    center = Offset(x1, y1),
                    radius = h * 0.62f,
                )
                val x2 = w * (0.72f + 0.24f * cos(phase * 0.45f + 1.2f))
                val y2 = h * (0.36f + 0.14f * sin(phase * 0.35f + 0.7f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(c3.copy(alpha = 0.28f), Color.Transparent), Offset(x2, y2), h * 0.58f),
                    center = Offset(x2, y2),
                    radius = h * 0.58f,
                )
                val x3 = w * (0.5f + 0.32f * sin(phase * 0.38f + 2.4f))
                val y3 = h * (0.68f + 0.12f * cos(phase * 0.32f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(c2.copy(alpha = 0.22f), Color.Transparent), Offset(x3, y3), h * 0.55f),
                    center = Offset(x3, y3),
                    radius = h * 0.55f,
                )
            }
            "synthwave" -> {
                val b1x = w * (0.22f + 0.25f * cos(phase * 0.55f))
                val b1y = h * (0.25f + 0.18f * sin(phase * 0.45f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0xFFE879F9).copy(alpha = 0.30f), Color.Transparent), Offset(b1x, b1y), h * 0.55f),
                    center = Offset(b1x, b1y),
                    radius = h * 0.55f,
                )
                val b2x = w * (0.80f + 0.22f * sin(phase * 0.48f + 1.6f))
                val b2y = h * (0.72f + 0.18f * cos(phase * 0.52f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0xFF38BDF8).copy(alpha = 0.28f), Color.Transparent), Offset(b2x, b2y), h * 0.52f),
                    center = Offset(b2x, b2y),
                    radius = h * 0.52f,
                )
            }
            "embers" -> {
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color(0xFF140B09), Color(0xFF1E0F0B), Color(0xFF2B120B))),
                )
                // Warm bottom hearth glow
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFEA580C).copy(alpha = 0.28f), Color.Transparent),
                        Offset(w * 0.5f, h * 1.02f),
                        h * 0.65f,
                    ),
                    center = Offset(w * 0.5f, h * 1.02f),
                    radius = h * 0.65f,
                )
                // 26 rising glowing fireflies / sparks
                for (i in 0 until 26) {
                    val speed = 0.09f + (i % 5) * 0.025f
                    val prog = ((phase * speed + i * 0.17f) % 1.0f)
                    val baseX = ((i * 59 % 97) / 97f) * w
                    val sway = sin(phase * 1.1f + i * 1.9f) * 22.dp.toPx()
                    val ey = h * (1.04f - prog * 1.08f)
                    val ex = baseX + sway
                    val a = sin(prog * PI).toFloat().coerceIn(0f, 1f) * 0.85f
                    val r = (1.6f + (i % 3) * 0.8f).dp.toPx()
                    val col = if (i % 3 == 0) Color(0xFFFDE047) else Color(0xFFFB923C)
                    drawCircle(col.copy(alpha = a * 0.35f), radius = r * 2.8f, center = Offset(ex, ey))
                    drawCircle(col.copy(alpha = a), radius = r, center = Offset(ex, ey))
                }
            }
            "deep_ocean" -> {
                val x1 = w * (0.25f + 0.25f * sin(phase * 0.42f))
                val y1 = h * (0.18f + 0.15f * cos(phase * 0.36f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0xFF22D3EE).copy(alpha = 0.24f), Color.Transparent), Offset(x1, y1), h * 0.58f),
                    center = Offset(x1, y1),
                    radius = h * 0.58f,
                )
                val x2 = w * (0.75f + 0.22f * cos(phase * 0.35f + 2.0f))
                val y2 = h * (0.65f + 0.18f * sin(phase * 0.30f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0xFF0284C7).copy(alpha = 0.28f), Color.Transparent), Offset(x2, y2), h * 0.62f),
                    center = Offset(x2, y2),
                    radius = h * 0.62f,
                )
            }
        }
    }
}

// ------------------------------------------------------------ Customizable Seekbar (4 Styles!)
@Composable
fun CustomSeekBar(
    style: String,
    fraction: Float,
    accent: Color,
    waveform: List<Float> = emptyList(),
    isPlaying: Boolean = false,
    reducedMotion: Boolean = false,
    inactiveColor: Color = Color.White.copy(alpha = 0.22f),
    trackHeight: Dp = 6.dp,
    thumbRadius: Dp = 8.dp,
    modifier: Modifier = Modifier,
    onScrub: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
) {
    if (style == "sleek" || (style != "waveform" && style != "squiggly" && style != "slim")) {
        SleekSeekBar(
            fraction = fraction,
            accent = accent,
            inactiveColor = inactiveColor,
            trackHeight = trackHeight,
            thumbRadius = thumbRadius,
            modifier = if (trackHeight < 6.dp) modifier.height(22.dp) else modifier,
            onScrub = onScrub,
            onScrubFinished = onScrubFinished,
        )
        return
    }

    val uiShape = LocalUiShape.current
    var dragging by remember { mutableStateOf(false) }
    var liveFraction by remember { mutableFloatStateOf(fraction) }
    val displayFraction = (if (dragging) liveFraction else fraction).coerceIn(0f, 1f)
    val curOnScrub by rememberUpdatedState(onScrub)
    val curOnFinished by rememberUpdatedState(onScrubFinished)
    val activeLight = remember(accent) { lerp(accent, Color.White, 0.28f) }
    val squigPhase = rememberFlowPhase(
        shouldAnimate = style == "squiggly" && isPlaying && !reducedMotion,
        speedRadPerSec = 5.0f,
    )
    val squigAmp by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(260),
        label = "squigAmp",
    )
    val slimH by animateDpAsState(
        targetValue = if (dragging) (trackHeight + 3.dp) else trackHeight.coerceAtMost(5.dp),
        animationSpec = tween(140),
        label = "slimH",
    )

    val boxH = when (style) {
        "waveform" -> if (trackHeight >= 6.dp) 40.dp else 26.dp
        "squiggly" -> if (trackHeight >= 6.dp) 32.dp else 22.dp
        else -> if (trackHeight >= 6.dp) 28.dp else 20.dp
    }

    Box(
        modifier = modifier
            .height(boxH)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val f = (offset.x / w).coerceIn(0f, 1f)
                    liveFraction = f
                    curOnScrub(f)
                    curOnFinished(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val f = (offset.x / w).coerceIn(0f, 1f)
                        liveFraction = f
                        curOnScrub(f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val f = (change.position.x / w).coerceIn(0f, 1f)
                        liveFraction = f
                        curOnScrub(f)
                    },
                    onDragEnd = {
                        dragging = false
                        curOnFinished(liveFraction)
                    },
                    onDragCancel = {
                        dragging = false
                        curOnFinished(liveFraction)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val cy = h / 2f

            when (style) {
                "waveform" -> {
                    val bars = if (waveform.isNotEmpty()) waveform else WaveformRepo.placeholder("default", 48)
                    val n = bars.size.coerceAtLeast(16)
                    val gapPx = (w / n) * 0.34f
                    val barW = ((w - gapPx * (n - 1)) / n).coerceAtLeast(2f)
                    val maxBarH = h * 0.88f
                    val splitX = w * displayFraction
                    for (i in 0 until n) {
                        val bx = i * (barW + gapPx)
                        val amp = bars[i].coerceIn(0.14f, 1f)
                        val bh = (amp * maxBarH).coerceAtLeast(3.dp.toPx())
                        val top = cy - bh / 2f
                        val played = bx + barW * 0.5f <= splitX
                        val isCursor = abs((bx + barW * 0.5f) - splitX) <= (barW + gapPx) * 0.7f
                        val col = when {
                            isCursor && dragging -> Color.White
                            played -> accent
                            else -> inactiveColor
                        }
                        drawRoundRect(
                            color = col,
                            topLeft = Offset(bx, top),
                            size = Size(barW, bh),
                            cornerRadius = if (uiShape.isSquare) CornerRadius.Zero else CornerRadius(barW / 2f, barW / 2f),
                        )
                    }
                    if (dragging) {
                        drawLine(
                            color = Color.White,
                            start = Offset(splitX, 2f),
                            end = Offset(splitX, h - 2f),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
                "squiggly" -> {
                    val rPx = (thumbRadius * 0.85f).toPx()
                    val startX = rPx
                    val endX = (w - rPx).coerceAtLeast(startX + 1f)
                    val thumbX = startX + (endX - startX) * displayFraction
                    val strokePx = (trackHeight * 0.55f).toPx().coerceIn(2.5f, 5.5f)
                    // Inactive straight track right of thumb
                    if (endX - thumbX > 1f) {
                        drawLine(
                            color = inactiveColor,
                            start = Offset(thumbX, cy),
                            end = Offset(endX, cy),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                    // Active squiggly wave left of thumb
                    if (thumbX - startX > 2f) {
                        val wavePath = Path()
                        val waveLen = 22.dp.toPx()
                        val ampPx = (4.2.dp.toPx()) * squigAmp
                        var x = startX
                        var first = true
                        while (x <= thumbX) {
                            val wy = cy + sin((x / waveLen) * 2f * PI.toFloat() - squigPhase) * ampPx
                            if (first) {
                                wavePath.moveTo(x, wy)
                                first = false
                            } else {
                                wavePath.lineTo(x, wy)
                            }
                            x += 3f
                        }
                        drawPath(
                            path = wavePath,
                            color = accent,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                    // Crisp vertical capsule thumb (Android 13+ style)
                    val pillH = (if (dragging) 18.dp else 14.dp).toPx()
                    val pillW = 4.5.dp.toPx()
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(thumbX - pillW / 2f, cy - pillH / 2f),
                        size = Size(pillW, pillH),
                        cornerRadius = if (uiShape.isSquare) CornerRadius.Zero else CornerRadius(pillW / 2f, pillW / 2f),
                    )
                }
                "slim" -> {
                    val hPx = slimH.toPx()
                    val corner = if (uiShape.isSquare) CornerRadius.Zero else CornerRadius(hPx / 2f, hPx / 2f)
                    drawRoundRect(
                        color = inactiveColor,
                        topLeft = Offset(0f, cy - hPx / 2f),
                        size = Size(w, hPx),
                        cornerRadius = corner,
                    )
                    val aw = (w * displayFraction).coerceAtLeast(0f)
                    if (aw > 1f) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(listOf(accent, activeLight), 0f, aw.coerceAtLeast(1f)),
                            topLeft = Offset(0f, cy - hPx / 2f),
                            size = Size(aw, hPx),
                            cornerRadius = corner,
                        )
                    }
                    if (dragging) {
                        val tr = (thumbRadius * 0.8f).toPx()
                        drawCircle(Color.White, radius = tr, center = Offset(aw.coerceIn(tr, w - tr), cy))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------ Interactive Draggable Library Scrollbar (v3.5.1)
@Composable
fun LibraryFastScrollbar(
    totalCount: Int,
    firstVisibleIndex: () -> Int,
    visibleCount: () -> Int,
    isScrolling: () -> Boolean,
    accent: Color,
    cardColor: Color,
    textColor: Color,
    firstVisibleOffsetPx: () -> Int = { 0 },
    avgItemHeightPx: () -> Int = { 1 },
    labelAt: (Int) -> String = { "${it + 1}" },
    onScrollToIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiShape = LocalUiShape.current
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(false) }
    val curScrolling by remember { derivedStateOf { isScrolling() } }
    val curFirst by remember { derivedStateOf { firstVisibleIndex() } }
    val curVisible by remember { derivedStateOf { visibleCount().coerceAtLeast(1) } }
    val curFirstOffset by remember { derivedStateOf { firstVisibleOffsetPx() } }
    val curAvgH by remember { derivedStateOf { avgItemHeightPx().coerceAtLeast(1) } }
    val curOnScroll by rememberUpdatedState(onScrollToIndex)

    // Hide completely when the list fits on screen (or barely overflows by 1 item)
    if (totalCount <= curVisible + 1) return

    LaunchedEffect(curScrolling, dragging) {
        if (curScrolling || dragging) {
            visible = true
        } else {
            delay(1100L)
            visible = false
        }
    }

    val barAlpha by animateFloatAsState(
        targetValue = if (visible || dragging) 1f else 0f,
        animationSpec = tween(220),
        label = "sbAlpha",
    )

    val maxStart = (totalCount - curVisible).coerceAtLeast(1)
    val smoothFirst = curFirst.toFloat() + (curFirstOffset.toFloat() / curAvgH.toFloat()).coerceIn(0f, 1f)
    val scrollFrac = if (dragging) dragFrac else (smoothFirst / maxStart.toFloat()).coerceIn(0f, 1f)
    val currentIdx = (scrollFrac * (totalCount - 1)).roundToInt().coerceIn(0, totalCount - 1)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(if (dragging) 24.dp else 18.dp)
            .alpha(barAlpha),
    ) {
        val trackH = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        val thumbH = ((curVisible.toFloat() / totalCount.toFloat()) * trackH)
            .coerceIn(with(density) { 40.dp.toPx() }, with(density) { 88.dp.toPx() })
        val usableH = (trackH - thumbH).coerceAtLeast(1f)
        val thumbY = scrollFrac * usableH

        // Clean right-edge drag target — ZERO background track line!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(totalCount, maxStart, usableH) {
                    detectVerticalDragGestures(
                        onDragStart = { off ->
                            dragging = true
                            val f = ((off.y - thumbH / 2f) / usableH).coerceIn(0f, 1f)
                            dragFrac = f
                            curOnScroll((f * maxStart).roundToInt().coerceIn(0, maxStart))
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val f = ((change.position.y - thumbH / 2f) / usableH).coerceIn(0f, 1f)
                            dragFrac = f
                            curOnScroll((f * maxStart).roundToInt().coerceIn(0, maxStart))
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    )
                },
        ) {
            // Sleek floating accent thumb pill only (respects Rounded vs Square retro mode!)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, thumbY.roundToInt()) }
                    .padding(end = 2.dp)
                    .width(if (dragging) 7.dp else 4.5.dp)
                    .height(with(density) { thumbH.toDp() })
                    .clip(if (uiShape.isSquare) RoundedCornerShape(0.dp) else CircleShape)
                    .background(if (dragging) accent else accent.copy(alpha = 0.86f)),
            )
        }

        // Single-line horizontal floating index/letter pill while dragging (unbounded width -> never wraps!)
        if (dragging) {
            val bubbleText = labelAt(currentIdx)
            if (bubbleText.isNotBlank()) {
                val bubbleY = thumbY.roundToInt().coerceIn(0, (trackH - with(density) { 36.dp.toPx() }).roundToInt().coerceAtLeast(0))
                Surface(
                    shape = RoundedCornerShape(uiShape.chip),
                    color = cardColor,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .wrapContentWidth(unbounded = true, align = Alignment.End)
                        .offset { IntOffset(-with(density) { 28.dp.roundToPx() }, bubbleY) },
                ) {
                    Text(
                        text = bubbleText,
                        color = textColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------ Fast Branded Launch Splash Overlay (synced with Library load)
@Composable
fun LaunchSplashOverlay(
    palette: AppPalette,
    iconId: String,
    reducedMotion: Boolean,
    libraryReady: Boolean,
    onFinished: () -> Unit,
) {
    val uiShape = LocalUiShape.current
    val curReady by rememberUpdatedState(libraryReady)
    val enterScale = remember { Animatable(if (reducedMotion) 1f else 0.72f) }
    val enterAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val exitProgress = remember { Animatable(0f) }
    var wavePhase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    wavePhase = (wavePhase + dt * 5.2f) % 62.8318f
                }
                last = now
            }
        }
    }

    LaunchedEffect(Unit) {
        val startMs = System.currentTimeMillis()
        if (!reducedMotion) {
            enterAlpha.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
            enterScale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
        }
        val minHold = if (reducedMotion) 180L else 440L
        val maxHold = 1200L
        while (true) {
            val elapsed = System.currentTimeMillis() - startMs
            if (elapsed >= maxHold || (elapsed >= minHold && curReady)) break
            delay(24L)
        }
        exitProgress.animateTo(1f, tween(if (reducedMotion) 130 else 230, easing = FastOutSlowInEasing))
        onFinished()
    }

    val iconRes = remember(iconId) {
        when (iconId) {
            "amoled" -> R.drawable.ic_preview_amoled
            "violet" -> R.drawable.ic_preview_violet
            "emerald" -> R.drawable.ic_preview_emerald
            "ocean" -> R.drawable.ic_preview_ocean
            "sunset" -> R.drawable.ic_preview_sunset
            "light" -> R.drawable.ic_preview_light
            else -> R.drawable.ic_preview_classic
        }
    }

    val ex = exitProgress.value
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = (1f - ex).coerceIn(0f, 1f)
                val sc = 1f + ex * (if (reducedMotion) 0f else 0.06f)
                scaleX = sc
                scaleY = sc
            }
            .background(palette.bg),
        contentAlignment = Alignment.Center,
    ) {
        // Subtle glowing accent aura behind logo
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.46f
            val pulse = if (reducedMotion) 1f else (0.94f + 0.08f * sin(wavePhase * 0.65f))
            val r = size.minDimension * 0.44f * pulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.accent.copy(alpha = if (palette.isLight) 0.16f else 0.24f),
                        palette.accentSecondary.copy(alpha = if (palette.isLight) 0.06f else 0.10f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                center = Offset(cx, cy),
                radius = r,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer {
                alpha = enterAlpha.value
                scaleX = enterScale.value
                scaleY = enterScale.value
            },
        ) {
            val badgeShape = RoundedCornerShape(if (uiShape.isSquare) 6.dp else 24.dp)
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .shadow(18.dp, badgeShape, ambientColor = palette.accent, spotColor = palette.accent)
                    .clip(badgeShape)
                    .background(palette.card),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(iconRes),
                    contentDescription = "SaveNook",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "SaveNook",
                color = palette.textPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp,
            )
            Spacer(Modifier.height(16.dp))
            // Sleek 5-bar loading wave
            Canvas(modifier = Modifier.width(56.dp).height(18.dp)) {
                val n = 5
                val gap = 5.dp.toPx()
                val bw = ((size.width - gap * (n - 1)) / n).coerceAtLeast(3f)
                val cr = if (uiShape.isSquare) 0f else bw / 2f
                for (i in 0 until n) {
                    val v = if (reducedMotion) {
                        0.45f + (if (i == 2) 0.35f else 0.12f)
                    } else {
                        0.28f + 0.72f * ((sin(wavePhase + i * 0.95f) + 1f) * 0.5f)
                    }
                    val bh = (size.height * v).coerceAtLeast(4f)
                    val x = i * (bw + gap)
                    val y = (size.height - bh) / 2f
                    drawRoundRect(
                        color = lerp(palette.accent, palette.accentSecondary, i / (n - 1f)),
                        topLeft = Offset(x, y),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(cr, cr),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------ Mini Animated Equalizer Bars (for active track in Up Next)
@Composable
fun AnimatedEqualizerBars(
    isPlaying: Boolean,
    color: Color,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier.size(18.dp),
) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying, reducedMotion) {
        if (!isPlaying || reducedMotion) return@LaunchedEffect
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phase = (phase + dt * 7.5f) % 62.8318f
                }
                last = now
            }
        }
    }
    Canvas(modifier = modifier) {
        val bars = 3
        val gap = size.width * 0.14f
        val bw = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(2f)
        val staticH = floatArrayOf(0.45f, 0.80f, 0.58f)
        for (i in 0 until bars) {
            val f = if (isPlaying && !reducedMotion) {
                0.24f + 0.76f * ((sin(phase + i * 2.1f) + 1f) * 0.5f)
            } else {
                staticH[i]
            }
            val bh = (size.height * f).coerceAtLeast(3f)
            val x = i * (bw + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - bh),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(bw / 2f, bw / 2f),
            )
        }
    }
}
