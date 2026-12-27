package com.shemeliak.ytdownloader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

private val SheetBg = Color(0xFF1A1A20)

internal fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/** Fast, cached vibrant dominant color extractor for Ambient Glow audio background. */
private object ArtworkGlowCache {
    private val cache = ConcurrentHashMap<String, Color>()

    suspend fun extract(thumbPath: String?, fallback: Color): Color {
        if (thumbPath.isNullOrBlank()) return fallback
        cache[thumbPath]?.let { return it }
        return withContext(Dispatchers.Default) {
            val res = runCatching {
                val f = File(thumbPath)
                if (!f.exists()) return@runCatching fallback
                val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                val bmp = BitmapFactory.decodeFile(f.absolutePath, opts) ?: return@runCatching fallback
                val w = bmp.width
                val h = bmp.height
                if (w <= 0 || h <= 0) {
                    bmp.recycle()
                    return@runCatching fallback
                }
                var bestColor = fallback
                var bestScore = -1f
                var rSum = 0L
                var gSum = 0L
                var bSum = 0L
                var count = 0
                val hsv = FloatArray(3)
                val stepX = maxOf(1, w / 16)
                val stepY = maxOf(1, h / 16)
                var y = 0
                while (y < h) {
                    var x = 0
                    while (x < w) {
                        val px = bmp.getPixel(x, y)
                        val r = (px shr 16) and 0xFF
                        val g = (px shr 8) and 0xFF
                        val b = px and 0xFF
                        rSum += r; gSum += g; bSum += b; count++
                        android.graphics.Color.RGBToHSV(r, g, b, hsv)
                        val sat = hsv[1]
                        val v = hsv[2]
                        // Prefer rich vibrant tones, skip near-black / near-white
                        if (v in 0.22f..0.92f && sat >= 0.22f) {
                            val score = sat * 1.4f + (1f - abs(v - 0.58f))
                            if (score > bestScore) {
                                bestScore = score
                                bestColor = Color(r, g, b)
                            }
                        }
                        x += stepX
                    }
                    y += stepY
                }
                bmp.recycle()
                if (bestScore > 0f) {
                    bestColor
                } else if (count > 0) {
                    Color((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
                } else {
                    fallback
                }
            }.getOrDefault(fallback)
            if (cache.size > 64) cache.clear()
            cache[thumbPath] = res
            res
        }
    }
}

/** Custom sleek rounded seek bar with glowing circular thumb and smooth drag expansion. */
@Composable
fun SleekSeekBar(
    fraction: Float,
    accent: Color,
    inactiveColor: Color = Color.White.copy(alpha = 0.22f),
    trackHeight: Dp = 6.dp,
    thumbRadius: Dp = 7.5.dp,
    modifier: Modifier = Modifier,
    onScrub: (Float) -> Unit,
    onScrubFinished: (Float) -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var liveFraction by remember { mutableFloatStateOf(fraction) }
    val curOnScrub by rememberUpdatedState(onScrub)
    val curOnFinished by rememberUpdatedState(onScrubFinished)
    val displayFraction = (if (dragging) liveFraction else fraction).coerceIn(0f, 1f)

    val animTrackH by animateDpAsState(
        targetValue = if (dragging) trackHeight + 2.5.dp else trackHeight,
        animationSpec = tween(140),
        label = "trackH",
    )
    val animThumbR by animateDpAsState(
        targetValue = if (dragging) thumbRadius + 3.dp else thumbRadius,
        animationSpec = tween(140),
        label = "thumbR",
    )

    val activeLight = remember(accent) {
        Color(
            red = (accent.red + 0.22f).coerceAtMost(1f),
            green = (accent.green + 0.16f).coerceAtMost(1f),
            blue = (accent.blue + 0.16f).coerceAtMost(1f),
            alpha = 1f,
        )
    }

    Box(
        modifier = modifier
            .height(34.dp)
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
            val cy = size.height / 2f
            val rPx = animThumbR.toPx()
            val hPx = animTrackH.toPx()
            val startX = rPx
            val endX = (size.width - rPx).coerceAtLeast(startX + 1f)
            val usableW = (endX - startX).coerceAtLeast(1f)
            val thumbX = startX + usableW * displayFraction
            val corner = CornerRadius(hPx / 2f, hPx / 2f)

            // Inactive background track
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(startX, cy - hPx / 2f),
                size = Size(usableW, hPx),
                cornerRadius = corner,
            )

            // Active gradient track
            val activeW = (thumbX - startX).coerceAtLeast(0f)
            if (activeW > 0.5f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(accent, activeLight),
                        startX = startX,
                        endX = thumbX.coerceAtLeast(startX + 1f),
                    ),
                    topLeft = Offset(startX, cy - hPx / 2f),
                    size = Size(activeW, hPx),
                    cornerRadius = corner,
                )
            }

            // Soft glow halo behind thumb
            drawCircle(
                color = accent.copy(alpha = if (dragging) 0.36f else 0.20f),
                radius = rPx * 1.75f,
                center = Offset(thumbX, cy),
            )
            // Outer accent ring
            drawCircle(
                color = accent,
                radius = rPx,
                center = Offset(thumbX, cy),
            )
            // Crisp white inner core
            drawCircle(
                color = Color.White,
                radius = rPx * 0.56f,
                center = Offset(thumbX, cy),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    state: UiState,
    player: Player?,
    palette: AppPalette,
    isInPipMode: Boolean,
    gesturesEnabled: Boolean,
    onClose: () -> Unit,
    onEnterPip: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onStepQueue: (Int) -> Unit,
    onSelectQueueItem: (MediaItem) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onTempSpeed: (Float) -> Unit,
    onToggleSubs: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onOpenExternal: (MediaItem) -> Unit,
    onShare: (MediaItem) -> Unit,
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onSetSleep: (Int, Boolean) -> Unit = { _, _ -> },
    onLoadLyrics: () -> Unit = {},
    onSelectEqPreset: (String) -> Unit = {},
    onSetEqBand: (Int, Int) -> Unit = { _, _ -> },
    onSetBassBoost: (Int) -> Unit = {},
    onSelectAudioTrack: (Int) -> Unit = {},
) {
    val item = state.currentPlayerItem ?: return
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val accent = palette.accent
    val isAudio = item.kind == "audio"

    BackHandler { onClose() }

    DisposableEffect(isAudio) {
        val activity = context.findActivity()
        val window = activity?.window
        view.keepScreenOn = !isAudio
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        if (!isAudio) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            view.keepScreenOn = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var draggingSeek by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var playlistOpen by remember { mutableStateOf(false) }
    var lyricsOpen by remember { mutableStateOf(false) }
    var eqOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }
    var trackMenuOpen by remember { mutableStateOf(false) }
    var forcedLandscape by remember { mutableStateOf(false) }

    // Audio swipe-to-skip animation state
    var rawSwipeX by remember { mutableFloatStateOf(0f) }
    val animSwipeX by animateFloatAsState(
        targetValue = rawSwipeX,
        animationSpec = tween(160),
        label = "swipeX",
    )

    // Dynamic ambient glow color extracted from artwork (#1)
    var targetGlow by remember { mutableStateOf(accent) }
    LaunchedEffect(item.id, item.thumbPath, accent) {
        targetGlow = if (isAudio) ArtworkGlowCache.extract(item.thumbPath, accent) else accent
    }
    val glowColor by animateColorAsState(
        targetValue = targetGlow,
        animationSpec = tween(550),
        label = "ambientGlow",
    )

    // Gesture HUD state
    var hudText by remember { mutableStateOf<String?>(null) }
    var hudTick by remember { mutableIntStateOf(0) }
    var hold2xActive by remember { mutableStateOf(false) }

    fun showHud(msg: String) {
        hudText = msg
        hudTick++
    }

    fun bumpInteraction() {
        controlsVisible = true
        interactionTick++
    }

    LaunchedEffect(isAudio) {
        if (isAudio) controlsVisible = true
    }

    LaunchedEffect(hudTick) {
        if (hudText != null && !hold2xActive) {
            delay(950L)
            hudText = null
        }
    }

    // Auto-hide controls ONLY in video mode (bugfix: audio controls stay visible!)
    LaunchedEffect(isAudio, controlsVisible, state.isPlaying, interactionTick, draggingSeek, speedMenuOpen, playlistOpen) {
        if (!isAudio && controlsVisible && state.isPlaying && !draggingSeek && !speedMenuOpen && !playlistOpen) {
            delay(2800L)
            controlsVisible = false
        }
    }

    val totalMs = state.durationMs.coerceAtLeast(1L)
    val currentFraction = if (draggingSeek) dragFraction else (state.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    val displayedPosSec = ((currentFraction * totalMs).toLong() / 1000L).coerceAtLeast(0L)
    val totalSec = (state.durationMs / 1000L).coerceAtLeast(item.durationSec)

    val audioMgr = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    val swipeThresholdPx = with(density) { 68.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0E))
            .pointerInput(gesturesEnabled, item.kind, isInPipMode, state.playbackSpeed) {
                if (isInPipMode || isAudio) return@pointerInput
                detectTapGestures(
                    onTap = {
                        controlsVisible = !controlsVisible
                        if (controlsVisible) interactionTick++
                    },
                    onDoubleTap = { offset ->
                        if (gesturesEnabled) {
                            if (offset.x < size.width * 0.4f) {
                                onSeekBy(-10_000L)
                                showHud("-10s")
                            } else if (offset.x > size.width * 0.6f) {
                                onSeekBy(10_000L)
                                showHud("+10s")
                            } else {
                                onTogglePlayPause()
                            }
                        } else {
                            onTogglePlayPause()
                        }
                    },
                    onPress = {
                        if (!gesturesEnabled) return@detectTapGestures
                        val pressed = tryAwaitRelease()
                        if (hold2xActive) {
                            hold2xActive = false
                            onTempSpeed(state.playbackSpeed)
                            hudText = null
                        }
                        pressed
                    },
                    onLongPress = {
                        if (gesturesEnabled) {
                            hold2xActive = true
                            onTempSpeed(2.0f)
                            hudText = I18n.tr(state.lang, "speed_2x_hud")
                        }
                    },
                )
            }
            .pointerInput(gesturesEnabled, item.kind, isInPipMode) {
                if (!gesturesEnabled || isAudio || isInPipMode) return@pointerInput
                var isLeft = true
                var startVal = 0.5f
                var accumPx = 0f
                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        isLeft = startOffset.x < size.width / 2f
                        accumPx = 0f
                        startVal = if (isLeft) {
                            val attr = context.findActivity()?.window?.attributes?.screenBrightness ?: -1f
                            if (attr in 0f..1f) attr else 0.5f
                        } else {
                            audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
                        }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        accumPx -= dragAmount
                        val delta = accumPx / (size.height * 0.65f)
                        val newVal = (startVal + delta).coerceIn(0.05f, 1.0f)
                        if (isLeft) {
                            val win = context.findActivity()?.window
                            if (win != null) {
                                val lp = win.attributes
                                lp.screenBrightness = newVal
                                win.attributes = lp
                            }
                            showHud(I18n.tr(state.lang, "brightness_hud", "v" to (newVal * 100f).roundToInt()))
                        } else {
                            val volIdx = (newVal * maxVol).roundToInt().coerceIn(0, maxVol)
                            audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, volIdx, 0)
                            showHud(I18n.tr(state.lang, "volume_hud", "v" to ((volIdx * 100f) / maxVol).roundToInt()))
                        }
                    },
                )
            }
    ) {
        if (!isAudio) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        this.player = player
                    }
                },
                update = { pv ->
                    if (pv.player !== player) pv.player = player
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Dynamic Ambient Glow Background (#1) + Audio center zone with swipe left/right & center tap play/pause
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                glowColor.copy(alpha = 0.52f),
                                glowColor.copy(alpha = 0.22f),
                                Color(0xFF0E0E13),
                                Color(0xFF09090D),
                            )
                        )
                    )
                    .pointerInput(item.id) {
                        detectTapGestures(
                            onTap = { onTogglePlayPause() },
                        )
                    }
                    .pointerInput(item.id) {
                        detectHorizontalDragGestures(
                            onDragStart = { rawSwipeX = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                rawSwipeX = (rawSwipeX + dragAmount).coerceIn(-220f, 220f)
                            },
                            onDragEnd = {
                                val dx = rawSwipeX
                                rawSwipeX = 0f
                                if (dx < -swipeThresholdPx) {
                                    onStepQueue(1)
                                } else if (dx > swipeThresholdPx) {
                                    onStepQueue(-1)
                                }
                            },
                            onDragCancel = { rawSwipeX = 0f },
                        )
                    }
            ) {
                // Soft radial halo centered behind artwork
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glowColor.copy(alpha = 0.34f), Color.Transparent),
                            center = Offset(size.width / 2f, size.height * 0.38f),
                            radius = size.minDimension * 0.72f,
                        ),
                        center = Offset(size.width / 2f, size.height * 0.38f),
                        radius = size.minDimension * 0.72f,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .navigationBarsPadding()
                        .padding(top = 64.dp, bottom = 220.dp, start = 28.dp, end = 28.dp)
                        .graphicsLayer {
                            translationX = animSwipeX * 0.55f
                            alpha = (1f - (abs(animSwipeX) / 480f)).coerceIn(0.62f, 1f)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(252.dp)
                            .shadow(22.dp, RoundedCornerShape(24.dp), ambientColor = glowColor, spotColor = glowColor)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF23232B)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item.thumbPath != null && File(item.thumbPath).exists()) {
                            AsyncImage(
                                model = File(item.thumbPath),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = accent, modifier = Modifier.size(78.dp))
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (item.channel.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = item.channel,
                            color = Color(0xFFC8C8D4),
                            fontSize = 14.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        // Gesture feedback pill (center/top)
        AnimatedVisibility(
            visible = hudText != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(if (hold2xActive) Alignment.TopCenter else Alignment.Center)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(top = if (hold2xActive) 62.dp else 0.dp),
        ) {
            Surface(shape = RoundedCornerShape(20.dp), color = Color.Black.copy(alpha = 0.72f)) {
                Text(
                    text = hudText ?: "",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        // HUD (always visible in audio mode; auto-hiding in video mode; hidden in PiP)
        AnimatedVisibility(
            visible = (isAudio || controlsVisible) && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top bar lowered safely below camera cutout & status bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.76f), Color.Transparent)))
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            item.channel.takeIf { it.isNotBlank() },
                            item.ext.takeIf { it.isNotBlank() },
                            item.resolution.takeIf { it.isNotBlank() },
                            MainViewModel.formatSize(item.sizeBytes),
                        ).joinToString(" · ")
                        Text(meta, color = Color(0xFFC2C2CC), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!isAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        IconButton(onClick = { onEnterPip() }) {
                            Icon(Icons.Default.PictureInPictureAlt, contentDescription = I18n.tr(state.lang, "pip_btn"), tint = Color.White)
                        }
                    }
                    if (!isAudio) {
                        IconButton(onClick = {
                            bumpInteraction()
                            val act = context.findActivity()
                            forcedLandscape = !forcedLandscape
                            act?.requestedOrientation = if (forcedLandscape) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                        }) {
                            Icon(Icons.Default.ScreenRotation, contentDescription = I18n.tr(state.lang, "player_rotate"), tint = Color.White)
                        }
                    }
                    IconButton(onClick = { bumpInteraction(); onOpenExternal(item) }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = I18n.tr(state.lang, "open_ext"), tint = Color.White)
                    }
                    IconButton(onClick = { bumpInteraction(); onShare(item) }) {
                        Icon(Icons.Default.Share, contentDescription = I18n.tr(state.lang, "share"), tint = Color.White)
                    }
                    IconButton(onClick = { bumpInteraction(); lyricsOpen = !lyricsOpen; if (lyricsOpen) onLoadLyrics() }) {
                        Icon(Icons.Default.Lyrics, contentDescription = I18n.tr(state.lang, "lyrics_btn"), tint = if (lyricsOpen) accent else Color.White)
                    }
                    IconButton(onClick = { bumpInteraction(); eqOpen = true }) {
                        Icon(Icons.Default.Equalizer, contentDescription = I18n.tr(state.lang, "eq_title"), tint = Color.White)
                    }
                    if (state.availableAudioTracks.size > 1) {
                        Box {
                            IconButton(onClick = { bumpInteraction(); trackMenuOpen = true }) {
                                Icon(Icons.Default.Audiotrack, contentDescription = I18n.tr(state.lang, "audio_track"), tint = Color.White)
                            }
                            DropdownMenu(expanded = trackMenuOpen, onDismissRequest = { trackMenuOpen = false }, containerColor = SheetBg) {
                                state.availableAudioTracks.forEach { (idx, lbl) ->
                                    DropdownMenuItem(text = { Text(lbl, color = Color.White) }, onClick = { trackMenuOpen = false; onSelectAudioTrack(idx) })
                                }
                            }
                        }
                    }
                    Box {
                        val slOn = state.sleepEndMs > 0L || state.sleepEndTrack
                        IconButton(onClick = { bumpInteraction(); sleepMenuOpen = true }) {
                            Icon(Icons.Default.Bedtime, contentDescription = I18n.tr(state.lang, "sleep_timer"), tint = if (slOn) accent else Color.White)
                        }
                        DropdownMenu(expanded = sleepMenuOpen, onDismissRequest = { sleepMenuOpen = false }, containerColor = SheetBg) {
                            DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_off"), color = Color.White) }, onClick = { sleepMenuOpen = false; onSetSleep(0, false) })
                            DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_end_track"), color = Color.White) }, onClick = { sleepMenuOpen = false; onSetSleep(0, true) })
                            listOf(15, 30, 45, 60).forEach { m ->
                                DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_min", "n" to m), color = Color.White) }, onClick = { sleepMenuOpen = false; onSetSleep(m, false) })
                            }
                        }
                    }
                    IconButton(onClick = { bumpInteraction(); playlistOpen = true }) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = I18n.tr(state.lang, "player_playlist"), tint = Color.White)
                    }
                }

                // Bottom controls: Sleek SeekBar + Row 1 (higher & bigger transport) + Row 2 (compact secondary)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    SleekSeekBar(
                        fraction = currentFraction,
                        accent = accent,
                        trackHeight = 7.dp,
                        thumbRadius = 8.5.dp,
                        modifier = Modifier.fillMaxWidth(),
                        onScrub = { v ->
                            draggingSeek = true
                            dragFraction = v
                            controlsVisible = true
                        },
                        onScrubFinished = { v ->
                            val target = (v * totalMs).toLong()
                            draggingSeek = false
                            onSeekTo(target)
                            bumpInteraction()
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(MainViewModel.formatDuration(displayedPosSec), color = Color(0xFFE0E0E8), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        Text(MainViewModel.formatDuration(totalSec), color = Color(0xFFA8A8B6), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }

                    Spacer(Modifier.height(12.dp))

                    // Primary transport row — higher & noticeably larger buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        IconButton(
                            onClick = { bumpInteraction(); onStepQueue(-1) },
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                        IconButton(
                            onClick = { bumpInteraction(); onSeekBy(-10_000L) },
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        Surface(
                            shape = CircleShape,
                            color = accent,
                            shadowElevation = 10.dp,
                            modifier = Modifier.size(66.dp),
                            onClick = { bumpInteraction(); onTogglePlayPause() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }
                        IconButton(
                            onClick = { bumpInteraction(); onSeekBy(10_000L) },
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        IconButton(
                            onClick = { bumpInteraction(); onStepQueue(1) },
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Secondary compact row — Shuffle, Repeat, Speed (single line), CC, Auto-next
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        IconButton(onClick = { bumpInteraction(); onToggleShuffle() }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Shuffle, contentDescription = I18n.tr(state.lang, "shuffle_tip"), tint = if (state.shuffle) accent else Color(0xFFD0D0DC), modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { bumpInteraction(); onCycleRepeat() }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = if (state.repeatMode == "one") Icons.Default.RepeatOne else Icons.Default.Repeat,
                                contentDescription = "Repeat",
                                tint = if (state.repeatMode != "off") accent else Color(0xFFD0D0DC),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Box {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                onClick = { bumpInteraction(); speedMenuOpen = true }
                            ) {
                                val label = if (state.playbackSpeed == 1.0f) "1x" else "${state.playbackSpeed}x"
                                Text(
                                    text = label,
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = speedMenuOpen,
                                onDismissRequest = { speedMenuOpen = false },
                                containerColor = SheetBg,
                            ) {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${sp}x",
                                                color = if (state.playbackSpeed == sp) accent else Color.White,
                                                fontWeight = if (state.playbackSpeed == sp) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            speedMenuOpen = false
                                            onSetSpeed(sp)
                                            bumpInteraction()
                                        }
                                    )
                                }
                            }
                        }
                        if (state.hasSubtitles) {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (state.subtitlesEnabled) accent else Color.White.copy(alpha = 0.14f),
                                onClick = { bumpInteraction(); onToggleSubs() }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ClosedCaption,
                                    contentDescription = I18n.tr(state.lang, "player_subs"),
                                    tint = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).size(18.dp),
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (state.autoNext) accent else Color.White.copy(alpha = 0.14f),
                            onClick = { bumpInteraction(); onToggleAutoNext() }
                        ) {
                            Text(
                                text = I18n.tr(state.lang, "player_autonext"),
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // Interactive Synced Lyrics (#2) with auto-scroll & tap-to-seek
    if (lyricsOpen) {
        ModalBottomSheet(
            onDismissRequest = { lyricsOpen = false },
            containerColor = SheetBg,
            contentColor = Color.White,
        ) {
            Column(modifier = Modifier.fillMaxWidth().height(400.dp).padding(horizontal = 18.dp)) {
                Text(I18n.tr(state.lang, "lyrics_btn"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                val res = state.lyricsResult
                when {
                    state.lyricsLoading -> Text(I18n.tr(state.lang, "lyrics_loading"), color = Color(0xFFA6A6B2))
                    res.lines.isNotEmpty() -> {
                        val activeIdx = res.lines.indexOfLast { it.timeMs <= state.positionMs + 200L }
                        val listState = rememberLazyListState()
                        LaunchedEffect(activeIdx) {
                            if (activeIdx >= 0) {
                                runCatching { listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0)) }
                            }
                        }
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(res.lines) { i, line ->
                                val active = i == activeIdx
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (active) accent.copy(alpha = 0.16f) else Color.Transparent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSeekTo(line.timeMs) },
                                ) {
                                    Text(
                                        text = line.text.ifBlank { "♪" },
                                        color = if (active) accent else Color(0xFFC8C8D4),
                                        fontSize = if (active) 17.5.sp else 14.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                    res.plain.isNotBlank() -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item { Text(res.plain, color = Color(0xFFDADAE2), fontSize = 14.5.sp, modifier = Modifier.padding(bottom = 24.dp)) }
                    }
                    else -> Text(I18n.tr(state.lang, "lyrics_not_found"), color = Color(0xFFA6A6B2))
                }
            }
        }
    }

    if (eqOpen) {
        ModalBottomSheet(
            onDismissRequest = { eqOpen = false },
            containerColor = SheetBg,
            contentColor = Color.White,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(I18n.tr(state.lang, "eq_title"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("flat", "bass", "rock", "pop", "vocal", "night").forEach { p ->
                        val sel = state.eqPreset == p
                        Surface(shape = RoundedCornerShape(8.dp), color = if (sel) accent else Color(0xFF2B2B36), onClick = { onSelectEqPreset(p) }) {
                            Text(I18n.tr(state.lang, "eq_$p"), color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                        }
                    }
                }
                val labels = listOf("60Hz", "230Hz", "910Hz", "3.6k", "14k")
                state.eqBands.forEachIndexed { idx, db ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(labels.getOrElse(idx) { "" }, color = Color(0xFFB4B4C0), fontSize = 11.sp, modifier = Modifier.width(44.dp))
                        Slider(
                            value = db.toFloat(),
                            onValueChange = { onSetEqBand(idx, it.roundToInt()) },
                            valueRange = -12f..12f,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                            modifier = Modifier.weight(1f),
                        )
                        Text("${db}dB", color = Color(0xFFD0D0DC), fontSize = 11.sp, modifier = Modifier.width(38.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.tr(state.lang, "eq_bass_boost"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(82.dp))
                    Slider(
                        value = state.bassBoost.toFloat(),
                        onValueChange = { onSetBassBoost(it.roundToInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.weight(1f),
                    )
                    Text("${state.bassBoost}%", color = Color(0xFFD0D0DC), fontSize = 11.sp, modifier = Modifier.width(38.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (playlistOpen) {
        ModalBottomSheet(
            onDismissRequest = { playlistOpen = false },
            containerColor = SheetBg,
            contentColor = Color.White,
        ) {
            Text(
                text = "${I18n.tr(state.lang, "player_playlist")} (${state.playerQueue.size})",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.height(340.dp),
            ) {
                itemsIndexed(state.playerQueue, key = { idx, qItem -> "${qItem.id}_$idx" }) { _, qItem ->
                    val active = qItem.id == item.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) accent.copy(alpha = 0.22f) else Color(0xFF25252E),
                        onClick = { playlistOpen = false; onSelectQueueItem(qItem) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (active && state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (active) accent else Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = qItem.title,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = listOfNotNull(
                                        qItem.channel.takeIf { it.isNotBlank() },
                                        MainViewModel.formatDuration(qItem.durationSec),
                                        qItem.ext,
                                    ).joinToString(" · "),
                                    color = Color(0xFFA6A6B2),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
