package com.shemeliak.ytdownloader

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Background playback service powering lock-screen controls, notification shade,
 * Android Auto, Home Screen widget, Bluetooth AVRCP (with headphone auto-play protection),
 * and SaveNook's guaranteed in-process Software DSP (EQ / Bass Boost / Reverb / 8D).
 */
@OptIn(UnstableApi::class)
private class LruArtworkBitmapLoader(context: Context) : BitmapLoader {
    private val appCtx = context.applicationContext
    private val delegate = DataSourceBitmapLoader(appCtx)
    private val cache = object : LruCache<String, Bitmap>(16) {}

    override fun supportsMimeType(mimeType: String): Boolean = delegate.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = delegate.decodeBitmap(data)

    private fun cacheKey(uri: Uri): String {
        val stamp = runCatching {
            val seg = uri.lastPathSegment
            if (!seg.isNullOrBlank()) {
                val f = File(File(appCtx.filesDir, "thumbs"), seg)
                if (f.exists()) f.lastModified() else 0L
            } else 0L
        }.getOrDefault(0L)
        return "$uri#$stamp"
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val key = cacheKey(uri)
        cache.get(key)?.takeIf { !it.isRecycled }?.let { cached ->
            return Futures.immediateFuture(cached)
        }
        val future = delegate.loadBitmap(uri)
        future.addListener(
            {
                runCatching {
                    val bmp = future.get()
                    if (!bmp.isRecycled) cache.put(key, bmp)
                }
            },
            MoreExecutors.directExecutor(),
        )
        return future
    }
}

@OptIn(UnstableApi::class)
private class AlwaysSkipForwardingPlayer(player: Player) : ForwardingPlayer(player) {
    private val listenerMap = mutableMapOf<Player.Listener, Player.Listener>()

    private fun augmentCommands(base: Player.Commands): Player.Commands {
        if (mediaItemCount <= 0) return base
        return base.buildUpon()
            .add(COMMAND_SEEK_TO_NEXT)
            .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(COMMAND_SEEK_TO_PREVIOUS)
            .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()
    }

    override fun getAvailableCommands(): Player.Commands = augmentCommands(super.getAvailableCommands())

    override fun isCommandAvailable(command: Int): Boolean {
        if (mediaItemCount > 0 && (
                command == COMMAND_SEEK_TO_NEXT ||
                command == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
                command == COMMAND_SEEK_TO_PREVIOUS ||
                command == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
            )
        ) return true
        return super.isCommandAvailable(command)
    }

    override fun addListener(listener: Player.Listener) {
        val wrapped = Proxy.newProxyInstance(
            Player.Listener::class.java.classLoader,
            arrayOf(Player.Listener::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "AlwaysSkipListener($listener)"
                "onAvailableCommandsChanged" -> {
                    val cmds = args?.getOrNull(0) as? Player.Commands
                    if (cmds != null) listener.onAvailableCommandsChanged(augmentCommands(cmds))
                    null
                }
                else -> try {
                    if (args == null) method.invoke(listener) else method.invoke(listener, *args)
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
        } as Player.Listener
        synchronized(listenerMap) { listenerMap[listener] = wrapped }
        super.addListener(wrapped)
    }

    override fun removeListener(listener: Player.Listener) {
        val wrapped = synchronized(listenerMap) { listenerMap.remove(listener) }
        super.removeListener(wrapped ?: listener)
    }

    override fun seekToNext() = skipNextWrap()
    override fun seekToNextMediaItem() = skipNextWrap()

    override fun seekToPrevious() = skipPrevWrap(allowRestart = true)
    override fun seekToPreviousMediaItem() = skipPrevWrap(allowRestart = false)

    private fun skipNextWrap() {
        val count = mediaItemCount
        if (count <= 0) return
        if (super.hasNextMediaItem()) {
            super.seekToNextMediaItem()
        } else if (count > 1) {
            super.seekTo(0, 0L)
        } else {
            super.seekTo(0L)
        }
        if (!super.getPlayWhenReady()) super.play()
    }

    private fun skipPrevWrap(allowRestart: Boolean) {
        val count = mediaItemCount
        if (count <= 0) return
        if (allowRestart && currentPosition > 3_500L) {
            super.seekTo(0L)
        } else if (super.hasPreviousMediaItem()) {
            super.seekToPreviousMediaItem()
        } else if (count > 1) {
            super.seekTo(count - 1, 0L)
        } else {
            super.seekTo(0L)
        }
        if (!super.getPlayWhenReady()) super.play()
    }
}

class PlaybackService : MediaSessionService() {
    companion object {
        const val EXTRA_OPEN_PLAYER = "extra_open_player"
        const val ACTION_WIDGET_PLAY_PAUSE = "com.shemeliak.ytdownloader.WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.shemeliak.ytdownloader.WIDGET_NEXT"
        const val ACTION_WIDGET_PREV = "com.shemeliak.ytdownloader.WIDGET_PREV"

        @Volatile
        var currentPlaying: Boolean = false
            private set
        @Volatile
        var currentTrackId: String? = null
            private set
    }

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        AudioFxController.restoreFromPrefs(this)

        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(AudioFxController.dspProcessor))
                    .build()
            }
        }

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        // Restore persisted pitch/speed cleanly on cold start
        runCatching {
            val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
            val fxEnabled = prefs.getBoolean("audio_fx_enabled", true)
            val pitch = if (fxEnabled) prefs.getFloat("audio_pitch", 1.0f).coerceIn(0.6f, 1.5f) else 1.0f
            if (kotlin.math.abs(pitch - 1.0f) > 0.01f) {
                exoPlayer.playbackParameters = PlaybackParameters(1.0f, pitch)
            }
        }

        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                currentPlaying = isPlaying
                currentTrackId = exoPlayer.currentMediaItem?.mediaId ?: currentTrackId
                SaveNookWidgetProvider.requestUpdate(this@PlaybackService)
            }

            override fun onMediaItemTransition(mediaItem: ExoMediaItem?, reason: Int) {
                val id = mediaItem?.mediaId
                if (!id.isNullOrBlank()) {
                    currentTrackId = id
                    runCatching {
                        getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
                            .edit().putString("last_track_id", id).apply()
                    }
                }
                SaveNookWidgetProvider.requestUpdate(this@PlaybackService)
            }
        })

        val forwardingPlayer = AlwaysSkipForwardingPlayer(exoPlayer)

        val callback = object : MediaSession.Callback {
            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent,
            ): Boolean {
                val ke = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (ke != null && ke.action == KeyEvent.ACTION_DOWN) {
                    val isAutoPlayCode = ke.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
                        ke.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                        ke.keyCode == KeyEvent.KEYCODE_HEADSETHOOK
                    if (isAutoPlayCode && session.player.currentMediaItem == null) {
                        return true
                    }
                }
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_PLAYER, true)
        }
        val sessionPi = PendingIntent.getActivity(
            this, 3100, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, forwardingPlayer)
            .setCallback(callback)
            .setSessionActivity(sessionPi)
            .setBitmapLoader(LruArtworkBitmapLoader(this))
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val p = mediaSession?.player
        if (p != null && action != null) {
            when (action) {
                ACTION_WIDGET_PLAY_PAUSE -> {
                    if (p.mediaItemCount == 0) {
                        seedQueueFromPrefs(p)
                    } else if (p.isPlaying) {
                        p.pause()
                    } else {
                        p.play()
                    }
                }
                ACTION_WIDGET_NEXT -> {
                    if (p.mediaItemCount == 0) seedQueueFromPrefs(p) else p.seekToNext()
                }
                ACTION_WIDGET_PREV -> {
                    if (p.mediaItemCount == 0) seedQueueFromPrefs(p) else p.seekToPrevious()
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun seedQueueFromPrefs(player: Player) {
        val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
        val repo = LibraryRepo.getInstance(applicationContext)
        val allAudio = repo.listItems("audio", "", prefs.getString("lib_sort", "newest") ?: "newest")
            .filter { it.exists }
        if (allAudio.isEmpty()) return
        val savedId = prefs.getString("last_track_id", null)
        val startIdx = allAudio.indexOfFirst { it.id == savedId }.coerceAtLeast(0)
        val savedPos = if (allAudio[startIdx].id == savedId) prefs.getLong("last_track_pos_ms", 0L).coerceAtLeast(0L) else 0L
        val exoItems = allAudio.map { item ->
            val artUri = item.thumbPath?.let { tp ->
                val f = File(tp)
                if (f.exists()) runCatching { FileProvider.getUriForFile(this, "$packageName.provider", f) }.getOrNull() else null
            }
            ExoMediaItem.Builder()
                .setUri(Uri.parse(item.uriString))
                .setMediaId(item.id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(item.title)
                        .setArtist(item.channel.ifBlank { "SaveNook" })
                        .setArtworkUri(artUri)
                        .build()
                )
                .build()
        }
        player.setMediaItems(exoItems, startIdx, savedPos)
        player.prepare()
        player.play()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        currentPlaying = false
        SaveNookWidgetProvider.requestUpdate(this)
        AudioFxController.release()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
