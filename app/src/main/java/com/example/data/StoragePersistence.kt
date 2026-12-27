package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

data class ScanDelta(
    val previousScannedAtMillis: Long,
    val bytesDelta: Long,
    val filesDelta: Int,
)

data class StorageHistoryApp(
    val packageName: String,
    val label: String,
    val bytes: Long,
)

data class StorageHistoryEntry(
    val timestampMillis: Long,
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val appsBytes: Long,
    val userFilesBytes: Long,
    val systemDataBytes: Long,
    val categoryBytes: Map<FileCategory, Long> = emptyMap(),
    val topApps: List<StorageHistoryApp> = emptyList(),
)

data class GrowthSummary(
    val periodDays: Int,
    val baselineTimestampMillis: Long,
    val totalUsedDeltaBytes: Long,
    val appsDeltaBytes: Long,
    val userFilesDeltaBytes: Long,
    val systemDeltaBytes: Long,
    val categoryDeltas: Map<FileCategory, Long>,
    val topAppDeltas: List<Pair<StorageHistoryApp, Long>>,
)

object StoragePersistence {

    private const val SNAPSHOT_DIR = "scan_snapshots"
    private const val SNAPSHOT_MAGIC = 0x534E5331 // "SNS1"
    private const val SNAPSHOT_VERSION = 2
    private const val LAST_ACTIVE_FILE = "last_active_uri.txt"
    private const val HISTORY_FILE = "storage_history.json"
    private const val MAX_HISTORY_ENTRIES = 120
    private const val HISTORY_RETENTION_MS = 90L * 24L * 60L * 60L * 1000L
    private const val MIN_HISTORY_INTERVAL_MS = 6L * 60L * 60L * 1000L // record at most every 6h unless bytes shift sharply

    private fun snapshotFile(context: Context, treeUri: String): File {
        val dir = File(context.filesDir, SNAPSHOT_DIR).apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(treeUri.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.bin")
    }

    suspend fun saveSnapshot(context: Context, result: StorageScanResult) = withContext(Dispatchers.IO) {
        runCatching {
            val target = snapshotFile(context, result.source.treeUri)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmp), 32_768)).use { out ->
                out.writeInt(SNAPSHOT_MAGIC)
                out.writeInt(SNAPSHOT_VERSION)
                // Source
                out.writeUTF(result.source.treeUri)
                out.writeUTF(result.source.displayName)
                out.writeBoolean(result.source.isExternalVolume)
                out.writeLong(result.source.lastScannedAt)
                out.writeLong(result.source.lastTotalBytes)
                out.writeInt(result.source.lastFileCount)
                // Metadata
                out.writeUTF(result.rootFolderId)
                out.writeLong(result.scannedAtMillis)
                out.writeInt(result.skippedCount)
                // Files (already sorted by SIZE_DESC)
                out.writeInt(result.files.size)
                for (f in result.files) {
                    out.writeUTF(f.id)
                    out.writeUTF(f.documentId)
                    out.writeUTF(f.uriString)
                    out.writeUTF(f.name)
                    out.writeUTF(f.mimeType)
                    out.writeLong(f.sizeBytes)
                    out.writeLong(f.lastModified)
                    out.writeByte(f.category.ordinal)
                    out.writeUTF(f.parentFolderId)
                    out.writeUTF(f.relativePath)
                    out.writeBoolean(f.canDelete)
                }
                // Folders
                out.writeInt(result.folders.size)
                for (folder in result.folders.values) {
                    out.writeUTF(folder.id)
                    out.writeUTF(folder.documentId)
                    out.writeUTF(folder.uriString)
                    out.writeUTF(folder.name)
                    out.writeUTF(folder.relativePath)
                    out.writeBoolean(folder.parentId != null)
                    if (folder.parentId != null) out.writeUTF(folder.parentId)
                    out.writeInt(folder.depth)
                    out.writeLong(folder.totalBytes)
                    out.writeInt(folder.directFileCount)
                    out.writeInt(folder.recursiveFileCount)
                    out.writeInt(folder.directFolderCount)
                    out.writeInt(folder.recursiveFolderCount)
                    out.writeBoolean(folder.isReadable)
                    out.writeInt(folder.categoryBytes.size)
                    for ((cat, bytes) in folder.categoryBytes) {
                        out.writeByte(cat.ordinal)
                        out.writeLong(bytes)
                    }
                }
            }
            if (target.exists()) target.delete()
            tmp.renameTo(target)
            File(context.filesDir, "$SNAPSHOT_DIR/$LAST_ACTIVE_FILE").writeText(result.source.treeUri)
        }
    }

    suspend fun loadLastSnapshot(context: Context): StorageScanResult? = withContext(Dispatchers.IO) {
        val marker = File(context.filesDir, "$SNAPSHOT_DIR/$LAST_ACTIVE_FILE")
        if (!marker.exists()) return@withContext null
        val uri = runCatching { marker.readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        loadSnapshot(context, uri)
    }

    suspend fun loadSnapshot(context: Context, treeUri: String): StorageScanResult? = withContext(Dispatchers.IO) {
        val file = snapshotFile(context, treeUri)
        if (!file.exists() || file.length() <= 8L) return@withContext null
        runCatching {
            val categories = FileCategory.entries
            DataInputStream(BufferedInputStream(FileInputStream(file), 32_768)).use { input ->
                if (input.readInt() != SNAPSHOT_MAGIC) return@runCatching null
                if (input.readInt() != SNAPSHOT_VERSION) return@runCatching null

                val source = ScannedSource(
                    treeUri = input.readUTF(),
                    displayName = input.readUTF(),
                    isExternalVolume = input.readBoolean(),
                    lastScannedAt = input.readLong(),
                    lastTotalBytes = input.readLong(),
                    lastFileCount = input.readInt(),
                )
                val rootFolderId = input.readUTF()
                val scannedAtMillis = input.readLong()
                val skippedCount = input.readInt()

                val fileCount = input.readInt().coerceAtLeast(0)
                val files = ArrayList<FileEntry>(fileCount)
                repeat(fileCount) {
                    val id = input.readUTF()
                    val docId = input.readUTF()
                    val uriStr = input.readUTF()
                    val name = input.readUTF()
                    val mime = input.readUTF()
                    val size = input.readLong()
                    val mod = input.readLong()
                    val catIdx = input.readByte().toInt().coerceIn(0, categories.lastIndex)
                    val parentId = input.readUTF()
                    val relPath = input.readUTF()
                    val canDel = input.readBoolean()
                    files.add(
                        FileEntry(
                            id = id,
                            documentId = docId,
                            uriString = uriStr,
                            name = name,
                            mimeType = mime,
                            sizeBytes = size,
                            lastModified = mod,
                            category = categories[catIdx],
                            parentFolderId = parentId,
                            relativePath = relPath,
                            canDelete = canDel,
                        )
                    )
                }

                val folderCount = input.readInt().coerceAtLeast(0)
                val folders = LinkedHashMap<String, FolderNode>(folderCount)
                repeat(folderCount) {
                    val id = input.readUTF()
                    val docId = input.readUTF()
                    val uriStr = input.readUTF()
                    val name = input.readUTF()
                    val relPath = input.readUTF()
                    val hasParent = input.readBoolean()
                    val parentId = if (hasParent) input.readUTF() else null
                    val depth = input.readInt()
                    val totalBytes = input.readLong()
                    val directFiles = input.readInt()
                    val recFiles = input.readInt()
                    val directFolders = input.readInt()
                    val recFolders = input.readInt()
                    val isReadable = input.readBoolean()
                    val catMapCount = input.readInt().coerceAtLeast(0)
                    val catMap = HashMap<FileCategory, Long>(catMapCount)
                    repeat(catMapCount) {
                        val cIdx = input.readByte().toInt().coerceIn(0, categories.lastIndex)
                        catMap[categories[cIdx]] = input.readLong()
                    }
                    folders[id] = FolderNode(
                        id = id,
                        documentId = docId,
                        uriString = uriStr,
                        name = name,
                        relativePath = relPath,
                        parentId = parentId,
                        depth = depth,
                        totalBytes = totalBytes,
                        directFileCount = directFiles,
                        recursiveFileCount = recFiles,
                        directFolderCount = directFolders,
                        recursiveFolderCount = recFolders,
                        categoryBytes = catMap,
                        childFolderIds = emptyList(),
                        childFileIds = emptyList(),
                        isReadable = isReadable,
                    )
                }

                // Rebuild child ID lists from parent pointers instead of storing duplicate IDs on disk.
                val childFoldersByParent = HashMap<String, MutableList<String>>(folders.size)
                for (folder in folders.values) {
                    val pid = folder.parentId ?: continue
                    childFoldersByParent.getOrPut(pid) { ArrayList() }.add(folder.id)
                }
                val childFilesByParent = HashMap<String, MutableList<String>>(folders.size)
                for (entry in files) {
                    childFilesByParent.getOrPut(entry.parentFolderId) { ArrayList() }.add(entry.id)
                }
                val rebuiltFolders = LinkedHashMap<String, FolderNode>(folders.size)
                for ((id, node) in folders) {
                    val childFolders = childFoldersByParent[id]?.apply {
                        sortByDescending { folders[it]?.totalBytes ?: 0L }
                    } ?: emptyList()
                    val childFiles = childFilesByParent[id] ?: emptyList()
                    rebuiltFolders[id] = node.copy(
                        childFolderIds = childFolders,
                        childFileIds = childFiles,
                    )
                }

                StorageScanner.buildScanResult(
                    source = source,
                    rootFolderId = rootFolderId,
                    folders = rebuiltFolders,
                    files = files,
                    scannedAtMillis = scannedAtMillis,
                    skippedCount = skippedCount,
                    alreadySortedBySizeDesc = true,
                )
            }
        }.getOrNull()
    }

    suspend fun deleteSnapshot(context: Context, treeUri: String) = withContext(Dispatchers.IO) {
        runCatching {
            val file = snapshotFile(context, treeUri)
            if (file.exists()) file.delete()
            val marker = File(context.filesDir, "$SNAPSHOT_DIR/$LAST_ACTIVE_FILE")
            if (marker.exists() && marker.readText().trim() == treeUri) {
                marker.delete()
            }
        }
    }

    // ---------- Storage Growth History ----------

    suspend fun loadHistory(context: Context): List<StorageHistoryEntry> = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, HISTORY_FILE)
        if (!file.exists()) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(file.readText())
            val categories = FileCategory.entries
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val catObj = o.optJSONObject("categories")
                    val catMap = HashMap<FileCategory, Long>()
                    if (catObj != null) {
                        for (cat in categories) {
                            if (catObj.has(cat.name)) {
                                catMap[cat] = catObj.optLong(cat.name, 0L)
                            }
                        }
                    }
                    val appsArr = o.optJSONArray("topApps")
                    val apps = buildList {
                        if (appsArr != null) {
                            for (j in 0 until appsArr.length()) {
                                val ao = appsArr.getJSONObject(j)
                                add(
                                    StorageHistoryApp(
                                        packageName = ao.optString("pkg"),
                                        label = ao.optString("label"),
                                        bytes = ao.optLong("bytes", 0L),
                                    )
                                )
                            }
                        }
                    }
                    add(
                        StorageHistoryEntry(
                            timestampMillis = o.optLong("ts", 0L),
                            totalBytes = o.optLong("total", 0L),
                            usedBytes = o.optLong("used", 0L),
                            freeBytes = o.optLong("free", 0L),
                            appsBytes = o.optLong("apps", 0L),
                            userFilesBytes = o.optLong("user", 0L),
                            systemDataBytes = o.optLong("system", 0L),
                            categoryBytes = catMap,
                            topApps = apps,
                        )
                    )
                }
            }.sortedBy { it.timestampMillis }
        }.getOrDefault(emptyList())
    }

    suspend fun recordHistoryPoint(
        context: Context,
        breakdown: PrimaryStorageBreakdown,
        scanResult: StorageScanResult?,
        apps: List<InstalledAppInfo>,
        force: Boolean = false,
    ): List<StorageHistoryEntry> = withContext(Dispatchers.IO) {
        if (breakdown.totalBytes <= 0L) return@withContext loadHistory(context)
        val now = System.currentTimeMillis()
        val existing = loadHistory(context)
            .filter { now - it.timestampMillis <= HISTORY_RETENTION_MS }
            .toMutableList()

        val last = existing.lastOrNull()
        val significantChange = last != null &&
            kotlin.math.abs(breakdown.usedBytes - last.usedBytes) >= 50L * 1024L * 1024L
        if (!force && last != null && now - last.timestampMillis < MIN_HISTORY_INTERVAL_MS && !significantChange) {
            return@withContext existing
        }

        val catMap = scanResult?.categorySummaries?.associate { it.category to it.totalBytes }.orEmpty()
        val topApps = apps.filter { it.totalBytes > 0L }
            .sortedByDescending { it.totalBytes }
            .take(8)
            .map { StorageHistoryApp(it.packageName, it.appLabel, it.totalBytes) }

        val entry = StorageHistoryEntry(
            timestampMillis = now,
            totalBytes = breakdown.totalBytes,
            usedBytes = breakdown.usedBytes,
            freeBytes = breakdown.freeBytes,
            appsBytes = breakdown.appsBytes,
            userFilesBytes = breakdown.userFilesBytes,
            systemDataBytes = breakdown.systemDataBytes,
            categoryBytes = catMap,
            topApps = topApps,
        )
        // Replace latest if recorded within the same hour to avoid noisy duplicates.
        if (last != null && now - last.timestampMillis < 60L * 60L * 1000L) {
            existing[existing.lastIndex] = entry
        } else {
            existing.add(entry)
        }
        val trimmed = if (existing.size > MAX_HISTORY_ENTRIES) {
            existing.takeLast(MAX_HISTORY_ENTRIES)
        } else {
            existing
        }

        runCatching {
            val arr = JSONArray()
            for (h in trimmed) {
                arr.put(
                    JSONObject().apply {
                        put("ts", h.timestampMillis)
                        put("total", h.totalBytes)
                        put("used", h.usedBytes)
                        put("free", h.freeBytes)
                        put("apps", h.appsBytes)
                        put("user", h.userFilesBytes)
                        put("system", h.systemDataBytes)
                        if (h.categoryBytes.isNotEmpty()) {
                            put(
                                "categories",
                                JSONObject().apply {
                                    for ((cat, b) in h.categoryBytes) put(cat.name, b)
                                },
                            )
                        }
                        if (h.topApps.isNotEmpty()) {
                            put(
                                "topApps",
                                JSONArray().apply {
                                    for (a in h.topApps) {
                                        put(
                                            JSONObject().apply {
                                                put("pkg", a.packageName)
                                                put("label", a.label)
                                                put("bytes", a.bytes)
                                            }
                                        )
                                    }
                                },
                            )
                        }
                    }
                )
            }
            val target = File(context.filesDir, HISTORY_FILE)
            val tmp = File(context.filesDir, "$HISTORY_FILE.tmp")
            tmp.writeText(arr.toString())
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }
        trimmed
    }

    internal fun computeGrowthSummary(
        history: List<StorageHistoryEntry>,
        periodDays: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): GrowthSummary? {
        if (history.size < 2) return null
        val latest = history.last()
        val cutoff = nowMillis - periodDays.toLong() * 24L * 60L * 60L * 1000L
        val baseline = history.dropLast(1).lastOrNull { it.timestampMillis <= cutoff }
            ?: history.first()
        if (baseline === latest) return null

        val catDeltas = HashMap<FileCategory, Long>()
        for (cat in FileCategory.entries) {
            val prev = baseline.categoryBytes[cat] ?: continue
            val curr = latest.categoryBytes[cat] ?: continue
            val d = curr - prev
            if (d != 0L) catDeltas[cat] = d
        }

        val prevApps = baseline.topApps.associateBy { it.packageName }
        val appDeltas = latest.topApps.mapNotNull { app ->
            val prevBytes = prevApps[app.packageName]?.bytes ?: return@mapNotNull null
            val d = app.bytes - prevBytes
            if (d != 0L) app to d else null
        }.sortedByDescending { kotlin.math.abs(it.second) }.take(3)

        return GrowthSummary(
            periodDays = periodDays,
            baselineTimestampMillis = baseline.timestampMillis,
            totalUsedDeltaBytes = latest.usedBytes - baseline.usedBytes,
            appsDeltaBytes = latest.appsBytes - baseline.appsBytes,
            userFilesDeltaBytes = latest.userFilesBytes - baseline.userFilesBytes,
            systemDeltaBytes = latest.systemDataBytes - baseline.systemDataBytes,
            categoryDeltas = catDeltas,
            topAppDeltas = appDeltas,
        )
    }
}
