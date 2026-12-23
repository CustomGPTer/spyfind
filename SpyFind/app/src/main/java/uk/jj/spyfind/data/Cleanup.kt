// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.data

import android.content.Context
import java.io.File

/** Removes private files that History no longer refers to. */
object Cleanup {
    private fun photosDir(ctx: Context) = File(ctx.filesDir, "photos")

    /** Clears saved scans and room/car checks, their photos and SpyFind's cached report copies. */
    fun clearHistory(ctx: Context) {
        Db.get(ctx).clearScans()
        photosDir(ctx).listFiles()?.forEach { it.delete() }
        ReportPdf.clearReports(ctx)
    }

    /** Deletes checklist photos that no saved sweep points to any more (left by older versions). */
    fun removeOrphanPhotos(ctx: Context) {
        val used = Db.get(ctx).sweeps().flatMap { row ->
            uk.jj.spyfind.core.SweepState.fromJson(row.json, row.kind).items.values.map { it.photo }
        }.filter { it.isNotBlank() }.map { File(it).absolutePath }.toSet()
        val cutoff = System.currentTimeMillis() - 60 * 60_000L // leave photos being taken right now
        photosDir(ctx).listFiles()?.forEach { f -> if (f.absolutePath !in used && f.lastModified() < cutoff) f.delete() }
    }
}
