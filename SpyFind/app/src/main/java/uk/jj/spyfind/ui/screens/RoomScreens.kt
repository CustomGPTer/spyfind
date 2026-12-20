// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bathtub
import androidx.compose.material.icons.rounded.Bed
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.House
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.spyfind.ble.Perms
import uk.jj.spyfind.core.Checklists
import uk.jj.spyfind.core.ItemState
import uk.jj.spyfind.core.SweepState
import uk.jj.spyfind.data.Db
import uk.jj.spyfind.data.ReportPdf
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.components.GhostButton
import uk.jj.spyfind.ui.components.IconTile
import uk.jj.spyfind.ui.components.Pill
import uk.jj.spyfind.ui.components.PrimaryButton
import uk.jj.spyfind.ui.components.SectionLabel
import uk.jj.spyfind.ui.components.SfCard
import uk.jj.spyfind.ui.components.TopBar
import uk.jj.spyfind.ui.theme.SF
import java.io.File

fun roomIcon(id: String): ImageVector = when (id) {
    "bedroom" -> Icons.Rounded.Bed
    "bathroom" -> Icons.Rounded.Bathtub
    "hotel" -> Icons.Rounded.Hotel
    "rental" -> Icons.Rounded.House
    "living" -> Icons.Rounded.Weekend
    "changing" -> Icons.Rounded.Checkroom
    "office" -> Icons.Rounded.Business
    "car" -> Icons.Rounded.DirectionsCar
    else -> Icons.Rounded.House
}

@Composable
fun RoomsScreen(onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val db = Db.get(ctx)
    val changes by db.changes.collectAsState()
    val recent by produceState(emptyList<Db.SweepRow>(), changes) {
        val loaded = withContext(Dispatchers.IO) { db.sweeps().take(6) }
        value = loaded
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Room Sweep", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text("Pick the space you're checking. SpyFind walks you through every usual hiding place and the right tool for each, then makes a report.",
                style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.padding(4.dp, 2.dp, 4.dp, 8.dp))
            Checklists.rooms.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { r ->
                        SfCard(Modifier.weight(1f), onClick = { nav("room/${r.id}?id=0") }, padding = 16.dp) {
                            IconTile(roomIcon(r.id), if (r.id == "car") p.accent2 else p.accent, 44.dp)
                            Spacer(Modifier.height(12.dp))
                            Text(r.title, style = MaterialTheme.typography.titleSmall)
                            Text(r.blurb, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (recent.isNotEmpty()) {
                SectionLabel("Recent sweeps")
                recent.forEach { s ->
                    val st = SweepState.fromJson(s.json, s.kind)
                    val t = Checklists.byId(st.room)
                    SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { nav("room/${t.id}?id=${s.id}") }, padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(roomIcon(t.id), p.accent, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.title + (if (st.place.isNotBlank()) " · ${st.place}" else ""), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text("${Fmt.whenText(s.ts)} · ${st.checked(t)}/${t.items.size} checked", style = MaterialTheme.typography.bodySmall)
                            }
                            if (st.suspicious(t) > 0) Pill("${st.suspicious(t)} suspicious", p.danger) else if (s.done) Pill("Done", p.ok)
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = p.faint)
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun RoomSweepScreen(roomId: String, sweepId: Long, onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    val db = Db.get(ctx)
    val type = remember(roomId) { Checklists.byId(roomId) }
    var id by rememberSaveable { mutableLongStateOf(sweepId) }
    var state by remember { mutableStateOf(SweepState(type.id, "", emptyMap())) }
    var loaded by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (id > 0) withContext(Dispatchers.IO) { db.sweep(id) }?.let { state = SweepState.fromJson(it.json, type.id) }
        loaded = true
    }
    fun save(done: Boolean = false) {
        val s = state
        scope.launch(Dispatchers.IO) { id = db.saveSweep(id, if (type.id == "car") "car" else "room", s.place, s.toJson(), done) }
    }
    fun set(itemId: String, f: (ItemState) -> ItemState) {
        state = state.copy(items = state.items + (itemId to f(state.items[itemId] ?: ItemState()))); save()
    }

    // Photos for suspicious spots.
    var photoFor by rememberSaveable { mutableStateOf<String?>(null) }
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val item = photoFor; val path = photoPath
        if (ok && item != null && path != null) set(item) { it.copy(photo = path) }
    }
    fun launchCamera(itemId: String) {
        val dir = File(ctx.filesDir, "photos").apply { mkdirs() }
        val f = File(dir, "spot_${System.currentTimeMillis()}.jpg")
        photoFor = itemId; photoPath = f.absolutePath
        takePicture.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f))
    }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val item = photoFor
        if (granted && item != null) launchCamera(item)
    }

    val checked = state.checked(type)
    val total = type.items.size
    val prog by animateFloatAsState(checked.toFloat() / total, tween(500), label = "prog")
    val suspicious = state.suspicious(type)

    Column(Modifier.fillMaxSize()) {
        TopBar(type.title + if (type.id == "car") "" else " sweep", onBack)
        if (!loaded) return@Column
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            SfCard(Modifier.fillMaxWidth(), highlight = if (suspicious > 0) p.danger else if (checked == total) p.ok else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.size(76.dp)) {
                            val sw = 7.dp.toPx()
                            drawArc(p.surfaceHi, 0f, 360f, false, style = Stroke(sw), topLeft = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2),
                                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw))
                            drawArc(if (suspicious > 0) p.danger else p.accent, -90f, 360f * prog, false, style = Stroke(sw, cap = StrokeCap.Round),
                                topLeft = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2), size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw))
                        }
                        Text("$checked/$total", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(when { suspicious > 0 -> "$suspicious marked suspicious"; checked == total -> "All checked"; else -> "${total - checked} places to check" },
                            style = MaterialTheme.typography.titleLarge, color = if (suspicious > 0) p.danger else p.text)
                        Text(type.intro, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.place, onValueChange = { state = state.copy(place = it.take(60)) },
                    label = { Text("Place name (optional)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.accent, unfocusedBorderColor = p.outline)
                )
                LaunchedEffect(state.place) { kotlinx.coroutines.delay(600); if (loaded && (state.place.isNotBlank() || id > 0)) save() }
            }
            SectionLabel("Tools for this check")
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                type.tools.forEach { t -> GhostButton(t.label, onClick = { nav(t.route) }) }
            }
            SectionLabel("Checklist")
            type.items.forEach { item ->
                val s = state.items[item.id] ?: ItemState()
                val open = expanded == item.id
                SfCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), padding = 14.dp,
                    highlight = when (s.status) { 2 -> p.danger; 1 -> p.ok; else -> null }, onClick = { expanded = if (open) null else item.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(when (s.status) { 1 -> p.ok; 2 -> p.danger; else -> Color.Transparent })
                            .border(1.5.dp, when (s.status) { 1 -> p.ok; 2 -> p.danger; else -> p.outline }, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                            when (s.status) {
                                1 -> Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                2 -> Icon(Icons.Rounded.PriorityHigh, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(item.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (s.photo.isNotBlank()) Icon(Icons.Rounded.CameraAlt, null, tint = p.muted, modifier = Modifier.size(18.dp))
                    }
                    AnimatedVisibility(open || s.status == 0) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            Text(item.tip, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Choice("Clear", s.status == 1, p.ok) { set(item.id) { it.copy(status = if (it.status == 1) 0 else 1) }; expanded = null }
                                Choice("Suspicious", s.status == 2, p.danger) { set(item.id) { it.copy(status = if (it.status == 2) 0 else 2) }; expanded = item.id }
                            }
                            if (s.status == 2) {
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(value = s.note, onValueChange = { v -> set(item.id) { it.copy(note = v.take(200)) } },
                                    label = { Text("What did you see?") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.danger, unfocusedBorderColor = p.outline))
                                Spacer(Modifier.height(10.dp))
                                GhostButton(if (s.photo.isBlank()) "Add a photo" else "Retake photo", Modifier.fillMaxWidth(), Icons.Rounded.CameraAlt, p.danger) {
                                    photoFor = item.id
                                    if (Perms.granted(ctx, Manifest.permission.CAMERA)) launchCamera(item.id) else camPerm.launch(Manifest.permission.CAMERA)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Finish and share report", Modifier.fillMaxWidth(), Icons.Rounded.PictureAsPdf) {
                scope.launch {
                    val f = withContext(Dispatchers.IO) {
                        id = db.saveSweep(id, if (type.id == "car") "car" else "room", state.place, state.toJson(), true)
                        db.sweep(id)?.let { ReportPdf.forSweep(ctx, it) }
                    }
                    if (f != null) ReportPdf.share(ctx, f) else Toast.makeText(ctx, "Couldn't make the report.", Toast.LENGTH_SHORT).show()
                }
            }
            if (suspicious > 0) {
                Spacer(Modifier.height(10.dp))
                GhostButton("What to do if you find something", Modifier.fillMaxWidth(), onClick = { nav("guide/found") })
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) Color.White else color,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) color else color.copy(alpha = 0.1f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 9.dp))
}
