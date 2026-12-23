// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.watch

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import uk.jj.spyfind.MainActivity
import uk.jj.spyfind.R
import uk.jj.spyfind.data.Prefs

/** Home-screen widget: Tracker Watch status plus Full Sweep and Watch buttons. */
class SpyFindWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = refresh(ctx)

    companion object {
        private fun open(ctx: Context, route: String, code: Int): PendingIntent = PendingIntent.getActivity(
            ctx, code, Intent(ctx, MainActivity::class.java).putExtra(TrackerWatchService.EXTRA_ROUTE, route)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx) ?: return
            val ids = runCatching { mgr.getAppWidgetIds(ComponentName(ctx, SpyFindWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val st = Prefs.get(ctx).now
            // The widget shows what's really happening, not just the saved switch: after a restart
            // Tracker Watch can't run until SpyFind is opened, and it may be unable to listen.
            val running = st.watchOn && TrackerWatchService.running
            val (text, colour) = when {
                !st.watchOn -> "Tracker Watch off" to 0xFF8C9BB8.toInt()
                !running -> "Tracker Watch paused – open SpyFind" to 0xFFF59E0B.toInt()
                st.watchProblem.isNotEmpty() -> "Tracker Watch can't listen" to 0xFFF59E0B.toInt()
                else -> "Tracker Watch on – protecting you" to 0xFF34D399.toInt()
            }
            val v = RemoteViews(ctx.packageName, R.layout.widget).apply {
                setTextViewText(R.id.widget_status, text)
                setTextColor(R.id.widget_status, colour)
                setOnClickPendingIntent(R.id.widget_sweep, open(ctx, "sweep", 301))
                setOnClickPendingIntent(R.id.widget_watch, open(ctx, "watch", 302))
                setOnClickPendingIntent(R.id.widget_root, open(ctx, "home", 303))
            }
            mgr.updateAppWidget(ids, v)
        }
    }
}

/** Quick-settings tile to switch Tracker Watch on and off. */
class WatchTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val t = qsTile ?: return
        val on = Prefs.get(this).now.watchOn
        t.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = if (on) "On" else "Off"
        t.icon = Icon.createWithResource(this, R.drawable.ic_notification)
        t.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (Prefs.get(this).now.watchOn) {
            TrackerWatchService.stop(this)
            onStartListening()
            SpyFindWidget.refresh(this)
        } else {
            // Android only lets Tracker Watch start while the app is open, so open it and switch on there.
            val i = Intent(this, MainActivity::class.java).putExtra(TrackerWatchService.EXTRA_ROUTE, "watch")
                .putExtra(MainActivity.EXTRA_TURN_ON_WATCH, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 304, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") startActivityAndCollapse(i)
            }
        }
    }
}
