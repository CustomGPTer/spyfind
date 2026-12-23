// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind

import android.app.Application
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.watch.TrackerWatchService

class SpyFindApp : Application() {
    override fun onCreate() {
        super.onCreate()
        TrackerWatchService.createChannels(this)
        uk.jj.spyfind.watch.GuardService.channels(this)
        uk.jj.spyfind.data.Prefs.get(this).onWatchChange = {
            uk.jj.spyfind.watch.SpyFindWidget.refresh(this)
            runCatching { android.service.quicksettings.TileService.requestListeningState(this, android.content.ComponentName(this, uk.jj.spyfind.watch.WatchTile::class.java)) }
        }
        Thread {
            // Location history is never kept longer than 24 hours.
            runCatching { Db.get(this).pruneSightings(System.currentTimeMillis() - TrackerWatchService.DAY_MS) }
            runCatching { uk.jj.spyfind.watch.PruneReceiver.schedule(this) }
            runCatching { uk.jj.spyfind.data.Cleanup.removeOrphanPhotos(this) }
        }.start()
    }
}
