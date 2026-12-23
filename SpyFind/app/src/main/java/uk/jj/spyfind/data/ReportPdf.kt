// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.data

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import uk.jj.spyfind.R
import uk.jj.spyfind.core.Checklists
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.core.SweepState
import uk.jj.spyfind.ui.Fmt
import uk.jj.spyfind.ui.kindFromName
import java.io.File

/** Builds a tidy A4 PDF report on the phone and hands it to the share sheet. */
object ReportPdf {
    sealed class Block {
        data class Heading(val text: String) : Block()
        data class Para(val text: String) : Block()
        data class Item(val title: String, val detail: String, val status: String, val color: Int) : Block()
        data class Photo(val file: File, val caption: String) : Block()
    }

    private const val W = 595
    private const val H = 842
    private const val M = 44f
    private const val NAVY = 0xFF0B1222.toInt()
    private const val CYAN = 0xFF0891B2.toInt()

    fun riskColour(r: Risk) = when (r) { Risk.HIGH -> 0xFFE11D48.toInt(); Risk.MEDIUM -> 0xFFD97706.toInt(); Risk.LOW -> CYAN; Risk.NONE -> 0xFF059669.toInt() }
    fun riskLabel(r: Risk) = when (r) { Risk.HIGH -> "HIGH RISK"; Risk.MEDIUM -> "CHECK IT"; Risk.LOW -> "LOW"; Risk.NONE -> "CLEAR" }

    /** Reports older than this are removed; newer ones stay so a share that's still being read keeps working. */
    private const val KEEP_MS = 60 * 60_000L

    fun reportsDir(ctx: Context) = File(ctx.cacheDir, "reports")

    /** Removes every report copy kept in the cache (used when History is cleared). */
    fun clearReports(ctx: Context) { reportsDir(ctx).listFiles()?.forEach { it.delete() } }

    fun build(ctx: Context, title: String, subtitle: String, blocks: List<Block>): File {
        val doc = PdfDocument()
        try {
            return buildInto(ctx, doc, title, subtitle, blocks)
        } finally {
            runCatching { doc.close() }
        }
    }

    private fun buildInto(ctx: Context, doc: PdfDocument, title: String, subtitle: String, blocks: List<Block>): File {
        val display = ResourcesCompat.getFont(ctx, R.font.space_grotesk_bold) ?: Typeface.DEFAULT_BOLD
        val body = ResourcesCompat.getFont(ctx, R.font.inter_regular) ?: Typeface.DEFAULT
        val bodyBold = ResourcesCompat.getFont(ctx, R.font.inter_semibold) ?: Typeface.DEFAULT_BOLD
        var pageNo = 0
        lateinit var page: PdfDocument.Page
        lateinit var c: Canvas
        var y = 0f

        fun footer() {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = 0xFF8A9BB8.toInt(); typeface = body }
            c.drawText("SpyFind report · made on this phone, nothing was uploaded · page $pageNo", M, H - 22f, p)
        }
        fun newPage() {
            if (pageNo > 0) { footer(); doc.finishPage(page) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            c = page.canvas
            if (pageNo == 1) {
                c.drawRect(0f, 0f, W.toFloat(), 118f, Paint().apply { color = NAVY })
                c.drawRect(0f, 116f, W.toFloat(), 120f, Paint().apply { color = CYAN })
                val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26f; color = Color.WHITE; typeface = display }
                c.drawText("Spy", M, 58f, tp)
                val spyW = tp.measureText("Spy")
                c.drawText("Find", M + spyW, 58f, tp.apply { color = 0xFF22D3EE.toInt() })
                c.drawText(title, M, 86f, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f; color = Color.WHITE; typeface = bodyBold })
                c.drawText(subtitle, M, 104f, TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = 0xFFB8C4DA.toInt(); typeface = body })
                y = 148f
            } else y = M
        }
        fun ensure(h: Float) { if (y + h > H - 50f) newPage() }
        fun layout(text: String, size: Float, tf: Typeface, color: Int, width: Int): StaticLayout {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = tf; this.color = color }
            return StaticLayout.Builder.obtain(text, 0, text.length, tp, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).build()
        }
        fun draw(l: StaticLayout, x: Float) { c.save(); c.translate(x, y); l.draw(c); c.restore(); y += l.height }

        newPage()
        val contentW = (W - 2 * M).toInt()
        for (b in blocks) when (b) {
            is Block.Heading -> {
                val l = layout(b.text.uppercase(), 10f, bodyBold, CYAN, contentW)
                ensure(l.height + 24f); y += 12f; draw(l, M)
                c.drawLine(M, y + 4f, W - M, y + 4f, Paint().apply { color = 0xFFD5DEEB.toInt(); strokeWidth = 0.8f }); y += 12f
            }
            is Block.Para -> { val l = layout(b.text, 10f, body, NAVY, contentW); ensure(l.height + 6f); draw(l, M); y += 6f }
            is Block.Item -> {
                val badgeW = 70f
                val t = layout(b.title, 11f, bodyBold, NAVY, (contentW - badgeW - 10).toInt())
                val d = layout(b.detail, 9f, body, 0xFF5A6A86.toInt(), (contentW - badgeW - 10).toInt())
                val h = t.height + d.height + 14f
                ensure(h)
                c.drawRoundRect(RectF(M - 6f, y - 2f, W - M + 6f, y + h - 6f), 8f, 8f, Paint().apply { color = 0xFFF3F6FB.toInt() })
                val badge = RectF(W - M - badgeW, y + 2f, W - M, y + 18f)
                c.drawRoundRect(badge, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = b.color; alpha = 40 })
                val bp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 7.5f; color = b.color; typeface = bodyBold; textAlign = Paint.Align.CENTER }
                c.drawText(b.status, badge.centerX(), badge.centerY() + 2.6f, bp)
                y += 2f; draw(t, M); y += 2f; draw(d, M); y += 12f
            }
            is Block.Photo -> {
                val bmp = runCatching {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    BitmapFactory.decodeFile(b.file.absolutePath, opts)
                }.getOrNull() ?: continue
                val w = 240f
                val h = w * bmp.height / bmp.width
                ensure(h + 30f)
                c.drawBitmap(bmp, null, RectF(M, y, M + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
                y += h + 4f
                draw(layout(b.caption, 8.5f, body, 0xFF5A6A86.toInt(), w.toInt()), M); y += 10f
            }
        }
        footer(); doc.finishPage(page)
        val dir = reportsDir(ctx).apply { mkdirs() }
        // Only expire old copies; a report shared a moment ago may still be being read by the other app.
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { if (now - it.lastModified() > KEEP_MS || it.name.endsWith(".part")) it.delete() }
        val out = File(dir, "SpyFind-report-$now.pdf")
        val tmp = File(dir, out.name + ".part")
        try {
            tmp.outputStream().use { doc.writeTo(it) }
            if (!tmp.renameTo(out)) error("Couldn't finish the report file")
        } catch (t: Throwable) {
            tmp.delete(); throw t
        }
        return out
    }

    /** Returns false if the share sheet couldn't be opened. */
    fun share(ctx: Context, f: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    /** Every row is included; pages are added as needed. */
    fun scanBlocks(rows: List<SavedDevice>): List<Block> = rows.map { d ->
        val r = runCatching { Risk.valueOf(d.risk) }.getOrDefault(Risk.NONE)
        Block.Item(d.title, listOfNotNull(kindFromName(d.kind).label, d.distance.takeIf { it.isNotBlank() }).joinToString(" · ") +
            if (r.rank >= 2 && d.reasons.isNotEmpty()) "\n" + d.reasons.joinToString(" ") else "", riskLabel(r), riskColour(r))
    }

    /** Report for a saved scan from History. */
    fun forScan(ctx: Context, row: ScanRecordRow, list: List<SavedDevice>, typeLabel: String): File {
        val summary = if (row.type == "apps")
            "${row.total} apps checked · ${list.size} listed · ${if (row.flagged > 0) "${row.flagged} needed a look" else "nothing suspicious"}."
        else "${list.size} found · ${if (row.flagged > 0) "${row.flagged} needed a look" else "nothing suspicious"}."
        val blocks = mutableListOf<Block>(
            Block.Heading("Summary"),
            Block.Para(summary),
            Block.Heading("Results")
        ) + scanBlocks(list)
        return build(ctx, typeLabel, Fmt.whenText(row.ts), blocks)
    }

    /** Report for a room or car sweep, with any scans run during it. */
    fun forSweep(ctx: Context, sweep: Db.SweepRow): File {
        val st = SweepState.fromJson(sweep.json, sweep.kind)
        val type = Checklists.byId(st.room)
        val db = Db.get(ctx)
        val blocks = mutableListOf<Block>()
        blocks += Block.Heading("Summary")
        blocks += Block.Para("${st.checked(type)} of ${type.items.size} places checked · ${st.suspicious(type)} marked suspicious." +
            (if (st.place.isNotBlank()) "\nLocation: ${st.place}" else ""))
        blocks += Block.Heading("Checklist")
        // Notes and photos only go in for spots still marked suspicious, the same as the screen shows.
        type.items.forEach { item ->
            val s = st.items[item.id] ?: uk.jj.spyfind.core.ItemState()
            val (label, colour) = when (s.status) { 1 -> "CLEAR" to riskColour(Risk.NONE); 2 -> "SUSPICIOUS" to riskColour(Risk.HIGH); else -> "NOT CHECKED" to 0xFF8A9BB8.toInt() }
            blocks += Block.Item(item.title, if (s.status == 2) s.note else "", label, colour)
        }
        val photos = type.items.mapNotNull { item ->
            st.items[item.id]?.takeIf { it.status == 2 }?.photo?.takeIf { it.isNotBlank() }?.let { File(it) to item.title }
        }.filter { it.first.exists() }
        if (photos.isNotEmpty()) {
            blocks += Block.Heading("Photos")
            photos.forEach { (f, t) -> blocks += Block.Photo(f, t) }
        }
        // Scans belong to this sweep only: the ones run from its own tools, or picked once on the
        // first export from a bounded window and then remembered, so re-exporting gives the same report.
        var linked = db.sweepScanIds(sweep.id)
        if (linked.isEmpty()) {
            val others = db.linkedScanIds(sweep.id)
            val since = sweep.ts - 60 * 60_000L
            val until = System.currentTimeMillis()
            linked = listOf("bluetooth", "trackers", "wifi").mapNotNull { db.latestScanId(it, since, until, others) }
            if (linked.isNotEmpty()) db.setSweepScans(sweep.id, linked)
        }
        val linkedScans = linked.mapNotNull { db.scan(it) }
        listOf("bluetooth" to "Bluetooth scan", "trackers" to "Tracker scan", "wifi" to "Wi-Fi camera scan").forEach { (k, label) ->
            linkedScans.filter { it.first.type == k }.maxByOrNull { it.first.ts }?.let { (row, list) ->
                blocks += Block.Heading("$label · ${Fmt.time(row.ts)}")
                val flagged = list.filter { (runCatching { Risk.valueOf(it.risk) }.getOrDefault(Risk.NONE)).rank >= 2 }
                blocks += Block.Para("${list.size} found · ${flagged.size} needed a look." +
                    if (flagged.isEmpty() && list.size > 10) " The first 10 of ${list.size} are listed; the full scan is in History." else "")
                blocks += scanBlocks(flagged.ifEmpty { list.take(10) })
            }
        }
        return build(ctx, "${type.title} sweep", Fmt.whenText(sweep.ts), blocks)
    }
}
