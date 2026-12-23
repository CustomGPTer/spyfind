// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.SavedDevice

/** Database regression checks for the 1.0.3 fixes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DbFixesTest {
    private val db get() = Db.get(RuntimeEnvironment.getApplication())

    // SF29: one unresolved alert stays visible behind 100 newer dismissed ones.
    @Test fun activeAlertIsNeverHidden() {
        db.clearAlerts()
        val active = db.addAlert("AA:BB", "AirTag", "Apple Find My", 4, 30, "High")
        repeat(100) { db.dismissAlert(db.addAlert("K$it", "Tile", "Tile", 3, 20, "Medium")) }
        assertEquals(1, db.activeAlertCount())
        assertEquals(active, db.activeAlerts().single().id)
        assertNotNull(db.alert(active)) // found by id, not from a limited list
    }

    // SF05: a sweep's report uses the scans linked to it, not one taken days later.
    @Test fun sweepKeepsItsOwnScans() {
        val sweep = db.saveSweep(0, "room", "Room 1", "{\"room\":\"bedroom\",\"place\":\"Room 1\",\"items\":{}}", false)
        val scan = db.saveScan("bluetooth", listOf(SavedDevice("A", "Cam", "CAMERA", null, "HIGH", -50, "under 1 m", emptyList())), 1)
        db.linkScanToSweep(sweep, scan)
        // A later checklist save doesn't drop the link.
        db.saveSweep(sweep, "room", "Room 1", "{\"room\":\"bedroom\",\"place\":\"Room 1\",\"items\":{}}", true)
        db.saveScan("bluetooth", emptyList(), 0) // a newer, unrelated scan
        assertEquals(listOf(scan), db.sweepScanIds(sweep))
        assertTrue(scan in db.linkedScanIds(except = -1))
    }

    // SF25: every sweep is listed, not just the newest few.
    @Test fun allSweepsAreListed() {
        db.clearScans()
        repeat(12) { db.saveSweep(0, "room", "R$it", "{\"room\":\"bedroom\",\"items\":{}}", false) }
        assertEquals(12, db.sweeps().size)
    }

    // SF28: events left open when monitoring stops are closed, not shown as "on now".
    @Test fun openCameraEventsAreClosed() {
        db.clearGuardEvents()
        db.addGuardEvent("Camera")
        db.closeOpenGuardEvents()
        assertTrue(db.guardEvents().none { it.ended == 0L })
    }
}
