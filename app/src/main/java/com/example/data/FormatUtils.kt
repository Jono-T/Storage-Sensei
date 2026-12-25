package com.example.data

import android.content.Context
import android.text.format.DateUtils
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10

object FormatUtils {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
    private val thousandBd = BigDecimal.valueOf(1000L)

    fun formatBytes(bytes: Long, locale: Locale = Locale.getDefault()): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1000L) return "$safe B"
        var unitIndex = (log10(safe.toDouble()) / log10(1000.0)).toInt().coerceIn(0, units.lastIndex)
        var scaled: BigDecimal = BigDecimal.valueOf(safe)
            .divide(thousandBd.pow(unitIndex), 6, RoundingMode.HALF_UP)

        // Roll over to the next unit when HALF_UP rounding would display "1000" (e.g. 999_500 B -> "1.00 MB")
        while (unitIndex < units.lastIndex) {
            val scale = when {
                scaled >= BigDecimal.valueOf(100) -> 0
                scaled >= BigDecimal.TEN -> 1
                else -> 2
            }
            val rounded = scaled.setScale(scale, RoundingMode.HALF_UP)
            if (rounded >= thousandBd) {
                unitIndex++
                scaled = BigDecimal.valueOf(safe)
                    .divide(thousandBd.pow(unitIndex), 6, RoundingMode.HALF_UP)
            } else {
                scaled = rounded
                break
            }
        }

        val finalValue = scaled.toDouble()
        val formatted = when {
            finalValue >= 100.0 -> String.format(locale, "%.0f", finalValue)
            finalValue >= 10.0 -> String.format(locale, "%.1f", finalValue)
            else -> String.format(locale, "%.2f", finalValue)
        }
        return "$formatted ${units[unitIndex]}"
    }

    fun formatExactBytes(bytes: Long, locale: Locale = Locale.getDefault()): String {
        return "${NumberFormat.getIntegerInstance(locale).format(bytes.coerceAtLeast(0L))} B"
    }

    fun formatPercent(fraction: Float, locale: Locale = Locale.getDefault()): String {
        val pct = (fraction.coerceIn(0f, 1f) * 100f)
        return when {
            pct == 0f -> "0%"
            pct < 0.1f -> "<0.1%"
            pct < 10f -> String.format(locale, "%.1f%%", pct)
            else -> String.format(locale, "%.0f%%", pct)
        }
    }

    fun formatDate(timestampMillis: Long, locale: Locale = Locale.getDefault()): String {
        if (timestampMillis <= 0L) return "—"
        return DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
            .format(Date(timestampMillis))
    }

    fun formatRelativeTime(timestampMillis: Long, locale: Locale = Locale.getDefault()): String {
        if (timestampMillis <= 0L) return ""
        val delta = System.currentTimeMillis() - timestampMillis
        if (delta < 0L) return formatDate(timestampMillis, locale)
        val minutes = delta / 60_000L
        val hours = delta / 3_600_000L
        val days = delta / 86_400_000L
        return when {
            delta < 60_000L -> "Just now"
            minutes < 60L -> "${minutes}m ago"
            hours < 24L -> "${hours}h ago"
            days < 7L -> "${days}d ago"
            else -> formatDate(timestampMillis, locale)
        }
    }

    fun formatRelativeTime(context: Context, timestampMillis: Long): String {
        if (timestampMillis <= 0L) return ""
        val now = System.currentTimeMillis()
        if (timestampMillis > now) return formatDate(timestampMillis)
        return DateUtils.getRelativeTimeSpanString(
            timestampMillis,
            now,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }

    fun fileExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return ""
        return name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun classifyFile(name: String, mimeType: String): FileCategory {
        val mime = mimeType.lowercase(Locale.ROOT)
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

        // ".ts" is intentionally omitted from VIDEOS because it collides with TypeScript source files;
        // MPEG transport streams are still classified as VIDEOS via video/mp2t or video/* MIME types.
        return when (fileExtension(name)) {
            "mp4", "mkv", "mov", "avi", "webm", "wmv", "flv", "3gp", "m4v", "mts", "m2ts" -> FileCategory.VIDEOS
            "jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "svg", "raw", "dng", "cr2", "nef", "tiff", "avif" -> FileCategory.IMAGES
            "mp3", "wav", "flac", "aac", "ogg", "m4a", "wma", "opus", "aiff", "mid", "midi" -> FileCategory.AUDIO
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "rtf", "odt", "ods", "odp", "epub", "json", "xml", "log", "html" -> FileCategory.DOCUMENTS
            "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "iso", "dmg", "cab" -> FileCategory.ARCHIVES
            "apk", "apks", "xapk", "aab", "dex", "obb", "exe", "msi" -> FileCategory.APPS
            else -> FileCategory.OTHER
        }
    }

    fun dominantCategory(categoryBytes: Map<FileCategory, Long>): FileCategory {
        return categoryBytes.entries
            .filter { it.value > 0L }
            .maxByOrNull { it.value }
            ?.key
            ?: FileCategory.OTHER
    }
}
