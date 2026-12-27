package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppCacheItem
import com.example.data.CorpseEntry
import com.example.data.CorpseScanOutcome
import com.example.data.DuplicateGroup
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FileSortOption
import com.example.data.FolderNode
import com.example.data.FolderSortOption
import com.example.data.FormatUtils
import com.example.data.GrowthSummary
import com.example.data.InstalledAppInfo
import com.example.data.JunkItem
import com.example.data.JunkType
import com.example.data.PrimaryStorageBreakdown
import com.example.data.ReportFormat
import com.example.data.ScanDelta
import com.example.data.ScanProgress
import com.example.data.ScannedSource
import com.example.data.SenseiToolsAnalyzer
import com.example.data.StorageHistoryEntry
import com.example.data.StoragePersistence
import com.example.data.StorageReportExporter
import com.example.data.StorageScanResult
import com.example.data.StorageScanner
import com.example.data.StorageVolumeInfo
import com.example.data.TreemapColorMode
import com.example.data.TreemapItem
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuStatus
import com.example.ui.screens.StorageContentRoute
import com.example.ui.screens.StorageContentSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab {
    HOME,
    MAP,
    FILES,
    FOLDERS,
    TYPES,
}

enum class SenseiTool {
    CORPSE_FINDER,
    SYSTEM_CLEANER,
    APP_CLEANER,
    DEDUPLICATOR,
    APP_CONTROL,
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Scanning(val progress: ScanProgress) : ScanState
    data class Error(val message: String) : ScanState
}

data class FilteredFilesState(
    val files: List<FileEntry> = emptyList(),
    val totalBytes: Long = 0L,
    val maxFileBytes: Long = 0L,
    val isComputing: Boolean = false,
)

data class FoldersViewState(
    val folders: List<FolderNode> = emptyList(),
    val directFiles: List<FileEntry> = emptyList(),
    val directFilesTotalBytes: Long = 0L,
    val referenceSizeBytes: Long = 1L,
    val isComputing: Boolean = false,
)

data class MainUiState(
    val activeTab: AppTab = AppTab.HOME,
    val activeTool: SenseiTool? = null,
    val storageContentRoute: StorageContentRoute? = null,
    val storageContentFolderStack: List<String> = emptyList(),
    val storageContentSort: StorageContentSort = StorageContentSort.SIZE_DESC,
    val storageContentShowHidden: Boolean = true,
    val isDarkTheme: Boolean = true,
    val isDynamicColor: Boolean = true,
    val shizukuStatus: ShizukuStatus = ShizukuStatus(),
    val hasUsageAccess: Boolean = false,
    val hasAllFilesAccess: Boolean = false,
    val primaryStorage: PrimaryStorageBreakdown? = null,
    val isRefreshingPrimary: Boolean = false,
    val shizukuBannerDismissed: Boolean = false,
    val scanDelta: ScanDelta? = null,
    val storageHistory: List<StorageHistoryEntry> = emptyList(),
    val growthSummary7d: GrowthSummary? = null,
    val growthSummary30d: GrowthSummary? = null,
    val isQuickScanning: Boolean = false,
    val quickScanCompletedOnce: Boolean = false,
    val isExportingReport: Boolean = false,

    val volumes: List<StorageVolumeInfo> = emptyList(),
    val savedSources: List<ScannedSource> = emptyList(),
    val cachedResults: Map<String, StorageScanResult> = emptyMap(),
    val activeSourceUri: String? = null,
    val scanState: ScanState = ScanState.Idle,

    // Tool states
    val corpses: List<CorpseEntry> = emptyList(),
    val corpseStatusMessage: String? = null,
    val isScanningCorpses: Boolean = false,
    val junkItems: List<JunkItem> = emptyList(),
    val junkCapReason: String? = null,
    val isScanningJunk: Boolean = false,
    val appCaches: List<AppCacheItem> = emptyList(),
    val isScanningCaches: Boolean = false,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val duplicateSkippedCount: Int = 0,
    val duplicateSkippedShizukuCount: Int = 0,
    val isScanningDuplicates: Boolean = false,
    val duplicateProgressProcessed: Int = 0,
    val duplicateProgressTotal: Int = 0,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,

    // Map tab state
    val treemapFolderStack: List<String> = emptyList(),
    val selectedTreemapItemId: String? = null,
    val treemapColorMode: TreemapColorMode = TreemapColorMode.BY_TYPE,

    // Files tab state
    val fileSearchQuery: String = "",
    val fileCategoryFilter: FileCategory? = null,
    val fileSortOption: FileSortOption = FileSortOption.SIZE_DESC,
    val fileMinSizeBytes: Long? = null,
    val fileOlderThanDays: Int? = null,
    val filteredFilesState: FilteredFilesState = FilteredFilesState(),

    // Folders tab state
    val folderStack: List<String> = emptyList(),
    val folderSearchQuery: String = "",
    val folderSortOption: FolderSortOption = FolderSortOption.SIZE_DESC,
    val showAllFoldersFlat: Boolean = false,
    val foldersViewState: FoldersViewState = FoldersViewState(),

    // Types tab state
    val selectedCategoryDetail: FileCategory? = null,
    val highlightedChartCategory: FileCategory? = null,
    val categorySearchQuery: String = "",
    val categorySortOption: FileSortOption = FileSortOption.SIZE_DESC,
    val categoryFilesState: FilteredFilesState = FilteredFilesState(),

    // Inspector & dialogs
    val inspectedFile: FileEntry? = null,
    val pendingDeleteFile: FileEntry? = null,
    val isDeleting: Boolean = false,
) {
    val activeResult: StorageScanResult?
        get() = activeSourceUri?.let { cachedResults[it] }

    val duplicateWastedBytes: Long
        get() = duplicateGroups.sumOf { it.wastedBytes }

    val junkTotalBytes: Long
        get() = junkItems.sumOf { it.sizeBytes }

    val cacheTotalBytes: Long
        get() = appCaches.sumOf { it.cacheBytes }

    val fileFilterLargeOnly: Boolean
        get() = fileMinSizeBytes == 100L * 1024L * 1024L
}

class StorageViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MainUiState(
            isDarkTheme = StorageScanner.loadDarkTheme(application),
            isDynamicColor = StorageScanner.loadDynamicColor(application),
            hasUsageAccess = SenseiToolsAnalyzer.hasUsageStatsPermission(application),
            hasAllFilesAccess = StorageScanner.hasAllFilesAccess(application),
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var scanJob: Job? = null
    private var duplicateJob: Job? = null
    private var quickScanJob: Job? = null
    private var snapshotWriteJob: Job? = null
    @Volatile
    private var pendingSnapshotToSave: StorageScanResult? = null
    @Volatile
    private var historyUpdatedLive: Boolean = false

    private fun scheduleSnapshotSave(result: StorageScanResult) {
        val ctx = getApplication<Application>()
        pendingSnapshotToSave = result
        if (snapshotWriteJob?.isActive == true) return
        snapshotWriteJob = viewModelScope.launch {
            while (true) {
                val next = pendingSnapshotToSave ?: break
                pendingSnapshotToSave = null
                StoragePersistence.saveSnapshot(ctx, next)
            }
        }
    }

    init {
        ShizukuManager.init(application)
        setupOffMainFilterPipelines()
        viewModelScope.launch {
            ShizukuManager.status.collect { shizuku ->
                val wasReady = _uiState.value.shizukuStatus.isReady
                _uiState.update { it.copy(shizukuStatus = shizuku) }
                if (shizuku.isReady && !wasReady) {
                    refreshPrimaryStorage()
                    loadInstalledApps()
                    if (_uiState.value.activeResult == null && _uiState.value.scanState !is ScanState.Scanning) {
                        scanWholePhone()
                    }
                }
            }
        }
        refreshVolumes()
        val saved = StorageScanner.loadSavedSources(application)
        _uiState.update { it.copy(savedSources = saved) }
        // Load persisted snapshot & growth history immediately for instant startup
        viewModelScope.launch {
            val restored = StoragePersistence.loadLastSnapshot(application)
            val history = StoragePersistence.loadHistory(application)
            _uiState.update { state ->
                val isStillSaved = restored != null &&
                    state.savedSources.any { it.treeUri == restored.source.treeUri }
                val updatedCached = if (isStillSaved && restored != null && state.cachedResults[restored.source.treeUri] == null) {
                    state.cachedResults + (restored.source.treeUri to restored)
                } else {
                    state.cachedResults
                }
                val activeUri = state.activeSourceUri ?: if (isStillSaved) restored?.source?.treeUri else null
                val activeRoot = activeUri?.let { updatedCached[it]?.rootFolderId }
                val shouldApplyHistory = !historyUpdatedLive && history.isNotEmpty()
                state.copy(
                    cachedResults = updatedCached,
                    activeSourceUri = activeUri,
                    treemapFolderStack = if (state.treemapFolderStack.isEmpty() && activeRoot != null) listOf(activeRoot) else state.treemapFolderStack,
                    folderStack = if (state.folderStack.isEmpty() && activeRoot != null) listOf(activeRoot) else state.folderStack,
                    storageHistory = if (shouldApplyHistory) history else state.storageHistory,
                    growthSummary7d = if (shouldApplyHistory) StoragePersistence.computeGrowthSummary(history, 7) else state.growthSummary7d,
                    growthSummary30d = if (shouldApplyHistory) StoragePersistence.computeGrowthSummary(history, 30) else state.growthSummary30d,
                )
            }
        }
        refreshPrimaryStorage()
        loadInstalledApps()
        if (_uiState.value.hasAllFilesAccess) {
            scanWholePhone()
        }
    }

    @OptIn(FlowPreview::class)
    private fun setupOffMainFilterPipelines() {
        // 1. Files tab debounced filtering + sorting on Dispatchers.Default
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map {
                    FilesQueryKey(
                        result = it.activeResult,
                        searchQuery = it.fileSearchQuery,
                        category = it.fileCategoryFilter,
                        sortOption = it.fileSortOption,
                        minSizeBytes = it.fileMinSizeBytes,
                        olderThanDays = it.fileOlderThanDays,
                    )
                }
                .distinctUntilChanged()
                .debounce { key -> if (key.searchQuery.isNotEmpty()) 120L else 0L }
                .collect { key ->
                    val res = key.result
                    if (res == null) {
                        _uiState.update { it.copy(filteredFilesState = FilteredFilesState()) }
                        return@collect
                    }
                    val computed = computeFilteredFiles(
                        sourceFiles = res.files,
                        searchQuery = key.searchQuery,
                        category = key.category,
                        sortOption = key.sortOption,
                        minSizeBytes = key.minSizeBytes,
                        olderThanDays = key.olderThanDays,
                    )
                    _uiState.update { it.copy(filteredFilesState = computed) }
                }
        }

        // 2. Folders tab debounced filtering + sorting on Dispatchers.Default
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map {
                    FoldersQueryKey(
                        result = it.activeResult,
                        currentFolderId = it.folderStack.lastOrNull() ?: it.activeResult?.rootFolderId,
                        searchQuery = it.folderSearchQuery,
                        sortOption = it.folderSortOption,
                        showAllFlat = it.showAllFoldersFlat,
                    )
                }
                .distinctUntilChanged()
                .debounce { key -> if (key.searchQuery.isNotEmpty()) 120L else 0L }
                .collect { key ->
                    val res = key.result
                    if (res == null) {
                        _uiState.update { it.copy(foldersViewState = FoldersViewState()) }
                        return@collect
                    }
                    val computed = computeFoldersView(
                        result = res,
                        currentFolderId = key.currentFolderId ?: res.rootFolderId,
                        searchQuery = key.searchQuery,
                        sortOption = key.sortOption,
                        showAllFlat = key.showAllFlat,
                    )
                    _uiState.update { it.copy(foldersViewState = computed) }
                }
        }

        // 3. Types category detail debounced filtering + sorting on Dispatchers.Default
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map {
                    CategoryQueryKey(
                        result = it.activeResult,
                        category = it.selectedCategoryDetail,
                        searchQuery = it.categorySearchQuery,
                        sortOption = it.categorySortOption,
                    )
                }
                .distinctUntilChanged()
                .debounce { key -> if (key.searchQuery.isNotEmpty()) 120L else 0L }
                .collect { key ->
                    val res = key.result
                    val cat = key.category
                    if (res == null || cat == null) {
                        _uiState.update { it.copy(categoryFilesState = FilteredFilesState()) }
                        return@collect
                    }
                    val computed = computeFilteredFiles(
                        sourceFiles = res.files,
                        searchQuery = key.searchQuery,
                        category = cat,
                        sortOption = key.sortOption,
                        minSizeBytes = null,
                        olderThanDays = null,
                    )
                    _uiState.update { it.copy(categoryFilesState = computed) }
                }
        }
    }

    private data class FilesQueryKey(
        val result: StorageScanResult?,
        val searchQuery: String,
        val category: FileCategory?,
        val sortOption: FileSortOption,
        val minSizeBytes: Long?,
        val olderThanDays: Int?,
    )

    private data class FoldersQueryKey(
        val result: StorageScanResult?,
        val currentFolderId: String?,
        val searchQuery: String,
        val sortOption: FolderSortOption,
        val showAllFlat: Boolean,
    )

    private data class CategoryQueryKey(
        val result: StorageScanResult?,
        val category: FileCategory?,
        val searchQuery: String,
        val sortOption: FileSortOption,
    )

    private fun computeFilteredFiles(
        sourceFiles: List<FileEntry>,
        searchQuery: String,
        category: FileCategory?,
        sortOption: FileSortOption,
        minSizeBytes: Long?,
        olderThanDays: Int?,
    ): FilteredFilesState {
        val q = searchQuery.trim().lowercase()
        val olderCutoff = olderThanDays?.let {
            System.currentTimeMillis() - it.toLong() * 24L * 60L * 60L * 1000L
        }
        val filtered = if (category == null && minSizeBytes == null && olderCutoff == null && q.isEmpty()) {
            sourceFiles
        } else {
            sourceFiles.filter { file ->
                (category == null || file.category == category) &&
                    (minSizeBytes == null || file.sizeBytes >= minSizeBytes) &&
                    (olderCutoff == null || (file.lastModified in 1L..olderCutoff)) &&
                    (q.isEmpty() || file.name.lowercase().contains(q) || file.relativePath.lowercase().contains(q))
            }
        }
        // sourceFiles is already sorted by SIZE_DESC — skip re-sorting for SIZE_DESC.
        val sorted = when (sortOption) {
            FileSortOption.SIZE_DESC -> filtered
            FileSortOption.SIZE_ASC -> filtered.sortedBy { it.sizeBytes }
            FileSortOption.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            FileSortOption.NAME_DESC -> filtered.sortedByDescending { it.name.lowercase() }
            FileSortOption.MODIFIED_DESC -> filtered.sortedByDescending { it.lastModified }
            FileSortOption.MODIFIED_ASC -> filtered.sortedBy { it.lastModified }
            FileSortOption.TYPE -> filtered.sortedWith(compareBy({ it.category.ordinal }, { -it.sizeBytes }))
        }
        var total = 0L
        var maxBytes = 0L
        for (f in sorted) {
            total += f.sizeBytes
            if (f.sizeBytes > maxBytes) maxBytes = f.sizeBytes
        }
        return FilteredFilesState(files = sorted, totalBytes = total, maxFileBytes = maxBytes, isComputing = false)
    }

    private fun computeFoldersView(
        result: StorageScanResult,
        currentFolderId: String,
        searchQuery: String,
        sortOption: FolderSortOption,
        showAllFlat: Boolean,
    ): FoldersViewState {
        val currentFolder = result.folders[currentFolderId] ?: result.folders[result.rootFolderId]
        val q = searchQuery.trim().lowercase()
        val base = if (showAllFlat || q.isNotEmpty()) {
            result.folders.values.filter { it.id != result.rootFolderId }
        } else {
            currentFolder?.childFolderIds?.mapNotNull { result.folders[it] }.orEmpty()
        }
        val matching = if (q.isEmpty()) base else base.filter {
            it.name.lowercase().contains(q) || it.relativePath.lowercase().contains(q)
        }
        val sortedFolders = when (sortOption) {
            FolderSortOption.SIZE_DESC -> matching.sortedByDescending { it.totalBytes }
            FolderSortOption.SIZE_ASC -> matching.sortedBy { it.totalBytes }
            FolderSortOption.NAME_ASC -> matching.sortedBy { it.name.lowercase() }
            FolderSortOption.NAME_DESC -> matching.sortedByDescending { it.name.lowercase() }
            FolderSortOption.MODIFIED_DESC -> {
                val lastModifiedByFolder = computeFolderLastModified(result)
                matching.sortedWith(
                    compareByDescending<FolderNode> { lastModifiedByFolder[it.id] ?: 0L }
                        .thenBy { it.name.lowercase() }
                )
            }
            FolderSortOption.MODIFIED_ASC -> {
                val lastModifiedByFolder = computeFolderLastModified(result)
                matching.sortedWith(
                    compareBy<FolderNode> {
                        val ts = lastModifiedByFolder[it.id] ?: 0L
                        if (ts > 0L) ts else Long.MAX_VALUE
                    }.thenBy { it.name.lowercase() }
                )
            }
            FolderSortOption.TYPE -> matching.sortedWith(
                compareBy({ FormatUtils.dominantCategory(it.categoryBytes).ordinal }, { -it.totalBytes })
            )
            FolderSortOption.FILES_DESC -> matching.sortedByDescending { it.recursiveFileCount }
        }
        val directFiles = if (showAllFlat || q.isNotEmpty() || currentFolder == null) {
            emptyList()
        } else {
            val rawDirect = currentFolder.childFileIds.mapNotNull { result.filesById[it] }
            when (sortOption) {
                FolderSortOption.SIZE_DESC, FolderSortOption.FILES_DESC -> rawDirect.sortedByDescending { it.sizeBytes }
                FolderSortOption.SIZE_ASC -> rawDirect.sortedBy { it.sizeBytes }
                FolderSortOption.NAME_ASC -> rawDirect.sortedBy { it.name.lowercase() }
                FolderSortOption.NAME_DESC -> rawDirect.sortedByDescending { it.name.lowercase() }
                FolderSortOption.MODIFIED_DESC -> rawDirect.sortedByDescending { it.lastModified }
                FolderSortOption.MODIFIED_ASC -> rawDirect.sortedBy { it.lastModified }
                FolderSortOption.TYPE -> rawDirect.sortedWith(compareBy({ it.category.ordinal }, { -it.sizeBytes }))
            }
        }
        val directTotal = directFiles.sumOf { it.sizeBytes }
        val referenceSize = if (showAllFlat || q.isNotEmpty()) {
            result.totalBytes.coerceAtLeast(1L)
        } else {
            (currentFolder?.totalBytes ?: result.totalBytes).coerceAtLeast(1L)
        }
        return FoldersViewState(
            folders = sortedFolders,
            directFiles = directFiles,
            directFilesTotalBytes = directTotal,
            referenceSizeBytes = referenceSize,
            isComputing = false,
        )
    }

    private fun computeFolderLastModified(result: StorageScanResult): Map<String, Long> {
        val latest = HashMap<String, Long>(result.folders.size)
        for (file in result.files) {
            val mod = file.lastModified
            if (mod <= 0L) continue
            var folderId: String? = file.parentFolderId
            var steps = 0
            while (folderId != null && steps < 64) {
                val existing = latest[folderId] ?: 0L
                if (mod <= existing) break
                latest[folderId] = mod
                folderId = result.folders[folderId]?.parentId
                steps++
            }
        }
        return latest
    }

    override fun onCleared() {
        ShizukuManager.release()
        super.onCleared()
    }

    fun onResumeRefresh() {
        val ctx = getApplication<Application>()
        val hasUsage = SenseiToolsAnalyzer.hasUsageStatsPermission(ctx)
        val hasAllFiles = StorageScanner.hasAllFilesAccess(ctx)
        val prevUsage = _uiState.value.hasUsageAccess
        val prevAllFiles = _uiState.value.hasAllFilesAccess
        _uiState.update { it.copy(hasUsageAccess = hasUsage, hasAllFilesAccess = hasAllFiles) }
        ShizukuManager.refreshStatus()
        if (hasUsage != prevUsage) {
            refreshPrimaryStorage()
            loadInstalledApps()
        }
        if (hasAllFiles && (!prevAllFiles || _uiState.value.activeResult == null) && _uiState.value.scanState !is ScanState.Scanning) {
            scanWholePhone()
        }
    }

    fun refreshVolumes() {
        val vols = StorageScanner.detectStorageVolumes(getApplication())
        _uiState.update { it.copy(volumes = vols) }
    }

    fun refreshPrimaryStorage(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingPrimary = true) }
            try {
                val ctx = getApplication<Application>()
                val scannedUser = _uiState.value.activeResult?.totalBytes ?: 0L
                val breakdown = SenseiToolsAnalyzer.computePrimaryStorageBreakdown(
                    context = ctx,
                    scannedUserBytes = scannedUser,
                    forceRefresh = forceRefresh,
                )
                val updatedHistory = StoragePersistence.recordHistoryPoint(
                    context = ctx,
                    breakdown = breakdown,
                    scanResult = _uiState.value.activeResult,
                    apps = _uiState.value.installedApps,
                )
                historyUpdatedLive = true
                _uiState.update {
                    it.copy(
                        primaryStorage = breakdown,
                        storageHistory = updatedHistory,
                        growthSummary7d = StoragePersistence.computeGrowthSummary(updatedHistory, 7),
                        growthSummary30d = StoragePersistence.computeGrowthSummary(updatedHistory, 30),
                    )
                }
            } finally {
                _uiState.update { it.copy(isRefreshingPrimary = false) }
            }
        }
    }

    fun runQuickScan() {
        if (_uiState.value.isQuickScanning) return
        val ctx = getApplication<Application>()
        val activeRes = _uiState.value.activeResult
        val shizukuReady = _uiState.value.shizukuStatus.isReady
        _uiState.update {
            it.copy(
                isQuickScanning = true,
                isScanningCorpses = shizukuReady,
                isScanningJunk = true,
                isScanningCaches = true,
                isScanningDuplicates = activeRes != null,
                corpseStatusMessage = null,
                junkCapReason = null,
                duplicateSkippedCount = 0,
                duplicateSkippedShizukuCount = 0,
                duplicateProgressProcessed = 0,
                duplicateProgressTotal = 0,
            )
        }
        quickScanJob?.cancel()
        quickScanJob = viewModelScope.launch {
            try {
                val corpseDeferred = async {
                    if (!shizukuReady) return@async
                    when (val outcome = SenseiToolsAnalyzer.scanCorpses(ctx, activeRes)) {
                        is CorpseScanOutcome.Success -> _uiState.update {
                            it.copy(corpses = outcome.items, corpseStatusMessage = null, isScanningCorpses = false)
                        }
                        is CorpseScanOutcome.Unavailable -> _uiState.update {
                            it.copy(corpses = emptyList(), corpseStatusMessage = outcome.reason, isScanningCorpses = false)
                        }
                    }
                }
                val junkDeferred = async {
                    val outcome = SenseiToolsAnalyzer.scanSystemJunk(activeRes)
                    _uiState.update {
                        it.copy(junkItems = outcome.items, junkCapReason = outcome.capReason, isScanningJunk = false)
                    }
                }
                val cacheDeferred = async {
                    val found = SenseiToolsAnalyzer.scanAppCaches(ctx)
                    _uiState.update { it.copy(appCaches = found, isScanningCaches = false) }
                }
                val dupDeferred = async {
                    if (activeRes == null) return@async
                    val outcome = SenseiToolsAnalyzer.findDuplicates(ctx, activeRes) { processed, total ->
                        _uiState.update {
                            it.copy(duplicateProgressProcessed = processed, duplicateProgressTotal = total)
                        }
                    }
                    _uiState.update {
                        it.copy(
                            duplicateGroups = outcome.groups,
                            duplicateSkippedCount = outcome.skippedCount,
                            duplicateSkippedShizukuCount = outcome.skippedShizukuCount,
                            isScanningDuplicates = false,
                            duplicateProgressProcessed = 0,
                            duplicateProgressTotal = 0,
                        )
                    }
                }
                awaitAll(corpseDeferred, junkDeferred, cacheDeferred, dupDeferred)
                _uiState.update { it.copy(isQuickScanning = false, quickScanCompletedOnce = true) }
                val st = _uiState.value
                val totalReclaim = st.junkTotalBytes + st.cacheTotalBytes + st.duplicateWastedBytes +
                    st.corpses.sumOf { it.sizeBytes }
                _messages.tryEmit("Quick scan complete · ${FormatUtils.formatBytes(totalReclaim)} reviewable")
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isQuickScanning = false,
                        isScanningCorpses = false,
                        isScanningJunk = false,
                        isScanningCaches = false,
                        isScanningDuplicates = false,
                    )
                }
            }
        }
    }

    fun exportReport(format: ReportFormat, onShareIntent: (Intent) -> Unit) {
        if (_uiState.value.isExportingReport) return
        _uiState.update { it.copy(isExportingReport = true) }
        viewModelScope.launch {
            try {
                val ctx = getApplication<Application>()
                val st = _uiState.value
                val result = StorageReportExporter.exportReport(
                    context = ctx,
                    format = format,
                    primaryStorage = st.primaryStorage,
                    scanResult = st.activeResult,
                    duplicates = st.duplicateGroups,
                )
                result.onSuccess { uri ->
                    val intent = StorageReportExporter.buildShareIntent(
                        uri = uri,
                        format = format,
                        title = "Storage Sensei Report (${format.ext.uppercase()})",
                    )
                    onShareIntent(intent)
                }.onFailure { err ->
                    _messages.tryEmit("Report export failed: ${err.message ?: "Unknown error"}")
                }
            } finally {
                _uiState.update { it.copy(isExportingReport = false) }
            }
        }
    }

    fun setShizukuBannerDismissed(dismissed: Boolean) {
        _uiState.update { it.copy(shizukuBannerDismissed = dismissed) }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        StorageScanner.saveDarkTheme(getApplication(), next)
        _uiState.update { it.copy(isDarkTheme = next) }
    }

    fun toggleDynamicColor() {
        val next = !_uiState.value.isDynamicColor
        StorageScanner.saveDynamicColor(getApplication(), next)
        _uiState.update { it.copy(isDynamicColor = next) }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab, activeTool = null, storageContentRoute = null) }
    }

    fun openTool(tool: SenseiTool) {
        _uiState.update { it.copy(activeTool = tool, storageContentRoute = null) }
        when (tool) {
            SenseiTool.CORPSE_FINDER -> if (_uiState.value.corpses.isEmpty() && !_uiState.value.isScanningCorpses) scanCorpses()
            SenseiTool.SYSTEM_CLEANER -> if (_uiState.value.junkItems.isEmpty() && !_uiState.value.isScanningJunk) scanSystemJunk()
            SenseiTool.APP_CLEANER -> if (_uiState.value.appCaches.isEmpty() && !_uiState.value.isScanningCaches) scanAppCaches()
            SenseiTool.DEDUPLICATOR -> if (_uiState.value.duplicateGroups.isEmpty() && !_uiState.value.isScanningDuplicates && _uiState.value.activeResult != null) scanDuplicates()
            SenseiTool.APP_CONTROL -> if (_uiState.value.installedApps.isEmpty() && !_uiState.value.isLoadingApps) loadInstalledApps()
        }
    }

    fun closeTool(): Boolean {
        if (_uiState.value.activeTool == null) return false
        _uiState.update { it.copy(activeTool = null) }
        return true
    }

    // ---------- Storage Content Drill-Down ----------

    fun openStorageContent(route: StorageContentRoute = StorageContentRoute.Root) {
        val result = _uiState.value.activeResult
        val stack = when {
            route is StorageContentRoute.UserFiles && result != null -> {
                val targetId = if (result.folders.containsKey(route.folderId)) route.folderId else result.rootFolderId
                buildAncestorStack(result, targetId)
            }
            else -> emptyList()
        }
        val normalizedRoute = if (route is StorageContentRoute.UserFiles && result != null) {
            StorageContentRoute.UserFiles(stack.lastOrNull() ?: result.rootFolderId)
        } else {
            route
        }
        _uiState.update {
            it.copy(
                activeTab = AppTab.HOME,
                activeTool = null,
                storageContentRoute = normalizedRoute,
                storageContentFolderStack = stack,
            )
        }
        if (normalizedRoute == StorageContentRoute.Apps && _uiState.value.installedApps.isEmpty() && !_uiState.value.isLoadingApps) {
            loadInstalledApps()
        }
    }

    fun navigateStorageContentFolder(folderId: String) {
        val result = _uiState.value.activeResult ?: return
        if (!result.folders.containsKey(folderId)) return
        val stack = buildAncestorStack(result, folderId)
        _uiState.update {
            it.copy(
                storageContentRoute = StorageContentRoute.UserFiles(folderId),
                storageContentFolderStack = stack,
            )
        }
    }

    fun jumpStorageContentBreadcrumb(index: Int) {
        val stack = _uiState.value.storageContentFolderStack
        if (index !in stack.indices) return
        val trimmed = stack.take(index + 1)
        _uiState.update {
            it.copy(
                storageContentRoute = StorageContentRoute.UserFiles(trimmed.last()),
                storageContentFolderStack = trimmed,
            )
        }
    }

    fun setStorageContentSort(sort: StorageContentSort) {
        _uiState.update { it.copy(storageContentSort = sort) }
    }

    fun toggleStorageContentShowHidden() {
        _uiState.update { it.copy(storageContentShowHidden = !it.storageContentShowHidden) }
    }

    fun navigateBackStorageContent(): Boolean {
        val current = _uiState.value.storageContentRoute ?: return false
        return when (current) {
            is StorageContentRoute.UserFiles -> {
                val stack = _uiState.value.storageContentFolderStack
                if (stack.size > 1) {
                    val parentStack = stack.dropLast(1)
                    _uiState.update {
                        it.copy(
                            storageContentRoute = StorageContentRoute.UserFiles(parentStack.last()),
                            storageContentFolderStack = parentStack,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            storageContentRoute = StorageContentRoute.Root,
                            storageContentFolderStack = emptyList(),
                        )
                    }
                }
                true
            }
            StorageContentRoute.Apps -> {
                _uiState.update { it.copy(storageContentRoute = StorageContentRoute.Root) }
                true
            }
            StorageContentRoute.Root -> {
                _uiState.update { it.copy(storageContentRoute = null, storageContentFolderStack = emptyList()) }
                true
            }
        }
    }

    // ---------- Tool Actions ----------

    fun scanCorpses() {
        if (_uiState.value.isScanningCorpses) return
        _uiState.update { it.copy(isScanningCorpses = true, corpseStatusMessage = null) }
        viewModelScope.launch {
            when (val outcome = SenseiToolsAnalyzer.scanCorpses(getApplication(), _uiState.value.activeResult)) {
                is CorpseScanOutcome.Success -> _uiState.update {
                    it.copy(corpses = outcome.items, corpseStatusMessage = null, isScanningCorpses = false)
                }
                is CorpseScanOutcome.Unavailable -> _uiState.update {
                    it.copy(corpses = emptyList(), corpseStatusMessage = outcome.reason, isScanningCorpses = false)
                }
            }
        }
    }

    private suspend fun deleteStorageTarget(
        isShizukuPath: Boolean,
        path: String,
        safUriString: String?,
        isEmptyFolderOnly: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        when {
            isShizukuPath -> {
                if (isEmptyFolderOnly) ShizukuManager.deleteEmptyDirectory(path)
                else ShizukuManager.deletePath(path)
            }
            safUriString != null -> {
                val parsed = Uri.parse(safUriString)
                if (parsed.scheme == "file") {
                    val f = parsed.path?.let { java.io.File(it) } ?: return@withContext false
                    runCatching {
                        if (!f.exists()) true
                        else if (isEmptyFolderOnly) {
                            f.isDirectory && f.listFiles()?.isEmpty() == true && f.delete()
                        } else {
                            f.deleteRecursively()
                        }
                    }.getOrDefault(false)
                } else {
                    runCatching {
                        DocumentsContract.deleteDocument(getApplication<Application>().contentResolver, parsed)
                    }.getOrDefault(false)
                }
            }
            else -> false
        }
    }

    private suspend fun syncRemovedIdsIntoActiveScan(
        removedFileIds: Set<String>,
        removedFolderIds: Set<String>,
    ) {
        val activeUri = _uiState.value.activeSourceUri ?: return
        val activeResult = _uiState.value.cachedResults[activeUri] ?: return
        val updatedResult = withContext(Dispatchers.Default) {
            StorageScanner.removeItemsFromResult(
                result = activeResult,
                removedFileIds = removedFileIds,
                removedFolderIds = removedFolderIds,
            )
        }
        val updatedSources = _uiState.value.savedSources.map {
            if (it.treeUri == activeUri) updatedResult.source else it
        }
        val ctx = getApplication<Application>()
        StorageScanner.saveSources(ctx, updatedSources)
        val updatedDupes = _uiState.value.duplicateGroups.mapNotNull { group ->
            val left = group.files.filterNot { it.id in removedFileIds }
            if (left.size >= 2) group.copy(files = left) else null
        }
        _uiState.update {
            it.copy(
                cachedResults = it.cachedResults + (activeUri to updatedResult),
                savedSources = updatedSources,
                duplicateGroups = updatedDupes,
            )
        }
        scheduleSnapshotSave(updatedResult)
    }

    fun deleteCorpse(entry: CorpseEntry) {
        viewModelScope.launch {
            val ok = deleteStorageTarget(
                isShizukuPath = entry.isShizukuPath,
                path = entry.path,
                safUriString = entry.safUriString,
                isEmptyFolderOnly = false,
            )
            if (ok) {
                val rawId = entry.id.removePrefix("shz:").removePrefix("saf:")
                _uiState.update { it.copy(corpses = it.corpses.filterNot { c -> c.id == entry.id }) }
                syncRemovedIdsIntoActiveScan(emptySet(), setOf(rawId))
                _messages.tryEmit("Removed ${entry.packageName} (${FormatUtils.formatBytes(entry.sizeBytes)})")
                refreshPrimaryStorage()
            } else {
                _messages.tryEmit("Could not remove ${entry.packageName}.")
            }
        }
    }

    fun deleteAllCorpses() {
        val targets = _uiState.value.corpses
        if (targets.isEmpty()) return
        viewModelScope.launch {
            var removed = 0
            val removedIds = mutableSetOf<String>()
            val removedRawFolders = mutableSetOf<String>()
            for (entry in targets) {
                val ok = deleteStorageTarget(
                    isShizukuPath = entry.isShizukuPath,
                    path = entry.path,
                    safUriString = entry.safUriString,
                    isEmptyFolderOnly = false,
                )
                if (ok) {
                    removed++
                    removedIds.add(entry.id)
                    removedRawFolders.add(entry.id.removePrefix("shz:").removePrefix("saf:"))
                }
            }
            _uiState.update { it.copy(corpses = it.corpses.filterNot { c -> c.id in removedIds }) }
            syncRemovedIdsIntoActiveScan(emptySet(), removedRawFolders)
            _messages.tryEmit("Cleaned $removed orphaned folder(s).")
            refreshPrimaryStorage()
        }
    }

    fun scanSystemJunk() {
        if (_uiState.value.isScanningJunk) return
        _uiState.update { it.copy(isScanningJunk = true, junkCapReason = null) }
        viewModelScope.launch {
            val outcome = SenseiToolsAnalyzer.scanSystemJunk(_uiState.value.activeResult)
            _uiState.update {
                it.copy(
                    junkItems = outcome.items,
                    junkCapReason = outcome.capReason,
                    isScanningJunk = false,
                )
            }
        }
    }

    fun deleteJunkItem(item: JunkItem) {
        viewModelScope.launch {
            val ok = deleteStorageTarget(
                isShizukuPath = item.isShizukuPath,
                path = item.path,
                safUriString = item.safUriString,
                isEmptyFolderOnly = item.type == JunkType.EMPTY_FOLDER,
            )
            if (ok) {
                val rawId = item.id.removePrefix("shz:").removePrefix("saf:")
                _uiState.update { it.copy(junkItems = it.junkItems.filterNot { j -> j.id == item.id }) }
                if (item.isDirectory) {
                    syncRemovedIdsIntoActiveScan(emptySet(), setOf(rawId))
                } else {
                    syncRemovedIdsIntoActiveScan(setOf(rawId), emptySet())
                }
                _messages.tryEmit("Deleted ${item.name}")
                refreshPrimaryStorage()
            } else {
                _messages.tryEmit("Could not delete ${item.name}.")
            }
        }
    }

    fun cleanJunkItems(items: List<JunkItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            var count = 0
            val removedIds = mutableSetOf<String>()
            val removedFiles = mutableSetOf<String>()
            val removedFolders = mutableSetOf<String>()
            for (item in items) {
                val ok = deleteStorageTarget(
                    isShizukuPath = item.isShizukuPath,
                    path = item.path,
                    safUriString = item.safUriString,
                    isEmptyFolderOnly = item.type == JunkType.EMPTY_FOLDER,
                )
                if (ok) {
                    count++
                    removedIds.add(item.id)
                    val rawId = item.id.removePrefix("shz:").removePrefix("saf:")
                    if (item.isDirectory) removedFolders.add(rawId) else removedFiles.add(rawId)
                }
            }
            _uiState.update { it.copy(junkItems = it.junkItems.filterNot { j -> j.id in removedIds }) }
            syncRemovedIdsIntoActiveScan(removedFiles, removedFolders)
            _messages.tryEmit("Cleaned $count item(s).")
            refreshPrimaryStorage()
        }
    }

    fun scanAppCaches(forceRefresh: Boolean = false) {
        if (_uiState.value.isScanningCaches) return
        _uiState.update { it.copy(isScanningCaches = true) }
        viewModelScope.launch {
            val found = SenseiToolsAnalyzer.scanAppCaches(getApplication(), forceRefresh = forceRefresh)
            _uiState.update { it.copy(appCaches = found, isScanningCaches = false) }
        }
    }

    fun trimAllCaches() {
        viewModelScope.launch {
            val ok = ShizukuManager.trimAllCaches()
            if (ok) {
                _messages.tryEmit("Requested system cache trim via Shizuku.")
                scanAppCaches(forceRefresh = true)
                refreshPrimaryStorage(forceRefresh = true)
            } else {
                _messages.tryEmit("Shizuku cache trim failed.")
            }
        }
    }

    fun clearAppCache(packageName: String) {
        viewModelScope.launch {
            val existing = _uiState.value.appCaches.firstOrNull { it.packageName == packageName }
            if (existing != null && existing.externalCacheBytes <= 0L) {
                _messages.tryEmit("No external cache for $packageName. Use Trim All or App Info to clear internal cache.")
                return@launch
            }
            val ok = ShizukuManager.clearAppCacheViaShell(packageName)
            if (ok) {
                _uiState.update { state ->
                    state.copy(
                        appCaches = state.appCaches.mapNotNull { item ->
                            if (item.packageName != packageName) {
                                item
                            } else {
                                val remaining = (item.cacheBytes - item.externalCacheBytes).coerceAtLeast(0L)
                                if (remaining > 0L) {
                                    item.copy(cacheBytes = remaining, externalCacheBytes = 0L)
                                } else {
                                    null
                                }
                            }
                        }
                    )
                }
                val hasInternalLeft = existing != null && (existing.cacheBytes - existing.externalCacheBytes) > 0L
                _messages.tryEmit(
                    if (hasInternalLeft) {
                        "Cleared external cache for $packageName (internal cache remains — use Trim All or App Info)."
                    } else {
                        "Cleared external cache for $packageName."
                    }
                )
                refreshPrimaryStorage()
            } else {
                _messages.tryEmit("Could not clear external cache for $packageName.")
            }
        }
    }

    fun scanDuplicates() {
        if (_uiState.value.isScanningDuplicates) return
        duplicateJob?.cancel()
        _uiState.update {
            it.copy(
                isScanningDuplicates = true,
                duplicateSkippedCount = 0,
                duplicateSkippedShizukuCount = 0,
                duplicateProgressProcessed = 0,
                duplicateProgressTotal = 0,
            )
        }
        duplicateJob = viewModelScope.launch {
            try {
                val outcome = SenseiToolsAnalyzer.findDuplicates(
                    context = getApplication(),
                    safResult = _uiState.value.activeResult,
                ) { processed, total ->
                    _uiState.update {
                        it.copy(
                            duplicateProgressProcessed = processed,
                            duplicateProgressTotal = total,
                        )
                    }
                }
                _uiState.update {
                    it.copy(
                        duplicateGroups = outcome.groups,
                        duplicateSkippedCount = outcome.skippedCount,
                        duplicateSkippedShizukuCount = outcome.skippedShizukuCount,
                        isScanningDuplicates = false,
                        duplicateProgressProcessed = 0,
                        duplicateProgressTotal = 0,
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isScanningDuplicates = false,
                        duplicateProgressProcessed = 0,
                        duplicateProgressTotal = 0,
                    )
                }
            }
        }
    }

    fun cancelDuplicateScan() {
        duplicateJob?.cancel()
        duplicateJob = null
        _uiState.update {
            it.copy(
                isScanningDuplicates = false,
                duplicateProgressProcessed = 0,
                duplicateProgressTotal = 0,
            )
        }
    }

    fun loadInstalledApps(forceRefresh: Boolean = false) {
        if (_uiState.value.isLoadingApps) return
        _uiState.update { it.copy(isLoadingApps = true) }
        viewModelScope.launch {
            val apps = SenseiToolsAnalyzer.loadInstalledApps(getApplication(), forceRefresh = forceRefresh)
            _uiState.update { it.copy(installedApps = apps, isLoadingApps = false) }
        }
    }

    fun forceStopApp(packageName: String) {
        viewModelScope.launch {
            val ok = ShizukuManager.forceStopPackage(packageName)
            _messages.tryEmit(if (ok) "Force-stopped $packageName" else "Shizuku could not force-stop $packageName")
        }
    }

    fun uninstallAppViaShizuku(packageName: String) {
        viewModelScope.launch {
            val ok = ShizukuManager.uninstallPackage(packageName)
            if (ok) {
                _uiState.update { state ->
                    state.copy(
                        installedApps = state.installedApps.filterNot { it.packageName == packageName },
                        appCaches = state.appCaches.filterNot { it.packageName == packageName },
                    )
                }
                _messages.tryEmit("Uninstalled $packageName")
                refreshPrimaryStorage(forceRefresh = true)
            } else {
                _messages.tryEmit("Could not uninstall $packageName via Shizuku.")
            }
        }
    }

    // ---------- SAF Folder Scanning ----------

    fun onTreeUriGranted(uri: Uri) {
        val ctx = getApplication<Application>()
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(uri, flags)
        }.onFailure {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        startScan(uri)
    }

    fun scanWholePhone(volume: StorageVolumeInfo? = null) {
        val ctx = getApplication<Application>()
        val targetPath = volume?.path ?: android.os.Environment.getExternalStorageDirectory().absolutePath
        val displayName = volume?.label ?: "Whole Phone"
        val isExternal = volume?.isRemovable ?: false
        val shizukuReady = ShizukuManager.status.value.isReady
        val allFilesReady = StorageScanner.hasAllFilesAccess(ctx)

        if (!shizukuReady && !allFilesReady) {
            _messages.tryEmit("Grant All Files Access or connect Shizuku to scan the whole phone.")
            return
        }

        scanJob?.cancel()
        _uiState.update {
            it.copy(
                scanState = ScanState.Scanning(
                    ScanProgress(sourceName = displayName, currentFolder = targetPath)
                )
            )
        }

        scanJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            try {
                var failureReason: String? = null
                val result: StorageScanResult? = if (shizukuReady) {
                    when (
                        val shizukuOutcome = StorageScanner.scanWholePhoneViaShizuku(
                            rootPath = targetPath,
                            displayName = displayName,
                            isExternal = isExternal,
                        ) { progress ->
                            if (scanJob === myJob) {
                                _uiState.update { state ->
                                    if (state.scanState is ScanState.Scanning) state.copy(scanState = ScanState.Scanning(progress)) else state
                                }
                            }
                        }
                    ) {
                        is StorageScanner.ShizukuScanOutcome.Success -> shizukuOutcome.result
                        is StorageScanner.ShizukuScanOutcome.Failed -> {
                            failureReason = shizukuOutcome.reason
                            if (allFilesReady) {
                                StorageScanner.scanDirectPath(targetPath, displayName, isExternal) { progress ->
                                    if (scanJob === myJob) {
                                        _uiState.update { state ->
                                            if (state.scanState is ScanState.Scanning) state.copy(scanState = ScanState.Scanning(progress)) else state
                                        }
                                    }
                                }
                            } else {
                                null
                            }
                        }
                    }
                } else {
                    StorageScanner.scanDirectPath(targetPath, displayName, isExternal) { progress ->
                        if (scanJob === myJob) {
                            _uiState.update { state ->
                                if (state.scanState is ScanState.Scanning) state.copy(scanState = ScanState.Scanning(progress)) else state
                            }
                        }
                    }
                }

                if (scanJob !== myJob) return@launch
                if (result == null) {
                    val msg = failureReason
                        ?: "Could not read $displayName. Check storage permissions."
                    _uiState.update { it.copy(scanState = ScanState.Error(msg)) }
                    _messages.tryEmit(msg)
                    return@launch
                }

                val keyUri = result.source.treeUri
                val previousResult = _uiState.value.cachedResults[keyUri]
                val delta = previousResult?.let { prev ->
                    ScanDelta(
                        previousScannedAtMillis = prev.scannedAtMillis,
                        bytesDelta = result.totalBytes - prev.totalBytes,
                        filesDelta = result.totalFiles - prev.totalFiles,
                    )
                }
                val updatedSources = (_uiState.value.savedSources.filterNot { it.treeUri == keyUri } + result.source)
                    .sortedByDescending { it.lastScannedAt }
                StorageScanner.saveSources(ctx, updatedSources)
                scheduleSnapshotSave(result)

                refreshVolumes()
                duplicateJob?.cancel()
                _uiState.update {
                    it.copy(
                        savedSources = updatedSources,
                        cachedResults = it.cachedResults + (keyUri to result),
                        activeSourceUri = keyUri,
                        scanDelta = delta,
                        treemapFolderStack = listOf(result.rootFolderId),
                        folderStack = listOf(result.rootFolderId),
                        storageContentFolderStack = if (it.storageContentRoute is StorageContentRoute.UserFiles) listOf(result.rootFolderId) else it.storageContentFolderStack,
                        storageContentRoute = if (it.storageContentRoute is StorageContentRoute.UserFiles) StorageContentRoute.UserFiles(result.rootFolderId) else it.storageContentRoute,
                        selectedTreemapItemId = null,
                        selectedCategoryDetail = null,
                        scanState = ScanState.Idle,
                        corpses = emptyList(),
                        corpseStatusMessage = null,
                        junkItems = emptyList(),
                        junkCapReason = null,
                        duplicateGroups = emptyList(),
                        duplicateSkippedCount = 0,
                        duplicateSkippedShizukuCount = 0,
                        duplicateProgressProcessed = 0,
                        duplicateProgressTotal = 0,
                        isScanningDuplicates = false,
                    )
                }
                refreshPrimaryStorage()
            } catch (_: CancellationException) {
                if (scanJob === myJob) {
                    _uiState.update { it.copy(scanState = ScanState.Idle) }
                }
            } catch (e: Exception) {
                if (scanJob === myJob) {
                    _uiState.update { it.copy(scanState = ScanState.Error(e.message ?: "Scan failed.")) }
                    _messages.tryEmit("Full-phone scan failed: ${e.message ?: "Unknown error"}")
                }
            }
        }
    }

    fun selectSavedSource(source: ScannedSource) {
        val uri = Uri.parse(source.treeUri)
        val cached = _uiState.value.cachedResults[source.treeUri]
        if (cached != null) {
            val sourceChanged = _uiState.value.activeSourceUri != source.treeUri
            if (sourceChanged) duplicateJob?.cancel()
            _uiState.update {
                it.copy(
                    activeSourceUri = source.treeUri,
                    treemapFolderStack = listOf(cached.rootFolderId),
                    folderStack = listOf(cached.rootFolderId),
                    storageContentFolderStack = if (it.storageContentRoute is StorageContentRoute.UserFiles) listOf(cached.rootFolderId) else it.storageContentFolderStack,
                    storageContentRoute = if (it.storageContentRoute is StorageContentRoute.UserFiles) StorageContentRoute.UserFiles(cached.rootFolderId) else it.storageContentRoute,
                    selectedTreemapItemId = null,
                    selectedCategoryDetail = null,
                    scanState = ScanState.Idle,
                    scanDelta = if (sourceChanged) null else it.scanDelta,
                    corpses = if (sourceChanged) emptyList() else it.corpses,
                    corpseStatusMessage = if (sourceChanged) null else it.corpseStatusMessage,
                    junkItems = if (sourceChanged) emptyList() else it.junkItems,
                    junkCapReason = if (sourceChanged) null else it.junkCapReason,
                    duplicateGroups = if (sourceChanged) emptyList() else it.duplicateGroups,
                    duplicateSkippedCount = if (sourceChanged) 0 else it.duplicateSkippedCount,
                    duplicateSkippedShizukuCount = if (sourceChanged) 0 else it.duplicateSkippedShizukuCount,
                    duplicateProgressProcessed = if (sourceChanged) 0 else it.duplicateProgressProcessed,
                    duplicateProgressTotal = if (sourceChanged) 0 else it.duplicateProgressTotal,
                    isScanningDuplicates = if (sourceChanged) false else it.isScanningDuplicates,
                )
            }
            refreshPrimaryStorage()
        } else if (uri.scheme == "file" || uri.scheme == "shizuku") {
            val path = uri.path ?: return
            val vol = _uiState.value.volumes.firstOrNull { it.path?.trimEnd('/') == path.trimEnd('/') }
            scanWholePhone(vol)
        } else {
            if (!StorageScanner.hasPersistedReadPermission(getApplication(), uri)) {
                _messages.tryEmit("Access to ${source.displayName} expired. Please re-select the folder.")
                return
            }
            startScan(uri)
        }
    }

    fun rescanActiveSource() {
        val activeUri = _uiState.value.activeSourceUri ?: run {
            scanWholePhone()
            return
        }
        val parsed = Uri.parse(activeUri)
        if (parsed.scheme == "file" || parsed.scheme == "shizuku") {
            val path = parsed.path
            val vol = _uiState.value.volumes.firstOrNull { it.path?.trimEnd('/') == path?.trimEnd('/') }
            scanWholePhone(vol)
        } else {
            startScan(parsed)
        }
    }

    fun removeSavedSource(source: ScannedSource) {
        val ctx = getApplication<Application>()
        runCatching {
            ctx.contentResolver.releasePersistableUriPermission(
                Uri.parse(source.treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val remaining = _uiState.value.savedSources.filterNot { it.treeUri == source.treeUri }
        StorageScanner.saveSources(ctx, remaining)
        viewModelScope.launch { StoragePersistence.deleteSnapshot(ctx, source.treeUri) }
        val newCached = _uiState.value.cachedResults.toMutableMap().apply { remove(source.treeUri) }
        val nextActiveUri = if (_uiState.value.activeSourceUri == source.treeUri) {
            newCached.keys.firstOrNull()
        } else {
            _uiState.value.activeSourceUri
        }
        val nextResult = nextActiveUri?.let { newCached[it] }
        _uiState.update {
            it.copy(
                savedSources = remaining,
                cachedResults = newCached,
                activeSourceUri = nextActiveUri,
                treemapFolderStack = nextResult?.let { r -> listOf(r.rootFolderId) } ?: emptyList(),
                folderStack = nextResult?.let { r -> listOf(r.rootFolderId) } ?: emptyList(),
                selectedTreemapItemId = null,
                selectedCategoryDetail = null,
            )
        }
        refreshPrimaryStorage()
    }

    fun startScan(treeUri: Uri) {
        scanJob?.cancel()
        val ctx = getApplication<Application>()
        val sourceName = StorageScanner.resolveTreeDisplayName(ctx, treeUri)
        _uiState.update {
            it.copy(
                scanState = ScanState.Scanning(
                    ScanProgress(sourceName = sourceName, currentFolder = sourceName)
                )
            )
        }

        scanJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            try {
                val result = StorageScanner.scanTreeUri(ctx, treeUri) { progress ->
                    if (scanJob === myJob) {
                        _uiState.update { state ->
                            if (state.scanState is ScanState.Scanning) {
                                state.copy(scanState = ScanState.Scanning(progress))
                            } else {
                                state
                            }
                        }
                    }
                }
                if (scanJob !== myJob) return@launch
                val uriStr = treeUri.toString()
                val prev = _uiState.value.cachedResults[uriStr]
                val delta = prev?.let {
                    ScanDelta(it.scannedAtMillis, result.totalBytes - it.totalBytes, result.totalFiles - it.totalFiles)
                }
                val updatedSources = (_uiState.value.savedSources.filterNot { it.treeUri == uriStr } + result.source)
                    .sortedByDescending { it.lastScannedAt }
                StorageScanner.saveSources(ctx, updatedSources)
                scheduleSnapshotSave(result)

                refreshVolumes()
                duplicateJob?.cancel()
                _uiState.update {
                    it.copy(
                        savedSources = updatedSources,
                        cachedResults = it.cachedResults + (uriStr to result),
                        activeSourceUri = uriStr,
                        scanDelta = delta,
                        treemapFolderStack = listOf(result.rootFolderId),
                        folderStack = listOf(result.rootFolderId),
                        selectedTreemapItemId = null,
                        selectedCategoryDetail = null,
                        scanState = ScanState.Idle,
                        corpses = emptyList(),
                        corpseStatusMessage = null,
                        junkItems = emptyList(),
                        junkCapReason = null,
                        duplicateGroups = emptyList(),
                        duplicateSkippedCount = 0,
                        duplicateSkippedShizukuCount = 0,
                        duplicateProgressProcessed = 0,
                        duplicateProgressTotal = 0,
                        isScanningDuplicates = false,
                    )
                }
                refreshPrimaryStorage()
            } catch (_: CancellationException) {
                if (scanJob === myJob) {
                    _uiState.update { it.copy(scanState = ScanState.Idle) }
                }
            } catch (e: Exception) {
                if (scanJob === myJob) {
                    _uiState.update {
                        it.copy(scanState = ScanState.Error(e.message ?: "Could not scan folder."))
                    }
                    _messages.tryEmit("Could not read that folder. Try granting access again.")
                }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update { it.copy(scanState = ScanState.Idle) }
    }

    // Treemap interactions
    fun setTreemapColorMode(mode: TreemapColorMode) {
        _uiState.update { it.copy(treemapColorMode = mode) }
    }

    fun selectTreemapItem(itemId: String?) {
        _uiState.update { it.copy(selectedTreemapItemId = itemId) }
    }

    fun drillIntoTreemapFolder(folderId: String) {
        val result = _uiState.value.activeResult ?: return
        if (!result.folders.containsKey(folderId)) return
        _uiState.update {
            it.copy(
                treemapFolderStack = it.treemapFolderStack + folderId,
                selectedTreemapItemId = null,
            )
        }
    }

    fun jumpTreemapBreadcrumb(index: Int) {
        _uiState.update { state ->
            if (index in state.treemapFolderStack.indices) {
                state.copy(
                    treemapFolderStack = state.treemapFolderStack.take(index + 1),
                    selectedTreemapItemId = null,
                )
            } else {
                state
            }
        }
    }

    fun navigateUpTreemap(): Boolean {
        val stack = _uiState.value.treemapFolderStack
        if (stack.size <= 1) return false
        _uiState.update {
            it.copy(
                treemapFolderStack = stack.dropLast(1),
                selectedTreemapItemId = null,
            )
        }
        return true
    }

    // Files tab interactions
    fun updateFileSearch(query: String) {
        _uiState.update { it.copy(fileSearchQuery = query) }
    }

    fun selectFileCategoryFilter(category: FileCategory?) {
        _uiState.update { it.copy(fileCategoryFilter = category) }
    }

    fun selectFileSort(sortOption: FileSortOption) {
        _uiState.update { it.copy(fileSortOption = sortOption) }
    }

    fun setFileMinSizeFilter(minBytes: Long?) {
        _uiState.update {
            it.copy(fileMinSizeBytes = if (it.fileMinSizeBytes == minBytes) null else minBytes)
        }
    }

    fun setFileOlderFilter(days: Int?) {
        _uiState.update {
            it.copy(fileOlderThanDays = if (it.fileOlderThanDays == days) null else days)
        }
    }

    fun clearFileFilters() {
        _uiState.update {
            it.copy(
                fileSearchQuery = "",
                fileCategoryFilter = null,
                fileMinSizeBytes = null,
                fileOlderThanDays = null,
            )
        }
    }

    // Folders tab interactions
    fun drillIntoExplorerFolder(folderId: String) {
        val result = _uiState.value.activeResult ?: return
        if (!result.folders.containsKey(folderId)) return
        val pathStack = buildAncestorStack(result, folderId)
        _uiState.update {
            it.copy(folderStack = pathStack, showAllFoldersFlat = false)
        }
    }

    fun jumpFolderBreadcrumb(index: Int) {
        _uiState.update { state ->
            if (index in state.folderStack.indices) {
                state.copy(folderStack = state.folderStack.take(index + 1))
            } else {
                state
            }
        }
    }

    fun navigateUpFolder(): Boolean {
        val stack = _uiState.value.folderStack
        if (stack.size <= 1) return false
        _uiState.update { it.copy(folderStack = stack.dropLast(1)) }
        return true
    }

    fun updateFolderSearch(query: String) {
        _uiState.update { it.copy(folderSearchQuery = query) }
    }

    fun selectFolderSort(sortOption: FolderSortOption) {
        _uiState.update { it.copy(folderSortOption = sortOption) }
    }

    fun setShowAllFoldersFlat(flat: Boolean) {
        _uiState.update { it.copy(showAllFoldersFlat = flat) }
    }

    fun revealFileInFoldersTab(file: FileEntry) {
        val result = _uiState.value.activeResult ?: return
        val stack = buildAncestorStack(result, file.parentFolderId)
        _uiState.update {
            it.copy(
                inspectedFile = null,
                activeTool = null,
                activeTab = AppTab.FOLDERS,
                folderStack = stack,
                showAllFoldersFlat = false,
                folderSearchQuery = "",
            )
        }
    }

    fun openFolderInMap(folderId: String) {
        val result = _uiState.value.activeResult ?: return
        if (!result.folders.containsKey(folderId)) return
        val stack = buildAncestorStack(result, folderId)
        _uiState.update {
            it.copy(
                activeTool = null,
                activeTab = AppTab.MAP,
                treemapFolderStack = stack,
                selectedTreemapItemId = null,
            )
        }
    }

    // Types tab interactions
    fun openCategoryDetail(category: FileCategory) {
        _uiState.update {
            it.copy(
                selectedCategoryDetail = category,
                categorySearchQuery = "",
                highlightedChartCategory = category,
            )
        }
    }

    fun closeCategoryDetail(): Boolean {
        if (_uiState.value.selectedCategoryDetail == null) return false
        _uiState.update {
            it.copy(selectedCategoryDetail = null, categorySearchQuery = "")
        }
        return true
    }

    fun highlightChartCategory(category: FileCategory?) {
        _uiState.update { it.copy(highlightedChartCategory = category) }
    }

    fun updateCategorySearch(query: String) {
        _uiState.update { it.copy(categorySearchQuery = query) }
    }

    fun selectCategorySort(sortOption: FileSortOption) {
        _uiState.update { it.copy(categorySortOption = sortOption) }
    }

    fun jumpToInsight(category: FileCategory?) {
        if (category != null) {
            _uiState.update {
                it.copy(
                    activeTab = AppTab.TYPES,
                    activeTool = null,
                    selectedCategoryDetail = category,
                    categorySearchQuery = "",
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    activeTab = AppTab.FILES,
                    activeTool = null,
                    fileCategoryFilter = null,
                    fileSortOption = FileSortOption.SIZE_DESC,
                )
            }
        }
    }

    // Inspector & Delete flow
    fun inspectFile(file: FileEntry?) {
        _uiState.update { it.copy(inspectedFile = file) }
    }

    fun requestDeleteFile(file: FileEntry) {
        _uiState.update { it.copy(pendingDeleteFile = file) }
    }

    fun cancelDeleteFile() {
        _uiState.update { it.copy(pendingDeleteFile = null) }
    }

    fun confirmDeleteFile() {
        val file = _uiState.value.pendingDeleteFile ?: return
        val activeUri = _uiState.value.activeSourceUri ?: return
        val activeResult = _uiState.value.cachedResults[activeUri] ?: return

        _uiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val deleted = StorageScanner.deleteFile(ctx, file)
            if (deleted) {
                val updatedResult = withContext(Dispatchers.Default) {
                    StorageScanner.removeFileFromResult(activeResult, file)
                }
                val updatedSources = _uiState.value.savedSources.map {
                    if (it.treeUri == activeUri) updatedResult.source else it
                }
                StorageScanner.saveSources(ctx, updatedSources)
                scheduleSnapshotSave(updatedResult)
                val updatedDupes = _uiState.value.duplicateGroups.mapNotNull { group ->
                    val left = group.files.filterNot { it.id == file.id }
                    if (left.size >= 2) group.copy(files = left) else null
                }
                refreshVolumes()
                _uiState.update {
                    it.copy(
                        isDeleting = false,
                        pendingDeleteFile = null,
                        inspectedFile = null,
                        selectedTreemapItemId = if (it.selectedTreemapItemId == file.id) null else it.selectedTreemapItemId,
                        cachedResults = it.cachedResults + (activeUri to updatedResult),
                        savedSources = updatedSources,
                        duplicateGroups = updatedDupes,
                    )
                }
                refreshPrimaryStorage()
                _messages.tryEmit("Deleted ${file.name} (${FormatUtils.formatBytes(file.sizeBytes)})")
            } else {
                _uiState.update { it.copy(isDeleting = false, pendingDeleteFile = null) }
                _messages.tryEmit("Could not delete ${file.name}. It may be read-only.")
            }
        }
    }

    fun deleteFilesBatch(files: List<FileEntry>) {
        deleteItemsBatch(files, emptyList())
    }

    fun deleteItemsBatch(files: List<FileEntry>, folders: List<FolderNode>) {
        val deletableFiles = files.filter { it.canDelete }
        if (deletableFiles.isEmpty() && folders.isEmpty()) {
            _messages.tryEmit("No deletable items selected.")
            return
        }
        val activeUri = _uiState.value.activeSourceUri
        val activeResult = activeUri?.let { _uiState.value.cachedResults[it] }
        _uiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val removedFileIds = mutableSetOf<String>()
            val removedFolderIds = mutableSetOf<String>()
            var reclaimedBytes = 0L

            for (file in deletableFiles) {
                if (StorageScanner.deleteFile(ctx, file)) {
                    removedFileIds.add(file.id)
                    reclaimedBytes += file.sizeBytes
                }
            }
            for (folder in folders) {
                val parsed = Uri.parse(folder.uriString)
                val ok = deleteStorageTarget(
                    isShizukuPath = activeUri?.startsWith("shizuku://") == true,
                    path = folder.id,
                    safUriString = if (parsed.scheme == "shizuku") null else folder.uriString,
                    isEmptyFolderOnly = false,
                )
                if (ok) {
                    removedFolderIds.add(folder.id)
                    reclaimedBytes += folder.totalBytes
                }
            }

            if (removedFileIds.isNotEmpty() || removedFolderIds.isNotEmpty()) {
                if (activeUri != null && activeResult != null) {
                    val updatedResult = withContext(Dispatchers.Default) {
                        StorageScanner.removeItemsFromResult(
                            result = activeResult,
                            removedFileIds = removedFileIds,
                            removedFolderIds = removedFolderIds,
                        )
                    }
                    val updatedSources = _uiState.value.savedSources.map {
                        if (it.treeUri == activeUri) updatedResult.source else it
                    }
                    StorageScanner.saveSources(ctx, updatedSources)
                    scheduleSnapshotSave(updatedResult)
                    _uiState.update { state ->
                        val updatedDupes = state.duplicateGroups.mapNotNull { group ->
                            val left = group.files.filterNot { it.id in removedFileIds }
                            if (left.size >= 2) group.copy(files = left) else null
                        }
                        state.copy(
                            isDeleting = false,
                            inspectedFile = if (state.inspectedFile?.id in removedFileIds) null else state.inspectedFile,
                            selectedTreemapItemId = if (state.selectedTreemapItemId in removedFileIds || state.selectedTreemapItemId in removedFolderIds) null else state.selectedTreemapItemId,
                            cachedResults = state.cachedResults + (activeUri to updatedResult),
                            savedSources = updatedSources,
                            duplicateGroups = updatedDupes,
                        )
                    }
                } else {
                    _uiState.update { state ->
                        val updatedDupes = state.duplicateGroups.mapNotNull { group ->
                            val left = group.files.filterNot { it.id in removedFileIds }
                            if (left.size >= 2) group.copy(files = left) else null
                        }
                        state.copy(isDeleting = false, duplicateGroups = updatedDupes)
                    }
                }
                refreshVolumes()
                refreshPrimaryStorage()
                val totalSelected = deletableFiles.size + folders.size
                val removedTotal = removedFileIds.size + removedFolderIds.size
                val failedCount = totalSelected - removedTotal
                val summary = if (failedCount > 0) {
                    "Deleted $removedTotal item(s) (${FormatUtils.formatBytes(reclaimedBytes)}). $failedCount could not be removed."
                } else {
                    "Deleted $removedTotal item(s) (${FormatUtils.formatBytes(reclaimedBytes)})."
                }
                _messages.tryEmit(summary)
            } else {
                _uiState.update { it.copy(isDeleting = false) }
                _messages.tryEmit("Could not delete the selected item(s).")
            }
        }
    }

    private fun buildAncestorStack(result: StorageScanResult, targetFolderId: String): List<String> {
        val stack = mutableListOf<String>()
        var cursor: String? = targetFolderId
        var guard = 0
        while (cursor != null && guard < 64) {
            val node = result.folders[cursor] ?: break
            stack.add(cursor)
            cursor = node.parentId
            guard++
        }
        return if (stack.isEmpty()) listOf(result.rootFolderId) else stack.reversed()
    }

    companion object {
        fun buildTreemapItems(result: StorageScanResult, folder: FolderNode): List<TreemapItem> {
            val items = mutableListOf<TreemapItem>()
            for (subId in folder.childFolderIds) {
                val sub = result.folders[subId] ?: continue
                if (sub.totalBytes > 0L) {
                    items.add(
                        TreemapItem(
                            id = sub.id,
                            name = sub.name,
                            sizeBytes = sub.totalBytes,
                            isFolder = true,
                            dominantCategory = FormatUtils.dominantCategory(sub.categoryBytes),
                            childCount = sub.recursiveFileCount,
                            folderNode = sub,
                        )
                    )
                }
            }
            for (fileId in folder.childFileIds) {
                val file = result.filesById[fileId] ?: continue
                if (file.sizeBytes > 0L) {
                    items.add(
                        TreemapItem(
                            id = file.id,
                            name = file.name,
                            sizeBytes = file.sizeBytes,
                            isFolder = false,
                            dominantCategory = file.category,
                            childCount = 1,
                            fileEntry = file,
                        )
                    )
                }
            }
            return items.sortedByDescending { it.sizeBytes }
        }
    }
}
