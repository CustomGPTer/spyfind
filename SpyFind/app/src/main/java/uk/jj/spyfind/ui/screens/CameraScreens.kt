// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.screens

import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import uk.jj.spyfind.ble.Perms
import uk.jj.spyfind.core.GlintDetector
import uk.jj.spyfind.core.GlintTracker
import uk.jj.spyfind.core.Tracked
import uk.jj.spyfind.ui.components.Segmented
import uk.jj.spyfind.ui.theme.SF
import java.util.concurrent.Executors

enum class CamMode { LENS, INFRARED }

/** Latest analysis output, shared between the analyser thread and the UI. */
private class CamState {
    @Volatile var points: List<Tracked> = emptyList()
    @Volatile var frameW = 3
    @Volatile var frameH = 4
    @Volatile var rotation = 90
    @Volatile var sceneMean = 128f
    @Volatile var strobe = true
    @Volatile var lastToggle = 0L
}

private val filterColours = listOf(Color.Transparent, Color(0xFFFF2D2D), Color(0xFF2DFF2D), Color(0xFF2D6BFF), Color(0xFF9E9E9E))
private val filterNames = listOf("No colour", "Red", "Green", "Blue", "Grey")

@Composable
fun CameraFinderScreen(startMode: CamMode, onBack: () -> Unit, nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = SF.c
    var granted by remember { mutableStateOf(Perms.granted(ctx, Manifest.permission.CAMERA)) }
    val tick = rememberResumeTick()
    LaunchedEffect(tick) { granted = Perms.granted(ctx, Manifest.permission.CAMERA) }
    var mode by rememberSaveable { mutableStateOf(startMode) }

    if (!granted) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
            uk.jj.spyfind.ui.components.TopBar(if (mode == CamMode.LENS) "Lens finder" else "Infrared finder", onBack)
            BlockerCard(Blocker.CAMERA) { granted = Perms.granted(ctx, Manifest.permission.CAMERA) }
        }
        return
    }

    val lifecycle = LocalLifecycleOwner.current
    val state = remember { CamState() }
    var front by rememberSaveable(mode) { mutableStateOf(mode == CamMode.INFRARED) }
    var strobe by rememberSaveable { mutableStateOf(true) }
    var torch by rememberSaveable { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(1) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var uiTick by remember { mutableFloatStateOf(0f) }
    val previewView = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val tracker = remember(mode, front) { GlintTracker() }
    // Strobe detection only runs when the torch really can blink: lens mode, torch switched on,
    // and a camera that has a flash. Otherwise it falls back to steady-light detection.
    val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
    val strobing = strobe && torch && hasFlash && mode == CamMode.LENS
    state.strobe = strobing
    LaunchedEffect(strobing) { tracker.clear(); state.points = emptyList() }

    // Bind the camera.
    DisposableEffect(mode, front) {
        uk.jj.spyfind.watch.SelfCamera.inUse = true
        val exec = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(ctx)
        var disposed = false
        var bound: Array<androidx.camera.core.UseCase> = emptyArray()
        future.addListener({
            if (disposed) return@addListener // left the screen before the camera was ready
            val provider = runCatching { future.get() }.getOrElse {
                Toast.makeText(ctx, "The camera couldn't start. Close other camera apps and try again.", Toast.LENGTH_LONG).show()
                return@addListener
            }
            val sel = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
            val preview = Preview.Builder().setResolutionSelector(sel).build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis = ImageAnalysis.Builder().setResolutionSelector(sel)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(exec) { img ->
                try {
                    val plane = img.planes[0]
                    val buf = plane.buffer
                    val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                    val res = if (mode == CamMode.LENS) GlintDetector.detect(bytes, img.width, img.height, plane.rowStride)
                    else GlintDetector.detect(bytes, img.width, img.height, plane.rowStride, minPeak = 200, minContrast = 55)
                    val torchOn = camera?.cameraInfo?.torchState?.value == TorchState.ON
                    val settling = System.currentTimeMillis() - state.lastToggle < 110
                    if (!settling) state.points = tracker.update(res.blobs, torchOn, state.strobe)
                    state.frameW = img.width; state.frameH = img.height
                    state.rotation = img.imageInfo.rotationDegrees
                    state.sceneMean = res.sceneMean
                } catch (_: Exception) {
                } finally { img.close() }
            }
            val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            runCatching {
                provider.unbindAll()
                camera = provider.bindToLifecycle(lifecycle, selector, preview, analysis)
                bound = arrayOf(preview, analysis)
            }.onFailure { Toast.makeText(ctx, "Couldn't open that camera.", Toast.LENGTH_SHORT).show() }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            disposed = true
            runCatching { camera?.cameraControl?.enableTorch(false) }
            // Never wait on the camera here: only release what this screen bound, if it got that far.
            if (future.isDone && bound.isNotEmpty()) runCatching { future.get().unbind(*bound) }
            exec.shutdown()
            camera = null
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ uk.jj.spyfind.watch.SelfCamera.inUse = false }, 1500)
        }
    }

    // Torch: steady or strobing (lens mode, back camera only).
    LaunchedEffect(camera, mode, strobe, torch, front) {
        val cam = camera ?: return@LaunchedEffect
        val canTorch = cam.cameraInfo.hasFlashUnit() && mode == CamMode.LENS
        if (!canTorch || !torch) { runCatching { cam.cameraControl.enableTorch(false) }; return@LaunchedEffect }
        if (!strobe) { runCatching { cam.cameraControl.enableTorch(true) }; return@LaunchedEffect }
        var on = false
        while (true) {
            on = !on
            state.lastToggle = System.currentTimeMillis()
            runCatching { cam.cameraControl.enableTorch(on) }
            delay(if (on) 260 else 200)
        }
    }
    // Refresh the overlay ~15 times a second.
    LaunchedEffect(Unit) { while (true) { delay(66); uiTick += 1f } }

    val scanT = rememberInfiniteTransition(label = "scan")
    val beam by scanT.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Reverse), label = "beam")
    val ring by scanT.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "ring")

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        if (mode == CamMode.INFRARED && filter > 0) Box(Modifier.fillMaxSize().background(filterColours[filter].copy(alpha = 0.32f)))

        // Detections overlay.
        @Suppress("UNUSED_EXPRESSION") uiTick
        val points = state.points
        val showAll = mode == CamMode.INFRARED || !strobing
        Canvas(Modifier.fillMaxSize()) {
            // scanning beam
            val by = size.height * (0.12f + 0.66f * beam)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, p.accent.copy(alpha = 0.18f), Color.Transparent), by - 60f, by + 60f),
                topLeft = Offset(0f, by - 60f), size = androidx.compose.ui.geometry.Size(size.width, 120f))
            drawLine(p.accent.copy(alpha = 0.55f), Offset(0f, by), Offset(size.width, by), 2f)
            // map frame -> screen
            val rot = state.rotation
            val iw = if (rot % 180 == 0) state.frameW.toFloat() else state.frameH.toFloat()
            val ih = if (rot % 180 == 0) state.frameH.toFloat() else state.frameW.toFloat()
            val scale = maxOf(size.width / iw, size.height / ih)
            val ox = (size.width - iw * scale) / 2f; val oy = (size.height - ih * scale) / 2f
            for (pt in points) {
                if (!pt.confirmed && !(showAll && pt.score >= 2f)) continue
                var (nx, ny) = when (rot) { 90 -> (1f - pt.y) to pt.x; 180 -> (1f - pt.x) to (1f - pt.y); 270 -> pt.y to (1f - pt.x); else -> pt.x to pt.y }
                if (front) nx = 1f - nx
                val c = Offset(ox + nx * iw * scale, oy + ny * ih * scale)
                val col = if (pt.confirmed && strobing) Color(0xFFFF3B55) else p.warn
                drawCircle(col.copy(alpha = 0.9f), 34f, c, style = Stroke(4f))
                drawCircle(col.copy(alpha = 0.5f * (1f - ring)), 34f + 40f * ring, c, style = Stroke(3f))
                drawCircle(col, 5f, c)
            }
        }

        // Top bar.
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.Rounded.Close, "Close", onClick = onBack)
            Spacer(Modifier.weight(1f))
            val found = points.count { it.confirmed || (showAll && it.score >= 2f) }
            Text(
                when {
                    found > 0 && strobing -> if (found == 1) "1 possible lens" else "$found possible lenses"
                    found > 0 -> if (found == 1) "1 bright spot" else "$found bright spots"
                    mode == CamMode.INFRARED && state.sceneMean > 95f -> "Too bright – dim the lights"
                    mode == CamMode.LENS && strobing -> "Torch strobing – lens glints blink"
                    mode == CamMode.LENS && camera != null && !hasFlash -> "No torch on this camera – look for sparkles"
                    mode == CamMode.LENS && !torch -> "Torch off – look for small sparkles"
                    mode == CamMode.LENS -> "Look for small sparkles"
                    else -> "Look for glowing dots"
                },
                style = MaterialTheme.typography.labelLarge, color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                    .border(1.dp, (if (found > 0) Color(0xFFFF3B55) else p.accent).copy(alpha = 0.7f), RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
            Spacer(Modifier.weight(1f))
            RoundIcon(Icons.AutoMirrored.Rounded.HelpOutline, "Help") { nav(if (mode == CamMode.LENS) "help/lens" else "help/infrared") }
        }

        // Bottom controls.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f), Color.Black.copy(alpha = 0.9f))))
                .navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (mode == CamMode.INFRARED) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    filterColours.forEachIndexed { i, c ->
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (i == 0) Color.Black.copy(alpha = 0.4f) else c)
                                .border(if (filter == i) 3.dp else 1.dp, if (filter == i) Color.White else Color.White.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                // Spoken name and selected state for screen readers.
                                .selectable(selected = filter == i, role = Role.RadioButton) { filter = i }
                                .semantics { contentDescription = filterNames.getOrElse(i) { "Filter" } + " filter" },
                            contentAlignment = Alignment.Center
                        ) { if (i == 0) Text("Off", style = MaterialTheme.typography.labelMedium, color = Color.White) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Point a TV remote at the camera and press a button – if you see it flash, this camera can see infrared.",
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
            } else {
                Text("Turn the room lights down and sweep slowly. A lens throws the torch light straight back as a sharp sparkle.",
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(14.dp))
            Segmented(listOf("Lens detection", "Infrared detection"), mode.ordinal) { i -> mode = CamMode.entries[i]; tracker.clear() }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                if (mode == CamMode.LENS) {
                    RoundIcon(if (torch) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, "Torch", active = torch) { torch = !torch }
                } else {
                    RoundIcon(Icons.Rounded.Cameraswitch, "Switch camera") { front = !front }
                }
                Box(
                    Modifier.size(76.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).border(3.dp, Color.White, CircleShape)
                        .clickable { snapshot(ctx, previewView, points.filter { it.confirmed || (showAll && it.score >= 2f) }, front, state) },
                    contentAlignment = Alignment.Center
                ) { Box(Modifier.size(58.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.CameraAlt, "Save a photo", tint = Color.Black) } }
                if (mode == CamMode.LENS) {
                    RoundIcon(Icons.Rounded.FlashlightOn, if (strobe) "Strobe on" else "Strobe off", active = strobe && torch && hasFlash) { strobe = !strobe; tracker.clear() }
                } else {
                    Box(Modifier.size(48.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (mode == CamMode.LENS) when {
                    strobing -> "Strobe on – only spots that blink with the torch are marked"
                    camera != null && !hasFlash -> "This camera has no torch – every sharp sparkle is marked as a possible reflection"
                    !torch -> "Torch off – every sharp sparkle is marked as a possible reflection"
                    else -> "Steady torch – every sharp sparkle is marked"
                }
                else if (front) "Using the front camera – best for infrared" else "Using the back camera",
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val p = SF.c
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(15.dp))
            .background(if (active) p.accent.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.5f))
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(15.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, tint = if (active) Color(0xFF03141C) else Color.White) }
}

/** Saves what's on screen, with the marked spots, to Pictures/SpyFind. */
private fun snapshot(ctx: Context, view: PreviewView, points: List<Tracked>, front: Boolean, st: CamState) {
    val bmp = view.bitmap?.copy(Bitmap.Config.ARGB_8888, true) ?: run {
        Toast.makeText(ctx, "Camera isn't ready yet.", Toast.LENGTH_SHORT).show(); return
    }
    val c = android.graphics.Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = Color(0xFFFF3B55).toArgb() }
    val rot = st.rotation
    val iw = if (rot % 180 == 0) st.frameW.toFloat() else st.frameH.toFloat()
    val ih = if (rot % 180 == 0) st.frameH.toFloat() else st.frameW.toFloat()
    val scale = maxOf(bmp.width / iw, bmp.height / ih)
    val ox = (bmp.width - iw * scale) / 2f; val oy = (bmp.height - ih * scale) / 2f
    // Draws exactly the markers that were on screen (the caller passes the same selection).
    points.forEach { pt ->
        var (nx, ny) = when (rot) { 90 -> (1f - pt.y) to pt.x; 180 -> (1f - pt.x) to (1f - pt.y); 270 -> pt.y to (1f - pt.x); else -> pt.x to pt.y }
        if (front) nx = 1f - nx
        c.drawCircle(ox + nx * iw * scale, oy + ny * ih * scale, 40f, paint)
    }
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "SpyFind_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SpyFind")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    val ok = uri != null && runCatching { ctx.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) } == true }.getOrDefault(false)
    Toast.makeText(ctx, if (ok) "Saved to your gallery (Pictures/SpyFind)" else "Couldn't save the photo.", Toast.LENGTH_SHORT).show()
}
