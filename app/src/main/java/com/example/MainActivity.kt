package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.FileEntry
import com.example.data.FormatUtils
import com.example.data.StorageScanner
import com.example.data.StorageVolumeInfo
import com.example.ui.AppTab
import com.example.ui.MainUiState
import com.example.ui.ScanState
import com.example.ui.StorageViewModel
import com.example.ui.components.DeleteFileConfirmDialog
import com.example.ui.components.FileInspectorSheet
import com.example.ui.components.OnboardingEmptyView
import com.example.ui.components.ScanningOverlayBanner
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.FoldersScreen
import com.example.ui.screens.MapScreen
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

            StorageSenseiTheme(darkTheme = uiState.isDarkTheme) {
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
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val palette = LocalSenseiPalette.current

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
        runCatching {
            genericTreeLauncher.launch(null)
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("No folder picker available on this device.") }
        }
    }

    val launchVolumePicker: (StorageVolumeInfo) -> Unit = { volume ->
        val intent = StorageScanner.createVolumeTreeIntent(context, volume)
        if (intent != null) {
            runCatching {
                volumeTreeLauncher.launch(intent)
            }.onFailure {
                launchAnyFolderPicker()
            }
        } else {
            launchAnyFolderPicker()
        }
    }

    val openSystemStorage: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Could not open system storage settings.") }
        }
    }

    val openFile: (FileEntry) -> Unit = { file ->
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(file.uriString), file.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, file.name))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.error_no_app_to_open)) }
        }
    }

    val shareFile: (FileEntry) -> Unit = { file ->
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = file.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, Uri.parse(file.uriString))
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
                            val selected = uiState.activeTab == dest.tab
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
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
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
                            val selected = uiState.activeTab == dest.tab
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
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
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
                    // Precision header bar
                    TopHeaderBar(
                        activeSourceName = uiState.activeResult?.source?.displayName,
                        activeSourceSize = uiState.activeResult?.totalBytes,
                        isScanning = uiState.scanState is ScanState.Scanning,
                        hasActiveResult = uiState.activeResult != null,
                        isDarkTheme = uiState.isDarkTheme,
                        onAddFolder = launchAnyFolderPicker,
                        onRescan = viewModel::rescanActiveSource,
                        onToggleTheme = viewModel::toggleTheme,
                    )

                    // Live scan progress banner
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

                    // Main content area
                    val activeResult = uiState.activeResult
                    if (activeResult == null) {
                        OnboardingEmptyView(
                            volumes = uiState.volumes,
                            savedSources = uiState.savedSources,
                            onScanAnyFolder = launchAnyFolderPicker,
                            onAnalyzeVolume = launchVolumePicker,
                            onSelectSavedSource = viewModel::selectSavedSource,
                            onRemoveSavedSource = viewModel::removeSavedSource,
                            onOpenSystemStorage = openSystemStorage,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Crossfade(
                            targetState = uiState.activeTab,
                            modifier = Modifier.weight(1f),
                            label = "tab_crossfade",
                        ) { tab ->
                            when (tab) {
                                AppTab.MAP -> MapScreen(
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

                                AppTab.FILES -> FilesScreen(
                                    result = activeResult,
                                    searchQuery = uiState.fileSearchQuery,
                                    selectedCategory = uiState.fileCategoryFilter,
                                    sortOption = uiState.fileSortOption,
                                    onSearchChange = viewModel::updateFileSearch,
                                    onSelectCategory = viewModel::selectFileCategoryFilter,
                                    onSelectSort = viewModel::selectFileSort,
                                    onInspectFile = viewModel::inspectFile,
                                )

                                AppTab.FOLDERS -> FoldersScreen(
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

                                AppTab.TYPES -> TypesScreen(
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

    // File Inspector Bottom Sheet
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

    // Delete Confirmation Dialog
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
    onAddFolder: () -> Unit,
    onRescan: () -> Unit,
    onToggleTheme: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            // Minimal geometric brand mark matching launcher icon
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
