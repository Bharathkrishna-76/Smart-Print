package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DriveBridgeClient
import com.example.data.GitHubReleaseInfo
import com.example.data.GitHubUpdater
import com.example.data.PrintDeskRepository
import com.example.data.model.JobStatus
import com.example.data.model.PrintJob
import com.example.data.model.ShopConfig
import com.example.data.model.ShopPrinter
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class Checked(val info: GitHubReleaseInfo) : AppUpdateUiState
    data class Downloading(val info: GitHubReleaseInfo, val progress: Float) : AppUpdateUiState
    data class ReadyToInstall(val info: GitHubReleaseInfo, val apkFile: File) : AppUpdateUiState
    data class Error(val message: String) : AppUpdateUiState
}

class PrintDeskViewModel(
    private val repository: PrintDeskRepository,
    private val bridgeClient: DriveBridgeClient,
    private val githubUpdater: GitHubUpdater,
    private val currentUserId: String
) : ViewModel() {

    val shopConfigState: StateFlow<UiState<ShopConfig>> = repository.observeShopConfig(currentUserId)
        .map<ShopConfig, UiState<ShopConfig>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing shop config", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load shop settings"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val printersState: StateFlow<UiState<List<ShopPrinter>>> = repository.observePrinters(currentUserId)
        .map<List<ShopPrinter>, UiState<List<ShopPrinter>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing printers", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load printers"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val jobsState: StateFlow<UiState<List<PrintJob>>> = repository.observePrintJobs(currentUserId)
        .map<List<PrintJob>, UiState<List<PrintJob>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing print jobs", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load print queue"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _updateState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private var autoPurgeTriggered = false
    private var autoConfigTriggered = false

    fun ensureAutoConfigured(config: ShopConfig) {
        if (autoConfigTriggered) return
        if (config.bridgeSecret.isNotBlank() && config.createdAt != null) {
            autoConfigTriggered = true
            return
        }
        autoConfigTriggered = true
        viewModelScope.launch {
            val generatedSecret = config.bridgeSecret.ifBlank {
                "pd_${java.util.UUID.randomUUID().toString().replace("-", "").take(16)}"
            }
            repository.saveShopConfig(
                config.copy(
                    userId = currentUserId,
                    bridgeSecret = generatedSecret,
                    autoDeleteHours = if (config.autoDeleteHours in 1L..168L) config.autoDeleteHours else 24L
                )
            )
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun showMessage(message: String) {
        _statusBanner.value = message
    }

    fun currentConfigOrDefault(): ShopConfig =
        (shopConfigState.value as? UiState.Success)?.data ?: ShopConfig(userId = currentUserId)

    fun currentPrintersOrEmpty(): List<ShopPrinter> =
        (printersState.value as? UiState.Success)?.data ?: emptyList()

    fun currentJobsOrEmpty(): List<PrintJob> =
        (jobsState.value as? UiState.Success)?.data ?: emptyList()

    fun autoPurgeExpiredIfNeeded(jobs: List<PrintJob>) {
        if (autoPurgeTriggered) return
        val hasExpired = jobs.any { it.isExpiredNow() }
        if (!hasExpired) return
        autoPurgeTriggered = true
        viewModelScope.launch {
            repository.purgeExpiredJobs(jobs).onSuccess { count ->
                if (count > 0) {
                    _statusBanner.value = "Auto-deleted $count expired job(s) older than 24h."
                }
            }
        }
    }

    fun purgeExpiredNow() {
        viewModelScope.launch {
            _isBusy.value = true
            val jobs = currentJobsOrEmpty()
            val config = currentConfigOrDefault()
            val localResult = repository.purgeExpiredJobs(jobs)
            var drivePurged = 0
            if (config.appsScriptUrl.startsWith("https://")) {
                drivePurged = bridgeClient
                    .triggerDrivePurge(config.appsScriptUrl, config.bridgeSecret)
                    .getOrDefault(0)
            }
            _isBusy.value = false
            localResult.onSuccess { count ->
                _statusBanner.value = when {
                    count > 0 || drivePurged > 0 ->
                        "Cleaned $count expired queue job(s) & $drivePurged Drive file(s)."
                    else -> "All active jobs are within their ${config.autoDeleteHours}h window."
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to purge expired jobs"
            }
        }
    }

    fun syncFromDrivePortal() {
        val config = currentConfigOrDefault()
        if (!config.appsScriptUrl.startsWith("https://")) {
            _statusBanner.value = "Paste your Google Apps Script URL in Free Kit first."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val existingJobIds = currentJobsOrEmpty().map { it.id }.toSet()
            val existingPrinterQueues = currentPrintersOrEmpty().map { it.systemQueueName.lowercase() }.toSet()
            val result = bridgeClient.fetchPortalJobs(
                appsScriptUrl = config.appsScriptUrl,
                userId = currentUserId,
                bridgeSecret = config.bridgeSecret
            )
            result.onSuccess { sync ->
                var importedJobs = 0
                for (job in sync.fetchedJobs) {
                    val safeId = job.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
                    if (safeId !in existingJobIds && !job.isExpiredNow()) {
                        repository.createPrintJob(
                            job = job,
                            autoDeleteHours = config.autoDeleteHours,
                            customDocId = safeId
                        ).onSuccess { importedJobs++ }
                    }
                }
                var importedPrinters = 0
                for (printer in sync.discoveredPrinters) {
                    if (printer.systemQueueName.lowercase() !in existingPrinterQueues) {
                        repository.addPrinter(printer).onSuccess { importedPrinters++ }
                    }
                }
                _statusBanner.value = when {
                    importedJobs > 0 && importedPrinters > 0 ->
                        "Synced $importedJobs job(s) and auto-configured $importedPrinters PC printer(s)!"
                    importedPrinters > 0 ->
                        "Auto-configured $importedPrinters PC printer(s) from your computer!"
                    importedJobs > 0 ->
                        "Synced $importedJobs new QR portal job(s) from Google Drive."
                    else ->
                        "Synced! Queue & PC printers up to date (${sync.purgedDriveCount} expired file(s) auto-deleted)."
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Drive portal sync failed"
            }
            _isBusy.value = false
        }
    }

    fun checkGitHubUpdates(repoSlugOverride: String? = null) {
        val slug = (repoSlugOverride ?: currentConfigOrDefault().githubRepo).trim()
        viewModelScope.launch {
            _updateState.value = AppUpdateUiState.Checking
            githubUpdater.checkLatestRelease(slug)
                .onSuccess { info ->
                    _updateState.value = AppUpdateUiState.Checked(info)
                }
                .onFailure { err ->
                    _updateState.value = AppUpdateUiState.Error(
                        err.localizedMessage ?: "Failed to check GitHub Releases"
                    )
                }
        }
    }

    fun downloadAndInstallGitHubUpdate(context: Context, info: GitHubReleaseInfo) {
        val url = info.apkDownloadUrl
        if (url.isNullOrBlank()) {
            _statusBanner.value = "No .apk asset attached to ${info.tagName}. Open release page instead."
            return
        }
        viewModelScope.launch {
            _updateState.value = AppUpdateUiState.Downloading(info, 0f)
            val result = githubUpdater.downloadApk(
                context = context,
                downloadUrl = url,
                fileName = info.apkFileName ?: "PrintDesk_${info.tagName}.apk",
                onProgress = { progress ->
                    _updateState.value = AppUpdateUiState.Downloading(info, progress)
                }
            )
            result.onSuccess { apkFile ->
                _updateState.value = AppUpdateUiState.ReadyToInstall(info, apkFile)
                githubUpdater.launchApkInstaller(context, apkFile).onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Tap Install APK after enabling unknown sources"
                }
            }.onFailure { err ->
                _updateState.value = AppUpdateUiState.Error(err.localizedMessage ?: "APK download failed")
            }
        }
    }

    fun triggerInstallDownloadedApk(context: Context, apkFile: File) {
        githubUpdater.launchApkInstaller(context, apkFile).onFailure { err ->
            _statusBanner.value = err.localizedMessage ?: "Allow unknown sources and try again"
        }
    }

    fun createWalkInJob(job: PrintJob, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val retention = currentConfigOrDefault().autoDeleteHours
            repository.createPrintJob(job, retention)
                .onSuccess {
                    _statusBanner.value = "Print job ${job.ticketCode.ifBlank { "" }} added to queue."
                    onSuccess()
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not create print job"
                }
            _isBusy.value = false
        }
    }

    fun approveAndDispatch(job: PrintJob, printer: ShopPrinter, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.approveAndAssignJob(
                jobId = job.id,
                printerId = printer.id,
                printerQueueName = printer.systemQueueName
            ).onSuccess {
                val cfg = currentConfigOrDefault()
                if (cfg.appsScriptUrl.startsWith("https://") && job.driveFileId.isNotBlank()) {
                    bridgeClient.pushJobCommand(
                        appsScriptUrl = cfg.appsScriptUrl,
                        action = "approveJob",
                        jobId = job.id,
                        status = JobStatus.APPROVED.name,
                        assignedPrinterName = printer.systemQueueName,
                        driveFileId = job.driveFileId,
                        bridgeSecret = cfg.bridgeSecret
                    )
                }
                _statusBanner.value = "Approved ${job.ticketCode} -> ${printer.name} (${printer.systemQueueName})"
                onDone()
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to approve job"
            }
            _isBusy.value = false
        }
    }

    fun updateJobStatus(job: PrintJob, newStatus: JobStatus, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateJobStatus(job.id, newStatus.name)
                .onSuccess {
                    val cfg = currentConfigOrDefault()
                    if (cfg.appsScriptUrl.startsWith("https://") && job.driveFileId.isNotBlank()) {
                        bridgeClient.pushJobCommand(
                            appsScriptUrl = cfg.appsScriptUrl,
                            action = "updateStatus",
                            jobId = job.id,
                            status = newStatus.name,
                            assignedPrinterName = job.assignedPrinterName,
                            driveFileId = job.driveFileId,
                            bridgeSecret = cfg.bridgeSecret
                        )
                    }
                    _statusBanner.value = "${job.ticketCode} marked ${newStatus.label}."
                    onDone()
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not update status"
                }
            _isBusy.value = false
        }
    }

    fun deleteJob(jobId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deletePrintJob(jobId)
                .onSuccess {
                    _statusBanner.value = "Print job deleted from queue."
                    onDone()
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to delete job"
                }
            _isBusy.value = false
        }
    }

    fun saveShopConfig(config: ShopConfig, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveShopConfig(config)
                .onSuccess {
                    _statusBanner.value = "Shop settings, pricing & security saved to cloud."
                    onDone()
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to save settings"
                }
            _isBusy.value = false
        }
    }

    fun savePrinter(printer: ShopPrinter, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = if (printer.id.isBlank()) {
                repository.addPrinter(printer).map { Unit }
            } else {
                repository.updatePrinter(printer)
            }
            result.onSuccess {
                _statusBanner.value = "Printer '${printer.name}' saved."
                onDone()
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to save printer"
            }
            _isBusy.value = false
        }
    }

    fun togglePrinterOnline(printer: ShopPrinter) {
        viewModelScope.launch {
            repository.togglePrinterOnline(printer.id, !printer.online)
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to update printer"
                }
        }
    }

    fun setDefaultPrinter(printerId: String) {
        viewModelScope.launch {
            repository.setDefaultPrinter(printerId, currentPrintersOrEmpty())
                .onSuccess { _statusBanner.value = "Default printer updated." }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to set default printer"
                }
        }
    }

    fun deletePrinter(printerId: String) {
        viewModelScope.launch {
            repository.deletePrinter(printerId)
                .onSuccess { _statusBanner.value = "Printer removed." }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to remove printer"
                }
        }
    }

    private companion object {
        const val TAG = "PrintDeskVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
