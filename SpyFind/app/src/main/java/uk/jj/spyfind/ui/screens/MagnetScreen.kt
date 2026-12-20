// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import uk.jj.spyfind.ble.Geiger
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.ui.components.Gauge
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.PulseRings
import uk.jj.spyfind.ui.components.SettingRow
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.Sparkline
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.theme.SF
import kotlin.math.sqrt

/** How far the field is above the baseline, in microtesla. */
enum class FieldLevel(val label: String) { NORMAL("Normal magnetic field"), RAISED("Raised – electronics nearby"), STRONG("Strong magnetic field") }

fun fieldLevel(delta: Float): FieldLevel = when {
    delta < 15f -> FieldLevel.NORMAL
    delta < 50f -> FieldLevel.RAISED
    else -> FieldLevel.STRONG
}

@Composable
fun MagnetScreen(onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val prefs = Prefs.get(ctx)
    val settings by prefs.state.collectAsState()
    val sm = remember { ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    var running by remember { mutableStateOf(false) }
    var raw by remember { mutableFloatStateOf(0f) }
    var baseline by remember { mutableFloatStateOf(Float.NaN) }
    val history = remember { mutableStateListOf<Int>() }
    val geiger = remember { Geiger(ctx) }
    val calib = remember { mutableListOf<Float>() }

    DisposableEffect(running) {
        if (!running || sensor == null) return@DisposableEffect onDispose { }
        calib.clear()
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                raw = if (raw == 0f) m else raw * 0.75f + m * 0.25f
                if (baseline.isNaN()) { calib += m; if (calib.size >= 25) baseline = calib.sorted()[calib.size / 2] }
                history.add(raw.toInt()); if (history.size > 120) history.removeAt(0)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME)
        geiger.start()
        onDispose { sm.unregisterListener(l); geiger.stop() }
    }
    DisposableEffect(Unit) { onDispose { geiger.release() } }

    val delta = if (baseline.isNaN()) 0f else (raw - baseline).coerceAtLeast(0f)
    val level = fieldLevel(delta)
    val closeness = (delta / 120f).coerceIn(0f, 1f)
    geiger.closeness = closeness
    geiger.sound = settings.sound && running && delta >= 8f
    geiger.haptics = settings.haptics && running && delta >= 8f
    val shown by animateFloatAsState(closeness, tween(300), label = "g")
    val col by animateColorAsState(when (level) { FieldLevel.NORMAL -> p.accent; FieldLevel.RAISED -> p.warn; FieldLevel.STRONG -> p.danger }, label = "c")

    Column(Modifier.fillMaxSize()) {
        TopBar("Magnetic scanner", onBack) {
            IconButton(onClick = { nav("help/magnetic") }) { Icon(Icons.AutoMirrored.Rounded.HelpOutline, "Help", tint = p.muted) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (sensor == null) {
                SfCard(Modifier.fillMaxWidth(), highlight = p.warn) {
                    Text("No magnetometer", style = MaterialTheme.typography.titleLarge)
                    Text("This phone doesn't have a compass sensor, so the magnetic scanner can't run.", style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
                return@Column
            }
            SfCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Rounded.Lightbulb, null, tint = p.warn, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Cameras, microphones and trackers contain small magnets and coils. Zero the scanner away from anything electrical, then sweep slowly a few centimetres from suspect objects.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
                if (running && level != FieldLevel.NORMAL) PulseRings(Modifier.size(300.dp), col, rings = 3, periodMs = if (level == FieldLevel.STRONG) 800 else 1600, maxAlpha = 0.45f)
                Gauge(Modifier.size(250.dp), if (running) shown else 0f, col)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (running) "${raw.toInt()}" else "0", style = MaterialTheme.typography.displayLarge)
                    Text("µT", style = MaterialTheme.typography.titleMedium, color = p.muted)
                    if (running && !baseline.isNaN()) Text("+${delta.toInt()} above baseline", style = MaterialTheme.typography.bodySmall, color = col)
                }
            }
            Text(
                when {
                    !running -> "Ready to scan"
                    baseline.isNaN() -> "Setting the baseline – hold still..."
                    else -> level.label
                },
                style = MaterialTheme.typography.titleMedium, color = if (running) col else p.muted, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            if (running) {
                Row(Modifier.fillMaxWidth()) {
                    GhostButton("Zero here", Modifier.weight(1f), Icons.Rounded.RestartAlt) { baseline = Float.NaN; calib.clear() }
                    Spacer(Modifier.width(10.dp))
                    GhostButton("Stop", Modifier.weight(1f), Icons.Rounded.Stop, p.danger) { running = false }
                }
            } else PrimaryButton("Start", Modifier.fillMaxWidth(), Icons.Rounded.PlayArrow) { baseline = Float.NaN; history.clear(); running = true }
            Spacer(Modifier.height(14.dp))
            SfCard(Modifier.fillMaxWidth()) {
                Text("FIELD STRENGTH – LIVE", style = MaterialTheme.typography.labelSmall, color = p.muted)
                Spacer(Modifier.height(8.dp))
                val lo = (history.minOrNull() ?: 0) - 5; val hi = (history.maxOrNull() ?: 100) + 5
                Sparkline(Modifier.fillMaxWidth().height(70.dp), history.toList(), col, lo.toFloat(), maxOf(hi, lo + 30).toFloat())
            }
            Spacer(Modifier.height(12.dp))
            SfCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                SettingRow("Geiger clicks", "Clicks speed up as the field rises", Icons.AutoMirrored.Rounded.VolumeUp, settings.sound) { prefs.update { it.copy(sound = !it.sound) } }
                SettingRow("Vibration", "A tick with every click", Icons.Rounded.Vibration, settings.haptics) { prefs.update { it.copy(haptics = !it.haptics) } }
            }
            Spacer(Modifier.height(12.dp))
            Text("Speakers, chargers, fridges and metal furniture also raise the reading. A sharp jump at an object that shouldn't contain electronics – a clock, a smoke alarm, a toy – is the thing to check.",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
        }
    }
}
