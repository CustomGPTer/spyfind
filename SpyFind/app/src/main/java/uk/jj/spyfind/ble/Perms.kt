// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ble

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat

object Perms {

    val scan: Array<String> = if (Build.VERSION.SDK_INT >= 31) arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) else arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    val notifications: Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()

    fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun hasScan(ctx: Context) = scan.all { granted(ctx, it) || it == Manifest.permission.ACCESS_COARSE_LOCATION }

    fun hasConnect(ctx: Context) = Build.VERSION.SDK_INT < 31 || granted(ctx, Manifest.permission.BLUETOOTH_CONNECT)

    fun hasNotifications(ctx: Context) = notifications.all { granted(ctx, it) }

    /** What the Wi-Fi camera scan needs: location (Android won't name networks or list hotspots without it). */
    val wifi: Array<String> = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasWifi(ctx: Context) = granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)

    /**
     * True only if an alert on [channel] would actually be shown: the permission is granted,
     * notifications aren't turned off for SpyFind, and that channel isn't muted.
     */
    fun canAlert(ctx: Context, channel: String): Boolean {
        if (!hasNotifications(ctx)) return false
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return false
        if (!nm.areNotificationsEnabled()) return false
        val ch = nm.getNotificationChannel(channel) ?: return true
        return ch.importance != android.app.NotificationManager.IMPORTANCE_NONE
    }

    /** Opens SpyFind's notification settings, or one channel's settings. */
    fun openNotificationSettings(ctx: Context, channel: String? = null) {
        val i = if (channel != null && hasNotifications(ctx) &&
            ctx.getSystemService(android.app.NotificationManager::class.java)?.areNotificationsEnabled() == true)
            android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channel)
        else android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        runCatching { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun bluetoothOn(ctx: Context): Boolean =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled == true

    fun hasBluetooth(ctx: Context): Boolean =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter != null

    fun locationOn(ctx: Context): Boolean {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return lm.isLocationEnabled
    }
}
