// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.spyfind.ble.Radar
import uk.jj.spyfind.ble.ScanPhase
import uk.jj.spyfind.ble.SeenDevice
import uk.jj.spyfind.core.Distance
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.data.SavedDevice
import uk.jj.spyfind.data.TrustedDevice
import uk.jj.spyfind.ui.components.Blip
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.RadarScope
import uk.jj.spyfind.ui.components.RiskBadge
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.Segmented
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.kindIcon
import uk.jj.spyfind.ui.theme.SF
import kotlin.math.ln

/** Orders devices so the ones that need attention come first. */
fun sortDevices(list: Collection<SeenDevice>, trusted: Map<String, TrustedDevice>): List<SeenDevice> =
    list.sortedWith(compareByDescending<SeenDevice> { it.risk(trusted).rank }.thenByDescending { it.smoothed })

@Composable
fun ScanScreen(autoStart: Boolean, trackersOnlyArg: Boolean, onBack: (() -> Unit)?, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val phase by Radar.phase.collectAsState()
    val devices by Radar.devices.collectAsState()
    val progress by Radar.progress.collectAsState()
    val error by Radar.error.collectAsState()
    val outcome by Radar.outcome.collectAsState()
    val ranAsTrackers by Radar.mode.collectAsState()
    val trusted by Db.get(ctx).trusted.collectAsState()
    var trackersOnly by rememberSaveable { mutableStateOf(trackersOnlyArg) }
    var autoDone by rememberSaveable { mutableStateOf(false) }
    val blocker = scanBlocker()

    fun start() { Radar.startSweep(ctx, trackersOnly) }
    // The title and result describe the mode the scan actually ran in, not the next selection.
    val shownTrackers = if (phase == ScanPhase.IDLE) trackersOnly else ranAsTrackers

    LaunchedEffect(blocker) {
        if (autoStart && !autoDone && blocker == null && phase != ScanPhase.SCANNING) { autoDone = true; start() }
    }
    // Completed sweeps are saved by the scanner itself, even if this screen was left.

    val sorted = remember(devices, trusted) { sortDevices(devices.values, trusted) }
    val flagged = sorted.filter { it.risk(trusted).rank >= Risk.MEDIUM.rank }
    val rest = sorted.filter { it.risk(trusted).rank < Risk.MEDIUM.rank }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (shownTrackers) "Tracker check" else "Bluetooth scan", onBack) {
            IconButton(onClick = { nav("help/bluetooth") }) { Icon(Icons.AutoMirrored.Rounded.HelpOutline, "Help", tint = p.muted) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    val blips = sorted.take(40).map {
                        val ang = ((it.address.hashCode().toLong() and 0xffff) % 360).toFloat()
                        val rad = (0.18f + 0.8f * (ln(it.metres.coerceIn(0.3, 30.0) / 0.3) / ln(100.0)).toFloat()).coerceIn(0.15f, 0.96f)
                        val r = it.risk(trusted)
                        Blip(ang, rad, if (r == Risk.NONE) p.accent else p.risk(r), if (r.rank >= 2) 1.5f else 0.9f)
                    }
                    RadarScope(Modifier.size(270.dp), blips, active = phase == ScanPhase.SCANNING)
                    if (phase != ScanPhase.SCANNING && sorted.isEmpty()) {
                        Icon(Icons.Rounded.Radar, null, tint = p.accent.copy(alpha = 0.5f), modifier = Modifier.size(40.dp))
                    }
                }
            }
            item {
                when {
                    blocker != null -> BlockerCard(blocker) {}
                    phase == ScanPhase.SCANNING -> ScanningPanel(progress, sorted.size, flagged.size) { Radar.cancelSweep() }
                    phase == ScanPhase.DONE -> Summary(sorted.size, flagged.size, ranAsTrackers, outcome, trackersOnly, { trackersOnly = it }) { start() }
                    else -> IdlePanel(trackersOnly, { trackersOnly = it }) { start() }
                }
                error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = p.danger)
                }
            }
            if (flagged.isNotEmpty()) {
                item { SectionLabel("Needs a look (${flagged.size})") }
                items(flagged, key = { "f" + it.address }) { d -> DeviceRow(d, trusted) { nav("device/${d.address}") } }
            }
            if (rest.isNotEmpty()) {
                item { SectionLabel("Everything else (${rest.size})") }
                items(rest, key = { "r" + it.address }) { d -> DeviceRow(d, trusted) { nav("device/${d.address}") } }
            }
        }
    }
}

@Composable
private fun IdlePanel(trackersOnly: Boolean, setTrackers: (Boolean) -> Unit, onStart: () -> Unit) {
    val p = SF.c
    Column {
        Text("Listen for every Bluetooth device around you – hidden cameras, item trackers and anything that won't say what it is.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Segmented(listOf("All devices", "Trackers only"), if (trackersOnly) 1 else 0) { setTrackers(it == 1) }
        Spacer(Modifier.height(14.dp))
        PrimaryButton("Start scan", Modifier.fillMaxWidth(), Icons.Rounded.Radar, onClick = onStart)
    }
}

@Composable
private fun ScanningPanel(progress: Float, total: Int, flagged: Int, onStop: () -> Unit) {
    val p = SF.c
    val secs = ((1f - progress) * Radar.SWEEP_MS / 1000f).toInt() + 1
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text("Scanning Bluetooth devices...", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text("$total heard" + (if (flagged > 0) " · $flagged to check" else "") + " · ${secs}s left",
            style = MaterialTheme.typography.bodyMedium, color = if (flagged > 0) p.warn else p.muted)
        Spacer(Modifier.height(14.dp))
        LinearProgressIndicator(
            progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
            color = p.accent, trackColor = p.surfaceHi, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {}
        )
        Spacer(Modifier.height(16.dp))
        GhostButton("Stop", Modifier.fillMaxWidth(), Icons.Rounded.Stop, onClick = onStop)
    }
}

@Composable
private fun Summary(total: Int, flagged: Int, trackers: Boolean, outcome: uk.jj.spyfind.ble.ScanOutcome, nextTrackers: Boolean, setNext: (Boolean) -> Unit, onAgain: () -> Unit) {
    val p = SF.c
    val pop = remember { Animatable(0.8f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) }
    val bad = flagged > 0
    val complete = outcome == uk.jj.spyfind.ble.ScanOutcome.COMPLETE
    val clean = complete && !bad
    SfCard(Modifier.fillMaxWidth().graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = ((pop.value - 0.8f) * 5f).coerceIn(0f, 1f) },
        highlight = if (clean) p.ok else p.warn) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(if (clean) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber, if (clean) p.ok else p.warn, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(when (outcome) {
                    uk.jj.spyfind.ble.ScanOutcome.CANCELLED -> "Scan stopped early"
                    uk.jj.spyfind.ble.ScanOutcome.FAILED -> "Scan didn't run properly"
                    else -> "Scan complete"
                }, style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        bad && flagged == 1 -> "1 device needs a look"
                        bad -> "$flagged devices need a look"
                        !complete -> "Not a full check – this isn't an all-clear"
                        trackers && total == 0 -> "No trackers nearby"
                        else -> "Nothing suspicious found"
                    },
                    style = MaterialTheme.typography.bodyMedium, color = if (clean) p.ok else p.warn
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                !complete -> "Only the devices heard before it ended are listed, and this result isn't saved to History. Scan again for a full check."
                bad -> "Each one is listed below with the reason it was flagged. Tap it to find it with the hot/cold finder."
                else -> "$total device${if (total == 1) "" else "s"} heard, none of them cameras or unknown trackers. Bluetooth can't hear every camera – run the Wi-Fi scan and the lens finder too."
            },
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(14.dp))
        // The mode can be changed here too, without going back to the start.
        Segmented(listOf("All devices", "Trackers only"), if (nextTrackers) 1 else 0) { setNext(it == 1) }
        Spacer(Modifier.height(10.dp))
        GhostButton(if (nextTrackers == trackers) "Scan again" else if (nextTrackers) "Check for trackers" else "Scan all devices", Modifier.fillMaxWidth(), Icons.Rounded.Refresh, onClick = onAgain)
    }
}

@Composable
fun DeviceRow(d: SeenDevice, trusted: Map<String, TrustedDevice>, onClick: () -> Unit) {
    val p = SF.c
    val r = d.risk(trusted)
    val isTrusted = d.address in trusted
    AnimatedVisibility(true, enter = fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 3 }) {
        SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = onClick, padding = 14.dp,
            highlight = if (!isTrusted && r.rank >= 2) p.risk(r) else null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(kindIcon(d.cls.kind), if (isTrusted) p.ok else if (r == Risk.NONE) p.accent else p.risk(r), 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.cls.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("${d.cls.kind.label} · ${Distance.rangeText(d.metres)}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    RiskBadge(r, isTrusted)
                    Spacer(Modifier.height(6.dp))
                    SignalBars(Distance.closeness(d.smoothed))
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.faint)
            }
        }
    }
}

@Composable
fun SignalBars(closeness: Float) {
    val p = SF.c
    val bars = (closeness * 4.999f).toInt().coerceIn(0, 4)
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 0 until 4) {
            Box(Modifier.width(4.dp).height((5 + i * 3).dp).clip(RoundedCornerShape(2.dp)).background(if (i < bars) p.accent else p.outline))
        }
    }
}
