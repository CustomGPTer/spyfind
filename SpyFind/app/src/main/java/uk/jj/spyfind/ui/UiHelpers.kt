// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.ui.graphics.vector.ImageVector
import uk.jj.spyfind.core.Kind
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun kindIcon(k: Kind): ImageVector = when (k) {
    Kind.TRACKER -> Icons.Rounded.Sell
    Kind.CAMERA -> Icons.Rounded.Videocam
    Kind.PHONE -> Icons.Rounded.Smartphone
    Kind.COMPUTER -> Icons.Rounded.Computer
    Kind.AUDIO -> Icons.Rounded.Headphones
    Kind.SPEAKER -> Icons.Rounded.Speaker
    Kind.WATCH -> Icons.Rounded.Watch
    Kind.TV -> Icons.Rounded.Tv
    Kind.CAR -> Icons.Rounded.DirectionsCar
    Kind.SMART_HOME -> Icons.Rounded.Home
    Kind.MODULE -> Icons.Rounded.Memory
    Kind.BEACON -> Icons.Rounded.Sensors
    Kind.ROUTER -> Icons.Rounded.Router
    Kind.PRINTER -> Icons.Rounded.Print
    Kind.APP -> Icons.Rounded.Apps
    Kind.UNKNOWN -> Icons.Rounded.Bluetooth
}

fun kindFromName(n: String): Kind = runCatching { Kind.valueOf(n) }.getOrDefault(Kind.UNKNOWN)

object Fmt {
    private val time = SimpleDateFormat("HH:mm", Locale.UK)
    private val day = SimpleDateFormat("EEE d MMM", Locale.UK)

    fun time(ts: Long): String = time.format(Date(ts))

    fun dayLabel(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        val today = Calendar.getInstance()
        val y = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        return when {
            same(c, today) -> "Today"
            same(c, y) -> "Yesterday"
            else -> day.format(Date(ts))
        }
    }

    fun whenText(ts: Long): String = "${dayLabel(ts)}, ${time(ts)}"

    fun ago(ts: Long, now: Long = System.currentTimeMillis()): String {
        val m = ((now - ts) / 60_000L).toInt()
        return when {
            m < 1 -> "just now"
            m < 60 -> "$m min ago"
            m < 24 * 60 -> "${m / 60} h ago"
            else -> dayLabel(ts)
        }
    }

    fun minutes(m: Int): String = if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"

    fun metres(m: Double): String = if (m < 1000) "${m.toInt()} m" else String.format(Locale.UK, "%.1f km", m / 1000)
}
