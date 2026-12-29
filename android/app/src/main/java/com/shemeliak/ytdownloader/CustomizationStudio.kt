package com.shemeliak.ytdownloader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.io.File

/**
 * Shared lush backdrop for Active Library Track cards & Mini-Player when styled with
 * "theme_fill", "cover_fill", or "cover_flow".
 */
@Composable
fun StyledCardBackdrop(
    style: String,
    palette: AppPalette,
    thumbPath: String?,
    isPlaying: Boolean,
    flowMotion: String,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    if (style != "theme_fill" && style != "cover_fill" && style != "cover_flow") return

    // v3.5.1 Bug A fix: start from synchronous cache peek or neutral dark (zero red flash on Library/Mini-Player!)
    var artColors by remember(thumbPath, palette.accent, palette.accentSecondary) {
        mutableStateOf(
            if (style == "cover_fill" || style == "cover_flow") {
                ArtworkPaletteCache.peek(thumbPath) ?: ArtworkPaletteCache.NEUTRAL_DARK
            } else {
                ArtworkPaletteCache.fallback(palette.accent, palette.accentSecondary)
            }
        )
    }
    LaunchedEffect(thumbPath, style, palette.accent, palette.accentSecondary) {
        if (style == "cover_fill" || style == "cover_flow") {
            artColors = ArtworkPaletteCache.extract(thumbPath, palette.accent, palette.accentSecondary)
        }
    }
    val animP by animateColorAsState(artColors.primary, tween(450), label = "cardP")
    val animS by animateColorAsState(artColors.secondary, tween(450), label = "cardS")
    val animD by animateColorAsState(artColors.deep, tween(450), label = "cardD")
    val animArt = remember(animP, animS, animD) { ArtworkColors(animP, animS, animD) }

    val phase = rememberFlowPhase(
        shouldAnimate = style == "cover_flow" && shouldRunFlow(flowMotion, isPlaying, reducedMotion),
        speedRadPerSec = 0.65f,
    )

    when (style) {
        "theme_fill" -> {
            val endCol = lerp(palette.accentSecondary, Color(0xFF0E0E14), 0.28f)
            Box(
                modifier = modifier.background(
                    Brush.horizontalGradient(listOf(palette.accent, endCol))
                )
            )
            Box(modifier = modifier.background(Color.Black.copy(alpha = 0.14f)))
        }
        "cover_fill" -> {
            Box(
                modifier = modifier.background(
                    Brush.horizontalGradient(
                        listOf(
                            animP.copy(alpha = 0.92f),
                            lerp(animS, animD, 0.35f).copy(alpha = 0.94f),
                        )
                    )
                )
            )
            Box(modifier = modifier.background(Color.Black.copy(alpha = 0.24f)))
        }
        "cover_flow" -> {
            FlowingCoverBackground(
                colors = animArt,
                phase = phase,
                intensity = 0.78f,
                baseColor = animD,
                modifier = modifier,
            )
            Box(modifier = modifier.background(Color.Black.copy(alpha = 0.20f)))
        }
    }
}

@Composable
fun CustomizationStudioScreen(
    state: UiState,
    palette: AppPalette,
    vm: MainViewModel,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val uiShape = LocalUiShape.current
    val uiStyle = LocalUiStyle.current
    var previewPlaying by remember { mutableStateOf(true) }
    var previewFraction by remember { mutableFloatStateOf(0.46f) }
    var importCodeOpen by remember { mutableStateOf(false) }
    var importCodeText by remember { mutableStateOf("") }
    val sampleItem = state.currentPlayerItem ?: state.libraryItems.firstOrNull { it.kind == "audio" } ?: state.libraryItems.firstOrNull()
    val sampleTitle = sampleItem?.title ?: "Midnight City (Live Mix)"
    val sampleSub = sampleItem?.channel?.ifBlank { "SaveNook · MP3 · 320 kbps" } ?: "SaveNook · MP3 · 320 kbps"
    val sampleThumb = sampleItem?.thumbPath
    val previewWaveform = remember(sampleItem?.id, state.currentWaveform) {
        if (state.currentWaveform.isNotEmpty()) state.currentWaveform
        else WaveformRepo.placeholder(sampleItem?.id ?: "studio_demo", 44)
    }

    val isActiveFilled = state.activeTrackStyle in setOf("theme_fill", "cover_fill", "cover_flow")
    val isMiniFilled = state.miniPlayerStyle in setOf("theme_fill", "cover_fill", "cover_flow")

    Box(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        if (palette.isAnimated) {
            AnimatedThemeBackdrop(
                palette = palette,
                reducedMotion = state.reducedMotion,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = I18n.tr(state.lang, "studio_title"),
                        color = palette.textPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(uiShape.chip),
                    color = palette.accent.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (palette.isAnimated) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(13.dp))
                        }
                        Text(
                            text = I18n.tr(state.lang, "theme_${state.themeId}"),
                            color = palette.accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
            }

            // Pinned Live Interactive Preview Card (responds live to Rounded vs Square Retro shape!)
            Surface(
                shape = RoundedCornerShape(if (uiShape.isSquare) 2.dp else 18.dp),
                color = palette.card,
                border = BorderStroke(1.dp, palette.cardBorder),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Show selected theme backdrop inside the preview window too
                    Box(modifier = Modifier.matchParentSize().background(palette.bg))
                    if (palette.isAnimated) {
                        AnimatedThemeBackdrop(
                            palette = palette,
                            reducedMotion = state.reducedMotion,
                            modifier = Modifier.matchParentSize(),
                        )
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        // Preview header + interactive Play/Pause button (demonstrates flow-on-play vs pause freeze!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                                Text(
                                    text = I18n.tr(state.lang, "studio_preview"),
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(uiShape.chip),
                                color = palette.accent,
                                onClick = { previewPlaying = !previewPlaying },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (previewPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Preview Play/Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = I18n.tr(state.lang, if (previewPlaying) "studio_playing" else "studio_paused"),
                                        color = Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        // Preview 1: Active Track Card in Library (responds live to Glass, Density, Cover Vinyl & Shape!)
                        val prevVertPad = when (state.uiDensity) {
                            "compact" -> 4.dp
                            "spacious" -> 11.dp
                            else -> 7.dp
                        }
                        Surface(
                            shape = RoundedCornerShape(uiShape.card),
                            color = if (isActiveFilled) Color.Transparent else uiStyle.cardColor(palette),
                            border = BorderStroke(
                                width = if (state.activeTrackStyle == "border") 1.5.dp else 1.dp,
                                color = if (state.activeTrackStyle == "border") palette.accent else uiStyle.cardBorder(palette),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                StyledCardBackdrop(
                                    style = state.activeTrackStyle,
                                    palette = palette,
                                    thumbPath = sampleThumb,
                                    isPlaying = previewPlaying,
                                    flowMotion = state.flowMotion,
                                    reducedMotion = state.reducedMotion,
                                    modifier = Modifier.matchParentSize(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = prevVertPad),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PlayerCoverArtwork(
                                        thumbPath = sampleThumb,
                                        title = sampleTitle,
                                        coverStyle = state.coverStyle,
                                        isPlaying = previewPlaying,
                                        reducedMotion = state.reducedMotion,
                                        accent = palette.accent,
                                        glowColor = palette.accent,
                                        standardCorner = uiShape.thumb,
                                        modifier = Modifier.size(38.dp),
                                    )
                                    Spacer(Modifier.width(9.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sampleTitle,
                                            color = if (isActiveFilled) Color.White else palette.textPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = sampleSub,
                                            color = if (isActiveFilled) Color.White.copy(alpha = 0.80f) else palette.textMuted,
                                            fontSize = 10.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(uiShape.chip),
                                        color = if (isActiveFilled) Color.White.copy(alpha = 0.24f) else palette.accent,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (previewPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Preview 2: Mini-Player + Selected Mini Seekbar
                        Surface(
                            shape = RoundedCornerShape(uiShape.card),
                            color = if (isMiniFilled) Color.Transparent else palette.card,
                            border = BorderStroke(1.dp, if (isMiniFilled) Color.White.copy(alpha = 0.22f) else palette.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                StyledCardBackdrop(
                                    style = state.miniPlayerStyle,
                                    palette = palette,
                                    thumbPath = sampleThumb,
                                    isPlaying = previewPlaying,
                                    flowMotion = state.flowMotion,
                                    reducedMotion = state.reducedMotion,
                                    modifier = Modifier.matchParentSize(),
                                )
                                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = sampleTitle,
                                                color = if (isMiniFilled) Color.White else palette.textPrimary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = if (isMiniFilled) Color.White else palette.textPrimary, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isMiniFilled) Color.White else palette.accent,
                                            modifier = Modifier.size(24.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (previewPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                    contentDescription = null,
                                                    tint = if (isMiniFilled) palette.accent else Color.White,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.Default.SkipNext, contentDescription = null, tint = if (isMiniFilled) Color.White else palette.textPrimary, modifier = Modifier.size(17.dp))
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    CustomSeekBar(
                                        style = state.miniSeekbarStyle,
                                        fraction = previewFraction,
                                        accent = if (isMiniFilled) Color.White else palette.accent,
                                        waveform = previewWaveform,
                                        isPlaying = previewPlaying,
                                        reducedMotion = state.reducedMotion,
                                        inactiveColor = if (isMiniFilled) Color.White.copy(alpha = 0.30f) else palette.cardBorder,
                                        trackHeight = 4.dp,
                                        thumbRadius = 5.dp,
                                        modifier = Modifier.fillMaxWidth(),
                                        onScrub = { previewFraction = it },
                                        onScrubFinished = { previewFraction = it },
                                    )
                                }
                            }
                        }

                        // Preview 3: Full-Player Seekbar Showcase
                        CustomSeekBar(
                            style = state.seekbarStyle,
                            fraction = previewFraction,
                            accent = palette.accent,
                            waveform = previewWaveform,
                            isPlaying = previewPlaying,
                            reducedMotion = state.reducedMotion,
                            inactiveColor = palette.textMuted.copy(alpha = 0.28f),
                            trackHeight = 6.dp,
                            thumbRadius = 7.5.dp,
                            modifier = Modifier.fillMaxWidth(),
                            onScrub = { previewFraction = it },
                            onScrubFinished = { previewFraction = it },
                        )
                    }
                }
            }

            // Scrollable Studio Controls
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Section 1: Animated Themes
                StudioSectionCard(title = I18n.tr(state.lang, "themes_animated"), palette = palette) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        ThemeSystem.ANIMATED_PALETTES.forEach { pal ->
                            val sel = state.themeId == pal.id
                            Surface(
                                shape = RoundedCornerShape(if (uiShape.isSquare) 2.dp else 14.dp),
                                color = pal.bg,
                                border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) palette.accent else pal.cardBorder),
                                onClick = { vm.setTheme(pal.id) },
                                modifier = Modifier.width(114.dp).height(74.dp),
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    AnimatedThemeBackdrop(
                                        palette = pal,
                                        reducedMotion = state.reducedMotion,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                                    )
                                    if (sel) {
                                        Surface(
                                            shape = CircleShape,
                                            color = pal.accent,
                                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Box(Modifier.size(8.dp).clip(CircleShape).background(pal.accent))
                                        Text(
                                            text = I18n.tr(state.lang, "theme_${pal.id}"),
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Section 2: Classic & Crafted Themes
                StudioSectionCard(title = I18n.tr(state.lang, "themes_basic"), palette = palette) {
                    val classicList = buildList {
                        addAll(ThemeSystem.CLASSIC_PALETTES.map { it.id to it })
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            add("dynamic" to ThemeSystem.resolvePalette(context, "dynamic"))
                        }
                    }
                    classicList.chunked(3).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { (tid, pal) ->
                                val sel = state.themeId == tid
                                Surface(
                                    shape = RoundedCornerShape(uiShape.chip),
                                    color = pal.card,
                                    border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) palette.accent else pal.cardBorder),
                                    onClick = { vm.setTheme(tid) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(13.dp)
                                                .clip(CircleShape)
                                                .background(Brush.linearGradient(listOf(pal.accent, pal.accentSecondary)))
                                        )
                                        Text(
                                            text = I18n.tr(state.lang, "theme_$tid"),
                                            color = pal.textPrimary,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }

                // Section 2b: UI Geometry — Rounded vs Square (Retro AIMP) + Glass Mode
                StudioSectionCard(title = I18n.tr(state.lang, "ui_shape_label"), palette = palette) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "rounded" to I18n.tr(state.lang, "shape_rounded"),
                            "square" to I18n.tr(state.lang, "shape_square"),
                        ).forEach { (key, label) ->
                            val sel = state.uiShape == key
                            Surface(
                                shape = RoundedCornerShape(if (key == "square") 0.dp else 12.dp),
                                color = if (sel) palette.accent.copy(alpha = 0.22f) else palette.inputBg,
                                border = BorderStroke(if (sel) 1.6.dp else 1.dp, if (sel) palette.accent else palette.cardBorder),
                                onClick = { vm.setUiShape(key) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(if (key == "square") 0.dp else 6.dp),
                                        color = palette.accent.copy(alpha = 0.25f),
                                        border = BorderStroke(1.5.dp, palette.accent),
                                        modifier = Modifier.size(18.dp),
                                    ) {}
                                    Text(
                                        text = label,
                                        color = if (sel) palette.textPrimary else palette.textMuted,
                                        fontSize = 12.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(uiShape.chip))
                            .clickable { vm.toggleGlassMode() }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(I18n.tr(state.lang, "glass_mode_label"), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(I18n.tr(state.lang, "glass_mode_sub"), color = palette.textMuted, fontSize = 11.sp)
                        }
                        Switch(
                            checked = state.glassMode,
                            onCheckedChange = { vm.toggleGlassMode() },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent),
                        )
                    }
                }

                // Section 2c: Cover Style (Standard / Spinning Vinyl / Borderless)
                StudioSectionCard(title = I18n.tr(state.lang, "cover_style_label"), palette = palette) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "standard" to I18n.tr(state.lang, "cover_standard"),
                            "vinyl" to I18n.tr(state.lang, "cover_vinyl"),
                            "borderless" to I18n.tr(state.lang, "cover_borderless"),
                        ).forEach { (key, label) ->
                            val sel = state.coverStyle == key
                            Surface(
                                shape = RoundedCornerShape(uiShape.chip),
                                color = if (sel) palette.accent else palette.inputBg,
                                border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                onClick = { vm.setCoverStyle(key) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp)) {
                                    Text(
                                        text = label,
                                        color = if (sel) Color.White else palette.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2d: Interface Font & Card Density
                StudioSectionCard(title = I18n.tr(state.lang, "ui_font_label"), palette = palette) {
                    StyleGrid2x2(
                        options = listOf(
                            "system" to I18n.tr(state.lang, "font_system"),
                            "geometric" to I18n.tr(state.lang, "font_geometric"),
                            "soft" to I18n.tr(state.lang, "font_soft"),
                            "mono" to I18n.tr(state.lang, "font_mono"),
                        ),
                        selected = state.uiFont,
                        palette = palette,
                        onSelect = vm::setUiFont,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = I18n.tr(state.lang, "ui_density_label"),
                        color = palette.textMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "compact" to I18n.tr(state.lang, "density_compact"),
                            "normal" to I18n.tr(state.lang, "density_normal"),
                            "spacious" to I18n.tr(state.lang, "density_spacious"),
                        ).forEach { (key, label) ->
                            val sel = state.uiDensity == key
                            Surface(
                                shape = RoundedCornerShape(uiShape.chip),
                                color = if (sel) palette.accent else palette.inputBg,
                                border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                onClick = { vm.setUiDensity(key) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp)) {
                                    Text(
                                        text = label,
                                        color = if (sel) Color.White else palette.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 3: Active Track in Library
                StudioSectionCard(title = I18n.tr(state.lang, "active_track_label"), palette = palette) {
                    StyleGrid2x2(
                        options = listOf(
                            "border" to I18n.tr(state.lang, "style_border"),
                            "theme_fill" to I18n.tr(state.lang, "style_theme_fill"),
                            "cover_fill" to I18n.tr(state.lang, "style_cover_fill"),
                            "cover_flow" to I18n.tr(state.lang, "style_cover_flow"),
                        ),
                        selected = state.activeTrackStyle,
                        palette = palette,
                        onSelect = vm::setActiveTrackStyle,
                    )
                }

                // Section 4: Mini-Player Style
                StudioSectionCard(title = I18n.tr(state.lang, "mini_style_label"), palette = palette) {
                    StyleGrid2x2(
                        options = listOf(
                            "default" to I18n.tr(state.lang, "style_default"),
                            "theme_fill" to I18n.tr(state.lang, "style_theme_fill"),
                            "cover_fill" to I18n.tr(state.lang, "style_cover_fill"),
                            "cover_flow" to I18n.tr(state.lang, "style_cover_flow"),
                        ),
                        selected = state.miniPlayerStyle,
                        palette = palette,
                        onSelect = vm::setMiniPlayerStyle,
                    )
                }

                // Section 5a: Full-Screen Player Layout (4 distinct skins!)
                StudioSectionCard(title = I18n.tr(state.lang, "player_layout_label"), palette = palette) {
                    StyleGrid2x2(
                        options = listOf(
                            "classic" to I18n.tr(state.lang, "playout_classic"),
                            "deck" to I18n.tr(state.lang, "playout_deck"),
                            "stream" to I18n.tr(state.lang, "playout_stream"),
                            "immersive" to I18n.tr(state.lang, "playout_immersive"),
                        ),
                        selected = state.playerLayout,
                        palette = palette,
                        onSelect = vm::setPlayerLayout,
                    )
                }

                // Section 5b: Full-Screen Player Background & Cover Flow Motion
                StudioSectionCard(title = I18n.tr(state.lang, "player_bg_label"), palette = palette) {
                    StyleGrid2x2(
                        options = listOf(
                            "flow" to I18n.tr(state.lang, "pbg_flow"),
                            "static" to I18n.tr(state.lang, "pbg_static"),
                            "theme" to I18n.tr(state.lang, "pbg_theme"),
                            "dark" to I18n.tr(state.lang, "pbg_dark"),
                        ),
                        selected = state.playerBgStyle,
                        palette = palette,
                        onSelect = vm::setPlayerBgStyle,
                    )

                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = I18n.tr(state.lang, "flow_motion_label"),
                        color = palette.textMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "playing" to I18n.tr(state.lang, "flow_playing"),
                            "always" to I18n.tr(state.lang, "flow_always"),
                            "off" to I18n.tr(state.lang, "flow_off"),
                        ).forEach { (key, label) ->
                            val sel = state.flowMotion == key
                            Surface(
                                shape = RoundedCornerShape(uiShape.chip),
                                color = if (sel) palette.accent else palette.inputBg,
                                border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                onClick = { vm.setFlowMotion(key) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp)) {
                                    Text(
                                        text = label,
                                        color = if (sel) Color.White else palette.textPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 6: Seekbar Styles (Player + Mini-Player)
                StudioSectionCard(title = I18n.tr(state.lang, "seekbar_label"), palette = palette) {
                    StyleGrid2x2(
                        options = listOf(
                            "sleek" to I18n.tr(state.lang, "seek_sleek"),
                            "waveform" to I18n.tr(state.lang, "seek_waveform"),
                            "squiggly" to I18n.tr(state.lang, "seek_squiggly"),
                            "slim" to I18n.tr(state.lang, "seek_slim"),
                        ),
                        selected = state.seekbarStyle,
                        palette = palette,
                        onSelect = vm::setSeekbarStyle,
                    )

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = I18n.tr(state.lang, "mini_seekbar_label"),
                        color = palette.textMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    StyleGrid2x2(
                        options = listOf(
                            "sleek" to I18n.tr(state.lang, "seek_sleek"),
                            "waveform" to I18n.tr(state.lang, "seek_waveform"),
                            "squiggly" to I18n.tr(state.lang, "seek_squiggly"),
                            "slim" to I18n.tr(state.lang, "seek_slim"),
                        ),
                        selected = state.miniSeekbarStyle,
                        palette = palette,
                        onSelect = vm::setMiniSeekbarStyle,
                    )
                }

                // Section 7: App Icon
                StudioSectionCard(title = I18n.tr(state.lang, "icon_label"), palette = palette) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AppIconManager.ICONS.forEach { opt ->
                            val sel = state.iconId == opt.id
                            Surface(
                                shape = RoundedCornerShape(uiShape.chip),
                                color = palette.inputBg,
                                border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) palette.accent else palette.cardBorder),
                                onClick = { vm.setIcon(opt.id) },
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(8.dp).width(60.dp),
                                ) {
                                    Image(
                                        painter = painterResource(opt.previewResId),
                                        contentDescription = opt.id,
                                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(if (uiShape.isSquare) 2.dp else 10.dp)),
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = I18n.tr(state.lang, opt.labelKey),
                                        color = palette.textPrimary,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 8: Share Studio Style Code (#9)
                StudioSectionCard(title = I18n.tr(state.lang, "style_code_title"), palette = palette) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val code = vm.exportStyleCode()
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cb?.setPrimaryClip(ClipData.newPlainText("SaveNook Style", code))
                                vm.showToast(I18n.tr(state.lang, "style_code_copied"))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = RoundedCornerShape(uiShape.chip),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(I18n.tr(state.lang, "style_code_copy"), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { importCodeText = ""; importCodeOpen = true },
                            border = BorderStroke(1.dp, palette.cardBorder),
                            shape = RoundedCornerShape(uiShape.chip),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(I18n.tr(state.lang, "style_code_import"), color = palette.textPrimary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // Section 9: Battery Saver / Reduced Motion
                Surface(
                    shape = RoundedCornerShape(uiShape.card),
                    color = uiStyle.cardColor(palette),
                    border = BorderStroke(1.dp, uiStyle.cardBorder(palette)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.toggleReducedMotion() }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = I18n.tr(state.lang, "reduced_motion_opt"),
                            color = palette.textPrimary,
                            fontSize = 13.5.sp,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Switch(
                            checked = state.reducedMotion,
                            onCheckedChange = { vm.toggleReducedMotion() },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }

        if (importCodeOpen) {
            AlertDialog(
                onDismissRequest = { importCodeOpen = false },
                containerColor = palette.card,
                title = { Text(I18n.tr(state.lang, "style_code_import"), color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = importCodeText,
                        onValueChange = { importCodeText = it },
                        placeholder = { Text(I18n.tr(state.lang, "style_code_placeholder"), color = palette.textMuted, fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (vm.importStyleCode(importCodeText)) importCodeOpen = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    ) { Text(I18n.tr(state.lang, "style_code_apply"), color = Color.White, fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { importCodeOpen = false }) {
                        Text(I18n.tr(state.lang, "del_cancel"), color = palette.textMuted)
                    }
                },
            )
        }
    }
}

@Composable
private fun StudioSectionCard(
    title: String,
    palette: AppPalette,
    content: @Composable () -> Unit,
) {
    val uiShape = LocalUiShape.current
    val uiStyle = LocalUiStyle.current
    Surface(
        shape = RoundedCornerShape(uiShape.card),
        color = uiStyle.cardColor(palette),
        border = BorderStroke(1.dp, uiStyle.cardBorder(palette)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, color = palette.accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun StyleGrid2x2(
    options: List<Pair<String, String>>,
    selected: String,
    palette: AppPalette,
    onSelect: (String) -> Unit,
) {
    val uiShape = LocalUiShape.current
    options.chunked(2).forEach { pair ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { (key, label) ->
                val sel = selected == key
                Surface(
                    shape = RoundedCornerShape(uiShape.chip),
                    color = if (sel) palette.accent.copy(alpha = 0.22f) else palette.inputBg,
                    border = BorderStroke(if (sel) 1.6.dp else 1.dp, if (sel) palette.accent else palette.cardBorder),
                    onClick = { onSelect(key) },
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        val swatchBrush = when (key) {
                            "theme_fill" -> Brush.horizontalGradient(listOf(palette.accent, palette.accentSecondary))
                            "cover_fill", "static" -> Brush.horizontalGradient(listOf(Color(0xFF6366F1), Color(0xFFEC4899)))
                            "cover_flow", "flow" -> Brush.horizontalGradient(listOf(Color(0xFF06B6D4), Color(0xFFA855F7), Color(0xFFF43F5E)))
                            "waveform" -> Brush.horizontalGradient(listOf(Color(0xFFFF6B35), palette.accent))
                            "squiggly" -> Brush.horizontalGradient(listOf(Color(0xFF2DD4BF), Color(0xFF38BDF8)))
                            "slim" -> Brush.horizontalGradient(listOf(palette.textMuted, palette.accent))
                            "dark" -> Brush.horizontalGradient(listOf(Color(0xFF0A0A0E), Color(0xFF1F1F2B)))
                            "deck" -> Brush.verticalGradient(listOf(Color(0xFF2B2B32), palette.accent))
                            "stream" -> Brush.verticalGradient(listOf(Color(0xFF14141A), Color.White))
                            "immersive" -> Brush.verticalGradient(listOf(Color(0xFF3A3A48), Color(0xFF0A0A0E)))
                            else -> Brush.horizontalGradient(listOf(palette.card, palette.accent))
                        }
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(swatchBrush)
                        )
                        Text(
                            text = label,
                            color = if (sel) palette.textPrimary else palette.textMuted,
                            fontSize = 12.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
