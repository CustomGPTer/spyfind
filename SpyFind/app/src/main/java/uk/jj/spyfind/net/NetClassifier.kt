// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.net

import uk.jj.spyfind.core.Classification
import uk.jj.spyfind.core.Kind
import uk.jj.spyfind.core.Risk

/** Everything learnt about one device on the local network. */
data class NetEvidence(
    val ip: String,
    val isGateway: Boolean = false,
    val isSelf: Boolean = false,
    val mdnsTypes: Set<String> = emptySet(),
    val names: Set<String> = emptySet(),
    val txt: Map<String, String> = emptyMap(),
    val ssdpServer: String? = null,
    val upnp: Ssdp.Description? = null,
    val onvif: WsDiscovery.Match? = null,
    val openPorts: Set<Int> = emptySet(),
    val rtspServer: String? = null,
    val rtspAnswered: Boolean = false,
    val httpServer: String? = null,
    val httpTitle: String? = null
) {
    fun merge(o: NetEvidence) = NetEvidence(
        ip, isGateway || o.isGateway, isSelf || o.isSelf, mdnsTypes + o.mdnsTypes, names + o.names, txt + o.txt,
        o.ssdpServer ?: ssdpServer, o.upnp ?: upnp, o.onvif ?: onvif, openPorts + o.openPorts,
        o.rtspServer ?: rtspServer, rtspAnswered || o.rtspAnswered, o.httpServer ?: httpServer, o.httpTitle ?: httpTitle
    )

    /** Best human name for the device. */
    val displayName: String?
        get() = onvif?.name?.replace('_', ' ')
            ?: upnp?.friendlyName
            ?: names.firstOrNull { it.isNotBlank() && !it.matches(Regex("[0-9a-fA-F-]{16,}")) }
            ?: upnp?.modelName
            ?: httpTitle
}

object PortInfo {
    val CAMERA_PORTS = listOf(554, 8554, 8000, 37777, 34567, 8899, 6668, 1935, 80, 8080, 81, 88, 23)
    val ALIVE_PORTS = listOf(80, 443, 554, 8080, 62078, 7000, 8008, 5000)

    fun meaning(port: Int): String = when (port) {
        554, 8554 -> "RTSP live video stream"
        8000 -> "Hikvision camera / recorder control"
        37777 -> "Dahua camera / recorder control"
        34567 -> "XMEye – used by many cheap cameras and DVRs"
        8899 -> "ONVIF camera control (common on cheap cameras)"
        6668 -> "Tuya smart device"
        1935 -> "RTMP video streaming"
        80, 8080, 81, 88 -> "Web page"
        443 -> "Secure web page"
        23 -> "Telnet remote login"
        62078 -> "Apple device sync"
        7000 -> "AirPlay"
        8008 -> "Chromecast / Google device"
        5000 -> "Web service"
        else -> "Open port"
    }
}

object NetClassifier {

    private val cameraWords = Regex(
        "(camera|\\bcam\\b|\\bcam[-_ 0-9]|ipcam|\\bipc\\b|ipc[-_]|webcam|\\bnvr\\b|\\bdvr\\b|network video|hikvision|dahua|ezviz|imou|reolink|" +
            "\\bwyze|\\barlo|\\bblink\\b|eufy|tapo ?c\\d|\\bv380|hipcam|ipcamera|nest cam|doorbell|icsee|xmeye|vstarcam|amcrest|foscam|annke|swann|yi ?home)",
        RegexOption.IGNORE_CASE
    )
    private val cameraServers = Regex("(App-webs|DNVRS-Webs|webs|GoAhead|uc-httpd|Hipcam|IPCamera|Boa/|thttpd|Dahua|Hikvision|mini_httpd|JAWS)", RegexOption.IGNORE_CASE)

    fun classify(e: NetEvidence): Classification {
        val name = e.displayName
        val reasons = mutableListOf<String>()
        val hay = (listOfNotNull(name, e.upnp?.manufacturer, e.upnp?.modelName, e.upnp?.modelDescription, e.upnp?.deviceType,
            e.httpTitle, e.onvif?.hardware) + e.names).joinToString(" ")

        if (e.isSelf) return Classification(Kind.PHONE, "This phone", null, Risk.NONE, listOf("The phone you're using."), null)

        // ---- Cameras ----
        var camera = false
        var strong = false
        if (e.onvif?.isCamera == true) { reasons += "It answered an ONVIF camera search – only IP cameras and video recorders do that."; camera = true; strong = true }
        if (e.rtspAnswered) { reasons += "It is serving a live video stream (RTSP${e.rtspServer?.let { ", $it" } ?: ""})."; camera = true; strong = true }
        else if (554 in e.openPorts || 8554 in e.openPorts) { reasons += "It has the video-stream port (RTSP) open."; camera = true }
        if (34567 in e.openPorts) { reasons += "Port 34567 (XMEye) is open – used by many cheap Wi-Fi cameras and DVRs."; camera = true; strong = true }
        if (37777 in e.openPorts) { reasons += "Port 37777 is open – the Dahua camera and recorder port."; camera = true; strong = true }
        if (8000 in e.openPorts && (e.httpServer?.contains(Regex("webs", RegexOption.IGNORE_CASE)) == true)) {
            reasons += "Ports and web server match a Hikvision camera or recorder."; camera = true; strong = true
        }
        if (8899 in e.openPorts) { reasons += "Port 8899 (ONVIF) is open – common on cheap hidden cameras."; camera = true }
        if ("_rtsp._tcp.local" in e.mdnsTypes || "_camera._tcp.local" in e.mdnsTypes || "_onvif._tcp.local" in e.mdnsTypes) {
            reasons += "It advertises a camera service on the network."; camera = true; strong = true
        }
        if ("_hap._tcp.local" in e.mdnsTypes && (e.txt["ci"] == "17" || e.txt["ci"] == "18")) {
            reasons += if (e.txt["ci"] == "18") "It is a HomeKit video doorbell." else "It is a HomeKit camera."; camera = true; strong = true
        }
        if (cameraWords.containsMatchIn(hay)) { reasons += "Its name or model (\"${name ?: hay.take(40)}\") matches a camera or camera brand."; camera = true; strong = true }
        e.httpServer?.let { if (cameraServers.containsMatchIn(it) && (camera || 554 in e.openPorts)) reasons += "Its web server ($it) is a type built into many IP cameras." }

        if (camera) {
            reasons += "In a rental, indoor cameras usually aren't allowed at all – Airbnb and Vrbo ban them – and a hotel room should never have one."
            return Classification(Kind.CAMERA, name ?: "Network camera", e.upnp?.manufacturer, if (strong) Risk.HIGH else Risk.MEDIUM, reasons, null)
        }

        // ---- Suspicious-but-not-certain ----
        if (6668 in e.openPorts) {
            return Classification(Kind.SMART_HOME, name ?: "Tuya smart device", "Tuya", Risk.MEDIUM,
                listOf("Port 6668 is open – a Tuya smart device.", "Tuya powers plugs and bulbs, and also many cheap Wi-Fi cameras. Find it and check what it is."), null)
        }
        if (1935 in e.openPorts) {
            return Classification(Kind.UNKNOWN, name ?: "Video streaming device", null, Risk.MEDIUM,
                listOf("Port 1935 (RTMP) is open – used to stream live video."), null)
        }
        e.httpServer?.let { srv ->
            if (cameraServers.containsMatchIn(srv) && e.mdnsTypes.isEmpty() && e.upnp == null) {
                return Classification(Kind.UNKNOWN, name ?: "Unidentified web device", null, Risk.MEDIUM,
                    listOf("It runs a small web server ($srv) of the kind built into many IP cameras.", "It didn't say what it is."), null)
            }
        }

        // ---- Everyday devices ----
        val t = e.mdnsTypes
        val dt = (e.upnp?.deviceType ?: "").lowercase()
        val kind = when {
            e.isGateway || dt.contains("internetgatewaydevice") -> Kind.ROUTER
            t.any { it.startsWith("_ipp") || it.startsWith("_printer") || it.startsWith("_pdl") } -> Kind.PRINTER
            "_googlecast._tcp.local" in t || "_androidtvremote2._tcp.local" in t || "_airplay._tcp.local" in t || dt.contains("mediarenderer") ->
                if (Regex("(speaker|sonos|home mini|nest mini|nest audio|echo|homepod)", RegexOption.IGNORE_CASE).containsMatchIn(hay)) Kind.SPEAKER else Kind.TV
            "_spotify-connect._tcp.local" in t || "_sonos._tcp.local" in t || "_raop._tcp.local" in t -> Kind.SPEAKER
            "_companion-link._tcp.local" in t || 62078 in e.openPorts -> Kind.PHONE
            "_smb._tcp.local" in t || "_workstation._tcp.local" in t -> Kind.COMPUTER
            "_hap._tcp.local" in t || "_matter._tcp.local" in t || "_hue._tcp.local" in t || "_amzn-wplay._tcp.local" in t -> Kind.SMART_HOME
            else -> null
        }
        if (kind != null) {
            val title = name ?: if (kind == Kind.ROUTER) "Router" else kind.label
            return Classification(kind, title, e.upnp?.manufacturer, Risk.NONE,
                listOf(if (kind == Kind.ROUTER) "This is the network's router (gateway)." else "Identified as a ${kind.label.lowercase()} from the services it advertises."), null)
        }
        val r = mutableListOf("It didn't identify itself on the network.")
        if (23 in e.openPorts) r += "Telnet (port 23) is open – often left open on cheap cameras and old routers."
        return Classification(Kind.UNKNOWN, name ?: "Unidentified device", null, if (23 in e.openPorts) Risk.LOW else Risk.NONE, r, null)
    }
}

/** Wi-Fi hotspots broadcast by cameras while they're being set up (or left in setup mode). */
object Hotspots {
    private val camera = Regex(
        "^(ipc|ipcam|ip_?cam|hdwificam|hd-?wifi|wificam|smart_?camera|camera|cam[-_]|mv[0-9a-f]{6,}|v380|a9[-_]|lookcam|icsee|jooan|wansview|" +
            "imou|dahua|hik|ezviz|yi[-_]|yicam|tapo_?cam|wyze|blink|eufy|reolink|arlo|ring setup|ring-|cloudcam|minicam|spycam|xmeye|cam\\d|ipcamera|hdcam)",
        RegexOption.IGNORE_CASE
    )
    private val module = Regex("^(esp[-_]|esp32|esp8266|ai-thinker|smartlife|tuya|smart ?life|beken|bk72)", RegexOption.IGNORE_CASE)

    data class Verdict(val risk: Risk, val reason: String)

    fun classify(ssid: String): Verdict? {
        val s = ssid.trim()
        if (s.isEmpty()) return null
        return when {
            camera.containsMatchIn(s) -> Verdict(Risk.HIGH, "This network name is the setup hotspot of an IP camera. A camera nearby is broadcasting it.")
            module.containsMatchIn(s) -> Verdict(Risk.MEDIUM, "This is the setup hotspot of a cheap smart-home chip – the same chips run many hidden cameras.")
            else -> null
        }
    }
}
