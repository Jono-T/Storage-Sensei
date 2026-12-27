package com.example.data

import android.content.Context
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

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
    private const val SNAPSHOT_VERSION = 3
    private const val MAX_UTF8_STRING_BYTES = 8 * 1024 * 1024
    private const val MAX_MIME_ENTRIES = 10_000
    private const val MAX_FOLDER_ENTRIES = 500_000
    private const val MAX_FILE_ENTRIES = 2_000_000
    private const val FLAG_CAN_DELETE = 1
    private const val FLAG_SAME_DOC_ID = 2
    private const val FLAG_DERIVED_REL_PATH = 4
    private const val FLAG_DERIVED_FILE_URI = 8
    private const val LAST_ACTIVE_FILE = "last_active_uri.txt"
    private const val HISTORY_FILE = "storage_history.json"
    private const val MAX_HISTORY_ENTRIES = 120
    private const val HISTORY_RETENTION_MS = 90L * 24L * 60L * 60L * 1000L
    private const val MIN_HISTORY_INTERVAL_MS = 6L * 60L * 60L * 1000L // record at most every 6h unless bytes shift sharply

    private val snapshotMutex = Mutex()
    private val historyMutex = Mutex()

    private fun atomicReplaceFile(tmp: File, target: File): Boolean {
        val moved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
                true
            } catch (_: AtomicMoveNotSupportedException) {
                runCatching {
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    true
                }.getOrDefault(false)
            } catch (_: Exception) {
                false
            }
        } else {
            tmp.renameTo(target)
        }
        if (!moved) {
            runCatching { tmp.delete() }
        }
        return moved
    }

    private fun writeTextAtomically(target: File, text: String): Boolean {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        return runCatching {
            tmp.writeText(text)
            atomicReplaceFile(tmp, target)
        }.onFailure {
            runCatching { tmp.delete() }
        }.getOrDefault(false)
    }

    private fun snapshotFile(context: Context, treeUri: String): File {
        val dir = File(context.filesDir, SNAPSHOT_DIR).apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(treeUri.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.bin")
    }

    private fun DataOutputStream.writeUtf8(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeInt(bytes.size)
        if (bytes.isNotEmpty()) write(bytes)
    }

    private fun DataInputStream.readUtf8(): String {
        val len = readInt()
        require(len in 0..MAX_UTF8_STRING_BYTES) { "Invalid UTF-8 length: $len" }
        if (len == 0) return ""
        val buf = ByteArray(len)
        readFully(buf)
        return String(buf, Charsets.UTF_8)
    }

    suspend fun saveSnapshot(context: Context, result: StorageScanResult) = withContext(Dispatchers.IO) {
        snapshotMutex.withLock {
            runCatching {
                val target = snapshotFile(context, result.source.treeUri)
                val tmp = File(target.parentFile, "${target.name}.tmp")
                FileOutputStream(tmp).use { fos ->
                    writeSnapshotToStream(fos, result)
                }
                if (atomicReplaceFile(tmp, target)) {
                    val marker = File(context.filesDir, "$SNAPSHOT_DIR/$LAST_ACTIVE_FILE")
                    writeTextAtomically(marker, result.source.treeUri)
                }
            }
        }
    }

    internal fun writeSnapshotToStream(rawOut: java.io.OutputStream, result: StorageScanResult) {
        val bos = BufferedOutputStream(rawOut, 32_768)
        val header = DataOutputStream(bos)
        header.writeInt(SNAPSHOT_MAGIC)
        header.writeInt(SNAPSHOT_VERSION)
        header.flush()

        val deflater = Deflater(Deflater.BEST_SPEED)
        try {
            DataOutputStream(BufferedOutputStream(DeflaterOutputStream(bos, deflater, 32_768), 32_768)).use { out ->
                // Source
                out.writeUtf8(result.source.treeUri)
                out.writeUtf8(result.source.displayName)
                out.writeBoolean(result.source.isExternalVolume)
                out.writeLong(result.source.lastScannedAt)
                out.writeLong(result.source.lastTotalBytes)
                out.writeInt(result.source.lastFileCount)
                // Metadata
                out.writeUtf8(result.rootFolderId)
                out.writeLong(result.scannedAtMillis)
                out.writeInt(result.skippedCount)

                // MIME dictionary
                val mimeList = ArrayList<String>(64)
                val mimeIndex = HashMap<String, Int>(64)
                for (f in result.files) {
                    if (!mimeIndex.containsKey(f.mimeType)) {
                        mimeIndex[f.mimeType] = mimeList.size
                        mimeList.add(f.mimeType)
                    }
                }
                out.writeInt(mimeList.size)
                for (mime in mimeList) out.writeUtf8(mime)

                // Folder table (written first so files reference integer folder indices)
                val folderList = ArrayList<FolderNode>(result.folders.values)
                val folderIndex = HashMap<String, Int>(folderList.size)
                folderList.forEachIndexed { idx, folder -> folderIndex[folder.id] = idx }
                out.writeInt(folderList.size)
                for (folder in folderList) {
                    out.writeUtf8(folder.id)
                    val sameDocId = folder.documentId == folder.id
                    out.writeBoolean(sameDocId)
                    if (!sameDocId) out.writeUtf8(folder.documentId)
                    out.writeUtf8(folder.uriString)
                    out.writeUtf8(folder.name)
                    out.writeUtf8(folder.relativePath)
                    out.writeInt(folder.parentId?.let { folderIndex[it] } ?: -1)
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

                // Files (already sorted by SIZE_DESC) using interned MIME & folder indices
                val isDirectSource = result.source.treeUri.startsWith("file://") ||
                    result.source.treeUri.startsWith("shizuku://")
                out.writeInt(result.files.size)
                for (f in result.files) {
                    val parentIdx = folderIndex[f.parentFolderId] ?: -1
                    val parentFolder = if (parentIdx >= 0) folderList[parentIdx] else null
                    val derivedRel = if (parentFolder == null || parentFolder.relativePath.isEmpty()) {
                        f.name
                    } else {
                        "${parentFolder.relativePath}/${f.name}"
                    }
                    val derivedUri = if (isDirectSource) {
                        Uri.fromFile(File(f.id)).toString()
                    } else {
                        null
                    }
                    var flags = 0
                    if (f.canDelete) flags = flags or FLAG_CAN_DELETE
                    if (f.documentId == f.id) flags = flags or FLAG_SAME_DOC_ID
                    if (f.relativePath == derivedRel) flags = flags or FLAG_DERIVED_REL_PATH
                    if (derivedUri != null && f.uriString == derivedUri) flags = flags or FLAG_DERIVED_FILE_URI

                    out.writeByte(flags)
                    out.writeUtf8(f.id)
                    if ((flags and FLAG_SAME_DOC_ID) == 0) out.writeUtf8(f.documentId)
                    out.writeUtf8(f.name)
                    if ((flags and FLAG_DERIVED_FILE_URI) == 0) out.writeUtf8(f.uriString)
                    out.writeInt(mimeIndex[f.mimeType] ?: 0)
                    out.writeLong(f.sizeBytes)
                    out.writeLong(f.lastModified)
                    out.writeByte(f.category.ordinal)
                    out.writeInt(parentIdx)
                    if (parentIdx < 0) out.writeUtf8(f.parentFolderId)
                    if ((flags and FLAG_DERIVED_REL_PATH) == 0) out.writeUtf8(f.relativePath)
                }
            }
        } finally {
            deflater.end()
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
            FileInputStream(file).use { fis -> readSnapshotFromStream(fis) }
        }.getOrNull()
    }

    internal fun readSnapshotFromStream(rawIn: java.io.InputStream): StorageScanResult? {
        val bis = BufferedInputStream(rawIn, 32_768)
        val header = DataInputStream(bis)
        if (header.readInt() != SNAPSHOT_MAGIC) return null
        if (header.readInt() != SNAPSHOT_VERSION) return null

        val categories = FileCategory.entries
        return DataInputStream(BufferedInputStream(InflaterInputStream(bis), 32_768)).use { input ->
            val source = ScannedSource(
                treeUri = input.readUtf8(),
                displayName = input.readUtf8(),
                isExternalVolume = input.readBoolean(),
                lastScannedAt = input.readLong(),
                lastTotalBytes = input.readLong(),
                lastFileCount = input.readInt(),
            )
            val rootFolderId = input.readUtf8()
            val scannedAtMillis = input.readLong()
            val skippedCount = input.readInt()

            val mimeCount = input.readInt()
            require(mimeCount in 0..MAX_MIME_ENTRIES) { "Invalid MIME count: $mimeCount" }
            val mimeTable = Array(mimeCount) { input.readUtf8() }

            val folderCount = input.readInt()
            require(folderCount in 0..MAX_FOLDER_ENTRIES) { "Invalid folder count: $folderCount" }
            val folderIds = Array(folderCount) { "" }
            val folderParentIdx = IntArray(folderCount)
            val folderRaw = ArrayList<FolderNode>(folderCount)
            repeat(folderCount) { i ->
                val id = input.readUtf8()
                val sameDocId = input.readBoolean()
                val docId = if (sameDocId) id else input.readUtf8()
                val uriStr = input.readUtf8()
                val name = input.readUtf8()
                val relPath = input.readUtf8()
                val parentIdx = input.readInt()
                val depth = input.readInt()
                val totalBytes = input.readLong()
                val directFiles = input.readInt()
                val recFiles = input.readInt()
                val directFolders = input.readInt()
                val recFolders = input.readInt()
                val isReadable = input.readBoolean()
                val catMapCount = input.readInt()
                require(catMapCount in 0..categories.size) { "Invalid category map count: $catMapCount" }
                val catMap = HashMap<FileCategory, Long>(catMapCount)
                repeat(catMapCount) {
                    val cIdx = input.readUnsignedByte()
                    require(cIdx in categories.indices) { "Invalid folder category ordinal: $cIdx" }
                    catMap[categories[cIdx]] = input.readLong()
                }
                folderIds[i] = id
                folderParentIdx[i] = parentIdx
                folderRaw.add(
                    FolderNode(
                        id = id,
                        documentId = docId,
                        uriString = uriStr,
                        name = name,
                        relativePath = relPath,
                        parentId = null, // resolved below once all folderIds are known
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
                )
            }

            val folderRelPaths = Array(folderCount) { folderRaw[it].relativePath }
            val isDirectSource = source.treeUri.startsWith("file://") ||
                source.treeUri.startsWith("shizuku://")

            val fileCount = input.readInt()
            require(fileCount in 0..MAX_FILE_ENTRIES) { "Invalid file count: $fileCount" }
            val files = ArrayList<FileEntry>(fileCount)
            val childFilesByFolderIdx = HashMap<Int, MutableList<String>>(folderCount)
            repeat(fileCount) {
                val flags = input.readUnsignedByte()
                val id = input.readUtf8()
                val docId = if ((flags and FLAG_SAME_DOC_ID) != 0) id else input.readUtf8()
                val name = input.readUtf8()
                val uriStr = if ((flags and FLAG_DERIVED_FILE_URI) != 0 && isDirectSource) {
                    Uri.fromFile(File(id)).toString()
                } else {
                    input.readUtf8()
                }
                val mimeIdx = input.readInt()
                val mime = if (mimeIdx in mimeTable.indices) mimeTable[mimeIdx] else "application/octet-stream"
                val size = input.readLong()
                val mod = input.readLong()
                val catIdx = input.readUnsignedByte()
                require(catIdx in categories.indices) { "Invalid file category ordinal: $catIdx" }
                val parentIdx = input.readInt()
                val parentId = if (parentIdx in folderIds.indices) folderIds[parentIdx] else input.readUtf8()
                val relPath = if ((flags and FLAG_DERIVED_REL_PATH) != 0) {
                    val parentRel = if (parentIdx in folderRelPaths.indices) folderRelPaths[parentIdx] else ""
                    if (parentRel.isEmpty()) name else "$parentRel/$name"
                } else {
                    input.readUtf8()
                }
                val canDel = (flags and FLAG_CAN_DELETE) != 0

                if (parentIdx in folderIds.indices) {
                    childFilesByFolderIdx.getOrPut(parentIdx) { ArrayList() }.add(id)
                }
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

            // Rebuild parent pointers and child ID lists from compact indices.
            val childFoldersByIdx = HashMap<Int, MutableList<String>>(folderCount)
            for (i in 0 until folderCount) {
                val pIdx = folderParentIdx[i]
                if (pIdx in folderIds.indices) {
                    childFoldersByIdx.getOrPut(pIdx) { ArrayList() }.add(folderIds[i])
                }
            }
            val folders = LinkedHashMap<String, FolderNode>(folderCount)
            val bytesById = HashMap<String, Long>(folderCount)
            for (i in 0 until folderCount) {
                bytesById[folderIds[i]] = folderRaw[i].totalBytes
            }
            for (i in 0 until folderCount) {
                val node = folderRaw[i]
                val pIdx = folderParentIdx[i]
                val parentId = if (pIdx in folderIds.indices) folderIds[pIdx] else null
                val childFolders = childFoldersByIdx[i]?.apply {
                    sortByDescending { bytesById[it] ?: 0L }
                } ?: emptyList()
                val childFiles = childFilesByFolderIdx[i] ?: emptyList()
                folders[node.id] = node.copy(
                    parentId = parentId,
                    childFolderIds = childFolders,
                    childFileIds = childFiles,
                )
            }

            StorageScanner.buildScanResult(
                source = source,
                rootFolderId = rootFolderId,
                folders = folders,
                files = files,
                scannedAtMillis = scannedAtMillis,
                skippedCount = skippedCount,
                alreadySortedBySizeDesc = true,
            )
        }
    }

    suspend fun deleteSnapshot(context: Context, treeUri: String) = withContext(Dispatchers.IO) {
        snapshotMutex.withLock {
            runCatching {
                val file = snapshotFile(context, treeUri)
                if (file.exists()) file.delete()
                val marker = File(context.filesDir, "$SNAPSHOT_DIR/$LAST_ACTIVE_FILE")
                if (marker.exists() && marker.readText().trim() == treeUri) {
                    marker.delete()
                }
            }
        }
    }

    // ---------- Storage Growth History ----------

    suspend fun loadHistory(context: Context): List<StorageHistoryEntry> = withContext(Dispatchers.IO) {
        historyMutex.withLock {
            loadHistoryUnlocked(context)
        }
    }

    internal fun parseHistoryJson(rawJson: String): List<StorageHistoryEntry> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val categories = FileCategory.entries
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val entry = runCatching {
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
                                runCatching {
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
                    }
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
                }.getOrNull()
                if (entry != null) add(entry)
            }
        }.sortedBy { it.timestampMillis }
    }

    private fun loadHistoryUnlocked(context: Context): List<StorageHistoryEntry> {
        val file = File(context.filesDir, HISTORY_FILE)
        if (!file.exists()) return emptyList()
        return runCatching { parseHistoryJson(file.readText()) }.getOrDefault(emptyList())
    }

    suspend fun recordHistoryPoint(
        context: Context,
        breakdown: PrimaryStorageBreakdown,
        scanResult: StorageScanResult?,
        apps: List<InstalledAppInfo>,
        force: Boolean = false,
    ): List<StorageHistoryEntry> = withContext(Dispatchers.IO) {
        historyMutex.withLock {
            val loaded = loadHistoryUnlocked(context)
            if (breakdown.totalBytes <= 0L) return@withLock loaded
            val now = System.currentTimeMillis()
            val existing = loaded
                .filter { now - it.timestampMillis <= HISTORY_RETENTION_MS }
                .toMutableList()

            val last = existing.lastOrNull()
            val significantChange = last != null &&
                kotlin.math.abs(breakdown.usedBytes - last.usedBytes) >= 50L * 1024L * 1024L
            if (!force && last != null && now - last.timestampMillis < MIN_HISTORY_INTERVAL_MS && !significantChange) {
                return@withLock existing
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

            val saved = runCatching {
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
                writeTextAtomically(File(context.filesDir, HISTORY_FILE), arr.toString())
            }.getOrDefault(false)
            if (saved) trimmed else loaded
        }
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
