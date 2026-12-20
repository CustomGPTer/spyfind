// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.data

import android.content.Context
import uk.jj.spyfind.ble.Radar
import uk.jj.spyfind.core.Distance
import uk.jj.spyfind.core.Kind
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.net.NetScanner
import uk.jj.spyfind.ui.screens.sortDevices

/** Saves finished sweeps to history exactly once, whichever screen they finished on. */
object Saver {
    @Synchronized
    fun bluetooth(ctx: Context, trackersOnly: Boolean): Int? {
        if (Radar.sweepId == 0L || Radar.savedSweepId == Radar.sweepId) return null
        Radar.savedSweepId = Radar.sweepId
        val db = Db.get(ctx)
        val trusted = db.trusted.value
        val list = sortDevices(Radar.devices.value.values, trusted)
        val flagged = list.count { it.risk(trusted).rank >= Risk.MEDIUM.rank }
        db.saveScan(if (trackersOnly) "trackers" else "bluetooth", list.map {
            SavedDevice(it.address, it.cls.title, it.cls.kind.name, it.cls.brand, it.risk(trusted).name, it.rssi, Distance.rangeText(it.metres), it.cls.reasons)
        }, flagged)
        Prefs.get(ctx).update { it.copy(lastSweep = System.currentTimeMillis(), lastSweepFlagged = flagged) }
        return flagged
    }

    @Synchronized
    fun wifi(ctx: Context): Int? {
        if (NetScanner.scanId == 0L || NetScanner.savedScanId == NetScanner.scanId) return null
        NetScanner.savedScanId = NetScanner.scanId
        val db = Db.get(ctx)
        val trusted = db.trusted.value
        val devices = NetScanner.devices.value.values.filter { !it.ev.isSelf }
        fun risk(d: uk.jj.spyfind.net.NetDevice) = if ("net:${d.ev.ip}" in trusted) Risk.NONE else d.cls.risk
        val hs = NetScanner.hotspots.value
        val n = devices.count { risk(it).rank >= Risk.MEDIUM.rank } + hs.count { it.verdict.risk.rank >= 2 }
        db.saveScan("wifi", hs.map {
            SavedDevice(it.bssid, it.ssid, Kind.CAMERA.name, null, it.verdict.risk.name, it.rssi, "Wi-Fi hotspot nearby", listOf(it.verdict.reason))
        } + devices.sortedByDescending { risk(it).rank }.map {
            SavedDevice(it.ev.ip, it.cls.title, it.cls.kind.name, it.cls.brand, risk(it).name, 0, it.ev.ip, it.cls.reasons)
        }, n)
        Prefs.get(ctx).update { it.copy(lastSweep = System.currentTimeMillis(), lastSweepFlagged = n) }
        return n
    }
}
