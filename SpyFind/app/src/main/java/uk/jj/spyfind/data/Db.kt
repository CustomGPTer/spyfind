// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import uk.jj.spyfind.core.Sighting

data class TrustedDevice(val address: String, val label: String, val kind: String, val added: Long)

data class ScanRecordRow(val id: Long, val ts: Long, val type: String, val total: Int, val flagged: Int, val json: String)

data class SavedDevice(
    val address: String, val title: String, val kind: String, val brand: String?,
    val risk: String, val rssi: Int, val distance: String, val reasons: List<String>
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("a", address); put("t", title); put("k", kind); put("b", brand ?: ""); put("r", risk)
        put("s", rssi); put("d", distance); put("why", JSONArray(reasons))
    }

    companion object {
        fun fromJson(o: JSONObject) = SavedDevice(
            o.optString("a"), o.optString("t"), o.optString("k"), o.optString("b").ifEmpty { null },
            o.optString("r"), o.optInt("s"), o.optString("d"),
            o.optJSONArray("why")?.let { arr -> List(arr.length()) { arr.optString(it) } } ?: emptyList()
        )
    }
}

data class TrackerAlert(
    val id: Long, val key: String, val ts: Long, val model: String, val network: String,
    val places: Int, val minutes: Int, val confidence: String, val dismissed: Boolean
)

data class TrackerSummary(
    val key: String, val model: String, val network: String, val separated: Int,
    val firstSeen: Long, val lastSeen: Long, val count: Int, val lastRssi: Int
)

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "spyfind.db", null, 2) {

    private val _trusted = MutableStateFlow<Map<String, TrustedDevice>>(emptyMap())
    val trusted: StateFlow<Map<String, TrustedDevice>> = _trusted
    private val _changes = MutableStateFlow(0L)
    /** Bumped on any history / alert change so screens can refresh. */
    val changes: StateFlow<Long> = _changes

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sightings(id INTEGER PRIMARY KEY AUTOINCREMENT, k TEXT NOT NULL, ts INTEGER NOT NULL, lat REAL, lon REAL, rssi INTEGER, model TEXT, network TEXT, separated INTEGER)")
        db.execSQL("CREATE INDEX idx_sight_k ON sightings(k, ts)")
        db.execSQL("CREATE TABLE trusted(address TEXT PRIMARY KEY, label TEXT, kind TEXT, added INTEGER)")
        db.execSQL("CREATE TABLE scans(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, type TEXT, total INTEGER, flagged INTEGER, json TEXT)")
        db.execSQL("CREATE TABLE alerts(id INTEGER PRIMARY KEY AUTOINCREMENT, k TEXT, ts INTEGER, model TEXT, network TEXT, places INTEGER, minutes INTEGER, confidence TEXT, dismissed INTEGER DEFAULT 0)")
        createV2(db)
    }

    private fun createV2(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS sweeps(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, kind TEXT, place TEXT, json TEXT, done INTEGER DEFAULT 0)")
        db.execSQL("CREATE TABLE IF NOT EXISTS guard_events(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, what TEXT, ended INTEGER DEFAULT 0)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createV2(db)
    }

    // ---- Room / car sweeps (checklist state is stored as JSON) ----
    fun saveSweep(id: Long, kind: String, place: String, json: String, done: Boolean): Long {
        val cv = ContentValues().apply { put("kind", kind); put("place", place); put("json", json); put("done", if (done) 1 else 0) }
        val out = if (id > 0) { writableDatabase.update("sweeps", cv, "id=?", arrayOf(id.toString())); id }
        else writableDatabase.insert("sweeps", null, cv.apply { put("ts", System.currentTimeMillis()) })
        bump(); return out
    }

    data class SweepRow(val id: Long, val ts: Long, val kind: String, val place: String, val json: String, val done: Boolean)

    fun sweeps(): List<SweepRow> {
        val out = ArrayList<SweepRow>()
        readableDatabase.rawQuery("SELECT id,ts,kind,place,json,done FROM sweeps ORDER BY ts DESC LIMIT 200", null).use { c ->
            while (c.moveToNext()) out += SweepRow(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3) ?: "", c.getString(4) ?: "{}", c.getInt(5) == 1)
        }
        return out
    }

    fun sweep(id: Long): SweepRow? = sweeps().firstOrNull { it.id == id }

    fun deleteSweep(id: Long) { writableDatabase.delete("sweeps", "id=?", arrayOf(id.toString())); bump() }

    // ---- Camera & microphone alerts ----
    data class GuardEvent(val id: Long, val ts: Long, val what: String, val ended: Long)

    fun addGuardEvent(what: String): Long {
        val id = writableDatabase.insert("guard_events", null, ContentValues().apply { put("ts", System.currentTimeMillis()); put("what", what) })
        writableDatabase.delete("guard_events", "ts<?", arrayOf((System.currentTimeMillis() - 30L * 24 * 3600_000).toString()))
        bump(); return id
    }

    fun endGuardEvent(id: Long) {
        writableDatabase.update("guard_events", ContentValues().apply { put("ended", System.currentTimeMillis()) }, "id=?", arrayOf(id.toString())); bump()
    }

    fun guardEvents(): List<GuardEvent> {
        val out = ArrayList<GuardEvent>()
        readableDatabase.rawQuery("SELECT id,ts,what,ended FROM guard_events ORDER BY ts DESC LIMIT 200", null).use { c ->
            while (c.moveToNext()) out += GuardEvent(c.getLong(0), c.getLong(1), c.getString(2), c.getLong(3))
        }
        return out
    }

    fun clearGuardEvents() { writableDatabase.delete("guard_events", null, null); bump() }

    private fun bump() { _changes.value = System.currentTimeMillis() }

    // ---- Trusted devices ----
    fun loadTrusted() {
        val out = LinkedHashMap<String, TrustedDevice>()
        readableDatabase.rawQuery("SELECT address,label,kind,added FROM trusted ORDER BY added DESC", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = TrustedDevice(c.getString(0), c.getString(1), c.getString(2), c.getLong(3))
        }
        _trusted.value = out
    }

    fun trust(address: String, label: String, kind: String) {
        writableDatabase.insertWithOnConflict("trusted", null, ContentValues().apply {
            put("address", address); put("label", label); put("kind", kind); put("added", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
        loadTrusted()
    }

    fun untrust(address: String) {
        writableDatabase.delete("trusted", "address=?", arrayOf(address)); loadTrusted()
    }

    // ---- Scan history ----
    fun saveScan(type: String, devices: List<SavedDevice>, flagged: Int): Long {
        val arr = JSONArray().apply { devices.forEach { put(it.toJson()) } }
        val id = writableDatabase.insert("scans", null, ContentValues().apply {
            put("ts", System.currentTimeMillis()); put("type", type); put("total", devices.size)
            put("flagged", flagged); put("json", arr.toString())
        })
        bump(); return id
    }

    fun scans(): List<ScanRecordRow> {
        val out = ArrayList<ScanRecordRow>()
        readableDatabase.rawQuery("SELECT id,ts,type,total,flagged,'' FROM scans ORDER BY ts DESC LIMIT 200", null).use { c ->
            while (c.moveToNext()) out += ScanRecordRow(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3), c.getInt(4), "")
        }
        return out
    }

    fun scan(id: Long): Pair<ScanRecordRow, List<SavedDevice>>? {
        readableDatabase.rawQuery("SELECT id,ts,type,total,flagged,json FROM scans WHERE id=?", arrayOf(id.toString())).use { c ->
            if (!c.moveToFirst()) return null
            val row = ScanRecordRow(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3), c.getInt(4), c.getString(5))
            val arr = JSONArray(row.json)
            return row to List(arr.length()) { SavedDevice.fromJson(arr.getJSONObject(it)) }
        }
    }

    fun deleteScan(id: Long) { writableDatabase.delete("scans", "id=?", arrayOf(id.toString())); bump() }
    fun clearScans() { writableDatabase.delete("scans", null, null); writableDatabase.delete("sweeps", null, null); bump() }

    /** Latest saved scan of a type, for reports. */
    fun latestScan(type: String, since: Long): Pair<ScanRecordRow, List<SavedDevice>>? {
        readableDatabase.rawQuery("SELECT id FROM scans WHERE type=? AND ts>=? ORDER BY ts DESC LIMIT 1", arrayOf(type, since.toString())).use { c ->
            return if (c.moveToFirst()) scan(c.getLong(0)) else null
        }
    }

    // ---- Tracker Watch sightings ----
    fun addSighting(key: String, ts: Long, lat: Double?, lon: Double?, rssi: Int, model: String, network: String, separated: Boolean?) {
        writableDatabase.insert("sightings", null, ContentValues().apply {
            put("k", key); put("ts", ts); if (lat != null) put("lat", lat); if (lon != null) put("lon", lon)
            put("rssi", rssi); put("model", model); put("network", network)
            put("separated", when (separated) { true -> 1; false -> 0; null -> -1 })
        })
    }

    fun sightings(key: String, since: Long): List<Sighting> {
        val out = ArrayList<Sighting>()
        readableDatabase.rawQuery("SELECT ts,lat,lon,rssi FROM sightings WHERE k=? AND ts>=? ORDER BY ts", arrayOf(key, since.toString())).use { c ->
            while (c.moveToNext()) out += Sighting(c.getLong(0), if (c.isNull(1)) null else c.getDouble(1), if (c.isNull(2)) null else c.getDouble(2), c.getInt(3))
        }
        return out
    }

    fun trackerSummaries(since: Long): List<TrackerSummary> {
        val out = ArrayList<TrackerSummary>()
        readableDatabase.rawQuery(
            "SELECT k, MAX(model), MAX(network), MAX(separated), MIN(ts), MAX(ts), COUNT(*), " +
                "(SELECT rssi FROM sightings s2 WHERE s2.k=s.k ORDER BY ts DESC LIMIT 1) FROM sightings s WHERE ts>=? GROUP BY k ORDER BY MAX(ts) DESC",
            arrayOf(since.toString())
        ).use { c ->
            while (c.moveToNext()) out += TrackerSummary(c.getString(0), c.getString(1) ?: "Tracker", c.getString(2) ?: "", c.getInt(3), c.getLong(4), c.getLong(5), c.getInt(6), c.getInt(7))
        }
        return out
    }

    /** Location history is never kept longer than 24 hours. */
    fun pruneSightings(olderThan: Long) { writableDatabase.delete("sightings", "ts<?", arrayOf(olderThan.toString())) }
    fun clearSightings() { writableDatabase.delete("sightings", null, null); bump() }

    // ---- Alerts ----
    fun addAlert(key: String, model: String, network: String, places: Int, minutes: Int, confidence: String): Long {
        val id = writableDatabase.insert("alerts", null, ContentValues().apply {
            put("k", key); put("ts", System.currentTimeMillis()); put("model", model); put("network", network)
            put("places", places); put("minutes", minutes); put("confidence", confidence); put("dismissed", 0)
        })
        bump(); return id
    }

    fun lastAlertFor(key: String): Long {
        readableDatabase.rawQuery("SELECT MAX(ts) FROM alerts WHERE k=?", arrayOf(key)).use { c ->
            return if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        }
    }

    fun alerts(): List<TrackerAlert> {
        val out = ArrayList<TrackerAlert>()
        readableDatabase.rawQuery("SELECT id,k,ts,model,network,places,minutes,confidence,dismissed FROM alerts ORDER BY ts DESC LIMIT 100", null).use { c ->
            while (c.moveToNext()) out += TrackerAlert(c.getLong(0), c.getString(1), c.getLong(2), c.getString(3), c.getString(4), c.getInt(5), c.getInt(6), c.getString(7), c.getInt(8) == 1)
        }
        return out
    }

    fun alert(id: Long): TrackerAlert? = alerts().firstOrNull { it.id == id }

    fun dismissAlert(id: Long) {
        writableDatabase.update("alerts", ContentValues().apply { put("dismissed", 1) }, "id=?", arrayOf(id.toString())); bump()
    }

    fun clearAlerts() { writableDatabase.delete("alerts", null, null); bump() }

    fun notifyChanged() = bump()

    companion object {
        @Volatile private var inst: Db? = null
        fun get(ctx: Context): Db = inst ?: synchronized(this) {
            inst ?: Db(ctx.applicationContext).also { inst = it; it.loadTrusted() }
        }
    }
}
