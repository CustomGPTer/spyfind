// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.watch

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.IBinder
import android.os.ParcelUuid
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import uk.jj.spyfind.MainActivity
import uk.jj.spyfind.R
import uk.jj.spyfind.ble.Perms
import uk.jj.spyfind.core.AdvParser
import uk.jj.spyfind.core.Classifier
import uk.jj.spyfind.core.FollowDetector
import uk.jj.spyfind.core.TrackerInfo
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Tracker Watch: every 5 minutes it listens for 12 seconds for item trackers,
 * notes where you are (kept on the phone for 24 hours only), and warns you if a
 * tracker that isn't yours keeps turning up wherever you go.
 */
class TrackerWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var cycleRunning = false
    /** Set the moment the user turns Tracker Watch off; a cycle already under way then writes nothing more. */
    @Volatile private var stopped = false
    private var cycleJob: kotlinx.coroutines.Job? = null

    private fun active() = !stopped && Prefs.get(this).now.watchOn

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopped = true
                cycleJob?.cancel()
                stopScan()
                Prefs.get(this).update { it.copy(watchOn = false) }
                cancelAlarm(this)
                running = false
                SpyFindWidget.refresh(this)
                PruneReceiver.schedule(this)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CYCLE -> {
                if (!Prefs.get(this).now.watchOn) { stopSelf(); return START_NOT_STICKY }
                stopped = false
                if (!running && !promote()) return START_NOT_STICKY
                if (!cycleRunning) runCycle()
            }
            else -> {
                stopped = false
                if (!promote()) return START_NOT_STICKY
                if (!cycleRunning) runCycle()
            }
        }
        return START_STICKY
    }

    /** Puts the service in the foreground with its status notification. */
    private fun promote(): Boolean {
        if (!Perms.hasScan(this)) {
            Prefs.get(this).update { it.copy(watchOn = false) }
            stopSelf(); return false
        }
        val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        try {
            ServiceCompat.startForeground(this, NOTIF_ONGOING, ongoing(this), types)
        } catch (e: Exception) {
            // Newer Android won't let it start from the background - ask the user to reopen.
            Prefs.get(this).update { it.copy(watchOn = false) }
            running = false
            showResumeNotice(this)
            stopSelf(); return false
        }
        running = true
        Prefs.get(this).update { it.copy(watchOn = true) }
        SpyFindWidget.refresh(this)
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        stopped = true
        running = false
        stopScan()
        scope.cancel()
        SpyFindWidget.refresh(this)
    }

    private fun runCycle() {
        cycleRunning = true
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SpyFind:watch").apply { acquire(60_000) }
        cycleJob = scope.launch {
            try {
                cycle()
            } catch (_: Exception) {
            } finally {
                stopScan()
                runCatching { if (wl.isHeld) wl.release() }
                cycleRunning = false
                if (active()) scheduleNext(this@TrackerWatchService)
            }
        }
    }

    // ------------------------------------------------------------------
    private val found = ConcurrentHashMap<String, Triple<Int, TrackerInfo, String>>()
    private var scanCb: ScanCallback? = null

    @SuppressLint("MissingPermission")
    private suspend fun cycle() {
        val db = Db.get(this)
        val prefs = Prefs.get(this)
        val now = System.currentTimeMillis()
        db.pruneSightings(now - DAY_MS)
        found.clear()

        // When it can't listen, the last good check time is left alone and the problem is recorded,
        // so no screen reports "nothing nearby" for a check that never happened.
        fun cantListen(problem: String) {
            if (!active()) return
            prefs.update { it.copy(watchProblem = problem) }
            notifyOngoing(problem)
        }
        val ad = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (ad == null || !ad.isEnabled) { cantListen("Bluetooth is off – turn it on so Tracker Watch can listen."); return }
        val scanner = ad.bluetoothLeScanner ?: run { cantListen("Bluetooth scanning isn't available right now – Tracker Watch couldn't listen."); return }
        var scanFailed = false
        val cb = object : ScanCallback() {
            override fun onScanFailed(errorCode: Int) { scanFailed = true }
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val adv = AdvParser.parse(result.scanRecord?.bytes)
                val t = Classifier.detectTracker(adv, (adv.localName ?: "").lowercase()) ?: return
                if (t.model == "Apple device (Find My)") return // phones/Macs, not trackers
                if (t.separated == false) return // its owner is with it
                found[result.device.address] = Triple(result.rssi, t, t.model)
            }
        }
        scanCb = cb
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        if (runCatching { scanner.startScan(trackerFilters(), settings, cb) }.isFailure) {
            scanCb = null; cantListen("Android wouldn't let Tracker Watch listen – try turning Bluetooth off and on."); return
        }
        val location = currentLocation()
        delay(SCAN_MS)
        stopScan()
        if (scanFailed) { cantListen("Tracker Watch couldn't listen this time – try turning Bluetooth off and on."); return }
        if (!active()) return

        val trusted = db.trusted.value
        val sens = prefs.now.sensitivity
        val ts = System.currentTimeMillis()
        val near = found.filterKeys { it !in trusted }
        near.forEach { (addr, v) ->
            db.addSighting(addr, ts, location?.latitude, location?.longitude, v.first, v.second.model, v.second.network.name, v.second.separated)
        }
        for ((addr, v) in near) {
            if (!active()) return
            val res = FollowDetector.evaluate(db.sightings(addr, ts - DAY_MS), sens)
            if (!res.flagged) continue
            if (ts - db.lastAlertFor(addr) < 6 * 60 * 60_000L) continue
            val conf = if (v.second.separated == true) "High" else "Medium"
            val id = db.addAlert(addr, v.second.model, v.second.network.label, res.places, res.minutes, conf)
            alertNotification(this, id, v.second.model, res.places, res.minutes)
        }
        db.notifyChanged()
        if (!active()) return
        prefs.update { it.copy(lastWatchCheck = ts, lastWatchNear = near.size, watchProblem = "") }
        notifyOngoing(null)
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        val cb = scanCb ?: return
        runCatching { (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeScanner?.stopScan(cb) }
        scanCb = null
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(): Location? {
        if (!Perms.granted(this, Manifest.permission.ACCESS_FINE_LOCATION) && !Perms.granted(this, Manifest.permission.ACCESS_COARSE_LOCATION)) return null
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) add(LocationManager.FUSED_PROVIDER)
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
        }
        for (p in providers) {
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()?.let { last ->
                val age = (SystemClock.elapsedRealtimeNanos() - last.elapsedRealtimeNanos) / 1_000_000L
                if (age < 2 * 60_000L && last.accuracy < 150f) return last
            }
        }
        val p = providers.firstOrNull() ?: return null
        return withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine { cont ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    runCatching {
                        lm.getCurrentLocation(p, signal, mainExecutor) { loc -> if (cont.isActive) cont.resume(loc) }
                    }.onFailure { if (cont.isActive) cont.resume(null) }
                } else {
                    val listener = object : android.location.LocationListener {
                        override fun onLocationChanged(loc: Location) { if (cont.isActive) cont.resume(loc) }
                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                    }
                    cont.invokeOnCancellation { lm.removeUpdates(listener) }
                    runCatching {
                        @Suppress("DEPRECATION")
                        lm.requestSingleUpdate(p, listener, android.os.Looper.getMainLooper())
                    }.onFailure { if (cont.isActive) cont.resume(null) }
                }
            }
        }
    }

    private fun notifyOngoing(problem: String?) {
        if (!active()) return // never repost "Tracker Watch is on" after it was turned off
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ONGOING, ongoing(this, problem))
    }

    companion object {
        const val ACTION_START = "uk.jj.spyfind.watch.START"
        const val ACTION_CYCLE = "uk.jj.spyfind.watch.CYCLE"
        const val ACTION_STOP = "uk.jj.spyfind.watch.STOP"
        const val CH_ONGOING = "watch_status"
        const val CH_ALERTS = "tracker_alerts"
        const val NOTIF_ONGOING = 41
        const val NOTIF_RESUME = 42
        const val DAY_MS = 24 * 60 * 60_000L
        const val INTERVAL_MS = 5 * 60_000L
        const val SCAN_MS = 12_000L
        const val EXTRA_ALERT_ID = "alert_id"
        const val EXTRA_ROUTE = "route"

        @Volatile var running = false
            private set

        /** Called when the app opens: restarts the watch if it should be on but isn't. */
        fun ensureRunning(ctx: Context) {
            if (Prefs.get(ctx).now.watchOn && !running && Perms.hasScan(ctx)) runCatching { start(ctx) }
        }

        fun start(ctx: Context) {
            val i = Intent(ctx, TrackerWatchService::class.java).setAction(ACTION_START)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            Prefs.get(ctx).update { it.copy(watchOn = false) }
            cancelAlarm(ctx)
            ctx.startService(Intent(ctx, TrackerWatchService::class.java).setAction(ACTION_STOP))
        }

        fun trackerFilters(): List<ScanFilter> = listOf(
            ScanFilter.Builder().setManufacturerData(0x004C, byteArrayOf(0x12), byteArrayOf(0xFF.toByte())).build(),
            ScanFilter.Builder().setServiceData(ParcelUuid.fromString(uuid16(0xFD5A)), byteArrayOf()).build(),
            ScanFilter.Builder().setServiceData(ParcelUuid.fromString(uuid16(0xFEED)), byteArrayOf()).build(),
            ScanFilter.Builder().setServiceData(ParcelUuid.fromString(uuid16(0xFEEC)), byteArrayOf()).build(),
            ScanFilter.Builder().setServiceData(ParcelUuid.fromString(uuid16(0xFE33)), byteArrayOf()).build(),
            ScanFilter.Builder().setServiceData(ParcelUuid.fromString(uuid16(0xFEAA)), byteArrayOf(0x40), byteArrayOf(0xFE.toByte())).build()
        )

        private fun uuid16(v: Int) = "0000%04X-0000-1000-8000-00805F9B34FB".format(v)

        private fun cyclePending(ctx: Context): PendingIntent = PendingIntent.getService(
            ctx, 7, Intent(ctx, TrackerWatchService::class.java).setAction(ACTION_CYCLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun scheduleNext(ctx: Context) {
            val am = ctx.getSystemService(AlarmManager::class.java)
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + INTERVAL_MS, cyclePending(ctx))
        }

        fun cancelAlarm(ctx: Context) {
            ctx.getSystemService(AlarmManager::class.java).cancel(cyclePending(ctx))
        }

        fun createChannels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_ONGOING, "Tracker Watch status", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows that Tracker Watch is on."
                setShowBadge(false)
            })
            nm.createNotificationChannel(NotificationChannel(CH_ALERTS, "Tracker alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Warns you when a tracker seems to be following you."
                enableVibration(true)
            })
        }

        private fun openApp(ctx: Context, route: String, alertId: Long = -1L): PendingIntent =
            PendingIntent.getActivity(ctx, route.hashCode() + alertId.toInt(),
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(EXTRA_ROUTE, route).putExtra(EXTRA_ALERT_ID, alertId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        fun ongoing(ctx: Context, problem: String? = null): Notification {
            val p = Prefs.get(ctx).now
            val text = problem ?: p.watchProblem.ifEmpty { null } ?: if (p.lastWatchCheck == 0L) "Listening for trackers every 5 minutes."
            else {
                val t = SimpleDateFormat("HH:mm", Locale.UK).format(Date(p.lastWatchCheck))
                val n = p.lastWatchNear
                "Last check $t · " + when (n) { 0 -> "no unknown trackers nearby"; 1 -> "1 unknown tracker nearby"; else -> "$n unknown trackers nearby" }
            }
            val stop = PendingIntent.getService(ctx, 9, Intent(ctx, TrackerWatchService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            return NotificationCompat.Builder(ctx, CH_ONGOING)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Tracker Watch is on")
                .setContentText(text)
                .setColor(0xFF22D3EE.toInt())
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(openApp(ctx, "watch"))
                .addAction(0, "Turn off", stop)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }

        fun alertNotification(ctx: Context, id: Long, model: String, places: Int, minutes: Int) {
            if (!Perms.canAlert(ctx, CH_ALERTS)) return // the alert is still saved and shown in the app
            val n = NotificationCompat.Builder(ctx, CH_ALERTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("A tracker may be following you")
                .setContentText("$model seen at $places places over $minutes minutes. Tap to find it.")
                .setStyle(NotificationCompat.BigTextStyle().bigText(
                    "An unknown $model has been with you at $places different places over $minutes minutes. Tap to see where, play its sound or find it with the hot/cold finder."))
                .setColor(0xFFF43F5E.toInt())
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(openApp(ctx, "alert", id))
                .build()
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(1000 + id.toInt(), n) }
        }

        fun showResumeNotice(ctx: Context) {
            if (!Perms.hasNotifications(ctx)) return
            createChannels(ctx)
            val n = NotificationCompat.Builder(ctx, CH_ALERTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Tracker Watch is paused")
                .setContentText("Your phone restarted. Tap to turn Tracker Watch back on.")
                .setColor(0xFF22D3EE.toInt())
                .setAutoCancel(true)
                .setContentIntent(openApp(ctx, "watch"))
                .build()
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(NOTIF_RESUME, n) }
        }
    }
}
