package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.OpenableColumns
import com.example.data.model.PrintJob
import com.example.data.model.PricingCalculator
import com.example.data.model.ShopConfig
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.FileOutputStream

data class PickedDocumentInfo(
    val uriString: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val detectedPages: Int
)

object QrAndPrintUtils {

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            val dark = Color.parseColor("#0C1D37")
            val light = Color.WHITE
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix[x, y]) dark else light
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        }.getOrNull()
    }

    fun inspectPickedDocument(context: Context, uri: Uri): PickedDocumentInfo {
        var displayName = "Document.pdf"
        var sizeBytes = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/pdf"
        var pageCount = 1
        if (mime.contains("pdf", ignoreCase = true) || displayName.endsWith(".pdf", ignoreCase = true)) {
            runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageCount = renderer.pageCount.coerceAtLeast(1)
                    }
                }
            }
        }
        return PickedDocumentInfo(
            uriString = uri.toString(),
            fileName = displayName,
            mimeType = mime,
            sizeBytes = sizeBytes,
            detectedPages = pageCount
        )
    }

    /**
     * Prints a clean A4 shop counter QR poster using Android's native PrintManager.
     */
    fun printQrPoster(context: Context, config: ShopConfig, portalUrl: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val qrBitmap = generateQrBitmap(portalUrl, 520) ?: return

        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("PrintDesk_Counter_QR_Poster.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                val doc = PdfDocument()
                try {
                    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
                    val page = doc.startPage(pageInfo)
                    val c: Canvas = page.canvas

                    // Warm paper header bar
                    val navyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0C1D37") }
                    c.drawRect(0f, 0f, 595f, 165f, navyPaint)

                    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = 34f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText(config.shopName, 297.5f, 78f, titlePaint)

                    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#B9D0F8")
                        textSize = 15f
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText("SCAN QR TO UPLOAD & PRINT INSTANTLY", 297.5f, 114f, subPaint)
                    c.drawText("No WhatsApp · No Pendrive · Auto-deleted after ${config.autoDeleteHours}h", 297.5f, 140f, subPaint)

                    // QR card frame
                    val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#E4DED3")
                        style = Paint.Style.STROKE
                        strokeWidth = 3f
                    }
                    c.drawRoundRect(RectF(122f, 200f, 473f, 551f), 24f, 24f, framePaint)
                    c.drawBitmap(qrBitmap, null, RectF(147f, 225f, 448f, 526f), null)

                    // Rate summary
                    val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#0C1D37")
                        textSize = 18f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText("TRANSPARENT PRINT RATES", 297.5f, 605f, headingPaint)

                    val ratePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#334155")
                        textSize = 15f
                        textAlign = Paint.Align.CENTER
                    }
                    val sym = config.currencySymbol
                    c.drawText(
                        "B&W Single: ${PricingCalculator.formatCurrency(sym, config.bwSingleRate)}/pg   ·   B&W Both Sides: ${PricingCalculator.formatCurrency(sym, config.bwDuplexRate)}/sheet",
                        297.5f,
                        640f,
                        ratePaint
                    )
                    c.drawText(
                        "Color Single: ${PricingCalculator.formatCurrency(sym, config.colorSingleRate)}/pg   ·   Color Both Sides: ${PricingCalculator.formatCurrency(sym, config.colorDuplexRate)}/sheet",
                        297.5f,
                        668f,
                        ratePaint
                    )
                    c.drawText(
                        "Spiral Binding: ${PricingCalculator.formatCurrency(sym, config.bindingFee)}   ·   Lamination: ${PricingCalculator.formatCurrency(sym, config.laminationFee)}",
                        297.5f,
                        696f,
                        ratePaint
                    )

                    val urlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#1D63DC")
                        textSize = 12f
                        textAlign = Paint.Align.CENTER
                    }
                    c.drawText(portalUrl.take(72), 297.5f, 760f, urlPaint)

                    doc.finishPage(page)
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        doc.writeTo(out)
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                } finally {
                    doc.close()
                }
            }
        }
        printManager.print("PrintDesk QR Poster", adapter, PrintAttributes.Builder().build())
    }

    /**
     * Sends a local PDF directly to Android's native PrintManager (Wi-Fi/Mopria/IPP),
     * or prints a crisp job ticket sheet if the document lives remotely on Google Drive.
     */
    fun printJobOnMobile(context: Context, job: PrintJob, currencySymbol: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val localUri = job.fileUrl.takeIf { it.startsWith("content://") }?.let { runCatching { Uri.parse(it) }.getOrNull() }

        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(job.fileName.ifBlank { "${job.ticketCode}.pdf" })
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(
                        if (localUri != null && job.fileMimeType.contains("pdf", true)) {
                            job.pageCount.toInt().coerceAtLeast(1)
                        } else {
                            1
                        }
                    )
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                // If local PDF URI is accessible, stream exact original PDF bytes to the Android print spooler
                if (localUri != null && job.fileMimeType.contains("pdf", true)) {
                    val copied = runCatching {
                        context.contentResolver.openInputStream(localUri)?.use { input ->
                            FileOutputStream(destination.fileDescriptor).use { output ->
                                input.copyTo(output)
                            }
                            true
                        } ?: false
                    }.getOrDefault(false)
                    if (copied) {
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                        return
                    }
                }

                // Fallback: print formatted Job Production Slip
                val doc = PdfDocument()
                try {
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
                    val c = page.canvas
                    val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#0C1D37")
                        textSize = 26f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#1E293B")
                        textSize = 16f
                    }
                    var y = 80f
                    c.drawText("PrintDesk Job Ticket · ${job.ticketCode}", 48f, y, bold)
                    y += 42f
                    listOf(
                        "Customer: ${job.customerName}",
                        "Document: ${job.fileName}",
                        "Specs: ${job.parsedColorMode().label} · ${job.paperSize} · ${job.parsedSideMode().label}",
                        "Pages: ${job.pageCount} · Copies: ${job.copies} · Range: ${job.pageRange}",
                        "Finishing: Binding=${if (job.bindingNeeded) "Yes" else "No"}, Lamination=${if (job.laminationNeeded) "Yes" else "No"}",
                        "Assigned Printer: ${job.assignedPrinterName.ifBlank { "Mobile Print Service" }}",
                        "Estimated Price: ${PricingCalculator.formatCurrency(currencySymbol, job.estimatedPrice)}",
                        "Notes: ${job.notes.ifBlank { "None" }}"
                    ).forEach { line ->
                        c.drawText(line, 48f, y, body)
                        y += 30f
                    }
                    doc.finishPage(page)
                    FileOutputStream(destination.fileDescriptor).use { out -> doc.writeTo(out) }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                } finally {
                    doc.close()
                }
            }
        }
        printManager.print("PrintDesk ${job.ticketCode}", adapter, PrintAttributes.Builder().build())
    }
}
