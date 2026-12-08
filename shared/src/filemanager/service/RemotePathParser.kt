package com.yszln.android.androidkit.filemanager.service

import com.yszln.android.androidkit.filemanager.model.DeviceFileEntry
import com.yszln.android.androidkit.filemanager.model.DeviceFileType

object RemotePathParser {

    data class SandboxContext(val packageName: String)

    private val LS_DATE_LINE_REGEX = Regex(
        """^([bcdlps-][rwxstST?-]{9}[+@.]?)\s+(?:\d+|\?)\s+\S+\s+\S+\s+(\d+|\?)?\s*(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?)\s+(.*)$"""
    )

    private val LS_QUESTION_FALLBACK_REGEX = Regex(
        """^([bcdlps-][rwxstST?-]{9}[+@.]?)\s+(?:\?\s+)+(.+)$"""
    )

    fun resolveSandboxContext(normalizedPath: String, explicitRunAs: String = ""): SandboxContext? {
        if (explicitRunAs.isNotBlank() &&
            (normalizedPath.startsWith("/data/data/") || normalizedPath.startsWith("/data/user/0/"))
        ) {
            return SandboxContext(explicitRunAs.trim())
        }
        for (prefix in listOf("/data/data/", "/data/user/0/")) {
            if (normalizedPath.startsWith(prefix)) {
                val pkg = normalizedPath.removePrefix(prefix).substringBefore('/').trim()
                if (pkg.isNotBlank() && pkg.contains('.')) return SandboxContext(pkg)
            }
        }
        return null
    }

    fun normalizeRemotePath(raw: String): String {
        val replaced = raw.trim().replace('\\', '/')
        if (replaced.isEmpty() || replaced == "/") return "/"
        val stack = ArrayDeque<String>()
        for (part in replaced.split('/').filter { it.isNotBlank() && it != "." }) {
            if (part == "..") {
                if (stack.isNotEmpty()) stack.removeLast()
            } else {
                stack.addLast(part)
            }
        }
        return if (stack.isEmpty()) "/" else "/" + stack.joinToString("/")
    }

    fun joinRemotePath(parent: String, childName: String): String {
        val cleanParent = normalizeRemotePath(parent)
        val cleanChild = childName.trim('/')
        return if (cleanParent == "/") "/$cleanChild" else "$cleanParent/$cleanChild"
    }

    fun parentRemotePath(path: String): String {
        val norm = normalizeRemotePath(path)
        if (norm == "/") return "/"
        val idx = norm.lastIndexOf('/')
        return if (idx <= 0) "/" else norm.substring(0, idx)
    }

    fun shellSingleQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun parseLsLaOutput(parentDir: String, output: String): List<DeviceFileEntry> {
        val normalizedParent = normalizeRemotePath(parentDir)
        val entries = mutableListOf<DeviceFileEntry>()

        output.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd('\r', '\n').trimStart()
            if (line.isEmpty() || line.startsWith("total ")) return@forEach

            val match = LS_DATE_LINE_REGEX.matchEntire(line)
            if (match != null) {
                val perms = match.groupValues[1]
                val sizeStr = match.groupValues[2]
                val dateTime = match.groupValues[3]
                val tail = match.groupValues[4]

                val type = fileTypeFromPermChar(perms[0])
                val (name, linkTarget) = if (type == DeviceFileType.SYMLINK && tail.contains(" -> ")) {
                    val arrow = tail.indexOf(" -> ")
                    tail.substring(0, arrow) to tail.substring(arrow + 4)
                } else tail to null

                if (name == "." || name == "..") return@forEach
                entries.add(
                    DeviceFileEntry(
                        name = name,
                        fullPath = joinRemotePath(normalizedParent, name),
                        type = type,
                        sizeBytes = sizeStr.toLongOrNull(),
                        permissions = perms,
                        modifiedTime = dateTime,
                        symlinkTarget = linkTarget
                    )
                )
                return@forEach
            }

            val fallback = LS_QUESTION_FALLBACK_REGEX.matchEntire(line)
            if (fallback != null) {
                val perms = fallback.groupValues[1]
                val name = fallback.groupValues[2].trim()
                if (name != "." && name != "..") {
                    entries.add(
                        DeviceFileEntry(
                            name = name,
                            fullPath = joinRemotePath(normalizedParent, name),
                            type = fileTypeFromPermChar(perms[0]),
                            sizeBytes = null,
                            permissions = perms,
                            modifiedTime = "-"
                        )
                    )
                }
            }
        }

        return entries.sortedWith(
            compareByDescending<DeviceFileEntry> { it.isDirectoryLike }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    private fun fileTypeFromPermChar(ch: Char): DeviceFileType = when (ch) {
        'd' -> DeviceFileType.DIRECTORY
        '-' -> DeviceFileType.FILE
        'l' -> DeviceFileType.SYMLINK
        else -> DeviceFileType.OTHER
    }
}
