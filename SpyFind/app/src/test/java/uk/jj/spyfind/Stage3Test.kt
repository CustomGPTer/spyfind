// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.jj.spyfind.core.AppFacts
import uk.jj.spyfind.core.AppRiskScorer
import uk.jj.spyfind.core.Checklists
import uk.jj.spyfind.core.IndicatorList
import uk.jj.spyfind.core.ItemState
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.core.SweepState
import java.io.File

class Stage3Test {
    private val list = IndicatorList.parse(File("src/main/assets/stalkerware.json").readText())

    private fun facts(pkg: String = "com.example.app", installer: String? = "com.android.vending", launcher: Boolean = true,
                      perms: Set<String> = emptySet(), acc: Boolean = false, admin: Boolean = false, notif: Boolean = false, certs: Set<String> = emptySet()) =
        AppFacts(pkg, "Example", false, installer, launcher, certs, perms, acc, admin, notif, false, 0L)

    @Test fun bundledListLoads() {
        assertTrue(list.apps.size > 100)
        assertTrue(list.packageCount > 400)
        assertTrue(list.version.matches(Regex("\\d{4}-\\d{2}-\\d{2}")))
    }

    @Test fun knownStalkerwareByPackageAndCertificate() {
        val v = AppRiskScorer.score(facts(pkg = "com.thetruth"), list)
        assertEquals(Risk.HIGH, v.risk); assertEquals("TheTruthSpy", v.knownAs)
        val byCert = AppRiskScorer.score(facts(pkg = "com.renamed.thing", certs = setOf("31a6ececd97cf39bc4126b8745cd94a7c30bf81c".uppercase())), list)
        assertEquals(Risk.HIGH, byCert.risk)
    }

    @Test fun ordinaryStoreAppIsClear() {
        val v = AppRiskScorer.score(facts(perms = setOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO")), list)
        assertEquals(Risk.NONE, v.risk)
    }

    @Test fun hiddenSideloadedSnoopIsHigh() {
        val v = AppRiskScorer.score(facts(installer = null, launcher = false, acc = true, notif = true,
            perms = setOf("android.permission.ACCESS_BACKGROUND_LOCATION", "android.permission.READ_SMS")), list)
        assertEquals(Risk.HIGH, v.risk)
        assertTrue(v.reasons.any { it.contains("Accessibility") })
        assertTrue(v.reasons.any { it.contains("hidden") })
    }

    @Test fun storeAppWithAccessibilityIsLowOrMedium() {
        val v = AppRiskScorer.score(facts(acc = true, notif = true), list)
        assertTrue(v.risk == Risk.LOW || v.risk == Risk.MEDIUM)
    }

    @Test fun checklistsAreComplete() {
        assertEquals(8, Checklists.rooms.size)
        Checklists.rooms.forEach { r ->
            assertTrue(r.items.size >= 5)
            assertEquals(r.items.size, r.items.map { it.id }.toSet().size)
            assertTrue(r.tools.isNotEmpty())
        }
        assertEquals("car", Checklists.byId("car").id)
        assertEquals("bedroom", Checklists.byId("nope").id)
    }

    @Test fun sweepStateRoundTrips() {
        val type = Checklists.byId("bathroom")
        val s = SweepState("bathroom", "Hotel Room 12", mapOf("mirror" to ItemState(2, "Glass looks odd", "/x.jpg"), "fan" to ItemState(1)))
        val back = SweepState.fromJson(s.toJson(), "bedroom")
        assertEquals(s, back)
        assertEquals(2, back.checked(type)); assertEquals(1, back.suspicious(type))
        assertEquals(SweepState("bedroom", "", emptyMap()), SweepState.fromJson("not json", "bedroom"))
    }
}
