package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ColorMode
import com.example.data.model.FileSource
import com.example.data.model.JobStatus
import com.example.data.model.OrientationMode
import com.example.data.model.PaperSize
import com.example.data.model.PrintJob
import com.example.data.model.PricingCalculator
import com.example.data.model.ShopConfig
import com.example.data.model.SideMode
import com.example.util.QrAndPrintUtils
import kotlin.random.Random

@Composable
fun NewPrintJobSheet(
    config: ShopConfig,
    isBusy: Boolean,
    onSubmitJob: (PrintJob) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf("") }
    var fileUriString by remember { mutableStateOf("") }
    var fileMimeType by remember { mutableStateOf("application/pdf") }
    var fileSizeBytes by remember { mutableStateOf(0L) }
    var pageCount by remember { mutableIntStateOf(1) }
    var copies by remember { mutableIntStateOf(1) }
    var colorMode by remember { mutableStateOf(ColorMode.BW) }
    var paperSize by remember { mutableStateOf(PaperSize.A4) }
    var sideMode by remember { mutableStateOf(SideMode.SINGLE) }
    var orientation by remember { mutableStateOf(OrientationMode.PORTRAIT) }
    var pageRange by remember { mutableStateOf("All") }
    var bindingNeeded by remember { mutableStateOf(false) }
    var laminationNeeded by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    // Zero-permission Storage Access Framework picker (Google Play Policy compliant)
    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val info = QrAndPrintUtils.inspectPickedDocument(context, uri)
            fileUriString = info.uriString
            fileName = info.fileName
            fileMimeType = info.mimeType
            fileSizeBytes = info.sizeBytes
            pageCount = info.detectedPages
        }
    }

    val breakdown = remember(
        config, pageCount, copies, colorMode, paperSize, sideMode, bindingNeeded, laminationNeeded
    ) {
        PricingCalculator.calculate(
            config = config,
            pageCount = pageCount,
            copies = copies,
            colorMode = colorMode,
            paperSize = paperSize,
            sideMode = sideMode,
            bindingNeeded = bindingNeeded,
            laminationNeeded = laminationNeeded
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Counter / Kiosk Upload", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text("New Print Request", style = MaterialTheme.typography.headlineSmall)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Close new print request")
            }
        }

        // Zero-permission document picker
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (fileName.isNotBlank()) fileName else "Select PDF, Word Doc, or Image from Device",
                    style = MaterialTheme.typography.titleSmall
                )
                if (fileName.isNotBlank()) {
                    Text(
                        text = "$pageCount page(s) detected · ${PricingCalculator.formatFileSize(fileSizeBytes)} · Auto-deletes in ${config.autoDeleteHours}h",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        docPickerLauncher.launch(
                            arrayOf("application/pdf", "image/*", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                        )
                    },
                    modifier = Modifier.testTag("pick_document_button")
                ) {
                    Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (fileName.isBlank()) "Choose Document" else "Change Document")
                }
            }
        }

        OutlinedTextField(
            value = fileName,
            onValueChange = { fileName = it },
            label = { Text("Document Name") },
            placeholder = { Text("e.g. Resume_2026.pdf") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("job_filename_input")
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = customerName,
                onValueChange = { customerName = it },
                label = { Text("Customer Name") },
                placeholder = { Text("Walk-in") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("job_customer_name_input")
            )
            OutlinedTextField(
                value = customerPhone,
                onValueChange = { customerPhone = it },
                label = { Text("Phone (Opt)") },
                singleLine = true,
                modifier = Modifier.weight(0.9f)
            )
        }

        // Color Mode
        Text("Color Option", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ColorMode.entries.forEach { mode ->
                FilterChip(
                    selected = colorMode == mode,
                    onClick = { colorMode = mode },
                    label = { Text(mode.label) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("color_${mode.name.lowercase()}")
                )
            }
        }

        // Paper Size
        Text("Paper Size", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PaperSize.entries.forEach { size ->
                FilterChip(
                    selected = paperSize == size,
                    onClick = { paperSize = size },
                    label = { Text(size.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Print Sides
        Text("Print Sides", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SideMode.entries.forEach { side ->
                FilterChip(
                    selected = sideMode == side,
                    onClick = { sideMode = side },
                    label = { Text(side.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Orientation
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OrientationMode.entries.forEach { orient ->
                FilterChip(
                    selected = orientation == orient,
                    onClick = { orientation = orient },
                    label = { Text(orient.label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Pages & Copies Steppers
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StepperBox(
                label = "Pages",
                value = pageCount,
                onDecrement = { if (pageCount > 1) pageCount-- },
                onIncrement = { if (pageCount < 5000) pageCount++ },
                modifier = Modifier.weight(1f)
            )
            StepperBox(
                label = "Copies",
                value = copies,
                onDecrement = { if (copies > 1) copies-- },
                onIncrement = { if (copies < 500) copies++ },
                modifier = Modifier.weight(1f)
            )
        }

        // Finishing options
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Checkbox(checked = bindingNeeded, onCheckedChange = { bindingNeeded = it })
                Text("Bind (+${PricingCalculator.formatCurrency(config.currencySymbol, config.bindingFee)})", style = MaterialTheme.typography.bodySmall)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Checkbox(checked = laminationNeeded, onCheckedChange = { laminationNeeded = it })
                Text("Laminate (+${PricingCalculator.formatCurrency(config.currencySymbol, config.laminationFee)})", style = MaterialTheme.typography.bodySmall)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = pageRange,
                onValueChange = { pageRange = it },
                label = { Text("Page Range") },
                singleLine = true,
                modifier = Modifier.weight(0.8f)
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Instructions") },
                placeholder = { Text("Staple, cover...") },
                singleLine = true,
                modifier = Modifier.weight(1.2f)
            )
        }

        // Live Pricing Estimate Banner
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Estimated Total",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "${breakdown.sheetsPerCopy} sheet(s)/copy × $copies · ${colorMode.label} · ${paperSize.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
                Text(
                    text = PricingCalculator.formatCurrency(config.currencySymbol, breakdown.totalPrice),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Button(
            onClick = {
                val job = PrintJob(
                    ticketCode = "PD-${Random.nextInt(1000, 9999)}",
                    customerName = customerName.trim().ifBlank { "Walk-In Customer" },
                    customerPhone = customerPhone.trim(),
                    fileName = fileName.trim().ifBlank { "Counter_Document.pdf" },
                    fileMimeType = fileMimeType,
                    fileSizeBytes = fileSizeBytes,
                    fileSource = FileSource.LOCAL_KIOSK.name,
                    fileUrl = fileUriString,
                    driveFileId = "",
                    pageCount = pageCount.toLong(),
                    copies = copies.toLong(),
                    colorMode = colorMode.name,
                    paperSize = paperSize.name,
                    sideMode = sideMode.name,
                    orientation = orientation.name,
                    pageRange = pageRange.trim().ifBlank { "All" },
                    bindingNeeded = bindingNeeded,
                    laminationNeeded = laminationNeeded,
                    notes = notes.trim(),
                    estimatedPrice = breakdown.totalPrice,
                    status = JobStatus.PENDING.name
                )
                onSubmitJob(job)
            },
            enabled = !isBusy,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("submit_print_job_button")
        ) {
            Text(
                text = "Add to Print Queue · ${PricingCalculator.formatCurrency(config.currencySymbol, breakdown.totalPrice)}",
                style = MaterialTheme.typography.titleMedium
            )
        }

        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun StepperBox(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = onDecrement) {
                    Icon(Icons.Filled.Remove, contentDescription = "Decrease $label")
                }
                Text(value.toString(), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onIncrement) {
                    Icon(Icons.Filled.Add, contentDescription = "Increase $label")
                }
            }
        }
    }
}
