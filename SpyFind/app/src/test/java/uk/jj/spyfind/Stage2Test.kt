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
import uk.jj.spyfind.core.Blob
import uk.jj.spyfind.core.GlintDetector
import uk.jj.spyfind.core.GlintTracker
import uk.jj.spyfind.core.Kind
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.net.Hotspots
import uk.jj.spyfind.net.HttpBanner
import uk.jj.spyfind.net.Mdns
import uk.jj.spyfind.net.NetClassifier
import uk.jj.spyfind.net.NetEvidence
import uk.jj.spyfind.net.Ssdp
import uk.jj.spyfind.net.WsDiscovery
import uk.jj.spyfind.ui.screens.FieldLevel
import uk.jj.spyfind.ui.screens.fieldLevel
import java.io.ByteArrayOutputStream

class Stage2Test {

    // ---------- mDNS ----------
    private fun name(out: ByteArrayOutputStream, n: String) { n.split('.').forEach { val b = it.toByteArray(); out.write(b.size); out.write(b) }; out.write(0) }
    private fun u16(out: ByteArrayOutputStream, v: Int) { out.write(v shr 8 and 255); out.write(v and 255) }
    private fun u32(out: ByteArrayOutputStream, v: Int) { u16(out, v ushr 16); u16(out, v and 0xFFFF) }

    private fun response(): ByteArray {
        val o = ByteArrayOutputStream()
        u16(o, 0); u16(o, 0x8400); u16(o, 0); u16(o, 4); u16(o, 0); u16(o, 0)
        // PTR _rtsp._tcp.local -> Front Door._rtsp._tcp.local
        name(o, "_rtsp._tcp.local"); u16(o, 12); u16(o, 1); u32(o, 120)
        val target = ByteArrayOutputStream().also { name(it, "Front Door._rtsp._tcp.local") }.toByteArray()
        u16(o, target.size); o.write(target)
        // SRV with compressed pointer to the instance name (offset 12 = "_rtsp" label start)
        name(o, "Front Door._rtsp._tcp.local"); u16(o, 33); u16(o, 1); u32(o, 120)
        val srv = ByteArrayOutputStream().also { u16(it, 0); u16(it, 0); u16(it, 554); name(it, "cam-01.local") }.toByteArray()
        u16(o, srv.size); o.write(srv)
        // A record
        name(o, "cam-01.local"); u16(o, 1); u16(o, 1); u32(o, 120); u16(o, 4); o.write(byteArrayOf(192.toByte(), 168.toByte(), 1, 50))
        // TXT with a compression pointer name to offset 12
        o.write(0xC0); o.write(12); u16(o, 16); u16(o, 1); u32(o, 120)
        val txt = byteArrayOf(5, 'c'.code.toByte(), 'i'.code.toByte(), '='.code.toByte(), '1'.code.toByte(), '7'.code.toByte())
        u16(o, txt.size); o.write(txt)
        return o.toByteArray()
    }

    @Test fun mdnsQueryIsWellFormed() {
        val q = Mdns.query(listOf("_rtsp._tcp.local"))
        assertEquals(12 + 1 + 5 + 1 + 4 + 1 + 5 + 1 + 4, q.size)
        assertEquals(1, q[5].toInt()) // QDCOUNT
    }

    @Test fun mdnsParsesPtrSrvATxt() {
        val i = Mdns.parse(response())!!
        assertTrue("_rtsp._tcp.local" in i.serviceTypes)
        assertTrue("Front Door" in i.instanceNames)
        assertTrue("cam-01" in i.hostNames)
        assertEquals("17", i.txt["ci"])
        assertTrue("192.168.1.50" in i.ipv4)
    }

    @Test fun mdnsRejectsGarbage() {
        assertNull(Mdns.parse(byteArrayOf(1, 2, 3)))
        assertNull(Mdns.parse(ByteArray(12) { 0 }.also { it[7] = 5 }))
    }

    // ---------- SSDP / ONVIF / HTTP ----------
    @Test fun ssdpHeadersAndDescription() {
        val h = Ssdp.headers("HTTP/1.1 200 OK\r\nLOCATION: http://192.168.1.9:49152/desc.xml\r\nSERVER: Linux UPnP/1.0 IPCam\r\n\r\n")
        assertEquals("http://192.168.1.9:49152/desc.xml", h["LOCATION"])
        val d = Ssdp.parseDescription("<root><device><deviceType>urn:schemas-upnp-org:device:Basic:1</deviceType><friendlyName>Hallway Cam</friendlyName><manufacturer>Acme</manufacturer><modelName>IPC-200</modelName></device></root>")
        assertEquals("Hallway Cam", d.friendlyName); assertEquals("Acme", d.manufacturer); assertEquals("IPC-200", d.modelName)
    }

    @Test fun onvifProbeMatchParsed() {
        val xml = """<SOAP-ENV:Envelope><SOAP-ENV:Body><d:ProbeMatches><d:ProbeMatch><d:Types>dn:NetworkVideoTransmitter tds:Device</d:Types>
            <d:Scopes>onvif://www.onvif.org/type/video_encoder onvif://www.onvif.org/name/Mini%20Cam onvif://www.onvif.org/hardware/A9</d:Scopes>
            <d:XAddrs>http://192.168.1.77:8899/onvif/device_service</d:XAddrs></d:ProbeMatch></d:ProbeMatches></SOAP-ENV:Body></SOAP-ENV:Envelope>"""
        val m = WsDiscovery.parse(xml)!!
        assertTrue(m.isCamera); assertEquals("Mini Cam", m.name); assertEquals("A9", m.hardware)
        assertNull(WsDiscovery.parse("<hello/>"))
        assertTrue(String(WsDiscovery.probe("abc")).contains("NetworkVideoTransmitter"))
    }

    @Test fun httpBanner() {
        val r = "HTTP/1.1 401 Unauthorized\r\nServer: GoAhead-Webs\r\nWWW-Authenticate: Digest realm=\"IPCamera Login\"\r\n\r\n<html><title>Web Viewer</title></html>"
        assertEquals("GoAhead-Webs", HttpBanner.server(r)); assertEquals("Web Viewer", HttpBanner.title(r)); assertEquals("IPCamera Login", HttpBanner.realm(r))
    }

    // ---------- Network classification ----------
    @Test fun camerasOnNetworkAreHigh() {
        assertEquals(Risk.HIGH, NetClassifier.classify(NetEvidence("1.1.1.2", onvif = WsDiscovery.Match(true, "Cam", null, null))).risk)
        assertEquals(Kind.CAMERA, NetClassifier.classify(NetEvidence("1.1.1.3", openPorts = setOf(554), rtspAnswered = true)).kind)
        assertEquals(Risk.HIGH, NetClassifier.classify(NetEvidence("1.1.1.4", openPorts = setOf(34567))).risk)
        assertEquals(Risk.MEDIUM, NetClassifier.classify(NetEvidence("1.1.1.5", openPorts = setOf(554))).risk)
        assertEquals(Kind.CAMERA, NetClassifier.classify(NetEvidence("1.1.1.6", mdnsTypes = setOf("_hap._tcp.local"), txt = mapOf("ci" to "17"))).kind)
        assertEquals(Kind.CAMERA, NetClassifier.classify(NetEvidence("1.1.1.7", upnp = Ssdp.Description("Wyze Cam v3", "Wyze", null, null, null))).kind)
    }

    @Test fun everydayNetworkDevicesAreClear() {
        val tv = NetClassifier.classify(NetEvidence("1.1.1.8", mdnsTypes = setOf("_googlecast._tcp.local"), names = setOf("Living Room TV")))
        assertEquals(Kind.TV, tv.kind); assertEquals(Risk.NONE, tv.risk)
        assertEquals(Kind.ROUTER, NetClassifier.classify(NetEvidence("1.1.1.1", isGateway = true, openPorts = setOf(80))).kind)
        assertEquals(Kind.PRINTER, NetClassifier.classify(NetEvidence("1.1.1.9", mdnsTypes = setOf("_ipp._tcp.local"))).kind)
        assertEquals(Kind.PHONE, NetClassifier.classify(NetEvidence("1.1.1.10", openPorts = setOf(62078))).kind)
        assertEquals(Risk.NONE, NetClassifier.classify(NetEvidence("1.1.1.11")).risk)
        assertEquals(Risk.MEDIUM, NetClassifier.classify(NetEvidence("1.1.1.12", openPorts = setOf(6668))).risk)
    }

    @Test fun evidenceMerges() {
        val a = NetEvidence("x", openPorts = setOf(80), names = setOf("a"))
        val b = NetEvidence("x", openPorts = setOf(554), rtspAnswered = true)
        val m = a.merge(b)
        assertEquals(setOf(80, 554), m.openPorts); assertTrue(m.rtspAnswered); assertEquals("a", m.displayName)
    }

    @Test fun cameraHotspots() {
        assertEquals(Risk.HIGH, Hotspots.classify("IPC-8A3F21")!!.risk)
        assertEquals(Risk.HIGH, Hotspots.classify("MV2C5E9A7B1D")!!.risk)
        assertEquals(Risk.HIGH, Hotspots.classify("HDWiFiCam-1234")!!.risk)
        assertEquals(Risk.MEDIUM, Hotspots.classify("ESP_1A2B3C")!!.risk)
        assertNull(Hotspots.classify("BT-Hub6-ABCD"))
        assertNull(Hotspots.classify("Campsite Guest WiFi"))
        assertNull(Hotspots.classify(""))
    }

    // ---------- Glint detection ----------
    private fun frame(w: Int, h: Int, bg: Int, spots: List<Triple<Int, Int, Int>>): ByteArray {
        val f = ByteArray(w * h) { bg.toByte() }
        for ((x, y, size) in spots) for (yy in y until y + size) for (xx in x until x + size) f[yy * w + xx] = 255.toByte()
        return f
    }

    @Test fun findsSmallGlintsButNotLamps() {
        val w = 640; val h = 480
        val f = frame(w, h, 40, listOf(Triple(100, 100, 3), Triple(400, 300, 4)))
        // a big bright lamp
        for (yy in 50 until 200) for (xx in 450 until 600) f[yy * w + xx] = 250.toByte()
        val r = GlintDetector.detect(f, w, h, w)
        assertEquals(2, r.blobs.size)
        val b = r.blobs.minByOrNull { it.x }!!
        assertTrue(b.x in 0.14f..0.18f && b.y in 0.19f..0.23f)
        assertTrue(r.sceneMean > 40f)
    }

    @Test fun flatFrameHasNoGlints() {
        assertTrue(GlintDetector.detect(ByteArray(640 * 480) { 100 }, 640, 480, 640).blobs.isEmpty())
    }

    @Test fun strobeConfirmsOnlyBlinkingSpots() {
        val t = GlintTracker()
        val glint = Blob(0.3f, 0.3f, 0.01f, 255)
        val lamp = Blob(0.7f, 0.7f, 0.01f, 255)
        var out = emptyList<uk.jj.spyfind.core.Tracked>()
        repeat(4) {
            out = t.update(listOf(glint, lamp), torchOn = true, strobe = true)
            out = t.update(listOf(lamp), torchOn = false, strobe = true)
        }
        out = t.update(listOf(glint, lamp), torchOn = true, strobe = true)
        val g = out.firstOrNull { it.x < 0.5f }
        assertNotNull(g); assertTrue(g!!.confirmed)
        assertFalse(out.any { it.x > 0.5f && it.confirmed })
    }

    @Test fun magneticLevels() {
        assertEquals(FieldLevel.NORMAL, fieldLevel(5f)); assertEquals(FieldLevel.RAISED, fieldLevel(20f)); assertEquals(FieldLevel.STRONG, fieldLevel(80f))
    }
}
