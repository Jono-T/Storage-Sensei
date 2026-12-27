package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.FileEntry
import com.example.data.FormatUtils
import com.example.data.ReportFormat
import com.example.data.StorageScanner
import com.example.data.StorageVolumeInfo
import com.example.shizuku.ShizukuManager
import com.example.ui.AppTab
import com.example.ui.MainUiState
import com.example.ui.ScanState
import com.example.ui.SenseiTool
import com.example.ui.StorageViewModel
import com.example.ui.components.DeleteFileConfirmDialog
import com.example.ui.components.FileInspectorSheet
import com.example.ui.components.OnboardingEmptyView
import com.example.ui.components.ScanningOverlayBanner
import com.example.ui.components.SenseiIcons
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.FoldersScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.StorageContentRoute
import com.example.ui.screens.StorageContentScreen
import com.example.ui.screens.TypesScreen
import com.example.ui.screens.tools.AppCleanerScreen
import com.example.ui.screens.tools.AppControlScreen
import com.example.ui.screens.tools.CorpseFinderScreen
import com.example.ui.screens.tools.DeduplicatorScreen
import com.example.ui.screens.tools.SystemCleanerScreen
import com.example.ui.theme.LocalSenseiPalette
import com.example.ui.theme.MonoDataSmall
import com.example.ui.theme.StorageSenseiTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: StorageViewModel = viewModel()
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            StorageSenseiTheme(
                darkTheme = uiState.isDarkTheme,
                dynamicColor = uiState.isDynamicColor,
            ) {
                StorageSenseiApp(
                    uiState = uiState,
                    viewModel = vm,
                )
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val labelRes: Int,
    @DrawableRes val selectedIconRes: Int,
    @DrawableRes val unselectedIconRes: Int,
    val tag: String,
)

private val navDestinations = listOf(
    NavDestination(AppTab.HOME, R.string.tab_home, R.drawable.ic_rounded_space_dashboard, R.drawable.ic_outlined_space_dashboard, "nav_home"),
    NavDestination(AppTab.MAP, R.string.tab_map, R.drawable.ic_rounded_grid_view, R.drawable.ic_outlined_grid_view, "nav_map"),
    NavDestination(AppTab.FILES, R.string.tab_files, R.drawable.ic_rounded_description, R.drawable.ic_outlined_description, "nav_files"),
    NavDestination(AppTab.FOLDERS, R.string.tab_folders, R.drawable.ic_rounded_folder, R.drawable.ic_outlined_folder, "nav_folders"),
    NavDestination(AppTab.TYPES, R.string.tab_types, R.drawable.ic_rounded_pie_chart, R.drawable.ic_outlined_pie_chart, "nav_types"),
)

@Composable
private fun StorageSenseiApp(
    uiState: MainUiState,
    viewModel: StorageViewModel,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val palette = LocalSenseiPalette.current

    // Hoisted scroll states so switching tabs or drilling into folders preserves scroll positions
    val homeListState = rememberLazyListState()
    val filesListState = rememberLazyListState()
    val typesListState = rememberLazyListState()
    val folderListStates = remember { mutableStateMapOf<String, LazyListState>() }

    // Refresh Shizuku & Usage Access state on resume; remove observer on dispose to avoid leaks
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResumeRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Predictive/system back navigation: unwind inspector, tool screens, storage content, drill-downs, then tabs to HOME
    val canHandleBack = uiState.inspectedFile != null ||
        uiState.activeTool != null ||
        uiState.storageContentRoute != null ||
        (uiState.activeTab == AppTab.MAP && uiState.treemapFolderStack.size > 1) ||
        (uiState.activeTab == AppTab.FOLDERS && !uiState.showAllFoldersFlat && uiState.folderStack.size > 1) ||
        (uiState.activeTab == AppTab.TYPES && uiState.selectedCategoryDetail != null) ||
        uiState.activeTab != AppTab.HOME

    BackHandler(enabled = canHandleBack) {
        when {
            uiState.inspectedFile != null -> viewModel.inspectFile(null)
            uiState.activeTool != null -> viewModel.closeTool()
            uiState.storageContentRoute != null -> viewModel.navigateBackStorageContent()
            uiState.activeTab == AppTab.MAP && viewModel.navigateUpTreemap() -> Unit
            uiState.activeTab == AppTab.FOLDERS && !uiState.showAllFoldersFlat && viewModel.navigateUpFolder() -> Unit
            uiState.activeTab == AppTab.TYPES && viewModel.closeCategoryDetail() -> Unit
            uiState.activeTab != AppTab.HOME -> viewModel.selectTab(AppTab.HOME)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val genericTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onTreeUriGranted(uri)
        }
    }

    val volumeTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val uri = activityResult.data?.data
            if (uri != null) {
                viewModel.onTreeUriGranted(uri)
            }
        }
    }

    val launchAnyFolderPicker: () -> Unit = {
        runCatching { genericTreeLauncher.launch(null) }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("No folder picker available on this device.") }
        }
    }

    val legacyStoragePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onResumeRefresh()
        if (granted) {
            viewModel.scanWholePhone()
        } else {
            val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                .firstOrNull { it is Activity } as? Activity
            val permanentlyDenied = activity != null &&
                !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                )
            scope.launch {
                val msg = if (permanentlyDenied) {
                    "Storage permission is disabled. Enable it in App Info settings to scan the whole phone."
                } else {
                    "Storage permission is needed to scan the whole phone."
                }
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    val requestFullPhoneAccess: (StorageVolumeInfo?) -> Unit = { volume ->
        if (uiState.shizukuStatus.isReady || uiState.hasAllFilesAccess) {
            viewModel.scanWholePhone(volume)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                context.startActivity(StorageScanner.createAllFilesAccessIntent(context))
            }.onFailure {
                scope.launch { snackbarHostState.showSnackbar("Could not open All Files Access settings.") }
            }
        } else {
            legacyStoragePermissionLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    val launchVolumePicker: (StorageVolumeInfo) -> Unit = { volume ->
        if ((uiState.shizukuStatus.isReady || uiState.hasAllFilesAccess) && volume.path != null) {
            viewModel.scanWholePhone(volume)
        } else if (volume.isPrimary) {
            requestFullPhoneAccess(volume)
        } else {
            val intent = StorageScanner.createVolumeTreeIntent(context, volume)
            if (intent != null) {
                runCatching { volumeTreeLauncher.launch(intent) }.onFailure { launchAnyFolderPicker() }
            } else {
                launchAnyFolderPicker()
            }
        }
    }

    val openSystemStorage: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Could not open system storage settings.") }
        }
    }

    val openUsageAccess: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Could not open Usage Access settings.") }
        }
    }

    val openAppInfo: (String) -> Unit = { pkg ->
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
            }
            context.startActivity(intent)
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Could not open App Info for $pkg.") }
        }
    }

    val launchApp: (String) -> Unit = { pkg ->
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            runCatching { context.startActivity(intent) }.onFailure {
                scope.launch { snackbarHostState.showSnackbar("Could not launch $pkg.") }
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("Cannot launch $pkg.") }
        }
    }

    val uninstallApp: (String) -> Unit = { pkg ->
        if (uiState.shizukuStatus.isReady) {
            viewModel.uninstallAppViaShizuku(pkg)
        } else {
            runCatching {
                val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null))
                context.startActivity(intent)
            }.onFailure {
                scope.launch { snackbarHostState.showSnackbar("Could not open uninstall prompt for $pkg.") }
            }
        }
    }

    val openFile: (FileEntry) -> Unit = { file ->
        val shareUri = StorageScanner.toShareableUri(context, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(shareUri, file.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, file.name))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.error_no_app_to_open)) }
        }
    }

    val shareFile: (FileEntry) -> Unit = { file ->
        val shareUri = StorageScanner.toShareableUri(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = file.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, file.name))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Could not share this file.") }
        }
    }

    val shareFiles: (List<FileEntry>) -> Unit = { files ->
        if (files.size == 1) {
            shareFile(files.first())
        } else if (files.isNotEmpty()) {
            val uris = ArrayList<Uri>(files.map { StorageScanner.toShareableUri(context, it) })
            val commonMime = files.map { it.mimeType.ifBlank { "*/*" } }.distinct().singleOrNull() ?: "*/*"
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = commonMime
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share_file)))
            }.onFailure {
                scope.launch { snackbarHostState.showSnackbar("Could not share selected files.") }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = uiState.activeTool == null && uiState.activeTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(
                                            if (selected) dest.selectedIconRes else dest.unselectedIconRes
                                        ),
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                modifier = Modifier.testTag(dest.tag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        Spacer(modifier = Modifier.weight(0.2f))
                        navDestinations.forEach { dest ->
                            val selected = uiState.activeTool == null && uiState.activeTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(
                                            if (selected) dest.selectedIconRes else dest.unselectedIconRes
                                        ),
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                modifier = Modifier.testTag(dest.tag),
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    VerticalDivider(color = palette.hairline)
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (uiState.activeTool == null && uiState.storageContentRoute == null) {
                        TopHeaderBar(
                            activeSourceName = uiState.activeResult?.source?.displayName,
                            activeSourceSize = uiState.activeResult?.totalBytes,
                            isScanning = uiState.scanState is ScanState.Scanning,
                            isExporting = uiState.isExportingReport,
                            hasActiveResult = uiState.activeResult != null,
                            canExportReport = uiState.activeResult != null || uiState.primaryStorage != null,
                            isDarkTheme = uiState.isDarkTheme,
                            isDynamicColor = uiState.isDynamicColor,
                            onAddFolder = launchAnyFolderPicker,
                            onRescan = viewModel::rescanActiveSource,
                            onExportReport = { format ->
                                viewModel.exportReport(format) { shareIntent ->
                                    runCatching { context.startActivity(shareIntent) }.onFailure {
                                        scope.launch { snackbarHostState.showSnackbar("No app available to share report.") }
                                    }
                                }
                            },
                            onToggleTheme = viewModel::toggleTheme,
                            onToggleDynamicColor = viewModel::toggleDynamicColor,
                        )
                    }

                    AnimatedVisibility(
                        visible = uiState.scanState is ScanState.Scanning,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        val scan = uiState.scanState as? ScanState.Scanning
                        if (scan != null) {
                            ScanningOverlayBanner(
                                progress = scan.progress,
                                onCancel = viewModel::cancelScan,
                            )
                        }
                    }

                    // Active Tool Sub-Screen OR Storage Content Drill-Down OR Main Tab Content
                    val tool = uiState.activeTool
                    val contentRoute = uiState.storageContentRoute
                    if (tool != null) {
                        when (tool) {
                            SenseiTool.CORPSE_FINDER -> CorpseFinderScreen(
                                items = uiState.corpses,
                                statusMessage = uiState.corpseStatusMessage,
                                isScanning = uiState.isScanningCorpses,
                                shizukuReady = uiState.shizukuStatus.isReady,
                                onBack = { viewModel.closeTool() },
                                onScan = viewModel::scanCorpses,
                                onConnectShizuku = { ShizukuManager.requestPermissionOrConnect(context) },
                                onDeleteItem = viewModel::deleteCorpse,
                                onDeleteAll = viewModel::deleteAllCorpses,
                                modifier = Modifier.weight(1f),
                            )
                            SenseiTool.SYSTEM_CLEANER -> SystemCleanerScreen(
                                items = uiState.junkItems,
                                capReason = uiState.junkCapReason,
                                isScanning = uiState.isScanningJunk,
                                shizukuReady = uiState.shizukuStatus.isReady,
                                hasSafScan = uiState.activeResult != null,
                                onBack = { viewModel.closeTool() },
                                onScan = viewModel::scanSystemJunk,
                                onConnectShizuku = { ShizukuManager.requestPermissionOrConnect(context) },
                                onPickFolder = launchAnyFolderPicker,
                                onDeleteItem = viewModel::deleteJunkItem,
                                onCleanAll = viewModel::cleanJunkItems,
                                modifier = Modifier.weight(1f),
                            )
                            SenseiTool.APP_CLEANER -> AppCleanerScreen(
                                items = uiState.appCaches,
                                isScanning = uiState.isScanningCaches,
                                shizukuReady = uiState.shizukuStatus.isReady,
                                hasUsageAccess = uiState.hasUsageAccess,
                                onBack = { viewModel.closeTool() },
                                onScan = { viewModel.scanAppCaches(forceRefresh = true) },
                                onConnectShizuku = { ShizukuManager.requestPermissionOrConnect(context) },
                                onOpenUsageAccess = openUsageAccess,
                                onTrimAllCaches = viewModel::trimAllCaches,
                                onClearAppCache = { viewModel.clearAppCache(it.packageName) },
                                onOpenAppInfo = openAppInfo,
                                modifier = Modifier.weight(1f),
                            )
                            SenseiTool.DEDUPLICATOR -> DeduplicatorScreen(
                                groups = uiState.duplicateGroups,
                                skippedCount = uiState.duplicateSkippedCount,
                                skippedShizukuCount = uiState.duplicateSkippedShizukuCount,
                                isScanning = uiState.isScanningDuplicates,
                                progressProcessed = uiState.duplicateProgressProcessed,
                                progressTotal = uiState.duplicateProgressTotal,
                                hasSafScan = uiState.activeResult != null,
                                onBack = { viewModel.closeTool() },
                                onScan = viewModel::scanDuplicates,
                                onCancelScan = viewModel::cancelDuplicateScan,
                                onPickFolder = launchAnyFolderPicker,
                                onInspectFile = viewModel::inspectFile,
                                onDeleteDuplicate = { file -> viewModel.deleteFilesBatch(listOf(file)) },
                                onDeleteDuplicatesBatch = viewModel::deleteFilesBatch,
                                modifier = Modifier.weight(1f),
                            )
                            SenseiTool.APP_CONTROL -> AppControlScreen(
                                apps = uiState.installedApps,
                                isLoading = uiState.isLoadingApps,
                                shizukuReady = uiState.shizukuStatus.isReady,
                                onBack = { viewModel.closeTool() },
                                onRefresh = { viewModel.loadInstalledApps(forceRefresh = true) },
                                onLaunchApp = launchApp,
                                onOpenAppInfo = openAppInfo,
                                onForceStop = viewModel::forceStopApp,
                                onClearCache = viewModel::clearAppCache,
                                onUninstallApp = uninstallApp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else if (contentRoute != null) {
                        StorageContentScreen(
                            route = contentRoute,
                            breakdown = uiState.primaryStorage,
                            activeResult = uiState.activeResult,
                            folderStack = uiState.storageContentFolderStack,
                            sortOption = uiState.storageContentSort,
                            showHidden = uiState.storageContentShowHidden,
                            installedApps = uiState.installedApps,
                            isLoadingApps = uiState.isLoadingApps,
                            isRefreshing = uiState.isRefreshingPrimary || uiState.scanState is ScanState.Scanning,
                            shizukuReady = uiState.shizukuStatus.isReady,
                            onBack = { viewModel.navigateBackStorageContent() },
                            onRefresh = {
                                when (contentRoute) {
                                    StorageContentRoute.Root -> viewModel.refreshPrimaryStorage(forceRefresh = true)
                                    StorageContentRoute.Apps -> viewModel.loadInstalledApps(forceRefresh = true)
                                    is StorageContentRoute.UserFiles -> {
                                        if (uiState.activeResult != null) viewModel.rescanActiveSource()
                                        else requestFullPhoneAccess(null)
                                    }
                                }
                            },
                            onOpenApps = { viewModel.openStorageContent(StorageContentRoute.Apps) },
                            onOpenUserFiles = {
                                val rootId = uiState.activeResult?.rootFolderId ?: ""
                                viewModel.openStorageContent(StorageContentRoute.UserFiles(rootId))
                            },
                            onOpenSystemStorage = openSystemStorage,
                            onScanWholePhone = { requestFullPhoneAccess(null) },
                            onNavigateFolder = viewModel::navigateStorageContentFolder,
                            onJumpBreadcrumb = viewModel::jumpStorageContentBreadcrumb,
                            onSelectSort = viewModel::setStorageContentSort,
                            onToggleShowHidden = viewModel::toggleStorageContentShowHidden,
                            onInspectFile = viewModel::inspectFile,
                            onLaunchApp = launchApp,
                            onOpenAppInfo = openAppInfo,
                            onForceStopApp = viewModel::forceStopApp,
                            onClearAppCache = viewModel::clearAppCache,
                            onUninstallApp = uninstallApp,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Crossfade(
                            targetState = uiState.activeTab,
                            modifier = Modifier.weight(1f),
                            label = "tab_crossfade",
                        ) { tab ->
                            val activeResult = uiState.activeResult
                            when {
                                tab == AppTab.HOME -> HomeScreen(
                                    primaryStorage = uiState.primaryStorage,
                                    isRefreshing = uiState.isRefreshingPrimary || uiState.scanState is ScanState.Scanning,
                                    volumes = uiState.volumes,
                                    shizukuStatus = uiState.shizukuStatus,
                                    shizukuBannerDismissed = uiState.shizukuBannerDismissed,
                                    hasUsageAccess = uiState.hasUsageAccess,
                                    hasAllFilesAccess = uiState.hasAllFilesAccess,
                                    corpseCount = uiState.corpses.size,
                                    junkBytes = uiState.junkTotalBytes,
                                    cacheBytes = uiState.cacheTotalBytes,
                                    duplicateWastedBytes = uiState.duplicateWastedBytes,
                                    installedAppCount = uiState.installedApps.size,
                                    scanDelta = uiState.scanDelta,
                                    storageHistory = uiState.storageHistory,
                                    growthSummary7d = uiState.growthSummary7d,
                                    growthSummary30d = uiState.growthSummary30d,
                                    isQuickScanning = uiState.isQuickScanning,
                                    quickScanCompletedOnce = uiState.quickScanCompletedOnce,
                                    isScanningCorpses = uiState.isScanningCorpses,
                                    isScanningJunk = uiState.isScanningJunk,
                                    isScanningCaches = uiState.isScanningCaches,
                                    isScanningDuplicates = uiState.isScanningDuplicates,
                                    onQuickScan = viewModel::runQuickScan,
                                    onShizukuAction = { ShizukuManager.requestPermissionOrConnect(context) },
                                    onDismissShizukuBanner = { viewModel.setShizukuBannerDismissed(true) },
                                    onShowShizukuBanner = { viewModel.setShizukuBannerDismissed(false) },
                                    onOpenUsageAccess = openUsageAccess,
                                    onScanWholePhone = { requestFullPhoneAccess(null) },
                                    onRefreshPrimary = {
                                        viewModel.refreshPrimaryStorage(forceRefresh = true)
                                        if (uiState.hasAllFilesAccess || uiState.shizukuStatus.isReady) {
                                            viewModel.scanWholePhone()
                                        }
                                    },
                                    onOpenTool = viewModel::openTool,
                                    onOpenStorageContentRoot = {
                                        viewModel.openStorageContent(StorageContentRoute.Root)
                                    },
                                    onOpenApps = {
                                        viewModel.openStorageContent(StorageContentRoute.Apps)
                                    },
                                    onOpenUserFiles = {
                                        val rootId = activeResult?.rootFolderId ?: ""
                                        viewModel.openStorageContent(StorageContentRoute.UserFiles(rootId))
                                    },
                                    onOpenSystemStorage = openSystemStorage,
                                    onAnalyzeVolume = launchVolumePicker,
                                    listState = homeListState,
                                )

                                activeResult == null -> OnboardingEmptyView(
                                    volumes = uiState.volumes,
                                    savedSources = uiState.savedSources,
                                    onScanAnyFolder = { requestFullPhoneAccess(null) },
                                    onAnalyzeVolume = launchVolumePicker,
                                    onSelectSavedSource = viewModel::selectSavedSource,
                                    onRemoveSavedSource = viewModel::removeSavedSource,
                                    onOpenSystemStorage = openSystemStorage,
                                )

                                tab == AppTab.MAP -> MapScreen(
                                    result = activeResult,
                                    volumes = uiState.volumes,
                                    savedSources = uiState.savedSources,
                                    folderStack = uiState.treemapFolderStack,
                                    selectedItemId = uiState.selectedTreemapItemId,
                                    colorMode = uiState.treemapColorMode,
                                    onSelectSavedSource = viewModel::selectSavedSource,
                                    onRemoveSavedSource = viewModel::removeSavedSource,
                                    onAddSource = launchAnyFolderPicker,
                                    onAnalyzeVolume = launchVolumePicker,
                                    onJumpBreadcrumb = viewModel::jumpTreemapBreadcrumb,
                                    onNavigateUp = viewModel::navigateUpTreemap,
                                    onToggleColorMode = viewModel::setTreemapColorMode,
                                    onSelectTreemapItem = viewModel::selectTreemapItem,
                                    onDrillIntoFolder = viewModel::drillIntoTreemapFolder,
                                    onInspectFile = viewModel::inspectFile,
                                    onOpenCategory = { cat ->
                                        viewModel.openCategoryDetail(cat)
                                        viewModel.selectTab(AppTab.TYPES)
                                    },
                                    onJumpToInsight = viewModel::jumpToInsight,
                                    scanDelta = uiState.scanDelta,
                                )

                                tab == AppTab.FILES -> FilesScreen(
                                    result = activeResult,
                                    filteredState = uiState.filteredFilesState,
                                    searchQuery = uiState.fileSearchQuery,
                                    selectedCategory = uiState.fileCategoryFilter,
                                    sortOption = uiState.fileSortOption,
                                    minSizeBytes = uiState.fileMinSizeBytes,
                                    olderThanDays = uiState.fileOlderThanDays,
                                    onSearchChange = viewModel::updateFileSearch,
                                    onSelectCategory = viewModel::selectFileCategoryFilter,
                                    onSelectSort = viewModel::selectFileSort,
                                    onSetMinSize = viewModel::setFileMinSizeFilter,
                                    onSetOlderDays = viewModel::setFileOlderFilter,
                                    onClearFilters = viewModel::clearFileFilters,
                                    onInspectFile = viewModel::inspectFile,
                                    onShareBatch = shareFiles,
                                    onDeleteBatch = viewModel::deleteFilesBatch,
                                    listState = filesListState,
                                )

                                tab == AppTab.FOLDERS -> {
                                    val folderKey = if (uiState.showAllFoldersFlat) {
                                        "__flat__"
                                    } else {
                                        uiState.folderStack.lastOrNull() ?: activeResult.rootFolderId
                                    }
                                    val folderListState = folderListStates.getOrPut(folderKey) { LazyListState() }
                                    FoldersScreen(
                                        result = activeResult,
                                        foldersViewState = uiState.foldersViewState,
                                        folderStack = uiState.folderStack,
                                        searchQuery = uiState.folderSearchQuery,
                                        sortOption = uiState.folderSortOption,
                                        showAllFlat = uiState.showAllFoldersFlat,
                                        onSearchChange = viewModel::updateFolderSearch,
                                        onSelectSort = viewModel::selectFolderSort,
                                        onToggleFlatMode = viewModel::setShowAllFoldersFlat,
                                        onDrillIntoFolder = viewModel::drillIntoExplorerFolder,
                                        onJumpBreadcrumb = viewModel::jumpFolderBreadcrumb,
                                        onNavigateUp = viewModel::navigateUpFolder,
                                        onOpenInMap = viewModel::openFolderInMap,
                                        onInspectFile = viewModel::inspectFile,
                                        onShareBatch = shareFiles,
                                        onDeleteBatch = viewModel::deleteItemsBatch,
                                        listState = folderListState,
                                    )
                                }

                                tab == AppTab.TYPES -> TypesScreen(
                                    result = activeResult,
                                    categoryFilesState = uiState.categoryFilesState,
                                    selectedCategoryDetail = uiState.selectedCategoryDetail,
                                    highlightedCategory = uiState.highlightedChartCategory,
                                    categorySearchQuery = uiState.categorySearchQuery,
                                    categorySortOption = uiState.categorySortOption,
                                    onHighlightCategory = viewModel::highlightChartCategory,
                                    onOpenCategoryDetail = viewModel::openCategoryDetail,
                                    onCloseCategoryDetail = viewModel::closeCategoryDetail,
                                    onCategorySearchChange = viewModel::updateCategorySearch,
                                    onSelectCategorySort = viewModel::selectCategorySort,
                                    onInspectFile = viewModel::inspectFile,
                                    listState = typesListState,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val inspected = uiState.inspectedFile
    val activeResult = uiState.activeResult
    if (inspected != null && activeResult != null) {
        val parentBytes = activeResult.folders[inspected.parentFolderId]?.totalBytes ?: activeResult.totalBytes
        FileInspectorSheet(
            file = inspected,
            parentFolderBytes = parentBytes,
            totalScanBytes = activeResult.totalBytes,
            onDismiss = { viewModel.inspectFile(null) },
            onOpen = { openFile(inspected) },
            onShare = { shareFile(inspected) },
            onRevealInFolder = { viewModel.revealFileInFoldersTab(inspected) },
            onDelete = { viewModel.requestDeleteFile(inspected) },
        )
    }

    uiState.pendingDeleteFile?.let { file ->
        DeleteFileConfirmDialog(
            file = file,
            isDeleting = uiState.isDeleting,
            onConfirm = viewModel::confirmDeleteFile,
            onDismiss = viewModel::cancelDeleteFile,
        )
    }
}

@Composable
private fun TopHeaderBar(
    activeSourceName: String?,
    activeSourceSize: Long?,
    isScanning: Boolean,
    isExporting: Boolean,
    hasActiveResult: Boolean,
    canExportReport: Boolean,
    isDarkTheme: Boolean,
    isDynamicColor: Boolean,
    onAddFolder: () -> Unit,
    onRescan: () -> Unit,
    onExportReport: (ReportFormat) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleDynamicColor: () -> Unit,
) {
    var exportMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SenseiIcons.GridView,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (activeSourceName != null) {
                    val subtitle = if (activeSourceSize != null && activeSourceSize > 0L) {
                        "$activeSourceName · ${FormatUtils.formatBytes(activeSourceSize)}"
                    } else {
                        activeSourceName
                    }
                    Text(
                        text = subtitle,
                        style = MonoDataSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (canExportReport) {
                Box {
                    IconButton(
                        onClick = { exportMenuExpanded = true },
                        enabled = !isExporting,
                        modifier = Modifier.testTag("header_export_button"),
                    ) {
                        Icon(
                            imageVector = SenseiIcons.FileDownload,
                            contentDescription = stringResource(R.string.action_export_report),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = exportMenuExpanded,
                        onDismissRequest = { exportMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_export_csv)) },
                            onClick = {
                                exportMenuExpanded = false
                                onExportReport(ReportFormat.CSV)
                            },
                            modifier = Modifier.testTag("export_csv_item"),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_export_json)) },
                            onClick = {
                                exportMenuExpanded = false
                                onExportReport(ReportFormat.JSON)
                            },
                            modifier = Modifier.testTag("export_json_item"),
                        )
                    }
                }
            }
            if (hasActiveResult) {
                IconButton(
                    onClick = onRescan,
                    enabled = !isScanning,
                    modifier = Modifier.testTag("header_rescan_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_rescan),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = onAddFolder,
                enabled = !isScanning,
                modifier = Modifier.testTag("header_add_folder_button"),
            ) {
                Icon(
                    imageVector = SenseiIcons.CreateNewFolder,
                    contentDescription = stringResource(R.string.action_scan_folder),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                IconButton(
                    onClick = onToggleDynamicColor,
                    modifier = Modifier.testTag("header_material_you_toggle"),
                ) {
                    Icon(
                        imageVector = SenseiIcons.Palette,
                        contentDescription = stringResource(R.string.action_toggle_material_you),
                        tint = if (isDynamicColor) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.testTag("header_theme_toggle"),
            ) {
                Icon(
                    imageVector = if (isDarkTheme) SenseiIcons.LightMode else SenseiIcons.DarkMode,
                    contentDescription = stringResource(R.string.action_toggle_theme),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
