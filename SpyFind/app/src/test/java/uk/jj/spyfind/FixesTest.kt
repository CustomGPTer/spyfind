// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.jj.spyfind.core.AdvParser
import uk.jj.spyfind.core.AppFacts
import uk.jj.spyfind.core.AppRiskScorer
import uk.jj.spyfind.core.Blob
import uk.jj.spyfind.core.Classifier
import uk.jj.spyfind.core.Distance
import uk.jj.spyfind.core.GlintTracker
import uk.jj.spyfind.core.IndicatorList
import uk.jj.spyfind.core.Kind
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.net.NetEvidence
import uk.jj.spyfind.net.NetScanner
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/** Regression checks for the 1.0.3 fixes. */
class FixesTest {

    // SF11: simultaneous results must all survive.
    @Test fun concurrentNetworkResultsAreAllKept() {
        val put = NetScanner::class.java.getDeclaredMethod("put", String::class.java, NetEvidence::class.java, Long::class.javaPrimitiveType)
        put.isAccessible = true
        repeat(10) {
            // Start each trial from an empty map (the same state start() gives).
            val f = NetScanner::class.java.getDeclaredField("_devices").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            (f.get(NetScanner) as kotlinx.coroutines.flow.MutableStateFlow<Map<String, Any>>).value = emptyMap()
            NetScanner::class.java.getDeclaredField("evidence").apply { isAccessible = true }.let { (it.get(NetScanner) as MutableMap<*, *>).clear() }
            val pool = Executors.newFixedThreadPool(24)
            val go = CountDownLatch(1)
            val done = CountDownLatch(24)
            for (i in 1..24) pool.execute { go.await(); put.invoke(NetScanner, "10.0.0.$i", NetEvidence("10.0.0.$i", openPorts = setOf(554)), NetScanner.scanId); done.countDown() }
            go.countDown(); done.await(); pool.shutdown()
            assertEquals(24, NetScanner.devices.value.size)
        }
    }

    // SF19: a steady light (visible with the torch off too) is never strobe-confirmed.
    @Test fun steadyLightNeverConfirms() {
        val t = GlintTracker()
        var out = emptyList<uk.jj.spyfind.core.Tracked>()
        repeat(20) { i -> out = t.update(listOf(Blob(0.5f, 0.5f, 0.01f, 250)), torchOn = i % 2 == 0, strobe = true) }
        assertTrue(out.none { it.confirmed })
    }

    // SF19: three close blobs in one frame can't add up to a confirmed marker.
    @Test fun clusterInOneFrameDoesNotConfirm() {
        val t = GlintTracker()
        val out = t.update(listOf(Blob(0.5f, 0.5f, 0.01f, 250), Blob(0.51f, 0.5f, 0.01f, 250), Blob(0.5f, 0.51f, 0.01f, 250)), torchOn = true, strobe = true)
        assertTrue(out.none { it.confirmed })
    }

    // SF19: a glint that blinks with the torch is confirmed after several cycles.
    @Test fun synchronisedGlintConfirms() {
        val t = GlintTracker()
        var out = emptyList<uk.jj.spyfind.core.Tracked>()
        repeat(8) { i -> val on = i % 2 == 0; out = t.update(if (on) listOf(Blob(0.3f, 0.3f, 0.01f, 250)) else emptyList(), on, strobe = true) }
        assertTrue(out.any { it.confirmed })
    }

    // SF34: a name that merely ends in "tag" isn't a tracker.
    @Test fun maytagIsNotATracker() {
        val c = Classifier.classify(AdvParser.parse(null), "Kitchen Maytag", -60)
        assertNull(c.tracker)
        assertNotEquals(Kind.TRACKER, c.kind)
        val named = Classifier.classify(AdvParser.parse(null), "Key Tag", -60)
        assertEquals(Kind.TRACKER, named.kind)
        assertTrue(named.reasons.first().contains("only a guess"))
    }

    // SF35: the gauge and the distance words come from one estimate.
    @Test fun closenessFollowsTheDistanceWords() {
        val m = Distance.metres(-46.0, 8)
        assertEquals("about 3-6 m", Distance.rangeText(m))
        assertTrue(Distance.closenessFor(m) < 0.82f) // not "very hot – it's right here"
        assertTrue(Distance.closenessFor(0.2) > 0.82f)
    }

    private val list = IndicatorList.parse(File("src/main/assets/stalkerware.json").readText())

    // SF31: the count shown is the families that can actually be matched; shared identifiers keep every name.
    @Test fun matchableFamiliesAndSharedIdentifiers() {
        assertEquals(132, list.matchableCount)
        val shared = list.byPackage("com.sc.spyier.v2")
        assertNotNull(shared)
        assertTrue(shared!!.name.contains(" or "))
    }

    // SF33: unknown installer plus no launcher, with no monitoring powers, is not a warning.
    @Test fun missingInstallerInfoIsNotAWarning() {
        val f = AppFacts("com.example.plugin", "Plug-in", false, null, false, emptySet(), emptySet(), false, false, false, false, 0L, installerKnown = false)
        val v = AppRiskScorer.score(f, list)
        assertTrue(v.risk.rank < Risk.MEDIUM.rank)
        val confirmedSideload = AppRiskScorer.score(f.copy(installerKnown = true), list)
        assertTrue(confirmedSideload.risk.rank < Risk.MEDIUM.rank) // still no monitoring powers
    }

    @Test fun genuineMonitoringStillWarns() {
        val f = AppFacts("com.example.snoop", "Snoop", false, null, false, emptySet(),
            setOf("android.permission.ACCESS_BACKGROUND_LOCATION", "android.permission.READ_SMS"), true, false, true, false, 0L)
        assertEquals(Risk.HIGH, AppRiskScorer.score(f, list).risk)
        assertFalse(AppRiskScorer.score(f.copy(installerKnown = false), list).risk == Risk.NONE)
    }
}
