package com.shemeliak.ytdownloader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val MenuSheetBg = Color(0xFF1A1A20)

/**
 * Layout 1: DECK (AIMP-inspired)
 * Top: Queue menu on left; Favorite, EQ (Tune), Sleep (Alarm) on right.
 * Center: Framed dark card artwork -> [Bookmark] Title / Artist / Format [More].
 * Seekbar + timestamps directly above the signature accent/cover colored Bottom Deck!
 * Bottom Deck: Shuffle · < · [White Ring Play/Pause] · > · Repeat + [x1.00 | 33/208 | Vol].
 */
@Composable
fun DeckAudioPlayerLayout(
    item: MediaItem,
    state: UiState,
    palette: AppPalette,
    animArtwork: ArtworkColors,
    animSwipeX: Float,
    currentFraction: Float,
    displayedPosSec: Long,
    totalSec: Long,
    volumeFraction: Float,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekScrub: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onStepQueue: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleAutoNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenQueue: () -> Unit,
    onSetSleep: (Int, Boolean) -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onVolumeScrub: (Float) -> Unit,
    onVolumeCommit: (Float) -> Unit,
    onToggleMute: () -> Unit,
) {
    val accent = palette.accent
    val uiShape = LocalUiShape.current
    val useCoverDeck = state.playerBgStyle in setOf("flow", "static") &&
        animArtwork.primary != ArtworkPaletteCache.NEUTRAL_DARK.primary
    val deckTop = if (useCoverDeck) lerp(animArtwork.primary, Color(0xFF0A0A0E), 0.16f) else accent
    val deckBottom = if (useCoverDeck) lerp(animArtwork.secondary, Color(0xFF08080D), 0.34f) else lerp(accent, Color.Black, 0.24f)
    // v3.5.1 contrast fix: lift dark cover colors toward white so played waveform bars always pop cleanly!
    val seekAccent = if (deckTop.luminance() < 0.30f) lerp(deckTop, Color.White, 0.46f) else deckTop

    var sleepMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var plMenuOpen by remember { mutableStateOf(false) }
    var volExpanded by remember { mutableStateOf(false) }

    val queueIdx = remember(state.playerQueue, item.id) {
        val i = state.playerQueue.indexOfFirst { it.id == item.id }
        if (i >= 0) i + 1 else 1
    }
    val queueTotal = state.playerQueue.size.coerceAtLeast(1)
    val speedList = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Upper section (status bar safe)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Subtle centered drag handle (tappable to collapse)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onClose() }
                    .padding(top = 6.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.32f))
                )
            }

            // Top bar: Left [Menu -> Queue] | Right [Heart, Tune(EQ), Alarm(Sleep)]
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.Default.Menu, contentDescription = I18n.tr(state.lang, "player_playlist"), tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close", tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.size(26.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (item.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = I18n.tr(state.lang, "fav_toggle"),
                            tint = if (item.favorite) deckTop else Color.White,
                            modifier = Modifier.size(25.dp),
                        )
                    }
                    IconButton(onClick = onOpenEq) {
                        Icon(Icons.Default.Tune, contentDescription = I18n.tr(state.lang, "eq_title"), tint = Color.White, modifier = Modifier.size(25.dp))
                    }
                    Box {
                        val slOn = state.sleepEndMs > 0L || state.sleepEndTrack
                        IconButton(onClick = { sleepMenuOpen = true }) {
                            Icon(Icons.Default.Alarm, contentDescription = I18n.tr(state.lang, "sleep_timer"), tint = if (slOn) deckTop else Color.White, modifier = Modifier.size(25.dp))
                        }
                        DropdownMenu(expanded = sleepMenuOpen, onDismissRequest = { sleepMenuOpen = false }, containerColor = MenuSheetBg) {
                            DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_off"), color = Color.White) }, onClick = { sleepMenuOpen = false; onSetSleep(0, false) })
                            DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_end_track"), color = Color.White) }, onClick = { sleepMenuOpen = false; onSetSleep(0, true) })
                            listOf(15, 30, 45, 60).forEach { m ->
                                DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_min", "n" to m), color = Color.White) }, onClick = { sleepMenuOpen = false; onSetSleep(m, false) })
                            }
                        }
                    }
                }
            }

            // Center artwork card (supports Standard / Spinning Vinyl / Borderless Studio cover styles!)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(item.id) { detectTapGestures(onTap = { onTogglePlayPause() }) },
                contentAlignment = Alignment.Center,
            ) {
                val deckArtCorner = if (uiShape.isSquare) 2.dp else 12.dp
                PlayerCoverArtwork(
                    thumbPath = item.thumbPath,
                    title = item.title,
                    coverStyle = state.coverStyle,
                    isPlaying = state.isPlaying,
                    reducedMotion = state.reducedMotion,
                    accent = seekAccent,
                    glowColor = Color.Black,
                    standardCorner = deckArtCorner,
                    modifier = Modifier
                        .fillMaxWidth(if (state.coverStyle == "borderless") 0.96f else 0.84f)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            translationX = animSwipeX * 0.55f
                            alpha = (1f - (abs(animSwipeX) / 480f)).coerceIn(0.62f, 1f)
                        },
                )
            }

            // Symmetric [Bookmark] | Title / Artist / Format | [More] row
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    IconButton(onClick = { plMenuOpen = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.BookmarkBorder, contentDescription = I18n.tr(state.lang, "pl_add_to"), tint = Color.White, modifier = Modifier.size(25.dp))
                    }
                    DropdownMenu(expanded = plMenuOpen, onDismissRequest = { plMenuOpen = false }, containerColor = MenuSheetBg) {
                        if (state.playlists.isEmpty()) {
                            DropdownMenuItem(text = { Text(I18n.tr(state.lang, "lib_playlists"), color = Color(0xFFA6A6B2)) }, onClick = { plMenuOpen = false })
                        } else {
                            state.playlists.forEach { pl ->
                                val has = item.id in pl.itemIds
                                DropdownMenuItem(
                                    text = { Text("${if (has) "✓ " else ""}${pl.name}", color = Color.White) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = if (has) deckTop else Color(0xFFB4B4C2)) },
                                    onClick = { plMenuOpen = false; onTogglePlaylist(pl.id) },
                                )
                            }
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (item.channel.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.channel,
                            color = Color(0xFFD2D2DC),
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                    val meta = listOfNotNull(
                        item.ext.takeIf { it.isNotBlank() },
                        item.resolution.takeIf { it.isNotBlank() },
                        MainViewModel.formatSize(item.sizeBytes).takeIf { item.sizeBytes > 0L },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(1.dp))
                        Text(meta, color = Color(0xFFA8A8B6), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box {
                    IconButton(onClick = { moreMenuOpen = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }, containerColor = MenuSheetBg) {
                        DropdownMenuItem(
                            text = { Text(I18n.tr(state.lang, "lyrics_btn"), color = Color.White) },
                            leadingIcon = { Icon(Icons.Default.Lyrics, contentDescription = null, tint = Color.White) },
                            onClick = { moreMenuOpen = false; onOpenLyrics() },
                        )
                        DropdownMenuItem(
                            text = { Text("${if (state.autoNext) "✓ " else ""}${I18n.tr(state.lang, "player_autonext")}", color = Color.White) },
                            onClick = { moreMenuOpen = false; onToggleAutoNext() },
                        )
                        DropdownMenuItem(
                            text = { Text(I18n.tr(state.lang, "share"), color = Color.White) },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = Color.White) },
                            onClick = { moreMenuOpen = false; onShare() },
                        )
                        DropdownMenuItem(
                            text = { Text(I18n.tr(state.lang, "open_ext"), color = Color.White) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = Color.White) },
                            onClick = { moreMenuOpen = false; onOpenExternal() },
                        )
                        if (state.availableAudioTracks.size > 1) {
                            state.availableAudioTracks.forEach { (idx, lbl) ->
                                DropdownMenuItem(
                                    text = { Text("${I18n.tr(state.lang, "audio_track")}: $lbl", color = Color.White) },
                                    leadingIcon = { Icon(Icons.Default.Audiotrack, contentDescription = null, tint = Color.White) },
                                    onClick = { moreMenuOpen = false; onSelectAudioTrack(idx) },
                                )
                            }
                        }
                    }
                }
            }

            // Expandable compact volume bar when volume chip in deck is tapped
            AnimatedVisibility(visible = volExpanded) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onToggleMute, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (volumeFraction <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeDown,
                            contentDescription = "Mute",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    SleekSeekBar(
                        fraction = volumeFraction,
                        accent = deckTop,
                        inactiveColor = Color.White.copy(alpha = 0.22f),
                        trackHeight = 4.dp,
                        thumbRadius = 6.dp,
                        modifier = Modifier.weight(1f).height(26.dp),
                        onScrub = onVolumeScrub,
                        onScrubFinished = onVolumeCommit,
                    )
                    Text("${(volumeFraction * 100f).roundToInt()}%", color = Color(0xFFD0D0DC), fontSize = 11.5.sp, modifier = Modifier.width(36.dp), textAlign = TextAlign.End)
                }
            }

            // Seekbar + timestamps directly above the signature colored Bottom Deck
            CustomSeekBar(
                style = state.seekbarStyle,
                fraction = currentFraction,
                accent = seekAccent,
                waveform = state.currentWaveform,
                isPlaying = state.isPlaying,
                reducedMotion = state.reducedMotion,
                inactiveColor = Color.White.copy(alpha = 0.26f),
                trackHeight = 7.dp,
                thumbRadius = 8.dp,
                modifier = Modifier.fillMaxWidth(),
                onScrub = onSeekScrub,
                onScrubFinished = onSeekCommit,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(MainViewModel.formatDuration(displayedPosSec), color = Color(0xFFD0D0DC), fontSize = 12.sp)
                Text(MainViewModel.formatDuration(totalSec), color = Color(0xFFA8A8B6), fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
        }

        // Signature Colored Bottom Control Deck (EXACT Photo #1 silhouette!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(deckTop, deckBottom)))
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onToggleShuffle, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Default.Shuffle,
                        contentDescription = I18n.tr(state.lang, "shuffle_tip"),
                        tint = if (state.shuffle) Color.White else Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(25.dp),
                    )
                }
                IconButton(onClick = { onStepQueue(-1) }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                // Iconic thick white outline ring around Play/Pause!
                Box(
                    modifier = Modifier
                        .size(70.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .clickable { onTogglePlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp),
                    )
                }
                IconButton(onClick = { onStepQueue(1) }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = onCycleRepeat, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (state.repeatMode == "one") Icons.Default.RepeatOne else Icons.Default.Repeat,
                        contentDescription = "Repeat",
                        tint = if (state.repeatMode != "off") Color.White else Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(25.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Lower status row inside colored deck: [x1.00]  |  [33/208]  |  [🔊 85%]
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = String.format(Locale.US, "x%.2f", state.playbackSpeed),
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val idx = speedList.indexOfFirst { abs(it - state.playbackSpeed) < 0.05f }
                            val next = speedList[(idx + 1) % speedList.size]
                            onSetSpeed(next)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Text(
                    text = "$queueIdx/$queueTotal",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenQueue() }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { volExpanded = !volExpanded }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = if (volumeFraction <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = I18n.tr(state.lang, "volume_label"),
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "${(volumeFraction * 100f).roundToInt()}%",
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            if (state.upNextDrawerEnabled) {
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

/**
 * Layout 2: STREAM (YT Music-inspired)
 * Top: [⌄]  |  [🎧 Cover | 💬 Lyrics] frosted pill toggle  |  [↗] [⋮]
 * Center: Large clean artwork OR inline interactive synced lyrics!
 * Left-aligned bold title + artist -> scrollable dark capsule action pills -> seekbar ->
 * [🔀] [⏮] [Solid White Circle ▶/❚❚] [⏭] [🔁] -> bottom "Up Next" track bar.
 */
@Composable
fun StreamAudioPlayerLayout(
    item: MediaItem,
    state: UiState,
    palette: AppPalette,
    animSwipeX: Float,
    currentFraction: Float,
    displayedPosSec: Long,
    totalSec: Long,
    volumeFraction: Float,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekScrub: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onStepQueue: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleAutoNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onLoadLyrics: () -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit = {},
    onOpenLyricsEditor: () -> Unit = {},
    onOpenEq: () -> Unit,
    onOpenQueue: () -> Unit,
    onSetSleep: (Int, Boolean) -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onVolumeScrub: (Float) -> Unit,
    onVolumeCommit: (Float) -> Unit,
    onToggleMute: () -> Unit,
) {
    val accent = palette.accent
    val uiShape = LocalUiShape.current
    var showInlineLyrics by remember(item.id) { mutableStateOf(false) }
    var volExpanded by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    var plOpen by remember { mutableStateOf(false) }
    val speedList = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }

    val nextTrack = remember(state.playerQueue, item.id) {
        if (state.playerQueue.size <= 1) null
        else {
            val idx = state.playerQueue.indexOfFirst { it.id == item.id }
            if (idx >= 0) state.playerQueue[(idx + 1) % state.playerQueue.size] else state.playerQueue.firstOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 6.dp),
    ) {
        // Top bar: [⌄] left | [🎧 | 💬] EXACT DEAD CENTER | [↗] [⋮] right (v3.5.1 centering fix!)
        val pillShape = if (uiShape.isSquare) RoundedCornerShape(3.dp) else CircleShape
        Box(modifier = Modifier.fillMaxWidth().height(42.dp)) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart).size(40.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(28.dp))
            }

            // Iconic centered pill switcher (Cover <-> Inline Live Lyrics!)
            Surface(
                shape = pillShape,
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = pillShape,
                        color = if (!showInlineLyrics) Color.White.copy(alpha = 0.26f) else Color.Transparent,
                        onClick = { showInlineLyrics = false },
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Headphones, contentDescription = I18n.tr(state.lang, "cover_tab"), tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                    Surface(
                        shape = pillShape,
                        color = if (showInlineLyrics) Color.White.copy(alpha = 0.26f) else Color.Transparent,
                        onClick = {
                            showInlineLyrics = true
                            onLoadLyrics()
                        },
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Lyrics, contentDescription = I18n.tr(state.lang, "lyrics_btn"), tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                IconButton(onClick = onShare, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Default.Share, contentDescription = I18n.tr(state.lang, "share"), tint = Color.White, modifier = Modifier.size(21.dp))
                }
                Box {
                    IconButton(onClick = { moreOpen = true }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }, containerColor = MenuSheetBg) {
                        DropdownMenuItem(
                            text = { Text("${if (state.autoNext) "✓ " else ""}${I18n.tr(state.lang, "player_autonext")}", color = Color.White) },
                            onClick = { moreOpen = false; onToggleAutoNext() },
                        )
                        DropdownMenuItem(
                            text = { Text(I18n.tr(state.lang, "open_ext"), color = Color.White) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = Color.White) },
                            onClick = { moreOpen = false; onOpenExternal() },
                        )
                        if (state.availableAudioTracks.size > 1) {
                            state.availableAudioTracks.forEach { (idx, lbl) ->
                                DropdownMenuItem(
                                    text = { Text("${I18n.tr(state.lang, "audio_track")}: $lbl", color = Color.White) },
                                    leadingIcon = { Icon(Icons.Default.Audiotrack, contentDescription = null, tint = Color.White) },
                                    onClick = { moreOpen = false; onSelectAudioTrack(idx) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Center stage: Clean 1:1 square artwork (crops YouTube 16:9 sidebars!) OR inline live synced lyrics
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (!showInlineLyrics) {
                PlayerCoverArtwork(
                    thumbPath = item.thumbPath,
                    title = item.title,
                    coverStyle = state.coverStyle,
                    isPlaying = state.isPlaying,
                    reducedMotion = state.reducedMotion,
                    accent = accent,
                    glowColor = accent,
                    standardCorner = if (uiShape.isSquare) 2.dp else 14.dp,
                    modifier = Modifier
                        .fillMaxWidth(if (state.coverStyle == "vinyl") 0.88f else 1f)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            translationX = animSwipeX * 0.55f
                            alpha = (1f - (abs(animSwipeX) / 480f)).coerceIn(0.62f, 1f)
                        }
                        .pointerInput(item.id) { detectTapGestures(onTap = { onTogglePlayPause() }) },
                )
            } else {
                // Inline synced lyrics panel right inside Stream center (with -0.5s / +0.5s sync & Edit!)
                Surface(
                    shape = RoundedCornerShape(if (uiShape.isSquare) 2.dp else 16.dp),
                    color = Color.Black.copy(alpha = 0.44f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val res = state.lyricsResult
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = RoundedCornerShape(6.dp), color = Color.White.copy(alpha = 0.14f), onClick = { onAdjustLyricsOffset(-500L) }) {
                                    Text("-0.5s", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                }
                                val secOff = res.offsetMs / 1000.0
                                Text(String.format(Locale.US, "%+.1fs", secOff), color = Color(0xFFD0D0DC), fontSize = 11.sp)
                                Surface(shape = RoundedCornerShape(6.dp), color = Color.White.copy(alpha = 0.14f), onClick = { onAdjustLyricsOffset(500L) }) {
                                    Text("+0.5s", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                }
                            }
                            Surface(shape = RoundedCornerShape(6.dp), color = accent.copy(alpha = 0.28f), onClick = onOpenLyricsEditor) {
                                Text(I18n.tr(state.lang, "lyrics_edit"), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when {
                                state.lyricsLoading -> Text(I18n.tr(state.lang, "lyrics_loading"), color = Color(0xFFB4B4C2), modifier = Modifier.align(Alignment.Center))
                                res.lines.isNotEmpty() -> {
                                    val effPos = (state.positionMs + res.offsetMs).coerceAtLeast(0L)
                                    val activeIdx = res.lines.indexOfLast { it.timeMs <= effPos + 200L }
                                    val ls = rememberLazyListState()
                                    LaunchedEffect(activeIdx) {
                                        if (activeIdx >= 0) runCatching { ls.animateScrollToItem((activeIdx - 2).coerceAtLeast(0)) }
                                    }
                                    LazyColumn(state = ls, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        itemsIndexed(res.lines) { i, line ->
                                            val act = i == activeIdx
                                            Text(
                                                text = line.text.ifBlank { "♪" },
                                                color = if (act) Color.White else Color.White.copy(alpha = 0.50f),
                                                fontSize = if (act) 18.sp else 14.5.sp,
                                                fontWeight = if (act) FontWeight.Bold else FontWeight.Medium,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { onSeekTo((line.timeMs - res.offsetMs).coerceAtLeast(0L)) }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                                res.plain.isNotBlank() -> LazyColumn {
                                    item { Text(res.plain, color = Color(0xFFE0E0E8), fontSize = 14.5.sp, lineHeight = 22.sp) }
                                }
                                else -> Text(I18n.tr(state.lang, "lyrics_not_found"), color = Color(0xFFB4B4C2), modifier = Modifier.align(Alignment.Center))
                            }
                        }
                    }
                }
            }
        }

        // Left-aligned bold title + chevron & artist (EXACT Photo #2!)
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onOpenQueue() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.channel.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.channel,
                        color = Color(0xFFB8B8C6),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.size(24.dp))
        }

        Spacer(Modifier.height(14.dp))

        // Scrollable frosted dark action pills row (EXACT Photo #2!)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StreamActionPill(
                icon = if (item.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                label = I18n.tr(state.lang, "fav_toggle"),
                active = item.favorite,
                accent = accent,
                onClick = onToggleFavorite,
            )
            StreamActionPill(
                icon = Icons.Default.Lyrics,
                label = I18n.tr(state.lang, "lyrics_btn"),
                active = showInlineLyrics,
                accent = accent,
                onClick = {
                    showInlineLyrics = !showInlineLyrics
                    if (showInlineLyrics) onLoadLyrics()
                },
            )
            StreamActionPill(
                icon = Icons.Default.Equalizer,
                label = I18n.tr(state.lang, "eq_title"),
                active = false,
                accent = accent,
                onClick = onOpenEq,
            )
            StreamActionPill(
                icon = if (volumeFraction <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                label = "${(volumeFraction * 100f).roundToInt()}%",
                active = volExpanded,
                accent = accent,
                onClick = { volExpanded = !volExpanded },
            )
            Box {
                val slOn = state.sleepEndMs > 0L || state.sleepEndTrack
                StreamActionPill(
                    icon = Icons.Default.Bedtime,
                    label = I18n.tr(state.lang, "sleep_timer"),
                    active = slOn,
                    accent = accent,
                    onClick = { sleepOpen = true },
                )
                DropdownMenu(expanded = sleepOpen, onDismissRequest = { sleepOpen = false }, containerColor = MenuSheetBg) {
                    DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_off"), color = Color.White) }, onClick = { sleepOpen = false; onSetSleep(0, false) })
                    DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_end_track"), color = Color.White) }, onClick = { sleepOpen = false; onSetSleep(0, true) })
                    listOf(15, 30, 45, 60).forEach { m ->
                        DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_min", "n" to m), color = Color.White) }, onClick = { sleepOpen = false; onSetSleep(m, false) })
                    }
                }
            }
            StreamActionPill(
                icon = Icons.Default.Speed,
                label = if (state.playbackSpeed == 1.0f) "1x" else "${state.playbackSpeed}x",
                active = state.playbackSpeed != 1.0f,
                accent = accent,
                onClick = {
                    val idx = speedList.indexOfFirst { abs(it - state.playbackSpeed) < 0.05f }
                    onSetSpeed(speedList[(idx + 1) % speedList.size])
                },
            )
            if (state.playlists.isNotEmpty()) {
                Box {
                    StreamActionPill(
                        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                        label = I18n.tr(state.lang, "pl_add_to"),
                        active = false,
                        accent = accent,
                        onClick = { plOpen = true },
                    )
                    DropdownMenu(expanded = plOpen, onDismissRequest = { plOpen = false }, containerColor = MenuSheetBg) {
                        state.playlists.forEach { pl ->
                            val has = item.id in pl.itemIds
                            DropdownMenuItem(
                                text = { Text("${if (has) "✓ " else ""}${pl.name}", color = Color.White) },
                                onClick = { plOpen = false; onTogglePlaylist(pl.id) },
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = volExpanded) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onToggleMute, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = if (volumeFraction <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeDown,
                        contentDescription = "Mute",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                SleekSeekBar(
                    fraction = volumeFraction,
                    accent = Color.White,
                    inactiveColor = Color.White.copy(alpha = 0.22f),
                    trackHeight = 4.dp,
                    thumbRadius = 6.dp,
                    modifier = Modifier.weight(1f).height(26.dp),
                    onScrub = onVolumeScrub,
                    onScrubFinished = onVolumeCommit,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Seekbar + timestamps
        CustomSeekBar(
            style = state.seekbarStyle,
            fraction = currentFraction,
            accent = Color.White,
            waveform = state.currentWaveform,
            isPlaying = state.isPlaying,
            reducedMotion = state.reducedMotion,
            inactiveColor = Color.White.copy(alpha = 0.24f),
            trackHeight = 5.dp,
            thumbRadius = 7.dp,
            modifier = Modifier.fillMaxWidth(),
            onScrub = onSeekScrub,
            onScrubFinished = onSeekCommit,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(MainViewModel.formatDuration(displayedPosSec), color = Color(0xFFB8B8C4), fontSize = 12.sp)
            Text(MainViewModel.formatDuration(totalSec), color = Color(0xFFB8B8C4), fontSize = 12.sp)
        }

        Spacer(Modifier.height(12.dp))

        // Iconic YT Music transport row: 🔀 ⏮ [SOLID WHITE CIRCLE ▶/❚❚] ⏭ 🔁
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onToggleShuffle, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.Shuffle, contentDescription = I18n.tr(state.lang, "shuffle_tip"), tint = if (state.shuffle) accent else Color.White, modifier = Modifier.size(24.dp))
            }
            IconButton(onClick = { onStepQueue(-1) }, modifier = Modifier.size(50.dp)) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            Surface(
                shape = CircleShape,
                color = Color.White,
                shadowElevation = 8.dp,
                modifier = Modifier.size(68.dp),
                onClick = onTogglePlayPause,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color(0xFF0E0E14),
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
            IconButton(onClick = { onStepQueue(1) }, modifier = Modifier.size(50.dp)) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onCycleRepeat, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (state.repeatMode == "one") Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = "Repeat",
                    tint = if (state.repeatMode != "off") accent else Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        if (state.upNextDrawerEnabled) {
            Spacer(Modifier.height(14.dp))

            // Bottom "Up Next" handle (EXACT Photo #2 — triggers interactive 1:1 Up Next drawer!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenQueue() }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.34f))
                )
                Spacer(Modifier.height(6.dp))
                val upLabel = nextTrack?.title ?: "${I18n.tr(state.lang, "player_playlist")} (${state.playerQueue.size})"
                Text(
                    text = upLabel,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun StreamActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val uiShape = LocalUiShape.current
    Surface(
        shape = if (uiShape.isSquare) RoundedCornerShape(2.dp) else CircleShape,
        color = if (active) accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.13f),
        border = if (active) BorderStroke(1.dp, accent.copy(alpha = 0.65f)) else null,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = if (active) accent else Color.White, modifier = Modifier.size(17.dp))
            Text(label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/**
 * Layout 3: IMMERSIVE ART (SoundCloud-inspired)
 * Top rounded full-bleed artwork card with:
 *  - Top-left black contrast title/artist/format label badges
 *  - Top-right 2 stacked white circle buttons ([⌄] collapse, [🎚] EQ)
 *  - Dead-center floating dark circle controls ([⏮]  [▶/❚❚]  [⏭])
 *  - Bottom timestamp "0:00 | 3:41" over CustomSeekBar + dark rounded Quick Control Capsule (Volume + 🔀 🔁 1x)
 * Bottom pure-black 5-icon dock bar: [♡] [💬] [↗] [☰] [⋮]
 */
@Composable
fun ImmersiveAudioPlayerLayout(
    item: MediaItem,
    state: UiState,
    palette: AppPalette,
    animArtwork: ArtworkColors,
    flowPhase: Float,
    animSwipeX: Float,
    currentFraction: Float,
    displayedPosSec: Long,
    totalSec: Long,
    volumeFraction: Float,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekScrub: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onStepQueue: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleAutoNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenQueue: () -> Unit,
    onSetSleep: (Int, Boolean) -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onVolumeScrub: (Float) -> Unit,
    onVolumeCommit: (Float) -> Unit,
    onToggleMute: () -> Unit,
) {
    val accent = palette.accent
    val uiShape = LocalUiShape.current
    var moreOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    val speedList = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .navigationBarsPadding(),
    ) {
        // Full-bleed rounded (or crisp square in retro mode!) artwork card
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = if (uiShape.isSquare) 0.dp else 24.dp, bottomEnd = if (uiShape.isSquare) 0.dp else 24.dp))
                .background(Color(0xFF141418))
                .pointerInput(item.id) { detectTapGestures(onTap = { onTogglePlayPause() }) },
        ) {
            // Full-bleed artwork with subtle horizontal swipe feedback
            if (item.thumbPath != null && File(item.thumbPath).exists()) {
                AsyncImage(
                    model = File(item.thumbPath),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = animSwipeX * 0.45f
                            scaleX = 1.06f
                            scaleY = 1.06f
                        },
                )
                // Soft living cover flow tint over artwork when "flow" is selected
                if (state.playerBgStyle == "flow") {
                    FlowingCoverBackground(
                        colors = animArtwork,
                        phase = flowPhase,
                        intensity = 0.28f,
                        baseColor = Color.Transparent,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                FlowingCoverBackground(
                    colors = animArtwork,
                    phase = flowPhase,
                    intensity = 0.58f,
                    baseColor = Color(0xFF121218),
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Readability vignette top & bottom
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.42f),
                                Color.Black.copy(alpha = 0.16f),
                                Color.Black.copy(alpha = 0.24f),
                                Color.Black.copy(alpha = 0.74f),
                            )
                        )
                    )
            )

            // Foreground layout inside rounded art card
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                // Top-left black contrast title/artist/format chips + Top-right 2 white circle buttons
                Row(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.86f))
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (item.channel.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.82f))
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = item.channel,
                                    color = Color(0xFFDADAE4),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        val formatMeta = listOfNotNull(
                            item.ext.takeIf { it.isNotBlank() },
                            item.resolution.takeIf { it.isNotBlank() },
                            MainViewModel.formatSize(item.sizeBytes).takeIf { item.sizeBytes > 0L },
                        ).joinToString(" · ")
                        if (formatMeta.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.78f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                Text(formatMeta, color = Color(0xFFE0E0E8), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    // Two stacked crisp white circular buttons on top-right (EXACT Photo #3!)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.94f),
                            shadowElevation = 4.dp,
                            onClick = onClose,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close", tint = Color(0xFF141418), modifier = Modifier.size(24.dp))
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.94f),
                            shadowElevation = 4.dp,
                            onClick = onOpenEq,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Equalizer, contentDescription = I18n.tr(state.lang, "eq_title"), tint = Color(0xFF141418), modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                // Dead-center floating dark circle controls (EXACT Photo #3!)
                Row(
                    modifier = Modifier.fillMaxWidth().align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.68f),
                        onClick = { onStepQueue(-1) },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.72f),
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(62.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.68f),
                        onClick = { onStepQueue(1) },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }

                // Bottom of art card: [0:00 | 3:41] pill + CustomSeekBar + Dark Quick-Control Capsule
                Column(
                    modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "${MainViewModel.formatDuration(displayedPosSec)}  |  ${MainViewModel.formatDuration(totalSec)}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    CustomSeekBar(
                        style = state.seekbarStyle,
                        fraction = currentFraction,
                        accent = accent,
                        waveform = state.currentWaveform,
                        isPlaying = state.isPlaying,
                        reducedMotion = state.reducedMotion,
                        inactiveColor = Color.White.copy(alpha = 0.34f),
                        trackHeight = 5.dp,
                        thumbRadius = 7.dp,
                        modifier = Modifier.fillMaxWidth(),
                        onScrub = onSeekScrub,
                        onScrubFinished = onSeekCommit,
                    )

                    // Dark rounded (or sharp retro square) Quick-Control Capsule
                    Surface(
                        shape = if (uiShape.isSquare) RoundedCornerShape(2.dp) else CircleShape,
                        color = Color(0xFF141418).copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(onClick = onToggleMute, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = if (volumeFraction <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Mute",
                                    tint = if (volumeFraction <= 0.01f) accent else Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            SleekSeekBar(
                                fraction = volumeFraction,
                                accent = accent,
                                inactiveColor = Color.White.copy(alpha = 0.24f),
                                trackHeight = 4.dp,
                                thumbRadius = 5.5.dp,
                                modifier = Modifier.weight(1f).height(26.dp),
                                onScrub = onVolumeScrub,
                                onScrubFinished = onVolumeCommit,
                            )
                            IconButton(onClick = onToggleShuffle, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (state.shuffle) accent else Color.White.copy(alpha = 0.78f), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = onCycleRepeat, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = if (state.repeatMode == "one") Icons.Default.RepeatOne else Icons.Default.Repeat,
                                    contentDescription = "Repeat",
                                    tint = if (state.repeatMode != "off") accent else Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = if (state.playbackSpeed == 1.0f) "1x" else "${state.playbackSpeed}x",
                                color = if (state.playbackSpeed != 1.0f) accent else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val idx = speedList.indexOfFirst { abs(it - state.playbackSpeed) < 0.05f }
                                        onSetSpeed(speedList[(idx + 1) % speedList.size])
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Bottom Pure-Black 5-Icon Dock Bar (EXACT Photo #3!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (item.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = I18n.tr(state.lang, "fav_toggle"),
                    tint = if (item.favorite) accent else Color.White,
                    modifier = Modifier.size(23.dp),
                )
            }
            IconButton(onClick = onOpenLyrics) {
                Icon(Icons.Default.Lyrics, contentDescription = I18n.tr(state.lang, "lyrics_btn"), tint = Color.White, modifier = Modifier.size(23.dp))
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Default.Share, contentDescription = I18n.tr(state.lang, "share"), tint = Color.White, modifier = Modifier.size(22.dp))
            }
            IconButton(onClick = onOpenQueue) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = I18n.tr(state.lang, "player_playlist"), tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Box {
                IconButton(onClick = { moreOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More", tint = Color.White, modifier = Modifier.size(23.dp))
                }
                DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }, containerColor = MenuSheetBg) {
                    DropdownMenuItem(
                        text = { Text(I18n.tr(state.lang, "sleep_timer"), color = Color.White) },
                        leadingIcon = { Icon(Icons.Default.Bedtime, contentDescription = null, tint = if (state.sleepEndMs > 0L || state.sleepEndTrack) accent else Color.White) },
                        onClick = { moreOpen = false; sleepOpen = true },
                    )
                    DropdownMenuItem(
                        text = { Text("${if (state.autoNext) "✓ " else ""}${I18n.tr(state.lang, "player_autonext")}", color = Color.White) },
                        onClick = { moreOpen = false; onToggleAutoNext() },
                    )
                    DropdownMenuItem(
                        text = { Text(I18n.tr(state.lang, "open_ext"), color = Color.White) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = Color.White) },
                        onClick = { moreOpen = false; onOpenExternal() },
                    )
                    state.playlists.take(4).forEach { pl ->
                        val has = item.id in pl.itemIds
                        DropdownMenuItem(
                            text = { Text("${if (has) "✓ " else ""}${pl.name}", color = Color.White) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = Color.White) },
                            onClick = { moreOpen = false; onTogglePlaylist(pl.id) },
                        )
                    }
                    if (state.availableAudioTracks.size > 1) {
                        state.availableAudioTracks.forEach { (idx, lbl) ->
                            DropdownMenuItem(
                                text = { Text("${I18n.tr(state.lang, "audio_track")}: $lbl", color = Color.White) },
                                leadingIcon = { Icon(Icons.Default.Audiotrack, contentDescription = null, tint = Color.White) },
                                onClick = { moreOpen = false; onSelectAudioTrack(idx) },
                            )
                        }
                    }
                }
                DropdownMenu(expanded = sleepOpen, onDismissRequest = { sleepOpen = false }, containerColor = MenuSheetBg) {
                    DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_off"), color = Color.White) }, onClick = { sleepOpen = false; onSetSleep(0, false) })
                    DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_end_track"), color = Color.White) }, onClick = { sleepOpen = false; onSetSleep(0, true) })
                    listOf(15, 30, 45, 60).forEach { m ->
                        DropdownMenuItem(text = { Text(I18n.tr(state.lang, "sleep_min", "n" to m), color = Color.White) }, onClick = { sleepOpen = false; onSetSleep(m, false) })
                    }
                }
            }
            if (state.upNextDrawerEnabled) {
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}
