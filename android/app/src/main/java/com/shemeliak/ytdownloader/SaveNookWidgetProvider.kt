package com.shemeliak.ytdownloader

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import java.io.File

/**
 * Home Screen Mini-Player AppWidget for SaveNook (#6).
 * Displays cover art, title, artist, Prev / Play-Pause / Next / Favorite
 * styled with the active SaveNook theme & Rounded/Square UI shape.
 */
class SaveNookWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE_FAV = "com.shemeliak.ytdownloader.WIDGET_TOGGLE_FAV"
        const val ACTION_REFRESH = "com.shemeliak.ytdownloader.WIDGET_REFRESH"

        fun requestUpdate(context: Context) {
            val appCtx = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appCtx)
            val ids = mgr.getAppWidgetIds(ComponentName(appCtx, SaveNookWidgetProvider::class.java))
            if (ids.isEmpty()) return
            for (id in ids) {
                updateSingleWidget(appCtx, mgr, id)
            }
        }

        private fun updateSingleWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val prefs = context.getSharedPreferences("ytd_prefs", Context.MODE_PRIVATE)
            val repo = LibraryRepo.getInstance(context)
            val langPref = prefs.getString("lang", I18n.LANG_AUTO) ?: I18n.LANG_AUTO
            val lang = if (langPref == I18n.LANG_AUTO) I18n.detectLang() else langPref
            val themeId = prefs.getString("theme", "dark") ?: "dark"
            val uiShape = prefs.getString("ui_shape", "rounded") ?: "rounded"
            val pal = ThemeSystem.resolvePalette(context, themeId)

            val trackId = PlaybackService.currentTrackId ?: prefs.getString("last_track_id", null)
            val item = trackId?.let { repo.get(it) }?.takeIf { it.exists }
                ?: repo.listItems("audio", "", "newest").firstOrNull { it.exists }
            val isPlaying = PlaybackService.currentPlaying

            val rv = RemoteViews(context.packageName, R.layout.widget_savenook)

            // Shape & theme colors
            val bgRes = if (uiShape == "square") R.drawable.widget_bg_square else R.drawable.widget_bg_rounded
            rv.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
            val textArgb = toArgb(pal.textPrimary)
            val mutedArgb = toArgb(pal.textMuted)
            val accentArgb = toArgb(pal.accent)
            rv.setTextColor(R.id.widget_title, textArgb)
            rv.setTextColor(R.id.widget_artist, mutedArgb)
            rv.setTextColor(R.id.widget_prev, textArgb)
            rv.setTextColor(R.id.widget_next, textArgb)
            rv.setTextColor(R.id.widget_play, accentArgb)
            rv.setTextColor(R.id.widget_fav, if (item?.favorite == true) accentArgb else mutedArgb)

            rv.setTextViewText(R.id.widget_title, item?.title ?: I18n.tr(lang, "widget_empty"))
            rv.setTextViewText(R.id.widget_artist, item?.channel?.ifBlank { "SaveNook" } ?: "SaveNook")
            rv.setTextViewText(R.id.widget_play, if (isPlaying) "❚❚" else "▶")
            rv.setTextViewText(R.id.widget_fav, if (item?.favorite == true) "♥" else "♡")
            rv.setViewVisibility(R.id.widget_fav, if (item != null) View.VISIBLE else View.GONE)

            // Cover art
            val thumbFile = item?.thumbPath?.let { File(it) }?.takeIf { it.exists() }
            if (thumbFile != null) {
                val bmp = runCatching {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeFile(thumbFile.absolutePath, opts)
                }.getOrNull()
                if (bmp != null) {
                    rv.setImageViewBitmap(R.id.widget_cover, bmp)
                } else {
                    rv.setImageViewResource(R.id.widget_cover, R.drawable.ic_preview_classic)
                }
            } else {
                rv.setImageViewResource(R.id.widget_cover, R.drawable.ic_preview_classic)
            }

            // Open player when tapping cover or title
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(PlaybackService.EXTRA_OPEN_PLAYER, item != null)
            }
            val openPi = PendingIntent.getActivity(
                context, 5100, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            rv.setOnClickPendingIntent(R.id.widget_cover, openPi)
            rv.setOnClickPendingIntent(R.id.widget_info_box, openPi)

            // Playback controls routed to PlaybackService
            rv.setOnClickPendingIntent(R.id.widget_prev, servicePending(context, 5101, PlaybackService.ACTION_WIDGET_PREV))
            rv.setOnClickPendingIntent(R.id.widget_play, servicePending(context, 5102, PlaybackService.ACTION_WIDGET_PLAY_PAUSE))
            rv.setOnClickPendingIntent(R.id.widget_next, servicePending(context, 5103, PlaybackService.ACTION_WIDGET_NEXT))

            // Favorite toggle broadcast
            val favIntent = Intent(context, SaveNookWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_FAV
                putExtra("track_id", item?.id ?: "")
            }
            val favPi = PendingIntent.getBroadcast(
                context, 5104, favIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            rv.setOnClickPendingIntent(R.id.widget_fav, favPi)

            mgr.updateAppWidget(widgetId, rv)
        }

        private fun servicePending(context: Context, reqCode: Int, action: String): PendingIntent {
            val intent = Intent(context, PlaybackService::class.java).apply { this.action = action }
            return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            } else {
                PendingIntent.getService(
                    context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
        }

        private fun toArgb(c: androidx.compose.ui.graphics.Color): Int = Color.argb(
            (c.alpha * 255).toInt().coerceIn(0, 255),
            (c.red * 255).toInt().coerceIn(0, 255),
            (c.green * 255).toInt().coerceIn(0, 255),
            (c.blue * 255).toInt().coerceIn(0, 255),
        )
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE_FAV -> {
                val id = intent.getStringExtra("track_id")
                if (!id.isNullOrBlank()) {
                    LibraryRepo.getInstance(context).toggleFavorite(id)
                }
                requestUpdate(context)
            }
            ACTION_REFRESH -> requestUpdate(context)
        }
    }
}
