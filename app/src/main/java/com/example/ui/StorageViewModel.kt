package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FileSortOption
import com.example.data.FolderNode
import com.example.data.FolderSortOption
import com.example.data.ScanProgress
import com.example.data.ScannedSource
import com.example.data.StorageScanResult
import com.example.data.StorageScanner
import com.example.data.StorageVolumeInfo
import com.example.data.TreemapColorMode
import com.example.data.TreemapItem
import com.example.data.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
    MAP,
    FILES,
    FOLDERS,
    TYPES,
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Scanning(val progress: ScanProgress) : ScanState
    data class Error(val message: String) : ScanState
}

data class MainUiState(
    val activeTab: AppTab = AppTab.MAP,
    val isDarkTheme: Boolean = true,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val savedSources: List<ScannedSource> = emptyList(),
    val cachedResults: Map<String, StorageScanResult> = emptyMap(),
    val activeSourceUri: String? = null,
    val scanState: ScanState = ScanState.Idle,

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

    val currentTreemapFolder: FolderNode?
        get() {
            val result = activeResult ?: return null
            val currentId = treemapFolderStack.lastOrNull() ?: result.rootFolderId
            return result.folders[currentId] ?: result.folders[result.rootFolderId]
        }

    val currentExplorerFolder: FolderNode?
        get() {
            val result = activeResult ?: return null
            val currentId = folderStack.lastOrNull() ?: result.rootFolderId
            return result.folders[currentId] ?: result.folders[result.rootFolderId]
        }
}

class StorageViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MainUiState(isDarkTheme = StorageScanner.loadDarkTheme(application))
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var scanJob: Job? = null

    init {
        refreshVolumes()
        val saved = StorageScanner.loadSavedSources(application)
        _uiState.update { it.copy(savedSources = saved) }
    }

    fun refreshVolumes() {
        val vols = StorageScanner.detectStorageVolumes(getApplication())
        _uiState.update { it.copy(volumes = vols) }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        StorageScanner.saveDarkTheme(getApplication(), next)
        _uiState.update { it.copy(isDarkTheme = next) }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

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

    fun selectSavedSource(source: ScannedSource) {
        val uri = Uri.parse(source.treeUri)
        val cached = _uiState.value.cachedResults[source.treeUri]
        if (cached != null) {
            _uiState.update {
                it.copy(
                    activeSourceUri = source.treeUri,
                    treemapFolderStack = listOf(cached.rootFolderId),
                    folderStack = listOf(cached.rootFolderId),
                    selectedTreemapItemId = null,
                    selectedCategoryDetail = null,
                    scanState = ScanState.Idle,
                )
            }
        } else {
            if (!StorageScanner.hasPersistedReadPermission(getApplication(), uri)) {
                _messages.tryEmit("Access to ${source.displayName} expired. Please re-select the folder.")
                return
            }
            startScan(uri)
        }
    }

    fun rescanActiveSource() {
        val activeUri = _uiState.value.activeSourceUri ?: return
        startScan(Uri.parse(activeUri))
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
                    )
                }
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

    fun dismissScanError() {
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
            it.copy(
                folderStack = pathStack,
                showAllFoldersFlat = false,
            )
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
            it.copy(
                selectedCategoryDetail = null,
                categorySearchQuery = "",
            )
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
                    selectedCategoryDetail = category,
                    categorySearchQuery = "",
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    activeTab = AppTab.FILES,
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
                refreshVolumes()
                _uiState.update {
                    it.copy(
                        isDeleting = false,
                        pendingDeleteFile = null,
                        inspectedFile = null,
                        selectedTreemapItemId = if (it.selectedTreemapItemId == file.id) null else it.selectedTreemapItemId,
                        cachedResults = it.cachedResults + (activeUri to updatedResult),
                        savedSources = updatedSources,
                    )
                }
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
