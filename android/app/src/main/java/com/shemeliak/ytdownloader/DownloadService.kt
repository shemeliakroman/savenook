package com.shemeliak.ytdownloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DownloadService : Service() {
    companion object {
        const val ACTION_START = "com.shemeliak.ytdownloader.action.START_DL"
        const val ACTION_CANCEL = "com.shemeliak.ytdownloader.action.CANCEL_DL"
        const val EXTRA_PLAY_ITEM_ID = "extra_play_item_id"

        private const val CH_DOWNLOAD = "savenook_downloads"
        private const val CH_DONE = "savenook_done"
        private const val NOTIF_ID_DL = 2501
        private const val NOTIF_ID_DONE = 2502
    }

    private val svcScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var lastUpdateMs = 0L
    private var lastCompletedNonce = 0L

    override fun onCreate() {
        super.onCreate()
        lastCompletedNonce = DownloadManager.state.value.completedNonce
        ensureChannels()
        acquireLocks()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            DownloadManager.cancelDownload()
            return START_NOT_STICKY
        }
        acquireLocks()

        val initialNotif = buildProgressNotification(DownloadManager.state.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID_DL,
                initialNotif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIF_ID_DL, initialNotif)
        }

        if (collectorJob == null) {
            collectorJob = svcScope.launch {
                DownloadManager.state.collect { st ->
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    if (st.downloading) {
                        val now = System.currentTimeMillis()
                        if (now - lastUpdateMs >= 450L) {
                            lastUpdateMs = now
                            nm.notify(NOTIF_ID_DL, buildProgressNotification(st))
                        }
                    } else {
                        if (st.completedNonce > 0L && st.completedNonce != lastCompletedNonce && st.lastDownloadedItem != null) {
                            lastCompletedNonce = st.completedNonce
                            nm.notify(NOTIF_ID_DONE, buildDoneNotification(st.lastDownloadedItem, st.statusText))
                        }
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun buildProgressNotification(st: DownloadState): Notification {
        val lang = st.lang.ifBlank { I18n.detectLang() }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, DownloadService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPi = PendingIntent.getService(
            this, 1, cancelIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val indeterminate = st.progress < 0f
        val pct = if (indeterminate) 0 else (st.progress * 100f).toInt().coerceIn(0, 100)

        return NotificationCompat.Builder(this, CH_DOWNLOAD)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(st.notifTitle.ifBlank { I18n.tr(lang, "notif_downloading") })
            .setContentText(st.notifDetail.ifBlank { st.statusText })
            .setProgress(100, pct, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, I18n.tr(lang, "stop"), cancelPi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun buildDoneNotification(item: MediaItem, summary: String): Notification {
        val lang = DownloadManager.state.value.lang.ifBlank { I18n.detectLang() }
        val playIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PLAY_ITEM_ID, item.id)
        }
        val playPi = PendingIntent.getActivity(
            this, 2, playIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CH_DONE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(I18n.tr(lang, "notif_done"))
            .setContentText("${item.title} · $summary")
            .setAutoCancel(true)
            .setContentIntent(playPi)
            .addAction(android.R.drawable.ic_media_play, I18n.tr(lang, "play_now"), playPi)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val lang = I18n.detectLang()
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val dlCh = NotificationChannel(
                CH_DOWNLOAD,
                I18n.tr(lang, "notif_channel_dl"),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) }
            val doneCh = NotificationChannel(
                CH_DONE,
                I18n.tr(lang, "notif_channel_done"),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            nm.createNotificationChannel(dlCh)
            nm.createNotificationChannel(doneCh)
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wakeLock?.isHeld != true) {
            runCatching {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SaveNook:DownloadLock").apply {
                    setReferenceCounted(false)
                    acquire(60L * 60_000L)
                }
            }
        }
        if (wifiLock?.isHeld != true) {
            runCatching {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(lockMode, "SaveNook:WifiLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    override fun onDestroy() {
        releaseLocks()
        svcScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
