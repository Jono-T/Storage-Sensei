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
import com.example.data.InstalledAppInfo
import com.example.data.JunkItem
import com.example.data.JunkType
import com.example.data.PrimaryStorageBreakdown
import com.example.data.ScanProgress
import com.example.data.ScannedSource
import com.example.data.SenseiToolsAnalyzer
import com.example.data.StorageScanResult
import com.example.data.StorageScanner
import com.example.data.StorageVolumeInfo
import com.example.data.TreemapColorMode
import com.example.data.TreemapItem
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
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

data class MainUiState(
    val activeTab: AppTab = AppTab.HOME,
    val activeTool: SenseiTool? = null,
    val isDarkTheme: Boolean = true,
    val isDynamicColor: Boolean = true,
    val shizukuStatus: ShizukuStatus = ShizukuStatus(),
    val hasUsageAccess: Boolean = false,
    val hasAllFilesAccess: Boolean = false,
    val primaryStorage: PrimaryStorageBreakdown? = null,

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
    val isScanningJunk: Boolean = false,
    val appCaches: List<AppCacheItem> = emptyList(),
    val isScanningCaches: Boolean = false,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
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

    // Folders tab state
    val folderStack: List<String> = emptyList(),
    val folderSearchQuery: String = "",
    val folderSortOption: FolderSortOption = FolderSortOption.SIZE_DESC,
    val showAllFoldersFlat: Boolean = false,

    // Types tab state
    val selectedCategoryDetail: FileCategory? = null,
    val highlightedChartCategory: FileCategory? = null,
    val categorySearchQuery: String = "",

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

    init {
        ShizukuManager.init(application)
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
        refreshPrimaryStorage()
        loadInstalledApps()
        if (_uiState.value.hasAllFilesAccess) {
            scanWholePhone()
        }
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

    fun refreshPrimaryStorage() {
        viewModelScope.launch {
            val scannedUser = _uiState.value.activeResult?.totalBytes ?: 0L
            val breakdown = SenseiToolsAnalyzer.computePrimaryStorageBreakdown(getApplication(), scannedUser)
            _uiState.update { it.copy(primaryStorage = breakdown) }
        }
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
        _uiState.update { it.copy(activeTab = tab, activeTool = null) }
    }

    fun openTool(tool: SenseiTool) {
        _uiState.update { it.copy(activeTool = tool) }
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

    private fun syncRemovedIdsIntoActiveScan(
        removedFileIds: Set<String>,
        removedFolderIds: Set<String>,
    ) {
        val activeUri = _uiState.value.activeSourceUri ?: return
        val activeResult = _uiState.value.cachedResults[activeUri] ?: return
        val updatedResult = StorageScanner.removeItemsFromResult(
            result = activeResult,
            removedFileIds = removedFileIds,
            removedFolderIds = removedFolderIds,
        )
        val updatedSources = _uiState.value.savedSources.map {
            if (it.treeUri == activeUri) updatedResult.source else it
        }
        StorageScanner.saveSources(getApplication(), updatedSources)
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
        _uiState.update { it.copy(isScanningJunk = true) }
        viewModelScope.launch {
            val found = SenseiToolsAnalyzer.scanSystemJunk(_uiState.value.activeResult)
            _uiState.update { it.copy(junkItems = found, isScanningJunk = false) }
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

    fun scanAppCaches() {
        if (_uiState.value.isScanningCaches) return
        _uiState.update { it.copy(isScanningCaches = true) }
        viewModelScope.launch {
            val found = SenseiToolsAnalyzer.scanAppCaches(getApplication())
            _uiState.update { it.copy(appCaches = found, isScanningCaches = false) }
        }
    }

    fun trimAllCaches() {
        viewModelScope.launch {
            val ok = ShizukuManager.trimAllCaches()
            if (ok) {
                _messages.tryEmit("Requested system cache trim via Shizuku.")
                scanAppCaches()
                refreshPrimaryStorage()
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
                duplicateProgressProcessed = 0,
                duplicateProgressTotal = 0,
            )
        }
        duplicateJob = viewModelScope.launch {
            try {
                val groups = SenseiToolsAnalyzer.findDuplicates(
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
                        duplicateGroups = groups,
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

    fun loadInstalledApps() {
        if (_uiState.value.isLoadingApps) return
        _uiState.update { it.copy(isLoadingApps = true) }
        viewModelScope.launch {
            val apps = SenseiToolsAnalyzer.loadInstalledApps(getApplication())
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
                    state.copy(installedApps = state.installedApps.filterNot { it.packageName == packageName })
                }
                _messages.tryEmit("Uninstalled $packageName")
                refreshPrimaryStorage()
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
            try {
                var failureReason: String? = null
                val result: StorageScanResult? = if (shizukuReady) {
                    when (
                        val shizukuOutcome = StorageScanner.scanWholePhoneViaShizuku(
                            rootPath = targetPath,
                            displayName = displayName,
                            isExternal = isExternal,
                        ) { progress ->
                            _uiState.update { state ->
                                if (state.scanState is ScanState.Scanning) state.copy(scanState = ScanState.Scanning(progress)) else state
                            }
                        }
                    ) {
                        is StorageScanner.ShizukuScanOutcome.Success -> shizukuOutcome.result
                        is StorageScanner.ShizukuScanOutcome.Failed -> {
                            failureReason = shizukuOutcome.reason
                            if (allFilesReady) {
                                StorageScanner.scanDirectPath(targetPath, displayName, isExternal) { progress ->
                                    _uiState.update { state ->
                                        if (state.scanState is ScanState.Scanning) state.copy(scanState = ScanState.Scanning(progress)) else state
                                    }
                                }
                            } else {
                                null
                            }
                        }
                    }
                } else {
                    StorageScanner.scanDirectPath(targetPath, displayName, isExternal) { progress ->
                        _uiState.update { state ->
                            if (state.scanState is ScanState.Scanning) state.copy(scanState = ScanState.Scanning(progress)) else state
                        }
                    }
                }

                if (result == null) {
                    val msg = failureReason
                        ?: "Could not read $displayName. Check storage permissions."
                    _uiState.update { it.copy(scanState = ScanState.Error(msg)) }
                    _messages.tryEmit(msg)
                    return@launch
                }

                val keyUri = result.source.treeUri
                val updatedSources = (_uiState.value.savedSources.filterNot { it.treeUri == keyUri } + result.source)
                    .sortedByDescending { it.lastScannedAt }
                StorageScanner.saveSources(ctx, updatedSources)

                refreshVolumes()
                duplicateJob?.cancel()
                _uiState.update {
                    it.copy(
                        savedSources = updatedSources,
                        cachedResults = it.cachedResults + (keyUri to result),
                        activeSourceUri = keyUri,
                        treemapFolderStack = listOf(result.rootFolderId),
                        folderStack = listOf(result.rootFolderId),
                        selectedTreemapItemId = null,
                        selectedCategoryDetail = null,
                        scanState = ScanState.Idle,
                        corpses = emptyList(),
                        junkItems = emptyList(),
                        duplicateGroups = emptyList(),
                        isScanningDuplicates = false,
                    )
                }
                refreshPrimaryStorage()
            } catch (_: CancellationException) {
                _uiState.update { it.copy(scanState = ScanState.Idle) }
            } catch (e: Exception) {
                _uiState.update { it.copy(scanState = ScanState.Error(e.message ?: "Scan failed.")) }
                _messages.tryEmit("Full-phone scan failed: ${e.message ?: "Unknown error"}")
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
                    selectedTreemapItemId = null,
                    selectedCategoryDetail = null,
                    scanState = ScanState.Idle,
                    corpses = if (sourceChanged) emptyList() else it.corpses,
                    junkItems = if (sourceChanged) emptyList() else it.junkItems,
                    duplicateGroups = if (sourceChanged) emptyList() else it.duplicateGroups,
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
            try {
                val result = StorageScanner.scanTreeUri(ctx, treeUri) { progress ->
                    _uiState.update { state ->
                        if (state.scanState is ScanState.Scanning) {
                            state.copy(scanState = ScanState.Scanning(progress))
                        } else {
                            state
                        }
                    }
                }
                val uriStr = treeUri.toString()
                val updatedSources = (_uiState.value.savedSources.filterNot { it.treeUri == uriStr } + result.source)
                    .sortedByDescending { it.lastScannedAt }
                StorageScanner.saveSources(ctx, updatedSources)

                refreshVolumes()
                duplicateJob?.cancel()
                _uiState.update {
                    it.copy(
                        savedSources = updatedSources,
                        cachedResults = it.cachedResults + (uriStr to result),
                        activeSourceUri = uriStr,
                        treemapFolderStack = listOf(result.rootFolderId),
                        folderStack = listOf(result.rootFolderId),
                        selectedTreemapItemId = null,
                        selectedCategoryDetail = null,
                        scanState = ScanState.Idle,
                        corpses = emptyList(),
                        junkItems = emptyList(),
                        duplicateGroups = emptyList(),
                        isScanningDuplicates = false,
                    )
                }
                refreshPrimaryStorage()
            } catch (_: CancellationException) {
                _uiState.update { it.copy(scanState = ScanState.Idle) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(scanState = ScanState.Error(e.message ?: "Could not scan folder."))
                }
                _messages.tryEmit("Could not read that folder. Try granting access again.")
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
            val deleted = StorageScanner.deleteFile(getApplication(), file)
            if (deleted) {
                val updatedResult = StorageScanner.removeFileFromResult(activeResult, file)
                val updatedSources = _uiState.value.savedSources.map {
                    if (it.treeUri == activeUri) updatedResult.source else it
                }
                StorageScanner.saveSources(getApplication(), updatedSources)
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
