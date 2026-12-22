package com.activitytrace.search

/**
 * Local-only recent search history stored as a JSON-array string.
 *
 * Only executed (debounced/committed) queries are recorded; keystrokes are not.
 * Query text is kept on-device in SharedPreferences and never logged.
 */
object SearchHistory {
    const val PREF_KEY = "search_history_json"
    const val PREF_ENABLED = "search_history_enabled"
    const val MAX_ENTRIES = 20

    fun read(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            decodeJsonStringArray(raw)
                .map { it.trim().take(QueryParser.MAX_QUERY_LENGTH) }
                .filter { it.isNotEmpty() }
                .take(MAX_ENTRIES)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun write(entries: List<String>): String =
        entries.take(MAX_ENTRIES).joinToString(prefix = "[", postfix = "]") { encodeJsonString(it) }

    /** Adds [query] to the front, deduped case-insensitively, newest-first. */
    fun record(existing: List<String>, query: String, maxEntries: Int = MAX_ENTRIES): List<String> {
        val normalized = query.trim().take(QueryParser.MAX_QUERY_LENGTH)
        if (normalized.isEmpty()) return existing.take(maxEntries)
        val withoutDuplicate = existing.filterNot { it.equals(normalized, ignoreCase = true) }
        return listOf(normalized) + withoutDuplicate.take((maxEntries - 1).coerceAtLeast(0))
    }

    fun remove(existing: List<String>, query: String): List<String> =
        existing.filterNot { it.equals(query.trim(), ignoreCase = true) }

    private fun encodeJsonString(value: String): String = buildString {
        append('"')
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    private fun decodeJsonStringArray(raw: String): List<String> {
        val s = raw.trim()
        if (!s.startsWith("[") || !s.endsWith("]")) return emptyList()
        val out = mutableListOf<String>()
        var i = 1
        while (i < s.lastIndex) {
            while (i < s.lastIndex && s[i].isWhitespace()) i++
            if (i >= s.lastIndex) break
            val ch = s[i]
            if (ch == ',') {
                i++
                continue
            }
            if (ch != '"') return emptyList()
            i++
            val sb = StringBuilder()
            var closed = false
            while (i < s.length) {
                val c = s[i++]
                if (c == '"') {
                    closed = true
                    break
                }
                if (c == '\\') {
                    if (i >= s.length) return emptyList()
                    when (val esc = s[i++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000c')
                        'u' -> {
                            if (i + 4 > s.length) return emptyList()
                            val hex = s.substring(i, i + 4)
                            val code = hex.toIntOrNull(16) ?: return emptyList()
                            sb.append(code.toChar())
                            i += 4
                        }
                        else -> return emptyList()
                    }
                } else {
                    sb.append(c)
                }
            }
            if (!closed) return emptyList()
            out += sb.toString()
            while (i < s.lastIndex && s[i].isWhitespace()) i++
            if (i < s.lastIndex && s[i] == ',') i++
        }
        return out
    }
}
