package com.shemeliak.ytdownloader

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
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
    expandProgress: () -> Float = { 1f },
    onSheetDragStart: () -> Unit = {},
    onSheetDragDelta: (Float) -> Unit = {},
    onSheetDragEnd: (Float) -> Unit = {},
    onClose: () -> Unit,
    onEnterPip: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onStepQueue: (Int) -> Unit,
    onSelectQueueItem: (MediaItem) -> Unit,
    onSelectQueueWithList: (MediaItem, List<MediaItem>) -> Unit = { it, _ -> onSelectQueueItem(it) },
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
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
    onAdjustLyricsOffset: (Long) -> Unit = {},
    onOpenLyricsEditor: () -> Unit = {},
    onCloseLyricsEditor: () -> Unit = {},
    onSaveManualLyrics: (String) -> Unit = {},
    onToggleAudioFxEnabled: () -> Unit = {},
    onSelectAudioFxPreset: (String) -> Unit = {},
    onSetPitch: (Float) -> Unit = {},
    onSetReverb: (Int) -> Unit = {},
    onSelectEqPreset: (String) -> Unit = {},
    onSetEqBand: (Int, Int) -> Unit = { _, _ -> },
    onSetBassBoost: (Int) -> Unit = {},
    onSelectAudioTrack: (Int) -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    onTogglePlaylist: (String) -> Unit = {},
) {
    val item = state.currentPlayerItem ?: return
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val accent = palette.accent
    val uiShape = LocalUiShape.current
    val isAudio = item.kind == "audio"
    val curExpandProgress by rememberUpdatedState(expandProgress)
    val backEnabled by remember { derivedStateOf { curExpandProgress() > 0.25f } }
    val hideSystemBars by remember(isAudio, isInPipMode) {
        derivedStateOf { !isAudio && (isInPipMode || curExpandProgress() > 0.85f) }
    }
    val keepScreenLit by remember(isAudio, isInPipMode) {
        derivedStateOf { !isAudio && (isInPipMode || curExpandProgress() > 0.5f) }
    }

    val upNextScope = rememberCoroutineScope()
    val upNextAnim = remember { Animatable(0f) }
    val upNextVisible by remember { derivedStateOf { upNextAnim.value > 0.002f } }
    val upNextOpen by remember { derivedStateOf { upNextAnim.value > 0.5f } }
    var upNextTab by remember { mutableStateOf("queue") } // queue | all | fav | artist | shuffle
    var upNextShuffleSeed by remember { mutableIntStateOf(0) }
    val upNextTravelPx = with(density) { (LocalConfiguration.current.screenHeightDp.dp.toPx() * 0.62f).coerceAtLeast(320f) }
    val curUpNextEnabled by rememberUpdatedState(state.upNextDrawerEnabled && isAudio && !isInPipMode)

    LaunchedEffect(state.fullPlayerOpen, state.upNextDrawerEnabled, isAudio) {
        if (!state.fullPlayerOpen || !state.upNextDrawerEnabled || !isAudio) {
            if (upNextAnim.value > 0f) upNextAnim.snapTo(0f)
        }
    }

    fun animateUpNext(open: Boolean, initialVel: Float = 0f) {
        val target = if (open) 1f else 0f
        upNextScope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (state.reducedMotion) {
                upNextAnim.snapTo(target)
            } else {
                upNextAnim.animateTo(
                    targetValue = target,
                    initialVelocity = initialVel,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                )
            }
        }
    }

    BackHandler(enabled = backEnabled) {
        if (upNextOpen) animateUpNext(false) else onClose()
    }

    DisposableEffect(isAudio, hideSystemBars, keepScreenLit) {
        val activity = context.findActivity()
        val window = activity?.window
        view.keepScreenOn = keepScreenLit
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        if (hideSystemBars) {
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

    // Audio horizontal track-skip state + continuous vertical sheet drag callbacks
    var rawSwipeX by remember { mutableFloatStateOf(0f) }
    var isSwipeXDragging by remember { mutableStateOf(false) }
    val animSwipeX by animateFloatAsState(
        targetValue = rawSwipeX,
        animationSpec = if (isSwipeXDragging) snap() else spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "swipeX",
    )

    val curOnSheetDragStart by rememberUpdatedState(onSheetDragStart)
    val curOnSheetDragDelta by rememberUpdatedState(onSheetDragDelta)
    val curOnSheetDragEnd by rememberUpdatedState(onSheetDragEnd)
    val curOnStepQueue by rememberUpdatedState(onStepQueue)
    val curOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx().coerceAtLeast(480f) }

    // Multi-color Artwork Palette + pause-aware living cover flow
    // v3.5.0 fix (#10): start from synchronous cache peek or neutral dark (#0A0A10) so opening player NEVER flashes bright red!
    var targetArtwork by remember(item.id, item.thumbPath) {
        mutableStateOf(
            if (isAudio) ArtworkPaletteCache.peek(item.thumbPath) ?: ArtworkPaletteCache.NEUTRAL_DARK
            else ArtworkPaletteCache.NEUTRAL_DARK
        )
    }
    LaunchedEffect(item.id, item.thumbPath, isAudio, accent, palette.accentSecondary) {
        targetArtwork = if (isAudio) {
            ArtworkPaletteCache.extract(item.thumbPath, accent, palette.accentSecondary)
        } else {
            ArtworkPaletteCache.NEUTRAL_DARK
        }
    }
    val glowPrimary by animateColorAsState(targetValue = targetArtwork.primary, animationSpec = tween(550), label = "artP")
    val glowSecondary by animateColorAsState(targetValue = targetArtwork.secondary, animationSpec = tween(550), label = "artS")
    val glowDeep by animateColorAsState(targetValue = targetArtwork.deep, animationSpec = tween(550), label = "artD")
    val animArtwork = remember(glowPrimary, glowSecondary, glowDeep) {
        ArtworkColors(glowPrimary, glowSecondary, glowDeep)
    }
    val activeAudioLayout = if (isAudio && !isInPipMode) state.playerLayout else "classic"
    val flowPhase = rememberFlowPhase(
        shouldAnimate = isAudio && state.playerBgStyle == "flow" && shouldRunFlow(state.flowMotion, state.isPlaying, state.reducedMotion),
        speedRadPerSec = 0.55f,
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
    var volumeFraction by remember {
        mutableFloatStateOf(audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat())
    }
    var lastNonZeroVol by remember { mutableFloatStateOf(volumeFraction.coerceAtLeast(0.4f)) }
    var draggingVolume by remember { mutableStateOf(false) }

    LaunchedEffect(state.fullPlayerOpen, item.id) {
        if (!draggingVolume) {
            val cur = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
            volumeFraction = cur.coerceIn(0f, 1f)
            if (cur > 0.01f) lastNonZeroVol = cur
        }
    }

    DisposableEffect(context, audioMgr, maxVol) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (!draggingVolume) {
                    val cur = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
                    volumeFraction = cur.coerceIn(0f, 1f)
                    if (cur > 0.01f) lastNonZeroVol = cur
                }
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    val onVolumeScrub: (Float) -> Unit = { v ->
        draggingVolume = true
        volumeFraction = v
        if (v > 0.01f) lastNonZeroVol = v
        val idx = (v * maxVol).roundToInt().coerceIn(0, maxVol)
        audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
    }
    val onVolumeCommit: (Float) -> Unit = { v ->
        draggingVolume = false
        val idx = (v * maxVol).roundToInt().coerceIn(0, maxVol)
        audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
        val actual = idx.toFloat() / maxVol.toFloat()
        volumeFraction = actual
        if (actual > 0.01f) lastNonZeroVol = actual
    }
    val onToggleMute: () -> Unit = {
        if (volumeFraction > 0.01f) {
            lastNonZeroVol = volumeFraction
            volumeFraction = 0f
            audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        } else {
            val target = lastNonZeroVol.coerceIn(0.15f, 1f)
            val idx = (target * maxVol).roundToInt().coerceIn(1, maxVol)
            audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
            volumeFraction = idx.toFloat() / maxVol.toFloat()
        }
    }

    // v3.5.1 High-DPI Swipe Fix: scale ALL thresholds, clamps & fling velocities by density (dp -> px)!
    val swipeThresholdPx = with(density) { 54.dp.toPx() }
    val maxSwipePx = with(density) { 140.dp.toPx() }
    val flingVelPx = with(density) { 420.dp.toPx() }
    val minFlingDistPx = with(density) { 20.dp.toPx() }
    val axisSlopPx = with(density) { 8.dp.toPx() }
    val swipeFadeDivPx = with(density) { 260.dp.toPx() }

    // Static outer container: NEVER translates, and expandProgress is read ONLY in graphicsLayer (0 recompositions = locked 120fps!)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isAudio && !isInPipMode) {
                    Modifier.pointerInput(item.id) {
                        var axis = 0 // 0 = undecided, 1 = horizontal track skip, 2 = vertical sheet drag, 3 = Up Next drawer drag
                        var accumX = 0f
                        var accumY = 0f
                        val velocityTracker = VelocityTracker()
                        detectDragGestures(
                            onDragStart = {
                                axis = 0
                                accumX = 0f
                                accumY = 0f
                                rawSwipeX = 0f
                                isSwipeXDragging = false
                                velocityTracker.resetTracking()
                            },
                            onDrag = { change, dragAmount ->
                                if (change.isConsumed) return@detectDragGestures
                                accumX += dragAmount.x
                                accumY += dragAmount.y
                                if (axis == 0 && (abs(accumX) > axisSlopPx || abs(accumY) > axisSlopPx)) {
                                    if (abs(accumY) >= abs(accumX)) {
                                        if (curUpNextEnabled && (upNextAnim.value > 0.01f || accumY < 0f)) {
                                            axis = 3
                                            velocityTracker.resetTracking()
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                                            val nextVal = (upNextAnim.value - accumY / upNextTravelPx).coerceIn(0f, 1f)
                                            upNextScope.launch(start = CoroutineStart.UNDISPATCHED) { upNextAnim.snapTo(nextVal) }
                                            change.consume()
                                            return@detectDragGestures
                                        }
                                        axis = 2
                                        velocityTracker.resetTracking()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        curOnSheetDragStart()
                                        curOnSheetDragDelta(accumY)
                                        change.consume()
                                        return@detectDragGestures
                                    } else {
                                        axis = 1
                                        velocityTracker.resetTracking()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        isSwipeXDragging = true
                                        rawSwipeX = accumX.coerceIn(-maxSwipePx, maxSwipePx)
                                        change.consume()
                                        return@detectDragGestures
                                    }
                                }
                                when (axis) {
                                    1 -> {
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        isSwipeXDragging = true
                                        rawSwipeX = accumX.coerceIn(-maxSwipePx, maxSwipePx)
                                    }
                                    2 -> {
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        curOnSheetDragDelta(dragAmount.y)
                                    }
                                    3 -> {
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        val nextVal = (upNextAnim.value - dragAmount.y / upNextTravelPx).coerceIn(0f, 1f)
                                        upNextScope.launch(start = CoroutineStart.UNDISPATCHED) { upNextAnim.snapTo(nextVal) }
                                    }
                                }
                            },
                            onDragEnd = {
                                when (axis) {
                                    1 -> {
                                        val dx = accumX
                                        val velX = runCatching { velocityTracker.calculateVelocity().x }.getOrDefault(0f)
                                        isSwipeXDragging = false
                                        rawSwipeX = 0f
                                        val nextTrack = dx < -swipeThresholdPx || (velX < -flingVelPx && dx < -minFlingDistPx)
                                        val prevTrack = dx > swipeThresholdPx || (velX > flingVelPx && dx > minFlingDistPx)
                                        if (nextTrack) {
                                            curOnStepQueue(1)
                                        } else if (prevTrack) {
                                            curOnStepQueue(-1)
                                        }
                                    }
                                    2 -> {
                                        val velY = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
                                        curOnSheetDragEnd(velY)
                                    }
                                    3 -> {
                                        val velY = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
                                        val open = when {
                                            velY < -flingVelPx -> true
                                            velY > flingVelPx -> false
                                            else -> upNextAnim.value > 0.35f
                                        }
                                        animateUpNext(open, (-velY / upNextTravelPx).coerceIn(-6f, 6f))
                                    }
                                }
                                axis = 0
                            },
                            onDragCancel = {
                                if (axis == 1) {
                                    isSwipeXDragging = false
                                    rawSwipeX = 0f
                                } else if (axis == 2) {
                                    curOnSheetDragEnd(0f)
                                } else if (axis == 3) {
                                    animateUpNext(upNextAnim.value > 0.5f)
                                }
                                axis = 0
                            },
                        )
                    }
                } else Modifier
            )
    ) {
        // Smooth dimming backdrop behind the sliding player sheet (GPU layer only, 0 recompositions)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val pr = if (isInPipMode) 1f else curExpandProgress().coerceIn(0f, 1f)
                    alpha = (pr * 0.80f).coerceIn(0f, 0.80f)
                }
                .background(Color.Black)
        )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val pr = if (isInPipMode) 1f else curExpandProgress().coerceIn(0f, 1f)
                val inv = 1f - pr
                translationY = inv * screenHeightPx
                val sc = 0.94f + 0.06f * pr
                scaleX = sc
                scaleY = sc
                if (inv > 0.002f) {
                    val corner = (inv * 28f).dp
                    shape = RoundedCornerShape(topStart = corner, topEnd = corner)
                    clip = true
                }
            }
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
        } else if (activeAudioLayout == "immersive") {
            ImmersiveAudioPlayerLayout(
                item = item,
                state = state,
                palette = palette,
                animArtwork = animArtwork,
                flowPhase = flowPhase,
                animSwipeX = animSwipeX,
                currentFraction = currentFraction,
                displayedPosSec = displayedPosSec,
                totalSec = totalSec,
                volumeFraction = volumeFraction,
                onClose = onClose,
                onTogglePlayPause = onTogglePlayPause,
                onSeekScrub = { v -> draggingSeek = true; dragFraction = v },
                onSeekCommit = { v -> draggingSeek = false; onSeekTo((v * totalMs).toLong()) },
                onStepQueue = onStepQueue,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onSetSpeed = onSetSpeed,
                onToggleAutoNext = onToggleAutoNext,
                onToggleFavorite = onToggleFavorite,
                onTogglePlaylist = onTogglePlaylist,
                onOpenExternal = { onOpenExternal(item) },
                onShare = { onShare(item) },
                onOpenLyrics = { lyricsOpen = true; onLoadLyrics() },
                onOpenEq = { eqOpen = true },
                onOpenQueue = { if (state.upNextDrawerEnabled) animateUpNext(true) else playlistOpen = true },
                onSetSleep = onSetSleep,
                onSelectAudioTrack = onSelectAudioTrack,
                onVolumeScrub = onVolumeScrub,
                onVolumeCommit = onVolumeCommit,
                onToggleMute = onToggleMute,
            )
        } else {
            // Customizable Full-Screen Audio Background (flow | static | theme | dark)
            Box(modifier = Modifier.fillMaxSize()) {
                when (state.playerBgStyle) {
                    "dark" -> {
                        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0A0E)))
                    }
                    "theme" -> {
                        Box(modifier = Modifier.fillMaxSize().background(palette.bg))
                        if (palette.isAnimated) {
                            AnimatedThemeBackdrop(
                                palette = palette,
                                reducedMotion = state.reducedMotion,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (palette.isLight) {
                            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.54f)))
                        }
                    }
                    "static" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            glowPrimary.copy(alpha = 0.56f),
                                            glowSecondary.copy(alpha = 0.24f),
                                            Color(0xFF0E0E13),
                                            Color(0xFF09090D),
                                        )
                                    )
                                )
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(glowPrimary.copy(alpha = 0.36f), Color.Transparent),
                                    center = Offset(size.width / 2f, size.height * 0.36f),
                                    radius = size.minDimension * 0.72f,
                                ),
                                center = Offset(size.width / 2f, size.height * 0.36f),
                                radius = size.minDimension * 0.72f,
                            )
                        }
                    }
                    else -> {
                        // "flow" (default): living artwork mesh that flows on play & freezes in place on pause!
                        FlowingCoverBackground(
                            colors = animArtwork,
                            phase = flowPhase,
                            intensity = 0.62f,
                            baseColor = Color(0xFF0A0A10),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                when (activeAudioLayout) {
                    "deck" -> {
                        DeckAudioPlayerLayout(
                            item = item,
                            state = state,
                            palette = palette,
                            animArtwork = animArtwork,
                            animSwipeX = animSwipeX,
                            currentFraction = currentFraction,
                            displayedPosSec = displayedPosSec,
                            totalSec = totalSec,
                            volumeFraction = volumeFraction,
                            onClose = onClose,
                            onTogglePlayPause = onTogglePlayPause,
                            onSeekScrub = { v -> draggingSeek = true; dragFraction = v },
                            onSeekCommit = { v -> draggingSeek = false; onSeekTo((v * totalMs).toLong()) },
                            onStepQueue = onStepQueue,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onSetSpeed = onSetSpeed,
                            onToggleAutoNext = onToggleAutoNext,
                            onToggleFavorite = onToggleFavorite,
                            onTogglePlaylist = onTogglePlaylist,
                            onOpenExternal = { onOpenExternal(item) },
                            onShare = { onShare(item) },
                            onOpenLyrics = { lyricsOpen = true; onLoadLyrics() },
                            onOpenEq = { eqOpen = true },
                            onOpenQueue = { if (state.upNextDrawerEnabled) animateUpNext(true) else playlistOpen = true },
                            onSetSleep = onSetSleep,
                            onSelectAudioTrack = onSelectAudioTrack,
                            onVolumeScrub = onVolumeScrub,
                            onVolumeCommit = onVolumeCommit,
                            onToggleMute = onToggleMute,
                        )
                    }
                    "stream" -> {
                        StreamAudioPlayerLayout(
                            item = item,
                            state = state,
                            palette = palette,
                            animSwipeX = animSwipeX,
                            currentFraction = currentFraction,
                            displayedPosSec = displayedPosSec,
                            totalSec = totalSec,
                            volumeFraction = volumeFraction,
                            onClose = onClose,
                            onTogglePlayPause = onTogglePlayPause,
                            onSeekTo = onSeekTo,
                            onSeekScrub = { v -> draggingSeek = true; dragFraction = v },
                            onSeekCommit = { v -> draggingSeek = false; onSeekTo((v * totalMs).toLong()) },
                            onStepQueue = onStepQueue,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onSetSpeed = onSetSpeed,
                            onToggleAutoNext = onToggleAutoNext,
                            onToggleFavorite = onToggleFavorite,
                            onTogglePlaylist = onTogglePlaylist,
                            onOpenExternal = { onOpenExternal(item) },
                            onShare = { onShare(item) },
                            onLoadLyrics = onLoadLyrics,
                            onAdjustLyricsOffset = onAdjustLyricsOffset,
                            onOpenLyricsEditor = onOpenLyricsEditor,
                            onOpenEq = { eqOpen = true },
                            onOpenQueue = { if (state.upNextDrawerEnabled) animateUpNext(true) else playlistOpen = true },
                            onSetSleep = onSetSleep,
                            onSelectAudioTrack = onSelectAudioTrack,
                            onVolumeScrub = onVolumeScrub,
                            onVolumeCommit = onVolumeCommit,
                            onToggleMute = onToggleMute,
                        )
                    }
                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(item.id) {
                                    detectTapGestures(onTap = { curOnTogglePlayPause() })
                                }
                                .statusBarsPadding()
                                .displayCutoutPadding()
                                .navigationBarsPadding()
                                .padding(top = 74.dp, bottom = 268.dp, start = 28.dp, end = 28.dp)
                                .graphicsLayer {
                                    translationX = animSwipeX * 0.55f
                                    alpha = (1f - (abs(animSwipeX) / swipeFadeDivPx)).coerceIn(0.62f, 1f)
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            val classicArtCorner = if (uiShape.isSquare) 2.dp else 24.dp
                            PlayerCoverArtwork(
                                thumbPath = item.thumbPath,
                                title = item.title,
                                coverStyle = state.coverStyle,
                                isPlaying = state.isPlaying,
                                reducedMotion = state.reducedMotion,
                                accent = accent,
                                glowColor = glowPrimary,
                                standardCorner = classicArtCorner,
                                modifier = Modifier.size(if (state.coverStyle == "borderless") 268.dp else 236.dp),
                            )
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

        // HUD (shown in Classic audio layout or Video mode; hidden in PiP and custom Deck/Stream/Immersive audio skins)
        AnimatedVisibility(
            visible = ((isAudio && activeAudioLayout == "classic") || (!isAudio && controlsVisible)) && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top bar lowered safely below camera cutout & status bar (+ visual drag handle in audio mode)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.76f), Color.Transparent)))
                        .statusBarsPadding()
                        .displayCutoutPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (isAudio) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp, bottom = 2.dp)
                                .width(38.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.34f))
                        )
                    }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = if (isAudio) 2.dp else 8.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = if (isAudio) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(if (isAudio) 28.dp else 24.dp),
                        )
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
                    IconButton(onClick = {
                        bumpInteraction()
                        if (isAudio && state.upNextDrawerEnabled) animateUpNext(true) else playlistOpen = true
                    }) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = I18n.tr(state.lang, "player_playlist"), tint = Color.White)
                    }
                }
                }

                // Bottom controls: Sleek SeekBar + Row 1 (higher & bigger transport) + Row 2 (compact secondary) + Volume Slider
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    CustomSeekBar(
                        style = state.seekbarStyle,
                        fraction = currentFraction,
                        accent = accent,
                        waveform = state.currentWaveform,
                        isPlaying = state.isPlaying,
                        reducedMotion = state.reducedMotion,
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

                    if (isAudio) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    if (volumeFraction > 0.01f) {
                                        lastNonZeroVol = volumeFraction
                                        volumeFraction = 0f
                                        audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                                    } else {
                                        val target = lastNonZeroVol.coerceIn(0.15f, 1f)
                                        val idx = (target * maxVol).roundToInt().coerceIn(1, maxVol)
                                        audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                                        volumeFraction = idx.toFloat() / maxVol.toFloat()
                                    }
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = if (volumeFraction <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeDown,
                                    contentDescription = "Mute",
                                    tint = if (volumeFraction <= 0.01f) accent else Color(0xFFD0D0DC),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            SleekSeekBar(
                                fraction = volumeFraction,
                                accent = accent,
                                inactiveColor = Color.White.copy(alpha = 0.20f),
                                trackHeight = 4.5.dp,
                                thumbRadius = 6.5.dp,
                                modifier = Modifier.weight(1f).height(28.dp),
                                onScrub = { v ->
                                    draggingVolume = true
                                    volumeFraction = v
                                    if (v > 0.01f) lastNonZeroVol = v
                                    val idx = (v * maxVol).roundToInt().coerceIn(0, maxVol)
                                    audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                                },
                                onScrubFinished = { v ->
                                    draggingVolume = false
                                    val idx = (v * maxVol).roundToInt().coerceIn(0, maxVol)
                                    audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                                    val actual = idx.toFloat() / maxVol.toFloat()
                                    volumeFraction = actual
                                    if (actual > 0.01f) lastNonZeroVol = actual
                                },
                            )
                            IconButton(
                                onClick = {
                                    val nextIdx = (audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC) + 1).coerceAtMost(maxVol)
                                    audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, nextIdx, 0)
                                    val nextFrac = nextIdx.toFloat() / maxVol.toFloat()
                                    volumeFraction = nextFrac
                                    if (nextFrac > 0.01f) lastNonZeroVol = nextFrac
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Volume up",
                                    tint = Color(0xFFD0D0DC),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Text(
                                text = "${(volumeFraction * 100f).roundToInt()}%",
                                color = Color(0xFFA8A8B6),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(36.dp),
                            )
                        }
                        if (state.upNextDrawerEnabled) {
                            Spacer(Modifier.height(30.dp))
                        }
                    }
                }
            }
        }

        // Sleek bottom "Up Next" handle pill for Classic / Deck / Immersive layouts (Stream already has its own integrated bar!)
        if (isAudio && !isInPipMode && state.upNextDrawerEnabled && activeAudioLayout != "stream" && !upNextOpen) {
            val nextItem = remember(state.playerQueue, item.id) {
                if (state.playerQueue.size <= 1) null
                else {
                    val idx = state.playerQueue.indexOfFirst { it.id == item.id }
                    if (idx >= 0) state.playerQueue[(idx + 1) % state.playerQueue.size] else state.playerQueue.firstOrNull()
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 4.dp)
                    .graphicsLayer { alpha = (1f - upNextAnim.value * 2.5f).coerceIn(0f, 1f) }
                    .clip(RoundedCornerShape(if (uiShape.isSquare) 2.dp else 12.dp))
                    .clickable { animateUpNext(true) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(32.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.36f)),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = nextItem?.title ?: "${I18n.tr(state.lang, "player_playlist")} (${state.playerQueue.size})",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Interactive 1:1 Swipe-Up "Up Next" Drawer (YT Music style — works in ALL 4 player layouts!)
        if (isAudio && !isInPipMode && state.upNextDrawerEnabled && upNextVisible) {
            val p = upNextAnim.value.coerceIn(0f, 1f)
            val drawerBg = if (state.glassMode) Color(0xE00F0F16) else Color(0xF80D0D13)
            val drawerList = remember(
                upNextTab,
                upNextShuffleSeed,
                state.playerQueue,
                state.allAudioItems,
                item.id,
                item.channel,
            ) {
                val pool = state.allAudioItems.ifEmpty { state.playerQueue }
                when (upNextTab) {
                    "all" -> pool
                    "fav" -> pool.filter { it.favorite }
                    "artist" -> if (item.channel.isNotBlank()) pool.filter { it.channel.equals(item.channel, ignoreCase = true) } else pool
                    "shuffle" -> {
                        val rest = pool.filter { it.id != item.id }.shuffled(java.util.Random(upNextShuffleSeed.toLong() + 17L))
                        listOf(item) + rest
                    }
                    else -> state.playerQueue.ifEmpty { pool }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = p }
                    .background(Color.Black.copy(alpha = 0.62f * p)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = (1f - p) * screenHeightPx * 0.42f
                        },
                ) {
                    // Compact Top Player Header (just like YouTube Music — drag down here to close drawer 1:1!)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        glowPrimary.copy(alpha = 0.50f),
                                        glowDeep.copy(alpha = 0.88f),
                                        Color(0xF60B0B10),
                                    )
                                )
                            )
                            .pointerInput("upNextTopDrag") {
                                val vt = VelocityTracker()
                                detectVerticalDragGestures(
                                    onDragStart = { vt.resetTracking() },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        vt.addPosition(change.uptimeMillis, change.position)
                                        val nextVal = (upNextAnim.value - dragAmount / upNextTravelPx).coerceIn(0f, 1f)
                                        upNextScope.launch(start = CoroutineStart.UNDISPATCHED) { upNextAnim.snapTo(nextVal) }
                                    },
                                    onDragEnd = {
                                        val vy = runCatching { vt.calculateVelocity().y }.getOrDefault(0f)
                                        val stayOpen = when {
                                            vy > flingVelPx -> false
                                            vy < -flingVelPx -> true
                                            else -> upNextAnim.value > 0.55f
                                        }
                                        animateUpNext(stayOpen, (-vy / upNextTravelPx).coerceIn(-6f, 6f))
                                    },
                                    onDragCancel = { animateUpNext(upNextAnim.value > 0.55f) },
                                )
                            }
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Compact track identity row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                IconButton(onClick = { animateUpNext(false) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Collapse", tint = Color.White, modifier = Modifier.size(26.dp))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(if (uiShape.isSquare) 2.dp else 10.dp))
                                        .background(Color(0xFF1F1F28)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (!item.thumbPath.isNullOrBlank()) {
                                        AsyncImage(
                                            model = File(item.thumbPath),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.channel.isNotBlank()) {
                                        Text(
                                            text = item.channel,
                                            color = Color(0xFFC2C2D0),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                                    Icon(
                                        imageVector = if (item.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = null,
                                        tint = if (item.favorite) accent else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            // Compact seekbar + timestamps
                            CustomSeekBar(
                                style = state.seekbarStyle,
                                fraction = currentFraction,
                                accent = Color.White,
                                waveform = state.currentWaveform,
                                isPlaying = state.isPlaying,
                                reducedMotion = state.reducedMotion,
                                inactiveColor = Color.White.copy(alpha = 0.24f),
                                trackHeight = 4.dp,
                                thumbRadius = 6.dp,
                                modifier = Modifier.fillMaxWidth(),
                                onScrub = { v -> draggingSeek = true; dragFraction = v },
                                onScrubFinished = { v -> draggingSeek = false; onSeekTo((v * totalMs).toLong()) },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(MainViewModel.formatDuration(displayedPosSec), color = Color(0xFFB8B8C4), fontSize = 11.sp)
                                Text(MainViewModel.formatDuration(totalSec), color = Color(0xFFB8B8C4), fontSize = 11.sp)
                            }

                            Spacer(Modifier.height(6.dp))

                            // Full YT Music transport row right at the top!
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                IconButton(onClick = onToggleShuffle, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Default.Shuffle, contentDescription = null, tint = if (state.shuffle) accent else Color.White, modifier = Modifier.size(21.dp))
                                }
                                IconButton(onClick = { onStepQueue(-1) }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(30.dp))
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White,
                                    shadowElevation = 6.dp,
                                    modifier = Modifier.size(54.dp),
                                    onClick = onTogglePlayPause,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = "Play/Pause",
                                            tint = Color(0xFF0E0E14),
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                }
                                IconButton(onClick = { onStepQueue(1) }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(30.dp))
                                }
                                IconButton(onClick = onCycleRepeat, modifier = Modifier.size(38.dp)) {
                                    Icon(
                                        imageVector = if (state.repeatMode == "one") Icons.Default.RepeatOne else Icons.Default.Repeat,
                                        contentDescription = null,
                                        tint = if (state.repeatMode != "off") accent else Color.White,
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Rising Up Next Track Panel (~62% height)
                    val sheetTopCorner = if (uiShape.isSquare) 0.dp else 18.dp
                    Surface(
                        shape = RoundedCornerShape(topStart = sheetTopCorner, topEnd = sheetTopCorner),
                        color = drawerBg,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding(),
                        ) {
                            // Draggable sheet handle & title row
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pointerInput("upNextHandleDrag") {
                                        val vt = VelocityTracker()
                                        detectVerticalDragGestures(
                                            onDragStart = { vt.resetTracking() },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                vt.addPosition(change.uptimeMillis, change.position)
                                                val nextVal = (upNextAnim.value - dragAmount / upNextTravelPx).coerceIn(0f, 1f)
                                                upNextScope.launch(start = CoroutineStart.UNDISPATCHED) { upNextAnim.snapTo(nextVal) }
                                            },
                                            onDragEnd = {
                                                val vy = runCatching { vt.calculateVelocity().y }.getOrDefault(0f)
                                                val stayOpen = when {
                                                    vy > flingVelPx -> false
                                                    vy < -flingVelPx -> true
                                                    else -> upNextAnim.value > 0.55f
                                                }
                                                animateUpNext(stayOpen, (-vy / upNextTravelPx).coerceIn(-6f, 6f))
                                            },
                                            onDragCancel = { animateUpNext(upNextAnim.value > 0.55f) },
                                        )
                                    }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .width(36.dp)
                                        .height(3.5.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.28f)),
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${I18n.tr(state.lang, "player_playlist")} · ${drawerList.size}",
                                        color = Color.White,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(uiShape.chip),
                                        color = Color.White.copy(alpha = 0.10f),
                                        onClick = {
                                            upNextTab = "shuffle"
                                            upNextShuffleSeed++
                                        },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(Icons.Default.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                            Text(I18n.tr(state.lang, "up_next_tab_shuffle"), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }

                            // Local filter chips row (Queue / All / Favorites / This artist / Shuffle)
                            val filterTabs = buildList {
                                add("queue" to "up_next_tab_queue")
                                add("all" to "up_next_tab_all")
                                add("fav" to "up_next_tab_fav")
                                if (item.channel.isNotBlank()) add("artist" to "up_next_tab_artist")
                                add("shuffle" to "up_next_tab_shuffle")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                filterTabs.forEach { (tabKey, trKey) ->
                                    val sel = upNextTab == tabKey
                                    Surface(
                                        shape = RoundedCornerShape(if (uiShape.isSquare) 2.dp else 18.dp),
                                        color = if (sel) Color.White else Color.White.copy(alpha = 0.10f),
                                        border = BorderStroke(1.dp, if (sel) Color.White else Color.White.copy(alpha = 0.14f)),
                                        onClick = {
                                            upNextTab = tabKey
                                            if (tabKey == "shuffle") upNextShuffleSeed++
                                        },
                                    ) {
                                        Text(
                                            text = I18n.tr(state.lang, trKey),
                                            color = if (sel) Color(0xFF0E0E14) else Color.White.copy(alpha = 0.90f),
                                            fontSize = 12.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))

                            if (drawerList.isEmpty()) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text(I18n.tr(state.lang, "up_next_empty"), color = Color(0xFF9C9CAA), fontSize = 13.sp)
                                }
                            } else {
                                val listState = rememberLazyListState()
                                LazyColumn(
                                    state = listState,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                ) {
                                    itemsIndexed(drawerList, key = { idx, tr -> "${upNextTab}_${tr.id}_$idx" }) { idx, track ->
                                        val isCur = track.id == item.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(uiShape.chip))
                                                .background(if (isCur) accent.copy(alpha = 0.18f) else Color.Transparent)
                                                .clickable {
                                                    if (upNextTab == "queue") {
                                                        onSelectQueueItem(track)
                                                    } else {
                                                        onSelectQueueWithList(track, drawerList)
                                                    }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(RoundedCornerShape(uiShape.thumb))
                                                    .background(Color(0xFF1F1F28)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (!track.thumbPath.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = File(track.thumbPath),
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                } else {
                                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color(0xFF9C9CAA), modifier = Modifier.size(20.dp))
                                                }
                                                if (isCur) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .background(Color.Black.copy(alpha = 0.52f)),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        AnimatedEqualizerBars(
                                                            isPlaying = state.isPlaying,
                                                            color = Color.White,
                                                            reducedMotion = state.reducedMotion,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.width(11.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = track.title,
                                                    color = if (isCur) accent else Color.White,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                val meta = listOfNotNull(
                                                    track.channel.takeIf { it.isNotBlank() },
                                                    track.durationSec.takeIf { it > 0L }?.let { MainViewModel.formatDuration(it) },
                                                ).joinToString(" · ")
                                                if (meta.isNotBlank()) {
                                                    Text(
                                                        text = meta,
                                                        color = Color(0xFF9E9EAC),
                                                        fontSize = 11.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            if (upNextTab == "queue" && drawerList.size > 1) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (idx > 0) {
                                                        IconButton(
                                                            onClick = { onMoveQueueItem(idx, idx - 1) },
                                                            modifier = Modifier.size(28.dp),
                                                        ) {
                                                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = Color(0xFFA0A0B0), modifier = Modifier.size(18.dp))
                                                        }
                                                    }
                                                    if (idx < drawerList.lastIndex) {
                                                        IconButton(
                                                            onClick = { onMoveQueueItem(idx, idx + 1) },
                                                            modifier = Modifier.size(28.dp),
                                                        ) {
                                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = Color(0xFFA0A0B0), modifier = Modifier.size(18.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }

    // Interactive Synced Lyrics (#2 + #7 timing offset & manual offline editor!)
    if (lyricsOpen) {
        ModalBottomSheet(
            onDismissRequest = { lyricsOpen = false },
            containerColor = SheetBg,
            contentColor = Color.White,
        ) {
            Column(modifier = Modifier.fillMaxWidth().height(430.dp).padding(horizontal = 18.dp)) {
                val res = state.lyricsResult
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(I18n.tr(state.lang, "lyrics_btn"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(7.dp), color = Color(0xFF2A2A35), onClick = { onAdjustLyricsOffset(-500L) }) {
                            Text("-0.5s", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                        }
                        Text(
                            String.format(java.util.Locale.US, "%+.1fs", res.offsetMs / 1000.0),
                            color = Color(0xFFB8B8C8),
                            fontSize = 11.5.sp,
                        )
                        Surface(shape = RoundedCornerShape(7.dp), color = Color(0xFF2A2A35), onClick = { onAdjustLyricsOffset(500L) }) {
                            Text("+0.5s", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                        }
                        Surface(shape = RoundedCornerShape(7.dp), color = accent.copy(alpha = 0.25f), onClick = onOpenLyricsEditor) {
                            Text(I18n.tr(state.lang, "lyrics_edit"), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                when {
                    state.lyricsLoading -> Text(I18n.tr(state.lang, "lyrics_loading"), color = Color(0xFFA6A6B2))
                    res.lines.isNotEmpty() -> {
                        val effPos = (state.positionMs + res.offsetMs).coerceAtLeast(0L)
                        val activeIdx = res.lines.indexOfLast { it.timeMs <= effPos + 200L }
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
                                        .clickable { onSeekTo((line.timeMs - res.offsetMs).coerceAtLeast(0L)) },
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

    if (state.lyricsEditorOpen) {
        var draft by remember(item.id, state.lyricsResult.rawText) {
            mutableStateOf(state.lyricsResult.rawText.ifBlank { state.lyricsResult.plain })
        }
        AlertDialog(
            onDismissRequest = onCloseLyricsEditor,
            containerColor = SheetBg,
            title = { Text(I18n.tr(state.lang, "lyrics_edit_title"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text(I18n.tr(state.lang, "lyrics_edit_hint"), color = Color(0xFF8C8C9A), fontSize = 12.sp) },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = { onSaveManualLyrics(draft) },
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                ) { Text(I18n.tr(state.lang, "lyrics_save"), color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = onCloseLyricsEditor) {
                    Text(I18n.tr(state.lang, "del_cancel"), color = Color(0xFFA6A6B2))
                }
            },
        )
    }

    if (eqOpen) {
        ModalBottomSheet(
            onDismissRequest = { eqOpen = false },
            containerColor = SheetBg,
            contentColor = Color.White,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(I18n.tr(state.lang, "audio_fx_title"), fontWeight = FontWeight.Bold, fontSize = 16.5.sp)
                    Switch(
                        checked = state.audioFxEnabled,
                        onCheckedChange = { onToggleAudioFxEnabled() },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = accent),
                    )
                }

                // Live Audio FX Modes: Normal / Slowed+Reverb / Nightcore / 8D Space
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    listOf(
                        "normal" to "fx_normal",
                        "slowed" to "fx_slowed",
                        "nightcore" to "fx_nightcore",
                        "space8d" to "fx_8d",
                    ).forEach { (key, tk) ->
                        val sel = state.audioFxPreset == key && state.audioFxEnabled
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (sel) accent else Color(0xFF2B2B36),
                            onClick = { onSelectAudioFxPreset(key) },
                        ) {
                            Text(
                                text = I18n.tr(state.lang, tk),
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                // Pitch & Reverb sliders
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.tr(state.lang, "fx_pitch"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(82.dp))
                    Slider(
                        value = state.playbackPitch,
                        onValueChange = { onSetPitch(it) },
                        valueRange = 0.65f..1.45f,
                        enabled = state.audioFxEnabled,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.weight(1f),
                    )
                    Text(String.format(java.util.Locale.US, "%.2fx", state.playbackPitch), color = Color(0xFFD0D0DC), fontSize = 11.sp, modifier = Modifier.width(42.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.tr(state.lang, "fx_reverb"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(82.dp))
                    Slider(
                        value = state.reverbPct.toFloat(),
                        onValueChange = { onSetReverb(it.roundToInt()) },
                        valueRange = 0f..100f,
                        enabled = state.audioFxEnabled,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.weight(1f),
                    )
                    Text("${state.reverbPct}%", color = Color(0xFFD0D0DC), fontSize = 11.sp, modifier = Modifier.width(42.dp))
                }

                Text(I18n.tr(state.lang, "eq_title"), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFFD8D8E4))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    listOf("flat", "bass", "rock", "pop", "vocal", "night").forEach { p ->
                        val sel = state.eqPreset == p
                        Surface(shape = RoundedCornerShape(8.dp), color = if (sel) accent else Color(0xFF2B2B36), onClick = { onSelectEqPreset(p) }) {
                            Text(I18n.tr(state.lang, "eq_$p"), color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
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
                            enabled = state.audioFxEnabled,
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
                        enabled = state.audioFxEnabled,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.weight(1f),
                    )
                    Text("${state.bassBoost}%", color = Color(0xFFD0D0DC), fontSize = 11.sp, modifier = Modifier.width(38.dp))
                }
                Spacer(Modifier.height(10.dp))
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
