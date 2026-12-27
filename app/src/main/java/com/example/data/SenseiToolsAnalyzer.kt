package com.example.data

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import com.example.shizuku.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

// ---------- Primary Storage Content ----------

enum class DataSourceBadge {
    EXACT_SHIZUKU,
    USAGE_STATS,
    ESTIMATED_LOCAL,
}

data class PrimaryStorageBreakdown(
    val totalBytes: Long,
    val freeBytes: Long,
    val appsBytes: Long,
    val userFilesBytes: Long,
    val systemDataBytes: Long,
    val appCodeBytes: Long,
    val appDataBytes: Long,
    val appCacheBytes: Long,
    val source: DataSourceBadge,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
}

// ---------- CorpseFinder ----------

data class CorpseEntry(
    val id: String,
    val packageName: String,
    val path: String,
    val locationType: String, // "Android/data", "Android/obb", "Android/media"
    val sizeBytes: Long,
    val isShizukuPath: Boolean,
    val safUriString: String? = null,
    val lastModifiedMillis: Long = 0L,
    val largestChildren: List<Pair<String, Long>> = emptyList(),
)

sealed interface CorpseScanOutcome {
    data class Success(val items: List<CorpseEntry>) : CorpseScanOutcome
    data class Unavailable(val reason: String) : CorpseScanOutcome
}

// ---------- SystemCleaner ----------

enum class JunkType(val label: String) {
    TEMP_FILE("Temporary Files"),
    LOG_FILE("Log Files"),
    THUMBNAIL_CACHE("Thumbnail Cache"),
    EMPTY_FOLDER("Empty Folders"),
    BACKUP_FILE("Old Backups"),
    LEFTOVER_APK("Installer APKs"),
    LOST_DIR("LOST.DIR"),
    ZERO_BYTE_FILE("Zero-byte Files"),
}

data class JunkItem(
    val id: String,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val type: JunkType,
    val isShizukuPath: Boolean,
    val isDirectory: Boolean = false,
    val safUriString: String? = null,
)

data class SystemJunkScanOutcome(
    val items: List<JunkItem>,
    val wasCapped: Boolean = false,
    val capReason: String? = null,
)

// ---------- AppCleaner ----------

data class AppCacheItem(
    val packageName: String,
    val appLabel: String,
    val cacheBytes: Long,
    val externalCacheBytes: Long,
    val isSystemApp: Boolean,
)

// ---------- Deduplicator ----------

data class DuplicateGroup(
    val hashKey: String,
    val sizeBytes: Long,
    val files: List<FileEntry>,
) {
    val wastedBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class DuplicateScanOutcome(
    val groups: List<DuplicateGroup>,
    val skippedCount: Int = 0,
    val skippedShizukuCount: Int = 0,
)

// ---------- AppControl ----------

enum class AppControlSort(val label: String) {
    SIZE_DESC("Total size"),
    CACHE_DESC("Largest cache"),
    NAME_ASC("Name (A–Z)"),
    UPDATED_DESC("Recently updated"),
}

data class InstalledAppInfo(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val isSystemApp: Boolean,
    val isLaunchable: Boolean,
    val codeBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val lastUpdatedMillis: Long,
) {
    val totalBytes: Long get() = codeBytes + dataBytes + cacheBytes
}

// ---------- Media & Folder Spotlight ("What's inside?") ----------

data class SpotlightFolderStat(
    val label: String,
    val folderPath: String,
    val folderId: String?,
    val totalBytes: Long,
    val fileCount: Int,
    val detailText: String? = null,
)

data class MediaSpotlightSummary(
    val items: List<SpotlightFolderStat>,
    val oldDownloadsCount: Int,
    val oldDownloadsBytes: Long,
    val downloadApksCount: Int,
    val downloadApksBytes: Long,
)

object SenseiToolsAnalyzer {

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    suspend fun computePrimaryStorageBreakdown(
        context: Context,
        scannedUserBytes: Long,
        forceRefresh: Boolean = false,
    ): PrimaryStorageBreakdown = withContext(Dispatchers.IO) {
        val (totalBytes, freeBytes) = readPrimaryTotals(context)
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)

        // 1. Best accuracy: Shizuku dumpsys diskstats
        if (ShizukuManager.status.value.isReady) {
            val stats = ShizukuManager.fetchDiskStats(forceRefresh = forceRefresh)
            if (stats != null && (stats.appSizeBytes > 0L || stats.systemBytes > 0L)) {
                val mediaAndDownloads = stats.photosBytes + stats.videosBytes + stats.audioBytes + stats.downloadsBytes + stats.otherBytes
                val appTotals = resolveShizukuAppTotals(stats, usedBytes, mediaAndDownloads)
                val userFiles = maxOf(mediaAndDownloads, scannedUserBytes)
                    .coerceAtMost((usedBytes - appTotals.appsTotalBytes).coerceAtLeast(0L))
                val systemData = if (stats.systemBytes > 0L) {
                    maxOf(stats.systemBytes, (usedBytes - appTotals.appsTotalBytes - userFiles).coerceAtLeast(0L))
                } else {
                    (usedBytes - appTotals.appsTotalBytes - userFiles).coerceAtLeast(0L)
                }
                return@withContext PrimaryStorageBreakdown(
                    totalBytes = totalBytes,
                    freeBytes = freeBytes,
                    appsBytes = appTotals.appsTotalBytes,
                    userFilesBytes = userFiles,
                    systemDataBytes = systemData,
                    appCodeBytes = appTotals.codeBytes,
                    appDataBytes = appTotals.dataBytes,
                    appCacheBytes = appTotals.cacheBytes,
                    source = DataSourceBadge.EXACT_SHIZUKU,
                )
            }
        }

        // 2. Second best: Android StorageStatsManager (when Usage Access granted)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasUsageStatsPermission(context)) {
            val ssm = context.getSystemService(StorageStatsManager::class.java)
            if (ssm != null) {
                var code = 0L
                var data = 0L
                var cache = 0L
                val pm = context.packageManager
                val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
                val userHandle = Process.myUserHandle()
                for (app in apps) {
                    runCatching {
                        val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, app.packageName, userHandle)
                        code += s.appBytes
                        data += s.dataBytes
                        cache += s.cacheBytes
                    }
                }
                if (code > 0L || data > 0L) {
                    val appsTotal = code + data
                    val extStats = runCatching {
                        ssm.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, userHandle)
                    }.getOrNull()
                    // StorageStats.totalBytes already includes images, videos, and audio — do not double-count.
                    val userFiles = computeExternalUserBytes(extStats?.totalBytes ?: 0L, scannedUserBytes)
                        .coerceAtMost((usedBytes - appsTotal).coerceAtLeast(0L))
                    val systemData = (usedBytes - appsTotal - userFiles).coerceAtLeast(0L)
                    return@withContext PrimaryStorageBreakdown(
                        totalBytes = totalBytes,
                        freeBytes = freeBytes,
                        appsBytes = appsTotal,
                        userFilesBytes = userFiles,
                        systemDataBytes = systemData,
                        appCodeBytes = code,
                        appDataBytes = (data - cache).coerceAtLeast(0L),
                        appCacheBytes = cache,
                        source = DataSourceBadge.USAGE_STATS,
                    )
                }
            }
        }

        // 3. Zero-permission real local estimate from visible APKs + scanned user files + StatFs
        val pm = context.packageManager
        val visibleApps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        var apkBytes = 0L
        for (app in visibleApps) {
            runCatching {
                app.sourceDir?.let { apkBytes += File(it).length() }
                app.splitSourceDirs?.forEach { apkBytes += File(it).length() }
            }
        }
        val sysPartUsed = runCatching {
            val s = StatFs(Environment.getRootDirectory().absolutePath)
            (s.totalBytes - s.availableBytes).coerceAtLeast(0L)
        }.getOrDefault(0L)

        val userFiles = scannedUserBytes.coerceAtMost((usedBytes - apkBytes).coerceAtLeast(0L))
        val systemData = maxOf(sysPartUsed, (usedBytes - apkBytes - userFiles).coerceAtLeast(0L))

        PrimaryStorageBreakdown(
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            appsBytes = apkBytes,
            userFilesBytes = userFiles,
            systemDataBytes = systemData,
            appCodeBytes = apkBytes,
            appDataBytes = 0L,
            appCacheBytes = 0L,
            source = DataSourceBadge.ESTIMATED_LOCAL,
        )
    }

    private fun readPrimaryTotals(context: Context): Pair<Long, Long> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ssm = context.getSystemService(StorageStatsManager::class.java)
            if (ssm != null) {
                val res = runCatching {
                    ssm.getTotalBytes(StorageManager.UUID_DEFAULT) to ssm.getFreeBytes(StorageManager.UUID_DEFAULT)
                }.getOrNull()
                if (res != null && res.first > 0L) return res
            }
        }
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().absolutePath)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
    }

    internal data class ShizukuAppTotals(
        val appsTotalBytes: Long,
        val codeBytes: Long,
        val dataBytes: Long,
        val cacheBytes: Long,
        val cacheIncludedInData: Boolean,
    )

    internal fun isCacheIncludedInDiskStatsData(
        stats: com.example.shizuku.DiskStatsBreakdown,
        usedBytes: Long,
        mediaAndDownloadsBytes: Long,
    ): Boolean {
        if (stats.appCacheBytes <= 0L || stats.appDataBytes <= 0L) return false
        // If any individual package has 0 < data < cache, this OS build definitely excludes cache from data.
        for ((pkg, cache) in stats.packageCacheSizes) {
            val data = stats.packageDataSizes[pkg] ?: continue
            if (cache > 0L && data > 0L && data < cache) return false
        }
        if (stats.appDataBytes < stats.appCacheBytes) return false
        if (usedBytes <= 0L) return false
        val sumWithCacheAdded = stats.appSizeBytes + stats.appDataBytes + stats.appCacheBytes +
            mediaAndDownloadsBytes + stats.systemBytes
        val appsWithCacheAdded = stats.appSizeBytes + stats.appDataBytes + stats.appCacheBytes
        return sumWithCacheAdded > usedBytes || appsWithCacheAdded > usedBytes
    }

    internal fun resolveShizukuAppTotals(
        stats: com.example.shizuku.DiskStatsBreakdown,
        usedBytes: Long,
        mediaAndDownloadsBytes: Long,
    ): ShizukuAppTotals {
        val cacheIncluded = isCacheIncludedInDiskStatsData(stats, usedBytes, mediaAndDownloadsBytes)
        val effectiveData = if (cacheIncluded) {
            (stats.appDataBytes - stats.appCacheBytes).coerceAtLeast(0L)
        } else {
            stats.appDataBytes.coerceAtLeast(0L)
        }
        val rawTotal = stats.appSizeBytes.coerceAtLeast(0L) + effectiveData + stats.appCacheBytes.coerceAtLeast(0L)
        val appsTotal = if (usedBytes > 0L) rawTotal.coerceAtMost(usedBytes) else rawTotal
        return ShizukuAppTotals(
            appsTotalBytes = appsTotal,
            codeBytes = stats.appSizeBytes.coerceAtLeast(0L),
            dataBytes = effectiveData,
            cacheBytes = stats.appCacheBytes.coerceAtLeast(0L),
            cacheIncludedInData = cacheIncluded,
        )
    }

    internal fun computeExternalUserBytes(extTotalBytes: Long, scannedUserBytes: Long): Long {
        return maxOf(extTotalBytes.coerceAtLeast(0L), scannedUserBytes.coerceAtLeast(0L))
    }

    // ---------- CorpseFinder ----------

    suspend fun scanCorpses(
        context: Context,
        @Suppress("UNUSED_PARAMETER") safResult: StorageScanResult?,
    ): CorpseScanOutcome = withContext(Dispatchers.IO) {
        // Without Shizuku, Android 11+ package visibility hides non-launcher apps (keyboards, plugins, services),
        // making orphan detection unsafe. Refuse to run without a complete package list from Shizuku.
        if (!ShizukuManager.status.value.isReady) {
            return@withContext CorpseScanOutcome.Unavailable(
                "CorpseFinder requires Shizuku so all installed apps (including keyboards, plugins, and services) can be verified safely."
            )
        }

        val installed = ShizukuManager.listInstalledPackageSet()
        if (installed.isNullOrEmpty()) {
            return@withContext CorpseScanOutcome.Unavailable(
                "Could not read the complete installed-package list from Shizuku. Scan aborted to protect app data."
            )
        }

        val corpses = mutableListOf<CorpseEntry>()
        val dirs = listOf(
            "/storage/emulated/0/Android/data" to "Android/data",
            "/storage/emulated/0/Android/obb" to "Android/obb",
            "/storage/emulated/0/Android/media" to "Android/media",
        )
        for ((dirPath, label) in dirs) {
            coroutineContext.ensureActive()
            val subdirs = ShizukuManager.listSubdirectorySizes(dirPath) ?: continue
            for ((pkg, path, bytes) in subdirs) {
                coroutineContext.ensureActive()
                if (isOrphanPackageCandidate(pkg, installed)) {
                    val preview = ShizukuManager.getDirectoryPreview(path)
                    corpses.add(
                        CorpseEntry(
                            id = "shz:$path",
                            packageName = pkg,
                            path = path,
                            locationType = label,
                            sizeBytes = bytes,
                            isShizukuPath = true,
                            lastModifiedMillis = preview?.lastModifiedMillis ?: 0L,
                            largestChildren = preview?.largestFiles.orEmpty(),
                        )
                    )
                }
            }
        }
        CorpseScanOutcome.Success(corpses.sortedByDescending { it.sizeBytes })
    }

    private val NON_PACKAGE_EXTENSIONS = setOf(
        "bak", "old", "tmp", "temp", "log", "txt", "zip", "rar", "7z", "tar", "gz", "tgz",
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "mp4", "mkv", "avi", "mov",
        "mp3", "wav", "flac", "ogg", "pdf", "doc", "docx", "xls", "xlsx", "csv",
        "apk", "xapk", "apks", "obb", "db", "sqlite", "json", "xml", "bin", "dat",
        "cfg", "ini", "cache", "backup", "nomedia", "part", "download", "dir",
    )

    private val KNOWN_TWO_SEGMENT_PREFIXES = setOf(
        "com", "org", "net", "io", "app", "dev", "me", "co", "ai", "tv", "gg", "ly",
        "de", "fr", "uk", "ru", "jp", "cn", "kr", "br", "in", "au", "ca", "ch",
        "nl", "se", "it", "es", "pl", "eu", "info", "biz", "xyz", "mobi", "pro",
    )

    private val NON_PACKAGE_FOLDER_ALLOWLIST = setOf(
        "android.media",
        "android.data",
        "android.obb",
        "com.google.android.gms",
        "com.android.vending",
        "com.android.settings",
        "com.android.systemui",
        "system.ui",
        "lost.dir",
        "meta.inf",
    )

    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    internal fun isOrphanPackageCandidate(name: String, installedPackages: Set<String>): Boolean {
        if (installedPackages.isEmpty()) return false
        return looksLikePackageName(name) &&
            name !in installedPackages &&
            name.lowercase(java.util.Locale.ROOT) !in NON_PACKAGE_FOLDER_ALLOWLIST
    }

    internal fun looksLikePackageName(name: String): Boolean {
        if (!name.contains('.') || name.startsWith('.') || name.endsWith('.')) return false
        if (!PACKAGE_NAME_REGEX.matches(name)) return false
        val lower = name.lowercase(java.util.Locale.ROOT)
        if (lower in NON_PACKAGE_FOLDER_ALLOWLIST) return false
        val segments = lower.split('.')
        val lastSeg = segments.last()
        // Reject dotted folder names ending in common file/backup extensions (e.g. "backup.old", "data.tmp")
        if (lastSeg in NON_PACKAGE_EXTENSIONS) return false
        // Require either 3+ segments (e.g. "com.vendor.app") or a known reverse-DNS prefix for 2-segment names.
        return segments.size >= 3 || segments.first() in KNOWN_TWO_SEGMENT_PREFIXES
    }

    // ---------- SystemCleaner ----------

    private const val MAX_JUNK_DIRS = 2000
    private const val MAX_JUNK_FILES = 400
    private const val MAX_EMPTY_FOLDERS = 120

    suspend fun scanSystemJunk(
        safResult: StorageScanResult?,
    ): SystemJunkScanOutcome = withContext(Dispatchers.IO) {
        val items = mutableListOf<JunkItem>()
        val seenPaths = HashSet<String>()
        val shizukuReady = ShizukuManager.status.value.isReady
        val hasFullShizukuScan = safResult?.source?.treeUri?.startsWith("shizuku://") == true
        var filesCapped = false
        var dirsCapped = false
        var emptyCapped = false
        var zeroByteAdded = 0
        val maxZeroByteFiles = 120

        // Fast path: reuse already-indexed full scan or SAF tree first
        if (safResult != null) {
            val isDirectOrShizuku = safResult.source.treeUri.startsWith("shizuku://") ||
                safResult.source.treeUri.startsWith("file://")
            for (file in safResult.files) {
                val pathKey = if (isDirectOrShizuku) file.id else file.relativePath
                val type = classifyJunkType(file.name, isDir = false)
                    ?: if (isZeroByteJunkCandidate(file.name, file.sizeBytes, pathKey)) {
                        if (zeroByteAdded < maxZeroByteFiles) JunkType.ZERO_BYTE_FILE else null
                    } else {
                        null
                    }
                if (type != null && seenPaths.add(pathKey)) {
                    if (type == JunkType.ZERO_BYTE_FILE) zeroByteAdded++
                    items.add(
                        JunkItem(
                            id = if (hasFullShizukuScan) "shz:${file.id}" else "saf:${file.id}",
                            name = file.name,
                            path = if (isDirectOrShizuku) file.id else file.relativePath,
                            sizeBytes = file.sizeBytes,
                            type = type,
                            isShizukuPath = hasFullShizukuScan,
                            safUriString = if (hasFullShizukuScan) null else file.uriString,
                        )
                    )
                }
            }
            for (folder in safResult.folders.values) {
                if (folder.id == safResult.rootFolderId) continue
                val pathKey = if (isDirectOrShizuku) folder.id else folder.relativePath
                if (pathKey.contains("/Android/data") || pathKey.contains("/Android/obb")) continue
                val isEmpty = folder.isReadable && folder.recursiveFileCount == 0 && folder.directFolderCount == 0
                val isThumb = folder.name.equals(".thumbnails", ignoreCase = true)
                val isLost = folder.name.equals("LOST.DIR", ignoreCase = true)
                val type = when {
                    isThumb -> JunkType.THUMBNAIL_CACHE
                    isLost -> JunkType.LOST_DIR
                    isEmpty -> JunkType.EMPTY_FOLDER
                    else -> null
                }
                if (type != null && seenPaths.add(pathKey)) {
                    items.add(
                        JunkItem(
                            id = if (hasFullShizukuScan) "shz:${folder.id}" else "saf:${folder.id}",
                            name = folder.name,
                            path = if (isDirectOrShizuku) folder.id else folder.relativePath,
                            sizeBytes = folder.totalBytes,
                            type = type,
                            isShizukuPath = hasFullShizukuScan,
                            isDirectory = true,
                            safUriString = if (hasFullShizukuScan) null else folder.uriString,
                        )
                    )
                }
            }
        }

        // If Shizuku is connected and we don't already have a full Shizuku scan,
        // traverse via Shizuku's native chunked scanner (no toybox `find -printf` / `-empty` issues).
        // Continue tracking nonEmptyDirs/unreadableDirs even past MAX_JUNK_FILES so empty-folder detection remains accurate.
        if (shizukuReady && !hasFullShizukuScan) {
            var fileJunkCount = 0
            val dirSet = LinkedHashSet<String>()
            val nonEmptyDirs = HashSet<String>()
            val unreadableDirs = HashSet<String>()
            var resolvedRoot = "/storage/emulated/0"
            var rootResolved = false
            ShizukuManager.scanDirectoryChunked("/storage/emulated/0") { chunk ->
                chunk.lineSequence().forEach { line ->
                    coroutineContext.ensureActive()
                    val parts = com.example.shizuku.ShizukuWireCodec.decodeRecord(line, 4) ?: return@forEach
                    val kind = parts[0]
                    val size = parts[1].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    val path = parts[3].trimEnd('/')
                    if (path.isBlank()) return@forEach
                    if (!rootResolved && (kind == "D" || kind == "U")) {
                        resolvedRoot = path
                        rootResolved = true
                    }
                    if (path.contains("/Android/data") || path.contains("/Android/obb")) return@forEach

                    val parent = path.substringBeforeLast('/')
                    if (path != resolvedRoot && parent.isNotBlank()) {
                        nonEmptyDirs.add(parent)
                    }

                    if (kind == "U") {
                        unreadableDirs.add(path)
                    } else if (kind == "D") {
                        if (path != resolvedRoot) {
                            if (dirSet.size < MAX_JUNK_DIRS) {
                                dirSet.add(path)
                            } else {
                                dirsCapped = true
                            }
                        }
                    } else if (kind == "F") {
                        val name = path.substringAfterLast('/')
                        val type = classifyJunkType(name, isDir = false)
                            ?: if (isZeroByteJunkCandidate(name, size, path) && zeroByteAdded < maxZeroByteFiles) {
                                JunkType.ZERO_BYTE_FILE
                            } else {
                                null
                            }
                        if (type != null) {
                            if (type == JunkType.ZERO_BYTE_FILE) {
                                if (seenPaths.add(path)) {
                                    zeroByteAdded++
                                    items.add(
                                        JunkItem(
                                            id = "shz:$path",
                                            name = name,
                                            path = path,
                                            sizeBytes = size,
                                            type = type,
                                            isShizukuPath = true,
                                        )
                                    )
                                }
                            } else if (fileJunkCount < MAX_JUNK_FILES) {
                                if (seenPaths.add(path)) {
                                    fileJunkCount++
                                    items.add(
                                        JunkItem(
                                            id = "shz:$path",
                                            name = name,
                                            path = path,
                                            sizeBytes = size,
                                            type = type,
                                            isShizukuPath = true,
                                        )
                                    )
                                }
                            } else {
                                filesCapped = true
                            }
                        }
                    }
                }
                true
            }

            var emptyAdded = 0
            for (dir in dirSet) {
                if (
                    dir !in unreadableDirs &&
                    dir !in nonEmptyDirs &&
                    !dir.contains("/Android/")
                ) {
                    if (emptyAdded < MAX_EMPTY_FOLDERS) {
                        if (seenPaths.add(dir)) {
                            emptyAdded++
                            items.add(
                                JunkItem(
                                    id = "shz:$dir",
                                    name = dir.substringAfterLast('/'),
                                    path = dir,
                                    sizeBytes = 0L,
                                    type = JunkType.EMPTY_FOLDER,
                                    isShizukuPath = true,
                                    isDirectory = true,
                                )
                            )
                        }
                    } else {
                        emptyCapped = true
                    }
                }
            }

            // Check .thumbnails and LOST.DIR sizes via native Shizuku traversal
            val specialDirs = listOf(
                "$resolvedRoot/DCIM/.thumbnails" to JunkType.THUMBNAIL_CACHE,
                "$resolvedRoot/Pictures/.thumbnails" to JunkType.THUMBNAIL_CACHE,
                "$resolvedRoot/LOST.DIR" to JunkType.LOST_DIR,
            )
            for ((dir, type) in specialDirs) {
                if (!seenPaths.add(dir)) continue
                val bytes = ShizukuManager.getDirectorySizeBytes(dir)
                if (bytes > 0L) {
                    items.add(
                        JunkItem(
                            id = "shz:$dir",
                            name = dir.substringAfterLast('/'),
                            path = dir,
                            sizeBytes = bytes,
                            type = type,
                            isShizukuPath = true,
                            isDirectory = true,
                        )
                    )
                }
            }
        }

        val sorted = items.sortedWith(compareByDescending<JunkItem> { it.sizeBytes }.thenBy { it.name })
        val capParts = buildList {
            if (filesCapped) add("first $MAX_JUNK_FILES junk files")
            if (dirsCapped) add("first $MAX_JUNK_DIRS folders checked")
            if (emptyCapped) add("first $MAX_EMPTY_FOLDERS empty folders")
        }
        SystemJunkScanOutcome(
            items = sorted,
            wasCapped = capParts.isNotEmpty(),
            capReason = capParts.takeIf { it.isNotEmpty() }?.joinToString(", "),
        )
    }

    internal fun classifyJunkType(name: String, isDir: Boolean): JunkType? {
        if (isDir) return null
        val ext = FormatUtils.fileExtension(name)
        return when (ext) {
            "tmp", "temp", "part", "crdownload" -> JunkType.TEMP_FILE
            "log" -> JunkType.LOG_FILE
            "bak", "old", "chk" -> JunkType.BACKUP_FILE
            "apk", "xapk", "apks" -> JunkType.LEFTOVER_APK
            else -> null
        }
    }

    internal fun isZeroByteJunkCandidate(name: String, sizeBytes: Long, path: String): Boolean {
        if (sizeBytes != 0L) return false
        if (name.startsWith('.')) return false // preserve .nomedia and hidden marker files
        if (path.contains("/Android/", ignoreCase = true)) return false
        return true
    }

    /**
     * Potentially user-valuable items (.apk/.xapk/.apks installers, .bak/.old/.chk backups,
     * and zero-byte marker candidates) default to UNCHECKED so users must opt in before deleting.
     */
    internal fun isDefaultSelectedJunk(type: JunkType): Boolean {
        return type != JunkType.LEFTOVER_APK &&
            type != JunkType.BACKUP_FILE &&
            type != JunkType.ZERO_BYTE_FILE
    }

    // ---------- AppCleaner ----------

    internal fun filterInstalledCandidates(
        candidates: Collection<String>,
        installedSet: Set<String>?,
        isVisibleFallback: (String) -> Boolean,
    ): Set<String> {
        val filtered = LinkedHashSet<String>(candidates.size)
        for (pkg in candidates) {
            val keep = if (installedSet != null) {
                pkg in installedSet
            } else {
                isVisibleFallback(pkg)
            }
            if (keep) filtered.add(pkg)
        }
        return filtered
    }

    suspend fun scanAppCaches(
        context: Context,
        forceRefresh: Boolean = false,
    ): List<AppCacheItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val results = mutableListOf<AppCacheItem>()

        if (ShizukuManager.status.value.isReady) {
            val stats = ShizukuManager.fetchDiskStats(forceRefresh = forceRefresh)
            val cacheMap = stats?.packageCacheSizes.orEmpty()
            val extCacheMap = ShizukuManager.listExternalCacheSizes().orEmpty()
            val installedSet = ShizukuManager.listInstalledPackageSet()

            val allPkgs = filterInstalledCandidates(
                candidates = cacheMap.keys + extCacheMap.keys,
                installedSet = installedSet,
                isVisibleFallback = { pkg -> runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess },
            )
            for (pkg in allPkgs) {
                val totalCache = cacheMap[pkg] ?: 0L
                val extCache = extCacheMap[pkg] ?: 0L
                if (totalCache <= 0L && extCache <= 0L) continue
                val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                val label = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: pkg
                val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                results.add(
                    AppCacheItem(
                        packageName = pkg,
                        appLabel = label,
                        cacheBytes = maxOf(totalCache, extCache),
                        externalCacheBytes = extCache,
                        isSystemApp = isSystem,
                    )
                )
            }
            return@withContext results.sortedByDescending { it.cacheBytes }
        }

        // UsageStatsManager fallback (without Shizuku)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasUsageStatsPermission(context)) {
            val ssm = context.getSystemService(StorageStatsManager::class.java) ?: return@withContext emptyList()
            val userHandle = Process.myUserHandle()
            val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
            for (app in apps) {
                val cache = runCatching {
                    ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, app.packageName, userHandle).cacheBytes
                }.getOrDefault(0L)
                if (cache > 0L) {
                    val label = runCatching { pm.getApplicationLabel(app).toString() }.getOrDefault(app.packageName)
                    val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    results.add(
                        AppCacheItem(
                            packageName = app.packageName,
                            appLabel = label,
                            cacheBytes = cache,
                            externalCacheBytes = 0L,
                            isSystemApp = isSystem,
                        )
                    )
                }
            }
            return@withContext results.sortedByDescending { it.cacheBytes }
        }

        emptyList()
    }

    // ---------- Deduplicator (Fast 3-pass size -> partial hash -> full SHA-256) ----------

    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f',
    )

    internal fun bytesToHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }

    internal const val PARTIAL_HASH_BYTES = 65_536
    private const val PARTIAL_HALF_BYTES = 32_768
    private const val FULL_HASH_BUFFER_BYTES = 131_072 // 128 KB

    @OptIn(ExperimentalCoroutinesApi::class)
    private val hashDispatcher = Dispatchers.IO.limitedParallelism(2)

    suspend fun findDuplicates(
        context: Context,
        safResult: StorageScanResult?,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> },
    ): DuplicateScanOutcome = withContext(Dispatchers.IO) {
        if (safResult == null || safResult.files.isEmpty()) return@withContext DuplicateScanOutcome(emptyList())

        // Pass 1: group by exact size (skips 0-byte and unique-size files instantly)
        val sizeGroups = safResult.files
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .filterValues { it.size >= 2 }

        if (sizeGroups.isEmpty()) return@withContext DuplicateScanOutcome(emptyList())

        val totalCandidates = sizeGroups.values.sumOf { it.size }
        val processedCounter = java.util.concurrent.atomic.AtomicInteger(0)
        onProgress(0, totalCandidates)

        val resolver = context.contentResolver
        val finalGroups = mutableListOf<DuplicateGroup>()
        val skippedIds = java.util.Collections.synchronizedSet(HashSet<String>())
        val skippedShizukuIds = java.util.Collections.synchronizedSet(HashSet<String>())

        // Reuse one SHA-256 digest + 128 KB buffer per worker thread without contention.
        val threadDigest = ThreadLocal.withInitial { MessageDigest.getInstance("SHA-256") }
        val threadBuffer = ThreadLocal.withInitial { ByteArray(FULL_HASH_BUFFER_BYTES) }

        suspend fun hashCandidatesParallel(
            candidates: List<FileEntry>,
            hashFn: (FileEntry, MessageDigest, ByteArray, () -> Unit) -> String?,
            trackProgress: Boolean,
        ): Map<String?, List<FileEntry>> = coroutineScope {
            val ctx = coroutineContext
            val checkCancel: () -> Unit = { ctx.ensureActive() }
            candidates.map { file ->
                async(hashDispatcher) {
                    val digest = threadDigest.get()!!
                    val buf = threadBuffer.get()!!
                    val hash = hashFn(file, digest, buf, checkCancel)
                    if (trackProgress) {
                        val done = processedCounter.incrementAndGet()
                        if (done % 8 == 0 || done == totalCandidates) {
                            onProgress(done, totalCandidates)
                        }
                    }
                    file to hash
                }
            }.awaitAll().groupBy({ it.second }, { it.first })
        }

        for ((size, candidates) in sizeGroups) {
            coroutineContext.ensureActive()
            // Pass 2: fast head+tail (32 KB + 32 KB) fingerprint for >64 KB file:// entries;
            // full read once for <=64 KB entries (reused directly in pass 3).
            val partialGroups = hashCandidatesParallel(
                candidates = candidates,
                trackProgress = true,
                hashFn = { file, digest, buf, checkCancel ->
                    val isShizukuUri = file.uriString.startsWith("shizuku://")
                    val hash = if (isShizukuUri) {
                        null
                    } else if (size > PARTIAL_HASH_BYTES.toLong()) {
                        hashHeadAndTail(
                            resolver = resolver,
                            uriString = file.uriString,
                            fileSize = size,
                            digest = digest,
                            buf = buf,
                            onCheckCancelled = checkCancel,
                        )
                    } else {
                        hashStreamPrefix(
                            resolver = resolver,
                            uriString = file.uriString,
                            limitBytes = PARTIAL_HASH_BYTES,
                            digest = digest,
                            buf = buf,
                            onCheckCancelled = checkCancel,
                        )
                    }
                    if (hash == null) {
                        skippedIds.add(file.id)
                        if (isShizukuUri) skippedShizukuIds.add(file.id)
                    }
                    hash
                },
            ).filterKeys { it != null }.filterValues { it.size >= 2 }

            // Pass 3: full SHA-256 (128 KB buffer) only for files >64 KB matching size + head/tail
            for ((partialHash, partialMatches) in partialGroups) {
                coroutineContext.ensureActive()
                if (partialHash == null) continue
                if (size <= PARTIAL_HASH_BYTES.toLong()) {
                    finalGroups.add(DuplicateGroup(hashKey = partialHash, sizeBytes = size, files = partialMatches))
                } else {
                    val fullGroups = hashCandidatesParallel(
                        candidates = partialMatches,
                        trackProgress = false,
                        hashFn = { file, digest, buf, checkCancel ->
                            val hash = hashStreamPrefix(
                                resolver = resolver,
                                uriString = file.uriString,
                                limitBytes = -1,
                                digest = digest,
                                buf = buf,
                                onCheckCancelled = checkCancel,
                            )
                            if (hash == null) skippedIds.add(file.id)
                            hash
                        },
                    ).filterKeys { it != null }.filterValues { it.size >= 2 }

                    for ((hash, dupes) in fullGroups) {
                        if (hash != null) {
                            finalGroups.add(DuplicateGroup(hashKey = hash, sizeBytes = size, files = dupes))
                        }
                    }
                }
            }
        }

        DuplicateScanOutcome(
            groups = finalGroups.sortedByDescending { it.wastedBytes },
            skippedCount = skippedIds.size,
            skippedShizukuCount = skippedShizukuIds.size,
        )
    }

    /**
     * Reads first 32 KB + last 32 KB for local `file://` files to quickly eliminate same-header
     * videos/downloads before full SHA-256. Falls back to first 64 KB for non-seekable SAF streams.
     */
    private fun hashHeadAndTail(
        resolver: android.content.ContentResolver,
        uriString: String,
        fileSize: Long,
        digest: MessageDigest,
        buf: ByteArray,
        onCheckCancelled: () -> Unit,
    ): String? {
        val parsed = Uri.parse(uriString)
        if (parsed.scheme == "file") {
            val path = parsed.path ?: return null
            return try {
                digest.reset()
                RandomAccessFile(path, "r").use { raf ->
                    // Head 32 KB
                    var rem = PARTIAL_HALF_BYTES
                    while (rem > 0) {
                        onCheckCancelled()
                        val read = raf.read(buf, 0, minOf(buf.size, rem))
                        if (read <= 0) break
                        digest.update(buf, 0, read)
                        rem -= read
                    }
                    // Tail 32 KB
                    val tailStart = (fileSize - PARTIAL_HALF_BYTES).coerceAtLeast(PARTIAL_HALF_BYTES.toLong())
                    raf.seek(tailStart)
                    rem = PARTIAL_HALF_BYTES
                    while (rem > 0) {
                        onCheckCancelled()
                        val read = raf.read(buf, 0, minOf(buf.size, rem))
                        if (read <= 0) break
                        digest.update(buf, 0, read)
                        rem -= read
                    }
                }
                bytesToHex(digest.digest())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
        return hashStreamPrefix(resolver, uriString, PARTIAL_HASH_BYTES, digest, buf, onCheckCancelled)
    }

    private fun hashStreamPrefix(
        resolver: android.content.ContentResolver,
        uriString: String,
        limitBytes: Int,
        digest: MessageDigest,
        buf: ByteArray,
        onCheckCancelled: () -> Unit,
    ): String? {
        return try {
            digest.reset()
            val parsed = Uri.parse(uriString)
            val stream: InputStream? = if (parsed.scheme == "file") {
                parsed.path?.let { java.io.FileInputStream(it) }
            } else {
                resolver.openInputStream(parsed)
            }
            stream?.use { input: InputStream ->
                var remaining = if (limitBytes > 0) limitBytes else Int.MAX_VALUE
                while (remaining > 0) {
                    onCheckCancelled()
                    val toRead = minOf(buf.size, remaining)
                    val read = input.read(buf, 0, toRead)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                    if (limitBytes > 0) remaining -= read
                }
            } ?: return null
            bytesToHex(digest.digest())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    // ---------- Media & App Spotlight ----------

    internal fun computeMediaSpotlight(
        result: StorageScanResult,
        nowMillis: Long = System.currentTimeMillis(),
    ): MediaSpotlightSummary? {
        if (result.files.isEmpty()) return null
        val ninetyDaysMs = 90L * 24L * 60L * 60L * 1000L
        var downloadBytes = 0L
        var downloadCount = 0
        var oldDownloadBytes = 0L
        var oldDownloadCount = 0
        var apkBytes = 0L
        var apkCount = 0
        var dcimBytes = 0L
        var dcimCount = 0
        val mediaAppBytes = HashMap<String, Long>()
        val mediaAppCounts = HashMap<String, Int>()
        val mediaFolderIds = HashMap<String, String>()

        fun findFolderIdByRelPath(targetRel: String): String? {
            return result.folders.values.firstOrNull {
                it.relativePath.equals(targetRel, ignoreCase = true)
            }?.id
        }

        for (file in result.files) {
            val rel = file.relativePath
            when {
                rel.startsWith("Download/", ignoreCase = true) -> {
                    downloadBytes += file.sizeBytes
                    downloadCount++
                    if (file.lastModified > 0L && nowMillis - file.lastModified > ninetyDaysMs) {
                        oldDownloadBytes += file.sizeBytes
                        oldDownloadCount++
                    }
                    val ext = FormatUtils.fileExtension(file.name)
                    if (ext == "apk" || ext == "xapk" || ext == "apks") {
                        apkBytes += file.sizeBytes
                        apkCount++
                    }
                }
                rel.startsWith("DCIM/", ignoreCase = true) -> {
                    dcimBytes += file.sizeBytes
                    dcimCount++
                }
                rel.startsWith("Android/media/", ignoreCase = true) -> {
                    val rest = rel.substring("Android/media/".length)
                    val pkg = rest.substringBefore('/', "")
                    if (pkg.isNotEmpty()) {
                        mediaAppBytes[pkg] = (mediaAppBytes[pkg] ?: 0L) + file.sizeBytes
                        mediaAppCounts[pkg] = (mediaAppCounts[pkg] ?: 0) + 1
                        if (!mediaFolderIds.containsKey(pkg)) {
                            mediaFolderIds[pkg] = "Android/media/$pkg"
                        }
                    }
                }
            }
        }

        val items = mutableListOf<SpotlightFolderStat>()
        if (downloadCount > 0) {
            val detail = buildList {
                if (oldDownloadCount > 0) add("$oldDownloadCount older than 90d (${FormatUtils.formatBytes(oldDownloadBytes)})")
                if (apkCount > 0) add("$apkCount APK${if (apkCount == 1) "" else "s"} (${FormatUtils.formatBytes(apkBytes)})")
            }.takeIf { it.isNotEmpty() }?.joinToString(" · ")
            items.add(
                SpotlightFolderStat(
                    label = "Downloads",
                    folderPath = "Download",
                    folderId = findFolderIdByRelPath("Download"),
                    totalBytes = downloadBytes,
                    fileCount = downloadCount,
                    detailText = detail,
                )
            )
        }
        if (dcimCount > 0) {
            items.add(
                SpotlightFolderStat(
                    label = "Camera (DCIM)",
                    folderPath = "DCIM",
                    folderId = findFolderIdByRelPath("DCIM"),
                    totalBytes = dcimBytes,
                    fileCount = dcimCount,
                )
            )
        }
        val topMedia = mediaAppBytes.entries.sortedByDescending { it.value }.take(3)
        for ((pkg, bytes) in topMedia) {
            val relPath = mediaFolderIds[pkg] ?: "Android/media/$pkg"
            val friendly = when {
                pkg.contains("whatsapp", ignoreCase = true) -> "WhatsApp Media"
                pkg.contains("telegram", ignoreCase = true) -> "Telegram Media"
                pkg.contains("instagram", ignoreCase = true) -> "Instagram Media"
                else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() } + " Media"
            }
            items.add(
                SpotlightFolderStat(
                    label = friendly,
                    folderPath = relPath,
                    folderId = findFolderIdByRelPath(relPath),
                    totalBytes = bytes,
                    fileCount = mediaAppCounts[pkg] ?: 0,
                    detailText = pkg,
                )
            )
        }
        if (items.isEmpty()) return null
        return MediaSpotlightSummary(
            items = items.sortedByDescending { it.totalBytes },
            oldDownloadsCount = oldDownloadCount,
            oldDownloadsBytes = oldDownloadBytes,
            downloadApksCount = apkCount,
            downloadApksBytes = apkBytes,
        )
    }

    // ---------- AppControl ----------

    suspend fun loadInstalledApps(
        context: Context,
        forceRefresh: Boolean = false,
    ): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val visibleApps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        val visibleByPkg = visibleApps.associateBy { it.packageName }

        val diskStats = if (ShizukuManager.status.value.isReady) {
            ShizukuManager.fetchDiskStats(forceRefresh = forceRefresh)
        } else {
            null
        }
        val cacheIncludedInData = if (diskStats != null) {
            val mediaAndDownloads = diskStats.photosBytes + diskStats.videosBytes + diskStats.audioBytes +
                diskStats.downloadsBytes + diskStats.otherBytes
            val (totalBytes, freeBytes) = readPrimaryTotals(context)
            isCacheIncludedInDiskStatsData(diskStats, (totalBytes - freeBytes).coerceAtLeast(0L), mediaAndDownloads)
        } else {
            false
        }

        val installedSet = if (diskStats != null) {
            ShizukuManager.listInstalledPackageSet()
        } else {
            null
        }
        val allPackages = LinkedHashSet<String>(visibleByPkg.size + (diskStats?.packageNames?.size ?: 0))
        allPackages.addAll(visibleByPkg.keys)
        diskStats?.packageNames?.let { diskPkgs ->
            allPackages.addAll(
                filterInstalledCandidates(
                    candidates = diskPkgs,
                    installedSet = installedSet,
                    isVisibleFallback = { pkg -> pkg in visibleByPkg },
                )
            )
        }

        val canUseUsageStats = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasUsageStatsPermission(context)
        val ssm = if (canUseUsageStats) context.getSystemService(StorageStatsManager::class.java) else null
        val userHandle = Process.myUserHandle()

        val result = ArrayList<InstalledAppInfo>(allPackages.size)
        for (pkg in allPackages) {
            coroutineContext.ensureActive()
            val app = visibleByPkg[pkg] ?: runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
            val label = app?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: pkg
            val pkgInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
            val version = pkgInfo?.versionName ?: "—"
            val updated = pkgInfo?.lastUpdateTime ?: 0L
            val isSystem = app != null && (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val launchable = pm.getLaunchIntentForPackage(pkg) != null

            var code = diskStats?.packageAppSizes?.get(pkg) ?: 0L
            val rawData = diskStats?.packageDataSizes?.get(pkg) ?: 0L
            var cache = diskStats?.packageCacheSizes?.get(pkg) ?: 0L
            var data = if (cacheIncludedInData) (rawData - cache).coerceAtLeast(0L) else rawData

            if (code == 0L && data == 0L && ssm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, userHandle)
                    code = s.appBytes
                    data = (s.dataBytes - s.cacheBytes).coerceAtLeast(0L)
                    cache = s.cacheBytes
                }
            }
            if (code == 0L && app != null) {
                runCatching {
                    app.sourceDir?.let { code += File(it).length() }
                    app.splitSourceDirs?.forEach { code += File(it).length() }
                }
            }

            result.add(
                InstalledAppInfo(
                    packageName = pkg,
                    appLabel = label,
                    versionName = version,
                    isSystemApp = isSystem,
                    isLaunchable = launchable,
                    codeBytes = code,
                    dataBytes = data,
                    cacheBytes = cache,
                    lastUpdatedMillis = updated,
                )
            )
        }

        result.sortedByDescending { it.totalBytes }
    }
}
