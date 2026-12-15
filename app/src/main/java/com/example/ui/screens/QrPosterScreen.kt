package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.PricingCalculator
import com.example.data.model.ShopConfig
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.OnEmeraldContainer
import com.example.ui.theme.PressNavy
import com.example.util.QrAndPrintUtils
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private fun encodeQueryParam(value: String): String =
    URLEncoder.encode(value, StandardCharsets.UTF_8.name())

@Composable
fun QrPosterScreen(
    config: ShopConfig,
    onOpenKioskPreview: () -> Unit,
    onGoToFreeSetup: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val basePortalUrl = remember(config.githubPortalUrl, config.githubRepo) {
        when {
            config.githubPortalUrl.startsWith("https://") -> config.githubPortalUrl.trim()
            config.githubRepo.contains("/") -> {
                val parts = config.githubRepo.trim().split("/")
                "https://${parts[0].lowercase()}.github.io/${parts[1]}/"
            }
            else -> "https://YOUR_GITHUB_USERNAME.github.io/printdesk/"
        }
    }
    val hasAutoConfigBackend = config.appsScriptUrl.startsWith("https://")
    val autoConfigQrUrl = remember(basePortalUrl, config) {
        if (!config.appsScriptUrl.startsWith("https://")) {
            basePortalUrl
        } else {
            val separator = if (basePortalUrl.contains("?")) "&" else "?"
            val query = listOf(
                "api=${encodeQueryParam(config.appsScriptUrl.trim())}",
                "shop=${encodeQueryParam(config.shopName)}",
                "curr=${encodeQueryParam(config.currencySymbol)}",
                "bws=${config.bwSingleRate}",
                "bwd=${config.bwDuplexRate}",
                "cs=${config.colorSingleRate}",
                "cd=${config.colorDuplexRate}",
                "a3=${config.a3Multiplier}",
                "bind=${config.bindingFee}",
                "lam=${config.laminationFee}"
            ).joinToString("&")
            "$basePortalUrl$separator$query"
        }
    }
    val isUrlConfigured = config.githubPortalUrl.startsWith("https://") || config.githubRepo.contains("/")
    val qrBitmap = remember(autoConfigQrUrl) {
        QrAndPrintUtils.generateQrBitmap(autoConfigQrUrl, 680)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Front-Desk QR Stand Poster", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Paste this QR code in front of your xerox shop so customers scan, upload PDFs, pick specs & see instant prices without WhatsApp or pendrives.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!isUrlConfigured) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Add your free GitHub Pages URL in Free Setup so this QR opens your live customer upload portal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = onGoToFreeSetup) {
                            Text("Setup")
                        }
                    }
                }
            }
        }

        // Printable Counter Stand Poster Preview
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Poster Header
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PressNavy)
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = config.shopName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "SCAN TO UPLOAD & PRINT INSTANTLY",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFA8CBFF),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "No WhatsApp · No Pendrive · Auto-deleted after ${config.autoDeleteHours}h",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center
                        )
                    }

                    // Scannable QR Bitmap
                    Spacer(Modifier.height(20.dp))
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Box(
                            modifier = Modifier.padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "Scannable shop QR code for $basePortalUrl",
                                    modifier = Modifier
                                        .size(230.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Icon(
                                    Icons.Filled.QrCode2,
                                    contentDescription = null,
                                    modifier = Modifier.size(160.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = basePortalUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    if (hasAutoConfigBackend) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            color = EmeraldContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "Zero-Edit Auto-Config Embedded in QR",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnEmeraldContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Transparent Pricing Strip on Poster
                    val sym = config.currencySymbol
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("LIVE PRINT RATES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(
                                "B&W: ${PricingCalculator.formatCurrency(sym, config.bwSingleRate)} (1-Side) · ${PricingCalculator.formatCurrency(sym, config.bwDuplexRate)} (2-Side)",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Color: ${PricingCalculator.formatCurrency(sym, config.colorSingleRate)} (1-Side) · ${PricingCalculator.formatCurrency(sym, config.colorDuplexRate)} (2-Side)",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Binding: ${PricingCalculator.formatCurrency(sym, config.bindingFee)} · Lamination: ${PricingCalculator.formatCurrency(sym, config.laminationFee)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }
        }

        // Poster Actions
        item {
            Button(
                onClick = { QrAndPrintUtils.printQrPoster(context, config, autoConfigQrUrl) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("print_qr_poster_button")
            ) {
                Icon(Icons.Filled.Print, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Print A4 Shop Counter QR Poster")
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("PrintDesk Portal URL", autoConfigQrUrl))
                        onShowMessage(
                            if (hasAutoConfigBackend) {
                                "Auto-configured Portal URL copied to clipboard."
                            } else {
                                "Portal URL copied to clipboard."
                            }
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("copy_portal_url_button")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Link")
                }

                OutlinedButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "${config.shopName} — Upload & Print")
                            putExtra(Intent.EXTRA_TEXT, "Upload your PDF & check instant print price at ${config.shopName}: $autoConfigQrUrl")
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Print Portal"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("share_portal_url_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Link")
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onOpenKioskPreview,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("open_kiosk_preview_button")
            ) {
                Icon(Icons.Filled.AddCircleOutline, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open Customer Counter Kiosk Form")
            }
        }
    }
}
