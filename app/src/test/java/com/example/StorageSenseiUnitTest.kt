package com.example

import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FolderNode
import com.example.data.FormatUtils
import com.example.data.ScannedSource
import com.example.data.StorageScanResult
import com.example.data.StorageScanner
import com.example.data.TreemapItem
import com.example.ui.components.TreemapLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageSenseiUnitTest {

    @Test
    fun formatBytes_scalesCleanly() {
        assertEquals("0 B", FormatUtils.formatBytes(0L))
        assertEquals("512 B", FormatUtils.formatBytes(512L))
        assertEquals("1.50 KB", FormatUtils.formatBytes(1_500L))
        assertEquals("42.5 MB", FormatUtils.formatBytes(42_500_000L))
        assertEquals("1.28 GB", FormatUtils.formatBytes(1_280_000_000L))
    }

    @Test
    fun classifyFile_detectsMimeAndExtension() {
        assertEquals(FileCategory.VIDEOS, FormatUtils.classifyFile("clip.mp4", "video/mp4"))
        assertEquals(FileCategory.IMAGES, FormatUtils.classifyFile("photo.heic", "application/octet-stream"))
        assertEquals(FileCategory.AUDIO, FormatUtils.classifyFile("song.flac", "audio/flac"))
        assertEquals(FileCategory.DOCUMENTS, FormatUtils.classifyFile("report.pdf", "application/pdf"))
        assertEquals(FileCategory.ARCHIVES, FormatUtils.classifyFile("backup.tar.gz", "application/gzip"))
        assertEquals(FileCategory.APPS, FormatUtils.classifyFile("release.apk", "application/vnd.android.package-archive"))
        assertEquals(FileCategory.OTHER, FormatUtils.classifyFile("blob.bin", "application/octet-stream"))
    }

    @Test
    fun treemapLayout_coversContainerAreaProportionalToSize() {
        val items = listOf(
            TreemapItem("a", "Videos", 600L, true, FileCategory.VIDEOS, 4),
            TreemapItem("b", "Images", 300L, true, FileCategory.IMAGES, 12),
            TreemapItem("c", "Docs", 100L, false, FileCategory.DOCUMENTS, 1),
        )
        val width = 400f
        val height = 300f
        val rects = TreemapLayout.compute(items, width, height)

        assertEquals(3, rects.size)
        val totalArea = rects.sumOf { (it.width * it.height).toDouble() }
        assertEquals((width * height).toDouble(), totalArea, 2.0)

        val videoArea = rects.first { it.item.id == "a" }.let { it.width * it.height }
        assertEquals(width * height * 0.6f, videoArea, 2f)
    }

    @Test
    fun removeFileFromResult_updatesAncestorsAndTotals() {
        val video = FileEntry(
            id = "f1",
            documentId = "f1",
            uriString = "content://doc/f1",
            name = "movie.mp4",
            mimeType = "video/mp4",
            sizeBytes = 700L,
            lastModified = 1L,
            category = FileCategory.VIDEOS,
            parentFolderId = "sub",
            relativePath = "Movies/movie.mp4",
            canDelete = true,
        )
        val doc = FileEntry(
            id = "f2",
            documentId = "f2",
            uriString = "content://doc/f2",
            name = "notes.txt",
            mimeType = "text/plain",
            sizeBytes = 300L,
            lastModified = 1L,
            category = FileCategory.DOCUMENTS,
            parentFolderId = "root",
            relativePath = "notes.txt",
            canDelete = true,
        )
        val subFolder = FolderNode(
            id = "sub",
            documentId = "sub",
            uriString = "content://doc/sub",
            name = "Movies",
            relativePath = "Movies",
            parentId = "root",
            depth = 1,
            totalBytes = 700L,
            directFileCount = 1,
            recursiveFileCount = 1,
            directFolderCount = 0,
            recursiveFolderCount = 0,
            categoryBytes = mapOf(FileCategory.VIDEOS to 700L),
            childFolderIds = emptyList(),
            childFileIds = listOf("f1"),
        )
        val rootFolder = FolderNode(
            id = "root",
            documentId = "root",
            uriString = "content://doc/root",
            name = "Internal",
            relativePath = "",
            parentId = null,
            depth = 0,
            totalBytes = 1000L,
            directFileCount = 1,
            recursiveFileCount = 2,
            directFolderCount = 1,
            recursiveFolderCount = 1,
            categoryBytes = mapOf(FileCategory.VIDEOS to 700L, FileCategory.DOCUMENTS to 300L),
            childFolderIds = listOf("sub"),
            childFileIds = listOf("f2"),
        )
        val result = StorageScanResult(
            source = ScannedSource("content://tree", "Internal", false, 1L, 1000L, 2),
            rootFolderId = "root",
            totalBytes = 1000L,
            totalFiles = 2,
            totalFolders = 1,
            scannedAtMillis = 1L,
            folders = mapOf("root" to rootFolder, "sub" to subFolder),
            files = listOf(video, doc),
            categorySummaries = emptyList(),
            largestFileSize = 700L,
            insight = null,
        )

        val updated = StorageScanner.removeFileFromResult(result, video)
        assertEquals(300L, updated.totalBytes)
        assertEquals(1, updated.totalFiles)
        assertEquals(0L, updated.folders["sub"]?.totalBytes)
        assertEquals(300L, updated.folders["root"]?.totalBytes)
        assertEquals(1, updated.folders["root"]?.recursiveFileCount)
        assertTrue(updated.folders["sub"]?.categoryBytes?.isEmpty() == true)
    }

    @Test
    fun parseDiskStats_extractsTotalsAndPerAppMaps() {
        val sample = """
            App Size: 12000
            App Data Size: 8000
            App Cache Size: 2500
            Photos Size: 5000
            Videos Size: 9000
            Audio Size: 1000
            Downloads Size: 2000
            System Size: 16000
            Other Size: 500
            Package Names: ["com.foo.bar", "com.baz.qux"]
            App Sizes: [7000, 5000]
            App Data Sizes: [5000, 3000]
            Cache Sizes: [1500, 1000]
        """.trimIndent()
        val parsed = com.example.shizuku.ShizukuManager.parseDiskStats(sample)
        assertEquals(12000L, parsed.appSizeBytes)
        assertEquals(8000L, parsed.appDataBytes)
        assertEquals(2500L, parsed.appCacheBytes)
        assertEquals(16000L, parsed.systemBytes)
        assertEquals(7000L, parsed.packageAppSizes["com.foo.bar"])
        assertEquals(1000L, parsed.packageCacheSizes["com.baz.qux"])
    }

    @Test
    fun parseDiskStats_preservesIndexAlignmentOnMalformedEntry() {
        val sample = """
            Package Names: ["com.first", "com.bad", "com.third"]
            App Sizes: [100, invalid, 300]
            App Data Sizes: [200, null, 400]
            Cache Sizes: [50, , 75]
        """.trimIndent()
        val parsed = com.example.shizuku.ShizukuManager.parseDiskStats(sample)
        assertEquals(100L, parsed.packageAppSizes["com.first"])
        assertEquals(null, parsed.packageAppSizes["com.bad"])
        assertEquals(300L, parsed.packageAppSizes["com.third"])
        assertEquals(200L, parsed.packageDataSizes["com.first"])
        assertEquals(null, parsed.packageDataSizes["com.bad"])
        assertEquals(400L, parsed.packageDataSizes["com.third"])
        assertEquals(50L, parsed.packageCacheSizes["com.first"])
        assertEquals(null, parsed.packageCacheSizes["com.bad"])
        assertEquals(75L, parsed.packageCacheSizes["com.third"])
    }

    @Test
    fun junkClassification_andDefaultReviewSelection() {
        val analyzer = com.example.data.SenseiToolsAnalyzer
        assertEquals(com.example.data.JunkType.TEMP_FILE, analyzer.classifyJunkType("cache.tmp", false))
        assertEquals(com.example.data.JunkType.LOG_FILE, analyzer.classifyJunkType("debug.log", false))
        assertEquals(com.example.data.JunkType.BACKUP_FILE, analyzer.classifyJunkType("notes.bak", false))
        assertEquals(com.example.data.JunkType.BACKUP_FILE, analyzer.classifyJunkType("config.old", false))
        assertEquals(com.example.data.JunkType.LEFTOVER_APK, analyzer.classifyJunkType("app.apk", false))
        assertEquals(null, analyzer.classifyJunkType("photo.jpg", false))
        assertEquals(null, analyzer.classifyJunkType("cache.tmp", true))

        assertTrue(analyzer.isDefaultSelectedJunk(com.example.data.JunkType.TEMP_FILE))
        assertTrue(analyzer.isDefaultSelectedJunk(com.example.data.JunkType.LOG_FILE))
        assertTrue(analyzer.isDefaultSelectedJunk(com.example.data.JunkType.EMPTY_FOLDER))
        org.junit.Assert.assertFalse(analyzer.isDefaultSelectedJunk(com.example.data.JunkType.LEFTOVER_APK))
        org.junit.Assert.assertFalse(analyzer.isDefaultSelectedJunk(com.example.data.JunkType.BACKUP_FILE))
    }

    @Test
    fun orphanDetection_abortsOnEmptySetAndProtectsInstalledAndGms() {
        val analyzer = com.example.data.SenseiToolsAnalyzer
        val installed = setOf("com.android.chrome", "com.example.keyboard")

        // Empty installed set must NEVER flag anything as orphan
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("com.removed.app", emptySet()))
        // Installed package & GMS protected
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("com.example.keyboard", installed))
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("com.google.android.gms", installed))
        // Non-package directory names ignored
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("Downloads", installed))
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate(".hidden.dir", installed))
        // Genuine removed package candidate detected
        assertTrue(analyzer.isOrphanPackageCandidate("com.removed.game", installed))
    }

    @Test
    fun parseInstalledPackages_returnsNullOnErrorsOrEmpty() {
        val mgr = com.example.shizuku.ShizukuManager
        assertEquals(null, mgr.parseInstalledPackages(null))
        assertEquals(null, mgr.parseInstalledPackages(""))
        assertEquals(null, mgr.parseInstalledPackages("   \n  "))
        assertEquals(null, mgr.parseInstalledPackages("ERR:SecurityException"))
        assertEquals(null, mgr.parseInstalledPackages("package:com.a.b\n__TRUNCATED__\n"))
        assertEquals(null, mgr.parseInstalledPackages("unrelated output without prefix"))
        assertEquals(
            setOf("com.alpha.app", "com.beta.keyboard"),
            mgr.parseInstalledPackages("package:com.alpha.app\npackage:com.beta.keyboard\n"),
        )
    }

    @Test
    fun protectedDeletePaths_canonicalizesAndBlocksSymlinkEscapes() {
        val identityResolver: (String) -> String? = { path ->
            java.io.File(path).toPath().normalize().toString()
        }
        val check: (String) -> Boolean = { raw ->
            com.example.shizuku.ShizukuShellService.isAllowedDeleteTarget(raw, identityResolver)
        }
        org.junit.Assert.assertFalse(check(""))
        org.junit.Assert.assertFalse(check("/"))
        org.junit.Assert.assertFalse(check("/system"))
        org.junit.Assert.assertFalse(check("/data/data"))
        org.junit.Assert.assertFalse(check("/storage/emulated/0"))
        org.junit.Assert.assertFalse(check("/storage/emulated/0/"))
        org.junit.Assert.assertFalse(check("/storage//emulated/./0/"))
        org.junit.Assert.assertFalse(check("/storage/emulated/0/Android/data"))
        org.junit.Assert.assertFalse(check("/sdcard/Android/obb"))
        org.junit.Assert.assertFalse(check("/storage/emulated/0/Download/../Android/data"))
        org.junit.Assert.assertFalse(check("/storage/self/primary"))
        org.junit.Assert.assertFalse(check("/storage/emulated/0/bad\nname.tmp"))
        org.junit.Assert.assertFalse(check("/storage/emulated/0/bad\tname.tmp"))
        org.junit.Assert.assertFalse(check("/storage/emulated/0/bad\u0000name.tmp"))

        // Simulated symlink escaping to /data/system must be rejected
        org.junit.Assert.assertFalse(
            com.example.shizuku.ShizukuShellService.isAllowedDeleteTarget("/storage/emulated/0/Download/link") {
                "/data/system/packages.xml"
            }
        )
        // Simulated symlink pointing back to root must be rejected
        org.junit.Assert.assertFalse(
            com.example.shizuku.ShizukuShellService.isAllowedDeleteTarget("/storage/emulated/0/Download/rootlink") {
                "/storage/emulated/0"
            }
        )
        // Canonicalization failure must fail closed
        org.junit.Assert.assertFalse(
            com.example.shizuku.ShizukuShellService.isAllowedDeleteTarget("/storage/emulated/0/Download/broken") {
                null
            }
        )

        assertTrue(check("/storage/emulated/0/Download/old.tmp"))
        assertTrue(check("/storage/emulated/0/Android/data/com.removed.app"))
        assertTrue(check("/sdcard/DCIM/.thumbnails"))
    }

    @Test
    fun wireCodec_escapesAndRoundTripsTabsNewlinesAndBackslashes() {
        val codec = com.example.shizuku.ShizukuWireCodec
        val trickyPath = "/storage/emulated/0/Download/weird\tfile\nline\r\\end.txt"
        val encoded = codec.encodeRecord("F", "4096", "12345", trickyPath)
        org.junit.Assert.assertFalse(encoded.contains('\n'))
        org.junit.Assert.assertFalse(encoded.contains('\r'))
        assertEquals(listOf("F", "4096", "12345", trickyPath), codec.decodeRecord(encoded, 4))
        assertEquals(null, codec.decodeRecord(codec.TRUNCATED_MARKER, 4))
        assertEquals(null, codec.decodeRecord(codec.EOF_MARKER, 4))
        assertTrue(codec.isValidPackageName("com.example.app"))
        org.junit.Assert.assertFalse(codec.isValidPackageName("com.bad;rm -rf /"))
        org.junit.Assert.assertFalse(codec.isValidPackageName("../evil.pkg"))
    }

    @Test
    fun externalUserBytes_doesNotDoubleCountMediaBreakdown() {
        val analyzer = com.example.data.SenseiToolsAnalyzer
        assertEquals(500L, analyzer.computeExternalUserBytes(extTotalBytes = 500L, scannedUserBytes = 300L))
        assertEquals(700L, analyzer.computeExternalUserBytes(extTotalBytes = 500L, scannedUserBytes = 700L))
    }

    @Test
    fun removeItemsFromResult_removesBulkFilesAndFoldersAndPreservesReadability() {
        val f1 = FileEntry("f1", "f1", "file:///r/a/1.tmp", "1.tmp", "text/plain", 100L, 1L, FileCategory.OTHER, "a", "a/1.tmp", true)
        val f2 = FileEntry("f2", "f2", "file:///r/keep.jpg", "keep.jpg", "image/jpeg", 400L, 1L, FileCategory.IMAGES, "root", "keep.jpg", true)
        val sub = FolderNode("a", "a", "file:///r/a", "a", "a", "root", 1, 100L, 1, 1, 0, 0, mapOf(FileCategory.OTHER to 100L), emptyList(), listOf("f1"), isReadable = true)
        val locked = FolderNode("locked", "locked", "file:///r/locked", "locked", "locked", "root", 1, 0L, 0, 0, 0, 0, emptyMap(), emptyList(), emptyList(), isReadable = false)
        val root = FolderNode(
            "root", "root", "file:///r", "Phone", "", null, 0, 500L, 1, 2, 2, 2,
            mapOf(FileCategory.OTHER to 100L, FileCategory.IMAGES to 400L),
            listOf("a", "locked"), listOf("f2"), isReadable = true,
        )
        val scan = StorageScanResult(
            source = ScannedSource("file:///r", "Phone", false, 1L, 500L, 2),
            rootFolderId = "root",
            totalBytes = 500L,
            totalFiles = 2,
            totalFolders = 2,
            scannedAtMillis = 1L,
            folders = mapOf("root" to root, "a" to sub, "locked" to locked),
            files = listOf(f1, f2),
            categorySummaries = emptyList(),
            largestFileSize = 400L,
            insight = null,
        )

        val updated = StorageScanner.removeItemsFromResult(scan, removedFileIds = emptySet(), removedFolderIds = setOf("a"))
        assertEquals(400L, updated.totalBytes)
        assertEquals(1, updated.totalFiles)
        assertEquals(null, updated.folders["a"])
        org.junit.Assert.assertFalse(updated.folders["locked"]?.isReadable == true)
        assertEquals("keep.jpg", updated.filesById["f2"]?.name)
    }

    @Test
    fun formatBytes_rollsOverUnitInsteadOfRendering1000() {
        val us = java.util.Locale.US
        assertEquals("1.00 MB", FormatUtils.formatBytes(999_500L, us))
        assertEquals("1.00 MB", FormatUtils.formatBytes(999_999L, us))
        assertEquals("1.00 GB", FormatUtils.formatBytes(999_500_000L, us))
        assertEquals("100 KB", FormatUtils.formatBytes(99_950L, us))
        assertEquals("10.0 KB", FormatUtils.formatBytes(9_995L, us))
    }

    @Test
    fun formatRelativeTime_handlesFutureTimestampsWithoutJustNow() {
        val future = System.currentTimeMillis() + 3_600_000L
        val formatted = FormatUtils.formatRelativeTime(future, java.util.Locale.US)
        assertEquals(FormatUtils.formatDate(future, java.util.Locale.US), formatted)
    }

    @Test
    fun dominantCategory_returnsOtherWhenAllValuesAreZero() {
        assertEquals(FileCategory.OTHER, FormatUtils.dominantCategory(emptyMap()))
        assertEquals(
            FileCategory.OTHER,
            FormatUtils.dominantCategory(mapOf(FileCategory.VIDEOS to 0L, FileCategory.IMAGES to 0L)),
        )
        assertEquals(
            FileCategory.AUDIO,
            FormatUtils.dominantCategory(mapOf(FileCategory.VIDEOS to 0L, FileCategory.AUDIO to 50L)),
        )
    }

    @Test
    fun classifyFile_avoidsTypeScriptVideoCollision() {
        assertEquals(FileCategory.OTHER, FormatUtils.classifyFile("index.ts", "application/octet-stream"))
        assertEquals(FileCategory.VIDEOS, FormatUtils.classifyFile("broadcast.ts", "video/mp2t"))
    }

    @Test
    fun shizukuAppTotals_preventsCacheDoubleCountingWhenCacheIncludedInData() {
        val analyzer = com.example.data.SenseiToolsAnalyzer
        val inflatedStats = com.example.shizuku.DiskStatsBreakdown(
            appSizeBytes = 40L,
            appDataBytes = 50L,
            appCacheBytes = 20L,
            systemBytes = 20L,
            packageAppSizes = mapOf("com.a" to 40L),
            packageDataSizes = mapOf("com.a" to 50L),
            packageCacheSizes = mapOf("com.a" to 20L),
        )
        // usedBytes = 100, media = 10 -> 40 + 50 + 20 + 10 + 20 = 140 > 100 -> cache is inside data
        val resolved = analyzer.resolveShizukuAppTotals(inflatedStats, usedBytes = 100L, mediaAndDownloadsBytes = 10L)
        assertTrue(resolved.cacheIncludedInData)
        assertEquals(30L, resolved.dataBytes)
        assertEquals(90L, resolved.appsTotalBytes)

        // When a package has 0 < data < cache, diskstats definitely excludes cache from data
        val excludedStats = com.example.shizuku.DiskStatsBreakdown(
            appSizeBytes = 40L,
            appDataBytes = 10L,
            appCacheBytes = 20L,
            systemBytes = 20L,
            packageDataSizes = mapOf("com.a" to 10L),
            packageCacheSizes = mapOf("com.a" to 20L),
        )
        val resolvedExcluded = analyzer.resolveShizukuAppTotals(excludedStats, usedBytes = 100L, mediaAndDownloadsBytes = 10L)
        org.junit.Assert.assertFalse(resolvedExcluded.cacheIncludedInData)
        assertEquals(10L, resolvedExcluded.dataBytes)
        assertEquals(70L, resolvedExcluded.appsTotalBytes)
    }

    @Test
    fun orphanDetection_filtersDottedNonPackageFolders() {
        val analyzer = com.example.data.SenseiToolsAnalyzer
        val installed = setOf("com.android.chrome")
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("backup.old", installed))
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("temp.tmp", installed))
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("my.folder", installed))
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("v1.2", installed))
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("android.media", installed))
        org.junit.Assert.assertFalse(analyzer.isOrphanPackageCandidate("com.android.vending", installed))
        assertTrue(analyzer.isOrphanPackageCandidate("com.removed.app", installed))
        assertTrue(analyzer.isOrphanPackageCandidate("io.old.tool", installed))
        assertTrue(analyzer.isOrphanPackageCandidate("org.removed", installed))
    }

    @Test
    fun bytesToHex_encodesLeadingZerosAndLowercase() {
        val bytes = byteArrayOf(0x00, 0x0A, 0x1F, 0xFF.toByte())
        assertEquals("000a1fff", com.example.data.SenseiToolsAnalyzer.bytesToHex(bytes))
    }

    @Test
    fun treemapLayout_groupsSmallSubOnePercentTilesIntoOther() {
        val items = listOf(
            TreemapItem("big", "Videos", 980L, true, FileCategory.VIDEOS, 10),
            TreemapItem("small1", "a.txt", 5L, false, FileCategory.DOCUMENTS, 1),
            TreemapItem("small2", "b.txt", 5L, false, FileCategory.DOCUMENTS, 1),
            TreemapItem("small3", "c.txt", 5L, false, FileCategory.OTHER, 1),
            TreemapItem("small4", "d.txt", 5L, false, FileCategory.OTHER, 1),
        )
        val result = TreemapLayout.computeWithOverflow(items, 400f, 300f)
        assertEquals(2, result.rects.size)
        assertEquals("big", result.rects.first().item.id)
        assertEquals(TreemapLayout.OTHER_GROUP_ID, result.rects.last().item.id)
        assertEquals(4, result.overflowItems.size)
        assertEquals(20L, result.rects.last().item.sizeBytes)
    }

    @Test
    fun treemapLayout_doesNotWrapSingleTinyItemIntoOther() {
        val items = listOf(
            TreemapItem("big", "Videos", 995L, true, FileCategory.VIDEOS, 10),
            TreemapItem("tiny", "tiny.txt", 5L, false, FileCategory.DOCUMENTS, 1),
        )
        val result = TreemapLayout.computeWithOverflow(items, 400f, 300f)
        assertEquals(2, result.rects.size)
        assertTrue(result.overflowItems.isEmpty())
        assertEquals("tiny", result.rects.last().item.id)
    }

    @Test
    fun computeGrowthSummary_computesCategoryAndAppDeltas() {
        val dayMs = 24L * 60L * 60L * 1000L
        val now = 100L * dayMs
        val h1 = com.example.data.StorageHistoryEntry(
            timestampMillis = now - 35L * dayMs,
            totalBytes = 1000L,
            usedBytes = 400L,
            freeBytes = 600L,
            appsBytes = 200L,
            userFilesBytes = 150L,
            systemDataBytes = 50L,
            categoryBytes = mapOf(FileCategory.VIDEOS to 100L, FileCategory.IMAGES to 50L),
            topApps = listOf(
                com.example.data.StorageHistoryApp("com.a", "App A", 120L),
                com.example.data.StorageHistoryApp("com.b", "App B", 80L),
            ),
        )
        val h2 = com.example.data.StorageHistoryEntry(
            timestampMillis = now - 10L * dayMs,
            totalBytes = 1000L,
            usedBytes = 500L,
            freeBytes = 500L,
            appsBytes = 250L,
            userFilesBytes = 200L,
            systemDataBytes = 50L,
            categoryBytes = mapOf(FileCategory.VIDEOS to 130L, FileCategory.IMAGES to 70L),
            topApps = listOf(
                com.example.data.StorageHistoryApp("com.a", "App A", 160L),
                com.example.data.StorageHistoryApp("com.b", "App B", 90L),
            ),
        )
        val h3 = com.example.data.StorageHistoryEntry(
            timestampMillis = now,
            totalBytes = 1000L,
            usedBytes = 620L,
            freeBytes = 380L,
            appsBytes = 280L,
            userFilesBytes = 290L,
            systemDataBytes = 50L,
            categoryBytes = mapOf(FileCategory.VIDEOS to 200L, FileCategory.IMAGES to 90L),
            topApps = listOf(
                com.example.data.StorageHistoryApp("com.a", "App A", 200L),
                com.example.data.StorageHistoryApp("com.b", "App B", 80L),
            ),
        )

        val summary7d = com.example.data.StoragePersistence.computeGrowthSummary(listOf(h1, h2, h3), 7, now)
        assertEquals(h2.timestampMillis, summary7d?.baselineTimestampMillis)
        assertEquals(120L, summary7d?.totalUsedDeltaBytes)
        assertEquals(70L, summary7d?.categoryDeltas?.get(FileCategory.VIDEOS))
        assertEquals(40L, summary7d?.topAppDeltas?.first()?.second)

        val summary30d = com.example.data.StoragePersistence.computeGrowthSummary(listOf(h1, h2, h3), 30, now)
        assertEquals(h1.timestampMillis, summary30d?.baselineTimestampMillis)
        assertEquals(220L, summary30d?.totalUsedDeltaBytes)
        assertEquals(80L, summary30d?.appsDeltaBytes)
    }

    @Test
    fun reportExporterCsv_escapesQuotesCommasAndNeutralizesFormulas() {
        val evilFile = FileEntry(
            id = "e1",
            documentId = "e1",
            uriString = "file:///r/evil.csv",
            name = "=SUM(A1:A2), \"bad\"",
            mimeType = "text/csv",
            sizeBytes = 1234L,
            lastModified = 10L,
            category = FileCategory.DOCUMENTS,
            parentFolderId = "root",
            relativePath = "+folder/evil.csv",
            canDelete = true,
        )
        val root = FolderNode(
            "root", "root", "file:///r", "Phone", "", null, 0, 1234L, 1, 1, 0, 0,
            mapOf(FileCategory.DOCUMENTS to 1234L), emptyList(), listOf("e1"),
        )
        val scan = StorageScanResult(
            source = ScannedSource("file:///r", "Phone", false, 1L, 1234L, 1),
            rootFolderId = "root",
            totalBytes = 1234L,
            totalFiles = 1,
            totalFolders = 0,
            scannedAtMillis = 1L,
            folders = mapOf("root" to root),
            files = listOf(evilFile),
            categorySummaries = emptyList(),
            largestFileSize = 1234L,
            insight = null,
        )
        val csv = com.example.data.StorageReportExporter.buildCsv(null, scan, emptyList())
        assertTrue(csv.startsWith("section,name,path,category,size_bytes,size_formatted,items_or_copies,last_modified_ms"))
        assertTrue(csv.contains("\"'=SUM(A1:A2), \"\"bad\"\"\""))
        assertTrue(csv.contains("'+folder/evil.csv"))
    }

    @Test
    fun zeroByteJunkCandidate_skipsDotFilesAndAndroidAndDefaultsUnchecked() {
        val analyzer = com.example.data.SenseiToolsAnalyzer
        org.junit.Assert.assertFalse(analyzer.isZeroByteJunkCandidate(".nomedia", 0L, "/storage/emulated/0/DCIM/.nomedia"))
        org.junit.Assert.assertFalse(analyzer.isZeroByteJunkCandidate(".hidden", 0L, "/storage/emulated/0/Download/.hidden"))
        org.junit.Assert.assertFalse(analyzer.isZeroByteJunkCandidate("marker.dat", 0L, "/storage/emulated/0/Android/data/com.app/marker.dat"))
        org.junit.Assert.assertFalse(analyzer.isZeroByteJunkCandidate("nonempty.txt", 12L, "/storage/emulated/0/Download/nonempty.txt"))
        assertTrue(analyzer.isZeroByteJunkCandidate("empty.txt", 0L, "/storage/emulated/0/Download/empty.txt"))
        org.junit.Assert.assertFalse(analyzer.isDefaultSelectedJunk(com.example.data.JunkType.ZERO_BYTE_FILE))
    }

    @Test
    fun computeMediaSpotlight_summarizesDownloadsDcimAndMediaApps() {
        val dayMs = 24L * 60L * 60L * 1000L
        val now = 200L * dayMs
        val oldApk = FileEntry(
            id = "d1", documentId = "d1", uriString = "file:///r/Download/old.apk",
            name = "old.apk", mimeType = "application/vnd.android.package-archive",
            sizeBytes = 500L, lastModified = now - 120L * dayMs,
            category = FileCategory.APPS, parentFolderId = "dl", relativePath = "Download/old.apk",
            canDelete = true,
        )
        val newPdf = FileEntry(
            id = "d2", documentId = "d2", uriString = "file:///r/Download/new.pdf",
            name = "new.pdf", mimeType = "application/pdf",
            sizeBytes = 100L, lastModified = now - 2L * dayMs,
            category = FileCategory.DOCUMENTS, parentFolderId = "dl", relativePath = "Download/new.pdf",
            canDelete = true,
        )
        val photo = FileEntry(
            id = "p1", documentId = "p1", uriString = "file:///r/DCIM/img.jpg",
            name = "img.jpg", mimeType = "image/jpeg",
            sizeBytes = 300L, lastModified = now - dayMs,
            category = FileCategory.IMAGES, parentFolderId = "dcim", relativePath = "DCIM/img.jpg",
            canDelete = true,
        )
        val waVideo = FileEntry(
            id = "w1", documentId = "w1", uriString = "file:///r/Android/media/com.whatsapp/v.mp4",
            name = "v.mp4", mimeType = "video/mp4",
            sizeBytes = 900L, lastModified = now - 5L * dayMs,
            category = FileCategory.VIDEOS, parentFolderId = "wa", relativePath = "Android/media/com.whatsapp/v.mp4",
            canDelete = true,
        )
        val root = FolderNode("root", "root", "file:///r", "Phone", "", null, 0, 1800L, 0, 4, 3, 3, emptyMap(), listOf("dl", "dcim", "wa"), emptyList())
        val dl = FolderNode("dl", "dl", "file:///r/Download", "Download", "Download", "root", 1, 600L, 2, 2, 0, 0, emptyMap(), emptyList(), listOf("d1", "d2"))
        val dcim = FolderNode("dcim", "dcim", "file:///r/DCIM", "DCIM", "DCIM", "root", 1, 300L, 1, 1, 0, 0, emptyMap(), emptyList(), listOf("p1"))
        val wa = FolderNode("wa", "wa", "file:///r/Android/media/com.whatsapp", "com.whatsapp", "Android/media/com.whatsapp", "root", 3, 900L, 1, 1, 0, 0, emptyMap(), emptyList(), listOf("w1"))

        val scan = StorageScanResult(
            source = ScannedSource("file:///r", "Phone", false, now, 1800L, 4),
            rootFolderId = "root",
            totalBytes = 1800L,
            totalFiles = 4,
            totalFolders = 3,
            scannedAtMillis = now,
            folders = mapOf("root" to root, "dl" to dl, "dcim" to dcim, "wa" to wa),
            files = listOf(waVideo, oldApk, photo, newPdf),
            categorySummaries = emptyList(),
            largestFileSize = 900L,
            insight = null,
        )

        val summary = com.example.data.SenseiToolsAnalyzer.computeMediaSpotlight(scan, now)
        assertTrue(summary != null)
        assertEquals(3, summary!!.items.size)
        assertEquals("WhatsApp Media", summary.items.first().label)
        assertEquals("wa", summary.items.first().folderId)
        assertEquals(1, summary.oldDownloadsCount)
        assertEquals(500L, summary.oldDownloadsBytes)
        assertEquals(1, summary.downloadApksCount)
        assertEquals(500L, summary.downloadApksBytes)
        val downloadsItem = summary.items.first { it.folderPath == "Download" }
        assertTrue(downloadsItem.detailText?.contains("older than 90d") == true)
        assertTrue(downloadsItem.detailText?.contains("1 APK") == true)
    }

    @Test
    fun filterInstalledCandidates_removesStaleUninstalledPackages() {
        val analyzer = com.example.data.SenseiToolsAnalyzer
        val candidates = listOf("com.instagram.android", "com.android.chrome", "com.removed.cache")
        val installed = setOf("com.android.chrome", "com.other.app")
        val filtered = analyzer.filterInstalledCandidates(
            candidates = candidates,
            installedSet = installed,
            isVisibleFallback = { true },
        )
        assertEquals(setOf("com.android.chrome"), filtered)

        val fallbackFiltered = analyzer.filterInstalledCandidates(
            candidates = candidates,
            installedSet = null,
            isVisibleFallback = { it == "com.android.chrome" },
        )
        assertEquals(setOf("com.android.chrome"), fallbackFiltered)
    }

    @Test
    fun wireCodec_rejectsExtraColumnsErrorsAndDigitLeadingSegments() {
        val codec = com.example.shizuku.ShizukuWireCodec
        assertEquals(null, codec.decodeRecord("a\tb\tc", 2))
        assertEquals(null, codec.decodeRecord("a\tb", 0))
        assertEquals(null, codec.decodeRecord("ERR:boom\t1", 2))
        org.junit.Assert.assertFalse(codec.isValidPackageName("com.123.app"))
        org.junit.Assert.assertFalse(codec.isValidPackageName("com.foo.9bar"))
        assertTrue(codec.isValidPackageName("com.foo.bar2"))
    }
}
