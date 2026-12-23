// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.data

import android.content.Context
import uk.jj.spyfind.ble.Radar
import uk.jj.spyfind.ble.ScanOutcome
import uk.jj.spyfind.core.Distance
import uk.jj.spyfind.core.Kind
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.net.NetScanner
import uk.jj.spyfind.ui.screens.sortDevices

/**
 * Saves finished scans to history exactly once. Only scans that ran to completion are
 * saved, and a scan is only marked saved once the database has accepted it.
 *
 * Scans started together (Bluetooth and Wi-Fi in a Full Sweep) share a group, and Home's
 * "last sweep" line adds up every part of the latest group instead of keeping only the
 * part that happened to finish last.
 */
object Saver {
    private var groupSeq = 0L
    private var summaryGroup = -1L
    private val summaryCounts = HashMap<String, Int>()

    /** The room or car sweep whose "Tools for this check" started the current scans, and when. */
    @Volatile var linkSweep: Pair<Long, Long>? = null

    private fun link(ctx: Context, scanId: Long) {
        val l = linkSweep ?: return
        if (l.first > 0 && System.currentTimeMillis() - l.second < 3 * 60 * 60_000L) Db.get(ctx).linkScanToSweep(l.first, scanId)
    }

    /** A new group for a scan, or for several scans started together. */
    @Synchronized
    fun newGroup(): Long = ++groupSeq

    @Synchronized
    private fun recordSummary(ctx: Context, group: Long, source: String, flagged: Int) {
        if (group != summaryGroup) { summaryGroup = group; summaryCounts.clear() }
        summaryCounts[source] = flagged
        val total = summaryCounts.values.sum()
        Prefs.get(ctx).update { it.copy(lastSweep = System.currentTimeMillis(), lastSweepFlagged = total) }
    }

    @Synchronized
    fun bluetooth(ctx: Context, trackersOnly: Boolean, runId: Long = Radar.sweepId, group: Long = groupSeq): Int? {
        if (runId == 0L || runId != Radar.sweepId || Radar.savedSweepId == runId) return null
        if (Radar.outcome.value != ScanOutcome.COMPLETE) return null
        val db = Db.get(ctx)
        val trusted = db.trusted.value
        val list = sortDevices(Radar.devices.value.values, trusted)
        val flagged = list.count { it.risk(trusted).rank >= Risk.MEDIUM.rank }
        val id = db.saveScan(if (trackersOnly) "trackers" else "bluetooth", list.map {
            SavedDevice(it.address, it.cls.title, it.cls.kind.name, it.cls.brand, it.risk(trusted).name, it.rssi, Distance.rangeText(it.metres), it.cls.reasons)
        }, flagged)
        if (id < 0) return null
        Radar.savedSweepId = runId
        link(ctx, id)
        recordSummary(ctx, group, "bluetooth", flagged)
        return flagged
    }

    @Synchronized
    fun wifi(ctx: Context, runId: Long = NetScanner.scanId, group: Long = groupSeq): Int? {
        if (runId == 0L || runId != NetScanner.scanId || NetScanner.savedScanId == runId) return null
        if (NetScanner.outcome.value != ScanOutcome.COMPLETE) return null
        val db = Db.get(ctx)
        val trusted = db.trusted.value
        // An immutable snapshot of this run's results.
        val devices = NetScanner.devices.value.values.filter { !it.ev.isSelf }
        fun risk(d: uk.jj.spyfind.net.NetDevice) = if (NetScanner.isTrusted(d, trusted)) Risk.NONE else d.cls.risk
        val hs = NetScanner.hotspots.value
        val n = devices.count { risk(it).rank >= Risk.MEDIUM.rank } + hs.count { it.verdict.risk.rank >= 2 }
        val id = db.saveScan("wifi", hs.map {
            SavedDevice(it.bssid, it.ssid, Kind.CAMERA.name, null, it.verdict.risk.name, it.rssi, "Wi-Fi hotspot nearby", listOf(it.verdict.reason))
        } + devices.sortedByDescending { risk(it).rank }.map {
            SavedDevice(it.ev.ip, it.cls.title, it.cls.kind.name, it.cls.brand, risk(it).name, 0, it.ev.ip, it.cls.reasons)
        }, n)
        if (id < 0) return null
        NetScanner.savedScanId = runId
        link(ctx, id)
        recordSummary(ctx, group, "wifi", n)
        return n
    }
}
