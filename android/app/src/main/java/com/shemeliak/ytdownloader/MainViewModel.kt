package com.shemeliak.ytdownloader

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class UiState(
    val langPref: String = I18n.LANG_AUTO,
    val lang: String = I18n.detectLang(),
    val themeId: String = "dark",
    val iconId: String = "classic",
    val activeTrackStyle: String = "border", // border | theme_fill | cover_fill | cover_flow
    val miniPlayerStyle: String = "default", // default | theme_fill | cover_fill | cover_flow
    val playerBgStyle: String = "flow",      // flow | static | theme | dark
    val playerLayout: String = "classic",    // classic | deck | stream | immersive
    val uiShape: String = "rounded",         // rounded | square
    val coverStyle: String = "standard",     // standard | vinyl | borderless
    val glassMode: Boolean = false,
    val uiFont: String = "system",           // system | geometric | soft | mono
    val uiDensity: String = "normal",        // compact | normal | spacious
    val flowMotion: String = "playing",      // playing | always | off
    val seekbarStyle: String = "sleek",      // sleek | waveform | squiggly | slim
    val miniSeekbarStyle: String = "sleek",  // sleek | waveform | squiggly | slim
    val reducedMotion: Boolean = false,
    val currentWaveform: List<Float> = emptyList(),
    val studioOpen: Boolean = false,
    val wifiOnly: Boolean = false,
    val gesturesEnabled: Boolean = true,
    val resumeEnabled: Boolean = true,
    val crossfadeSec: Int = 0,
    val audioFxEnabled: Boolean = true,
    val audioFxPreset: String = "normal",    // normal | slowed | nightcore | space8d | custom
    val playbackPitch: Float = 1.0f,
    val reverbPct: Int = 0,
    val eqPreset: String = "flat",
    val eqBands: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoost: Int = 0,
    val sleepFadeOut: Boolean = true,
    val shakeToSkip: Boolean = false,
    val shakeSensitivity: String = "med",    // low | med | high
    val turboFragments: Int = 4,             // 1 | 4 | 8
    val swipeActionsEnabled: Boolean = true,
    val swipeLeftAction: String = "play_next", // play_next | favorite | playlist | off
    val swipeRightAction: String = "playlist", // play_next | favorite | playlist | off
    val floatingBtnEnabled: Boolean = false,
    val floatingBtnAction: String = "sheet",   // sheet | audio | video
    val floatingBtnAutohide: Boolean = true,
    val overlayPermGranted: Boolean = false,
    val libGroupBy: String = "none",           // none | folder | artist | recent | top
    val libGroupBarOpen: Boolean = false,
    val upNextDrawerEnabled: Boolean = true,
    val initialLibraryLoaded: Boolean = false,
    val allAudioItems: List<MediaItem> = emptyList(),
    val playlistPickerOpen: Boolean = false,
    val playlistPickerLoading: Boolean = false,
    val playlistPickerTitle: String = "",
    val playlistPickerEntries: List<PlaylistEntry> = emptyList(),
    val playlistPickerSelected: Set<String> = emptySet(),
    val playlistPickerAutoCreate: Boolean = true,
    val cutterTarget: MediaItem? = null,
    val cutterWaveform: List<Float> = emptyList(),
    val cutterBusy: Boolean = false,
    val lyricsEditorOpen: Boolean = false,
    val loudnorm: Boolean = false,
    val autoLyrics: Boolean = true,
    val cookiesLoaded: Boolean = false,
    val audioLang: String = "auto",
    val subLang: String = "auto",
    val dupWarnEnabled: Boolean = true,
    val duplicateItem: MediaItem? = null,
    val shuffle: Boolean = false,
    val repeatMode: String = "off", // off | all | one
    val sleepEndMs: Long = 0L,
    val sleepEndTrack: Boolean = false,
    val lyricsResult: LyricsResult = LyricsResult(),
    val lyricsLoading: Boolean = false,
    val playlists: List<UserPlaylist> = emptyList(),
    val activePlaylistId: String? = null,
    val syncedPlaylists: List<SyncedPlaylist> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val stats: UsageStats = UsageStats(),
    val storage: StorageBreakdown = StorageBreakdown(),
    val editTagTarget: MediaItem? = null,
    val wifiServerRunning: Boolean = false,
    val wifiServerUrl: String = "",
    val wifiPullBusy: Boolean = false,
    val wifiPullMessage: String = "",
    val availableAudioTracks: List<Pair<Int, String>> = emptyList(),
    val settingsOpen: Boolean = false,
    val cacheSizeBytes: Long = 0L,
    val activeTab: Int = 0,
    val startTab: Int = 0,
    val libLayout: String = "normal", // compact | normal | grid
    val libSource: String = "all", // all | downloaded | device
    val hasDeviceItems: Boolean = false,
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val toastMessage: String? = null,
    val urlText: String = "",
    val detectedUrls: List<String> = emptyList(),
    val previewLoading: Boolean = false,
    val previewTitle: String = "",
    val previewChannel: String = "",
    val previewThumbUrl: String? = null,
    val previewPlatform: PlatformInfo? = null,
    val previewTrackCount: Int = 0,
    // Search
    val searchSource: String = "yt",
    val searchLoading: Boolean = false,
    val searchVisible: Boolean = false,
    val searchResults: List<SearchResult> = emptyList(),
    // Download options
    val mode: String = "video",
    val videoFormat: String = "mp4",
    val videoQuality: String = "best",
    val audioFormat: String = "mp3",
    val audioQuality: String = "best",
    val embedThumbTags: Boolean = true,
    val embedSubs: Boolean = false,
    val wholePlaylist: Boolean = false,
    val h264Compat: Boolean = true,
    val sponsorBlock: Boolean = false,
    val trimFrom: String = "",
    val trimTo: String = "",
    val wifiBlockedParams: DownloadParams? = null,
    // Engine & queue
    val engineReady: Boolean = false,
    val ytdlpVersion: String = "…",
    val updateStatusKey: String = "upd_btn",
    val updatingYtDlp: Boolean = false,
    val downloading: Boolean = false,
    val stopping: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val statusIsError: Boolean = false,
    val lastDownloadedItem: MediaItem? = null,
    val queue: List<QueuedDownload> = emptyList(),
    val appUpdateTag: String? = null,
    val appUpdateUrl: String? = null,
    val appUpdateApkUrl: String? = null,
    val appUpdateApkName: String? = null,
    val appUpdateApkSize: Long = 0L,
    val appUpdateApkSha256: String? = null,
    val appUpdateNotes: String = "",
    val appUpdateDialogOpen: Boolean = false,
    val appUpdateChecking: Boolean = false,
    val appUpdateDownloading: Boolean = false,
    val appUpdateProgress: Float = 0f,
    val appUpdateDownloadedBytes: Long = 0L,
    val appUpdateTotalBytes: Long = 0L,
    val appUpdateError: String? = null,
    val appUpdateReadyPath: String? = null,
    // Library
    val libFilter: String = "all",
    val libQuery: String = "",
    val libSort: String = "newest",
    val libraryItems: List<MediaItem> = emptyList(),
    val totalLibraryCount: Int = 0,
    val totalLibraryBytes: Long = 0L,
    val scanningCount: Int? = null,
    val deleteTarget: MediaItem? = null,
    // Player
    val currentPlayerItem: MediaItem? = null,
    val fullPlayerOpen: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val subtitlesEnabled: Boolean = true,
    val hasSubtitles: Boolean = false,
    val autoNext: Boolean = true,
    val playerQueue: List<MediaItem> = emptyList(),
)

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
    val libraryRepo = LibraryRepo.getInstance(app)

    private val initialLangPref = prefs.getString("lang", I18n.LANG_AUTO)
        ?.takeIf { it == I18n.LANG_AUTO || I18n.LANGS.containsKey(it) }
        ?: I18n.LANG_AUTO
    private val initialLang = if (initialLangPref == I18n.LANG_AUTO) I18n.detectLang() else initialLangPref

    private val initialStartTab = prefs.getInt("start_tab", 0).coerceIn(0, 1)
    private val initialLibSort = prefs.getString("lib_sort", "newest") ?: "newest"
    private val initialRestoredItem: MediaItem? = prefs.getString("last_track_id", null)
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { libraryRepo.get(it) }.getOrNull() }
        ?.takeIf { it.exists && it.kind == "audio" }
    private val initialRestoredPosMs: Long = initialRestoredItem?.let { item ->
        val savedPos = prefs.getLong("last_track_pos_ms", 0L).coerceAtLeast(0L)
        val durMs = item.durationSec * 1000L
        if (durMs > 5_000L && savedPos >= durMs - 2_000L) 0L
        else savedPos.coerceIn(0L, if (durMs > 0L) durMs else savedPos)
    } ?: 0L

    private val _ui = MutableStateFlow(
        UiState(
            langPref = initialLangPref,
            lang = initialLang,
            activeTab = initialStartTab,
            startTab = initialStartTab,
            libLayout = prefs.getString("lib_layout", "normal") ?: "normal",
            libSort = initialLibSort,
            themeId = prefs.getString("theme", "dark") ?: "dark",
            iconId = prefs.getString("icon", "classic") ?: "classic",
            activeTrackStyle = prefs.getString("active_track_style", "border") ?: "border",
            miniPlayerStyle = prefs.getString("mini_player_style", "default") ?: "default",
            playerBgStyle = prefs.getString("player_bg_style", "flow") ?: "flow",
            playerLayout = prefs.getString("player_layout", "classic") ?: "classic",
            uiShape = prefs.getString("ui_shape", "rounded") ?: "rounded",
            coverStyle = prefs.getString("cover_style", "standard") ?: "standard",
            glassMode = prefs.getBoolean("glass_mode", false),
            uiFont = prefs.getString("ui_font", "system") ?: "system",
            uiDensity = prefs.getString("ui_density", "normal") ?: "normal",
            flowMotion = prefs.getString("flow_motion", "playing") ?: "playing",
            seekbarStyle = prefs.getString("seekbar_style", "sleek") ?: "sleek",
            miniSeekbarStyle = prefs.getString("mini_seekbar_style", "sleek") ?: "sleek",
            reducedMotion = prefs.getBoolean("reduced_motion", false),
            wifiOnly = prefs.getBoolean("wifi_only", false),
            gesturesEnabled = prefs.getBoolean("gestures", true),
            resumeEnabled = prefs.getBoolean("resume_pos", true),
            mode = prefs.getString("mode", "video") ?: "video",
            videoFormat = prefs.getString("vfmt", "mp4") ?: "mp4",
            videoQuality = prefs.getString("vq", "best") ?: "best",
            audioFormat = prefs.getString("afmt", "mp3") ?: "mp3",
            audioQuality = prefs.getString("aq", "best") ?: "best",
            embedThumbTags = prefs.getBoolean("thumb", true),
            embedSubs = prefs.getBoolean("subs", false),
            wholePlaylist = prefs.getBoolean("playlist", false),
            h264Compat = prefs.getBoolean("compat", true),
            sponsorBlock = prefs.getBoolean("sponsorblock", false),
            crossfadeSec = prefs.getInt("crossfade_sec", 0),
            audioFxEnabled = prefs.getBoolean("audio_fx_enabled", true),
            audioFxPreset = prefs.getString("audio_fx_preset", "normal") ?: "normal",
            playbackPitch = prefs.getFloat("audio_pitch", 1.0f).coerceIn(0.6f, 1.5f),
            reverbPct = prefs.getInt("reverb_pct", 0).coerceIn(0, 100),
            eqPreset = prefs.getString("eq_preset", "flat") ?: "flat",
            eqBands = (prefs.getString("eq_bands", "0,0,0,0,0") ?: "0,0,0,0,0")
                .split(",").mapNotNull { it.trim().toIntOrNull() }.let { if (it.size == 5) it else listOf(0, 0, 0, 0, 0) },
            bassBoost = prefs.getInt("bass_boost", 0),
            sleepFadeOut = prefs.getBoolean("sleep_fade_out", true),
            shakeToSkip = prefs.getBoolean("shake_to_skip", false),
            shakeSensitivity = prefs.getString("shake_sensitivity", "med") ?: "med",
            turboFragments = prefs.getInt("turbo_fragments", 4),
            swipeActionsEnabled = prefs.getBoolean("swipe_actions_enabled", true),
            swipeLeftAction = prefs.getString("swipe_left_action", "play_next") ?: "play_next",
            swipeRightAction = prefs.getString("swipe_right_action", "playlist") ?: "playlist",
            floatingBtnEnabled = prefs.getBoolean("floating_btn_enabled", false) && FloatingDownloadService.isRunning,
            floatingBtnAction = prefs.getString("floating_btn_action", "sheet") ?: "sheet",
            floatingBtnAutohide = prefs.getBoolean("floating_btn_autohide", true),
            overlayPermGranted = Settings.canDrawOverlays(app),
            libGroupBy = prefs.getString("lib_group_by", "none") ?: "none",
            libGroupBarOpen = prefs.getBoolean("lib_group_bar_open", false) ||
                (prefs.getString("lib_group_by", "none") ?: "none") != "none",
            upNextDrawerEnabled = prefs.getBoolean("up_next_drawer", true),
            loudnorm = prefs.getBoolean("loudnorm", false),
            autoLyrics = prefs.getBoolean("auto_lyrics", true),
            cookiesLoaded = File(app.filesDir, "cookies.txt").exists(),
            audioLang = prefs.getString("audio_lang", "auto") ?: "auto",
            subLang = prefs.getString("sub_lang", "auto") ?: "auto",
            dupWarnEnabled = prefs.getBoolean("dup_warn", true),
            shuffle = prefs.getBoolean("shuffle", false),
            repeatMode = prefs.getString("repeat_mode", "off") ?: "off",
            autoNext = prefs.getBoolean("autonext", true),
            statusText = I18n.tr(initialLang, "ready"),
            currentPlayerItem = initialRestoredItem,
            positionMs = initialRestoredPosMs,
            durationMs = (initialRestoredItem?.durationSec ?: 0L) * 1000L,
            currentWaveform = initialRestoredItem?.let { WaveformRepo.placeholder(it.id) } ?: emptyList(),
        )
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val _playerFlow = MutableStateFlow<Player?>(null)
    val playerFlow: StateFlow<Player?> = _playerFlow.asStateFlow()

    private val mediaController: Player?
        get() = _playerFlow.value

    private var previewJob: Job? = null
    private var searchJob: Job? = null
    private var appUpdateJob: Job? = null
    private var waveformJob: Job? = null
    private var autoModeUrl: String? = null
    private var lastSavedPosMs = 0L
    private var lastPersistedTrackPosMs = if (initialRestoredItem != null) initialRestoredPosMs else -1L
    private var pendingRestoredAudio = initialRestoredItem != null
    private var listenAccumMs = 0L
    private var crossfadeTriggeredFor: String? = null
    private val wifiServer = WifiTransferServer(app, libraryRepo) {
        reloadLibraryState()
    }

    private fun canResumeItem(item: MediaItem): Boolean =
        item.kind == "video" || item.durationSec >= 900L

    private fun toExoRepeatMode(mode: String): Int = when (mode) {
        "one" -> Player.REPEAT_MODE_ONE
        "all" -> Player.REPEAT_MODE_ALL
        else -> Player.REPEAT_MODE_OFF
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val p = mediaController ?: return
            val cur = _ui.value.currentPlayerItem
            val sameTrack = cur != null && p.currentMediaItem?.mediaId == cur.id
            _ui.update {
                it.copy(
                    isPlaying = isPlaying,
                    positionMs = if (sameTrack) p.currentPosition.coerceAtLeast(0L) else it.positionMs,
                )
            }
            if (!isPlaying) saveCurrentPosition()
        }

        override fun onMediaItemTransition(mediaItem: ExoMediaItem?, reason: Int) {
            val p = mediaController ?: return
            val newId = mediaItem?.mediaId ?: return
            val s = _ui.value

            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                if (s.sleepEndTrack) {
                    _ui.update { it.copy(sleepEndTrack = false) }
                    p.pause()
                    p.seekTo(0L)
                } else if (!s.autoNext && s.repeatMode == "off") {
                    p.pause()
                    p.seekTo(0L)
                }
            }

            val matched = s.playerQueue.firstOrNull { it.id == newId } ?: libraryRepo.get(newId) ?: return
            if (matched.id != s.currentPlayerItem?.id) {
                lastSavedPosMs = 0L
                lastPersistedTrackPosMs = 0L
                pendingRestoredAudio = false
                crossfadeTriggeredFor = null
                persistLastTrack(matched, 0L)
                viewModelScope.launch(Dispatchers.IO) { libraryRepo.recordTrackPlayed(matched.id) }
                SaveNookWidgetProvider.requestUpdate(app)
                val dur = p.duration.takeIf { it > 0L } ?: (matched.durationSec * 1000L)
                _ui.update {
                    it.copy(
                        currentPlayerItem = matched,
                        positionMs = 0L,
                        durationMs = dur,
                        lyricsResult = LyricsResult(),
                    )
                }
                loadWaveformForItem(matched)
                if (matched.kind == "audio" && s.autoLyrics) {
                    loadLyricsForCurrent(force = false)
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = mediaController ?: return
            val cur = _ui.value.currentPlayerItem
            val sameTrack = cur != null && p.currentMediaItem?.mediaId == cur.id
            val dur = if (sameTrack) {
                p.duration.takeIf { it > 0L } ?: (cur.durationSec * 1000L)
            } else {
                cur?.durationSec?.times(1000L) ?: 0L
            }
            _ui.update { it.copy(durationMs = dur) }
            if (playbackState == Player.STATE_ENDED) {
                cur?.let { item ->
                    persistLastTrack(item, 0L)
                    if (canResumeItem(item)) {
                        viewModelScope.launch(Dispatchers.IO) {
                            libraryRepo.updatePosition(item.id, 0L, dur)
                            reloadLibraryState()
                        }
                    }
                }
                if (_ui.value.sleepEndTrack) {
                    _ui.update { it.copy(sleepEndTrack = false) }
                }
                p.pause()
                p.seekTo(0L)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val hasText = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }
            val aTracks = mutableListOf<Pair<Int, String>>()
            tracks.groups.forEachIndexed { idx, g ->
                if (g.type == C.TRACK_TYPE_AUDIO && g.length > 0) {
                    val fmt = g.getTrackFormat(0)
                    val label = fmt.language?.uppercase(Locale.ROOT) ?: fmt.label ?: "Track ${idx + 1}"
                    aTracks.add(idx to label)
                }
            }
            _ui.update { it.copy(hasSubtitles = hasText, availableAudioTracks = aTracks) }
        }
    }

    init {
        DownloadManager.ensureInit(app, libraryRepo)
        // Apply persisted Software DSP (EQ / Bass Boost / Reverb / 8D) immediately on startup
        syncDspEngine()
        if (prefs.getBoolean("floating_btn_enabled", false) && Settings.canDrawOverlays(app)) {
            FloatingDownloadService.start(app)
            _ui.update { it.copy(floatingBtnEnabled = true) }
        }
        connectMediaSession()

        viewModelScope.launch {
            DownloadManager.state.collect { ds ->
                _ui.update { cur ->
                    cur.copy(
                        engineReady = ds.engineReady,
                        ytdlpVersion = ds.ytdlpVersion,
                        updateStatusKey = ds.updateStatusKey,
                        updatingYtDlp = ds.updatingYtDlp,
                        downloading = ds.downloading,
                        stopping = ds.stopping,
                        progress = ds.progress,
                        statusText = ds.statusText.ifBlank { I18n.tr(cur.lang, "ready") },
                        statusIsError = ds.statusIsError,
                        lastDownloadedItem = ds.lastDownloadedItem,
                        queue = ds.queue,
                    )
                }
            }
        }

        viewModelScope.launch {
            DownloadManager.libraryChanged.collect {
                reloadLibraryState()
            }
        }

        viewModelScope.launch {
            while (isActive) {
                val p = mediaController
                val cur = _ui.value.currentPlayerItem
                if (p != null && cur != null && p.isPlaying) {
                    // Guard against IPC race where ExoPlayer still reports previous track's position
                    if (p.currentMediaItem?.mediaId != cur.id) {
                        delay(120L)
                        continue
                    }
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it > 0L } ?: (cur.durationSec * 1000L)
                    _ui.update { it.copy(positionMs = pos, durationMs = dur) }
                    if (cur.kind == "audio" && kotlin.math.abs(pos - lastPersistedTrackPosMs) >= 2_000L) {
                        lastPersistedTrackPosMs = pos
                        persistLastTrack(cur, pos)
                    }
                    if (_ui.value.resumeEnabled && canResumeItem(cur) && dur >= 60_000L && kotlin.math.abs(pos - lastSavedPosMs) >= 5_000L) {
                        lastSavedPosMs = pos
                        viewModelScope.launch(Dispatchers.IO) { libraryRepo.updatePosition(cur.id, pos, dur) }
                    }
                    // Sleep timer countdown with optional smooth 10-second Fade-Out (#10)
                    val se = _ui.value.sleepEndMs
                    var sleepFadeVol = 1f
                    if (se > 0L) {
                        val remainSleep = se - System.currentTimeMillis()
                        if (remainSleep <= 0L) {
                            _ui.update { it.copy(sleepEndMs = 0L) }
                            p.pause()
                            p.volume = 1f
                        } else if (_ui.value.sleepFadeOut && remainSleep <= 10_000L) {
                            sleepFadeVol = (remainSleep.toFloat() / 10_000f).coerceIn(0.02f, 1f)
                        }
                    }
                    // Listening statistics accumulator (15s flush)
                    listenAccumMs += 250L
                    if (listenAccumMs >= 15_000L) {
                        val secs = listenAccumMs / 1000L
                        listenAccumMs = 0L
                        viewModelScope.launch(Dispatchers.IO) { libraryRepo.recordPlayStats(cur.channel, secs) }
                    }
                    // Optional Crossfade volume ramp (only when crossfadeSec > 0 and not repeat-one)
                    val cfSec = _ui.value.crossfadeSec
                    val repMode = _ui.value.repeatMode
                    var targetVol = sleepFadeVol
                    if (cur.kind == "audio" && cfSec > 0 && repMode != "one" && dur > (cfSec * 2_000L)) {
                        val remainMs = dur - pos
                        val cfMs = cfSec * 1_000L
                        val cfVol = when {
                            remainMs in 1..cfMs -> (remainMs.toFloat() / cfMs.toFloat()).coerceIn(0.05f, 1f)
                            pos < cfMs -> (pos.toFloat() / cfMs.toFloat()).coerceIn(0.15f, 1f)
                            else -> 1f
                        }
                        targetVol = minOf(targetVol, cfVol)
                        if (remainMs in 1..350L && crossfadeTriggeredFor != cur.id && (_ui.value.autoNext || repMode == "all")) {
                            crossfadeTriggeredFor = cur.id
                            stepQueue(1, fromAutoNext = true)
                        }
                    }
                    if (kotlin.math.abs(p.volume - targetVol) >= 0.03f) {
                        p.volume = targetVol
                    }
                    delay(250L)
                } else {
                    delay(500L)
                }
            }
        }

        reloadLibraryState()
        refreshCacheSize()
        checkAppUpdate()
        initialRestoredItem?.let { restored ->
            loadWaveformForItem(restored)
            viewModelScope.launch(Dispatchers.IO) {
                val q = buildQueueFor(restored).let { list ->
                    if (list.any { it.id == restored.id }) list else listOf(restored) + list
                }
                _ui.update { cur ->
                    if (cur.currentPlayerItem?.id == restored.id && cur.playerQueue.isEmpty()) {
                        cur.copy(playerQueue = q)
                    } else cur
                }
            }
            if (_ui.value.autoLyrics) loadLyricsForCurrent(force = false)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val recovered = runCatching { libraryRepo.scanPublicDownloads() }.getOrDefault(0)
            if (recovered > 0) reloadLibraryState()
        }
    }

    private fun loadWaveformForItem(item: MediaItem?) {
        waveformJob?.cancel()
        if (item == null) {
            _ui.update { it.copy(currentWaveform = emptyList()) }
            return
        }
        _ui.update { it.copy(currentWaveform = WaveformRepo.placeholder(item.id)) }
        waveformJob = viewModelScope.launch(Dispatchers.IO) {
            val wf = WaveformRepo.getWaveform(app, item)
            _ui.update { cur ->
                if (cur.currentPlayerItem?.id == item.id) cur.copy(currentWaveform = wf) else cur
            }
        }
    }

    private fun connectMediaSession() {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val ctrl = future.get()
                    ctrl.addListener(playerListener)
                    ctrl.shuffleModeEnabled = _ui.value.shuffle
                    ctrl.repeatMode = toExoRepeatMode(_ui.value.repeatMode)
                    _playerFlow.value = ctrl
                    // Re-sync mini-player if audio was already playing in background service
                    val activeId = ctrl.currentMediaItem?.mediaId
                    if (activeId != null && (_ui.value.currentPlayerItem == null || pendingRestoredAudio)) {
                        pendingRestoredAudio = false
                        viewModelScope.launch(Dispatchers.IO) {
                            val item = libraryRepo.get(activeId) ?: return@launch
                            val q = buildQueueFor(item)
                            val curPos = ctrl.currentPosition.coerceAtLeast(0L)
                            val curDur = ctrl.duration.takeIf { d -> d > 0L } ?: (item.durationSec * 1000L)
                            _ui.update {
                                it.copy(
                                    currentPlayerItem = item,
                                    isPlaying = ctrl.isPlaying,
                                    positionMs = curPos,
                                    durationMs = curDur,
                                    playerQueue = q,
                                )
                            }
                            loadWaveformForItem(item)
                        }
                    } else if (activeId == null && _ui.value.currentPlayerItem == null) {
                        // Fallback restore if library item became available after scan
                        val savedId = prefs.getString("last_track_id", null)
                        val savedPos = prefs.getLong("last_track_pos_ms", 0L).coerceAtLeast(0L)
                        if (!savedId.isNullOrBlank()) {
                            viewModelScope.launch(Dispatchers.IO) {
                                val item = libraryRepo.get(savedId)?.takeIf { it.exists && it.kind == "audio" } ?: return@launch
                                val q = buildQueueFor(item).let { list ->
                                    if (list.any { it.id == item.id }) list else listOf(item) + list
                                }
                                val durMs = item.durationSec * 1000L
                                val clampedPos = if (durMs > 5_000L && savedPos >= durMs - 2_000L) {
                                    0L
                                } else {
                                    savedPos.coerceIn(0L, if (durMs > 0L) durMs else savedPos)
                                }
                                viewModelScope.launch(Dispatchers.Main) {
                                    if (_ui.value.currentPlayerItem != null || ctrl.mediaItemCount > 0) return@launch
                                    pendingRestoredAudio = true
                                    lastPersistedTrackPosMs = clampedPos
                                    _ui.update {
                                        it.copy(
                                            currentPlayerItem = item,
                                            isPlaying = false,
                                            positionMs = clampedPos,
                                            durationMs = durMs,
                                            playerQueue = q,
                                        )
                                    }
                                    loadWaveformForItem(item)
                                    if (_ui.value.autoLyrics) loadLyricsForCurrent(force = false)
                                }
                            }
                        }
                    }
                }
            },
            ContextCompat.getMainExecutor(app),
        )
    }

    private fun persistLastTrack(item: MediaItem, posMs: Long) {
        if (item.kind != "audio") return
        prefs.edit()
            .putString("last_track_id", item.id)
            .putLong("last_track_pos_ms", posMs.coerceAtLeast(0L))
            .apply()
    }

    private fun clearLastTrack() {
        prefs.edit()
            .remove("last_track_id")
            .remove("last_track_pos_ms")
            .apply()
    }

    private fun saveCurrentPosition() {
        val p = mediaController ?: return
        val cur = _ui.value.currentPlayerItem ?: return
        val pos = if (pendingRestoredAudio || p.mediaItemCount == 0) {
            _ui.value.positionMs.coerceAtLeast(0L)
        } else if (p.currentMediaItem?.mediaId == cur.id) {
            p.currentPosition.coerceAtLeast(0L)
        } else {
            return
        }
        val dur = if (pendingRestoredAudio || p.mediaItemCount == 0) {
            _ui.value.durationMs.takeIf { it > 0L } ?: (cur.durationSec * 1000L)
        } else {
            p.duration.takeIf { it > 0L } ?: (cur.durationSec * 1000L)
        }
        if (cur.kind == "audio") {
            lastPersistedTrackPosMs = pos
            persistLastTrack(cur, pos)
        }
        if (!_ui.value.resumeEnabled || !canResumeItem(cur)) return
        lastSavedPosMs = pos
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.updatePosition(cur.id, pos, dur)
            reloadLibraryState()
        }
    }

    fun checkAppUpdate(manual: Boolean = false) {
        if (_ui.value.appUpdateChecking) return
        if (manual) _ui.update { it.copy(appUpdateChecking = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val conn = (URL("https://api.github.com/repos/shemeliakroman/savenook/releases/latest")
                    .openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "SaveNook/${BuildConfig.VERSION_NAME}")
                }
                if (conn.responseCode !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("HTTP ${conn.responseCode}")
                }
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                conn.disconnect()
                val json = JSONObject(text)
                val tag = json.optString("tag_name", "").trim()
                val htmlUrl = json.optString("html_url", "").trim()
                val body = json.optString("body", "").trim()

                val isArm64 = Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }
                val assets = json.optJSONArray("assets")
                data class ApkAsset(val name: String, val url: String, val size: Long, val sha256: String?)
                var arm64Asset: ApkAsset? = null
                var univAsset: ApkAsset? = null
                var anyApkAsset: ApkAsset? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        val dlUrl = a.optString("browser_download_url", "")
                        val sz = a.optLong("size", 0L)
                        val rawDigest = a.optString("digest", "").trim()
                        val sha = if (rawDigest.startsWith("sha256:", ignoreCase = true)) {
                            rawDigest.substring(7).lowercase(Locale.ROOT)
                                .takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
                        } else null
                        if (name.endsWith(".apk", ignoreCase = true) && dlUrl.isNotBlank()) {
                            val asset = ApkAsset(name, dlUrl, sz, sha)
                            if (name.contains("arm64", ignoreCase = true)) arm64Asset = asset
                            else if (name.equals("SaveNook.apk", ignoreCase = true)) univAsset = asset
                            if (anyApkAsset == null) anyApkAsset = asset
                        }
                    }
                }
                val chosen = if (isArm64) (arm64Asset ?: univAsset ?: anyApkAsset) else (univAsset ?: anyApkAsset)

                if (tag.isNotBlank() && isNewerVersion(tag, BuildConfig.VERSION_NAME)) {
                    _ui.update {
                        it.copy(
                            appUpdateTag = tag,
                            appUpdateUrl = htmlUrl.ifBlank { null },
                            appUpdateApkName = chosen?.name,
                            appUpdateApkUrl = chosen?.url,
                            appUpdateApkSize = chosen?.size ?: 0L,
                            appUpdateApkSha256 = chosen?.sha256,
                            appUpdateNotes = body,
                            appUpdateChecking = false,
                            appUpdateError = null,
                            appUpdateDialogOpen = if (manual) true else it.appUpdateDialogOpen,
                        )
                    }
                } else {
                    _ui.update {
                        it.copy(
                            appUpdateChecking = false,
                            toastMessage = if (manual) I18n.tr(it.lang, "app_upd_latest", "v" to BuildConfig.VERSION_NAME) else it.toastMessage,
                        )
                    }
                }
            }
            if (ok.isFailure) {
                _ui.update {
                    it.copy(
                        appUpdateChecking = false,
                        toastMessage = if (manual) I18n.tr(it.lang, "app_upd_check_err") else it.toastMessage,
                    )
                }
            }
        }
    }

    fun openAppUpdateDialog() {
        _ui.update { it.copy(appUpdateDialogOpen = true, appUpdateError = null) }
    }

    fun dismissAppUpdateDialog() {
        if (_ui.value.appUpdateDownloading) return
        _ui.update { it.copy(appUpdateDialogOpen = false, appUpdateError = null) }
    }

    fun cancelAppUpdateDownload() {
        appUpdateJob?.cancel()
        appUpdateJob = null
        _ui.update {
            it.copy(
                appUpdateDownloading = false,
                appUpdateProgress = 0f,
                appUpdateDownloadedBytes = 0L,
                appUpdateError = null,
                appUpdateDialogOpen = false,
            )
        }
    }

    fun consumeReadyUpdatePath() {
        _ui.update { it.copy(appUpdateReadyPath = null) }
    }

    fun startInAppUpdate() {
        val st = _ui.value
        if (st.appUpdateDownloading) return
        val apkUrl = st.appUpdateApkUrl
        val apkName = (st.appUpdateApkName ?: "SaveNook-update.apk").replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (apkUrl.isNullOrBlank()) {
            _ui.update { it.copy(appUpdateError = I18n.tr(it.lang, "app_upd_no_asset")) }
            return
        }

        val updatesDir = File(app.cacheDir, "updates").apply { mkdirs() }
        val finalFile = File(updatesDir, "${st.appUpdateTag ?: "new"}_$apkName")
        // If already downloaded & valid APK (size + optional SHA-256), launch installer immediately
        val cachedValid = finalFile.exists() && finalFile.length() > 1_000_000L &&
            (st.appUpdateApkSize <= 0L || finalFile.length() == st.appUpdateApkSize) &&
            (st.appUpdateApkSha256.isNullOrBlank() || runCatching {
                val md = java.security.MessageDigest.getInstance("SHA-256")
                finalFile.inputStream().buffered(32 * 1024).use { ins ->
                    val b = ByteArray(32 * 1024)
                    while (true) {
                        val n = ins.read(b)
                        if (n < 0) break
                        md.update(b, 0, n)
                    }
                }
                md.digest().joinToString("") { "%02x".format(it) } == st.appUpdateApkSha256
            }.getOrDefault(false))
        if (cachedValid) {
            _ui.update { it.copy(appUpdateReadyPath = finalFile.absolutePath) }
            return
        }

        _ui.update {
            it.copy(
                appUpdateDownloading = true,
                appUpdateProgress = 0f,
                appUpdateDownloadedBytes = 0L,
                appUpdateTotalBytes = st.appUpdateApkSize,
                appUpdateError = null,
            )
        }

        appUpdateJob?.cancel()
        appUpdateJob = viewModelScope.launch(Dispatchers.IO) {
            val tmpFile = File(updatesDir, "$apkName.tmp")
            try {
                // Remove stale cached APKs
                updatesDir.listFiles()?.forEach { f ->
                    if (f.name != finalFile.name) runCatching { f.delete() }
                }
                var currentUrl = apkUrl
                var conn: HttpURLConnection? = null
                for (hop in 0..6) {
                    val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "SaveNook/${BuildConfig.VERSION_NAME}")
                        setRequestProperty("Accept", "application/octet-stream")
                    }
                    val code = c.responseCode
                    if (code in 300..399) {
                        val loc = c.getHeaderField("Location")
                        c.disconnect()
                        if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
                        currentUrl = URL(URL(currentUrl), loc).toString()
                    } else {
                        conn = c
                        break
                    }
                }
                val activeConn = conn ?: throw IllegalStateException("Too many redirects")
                try {
                    if (activeConn.responseCode !in 200..299) {
                        throw IllegalStateException("HTTP ${activeConn.responseCode}")
                    }
                    val hdrLen = activeConn.contentLengthLong.takeIf { it > 0L } ?: 0L
                    val total = if (hdrLen > 0L) hdrLen else st.appUpdateApkSize
                    var downloaded = 0L
                    var lastEmit = 0L
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    activeConn.inputStream.buffered(32 * 1024).use { input ->
                        tmpFile.outputStream().buffered(32 * 1024).use { output ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                if (!isActive) throw CancellationException()
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                downloaded += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L) {
                                    lastEmit = now
                                    val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                    _ui.update {
                                        it.copy(
                                            appUpdateProgress = frac,
                                            appUpdateDownloadedBytes = downloaded,
                                            appUpdateTotalBytes = total,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // Strict integrity verification: size against Content-Length & GitHub asset size, SHA-256 digest, plus ZIP/APK magic header
                    val actualLen = tmpFile.length()
                    if (actualLen < 1_000_000L) {
                        throw IllegalStateException("Incomplete APK ($actualLen B)")
                    }
                    if (hdrLen > 0L && actualLen != hdrLen) {
                        throw IllegalStateException("Incomplete APK ($actualLen / $hdrLen B)")
                    }
                    if (st.appUpdateApkSize > 0L && actualLen != st.appUpdateApkSize) {
                        throw IllegalStateException("APK size mismatch ($actualLen / ${st.appUpdateApkSize} B)")
                    }
                    val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!st.appUpdateApkSha256.isNullOrBlank() && actualSha256 != st.appUpdateApkSha256) {
                        throw IllegalStateException("APK SHA-256 mismatch")
                    }
                    val header = ByteArray(4)
                    tmpFile.inputStream().use { it.read(header) }
                    if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) {
                        throw IllegalStateException("Invalid APK signature")
                    }
                    if (finalFile.exists()) finalFile.delete()
                    if (!tmpFile.renameTo(finalFile)) {
                        tmpFile.copyTo(finalFile, overwrite = true)
                        tmpFile.delete()
                    }
                    _ui.update {
                        it.copy(
                            appUpdateDownloading = false,
                            appUpdateProgress = 1f,
                            appUpdateDownloadedBytes = finalFile.length(),
                            appUpdateTotalBytes = finalFile.length(),
                            appUpdateReadyPath = finalFile.absolutePath,
                        )
                    }
                } finally {
                    activeConn.disconnect()
                }
            } catch (e: CancellationException) {
                runCatching { tmpFile.delete() }
                throw e
            } catch (e: Exception) {
                runCatching { tmpFile.delete() }
                _ui.update {
                    it.copy(
                        appUpdateDownloading = false,
                        appUpdateProgress = 0f,
                        appUpdateError = I18n.tr(it.lang, "app_upd_dl_err", "err" to (e.message ?: "error")),
                    )
                }
            }
        }
    }

    private fun isNewerVersion(remote: String, local: String): Boolean {
        val r = Regex("\\d+").findAll(remote).map { it.value.toIntOrNull() ?: 0 }.toList()
        val l = Regex("\\d+").findAll(local).map { it.value.toIntOrNull() ?: 0 }.toList()
        val n = maxOf(r.size, l.size)
        for (i in 0 until n) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }

    fun manualUpdateYtDlp() = DownloadManager.manualUpdateYtDlp()

    // Settings
    fun setSettingsOpen(open: Boolean) {
        _ui.update { it.copy(settingsOpen = open) }
        if (open) {
            refreshCacheSize()
            refreshDataStats()
        }
    }

    fun setCrossfadeSec(sec: Int) {
        val v = if (sec in listOf(0, 2, 3, 4, 5)) sec else 0
        prefs.edit().putInt("crossfade_sec", v).apply()
        _ui.update { it.copy(crossfadeSec = v) }
        if (v == 0) mediaController?.volume = 1f
    }

    @OptIn(UnstableApi::class)
    private fun syncDspEngine() {
        val s = _ui.value
        AudioFxController.apply(
            bandsDb = s.eqBands.toIntArray(),
            bassBoostPct = s.bassBoost,
            enabled = s.audioFxEnabled,
            reverbPct = s.reverbPct,
            space8d = (s.audioFxPreset == "space8d"),
        )
        applyPlaybackParams()
    }

    private fun applyPlaybackParams() {
        val s = _ui.value
        val pitch = if (s.audioFxEnabled) s.playbackPitch.coerceIn(0.6f, 1.5f) else 1.0f
        mediaController?.playbackParameters = PlaybackParameters(s.playbackSpeed.coerceIn(0.5f, 2.0f), pitch)
    }

    fun toggleAudioFxEnabled() {
        val next = !_ui.value.audioFxEnabled
        prefs.edit().putBoolean("audio_fx_enabled", next).apply()
        _ui.update { it.copy(audioFxEnabled = next) }
        syncDspEngine()
    }

    fun setAudioFxPreset(preset: String) {
        val (spd, pit, rev) = when (preset) {
            "slowed" -> Triple(0.84f, 0.88f, 45)
            "nightcore" -> Triple(1.22f, 1.20f, 0)
            "space8d" -> Triple(1.0f, 1.0f, maxOf(_ui.value.reverbPct, 24))
            else -> Triple(1.0f, 1.0f, 0)
        }
        prefs.edit()
            .putBoolean("audio_fx_enabled", true)
            .putString("audio_fx_preset", preset)
            .putFloat("audio_pitch", pit)
            .putInt("reverb_pct", rev)
            .apply()
        _ui.update {
            it.copy(
                audioFxEnabled = true,
                audioFxPreset = preset,
                playbackSpeed = spd,
                playbackPitch = pit,
                reverbPct = rev,
            )
        }
        syncDspEngine()
    }

    fun setPlaybackPitch(pitch: Float) {
        val v = (kotlin.math.round(pitch.coerceIn(0.6f, 1.5f) * 20f) / 20f)
        prefs.edit().putFloat("audio_pitch", v).putString("audio_fx_preset", "custom").apply()
        _ui.update { it.copy(playbackPitch = v, audioFxPreset = "custom") }
        applyPlaybackParams()
    }

    fun setReverbPct(pct: Int) {
        val v = pct.coerceIn(0, 100)
        prefs.edit().putInt("reverb_pct", v).apply()
        _ui.update { it.copy(reverbPct = v) }
        syncDspEngine()
    }

    @OptIn(UnstableApi::class)
    fun setEqPreset(preset: String) {
        val bands = AudioFxController.EQ_PRESETS[preset]?.toList() ?: _ui.value.eqBands
        prefs.edit().putString("eq_preset", preset).putString("eq_bands", bands.joinToString(",")).apply()
        _ui.update { it.copy(eqPreset = preset, eqBands = bands) }
        syncDspEngine()
    }

    fun setEqBand(index: Int, db: Int) {
        val next = _ui.value.eqBands.toMutableList()
        if (index !in next.indices) return
        next[index] = db.coerceIn(-12, 12)
        prefs.edit().putString("eq_preset", "custom").putString("eq_bands", next.joinToString(",")).apply()
        _ui.update { it.copy(eqPreset = "custom", eqBands = next) }
        syncDspEngine()
    }

    fun setBassBoost(pct: Int) {
        val v = pct.coerceIn(0, 100)
        prefs.edit().putInt("bass_boost", v).apply()
        _ui.update { it.copy(bassBoost = v) }
        syncDspEngine()
    }

    fun toggleSleepFadeOut() {
        val next = !_ui.value.sleepFadeOut
        prefs.edit().putBoolean("sleep_fade_out", next).apply()
        _ui.update { it.copy(sleepFadeOut = next) }
    }

    fun toggleShakeToSkip() {
        val next = !_ui.value.shakeToSkip
        prefs.edit().putBoolean("shake_to_skip", next).apply()
        _ui.update { it.copy(shakeToSkip = next) }
    }

    fun setShakeSensitivity(level: String) {
        if (level !in setOf("low", "med", "high")) return
        prefs.edit().putString("shake_sensitivity", level).apply()
        _ui.update { it.copy(shakeSensitivity = level) }
    }

    fun setTurboFragments(n: Int) {
        val v = if (n in setOf(1, 4, 8)) n else 4
        prefs.edit().putInt("turbo_fragments", v).apply()
        _ui.update { it.copy(turboFragments = v) }
    }

    fun toggleSwipeActionsEnabled() {
        val next = !_ui.value.swipeActionsEnabled
        prefs.edit().putBoolean("swipe_actions_enabled", next).apply()
        _ui.update { it.copy(swipeActionsEnabled = next) }
    }

    fun setSwipeLeftAction(act: String) {
        if (act !in setOf("play_next", "favorite", "playlist", "off")) return
        prefs.edit().putString("swipe_left_action", act).apply()
        _ui.update { it.copy(swipeLeftAction = act) }
    }

    fun setSwipeRightAction(act: String) {
        if (act !in setOf("play_next", "favorite", "playlist", "off")) return
        prefs.edit().putString("swipe_right_action", act).apply()
        _ui.update { it.copy(swipeRightAction = act) }
    }

    fun refreshFloatingPermissions() {
        val ov = Settings.canDrawOverlays(app)
        val running = FloatingDownloadService.isRunning
        _ui.update {
            it.copy(
                overlayPermGranted = ov,
                floatingBtnEnabled = running && ov,
            )
        }
    }

    fun setFloatingBtnEnabled(enable: Boolean): Boolean {
        val ov = Settings.canDrawOverlays(app)
        if (enable && !ov) {
            refreshFloatingPermissions()
            return false
        }
        prefs.edit().putBoolean("floating_btn_enabled", enable).apply()
        if (enable) FloatingDownloadService.start(app) else FloatingDownloadService.stop(app)
        _ui.update {
            it.copy(
                floatingBtnEnabled = enable,
                overlayPermGranted = ov,
            )
        }
        return true
    }

    fun setFloatingBtnAction(action: String) {
        if (action !in setOf("sheet", "audio", "video")) return
        prefs.edit().putString("floating_btn_action", action).apply()
        _ui.update { it.copy(floatingBtnAction = action) }
    }

    fun toggleFloatingBtnAutohide() {
        val next = !_ui.value.floatingBtnAutohide
        prefs.edit().putBoolean("floating_btn_autohide", next).apply()
        _ui.update { it.copy(floatingBtnAutohide = next) }
    }

    fun toggleLibGroupBar() {
        val next = !_ui.value.libGroupBarOpen
        prefs.edit().putBoolean("lib_group_bar_open", next).apply()
        _ui.update { it.copy(libGroupBarOpen = next) }
    }

    fun toggleUpNextDrawer() {
        val next = !_ui.value.upNextDrawerEnabled
        prefs.edit().putBoolean("up_next_drawer", next).apply()
        _ui.update { it.copy(upNextDrawerEnabled = next) }
    }

    fun setLibGroupBy(group: String) {
        if (group !in setOf("none", "folder", "artist", "recent", "top")) return
        prefs.edit().putString("lib_group_by", group).apply()
        _ui.update { it.copy(libGroupBy = group) }
        reloadLibraryState()
    }

    fun showToast(msg: String) = _ui.update { it.copy(toastMessage = msg) }

    // #5 Selective Playlist Picker
    fun openPlaylistPicker(rawUrl: String) {
        val url = extractUrls(rawUrl).firstOrNull() ?: return
        _ui.update {
            it.copy(
                playlistPickerOpen = true,
                playlistPickerLoading = true,
                playlistPickerTitle = "",
                playlistPickerEntries = emptyList(),
                playlistPickerSelected = emptySet(),
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val (title, entries) = DownloadManager.inspectPlaylistEntries(url)
            _ui.update {
                it.copy(
                    playlistPickerLoading = false,
                    playlistPickerTitle = title,
                    playlistPickerEntries = entries,
                    playlistPickerSelected = entries.map { e -> e.id }.toSet(),
                )
            }
        }
    }

    fun dismissPlaylistPicker() = _ui.update { it.copy(playlistPickerOpen = false) }

    fun togglePlaylistPickerEntry(id: String) {
        _ui.update { cur ->
            val next = if (id in cur.playlistPickerSelected) cur.playlistPickerSelected - id else cur.playlistPickerSelected + id
            cur.copy(playlistPickerSelected = next)
        }
    }

    fun selectAllPlaylistPicker(selectAll: Boolean) {
        _ui.update { cur ->
            cur.copy(playlistPickerSelected = if (selectAll) cur.playlistPickerEntries.map { it.id }.toSet() else emptySet())
        }
    }

    fun togglePlaylistPickerAutoCreate() {
        _ui.update { it.copy(playlistPickerAutoCreate = !it.playlistPickerAutoCreate) }
    }

    fun downloadSelectedPlaylistEntries() {
        val s = _ui.value
        val chosen = s.playlistPickerEntries.filter { it.id in s.playlistPickerSelected }
        if (chosen.isEmpty()) return
        _ui.update { it.copy(playlistPickerOpen = false) }
        val ckFile = File(app.filesDir, "cookies.txt")
        val params = DownloadParams(
            urls = chosen.map { it.url },
            mode = s.mode,
            videoFormat = s.videoFormat,
            videoQuality = s.videoQuality,
            audioFormat = s.audioFormat,
            audioQuality = s.audioQuality,
            embedThumbTags = s.embedThumbTags,
            embedSubs = s.embedSubs,
            wholePlaylist = false,
            h264Compat = s.h264Compat,
            lang = s.lang,
            previewTitle = s.playlistPickerTitle.ifBlank { chosen.first().title },
            previewChannel = "",
            sponsorBlock = s.sponsorBlock,
            loudnorm = s.loudnorm,
            cookiesFilePath = if (ckFile.exists()) ckFile.absolutePath else null,
            audioLang = s.audioLang,
            subLang = s.subLang,
            turboFragments = s.turboFragments,
            createPlaylistName = if (s.playlistPickerAutoCreate) s.playlistPickerTitle.ifBlank { "Playlist" } else null,
        )
        val ok = DownloadManager.enqueueOrStart(app, params, s.wifiOnly, bypassWifi = false)
        if (!ok) {
            _ui.update { it.copy(wifiBlockedParams = params) }
        }
    }

    // #3 Built-in Audio/Video Cutter + Set as Ringtone
    fun openCutter(item: MediaItem) {
        _ui.update {
            it.copy(
                cutterTarget = item,
                cutterWaveform = WaveformRepo.placeholder(item.id),
                cutterBusy = false,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val wf = WaveformRepo.getWaveform(app, item)
            _ui.update { cur -> if (cur.cutterTarget?.id == item.id) cur.copy(cutterWaveform = wf) else cur }
        }
    }

    fun closeCutter() {
        if (_ui.value.cutterBusy) return
        _ui.update { it.copy(cutterTarget = null) }
    }

    fun runCutter(startSec: Float, endSec: Float, setAsRingtone: Boolean, onNeedWriteSettings: () -> Unit) {
        val target = _ui.value.cutterTarget ?: return
        if (_ui.value.cutterBusy) return
        if (setAsRingtone && !Settings.System.canWrite(app)) {
            _ui.update { it.copy(toastMessage = I18n.tr(it.lang, "ringtone_perm_needed")) }
            onNeedWriteSettings()
            return
        }
        _ui.update { it.copy(cutterBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val (saved, ringUri) = DownloadManager.trimLocalMedia(app, target, startSec, endSec, setAsRingtone)
            var msgKey = "cutter_err"
            if (setAsRingtone && ringUri != null) {
                val ok = runCatching {
                    RingtoneManager.setActualDefaultRingtoneUri(app, RingtoneManager.TYPE_RINGTONE, ringUri)
                    true
                }.getOrDefault(false)
                msgKey = if (ok) "ringtone_set_ok" else "cutter_err"
            } else if (!setAsRingtone && saved != null) {
                reloadLibraryState()
                msgKey = "cutter_saved"
            }
            _ui.update {
                it.copy(
                    cutterBusy = false,
                    cutterTarget = if (msgKey != "cutter_err") null else it.cutterTarget,
                    toastMessage = I18n.tr(it.lang, msgKey),
                )
            }
        }
    }

    // #7 Lyrics timing offset & manual editor
    fun adjustLyricsOffset(deltaMs: Long) {
        val item = _ui.value.currentPlayerItem ?: return
        val next = (_ui.value.lyricsResult.offsetMs + deltaMs).coerceIn(-30_000L, 30_000L)
        _ui.update { it.copy(lyricsResult = it.lyricsResult.copy(offsetMs = next)) }
        viewModelScope.launch(Dispatchers.IO) {
            LyricsRepo.saveOffsetMs(app, item.id, next)
        }
    }

    fun setLyricsEditorOpen(open: Boolean) = _ui.update { it.copy(lyricsEditorOpen = open) }

    fun saveManualLyrics(rawText: String) {
        val item = _ui.value.currentPlayerItem ?: return
        _ui.update { it.copy(lyricsEditorOpen = false) }
        viewModelScope.launch(Dispatchers.IO) {
            val updated = LyricsRepo.saveManualLyrics(app, item.id, rawText)
            _ui.update {
                if (it.currentPlayerItem?.id == item.id) {
                    it.copy(lyricsResult = updated, toastMessage = I18n.tr(it.lang, "lyrics_saved"))
                } else it
            }
        }
    }

    // #9 Share Studio Style Code (SN1-...) — cross-compatible between Android & Windows!
    fun exportStyleCode(): String {
        val s = _ui.value
        val obj = JSONObject().apply {
            put("v", 1)
            put("t", s.themeId)
            put("sh", s.uiShape)
            put("g", if (s.glassMode) 1 else 0)
            put("cv", s.coverStyle)
            put("f", s.uiFont)
            put("d", s.uiDensity)
            put("pl", s.playerLayout)
            put("pb", s.playerBgStyle)
            put("at", s.activeTrackStyle)
            put("mp", s.miniPlayerStyle)
            put("sk", s.seekbarStyle)
            put("ms", s.miniSeekbarStyle)
            put("fm", s.flowMotion)
        }
        val b64 = Base64.encodeToString(
            obj.toString().encodeToByteArray(),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        return "SN1-$b64"
    }

    fun importStyleCode(rawCode: String): Boolean {
        val trimmed = rawCode.trim()
        val payload = if (trimmed.startsWith("SN1-", ignoreCase = true)) trimmed.substring(4) else trimmed
        return runCatching {
            val json = JSONObject(String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8))
            json.optString("t").takeIf { it.isNotBlank() }?.let { setTheme(it) }
            json.optString("sh").takeIf { it in setOf("rounded", "square") }?.let { setUiShape(it) }
            if (json.has("g")) setGlassMode(json.optInt("g", 0) == 1)
            json.optString("cv").takeIf { it in setOf("standard", "vinyl", "borderless") }?.let { setCoverStyle(it) }
            json.optString("f").takeIf { it in setOf("system", "geometric", "soft", "mono") }?.let { setUiFont(it) }
            json.optString("d").takeIf { it in setOf("compact", "normal", "spacious") }?.let { setUiDensity(it) }
            json.optString("pl").takeIf { it in setOf("classic", "deck", "stream", "immersive") }?.let { setPlayerLayout(it) }
            json.optString("pb").takeIf { it in setOf("flow", "static", "theme", "dark") }?.let { setPlayerBgStyle(it) }
            json.optString("at").takeIf { it in setOf("border", "theme_fill", "cover_fill", "cover_flow") }?.let { setActiveTrackStyle(it) }
            json.optString("mp").takeIf { it in setOf("default", "theme_fill", "cover_fill", "cover_flow") }?.let { setMiniPlayerStyle(it) }
            json.optString("sk").takeIf { it in setOf("sleek", "waveform", "squiggly", "slim") }?.let { setSeekbarStyle(it) }
            json.optString("ms").takeIf { it in setOf("sleek", "waveform", "squiggly", "slim") }?.let { setMiniSeekbarStyle(it) }
            json.optString("fm").takeIf { it in setOf("playing", "always", "off") }?.let { setFlowMotion(it) }
            _ui.update { it.copy(toastMessage = I18n.tr(it.lang, "style_code_applied")) }
            true
        }.getOrElse {
            _ui.update { it.copy(toastMessage = I18n.tr(it.lang, "style_code_invalid")) }
            false
        }
    }

    fun toggleLoudnorm() {
        val next = !_ui.value.loudnorm
        prefs.edit().putBoolean("loudnorm", next).apply()
        _ui.update { it.copy(loudnorm = next) }
    }

    fun toggleAutoLyrics() {
        val next = !_ui.value.autoLyrics
        prefs.edit().putBoolean("auto_lyrics", next).apply()
        _ui.update { it.copy(autoLyrics = next) }
    }

    fun toggleDupWarn() {
        val next = !_ui.value.dupWarnEnabled
        prefs.edit().putBoolean("dup_warn", next).apply()
        _ui.update { it.copy(dupWarnEnabled = next) }
    }

    fun setAudioLang(code: String) {
        prefs.edit().putString("audio_lang", code).apply()
        _ui.update { it.copy(audioLang = code) }
    }

    fun setSubLang(code: String) {
        prefs.edit().putString("sub_lang", code).apply()
        _ui.update { it.copy(subLang = code) }
    }

    fun importCookiesUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                app.contentResolver.openInputStream(uri)?.use { ins ->
                    File(app.filesDir, "cookies.txt").outputStream().use { fos -> ins.copyTo(fos) }
                }
                _ui.update { it.copy(cookiesLoaded = File(app.filesDir, "cookies.txt").exists()) }
            }
        }
    }

    fun clearCookies() {
        runCatching { File(app.filesDir, "cookies.txt").delete() }
        _ui.update { it.copy(cookiesLoaded = false) }
    }

    fun refreshDataStats() {
        viewModelScope.launch(Dispatchers.IO) {
            val st = libraryRepo.getStats()
            val store = libraryRepo.storageBreakdown()
            val hist = libraryRepo.listHistory()
            val pls = libraryRepo.listPlaylists()
            val sps = libraryRepo.listSyncedPlaylists()
            _ui.update {
                it.copy(stats = st, storage = store, history = hist, playlists = pls, syncedPlaylists = sps)
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.clearHistory()
            _ui.update { it.copy(history = emptyList()) }
        }
    }

    fun toggleShuffle() {
        val next = !_ui.value.shuffle
        prefs.edit().putBoolean("shuffle", next).apply()
        mediaController?.shuffleModeEnabled = next
        _ui.update { it.copy(shuffle = next) }
    }

    fun cycleRepeatMode() {
        val next = when (_ui.value.repeatMode) {
            "off" -> "all"
            "all" -> "one"
            else -> "off"
        }
        prefs.edit().putString("repeat_mode", next).apply()
        mediaController?.repeatMode = toExoRepeatMode(next)
        _ui.update { it.copy(repeatMode = next) }
    }

    fun setSleepTimer(minutes: Int, endOfTrack: Boolean = false) {
        val endMs = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
        _ui.update { it.copy(sleepEndMs = endMs, sleepEndTrack = endOfTrack) }
    }

    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val nowFav = libraryRepo.toggleFavorite(item.id)
            _ui.update { cur ->
                cur.copy(
                    currentPlayerItem = if (cur.currentPlayerItem?.id == item.id) {
                        cur.currentPlayerItem.copy(favorite = nowFav)
                    } else cur.currentPlayerItem,
                    playerQueue = cur.playerQueue.map {
                        if (it.id == item.id) it.copy(favorite = nowFav) else it
                    },
                )
            }
            SaveNookWidgetProvider.requestUpdate(app)
            reloadLibraryState()
        }
    }

    fun createPlaylist(name: String, attachItemId: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val pl = libraryRepo.createPlaylist(name)
            if (pl != null && attachItemId != null) libraryRepo.toggleItemInPlaylist(pl.id, attachItemId)
            val pls = libraryRepo.listPlaylists()
            _ui.update { it.copy(playlists = pls, activePlaylistId = pl?.id ?: it.activePlaylistId) }
            reloadLibraryState()
        }
    }

    fun setActivePlaylist(id: String?) {
        _ui.update { it.copy(activePlaylistId = id) }
        reloadLibraryState()
    }

    fun toggleItemInPlaylist(plId: String, itemId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.toggleItemInPlaylist(plId, itemId)
            reloadLibraryState()
            _ui.update { it.copy(playlists = libraryRepo.listPlaylists()) }
        }
    }

    fun renamePlaylist(id: String, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (libraryRepo.renamePlaylist(id, name)) {
                val pls = libraryRepo.listPlaylists()
                _ui.update { it.copy(playlists = pls) }
            }
        }
    }

    fun deletePlaylist(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.deletePlaylist(id)
            val pls = libraryRepo.listPlaylists()
            _ui.update {
                it.copy(
                    playlists = pls,
                    activePlaylistId = if (it.activePlaylistId == id) pls.firstOrNull()?.id else it.activePlaylistId,
                )
            }
            reloadLibraryState()
        }
    }

    fun playPlaylist(playlistId: String, shuffle: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val items = libraryRepo.listItems("all", "", _ui.value.libSort, playlistId).filter { it.exists }
            if (items.isEmpty()) return@launch
            val ordered = if (shuffle) items.shuffled() else items
            viewModelScope.launch(Dispatchers.Main) {
                if (shuffle != _ui.value.shuffle) {
                    prefs.edit().putBoolean("shuffle", shuffle).apply()
                    mediaController?.shuffleModeEnabled = shuffle
                    _ui.update { it.copy(shuffle = shuffle) }
                }
                playItem(ordered.first(), forceFullScreen = false, overrideQueue = ordered)
            }
        }
    }

    fun openTagEditor(item: MediaItem?) = _ui.update { it.copy(editTagTarget = item) }

    fun saveItemTags(id: String, title: String, channel: String) {
        _ui.update { it.copy(editTagTarget = null) }
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.editItemMetadata(id, title, channel)
            val updated = libraryRepo.get(id)
            if (updated != null) {
                val exoItem = buildExoItem(updated)
                _ui.update { cur ->
                    cur.copy(
                        currentPlayerItem = if (cur.currentPlayerItem?.id == id) updated else cur.currentPlayerItem,
                        playerQueue = cur.playerQueue.map { if (it.id == id) updated else it },
                    )
                }
                viewModelScope.launch(Dispatchers.Main) {
                    val p = mediaController ?: return@launch
                    for (i in 0 until p.mediaItemCount) {
                        if (p.getMediaItemAt(i).mediaId == id) {
                            runCatching { p.replaceMediaItem(i, exoItem) }
                            break
                        }
                    }
                }
            }
            reloadLibraryState()
        }
    }

    fun addSyncedPlaylist(title: String, url: String) {
        val s = _ui.value
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.addSyncedPlaylist(title, url, s.mode, if (s.mode == "audio") s.audioFormat else s.videoFormat, if (s.mode == "audio") s.audioQuality else s.videoQuality)
            _ui.update { it.copy(syncedPlaylists = libraryRepo.listSyncedPlaylists()) }
        }
    }

    fun removeSyncedPlaylist(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.removeSyncedPlaylist(id)
            _ui.update { it.copy(syncedPlaylists = libraryRepo.listSyncedPlaylists()) }
        }
    }

    fun syncPlaylistNow(sp: SyncedPlaylist) {
        val arch = libraryRepo.archiveFile(sp.id).absolutePath
        val p = DownloadParams(
            urls = listOf(sp.url),
            mode = sp.mode,
            videoFormat = if (sp.mode == "video") sp.format else _ui.value.videoFormat,
            videoQuality = if (sp.mode == "video") sp.quality else _ui.value.videoQuality,
            audioFormat = if (sp.mode == "audio") sp.format else _ui.value.audioFormat,
            audioQuality = if (sp.mode == "audio") sp.quality else _ui.value.audioQuality,
            embedThumbTags = true,
            embedSubs = false,
            wholePlaylist = true,
            h264Compat = _ui.value.h264Compat,
            lang = _ui.value.lang,
            previewTitle = sp.title,
            previewChannel = "",
            archiveFilePath = arch,
        )
        DownloadManager.enqueueOrStart(app, p, _ui.value.wifiOnly, bypassWifi = false)
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.markSynced(sp.id)
            _ui.update { it.copy(syncedPlaylists = libraryRepo.listSyncedPlaylists()) }
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val json = libraryRepo.exportBackupJson()
                app.contentResolver.openOutputStream(uri)?.use { it.write(json.encodeToByteArray()) }
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: return@runCatching
                libraryRepo.importBackupJson(raw)
                refreshDataStats()
                reloadLibraryState()
            }
        }
    }

    fun toggleWifiServer() {
        if (wifiServer.isRunning) {
            wifiServer.stop()
            _ui.update { it.copy(wifiServerRunning = false, wifiServerUrl = "") }
        } else {
            val u = wifiServer.start()
            _ui.update { it.copy(wifiServerRunning = true, wifiServerUrl = u) }
        }
    }

    fun pullFromPcUrl(rawUrl: String) {
        val url = rawUrl.trim()
        if (!url.startsWith("http")) return
        _ui.update { it.copy(wifiPullBusy = true, wifiPullMessage = "…") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val items = WifiTransferServer.fetchRemoteItems(url)
                var got = 0
                for (r in items.take(30)) {
                    if (WifiTransferServer.downloadRemoteItem(app, url, r, libraryRepo) != null) got++
                }
                reloadLibraryState()
                _ui.update { it.copy(wifiPullBusy = false, wifiPullMessage = "OK ($got / ${items.size})") }
            } catch (e: Exception) {
                _ui.update { it.copy(wifiPullBusy = false, wifiPullMessage = e.localizedMessage ?: "Error") }
            }
        }
    }

    fun loadLyricsForCurrent(force: Boolean = false) {
        val item = _ui.value.currentPlayerItem ?: return
        if (!force && !_ui.value.autoLyrics) return
        _ui.update { it.copy(lyricsLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val res = LyricsRepo.getLyrics(app, item, fetchOnline = force || _ui.value.autoLyrics)
            _ui.update {
                if (it.currentPlayerItem?.id == item.id) it.copy(lyricsResult = res, lyricsLoading = false)
                else it.copy(lyricsLoading = false)
            }
        }
    }

    fun selectAudioTrack(groupIndex: Int) {
        val p = mediaController ?: return
        val g = p.currentTracks.groups.getOrNull(groupIndex) ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup, 0))
            .build()
    }

    fun setTheme(themeId: String) {
        prefs.edit().putString("theme", themeId).apply()
        _ui.update { it.copy(themeId = themeId) }
        SaveNookWidgetProvider.requestUpdate(app)
        if (FloatingDownloadService.isRunning) {
            runCatching {
                app.startService(android.content.Intent(app, FloatingDownloadService::class.java).apply {
                    action = FloatingDownloadService.ACTION_REFRESH
                })
            }
        }
    }

    fun setStudioOpen(open: Boolean) {
        _ui.update { it.copy(studioOpen = open) }
    }

    fun setActiveTrackStyle(style: String) {
        if (style !in setOf("border", "theme_fill", "cover_fill", "cover_flow")) return
        prefs.edit().putString("active_track_style", style).apply()
        _ui.update { it.copy(activeTrackStyle = style) }
    }

    fun setMiniPlayerStyle(style: String) {
        if (style !in setOf("default", "theme_fill", "cover_fill", "cover_flow")) return
        prefs.edit().putString("mini_player_style", style).apply()
        _ui.update { it.copy(miniPlayerStyle = style) }
    }

    fun setPlayerBgStyle(style: String) {
        if (style !in setOf("flow", "static", "theme", "dark")) return
        prefs.edit().putString("player_bg_style", style).apply()
        _ui.update { it.copy(playerBgStyle = style) }
    }

    fun setPlayerLayout(layout: String) {
        if (layout !in setOf("classic", "deck", "stream", "immersive")) return
        prefs.edit().putString("player_layout", layout).apply()
        _ui.update { it.copy(playerLayout = layout) }
    }

    fun setUiShape(shape: String) {
        if (shape !in setOf("rounded", "square")) return
        prefs.edit().putString("ui_shape", shape).apply()
        _ui.update { it.copy(uiShape = shape) }
        SaveNookWidgetProvider.requestUpdate(app)
    }

    fun setCoverStyle(style: String) {
        if (style !in setOf("standard", "vinyl", "borderless")) return
        prefs.edit().putString("cover_style", style).apply()
        _ui.update { it.copy(coverStyle = style) }
    }

    fun setGlassMode(enabled: Boolean) {
        prefs.edit().putBoolean("glass_mode", enabled).apply()
        _ui.update { it.copy(glassMode = enabled) }
    }

    fun toggleGlassMode() = setGlassMode(!_ui.value.glassMode)

    fun setUiFont(font: String) {
        if (font !in setOf("system", "geometric", "soft", "mono")) return
        prefs.edit().putString("ui_font", font).apply()
        _ui.update { it.copy(uiFont = font) }
    }

    fun setUiDensity(density: String) {
        if (density !in setOf("compact", "normal", "spacious")) return
        prefs.edit().putString("ui_density", density).apply()
        _ui.update { it.copy(uiDensity = density) }
    }

    fun setFlowMotion(mode: String) {
        if (mode !in setOf("playing", "always", "off")) return
        prefs.edit().putString("flow_motion", mode).apply()
        _ui.update { it.copy(flowMotion = mode) }
    }

    fun setSeekbarStyle(style: String) {
        if (style !in setOf("sleek", "waveform", "squiggly", "slim")) return
        prefs.edit().putString("seekbar_style", style).apply()
        _ui.update { it.copy(seekbarStyle = style) }
    }

    fun setMiniSeekbarStyle(style: String) {
        if (style !in setOf("sleek", "waveform", "squiggly", "slim")) return
        prefs.edit().putString("mini_seekbar_style", style).apply()
        _ui.update { it.copy(miniSeekbarStyle = style) }
    }

    fun toggleReducedMotion() {
        val next = !_ui.value.reducedMotion
        prefs.edit().putBoolean("reduced_motion", next).apply()
        _ui.update { it.copy(reducedMotion = next) }
    }

    fun setIcon(iconId: String) {
        prefs.edit().putString("icon", iconId).apply()
        _ui.update { it.copy(iconId = iconId) }
        runCatching { AppIconManager.applyIcon(app, iconId) }
        SaveNookWidgetProvider.requestUpdate(app)
        if (FloatingDownloadService.isRunning) {
            runCatching {
                app.startService(android.content.Intent(app, FloatingDownloadService::class.java).apply {
                    action = FloatingDownloadService.ACTION_REFRESH
                })
            }
        }
    }

    fun toggleWifiOnly() {
        val next = !_ui.value.wifiOnly
        prefs.edit().putBoolean("wifi_only", next).apply()
        _ui.update { it.copy(wifiOnly = next) }
    }

    fun toggleGestures() {
        val next = !_ui.value.gesturesEnabled
        prefs.edit().putBoolean("gestures", next).apply()
        _ui.update { it.copy(gesturesEnabled = next) }
    }

    fun toggleResumeEnabled() {
        val next = !_ui.value.resumeEnabled
        prefs.edit().putBoolean("resume_pos", next).apply()
        _ui.update { it.copy(resumeEnabled = next) }
    }

    fun toggleSponsorBlock() {
        val next = !_ui.value.sponsorBlock
        prefs.edit().putBoolean("sponsorblock", next).apply()
        _ui.update { it.copy(sponsorBlock = next) }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val sz = libraryRepo.cacheStatsBytes()
            _ui.update { it.copy(cacheSizeBytes = sz) }
        }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.clearYtDlpCache()
            val sz = libraryRepo.cacheStatsBytes()
            _ui.update { it.copy(cacheSizeBytes = sz) }
        }
    }

    fun setLang(prefCode: String) {
        if (prefCode != I18n.LANG_AUTO && !I18n.LANGS.containsKey(prefCode)) return
        prefs.edit().putString("lang", prefCode).apply()
        val resolved = if (prefCode == I18n.LANG_AUTO) I18n.detectLang() else prefCode
        _ui.update { cur ->
            val updateReadyStatus = !cur.downloading && !cur.statusIsError
            cur.copy(
                langPref = prefCode,
                lang = resolved,
                statusText = if (updateReadyStatus) I18n.tr(resolved, "ready") else cur.statusText,
            )
        }
    }

    fun setActiveTab(tab: Int) {
        _ui.update { it.copy(activeTab = tab) }
        if (tab == 1) reloadLibraryState()
    }

    fun handleSharedText(shared: String?) {
        if (shared.isNullOrBlank()) return
        val urls = extractUrls(shared)
        val newText = if (urls.isNotEmpty()) urls.joinToString("\n") else shared.trim()
        _ui.update { it.copy(activeTab = 0, settingsOpen = false) }
        onUrlChanged(newText)
    }

    fun playItemById(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val item = libraryRepo.get(id) ?: return@launch
            reloadLibraryState()
            viewModelScope.launch(Dispatchers.Main) {
                setActiveTab(1)
                playItem(item)
            }
        }
    }

    fun onUrlChanged(text: String) {
        val urls = extractUrls(text)
        val singlePlat = if (urls.size == 1) PlatformResolver.detectPlatform(urls.first()) else null
        val prevSingle = _ui.value.detectedUrls.firstOrNull()
        val urlChanged = urls.firstOrNull() != prevSingle

        if (urls.isEmpty()) autoModeUrl = null

        _ui.update { cur ->
            val shouldAutoAudio = singlePlat != null && singlePlat.preferAudio &&
                autoModeUrl != urls.first() && !cur.downloading
            if (shouldAutoAudio) {
                autoModeUrl = urls.first()
                prefs.edit().putString("mode", "audio").apply()
            }
            cur.copy(
                urlText = text,
                detectedUrls = urls,
                mode = if (shouldAutoAudio) "audio" else cur.mode,
                searchVisible = if (urls.isNotEmpty()) false else cur.searchVisible,
                previewPlatform = singlePlat,
                previewTrackCount = if (urlChanged) 0 else cur.previewTrackCount,
                previewTitle = if (urls.isEmpty() || urlChanged) "" else cur.previewTitle,
                previewChannel = if (urls.isEmpty() || urlChanged) "" else cur.previewChannel,
                previewThumbUrl = if (urls.isEmpty() || urlChanged) null else cur.previewThumbUrl,
                previewLoading = urls.size == 1,
            )
        }

        previewJob?.cancel()
        if (urls.size == 1) {
            val targetUrl = urls.first()
            previewJob = viewModelScope.launch(Dispatchers.IO) {
                delay(120L)
                // Launch yt-dlp prefetch in parallel with fast oEmbed/OpenGraph preview
                val pfJob = if (!PlatformResolver.isMusicResolverUrl(targetUrl) && !_ui.value.wholePlaylist) {
                    launch { DownloadManager.prefetchUrl(targetUrl) }
                } else null
                val fp = PlatformResolver.fetchFastPreview(targetUrl)
                if (fp != null) {
                    fp.spotify?.let { DownloadManager.cacheSpotifyCollection(targetUrl, it) }
                    _ui.update { cur ->
                        if (cur.detectedUrls.firstOrNull() != targetUrl) cur
                        else cur.copy(
                            previewLoading = false,
                            previewPlatform = fp.platform,
                            previewTitle = fp.title,
                            previewChannel = fp.channel,
                            previewThumbUrl = fp.thumbUrl ?: fp.thumbFallbackUrl,
                            previewTrackCount = fp.trackCount,
                        )
                    }
                } else {
                    _ui.update { cur ->
                        if (cur.detectedUrls.firstOrNull() != targetUrl) cur
                        else cur.copy(previewLoading = false)
                    }
                }
                pfJob?.join()
            }
        }
    }

    // In-app search
    fun runSearch(source: String? = null) {
        val query = _ui.value.urlText.trim()
        if (query.isBlank() || extractUrls(query).isNotEmpty()) return
        val src = source ?: _ui.value.searchSource
        _ui.update { it.copy(searchSource = src, searchVisible = true, searchLoading = true, searchResults = emptyList()) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            val res = DownloadManager.searchMedia(query, src)
            _ui.update { it.copy(searchLoading = false, searchResults = res) }
        }
    }

    fun hideSearch() = _ui.update { it.copy(searchVisible = false) }

    fun setTrimFrom(v: String) = _ui.update { it.copy(trimFrom = v) }
    fun setTrimTo(v: String) = _ui.update { it.copy(trimTo = v) }

    fun setMode(mode: String) {
        prefs.edit().putString("mode", mode).apply()
        _ui.update { it.copy(mode = mode) }
    }

    fun setVideoFormat(fmt: String) {
        prefs.edit().putString("vfmt", fmt).apply()
        _ui.update { it.copy(videoFormat = fmt) }
    }

    fun setVideoQuality(q: String) {
        prefs.edit().putString("vq", q).apply()
        _ui.update { it.copy(videoQuality = q) }
    }

    fun setAudioFormat(fmt: String) {
        prefs.edit().putString("afmt", fmt).apply()
        _ui.update { it.copy(audioFormat = fmt) }
    }

    fun setAudioQuality(q: String) {
        prefs.edit().putString("aq", q).apply()
        _ui.update { it.copy(audioQuality = q) }
    }

    fun toggleThumbTags() {
        val next = !_ui.value.embedThumbTags
        prefs.edit().putBoolean("thumb", next).apply()
        _ui.update { it.copy(embedThumbTags = next) }
    }

    fun toggleSubs() {
        val next = !_ui.value.embedSubs
        prefs.edit().putBoolean("subs", next).apply()
        _ui.update { it.copy(embedSubs = next) }
    }

    fun toggleWholePlaylist() {
        val next = !_ui.value.wholePlaylist
        prefs.edit().putBoolean("playlist", next).apply()
        _ui.update { it.copy(wholePlaylist = next) }
    }

    fun toggleCompat() {
        val next = !_ui.value.h264Compat
        prefs.edit().putBoolean("compat", next).apply()
        _ui.update { it.copy(h264Compat = next) }
    }

    fun startDownload(bypassWifi: Boolean = false, ignoreDuplicate: Boolean = false) {
        val snap = _ui.value
        val urls = extractUrls(snap.urlText)
        if (urls.isEmpty()) {
            if (snap.urlText.isNotBlank()) runSearch()
            else DownloadManager.setStatusMessage(I18n.tr(snap.lang, "bad_url"), isError = true)
            return
        }
        if (!ignoreDuplicate && snap.dupWarnEnabled && urls.size == 1) {
            val dup = libraryRepo.findDuplicate(urls.first(), snap.previewTitle, snap.mode)
            if (dup != null) {
                _ui.update { it.copy(duplicateItem = dup) }
                return
            }
        }
        val ckFile = File(app.filesDir, "cookies.txt")
        val params = DownloadParams(
            urls = urls,
            mode = snap.mode,
            videoFormat = snap.videoFormat,
            videoQuality = snap.videoQuality,
            audioFormat = snap.audioFormat,
            audioQuality = snap.audioQuality,
            embedThumbTags = snap.embedThumbTags,
            embedSubs = snap.embedSubs,
            wholePlaylist = snap.wholePlaylist,
            h264Compat = snap.h264Compat,
            lang = snap.lang,
            previewTitle = snap.previewTitle,
            previewChannel = snap.previewChannel,
            trimFrom = snap.trimFrom,
            trimTo = snap.trimTo,
            sponsorBlock = snap.sponsorBlock,
            loudnorm = snap.loudnorm,
            cookiesFilePath = if (ckFile.exists()) ckFile.absolutePath else null,
            audioLang = snap.audioLang,
            subLang = snap.subLang,
            turboFragments = snap.turboFragments,
        )
        val ok = DownloadManager.enqueueOrStart(app, params, snap.wifiOnly, bypassWifi)
        if (!ok) {
            _ui.update { it.copy(wifiBlockedParams = params) }
        } else if (snap.downloading) {
            onUrlChanged("")
        }
    }

    fun dismissDuplicate() = _ui.update { it.copy(duplicateItem = null) }

    fun confirmCellularDownload() {
        val p = _ui.value.wifiBlockedParams ?: return
        _ui.update { it.copy(wifiBlockedParams = null) }
        DownloadManager.enqueueOrStart(app, p, wifiOnly = false, bypassWifi = true)
    }

    fun dismissWifiBlocked() = _ui.update { it.copy(wifiBlockedParams = null) }
    fun cancelDownload() = DownloadManager.cancelDownload()
    fun removeFromQueue(id: Long) = DownloadManager.removeFromQueue(id)
    fun moveQueueItem(id: Long, delta: Int) = DownloadManager.moveQueueItem(id, delta)
    fun clearQueue() = DownloadManager.clearQueue()

    fun redownloadItem(item: MediaItem) {
        val url = item.sourceUrl ?: return
        _ui.update { it.copy(activeTab = 0, mode = item.kind) }
        onUrlChanged(url)
        startDownload()
    }

    // Library operations
    fun setStartTab(tab: Int) {
        val v = tab.coerceIn(0, 1)
        prefs.edit().putInt("start_tab", v).apply()
        _ui.update { it.copy(startTab = v) }
    }

    fun setLibLayout(layout: String) {
        if (layout !in setOf("compact", "normal", "grid")) return
        prefs.edit().putString("lib_layout", layout).apply()
        _ui.update { it.copy(libLayout = layout) }
    }

    fun setLibSource(source: String) {
        if (source !in setOf("all", "downloaded", "device")) return
        _ui.update { it.copy(libSource = source) }
        reloadLibraryState()
    }

    fun consumeToast() = _ui.update { it.copy(toastMessage = null) }

    fun setLibFilter(filter: String) {
        _ui.update {
            val nextPl = if (filter == "playlists" && it.activePlaylistId == null) it.playlists.firstOrNull()?.id else it.activePlaylistId
            it.copy(libFilter = filter, activePlaylistId = nextPl)
        }
        reloadLibraryState()
    }

    fun setLibQuery(q: String) {
        _ui.update { it.copy(libQuery = q) }
        reloadLibraryState()
    }

    fun setLibSort(sort: String) {
        prefs.edit().putString("lib_sort", sort).apply()
        _ui.update { it.copy(libSort = sort) }
        reloadLibraryState()
    }

    fun reorderLibraryItem(fromId: String, toId: String) {
        if (fromId == toId) return
        val curList = _ui.value.libraryItems
        val fromIdx = curList.indexOfFirst { it.id == fromId }
        val toIdx = curList.indexOfFirst { it.id == toId }
        if (fromIdx < 0 || toIdx < 0) return
        val visibleIds = curList.map { it.id }
        val nextList = curList.toMutableList().apply {
            val moved = removeAt(fromIdx)
            add(toIdx, moved)
        }
        prefs.edit().putString("lib_sort", "custom").apply()
        _ui.update { it.copy(libSort = "custom", libraryItems = nextList) }
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.reorderItems(fromId, toId, visibleIds)
        }
    }

    // Batch multi-select (#6)
    fun toggleSelectionMode(initialId: String? = null) {
        _ui.update { cur ->
            if (cur.selectionMode && initialId == null) {
                cur.copy(selectionMode = false, selectedIds = emptySet())
            } else {
                cur.copy(
                    selectionMode = true,
                    selectedIds = if (initialId != null) cur.selectedIds + initialId else cur.selectedIds,
                )
            }
        }
    }

    fun toggleSelectItem(id: String) {
        _ui.update { cur ->
            val next = if (id in cur.selectedIds) cur.selectedIds - id else cur.selectedIds + id
            cur.copy(selectedIds = next, selectionMode = next.isNotEmpty() || cur.selectionMode)
        }
    }

    fun selectAllVisible() {
        _ui.update { cur ->
            val allIds = cur.libraryItems.map { it.id }.toSet()
            val next = if (cur.selectedIds.size == allIds.size) emptySet() else allIds
            cur.copy(selectionMode = true, selectedIds = next)
        }
    }

    fun clearSelection() = _ui.update { it.copy(selectionMode = false, selectedIds = emptySet()) }

    fun batchFavorite() {
        val ids = _ui.value.selectedIds
        if (ids.isEmpty()) return
        clearSelection()
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.setFavoriteBatch(ids, true)
            reloadLibraryState()
        }
    }

    fun batchAddToPlaylist(playlistId: String) {
        val ids = _ui.value.selectedIds
        if (ids.isEmpty()) return
        clearSelection()
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.addItemsToPlaylist(playlistId, ids)
            reloadLibraryState()
        }
    }

    fun batchDelete(deleteFromDevice: Boolean) {
        val ids = _ui.value.selectedIds
        if (ids.isEmpty()) return
        if (_ui.value.currentPlayerItem?.id in ids) stopPlayer()
        clearSelection()
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.removeItemsBatch(ids, deleteFromDevice)
            reloadLibraryState()
        }
    }

    fun reloadLibraryState() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = _ui.value
            val f = if (s.libFilter == "playlists") "all" else s.libFilter
            val pid = if (s.libFilter == "playlists") s.activePlaylistId else null
            val rawList = libraryRepo.listItems(f, s.libQuery, s.libSort, pid, s.libSource)
            val list = when (s.libGroupBy) {
                "recent" -> rawList.filter { it.lastPlayedAt > 0L }.sortedByDescending { it.lastPlayedAt }
                    .ifEmpty { rawList }
                "top" -> rawList.filter { it.playCount > 0 }.sortedByDescending { it.playCount }
                    .ifEmpty { rawList }
                else -> rawList
            }
            val total = libraryRepo.count()
            val bytes = list.sumOf { it.sizeBytes }
            val pls = libraryRepo.listPlaylists()
            val hasDev = libraryRepo.hasDeviceItems()
            val allAud = libraryRepo.listItems("audio", "", s.libSort).filter { it.exists }
            _ui.update {
                it.copy(
                    libraryItems = list,
                    allAudioItems = allAud,
                    totalLibraryCount = total,
                    totalLibraryBytes = bytes,
                    playlists = pls,
                    hasDeviceItems = hasDev,
                    initialLibraryLoaded = true,
                )
            }
        }
    }

    private fun emitImportToast(added: Int, skippedDup: Int) {
        val lang = _ui.value.lang
        val msg = when {
            added > 0 && skippedDup > 0 -> I18n.tr(lang, "lib_import_mixed", "a" to added, "d" to skippedDup)
            added == 0 && skippedDup > 0 -> I18n.tr(lang, "lib_import_all_dup", "d" to skippedDup)
            else -> return
        }
        _ui.update { it.copy(toastMessage = msg) }
    }

    fun scanFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(scanningCount = 0) }
            val (added, skippedDup) = libraryRepo.scanTreeUri(treeUri) { count ->
                _ui.update { it.copy(scanningCount = count) }
            }
            _ui.update { it.copy(scanningCount = null) }
            emitImportToast(added, skippedDup)
            reloadLibraryState()
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(scanningCount = 0) }
            val (added, skippedDup) = libraryRepo.importDocumentUris(uris) { count ->
                _ui.update { it.copy(scanningCount = count) }
            }
            _ui.update { it.copy(scanningCount = null) }
            emitImportToast(added, skippedDup)
            reloadLibraryState()
        }
    }

    fun scanDeviceMedia(includeAudio: Boolean = true, includeVideo: Boolean = true) {
        if (_ui.value.scanningCount != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(scanningCount = 0) }
            val (added, skippedDup) = libraryRepo.scanDeviceMedia(includeAudio, includeVideo) { count ->
                _ui.update { it.copy(scanningCount = count) }
            }
            _ui.update { it.copy(scanningCount = null) }
            emitImportToast(added, skippedDup)
            reloadLibraryState()
        }
    }

    fun refreshLibrary() {
        if (_ui.value.scanningCount != null) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(scanningCount = 0) }
            libraryRepo.refreshAll { count ->
                _ui.update { it.copy(scanningCount = count) }
            }
            _ui.update { it.copy(scanningCount = null) }
            reloadLibraryState()
        }
    }

    fun askRemoveItem(item: MediaItem?) {
        _ui.update { it.copy(deleteTarget = item) }
    }

    fun confirmRemoveItem(deleteFromDevice: Boolean) {
        val target = _ui.value.deleteTarget ?: return
        if (_ui.value.currentPlayerItem?.id == target.id) {
            stopPlayer()
        }
        _ui.update { it.copy(deleteTarget = null) }
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.removeItem(target.id, deleteFromDevice)
            reloadLibraryState()
        }
    }

    private fun buildExoItem(item: MediaItem): ExoMediaItem {
        val artUri = item.thumbPath?.let { p ->
            val f = File(p)
            if (f.exists()) {
                runCatching {
                    FileProvider.getUriForFile(app, "${app.packageName}.provider", f)
                }.getOrNull()
            } else null
        }
        val meta = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.channel.ifBlank { "SaveNook" })
            .setArtworkUri(artUri)
            .build()
        return ExoMediaItem.Builder()
            .setUri(Uri.parse(item.uriString))
            .setMediaId(item.id)
            .setMediaMetadata(meta)
            .build()
    }

    // Player operations
    fun playItem(item: MediaItem, forceFullScreen: Boolean = false, overrideQueue: List<MediaItem>? = null) {
        if (!item.exists) return
        val p = mediaController ?: return
        val cur = _ui.value
        val openFull = forceFullScreen || item.kind == "video"

        if (overrideQueue == null && cur.currentPlayerItem?.id == item.id) {
            if (openFull && !cur.fullPlayerOpen) {
                _ui.update { it.copy(fullPlayerOpen = true) }
                if (!p.isPlaying) togglePlayPause()
            } else {
                togglePlayPause()
            }
            return
        }

        saveCurrentPosition()
        pendingRestoredAudio = false
        val queue = (overrideQueue ?: buildQueueFor(item)).let { q ->
            if (q.any { it.id == item.id }) q else listOf(item) + q
        }
        val startIdx = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        // Resume only for videos or long podcasts (>=15 min); switching to a song ALWAYS starts from 0:00
        val resumeMs = if (cur.resumeEnabled && canResumeItem(item) && item.lastPositionMs > 5_000L &&
            item.lastPositionMs < (item.durationSec * 1000L) - 10_000L
        ) item.lastPositionMs else 0L
        lastSavedPosMs = resumeMs
        lastPersistedTrackPosMs = resumeMs
        crossfadeTriggeredFor = null
        persistLastTrack(item, resumeMs)
        viewModelScope.launch(Dispatchers.IO) { libraryRepo.recordTrackPlayed(item.id) }
        SaveNookWidgetProvider.requestUpdate(app)

        _ui.update {
            it.copy(
                currentPlayerItem = item,
                fullPlayerOpen = openFull,
                positionMs = resumeMs,
                durationMs = item.durationSec * 1000L,
                playerQueue = queue,
                lyricsResult = LyricsResult(),
            )
        }
        loadWaveformForItem(item)
        // Only send state-changing IPC calls so SystemUI / Dynamic Island never get spammed
        if (p.volume < 0.99f) p.volume = 1f
        val wantRepeat = toExoRepeatMode(cur.repeatMode)
        if (p.repeatMode != wantRepeat) p.repeatMode = wantRepeat
        if (p.shuffleModeEnabled != cur.shuffle) p.shuffleModeEnabled = cur.shuffle
        val effPitch = if (_ui.value.audioFxEnabled) _ui.value.playbackPitch.coerceIn(0.6f, 1.5f) else 1.0f
        if (kotlin.math.abs(p.playbackParameters.speed - _ui.value.playbackSpeed) > 0.01f ||
            kotlin.math.abs(p.playbackParameters.pitch - effPitch) > 0.01f
        ) {
            p.playbackParameters = PlaybackParameters(_ui.value.playbackSpeed, effPitch)
        }

        // Fast path: if queue is unchanged and item is already in ExoPlayer, seek atomically (1 IPC, 0 rebuild lag!)
        val samePlaylist = overrideQueue == null &&
            p.mediaItemCount == queue.size &&
            queue.indices.all { idx -> p.getMediaItemAt(idx).mediaId == queue[idx].id }

        if (samePlaylist) {
            p.seekTo(startIdx, resumeMs)
            if (!p.playWhenReady) p.play()
        } else {
            val exoItems = queue.map { buildExoItem(it) }
            p.setMediaItems(exoItems, startIdx, resumeMs)
            p.prepare()
            if (!p.playWhenReady) p.play()
        }
        if (item.kind == "audio" && _ui.value.autoLyrics) loadLyricsForCurrent(force = false)
    }

    fun playNext(item: MediaItem) {
        if (!item.exists) return
        val p = mediaController
        val cur = _ui.value.currentPlayerItem
        if (p == null || cur == null || p.mediaItemCount == 0) {
            playItem(item)
            return
        }
        if (cur.id == item.id) return
        val curIdx = p.currentMediaItemIndex.coerceIn(0, (p.mediaItemCount - 1).coerceAtLeast(0))
        val insertIdx = (curIdx + 1).coerceAtMost(p.mediaItemCount)
        p.addMediaItem(insertIdx, buildExoItem(item))
        val newQ = _ui.value.playerQueue.toMutableList().apply {
            val uiCur = indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
            // Keep one clean copy right after the active track
            for (i in size - 1 downTo 0) {
                if (i != uiCur && this[i].id == item.id) removeAt(i)
            }
            val updatedCur = indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
            add((updatedCur + 1).coerceAtMost(size), item)
        }
        _ui.update {
            it.copy(
                playerQueue = newQ,
                toastMessage = I18n.tr(it.lang, "queued_next"),
            )
        }
    }

    fun addToQueue(item: MediaItem) {
        if (!item.exists) return
        val p = mediaController
        val cur = _ui.value.currentPlayerItem
        if (p == null || cur == null || p.mediaItemCount == 0) {
            playItem(item)
            return
        }
        p.addMediaItem(buildExoItem(item))
        val newQ = _ui.value.playerQueue + item
        _ui.update {
            it.copy(
                playerQueue = newQ,
                toastMessage = I18n.tr(it.lang, "queued_end"),
            )
        }
    }

    fun movePlayerQueueItem(fromIdx: Int, toIdx: Int) {
        val curQ = _ui.value.playerQueue
        if (fromIdx !in curQ.indices || toIdx !in curQ.indices || fromIdx == toIdx) return
        val nextQ = curQ.toMutableList().apply {
            val moved = removeAt(fromIdx)
            add(toIdx, moved)
        }
        val p = mediaController
        if (p != null && p.mediaItemCount == curQ.size) {
            runCatching { p.moveMediaItem(fromIdx, toIdx) }
        }
        _ui.update { it.copy(playerQueue = nextQ) }
    }

    private fun buildQueueFor(item: MediaItem): List<MediaItem> {
        val visible = _ui.value.libraryItems.filter { it.exists }
        val sameKind = visible.filter { it.kind == item.kind }
        if (sameKind.size > 1 && sameKind.any { it.id == item.id }) {
            return sameKind
        }
        // Fallback to full library of same kind (e.g. when launched from Download tab or filtered search)
        val allSameKind = libraryRepo.listItems(
            filter = item.kind,
            query = "",
            sort = _ui.value.libSort,
        ).filter { it.exists }
        return when {
            allSameKind.any { it.id == item.id } -> allSameKind
            sameKind.any { it.id == item.id } -> sameKind
            visible.any { it.id == item.id } -> visible
            else -> listOf(item) + allSameKind
        }
    }

    fun openPlayerFromNotification() {
        if (_ui.value.currentPlayerItem != null) {
            _ui.update { it.copy(fullPlayerOpen = true, settingsOpen = false) }
        }
    }

    fun expandToFullPlayer() {
        if (_ui.value.currentPlayerItem != null) {
            _ui.update { it.copy(fullPlayerOpen = true) }
        }
    }

    fun closeFullPlayer() {
        saveCurrentPosition()
        val cur = _ui.value.currentPlayerItem
        val p = mediaController
        if (cur?.kind == "video") {
            p?.pause()
            _ui.update {
                it.copy(
                    fullPlayerOpen = false,
                    currentPlayerItem = null,
                    isPlaying = false,
                )
            }
            p?.stop()
            p?.clearMediaItems()
        } else {
            // Audio continues seamlessly in background + mini-player + lock-screen notification!
            _ui.update { it.copy(fullPlayerOpen = false) }
        }
    }

    fun stopPlayer() {
        pendingRestoredAudio = false
        clearLastTrack()
        mediaController?.pause()
        mediaController?.stop()
        mediaController?.clearMediaItems()
        _ui.update {
            it.copy(
                currentPlayerItem = null,
                fullPlayerOpen = false,
                isPlaying = false,
                positionMs = 0L,
                durationMs = 0L,
                currentWaveform = emptyList(),
            )
        }
        waveformJob?.cancel()
    }

    fun togglePlayPause() {
        val p = mediaController ?: return
        val s = _ui.value
        val cur = s.currentPlayerItem ?: return
        if (pendingRestoredAudio || p.mediaItemCount == 0) {
            pendingRestoredAudio = false
            val q = s.playerQueue.ifEmpty { buildQueueFor(cur) }.let { list ->
                if (list.any { it.id == cur.id }) list else listOf(cur) + list
            }
            val startIdx = q.indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
            val startMs = s.positionMs.coerceAtLeast(0L)
            if (p.volume < 0.99f) p.volume = 1f
            val wantRepeat = toExoRepeatMode(s.repeatMode)
            if (p.repeatMode != wantRepeat) p.repeatMode = wantRepeat
            if (p.shuffleModeEnabled != s.shuffle) p.shuffleModeEnabled = s.shuffle
            val effPitch = if (s.audioFxEnabled) s.playbackPitch.coerceIn(0.6f, 1.5f) else 1.0f
            if (kotlin.math.abs(p.playbackParameters.speed - s.playbackSpeed) > 0.01f ||
                kotlin.math.abs(p.playbackParameters.pitch - effPitch) > 0.01f
            ) {
                p.playbackParameters = PlaybackParameters(s.playbackSpeed, effPitch)
            }
            p.setMediaItems(q.map { buildExoItem(it) }, startIdx, startMs)
            p.prepare()
            p.play()
            return
        }
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
            p.play()
        }
    }

    fun seekTo(ms: Long) {
        val p = mediaController ?: return
        val cur = _ui.value.currentPlayerItem
        val dur = if (pendingRestoredAudio || p.mediaItemCount == 0) {
            _ui.value.durationMs
        } else {
            p.duration.takeIf { it > 0L } ?: _ui.value.durationMs
        }
        val clamped = if (dur > 0L) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
        if (!pendingRestoredAudio && p.mediaItemCount > 0) {
            p.seekTo(clamped)
        }
        _ui.update { it.copy(positionMs = clamped) }
        if (cur != null) {
            lastPersistedTrackPosMs = clamped
            persistLastTrack(cur, clamped)
        }
    }

    fun seekBy(deltaMs: Long) {
        val p = mediaController ?: return
        val base = if (pendingRestoredAudio || p.mediaItemCount == 0) _ui.value.positionMs else p.currentPosition
        seekTo(base + deltaMs)
    }

    fun stepQueue(delta: Int, fromAutoNext: Boolean = false) {
        val p = mediaController ?: return
        val s = _ui.value
        val cur = s.currentPlayerItem ?: return
        saveCurrentPosition()
        pendingRestoredAudio = false
        crossfadeTriggeredFor = null
        lastSavedPosMs = 0L
        lastPersistedTrackPosMs = 0L

        if (p.mediaItemCount > 1) {
            if (p.volume < 0.99f) p.volume = 1f
            if (delta > 0) {
                if (p.hasNextMediaItem()) {
                    // Single atomic IPC — avoids double decoder flush & Dynamic Island stutter
                    p.seekToNextMediaItem()
                    if (!p.playWhenReady) p.play()
                } else if (!fromAutoNext || s.repeatMode == "all") {
                    p.seekTo(0, 0L)
                    if (!p.playWhenReady) p.play()
                } else {
                    p.pause()
                    p.seekTo(0L)
                }
            } else {
                if (p.hasPreviousMediaItem()) {
                    p.seekToPreviousMediaItem()
                    if (!p.playWhenReady) p.play()
                } else {
                    p.seekTo((p.mediaItemCount - 1).coerceAtLeast(0), 0L)
                    if (!p.playWhenReady) p.play()
                }
            }
            _ui.update { it.copy(positionMs = 0L) }
            return
        }

        val q = s.playerQueue.ifEmpty { buildQueueFor(cur) }
        if (q.isEmpty()) return
        val idx = q.indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
        val nextIdx = (idx + delta + q.size) % q.size
        val nextItem = q[nextIdx]
        val keepFull = s.fullPlayerOpen || nextItem.kind == "video"
        _ui.update {
            it.copy(
                currentPlayerItem = nextItem,
                fullPlayerOpen = keepFull,
                positionMs = 0L,
                durationMs = nextItem.durationSec * 1000L,
                playerQueue = q,
                lyricsResult = LyricsResult(),
            )
        }
        loadWaveformForItem(nextItem)
        p.volume = 1f
        p.setMediaItems(q.map { buildExoItem(it) }, nextIdx, 0L)
        p.prepare()
        val effPitch = if (_ui.value.audioFxEnabled) _ui.value.playbackPitch.coerceIn(0.6f, 1.5f) else 1.0f
        p.playbackParameters = PlaybackParameters(_ui.value.playbackSpeed, effPitch)
        p.play()
        if (nextItem.kind == "audio" && s.autoLyrics) loadLyricsForCurrent(force = false)
    }

    fun setPlaybackSpeed(speed: Float) {
        _ui.update { it.copy(playbackSpeed = speed) }
        applyPlaybackParams()
    }

    fun setTemporarySpeed(speed: Float) {
        val pitch = if (_ui.value.audioFxEnabled) _ui.value.playbackPitch.coerceIn(0.6f, 1.5f) else 1.0f
        mediaController?.playbackParameters = PlaybackParameters(speed, pitch)
    }

    fun toggleSubtitles() {
        val p = mediaController ?: return
        val next = !_ui.value.subtitlesEnabled
        p.trackSelectionParameters = p.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !next)
            .build()
        _ui.update { it.copy(subtitlesEnabled = next) }
    }

    fun toggleAutoNext() {
        val next = !_ui.value.autoNext
        prefs.edit().putBoolean("autonext", next).apply()
        _ui.update { it.copy(autoNext = next) }
    }

    override fun onCleared() {
        super.onCleared()
        wifiServer.stop()
        saveCurrentPosition()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }

    companion object {
        private val URL_REGEX = Regex("https?://\\S+")

        fun extractUrls(text: String): List<String> =
            URL_REGEX.findAll(text)
                .map { it.value.trimEnd(',', ';', ')') }
                .filter { it.isNotBlank() }
                .distinct()
                .toList()

        fun formatEta(sec: Long): String {
            if (sec < 0L || sec > 86400L) return "--:--"
            val h = sec / 3600L
            val m = (sec % 3600L) / 60L
            val s = sec % 60L
            return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
        }

        fun formatDuration(sec: Long): String {
            if (sec <= 0L) return "0:00"
            val h = sec / 3600L
            val m = (sec % 3600L) / 60L
            val s = sec % 60L
            return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }

        fun formatSize(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(Locale.US, "%.2f GB", mb / 1024.0)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }

        fun mapFriendlyError(lang: String, raw: String): String {
            val low = raw.lowercase(Locale.ROOT)
            return when {
                low.contains("private video") -> I18n.tr(lang, "err_private")
                low.contains("confirm your age") || low.contains("age-restricted") -> I18n.tr(lang, "err_age")
                low.contains("not a bot") || low.contains("sign in to confirm") -> I18n.tr(lang, "err_bot")
                low.contains("not available in your country") || low.contains("geo-restricted") -> I18n.tr(lang, "err_geo")
                low.contains("video unavailable") || low.contains("has been removed") -> I18n.tr(lang, "err_unavailable")
                low.contains("http error 403") || low.contains("403: forbidden") -> I18n.tr(lang, "err_403")
                low.contains("unsupported url") || low.contains("not a valid url") -> I18n.tr(lang, "err_url")
                low.contains("unable to download webpage") ||
                    low.contains("timed out") ||
                    low.contains("no address associated") ||
                    low.contains("network is unreachable") -> I18n.tr(lang, "err_network")
                else -> {
                    val errLine = raw.lineSequence()
                        .map { it.trim() }
                        .firstOrNull { it.startsWith("ERROR:", ignoreCase = true) }
                        ?.removePrefix("ERROR:")
                        ?.trim()
                    errLine?.take(140)?.takeIf { it.isNotBlank() } ?: I18n.tr(lang, "no_files")
                }
            }
        }
    }
}
