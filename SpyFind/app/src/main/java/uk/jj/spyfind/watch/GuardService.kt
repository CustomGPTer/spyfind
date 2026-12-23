// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.watch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import uk.jj.spyfind.MainActivity
import uk.jj.spyfind.R
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs

/** SpyFind's own camera use (lens / infrared finder) shouldn't raise an alert. */
object SelfCamera { @Volatile var inUse = false }

/**
 * Camera & microphone alert: tells you whenever any app switches the camera or
 * microphone on, and keeps a log, so you can spot something recording in secret.
 */
class GuardService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var camOpen = HashMap<String, Long>()
    private var micEvent = -1L
    private lateinit var cm: CameraManager
    private lateinit var am: AudioManager

    private val camCb = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(id: String) {
            if (SelfCamera.inUse || camOpen.containsKey(id)) return
            camOpen[id] = Db.get(this@GuardService).addGuardEvent(if (isFront(id)) "Front camera" else "Camera")
            alert("Camera switched on", "An app just started using the ${if (isFront(id)) "front " else ""}camera.")
        }
        override fun onCameraAvailable(id: String) {
            camOpen.remove(id)?.let { Db.get(this@GuardService).endGuardEvent(it) }
        }
    }

    private val micCb = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            val active = !configs.isNullOrEmpty()
            if (active && micEvent < 0) {
                micEvent = Db.get(this@GuardService).addGuardEvent("Microphone")
                alert("Microphone switched on", "An app just started recording with the microphone.")
            } else if (!active && micEvent >= 0) {
                Db.get(this@GuardService).endGuardEvent(micEvent); micEvent = -1
            }
        }
    }

    private fun isFront(id: String) = runCatching {
        cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) == android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT
    }.getOrDefault(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        cm = getSystemService(CameraManager::class.java)
        am = getSystemService(AudioManager::class.java)
        channels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.get(this).update { it.copy(guardOn = false) }
            stop(); return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, ongoing(), type)
        } catch (e: Exception) {
            Prefs.get(this).update { it.copy(guardOn = false) }
            stopSelf(); return START_NOT_STICKY
        }
        if (!running) {
            // Anything left open from before (the service was stopped or killed) is marked interrupted.
            runCatching { Db.get(this).closeOpenGuardEvents() }
            camOpen.clear(); micEvent = -1
            cm.registerAvailabilityCallback(camCb, handler)
            am.registerAudioRecordingCallback(micCb, handler)
            running = true
        }
        Prefs.get(this).update { it.copy(guardOn = true) }
        return START_STICKY
    }

    private fun stop() {
        if (running) {
            runCatching { cm.unregisterAvailabilityCallback(camCb) }
            runCatching { am.unregisterAudioRecordingCallback(micCb) }
            running = false
        }
        runCatching { Db.get(this).closeOpenGuardEvents() }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (running) { runCatching { cm.unregisterAvailabilityCallback(camCb) }; runCatching { am.unregisterAudioRecordingCallback(micCb) }; running = false }
        runCatching { Db.get(this).closeOpenGuardEvents() }
    }

    private fun open(): PendingIntent = PendingIntent.getActivity(this, 77,
        Intent(this, MainActivity::class.java).putExtra(TrackerWatchService.EXTRA_ROUTE, "guard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun ongoing() = NotificationCompat.Builder(this, CH_STATUS)
        .setSmallIcon(R.drawable.ic_notification).setContentTitle("Camera & mic alert is on")
        .setContentText("You'll be told whenever an app turns on the camera or microphone.")
        .setColor(0xFF22D3EE.toInt()).setOngoing(true).setSilent(true).setContentIntent(open())
        .addAction(0, "Turn off", PendingIntent.getService(this, 78, Intent(this, GuardService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build()

    private fun alert(title: String, text: String) {
        if (!uk.jj.spyfind.ble.Perms.canAlert(this, CH_ALERT)) return // still logged; the screen says alerts are blocked
        val n = NotificationCompat.Builder(this, CH_ALERT).setSmallIcon(R.drawable.ic_notification).setContentTitle(title)
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText("$text If you didn't just open an app that does this, run a spyware app scan."))
            .setColor(0xFFF59E0B.toInt()).setAutoCancel(true).setContentIntent(open()).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        runCatching { getSystemService(NotificationManager::class.java).notify((System.currentTimeMillis() % 100000).toInt() + 2000, n) }
    }

    companion object {
        const val ACTION_STOP = "uk.jj.spyfind.guard.STOP"
        const val CH_STATUS = "guard_status"
        const val CH_ALERT = "guard_alerts"
        const val NOTIF_ID = 51
        @Volatile var running = false
            private set

        fun channels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_STATUS, "Camera & mic alert status", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Camera & mic alerts", NotificationManager.IMPORTANCE_HIGH))
        }

        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, GuardService::class.java))
        fun stop(ctx: Context) {
            Prefs.get(ctx).update { it.copy(guardOn = false) }
            ctx.startService(Intent(ctx, GuardService::class.java).setAction(ACTION_STOP))
        }
        fun ensureRunning(ctx: Context) { if (Prefs.get(ctx).now.guardOn && !running) runCatching { start(ctx) } }
    }
}
