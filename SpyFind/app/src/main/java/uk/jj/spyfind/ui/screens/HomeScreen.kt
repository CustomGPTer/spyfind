// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.LensMark
import uk.jj.spyfind.ui.components.Pill
import uk.jj.spyfind.ui.components.PulseRings
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.theme.SF

private data class Tool(val title: String, val sub: String, val icon: ImageVector, val stage: Int, val route: String?)

private val tools = listOf(
    Tool("Bluetooth scan", "Cameras and trackers", Icons.Rounded.Bluetooth, 1, "scan"),
    Tool("Tracker Watch", "Am I being tracked?", Icons.Rounded.Sell, 1, "watch"),
    Tool("Wi-Fi camera scan", "Cameras on the network", Icons.Rounded.Wifi, 2, "wifi"),
    Tool("Lens finder", "Spot glinting lenses", Icons.Rounded.Visibility, 2, "camera/lens"),
    Tool("Infrared finder", "See night-vision LEDs", Icons.Rounded.Flare, 2, "camera/ir"),
    Tool("Magnetic scanner", "Hidden electronics", Icons.Rounded.Explore, 2, "magnet"),
    Tool("Spyware app scan", "Stalkerware on this phone", Icons.Rounded.BugReport, 3, "spyware"),
    Tool("Room Sweep", "Guided room-by-room check", Icons.Rounded.MeetingRoom, 3, "rooms"),
    Tool("Car check", "Trackers in your vehicle", Icons.Rounded.DirectionsCar, 3, "room/car?id=0"),
    Tool("Camera & mic alert", "Know when they switch on", Icons.Rounded.Mic, 3, "guard")
)

private val tips = listOf(
    "Hotel or Airbnb? Sweep the bedroom and bathroom first – smoke alarms, clocks and USB chargers are the usual hiding places.",
    "Trackers change their Bluetooth address about once a day, so Tracker Watch looks at where a tag turns up, not just its name.",
    "Walk slowly with the hot/cold finder and turn on the spot – your body blocks Bluetooth, so the strongest direction is the one you face.",
    "Nothing leaves your phone. SpyFind has no ads, no account and only talks to devices on the network you're connected to."
)

@Composable
fun HomeScreen(nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val settings by Prefs.get(ctx).state.collectAsState()
    val changes by Db.get(ctx).changes.collectAsState()
    val alerts by produceState(0, changes) {
        val loaded = withContext(Dispatchers.IO) { Db.get(ctx).activeAlertCount() }
        value = loaded
    }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val tipIndex = remember { mutableStateOf((System.currentTimeMillis() / 60_000L % tips.size).toInt()) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp)) {
        // Header
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            LensMark(Modifier.size(38.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("SpyFind", style = MaterialTheme.typography.headlineMedium)
                Text("Find what's watching you", style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { nav("help") }) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(p.surfaceHi).border(1.dp, p.outline, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.HelpOutline, "Help", tint = p.text, modifier = Modifier.size(21.dp))
                }
            }
        }

        // Hero sweep button
        Box(
            Modifier.fillMaxWidth().padding(top = 8.dp).graphicsLayer {
                alpha = enter.value; val s = 0.92f + 0.08f * enter.value; scaleX = s; scaleY = s
            },
            contentAlignment = Alignment.Center
        ) { SweepButton { nav("sweep") } }
        Text(
            when {
                settings.lastSweep == 0L -> "Run your first sweep to check the room around you."
                settings.lastSweepFlagged > 0 -> "Last sweep ${Fmt.ago(settings.lastSweep)} · ${settings.lastSweepFlagged} to check."
                else -> "Last sweep ${Fmt.ago(settings.lastSweep)} · nothing suspicious."
            },
            style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)
        )

        // Status cards
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SfCard(Modifier.weight(1f), onClick = { nav("watch") }, highlight = if (settings.watchOn) p.ok else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (settings.watchOn) p.ok else p.faint, settings.watchOn)
                    Spacer(Modifier.width(8.dp))
                    Text("Tracker Watch", style = MaterialTheme.typography.labelMedium, color = p.muted)
                }
                Spacer(Modifier.height(10.dp))
                val watchProblem = settings.watchOn && settings.watchProblem.isNotEmpty()
                Text(if (!settings.watchOn) "Off" else if (watchProblem) "Paused" else "On", style = MaterialTheme.typography.headlineMedium,
                    color = if (watchProblem) p.warn else if (settings.watchOn) p.ok else p.text)
                Text(if (!settings.watchOn) "Tap to protect yourself" else if (watchProblem) "Can't listen – tap to see why" else "Watching for trackers", style = MaterialTheme.typography.bodySmall)
            }
            SfCard(Modifier.weight(1f), onClick = { nav("watch") }, highlight = if (alerts > 0) p.danger else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NotificationsActive, null, tint = if (alerts > 0) p.danger else p.muted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tracker alerts", style = MaterialTheme.typography.labelMedium, color = p.muted)
                }
                Spacer(Modifier.height(10.dp))
                Text("$alerts", style = MaterialTheme.typography.headlineMedium, color = if (alerts > 0) p.danger else p.text)
                // "Nothing following you" is only said after Tracker Watch has actually listened.
                Text(when {
                    alerts > 0 -> "Tap to review"
                    !settings.watchOn -> "Tracker Watch is off"
                    settings.watchProblem.isNotEmpty() -> "Not listening right now"
                    settings.lastWatchCheck == 0L -> "No check yet"
                    else -> "Nothing following you"
                }, style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionLabel("Detection tools")
        tools.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { col, t ->
                    val idx = row * 2 + col
                    val live = t.route != null
                    SfCard(
                        Modifier.weight(1f).graphicsLayer {
                            val local = ((enter.value * 1.6f) - idx * 0.06f).coerceIn(0f, 1f)
                            alpha = local * (if (live) 1f else 0.55f); translationY = (1f - local) * 40f
                        },
                        onClick = {
                            if (t.route != null) nav(t.route)
                            else Toast.makeText(ctx, "${t.title} arrives in stage ${t.stage}.", Toast.LENGTH_SHORT).show()
                        },
                        padding = 16.dp
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            IconTile(t.icon, if (live) p.accent else p.muted, 42.dp)
                            Spacer(Modifier.weight(1f))
                            if (!live) Pill("Stage ${t.stage}", p.muted)
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(t.title, style = MaterialTheme.typography.titleSmall)
                        Text(t.sub, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        SectionLabel("Stay safe")
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SfCard(Modifier.weight(1f), onClick = { nav("guide/found") }, padding = 16.dp) {
                IconTile(Icons.Rounded.WarningAmber, p.warn, 42.dp)
                Spacer(Modifier.height(12.dp))
                Text("Found something?", style = MaterialTheme.typography.titleSmall)
                Text("What to do next", style = MaterialTheme.typography.bodySmall)
            }
            SfCard(Modifier.weight(1f), onClick = { nav("guide/help") }, padding = 16.dp) {
                IconTile(Icons.Rounded.SupportAgent, p.accent2, 42.dp)
                Spacer(Modifier.height(12.dp))
                Text("Get help", style = MaterialTheme.typography.titleSmall)
                Text("Free UK helplines", style = MaterialTheme.typography.bodySmall)
            }
        }
        SfCard(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 24.dp), onClick = { tipIndex.value = (tipIndex.value + 1) % tips.size }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Radar, null, tint = p.accent2, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("TIP", style = MaterialTheme.typography.labelSmall, color = p.accent2)
                Spacer(Modifier.weight(1f))
                Text("Tap for another", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Text(tips[tipIndex.value], style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SweepButton(onClick: () -> Unit) {
    val p = SF.c
    val t = rememberInfiniteTransition(label = "hero")
    val breathe by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val src = remember { MutableInteractionSource() }
    Box(Modifier.size(250.dp), contentAlignment = Alignment.Center) {
        PulseRings(Modifier.size(250.dp), p.accent, rings = 3, periodMs = 3000, maxAlpha = 0.4f)
        Box(
            Modifier.size(168.dp).graphicsLayer { val s = 1f + 0.025f * breathe; scaleX = s; scaleY = s }
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.95f), p.accent2.copy(alpha = 0.85f), Color(0xFF0E7490))))
                .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .clickable(interactionSource = src, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Radar, null, tint = Color(0xFF03141C), modifier = Modifier.size(46.dp))
                Spacer(Modifier.height(6.dp))
                Text("Full Sweep", style = MaterialTheme.typography.titleLarge, color = Color(0xFF03141C))
                Text("Bluetooth + Wi-Fi", style = MaterialTheme.typography.labelMedium, color = Color(0xFF03141C).copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
fun StatusDot(color: Color, live: Boolean) {
    val t = rememberInfiniteTransition(label = "dot")
    val a by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(9.dp).clip(CircleShape).background(color.copy(alpha = if (live) a else 1f)))
}
