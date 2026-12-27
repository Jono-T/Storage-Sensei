package com.example.data

import androidx.annotation.StringRes
import com.example.R

enum class FileCategory(@StringRes val labelRes: Int) {
    VIDEOS(R.string.cat_videos),
    IMAGES(R.string.cat_images),
    AUDIO(R.string.cat_audio),
    DOCUMENTS(R.string.cat_documents),
    ARCHIVES(R.string.cat_archives),
    APPS(R.string.cat_apps),
    OTHER(R.string.cat_other),
}

enum class FileSortOption(@StringRes val labelRes: Int) {
    SIZE_DESC(R.string.label_largest_first),
    SIZE_ASC(R.string.label_smallest_first),
    NAME_ASC(R.string.label_name_asc),
    NAME_DESC(R.string.label_name_desc),
    MODIFIED_DESC(R.string.label_newest_first),
    MODIFIED_ASC(R.string.label_oldest_first),
    TYPE(R.string.label_by_type),
}

enum class FolderSortOption(@StringRes val labelRes: Int) {
    SIZE_DESC(R.string.label_largest_first),
    SIZE_ASC(R.string.label_smallest_first),
    NAME_ASC(R.string.label_name_asc),
    NAME_DESC(R.string.label_name_desc),
    MODIFIED_DESC(R.string.label_newest_first),
    MODIFIED_ASC(R.string.label_oldest_first),
    TYPE(R.string.label_by_type),
    FILES_DESC(R.string.label_most_files),
}

enum class TreemapColorMode {
    BY_TYPE,
    BY_SIZE,
}

data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val isRemovable: Boolean,
    val isPrimary: Boolean,
    val path: String?,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
}

data class ScannedSource(
    val treeUri: String,
    val displayName: String,
    val isExternalVolume: Boolean,
    val lastScannedAt: Long = 0L,
    val lastTotalBytes: Long = 0L,
    val lastFileCount: Int = 0,
)

data class FileEntry(
    val id: String,
    val documentId: String,
    val uriString: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val category: FileCategory,
    val parentFolderId: String,
    val relativePath: String,
    val canDelete: Boolean,
)

data class FolderNode(
    val id: String,
    val documentId: String,
    val uriString: String,
    val name: String,
    val relativePath: String,
    val parentId: String?,
    val depth: Int,
    val totalBytes: Long,
    val directFileCount: Int,
    val recursiveFileCount: Int,
    val directFolderCount: Int,
    val recursiveFolderCount: Int,
    val categoryBytes: Map<FileCategory, Long>,
    val childFolderIds: List<String>,
    val childFileIds: List<String>,
    val isReadable: Boolean = true,
)

data class CategorySummary(
    val category: FileCategory,
    val totalBytes: Long,
    val fileCount: Int,
    val averageBytes: Long,
    val shareFraction: Float,
    val largestFile: FileEntry?,
)

data class StorageInsight(
    val title: String,
    val subtitle: String,
    val accentCategory: FileCategory? = null,
    val targetCategory: FileCategory? = null,
)

data class StorageScanResult(
    val source: ScannedSource,
    val rootFolderId: String,
    val totalBytes: Long,
    val totalFiles: Int,
    val totalFolders: Int,
    val scannedAtMillis: Long,
    val folders: Map<String, FolderNode>,
    val files: List<FileEntry>,
    val categorySummaries: List<CategorySummary>,
    val largestFileSize: Long,
    val insight: StorageInsight?,
    val skippedCount: Int = 0,
) {
    /** Lazily indexed lookup table to avoid holding a duplicate HashMap during/after scans. */
    val filesById: Map<String, FileEntry> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        files.associateBy { it.id }
    }
}

data class ScanProgress(
    val sourceName: String,
    val filesScanned: Int = 0,
    val foldersScanned: Int = 0,
    val bytesIndexed: Long = 0L,
    val currentFolder: String = "",
)

data class TreemapItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val isFolder: Boolean,
    val dominantCategory: FileCategory,
    val childCount: Int,
    val fileEntry: FileEntry? = null,
    val folderNode: FolderNode? = null,
)

data class TreemapRect(
    val item: TreemapItem,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}
