package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileCategory
import com.example.data.FileEntry
import com.example.data.FolderNode
import com.example.data.ScannedSource
import com.example.data.StoragePersistence
import com.example.data.StorageScanResult
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun snapshotV3_roundTripsCompressionDictionariesAndLargeUtf8() {
    val longLabel = "A".repeat(70_000)
    val f1 = FileEntry(
      id = "/storage/emulated/0/Download/clip.mp4",
      documentId = "/storage/emulated/0/Download/clip.mp4",
      uriString = "file:///storage/emulated/0/Download/clip.mp4",
      name = "clip.mp4",
      mimeType = "video/mp4",
      sizeBytes = 4096L,
      lastModified = 123456L,
      category = FileCategory.VIDEOS,
      parentFolderId = "/storage/emulated/0/Download",
      relativePath = "Download/clip.mp4",
      canDelete = true,
    )
    val sub = FolderNode(
      id = "/storage/emulated/0/Download",
      documentId = "/storage/emulated/0/Download",
      uriString = "file:///storage/emulated/0/Download",
      name = "Download",
      relativePath = "Download",
      parentId = "/storage/emulated/0",
      depth = 1,
      totalBytes = 4096L,
      directFileCount = 1,
      recursiveFileCount = 1,
      directFolderCount = 0,
      recursiveFolderCount = 0,
      categoryBytes = mapOf(FileCategory.VIDEOS to 4096L),
      childFolderIds = emptyList(),
      childFileIds = listOf(f1.id),
      isReadable = true,
    )
    val root = FolderNode(
      id = "/storage/emulated/0",
      documentId = "/storage/emulated/0",
      uriString = "file:///storage/emulated/0",
      name = "Internal",
      relativePath = "",
      parentId = null,
      depth = 0,
      totalBytes = 4096L,
      directFileCount = 0,
      recursiveFileCount = 1,
      directFolderCount = 1,
      recursiveFolderCount = 1,
      categoryBytes = mapOf(FileCategory.VIDEOS to 4096L),
      childFolderIds = listOf(sub.id),
      childFileIds = emptyList(),
      isReadable = true,
    )
    val original = StorageScanResult(
      source = ScannedSource("file:///storage/emulated/0", longLabel, false, 999L, 4096L, 1),
      rootFolderId = root.id,
      totalBytes = 4096L,
      totalFiles = 1,
      totalFolders = 1,
      scannedAtMillis = 999L,
      folders = mapOf(root.id to root, sub.id to sub),
      files = listOf(f1),
      categorySummaries = emptyList(),
      largestFileSize = 4096L,
      insight = null,
    )

    val out = ByteArrayOutputStream()
    StoragePersistence.writeSnapshotToStream(out, original)
    val bytes = out.toByteArray()
    assertTrue("Expected compressed v3 payload to be much smaller than 70KB", bytes.size < 20_000)

    val restored = StoragePersistence.readSnapshotFromStream(ByteArrayInputStream(bytes))
    assertNotNull(restored)
    assertEquals(longLabel, restored!!.source.displayName)
    assertEquals(1, restored.files.size)
    assertEquals("video/mp4", restored.files.first().mimeType)
    assertEquals("Download/clip.mp4", restored.files.first().relativePath)
    assertEquals("file:///storage/emulated/0/Download/clip.mp4", restored.files.first().uriString)
    assertEquals(root.id, restored.folders[sub.id]?.parentId)
  }
}
