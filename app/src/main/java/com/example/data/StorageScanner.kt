package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes

object StorageScanner {

    private const val PREFS_NAME = "storage_sensei_prefs"
    private const val KEY_SOURCES = "saved_sources_v1"
    private const val KEY_DARK_THEME = "dark_theme_v1"
    private const val KEY_DYNAMIC_COLOR = "dynamic_color_v1"
    private const val MAX_SCAN_DEPTH = com.example.shizuku.ShizukuShellService.MAX_SCAN_DEPTH
    private const val PROGRESS_INTERVAL_MS = 120L
    private const val LARGE_FILE_THRESHOLD_BYTES = 50_000_000L

    private val childProjection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        DocumentsContract.Document.COLUMN_FLAGS,
    )

    private val rootProjection = arrayOf(
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )

    fun loadDarkTheme(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK_THEME, true)
    }

    fun saveDarkTheme(context: Context, isDark: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DARK_THEME, isDark)
            .apply()
    }

    fun loadDynamicColor(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DYNAMIC_COLOR, true)
    }

    fun saveDynamicColor(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DYNAMIC_COLOR, enabled)
            .apply()
    }

    fun loadSavedSources(context: Context): List<ScannedSource> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SOURCES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        ScannedSource(
                            treeUri = obj.getString("treeUri"),
                            displayName = obj.optString("displayName", "Storage"),
                            isExternalVolume = obj.optBoolean("isExternalVolume", false),
                            lastScannedAt = obj.optLong("lastScannedAt", 0L),
                            lastTotalBytes = obj.optLong("lastTotalBytes", 0L),
                            lastFileCount = obj.optInt("lastFileCount", 0),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveSources(context: Context, sources: List<ScannedSource>) {
        val arr = JSONArray()
        sources.forEach { src ->
            arr.put(
                JSONObject().apply {
                    put("treeUri", src.treeUri)
                    put("displayName", src.displayName)
                    put("isExternalVolume", src.isExternalVolume)
                    put("lastScannedAt", src.lastScannedAt)
                    put("lastTotalBytes", src.lastTotalBytes)
                    put("lastFileCount", src.lastFileCount)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SOURCES, arr.toString())
            .apply()
    }

    fun createVolumeTreeIntent(context: Context, volumeInfo: StorageVolumeInfo): Intent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val storageManager = context.getSystemService(StorageManager::class.java)
            val matched = storageManager?.storageVolumes?.firstOrNull { vol ->
                val volId = if (vol.isPrimary) "primary" else (vol.uuid ?: vol.getDescription(context))
                volId == volumeInfo.id
            }
            if (matched != null) {
                return matched.createOpenDocumentTreeIntent()
            }
        }
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
    }

    fun detectStorageVolumes(context: Context): List<StorageVolumeInfo> {
        val volumes = mutableListOf<StorageVolumeInfo>()
        val seenIds = mutableSetOf<String>()

        val storageManager = context.getSystemService(StorageManager::class.java)
        val systemVolumes = storageManager?.storageVolumes.orEmpty()

        for (vol in systemVolumes) {
            val state = vol.state
            if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                continue
            }
            val isPrimary = vol.isPrimary
            val id = if (isPrimary) "primary" else (vol.uuid ?: vol.getDescription(context) ?: "ext_${volumes.size}")
            if (!seenIds.add(id)) continue

            val dirPath: String? = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> vol.directory?.absolutePath
                isPrimary -> Environment.getExternalStorageDirectory().absolutePath
                else -> findExternalDirForUuid(context, vol.uuid)
            }

            val stats = readStatFs(dirPath ?: if (isPrimary) Environment.getDataDirectory().absolutePath else null)
            val label = vol.getDescription(context)?.takeIf { it.isNotBlank() }
                ?: if (isPrimary) "Internal Storage" else "External Drive"

            volumes.add(
                StorageVolumeInfo(
                    id = id,
                    label = label,
                    totalBytes = stats.first,
                    freeBytes = stats.second,
                    isRemovable = vol.isRemovable,
                    isPrimary = isPrimary,
                    path = dirPath,
                )
            )
        }

        if (volumes.isEmpty()) {
            val dataStats = readStatFs(Environment.getDataDirectory().absolutePath)
            volumes.add(
                StorageVolumeInfo(
                    id = "primary",
                    label = "Internal Storage",
                    totalBytes = dataStats.first,
                    freeBytes = dataStats.second,
                    isRemovable = false,
                    isPrimary = true,
                    path = Environment.getDataDirectory().absolutePath,
                )
            )
        }

        return volumes.sortedByDescending { it.isPrimary }
    }

    private fun findExternalDirForUuid(context: Context, uuid: String?): String? {
        if (uuid.isNullOrBlank()) return null
        val externalDirs = context.getExternalFilesDirs(null)
        for (file in externalDirs) {
            if (file != null && file.absolutePath.contains(uuid, ignoreCase = true)) {
                val rootIdx = file.absolutePath.indexOf("/Android/")
                return if (rootIdx > 0) file.absolutePath.substring(0, rootIdx) else file.absolutePath
            }
        }
        return null
    }

    private fun readStatFs(path: String?): Pair<Long, Long> {
        if (path.isNullOrBlank()) return 0L to 0L
        return runCatching {
            val file = File(path)
            if (!file.exists()) return 0L to 0L
            val stat = StatFs(file.absolutePath)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)
    }

    fun resolveTreeDisplayName(context: Context, treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (docId != null) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            runCatching {
                context.contentResolver.query(docUri, rootProjection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        if (!name.isNullOrBlank()) {
                            return if (docId == "primary:") "Internal Storage" else name
                        }
                    }
                }
            }
            if (docId == "primary:") return "Internal Storage"
            if (docId.endsWith(":")) return docId.removeSuffix(":")
            val slash = docId.lastIndexOf('/')
            if (slash >= 0 && slash < docId.lastIndex) return docId.substring(slash + 1)
            val colon = docId.lastIndexOf(':')
            if (colon >= 0 && colon < docId.lastIndex) return docId.substring(colon + 1)
        }
        return treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Storage" } ?: "Storage"
    }

    fun isExternalTreeUri(treeUri: Uri): Boolean {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return false
        return !docId.startsWith("primary:", ignoreCase = true)
    }

    fun hasPersistedReadPermission(context: Context, treeUri: Uri): Boolean {
        return context.contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission
        }
    }

    suspend fun scanTreeUri(
        context: Context,
        treeUri: Uri,
        onProgress: (ScanProgress) -> Unit,
    ): StorageScanResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootName = resolveTreeDisplayName(context, treeUri)
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val isExternal = isExternalTreeUri(treeUri)

        val visitedDocIds = HashSet<String>()
        val allFiles = ArrayList<FileEntry>(512)
        val folderBuilders = LinkedHashMap<String, MutableFolder>()

        var filesScanned = 0
        var foldersScanned = 0
        var bytesIndexed = 0L
        var skippedCount = 0
        var lastProgressEmit = 0L

        suspend fun scanFolder(
            docId: String,
            folderUri: Uri,
            name: String,
            relativePath: String,
            parentId: String?,
            depth: Int,
        ): String? {
            currentCoroutineContext().ensureActive()
            if (depth > MAX_SCAN_DEPTH || !visitedDocIds.add(docId)) {
                return null
            }

            foldersScanned++
            val folderId = docId
            val builder = MutableFolder(
                id = folderId,
                documentId = docId,
                uriString = folderUri.toString(),
                name = name,
                relativePath = relativePath,
                parentId = parentId,
                depth = depth,
            )
            folderBuilders[folderId] = builder

            val now = System.currentTimeMillis()
            if (now - lastProgressEmit >= PROGRESS_INTERVAL_MS) {
                lastProgressEmit = now
                onProgress(
                    ScanProgress(
                        sourceName = rootName,
                        filesScanned = filesScanned,
                        foldersScanned = foldersScanned,
                        bytesIndexed = bytesIndexed,
                        currentFolder = relativePath,
                    )
                )
            }

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val subFoldersToScan = mutableListOf<Triple<String, String, String>>()

            try {
                val cursor = resolver.query(childrenUri, childProjection, null, null, null)
                if (cursor == null) {
                    builder.isReadable = false
                    skippedCount++
                } else cursor.use { c ->
                    val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val flagsCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)

                    while (c.moveToNext()) {
                        currentCoroutineContext().ensureActive()
                        val childId = if (idCol >= 0) c.getString(idCol) else null
                        if (childId.isNullOrBlank()) continue
                        val childName = (if (nameCol >= 0) c.getString(nameCol) else null)
                            ?.takeIf { it.isNotBlank() } ?: "Unnamed"
                        val mimeType = (if (mimeCol >= 0) c.getString(mimeCol) else null)
                            ?: "application/octet-stream"
                        val childRelPath = if (relativePath.isEmpty()) childName else "$relativePath/$childName"

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            subFoldersToScan.add(Triple(childId, childName, childRelPath))
                        } else {
                            val size = if (sizeCol >= 0 && !c.isNull(sizeCol)) {
                                c.getLong(sizeCol).coerceAtLeast(0L)
                            } else {
                                0L
                            }
                            val lastMod = if (modCol >= 0 && !c.isNull(modCol)) {
                                c.getLong(modCol)
                            } else {
                                0L
                            }
                            val flags = if (flagsCol >= 0 && !c.isNull(flagsCol)) {
                                c.getInt(flagsCol)
                            } else {
                                0
                            }
                            val canDelete = (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
                            val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val category = FormatUtils.classifyFile(childName, mimeType)

                            val entry = FileEntry(
                                id = childId,
                                documentId = childId,
                                uriString = childUri.toString(),
                                name = childName,
                                mimeType = mimeType,
                                sizeBytes = size,
                                lastModified = lastMod,
                                category = category,
                                parentFolderId = folderId,
                                relativePath = childRelPath,
                                canDelete = canDelete,
                            )
                            allFiles.add(entry)
                            builder.childFileIds.add(entry.id)
                            builder.directFileCount++
                            builder.totalBytes += size
                            builder.categoryBytes[category] = (builder.categoryBytes[category] ?: 0L) + size

                            filesScanned++
                            bytesIndexed += size
                            if (filesScanned % 64 == 0) {
                                val loopNow = System.currentTimeMillis()
                                if (loopNow - lastProgressEmit >= PROGRESS_INTERVAL_MS) {
                                    lastProgressEmit = loopNow
                                    onProgress(
                                        ScanProgress(
                                            sourceName = rootName,
                                            filesScanned = filesScanned,
                                            foldersScanned = foldersScanned,
                                            bytesIndexed = bytesIndexed,
                                            currentFolder = relativePath,
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                builder.isReadable = false
                skippedCount++
            }

            for ((subId, subName, subRelPath) in subFoldersToScan) {
                val subUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, subId)
                val addedId = scanFolder(
                    docId = subId,
                    folderUri = subUri,
                    name = subName,
                    relativePath = subRelPath,
                    parentId = folderId,
                    depth = depth + 1,
                )
                if (addedId != null) {
                    builder.childFolderIds.add(addedId)
                    builder.directFolderCount++
                }
            }

            return folderId
        }

        val rootFolderId = scanFolder(
            docId = rootDocId,
            folderUri = rootUri,
            name = rootName,
            relativePath = "",
            parentId = null,
            depth = 0,
        ) ?: rootDocId

        // Roll up folder totals bottom-up by descending depth
        val byDepthDesc = folderBuilders.values.sortedByDescending { it.depth }
        for (folder in byDepthDesc) {
            var totalBytes = folder.totalBytes
            var recFiles = folder.directFileCount
            var recFolders = folder.directFolderCount
            val mergedCats = folder.categoryBytes.toMutableMap()

            for (childId in folder.childFolderIds) {
                val child = folderBuilders[childId] ?: continue
                totalBytes += child.rolledBytes
                recFiles += child.rolledFileCount
                recFolders += child.rolledFolderCount
                for ((cat, bytes) in child.rolledCategoryBytes) {
                    mergedCats[cat] = (mergedCats[cat] ?: 0L) + bytes
                }
            }
            folder.rolledBytes = totalBytes
            folder.rolledFileCount = recFiles
            folder.rolledFolderCount = recFolders
            folder.rolledCategoryBytes = mergedCats
        }

        val immutableFolders = folderBuilders.mapValues { (_, mf) ->
            FolderNode(
                id = mf.id,
                documentId = mf.documentId,
                uriString = mf.uriString,
                name = mf.name,
                relativePath = mf.relativePath,
                parentId = mf.parentId,
                depth = mf.depth,
                totalBytes = mf.rolledBytes,
                directFileCount = mf.directFileCount,
                recursiveFileCount = mf.rolledFileCount,
                directFolderCount = mf.directFolderCount,
                recursiveFolderCount = mf.rolledFolderCount,
                categoryBytes = mf.rolledCategoryBytes,
                childFolderIds = mf.childFolderIds.toList(),
                childFileIds = mf.childFileIds.toList(),
                isReadable = mf.isReadable,
            )
        }

        val rootNode = immutableFolders[rootFolderId]
        val totalBytes = rootNode?.totalBytes ?: bytesIndexed
        val scannedAt = System.currentTimeMillis()
        val updatedSource = ScannedSource(
            treeUri = treeUri.toString(),
            displayName = rootName,
            isExternalVolume = isExternal,
            lastScannedAt = scannedAt,
            lastTotalBytes = totalBytes,
            lastFileCount = allFiles.size,
        )

        onProgress(
            ScanProgress(
                sourceName = rootName,
                filesScanned = filesScanned,
                foldersScanned = foldersScanned,
                bytesIndexed = bytesIndexed,
                currentFolder = rootName,
            )
        )

        buildScanResult(
            source = updatedSource,
            rootFolderId = rootFolderId,
            folders = immutableFolders,
            files = allFiles,
            scannedAtMillis = scannedAt,
            skippedCount = skippedCount,
        )
    }

    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    fun createAllFilesAccessIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pkgIntent = Intent(
                android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            if (pkgIntent.resolveActivity(context.packageManager) != null) return pkgIntent
            return Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
        return Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )
    }

    fun toShareableUri(context: Context, file: FileEntry): Uri {
        val parsed = Uri.parse(file.uriString)
        if (parsed.scheme == "file") {
            val rawFile = parsed.path?.let { File(it) }
            if (rawFile != null && rawFile.exists()) {
                val fpUri = runCatching {
                    androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        rawFile,
                    )
                }.getOrNull()
                if (fpUri != null) return fpUri
            }
        }
        return parsed
    }

    private data class DirectScanFrame(
        val dir: File,
        val parentId: String?,
        val depth: Int,
        val knownDir: Boolean,
    )

    private fun readBasicAttrs(file: File): BasicFileAttributes? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return runCatching {
            Files.readAttributes(
                file.toPath(),
                BasicFileAttributes::class.java,
                LinkOption.NOFOLLOW_LINKS,
            )
        }.getOrNull()
    }

    private fun resolveVisitKey(dir: File, attrs: BasicFileAttributes?): Any {
        val fileKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) attrs?.fileKey() else null
        if (fileKey != null) return fileKey
        return runCatching { dir.canonicalPath }.getOrNull() ?: dir.absolutePath.trimEnd('/')
    }

    /**
     * Ultra-fast iterative File traversal across the entire phone storage volume (e.g. /storage/emulated/0)
     * or an external SD/USB mount point. Uses Files.newDirectoryStream() on API 26+ to avoid huge File[]
     * allocations and detects symlink/bind-mount cycles via fileKey() with canonicalPath fallback.
     */
    suspend fun scanDirectPath(
        rootPath: String,
        displayName: String,
        isExternal: Boolean,
        onProgress: (ScanProgress) -> Unit,
    ): StorageScanResult = withContext(Dispatchers.IO) {
        val rootDir = File(rootPath)
        val rootAbs = rootDir.absolutePath.trimEnd('/')
        val visitedKeys = HashSet<Any>(1024)
        val allFiles = ArrayList<FileEntry>(4096)
        val folderBuilders = LinkedHashMap<String, MutableFolder>(512)
        val mimePool = HashMap<String, String>(64)
        val mimeMap = android.webkit.MimeTypeMap.getSingleton()

        fun internMime(raw: String): String = mimePool.getOrPut(raw) { raw }

        var filesScanned = 0
        var foldersScanned = 0
        var bytesIndexed = 0L
        var skippedCount = 0
        var lastProgressEmit = 0L

        val stack = ArrayDeque<DirectScanFrame>()
        stack.addLast(DirectScanFrame(rootDir, parentId = null, depth = 0, knownDir = false))
        var resolvedRootId = rootAbs

        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val frame = stack.removeLast()
            if (frame.depth > MAX_SCAN_DEPTH) continue

            val dir = frame.dir
            val dirAttrs = readBasicAttrs(dir)
            if (!frame.knownDir && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && dirAttrs?.isSymbolicLink == true) {
                continue
            }
            val visitKey = resolveVisitKey(dir, dirAttrs)
            if (!visitedKeys.add(visitKey)) continue

            val absPath = dir.absolutePath.trimEnd('/')
            if (frame.depth == 0) resolvedRootId = absPath
            val relPath = if (absPath == rootAbs) "" else absPath.removePrefix("$rootAbs/")
            val name = if (absPath == rootAbs) displayName else dir.name.ifBlank { absPath }

            foldersScanned++
            val builder = MutableFolder(
                id = absPath,
                documentId = absPath,
                uriString = Uri.fromFile(dir).toString(),
                name = name,
                relativePath = relPath,
                parentId = frame.parentId,
                depth = frame.depth,
            )
            folderBuilders[absPath] = builder
            frame.parentId?.let { pid ->
                folderBuilders[pid]?.let { parent ->
                    parent.childFolderIds.add(absPath)
                    parent.directFolderCount++
                }
            }

            val now = System.currentTimeMillis()
            if (now - lastProgressEmit >= PROGRESS_INTERVAL_MS) {
                lastProgressEmit = now
                onProgress(
                    ScanProgress(
                        sourceName = displayName,
                        filesScanned = filesScanned,
                        foldersScanned = foldersScanned,
                        bytesIndexed = bytesIndexed,
                        currentFolder = relPath.ifEmpty { displayName },
                    )
                )
            }

            val subDirs = ArrayList<File>()
            val handleChild: (File) -> Unit = handleChild@{ child ->
                val isDir: Boolean
                val isFile: Boolean
                val isSymlink: Boolean
                val size: Long
                val lastMod: Long
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val attrs = readBasicAttrs(child) ?: return@handleChild
                    isSymlink = attrs.isSymbolicLink
                    isDir = attrs.isDirectory
                    isFile = attrs.isRegularFile
                    size = attrs.size().coerceAtLeast(0L)
                    lastMod = attrs.lastModifiedTime().toMillis()
                } else {
                    isSymlink = false
                    isDir = child.isDirectory
                    isFile = !isDir && child.isFile
                    size = if (isFile) child.length().coerceAtLeast(0L) else 0L
                    lastMod = if (isFile) child.lastModified() else 0L
                }
                if (isSymlink) return@handleChild
                if (isDir) {
                    if (frame.depth + 1 <= MAX_SCAN_DEPTH) subDirs.add(child)
                } else if (isFile) {
                    val childAbs = child.absolutePath
                    val childRel = childAbs.removePrefix("$rootAbs/")
                    val childName = child.name.ifBlank { "Unnamed" }
                    val mime = internMime(
                        mimeMap.getMimeTypeFromExtension(FormatUtils.fileExtension(childName))
                            ?: "application/octet-stream"
                    )
                    val category = FormatUtils.classifyFile(childName, mime)

                    val entry = FileEntry(
                        id = childAbs,
                        documentId = childAbs,
                        uriString = Uri.fromFile(child).toString(),
                        name = childName,
                        mimeType = mime,
                        sizeBytes = size,
                        lastModified = lastMod,
                        category = category,
                        parentFolderId = absPath,
                        relativePath = childRel,
                        canDelete = true,
                    )
                    allFiles.add(entry)
                    builder.childFileIds.add(entry.id)
                    builder.directFileCount++
                    builder.totalBytes += size
                    builder.categoryBytes[category] = (builder.categoryBytes[category] ?: 0L) + size

                    filesScanned++
                    bytesIndexed += size
                    if (filesScanned % 128 == 0) {
                        val loopNow = System.currentTimeMillis()
                        if (loopNow - lastProgressEmit >= PROGRESS_INTERVAL_MS) {
                            lastProgressEmit = loopNow
                            onProgress(
                                ScanProgress(
                                    sourceName = displayName,
                                    filesScanned = filesScanned,
                                    foldersScanned = foldersScanned,
                                    bytesIndexed = bytesIndexed,
                                    currentFolder = relPath.ifEmpty { displayName },
                                )
                            )
                        }
                    }
                }
            }

            val readable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    Files.newDirectoryStream(dir.toPath()).use { stream ->
                        for (pathEntry in stream) {
                            currentCoroutineContext().ensureActive()
                            handleChild(pathEntry.toFile())
                        }
                    }
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            } else {
                val children = try {
                    dir.listFiles()
                } catch (_: Exception) {
                    null
                }
                if (children == null) {
                    false
                } else {
                    for (child in children) {
                        currentCoroutineContext().ensureActive()
                        handleChild(child)
                    }
                    true
                }
            }

            if (!readable) {
                builder.isReadable = false
                skippedCount++
            } else {
                // Push in reverse so traversal order remains deterministic.
                for (i in subDirs.indices.reversed()) {
                    stack.addLast(
                        DirectScanFrame(
                            dir = subDirs[i],
                            parentId = absPath,
                            depth = frame.depth + 1,
                            knownDir = true,
                        )
                    )
                }
            }
        }

        finalizeDirectScanResult(
            rootFolderId = resolvedRootId,
            sourceUri = "file://$rootAbs",
            displayName = displayName,
            isExternal = isExternal,
            folderBuilders = folderBuilders,
            allFiles = allFiles,
            filesScanned = filesScanned,
            foldersScanned = foldersScanned,
            bytesIndexed = bytesIndexed,
            skippedCount = skippedCount,
            onProgress = onProgress,
        )
    }

    sealed interface ShizukuScanOutcome {
        data class Success(val result: StorageScanResult) : ShizukuScanOutcome
        data class Failed(val reason: String) : ShizukuScanOutcome
    }

    /**
     * Privileged whole-phone scan using Shizuku's UserService chunked native File traversal.
     * Avoids GNU/toybox `find -printf` incompatibilities and Binder 1 MB TransactionTooLargeException.
     */
    suspend fun scanWholePhoneViaShizuku(
        rootPath: String,
        displayName: String,
        isExternal: Boolean,
        onProgress: (ScanProgress) -> Unit,
    ): ShizukuScanOutcome = withContext(Dispatchers.IO) {
        if (!com.example.shizuku.ShizukuManager.status.value.isReady) {
            return@withContext ShizukuScanOutcome.Failed("Shizuku service is not ready yet.")
        }
        val rootAbs = rootPath.trimEnd('/')
        onProgress(
            ScanProgress(
                sourceName = displayName,
                currentFolder = "Starting Shizuku full-disk scan…",
            )
        )

        val allFiles = ArrayList<FileEntry>(4096)
        val folderBuilders = LinkedHashMap<String, MutableFolder>(512)
        val mimePool = HashMap<String, String>(64)
        val mimeMap = android.webkit.MimeTypeMap.getSingleton()
        fun internMime(raw: String): String = mimePool.getOrPut(raw) { raw }
        var actualRoot = rootAbs
        var rootResolved = false

        fun ensureFolder(absPath: String): MutableFolder {
            folderBuilders[absPath]?.let { return it }
            val isRoot = absPath == actualRoot || absPath.length <= actualRoot.length
            val parentPath = if (isRoot) null else absPath.substringBeforeLast('/', actualRoot).ifEmpty { actualRoot }
            val parent = if (isRoot) null else ensureFolder(parentPath!!)
            val depth = if (isRoot) 0 else parent!!.depth + 1
            val relPath = if (isRoot) "" else absPath.removePrefix("$actualRoot/")
            val name = if (isRoot) displayName else absPath.substringAfterLast('/')
            val created = MutableFolder(
                id = absPath,
                documentId = absPath,
                uriString = Uri.fromFile(File(absPath)).toString(),
                name = name,
                relativePath = relPath,
                parentId = parent?.id,
                depth = depth,
            )
            folderBuilders[absPath] = created
            if (parent != null) {
                parent.childFolderIds.add(absPath)
                parent.directFolderCount++
                var anc: MutableFolder? = parent
                while (anc != null) {
                    anc.rolledFolderCount++
                    anc = anc.parentId?.let { folderBuilders[it] }
                }
            }
            return created
        }

        ensureFolder(actualRoot)
        var filesScanned = 0
        var bytesIndexed = 0L
        var lastProgressEmit = 0L

        val outcome = com.example.shizuku.ShizukuManager.scanDirectoryChunked(rootAbs) { chunk ->
            chunk.lineSequence().forEach { line ->
                currentCoroutineContext().ensureActive()
                if (line.isBlank()) return@forEach
                val parts = com.example.shizuku.ShizukuWireCodec.decodeRecord(line, 4) ?: return@forEach
                val kind = parts[0]
                val size = parts[1].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val modMillis = parts[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val itemPath = parts[3].trimEnd('/')
                if (itemPath.isBlank()) return@forEach

                // Adapt seamlessly if Shizuku resolved a primary storage alias (/sdcard, /storage/self/primary, etc.)
                if (!rootResolved) {
                    rootResolved = true
                    if (!itemPath.startsWith(actualRoot)) {
                        val altRoot = listOf("/sdcard", "/storage/self/primary", "/storage/emulated/0")
                            .firstOrNull { itemPath == it || itemPath.startsWith("$it/") }
                            ?: if (kind == "D") itemPath else itemPath.substringBeforeLast('/')
                        if (altRoot.isNotBlank()) {
                            actualRoot = altRoot
                            folderBuilders.clear()
                            ensureFolder(actualRoot)
                        }
                    }
                }
                if (itemPath != actualRoot && !itemPath.startsWith("$actualRoot/")) return@forEach

                if (kind == "D") {
                    ensureFolder(itemPath)
                } else if (kind == "U") {
                    ensureFolder(itemPath).isReadable = false
                } else if (kind == "F") {
                    val parentPath = itemPath.substringBeforeLast('/', actualRoot).ifEmpty { actualRoot }
                    val parent = ensureFolder(parentPath)
                    val fileName = itemPath.substringAfterLast('/')
                    val relPath = itemPath.removePrefix("$actualRoot/")
                    val mime = internMime(
                        mimeMap.getMimeTypeFromExtension(FormatUtils.fileExtension(fileName))
                            ?: "application/octet-stream"
                    )
                    val category = FormatUtils.classifyFile(fileName, mime)

                    val entry = FileEntry(
                        id = itemPath,
                        documentId = itemPath,
                        uriString = Uri.fromFile(File(itemPath)).toString(),
                        name = fileName,
                        mimeType = mime,
                        sizeBytes = size,
                        lastModified = modMillis,
                        category = category,
                        parentFolderId = parent.id,
                        relativePath = relPath,
                        canDelete = true,
                    )
                    allFiles.add(entry)
                    parent.childFileIds.add(entry.id)
                    parent.directFileCount++
                    parent.totalBytes += size
                    parent.categoryBytes[category] = (parent.categoryBytes[category] ?: 0L) + size
                    // Increment ancestor totals immediately to avoid a second bottom-up sort/rollup pass.
                    var anc: MutableFolder? = parent
                    while (anc != null) {
                        anc.rolledBytes += size
                        anc.rolledFileCount++
                        anc.categoryBytes[category] = if (anc === parent) {
                            anc.categoryBytes[category] ?: size
                        } else {
                            (anc.categoryBytes[category] ?: 0L) + size
                        }
                        anc = anc.parentId?.let { folderBuilders[it] }
                    }

                    filesScanned++
                    bytesIndexed += size
                }
            }

            val now = System.currentTimeMillis()
            if (now - lastProgressEmit >= PROGRESS_INTERVAL_MS) {
                lastProgressEmit = now
                onProgress(
                    ScanProgress(
                        sourceName = displayName,
                        filesScanned = filesScanned,
                        foldersScanned = folderBuilders.size,
                        bytesIndexed = bytesIndexed,
                        currentFolder = folderBuilders.values.lastOrNull()?.relativePath?.ifEmpty { displayName } ?: displayName,
                    )
                )
            }
            true
        }

        if (!outcome.ok) {
            return@withContext ShizukuScanOutcome.Failed(outcome.error ?: "Shizuku scan failed.")
        }

        if (filesScanned == 0 && folderBuilders.size <= 1) {
            return@withContext ShizukuScanOutcome.Failed(
                "Shizuku connected, but $actualRoot returned no readable entries."
            )
        }

        ShizukuScanOutcome.Success(
            finalizeDirectScanResult(
                rootFolderId = actualRoot,
                sourceUri = "shizuku://$actualRoot",
                displayName = displayName,
                isExternal = isExternal,
                folderBuilders = folderBuilders,
                allFiles = allFiles,
                filesScanned = filesScanned,
                foldersScanned = folderBuilders.size,
                bytesIndexed = bytesIndexed,
                skippedCount = 0,
                alreadyRolledUp = true,
                onProgress = onProgress,
            )
        )
    }

    private fun finalizeDirectScanResult(
        rootFolderId: String,
        sourceUri: String,
        displayName: String,
        isExternal: Boolean,
        folderBuilders: Map<String, MutableFolder>,
        allFiles: List<FileEntry>,
        filesScanned: Int,
        foldersScanned: Int,
        bytesIndexed: Long,
        skippedCount: Int,
        alreadyRolledUp: Boolean = false,
        onProgress: (ScanProgress) -> Unit,
    ): StorageScanResult {
        if (!alreadyRolledUp) {
            val byDepthDesc = folderBuilders.values.sortedByDescending { it.depth }
            for (folder in byDepthDesc) {
                var totalBytes = folder.totalBytes
                var recFiles = folder.directFileCount
                var recFolders = folder.directFolderCount
                val mergedCats = folder.categoryBytes.toMutableMap()
                for (childId in folder.childFolderIds) {
                    val child = folderBuilders[childId] ?: continue
                    totalBytes += child.rolledBytes
                    recFiles += child.rolledFileCount
                    recFolders += child.rolledFolderCount
                    for ((cat, bytes) in child.rolledCategoryBytes) {
                        mergedCats[cat] = (mergedCats[cat] ?: 0L) + bytes
                    }
                }
                folder.rolledBytes = totalBytes
                folder.rolledFileCount = recFiles
                folder.rolledFolderCount = recFolders
                folder.rolledCategoryBytes = mergedCats
            }
        }

        val immutableFolders = folderBuilders.mapValues { (_, mf) ->
            FolderNode(
                id = mf.id,
                documentId = mf.documentId,
                uriString = mf.uriString,
                name = mf.name,
                relativePath = mf.relativePath,
                parentId = mf.parentId,
                depth = mf.depth,
                totalBytes = mf.rolledBytes,
                directFileCount = mf.directFileCount,
                recursiveFileCount = mf.rolledFileCount,
                directFolderCount = mf.directFolderCount,
                recursiveFolderCount = mf.rolledFolderCount,
                categoryBytes = if (alreadyRolledUp) mf.categoryBytes else mf.rolledCategoryBytes,
                childFolderIds = mf.childFolderIds.toList(),
                childFileIds = mf.childFileIds.toList(),
                isReadable = mf.isReadable,
            )
        }

        val rootTotal = immutableFolders[rootFolderId]?.totalBytes ?: bytesIndexed
        val scannedAt = System.currentTimeMillis()
        val updatedSource = ScannedSource(
            treeUri = sourceUri,
            displayName = displayName,
            isExternalVolume = isExternal,
            lastScannedAt = scannedAt,
            lastTotalBytes = rootTotal,
            lastFileCount = allFiles.size,
        )

        onProgress(
            ScanProgress(
                sourceName = displayName,
                filesScanned = filesScanned,
                foldersScanned = foldersScanned,
                bytesIndexed = bytesIndexed,
                currentFolder = displayName,
            )
        )

        return buildScanResult(
            source = updatedSource,
            rootFolderId = rootFolderId,
            folders = immutableFolders,
            files = allFiles,
            scannedAtMillis = scannedAt,
            skippedCount = skippedCount,
        )
    }

    suspend fun deleteFile(context: Context, file: FileEntry): Boolean = withContext(Dispatchers.IO) {
        val uri = Uri.parse(file.uriString)
        if (uri.scheme == "file") {
            val path = uri.path ?: return@withContext false
            val directOk = runCatching { File(path).delete() }.getOrDefault(false)
            if (directOk) return@withContext true
            if (com.example.shizuku.ShizukuManager.status.value.isReady) {
                return@withContext com.example.shizuku.ShizukuManager.deletePath(path)
            }
            return@withContext false
        }
        runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)
    }

    fun removeFileFromResult(result: StorageScanResult, file: FileEntry): StorageScanResult {
        if (!result.filesById.containsKey(file.id)) return result

        val newFiles = result.files.filterNot { it.id == file.id }
        val newFolders = result.folders.toMutableMap()

        var cursorId: String? = file.parentFolderId
        var isDirectParent = true
        while (cursorId != null) {
            val node = newFolders[cursorId] ?: break
            val newCatBytes = node.categoryBytes.toMutableMap()
            val updatedCatSize = ((newCatBytes[file.category] ?: 0L) - file.sizeBytes).coerceAtLeast(0L)
            if (updatedCatSize == 0L) newCatBytes.remove(file.category) else newCatBytes[file.category] = updatedCatSize

            newFolders[cursorId] = node.copy(
                totalBytes = (node.totalBytes - file.sizeBytes).coerceAtLeast(0L),
                directFileCount = if (isDirectParent) (node.directFileCount - 1).coerceAtLeast(0) else node.directFileCount,
                recursiveFileCount = (node.recursiveFileCount - 1).coerceAtLeast(0),
                categoryBytes = newCatBytes,
                childFileIds = if (isDirectParent) node.childFileIds.filterNot { it == file.id } else node.childFileIds,
            )
            cursorId = node.parentId
            isDirectParent = false
        }

        val rootTotal = newFolders[result.rootFolderId]?.totalBytes ?: 0L
        val updatedSource = result.source.copy(
            lastTotalBytes = rootTotal,
            lastFileCount = newFiles.size,
        )

        return buildScanResult(
            source = updatedSource,
            rootFolderId = result.rootFolderId,
            folders = newFolders,
            files = newFiles,
            scannedAtMillis = result.scannedAtMillis,
            skippedCount = result.skippedCount,
            alreadySortedBySizeDesc = true,
        )
    }

    /**
     * Removes a batch of deleted file or folder paths/IDs from a cached scan result so the
     * treemap, folder sizes, and subsequent junk/duplicate views stay consistent immediately.
     */
    fun removeItemsFromResult(
        result: StorageScanResult,
        removedFileIds: Set<String>,
        removedFolderIds: Set<String>,
    ): StorageScanResult {
        if (removedFileIds.isEmpty() && removedFolderIds.isEmpty()) return result

        // Collect all descendant folder IDs under removed folders
        val allRemovedFolders = removedFolderIds.toMutableSet()
        val queue = ArrayDeque<String>()
        removedFolderIds.forEach { if (it != result.rootFolderId && result.folders.containsKey(it)) queue.addLast(it) }
        allRemovedFolders.remove(result.rootFolderId)
        while (queue.isNotEmpty()) {
            val fid = queue.removeFirst()
            val node = result.folders[fid] ?: continue
            for (childId in node.childFolderIds) {
                if (allRemovedFolders.add(childId)) {
                    queue.addLast(childId)
                }
            }
        }

        val remainingFiles = result.files.filterNot { file ->
            file.id in removedFileIds || file.parentFolderId in allRemovedFolders
        }
        val remainingFilesById = remainingFiles.associateBy { it.id }

        val survivingFolders = result.folders.filterKeys { it !in allRemovedFolders }
        val builders = survivingFolders.mapValues { (id, node) ->
            val directFiles = node.childFileIds.filter { it in remainingFilesById }
            val directCats = mutableMapOf<FileCategory, Long>()
            var directBytes = 0L
            for (fid in directFiles) {
                val f = remainingFilesById[fid] ?: continue
                directBytes += f.sizeBytes
                directCats[f.category] = (directCats[f.category] ?: 0L) + f.sizeBytes
            }
            val childFolders = node.childFolderIds.filter { it !in allRemovedFolders && survivingFolders.containsKey(it) }
            MutableFolder(
                id = id,
                documentId = node.documentId,
                uriString = node.uriString,
                name = node.name,
                relativePath = node.relativePath,
                parentId = node.parentId,
                depth = node.depth,
                totalBytes = directBytes,
                directFileCount = directFiles.size,
                directFolderCount = childFolders.size,
                categoryBytes = directCats,
                childFolderIds = childFolders.toMutableList(),
                childFileIds = directFiles.toMutableList(),
                isReadable = node.isReadable,
            )
        }

        val byDepthDesc = builders.values.sortedByDescending { it.depth }
        for (folder in byDepthDesc) {
            var totalBytes = folder.totalBytes
            var recFiles = folder.directFileCount
            var recFolders = folder.directFolderCount
            val mergedCats = folder.categoryBytes.toMutableMap()
            for (childId in folder.childFolderIds) {
                val child = builders[childId] ?: continue
                totalBytes += child.rolledBytes
                recFiles += child.rolledFileCount
                recFolders += child.rolledFolderCount
                for ((cat, bytes) in child.rolledCategoryBytes) {
                    mergedCats[cat] = (mergedCats[cat] ?: 0L) + bytes
                }
            }
            folder.rolledBytes = totalBytes
            folder.rolledFileCount = recFiles
            folder.rolledFolderCount = recFolders
            folder.rolledCategoryBytes = mergedCats
        }

        val rebuiltFolders = builders.mapValues { (_, mf) ->
            FolderNode(
                id = mf.id,
                documentId = mf.documentId,
                uriString = mf.uriString,
                name = mf.name,
                relativePath = mf.relativePath,
                parentId = mf.parentId,
                depth = mf.depth,
                totalBytes = mf.rolledBytes,
                directFileCount = mf.directFileCount,
                recursiveFileCount = mf.rolledFileCount,
                directFolderCount = mf.directFolderCount,
                recursiveFolderCount = mf.rolledFolderCount,
                categoryBytes = mf.rolledCategoryBytes,
                childFolderIds = mf.childFolderIds.toList(),
                childFileIds = mf.childFileIds.toList(),
                isReadable = mf.isReadable,
            )
        }

        val rootTotal = rebuiltFolders[result.rootFolderId]?.totalBytes ?: 0L
        val updatedSource = result.source.copy(
            lastTotalBytes = rootTotal,
            lastFileCount = remainingFiles.size,
        )

        return buildScanResult(
            source = updatedSource,
            rootFolderId = result.rootFolderId,
            folders = rebuiltFolders,
            files = remainingFiles,
            scannedAtMillis = result.scannedAtMillis,
            skippedCount = result.skippedCount,
            alreadySortedBySizeDesc = true,
        )
    }

    internal fun buildScanResult(
        source: ScannedSource,
        rootFolderId: String,
        folders: Map<String, FolderNode>,
        files: List<FileEntry>,
        scannedAtMillis: Long,
        skippedCount: Int,
        alreadySortedBySizeDesc: Boolean = false,
    ): StorageScanResult {
        val categories = FileCategory.entries
        val catBytes = LongArray(categories.size)
        val catCounts = IntArray(categories.size)
        val catLargest = arrayOfNulls<FileEntry>(categories.size)
        val top5Heap = java.util.PriorityQueue<FileEntry>(6, compareBy { it.sizeBytes })
        var largeCount = 0
        var largeBytes = 0L
        var computedTotal = 0L

        for (file in files) {
            val size = file.sizeBytes
            computedTotal += size
            val idx = file.category.ordinal
            catBytes[idx] += size
            catCounts[idx]++
            val prevLargest = catLargest[idx]
            if (prevLargest == null || size > prevLargest.sizeBytes) {
                catLargest[idx] = file
            }
            if (size >= LARGE_FILE_THRESHOLD_BYTES) {
                largeCount++
                largeBytes += size
            }
            if (top5Heap.size < 5) {
                top5Heap.add(file)
            } else if (size > (top5Heap.peek()?.sizeBytes ?: 0L)) {
                top5Heap.poll()
                top5Heap.add(file)
            }
        }

        val totalBytes = folders[rootFolderId]?.totalBytes ?: computedTotal
        val sortedBySize = if (alreadySortedBySizeDesc) files else files.sortedByDescending { it.sizeBytes }
        val top5 = top5Heap.toList().sortedByDescending { it.sizeBytes }
        val largestFileSize = top5.firstOrNull()?.sizeBytes ?: 0L

        val categorySummaries = categories.map { cat ->
            val idx = cat.ordinal
            val bytes = catBytes[idx]
            val count = catCounts[idx]
            CategorySummary(
                category = cat,
                totalBytes = bytes,
                fileCount = count,
                averageBytes = if (count > 0) bytes / count else 0L,
                shareFraction = if (totalBytes > 0L) (bytes.toDouble() / totalBytes.toDouble()).toFloat() else 0f,
                largestFile = catLargest[idx],
            )
        }.sortedByDescending { it.totalBytes }

        val insight = computeInsight(
            totalFileCount = sortedBySize.size,
            top5 = top5,
            largeCount = largeCount,
            largeBytes = largeBytes,
            categories = categorySummaries,
            totalBytes = totalBytes,
        )

        return StorageScanResult(
            source = source,
            rootFolderId = rootFolderId,
            totalBytes = totalBytes,
            totalFiles = sortedBySize.size,
            totalFolders = (folders.size - 1).coerceAtLeast(0),
            scannedAtMillis = scannedAtMillis,
            folders = folders,
            files = sortedBySize,
            categorySummaries = categorySummaries,
            largestFileSize = largestFileSize,
            insight = insight,
            skippedCount = skippedCount,
        )
    }

    private fun computeInsight(
        totalFileCount: Int,
        top5: List<FileEntry>,
        largeCount: Int,
        largeBytes: Long,
        categories: List<CategorySummary>,
        totalBytes: Long,
    ): StorageInsight? {
        if (totalFileCount == 0 || top5.isEmpty() || totalBytes <= 0L) return null
        val topCategory = categories.firstOrNull { it.totalBytes > 0L }
        val top5Bytes = top5.sumOf { it.sizeBytes }
        val top5Share = top5Bytes.toFloat() / totalBytes.toFloat()

        return if (totalFileCount >= 10 && top5Share >= 0.45f) {
            StorageInsight(
                title = "Top 5 files use ${FormatUtils.formatPercent(top5Share)} of space",
                subtitle = "${FormatUtils.formatBytes(top5Bytes)} across your 5 largest items. Tap Files to review them.",
                accentCategory = top5.first().category,
                targetCategory = top5.first().category,
            )
        } else if (topCategory != null && topCategory.shareFraction >= 0.35f) {
            StorageInsight(
                title = "${labelForInsight(topCategory.category)} take ${FormatUtils.formatPercent(topCategory.shareFraction)} of this scan",
                subtitle = "${topCategory.fileCount} files totaling ${FormatUtils.formatBytes(topCategory.totalBytes)}. Largest is ${FormatUtils.formatBytes(topCategory.largestFile?.sizeBytes ?: 0L)}.",
                accentCategory = topCategory.category,
                targetCategory = topCategory.category,
            )
        } else if (largeCount > 0) {
            StorageInsight(
                title = "$largeCount files over 50 MB found",
                subtitle = "${FormatUtils.formatBytes(largeBytes)} total in large items ready to review.",
                accentCategory = FileCategory.OTHER,
                targetCategory = null,
            )
        } else {
            null
        }
    }

    private fun labelForInsight(category: FileCategory): String = when (category) {
        FileCategory.VIDEOS -> "Videos"
        FileCategory.IMAGES -> "Images"
        FileCategory.AUDIO -> "Audio files"
        FileCategory.DOCUMENTS -> "Documents"
        FileCategory.ARCHIVES -> "Archives"
        FileCategory.APPS -> "App packages"
        FileCategory.OTHER -> "Other files"
    }

    private class MutableFolder(
        val id: String,
        val documentId: String,
        val uriString: String,
        val name: String,
        val relativePath: String,
        val parentId: String?,
        val depth: Int,
        var totalBytes: Long = 0L,
        var directFileCount: Int = 0,
        var directFolderCount: Int = 0,
        val categoryBytes: MutableMap<FileCategory, Long> = mutableMapOf(),
        val childFolderIds: MutableList<String> = mutableListOf(),
        val childFileIds: MutableList<String> = mutableListOf(),
        var rolledBytes: Long = 0L,
        var rolledFileCount: Int = 0,
        var rolledFolderCount: Int = 0,
        var rolledCategoryBytes: Map<FileCategory, Long> = emptyMap(),
        var isReadable: Boolean = true,
    )
}
