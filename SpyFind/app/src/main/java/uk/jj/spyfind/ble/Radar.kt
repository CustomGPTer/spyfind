// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import uk.jj.spyfind.core.AdvData
import uk.jj.spyfind.core.AdvParser
import uk.jj.spyfind.core.Classification
import uk.jj.spyfind.core.Classifier
import uk.jj.spyfind.core.ClassicInfo
import uk.jj.spyfind.core.Distance
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.core.SignalFilter
import uk.jj.spyfind.data.TrustedDevice

data class SeenDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val smoothed: Double,
    val adv: AdvData,
    val classic: ClassicInfo?,
    val cls: Classification,
    val firstSeen: Long,
    val lastSeen: Long,
    val hits: Int,
    val recent: List<Int>
) {
    val metres: Double get() = Distance.metres(smoothed, adv.txPower)
    fun risk(trusted: Map<String, TrustedDevice>): Risk = if (address in trusted) Risk.NONE else cls.risk
}

enum class ScanPhase { IDLE, SCANNING, DONE }

/** How the last run ended. Only COMPLETE may be shown or saved as a finished check. */
enum class ScanOutcome { NONE, COMPLETE, CANCELLED, FAILED }

/** Runs Bluetooth sweeps (BLE + classic discovery) and the hot/cold finder. */
@SuppressLint("MissingPermission")
object Radar {
    private val scope = MainScope()

    private val _devices = MutableStateFlow<Map<String, SeenDevice>>(emptyMap())
    val devices: StateFlow<Map<String, SeenDevice>> = _devices
    private val _phase = MutableStateFlow(ScanPhase.IDLE)
    val phase: StateFlow<ScanPhase> = _phase
    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _outcome = MutableStateFlow(ScanOutcome.NONE)
    val outcome: StateFlow<ScanOutcome> = _outcome
    /** The mode the current or last sweep actually ran in (true = trackers only). */
    private val _mode = MutableStateFlow(false)
    val mode: StateFlow<Boolean> = _mode
    @Volatile private var runFailed = false

    private val filters = HashMap<String, SignalFilter>()
    private val btDevices = HashMap<String, BluetoothDevice>()
    private var sweepJob: Job? = null
    private var appCtx: Context? = null
    private var classicReceiver: BroadcastReceiver? = null
    private var trackersOnly = false

    const val SWEEP_MS = 16_000L

    /** Increases with every sweep so each finished sweep is saved to history once. */
    var sweepId = 0L
        private set
    var savedSweepId = -1L

    fun bluetoothDevice(address: String): BluetoothDevice? = btDevices[address]

    private fun adapter(ctx: Context): BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = onResult(result)
        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { onResult(it) }
        override fun onScanFailed(errorCode: Int) {
            runFailed = true
            _error.value = "Bluetooth scan couldn't start (code $errorCode). Turn Bluetooth off and on, then try again."
        }
    }

    private fun onResult(r: ScanResult) {
        val bytes = r.scanRecord?.bytes
        val adv = AdvParser.parse(bytes)
        val name = runCatching { r.device.name }.getOrNull() ?: r.scanRecord?.deviceName
        record(r.device, r.device.address, name, r.rssi, adv, null)
    }

    private fun record(dev: BluetoothDevice?, address: String, name: String?, rssi: Int, adv: AdvData, classic: ClassicInfo?) {
        val now = System.currentTimeMillis()
        val prev = _devices.value[address]
        val mergedAdv = if (adv === AdvData.EMPTY && prev != null) prev.adv else adv
        val mergedClassic = classic ?: prev?.classic
        val mergedName = name ?: prev?.name
        val cls = Classifier.classify(mergedAdv, mergedName, rssi, mergedClassic)
        if (trackersOnly && cls.tracker == null) return
        val f = filters.getOrPut(address) { SignalFilter() }
        val smoothed = f.update(rssi)
        if (dev != null) btDevices[address] = dev
        val recent = ((prev?.recent ?: emptyList()) + rssi).takeLast(40)
        val d = SeenDevice(address, mergedName, rssi, smoothed, mergedAdv, mergedClassic, cls,
            prev?.firstSeen ?: now, now, (prev?.hits ?: 0) + 1, recent)
        _devices.value = _devices.value + (address to d)
        if (focusAddress == address) _focus.value = d
    }

    private fun registerClassic(ctx: Context) {
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action != BluetoothDevice.ACTION_FOUND) return
                val dev: BluetoothDevice = (if (Build.VERSION.SDK_INT >= 33)
                    i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)) ?: return
                val rssi = i.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                if (rssi == Short.MIN_VALUE.toInt()) return
                val bc: BluetoothClass? = if (Build.VERSION.SDK_INT >= 33)
                    i.getParcelableExtra(BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_CLASS)
                val name = i.getStringExtra(BluetoothDevice.EXTRA_NAME) ?: runCatching { dev.name }.getOrNull()
                val ci = bc?.let { ClassicInfo(it.majorDeviceClass, it.deviceClass) }
                record(dev, dev.address, name, rssi, AdvData.EMPTY, ci)
            }
        }
        ContextCompat.registerReceiver(ctx, rx, IntentFilter(BluetoothDevice.ACTION_FOUND), ContextCompat.RECEIVER_NOT_EXPORTED)
        classicReceiver = rx
    }

    /** Starts a timed sweep. Returns false if Bluetooth isn't available. */
    fun startSweep(ctx: Context, onlyTrackers: Boolean = false, durationMs: Long = SWEEP_MS, group: Long = uk.jj.spyfind.data.Saver.newGroup()): Boolean {
        val app = ctx.applicationContext
        appCtx = app
        val ad = adapter(app) ?: return false
        if (!ad.isEnabled) return false
        // Finish any earlier sweep first, so its timer can't end this one early.
        sweepJob?.cancel(); sweepJob = null
        stopInternal()
        sweepId++
        val runId = sweepId
        _error.value = null
        runFailed = false
        _outcome.value = ScanOutcome.NONE
        trackersOnly = onlyTrackers
        _mode.value = onlyTrackers
        filters.clear(); btDevices.clear()
        _devices.value = emptyMap()
        _phase.value = ScanPhase.SCANNING
        _progress.value = 0f
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).setReportDelay(0).build()
        val le = ad.bluetoothLeScanner
        if (le == null) { runFailed = true; _error.value = "Bluetooth scanning isn't available right now. Turn Bluetooth off and on, then try again." }
        else runCatching { le.startScan(null, settings, callback) }
            .onFailure { runFailed = true; _error.value = "Bluetooth scan was blocked: ${it.message}" }
        if (!onlyTrackers) runCatching { registerClassic(app); ad.startDiscovery() }
        sweepJob = scope.launch {
            val start = System.currentTimeMillis()
            while (true) {
                val p = (System.currentTimeMillis() - start).toFloat() / durationMs
                _progress.value = p.coerceAtMost(1f)
                if (p >= 1f) break
                delay(100)
            }
            if (runId != sweepId) return@launch
            stopInternal()
            sweepJob = null
            _outcome.value = if (runFailed) ScanOutcome.FAILED else ScanOutcome.COMPLETE
            _phase.value = ScanPhase.DONE
            // Saved here, not by a screen, so a finished sweep is kept even if the user left.
            if (_outcome.value == ScanOutcome.COMPLETE) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { uk.jj.spyfind.data.Saver.bluetooth(app, onlyTrackers, runId, group) }
                }
            }
        }
        return true
    }

    fun cancelSweep() {
        val wasRunning = sweepJob != null
        sweepJob?.cancel(); sweepJob = null
        stopInternal()
        if (wasRunning) _outcome.value = ScanOutcome.CANCELLED
        _phase.value = if (_devices.value.isEmpty()) ScanPhase.IDLE else ScanPhase.DONE
    }

    /** Test hook: show a prepared set of devices (used for screenshots). */
    fun inject(list: List<SeenDevice>, phase: ScanPhase, progress: Float = 1f) {
        _devices.value = list.associateBy { it.address }; _phase.value = phase; _progress.value = progress
        _outcome.value = if (phase == ScanPhase.DONE) ScanOutcome.COMPLETE else ScanOutcome.NONE
    }

    fun reset() { if (_phase.value != ScanPhase.SCANNING) _phase.value = ScanPhase.IDLE }

    private fun stopInternal() {
        val app = appCtx ?: return
        val ad = adapter(app)
        runCatching { ad?.bluetoothLeScanner?.stopScan(callback) }
        runCatching { ad?.cancelDiscovery() }
        classicReceiver?.let { runCatching { app.unregisterReceiver(it) } }
        classicReceiver = null
    }

    // ---------------- Finder (hot / cold) ----------------
    private var focusAddress: String? = null
    private val _focus = MutableStateFlow<SeenDevice?>(null)
    val focus: StateFlow<SeenDevice?> = _focus
    private var finderOn = false

    private val finderCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (result.device.address == focusAddress) onResult(result)
        }
    }

    fun startFinder(ctx: Context, address: String) {
        val app = ctx.applicationContext
        appCtx = app
        val ad = adapter(app) ?: return
        stopFinder()
        cancelSweep()
        focusAddress = address
        _focus.value = _devices.value[address]
        filters[address] = SignalFilter(processNoise = 1.0, measurementNoise = 5.0)
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        val filter = ScanFilter.Builder().setDeviceAddress(address).build()
        trackersOnly = false
        runCatching { ad.bluetoothLeScanner?.startScan(listOf(filter), settings, finderCallback); finderOn = true }
        val known = _devices.value[address]
        if (known?.classic != null && known.adv === AdvData.EMPTY) {
            // Classic-only devices can only be heard through repeated discovery (about every 12 s).
            runCatching { registerClassic(app) }
            classicFinderJob = scope.launch {
                while (focusAddress == address) {
                    runCatching { if (!ad.isDiscovering) ad.startDiscovery() }
                    delay(4_000)
                }
            }
        }
    }

    private var classicFinderJob: Job? = null

    fun stopFinder() {
        val app = appCtx ?: return
        if (finderOn) runCatching { adapter(app)?.bluetoothLeScanner?.stopScan(finderCallback) }
        finderOn = false
        focusAddress = null
        classicFinderJob?.cancel(); classicFinderJob = null
        if (sweepJob == null) stopInternal()
    }
}
