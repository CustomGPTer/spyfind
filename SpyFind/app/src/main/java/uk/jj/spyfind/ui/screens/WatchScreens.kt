// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.jj.spyfind.ble.Perms
import uk.jj.spyfind.core.FollowDetector
import uk.jj.spyfind.core.FollowResult
import uk.jj.spyfind.core.Sensitivity
import uk.jj.spyfind.core.TrackerNetwork
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.data.TrackerAlert
import uk.jj.spyfind.data.TrackerSummary
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.PathSketch
import uk.jj.spyfind.ui.components.Pill
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.PulseRings
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.Segmented
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.StatLine
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.theme.SF
import uk.jj.spyfind.watch.TrackerWatchService

private fun networkLabel(n: String) = runCatching { TrackerNetwork.valueOf(n).label }.getOrDefault(n)

@Composable
fun WatchScreen(onBack: (() -> Unit)?, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val prefs = Prefs.get(ctx)
    val settings by prefs.state.collectAsState()
    val db = Db.get(ctx)
    val changes by db.changes.collectAsState()
    val tick = rememberResumeTick()
    // Every unresolved alert, however many dismissed ones are newer.
    val alerts by produceState(emptyList<TrackerAlert>(), changes, tick) {
        val loaded = withContext(Dispatchers.IO) { db.activeAlerts() }
        value = loaded
    }
    val canNotify = remember(tick, settings.watchOn) { Perms.canAlert(ctx, TrackerWatchService.CH_ALERTS) }
    val seen by produceState(emptyList<Pair<TrackerSummary, FollowResult>>(), changes, tick, settings.lastWatchCheck, settings.sensitivity) {
        val loaded = withContext(Dispatchers.IO) {
            val since = System.currentTimeMillis() - TrackerWatchService.DAY_MS
            db.trackerSummaries(since).map { it to FollowDetector.evaluate(db.sightings(it.key, since), settings.sensitivity) }
        }
        value = loaded
    }
    val pm = ctx.getSystemService(PowerManager::class.java)
    val batteryOk = remember(tick) { pm.isIgnoringBatteryOptimizations(ctx.packageName) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Perms.hasScan(ctx)) TrackerWatchService.start(ctx)
    }
    fun turnOn() {
        if (!Perms.hasScan(ctx) || !Perms.hasNotifications(ctx)) permLauncher.launch(Perms.scan + Perms.notifications)
        else TrackerWatchService.start(ctx)
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Tracker Watch", onBack) {
            IconButton(onClick = { nav("help/watch") }) { Icon(Icons.AutoMirrored.Rounded.HelpOutline, "Help", tint = p.muted) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            val on = settings.watchOn
            val hero by animateColorAsState(if (on) p.ok else p.faint, label = "hero")
            SfCard(Modifier.fillMaxWidth(), highlight = if (on) p.ok else null) {
                Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
                    if (on) PulseRings(Modifier.size(190.dp), p.ok, rings = 3, periodMs = 2800, maxAlpha = 0.4f)
                    ShieldBadge(on)
                }
                val problem = settings.watchProblem.takeIf { on && it.isNotEmpty() }
                // A check more than 15 minutes old means checks are being held back by the phone.
                val stale = on && problem == null && settings.lastWatchCheck > 0 && System.currentTimeMillis() - settings.lastWatchCheck > 15 * 60_000L
                Text(when { !on -> "Tracker Watch is off"; problem != null -> "Tracker Watch can't listen"; else -> "Watching for trackers" }, style = MaterialTheme.typography.headlineSmall,
                    color = if (problem != null) p.warn else if (on) hero else p.text, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        !on -> "Turn it on and SpyFind listens every 5 minutes for AirTags, SmartTags, Tile and other trackers that stay with you as you move."
                        problem != null -> problem + if (settings.lastWatchCheck > 0) " Last successful check ${Fmt.ago(settings.lastWatchCheck)}." else " No check has worked yet."
                        settings.lastWatchCheck == 0L -> "First check is running now."
                        stale -> "Last successful check ${Fmt.ago(settings.lastWatchCheck)}. Your phone seems to be delaying checks – see the battery tip below."
                        else -> "Last check ${Fmt.time(settings.lastWatchCheck)}, next in about 5 minutes. " +
                            when (settings.lastWatchNear) { 0 -> "No unknown trackers nearby."; 1 -> "1 unknown tracker nearby."; else -> "${settings.lastWatchNear} unknown trackers nearby." }
                    },
                    style = MaterialTheme.typography.bodyMedium, color = if (problem != null) p.warn else p.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                if (on) GhostButton("Turn off", Modifier.fillMaxWidth(), Icons.Rounded.PowerSettingsNew, p.muted) { TrackerWatchService.stop(ctx) }
                else PrimaryButton("Turn on Tracker Watch", Modifier.fillMaxWidth(), Icons.Rounded.Shield) { turnOn() }
            }

            if (on && !canNotify) {
                Spacer(Modifier.height(12.dp))
                SfCard(Modifier.fillMaxWidth(), highlight = p.warn, onClick = { Perms.openNotificationSettings(ctx, TrackerWatchService.CH_ALERTS) }) {
                    Text("Tracker alerts are blocked", style = MaterialTheme.typography.titleSmall, color = p.warn)
                    Text("Tracker Watch is still listening and any alert appears on this screen, but you won't get a notification. Tap to turn tracker alerts back on.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }

            if (on && !batteryOk) {
                Spacer(Modifier.height(12.dp))
                SfCard(Modifier.fillMaxWidth(), highlight = p.warn, onClick = {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Rounded.BatteryAlert, p.warn, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Let it run in the background", style = MaterialTheme.typography.titleSmall)
                            Text("Some phones pause apps to save battery. Set SpyFind to 'Unrestricted' or 'Don't optimise' so checks aren't skipped.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            val active = alerts
            if (active.isNotEmpty()) {
                SectionLabel("Alerts")
                active.forEach { a -> AlertRow(a) { nav("alert/${a.id}") } }
            }

            SectionLabel("Sensitivity")
            Segmented(Sensitivity.entries.map { it.label }, settings.sensitivity.ordinal) { i ->
                prefs.update { it.copy(sensitivity = Sensitivity.entries[i]) }
            }
            Text(settings.sensitivity.blurb, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp, start = 4.dp))

            Spacer(Modifier.height(16.dp))
            GhostButton("Check for trackers now", Modifier.fillMaxWidth(), Icons.Rounded.Radar) { nav("scan?auto=true&trackers=true") }

            SectionLabel("Trackers near you in the last 24 hours")
            if (seen.isEmpty()) {
                SfCard(Modifier.fillMaxWidth()) {
                    Text(if (on) "None yet. Unknown trackers that Tracker Watch hears will appear here." else "Turn on Tracker Watch to build up this list.",
                        style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            } else seen.forEach { (s, r) -> SeenRow(s, r, settings.sensitivity) { nav("finder/${s.key}") } }

            SectionLabel("Your privacy")
            SfCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Lock, null, tint = p.accent2, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Your location is only used on this phone to tell whether a tracker moved with you. It's deleted after 24 hours and never shared.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(28.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun ShieldBadge(on: Boolean) {
    val p = SF.c
    val t = rememberInfiniteTransition(label = "shield")
    val b by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "b")
    val c = if (on) p.ok else p.faint
    Box(
        Modifier.size(104.dp).graphicsLayer { val s = if (on) 1f + 0.04f * b else 1f; scaleX = s; scaleY = s }
            .clip(CircleShape).background(Brush.radialGradient(listOf(c.copy(alpha = 0.35f), c.copy(alpha = 0.08f))))
            .border(1.5.dp, c.copy(alpha = 0.6f), CircleShape),
        contentAlignment = Alignment.Center
    ) { Icon(if (on) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield, null, tint = c, modifier = Modifier.size(50.dp)) }
}

@Composable
private fun AlertRow(a: TrackerAlert, onClick: () -> Unit) {
    val p = SF.c
    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = onClick, highlight = p.danger, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.GppMaybe, p.danger, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${a.model} may be following you", style = MaterialTheme.typography.titleSmall)
                Text("${a.places} places · ${Fmt.minutes(a.minutes)} · ${Fmt.whenText(a.ts)}", style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.faint)
        }
    }
}

@Composable
private fun SeenRow(s: TrackerSummary, r: FollowResult, sens: Sensitivity, onClick: () -> Unit) {
    val p = SF.c
    val tint = if (r.flagged) p.danger else if (r.places >= 2) p.warn else p.accent
    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Sell, tint, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.model, style = MaterialTheme.typography.titleSmall)
                Text("${networkLabel(s.network)} · heard ${s.count}x · last ${Fmt.ago(s.lastSeen)}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            Pill("${r.places}/${sens.minPlaces} places", tint)
        }
    }
}

@Composable
fun AlertScreen(id: Long, onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val db = Db.get(ctx)
    val sens = Prefs.get(ctx).now.sensitivity
    // The alert is loaded by id, and its route is limited to the 24 hours that led to it,
    // so later movements never appear as evidence for an older alert.
    var missing by remember { mutableStateOf(false) }
    val data by produceState<Pair<TrackerAlert, FollowResult>?>(null, id) {
        val loaded = withContext(Dispatchers.IO) {
            db.alert(id)?.let { a -> a to FollowDetector.evaluate(db.sightings(a.key, a.ts - TrackerWatchService.DAY_MS, a.ts), sens) }
        }
        if (loaded == null) missing = true
        value = loaded
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Tracker alert", onBack)
        if (missing) {
            Text("This alert has been deleted, so its details aren't available any more.", style = MaterialTheme.typography.bodyMedium, color = p.muted,
                modifier = Modifier.padding(24.dp))
            return@Column
        }
        val (a, r) = data ?: return@Column
        val routeGone = r.sightings == 0
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            SfCard(Modifier.fillMaxWidth(), highlight = p.danger) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Rounded.GppMaybe, p.danger, 56.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("A tracker may be following you", style = MaterialTheme.typography.titleLarge)
                        Text("${a.model} · ${a.network}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row { Pill("${a.confidence} confidence", if (a.confidence == "High") p.danger else p.warn) }
                Spacer(Modifier.height(10.dp))
                Text(
                    "It was with you at ${a.places} different places over ${Fmt.minutes(a.minutes)}. " +
                        if (a.confidence == "High") "It reported being away from its owner, which is how trackers behave when slipped into someone else's things."
                        else "It doesn't say whether its owner is nearby – it could belong to someone travelling with you.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            SectionLabel("Where it was with you")
            if (routeGone) {
                SfCard(Modifier.fillMaxWidth()) {
                    Text("The route behind this alert has been deleted – SpyFind keeps locations for 24 hours at most. The numbers below are the ones recorded when the alert was raised.",
                        style = MaterialTheme.typography.bodySmall)
                }
            } else PathSketch(Modifier.fillMaxWidth().height(210.dp), r.path)
            Spacer(Modifier.height(8.dp))
            SfCard(Modifier.fillMaxWidth()) {
                StatLine("Places", "${a.places}")
                StatLine("Time with you", Fmt.minutes(a.minutes))
                if (!routeGone) StatLine("Distance travelled", Fmt.metres(r.travelledM))
                if (!routeGone) StatLine("Times heard", "${r.sightings}")
                StatLine("Alert raised", Fmt.whenText(a.ts))
            }
            SectionLabel("What you can do")
            SfCard(Modifier.fillMaxWidth()) {
                listOf(
                    "Play its sound, or use the hot/cold finder to track it down.",
                    "Check bags, coat pockets, under car seats, the boot and wheel arches.",
                    "If you find a tracker, photograph it before touching it. Removing its battery stops it reporting your location.",
                    "If you feel you are in danger, call 999."
                ).forEachIndexed { i, s ->
                    Row(Modifier.padding(vertical = 5.dp)) {
                        Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = p.accent, modifier = Modifier.width(22.dp))
                        Text(s, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton("Find it – hot/cold finder", Modifier.fillMaxWidth(), Icons.Rounded.MyLocation) { nav("finder/${a.key}") }
            if (a.network == TrackerNetwork.APPLE_FIND_MY.label || a.network == TrackerNetwork.GOOGLE_FIND_HUB.label) {
                Spacer(Modifier.height(10.dp))
                PlaySoundButton(a.key, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(10.dp))
            GhostButton("It's mine – trust it", Modifier.fillMaxWidth(), Icons.Rounded.VerifiedUser, p.ok) {
                db.trust(a.key, a.model, "TRACKER"); db.dismissAlert(a.id); onBack()
            }
            Spacer(Modifier.height(10.dp))
            GhostButton("Dismiss alert", Modifier.fillMaxWidth(), Icons.Rounded.Close, p.muted) { db.dismissAlert(a.id); onBack() }
            Spacer(Modifier.height(28.dp))
        }
    }
}
