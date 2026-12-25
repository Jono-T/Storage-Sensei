package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReportFormat(val ext: String, val mimeType: String) {
    CSV("csv", "text/csv"),
    JSON("json", "application/json"),
}

object StorageReportExporter {

    private const val REPORTS_DIR = "reports"
    private const val MAX_TOP_FOLDERS = 100
    private const val MAX_LARGEST_FILES = 250

    suspend fun exportReport(
        context: Context,
        format: ReportFormat,
        primaryStorage: PrimaryStorageBreakdown?,
        scanResult: StorageScanResult?,
        duplicates: List<DuplicateGroup>,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, REPORTS_DIR).apply { mkdirs() }
            // Keep cache tidy: remove older generated reports.
            dir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 24L * 60L * 60L * 1000L) {
                    old.delete()
                }
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(dir, "storage_sensei_report_$stamp.${format.ext}")
            val content = when (format) {
                ReportFormat.CSV -> buildCsv(primaryStorage, scanResult, duplicates)
                ReportFormat.JSON -> buildJson(primaryStorage, scanResult, duplicates)
            }
            outFile.writeText(content, Charsets.UTF_8)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        }
    }

    fun buildShareIntent(uri: Uri, format: ReportFormat, title: String): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun buildCsv(
        primary: PrimaryStorageBreakdown?,
        scan: StorageScanResult?,
        duplicates: List<DuplicateGroup>,
    ): String = buildString {
        appendLine("section,name,path,category,size_bytes,size_formatted,items_or_copies,last_modified_ms")
        if (primary != null) {
            appendRow("PRIMARY", "Total", "", "", primary.totalBytes, "", "")
            appendRow("PRIMARY", "Used", "", "", primary.usedBytes, "", "")
            appendRow("PRIMARY", "Free", "", "", primary.freeBytes, "", "")
            appendRow("PRIMARY", "Apps", "", "", primary.appsBytes, "", "")
            appendRow("PRIMARY", "UserFiles", "", "", primary.userFilesBytes, "", "")
            appendRow("PRIMARY", "SystemData", "", "", primary.systemDataBytes, "", "")
        }
        if (scan != null) {
            val topFolders = scan.folders.values
                .filter { it.id != scan.rootFolderId && it.totalBytes > 0L }
                .sortedByDescending { it.totalBytes }
                .take(MAX_TOP_FOLDERS)
            for (folder in topFolders) {
                appendRow(
                    section = "TOP_FOLDER",
                    name = folder.name,
                    path = folder.relativePath,
                    category = FormatUtils.dominantCategory(folder.categoryBytes).name,
                    sizeBytes = folder.totalBytes,
                    countOrCopies = folder.recursiveFileCount.toString(),
                    modifiedMs = "",
                )
            }
            for (file in scan.files.take(MAX_LARGEST_FILES)) {
                appendRow(
                    section = "LARGEST_FILE",
                    name = file.name,
                    path = file.relativePath,
                    category = file.category.name,
                    sizeBytes = file.sizeBytes,
                    countOrCopies = "1",
                    modifiedMs = file.lastModified.toString(),
                )
            }
        }
        for (group in duplicates) {
            for (file in group.files) {
                appendRow(
                    section = "DUPLICATE_GROUP_${group.hashKey.take(8)}",
                    name = file.name,
                    path = file.relativePath,
                    category = file.category.name,
                    sizeBytes = file.sizeBytes,
                    countOrCopies = group.files.size.toString(),
                    modifiedMs = file.lastModified.toString(),
                )
            }
        }
    }

    internal fun buildJson(
        primary: PrimaryStorageBreakdown?,
        scan: StorageScanResult?,
        duplicates: List<DuplicateGroup>,
    ): String {
        val root = JSONObject()
        root.put("generatedAtMillis", System.currentTimeMillis())
        if (primary != null) {
            root.put(
                "primaryStorage",
                JSONObject().apply {
                    put("totalBytes", primary.totalBytes)
                    put("usedBytes", primary.usedBytes)
                    put("freeBytes", primary.freeBytes)
                    put("appsBytes", primary.appsBytes)
                    put("userFilesBytes", primary.userFilesBytes)
                    put("systemDataBytes", primary.systemDataBytes)
                    put("source", primary.source.name)
                },
            )
        }
        if (scan != null) {
            root.put("scanSource", scan.source.displayName)
            root.put("scannedAtMillis", scan.scannedAtMillis)
            root.put("totalFiles", scan.totalFiles)
            root.put("totalFolders", scan.totalFolders)
            root.put("scannedBytes", scan.totalBytes)

            root.put(
                "categories",
                JSONArray().apply {
                    for (c in scan.categorySummaries) {
                        put(
                            JSONObject().apply {
                                put("category", c.category.name)
                                put("bytes", c.totalBytes)
                                put("files", c.fileCount)
                            }
                        )
                    }
                },
            )

            val topFolders = scan.folders.values
                .filter { it.id != scan.rootFolderId && it.totalBytes > 0L }
                .sortedByDescending { it.totalBytes }
                .take(MAX_TOP_FOLDERS)
            root.put(
                "topFolders",
                JSONArray().apply {
                    for (folder in topFolders) {
                        put(
                            JSONObject().apply {
                                put("name", folder.name)
                                put("path", folder.relativePath)
                                put("bytes", folder.totalBytes)
                                put("files", folder.recursiveFileCount)
                                put("dominantCategory", FormatUtils.dominantCategory(folder.categoryBytes).name)
                            }
                        )
                    }
                },
            )

            root.put(
                "largestFiles",
                JSONArray().apply {
                    for (file in scan.files.take(MAX_LARGEST_FILES)) {
                        put(
                            JSONObject().apply {
                                put("name", file.name)
                                put("path", file.relativePath)
                                put("category", file.category.name)
                                put("sizeBytes", file.sizeBytes)
                                put("lastModified", file.lastModified)
                            }
                        )
                    }
                },
            )
        }
        root.put(
            "duplicateGroups",
            JSONArray().apply {
                for (group in duplicates) {
                    put(
                        JSONObject().apply {
                            put("hash", group.hashKey)
                            put("sizeBytes", group.sizeBytes)
                            put("wastedBytes", group.wastedBytes)
                            put(
                                "files",
                                JSONArray().apply {
                                    for (f in group.files) {
                                        put(f.relativePath)
                                    }
                                },
                            )
                        }
                    )
                }
            },
        )
        return root.toString(2)
    }

    private fun StringBuilder.appendRow(
        section: String,
        name: String,
        path: String,
        category: String,
        sizeBytes: Long,
        countOrCopies: String,
        modifiedMs: String,
    ) {
        append(csvEscape(section)).append(',')
        append(csvEscape(name)).append(',')
        append(csvEscape(path)).append(',')
        append(csvEscape(category)).append(',')
        append(sizeBytes).append(',')
        append(csvEscape(FormatUtils.formatBytes(sizeBytes))).append(',')
        append(csvEscape(countOrCopies)).append(',')
        appendLine(csvEscape(modifiedMs))
    }

    private fun csvEscape(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        // Prevent CSV spreadsheet formula injection
        val safe = if (value.isNotEmpty() && value[0] in charArrayOf('=', '+', '-', '@')) "'$value" else value
        return if (needsQuote) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }
}
