package com.example.data

import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FormatUtils {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1000L) return "$safe B"
        val digitGroups = (log10(safe.toDouble()) / log10(1000.0)).toInt().coerceIn(0, units.lastIndex)
        val value = safe / 1000.0.pow(digitGroups.toDouble())
        val formatted = when {
            value >= 100.0 -> String.format(Locale.US, "%.0f", value)
            value >= 10.0 -> String.format(Locale.US, "%.1f", value)
            else -> String.format(Locale.US, "%.2f", value)
        }
        return "$formatted ${units[digitGroups]}"
    }

    fun formatExactBytes(bytes: Long): String {
        return "${NumberFormat.getIntegerInstance(Locale.US).format(bytes.coerceAtLeast(0L))} B"
    }

    fun formatPercent(fraction: Float): String {
        val pct = (fraction.coerceIn(0f, 1f) * 100f)
        return when {
            pct == 0f -> "0%"
            pct < 0.1f -> "<0.1%"
            pct < 10f -> String.format(Locale.US, "%.1f%%", pct)
            else -> String.format(Locale.US, "%.0f%%", pct)
        }
    }

    fun formatDate(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return "—"
        return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
            .format(Date(timestampMillis))
    }

    fun formatRelativeTime(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return ""
        val delta = System.currentTimeMillis() - timestampMillis
        val minutes = delta / 60_000L
        val hours = delta / 3_600_000L
        val days = delta / 86_400_000L
        return when {
            delta < 60_000L -> "Just now"
            minutes < 60L -> "${minutes}m ago"
            hours < 24L -> "${hours}h ago"
            days < 7L -> "${days}d ago"
            else -> formatDate(timestampMillis)
        }
    }

    fun fileExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return ""
        return name.substring(dot + 1).lowercase(Locale.US)
    }

    fun classifyFile(name: String, mimeType: String): FileCategory {
        val mime = mimeType.lowercase(Locale.US)
        when {
            mime.startsWith("video/") -> return FileCategory.VIDEOS
            mime.startsWith("image/") -> return FileCategory.IMAGES
            mime.startsWith("audio/") -> return FileCategory.AUDIO
            mime == "application/vnd.android.package-archive" -> return FileCategory.APPS
            mime == "application/pdf" ||
                mime.startsWith("text/") ||
                mime.contains("word") ||
                mime.contains("spreadsheet") ||
                mime.contains("presentation") ||
                mime.contains("officedocument") ||
                mime == "application/rtf" ||
                mime == "application/epub+zip" ||
                mime == "application/json" ||
                mime == "application/xml" -> return FileCategory.DOCUMENTS
            mime == "application/zip" ||
                mime == "application/x-tar" ||
                mime == "application/gzip" ||
                mime == "application/x-gzip" ||
                mime == "application/x-7z-compressed" ||
                mime == "application/x-rar-compressed" ||
                mime == "application/vnd.rar" ||
                mime == "application/x-bzip2" ||
                mime == "application/x-xz" -> return FileCategory.ARCHIVES
        }

        return when (fileExtension(name)) {
            "mp4", "mkv", "mov", "avi", "webm", "wmv", "flv", "3gp", "m4v", "ts", "mts" -> FileCategory.VIDEOS
            "jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "svg", "raw", "dng", "cr2", "nef", "tiff", "avif" -> FileCategory.IMAGES
            "mp3", "wav", "flac", "aac", "ogg", "m4a", "wma", "opus", "aiff", "mid", "midi" -> FileCategory.AUDIO
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "rtf", "odt", "ods", "odp", "epub", "json", "xml", "log", "html" -> FileCategory.DOCUMENTS
            "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "iso", "dmg", "cab" -> FileCategory.ARCHIVES
            "apk", "apks", "xapk", "aab", "dex", "obb", "exe", "msi" -> FileCategory.APPS
            else -> FileCategory.OTHER
        }
    }

    fun dominantCategory(categoryBytes: Map<FileCategory, Long>): FileCategory {
        return categoryBytes.entries.maxByOrNull { it.value }?.key ?: FileCategory.OTHER
    }
}
