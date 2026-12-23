// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.watch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import uk.jj.spyfind.data.Prefs

/** After a restart, Android won't let Tracker Watch use location until the app is opened, so we ask. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (Prefs.get(ctx).now.watchOn) TrackerWatchService.showResumeNotice(ctx)
        runCatching { SpyFindWidget.refresh(ctx) }
        runCatching { PruneReceiver.schedule(ctx) }
    }
}
