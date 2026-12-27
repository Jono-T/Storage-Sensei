package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import com.example.BuildConfig
import com.example.IShellService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

enum class ShizukuConnectionState {
    NOT_INSTALLED,
    STOPPED,
    PERMISSION_REQUIRED,
    CONNECTING,
    CONNECTED,
}

data class ShizukuStatus(
    val state: ShizukuConnectionState = ShizukuConnectionState.STOPPED,
    val uid: Int = -1,
    val version: Int = -1,
    val isServiceBound: Boolean = false,
) {
    val isReady: Boolean get() = state == ShizukuConnectionState.CONNECTED && isServiceBound
    val privilegeLabel: String
        get() = when (uid) {
            0 -> "Root (UID 0)"
            2000 -> "Shell (UID 2000)"
            else -> if (state == ShizukuConnectionState.CONNECTED) "Authorized" else "Inactive"
        }
}

data class DiskStatsBreakdown(
    val appSizeBytes: Long = 0L,
    val appDataBytes: Long = 0L,
    val appCacheBytes: Long = 0L,
    val photosBytes: Long = 0L,
    val videosBytes: Long = 0L,
    val audioBytes: Long = 0L,
    val downloadsBytes: Long = 0L,
    val systemBytes: Long = 0L,
    val otherBytes: Long = 0L,
    val packageNames: List<String> = emptyList(),
    val packageAppSizes: Map<String, Long> = emptyMap(),
    val packageDataSizes: Map<String, Long> = emptyMap(),
    val packageCacheSizes: Map<String, Long> = emptyMap(),
)

object ShizukuManager {

    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE_SHIZUKU = 4107
    private const val DISK_STATS_CACHE_TTL_MS = 25_000L

    private val APP_SIZE_REGEX = Regex("""^App Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val APP_DATA_SIZE_REGEX = Regex("""^App Data Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val APP_CACHE_SIZE_REGEX = Regex("""^App Cache Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val PHOTOS_SIZE_REGEX = Regex("""^Photos Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val VIDEOS_SIZE_REGEX = Regex("""^Videos Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val AUDIO_SIZE_REGEX = Regex("""^Audio Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val DOWNLOADS_SIZE_REGEX = Regex("""^Downloads Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val SYSTEM_SIZE_REGEX = Regex("""^System Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val OTHER_SIZE_REGEX = Regex("""^Other Size:\s*(\d+)""", RegexOption.MULTILINE)
    private val PKG_NAMES_REGEX = Regex("""^Package Names:\s*\[([^\]]*)\]""", RegexOption.MULTILINE)
    private val PKG_APP_SIZES_REGEX = Regex("""^App Sizes:\s*\[([^\]]*)\]""", RegexOption.MULTILINE)
    private val PKG_DATA_SIZES_REGEX = Regex("""^App Data Sizes:\s*\[([^\]]*)\]""", RegexOption.MULTILINE)
    private val PKG_CACHE_SIZES_REGEX = Regex("""^Cache Sizes:\s*\[([^\]]*)\]""", RegexOption.MULTILINE)

    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var shellService: IShellService? = null
    @Volatile
    private var cachedDiskStats: DiskStatsBreakdown? = null
    @Volatile
    private var cachedDiskStatsAtMs: Long = 0L
    private var listenersRegistered = false
    private var appContext: Context? = null

    fun invalidateDiskStatsCache() {
        cachedDiskStats = null
        cachedDiskStatsAtMs = 0L
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
        invalidateDiskStatsCache()
        refreshStatus()
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { code, grantResult ->
        if (code == REQUEST_CODE_SHIZUKU) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                bindUserService()
            } else {
                refreshStatus()
            }
        }
    }

    private val userServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null && service.pingBinder()) {
                shellService = IShellService.Stub.asInterface(service)
                _status.value = ShizukuStatus(
                    state = ShizukuConnectionState.CONNECTED,
                    uid = runCatching { Shizuku.getUid() }.getOrDefault(-1),
                    version = runCatching { Shizuku.getVersion() }.getOrDefault(-1),
                    isServiceBound = true,
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shellService = null
            refreshStatus()
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (!listenersRegistered) {
            listenersRegistered = true
            runCatching {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
            }
        }
        refreshStatus()
    }

    fun release() {
        val ctx = appContext
        if (listenersRegistered) {
            listenersRegistered = false
            runCatching {
                Shizuku.removeBinderReceivedListener(binderReceivedListener)
                Shizuku.removeBinderDeadListener(binderDeadListener)
                Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            }
        }
        if (ctx != null && shellService != null) {
            runCatching {
                Shizuku.unbindUserService(buildServiceArgs(ctx), userServiceConnection, true)
            }
        }
        shellService = null
    }

    fun isShizukuInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun refreshStatus() {
        val ctx = appContext ?: return
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            val installed = isShizukuInstalled(ctx)
            _status.value = ShizukuStatus(
                state = if (installed) ShizukuConnectionState.STOPPED else ShizukuConnectionState.NOT_INSTALLED,
                isServiceBound = false,
            )
            return
        }

        val version = runCatching { Shizuku.getVersion() }.getOrDefault(-1)
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!granted) {
            _status.value = ShizukuStatus(
                state = ShizukuConnectionState.PERMISSION_REQUIRED,
                version = version,
                isServiceBound = false,
            )
            return
        }

        if (shellService != null && runCatching { shellService!!.asBinder().pingBinder() }.getOrDefault(false)) {
            _status.value = ShizukuStatus(
                state = ShizukuConnectionState.CONNECTED,
                uid = runCatching { Shizuku.getUid() }.getOrDefault(-1),
                version = version,
                isServiceBound = true,
            )
        } else {
            bindUserService()
        }
    }

    fun requestPermissionOrConnect(context: Context) {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            if (isShizukuInstalled(context)) {
                runCatching {
                    val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
                    if (launch != null) context.startActivity(launch)
                }
            } else {
                runCatching {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://shizuku.rikka.app/"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            }
            return
        }

        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (granted) {
            bindUserService()
        } else {
            runCatching {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        }
    }

    private fun buildServiceArgs(context: Context): Shizuku.UserServiceArgs {
        return Shizuku.UserServiceArgs(ComponentName(context, ShizukuShellService::class.java))
            .daemon(false)
            .processNameSuffix("sensei_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private fun bindUserService() {
        val ctx = appContext ?: return
        _status.value = _status.value.copy(state = ShizukuConnectionState.CONNECTING)
        runCatching {
            Shizuku.bindUserService(buildServiceArgs(ctx), userServiceConnection)
        }.onFailure {
            refreshStatus()
        }
    }

    data class ChunkedScanOutcome(
        val ok: Boolean,
        val error: String? = null,
    )

    suspend fun scanDirectoryChunked(
        rootPath: String,
        onChunk: suspend (String) -> Boolean,
    ): ChunkedScanOutcome = withContext(Dispatchers.IO) {
        val svc = shellService
            ?: return@withContext ChunkedScanOutcome(false, "Shizuku service is not bound yet.")
        val scanId = try {
            svc.startScan(rootPath)
        } catch (e: android.os.DeadObjectException) {
            shellService = null
            refreshStatus()
            return@withContext ChunkedScanOutcome(false, "Shizuku service disconnected. Reconnecting…")
        } catch (e: Exception) {
            shellService = null
            refreshStatus()
            return@withContext ChunkedScanOutcome(
                false,
                "Shizuku service mismatch (${e.javaClass.simpleName}). Restart Shizuku or re-authorize.",
            )
        }
        if (scanId < 0) {
            return@withContext ChunkedScanOutcome(false, "Shizuku could not open $rootPath.")
        }
        try {
            while (true) {
                val chunk = try {
                    svc.nextScanChunk(scanId, 1200)
                } catch (e: android.os.DeadObjectException) {
                    shellService = null
                    refreshStatus()
                    return@withContext ChunkedScanOutcome(false, "Shizuku disconnected during scan.")
                } catch (e: Exception) {
                    return@withContext ChunkedScanOutcome(false, "Shizuku read error: ${e.message ?: e.javaClass.simpleName}")
                }
                if (chunk == null) {
                    return@withContext ChunkedScanOutcome(false, "Shizuku returned empty binder response.")
                }
                if (chunk == ShizukuWireCodec.EOF_MARKER) break
                if (chunk.isNotEmpty()) {
                    val keepGoing = onChunk(chunk)
                    if (!keepGoing) break
                }
            }
            ChunkedScanOutcome(true)
        } finally {
            runCatching { svc.closeScan(scanId) }
        }
    }

    suspend fun deletePath(path: String): Boolean = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext false
        val ok = runCatching { svc.deletePath(path) }.getOrDefault(false)
        if (ok) invalidateDiskStatsCache()
        ok
    }

    suspend fun deleteEmptyDirectory(path: String): Boolean = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext false
        val ok = runCatching { svc.deleteEmptyDirectory(path) }.getOrDefault(false)
        if (ok) invalidateDiskStatsCache()
        ok
    }

    suspend fun getDirectorySizeBytes(path: String): Long = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext -1L
        runCatching { svc.getDirectorySizeBytes(path) }.getOrDefault(-1L)
    }

    /**
     * Lists direct child directories with native recursive byte counts: (name, absolutePath, bytes).
     * Returns null if Shizuku fails or output was truncated.
     */
    suspend fun listSubdirectorySizes(parentPath: String): List<Triple<String, String, Long>>? =
        withContext(Dispatchers.IO) {
            val svc = shellService ?: return@withContext null
            val raw = runCatching { svc.listSubdirectorySizes(parentPath) }.getOrNull() ?: return@withContext null
            if (raw.startsWith(ShizukuWireCodec.ERROR_PREFIX)) return@withContext null
            if (raw.isBlank()) return@withContext emptyList()
            val out = mutableListOf<Triple<String, String, Long>>()
            for (line in raw.lineSequence()) {
                if (line.isBlank()) continue
                if (line == ShizukuWireCodec.TRUNCATED_MARKER) continue
                val parts = ShizukuWireCodec.decodeRecord(line, 3) ?: continue
                val size = parts[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                out.add(Triple(parts[0], parts[1], size))
            }
            out
        }

    data class DirectoryPreview(
        val lastModifiedMillis: Long,
        val largestFiles: List<Pair<String, Long>>,
    )

    suspend fun getDirectoryPreview(path: String): DirectoryPreview? = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext null
        val raw = runCatching { svc.getDirectoryPreview(path) }.getOrNull() ?: return@withContext null
        if (raw.isBlank() || raw.startsWith(ShizukuWireCodec.ERROR_PREFIX)) return@withContext null
        var lastMod = 0L
        val topFiles = mutableListOf<Pair<String, Long>>()
        for (line in raw.lineSequence()) {
            if (line.isBlank()) continue
            when {
                line.startsWith("M\t") -> {
                    val parts = ShizukuWireCodec.decodeRecord(line, 2) ?: continue
                    lastMod = parts[1].toLongOrNull() ?: 0L
                }
                line.startsWith("F\t") -> {
                    val parts = ShizukuWireCodec.decodeRecord(line, 3) ?: continue
                    val bytes = parts[1].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    topFiles.add(parts[2] to bytes)
                }
            }
        }
        DirectoryPreview(lastModifiedMillis = lastMod, largestFiles = topFiles)
    }

    suspend fun listExternalCacheSizes(): Map<String, Long>? = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext null
        val raw = runCatching { svc.listExternalCacheSizes() }.getOrNull() ?: return@withContext null
        if (raw.startsWith(ShizukuWireCodec.ERROR_PREFIX)) return@withContext null
        if (raw.isBlank()) return@withContext emptyMap()
        val map = HashMap<String, Long>()
        for (line in raw.lineSequence()) {
            if (line.isBlank() || line == ShizukuWireCodec.TRUNCATED_MARKER) continue
            val parts = ShizukuWireCodec.decodeRecord(line, 2) ?: continue
            val bytes = parts[1].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            if (bytes > 0L) map[parts[0]] = bytes
        }
        map
    }

    suspend fun listInstalledPackageSet(): Set<String>? = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext null
        val out = runCatching { svc.listPackages() }.getOrNull()
        parseInstalledPackages(out)
    }

    internal fun parseInstalledPackages(raw: String?): Set<String>? {
        if (raw.isNullOrBlank()) return null
        if (raw.trimStart().startsWith(ShizukuWireCodec.ERROR_PREFIX)) return null
        if (raw.contains(ShizukuWireCodec.TRUNCATED_MARKER)) return null
        val packages = raw.lineSequence()
            .mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("package:")) trimmed.removePrefix("package:").trim() else null
            }
            .filter { it.isNotBlank() }
            .toSet()
        return packages.ifEmpty { null }
    }

    suspend fun fetchDiskStats(forceRefresh: Boolean = false): DiskStatsBreakdown? = withContext(Dispatchers.IO) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!forceRefresh) {
            val cached = cachedDiskStats
            if (cached != null && now - cachedDiskStatsAtMs in 0..DISK_STATS_CACHE_TTL_MS) {
                return@withContext cached
            }
        }
        val svc = shellService ?: return@withContext null
        val raw = runCatching { svc.getDiskStats() }.getOrNull() ?: return@withContext null
        if (raw.isBlank() ||
            raw.startsWith(ShizukuWireCodec.ERROR_PREFIX) ||
            raw.contains(ShizukuWireCodec.TRUNCATED_MARKER)
        ) {
            return@withContext null
        }
        val parsed = parseDiskStats(raw)
        cachedDiskStats = parsed
        cachedDiskStatsAtMs = now
        parsed
    }

    suspend fun clearAppCacheViaShell(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!ShizukuWireCodec.isValidPackageName(packageName)) return@withContext false
        val svc = shellService ?: return@withContext false
        val ok = runCatching { svc.clearExternalAppCache(packageName) }.getOrDefault(false)
        if (ok) invalidateDiskStatsCache()
        ok
    }

    suspend fun trimAllCaches(targetBytes: Long = 100_000_000_000L): Boolean = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext false
        val ok = runCatching { svc.trimCaches(targetBytes) }.getOrDefault(false)
        if (ok) invalidateDiskStatsCache()
        ok
    }

    suspend fun forceStopPackage(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!ShizukuWireCodec.isValidPackageName(packageName)) return@withContext false
        val svc = shellService ?: return@withContext false
        runCatching { svc.forceStopPackage(packageName) }.getOrDefault(false)
    }

    suspend fun uninstallPackage(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!ShizukuWireCodec.isValidPackageName(packageName)) return@withContext false
        val svc = shellService ?: return@withContext false
        val ok = runCatching { svc.uninstallPackage(packageName) }.getOrDefault(false)
        if (ok) invalidateDiskStatsCache()
        ok
    }

    /**
     * Parses Android's `dumpsys diskstats` output into structured byte totals and per-app maps.
     */
    internal fun parseDiskStats(raw: String): DiskStatsBreakdown {
        fun extractLong(regex: Regex): Long =
            regex.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L

        fun extractStringList(regex: Regex): List<String> {
            val body = regex.find(raw)?.groupValues?.getOrNull(1) ?: return emptyList()
            if (body.isBlank()) return emptyList()
            return body.split(',')
                .map { it.trim().trim('"') }
                .filter { it.isNotBlank() }
        }

        fun extractLongList(regex: Regex): List<Long?> {
            val body = regex.find(raw)?.groupValues?.getOrNull(1) ?: return emptyList()
            if (body.isBlank()) return emptyList()
            return body.split(',')
                .map { it.trim().toLongOrNull() }
        }

        val pkgs = extractStringList(PKG_NAMES_REGEX)
        val appSizes = extractLongList(PKG_APP_SIZES_REGEX)
        val dataSizes = extractLongList(PKG_DATA_SIZES_REGEX)
        val cacheSizes = extractLongList(PKG_CACHE_SIZES_REGEX)

        val pkgAppMap = HashMap<String, Long>(pkgs.size)
        val pkgDataMap = HashMap<String, Long>(pkgs.size)
        val pkgCacheMap = HashMap<String, Long>(pkgs.size)

        pkgs.forEachIndexed { idx, pkg ->
            appSizes.getOrNull(idx)?.let { pkgAppMap[pkg] = it }
            dataSizes.getOrNull(idx)?.let { pkgDataMap[pkg] = it }
            cacheSizes.getOrNull(idx)?.let { pkgCacheMap[pkg] = it }
        }

        return DiskStatsBreakdown(
            appSizeBytes = extractLong(APP_SIZE_REGEX),
            appDataBytes = extractLong(APP_DATA_SIZE_REGEX),
            appCacheBytes = extractLong(APP_CACHE_SIZE_REGEX),
            photosBytes = extractLong(PHOTOS_SIZE_REGEX),
            videosBytes = extractLong(VIDEOS_SIZE_REGEX),
            audioBytes = extractLong(AUDIO_SIZE_REGEX),
            downloadsBytes = extractLong(DOWNLOADS_SIZE_REGEX),
            systemBytes = extractLong(SYSTEM_SIZE_REGEX),
            otherBytes = extractLong(OTHER_SIZE_REGEX),
            packageNames = pkgs,
            packageAppSizes = pkgAppMap,
            packageDataSizes = pkgDataMap,
            packageCacheSizes = pkgCacheMap,
        )
    }
}
