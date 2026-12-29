package com.shemeliak.ytdownloader

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Background playback service powering lock-screen controls, notification shade,
 * Android Auto, Bluetooth AVRCP displays (with headphone auto-play protection),
 * and hardware Equalizer + BassBoost.
 */
object AudioFxController {
    val EQ_PRESETS: Map<String, IntArray> = mapOf(
        "flat" to intArrayOf(0, 0, 0, 0, 0),
        "bass" to intArrayOf(6, 4, 0, 0, 1),
        "rock" to intArrayOf(5, 2, -2, 3, 4),
        "pop" to intArrayOf(-1, 2, 4, 2, -1),
        "vocal" to intArrayOf(-2, -1, 4, 4, 1),
        "night" to intArrayOf(-3, -1, 2, 1, -2),
    )

    private var eq: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var lastSessionId: Int = 0
    private var curBands = intArrayOf(0, 0, 0, 0, 0)
    private var curBassBoost = 0

    fun attach(audioSessionId: Int) {
        if (audioSessionId == 0 || audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
        if (audioSessionId != lastSessionId) {
            release()
            lastSessionId = audioSessionId
            runCatching { eq = Equalizer(0, audioSessionId).apply { enabled = true } }
            runCatching { bassBoost = BassBoost(0, audioSessionId).apply { enabled = true } }
        }
        apply(curBands, curBassBoost)
    }

    fun apply(bandsDb: IntArray, bassBoostPct: Int) {
        curBands = bandsDb.copyOf()
        curBassBoost = bassBoostPct.coerceIn(0, 100)
        runCatching {
            val e = eq ?: return@runCatching
            val count = e.numberOfBands.toInt()
            val range = e.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val hasChange = curBands.any { it != 0 }
            e.enabled = hasChange
            for (b in 0 until minOf(count, curBands.size)) {
                val mb = (curBands[b] * 100).coerceIn(minMb, maxMb)
                e.setBandLevel(b.toShort(), mb.toShort())
            }
        }
        runCatching {
            val bb = bassBoost ?: return@runCatching
            bb.enabled = curBassBoost > 0
            if (bb.strengthSupported) {
                bb.setStrength((curBassBoost * 10).toShort())
            }
        }
    }

    fun release() {
        runCatching { eq?.release() }
        runCatching { bassBoost?.release() }
        eq = null
        bassBoost = null
        lastSessionId = 0
    }
}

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
                val f = java.io.File(java.io.File(appCtx.filesDir, "thumbs"), seg)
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
    }

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // Restore persisted EQ & Bass Boost even when PlaybackService starts cold
        runCatching {
            val prefs = getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
            val bands = (prefs.getString("eq_bands", "0,0,0,0,0") ?: "0,0,0,0,0")
                .split(",").mapNotNull { it.trim().toIntOrNull() }
                .let { if (it.size == 5) it.toIntArray() else intArrayOf(0, 0, 0, 0, 0) }
            val bass = prefs.getInt("bass_boost", 0)
            AudioFxController.apply(bands, bass)
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFxController.attach(audioSessionId)
            }
        })
        AudioFxController.attach(exoPlayer.audioSessionId)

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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        AudioFxController.release()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
