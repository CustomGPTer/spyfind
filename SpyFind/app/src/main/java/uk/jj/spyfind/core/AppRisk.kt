// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.core

import org.json.JSONObject

/** Facts gathered about one installed app. */
data class AppFacts(
    val pkg: String,
    val label: String,
    val system: Boolean,
    val installer: String?,
    val hasLauncher: Boolean,
    val certSha1: Set<String>,
    val grantedPerms: Set<String>,
    val accessibility: Boolean,
    val deviceAdmin: Boolean,
    val notificationAccess: Boolean,
    val usageAccess: Boolean,
    val installedAt: Long,
    /** False when Android wouldn't say who installed the app (not the same as "outside a store"). */
    val installerKnown: Boolean = true
)

data class AppVerdict(val facts: AppFacts, val risk: Risk, val score: Int, val knownAs: String?, val reasons: List<String>)

data class Indicator(val name: String, val packages: Set<String>, val certs: Set<String>)

class IndicatorList(val version: String, val apps: List<Indicator>) {
    // One identifier can belong to several families, so every name is kept, not just the last one read.
    private val byPkg = HashMap<String, MutableList<Indicator>>().apply { apps.forEach { a -> a.packages.forEach { getOrPut(it) { mutableListOf() } += a } } }
    private val byCert = HashMap<String, MutableList<Indicator>>().apply { apps.forEach { a -> a.certs.forEach { getOrPut(it.uppercase()) { mutableListOf() } += a } } }
    fun byPackage(p: String): Indicator? = byPkg[p]?.let { merged(it) }
    fun byCertificate(c: String): Indicator? = byCert[c.uppercase()]?.let { merged(it) }
    val packageCount get() = byPkg.size
    /** Families that can actually be matched (they list at least one package or certificate). */
    val matchableCount get() = apps.count { it.packages.isNotEmpty() || it.certs.isNotEmpty() }

    private fun merged(list: List<Indicator>): Indicator =
        if (list.size == 1) list[0]
        else Indicator(list.map { it.name }.distinct().sorted().joinToString(" or "), list.flatMap { it.packages }.toSet(), list.flatMap { it.certs }.toSet())

    companion object {
        fun parse(json: String): IndicatorList {
            val o = JSONObject(json)
            val arr = o.getJSONArray("apps")
            val list = List(arr.length()) { i ->
                val a = arr.getJSONObject(i)
                fun set(k: String) = a.optJSONArray(k)?.let { j -> (0 until j.length()).map { j.getString(it) }.toSet() } ?: emptySet()
                Indicator(a.getString("n"), set("p"), set("c"))
            }
            return IndicatorList(o.optString("version"), list)
        }
    }
}

/**
 * Scores an installed app for spyware-like behaviour. A match on the public
 * stalkerware list is always high risk; otherwise it adds up the powers the app
 * holds that monitoring apps rely on, and explains each one.
 */
object AppRiskScorer {
    val STORES = setOf(
        "com.android.vending", "com.sec.android.app.samsungapps", "com.amazon.venezia", "com.huawei.appmarket",
        "com.xiaomi.market", "com.oppo.market", "com.heytap.market", "com.bbk.appstore", "org.fdroid.fdroid", "com.google.android.feedback"
    )
    private val BG_LOCATION = "android.permission.ACCESS_BACKGROUND_LOCATION"
    private val MIC = "android.permission.RECORD_AUDIO"
    private val CAMERA = "android.permission.CAMERA"
    private val SMS = setOf("android.permission.READ_SMS", "android.permission.RECEIVE_SMS")
    private val CALLS = setOf("android.permission.READ_CALL_LOG", "android.permission.PROCESS_OUTGOING_CALLS")
    private val CONTACTS = "android.permission.READ_CONTACTS"

    fun score(f: AppFacts, list: IndicatorList?): AppVerdict {
        val known = list?.byPackage(f.pkg) ?: f.certSha1.firstNotNullOfOrNull { list?.byCertificate(it) }
        if (known != null) {
            return AppVerdict(f, Risk.HIGH, 100, known.name, listOf(
                "Matches known stalkerware (${known.name}) on the public stalkerware list.",
                "Apps like this secretly pass on messages, location, calls and photos to whoever installed them."
            ))
        }
        val reasons = mutableListOf<String>()
        var s = 0
        if (f.accessibility) { s += 3; reasons += "It has Accessibility access – it can read everything on screen and act as you. Spyware relies on this." }
        if (f.deviceAdmin) { s += 3; reasons += "It is a device administrator – this makes it hard to uninstall." }
        if (f.notificationAccess) { s += 2; reasons += "It can read all your notifications, including messages." }
        if (!f.hasLauncher) { s += 2; reasons += "It has no icon in the app drawer. Plug-ins and helper apps often don't, but hidden spyware does this too." }
        // Only a confirmed installer counts. If Android wouldn't say, that isn't evidence either way.
        val sideloaded = f.installerKnown && (f.installer == null || f.installer !in STORES)
        if (sideloaded) { s += 2; reasons += if (f.installer == null) "It wasn't installed from an app store." else "It was installed outside an app store (by ${f.installer})." }
        if (!f.installerKnown) reasons += "Android didn't say where it was installed from."
        if (BG_LOCATION in f.grantedPerms) { s += 2; reasons += "It can track your location in the background." }
        if (MIC in f.grantedPerms) { s += 1; reasons += "It can use the microphone." }
        if (CAMERA in f.grantedPerms) { s += 1; reasons += "It can use the camera." }
        if (f.grantedPerms.any { it in SMS }) { s += 2; reasons += "It can read your text messages." }
        if (f.grantedPerms.any { it in CALLS }) { s += 2; reasons += "It can read your call history." }
        if (CONTACTS in f.grantedPerms) { s += 1; reasons += "It can read your contacts." }
        if (f.usageAccess) { s += 1; reasons += "It can see which apps you use and when." }
        // An ordinary, visible store app with a couple of powers is normal.
        if (f.installerKnown && !sideloaded && f.hasLauncher) s -= 2
        // A warning needs at least one power that monitoring actually relies on; a hidden icon
        // or an unknown install source on its own is not enough.
        val strong = f.accessibility || f.deviceAdmin || f.notificationAccess || BG_LOCATION in f.grantedPerms ||
            f.grantedPerms.any { it in SMS } || f.grantedPerms.any { it in CALLS } || MIC in f.grantedPerms || CAMERA in f.grantedPerms
        val risk = when {
            s >= 8 && strong -> Risk.HIGH
            s >= 5 && strong -> Risk.MEDIUM
            s >= 3 -> Risk.LOW
            else -> Risk.NONE
        }
        return AppVerdict(f, risk, s, null, reasons)
    }
}
