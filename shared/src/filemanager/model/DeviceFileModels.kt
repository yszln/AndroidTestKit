package com.yszln.android.androidkit.filemanager.model

enum class DeviceFileType {
    DIRECTORY,
    FILE,
    SYMLINK,
    OTHER
}

data class DeviceFileEntry(
    val name: String,
    val fullPath: String,
    val type: DeviceFileType,
    val sizeBytes: Long?,
    val permissions: String,
    val modifiedTime: String,
    val symlinkTarget: String? = null,
    val pointsToDirectory: Boolean = (type == DeviceFileType.DIRECTORY || type == DeviceFileType.SYMLINK)
) {
    val isDirectoryLike: Boolean get() = pointsToDirectory

    val extension: String get() = name.substringAfterLast('.', "").lowercase()

    val isPreviewableText: Boolean
        get() = !isDirectoryLike && (
            extension in TEXT_EXTENSIONS || (sizeBytes != null && sizeBytes in 1..(64 * 1024) && extension.isEmpty())
            )

    val isApkOrAab: Boolean get() = !isDirectoryLike && (extension == "apk" || extension == "aab")

    val formattedSize: String
        get() = if (isDirectoryLike) "目录" else sizeBytes?.let { formatByteCount(it) } ?: "-"

    companion object {
        private val TEXT_EXTENSIONS = setOf(
            "txt", "log", "json", "xml", "properties", "prop", "conf", "cfg",
            "ini", "csv", "md", "html", "htm", "js", "css", "yaml", "yml", "sh", "trace"
        )

        fun formatByteCount(bytes: Long): String = when {
            bytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format("%.2f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}

data class FileBookmark(val label: String, val path: String) {
    companion object {
        val DEFAULT_QA_BOOKMARKS = listOf(
            FileBookmark("系统根目录 (/)", "/"),
            FileBookmark("应用沙盒 (/data/data)", "/data/data"),
            FileBookmark("共享存储 (/storage/emulated/0)", "/storage/emulated/0"),
            FileBookmark("Download", "/storage/emulated/0/Download"),
            FileBookmark("相册截图 (DCIM)", "/storage/emulated/0/DCIM"),
            FileBookmark("测试临时 (/data/local/tmp)", "/data/local/tmp")
        )
    }
}
