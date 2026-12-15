package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.DriveBridgeClient
import com.example.data.GitHubUpdater
import com.example.data.PrintDeskRepository
import com.example.data.model.ShopConfig
import com.example.ui.PrintDeskViewModel
import com.example.ui.UiState
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.FreeSetupAndUpdateScreen
import com.example.ui.screens.NewPrintJobSheet
import com.example.ui.screens.PrintersAndRatesScreen
import com.example.ui.screens.QrPosterScreen
import com.example.ui.screens.QueueDashboardScreen
import com.example.ui.theme.PrintDeskTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class DeskTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    QUEUE("Queue", Icons.Filled.Inbox, Icons.Outlined.Inbox),
    PRINTERS("Printers", Icons.Filled.Print, Icons.Outlined.Print),
    QR_POSTER("Shop QR", Icons.Filled.QrCode2, Icons.Outlined.QrCode2),
    FREE_SETUP("Free Kit", Icons.Filled.CloudDone, Icons.Outlined.CloudDone)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PrintDeskTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            PrintDeskShell(
                currentUserId = user.uid,
                ownerEmail = user.email.orEmpty()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrintDeskShell(
    currentUserId: String,
    ownerEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: PrintDeskViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                PrintDeskViewModel(
                    repository = PrintDeskRepository(db),
                    bridgeClient = DriveBridgeClient(),
                    githubUpdater = GitHubUpdater(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val configState by viewModel.shopConfigState.collectAsStateWithLifecycle()
    val printersState by viewModel.printersState.collectAsStateWithLifecycle()
    val jobsState by viewModel.jobsState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val config = (configState as? UiState.Success)?.data ?: ShopConfig(userId = currentUserId)
    val printers = (printersState as? UiState.Success)?.data ?: emptyList()

    var currentTab by remember { mutableStateOf(DeskTab.QUEUE) }
    var showNewJobSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(configState) {
        (configState as? UiState.Success)?.data?.let(viewModel::ensureAutoConfigured)
    }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearStatusBanner()
        }
    }

    BackHandler(enabled = currentTab != DeskTab.QUEUE) {
        currentTab = DeskTab.QUEUE
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        DeskTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (currentTab == DeskTab.QUEUE) {
                    ExtendedFloatingActionButton(
                        onClick = { showNewJobSheet = true },
                        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        text = { Text("Counter Job") },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_new_counter_job")
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        DeskTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        DeskTab.QUEUE -> QueueDashboardScreen(
                            config = config,
                            printers = printers,
                            jobsState = jobsState,
                            isBusy = isBusy,
                            onAutoPurgeCheck = viewModel::autoPurgeExpiredIfNeeded,
                            onSyncDrivePortal = viewModel::syncFromDrivePortal,
                            onPurgeExpired = viewModel::purgeExpiredNow,
                            onApproveAndDispatch = viewModel::approveAndDispatch,
                            onUpdateJobStatus = viewModel::updateJobStatus,
                            onDeleteJob = viewModel::deleteJob,
                            onOpenNewJobSheet = { showNewJobSheet = true },
                            onGoToPrintersTab = { currentTab = DeskTab.PRINTERS }
                        )

                        DeskTab.PRINTERS -> PrintersAndRatesScreen(
                            config = config,
                            printersState = printersState,
                            isBusy = isBusy,
                            onSavePrinter = viewModel::savePrinter,
                            onToggleOnline = viewModel::togglePrinterOnline,
                            onSetDefault = viewModel::setDefaultPrinter,
                            onDeletePrinter = viewModel::deletePrinter,
                            onSaveConfig = { updated -> viewModel.saveShopConfig(updated) }
                        )

                        DeskTab.QR_POSTER -> QrPosterScreen(
                            config = config,
                            onOpenKioskPreview = { showNewJobSheet = true },
                            onGoToFreeSetup = { currentTab = DeskTab.FREE_SETUP },
                            onShowMessage = viewModel::showMessage
                        )

                        DeskTab.FREE_SETUP -> FreeSetupAndUpdateScreen(
                            config = config,
                            printers = printers,
                            updateState = updateState,
                            isBusy = isBusy,
                            ownerEmail = ownerEmail,
                            onSaveConfig = { updated -> viewModel.saveShopConfig(updated) },
                            onSyncNow = viewModel::syncFromDrivePortal,
                            onCheckUpdates = { repo -> viewModel.checkGitHubUpdates(repo) },
                            onDownloadUpdate = { info -> viewModel.downloadAndInstallGitHubUpdate(context, info) },
                            onInstallApk = { apk -> viewModel.triggerInstallDownloadedApk(context, apk) },
                            onShowMessage = viewModel::showMessage,
                            onSignOut = {
                                signOut(credentialManager = credentialManager, scope = scope)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showNewJobSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNewJobSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            NewPrintJobSheet(
                config = config,
                isBusy = isBusy,
                onSubmitJob = { job ->
                    viewModel.createWalkInJob(job) {
                        showNewJobSheet = false
                        currentTab = DeskTab.QUEUE
                    }
                },
                onDismiss = { showNewJobSheet = false }
            )
        }
    }
}
