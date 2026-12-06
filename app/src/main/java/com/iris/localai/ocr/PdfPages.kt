package com.iris.localai.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream

/** RTA 文字掃描：copies a picked picture or PDF page into the app's cache as a PNG the vision model can read. */
object ScanSource {
    private fun dir(ctx: Context) = File(ctx.cacheDir, "scan").apply { mkdirs() }

    /** Longest side of a rendered PDF page; the engine scales it down again to its own vision size. */
    const val PDF_SIDE = 1600

    fun imageFromUri(ctx: Context, uri: Uri): File {
        val out = File(dir(ctx), "img_${System.currentTimeMillis()}")
        ctx.contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(out).use { input.copyTo(it) } }
            ?: throw IllegalStateException("cannot open $uri")
        return out
    }

    /** Copies the PDF once; returns the local copy and its page count. */
    fun pdfFromUri(ctx: Context, uri: Uri): Pair<File, Int> {
        val out = File(dir(ctx), "doc_${System.currentTimeMillis()}.pdf")
        ctx.contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(out).use { input.copyTo(it) } }
            ?: throw IllegalStateException("cannot open $uri")
        val pages = ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }
        return out to pages
    }

    /** Renders page [index] (0-based) of [pdf] on white at up to [PDF_SIDE] px. */
    fun renderPage(ctx: Context, pdf: File, index: Int): File =
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                r.openPage(index.coerceIn(0, r.pageCount - 1)).use { page ->
                    val scale = PDF_SIDE.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val out = File(dir(ctx), "page_${index + 1}_${System.currentTimeMillis()}.png")
                        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        out
                    } finally {
                        bmp.recycle()
                    }
                }
            }
        }
}
