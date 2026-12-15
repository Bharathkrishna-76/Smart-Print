package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class PrinterType(val label: String) {
    XEROX_COPIER("Xerox Copier"),
    COLOR_LASER("Color Laser"),
    MONO_LASER("Mono Laser"),
    INKJET("Inkjet"),
    THERMAL("Thermal");

    companion object {
        fun fromRaw(raw: String): PrinterType =
            entries.firstOrNull { it.name == raw } ?: XEROX_COPIER
    }
}

enum class ColorMode(val label: String) {
    BW("Black & White"),
    COLOR("Full Color");

    companion object {
        fun fromRaw(raw: String): ColorMode =
            entries.firstOrNull { it.name == raw } ?: BW
    }
}

enum class PaperSize(val label: String) {
    A4("A4"),
    A3("A3"),
    LETTER("Letter"),
    LEGAL("Legal");

    companion object {
        fun fromRaw(raw: String): PaperSize =
            entries.firstOrNull { it.name == raw } ?: A4
    }
}

enum class SideMode(val label: String, val shortLabel: String) {
    SINGLE("Single-Sided", "1-Side"),
    DOUBLE("Both Sides (Duplex)", "2-Side");

    companion object {
        fun fromRaw(raw: String): SideMode =
            entries.firstOrNull { it.name == raw } ?: SINGLE
    }
}

enum class OrientationMode(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape");

    companion object {
        fun fromRaw(raw: String): OrientationMode =
            entries.firstOrNull { it.name == raw } ?: PORTRAIT
    }
}

enum class FileSource(val label: String) {
    QR_DRIVE("QR Drive Portal"),
    LOCAL_KIOSK("Counter Kiosk"),
    WEB_PORTAL("Web Dashboard");

    companion object {
        fun fromRaw(raw: String): FileSource =
            entries.firstOrNull { it.name == raw } ?: LOCAL_KIOSK
    }
}

enum class JobStatus(val label: String) {
    PENDING("Pending"),
    APPROVED("Approved"),
    PRINTING("Printing"),
    COMPLETED("Completed"),
    REJECTED("Rejected"),
    EXPIRED("Expired");

    fun isTerminal(): Boolean = this == COMPLETED || this == EXPIRED

    companion object {
        fun fromRaw(raw: String): JobStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class ShopConfig(
    @DocumentId val id: String = "shop",
    val userId: String = "",
    val shopName: String = "PrintDesk Studio",
    val shopAddress: String = "Main Counter · Instant QR Printing",
    val currencySymbol: String = "₹",
    val bwSingleRate: Double = 2.0,
    val bwDuplexRate: Double = 3.0,
    val colorSingleRate: Double = 10.0,
    val colorDuplexRate: Double = 18.0,
    val a3Multiplier: Double = 2.0,
    val bindingFee: Double = 30.0,
    val laminationFee: Double = 25.0,
    val githubPortalUrl: String = "",
    val appsScriptUrl: String = "",
    val githubRepo: String = "",
    val bridgeSecret: String = "",
    val autoDeleteHours: Long = 24L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ShopPrinter(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val systemQueueName: String = "",
    val printerType: String = PrinterType.XEROX_COPIER.name,
    val supportsColor: Boolean = false,
    val supportsDuplex: Boolean = true,
    val supportedSizes: List<String> = listOf("A4"),
    val online: Boolean = true,
    val defaultPrinter: Boolean = false,
    val hostComputer: String = "Shop-PC",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedType(): PrinterType = PrinterType.fromRaw(printerType)
}

@Keep
@IgnoreExtraProperties
data class PrintJob(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ticketCode: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val fileName: String = "",
    val fileMimeType: String = "application/pdf",
    val fileSizeBytes: Long = 0L,
    val fileSource: String = FileSource.LOCAL_KIOSK.name,
    val fileUrl: String = "",
    val driveFileId: String = "",
    val pageCount: Long = 1L,
    val copies: Long = 1L,
    val colorMode: String = ColorMode.BW.name,
    val paperSize: String = PaperSize.A4.name,
    val sideMode: String = SideMode.SINGLE.name,
    val orientation: String = OrientationMode.PORTRAIT.name,
    val pageRange: String = "All",
    val bindingNeeded: Boolean = false,
    val laminationNeeded: Boolean = false,
    val notes: String = "",
    val estimatedPrice: Double = 0.0,
    val status: String = JobStatus.PENDING.name,
    val assignedPrinterId: String = "",
    val assignedPrinterName: String = "",
    val expiresAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedStatus(): JobStatus = JobStatus.fromRaw(status)
    fun parsedColorMode(): ColorMode = ColorMode.fromRaw(colorMode)
    fun parsedPaperSize(): PaperSize = PaperSize.fromRaw(paperSize)
    fun parsedSideMode(): SideMode = SideMode.fromRaw(sideMode)
    fun parsedOrientation(): OrientationMode = OrientationMode.fromRaw(orientation)
    fun parsedSource(): FileSource = FileSource.fromRaw(fileSource)

    fun isExpiredNow(nowMillis: Long = System.currentTimeMillis()): Boolean =
        expiresAtMillis > 0L && nowMillis >= expiresAtMillis
}

data class PriceBreakdown(
    val effectivePages: Int,
    val sheetsPerCopy: Int,
    val unitRate: Double,
    val sizeMultiplier: Double,
    val printSubtotal: Double,
    val finishingSubtotal: Double,
    val totalPrice: Double
)

object PricingCalculator {

    fun calculate(
        config: ShopConfig,
        pageCount: Int,
        copies: Int,
        colorMode: ColorMode,
        paperSize: PaperSize,
        sideMode: SideMode,
        bindingNeeded: Boolean,
        laminationNeeded: Boolean
    ): PriceBreakdown {
        val safePages = pageCount.coerceIn(1, 5000)
        val safeCopies = copies.coerceIn(1, 500)
        val sizeMult = if (paperSize == PaperSize.A3) config.a3Multiplier.coerceIn(1.0, 10.0) else 1.0

        val sheetsPerCopy: Int
        val unitRate: Double
        val printSubtotal: Double

        if (sideMode == SideMode.DOUBLE && safePages > 1) {
            val fullDuplexSheets = safePages / 2
            val trailingSingleSheet = safePages % 2
            sheetsPerCopy = ceil(safePages / 2.0).toInt()
            val duplexSheetRate = if (colorMode == ColorMode.COLOR) config.colorDuplexRate else config.bwDuplexRate
            val singlePageRate = if (colorMode == ColorMode.COLOR) config.colorSingleRate else config.bwSingleRate
            unitRate = duplexSheetRate
            val perCopy = (fullDuplexSheets * duplexSheetRate + trailingSingleSheet * singlePageRate) * sizeMult
            printSubtotal = perCopy * safeCopies
        } else {
            sheetsPerCopy = safePages
            val singlePageRate = if (colorMode == ColorMode.COLOR) config.colorSingleRate else config.bwSingleRate
            unitRate = singlePageRate
            printSubtotal = safePages * singlePageRate * sizeMult * safeCopies
        }

        val finishingPerCopy =
            (if (bindingNeeded) config.bindingFee else 0.0) +
                (if (laminationNeeded) config.laminationFee else 0.0)
        val finishingSubtotal = finishingPerCopy * safeCopies
        val total = ((printSubtotal + finishingSubtotal) * 100.0).roundToInt() / 100.0

        return PriceBreakdown(
            effectivePages = safePages,
            sheetsPerCopy = sheetsPerCopy,
            unitRate = unitRate,
            sizeMultiplier = sizeMult,
            printSubtotal = (printSubtotal * 100.0).roundToInt() / 100.0,
            finishingSubtotal = (finishingSubtotal * 100.0).roundToInt() / 100.0,
            totalPrice = total
        )
    }

    fun formatCurrency(symbol: String, amount: Double): String {
        val rounded = (amount * 100.0).roundToInt() / 100.0
        return if (rounded == rounded.toLong().toDouble()) {
            "$symbol${rounded.toLong()}"
        } else {
            "$symbol${"%.2f".format(rounded)}"
        }
    }

    fun formatRemainingExpiry(expiresAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (expiresAtMillis <= 0L) return "24h window"
        val diff = expiresAtMillis - nowMillis
        if (diff <= 0L) return "Expired · Ready to purge"
        val totalMinutes = diff / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "${hours}h ${minutes}m left" else "${minutes}m left"
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "${kb.roundToInt()} KB"
        val mb = kb / 1024.0
        return "${"%.1f".format(mb)} MB"
    }
}
