// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.spyfind.ble.Radar
import uk.jj.spyfind.ble.ScanPhase
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Saver
import uk.jj.spyfind.net.NetScanner
import uk.jj.spyfind.ui.components.Blip
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.RadarScope
import uk.jj.spyfind.ui.components.RiskBadge
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.kindIcon
import uk.jj.spyfind.ui.theme.SF
import kotlin.math.ln

private data class Finding(val title: String, val sub: String, val risk: Risk, val kind: uk.jj.spyfind.core.Kind, val route: String?)

/** Full Sweep: Bluetooth and the Wi-Fi network at the same time, with one combined answer. */
@Composable
fun SweepScreen(onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val btPhase by Radar.phase.collectAsState()
    val btProg by Radar.progress.collectAsState()
    val bt by Radar.devices.collectAsState()
    val netPhase by NetScanner.phase.collectAsState()
    val netProg by NetScanner.progress.collectAsState()
    val net by NetScanner.devices.collectAsState()
    val hs by NetScanner.hotspots.collectAsState()
    val trusted by Db.get(ctx).trusted.collectAsState()
    val dbChanges by Db.get(ctx).changes.collectAsState()
    val btOutcome by Radar.outcome.collectAsState()
    val netOutcome by NetScanner.outcome.collectAsState()
    val btError by Radar.error.collectAsState()
    val blocker = scanBlocker()
    var started by rememberSaveable { mutableStateOf(false) }
    var wifiIncluded by rememberSaveable { mutableStateOf(false) }

    fun start() {
        // Both parts share one group, so Home reports the whole sweep, not whichever part finished last.
        val group = Saver.newGroup()
        Radar.startSweep(ctx, group = group)
        wifiIncluded = NetScanner.start(ctx, group)
        started = true
    }
    LaunchedEffect(blocker) { if (!started && blocker == null) start() }
    // Finished parts are saved by the scanners themselves, even if this screen is closed.

    val scanning = btPhase == ScanPhase.SCANNING || (wifiIncluded && netPhase == ScanPhase.SCANNING)
    val progress = if (wifiIncluded) (btProg + netProg) / 2f else btProg
    val findings = remember(bt, net, hs, trusted, wifiIncluded, dbChanges) {
        val b = bt.values.filter { it.risk(trusted).rank >= Risk.MEDIUM.rank }.map {
            Finding(it.cls.title, "Bluetooth · ${it.cls.kind.label}", it.risk(trusted), it.cls.kind, "device/${it.address}")
        }
        // Wi-Fi results only count when this sweep actually checked the network.
        val n = if (!wifiIncluded) emptyList() else net.values.filter { !it.ev.isSelf && !NetScanner.isTrusted(it, trusted) && it.cls.risk.rank >= Risk.MEDIUM.rank }.map {
            Finding(it.cls.title, "Wi-Fi network · ${it.ev.ip}", it.cls.risk, it.cls.kind, "netdevice/${it.ev.ip}")
        }
        val h = if (!wifiIncluded) emptyList() else hs.filter { it.verdict.risk.rank >= 2 }.map { Finding(it.ssid, "Camera hotspot · ${it.rssi} dBm", it.verdict.risk, uk.jj.spyfind.core.Kind.CAMERA, "wifi") }
        (h + n + b).sortedByDescending { it.risk.rank }
    }
    // A clean result is only given when every check in this sweep ran to the end.
    val complete = btOutcome == uk.jj.spyfind.ble.ScanOutcome.COMPLETE && (!wifiIncluded || netOutcome == uk.jj.spyfind.ble.ScanOutcome.COMPLETE)
    val stopped = btOutcome == uk.jj.spyfind.ble.ScanOutcome.CANCELLED || (wifiIncluded && netOutcome == uk.jj.spyfind.ble.ScanOutcome.CANCELLED)

    Column(Modifier.fillMaxSize()) {
        TopBar("Full Sweep", onBack)
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    val blips = bt.values.take(30).map {
                        val ang = ((it.address.hashCode().toLong() and 0xffff) % 360).toFloat()
                        val rad = (0.18f + 0.8f * (ln(it.metres.coerceIn(0.3, 30.0) / 0.3) / ln(100.0)).toFloat()).coerceIn(0.15f, 0.96f)
                        val r = it.risk(trusted)
                        Blip(ang, rad, if (r == Risk.NONE) p.accent else p.risk(r), if (r.rank >= 2) 1.5f else 0.9f)
                    } + (if (wifiIncluded) net.values else emptyList()).filter { !it.ev.isSelf }.take(20).mapIndexed { i, d ->
                        Blip((i * 47f + 13f) % 360f, 0.88f, if (d.cls.risk == Risk.NONE) p.accent2 else p.risk(d.cls.risk), if (d.cls.risk.rank >= 2) 1.5f else 0.7f)
                    }
                    RadarScope(Modifier.size(260.dp), blips, active = scanning)
                }
            }
            item {
                when {
                    blocker != null && !started -> BlockerCard(blocker) {}
                    scanning -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Sweeping the room...", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(10.dp))
                        Channel(Icons.Rounded.Bluetooth, "Bluetooth", "${bt.size} heard", btProg, btPhase == ScanPhase.SCANNING)
                        Channel(Icons.Rounded.Wifi, "Wi-Fi network", if (wifiIncluded) "${net.size} devices" else "Not on Wi-Fi – skipped", if (wifiIncluded) netProg else 0f, wifiIncluded && netPhase == ScanPhase.SCANNING)
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                            color = p.accent, trackColor = p.surfaceHi, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                        Spacer(Modifier.height(14.dp))
                        GhostButton("Stop", Modifier.fillMaxWidth(), Icons.Rounded.Stop) { Radar.cancelSweep(); NetScanner.cancel() }
                    }
                    started -> {
                        val bad = findings.size
                        val clean = complete && bad == 0
                        SfCard(Modifier.fillMaxWidth(), highlight = if (clean) p.ok else p.warn) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconTile(if (clean) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber, if (clean) p.ok else p.warn, 52.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(when { complete -> "Sweep complete"; stopped -> "Sweep stopped early"; else -> "Sweep incomplete" }, style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        when {
                                            bad == 1 -> "1 thing needs a look"
                                            bad > 1 -> "$bad things need a look"
                                            complete -> "Nothing suspicious found"
                                            else -> "Not every check finished – this isn't an all-clear"
                                        },
                                        style = MaterialTheme.typography.bodyMedium, color = if (clean) p.ok else p.warn)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            if (!complete) {
                                Text(
                                    buildString {
                                        if (btOutcome != uk.jj.spyfind.ble.ScanOutcome.COMPLETE) append(
                                            if (btOutcome == uk.jj.spyfind.ble.ScanOutcome.FAILED) "The Bluetooth check couldn't listen properly. " else "The Bluetooth check didn't finish. ")
                                        if (wifiIncluded && netOutcome != uk.jj.spyfind.ble.ScanOutcome.COMPLETE) append("The Wi-Fi check didn't finish. ")
                                        append("Results so far are shown below, but they aren't saved to History. Run the sweep again for a full check.")
                                    },
                                    style = MaterialTheme.typography.bodySmall, color = p.warn
                                )
                                btError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = p.danger, modifier = Modifier.padding(top = 6.dp)) }
                                Spacer(Modifier.height(8.dp))
                            }
                            Text("${bt.size} Bluetooth devices" + (if (wifiIncluded) " and ${(net.size - 1).coerceAtLeast(0)} network devices" else "") + (if (complete) " checked." else " heard so far.") +
                                (if (!wifiIncluded) " Not on Wi-Fi, so the network wasn't checked – join the Wi-Fi to check it too." else ""), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(14.dp))
                            GhostButton("Sweep again", Modifier.fillMaxWidth(), Icons.Rounded.Refresh) { start() }
                        }
                    }
                }
            }
            if (findings.isNotEmpty() && !scanning) {
                item { SectionLabel("Needs a look (${findings.size})") }
                items(findings) { f ->
                    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = f.route?.let { r -> { nav(r) } }, padding = 14.dp, highlight = p.risk(f.risk)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(kindIcon(f.kind), p.risk(f.risk), 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(f.sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            RiskBadge(f.risk)
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.faint)
                        }
                    }
                }
            }
            if (started && !scanning) {
                item {
                    SectionLabel("Full results")
                    Row(Modifier.fillMaxWidth()) {
                        GhostButton("Bluetooth", Modifier.weight(1f), Icons.Rounded.Bluetooth) { nav("scan") }
                        Spacer(Modifier.width(10.dp))
                        GhostButton("Wi-Fi", Modifier.weight(1f), Icons.Rounded.Wifi) { nav("wifi") }
                    }
                    SectionLabel("Finish with a look around")
                    Text("Some cameras record silently to a memory card, so no scan can hear them. These finish the job:",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                    NextStep(Icons.Rounded.Visibility, "Lens finder", "Spot glinting lenses with the torch") { nav("camera/lens") }
                    NextStep(Icons.Rounded.Flare, "Infrared finder", "See night-vision lights in the dark") { nav("camera/ir") }
                    NextStep(Icons.Rounded.MeetingRoom, "Room Sweep checklist", "Check every usual hiding place") { nav("rooms") }
                }
            }
        }
    }
}

@Composable
private fun Channel(icon: ImageVector, title: String, sub: String, progress: Float, active: Boolean) {
    val p = SF.c
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (active) p.accent else p.muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(sub, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(10.dp))
        Text(if (progress >= 1f) "Done" else "${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = if (progress >= 1f) p.ok else p.accent)
    }
}

@Composable
fun NextStep(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    val p = SF.c
    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, p.accent, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(sub, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.faint)
        }
    }
}

