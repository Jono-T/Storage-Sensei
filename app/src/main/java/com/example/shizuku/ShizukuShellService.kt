package com.example.shizuku

import android.os.Process
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell (UID 2000) or root (UID 0) process.
 * Uses native File traversal + chunked AIDL pagination so it works identically on every Android
 * version (no GNU/toybox `find -printf` bugs) and never hits Binder TransactionTooLargeException.
 */
class ShizukuShellService : com.example.IShellService.Stub() {

    companion object {
        private val protectedExactPaths = setOf(
            "", "/", "/system", "/data", "/data/data", "/data/user", "/data/user/0",
            "/storage", "/storage/emulated", "/storage/emulated/0", "/sdcard",
            "/storage/self", "/storage/self/primary",
            "/storage/emulated/0/Android", "/storage/emulated/0/Android/data",
            "/storage/emulated/0/Android/obb", "/storage/emulated/0/Android/media",
            "/sdcard/Android", "/sdcard/Android/data", "/sdcard/Android/obb",
            "/sdcard/Android/media",
        )

        internal fun isAllowedDeleteTarget(rawPath: String): Boolean {
            val normalized = rawPath.trim().trimEnd('/')
            if (normalized in protectedExactPaths) return false
            if (normalized.contains("/../") || normalized.endsWith("/..")) return false
            return normalized.startsWith("/storage/") || normalized.startsWith("/sdcard/")
        }
    }

    private val scanIdGen = AtomicInteger(1)
    private val activeScans = ConcurrentHashMap<Int, ScanCursor>()

    private class ScanCursor(
        rootDir: File,
        val maxDepth: Int = 36,
    ) {
        val dirStack = ArrayDeque<Pair<File, Int>>()
        val visitedCanonical = HashSet<String>(1024)
        var pendingFiles: Iterator<File> = emptyList<File>().iterator()

        init {
            dirStack.addLast(rootDir to 0)
        }
    }

    override fun destroy() {
        activeScans.clear()
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun startScan(rootPath: String): Int {
        val clean = rootPath.trim().trimEnd('/').ifEmpty { "/" }
        val candidates = if (clean == "/storage/emulated/0" || clean == "/sdcard" || clean == "/storage/self/primary") {
            listOf(clean, "/storage/emulated/0", "/sdcard", "/storage/self/primary").distinct()
        } else {
            listOf(clean)
        }

        var chosen: File? = null
        var fallback: File? = null
        for (candidate in candidates) {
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
        val cursor = activeScans[scanId] ?: return "__EOF__"
        val limitLines = maxLines.coerceIn(100, 2000)
        // Strict Binder-safe UTF-16 budget (~180 KB chars => ~360 KB wire, well below 1 MB Binder cap)
        val maxChars = 180_000
        val sb = StringBuilder(minOf(maxChars, 32_768))
        var emitted = 0

        synchronized(cursor) {
            while (emitted < limitLines && sb.length < maxChars - 1024) {
                if (cursor.pendingFiles.hasNext()) {
                    val file = try {
                        cursor.pendingFiles.next()
                    } catch (_: Exception) {
                        continue
                    }
                    try {
                        if (file.isFile) {
                            sb.append("F\t")
                                .append(file.length().coerceAtLeast(0L))
                                .append('\t')
                                .append(file.lastModified())
                                .append('\t')
                                .append(file.absolutePath)
                                .append('\n')
                            emitted++
                        }
                    } catch (_: Exception) {
                        // Skip unreadable entry and keep scanning
                    }
                } else {
                    val nextEntry = cursor.dirStack.pollLast() ?: break
                    val dir = nextEntry.first
                    val depth = nextEntry.second
                    val canonical = try {
                        dir.canonicalPath
                    } catch (_: Exception) {
                        dir.absolutePath
                    }
                    if (!cursor.visitedCanonical.add(canonical)) continue
                    val children = try {
                        dir.listFiles()
                    } catch (_: Exception) {
                        null
                    }
                    if (children == null) {
                        // Emit explicit unreadable marker so callers never treat it as empty
                        sb.append("U\t0\t0\t").append(dir.absolutePath).append('\n')
                        emitted++
                        continue
                    }

                    // Emit folder marker so empty folders and root alias are always reported
                    sb.append("D\t0\t0\t").append(dir.absolutePath).append('\n')
                    emitted++

                    if (children.isNotEmpty()) {
                        val dirs = ArrayList<File>()
                        val files = ArrayList<File>()
                        for (c in children) {
                            try {
                                if (c.isDirectory) dirs.add(c) else if (c.isFile) files.add(c)
                            } catch (_: Exception) {
                            }
                        }
                        val nextDepth = depth + 1
                        if (nextDepth <= cursor.maxDepth) {
                            for (d in dirs) {
                                cursor.dirStack.addLast(d to nextDepth)
                            }
                        }
                        cursor.pendingFiles = files.iterator()
                    }
                }
            }

            if (emitted == 0 && !cursor.pendingFiles.hasNext() && cursor.dirStack.isEmpty()) {
                activeScans.remove(scanId)
                return "__EOF__"
            }
        }
        return sb.toString()
    }

    override fun closeScan(scanId: Int) {
        activeScans.remove(scanId)
    }

    override fun execCommand(command: String): String {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            // Drain stderr asynchronously so large error streams never deadlock waitFor()
            val errThread = Thread {
                runCatching { process.errorStream.use { it.readBytes() } }
            }.apply {
                isDaemon = true
                start()
            }
            val out = BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                // Keep strictly below Binder 1 MB transaction limit
                val maxChars = 300_000
                while (sb.length < maxChars) {
                    val read = reader.read(buf, 0, minOf(buf.size, maxChars - sb.length))
                    if (read <= 0) break
                    sb.append(buf, 0, read)
                }
                sb.toString()
            }
            process.waitFor()
            runCatching { errThread.join(500) }
            out
        } catch (e: Exception) {
            "ERR:${e.message}"
        }
    }

    override fun deletePath(path: String): Boolean {
        val normalized = path.trim().trimEnd('/')
        if (!isAllowedDeleteTarget(normalized)) return false
        return try {
            val target = File(normalized)
            if (!target.exists()) return true
            target.deleteRecursively()
        } catch (_: Exception) {
            false
        }
    }

    override fun deleteEmptyDirectory(path: String): Boolean {
        val normalized = path.trim().trimEnd('/')
        if (!isAllowedDeleteTarget(normalized)) return false
        return try {
            val target = File(normalized)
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
        return try {
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory) return ""
            val children = dir.listFiles() ?: return ""
            buildString {
                for (f in children) {
                    if (length > 250_000) break
                    val kind = if (f.isDirectory) "D" else "F"
                    val size = if (f.isDirectory) 0L else f.length()
                    append(kind)
                    append('\t')
                    append(size)
                    append('\t')
                    append(f.lastModified())
                    append('\t')
                    append(f.name)
                    append('\n')
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    override fun pathExists(path: String): Boolean {
        return try {
            File(path).exists()
        } catch (_: Exception) {
            false
        }
    }
}
