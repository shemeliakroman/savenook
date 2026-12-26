package com.shemeliak.ytdownloader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import java.io.File
import java.util.Locale

private val BgDark = Color(0xFF141418)
private val CardBg = Color(0xFF1E1E24)
private val CardBorder = Color(0xFF2B2B34)
private val InputBg = Color(0xFF18181D)
private val AccentRed = Color(0xFFE5383B)
private val KofiCoral = Color(0xFFFF5E5B)
private val OkGreen = Color(0xFF2BA84A)
private val TextPrimary = Color(0xFFF4F4F6)
private val TextMuted = Color(0xFF9A9AA6)

private const val KOFI_URL = "https://ko-fi.com/romashka12"

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#141418")),
        )
        super.onCreate(savedInstanceState)

        handleShareIntent(intent)
        addOnNewIntentListener { newIntent ->
            handleShareIntent(newIntent)
        }

        val scheme = darkColorScheme(
            primary = AccentRed,
            background = BgDark,
            surface = CardBg,
            onPrimary = Color.White,
            onBackground = TextPrimary,
            onSurface = TextPrimary,
        )

        setContent {
            MaterialTheme(colorScheme = scheme) {
                val state by vm.ui.collectAsState()
                val folderPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { treeUri ->
                    if (treeUri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                treeUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        vm.scanFolder(treeUri)
                    }
                }

                Box(modifier = Modifier.fillMaxSize().background(BgDark)) {
                    Scaffold(
                        containerColor = BgDark,
                        topBar = {
                            AppHeader(
                                state = state,
                                onSelectLang = vm::setLang,
                                onOpenSupport = {
                                    runCatching {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KOFI_URL)))
                                    }
                                }
                            )
                        },
                        bottomBar = {
                            Column(modifier = Modifier.navigationBarsPadding()) {
                                if (state.currentPlayerItem != null && !state.fullPlayerOpen) {
                                    InlineMiniPlayer(
                                        state = state,
                                        onTogglePlayPause = vm::togglePlayPause,
                                        onPrev = { vm.stepQueue(-1) },
                                        onNext = { vm.stepQueue(1) },
                                        onSeekTo = vm::seekTo,
                                        onExpand = vm::expandToFullPlayer,
                                        onClose = vm::stopPlayer,
                                    )
                                }
                                NavigationBar(
                                    containerColor = Color(0xFF19191F),
                                    tonalElevation = 0.dp,
                                ) {
                                    NavigationBarItem(
                                        selected = state.activeTab == 0,
                                        onClick = { vm.setActiveTab(0) },
                                        icon = { Icon(Icons.Default.Download, contentDescription = null) },
                                        label = {
                                            Text(
                                                text = I18n.tr(state.lang, "tab_download"),
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = Color.White,
                                            selectedTextColor = AccentRed,
                                            indicatorColor = AccentRed,
                                            unselectedIconColor = TextMuted,
                                            unselectedTextColor = TextMuted,
                                        )
                                    )
                                    val libLabel = if (state.totalLibraryCount > 0) {
                                        "${I18n.tr(state.lang, "tab_library")} (${state.totalLibraryCount})"
                                    } else {
                                        I18n.tr(state.lang, "tab_library")
                                    }
                                    NavigationBarItem(
                                        selected = state.activeTab == 1,
                                        onClick = { vm.setActiveTab(1) },
                                        icon = { Icon(Icons.Default.VideoLibrary, contentDescription = null) },
                                        label = { Text(libLabel, fontWeight = FontWeight.SemiBold) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = Color.White,
                                            selectedTextColor = AccentRed,
                                            indicatorColor = AccentRed,
                                            unselectedIconColor = TextMuted,
                                            unselectedTextColor = TextMuted,
                                        )
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (state.activeTab == 0) {
                                DownloadTab(
                                    state = state,
                                    vm = vm,
                                    onShareItem = ::shareMediaItem,
                                    onOpenExternal = ::openInExternalPlayer,
                                )
                            } else {
                                LibraryTab(
                                    state = state,
                                    vm = vm,
                                    onPickFolder = { folderPicker.launch(null) },
                                    onShareItem = ::shareMediaItem,
                                    onOpenExternal = ::openInExternalPlayer,
                                )
                            }
                        }
                    }

                    if (state.fullPlayerOpen && state.currentPlayerItem != null) {
                        PlayerScreen(
                            state = state,
                            exoPlayer = vm.exoPlayer,
                            onClose = vm::closeFullPlayer,
                            onTogglePlayPause = vm::togglePlayPause,
                            onSeekTo = vm::seekTo,
                            onSeekBy = vm::seekBy,
                            onStepQueue = vm::stepQueue,
                            onSelectQueueItem = { vm.playItem(it, forceFullScreen = true) },
                            onSetSpeed = vm::setPlaybackSpeed,
                            onToggleSubs = vm::toggleSubtitles,
                            onToggleAutoNext = vm::toggleAutoNext,
                            onOpenExternal = ::openInExternalPlayer,
                            onShare = ::shareMediaItem,
                        )
                    }

                    state.deleteTarget?.let { target ->
                        AlertDialog(
                            onDismissRequest = { vm.askRemoveItem(null) },
                            containerColor = CardBg,
                            titleContentColor = TextPrimary,
                            textContentColor = TextMuted,
                            title = { Text(I18n.tr(state.lang, "del_title"), fontWeight = FontWeight.Bold) },
                            text = { Text(I18n.tr(state.lang, "del_msg", "name" to target.title)) },
                            confirmButton = {
                                Button(
                                    onClick = { vm.confirmRemoveItem(deleteFromDevice = true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                                ) {
                                    Text(I18n.tr(state.lang, "del_from_disk"))
                                }
                            },
                            dismissButton = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = { vm.askRemoveItem(null) }) {
                                        Text(I18n.tr(state.lang, "del_cancel"), color = TextMuted)
                                    }
                                    OutlinedButton(
                                        onClick = { vm.confirmRemoveItem(deleteFromDevice = false) },
                                        border = BorderStroke(1.dp, CardBorder),
                                    ) {
                                        Text(I18n.tr(state.lang, "del_from_list"), color = TextPrimary)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                vm.handleSharedText(shared)
            }
        }
    }

    private fun resolveShareableUri(item: MediaItem): Uri? {
        return try {
            val raw = Uri.parse(item.uriString)
            if (raw.scheme == "file") {
                val f = File(raw.path ?: return null)
                FileProvider.getUriForFile(this, "${packageName}.provider", f)
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun openInExternalPlayer(item: MediaItem) {
        val uri = resolveShareableUri(item) ?: return
        val mime = LibraryRepo.mimeForExt(item.ext, item.kind)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(viewIntent, item.title))
        } catch (_: Exception) {
            Toast.makeText(this, item.displayName, Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareMediaItem(item: MediaItem) {
        val uri = resolveShareableUri(item) ?: return
        val mime = LibraryRepo.mimeForExt(item.ext, item.kind)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            clipData = ClipData.newRawUri(item.displayName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            startActivity(Intent.createChooser(sendIntent, item.title))
        }
    }
}

@Composable
private fun AppHeader(
    state: UiState,
    onSelectLang: (String) -> Unit,
    onOpenSupport: () -> Unit,
) {
    val context = LocalContext.current
    val appIconBitmap = remember {
        ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.toBitmap(96, 96)?.asImageBitmap()
    }
    var langMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgDark)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (appIconBitmap != null) {
            Image(
                bitmap = appIconBitmap,
                contentDescription = "YT Downloader",
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "YT Downloader",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = I18n.tr(state.lang, "subtitle"),
                color = TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardBg,
                border = BorderStroke(1.dp, CardBorder),
                onClick = { langMenuOpen = true },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = state.lang.uppercase(Locale.ROOT),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            DropdownMenu(
                expanded = langMenuOpen,
                onDismissRequest = { langMenuOpen = false },
                containerColor = CardBg,
            ) {
                I18n.LANGS.forEach { (code, label) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                color = if (code == state.lang) AccentRed else TextPrimary,
                                fontWeight = if (code == state.lang) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            langMenuOpen = false
                            onSelectLang(code)
                        }
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = KofiCoral,
            onClick = onOpenSupport,
        ) {
            Text(
                text = I18n.tr(state.lang, "support"),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun DownloadTab(
    state: UiState,
    vm: MainViewModel,
    onShareItem: (MediaItem) -> Unit,
    onOpenExternal: (MediaItem) -> Unit,
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // URL input + Paste
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.urlText,
                onValueChange = vm::onUrlChanged,
                placeholder = {
                    Text(
                        text = I18n.tr(state.lang, "url_placeholder"),
                        color = TextMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                maxLines = 3,
                trailingIcon = {
                    if (state.urlText.isNotEmpty()) {
                        IconButton(onClick = { vm.onUrlChanged("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextMuted)
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = InputBg,
                    unfocusedContainerColor = InputBg,
                    focusedBorderColor = AccentRed,
                    unfocusedBorderColor = CardBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = AccentRed,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            )

            Button(
                onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val pasted = cb?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (!pasted.isNullOrBlank()) {
                        vm.onUrlChanged(pasted.trim())
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = CardBg),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(I18n.tr(state.lang, "paste"), color = TextPrimary, fontSize = 13.sp)
            }
        }

        // Video Preview Card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CardBg,
            border = BorderStroke(1.dp, CardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 112.dp, height = 63.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF131317)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.previewThumbUrl != null) {
                        AsyncImage(
                            model = state.previewThumbUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (state.previewLoading) {
                        CircularProgressIndicator(
                            color = AccentRed,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        Icon(
                            imageVector = if (state.mode == "audio") Icons.Default.MusicNote else Icons.Default.Videocam,
                            contentDescription = null,
                            tint = TextMuted,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val pTitle = when {
                        state.detectedUrls.size > 1 -> I18n.tr(state.lang, "n_links", "n" to state.detectedUrls.size)
                        state.previewLoading -> I18n.tr(state.lang, "searching")
                        state.previewTitle.isNotBlank() -> state.previewTitle
                        state.detectedUrls.size == 1 -> state.detectedUrls.first()
                        else -> I18n.tr(state.lang, "preview_title")
                    }
                    val pMeta = when {
                        state.detectedUrls.size > 1 -> I18n.tr(state.lang, "one_by_one")
                        state.previewChannel.isNotBlank() -> state.previewChannel
                        else -> I18n.tr(state.lang, "preview_meta")
                    }
                    Text(
                        text = pTitle,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = pMeta,
                        color = TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Settings Card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CardBg,
            border = BorderStroke(1.dp, CardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Mode switch: Video / Audio
                Text(I18n.tr(state.lang, "what"), color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ModeButton(
                        selected = state.mode == "video",
                        label = I18n.tr(state.lang, "mode_video"),
                        onClick = { vm.setMode("video") },
                        modifier = Modifier.weight(1f),
                    )
                    ModeButton(
                        selected = state.mode == "audio",
                        label = I18n.tr(state.lang, "mode_audio"),
                        onClick = { vm.setMode("audio") },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Format chips
                Text(I18n.tr(state.lang, "format"), color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                val formats = if (state.mode == "video") {
                    listOf("mp4", "mkv", "webm")
                } else {
                    listOf("mp3", "m4a", "opus", "flac", "wav")
                }
                val selectedFmt = if (state.mode == "video") state.videoFormat else state.audioFormat
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    formats.forEach { fmt ->
                        ChoicePill(
                            selected = selectedFmt == fmt,
                            label = fmt.uppercase(Locale.ROOT),
                            onClick = {
                                if (state.mode == "video") vm.setVideoFormat(fmt) else vm.setAudioFormat(fmt)
                            }
                        )
                    }
                }

                // Quality chips
                Text(I18n.tr(state.lang, "quality"), color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                val qualities = if (state.mode == "video") {
                    listOf(
                        "best" to I18n.tr(state.lang, "best"),
                        "2160" to "4K",
                        "1440" to "2K",
                        "1080" to "1080p",
                        "720" to "720p",
                        "480" to "480p",
                        "360" to "360p",
                    )
                } else {
                    listOf(
                        "best" to I18n.tr(state.lang, "best"),
                        "320" to "320 kbps",
                        "256" to "256 kbps",
                        "192" to "192 kbps",
                        "128" to "128 kbps",
                    )
                }
                val selectedQ = if (state.mode == "video") state.videoQuality else state.audioQuality
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    qualities.forEach { (qKey, qLabel) ->
                        ChoicePill(
                            selected = selectedQ == qKey,
                            label = qLabel,
                            onClick = {
                                if (state.mode == "video") vm.setVideoQuality(qKey) else vm.setAudioQuality(qKey)
                            }
                        )
                    }
                }

                // Extra options
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OptionChip(
                        checked = state.embedThumbTags,
                        label = I18n.tr(state.lang, "thumb_tags"),
                        onClick = vm::toggleThumbTags,
                    )
                    if (state.mode == "video") {
                        OptionChip(
                            checked = state.embedSubs,
                            label = I18n.tr(state.lang, "subs"),
                            onClick = vm::toggleSubs,
                        )
                        OptionChip(
                            checked = state.h264Compat,
                            label = I18n.tr(state.lang, "compat"),
                            onClick = vm::toggleCompat,
                        )
                    }
                    OptionChip(
                        checked = state.wholePlaylist,
                        label = I18n.tr(state.lang, "playlist"),
                        onClick = vm::toggleWholePlaylist,
                    )
                }
            }
        }

        // Download / Stop Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { if (state.downloading) vm.cancelDownload() else vm.startDownload() },
                enabled = !state.stopping,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.downloading) Color(0xFF3A3A44) else AccentRed,
                ),
                shape = RoundedCornerShape(13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = when {
                        state.stopping -> I18n.tr(state.lang, "stopping")
                        state.downloading -> I18n.tr(state.lang, "stop")
                        else -> I18n.tr(state.lang, "download")
                    },
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Progress + Status
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.downloading) {
                if (state.progress < 0f) {
                    LinearProgressIndicator(
                        color = AccentRed,
                        trackColor = CardBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        color = AccentRed,
                        trackColor = CardBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }
            }
            Text(
                text = state.statusText,
                color = when {
                    state.statusIsError -> Color(0xFFFF6B6B)
                    state.lastDownloadedItem != null && !state.downloading -> OkGreen
                    else -> TextMuted
                },
                fontSize = 13.sp,
            )
        }

        // Post-download quick card
        state.lastDownloadedItem?.takeIf { !state.downloading }?.let { doneItem ->
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = CardBg,
                border = BorderStroke(1.dp, OkGreen.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = doneItem.title,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${doneItem.ext} · ${MainViewModel.formatSize(doneItem.sizeBytes)}",
                            color = TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                    Button(
                        onClick = { vm.playItem(doneItem) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(I18n.tr(state.lang, "play_now"), fontSize = 12.sp)
                    }
                    IconButton(onClick = { onOpenExternal(doneItem) }) {
                        Icon(Icons.Default.OpenInNew, contentDescription = I18n.tr(state.lang, "open_ext"), tint = TextPrimary)
                    }
                    IconButton(onClick = { onShareItem(doneItem) }) {
                        Icon(Icons.Default.Share, contentDescription = I18n.tr(state.lang, "share"), tint = TextPrimary)
                    }
                }
            }
        }

        // Engine footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.engineReady) "FFmpeg ✓  ·  QuickJS ✓" else I18n.tr(state.lang, "init_engine"),
                color = TextMuted,
                fontSize = 12.sp,
            )
            Text(
                text = I18n.tr(state.lang, state.updateStatusKey, "v" to state.ytdlpVersion),
                color = if (state.updateStatusKey == "upd_ready" || state.updateStatusKey == "upd_latest") OkGreen else TextMuted,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = !state.updatingYtDlp && !state.downloading) {
                        vm.manualUpdateYtDlp()
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun LibraryTab(
    state: UiState,
    vm: MainViewModel,
    onPickFolder: () -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onOpenExternal: (MediaItem) -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Search bar
        OutlinedTextField(
            value = state.libQuery,
            onValueChange = vm::setLibQuery,
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted) },
            trailingIcon = {
                if (state.libQuery.isNotEmpty()) {
                    IconButton(onClick = { vm.setLibQuery("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextMuted)
                    }
                }
            },
            placeholder = { Text(I18n.tr(state.lang, "lib_search"), color = TextMuted, fontSize = 13.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = InputBg,
                unfocusedContainerColor = InputBg,
                focusedBorderColor = AccentRed,
                unfocusedBorderColor = CardBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                cursorColor = AccentRed,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        // Filter pills + Sort dropdown
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "all" to I18n.tr(state.lang, "lib_all"),
                    "video" to I18n.tr(state.lang, "lib_video"),
                    "audio" to I18n.tr(state.lang, "lib_audio"),
                ).forEach { (key, label) ->
                    ChoicePill(
                        selected = state.libFilter == key,
                        label = label,
                        onClick = { vm.setLibFilter(key) }
                    )
                }
            }

            Box {
                val sortLabelKey = when (state.libSort) {
                    "oldest" -> "sort_oldest"
                    "name" -> "sort_name"
                    "size" -> "sort_size"
                    else -> "sort_newest"
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardBg,
                    border = BorderStroke(1.dp, CardBorder),
                    onClick = { sortMenuOpen = true },
                ) {
                    Text(
                        text = "${I18n.tr(state.lang, sortLabelKey)} ▾",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                    containerColor = CardBg,
                ) {
                    listOf(
                        "newest" to "sort_newest",
                        "oldest" to "sort_oldest",
                        "name" to "sort_name",
                        "size" to "sort_size",
                    ).forEach { (sKey, trKey) ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = I18n.tr(state.lang, trKey),
                                    color = if (state.libSort == sKey) AccentRed else TextPrimary,
                                )
                            },
                            onClick = {
                                sortMenuOpen = false
                                vm.setLibSort(sKey)
                            }
                        )
                    }
                }
            }
        }

        // Stats + Folder & Refresh actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val statsText = if (state.scanningCount != null) {
                I18n.tr(state.lang, "lib_scanning", "n" to state.scanningCount)
            } else {
                I18n.tr(
                    state.lang,
                    "lib_stats",
                    "n" to state.libraryItems.size,
                    "size" to MainViewModel.formatSize(state.totalLibraryBytes),
                )
            }
            Text(text = statsText, color = TextMuted, fontSize = 12.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = CardBg,
                    border = BorderStroke(1.dp, CardBorder),
                    onClick = onPickFolder,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(I18n.tr(state.lang, "lib_add_folder"), color = TextPrimary, fontSize = 12.sp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = CardBg,
                    border = BorderStroke(1.dp, CardBorder),
                    onClick = vm::refreshLibrary,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(I18n.tr(state.lang, "lib_refresh"), color = TextPrimary, fontSize = 12.sp)
                    }
                }
            }
        }

        if (state.libraryItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    val emptyTitle = if (state.totalLibraryCount == 0) {
                        I18n.tr(state.lang, "lib_empty_title")
                    } else {
                        I18n.tr(state.lang, "lib_no_match")
                    }
                    Text(emptyTitle, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (state.totalLibraryCount == 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = I18n.tr(state.lang, "lib_empty_sub"),
                            color = TextMuted,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onPickFolder,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentRed),
                            shape = RoundedCornerShape(11.dp),
                        ) {
                            Text(I18n.tr(state.lang, "lib_pick_folder"))
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.libraryItems, key = { it.id }) { item ->
                    val isCurrent = state.currentPlayerItem?.id == item.id
                    LibraryCard(
                        item = item,
                        lang = state.lang,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && state.isPlaying,
                        onPlay = { vm.playItem(item) },
                        onRedownload = { vm.redownloadItem(item) },
                        onShare = { onShareItem(item) },
                        onOpenExternal = { onOpenExternal(item) },
                        onDelete = { vm.askRemoveItem(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryCard(
    item: MediaItem,
    lang: String,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onRedownload: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = CardBg,
        border = BorderStroke(1.dp, if (isCurrent) AccentRed else CardBorder),
        onClick = { if (item.exists) onPlay() },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 104.dp, height = 59.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF121216)),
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
                        imageVector = if (item.kind == "audio") Icons.Default.MusicNote else Icons.Default.Videocam,
                        contentDescription = null,
                        tint = TextMuted,
                    )
                }
                if (item.durationSec > 0L) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = MainViewModel.formatDuration(item.durationSec),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                val sub = if (!item.exists) {
                    I18n.tr(lang, "lib_missing")
                } else {
                    listOfNotNull(
                        item.channel.takeIf { it.isNotBlank() },
                        item.ext.takeIf { it.isNotBlank() },
                        item.resolution.takeIf { it.isNotBlank() },
                        MainViewModel.formatSize(item.sizeBytes),
                    ).joinToString(" · ")
                }
                Text(
                    text = sub,
                    color = if (!item.exists) Color(0xFFFF6B6B) else TextMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(6.dp))

            if (item.exists) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (isCurrent) AccentRed else Color(0xFF2B2B34),
                    onClick = onPlay,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onOpenExternal, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                }
            } else if (item.sourceUrl != null) {
                TextButton(onClick = onRedownload) {
                    Text(I18n.tr(lang, "lib_redownload"), color = AccentRed, fontSize = 12.sp)
                }
            }

            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun InlineMiniPlayer(
    state: UiState,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
) {
    val item = state.currentPlayerItem ?: return
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val totalMs = state.durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) {
        dragFraction
    } else {
        (state.positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }
    val curSec = ((fraction * totalMs).toLong() / 1000L).coerceAtLeast(0L)
    val totSec = (state.durationMs / 1000L).coerceAtLeast(item.durationSec)

    Surface(
        color = Color(0xFF1B1B22),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF111115))
                        .clickable { onExpand() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.thumbPath != null && File(item.thumbPath).exists()) {
                        AsyncImage(
                            model = File(item.thumbPath),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = AccentRed)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onExpand() }
                ) {
                    Text(
                        text = item.title,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(item.channel.takeIf { it.isNotBlank() }, item.ext).joinToString(" · "),
                        color = TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(onClick = onPrev, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Prev", tint = TextPrimary)
                }
                Surface(
                    shape = CircleShape,
                    color = AccentRed,
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = TextPrimary)
                }
                IconButton(onClick = onExpand, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.OpenInFull, contentDescription = "Expand", tint = TextMuted, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(MainViewModel.formatDuration(curSec), color = TextMuted, fontSize = 11.sp)
                Slider(
                    value = fraction,
                    onValueChange = { v ->
                        dragging = true
                        dragFraction = v
                    },
                    onValueChangeFinished = {
                        val target = (dragFraction * totalMs).toLong()
                        dragging = false
                        onSeekTo(target)
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = AccentRed,
                        activeTrackColor = AccentRed,
                        inactiveTrackColor = CardBorder,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .height(26.dp),
                )
                Text(MainViewModel.formatDuration(totSec), color = TextMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ModeButton(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) AccentRed else InputBg,
        border = BorderStroke(1.dp, if (selected) AccentRed else CardBorder),
        onClick = onClick,
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 10.dp),
        ) {
            Text(
                text = label,
                color = if (selected) Color.White else TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ChoicePill(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) AccentRed else InputBg,
        border = BorderStroke(1.dp, if (selected) AccentRed else CardBorder),
        onClick = onClick,
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun OptionChip(
    checked: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = checked,
        onClick = onClick,
        label = { Text(label, fontSize = 12.sp) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = AccentRed.copy(alpha = 0.22f),
            selectedLabelColor = Color.White,
            containerColor = InputBg,
            labelColor = TextMuted,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = checked,
            borderColor = CardBorder,
            selectedBorderColor = AccentRed,
        )
    )
}
