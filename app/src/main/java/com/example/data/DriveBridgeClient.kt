package com.example.data

import com.example.data.model.ColorMode
import com.example.data.model.FileSource
import com.example.data.model.JobStatus
import com.example.data.model.OrientationMode
import com.example.data.model.PaperSize
import com.example.data.model.PrintJob
import com.example.data.model.PrinterType
import com.example.data.model.ShopPrinter
import com.example.data.model.SideMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class BridgeSyncResult(
    val fetchedJobs: List<PrintJob>,
    val discoveredPrinters: List<ShopPrinter> = emptyList(),
    val purgedDriveCount: Int = 0
)

/**
 * Real HTTP client for syncing incoming customer QR uploads, auto-discovered PC printers,
 * printer approval commands, and 24-hour Drive file cleanup with Google Apps Script.
 */
class DriveBridgeClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchPortalJobs(
        appsScriptUrl: String,
        userId: String,
        bridgeSecret: String = ""
    ): Result<BridgeSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = appsScriptUrl.trim()
            require(baseUrl.startsWith("https://")) {
                "Paste your Google Apps Script Web App URL in Free Kit first."
            }
            val separator = if (baseUrl.contains("?")) "&" else "?"
            val secretQuery = if (bridgeSecret.isNotBlank()) {
                "&secret=${URLEncoder.encode(bridgeSecret.trim(), "UTF-8")}"
            } else {
                ""
            }
            val request = Request.Builder()
                .url("${baseUrl}${separator}action=listJobs$secretQuery")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Apps Script returned HTTP ${response.code}")
                }
                val root = JSONObject(body)
                if (root.has("ok") && !root.optBoolean("ok", true)) {
                    error(root.optString("error", "Unauthorized Apps Script secret"))
                }

                // 1. Parse incoming customer QR jobs
                val jobsArray = root.optJSONArray("jobs") ?: JSONArray()
                val parsedJobs = mutableListOf<PrintJob>()
                for (i in 0 until jobsArray.length()) {
                    val obj = jobsArray.optJSONObject(i) ?: continue
                    val driveId = obj.optString("driveFileId", "")
                    val jobId = obj.optString("jobId", driveId).ifBlank { "qr_$i" }
                    parsedJobs += PrintJob(
                        id = jobId,
                        userId = userId,
                        ticketCode = obj.optString("ticketCode", "QR-${1000 + i}"),
                        customerName = obj.optString("customerName", "QR Customer"),
                        customerPhone = obj.optString("customerPhone", ""),
                        fileName = obj.optString("fileName", "Uploaded_Document.pdf"),
                        fileMimeType = obj.optString("fileMimeType", "application/pdf"),
                        fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                        fileSource = FileSource.QR_DRIVE.name,
                        fileUrl = obj.optString("fileUrl", ""),
                        driveFileId = driveId,
                        pageCount = obj.optLong("pageCount", 1L).coerceAtLeast(1L),
                        copies = obj.optLong("copies", 1L).coerceAtLeast(1L),
                        colorMode = ColorMode.fromRaw(obj.optString("colorMode", "BW")).name,
                        paperSize = PaperSize.fromRaw(obj.optString("paperSize", "A4")).name,
                        sideMode = SideMode.fromRaw(obj.optString("sideMode", "SINGLE")).name,
                        orientation = OrientationMode.fromRaw(obj.optString("orientation", "PORTRAIT")).name,
                        pageRange = obj.optString("pageRange", "All"),
                        bindingNeeded = obj.optBoolean("bindingNeeded", false),
                        laminationNeeded = obj.optBoolean("laminationNeeded", false),
                        notes = obj.optString("notes", ""),
                        estimatedPrice = obj.optDouble("estimatedPrice", 0.0),
                        status = JobStatus.fromRaw(obj.optString("status", "PENDING")).name,
                        assignedPrinterId = obj.optString("assignedPrinterId", ""),
                        assignedPrinterName = obj.optString("assignedPrinterName", ""),
                        expiresAtMillis = obj.optLong("expiresAtMillis", System.currentTimeMillis() + 86_400_000L)
                    )
                }

                // 2. Parse PC printers auto-discovered by printdesk_pc_bridge.py
                val printersArray = root.optJSONArray("printers") ?: JSONArray()
                val discoveredPrinters = mutableListOf<ShopPrinter>()
                for (i in 0 until printersArray.length()) {
                    val obj = printersArray.optJSONObject(i) ?: continue
                    val queueName = obj.optString("systemQueueName", "").trim()
                    if (queueName.isBlank()) continue
                    val displayName = obj.optString("name", queueName).ifBlank { queueName }
                    val sizesArr = obj.optJSONArray("supportedSizes")
                    val sizes = mutableListOf<String>()
                    if (sizesArr != null) {
                        for (s in 0 until sizesArr.length()) {
                            sizesArr.optString(s)?.takeIf { it.isNotBlank() }?.let { sizes += it }
                        }
                    }
                    discoveredPrinters += ShopPrinter(
                        userId = userId,
                        name = displayName.take(80),
                        systemQueueName = queueName.take(120),
                        printerType = PrinterType.fromRaw(obj.optString("printerType", "XEROX_COPIER")).name,
                        supportsColor = obj.optBoolean("supportsColor", false),
                        supportsDuplex = obj.optBoolean("supportsDuplex", true),
                        supportedSizes = sizes.ifEmpty { listOf("A4") },
                        online = obj.optBoolean("online", true),
                        defaultPrinter = obj.optBoolean("defaultPrinter", false),
                        hostComputer = obj.optString("hostComputer", "Shop-PC").take(80)
                    )
                }

                BridgeSyncResult(
                    fetchedJobs = parsedJobs,
                    discoveredPrinters = discoveredPrinters,
                    purgedDriveCount = root.optInt("purgedCount", 0)
                )
            }
        }
    }

    suspend fun pushJobCommand(
        appsScriptUrl: String,
        action: String,
        jobId: String,
        status: String,
        assignedPrinterName: String = "",
        driveFileId: String = "",
        bridgeSecret: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = appsScriptUrl.trim()
            if (!baseUrl.startsWith("https://")) return@runCatching
            val payload = JSONObject().apply {
                put("action", action)
                put("secret", bridgeSecret.trim())
                put("jobId", jobId)
                put("status", status)
                put("assignedPrinterName", assignedPrinterName)
                put("driveFileId", driveFileId)
            }
            val request = Request.Builder()
                .url(baseUrl)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Apps Script sync error: HTTP ${response.code}")
                }
            }
        }
    }

    suspend fun triggerDrivePurge(appsScriptUrl: String, bridgeSecret: String = ""): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = appsScriptUrl.trim()
                if (!baseUrl.startsWith("https://")) return@runCatching 0
                val payload = JSONObject().apply {
                    put("action", "purgeExpired")
                    put("secret", bridgeSecret.trim())
                }
                val request = Request.Builder()
                    .url(baseUrl)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) error("Drive purge failed: HTTP ${response.code}")
                    JSONObject(body).optInt("purgedCount", 0)
                }
            }
        }
}
