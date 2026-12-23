// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.net

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import uk.jj.spyfind.ble.ScanPhase
import uk.jj.spyfind.core.Classification
import java.io.InputStream
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class NetDevice(val ev: NetEvidence, val cls: Classification, val firstSeen: Long)

data class HotspotFound(val ssid: String, val bssid: String, val rssi: Int, val verdict: Hotspots.Verdict)

data class NetInfo(val ssid: String?, val ip: String, val prefix: Int, val gateway: String?, val network: Network)

/** Finds cameras on the Wi-Fi network you're connected to, plus camera hotspots nearby. */
@SuppressLint("MissingPermission")
object NetScanner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _devices = MutableStateFlow<Map<String, NetDevice>>(emptyMap())
    val devices: StateFlow<Map<String, NetDevice>> = _devices
    private val _hotspots = MutableStateFlow<List<HotspotFound>>(emptyList())
    val hotspots: StateFlow<List<HotspotFound>> = _hotspots
    private val _phase = MutableStateFlow(ScanPhase.IDLE)
    val phase: StateFlow<ScanPhase> = _phase
    private val _stage = MutableStateFlow("")
    val stage: StateFlow<String> = _stage
    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress
    private val _info = MutableStateFlow<NetInfo?>(null)
    val info: StateFlow<NetInfo?> = _info

    var scanId = 0L
        private set
    var savedScanId = -1L
    private val _outcome = MutableStateFlow(uk.jj.spyfind.ble.ScanOutcome.NONE)
    val outcome: StateFlow<uk.jj.spyfind.ble.ScanOutcome> = _outcome

    /** Devices trusted only until SpyFind closes, used when the network can't be identified. */
    private val sessionTrusted = ConcurrentHashMap.newKeySet<String>()

    /** The network being checked: its name and gateway. Null when Android hides the name. */
    private fun networkId(): String? = _info.value?.let { i -> i.ssid?.let { "$it@${i.gateway ?: ""}" } }

    /**
     * Trust belongs to one device on one identified network, never to an address alone,
     * so a different device that later gets the same address is still checked.
     */
    fun trustKey(d: NetDevice): String {
        val net = networkId()
        return if (net == null) "netsession|${d.ev.ip}|${d.cls.title}" else "net2|$net|${d.ev.ip}|${d.cls.title}"
    }

    fun isTrusted(d: NetDevice, trusted: Map<String, *>): Boolean { val k = trustKey(d); return k in trusted || k in sessionTrusted }

    /** Returns true if the trust was saved, false if it only lasts for this session. */
    fun trust(ctx: Context, d: NetDevice): Boolean {
        val k = trustKey(d)
        return if (k.startsWith("netsession|")) { sessionTrusted += k; uk.jj.spyfind.data.Db.get(ctx).notifyChanged(); false }
        else { uk.jj.spyfind.data.Db.get(ctx).trust(k, d.cls.title, d.cls.kind.name); true }
    }

    fun untrust(ctx: Context, d: NetDevice) {
        val k = trustKey(d)
        sessionTrusted -= k
        uk.jj.spyfind.data.Db.get(ctx).untrust(k)
    }

    private var job: Job? = null
    private val evidence = ConcurrentHashMap<String, NetEvidence>()
    private val firstSeen = ConcurrentHashMap<String, Long>()

    fun networkInfo(ctx: Context): NetInfo? {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return null
        val net = cm.allNetworks.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } ?: return null
        val lp = cm.getLinkProperties(net) ?: return null
        val la = lp.linkAddresses.firstOrNull { it.address is Inet4Address } ?: return null
        val gw = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
        @Suppress("DEPRECATION")
        val ssid = runCatching { (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo?.ssid }
            .getOrNull()?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        return NetInfo(ssid, la.address.hostAddress!!, la.prefixLength, gw, net)
    }

    private val putLock = Any()

    /** Merges new evidence. Serialised, because many workers report at once and none may be lost. */
    private fun put(ip: String, e: NetEvidence, run: Long = scanId) {
        synchronized(putLock) {
            if (run != scanId) return // a stale worker from an earlier run
            val merged = evidence[ip]?.merge(e) ?: e
            evidence[ip] = merged
            firstSeen.putIfAbsent(ip, System.currentTimeMillis())
            _devices.value = _devices.value + (ip to NetDevice(merged, NetClassifier.classify(merged), firstSeen[ip]!!))
        }
    }

    /** Test hook for screenshots. */
    fun inject(list: List<NetEvidence>, hs: List<HotspotFound>, phase: ScanPhase, info: NetInfo?) {
        _devices.value = list.associate { it.ip to NetDevice(it, NetClassifier.classify(it), System.currentTimeMillis()) }
        _hotspots.value = hs; _phase.value = phase; _info.value = info; _progress.value = if (phase == ScanPhase.DONE) 1f else 0.6f
        _outcome.value = if (phase == ScanPhase.DONE) uk.jj.spyfind.ble.ScanOutcome.COMPLETE else uk.jj.spyfind.ble.ScanOutcome.NONE
        _stage.value = "Checking every device for camera ports"
    }

    fun start(ctx: Context, group: Long = uk.jj.spyfind.data.Saver.newGroup()): Boolean {
        val app = ctx.applicationContext
        val info = networkInfo(app) ?: return false
        cancel()
        val run: Long
        synchronized(putLock) {
            scanId++
            run = scanId
            evidence.clear(); firstSeen.clear()
            _devices.value = emptyMap(); _hotspots.value = emptyList()
        }
        _outcome.value = uk.jj.spyfind.ble.ScanOutcome.NONE
        _info.value = info
        _phase.value = ScanPhase.SCANNING
        _progress.value = 0f
        val wm = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wm.createMulticastLock("spyfind").apply { setReferenceCounted(false) }
        job = scope.launch {
            runCatching { lock.acquire() }
            try {
                put(info.ip, NetEvidence(info.ip, isSelf = true))
                info.gateway?.let { put(it, NetEvidence(it, isGateway = true)) }
                // 1. Ask devices to identify themselves (mDNS, UPnP, ONVIF) and look for camera hotspots.
                _stage.value = "Asking devices to identify themselves"
                val hotspotJob = launch { scanHotspots(app, wm) }
                val ticker = launch { tick(0f, 0.25f, 4500) }
                coroutineScope {
                    launch { mdns(info.network) }
                    launch { ssdp(info.network) }
                    launch { wsDiscovery(info.network) }
                }
                ticker.cancel()
                // 2. Check every address in the network for camera ports.
                _stage.value = "Checking every device for camera ports"
                probe(info)
                // 3. Fingerprint video streams and web servers.
                _stage.value = "Testing video streams and web pages"
                fingerprint(info.network)
                hotspotJob.join()
                if (run != scanId) return@launch
                _progress.value = 1f
                _outcome.value = uk.jj.spyfind.ble.ScanOutcome.COMPLETE
                _phase.value = ScanPhase.DONE
                // Saved here, not by a screen, so a finished scan is kept even if the user left.
                runCatching { uk.jj.spyfind.data.Saver.wifi(app, run, group) }
            } finally {
                runCatching { lock.release() }
            }
        }
        return true
    }

    fun cancel() {
        job?.cancel(); job = null
        if (_phase.value == ScanPhase.SCANNING) {
            _outcome.value = uk.jj.spyfind.ble.ScanOutcome.CANCELLED
            _phase.value = if (_devices.value.size > 2) ScanPhase.DONE else ScanPhase.IDLE
        }
    }

    fun reset() { if (_phase.value != ScanPhase.SCANNING) _phase.value = ScanPhase.IDLE }

    private suspend fun tick(from: Float, to: Float, ms: Long) {
        val start = System.currentTimeMillis()
        while (true) {
            val f = ((System.currentTimeMillis() - start).toFloat() / ms).coerceAtMost(1f)
            _progress.value = from + (to - from) * f
            if (f >= 1f) break
            delay(100)
        }
    }

    // ---------------- Multicast discovery ----------------

    private fun openMulticast(network: Network, timeoutMs: Int): MulticastSocket =
        MulticastSocket(0).apply {
            runCatching { network.bindSocket(this) }
            soTimeout = timeoutMs
            timeToLive = 4
        }

    private suspend fun listen(sock: MulticastSocket, untilMs: Long, onPacket: (DatagramPacket) -> Unit) {
        val buf = ByteArray(9000)
        while (System.currentTimeMillis() < untilMs && kotlinx.coroutines.currentCoroutineContext().isActive) {
            val pkt = DatagramPacket(buf, buf.size)
            try { sock.receive(pkt); runCatching { onPacket(pkt) } } catch (_: SocketTimeoutException) { }
        }
    }

    private suspend fun mdns(network: Network) = runCatching {
        openMulticast(network, 400).use { s ->
            val q = Mdns.query(Mdns.SERVICE_TYPES)
            val to = InetSocketAddress(InetAddress.getByName(Mdns.GROUP), Mdns.PORT)
            val end = System.currentTimeMillis() + 4200
            s.send(DatagramPacket(q, q.size, to))
            scope.launch { delay(1200); runCatching { s.send(DatagramPacket(q, q.size, to)) } }
            listen(s, end) { pkt ->
                val info = Mdns.parse(pkt.data.copyOf(pkt.length)) ?: return@listen
                val ip = pkt.address.hostAddress ?: return@listen
                put(ip, NetEvidence(ip, mdnsTypes = info.serviceTypes, names = info.instanceNames + info.hostNames, txt = info.txt))
            }
        }
    }

    private suspend fun ssdp(network: Network) = runCatching {
        val locations = ConcurrentHashMap<String, String>()
        openMulticast(network, 400).use { s ->
            val to = InetSocketAddress(InetAddress.getByName(Ssdp.GROUP), Ssdp.PORT)
            s.send(DatagramPacket(Ssdp.SEARCH, Ssdp.SEARCH.size, to))
            scope.launch { delay(1000); runCatching { s.send(DatagramPacket(Ssdp.SEARCH, Ssdp.SEARCH.size, to)) } }
            listen(s, System.currentTimeMillis() + 3500) { pkt ->
                val ip = pkt.address.hostAddress ?: return@listen
                val h = Ssdp.headers(String(pkt.data, 0, pkt.length, Charsets.UTF_8))
                h["LOCATION"]?.let { locations.putIfAbsent(ip, it) }
                put(ip, NetEvidence(ip, ssdpServer = h["SERVER"]))
            }
        }
        // Read each device's description (name, maker, model).
        coroutineScope {
            locations.entries.take(40).map { (ip, loc) ->
                async {
                    val u = runCatching { java.net.URI(loc) }.getOrNull() ?: return@async
                    if (u.host != ip) return@async // only talk to the device that answered
                    val resp = httpGet(network, ip, if (u.port > 0) u.port else 80, (u.rawPath ?: "/").ifEmpty { "/" }) ?: return@async
                    put(ip, NetEvidence(ip, upnp = Ssdp.parseDescription(resp)))
                }
            }.awaitAll()
        }
    }

    private suspend fun wsDiscovery(network: Network) = runCatching {
        openMulticast(network, 400).use { s ->
            val probe = WsDiscovery.probe(UUID.randomUUID().toString())
            val to = InetSocketAddress(InetAddress.getByName(WsDiscovery.GROUP), WsDiscovery.PORT)
            s.send(DatagramPacket(probe, probe.size, to))
            scope.launch { delay(1100); runCatching { s.send(DatagramPacket(probe, probe.size, to)) } }
            listen(s, System.currentTimeMillis() + 3500) { pkt ->
                val ip = pkt.address.hostAddress ?: return@listen
                val m = WsDiscovery.parse(String(pkt.data, 0, pkt.length, Charsets.UTF_8)) ?: return@listen
                put(ip, NetEvidence(ip, onvif = m))
            }
        }
    }

    // ---------------- Port probing ----------------

    private enum class Conn { OPEN, REFUSED, NONE }

    private fun connect(network: Network, ip: String, port: Int, timeout: Int): Conn = try {
        network.socketFactory.createSocket().use { it.connect(InetSocketAddress(ip, port), timeout) }
        Conn.OPEN
    } catch (e: ConnectException) {
        if (e.message?.contains("refused", ignoreCase = true) == true) Conn.REFUSED else Conn.NONE
    } catch (_: Exception) { Conn.NONE }

    private fun hosts(info: NetInfo): List<String> {
        val parts = info.ip.split('.').map { it.toInt() }
        val ipInt = (parts[0] shl 24) or (parts[1] shl 16) or (parts[2] shl 8) or parts[3]
        val prefix = info.prefix.coerceIn(24, 30) // never sweep more than 254 addresses
        val mask = (-1) shl (32 - prefix)
        val base = ipInt and mask
        val count = (1 shl (32 - prefix)) - 2
        return (1..count).map { base + it }.map { "${(it ushr 24) and 255}.${(it ushr 16) and 255}.${(it ushr 8) and 255}.${it and 255}" }
            .filter { it != info.ip }
    }

    private suspend fun probe(info: NetInfo) {
        val all = hosts(info)
        val sem = Semaphore(64)
        var done = 0
        val alive = ConcurrentHashMap.newKeySet<String>().apply { addAll(evidence.keys.filter { it != info.ip }) }
        coroutineScope {
            all.map { ip ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        if (ip !in alive) {
                            for (port in PortInfo.ALIVE_PORTS) {
                                when (connect(info.network, ip, port, 280)) {
                                    Conn.OPEN -> { alive += ip; put(ip, NetEvidence(ip, openPorts = setOf(port))); break }
                                    Conn.REFUSED -> { alive += ip; put(ip, NetEvidence(ip)); break }
                                    Conn.NONE -> {}
                                }
                            }
                        }
                    }
                    synchronized(this@NetScanner) { done++; _progress.value = 0.25f + 0.35f * done / all.size }
                }
            }.awaitAll()
        }
        val targets = alive.toList()
        var d2 = 0
        coroutineScope {
            targets.map { ip ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        val open = PortInfo.CAMERA_PORTS.filter { connect(info.network, ip, it, 450) == Conn.OPEN }.toSet()
                        if (open.isNotEmpty()) put(ip, NetEvidence(ip, openPorts = open))
                    }
                    synchronized(this@NetScanner) { d2++; _progress.value = 0.6f + 0.25f * d2 / targets.size.coerceAtLeast(1) }
                }
            }.awaitAll()
        }
    }

    // ---------------- Fingerprinting ----------------

    private suspend fun fingerprint(network: Network) = coroutineScope {
        val list = evidence.values.toList()
        list.map { e ->
            async(Dispatchers.IO) {
                listOf(554, 8554).firstOrNull { it in e.openPorts }?.let { port ->
                    rtspOptions(network, e.ip, port)?.let { srv -> put(e.ip, NetEvidence(e.ip, rtspAnswered = true, rtspServer = srv.ifEmpty { null })) }
                }
                listOf(80, 8080, 81, 88).firstOrNull { it in e.openPorts }?.let { port ->
                    httpGet(network, e.ip, port, "/")?.let { r ->
                        put(e.ip, NetEvidence(e.ip, httpServer = HttpBanner.server(r) ?: HttpBanner.realm(r), httpTitle = HttpBanner.title(r)))
                    }
                }
            }
        }.awaitAll()
        _progress.value = 0.97f
    }

    private fun readSome(ins: InputStream, max: Int): String {
        val buf = ByteArray(max); var n = 0
        try {
            while (n < max) { val r = ins.read(buf, n, max - n); if (r <= 0) break; n += r }
        } catch (_: Exception) { }
        return String(buf, 0, n, Charsets.ISO_8859_1)
    }

    /** Returns the RTSP server name ("" if none given) when the device speaks RTSP, else null. */
    private fun rtspOptions(network: Network, ip: String, port: Int): String? = runCatching {
        network.socketFactory.createSocket().use { s ->
            s.connect(InetSocketAddress(ip, port), 800); s.soTimeout = 1200
            s.getOutputStream().write("OPTIONS rtsp://$ip:$port/ RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: SpyFind\r\n\r\n".toByteArray())
            val r = readSome(s.getInputStream(), 2048)
            if (r.startsWith("RTSP/1.0")) HttpBanner.server(r) ?: "" else null
        }
    }.getOrNull()

    /** Plain HTTP GET over a raw socket on the local network only. */
    private fun httpGet(network: Network, ip: String, port: Int, path: String): String? = runCatching {
        network.socketFactory.createSocket().use { s: Socket ->
            s.connect(InetSocketAddress(ip, port), 800); s.soTimeout = 1500
            s.getOutputStream().write("GET $path HTTP/1.0\r\nHost: $ip:$port\r\nUser-Agent: SpyFind\r\nConnection: close\r\n\r\n".toByteArray())
            readSome(s.getInputStream(), 24_000).takeIf { it.startsWith("HTTP/") }
        }
    }.getOrNull()

    // ---------------- Nearby camera hotspots ----------------

    private suspend fun scanHotspots(ctx: Context, wm: WifiManager) {
        val fresh = MutableStateFlow(false)
        val rx = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { fresh.value = true } }
        runCatching { ContextCompat.registerReceiver(ctx, rx, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED) }
        try {
            @Suppress("DEPRECATION")
            val started = runCatching { wm.startScan() }.getOrDefault(false)
            if (started) withTimeoutOrNull(7000) { while (!fresh.value) delay(200) }
            val results = runCatching { wm.scanResults }.getOrNull().orEmpty()
            _hotspots.value = results.mapNotNull { r ->
                @Suppress("DEPRECATION") val ssid = r.SSID ?: ""
                Hotspots.classify(ssid)?.let { HotspotFound(ssid, r.BSSID ?: "", r.level, it) }
            }.distinctBy { it.bssid }.sortedByDescending { it.rssi }
        } finally {
            runCatching { ctx.unregisterReceiver(rx) }
        }
    }
}
