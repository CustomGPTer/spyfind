// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.scan

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.spyfind.ble.ScanPhase
import uk.jj.spyfind.core.AppFacts
import uk.jj.spyfind.core.AppRiskScorer
import uk.jj.spyfind.core.AppVerdict
import uk.jj.spyfind.core.IndicatorList
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.Prefs
import uk.jj.spyfind.data.SavedDevice
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Checks every installed app for stalkerware and spyware-like powers. */
object SpywareScanner {
    const val INDICATORS_URL = "https://torusapps.com/spyfind/stalkerware.json"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _phase = MutableStateFlow(ScanPhase.IDLE)
    val phase: StateFlow<ScanPhase> = _phase
    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress
    private val _current = MutableStateFlow("")
    val current: StateFlow<String> = _current
    private val _results = MutableStateFlow<List<AppVerdict>>(emptyList())
    val results: StateFlow<List<AppVerdict>> = _results
    var checked = 0
        private set
    private val _error = MutableStateFlow<String?>(null)
    /** Set when the scan couldn't list the installed apps, so no verdict can be given. */
    val error: StateFlow<String?> = _error
    private var job: Job? = null

    fun inject(list: List<AppVerdict>, total: Int) { _results.value = list; checked = total; _phase.value = ScanPhase.DONE; _progress.value = 1f }

    fun indicators(ctx: Context): IndicatorList {
        val bundled = ctx.assets.open("stalkerware.json").bufferedReader().use { IndicatorList.parse(it.readText()) }
        val f = File(ctx.filesDir, "stalkerware.json")
        val updated = if (f.exists()) runCatching { IndicatorList.parse(f.readText()) }.getOrNull() else null
        return if (updated != null && updated.version > bundled.version) updated else bundled
    }

    /** Downloads the latest list from the SpyFind website. Returns a message for the user. */
    suspend fun updateIndicators(ctx: Context): String = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(INDICATORS_URL).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 15_000 }
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val list = IndicatorList.parse(body)
            val now = indicators(ctx)
            // An update must be usable: enough families that can actually be matched.
            if (list.matchableCount < 50) return@runCatching "The downloaded list looked incomplete, so your current list was kept (${now.version})."
            if (list.version > now.version) {
                File(ctx.filesDir, "stalkerware.json").writeText(body)
                Prefs.get(ctx).update { it.copy(indicatorsVersion = list.version) }
                "Updated – the list can now match ${list.matchableCount} stalkerware families (${list.version})."
            } else "You already have the latest list (${now.version})."
        }.getOrElse { "Couldn't reach torusapps.com. Check your internet connection and try again." }
    }

    fun start(ctx: Context) {
        if (_phase.value == ScanPhase.SCANNING) return
        val app = ctx.applicationContext
        val previous = _results.value; val previousChecked = checked; val previousPhase = _phase.value
        _phase.value = ScanPhase.SCANNING; _progress.value = 0f; _error.value = null
        job = scope.launch {
            val list = indicators(app)
            val pm = app.packageManager
            val flags = PackageManager.GET_PERMISSIONS or (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0)
            val pkgs: List<PackageInfo>? = runCatching {
                if (Build.VERSION.SDK_INT >= 33) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
                else @Suppress("DEPRECATION") pm.getInstalledPackages(flags)
            }.getOrNull()
            // The list always contains at least SpyFind itself. Anything less means the check failed,
            // and a failed check must never be shown or saved as "no spyware found".
            if (pkgs == null || pkgs.none { it.packageName == app.packageName }) {
                _results.value = previous; checked = previousChecked
                _error.value = "SpyFind couldn't get the list of apps from Android, so nothing was checked. Try again in a moment."
                _current.value = ""
                _phase.value = if (previousPhase == ScanPhase.DONE) ScanPhase.DONE else ScanPhase.IDLE
                return@launch
            }
            val access = enabledAccessibility(app)
            val listeners = enabledListeners(app)
            val admins = (app.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).activeAdmins?.map { it.packageName }?.toSet() ?: emptySet()
            val launchers = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.toSet()
            val out = mutableListOf<AppVerdict>()
            pkgs.forEachIndexed { i, p ->
                _progress.value = (i + 1f) / pkgs.size.coerceAtLeast(1)
                val ai = p.applicationInfo ?: return@forEachIndexed
                if (p.packageName == app.packageName) return@forEachIndexed
                val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(p.packageName)
                _current.value = label
                val certs = certSha1(p)
                val knownMatch = list.byPackage(p.packageName) != null || certs.any { list.byCertificate(it) != null }
                if (system && !knownMatch) return@forEachIndexed
                val granted = p.requestedPermissions?.filterIndexed { idx, _ ->
                    (p.requestedPermissionsFlags?.getOrNull(idx) ?: 0) and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
                }?.toSet() ?: emptySet()
                val installerLookup = runCatching {
                    if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(p.packageName).installingPackageName
                    else @Suppress("DEPRECATION") pm.getInstallerPackageName(p.packageName)
                }
                val installer = installerLookup.getOrNull()
                val facts = AppFacts(
                    p.packageName, label, system, installer, p.packageName in launchers, certs, granted,
                    access.any { it.startsWith(p.packageName + "/") }, p.packageName in admins,
                    listeners.any { it.startsWith(p.packageName + "/") }, usageAccess(app, ai.uid, p.packageName), p.firstInstallTime,
                    installerKnown = installerLookup.isSuccess
                )
                out += AppRiskScorer.score(facts, list)
            }
            val sorted = out.sortedWith(compareByDescending<AppVerdict> { it.risk.rank }.thenByDescending { it.score })
            checked = out.size
            _results.value = sorted
            _current.value = ""
            _phase.value = ScanPhase.DONE
            // One verdict per app, used for the screen, History and the PDF alike.
            val trusted = Db.get(app).trusted.value
            val effective = sorted.map { it to effectiveRisk(it, trusted) }
            val flagged = effective.count { it.second.rank >= Risk.MEDIUM.rank }
            Db.get(app).saveScan("apps", effective.filter { it.second.rank >= Risk.LOW.rank }.map { (v, r) ->
                SavedDevice(v.facts.pkg, v.facts.label, "APP", v.knownAs, r.name, v.score, v.facts.pkg, v.reasons)
            }, flagged, total = out.size)
        }
    }

    /** Trust hides an app's warnings, except a match on the stalkerware list, which is always shown. */
    fun effectiveRisk(v: AppVerdict, trusted: Map<String, *>): Risk =
        if ("app:${v.facts.pkg}" in trusted && v.knownAs == null) Risk.NONE else v.risk

    private fun certSha1(p: PackageInfo): Set<String> = runCatching {
        val sigs = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        else @Suppress("DEPRECATION") p.signatures
        sigs?.map { s -> MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02X".format(it) } }?.toSet() ?: emptySet()
    }.getOrDefault(emptySet())

    private fun enabledAccessibility(ctx: Context): List<String> =
        (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(':').filter { it.isNotBlank() }
            .map { normalise(it) }

    private fun enabledListeners(ctx: Context): List<String> =
        (Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: "").split(':').filter { it.isNotBlank() }
            .map { normalise(it) }

    private fun normalise(component: String) = component.substringBefore('/') + "/"

    private fun usageAccess(ctx: Context, uid: Int, pkg: String): Boolean = runCatching {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, pkg)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, pkg)
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false) && uid != Process.myUid()
}
