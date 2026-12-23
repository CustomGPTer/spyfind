// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.watch

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import uk.jj.spyfind.data.Db

/**
 * Deletes Tracker Watch locations older than 24 hours on its own schedule, so the promise
 * holds even when Tracker Watch is off and SpyFind isn't opened.
 */
class PruneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                Db.get(context).pruneSightings(System.currentTimeMillis() - TrackerWatchService.DAY_MS)
                schedule(context)
            } finally { pending.finish() }
        }.start()
    }

    companion object {
        private const val ACTION = "uk.jj.spyfind.PRUNE"

        private fun pi(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
            ctx, 61, Intent(ctx, PruneReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        /** Runs while any location is still stored, every few hours, until none are left. */
        fun schedule(ctx: Context) {
            val left = Db.get(ctx).sightingsCount()
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            if (left == 0) { am.cancel(pi(ctx)); return }
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 3 * 60 * 60_000L, pi(ctx))
        }
    }
}
