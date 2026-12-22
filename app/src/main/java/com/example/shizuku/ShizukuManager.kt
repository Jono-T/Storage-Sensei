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

    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var shellService: IShellService? = null
    private var listenersRegistered = false
    private var appContext: Context? = null

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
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

    suspend fun exec(command: String): String? = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext null
        runCatching { svc.execCommand(command) }.getOrNull()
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
                if (chunk == "__EOF__") break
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
        runCatching { svc.deletePath(path) }.getOrDefault(false)
    }

    suspend fun deleteEmptyDirectory(path: String): Boolean = withContext(Dispatchers.IO) {
        val svc = shellService ?: return@withContext false
        runCatching { svc.deleteEmptyDirectory(path) }.getOrDefault(false)
    }

    suspend fun listInstalledPackageSet(): Set<String>? = withContext(Dispatchers.IO) {
        val out = exec("pm list packages")
        parseInstalledPackages(out)
    }

    internal fun parseInstalledPackages(raw: String?): Set<String>? {
        if (raw.isNullOrBlank() || raw.trimStart().startsWith("ERR:")) return null
        val packages = raw.lineSequence()
            .mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("package:")) trimmed.removePrefix("package:").trim() else null
            }
            .filter { it.isNotBlank() }
            .toSet()
        return packages.ifEmpty { null }
    }

    suspend fun fetchDiskStats(): DiskStatsBreakdown? = withContext(Dispatchers.IO) {
        val raw = exec("dumpsys diskstats") ?: return@withContext null
        if (raw.isBlank() || raw.startsWith("ERR:")) return@withContext null
        parseDiskStats(raw)
    }

    suspend fun clearAppCacheViaShell(packageName: String): Boolean = withContext(Dispatchers.IO) {
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        if (safePkg.isBlank()) return@withContext false
        val extCache = "/storage/emulated/0/Android/data/$safePkg/cache"
        val res = exec("rm -rf '$extCache'/* 2>/dev/null; echo OK")
        res?.contains("OK") == true
    }

    suspend fun trimAllCaches(targetBytes: Long = 100_000_000_000L): Boolean = withContext(Dispatchers.IO) {
        val res = exec("pm trim-caches $targetBytes 2>&1; echo DONE")
        res?.contains("DONE") == true
    }

    suspend fun forceStopPackage(packageName: String): Boolean = withContext(Dispatchers.IO) {
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        if (safePkg.isBlank()) return@withContext false
        exec("am force-stop '$safePkg'") != null
    }

    suspend fun uninstallPackage(packageName: String): Boolean = withContext(Dispatchers.IO) {
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        if (safePkg.isBlank()) return@withContext false
        val res = exec("pm uninstall '$safePkg'")
        res?.contains("Success", ignoreCase = true) == true
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    /**
     * Parses Android's `dumpsys diskstats` output into structured byte totals and per-app maps.
     */
    internal fun parseDiskStats(raw: String): DiskStatsBreakdown {
        fun extractLong(label: String): Long {
            val regex = Regex("""^${Regex.escape(label)}:\s*(\d+)""", RegexOption.MULTILINE)
            return regex.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        }

        fun extractStringList(label: String): List<String> {
            val regex = Regex("""^${Regex.escape(label)}:\s*\[([^\]]*)\]""", RegexOption.MULTILINE)
            val body = regex.find(raw)?.groupValues?.getOrNull(1) ?: return emptyList()
            if (body.isBlank()) return emptyList()
            return body.split(',')
                .map { it.trim().trim('"') }
                .filter { it.isNotBlank() }
        }

        fun extractLongList(label: String): List<Long> {
            val regex = Regex("""^${Regex.escape(label)}:\s*\[([^\]]*)\]""", RegexOption.MULTILINE)
            val body = regex.find(raw)?.groupValues?.getOrNull(1) ?: return emptyList()
            if (body.isBlank()) return emptyList()
            return body.split(',')
                .mapNotNull { it.trim().toLongOrNull() }
        }

        val pkgs = extractStringList("Package Names")
        val appSizes = extractLongList("App Sizes")
        val dataSizes = extractLongList("App Data Sizes")
        val cacheSizes = extractLongList("Cache Sizes")

        val pkgAppMap = HashMap<String, Long>(pkgs.size)
        val pkgDataMap = HashMap<String, Long>(pkgs.size)
        val pkgCacheMap = HashMap<String, Long>(pkgs.size)

        pkgs.forEachIndexed { idx, pkg ->
            appSizes.getOrNull(idx)?.let { pkgAppMap[pkg] = it }
            dataSizes.getOrNull(idx)?.let { pkgDataMap[pkg] = it }
            cacheSizes.getOrNull(idx)?.let { pkgCacheMap[pkg] = it }
        }

        return DiskStatsBreakdown(
            appSizeBytes = extractLong("App Size"),
            appDataBytes = extractLong("App Data Size"),
            appCacheBytes = extractLong("App Cache Size"),
            photosBytes = extractLong("Photos Size"),
            videosBytes = extractLong("Videos Size"),
            audioBytes = extractLong("Audio Size"),
            downloadsBytes = extractLong("Downloads Size"),
            systemBytes = extractLong("System Size"),
            otherBytes = extractLong("Other Size"),
            packageNames = pkgs,
            packageAppSizes = pkgAppMap,
            packageDataSizes = pkgDataMap,
            packageCacheSizes = pkgCacheMap,
        )
    }
}
