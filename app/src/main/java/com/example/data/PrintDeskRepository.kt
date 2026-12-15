package com.example.data

import android.content.Context
import com.example.R
import com.example.data.model.PrintJob
import com.example.data.model.ShopConfig
import com.example.data.model.ShopPrinter
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

class PrintDeskRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun shopConfigDoc(uid: String) =
        db.collection("users").document(uid).collection("config").document("shop")

    private fun printersCol(uid: String) =
        db.collection("users").document(uid).collection("printers")

    private fun jobsCol(uid: String) =
        db.collection("users").document(uid).collection("print_jobs")

    fun observeShopConfig(userId: String): Flow<ShopConfig> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for shop config stream." }
        val path = "users/$uid/config/shop"
        emitAll(
            shopConfigDoc(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            ShopConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: ShopConfig(userId = uid)
                    } else {
                        ShopConfig(userId = uid)
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observePrinters(userId: String): Flow<List<ShopPrinter>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for printers stream." }
        val path = "users/$uid/printers"
        emitAll(
            printersCol(uid)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ShopPrinter::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePrintJobs(userId: String): Flow<List<PrintJob>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for print jobs stream." }
        val path = "users/$uid/print_jobs"
        emitAll(
            jobsCol(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PrintJob::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveShopConfig(config: ShopConfig): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/config/shop"
        return try {
            val uid = requireUserId()
            val cleanShopName = config.shopName.trim().take(80).ifBlank { "PrintDesk Studio" }
            val cleanAddress = config.shopAddress.trim().take(160)
            val cleanCurrency = config.currencySymbol.trim().take(5).ifBlank { "₹" }
            val cleanPortal = config.githubPortalUrl.trim().take(500)
            val cleanScript = config.appsScriptUrl.trim().take(500)
            val cleanRepo = config.githubRepo.trim().take(120)
            val cleanSecret = config.bridgeSecret.trim().take(64)
            val retention = config.autoDeleteHours.coerceIn(1L, 168L)

            val docRef = shopConfigDoc(uid)
            docPath = docRef.path
            val existingSnap = docRef.get().await()

            if (existingSnap.exists()) {
                val updatePayload = mapOf(
                    "shopName" to cleanShopName,
                    "shopAddress" to cleanAddress,
                    "currencySymbol" to cleanCurrency,
                    "bwSingleRate" to config.bwSingleRate.coerceIn(0.0, 10000.0),
                    "bwDuplexRate" to config.bwDuplexRate.coerceIn(0.0, 10000.0),
                    "colorSingleRate" to config.colorSingleRate.coerceIn(0.0, 10000.0),
                    "colorDuplexRate" to config.colorDuplexRate.coerceIn(0.0, 10000.0),
                    "a3Multiplier" to config.a3Multiplier.coerceIn(1.0, 10.0),
                    "bindingFee" to config.bindingFee.coerceIn(0.0, 10000.0),
                    "laminationFee" to config.laminationFee.coerceIn(0.0, 10000.0),
                    "githubPortalUrl" to cleanPortal,
                    "appsScriptUrl" to cleanScript,
                    "githubRepo" to cleanRepo,
                    "bridgeSecret" to cleanSecret,
                    "autoDeleteHours" to retention,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "shopName" to cleanShopName,
                    "shopAddress" to cleanAddress,
                    "currencySymbol" to cleanCurrency,
                    "bwSingleRate" to config.bwSingleRate.coerceIn(0.0, 10000.0),
                    "bwDuplexRate" to config.bwDuplexRate.coerceIn(0.0, 10000.0),
                    "colorSingleRate" to config.colorSingleRate.coerceIn(0.0, 10000.0),
                    "colorDuplexRate" to config.colorDuplexRate.coerceIn(0.0, 10000.0),
                    "a3Multiplier" to config.a3Multiplier.coerceIn(1.0, 10.0),
                    "bindingFee" to config.bindingFee.coerceIn(0.0, 10000.0),
                    "laminationFee" to config.laminationFee.coerceIn(0.0, 10000.0),
                    "githubPortalUrl" to cleanPortal,
                    "appsScriptUrl" to cleanScript,
                    "githubRepo" to cleanRepo,
                    "bridgeSecret" to cleanSecret,
                    "autoDeleteHours" to retention,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addPrinter(printer: ShopPrinter): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/printers"
        return try {
            val uid = requireUserId()
            val cleanName = printer.name.trim().take(80)
            val cleanQueue = printer.systemQueueName.trim().take(120)
            require(cleanName.isNotEmpty()) { "Printer name is required" }
            require(cleanQueue.isNotEmpty()) { "Computer printer queue name is required" }
            val sizes = printer.supportedSizes.map { it.trim().take(20) }.filter { it.isNotEmpty() }.take(10)
                .ifEmpty { listOf("A4") }

            val docRef = printersCol(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "systemQueueName" to cleanQueue,
                "printerType" to printer.parsedType().name,
                "supportsColor" to printer.supportsColor,
                "supportsDuplex" to printer.supportsDuplex,
                "supportedSizes" to sizes,
                "online" to printer.online,
                "defaultPrinter" to printer.defaultPrinter,
                "hostComputer" to printer.hostComputer.trim().take(80),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePrinter(printer: ShopPrinter): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/printers/${printer.id}"
        return try {
            val uid = requireUserId()
            require(printer.id.isNotBlank()) { "Printer ID is required" }
            val cleanName = printer.name.trim().take(80)
            val cleanQueue = printer.systemQueueName.trim().take(120)
            require(cleanName.isNotEmpty()) { "Printer name is required" }
            require(cleanQueue.isNotEmpty()) { "Computer printer queue name is required" }
            val sizes = printer.supportedSizes.map { it.trim().take(20) }.filter { it.isNotEmpty() }.take(10)
                .ifEmpty { listOf("A4") }

            val docRef = printersCol(uid).document(printer.id)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to cleanName,
                    "systemQueueName" to cleanQueue,
                    "printerType" to printer.parsedType().name,
                    "supportsColor" to printer.supportsColor,
                    "supportsDuplex" to printer.supportsDuplex,
                    "supportedSizes" to sizes,
                    "online" to printer.online,
                    "defaultPrinter" to printer.defaultPrinter,
                    "hostComputer" to printer.hostComputer.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun togglePrinterOnline(printerId: String, online: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/printers/$printerId"
        return try {
            val uid = requireUserId()
            require(printerId.isNotBlank()) { "Printer ID must not be blank" }
            val docRef = printersCol(uid).document(printerId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "online" to online,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setDefaultPrinter(printerId: String, allPrinters: List<ShopPrinter>): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/printers/$printerId"
        return try {
            val uid = requireUserId()
            require(printerId.isNotBlank()) { "Printer ID must not be blank" }
            val batch = db.batch()
            allPrinters.forEach { p ->
                if (p.id.isNotBlank()) {
                    val isTarget = p.id == printerId
                    if (p.defaultPrinter != isTarget) {
                        batch.update(
                            printersCol(uid).document(p.id),
                            mapOf(
                                "defaultPrinter" to isTarget,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }
            docPath = "users/$uid/printers/$printerId"
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePrinter(printerId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/printers/$printerId"
        return try {
            val uid = requireUserId()
            require(printerId.isNotBlank()) { "Printer ID must not be blank" }
            val docRef = printersCol(uid).document(printerId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createPrintJob(job: PrintJob, autoDeleteHours: Long = 24L, customDocId: String? = null): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/print_jobs"
        return try {
            val uid = requireUserId()
            val safeDocId = customDocId?.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")?.take(128)?.takeIf { it.isNotBlank() }
            val docRef = if (safeDocId != null) jobsCol(uid).document(safeDocId) else jobsCol(uid).document()
            docPath = docRef.path

            val ticket = job.ticketCode.trim().take(20).ifBlank {
                "PD-${Random.nextInt(1000, 9999)}"
            }
            val nowMillis = System.currentTimeMillis()
            val retentionMillis = autoDeleteHours.coerceIn(1L, 168L) * 3_600_000L
            val expiry = if (job.expiresAtMillis > 0L) job.expiresAtMillis else nowMillis + retentionMillis

            val payload = mapOf(
                "userId" to uid,
                "ticketCode" to ticket,
                "customerName" to job.customerName.trim().take(80).ifBlank { "Walk-In Customer" },
                "customerPhone" to job.customerPhone.trim().take(30),
                "fileName" to job.fileName.trim().take(200).ifBlank { "Document.pdf" },
                "fileMimeType" to job.fileMimeType.trim().take(100).ifBlank { "application/pdf" },
                "fileSizeBytes" to job.fileSizeBytes.coerceIn(0L, 200_000_000L),
                "fileSource" to job.parsedSource().name,
                "fileUrl" to job.fileUrl.trim().take(1000),
                "driveFileId" to job.driveFileId.trim().take(200),
                "pageCount" to job.pageCount.coerceIn(1L, 5000L),
                "copies" to job.copies.coerceIn(1L, 500L),
                "colorMode" to job.parsedColorMode().name,
                "paperSize" to job.parsedPaperSize().name,
                "sideMode" to job.parsedSideMode().name,
                "orientation" to job.parsedOrientation().name,
                "pageRange" to job.pageRange.trim().take(60).ifBlank { "All" },
                "bindingNeeded" to job.bindingNeeded,
                "laminationNeeded" to job.laminationNeeded,
                "notes" to job.notes.trim().take(500),
                "estimatedPrice" to job.estimatedPrice.coerceIn(0.0, 1_000_000.0),
                "status" to job.parsedStatus().name,
                "assignedPrinterId" to job.assignedPrinterId.trim().take(128),
                "assignedPrinterName" to job.assignedPrinterName.trim().take(120),
                "expiresAtMillis" to expiry,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun approveAndAssignJob(
        jobId: String,
        printerId: String,
        printerQueueName: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/print_jobs/$jobId"
        return try {
            val uid = requireUserId()
            require(jobId.isNotBlank()) { "Job ID is required" }
            require(printerId.isNotBlank()) { "Select a printer before approving" }
            require(printerQueueName.isNotBlank()) { "Printer queue name is required" }
            val docRef = jobsCol(uid).document(jobId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to "APPROVED",
                    "assignedPrinterId" to printerId.take(128),
                    "assignedPrinterName" to printerQueueName.take(120),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateJobStatus(jobId: String, newStatus: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/print_jobs/$jobId"
        return try {
            val uid = requireUserId()
            require(jobId.isNotBlank()) { "Job ID is required" }
            val docRef = jobsCol(uid).document(jobId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePrintJob(jobId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/print_jobs/$jobId"
        return try {
            val uid = requireUserId()
            require(jobId.isNotBlank()) { "Job ID is required" }
            val docRef = jobsCol(uid).document(jobId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun purgeExpiredJobs(jobs: List<PrintJob>, nowMillis: Long = System.currentTimeMillis()): Result<Int> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/print_jobs"
        return try {
            val uid = requireUserId()
            val expired = jobs.filter { it.id.isNotBlank() && it.isExpiredNow(nowMillis) }
            if (expired.isEmpty()) return Result.success(0)
            val batch = db.batch()
            expired.forEach { job ->
                batch.delete(jobsCol(uid).document(job.id))
            }
            docPath = "users/$uid/print_jobs"
            batch.commit().await()
            Result.success(expired.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
