package com.example.shizuku

/**
 * Lossless line/field escaping codec for AIDL string records so filenames containing
 * literal tabs, newlines, carriage returns, or backslashes never corrupt chunked parsing.
 */
object ShizukuWireCodec {
    const val EOF_MARKER = "__EOF__"
    const val TRUNCATED_MARKER = "__TRUNCATED__"
    const val ERROR_PREFIX = "ERR:"

    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    fun isValidPackageName(pkg: String): Boolean {
        return pkg.length in 3..255 && PACKAGE_NAME_REGEX.matches(pkg)
    }

    fun escapeField(value: String): String {
        var needsEscape = false
        for (ch in value) {
            if (ch == '\\' || ch == '\t' || ch == '\n' || ch == '\r') {
                needsEscape = true
                break
            }
        }
        if (!needsEscape) return value
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\t' -> sb.append("\\t")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun unescapeField(value: String): String {
        if ('\\' !in value) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    '\\' -> sb.append('\\')
                    't' -> sb.append('\t')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    else -> {
                        sb.append('\\')
                        sb.append(next)
                    }
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    fun encodeRecord(vararg fields: String): String {
        val sb = StringBuilder(64)
        fields.forEachIndexed { idx, field ->
            if (idx > 0) sb.append('\t')
            sb.append(escapeField(field))
        }
        return sb.toString()
    }

    fun decodeRecord(line: String, expectedFields: Int): List<String>? {
        if (expectedFields <= 0 ||
            line.isEmpty() ||
            line == TRUNCATED_MARKER ||
            line == EOF_MARKER ||
            line.startsWith(ERROR_PREFIX)
        ) {
            return null
        }
        val raw = line.split('\t')
        if (raw.size != expectedFields) return null
        return raw.map(::unescapeField)
    }
}
