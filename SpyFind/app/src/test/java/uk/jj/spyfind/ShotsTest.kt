// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import android.graphics.Canvas
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uk.jj.spyfind.ble.Radar
import uk.jj.spyfind.ble.ScanPhase
import uk.jj.spyfind.ble.SeenDevice
import uk.jj.spyfind.core.AdvData
import uk.jj.spyfind.core.AdvParser
import uk.jj.spyfind.core.Classifier
import uk.jj.spyfind.data.ThemeMode
import uk.jj.spyfind.ui.components.ScreenBackground
import uk.jj.spyfind.ui.screens.HomeScreen
import uk.jj.spyfind.ui.screens.IntroScreen
import uk.jj.spyfind.ui.screens.OpeningFrame
import uk.jj.spyfind.ui.screens.ScanScreen
import uk.jj.spyfind.ui.screens.WatchScreen
import uk.jj.spyfind.ui.screens.HelpTopicScreen
import uk.jj.spyfind.ui.theme.SpyFindTheme
import java.io.File

/** Renders key screens to PNG for visual review (not shipped). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun ready() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(*uk.jj.spyfind.ble.Perms.scan, *uk.jj.spyfind.ble.Perms.notifications)
        val bm = app.getSystemService(android.bluetooth.BluetoothManager::class.java)
        org.robolectric.Shadows.shadowOf(bm.adapter).setEnabled(true)
        org.robolectric.Shadows.shadowOf(app.getSystemService(android.location.LocationManager::class.java)).setLocationEnabled(true)
    }

    private fun shot(name: String, mode: ThemeMode = ThemeMode.DARK, advanceMs: Long = 1500, after: (() -> Unit)? = null, content: @Composable () -> Unit) {
        rule.setContent { SpyFindTheme(mode) { ScreenBackground { content() } } }
        if (after != null) { rule.mainClock.advanceTimeBy(200); rule.runOnUiThread { after() } }
        rule.mainClock.advanceTimeBy(advanceMs)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        val dir = File("build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun ad(type: Int, vararg data: Int) = ByteArray(data.size + 2).also { b ->
        b[0] = (data.size + 1).toByte(); b[1] = type.toByte(); data.forEachIndexed { i, v -> b[i + 2] = v.toByte() }
    }

    private fun dev(addr: String, adv: AdvData, name: String?, rssi: Int): SeenDevice {
        val c = Classifier.classify(adv, name, rssi)
        val now = System.currentTimeMillis()
        return SeenDevice(addr, name, rssi, rssi.toDouble(), adv, null, c, now - 10_000, now, 12, List(30) { rssi + (it % 5) - 2 })
    }

    private fun fakeDevices(): List<SeenDevice> {
        val airtag = AdvParser.parse(ad(0xFF, 0x4C, 0x00, 0x12, 0x19, 0x10, *IntArray(24)))
        return listOf(
            dev("4A:11:22:33:44:55", airtag, null, -58),
            dev("00:11:22:33:44:66", AdvData.EMPTY, "V380 Pro cam", -66),
            dev("A0:11:22:33:44:77", AdvParser.parse(ad(0xFF, 0xE5, 0x02, 0x01)), null, -78),
            dev("10:11:22:33:44:88", AdvData.EMPTY, "Galaxy Buds2 Pro", -62),
            dev("20:11:22:33:44:99", AdvData.EMPTY, "[TV] Samsung 7 Series", -74),
            dev("30:11:22:33:44:AA", AdvParser.parse(ad(0xFF, 0x06, 0x00, 0x01)), null, -82)
        )
    }

    @Test fun opening_early() = shot("01_opening_0600") { OpeningFrame(600f) }
    @Test fun opening_mid() = shot("02_opening_1100") { OpeningFrame(1100f) }
    @Test fun opening_full() = shot("03_opening_1900") { OpeningFrame(1900f) }
    @Test fun intro() = shot("04_intro", advanceMs = 800) { IntroScreen {} }
    @Test fun home() = shot("05_home", advanceMs = 1200) { HomeScreen {} }
    @Test fun homeLight() = shot("06_home_light", ThemeMode.LIGHT, 1200) { HomeScreen {} }
    @Test fun scanning() {
        ready(); Radar.inject(fakeDevices().take(4), ScanPhase.SCANNING, 0.55f)
        shot("07_scanning", advanceMs = 900) { ScanScreen(false, false, null) {} }
    }
    @Test fun results() {
        ready(); Radar.inject(fakeDevices(), ScanPhase.DONE)
        shot("08_results", advanceMs = 1500) { ScanScreen(false, false, null) {} }
    }
    @Test fun watch() = shot("09_watch", advanceMs = 900) { WatchScreen(null) {} }
    @Test fun device() {
        ready(); Radar.inject(fakeDevices(), ScanPhase.DONE)
        shot("11_device", advanceMs = 900) { uk.jj.spyfind.ui.screens.DeviceScreen("4A:11:22:33:44:55", {}) {} }
    }
    @Test fun finder() {
        ready(); Radar.inject(fakeDevices(), ScanPhase.DONE)
        shot("12_finder", advanceMs = 900) { uk.jj.spyfind.ui.screens.FinderScreen("4A:11:22:33:44:55") {} }
    }
    @Test fun wifiResults() {
        injectWifi()
        shot("13_wifi", advanceMs = 900) { uk.jj.spyfind.ui.screens.WifiScanScreen(false, null) {} }
    }

    private fun injectWifi() {
        ready()
        val ev = listOf(
            uk.jj.spyfind.net.NetEvidence("192.168.1.1", isGateway = true, openPorts = setOf(80, 443), upnp = uk.jj.spyfind.net.Ssdp.Description("BT Smart Hub", "BT", null, null, "urn:schemas-upnp-org:device:InternetGatewayDevice:1")),
            uk.jj.spyfind.net.NetEvidence("192.168.1.77", openPorts = setOf(554, 8899, 80), rtspAnswered = true, httpServer = "GoAhead-Webs",
                onvif = uk.jj.spyfind.net.WsDiscovery.Match(true, "Mini_Cam", "A9", null)),
            uk.jj.spyfind.net.NetEvidence("192.168.1.40", openPorts = setOf(6668)),
            uk.jj.spyfind.net.NetEvidence("192.168.1.20", mdnsTypes = setOf("_googlecast._tcp.local"), names = setOf("Living Room TV")),
            uk.jj.spyfind.net.NetEvidence("192.168.1.31", openPorts = setOf(62078), names = setOf("Jon's iPhone")),
            uk.jj.spyfind.net.NetEvidence("192.168.1.55", mdnsTypes = setOf("_ipp._tcp.local"), names = setOf("HP OfficeJet"))
        )
        val hs = listOf(uk.jj.spyfind.net.HotspotFound("IPC-8A3F21", "aa:bb:cc:dd:ee:ff", -48, uk.jj.spyfind.net.Hotspots.classify("IPC-8A3F21")!!))
        uk.jj.spyfind.net.NetScanner.inject(ev, hs, ScanPhase.DONE, null)
    }
    @Test fun wifiScanning() {
        ready()
        uk.jj.spyfind.net.NetScanner.inject(listOf(uk.jj.spyfind.net.NetEvidence("192.168.1.1", isGateway = true),
            uk.jj.spyfind.net.NetEvidence("192.168.1.20", names = setOf("TV")), uk.jj.spyfind.net.NetEvidence("192.168.1.21"),
            uk.jj.spyfind.net.NetEvidence("192.168.1.22"), uk.jj.spyfind.net.NetEvidence("192.168.1.77", openPorts = setOf(554), rtspAnswered = true)),
            emptyList(), ScanPhase.SCANNING, null)
        shot("14_wifi_scanning", advanceMs = 900) { uk.jj.spyfind.ui.screens.WifiScanScreen(false, null) {} }
    }
    @Test fun netDevice() {
        injectWifi()
        shot("15_netdevice", advanceMs = 600) { uk.jj.spyfind.ui.screens.NetDeviceScreen("192.168.1.77") {} }
    }
    @Test fun magnet() {
        val sm = org.robolectric.RuntimeEnvironment.getApplication().getSystemService(android.hardware.SensorManager::class.java)
        org.robolectric.Shadows.shadowOf(sm).addSensor(org.robolectric.shadows.ShadowSensor.newInstance(android.hardware.Sensor.TYPE_MAGNETIC_FIELD))
        shot("16_magnet", advanceMs = 600) { uk.jj.spyfind.ui.screens.MagnetScreen({}) {} }
    }
    @Test fun fullSweep() {
        ready()
        shot("17_sweep", advanceMs = 900, after = {
            Radar.inject(fakeDevices(), ScanPhase.DONE)
            uk.jj.spyfind.net.NetScanner.inject(listOf(uk.jj.spyfind.net.NetEvidence("192.168.1.1", isGateway = true),
                uk.jj.spyfind.net.NetEvidence("192.168.1.77", openPorts = setOf(554), rtspAnswered = true, onvif = uk.jj.spyfind.net.WsDiscovery.Match(true, "Mini_Cam", "A9", null))),
                emptyList(), ScanPhase.DONE, null)
        }) { uk.jj.spyfind.ui.screens.SweepScreen({}) {} }
    }
    @Test fun spyware() {
        val list = uk.jj.spyfind.core.IndicatorList.parse(File("src/main/assets/stalkerware.json").readText())
        fun f(pkg: String, label: String, inst: String?, launcher: Boolean, acc: Boolean, perms: Set<String>) =
            uk.jj.spyfind.core.AppFacts(pkg, label, false, inst, launcher, emptySet(), perms, acc, false, acc, false, 1_700_000_000_000L)
        val v = listOf(
            uk.jj.spyfind.core.AppRiskScorer.score(f("com.thetruth", "System Service", null, false, true, setOf("android.permission.READ_SMS")), list),
            uk.jj.spyfind.core.AppRiskScorer.score(f("com.example.sync", "Sync Helper", null, false, true, setOf("android.permission.ACCESS_BACKGROUND_LOCATION")), list),
            uk.jj.spyfind.core.AppRiskScorer.score(f("com.example.pw", "Password Keeper", "com.android.vending", true, true, emptySet()), list)
        )
        uk.jj.spyfind.scan.SpywareScanner.inject(v, 187)
        shot("18_spyware", advanceMs = 900) { uk.jj.spyfind.ui.screens.SpywareScreen(false, {}) {} }
    }
    @Test fun rooms() = shot("19_rooms", advanceMs = 600) { uk.jj.spyfind.ui.screens.RoomsScreen({}) {} }
    @Test fun roomSweep() = shot("20_room", advanceMs = 900) { uk.jj.spyfind.ui.screens.RoomSweepScreen("bedroom", 0L, {}) {} }
    @Test fun guard() = shot("21_guard", advanceMs = 600) { uk.jj.spyfind.ui.screens.GuardScreen {} }
    @Test fun guideHelp() = shot("22_guide_help", advanceMs = 600) { uk.jj.spyfind.ui.screens.GuideScreen("help") {} }
    @Test fun lock() = shot("23_lock", advanceMs = 600) { uk.jj.spyfind.ui.screens.LockScreen {} }
    @Test fun help() = shot("10_help", advanceMs = 600) { HelpTopicScreen("watch") {} }
}
