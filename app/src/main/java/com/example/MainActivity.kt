package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SpaceDashboard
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.FileEntry
import com.example.data.FormatUtils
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
import com.example.ui.screens.AppCleanerScreen
import com.example.ui.screens.AppControlScreen
import com.example.ui.screens.CorpseFinderScreen
import com.example.ui.screens.DeduplicatorScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.FoldersScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.SystemCleanerScreen
import com.example.ui.screens.TypesScreen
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
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
)

private val navDestinations = listOf(
    NavDestination(AppTab.HOME, R.string.tab_home, Icons.Rounded.SpaceDashboard, Icons.Outlined.SpaceDashboard, "nav_home"),
    NavDestination(AppTab.MAP, R.string.tab_map, Icons.Rounded.GridView, Icons.Outlined.GridView, "nav_map"),
    NavDestination(AppTab.FILES, R.string.tab_files, Icons.Rounded.Description, Icons.Outlined.Description, "nav_files"),
    NavDestination(AppTab.FOLDERS, R.string.tab_folders, Icons.Rounded.Folder, Icons.Outlined.Folder, "nav_folders"),
    NavDestination(AppTab.TYPES, R.string.tab_types, Icons.Rounded.PieChart, Icons.Outlined.PieChart, "nav_types"),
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

    // Refresh Shizuku & Usage Access state whenever returning from Settings/Shizuku
    LaunchedEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResumeRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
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
            scope.launch { snackbarHostState.showSnackbar("Storage permission is needed to scan the whole phone.") }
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
        }
    }

    val launchApp: (String) -> Unit = { pkg ->
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            runCatching { context.startActivity(intent) }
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
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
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
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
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
                    if (uiState.activeTool == null) {
                        TopHeaderBar(
                            activeSourceName = uiState.activeResult?.source?.displayName,
                            activeSourceSize = uiState.activeResult?.totalBytes,
                            isScanning = uiState.scanState is ScanState.Scanning,
                            hasActiveResult = uiState.activeResult != null,
                            isDarkTheme = uiState.isDarkTheme,
                            isDynamicColor = uiState.isDynamicColor,
                            onAddFolder = launchAnyFolderPicker,
                            onRescan = viewModel::rescanActiveSource,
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

                    // Active Tool Sub-Screen OR Main Tab Content
                    val tool = uiState.activeTool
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
                                onScan = viewModel::scanAppCaches,
                                onConnectShizuku = { ShizukuManager.requestPermissionOrConnect(context) },
                                onOpenUsageAccess = openUsageAccess,
                                onTrimAllCaches = viewModel::trimAllCaches,
                                onClearAppCache = { viewModel.clearAppCache(it.packageName) },
                                onOpenAppInfo = openAppInfo,
                                modifier = Modifier.weight(1f),
                            )
                            SenseiTool.DEDUPLICATOR -> DeduplicatorScreen(
                                groups = uiState.duplicateGroups,
                                isScanning = uiState.isScanningDuplicates,
                                progressProcessed = uiState.duplicateProgressProcessed,
                                progressTotal = uiState.duplicateProgressTotal,
                                hasSafScan = uiState.activeResult != null,
                                onBack = { viewModel.closeTool() },
                                onScan = viewModel::scanDuplicates,
                                onCancelScan = viewModel::cancelDuplicateScan,
                                onPickFolder = launchAnyFolderPicker,
                                onInspectFile = viewModel::inspectFile,
                                onDeleteDuplicate = viewModel::requestDeleteFile,
                                modifier = Modifier.weight(1f),
                            )
                            SenseiTool.APP_CONTROL -> AppControlScreen(
                                apps = uiState.installedApps,
                                isLoading = uiState.isLoadingApps,
                                shizukuReady = uiState.shizukuStatus.isReady,
                                onBack = { viewModel.closeTool() },
                                onRefresh = viewModel::loadInstalledApps,
                                onLaunchApp = launchApp,
                                onOpenAppInfo = openAppInfo,
                                onForceStop = viewModel::forceStopApp,
                                onClearCache = viewModel::clearAppCache,
                                onUninstallApp = uninstallApp,
                                modifier = Modifier.weight(1f),
                            )
                        }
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
                                    volumes = uiState.volumes,
                                    shizukuStatus = uiState.shizukuStatus,
                                    hasUsageAccess = uiState.hasUsageAccess,
                                    hasAllFilesAccess = uiState.hasAllFilesAccess,
                                    corpseCount = uiState.corpses.size,
                                    junkBytes = uiState.junkTotalBytes,
                                    cacheBytes = uiState.cacheTotalBytes,
                                    duplicateWastedBytes = uiState.duplicateWastedBytes,
                                    installedAppCount = uiState.installedApps.size,
                                    onShizukuAction = { ShizukuManager.requestPermissionOrConnect(context) },
                                    onOpenUsageAccess = openUsageAccess,
                                    onScanWholePhone = { requestFullPhoneAccess(null) },
                                    onRefreshPrimary = {
                                        viewModel.refreshPrimaryStorage()
                                        if (uiState.hasAllFilesAccess || uiState.shizukuStatus.isReady) {
                                            viewModel.scanWholePhone()
                                        }
                                    },
                                    onOpenTool = viewModel::openTool,
                                    onOpenUserFiles = {
                                        if (activeResult != null) viewModel.selectTab(AppTab.FILES)
                                        else requestFullPhoneAccess(null)
                                    },
                                    onOpenSystemStorage = openSystemStorage,
                                    onAnalyzeVolume = launchVolumePicker,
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
                                )

                                tab == AppTab.FILES -> FilesScreen(
                                    result = activeResult,
                                    searchQuery = uiState.fileSearchQuery,
                                    selectedCategory = uiState.fileCategoryFilter,
                                    sortOption = uiState.fileSortOption,
                                    onSearchChange = viewModel::updateFileSearch,
                                    onSelectCategory = viewModel::selectFileCategoryFilter,
                                    onSelectSort = viewModel::selectFileSort,
                                    onInspectFile = viewModel::inspectFile,
                                )

                                tab == AppTab.FOLDERS -> FoldersScreen(
                                    result = activeResult,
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
                                    onInspectFile = viewModel::inspectFile,
                                )

                                tab == AppTab.TYPES -> TypesScreen(
                                    result = activeResult,
                                    selectedCategoryDetail = uiState.selectedCategoryDetail,
                                    highlightedCategory = uiState.highlightedChartCategory,
                                    categorySearchQuery = uiState.categorySearchQuery,
                                    onHighlightCategory = viewModel::highlightChartCategory,
                                    onOpenCategoryDetail = viewModel::openCategoryDetail,
                                    onCloseCategoryDetail = viewModel::closeCategoryDetail,
                                    onCategorySearchChange = viewModel::updateCategorySearch,
                                    onInspectFile = viewModel::inspectFile,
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
    hasActiveResult: Boolean,
    isDarkTheme: Boolean,
    isDynamicColor: Boolean,
    onAddFolder: () -> Unit,
    onRescan: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleDynamicColor: () -> Unit,
) {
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
                    imageVector = Icons.Rounded.GridView,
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
                    imageVector = Icons.Rounded.CreateNewFolder,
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
                        imageVector = Icons.Rounded.Palette,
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
                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = stringResource(R.string.action_toggle_theme),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
