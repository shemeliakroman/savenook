package com.shemeliak.ytdownloader

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * Compact floating Quick Share Sheet (#10) for Android Share -> SaveNook AND Floating 1-Click Button.
 * Supports reading freshly-copied clipboard links once focused (Android 10-15 safe) AND true instant
 * background downloads without confirmation when EXTRA_INSTANT_MODE is set.
 */
class QuickShareActivity : ComponentActivity() {
    companion object {
        const val EXTRA_SHARED_URL = "extra_shared_url"
        const val EXTRA_READ_CLIPBOARD = "extra_read_clipboard"
        const val EXTRA_INSTANT_MODE = "extra_instant_mode" // "audio" | "video"
    }

    private var waitingForClipboardFocus = false
    private var handledStart = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val readClip = intent?.getBooleanExtra(EXTRA_READ_CLIPBOARD, false) == true
        val rawText = intent?.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val urls = MainViewModel.extractUrls(rawText)

        if (urls.isNotEmpty()) {
            handledStart = true
            proceedWithUrls(rawText, urls)
        } else if (readClip) {
            // Defer clipboard read until onWindowFocusChanged(true) so Android 10+ grants clipboard access
            waitingForClipboardFocus = true
        } else {
            openFullApp(rawText)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && waitingForClipboardFocus && !handledStart) {
            waitingForClipboardFocus = false
            handledStart = true
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = runCatching {
                cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            }.getOrDefault("")
            val urls = MainViewModel.extractUrls(clipText)
            if (urls.isEmpty()) {
                val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
                val langPref = prefs.getString("lang", I18n.LANG_AUTO) ?: I18n.LANG_AUTO
                val lang = if (langPref == I18n.LANG_AUTO) I18n.detectLang() else langPref
                Toast.makeText(applicationContext, I18n.tr(lang, "float_no_link"), Toast.LENGTH_SHORT).show()
                finish()
                return
            }
            proceedWithUrls(clipText, urls)
        }
    }

    private fun proceedWithUrls(rawText: String, urls: List<String>) {
        val targetUrl = urls.first()
        val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
        val langPref = prefs.getString("lang", I18n.LANG_AUTO) ?: I18n.LANG_AUTO
        val lang = if (langPref == I18n.LANG_AUTO) I18n.detectLang() else langPref
        val themeId = prefs.getString("theme", "dark") ?: "dark"
        val uiShape = prefs.getString("ui_shape", "rounded") ?: "rounded"
        val palette = ThemeSystem.resolvePalette(this, themeId)
        val initialPlat = PlatformResolver.detectPlatform(targetUrl)

        DownloadManager.ensureInit(application, LibraryRepo.getInstance(application))

        // True 1-click instant background download mode (no dialog!)
        val instantMode = intent?.getStringExtra(EXTRA_INSTANT_MODE)
        if (instantMode == "audio" || instantMode == "video") {
            val ckFile = File(filesDir, "cookies.txt")
            val params = DownloadParams(
                urls = urls,
                mode = instantMode,
                videoFormat = prefs.getString("vfmt", "mp4") ?: "mp4",
                videoQuality = prefs.getString("vq", "best") ?: "best",
                audioFormat = prefs.getString("afmt", "mp3") ?: "mp3",
                audioQuality = prefs.getString("aq", "best") ?: "best",
                embedThumbTags = prefs.getBoolean("thumb", true),
                embedSubs = false,
                wholePlaylist = false,
                h264Compat = prefs.getBoolean("compat", true),
                lang = lang,
                previewTitle = initialPlat.label,
                previewChannel = "",
                sponsorBlock = prefs.getBoolean("sponsorblock", false),
                loudnorm = prefs.getBoolean("loudnorm", false),
                cookiesFilePath = if (ckFile.exists()) ckFile.absolutePath else null,
                audioLang = prefs.getString("audio_lang", "auto") ?: "auto",
                subLang = prefs.getString("sub_lang", "auto") ?: "auto",
                turboFragments = prefs.getInt("turbo_fragments", 4),
            )
            val wifiOnly = prefs.getBoolean("wifi_only", false)
            val started = DownloadManager.enqueueOrStart(
                applicationContext,
                params,
                wifiOnly = wifiOnly,
                bypassWifi = false,
            )
            if (!started) {
                Toast.makeText(applicationContext, I18n.tr(lang, "wifi_only_blocked"), Toast.LENGTH_LONG).show()
                openFullApp(rawText)
                return
            }
            Toast.makeText(applicationContext, I18n.tr(lang, "quick_started"), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val isSq = uiShape == "square"
        val sheetCorner = if (isSq) 4.dp else 22.dp
        val cardCorner = if (isSq) 2.dp else 12.dp
        val pillCorner = if (isSq) 2.dp else 9.dp

        setContent {
            val scheme = if (palette.isLight) {
                lightColorScheme(primary = palette.accent, background = palette.bg, surface = palette.card)
            } else {
                darkColorScheme(primary = palette.accent, background = palette.bg, surface = palette.card)
            }

            var mode by remember {
                mutableStateOf(if (initialPlat.preferAudio) "audio" else (prefs.getString("mode", "video") ?: "video"))
            }
            var audioFormat by remember { mutableStateOf(prefs.getString("afmt", "mp3") ?: "mp3") }
            var videoQuality by remember { mutableStateOf(prefs.getString("vq", "best") ?: "best") }
            var previewLoading by remember { mutableStateOf(true) }
            var previewTitle by remember { mutableStateOf("") }
            var previewChannel by remember { mutableStateOf("") }
            var previewThumb by remember { mutableStateOf<String?>(null) }
            var platform by remember { mutableStateOf(initialPlat) }

            LaunchedEffect(targetUrl) {
                if (!PlatformResolver.isMusicResolverUrl(targetUrl)) {
                    launch(Dispatchers.IO) { DownloadManager.prefetchUrl(targetUrl) }
                }
                launch(Dispatchers.IO) {
                    val fp = PlatformResolver.fetchFastPreview(targetUrl)
                    if (fp != null) {
                        fp.spotify?.let { DownloadManager.cacheSpotifyCollection(targetUrl, it) }
                        platform = fp.platform
                        previewTitle = fp.title
                        previewChannel = fp.channel
                        previewThumb = fp.thumbUrl ?: fp.thumbFallbackUrl
                    }
                    previewLoading = false
                }
            }

            MaterialTheme(colorScheme = scheme) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                        ) { finish() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        shape = RoundedCornerShape(topStart = sheetCorner, topEnd = sheetCorner),
                        color = palette.card,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        shadowElevation = 18.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                            ) {},
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("SaveNook", color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Surface(shape = RoundedCornerShape(if (isSq) 2.dp else 6.dp), color = Color(platform.colorHex)) {
                                        Text(platform.label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                                IconButton(onClick = { finish() }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textMuted)
                                }
                            }

                            // Preview card
                            Surface(
                                shape = RoundedCornerShape(cardCorner),
                                color = palette.inputBg,
                                border = BorderStroke(1.dp, palette.cardBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 88.dp, height = 50.dp)
                                            .clip(RoundedCornerShape(if (isSq) 2.dp else 8.dp))
                                            .background(Color(0xFF121216)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (previewThumb != null) {
                                            AsyncImage(model = previewThumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        } else if (previewLoading) {
                                            CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                        } else {
                                            Icon(if (mode == "audio") Icons.Default.MusicNote else Icons.Default.Videocam, contentDescription = null, tint = palette.textMuted)
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = when {
                                                urls.size > 1 -> I18n.tr(lang, "n_links", "n" to urls.size)
                                                previewTitle.isNotBlank() -> previewTitle
                                                previewLoading -> I18n.tr(lang, "searching")
                                                else -> targetUrl
                                            },
                                            color = palette.textPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (previewChannel.isNotBlank()) {
                                            Text(previewChannel, color = palette.textMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }

                            // Quick Video / Audio toggle
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("audio" to "mode_audio", "video" to "mode_video").forEach { (k, tk) ->
                                    val sel = mode == k
                                    Surface(
                                        shape = RoundedCornerShape(cardCorner),
                                        color = if (sel) palette.accent else palette.inputBg,
                                        border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                        onClick = { mode = k },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 9.dp)) {
                                            Text(I18n.tr(lang, tk), color = if (sel) Color.White else palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }

                            // Quick format / quality pills
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (mode == "audio") {
                                    listOf("mp3", "m4a", "opus", "flac").forEach { fmt ->
                                        val sel = audioFormat == fmt
                                        Surface(
                                            shape = RoundedCornerShape(pillCorner),
                                            color = if (sel) palette.accent else palette.inputBg,
                                            border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                            onClick = { audioFormat = fmt },
                                        ) {
                                            Text(
                                                fmt.uppercase(Locale.ROOT),
                                                color = if (sel) Color.White else palette.textPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            )
                                        }
                                    }
                                } else {
                                    listOf("best" to I18n.tr(lang, "best"), "1080" to "1080p", "720" to "720p", "480" to "480p").forEach { (q, lbl) ->
                                        val sel = videoQuality == q
                                        Surface(
                                            shape = RoundedCornerShape(pillCorner),
                                            color = if (sel) palette.accent else palette.inputBg,
                                            border = BorderStroke(1.dp, if (sel) palette.accent else palette.cardBorder),
                                            onClick = { videoQuality = q },
                                        ) {
                                            Text(
                                                lbl,
                                                color = if (sel) Color.White else palette.textPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            // Primary Download in Background + Open in App buttons
                            Button(
                                onClick = {
                                    val ckFile = File(filesDir, "cookies.txt")
                                    val params = DownloadParams(
                                        urls = urls,
                                        mode = mode,
                                        videoFormat = prefs.getString("vfmt", "mp4") ?: "mp4",
                                        videoQuality = videoQuality,
                                        audioFormat = audioFormat,
                                        audioQuality = prefs.getString("aq", "best") ?: "best",
                                        embedThumbTags = prefs.getBoolean("thumb", true),
                                        embedSubs = false,
                                        wholePlaylist = false,
                                        h264Compat = prefs.getBoolean("compat", true),
                                        lang = lang,
                                        previewTitle = previewTitle,
                                        previewChannel = previewChannel,
                                        sponsorBlock = prefs.getBoolean("sponsorblock", false),
                                        loudnorm = prefs.getBoolean("loudnorm", false),
                                        cookiesFilePath = if (ckFile.exists()) ckFile.absolutePath else null,
                                        audioLang = prefs.getString("audio_lang", "auto") ?: "auto",
                                        subLang = prefs.getString("sub_lang", "auto") ?: "auto",
                                        turboFragments = prefs.getInt("turbo_fragments", 4),
                                    )
                                    val wifiOnly = prefs.getBoolean("wifi_only", false)
                                    val started = DownloadManager.enqueueOrStart(
                                        applicationContext,
                                        params,
                                        wifiOnly = wifiOnly,
                                        bypassWifi = false,
                                    )
                                    if (!started) {
                                        Toast.makeText(applicationContext, I18n.tr(lang, "wifi_only_blocked"), Toast.LENGTH_LONG).show()
                                        openFullApp(rawText)
                                        return@Button
                                    }
                                    Toast.makeText(applicationContext, I18n.tr(lang, "quick_started"), Toast.LENGTH_SHORT).show()
                                    finish()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                shape = RoundedCornerShape(cardCorner),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text(I18n.tr(lang, "quick_dl_bg"), color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = { openFullApp(rawText) },
                                border = BorderStroke(1.dp, palette.cardBorder),
                                shape = RoundedCornerShape(cardCorner),
                                modifier = Modifier.fillMaxWidth().height(42.dp),
                            ) {
                                Text(I18n.tr(lang, "quick_open_app"), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun openFullApp(rawText: String) {
        val i = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SHARED_URL, rawText)
        }
        startActivity(i)
        finish()
    }
}
