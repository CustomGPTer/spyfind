// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.jj.spyfind.core.AdvParser
import uk.jj.spyfind.core.ClassicInfo
import uk.jj.spyfind.core.Classifier
import uk.jj.spyfind.core.Distance
import uk.jj.spyfind.core.FollowDetector
import uk.jj.spyfind.core.Kind
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.core.Sensitivity
import uk.jj.spyfind.core.Sighting
import uk.jj.spyfind.core.SignalFilter
import uk.jj.spyfind.core.TrackerNetwork

class CoreTest {

    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** AD structure helper: [len][type][data...] */
    private fun ad(type: Int, vararg data: Int) = b(data.size + 1, type, *data)

    @Test fun parsesNameTxManufacturerAndServiceData() {
        val raw = ad(0x01, 0x06) + ad(0x09, 'C'.code, 'a'.code, 'm'.code) + ad(0x0A, 0xF4) +
            ad(0xFF, 0x4C, 0x00, 0x12, 0x02, 0x00, 0x01) + ad(0x16, 0x5A, 0xFD, 0x40, 0x01) + ad(0x03, 0x2C, 0xFE)
        val a = AdvParser.parse(raw)
        assertEquals("Cam", a.localName)
        assertEquals(-12, a.txPower)
        assertEquals(6, a.flags)
        assertTrue(0x004C in a.manufacturer)
        assertEquals(0x40, a.serviceData16[0xFD5A]!![0].toInt() and 0xFF)
        assertTrue(0xFE2C in a.serviceUuids16)
    }

    @Test fun truncatedAdvertisementDoesNotCrash() {
        val a = AdvParser.parse(b(0x05, 0x09, 'A'.code))
        assertNull(a.localName)
        AdvParser.parse(b(0x00, 0x00, 0x00))
    }

    @Test fun parses128BitUuid() {
        val raw = ad(0x07, 0xFB, 0x34, 0x9B, 0x5F, 0x80, 0x00, 0x00, 0x80, 0x00, 0x10, 0x00, 0x00, 0x0D, 0x18, 0x00, 0x00)
        assertEquals("0000180D-0000-1000-8000-00805F9B34FB", AdvParser.parse(raw).serviceUuids128.first())
    }

    @Test fun separatedAirTagIsHighRisk() {
        val payload = IntArray(0x19) { 0 }.also { it[0] = 0x10 } // status: device type 1 = AirTag
        val raw = ad(0xFF, 0x4C, 0x00, 0x12, 0x19, *payload)
        val c = Classifier.classify(AdvParser.parse(raw), null, -70)
        assertEquals(Kind.TRACKER, c.kind)
        assertEquals(Risk.HIGH, c.risk)
        assertEquals(TrackerNetwork.APPLE_FIND_MY, c.tracker!!.network)
        assertEquals("AirTag", c.tracker!!.model)
        assertTrue(c.tracker!!.separated == true)
        assertTrue(c.tracker!!.canPlaySound)
    }

    @Test fun airTagNearOwnerIsLowRisk() {
        val raw = ad(0xFF, 0x4C, 0x00, 0x12, 0x02, 0x10, 0x00)
        val c = Classifier.classify(AdvParser.parse(raw), null, -70)
        assertEquals(Risk.LOW, c.risk)
        assertFalse(c.tracker!!.separated!!)
    }

    @Test fun iphoneOfflineFindMyIsNotATracker() {
        val payload = IntArray(0x19) { 0 } // device type 0 = Apple device
        val c = Classifier.classify(AdvParser.parse(ad(0xFF, 0x4C, 0x00, 0x12, 0x19, *payload)), null, -60)
        assertEquals(Kind.PHONE, c.kind)
        assertEquals(Risk.LOW, c.risk)
    }

    @Test fun smartTagTileChipoloAndFindHubDetected() {
        val smart = Classifier.classify(AdvParser.parse(ad(0x16, 0x5A, 0xFD, 0x40, 0x00)), null, -70)
        assertEquals(TrackerNetwork.SAMSUNG_FIND, smart.tracker!!.network)
        assertEquals(Risk.HIGH, smart.risk) // state 2 = offline (separated)
        assertEquals(TrackerNetwork.TILE, Classifier.classify(AdvParser.parse(ad(0x16, 0xED, 0xFE, 0x01)), null, -70).tracker!!.network)
        assertEquals(TrackerNetwork.CHIPOLO, Classifier.classify(AdvParser.parse(ad(0x16, 0x33, 0xFE, 0x01)), null, -70).tracker!!.network)
        val fh = Classifier.classify(AdvParser.parse(ad(0x16, 0xAA, 0xFE, 0x41, 0x00)), null, -70)
        assertEquals(TrackerNetwork.GOOGLE_FIND_HUB, fh.tracker!!.network)
        assertEquals(Risk.HIGH, fh.risk)
        // Ordinary Eddystone beacon (frame 0x10) is not a tracker
        assertNull(Classifier.classify(AdvParser.parse(ad(0x16, 0xAA, 0xFE, 0x10, 0x00)), null, -70).tracker)
    }

    @Test fun camerasFlaggedByNameAndClass() {
        assertEquals(Kind.CAMERA, Classifier.classify(AdvParser.parse(null), "V380 Pro", -70).kind)
        assertEquals(Kind.CAMERA, Classifier.classify(AdvParser.parse(null), "IPC-1234", -70).kind)
        assertEquals(Risk.HIGH, Classifier.classify(AdvParser.parse(null), "Wyze Cam v3", -70).risk)
        assertEquals(Kind.CAMERA, Classifier.classify(AdvParser.parse(null), null, -70, ClassicInfo(0x0600, 0x0620)).kind)
        assertEquals(Kind.CAMERA, Classifier.classify(AdvParser.parse(null), null, -70, ClassicInfo(0x0400, 0x0434)).kind)
        // Words that merely contain "cam" are not cameras
        assertTrue(Classifier.classify(AdvParser.parse(null), "Campervan speaker", -70).kind != Kind.CAMERA)
    }

    @Test fun everydayDevicesAreClear() {
        assertEquals(Kind.AUDIO, Classifier.classify(AdvParser.parse(null), "Galaxy Buds2 Pro", -70).kind)
        assertEquals(Risk.NONE, Classifier.classify(AdvParser.parse(null), "Galaxy Buds2 Pro", -70).risk)
        assertEquals(Kind.TV, Classifier.classify(AdvParser.parse(null), "[TV] Samsung 7 Series", -70).kind)
        assertEquals(Kind.COMPUTER, Classifier.classify(AdvParser.parse(ad(0xFF, 0x06, 0x00, 0x01)), null, -80).kind)
    }

    @Test fun espressifModuleIsMedium() {
        val c = Classifier.classify(AdvParser.parse(ad(0xFF, 0xE5, 0x02, 0x01, 0x02)), null, -70)
        assertEquals(Kind.MODULE, c.kind); assertEquals(Risk.MEDIUM, c.risk)
    }

    @Test fun unknownCloseDeviceIsLow() {
        assertEquals(Risk.LOW, Classifier.classify(AdvParser.parse(null), null, -50).risk)
        assertEquals(Risk.NONE, Classifier.classify(AdvParser.parse(null), null, -85).risk)
    }

    @Test fun distanceAndFilterBehave() {
        assertTrue(Distance.metres(-59.0, null) in 0.9..1.1)
        assertTrue(Distance.metres(-80.0, null) > Distance.metres(-60.0, null))
        val f = SignalFilter()
        f.update(-70); repeat(20) { f.update(-50) }
        assertTrue(f.value() > -55)
        assertEquals(0f, Distance.closeness(-120.0)); assertEquals(1f, Distance.closeness(-20.0))
    }

    private val t0 = 1_700_000_000_000L
    private fun s(min: Int, lat: Double, lon: Double) = Sighting(t0 + min * 60_000L, lat, lon, -70)

    @Test fun trackerTravellingWithYouIsFlagged() {
        // ~500 m steps north every 10 minutes
        val list = (0..4).map { s(it * 10, 53.48 + it * 0.0045, -2.24) }
        val r = FollowDetector.evaluate(list, Sensitivity.BALANCED)
        assertTrue(r.flagged)
        assertEquals(5, r.places)
        assertEquals(40, r.minutes)
        assertTrue(r.travelledM > 1500)
    }

    @Test fun trackerStayingPutIsNotFlagged() {
        val list = (0..12).map { s(it * 5, 53.48 + (it % 2) * 0.0003, -2.24) } // jitter ~30 m
        val r = FollowDetector.evaluate(list, Sensitivity.SENSITIVE)
        assertEquals(1, r.places)
        assertFalse(r.flagged)
    }

    @Test fun tooShortIsNotFlagged() {
        val list = (0..3).map { s(it * 3, 53.48 + it * 0.01, -2.24) } // 4 places in 9 minutes
        assertFalse(FollowDetector.evaluate(list, Sensitivity.BALANCED).flagged)
        assertTrue(FollowDetector.evaluate(list.map { it.copy(ts = t0 + (it.ts - t0) * 2) }, Sensitivity.SENSITIVE).flagged)
    }

    @Test fun sightingsWithoutLocationAreIgnored() {
        val list = (0..10).map { Sighting(t0 + it * 600_000L, null, null, -60) }
        val r = FollowDetector.evaluate(list, Sensitivity.SENSITIVE)
        assertEquals(0, r.places); assertFalse(r.flagged); assertEquals(11, r.sightings)
    }

    @Test fun appleTlvParsing() {
        assertNotNull(Classifier.findAppleTlv(b(0x10, 0x02, 0x01, 0x02, 0x12, 0x02, 0x00, 0x00), 0x12))
        assertNull(Classifier.findAppleTlv(b(0x10, 0x02, 0x01, 0x02), 0x12))
    }
}
