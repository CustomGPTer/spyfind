// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import uk.jj.spyfind.ble.Perms
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.theme.SF

/** Changes every time the screen comes back to the foreground. */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}

enum class Blocker { NO_BLUETOOTH, PERMISSIONS, BLUETOOTH_OFF, LOCATION_OFF, NO_WIFI, CAMERA, WIFI_PERMISSIONS }

@Composable
fun scanBlocker(): Blocker? {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    return remember(tick) { 0 }.let { when {
        !Perms.hasBluetooth(ctx) -> Blocker.NO_BLUETOOTH
        !Perms.hasScan(ctx) -> Blocker.PERMISSIONS
        !Perms.bluetoothOn(ctx) -> Blocker.BLUETOOTH_OFF
        !Perms.locationOn(ctx) -> Blocker.LOCATION_OFF
        else -> null
    } }
}

/** What's stopping a Wi-Fi network scan, if anything. */
@Composable
fun wifiBlocker(): Blocker? {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    // The Wi-Fi check needs location only; it never asks for Bluetooth.
    return remember(tick) { 0 }.let { when {
        !Perms.hasWifi(ctx) -> Blocker.WIFI_PERMISSIONS
        !Perms.locationOn(ctx) -> Blocker.LOCATION_OFF
        uk.jj.spyfind.net.NetScanner.networkInfo(ctx) == null -> Blocker.NO_WIFI
        else -> null
    } }
}

/** Explains and fixes whatever is stopping a Bluetooth scan. */
@Composable
fun BlockerCard(blocker: Blocker, onFixed: () -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    var asked by remember { mutableIntStateOf(0) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked++; onFixed() }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onFixed() }
    val (icon, title, body, action) = when (blocker) {
        Blocker.NO_BLUETOOTH -> Quad(Icons.Rounded.Bluetooth, "No Bluetooth", "This phone doesn't have Bluetooth, so Bluetooth scans can't run.", "")
        Blocker.PERMISSIONS -> Quad(Icons.Rounded.Shield, "Allow nearby devices and location",
            "Android needs these to let SpyFind hear Bluetooth devices around you. Your location is only used on this phone, for Tracker Watch, and is deleted after 24 hours.",
            if (asked > 0) "Open app settings" else "Allow")
        Blocker.BLUETOOTH_OFF -> Quad(Icons.Rounded.Bluetooth, "Turn on Bluetooth", "Bluetooth is off. SpyFind only listens – it never connects to anything without asking you.", "Turn on Bluetooth")
        Blocker.LOCATION_OFF -> Quad(Icons.Rounded.LocationOn, "Turn on location", "Android only gives apps nearby Bluetooth and Wi-Fi results while location is switched on.", "Open location settings")
        Blocker.NO_WIFI -> Quad(Icons.Rounded.Wifi, "Connect to the Wi-Fi", "Join the Wi-Fi of the place you're checking – a hotel, Airbnb or office. Hidden cameras usually stream over it, so that's where SpyFind can find them.", "Open Wi-Fi settings")
        Blocker.WIFI_PERMISSIONS -> Quad(Icons.Rounded.Wifi, "Allow location for the Wi-Fi check",
            "Android only lets apps see the Wi-Fi network's name and nearby camera hotspots with location allowed. It's only used on this phone for this check.",
            if (asked > 0) "Open app settings" else "Allow")
        Blocker.CAMERA -> Quad(Icons.Rounded.Shield, "Allow the camera", "The lens and infrared finders look through your camera. Nothing is recorded or sent anywhere.", "Allow camera")
    }
    SfCard(Modifier.fillMaxWidth(), highlight = p.warn) {
        IconTile(icon, p.warn)
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = p.muted)
        if (action.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            PrimaryButton(action, Modifier.fillMaxWidth()) {
                when (blocker) {
                    Blocker.PERMISSIONS -> if (asked > 0) ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ) else permLauncher.launch(Perms.scan + Perms.notifications)
                    Blocker.BLUETOOTH_OFF -> runCatching { btLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                    Blocker.LOCATION_OFF -> ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    Blocker.NO_WIFI -> ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    Blocker.WIFI_PERMISSIONS -> if (asked > 0) ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ) else permLauncher.launch(Perms.wifi)
                    Blocker.CAMERA -> if (asked > 0) ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ) else permLauncher.launch(arrayOf(android.Manifest.permission.CAMERA))
                    else -> {}
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
