package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.LocalPrintshop
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ColorMode
import com.example.data.model.JobStatus
import com.example.data.model.PrintJob
import com.example.data.model.PricingCalculator
import com.example.data.model.ShopConfig
import com.example.data.model.ShopPrinter
import com.example.ui.UiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPending
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.OnAmberContainer
import com.example.ui.theme.OnEmeraldContainer
import com.example.ui.theme.PressNavy
import com.example.util.QrAndPrintUtils

private enum class QueueFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    APPROVED("Approved"),
    PRINTING("Printing"),
    COMPLETED("Completed"),
    EXPIRED("Expired")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueDashboardScreen(
    config: ShopConfig,
    printers: List<ShopPrinter>,
    jobsState: UiState<List<PrintJob>>,
    isBusy: Boolean,
    onAutoPurgeCheck: (List<PrintJob>) -> Unit,
    onSyncDrivePortal: () -> Unit,
    onPurgeExpired: () -> Unit,
    onApproveAndDispatch: (PrintJob, ShopPrinter, () -> Unit) -> Unit,
    onUpdateJobStatus: (PrintJob, JobStatus, () -> Unit) -> Unit,
    onDeleteJob: (String, () -> Unit) -> Unit,
    onOpenNewJobSheet: () -> Unit,
    onGoToPrintersTab: () -> Unit
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf(QueueFilter.ALL) }
    var selectedJob by remember { mutableStateOf<PrintJob?>(null) }

    val jobs = (jobsState as? UiState.Success)?.data ?: emptyList()

    LaunchedEffect(jobs) {
        if (jobs.isNotEmpty()) {
            onAutoPurgeCheck(jobs)
        }
    }

    val filteredJobs = remember(jobs, selectedFilter) {
        val now = System.currentTimeMillis()
        when (selectedFilter) {
            QueueFilter.ALL -> jobs
            QueueFilter.PENDING -> jobs.filter { it.parsedStatus() == JobStatus.PENDING && !it.isExpiredNow(now) }
            QueueFilter.APPROVED -> jobs.filter { it.parsedStatus() == JobStatus.APPROVED }
            QueueFilter.PRINTING -> jobs.filter { it.parsedStatus() == JobStatus.PRINTING }
            QueueFilter.COMPLETED -> jobs.filter { it.parsedStatus() == JobStatus.COMPLETED }
            QueueFilter.EXPIRED -> jobs.filter { it.isExpiredNow(now) || it.parsedStatus() == JobStatus.EXPIRED }
        }
    }

    val pendingCount = remember(jobs) { jobs.count { it.parsedStatus() == JobStatus.PENDING } }
    val activePrintCount = remember(jobs) {
        jobs.count { it.parsedStatus() == JobStatus.APPROVED || it.parsedStatus() == JobStatus.PRINTING }
    }
    val totalRevenue = remember(jobs) {
        jobs.filter { it.parsedStatus() != JobStatus.REJECTED && it.parsedStatus() != JobStatus.EXPIRED }
            .sumOf { it.estimatedPrice }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Command Header Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = PressNavy),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = config.shopName,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${printers.count { it.online }}/${printers.size} PC Printers Online · ${config.autoDeleteHours}h Auto-Delete",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFA8CBFF)
                            )
                        }
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiTile(
                            label = "PENDING",
                            value = pendingCount.toString(),
                            accent = Color(0xFFFFB547),
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            label = "SPOOLING",
                            value = activePrintCount.toString(),
                            accent = Color(0xFF74A8FF),
                            modifier = Modifier.weight(1f)
                        )
                        KpiTile(
                            label = "EST. VALUE",
                            value = PricingCalculator.formatCurrency(config.currencySymbol, totalRevenue),
                            accent = Color(0xFF4ADEA7),
                            modifier = Modifier.weight(1.25f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isBusy, onClick = onSyncDrivePortal)
                                .testTag("sync_drive_portal_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    Icons.Filled.CloudSync,
                                    contentDescription = "Sync Google Drive portal jobs",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Sync QR Drive",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                            }
                        }

                        Surface(
                            color = Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isBusy, onClick = onPurgeExpired)
                                .testTag("purge_expired_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    Icons.Filled.AutoDelete,
                                    contentDescription = "Purge expired 24-hour files",
                                    tint = Color(0xFFFFB547),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Purge 24h",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QueueFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        // Loading / Error / Empty / Job Items
        when (jobsState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            is UiState.Error -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = jobsState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            is UiState.Success -> {
                if (filteredJobs.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.LocalPrintshop,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Text(
                                    text = if (jobs.isEmpty()) "Print Queue Is Clear" else "No ${selectedFilter.label} Jobs",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "Customers scan your front-desk QR code to upload PDFs directly, or tap below to create a counter kiosk job with instant price estimation.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = onOpenNewJobSheet,
                                    modifier = Modifier.testTag("empty_new_job_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("New Counter Print Job")
                                }
                            }
                        }
                    }
                } else {
                    items(filteredJobs, key = { it.id }) { job ->
                        PrintJobTicketCard(
                            job = job,
                            currencySymbol = config.currencySymbol,
                            onClick = { selectedJob = job }
                        )
                    }
                }
            }
        }
    }

    val activeJob = selectedJob?.let { current ->
        jobs.firstOrNull { it.id == current.id } ?: current
    }
    if (activeJob != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedJob = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            JobDetailApprovalSheet(
                job = activeJob,
                config = config,
                printers = printers,
                isBusy = isBusy,
                onOpenFile = { url ->
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(intent)
                    }
                },
                onPrintMobile = {
                    QrAndPrintUtils.printJobOnMobile(context, activeJob, config.currencySymbol)
                },
                onApproveAndDispatch = { printer ->
                    onApproveAndDispatch(activeJob, printer) {
                        selectedJob = null
                    }
                },
                onUpdateStatus = { nextStatus ->
                    onUpdateJobStatus(activeJob, nextStatus) {
                        if (nextStatus.isTerminal()) selectedJob = null
                    }
                },
                onDelete = {
                    onDeleteJob(activeJob.id) {
                        selectedJob = null
                    }
                },
                onAddPrinterShortcut = {
                    selectedJob = null
                    onGoToPrintersTab()
                },
                onClose = { selectedJob = null }
            )
        }
    }
}

@Composable
private fun KpiTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.68f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PrintJobTicketCard(
    job: PrintJob,
    currencySymbol: String,
    onClick: () -> Unit
) {
    val status = job.parsedStatus()
    val isColor = job.parsedColorMode() == ColorMode.COLOR
    val (statusBg, statusFg) = statusColors(status)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("job_card_${job.ticketCode}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = job.ticketCode,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = statusBg,
                        shape = RoundedCornerShape(99.dp)
                    ) {
                        Text(
                            text = status.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
                Text(
                    text = PricingCalculator.formatCurrency(currencySymbol, job.estimatedPrice),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isColor) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Description,
                        contentDescription = null,
                        tint = if (isColor) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.fileName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${job.customerName} · ${job.parsedSource().label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Spec Pill Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpecPill(
                    text = if (isColor) "COLOR" else "B&W",
                    highlight = isColor
                )
                SpecPill(text = job.paperSize)
                SpecPill(text = job.parsedSideMode().shortLabel)
                SpecPill(text = "${job.pageCount}pg × ${job.copies}")
                if (job.bindingNeeded) SpecPill(text = "BIND")
                if (job.laminationNeeded) SpecPill(text = "LAMINATE")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = PricingCalculator.formatRemainingExpiry(job.expiresAtMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (job.assignedPrinterName.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.Print,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = job.assignedPrinterName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecPill(text: String, highlight: Boolean = false) {
    Surface(
        color = if (highlight) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlight) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun statusColors(status: JobStatus): Pair<Color, Color> = when (status) {
    JobStatus.PENDING -> AmberContainer to OnAmberContainer
    JobStatus.APPROVED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    JobStatus.PRINTING -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
    JobStatus.COMPLETED -> EmeraldContainer to OnEmeraldContainer
    JobStatus.REJECTED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    JobStatus.EXPIRED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun JobDetailApprovalSheet(
    job: PrintJob,
    config: ShopConfig,
    printers: List<ShopPrinter>,
    isBusy: Boolean,
    onOpenFile: (String) -> Unit,
    onPrintMobile: () -> Unit,
    onApproveAndDispatch: (ShopPrinter) -> Unit,
    onUpdateStatus: (JobStatus) -> Unit,
    onDelete: () -> Unit,
    onAddPrinterShortcut: () -> Unit,
    onClose: () -> Unit
) {
    val status = job.parsedStatus()
    val defaultSelection = remember(printers, job) {
        printers.firstOrNull { it.id == job.assignedPrinterId }
            ?: printers.firstOrNull {
                it.online && (job.parsedColorMode() == ColorMode.BW || it.supportsColor)
            }
            ?: printers.firstOrNull { it.defaultPrinter }
            ?: printers.firstOrNull()
    }
    var selectedPrinterId by remember(defaultSelection) { mutableStateOf(defaultSelection?.id ?: "") }
    val selectedPrinter = printers.firstOrNull { it.id == selectedPrinterId }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${job.ticketCode} · ${status.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = job.fileName,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close job details")
            }
        }

        // Specifications & Pricing Summary
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DetailRow("Customer", "${job.customerName}${if (job.customerPhone.isNotBlank()) " · ${job.customerPhone}" else ""}")
                DetailRow("Print Mode", "${job.parsedColorMode().label} · ${job.parsedSideMode().label}")
                DetailRow("Paper & Layout", "${job.paperSize} · ${job.parsedOrientation().label} · Range: ${job.pageRange}")
                DetailRow("Volume", "${job.pageCount} page(s) × ${job.copies} cop(ies) · ${PricingCalculator.formatFileSize(job.fileSizeBytes)}")
                DetailRow(
                    "Finishing",
                    buildList {
                        if (job.bindingNeeded) add("Spiral Binding")
                        if (job.laminationNeeded) add("Lamination")
                    }.joinToString(", ").ifBlank { "Standard loose sheets" }
                )
                if (job.notes.isNotBlank()) {
                    DetailRow("Notes", job.notes)
                }
                DetailRow("Auto-Delete", PricingCalculator.formatRemainingExpiry(job.expiresAtMillis))
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Estimated Total", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = PricingCalculator.formatCurrency(config.currencySymbol, job.estimatedPrice),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Document Actions (Open Drive Link / Mobile Print)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (job.fileUrl.isNotBlank()) {
                OutlinedButton(
                    onClick = { onOpenFile(job.fileUrl) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open File")
                }
            }
            OutlinedButton(
                onClick = onPrintMobile,
                modifier = Modifier
                    .weight(1f)
                    .testTag("mobile_print_job_button")
            ) {
                Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Mobile Print")
            }
        }

        // Printer Routing Selection (when job is not terminal)
        if (!status.isTerminal()) {
            Text(
                text = "Select Computer Printer for Approval",
                style = MaterialTheme.typography.titleMedium
            )
            if (printers.isEmpty()) {
                Surface(
                    color = AmberContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "No computer printers added yet. Add your Xerox / Laser printers in the Printers tab to route approved jobs automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnAmberContainer
                        )
                        TextButton(onClick = onAddPrinterShortcut) {
                            Text("Go to Printers Tab")
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    printers.forEach { printer ->
                        val isSelected = printer.id == selectedPrinterId
                        val colorMismatch = job.parsedColorMode() == ColorMode.COLOR && !printer.supportsColor
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedPrinterId = printer.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { selectedPrinterId = printer.id }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(printer.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Queue: ${printer.systemQueueName} · ${if (printer.supportsColor) "Color" else "B&W"} · ${if (printer.online) "Online" else "Offline"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (colorMismatch) AmberPending else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { selectedPrinter?.let(onApproveAndDispatch) },
                enabled = !isBusy && selectedPrinter != null,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("approve_job_button")
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (selectedPrinter != null) "Approve & Print on ${selectedPrinter.name}" else "Select Printer to Approve",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Quick Status Updates
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onUpdateStatus(JobStatus.PRINTING) },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Printing")
                }
                Button(
                    onClick = { onUpdateStatus(JobStatus.COMPLETED) },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldReady),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mark_completed_button")
                ) {
                    Text("Completed")
                }
                OutlinedButton(
                    onClick = { onUpdateStatus(JobStatus.REJECTED) },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reject")
                }
            }
        }

        TextButton(
            onClick = onDelete,
            enabled = !isBusy,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .testTag("delete_job_button")
        ) {
            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Delete Document Record Now")
        }

        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}
