package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.FreeKitGenerator
import com.example.data.GitHubReleaseInfo
import com.example.data.model.PricingCalculator
import com.example.data.model.ShopConfig
import com.example.data.model.ShopPrinter
import com.example.ui.AppUpdateUiState
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.OnEmeraldContainer
import java.io.File
import java.util.UUID

private enum class FreeKitArtifact(val tabLabel: String, val fileName: String, val summary: String) {
    WIN_BAT(
        "Win 1-Click .bat",
        "pc-bridge/START_WINDOWS_AUTOCONFIG.bat",
        "Double-click on your shop Windows PC: installs dependencies, registers auto-start on boot, auto-discovers all printers & prints approved jobs."
    ),
    APPS_SCRIPT(
        "Drive 24h",
        "apps-script/Code.gs",
        "Zero-cost Google Apps Script storing files in private Google Drive with Owner Secret auth, PC printer auto-discovery & hourly 24h auto-deletion."
    ),
    PC_BRIDGE(
        "PC Bridge",
        "pc-bridge/printdesk_pc_bridge.py",
        "Windows/macOS/Linux computer agent that auto-discovers installed printers, sends approved jobs straight to the chosen printer & deletes temp files."
    ),
    PAGES(
        "GitHub Pages",
        "docs/index.html",
        "Segmented-theme (Paper / Studio Dark / Xerox Hi-Con) Customer QR Upload Portal + Owner PC Web Dashboard with zero-edit QR URL auto-config."
    ),
    WORKFLOW(
        "CI & Security",
        ".github/workflows/printdesk-ci-release.yml",
        "GitHub Actions workflow: Gitleaks secret scan, auto GitHub Pages deploy, and auto APK GitHub Releases for in-app updates."
    )
}

private fun derivePagesUrl(repo: String): String {
    val parts = repo.trim().split("/")
    return if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
        "https://${parts[0].trim().lowercase()}.github.io/${parts[1].trim()}/"
    } else {
        ""
    }
}

@Composable
fun FreeSetupAndUpdateScreen(
    config: ShopConfig,
    printers: List<ShopPrinter>,
    updateState: AppUpdateUiState,
    isBusy: Boolean,
    ownerEmail: String,
    onSaveConfig: (ShopConfig) -> Unit,
    onSyncNow: () -> Unit,
    onCheckUpdates: (String) -> Unit,
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit,
    onInstallApk: (File) -> Unit,
    onShowMessage: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current

    var githubRepo by remember(config.githubRepo) { mutableStateOf(config.githubRepo) }
    var githubPortalUrl by remember(config.githubPortalUrl) { mutableStateOf(config.githubPortalUrl) }
    var appsScriptUrl by remember(config.appsScriptUrl) { mutableStateOf(config.appsScriptUrl) }
    var bridgeSecret by remember(config.bridgeSecret) { mutableStateOf(config.bridgeSecret) }
    var retentionHours by remember(config.autoDeleteHours) { mutableStateOf(config.autoDeleteHours.toString()) }
    var selectedArtifact by remember { mutableStateOf(FreeKitArtifact.WIN_BAT) }

    val draftConfig = remember(config, githubRepo, githubPortalUrl, appsScriptUrl, bridgeSecret, retentionHours) {
        config.copy(
            githubRepo = githubRepo.trim(),
            githubPortalUrl = githubPortalUrl.trim(),
            appsScriptUrl = appsScriptUrl.trim(),
            bridgeSecret = bridgeSecret.trim(),
            autoDeleteHours = (retentionHours.toLongOrNull() ?: 24L).coerceIn(1L, 168L)
        )
    }

    val generatedCode = remember(selectedArtifact, draftConfig, printers) {
        when (selectedArtifact) {
            FreeKitArtifact.WIN_BAT -> FreeKitGenerator.generateWindowsAutoconfigBat(draftConfig)
            FreeKitArtifact.PAGES -> FreeKitGenerator.generateGitHubPortalHtml(draftConfig, printers)
            FreeKitArtifact.APPS_SCRIPT -> FreeKitGenerator.generateAppsScriptCode(draftConfig)
            FreeKitArtifact.PC_BRIDGE -> FreeKitGenerator.generatePcBridgeScript(draftConfig, printers)
            FreeKitArtifact.WORKFLOW -> FreeKitGenerator.generateGitHubWorkflowYaml(draftConfig)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Auto-Config Readiness & 1-Tap PC Printer + QR Sync
        item {
            val hasSecret = bridgeSecret.isNotBlank()
            val hasAppsScript = appsScriptUrl.trim().startsWith("https://")
            val hasPages = githubPortalUrl.trim().startsWith("https://") || derivePagesUrl(githubRepo).isNotBlank()
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Filled.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Config Readiness", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Everything possible is pre-configured automatically — zero HTML editing and zero manual printer typing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AutoConfigStatusRow(
                        done = hasSecret,
                        label = "Owner Security Secret Key (auto-generated on sign-in)"
                    )
                    AutoConfigStatusRow(
                        done = true,
                        label = "GitHub Pages Portal, CI/Security Workflow & 1-Click PC Installers bundled in repo"
                    )
                    AutoConfigStatusRow(
                        done = hasPages,
                        label = "GitHub Pages URL (auto-filled from owner/repo & embedded in QR)"
                    )
                    AutoConfigStatusRow(
                        done = hasAppsScript,
                        label = "Google Drive 24h Apps Script Web App URL connected"
                    )
                    AutoConfigStatusRow(
                        done = printers.isNotEmpty(),
                        label = if (printers.isEmpty()) {
                            "PC Printers: run 1-click PC installer then tap Auto-Sync below"
                        } else {
                            "${printers.size} PC printer(s) registered & ready for dispatch"
                        }
                    )

                    Button(
                        onClick = onSyncNow,
                        enabled = !isBusy && hasAppsScript,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("autoconfig_sync_now_button")
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Auto-Sync PC Printers & QR Jobs Now")
                    }
                }
            }
        }

        // 1. Self-Hosted GitHub Releases In-App Updater
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Filled.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("In-App Updates via GitHub Releases", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Installed: v${BuildConfig.VERSION_NAME} (No Play Store needed)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = githubRepo,
                        onValueChange = { updatedRepo ->
                            val previousDerived = derivePagesUrl(githubRepo)
                            githubRepo = updatedRepo
                            val newDerived = derivePagesUrl(updatedRepo)
                            if (newDerived.isNotBlank() && (githubPortalUrl.isBlank() || githubPortalUrl == previousDerived)) {
                                githubPortalUrl = newDerived
                            }
                        },
                        label = { Text("GitHub Repo (owner/repo)") },
                        placeholder = { Text("e.g. myxeroxshop/printdesk") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_repo_input")
                    )

                    Button(
                        onClick = { onCheckUpdates(githubRepo) },
                        enabled = updateState !is AppUpdateUiState.Checking && updateState !is AppUpdateUiState.Downloading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_github_update_button")
                    ) {
                        if (updateState is AppUpdateUiState.Checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Checking GitHub Releases...")
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Check for APK Update")
                        }
                    }

                    when (updateState) {
                        is AppUpdateUiState.Idle -> Unit
                        is AppUpdateUiState.Checking -> Unit
                        is AppUpdateUiState.Error -> {
                            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                                Text(
                                    updateState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        is AppUpdateUiState.Checked -> {
                            val info = updateState.info
                            Surface(
                                color = if (info.updateAvailable) EmeraldContainer else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (info.updateAvailable) {
                                            "New Release Available: ${info.tagName}"
                                        } else {
                                            "You are up to date (${info.tagName})"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (info.updateAvailable) OnEmeraldContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = info.body.take(260),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (info.apkDownloadUrl != null) {
                                            Button(
                                                onClick = { onDownloadUpdate(info) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("download_apk_button")
                                            ) {
                                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Download APK (${PricingCalculator.formatFileSize(info.apkSizeBytes)})")
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.htmlUrl)))
                                                }
                                            }
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open GitHub release", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                        is AppUpdateUiState.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Downloading ${updateState.info.tagName} (${(updateState.progress * 100).toInt()}%)...",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                LinearProgressIndicator(
                                    progress = { updateState.progress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        is AppUpdateUiState.ReadyToInstall -> {
                            Button(
                                onClick = { onInstallApk(updateState.apkFile) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("install_apk_button")
                            ) {
                                Text("Install Downloaded APK (${updateState.info.tagName})")
                            }
                        }
                    }
                }
            }
        }

        // 2. Free GitHub Pages + Google Drive + Security Configuration
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Free Cloud, Security & 24h Auto-Delete", style = MaterialTheme.typography.titleMedium)
                    }

                    OutlinedTextField(
                        value = githubPortalUrl,
                        onValueChange = { githubPortalUrl = it },
                        label = { Text("GitHub Pages Portal URL") },
                        placeholder = { Text("https://username.github.io/printdesk/") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_portal_url_input")
                    )

                    OutlinedTextField(
                        value = appsScriptUrl,
                        onValueChange = { appsScriptUrl = it },
                        label = { Text("Google Apps Script Web App URL") },
                        placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apps_script_url_input")
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = bridgeSecret,
                            onValueChange = { bridgeSecret = it.take(64) },
                            label = { Text("Owner Security Secret Key") },
                            placeholder = { Text("Protects Drive & PC Bridge") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("bridge_secret_input")
                        )
                        IconButton(
                            onClick = {
                                bridgeSecret = "pd_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                                onShowMessage("Generated new random owner security key. Tap Save below.")
                            }
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = "Generate random security key")
                        }
                    }

                    OutlinedTextField(
                        value = retentionHours,
                        onValueChange = { retentionHours = it.filter(Char::isDigit).take(3) },
                        label = { Text("Auto-Delete Documents After (Hours)") },
                        supportingText = { Text("Default: 24 hours. Applies to Firestore queue & Google Drive trigger.") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { onSaveConfig(draftConfig) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_free_setup_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Save Free Backend & Security Settings")
                    }
                }
            }
        }

        // 3. Ready-to-Deploy Zero-Cost Kit Generator (Segmented Switcher)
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
                    Text("Zero-Cost Deployment Kit", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Pre-filled with your live shop rates, connected printers, 24h auto-delete, and owner security secret.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FreeKitArtifact.entries.forEach { artifact ->
                            FilterChip(
                                selected = selectedArtifact == artifact,
                                onClick = { selectedArtifact = artifact },
                                label = { Text(artifact.tabLabel) },
                                modifier = Modifier.testTag("kit_tab_${artifact.name.lowercase()}")
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(selectedArtifact.fileName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(selectedArtifact.summary, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    // Code preview box
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = generatedCode.lines().take(24).joinToString("\n") + "\n...",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .padding(12.dp)
                                .horizontalScroll(rememberScrollState())
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText(selectedArtifact.fileName, generatedCode))
                                onShowMessage("Copied full ${selectedArtifact.fileName} to clipboard!")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("copy_kit_code_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Full File")
                        }
                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "PrintDesk ${selectedArtifact.fileName}")
                                    putExtra(Intent.EXTRA_TEXT, generatedCode)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Export ${selectedArtifact.fileName}"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_kit_code_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share File")
                        }
                    }
                }
            }
        }

        // 4. Shop Account & Sign Out
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Signed-in Shop Owner", style = MaterialTheme.typography.titleSmall)
                        Text(
                            ownerEmail.ifBlank { "Google Account Active" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoConfigStatusRow(
    done: Boolean,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = if (done) "Ready" else "Pending",
            tint = if (done) OnEmeraldContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

