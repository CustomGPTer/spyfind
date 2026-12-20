// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.net

import java.io.ByteArrayOutputStream

/** One record learnt from an mDNS (Bonjour) answer. */
data class MdnsInfo(
    val serviceTypes: Set<String>,
    val instanceNames: Set<String>,
    val hostNames: Set<String>,
    val txt: Map<String, String>,
    val ipv4: Set<String>
)

/** Minimal DNS / mDNS encoder and parser (RFC 1035 + RFC 6762). */
object Mdns {
    const val GROUP = "224.0.0.251"
    const val PORT = 5353

    val SERVICE_TYPES = listOf(
        "_services._dns-sd._udp.local",
        "_rtsp._tcp.local", "_hap._tcp.local", "_http._tcp.local", "_googlecast._tcp.local",
        "_airplay._tcp.local", "_raop._tcp.local", "_ipp._tcp.local", "_printer._tcp.local",
        "_pdl-datastream._tcp.local", "_smb._tcp.local", "_companion-link._tcp.local",
        "_device-info._tcp.local", "_spotify-connect._tcp.local", "_sonos._tcp.local",
        "_amzn-wplay._tcp.local", "_matter._tcp.local", "_hue._tcp.local", "_workstation._tcp.local",
        "_androidtvremote2._tcp.local", "_nvstream._tcp.local", "_onvif._tcp.local", "_camera._tcp.local"
    )

    fun query(names: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        fun u16(v: Int) { out.write((v shr 8) and 0xFF); out.write(v and 0xFF) }
        u16(0); u16(0); u16(names.size); u16(0); u16(0); u16(0)
        for (n in names) {
            for (label in n.split('.')) {
                val b = label.toByteArray(Charsets.UTF_8)
                out.write(b.size); out.write(b)
            }
            out.write(0)
            u16(12)      // PTR
            u16(0x0001)  // IN
        }
        return out.toByteArray()
    }

    /** Parses one mDNS response packet. Returns null if malformed. */
    fun parse(p: ByteArray): MdnsInfo? = runCatching {
        if (p.size < 12) return null
        fun u16(o: Int) = ((p[o].toInt() and 0xFF) shl 8) or (p[o + 1].toInt() and 0xFF)
        val qd = u16(4); val an = u16(6); val ns = u16(8); val ar = u16(10)
        var off = 12
        repeat(qd) { off = readName(p, off).second + 4 }
        val types = LinkedHashSet<String>(); val inst = LinkedHashSet<String>(); val hosts = LinkedHashSet<String>()
        val txt = LinkedHashMap<String, String>(); val ips = LinkedHashSet<String>()
        repeat(an + ns + ar) {
            val (name, o1) = readName(p, off)
            val type = u16(o1); val len = u16(o1 + 8)
            val rd = o1 + 10
            if (rd + len > p.size) return@runCatching null
            when (type) {
                12 -> { // PTR
                    val target = readName(p, rd).first
                    if (name.startsWith("_services._dns-sd")) types += target.lowercase()
                    else { types += name.lowercase(); inst += target.substringBefore("._") }
                }
                33 -> { // SRV
                    hosts += readName(p, rd + 6).first
                    val t = name.substringAfter("._", "").let { if (it.isNotEmpty()) "_$it" else "" }
                    if (t.isNotEmpty()) types += t.lowercase()
                    inst += name.substringBefore("._")
                }
                1 -> if (len == 4) {
                    ips += (0 until 4).joinToString(".") { (p[rd + it].toInt() and 0xFF).toString() }
                    hosts += name
                }
                16 -> { // TXT
                    var i = rd
                    while (i < rd + len) {
                        val l = p[i].toInt() and 0xFF
                        if (l == 0 || i + 1 + l > rd + len) break
                        val s = String(p, i + 1, l, Charsets.UTF_8)
                        val k = s.substringBefore('=')
                        if (k.isNotEmpty() && txt.size < 40) txt[k.lowercase()] = s.substringAfter('=', "")
                        i += 1 + l
                    }
                }
            }
            off = rd + len
        }
        MdnsInfo(types, inst.filter { it.isNotBlank() }.toSet(), hosts.map { it.removeSuffix(".local") }.toSet(), txt, ips)
    }.getOrNull()

    /** Reads a (possibly compressed) DNS name. Returns the name and the offset after it. */
    fun readName(p: ByteArray, start: Int): Pair<String, Int> {
        val labels = mutableListOf<String>()
        var off = start
        var end = -1
        var jumps = 0
        while (true) {
            val l = p[off].toInt() and 0xFF
            when {
                l == 0 -> { off += 1; break }
                l and 0xC0 == 0xC0 -> {
                    val ptr = ((l and 0x3F) shl 8) or (p[off + 1].toInt() and 0xFF)
                    if (end < 0) end = off + 2
                    off = ptr
                    if (++jumps > 30) throw IllegalStateException("loop")
                }
                else -> {
                    labels += String(p, off + 1, l, Charsets.UTF_8)
                    off += 1 + l
                }
            }
        }
        return labels.joinToString(".") to (if (end >= 0) end else off)
    }
}

/** SSDP / UPnP discovery helpers. */
object Ssdp {
    const val GROUP = "239.255.255.250"
    const val PORT = 1900

    val SEARCH: ByteArray = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n")
        .toByteArray(Charsets.US_ASCII)

    fun headers(resp: String): Map<String, String> =
        resp.split("\r\n", "\n").drop(1).mapNotNull { line ->
            val i = line.indexOf(':'); if (i <= 0) null else line.substring(0, i).trim().uppercase() to line.substring(i + 1).trim()
        }.toMap()

    data class Description(val friendlyName: String?, val manufacturer: String?, val modelName: String?, val modelDescription: String?, val deviceType: String?)

    fun parseDescription(xml: String): Description {
        fun tag(t: String) = Regex("<$t>([^<]{1,120})</$t>", RegexOption.IGNORE_CASE).find(xml)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
        return Description(tag("friendlyName"), tag("manufacturer"), tag("modelName"), tag("modelDescription"), tag("deviceType"))
    }
}

/** ONVIF WS-Discovery: only IP cameras and video recorders answer this probe. */
object WsDiscovery {
    const val GROUP = "239.255.255.250"
    const val PORT = 3702

    fun probe(uuid: String): ByteArray = ("""<?xml version="1.0" encoding="UTF-8"?>
<e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope" xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing" xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery" xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
<e:Header><w:MessageID>uuid:$uuid</w:MessageID><w:To e:mustUnderstand="true">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To><w:Action e:mustUnderstand="true">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header>
<e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>""").toByteArray(Charsets.UTF_8)

    data class Match(val isCamera: Boolean, val name: String?, val hardware: String?, val xaddr: String?)

    fun parse(xml: String): Match? {
        if (!xml.contains("ProbeMatch", ignoreCase = true)) return null
        val types = Regex("Types>([^<]*)<").find(xml)?.groupValues?.get(1) ?: ""
        val scopes = Regex("Scopes>([^<]*)<").find(xml)?.groupValues?.get(1) ?: ""
        fun scope(k: String) = Regex("onvif://www\\.onvif\\.org/$k/([^\\s]+)").find(scopes)?.groupValues?.get(1)
            ?.let { java.net.URLDecoder.decode(it, "UTF-8") }
        val xaddr = Regex("XAddrs>([^<\\s]*)").find(xml)?.groupValues?.get(1)
        return Match(types.contains("NetworkVideoTransmitter") || scopes.contains("onvif://", true), scope("name"), scope("hardware"), xaddr)
    }
}

/** Reads the Server header and page title from an HTTP response. */
object HttpBanner {
    fun server(resp: String): String? = Regex("(?im)^Server:\\s*(.+)$").find(resp)?.groupValues?.get(1)?.trim()
    fun title(resp: String): String? = Regex("(?is)<title>\\s*([^<]{1,80})</title>").find(resp)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
    fun realm(resp: String): String? = Regex("(?im)^WWW-Authenticate:.*realm=\"([^\"]{1,60})\"").find(resp)?.groupValues?.get(1)
}
