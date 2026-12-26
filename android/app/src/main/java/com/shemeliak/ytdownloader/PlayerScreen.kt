package com.shemeliak.ytdownloader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.io.File

private val PlayerRed = Color(0xFFE5383B)
private val SheetBg = Color(0xFF1A1A20)

internal fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    state: UiState,
    exoPlayer: ExoPlayer,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onStepQueue: (Int) -> Unit,
    onSelectQueueItem: (MediaItem) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleSubs: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onOpenExternal: (MediaItem) -> Unit,
    onShare: (MediaItem) -> Unit,
) {
    val item = state.currentPlayerItem ?: return
    val context = LocalContext.current
    val view = LocalView.current

    BackHandler { onClose() }

    // True edge-to-edge immersive mode without system bars blocking the video
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val window = activity?.window
        view.keepScreenOn = true
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            view.keepScreenOn = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var playlistOpen by remember { mutableStateOf(false) }
    var forcedLandscape by remember { mutableStateOf(false) }

    fun bumpInteraction() {
        controlsVisible = true
        interactionTick++
    }

    LaunchedEffect(controlsVisible, state.isPlaying, interactionTick, dragging, speedMenuOpen, playlistOpen) {
        if (controlsVisible && state.isPlaying && !dragging && !speedMenuOpen && !playlistOpen) {
            delay(2800L)
            controlsVisible = false
        }
    }

    val totalMs = state.durationMs.coerceAtLeast(1L)
    val currentFraction = if (dragging) {
        dragFraction
    } else {
        (state.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }
    val displayedPosSec = ((currentFraction * totalMs).toLong() / 1000L).coerceAtLeast(0L)
    val totalSec = (state.durationMs / 1000L).coerceAtLeast(item.durationSec)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                controlsVisible = !controlsVisible
                if (controlsVisible) interactionTick++
            }
    ) {
        if (item.kind == "video") {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        player = exoPlayer
                    }
                },
                update = { pv ->
                    if (pv.player !== exoPlayer) pv.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Audio ambient stage
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF1F1619), Color(0xFF101014), Color(0xFF0A0A0D))
                        )
                    )
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .clip(RoundedCornerShape(22.dp))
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
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = PlayerRed,
                            modifier = Modifier.size(72.dp),
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.channel.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = item.channel,
                        color = Color(0xFFB4B4C0),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Auto-hiding top & bottom HUD controls
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top gradient bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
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
                        Text(
                            text = meta,
                            color = Color(0xFFC2C2CC),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (item.kind == "video") {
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
                            Icon(
                                imageVector = Icons.Default.ScreenRotation,
                                contentDescription = I18n.tr(state.lang, "player_rotate"),
                                tint = Color.White,
                            )
                        }
                    }
                    IconButton(onClick = {
                        bumpInteraction()
                        onOpenExternal(item)
                    }) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = I18n.tr(state.lang, "open_ext"),
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = {
                        bumpInteraction()
                        onShare(item)
                    }) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = I18n.tr(state.lang, "share"),
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = {
                        bumpInteraction()
                        playlistOpen = true
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = I18n.tr(state.lang, "player_playlist"),
                            tint = Color.White,
                        )
                    }
                }

                // Bottom gradient controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Slider(
                        value = currentFraction,
                        onValueChange = { v ->
                            dragging = true
                            dragFraction = v
                            controlsVisible = true
                        },
                        onValueChangeFinished = {
                            val target = (dragFraction * totalMs).toLong()
                            dragging = false
                            onSeekTo(target)
                            bumpInteraction()
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = PlayerRed,
                            activeTrackColor = PlayerRed,
                            inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = MainViewModel.formatDuration(displayedPosSec),
                            color = Color(0xFFDADAE2),
                            fontSize = 12.sp,
                        )
                        Text(
                            text = MainViewModel.formatDuration(totalSec),
                            color = Color(0xFFDADAE2),
                            fontSize = 12.sp,
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        // Left transport controls
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                bumpInteraction()
                                onStepQueue(-1)
                            }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", tint = Color.White)
                            }
                            IconButton(onClick = {
                                bumpInteraction()
                                onSeekBy(-10_000L)
                            }) {
                                Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = Color.White)
                            }
                            Surface(
                                shape = CircleShape,
                                color = PlayerRed,
                                modifier = Modifier.size(48.dp),
                                onClick = {
                                    bumpInteraction()
                                    onTogglePlayPause()
                                }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                            IconButton(onClick = {
                                bumpInteraction()
                                onSeekBy(10_000L)
                            }) {
                                Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = Color.White)
                            }
                            IconButton(onClick = {
                                bumpInteraction()
                                onStepQueue(1)
                            }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White)
                            }
                        }

                        // Right pill actions: Speed, Subtitles, Auto-next
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.16f),
                                    onClick = {
                                        bumpInteraction()
                                        speedMenuOpen = true
                                    }
                                ) {
                                    val label = if (state.playbackSpeed == 1.0f) "1x" else "${state.playbackSpeed}x"
                                    Text(
                                        text = label,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                                                    color = if (state.playbackSpeed == sp) PlayerRed else Color.White,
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
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (state.subtitlesEnabled) PlayerRed else Color.White.copy(alpha = 0.16f),
                                    onClick = {
                                        bumpInteraction()
                                        onToggleSubs()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ClosedCaption,
                                        contentDescription = I18n.tr(state.lang, "player_subs"),
                                        tint = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp).size(18.dp),
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (state.autoNext) PlayerRed else Color.White.copy(alpha = 0.16f),
                                onClick = {
                                    bumpInteraction()
                                    onToggleAutoNext()
                                }
                            ) {
                                Text(
                                    text = I18n.tr(state.lang, "player_autonext"),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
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
                items(state.playerQueue, key = { it.id }) { qItem ->
                    val active = qItem.id == item.id
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) PlayerRed.copy(alpha = 0.22f) else Color(0xFF25252E),
                        onClick = {
                            playlistOpen = false
                            onSelectQueueItem(qItem)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (active && state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (active) PlayerRed else Color.White,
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
