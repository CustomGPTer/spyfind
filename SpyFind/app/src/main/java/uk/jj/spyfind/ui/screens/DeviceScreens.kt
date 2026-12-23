// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.jj.spyfind.ble.Geiger
import uk.jj.spyfind.ble.Perms
import uk.jj.spyfind.ble.Radar
import uk.jj.spyfind.ble.TrackerSound
import uk.jj.spyfind.core.Distance
import uk.jj.spyfind.core.Kind
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.components.Gauge
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.PulseRings
import uk.jj.spyfind.ui.components.RiskBadge
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.SettingRow
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.Sparkline
import uk.jj.spyfind.ui.components.StatLine
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.kindIcon
import uk.jj.spyfind.ui.theme.SF

/** Gets a connectable handle for a tracker address (trackers use random addresses). */
@SuppressLint("MissingPermission")
fun leDevice(ctx: Context, address: String): BluetoothDevice? {
    Radar.bluetoothDevice(address)?.let { return it }
    val ad = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return null
    return runCatching {
        if (Build.VERSION.SDK_INT >= 33) ad.getRemoteLeDevice(address, android.bluetooth.BluetoothDevice.ADDRESS_TYPE_RANDOM)
        else ad.getRemoteDevice(address)
    }.getOrNull()
}

@Composable
fun PlaySoundButton(address: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    GhostButton(if (busy) "Asking it to ring..." else "Play its sound", modifier, Icons.AutoMirrored.Rounded.VolumeUp) {
        if (busy) return@GhostButton
        if (!Perms.hasConnect(ctx)) { Toast.makeText(ctx, "Allow nearby devices first.", Toast.LENGTH_SHORT).show(); return@GhostButton }
        val dev = leDevice(ctx, address) ?: run { Toast.makeText(ctx, "Bluetooth isn't available.", Toast.LENGTH_SHORT).show(); return@GhostButton }
        busy = true
        scope.launch {
            val r = TrackerSound.play(ctx, dev)
            busy = false
            Toast.makeText(ctx, r.fold({ "Sound sent – listen for it." }, { it.message ?: "Couldn't play its sound." }), Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
fun DeviceScreen(address: String, onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val devices by Radar.devices.collectAsState()
    val trusted by Db.get(ctx).trusted.collectAsState()
    val d = devices[address]
    Column(Modifier.fillMaxSize()) {
        TopBar("Device details", onBack)
        if (d == null) {
            Text("This device is no longer in the list. Run a new scan.", modifier = Modifier.padding(24.dp), color = p.muted)
            return@Column
        }
        val isTrusted = address in trusted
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
                (if (isTrusted) listOf("You marked this device as yours, so it won't be flagged.") + d.cls.reasons else d.cls.reasons).forEach {
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text("•", color = tint, modifier = Modifier.width(16.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            SectionLabel("Signal")
            SfCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Distance.proximity(d.metres).label, style = MaterialTheme.typography.titleLarge)
                        Text("Roughly ${Distance.rangeText(d.metres)} · ${d.rssi} dBm", style = MaterialTheme.typography.bodySmall)
                    }
                    SignalBars(Distance.closeness(d.smoothed))
                }
                Spacer(Modifier.height(12.dp))
                Sparkline(Modifier.fillMaxWidth().height(56.dp), d.recent, tint)
            }
            SectionLabel("Details")
            SfCard(Modifier.fillMaxWidth()) {
                StatLine("Bluetooth address", d.address)
                d.cls.tracker?.let {
                    StatLine("Network", it.network.label)
                    StatLine("Away from owner", when (it.separated) { true -> "Yes"; false -> "No"; null -> "Can't tell" })
                }
                StatLine("Type", if (d.classic != null && d.adv.manufacturer.isEmpty() && d.adv.serviceData16.isEmpty()) "Classic Bluetooth" else "Bluetooth Low Energy")
                StatLine("First heard", Fmt.time(d.firstSeen))
                StatLine("Times heard", "${d.hits}")
                if (d.cls.tracker != null) {
                    Spacer(Modifier.height(6.dp))
                    Text("Trackers change their Bluetooth address about once a day, so a tracker you trust may appear again under a new address.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Find it – hot/cold finder", Modifier.fillMaxWidth(), Icons.Rounded.MyLocation) { nav("finder/$address") }
            if (d.cls.tracker?.canPlaySound == true) {
                Spacer(Modifier.height(10.dp))
                PlaySoundButton(address, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(10.dp))
            if (isTrusted) GhostButton("Remove from trusted", Modifier.fillMaxWidth(), Icons.Rounded.RemoveModerator, p.muted) {
                Db.get(ctx).untrust(address)
            } else GhostButton("It's mine – trust it", Modifier.fillMaxWidth(), Icons.Rounded.VerifiedUser, p.ok) {
                Db.get(ctx).trust(address, d.cls.title, d.cls.kind.name)
                Toast.makeText(ctx, "Trusted – it won't be flagged again.", Toast.LENGTH_SHORT).show()
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun FinderScreen(address: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val prefs = Prefs.get(ctx)
    val settings by prefs.state.collectAsState()
    val focus by Radar.focus.collectAsState()
    val geiger = remember { Geiger(ctx) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(address) {
        Radar.startFinder(ctx, address)
        geiger.start()
        onDispose { geiger.release(); Radar.stopFinder() }
    }
    LaunchedEffect(Unit) { while (true) { delay(500); now = System.currentTimeMillis() } }

    val d = focus
    val lost = d == null || now - d.lastSeen > 7_000
    val closeness = if (lost || d == null) 0f else Distance.closenessFor(d.metres)
    geiger.closeness = if (lost) 0f else closeness
    geiger.sound = settings.sound && !lost
    geiger.haptics = settings.haptics && !lost
    val shown by animateFloatAsState(closeness, tween(450), label = "c")

    // Hotter / colder from the trend over the last few readings.
    val trend = d?.recent?.takeLast(8)?.let { r -> if (r.size < 6) 0.0 else r.takeLast(3).average() - r.take(3).average() } ?: 0.0
    val (mood, moodColor) = when {
        lost -> "Lost the signal – keep moving slowly" to p.muted
        closeness > 0.82f -> "Very hot – it's right here" to p.danger
        trend > 3 -> "Getting warmer" to p.warn
        trend < -3 -> "Getting colder" to p.accent
        else -> "Hold steady and turn slowly" to p.muted
    }
    val mc by animateColorAsState(moodColor, label = "mood")

    Column(Modifier.fillMaxSize()) {
        TopBar("Find it", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d?.cls?.title ?: "Listening for the device...", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(d?.cls?.kind?.label ?: "", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
                if (!lost) PulseRings(Modifier.size(300.dp), mc, rings = 3, periodMs = (2600 - 2000 * shown).toInt().coerceAtLeast(500), maxAlpha = 0.45f)
                Gauge(Modifier.size(250.dp), shown, mc)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (lost) "--" else "${(shown * 100).toInt()}", style = MaterialTheme.typography.displayLarge)
                    Text(if (lost || d == null) "No signal" else Distance.proximity(d.metres).short, style = MaterialTheme.typography.titleMedium, color = mc)
                    if (!lost && d != null) Text("${Distance.rangeText(d.metres)} · ${d.rssi} dBm", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(mood, style = MaterialTheme.typography.titleMedium, color = mc, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            SfCard(Modifier.fillMaxWidth()) {
                Text("SIGNAL – LAST 40 READINGS", style = MaterialTheme.typography.labelSmall, color = p.muted)
                Spacer(Modifier.height(8.dp))
                Sparkline(Modifier.fillMaxWidth().height(70.dp), d?.recent ?: emptyList(), mc)
            }
            Spacer(Modifier.height(12.dp))
            SfCard(Modifier.fillMaxWidth()) {
                SettingRow("Geiger clicks", "Clicks speed up as you get closer", Icons.AutoMirrored.Rounded.VolumeUp, settings.sound) {
                    prefs.update { it.copy(sound = !it.sound) }
                }
                SettingRow("Vibration", "A tick with every click", Icons.Rounded.Vibration, settings.haptics) {
                    prefs.update { it.copy(haptics = !it.haptics) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Walk slowly and turn on the spot – your body blocks Bluetooth, so the strongest reading is the way you're facing. " +
                (if (d?.cls?.kind == Kind.TRACKER) "Check bags, coat pockets, car seats and wheel arches." else "Check behind and inside objects near the strongest point."),
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            if (d?.cls?.tracker?.canPlaySound == true) {
                Spacer(Modifier.height(14.dp))
                PlaySoundButton(address, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
