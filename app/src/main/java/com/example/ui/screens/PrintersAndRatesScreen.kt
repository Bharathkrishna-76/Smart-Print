package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.PaperSize
import com.example.data.model.PrinterType
import com.example.data.model.ShopConfig
import com.example.data.model.ShopPrinter
import com.example.ui.UiState
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.OnEmeraldContainer

@Composable
fun PrintersAndRatesScreen(
    config: ShopConfig,
    printersState: UiState<List<ShopPrinter>>,
    isBusy: Boolean,
    onSavePrinter: (ShopPrinter, () -> Unit) -> Unit,
    onToggleOnline: (ShopPrinter) -> Unit,
    onSetDefault: (String) -> Unit,
    onDeletePrinter: (String) -> Unit,
    onSaveConfig: (ShopConfig) -> Unit
) {
    var editingPrinter by remember { mutableStateOf<ShopPrinter?>(null) }
    var showPrinterDialog by remember { mutableStateOf(false) }

    // Editable pricing state synced to cloud ShopConfig
    var shopName by remember(config.shopName) { mutableStateOf(config.shopName) }
    var shopAddress by remember(config.shopAddress) { mutableStateOf(config.shopAddress) }
    var currency by remember(config.currencySymbol) { mutableStateOf(config.currencySymbol) }
    var bwSingle by remember(config.bwSingleRate) { mutableStateOf(config.bwSingleRate.toString()) }
    var bwDuplex by remember(config.bwDuplexRate) { mutableStateOf(config.bwDuplexRate.toString()) }
    var colorSingle by remember(config.colorSingleRate) { mutableStateOf(config.colorSingleRate.toString()) }
    var colorDuplex by remember(config.colorDuplexRate) { mutableStateOf(config.colorDuplexRate.toString()) }
    var a3Mult by remember(config.a3Multiplier) { mutableStateOf(config.a3Multiplier.toString()) }
    var bindingFee by remember(config.bindingFee) { mutableStateOf(config.bindingFee.toString()) }
    var laminationFee by remember(config.laminationFee) { mutableStateOf(config.laminationFee.toString()) }

    val printers = (printersState as? UiState.Success)?.data ?: emptyList()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Connected PC Printers", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Map printers installed on your shop computer for 1-tap routing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        editingPrinter = null
                        showPrinterDialog = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("add_printer_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        when (printersState) {
            is UiState.Loading -> {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp)) {
                        Text(
                            printersState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            is UiState.Success -> {
                if (printers.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("No Printers Configured Yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Add your Xerox copiers, color inkjets, or laser printers with their exact Windows/Mac printer queue name so approved jobs print automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(printers, key = { it.id }) { printer ->
                        PrinterCard(
                            printer = printer,
                            onToggleOnline = { onToggleOnline(printer) },
                            onSetDefault = { onSetDefault(printer.id) },
                            onEdit = {
                                editingPrinter = printer
                                showPrinterDialog = true
                            },
                            onDelete = { onDeletePrinter(printer.id) }
                        )
                    }
                }
            }
        }

        // Live Rate Card & Shop Profile Section
        item {
            Spacer(Modifier.height(6.dp))
            Text("Shop Profile & Live Pricing Card", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Used for instant customer quotes in both the Counter Kiosk and GitHub Pages QR portal.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = shopName,
                            onValueChange = { shopName = it },
                            label = { Text("Shop Name") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("shop_name_input")
                        )
                        OutlinedTextField(
                            value = currency,
                            onValueChange = { currency = it.take(5) },
                            label = { Text("Currency") },
                            singleLine = true,
                            modifier = Modifier.weight(0.6f)
                        )
                    }

                    OutlinedTextField(
                        value = shopAddress,
                        onValueChange = { shopAddress = it },
                        label = { Text("Shop Tagline / Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RateField("B&W 1-Side", bwSingle, { bwSingle = it }, Modifier.weight(1f))
                        RateField("B&W 2-Side", bwDuplex, { bwDuplex = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RateField("Color 1-Side", colorSingle, { colorSingle = it }, Modifier.weight(1f))
                        RateField("Color 2-Side", colorDuplex, { colorDuplex = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RateField("A3 Multiplier", a3Mult, { a3Mult = it }, Modifier.weight(1f))
                        RateField("Binding Fee", bindingFee, { bindingFee = it }, Modifier.weight(1f))
                        RateField("Lamination", laminationFee, { laminationFee = it }, Modifier.weight(1f))
                    }

                    Button(
                        onClick = {
                            onSaveConfig(
                                config.copy(
                                    shopName = shopName.trim().ifBlank { "PrintDesk Studio" },
                                    shopAddress = shopAddress.trim(),
                                    currencySymbol = currency.trim().ifBlank { "₹" },
                                    bwSingleRate = bwSingle.toDoubleOrNull() ?: config.bwSingleRate,
                                    bwDuplexRate = bwDuplex.toDoubleOrNull() ?: config.bwDuplexRate,
                                    colorSingleRate = colorSingle.toDoubleOrNull() ?: config.colorSingleRate,
                                    colorDuplexRate = colorDuplex.toDoubleOrNull() ?: config.colorDuplexRate,
                                    a3Multiplier = (a3Mult.toDoubleOrNull() ?: config.a3Multiplier).coerceIn(1.0, 10.0),
                                    bindingFee = bindingFee.toDoubleOrNull() ?: config.bindingFee,
                                    laminationFee = laminationFee.toDoubleOrNull() ?: config.laminationFee
                                )
                            )
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_rates_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Save Pricing & Shop Profile")
                    }
                }
            }
        }
    }

    if (showPrinterDialog) {
        PrinterEditorDialog(
            initial = editingPrinter,
            onDismiss = { showPrinterDialog = false },
            onSave = { printer ->
                onSavePrinter(printer) { showPrinterDialog = false }
            }
        )
    }
}

@Composable
private fun RateField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

@Composable
private fun PrinterCard(
    printer: ShopPrinter,
    onToggleOnline: () -> Unit,
    onSetDefault: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (printer.defaultPrinter) 1.5.dp else 1.dp,
            color = if (printer.defaultPrinter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("printer_card_${printer.name}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (printer.online) EmeraldContainer else MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Print,
                            contentDescription = null,
                            tint = if (printer.online) OnEmeraldContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(printer.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "OS Queue: ${printer.systemQueueName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Switch(
                    checked = printer.online,
                    onCheckedChange = { onToggleOnline() }
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallBadge(printer.parsedType().label)
                SmallBadge(if (printer.supportsColor) "Color" else "B&W")
                if (printer.supportsDuplex) SmallBadge("Duplex")
                SmallBadge(printer.supportedSizes.joinToString("/"))
                if (printer.online) {
                    SmallBadge("ONLINE", highlight = true)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PC: ${printer.hostComputer.ifBlank { "Shop-PC" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    IconButton(onClick = onSetDefault) {
                        Icon(
                            imageVector = if (printer.defaultPrinter) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Set as default printer",
                            tint = if (printer.defaultPrinter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit printer")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Filled.DeleteOutline,
                            contentDescription = "Delete printer",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallBadge(text: String, highlight: Boolean = false) {
    Surface(
        color = if (highlight) EmeraldContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(7.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlight) EmeraldReady else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun PrinterEditorDialog(
    initial: ShopPrinter?,
    onDismiss: () -> Unit,
    onSave: (ShopPrinter) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var queueName by remember { mutableStateOf(initial?.systemQueueName ?: "") }
    var hostPc by remember { mutableStateOf(initial?.hostComputer ?: "Counter-PC-01") }
    var type by remember { mutableStateOf(initial?.parsedType() ?: PrinterType.XEROX_COPIER) }
    var supportsColor by remember { mutableStateOf(initial?.supportsColor ?: false) }
    var supportsDuplex by remember { mutableStateOf(initial?.supportsDuplex ?: true) }
    var selectedSizes by remember { mutableStateOf(initial?.supportedSizes?.toSet() ?: setOf("A4")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Computer Printer" else "Edit Printer") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    placeholder = { Text("e.g. Canon Xerox Main") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("printer_name_input")
                )
                OutlinedTextField(
                    value = queueName,
                    onValueChange = { queueName = it },
                    label = { Text("Exact PC Printer Queue Name") },
                    placeholder = { Text("e.g. Canon_iR2425_PCL6") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("printer_queue_input")
                )
                OutlinedTextField(
                    value = hostPc,
                    onValueChange = { hostPc = it },
                    label = { Text("Connected Computer Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Hardware Type", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PrinterType.entries.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { item ->
                                FilterChip(
                                    selected = type == item,
                                    onClick = { type = item },
                                    label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Supports Full Color")
                    Switch(checked = supportsColor, onCheckedChange = { supportsColor = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Supports Both Sides (Duplex)")
                    Switch(checked = supportsDuplex, onCheckedChange = { supportsDuplex = it })
                }

                Text("Supported Paper Sizes", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperSize.entries.forEach { sz ->
                        val chosen = sz.name in selectedSizes
                        FilterChip(
                            selected = chosen,
                            onClick = {
                                selectedSizes = if (chosen && selectedSizes.size > 1) {
                                    selectedSizes - sz.name
                                } else {
                                    selectedSizes + sz.name
                                }
                            },
                            label = { Text(sz.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedQueue = queueName.trim().ifBlank { trimmedName.replace(" ", "_") }
                    if (trimmedName.isNotBlank()) {
                        onSave(
                            (initial ?: ShopPrinter()).copy(
                                name = trimmedName,
                                systemQueueName = trimmedQueue,
                                printerType = type.name,
                                supportsColor = supportsColor,
                                supportsDuplex = supportsDuplex,
                                supportedSizes = selectedSizes.toList(),
                                hostComputer = hostPc.trim()
                            )
                        )
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_printer_confirm_button")
            ) {
                Text("Save Printer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
