package com.shemeliak.ytdownloader

import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.os.Build
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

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

class PlaybackService : MediaSessionService() {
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

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFxController.attach(audioSessionId)
            }
        })
        AudioFxController.attach(player.audioSessionId)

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

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(callback)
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
