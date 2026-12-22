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
            filesById = mapOf("f1" to video, "f2" to doc),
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
        assertEquals(null, mgr.parseInstalledPackages("unrelated output without prefix"))
        assertEquals(
            setOf("com.alpha.app", "com.beta.keyboard"),
            mgr.parseInstalledPackages("package:com.alpha.app\npackage:com.beta.keyboard\n"),
        )
    }

    @Test
    fun protectedDeletePaths_blockSystemRootsAndAllowUserChildren() {
        val allowed = com.example.shizuku.ShizukuShellService.Companion::isAllowedDeleteTarget
        org.junit.Assert.assertFalse(allowed(""))
        org.junit.Assert.assertFalse(allowed("/"))
        org.junit.Assert.assertFalse(allowed("/system"))
        org.junit.Assert.assertFalse(allowed("/data/data"))
        org.junit.Assert.assertFalse(allowed("/storage/emulated/0"))
        org.junit.Assert.assertFalse(allowed("/storage/emulated/0/"))
        org.junit.Assert.assertFalse(allowed("/storage/emulated/0/Android/data"))
        org.junit.Assert.assertFalse(allowed("/sdcard/Android/obb"))
        org.junit.Assert.assertFalse(allowed("/storage/emulated/0/Download/../Android"))
        org.junit.Assert.assertFalse(allowed("/storage/self/primary"))
        assertTrue(allowed("/storage/emulated/0/Download/old.tmp"))
        assertTrue(allowed("/storage/emulated/0/Android/data/com.removed.app"))
        assertTrue(allowed("/sdcard/DCIM/.thumbnails"))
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
            filesById = mapOf("f1" to f1, "f2" to f2),
            categorySummaries = emptyList(),
            largestFileSize = 400L,
            insight = null,
        )

        val updated = StorageScanner.removeItemsFromResult(scan, removedFileIds = emptySet(), removedFolderIds = setOf("a"))
        assertEquals(400L, updated.totalBytes)
        assertEquals(1, updated.totalFiles)
        assertEquals(null, updated.folders["a"])
        org.junit.Assert.assertFalse(updated.folders["locked"]?.isReadable == true)
    }
}
