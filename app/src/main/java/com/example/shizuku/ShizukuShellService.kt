package com.example.shizuku

import android.os.Build
import android.os.Process
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell (UID 2000) or root (UID 0) process.
 *
 * Security hardening:
 * - Zero `sh -c` arbitrary command execution: only narrowly scoped typed AIDL operations.
 * - Subprocess calls pass explicit argv arrays with strict validation, bounded stderr capture,
 *   process timeouts, and explicit truncation markers.
 * - All delete/read targets are canonicalized before guardrail validation to block `//`, `/./`,
 *   `/../`, and symlink escapes.
 * - All line-based Binder responses escape `\`, `\t`, `\n`, and `\r` via [ShizukuWireCodec].
 */
class ShizukuShellService : com.example.IShellService.Stub() {

    companion object {
        internal const val MAX_SCAN_DEPTH = 36
        private const val MAX_CHUNK_CHARS = 180_000
        private const val MAX_LIST_CHARS = 250_000
        private const val MAX_EXEC_STDOUT_CHARS = 300_000
        private const val MAX_EXEC_STDERR_CHARS = 8_192
        private const val MAX_PREVIEW_ENTRIES = 4_000

        private val protectedExactPaths = setOf(
            "", "/", "/system", "/data", "/data/data", "/data/user", "/data/user/0",
            "/storage", "/storage/emulated", "/storage/emulated/0", "/sdcard",
            "/storage/self", "/storage/self/primary",
            "/storage/emulated/0/Android", "/storage/emulated/0/Android/data",
            "/storage/emulated/0/Android/obb", "/storage/emulated/0/Android/media",
            "/sdcard/Android", "/sdcard/Android/data", "/sdcard/Android/obb",
            "/sdcard/Android/media",
        )

        private val primaryStorageRoots = listOf(
            "/storage/emulated/0",
            "/sdcard",
            "/storage/self/primary",
        )

        internal fun defaultCanonicalResolver(path: String): String? {
            return try {
                File(path).canonicalPath
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }

        private val MULTI_SLASH_REGEX = Regex("/+")

        private fun normalizeSlashes(raw: String): String {
            return raw.trim()
                .replace(MULTI_SLASH_REGEX, "/")
                .trimEnd('/')
        }

        private data class EntryStat(
            val isDirectory: Boolean,
            val isRegularFile: Boolean,
            val isSymlink: Boolean,
            val sizeBytes: Long,
            val lastModifiedMillis: Long,
            val fileKey: Any? = null,
        )

        private fun readEntryStat(file: File): EntryStat? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                return try {
                    val attrs = Files.readAttributes(
                        file.toPath(),
                        BasicFileAttributes::class.java,
                        LinkOption.NOFOLLOW_LINKS,
                    )
                    EntryStat(
                        isDirectory = attrs.isDirectory,
                        isRegularFile = attrs.isRegularFile,
                        isSymlink = attrs.isSymbolicLink,
                        sizeBytes = attrs.size().coerceAtLeast(0L),
                        lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                        fileKey = attrs.fileKey(),
                    )
                } catch (_: Exception) {
                    null
                }
            }
            return try {
                val isDir = file.isDirectory
                val isFile = !isDir && file.isFile
                EntryStat(
                    isDirectory = isDir,
                    isRegularFile = isFile,
                    isSymlink = false,
                    sizeBytes = if (isFile) file.length().coerceAtLeast(0L) else 0L,
                    lastModifiedMillis = if (isFile) file.lastModified() else 0L,
                )
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Validates that [rawPath] resolves canonically inside user storage (`/storage/` or `/sdcard/`)
         * and is NOT a protected root or Android container directory. Fails closed on errors.
         */
        internal fun isAllowedDeleteTarget(
            rawPath: String,
            canonicalResolver: (String) -> String? = ::defaultCanonicalResolver,
        ): Boolean {
            if (rawPath.isBlank() ||
                '\u0000' in rawPath ||
                '\n' in rawPath ||
                '\r' in rawPath ||
                '\t' in rawPath
            ) {
                return false
            }
            val normalizedInput = normalizeSlashes(rawPath)
            if (normalizedInput.isEmpty() || normalizedInput in protectedExactPaths) return false
            if (!normalizedInput.startsWith("/storage/") && !normalizedInput.startsWith("/sdcard/")) return false

            val resolved = canonicalResolver(normalizedInput) ?: return false
            if (resolved.isBlank()) return false
            val canonical = normalizeSlashes(resolved)
            if (canonical.isEmpty() || canonical in protectedExactPaths) return false
            return canonical.startsWith("/storage/") || canonical.startsWith("/sdcard/")
        }

        internal fun isAllowedReadPath(
            rawPath: String,
            canonicalResolver: (String) -> String? = ::defaultCanonicalResolver,
        ): Boolean {
            if (rawPath.isBlank() || '\u0000' in rawPath) return false
            val normalizedInput = normalizeSlashes(rawPath)
            val resolved = canonicalResolver(normalizedInput) ?: return false
            val canonical = normalizeSlashes(resolved)
            if (canonical == "/storage/emulated/0" || canonical == "/sdcard" || canonical == "/storage/self/primary") {
                return true
            }
            return canonical.startsWith("/storage/") || canonical.startsWith("/sdcard/")
        }
    }

    private data class ExecResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        val truncated: Boolean,
        val timedOut: Boolean,
    )

    private val scanIdGen = AtomicInteger(1)
    private val activeScans = ConcurrentHashMap<Int, ScanCursor>()

    private class ScanCursor(
        rootDir: File,
        val maxDepth: Int = MAX_SCAN_DEPTH,
    ) {
        val dirStack = ArrayDeque<Pair<File, Int>>()
        val visitedKeys = HashSet<Any>(1024)
        var pendingFiles: Iterator<EntryPayload> = emptyList<EntryPayload>().iterator()

        init {
            dirStack.addLast(rootDir to 0)
        }
    }

    private data class EntryPayload(
        val absolutePath: String,
        val sizeBytes: Long,
        val lastModifiedMillis: Long,
    )

    override fun destroy() {
        activeScans.clear()
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    private fun resolveReadablePrimaryRoot(): File? {
        for (candidate in primaryStorageRoots) {
            val dir = File(candidate)
            val readable = try {
                dir.exists() && dir.isDirectory && dir.listFiles() != null
            } catch (_: Exception) {
                false
            }
            if (readable) return dir
        }
        return null
    }

    private fun runArgv(
        argv: Array<String>,
        timeoutSeconds: Long,
        maxStdoutChars: Int = MAX_EXEC_STDOUT_CHARS,
    ): ExecResult {
        return try {
            val process = ProcessBuilder(*argv).start()
            val stderrBuf = StringBuilder()
            val errThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.errorStream)).use { reader ->
                        val chunk = CharArray(1024)
                        while (stderrBuf.length < MAX_EXEC_STDERR_CHARS) {
                            val read = reader.read(chunk, 0, minOf(chunk.size, MAX_EXEC_STDERR_CHARS - stderrBuf.length))
                            if (read <= 0) break
                            stderrBuf.append(chunk, 0, read)
                        }
                        // Drain remaining bytes so the subprocess cannot block on a full pipe
                        while (reader.read(chunk) > 0) {
                            // discard beyond stderr cap
                        }
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }

            var truncated = false
            val stdout = BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                while (sb.length < maxStdoutChars) {
                    val read = reader.read(buf, 0, minOf(buf.size, maxStdoutChars - sb.length))
                    if (read <= 0) break
                    sb.append(buf, 0, read)
                }
                if (sb.length >= maxStdoutChars) {
                    val extra = CharArray(1)
                    if (reader.read(extra) > 0) {
                        truncated = true
                        val drain = CharArray(8192)
                        while (reader.read(drain) > 0) {
                            // drain remaining stdout so waitFor exits promptly
                        }
                    }
                }
                sb.toString()
            }

            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                runCatching { errThread.join(300) }
                return ExecResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = "Timed out after ${timeoutSeconds}s",
                    truncated = false,
                    timedOut = true,
                )
            }
            runCatching { errThread.join(500) }
            ExecResult(
                exitCode = process.exitValue(),
                stdout = stdout,
                stderr = stderrBuf.toString().trim(),
                truncated = truncated,
                timedOut = false,
            )
        } catch (e: Exception) {
            ExecResult(
                exitCode = -1,
                stdout = "",
                stderr = e.message ?: e.javaClass.simpleName,
                truncated = false,
                timedOut = false,
            )
        }
    }

    override fun listPackages(): String {
        val result = runArgv(arrayOf("pm", "list", "packages"), timeoutSeconds = 15L)
        if (result.timedOut) return "${ShizukuWireCodec.ERROR_PREFIX}timeout"
        if (result.exitCode != 0) {
            val detail = result.stderr.ifBlank { "exit ${result.exitCode}" }
            return "${ShizukuWireCodec.ERROR_PREFIX}$detail"
        }
        return if (result.truncated) {
            "${result.stdout}\n${ShizukuWireCodec.TRUNCATED_MARKER}"
        } else {
            result.stdout
        }
    }

    override fun getDiskStats(): String {
        val result = runArgv(arrayOf("dumpsys", "diskstats"), timeoutSeconds = 20L)
        if (result.timedOut) return "${ShizukuWireCodec.ERROR_PREFIX}timeout"
        if (result.exitCode != 0) {
            val detail = result.stderr.ifBlank { "exit ${result.exitCode}" }
            return "${ShizukuWireCodec.ERROR_PREFIX}$detail"
        }
        return if (result.truncated) {
            "${result.stdout}\n${ShizukuWireCodec.TRUNCATED_MARKER}"
        } else {
            result.stdout
        }
    }

    override fun trimCaches(targetBytes: Long): Boolean {
        val safeTarget = targetBytes.coerceIn(1L, 1_000_000_000_000L)
        val result = runArgv(arrayOf("pm", "trim-caches", safeTarget.toString()), timeoutSeconds = 30L)
        return !result.timedOut && result.exitCode == 0
    }

    override fun forceStopPackage(packageName: String): Boolean {
        if (!ShizukuWireCodec.isValidPackageName(packageName)) return false
        val result = runArgv(arrayOf("am", "force-stop", packageName), timeoutSeconds = 10L)
        return !result.timedOut && result.exitCode == 0
    }

    override fun uninstallPackage(packageName: String): Boolean {
        if (!ShizukuWireCodec.isValidPackageName(packageName)) return false
        val result = runArgv(arrayOf("pm", "uninstall", packageName), timeoutSeconds = 30L)
        return !result.timedOut &&
            result.exitCode == 0 &&
            result.stdout.contains("Success", ignoreCase = true)
    }

    override fun clearExternalAppCache(packageName: String): Boolean {
        if (!ShizukuWireCodec.isValidPackageName(packageName)) return false
        val root = resolveReadablePrimaryRoot() ?: return false
        val expectedParent = try {
            File(root, "Android/data/$packageName").canonicalPath
        } catch (_: Exception) {
            return false
        }
        val cacheDir = File(root, "Android/data/$packageName/cache")
        if (!cacheDir.exists()) return true
        val cacheCanonical = try {
            cacheDir.canonicalPath
        } catch (_: Exception) {
            return false
        }
        if (cacheCanonical != "$expectedParent/cache" || !isAllowedDeleteTarget(cacheCanonical)) {
            return false
        }
        return try {
            val children = cacheDir.listFiles() ?: return false
            var allOk = true
            for (child in children) {
                val childCanonical = try {
                    child.canonicalPath
                } catch (_: Exception) {
                    allOk = false
                    continue
                }
                if (!childCanonical.startsWith("$cacheCanonical/")) {
                    allOk = false
                    continue
                }
                if (!child.deleteRecursively()) {
                    allOk = false
                }
            }
            allOk
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveDirVisitKey(dir: File, stat: EntryStat?, depth: Int): Any {
        if (stat?.fileKey != null) return stat.fileKey
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || depth == 0 || stat?.isSymlink == true) {
            return defaultCanonicalResolver(dir.absolutePath) ?: dir.absolutePath
        }
        return defaultCanonicalResolver(dir.absolutePath) ?: dir.absolutePath
    }

    private fun forEachChildFile(dir: File, action: (File) -> Unit): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return try {
                Files.newDirectoryStream(dir.toPath()).use { stream ->
                    for (entry in stream) {
                        action(entry.toFile())
                    }
                }
                true
            } catch (_: Exception) {
                false
            }
        }
        val children = try {
            dir.listFiles()
        } catch (_: Exception) {
            null
        } ?: return false
        for (c in children) action(c)
        return true
    }

    private fun computeDirectoryBytes(root: File): Long {
        val rootStat = readEntryStat(root) ?: return 0L
        if (rootStat.isRegularFile) return rootStat.sizeBytes
        if (!rootStat.isDirectory) return 0L
        val stack = ArrayDeque<Pair<File, Int>>()
        val visited = HashSet<Any>(128)
        stack.addLast(root to 0)
        var total = 0L
        while (stack.isNotEmpty()) {
            val (dir, depth) = stack.pollLast() ?: break
            val dirStat = readEntryStat(dir)
            val dirKey = resolveDirVisitKey(dir, dirStat, depth)
            if (!visited.add(dirKey)) continue
            val nextDepth = depth + 1
            forEachChildFile(dir) { c ->
                val stat = readEntryStat(c) ?: return@forEachChildFile
                if (stat.isSymlink) return@forEachChildFile
                if (stat.isDirectory) {
                    if (nextDepth <= MAX_SCAN_DEPTH) stack.addLast(c to nextDepth)
                } else if (stat.isRegularFile) {
                    total += stat.sizeBytes
                }
            }
        }
        return total
    }

    override fun getDirectoryPreview(path: String): String {
        if (!isAllowedReadPath(path)) return "${ShizukuWireCodec.ERROR_PREFIX}disallowed path"
        return try {
            val root = File(normalizeSlashes(path))
            val rootStat = readEntryStat(root) ?: return ""
            if (!rootStat.isDirectory) return ""

            var latestMod = rootStat.lastModifiedMillis
            val topFiles = java.util.PriorityQueue<Pair<String, Long>>(4, compareBy { it.second })
            val stack = ArrayDeque<Pair<File, Int>>()
            val visited = HashSet<Any>(64)
            stack.addLast(root to 0)
            var visitedEntries = 0

            while (stack.isNotEmpty() && visitedEntries < MAX_PREVIEW_ENTRIES) {
                val (dir, depth) = stack.pollLast() ?: break
                val dirStat = readEntryStat(dir)
                val key = resolveDirVisitKey(dir, dirStat, depth)
                if (!visited.add(key)) continue
                if (dirStat != null && dirStat.lastModifiedMillis > latestMod) {
                    latestMod = dirStat.lastModifiedMillis
                }
                val nextDepth = depth + 1
                forEachChildFile(dir) { c ->
                    if (visitedEntries >= MAX_PREVIEW_ENTRIES) return@forEachChildFile
                    visitedEntries++
                    val stat = readEntryStat(c) ?: return@forEachChildFile
                    if (stat.isSymlink) return@forEachChildFile
                    if (stat.lastModifiedMillis > latestMod) {
                        latestMod = stat.lastModifiedMillis
                    }
                    if (stat.isDirectory) {
                        if (nextDepth <= MAX_SCAN_DEPTH) stack.addLast(c to nextDepth)
                    } else if (stat.isRegularFile) {
                        val size = stat.sizeBytes
                        if (topFiles.size < 3) {
                            topFiles.add(c.name to size)
                        } else if (size > (topFiles.peek()?.second ?: 0L)) {
                            topFiles.poll()
                            topFiles.add(c.name to size)
                        }
                    }
                }
            }

            val sortedTop = topFiles.toList().sortedByDescending { it.second }
            buildString {
                append(ShizukuWireCodec.encodeRecord("M", latestMod.toString())).append('\n')
                for ((name, size) in sortedTop) {
                    append(ShizukuWireCodec.encodeRecord("F", size.toString(), name)).append('\n')
                }
            }
        } catch (e: Exception) {
            "${ShizukuWireCodec.ERROR_PREFIX}${e.message ?: e.javaClass.simpleName}"
        }
    }

    override fun getDirectorySizeBytes(path: String): Long {
        if (!isAllowedReadPath(path)) return -1L
        return try {
            val target = File(normalizeSlashes(path))
            if (!target.exists() || !target.isDirectory) return -1L
            computeDirectoryBytes(target)
        } catch (_: Exception) {
            -1L
        }
    }

    override fun listSubdirectorySizes(parentPath: String): String {
        if (!isAllowedReadPath(parentPath)) return "${ShizukuWireCodec.ERROR_PREFIX}disallowed path"
        return try {
            val parent = File(normalizeSlashes(parentPath))
            if (!parent.exists() || !parent.isDirectory) return ""
            val children = parent.listFiles() ?: return "${ShizukuWireCodec.ERROR_PREFIX}unreadable"
            val sb = StringBuilder()
            var truncated = false
            for (child in children) {
                if (!child.isDirectory) continue
                if (sb.length >= MAX_LIST_CHARS) {
                    truncated = true
                    break
                }
                val size = computeDirectoryBytes(child)
                sb.append(
                    ShizukuWireCodec.encodeRecord(
                        child.name,
                        child.absolutePath,
                        size.toString(),
                    )
                ).append('\n')
            }
            if (truncated) sb.append(ShizukuWireCodec.TRUNCATED_MARKER).append('\n')
            sb.toString()
        } catch (e: Exception) {
            "${ShizukuWireCodec.ERROR_PREFIX}${e.message ?: e.javaClass.simpleName}"
        }
    }

    override fun listExternalCacheSizes(): String {
        val root = resolveReadablePrimaryRoot() ?: return "${ShizukuWireCodec.ERROR_PREFIX}storage unavailable"
        val dataDir = File(root, "Android/data")
        if (!dataDir.exists() || !dataDir.isDirectory) return ""
        return try {
            val appDirs = dataDir.listFiles() ?: return "${ShizukuWireCodec.ERROR_PREFIX}unreadable"
            val sb = StringBuilder()
            var truncated = false
            for (appDir in appDirs) {
                if (!appDir.isDirectory) continue
                val pkg = appDir.name
                if (!ShizukuWireCodec.isValidPackageName(pkg)) continue
                val cacheDir = File(appDir, "cache")
                if (!cacheDir.exists() || !cacheDir.isDirectory) continue
                val bytes = computeDirectoryBytes(cacheDir)
                if (bytes <= 0L) continue
                if (sb.length >= MAX_LIST_CHARS) {
                    truncated = true
                    break
                }
                sb.append(ShizukuWireCodec.encodeRecord(pkg, bytes.toString())).append('\n')
            }
            if (truncated) sb.append(ShizukuWireCodec.TRUNCATED_MARKER).append('\n')
            sb.toString()
        } catch (e: Exception) {
            "${ShizukuWireCodec.ERROR_PREFIX}${e.message ?: e.javaClass.simpleName}"
        }
    }

    override fun startScan(rootPath: String): Int {
        val clean = rootPath.trim().trimEnd('/').ifEmpty { "/" }
        val candidates = if (clean in primaryStorageRoots) {
            (listOf(clean) + primaryStorageRoots).distinct()
        } else {
            listOf(clean)
        }

        var chosen: File? = null
        var fallback: File? = null
        for (candidate in candidates) {
            if (!isAllowedReadPath(candidate)) continue
            val dir = File(candidate)
            val existsDir = try {
                dir.exists() && dir.isDirectory
            } catch (_: Exception) {
                false
            }
            if (!existsDir) continue
            if (fallback == null) fallback = dir
            val readable = try {
                dir.listFiles() != null
            } catch (_: Exception) {
                false
            }
            if (readable) {
                chosen = dir
                break
            }
        }
        val target = chosen ?: fallback ?: return -1

        val id = scanIdGen.getAndIncrement()
        activeScans[id] = ScanCursor(target)
        return id
    }

    override fun nextScanChunk(scanId: Int, maxLines: Int): String {
        val cursor = activeScans[scanId] ?: return ShizukuWireCodec.EOF_MARKER
        val limitLines = maxLines.coerceIn(100, 2000)
        val sb = StringBuilder(minOf(MAX_CHUNK_CHARS, 32_768))
        var emitted = 0

        synchronized(cursor) {
            while (emitted < limitLines && sb.length < MAX_CHUNK_CHARS - 1024) {
                if (cursor.pendingFiles.hasNext()) {
                    val file = try {
                        cursor.pendingFiles.next()
                    } catch (_: Exception) {
                        continue
                    }
                    sb.append(
                        ShizukuWireCodec.encodeRecord(
                            "F",
                            file.sizeBytes.toString(),
                            file.lastModifiedMillis.toString(),
                            file.absolutePath,
                        )
                    ).append('\n')
                    emitted++
                } else {
                    val nextEntry = cursor.dirStack.pollLast() ?: break
                    val dir = nextEntry.first
                    val depth = nextEntry.second
                    val dirStat = readEntryStat(dir)
                    val dirKey = resolveDirVisitKey(dir, dirStat, depth)
                    if (!cursor.visitedKeys.add(dirKey)) continue

                    val dirs = ArrayList<File>()
                    val files = ArrayList<EntryPayload>()
                    val nextDepth = depth + 1
                    val readable = forEachChildFile(dir) { c ->
                        val stat = readEntryStat(c) ?: return@forEachChildFile
                        if (stat.isSymlink) return@forEachChildFile
                        if (stat.isDirectory) {
                            if (nextDepth <= cursor.maxDepth) dirs.add(c)
                        } else if (stat.isRegularFile) {
                            files.add(EntryPayload(c.absolutePath, stat.sizeBytes, stat.lastModifiedMillis))
                        }
                    }
                    if (!readable) {
                        sb.append(
                            ShizukuWireCodec.encodeRecord("U", "0", "0", dir.absolutePath)
                        ).append('\n')
                        emitted++
                        continue
                    }

                    sb.append(
                        ShizukuWireCodec.encodeRecord("D", "0", "0", dir.absolutePath)
                    ).append('\n')
                    emitted++

                    for (d in dirs) {
                        cursor.dirStack.addLast(d to nextDepth)
                    }
                    if (files.isNotEmpty()) {
                        cursor.pendingFiles = files.iterator()
                    }
                }
            }

            if (emitted == 0 && !cursor.pendingFiles.hasNext() && cursor.dirStack.isEmpty()) {
                activeScans.remove(scanId)
                return ShizukuWireCodec.EOF_MARKER
            }
        }
        return sb.toString()
    }

    override fun closeScan(scanId: Int) {
        activeScans.remove(scanId)
    }

    override fun deletePath(path: String): Boolean {
        if (!isAllowedDeleteTarget(path)) return false
        return try {
            val target = File(normalizeSlashes(path))
            if (!target.exists()) return true
            target.deleteRecursively()
        } catch (_: Exception) {
            false
        }
    }

    override fun deleteEmptyDirectory(path: String): Boolean {
        if (!isAllowedDeleteTarget(path)) return false
        return try {
            val target = File(normalizeSlashes(path))
            if (!target.exists()) return true
            if (!target.isDirectory) return false
            val children = target.listFiles() ?: return false
            if (children.isNotEmpty()) return false
            target.delete()
        } catch (_: Exception) {
            false
        }
    }

    override fun listDirectory(path: String): String {
        if (!isAllowedReadPath(path)) return "${ShizukuWireCodec.ERROR_PREFIX}disallowed path"
        return try {
            val dir = File(normalizeSlashes(path))
            if (!dir.exists() || !dir.isDirectory) return ""
            val children = dir.listFiles() ?: return "${ShizukuWireCodec.ERROR_PREFIX}unreadable"
            buildString {
                var truncated = false
                for (f in children) {
                    if (length >= MAX_LIST_CHARS) {
                        truncated = true
                        break
                    }
                    val kind = if (f.isDirectory) "D" else "F"
                    val size = if (f.isDirectory) 0L else f.length().coerceAtLeast(0L)
                    append(
                        ShizukuWireCodec.encodeRecord(
                            kind,
                            size.toString(),
                            f.lastModified().toString(),
                            f.name,
                        )
                    ).append('\n')
                }
                if (truncated) {
                    append(ShizukuWireCodec.TRUNCATED_MARKER).append('\n')
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    override fun pathExists(path: String): Boolean {
        if (!isAllowedReadPath(path)) return false
        return try {
            File(normalizeSlashes(path)).exists()
        } catch (_: Exception) {
            false
        }
    }
}
