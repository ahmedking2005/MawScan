package com.ahmed.mawscan.scan

import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream

/** Builds an A4-proportioned PDF from page bitmaps (one image per page). */
object PdfExport {

    fun export(pages: List<Bitmap>, outFile: File): Boolean {
        if (pages.isEmpty()) return false
        val doc = PdfDocument()
        try {
            pages.forEachIndexed { idx, bmp ->
                // A4 at ~150 dpi.
                val pageW = 1240
                val pageH = 1754
                val info = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val page = doc.startPage(info)
                val canvas = page.canvas
                canvas.drawColor(android.graphics.Color.WHITE)
                val scale = minOf(pageW.toFloat() / bmp.width, pageH.toFloat() / bmp.height)
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val left = (pageW - dw) / 2
                val top = (pageH - dh) / 2
                val dest = android.graphics.RectF(left, top, left + dw, top + dh)
                canvas.drawBitmap(bmp, null, dest, null)
                doc.finishPage(page)
            }
            FileOutputStream(outFile).use { doc.writeTo(it) }
            return true
        } catch (e: Exception) {
            return false
        } finally {
            doc.close()
        }
    }
}
