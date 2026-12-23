// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.spyfind.ble.ScanPhase
import uk.jj.spyfind.core.Kind
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.data.SavedDevice
import uk.jj.spyfind.data.TrustedDevice
import uk.jj.spyfind.net.HotspotFound
import uk.jj.spyfind.net.NetDevice
import uk.jj.spyfind.net.NetScanner
import uk.jj.spyfind.net.PortInfo
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.Pill
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.RiskBadge
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.StatLine
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.kindIcon
import uk.jj.spyfind.ui.theme.SF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private fun NetDevice.risk(trusted: Map<String, TrustedDevice>) = if (NetScanner.isTrusted(this, trusted)) Risk.NONE else cls.risk

@Composable
fun WifiScanScreen(autoStart: Boolean, onBack: (() -> Unit)?, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val phase by NetScanner.phase.collectAsState()
    val devices by NetScanner.devices.collectAsState()
    val hotspots by NetScanner.hotspots.collectAsState()
    val progress by NetScanner.progress.collectAsState()
    val stage by NetScanner.stage.collectAsState()
    val info by NetScanner.info.collectAsState()
    val trusted by Db.get(ctx).trusted.collectAsState()
    val dbChanges by Db.get(ctx).changes.collectAsState()
    val outcome by NetScanner.outcome.collectAsState()
    val blocker = wifiBlocker()
    var autoDone by rememberSaveable { mutableStateOf(false) }

    fun start() { if (!NetScanner.start(ctx)) Toast.makeText(ctx, "Connect to Wi-Fi first.", Toast.LENGTH_SHORT).show() }
    LaunchedEffect(blocker) { if (autoStart && !autoDone && blocker == null && phase != ScanPhase.SCANNING) { autoDone = true; start() } }

    val sorted = remember(devices, trusted, dbChanges) {
        devices.values.filter { !it.ev.isSelf }.sortedWith(compareByDescending<NetDevice> { it.risk(trusted).rank }.thenBy { it.cls.kind.ordinal })
    }
    val flagged = sorted.filter { it.risk(trusted).rank >= Risk.MEDIUM.rank }
    val rest = sorted.filter { it.risk(trusted).rank < Risk.MEDIUM.rank }

    // Completed scans are saved by the scanner itself, even if this screen was left.

    Column(Modifier.fillMaxSize()) {
        TopBar("Wi-Fi camera scan", onBack) {
            IconButton(onClick = { nav("help/wifi") }) { Icon(Icons.AutoMirrored.Rounded.HelpOutline, "Help", tint = p.muted) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    NetworkOrbit(Modifier.size(270.dp), sorted.map { if (it.risk(trusted) == Risk.NONE) p.accent else p.risk(it.risk(trusted)) },
                        phase == ScanPhase.SCANNING)
                }
            }
            item {
                info?.let { i ->
                    Text((i.ssid ?: "Wi-Fi network") + " · " + i.ip.substringBeforeLast('.') + ".x", style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp))
                }
                when {
                    blocker != null && phase == ScanPhase.IDLE -> BlockerCard(blocker) {}
                    phase == ScanPhase.SCANNING -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Scanning the network...", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(stage, style = MaterialTheme.typography.bodyMedium, color = p.muted)
                        Text("${sorted.size} devices found" + (if (flagged.isNotEmpty()) " · ${flagged.size} to check" else ""),
                            style = MaterialTheme.typography.bodySmall, color = if (flagged.isNotEmpty()) p.warn else p.muted)
                        Spacer(Modifier.height(14.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                            color = p.accent, trackColor = p.surfaceHi, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                        Spacer(Modifier.height(16.dp))
                        GhostButton("Stop", Modifier.fillMaxWidth(), Icons.Rounded.Stop) { NetScanner.cancel() }
                    }
                    phase == ScanPhase.DONE -> {
                        val bad = flagged.size + hotspots.count { it.verdict.risk.rank >= 2 }
                        val complete = outcome == uk.jj.spyfind.ble.ScanOutcome.COMPLETE
                        val clean = complete && bad == 0
                        SfCard(Modifier.fillMaxWidth(), highlight = if (clean) p.ok else p.warn) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconTile(if (clean) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber, if (clean) p.ok else p.warn, 52.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(if (complete) "Network checked" else "Scan stopped early", style = MaterialTheme.typography.titleLarge)
                                    Text(if (bad == 1) "1 thing needs a look" else if (bad > 1) "$bad things need a look"
                                        else if (complete) "No cameras found on this network" else "Not a full check – this isn't an all-clear",
                                        style = MaterialTheme.typography.bodyMedium, color = if (clean) p.ok else p.warn)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(if (!complete) "Only what was found before it stopped is listed, and this result isn't saved to History. Scan again for a full check."
                                else if (bad > 0) "Each one is listed below with the reason it was flagged."
                                else "${sorted.size} devices checked. A camera that records to a memory card without Wi-Fi won't show here – use the lens and infrared finders too.",
                                style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(14.dp))
                            GhostButton("Scan again", Modifier.fillMaxWidth(), Icons.Rounded.Refresh) { start() }
                        }
                    }
                    else -> Column {
                        Text("Finds cameras streaming over the Wi-Fi you're connected to, and camera setup hotspots nearby. Only checks this network – nothing is sent anywhere else.",
                            style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton("Scan this network", Modifier.fillMaxWidth(), Icons.Rounded.Wifi) { start() }
                        Spacer(Modifier.height(8.dp))
                        Text("Only scan networks you're allowed to use.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            val badHs = hotspots.filter { it.verdict.risk.rank >= 2 }
            if (flagged.isNotEmpty() || badHs.isNotEmpty()) {
                item { SectionLabel("Needs a look (${flagged.size + badHs.size})") }
                items(badHs, key = { "h" + it.bssid }) { HotspotRow(it) }
                items(flagged, key = { "f" + it.ev.ip }) { d -> NetRow(d, trusted) { nav("netdevice/${d.ev.ip}") } }
            }
            if (rest.isNotEmpty()) {
                item { SectionLabel("Everything else (${rest.size})") }
                items(rest, key = { "r" + it.ev.ip }) { d -> NetRow(d, trusted) { nav("netdevice/${d.ev.ip}") } }
            }
        }
    }
}

@Composable
private fun NetRow(d: NetDevice, trusted: Map<String, TrustedDevice>, onClick: () -> Unit) {
    val p = SF.c
    val r = d.risk(trusted)
    val isTrusted = NetScanner.isTrusted(d, trusted)
    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = onClick, padding = 14.dp, highlight = if (!isTrusted && r.rank >= 2) p.risk(r) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(kindIcon(d.cls.kind), if (isTrusted) p.ok else if (r == Risk.NONE) p.accent else p.risk(r), 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.cls.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${d.cls.kind.label} · ${d.ev.ip}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            RiskBadge(r, isTrusted)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.faint)
        }
    }
}

@Composable
private fun HotspotRow(h: HotspotFound) {
    val p = SF.c
    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), padding = 14.dp, highlight = p.risk(h.verdict.risk)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.WifiTethering, p.risk(h.verdict.risk), 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(h.ssid, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Camera hotspot · ${h.rssi} dBm", style = MaterialTheme.typography.bodySmall)
            }
            RiskBadge(h.verdict.risk)
        }
        Spacer(Modifier.height(8.dp))
        Text(h.verdict.reason + " The stronger the signal, the closer it is.", style = MaterialTheme.typography.bodySmall)
    }
}

/** Router in the middle with each device on an orbit; pulses travel out while scanning. */
@Composable
fun NetworkOrbit(modifier: Modifier, nodes: List<Color>, active: Boolean) {
    val p = SF.c
    val t = rememberInfiniteTransition(label = "orbit")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "spin")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "pulse")
    Canvas(modifier) {
        val r = min(size.width, size.height) / 2f
        val c = center
        drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.14f), Color.Transparent), c, r), r, c)
        val rings = listOf(0.5f, 0.78f)
        rings.forEach { drawCircle(p.accent.copy(alpha = 0.16f), r * it, c, style = Stroke(1.2f)) }
        rotate(if (active) spin else 0f, c) {
            drawCircle(p.accent.copy(alpha = if (active) 0.5f else 0.2f), r * 0.95f, c,
                style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 14f))))
        }
        val shown = nodes.take(28)
        shown.forEachIndexed { i, col ->
            val ring = if (i % 2 == 0) rings[1] else rings[0]
            val perRing = ((shown.size + 1) / 2).coerceAtLeast(1)
            val a = (i / 2) * (2 * PI / perRing) + (if (i % 2 == 0) 0.0 else PI / perRing) - PI / 2 + (spin * PI / 1800.0)
            val pos = Offset(c.x + cos(a).toFloat() * r * ring, c.y + sin(a).toFloat() * r * ring)
            drawLine(col.copy(alpha = 0.22f), c, pos, 1.5f)
            if (active) {
                val f = (pulse + i * 0.13f) % 1f
                drawCircle(col.copy(alpha = 0.8f * (1f - f)), 3.5f, Offset(c.x + (pos.x - c.x) * f, c.y + (pos.y - c.y) * f))
            }
            drawCircle(col.copy(alpha = 0.25f), 14f, pos)
            drawCircle(col, 7f, pos)
        }
        drawCircle(p.accent.copy(alpha = 0.25f), r * 0.16f, c)
        drawCircle(Brush.linearGradient(listOf(p.accent, p.accent2), Offset(c.x - 30, c.y - 30), Offset(c.x + 30, c.y + 30)), r * 0.1f, c)
    }
}

@Composable
fun NetDeviceScreen(ip: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val devices by NetScanner.devices.collectAsState()
    val trusted by Db.get(ctx).trusted.collectAsState()
    Db.get(ctx).changes.collectAsState().value // refresh when a session-only trust changes
    val d = devices[ip]
    Column(Modifier.fillMaxSize()) {
        TopBar("Network device", onBack)
        if (d == null) { Text("This device is no longer in the list. Scan again.", modifier = Modifier.padding(24.dp), color = p.muted); return@Column }
        val isTrusted = NetScanner.isTrusted(d, trusted)
        val r = d.risk(trusted)
        val tint = if (isTrusted) p.ok else if (r == Risk.NONE) p.accent else p.risk(r)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                IconTile(kindIcon(d.cls.kind), tint, 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.cls.title, style = MaterialTheme.typography.headlineSmall)
                    Text(listOfNotNull(d.cls.kind.label, d.cls.brand).distinct().joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    RiskBadge(r, isTrusted)
                }
            }
            SectionLabel("Why")
            SfCard(Modifier.fillMaxWidth(), highlight = if (!isTrusted && r.rank >= 2) tint else null) {
                d.cls.reasons.forEach {
                    Row(Modifier.padding(vertical = 4.dp)) { Text("•", color = tint, modifier = Modifier.width(16.dp)); Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            SectionLabel("What it told us")
            SfCard(Modifier.fillMaxWidth()) {
                StatLine("IP address", d.ev.ip)
                d.ev.upnp?.manufacturer?.let { StatLine("Maker", it) }
                d.ev.upnp?.modelName?.let { StatLine("Model", it) }
                d.ev.onvif?.hardware?.let { StatLine("Hardware", it) }
                d.ev.httpServer?.let { StatLine("Web server", it.take(40)) }
                d.ev.rtspServer?.let { StatLine("Stream server", it.take(40)) }
                if (d.ev.mdnsTypes.isNotEmpty()) StatLine("Services", d.ev.mdnsTypes.joinToString(", ") { it.removeSuffix("._tcp.local").removeSuffix("._udp.local").trimStart('_') }.take(60))
                if (d.ev.openPorts.isEmpty()) StatLine("Open ports", "None of the camera ports")
            }
            if (d.ev.openPorts.isNotEmpty()) {
                SectionLabel("Open ports")
                SfCard(Modifier.fillMaxWidth()) {
                    d.ev.openPorts.sorted().forEach { port ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Pill("$port", if (port in setOf(554, 8554, 34567, 37777, 8899)) p.danger else p.accent)
                            Spacer(Modifier.width(12.dp))
                            Text(PortInfo.meaning(port), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (d.cls.kind == Kind.CAMERA) {
                SectionLabel("What to do")
                SfCard(Modifier.fillMaxWidth()) {
                    listOf(
                        "Look around the room for it with the lens and infrared finders.",
                        "In an Airbnb or Vrbo, indoor cameras are banned outright – report it to the platform. A hotel room should never have one.",
                        "If you find one somewhere private, photograph it, don't tamper with it, and report it to the host platform and the police (101, or 999 in an emergency)."
                    ).forEachIndexed { i, s ->
                        Row(Modifier.padding(vertical = 5.dp)) {
                            Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = p.accent, modifier = Modifier.width(22.dp))
                            Text(s, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            if (isTrusted) GhostButton("Remove from trusted", Modifier.fillMaxWidth(), Icons.Rounded.RemoveModerator, p.muted) { NetScanner.untrust(ctx, d) }
            else GhostButton("It's mine – trust it", Modifier.fillMaxWidth(), Icons.Rounded.VerifiedUser, p.ok) {
                val saved = NetScanner.trust(ctx, d)
                Toast.makeText(ctx, if (saved) "Trusted – this device won't be flagged again on this network."
                    else "Trusted until SpyFind closes. Android didn't say which network this is, so the trust isn't kept.", Toast.LENGTH_LONG).show()
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
