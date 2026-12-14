package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.NavRoutes
import com.example.ui.components.CanonTopBar
import com.example.ui.screens.DocumentPrintScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PdfPrintScreen
import com.example.ui.screens.PhotoPrintScreen
import com.example.ui.screens.PrintQueueHistoryScreen
import com.example.ui.screens.PrintSettingsScreen
import com.example.ui.screens.PrinterConnectionScreen
import com.example.ui.theme.CanonUsbPrintTheme
import com.example.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CanonUsbPrintTheme {
                CanonUsbPrintApp()
            }
        }
    }
}

private data class TopNavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val PrimaryDestinations = listOf(
    TopNavDestination(NavRoutes.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    TopNavDestination(NavRoutes.PRINT_PDF, "PDF", Icons.Filled.PictureAsPdf, Icons.Outlined.PictureAsPdf),
    TopNavDestination(NavRoutes.PRINT_PHOTO, "Photo", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    TopNavDestination(NavRoutes.QUEUE_HISTORY, "History", Icons.Filled.History, Icons.Outlined.History),
    TopNavDestination(NavRoutes.SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

@Composable
fun CanonUsbPrintApp(vm: MainViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: NavRoutes.HOME

    val connectionState by vm.connectionState.collectAsStateWithLifecycle()
    val attachedDevices by vm.attachedDevices.collectAsStateWithLifecycle()
    val protocolLogs by vm.protocolLogs.collectAsStateWithLifecycle()
    val printSettings by vm.printSettings.collectAsStateWithLifecycle()
    val pdfState by vm.pdfState.collectAsStateWithLifecycle()
    val docState by vm.docState.collectAsStateWithLifecycle()
    val photoState by vm.photoState.collectAsStateWithLifecycle()
    val historyItems by vm.historyItems.collectAsStateWithLifecycle()
    val queueItems by vm.queueItems.collectAsStateWithLifecycle()
    val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Optional notifications; printing proceeds regardless */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.dismissBanner()
        }
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val (barTitle, barSubtitle, showBack) = when (currentRoute) {
        NavRoutes.HOME -> Triple("Canon USB Direct Print", "PIXMA MG2570S • Offline", false)
        NavRoutes.CONNECTION -> Triple("USB OTG & Protocol", "Canon MG2570S Diagnostics", true)
        NavRoutes.PRINT_PDF -> Triple("Print PDF", "Viewer & Page Ranges", true)
        NavRoutes.PRINT_PHOTO -> Triple("Print Photo", "4×6 & A4 Photo Studio", true)
        NavRoutes.PRINT_DOCUMENT -> Triple("Print Document", "TXT, Word & Excel to PDF", true)
        NavRoutes.SETTINGS -> Triple("Print Settings", "Paper, Quality & Margins", true)
        NavRoutes.QUEUE_HISTORY -> Triple("Queue & History", "Local Offline Print Log", true)
        else -> Triple("Canon USB Direct Print", null, false)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 680.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CanonTopBar(
                    title = barTitle,
                    subtitle = barSubtitle,
                    onBack = if (showBack) {
                        { navController.popBackStack() }
                    } else null
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        PrimaryDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail {
                        PrimaryDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = NavRoutes.HOME,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(NavRoutes.HOME) {
                        HomeScreen(
                            connectionState = connectionState,
                            recentHistory = historyItems,
                            queueItems = queueItems,
                            onConnectUsb = vm::connectUsbPrinter,
                            onReconnectUsb = vm::reconnectUsbPrinter,
                            onDisconnectUsb = vm::disconnectUsbPrinter,
                            onOpenConnectionDetails = { navController.navigate(NavRoutes.CONNECTION) },
                            onOpenPdfPrint = { navigateTopLevel(NavRoutes.PRINT_PDF) },
                            onOpenPhotoPrint = { navigateTopLevel(NavRoutes.PRINT_PHOTO) },
                            onOpenDocumentPrint = { navController.navigate(NavRoutes.PRINT_DOCUMENT) },
                            onOpenSettings = { navigateTopLevel(NavRoutes.SETTINGS) },
                            onOpenHistoryAndQueue = { navigateTopLevel(NavRoutes.QUEUE_HISTORY) },
                            onReprintHistory = vm::reprintFromHistory
                        )
                    }

                    composable(NavRoutes.CONNECTION) {
                        PrinterConnectionScreen(
                            hasUsbHostSupport = vm.hasUsbHostSupport,
                            connectionState = connectionState,
                            attachedDevices = attachedDevices,
                            protocolLogs = protocolLogs,
                            onConnect = vm::connectUsbPrinter,
                            onReconnect = vm::reconnectUsbPrinter,
                            onDisconnect = vm::disconnectUsbPrinter,
                            onRefreshStatus = vm::refreshUsbStatus,
                            onSoftReset = vm::sendSoftReset,
                            onSelectDevice = vm::requestDevicePermission,
                            onClearLogs = vm::clearProtocolLogs
                        )
                    }

                    composable(NavRoutes.PRINT_PDF) {
                        PdfPrintScreen(
                            state = pdfState,
                            settings = printSettings,
                            packetSummaryProvider = vm::describeCurrentCanonPacketFraming,
                            onPickPdfUri = vm::loadPdf,
                            onChangePage = vm::setPdfPage,
                            onZoomChange = vm::adjustPdfZoom,
                            onUpdateSettings = { transform -> vm.updateSettings(transform = transform) },
                            onPrintNow = { vm.printLoadedPdf(isFromDocumentTab = false, enqueueOnly = false) },
                            onAddToQueue = { vm.printLoadedPdf(isFromDocumentTab = false, enqueueOnly = true) }
                        )
                    }

                    composable(NavRoutes.PRINT_PHOTO) {
                        PhotoPrintScreen(
                            state = photoState,
                            settings = printSettings,
                            onPickPhotoUri = vm::loadPhoto,
                            onSelectPhotoPreset = vm::selectPhotoPreset,
                            onUpdateSettings = { transform -> vm.updateSettings(transform = transform) },
                            onPrintNow = { vm.printLoadedPhoto(enqueueOnly = false) },
                            onAddToQueue = { vm.printLoadedPhoto(enqueueOnly = true) }
                        )
                    }

                    composable(NavRoutes.PRINT_DOCUMENT) {
                        DocumentPrintScreen(
                            state = docState,
                            settings = printSettings,
                            onPickDocumentUri = vm::loadOfficeOrTextDocument,
                            onChangePage = vm::setDocPage,
                            onUpdateSettings = { transform -> vm.updateSettings(transform = transform) },
                            onPrintNow = { vm.printLoadedPdf(isFromDocumentTab = true, enqueueOnly = false) },
                            onAddToQueue = { vm.printLoadedPdf(isFromDocumentTab = true, enqueueOnly = true) }
                        )
                    }

                    composable(NavRoutes.SETTINGS) {
                        PrintSettingsScreen(
                            settings = printSettings,
                            onUpdateSettings = { transform -> vm.updateSettings(transform = transform) },
                            onSaveDefaults = vm::saveCurrentAsDefaults
                        )
                    }

                    composable(NavRoutes.QUEUE_HISTORY) {
                        PrintQueueHistoryScreen(
                            queueItems = queueItems,
                            historyItems = historyItems,
                            onRetryQueueJob = vm::retryQueueJob,
                            onCancelQueueJob = vm::cancelActiveOrQueuedJob,
                            onDeleteQueueJob = vm::deleteQueueJob,
                            onClearCompletedQueue = vm::clearCompletedQueueJobs,
                            onReprintHistory = vm::reprintFromHistory,
                            onDeleteHistoryItem = vm::deleteHistoryItem,
                            onClearHistory = vm::clearHistory
                        )
                    }
                }
            }
        }
    }
}
