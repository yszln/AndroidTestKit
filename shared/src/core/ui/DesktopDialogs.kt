package com.yszln.android.androidkit.core.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sun.jna.Platform
import org.jetbrains.skia.Image as SkiaImage
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

object DesktopDialogs {

    internal val usesWindowsFileDialogs = Platform.isWindows()

    private fun defaultLocalDir(): File {
        val home = File(System.getProperty("user.home").orEmpty())
        val downloads = File(home, "Downloads")
        return when {
            downloads.isDirectory -> downloads
            home.isDirectory -> home
            else -> File(".")
        }
    }

    fun pickFile(
        title: String,
        extensions: List<String>,
        description: String
    ): String? = runCatching {
        if (usesWindowsFileDialogs) {
            return showWindowsDialog(title, extensions = extensions, description = description)
                .firstOrNull()?.absolutePath
        }
        val chooser = JFileChooser(defaultLocalDir()).apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.FILES_ONLY
            if (extensions.isNotEmpty()) {
                fileFilter = FileNameExtensionFilter(description, *extensions.toTypedArray())
            }
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFile?.absolutePath
        } else null
    }.getOrNull()

    fun pickFilesOrDirectoriesForUpload(title: String, directories: Boolean = false): List<File> = runCatching {
        if (usesWindowsFileDialogs) {
            return showWindowsDialog(title, directories = directories, multiple = true)
        }
        val chooser = JFileChooser(defaultLocalDir()).apply {
            dialogTitle = title
            fileSelectionMode = if (directories) JFileChooser.DIRECTORIES_ONLY else JFileChooser.FILES_AND_DIRECTORIES
            isMultiSelectionEnabled = true
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFiles?.toList()?.takeIf { it.isNotEmpty() } ?: listOfNotNull(chooser.selectedFile)
        } else emptyList()
    }.getOrDefault(emptyList())

    fun pickDirectory(title: String): File? = runCatching {
        if (usesWindowsFileDialogs) return showWindowsDialog(title, directories = true).firstOrNull()
        val chooser = JFileChooser(defaultLocalDir()).apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        }
        if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }.getOrNull()

    fun pickSaveFile(title: String, defaultFileName: String): File? = runCatching {
        if (usesWindowsFileDialogs) return showWindowsDialog(title, defaultFileName = defaultFileName).firstOrNull()
        val chooser = JFileChooser(defaultLocalDir()).apply {
            dialogTitle = title
            selectedFile = File(defaultLocalDir(), defaultFileName)
        }
        if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }.getOrNull()

    private fun showWindowsDialog(
        title: String,
        directories: Boolean = false,
        multiple: Boolean = false,
        defaultFileName: String? = null,
        extensions: List<String> = emptyList(),
        description: String = ""
    ): List<File> =
        runCatching {
            WindowsFileDialog.show(title, defaultLocalDir(), directories, multiple, defaultFileName, extensions, description)
        }.onFailure {
            System.getLogger(DesktopDialogs::class.java.name)
                .log(System.Logger.Level.ERROR, "Windows 文件对话框打开失败", it)
        }.getOrDefault(emptyList())

    fun copyToClipboard(text: String) {
        runCatching {
            val sel = StringSelection(text)
            Toolkit.getDefaultToolkit().systemClipboard.setContents(sel, sel)
        }
    }

    fun readFromClipboard(): String? = runCatching {
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
            clipboard.getData(DataFlavor.stringFlavor) as? String
        } else null
    }.getOrNull()

    fun decodeImageBitmapOrNull(bytes: ByteArray?): ImageBitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
            ?: runCatching { ImageIO.read(ByteArrayInputStream(bytes))?.toComposeImageBitmap() }.getOrNull()
    }
}
