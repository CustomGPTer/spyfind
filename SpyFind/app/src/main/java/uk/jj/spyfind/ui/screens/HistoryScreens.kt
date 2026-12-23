// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.SavedDevice
import uk.jj.spyfind.data.ScanRecordRow
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.Pill
import uk.jj.spyfind.ui.components.RiskBadge
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.kindFromName
import uk.jj.spyfind.ui.kindIcon
import uk.jj.spyfind.ui.theme.SF

@Composable
fun HistoryScreen(onBack: (() -> Unit)?, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val db = Db.get(ctx)
    val changes by db.changes.collectAsState()
    val sweeps by produceState(emptyList<Db.SweepRow>(), changes) {
        val loaded = withContext(Dispatchers.IO) { db.sweeps() }
        value = loaded
    }
    val rows by produceState(emptyList<ScanRecordRow>(), changes) {
        val loaded = withContext(Dispatchers.IO) { db.scans() }
        value = loaded
    }
    var confirm by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar("History", onBack) {
            // Shown whenever there's anything to clear, including room and car checks on their own.
            if (rows.isNotEmpty() || sweeps.isNotEmpty()) IconButton(onClick = { confirm = true }) { Icon(Icons.Rounded.DeleteOutline, "Clear history", tint = p.muted) }
        }
        if (rows.isEmpty() && sweeps.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconTile(Icons.Rounded.History, p.accent, 64.dp)
                    Spacer(Modifier.height(16.dp))
                    Text("No scans yet", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text("Every sweep you run is saved here on your phone, so you can look back at what was found.",
                        style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center)
                }
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            if (sweeps.isNotEmpty()) {
                item { SectionLabel("Room and car sweeps (${sweeps.size})") }
                items(sweeps, key = { "s" + it.id }) { sw ->
                    val st = uk.jj.spyfind.core.SweepState.fromJson(sw.json, sw.kind)
                    val t = uk.jj.spyfind.core.Checklists.byId(st.room)
                    val sus = st.suspicious(t)
                    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { nav("room/${t.id}?id=${sw.id}") }, padding = 14.dp, highlight = if (sus > 0) p.danger else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(roomIcon(t.id), if (sus > 0) p.danger else p.accent, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.title + (if (st.place.isNotBlank()) " · ${st.place}" else ""), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text("${Fmt.whenText(sw.ts)} · ${st.checked(t)}/${t.items.size} checked", style = MaterialTheme.typography.bodySmall)
                            }
                            Pill(if (sus > 0) "$sus suspicious" else if (sw.done) "Done" else "In progress", if (sus > 0) p.danger else if (sw.done) p.ok else p.muted)
                        }
                    }
                }
            }
            rows.groupBy { Fmt.dayLabel(it.ts) }.forEach { (day, list) ->
                item(key = "h$day") { SectionLabel(day) }
                items(list, key = { it.id }) { r ->
                    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { nav("history/${r.id}") }, padding = 14.dp,
                        highlight = if (r.flagged > 0) p.warn else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(when (r.type) { "trackers" -> Icons.Rounded.Sell; "wifi" -> Icons.Rounded.Wifi; "apps" -> Icons.Rounded.BugReport; else -> Icons.Rounded.Bluetooth }, if (r.flagged > 0) p.warn else p.accent, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(scanTypeLabel(r.type), style = MaterialTheme.typography.titleSmall)
                                Text("${Fmt.time(r.ts)} · ${r.total} " + (if (r.type == "apps") "app${if (r.total == 1) "" else "s"} checked" else "device${if (r.total == 1) "" else "s"}"), style = MaterialTheme.typography.bodySmall)
                            }
                            Pill(if (r.flagged > 0) "${r.flagged} to check" else "All clear", if (r.flagged > 0) p.warn else p.ok)
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.faint)
                        }
                    }
                }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Clear history?") },
        text = { Text("This deletes every saved scan and every room and car check from this phone, with their photos and any report copies SpyFind made. " +
            "Photos you saved to your gallery and reports you shared elsewhere aren't affected. It can't be undone.") },
        confirmButton = { TextButton(onClick = {
            confirm = false
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { uk.jj.spyfind.data.Cleanup.clearHistory(ctx) }
        }) { Text("Clear", color = p.danger) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        containerColor = p.surface
    )
}

@Composable
fun HistoryDetailScreen(id: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val db = Db.get(ctx)
    val data by produceState<Pair<ScanRecordRow, List<SavedDevice>>?>(null, id) {
        val loaded = withContext(Dispatchers.IO) { db.scan(id) }
        value = loaded
    }
    Column(Modifier.fillMaxSize()) {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        TopBar("Saved scan", onBack) {
            IconButton(onClick = {
                val d = data ?: return@IconButton
                scope.launch {
                    val f = withContext(Dispatchers.IO) { runCatching { uk.jj.spyfind.data.ReportPdf.forScan(ctx, d.first, d.second, scanTypeLabel(d.first.type)) }.getOrNull() }
                    if (f == null || !uk.jj.spyfind.data.ReportPdf.share(ctx, f))
                        android.widget.Toast.makeText(ctx, "Couldn't make the report. Check your phone has free space, then try again.", android.widget.Toast.LENGTH_LONG).show()
                }
            }) { Icon(Icons.Rounded.PictureAsPdf, "Share as PDF", tint = p.accent) }
            IconButton(onClick = { db.deleteScan(id); onBack() }) { Icon(Icons.Rounded.DeleteOutline, "Delete", tint = p.muted) }
        }
        val (row, list) = data ?: return@Column
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                SfCard(Modifier.fillMaxWidth(), highlight = if (row.flagged > 0) p.warn else p.ok) {
                    Text(scanTypeLabel(row.type), style = MaterialTheme.typography.titleLarge)
                    Text(Fmt.whenText(row.ts), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Text((if (row.type == "apps") "${row.total} apps checked" else "${row.total} devices heard") + " · ${if (row.flagged > 0) "${row.flagged} needed a look" else "nothing suspicious"}",
                        style = MaterialTheme.typography.bodyMedium, color = if (row.flagged > 0) p.warn else p.ok)
                }
            }
            items(list) { d ->
                val r = runCatching { Risk.valueOf(d.risk) }.getOrDefault(Risk.NONE)
                SfCard(Modifier.fillMaxWidth(), padding = 14.dp, highlight = if (r.rank >= 2) p.risk(r) else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(kindIcon(kindFromName(d.kind)), if (r == Risk.NONE) p.accent else p.risk(r), 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text("${kindFromName(d.kind).label} · ${d.distance}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        RiskBadge(r)
                    }
                    if (r.rank >= 2 && d.reasons.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(d.reasons.joinToString(" "), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

fun scanTypeLabel(t: String) = when (t) { "trackers" -> "Tracker check"; "wifi" -> "Wi-Fi camera scan"; "apps" -> "Spyware app scan"; else -> "Bluetooth sweep" }
