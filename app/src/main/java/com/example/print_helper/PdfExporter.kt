package com.example.print_helper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object PdfExporter {
    // A4 size in points (72dpi): 595x842
    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842

    fun createSinglePageA4Pdf(context: Context, bitmap: Bitmap): File? {
        return try {
            val doc = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, 1).create()
            val page = doc.startPage(pageInfo)

            // Scale bitmap to fit page while keeping aspect
            val scale = minOf(
                A4_WIDTH_PT.toFloat() / bitmap.width,
                A4_HEIGHT_PT.toFloat() / bitmap.height
            )
            val targetWidth = bitmap.width * scale
            val targetHeight = bitmap.height * scale
            val left = ((A4_WIDTH_PT - targetWidth) / 2f)
            val top = ((A4_HEIGHT_PT - targetHeight) / 2f)

            val canvas = page.canvas
            canvas.drawColor(android.graphics.Color.WHITE)
            val rect = android.graphics.RectF(left, top, left + targetWidth, top + targetHeight)
            canvas.drawBitmap(bitmap, null, rect, null)

            doc.finishPage(page)

            val outDir = File(context.cacheDir, "pdfs")
            if (!outDir.exists()) outDir.mkdirs()
            val outFile = File(outDir, "export_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { fos ->
                doc.writeTo(fos)
            }
            doc.close()
            outFile
        } catch (e: Exception) {
            null
        }
    }

    fun getUriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}


