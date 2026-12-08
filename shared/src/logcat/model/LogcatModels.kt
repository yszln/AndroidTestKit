package com.yszln.android.androidkit.logcat.model

enum class LogcatPriority(val code: Char, val label: String, val weight: Int) {
    VERBOSE('V', "Verbose (V)", 1),
    DEBUG('D', "Debug (D)", 2),
    INFO('I', "Info (I)", 3),
    WARN('W', "Warn (W)", 4),
    ERROR('E', "Error (E)", 5),
    FATAL('F', "Fatal/Assert (F)", 6);

    companion object {
        fun fromChar(c: Char): LogcatPriority = when (c.uppercaseChar()) {
            'V' -> VERBOSE
            'D' -> DEBUG
            'I' -> INFO
            'W' -> WARN
            'E' -> ERROR
            'F', 'A' -> FATAL
            else -> INFO
        }
    }
}

data class LogcatEntry(
    val id: Long,
    val timestamp: String,
    val pid: String,
    val tid: String,
    val priority: LogcatPriority,
    val tag: String,
    val message: String,
    val rawLine: String
) {
    val isCrashRelated: Boolean
        get() = tag.equals("AndroidRuntime", true) ||
            tag.equals("DEBUG", true) ||
            (tag.contains("ActivityManager", true) && message.contains(" died", true)) ||
            message.contains("FATAL EXCEPTION", true) ||
            message.contains("ANR in ", true)
}

data class LogcatFilter(
    val minPriority: LogcatPriority = LogcatPriority.VERBOSE,
    val keyword: String = "",
    val tagFilter: String = "",
    val packageNameFilter: String = "",
    val onlyCrashAndAnr: Boolean = false
) {
    fun matches(entry: LogcatEntry, resolvedPidsForPackage: Set<String>): Boolean {
        if (entry.priority.weight < minPriority.weight) return false
        if (onlyCrashAndAnr && !entry.isCrashRelated) return false

        if (packageNameFilter.isNotBlank()) {
            val pkg = packageNameFilter.trim()
            val matchesPid = resolvedPidsForPackage.isNotEmpty() && entry.pid in resolvedPidsForPackage
            val mentionsPkg = entry.message.contains(pkg, true) || entry.tag.contains(pkg, true)
            if (!matchesPid && !mentionsPkg) return false
        }

        if (tagFilter.isNotBlank() && !entry.tag.contains(tagFilter.trim(), true)) return false

        if (keyword.isNotBlank()) {
            val kw = keyword.trim()
            val hit = entry.message.contains(kw, true) || entry.tag.contains(kw, true) || entry.pid == kw
            if (!hit) return false
        }
        return true
    }
}
