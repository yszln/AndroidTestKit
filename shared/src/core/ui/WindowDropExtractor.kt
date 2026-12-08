package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.draganddrop.dragData
import java.awt.datatransfer.DataFlavor
import java.io.File
import java.net.URI

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.fileDropTarget(
    enabled: Boolean = true,
    onDraggingChange: (Boolean) -> Unit = {},
    onFilesDropped: (List<File>) -> Boolean
): Modifier {
    if (!enabled) return this
    val currentOnDrag by rememberUpdatedState(onDraggingChange)
    val currentOnDrop by rememberUpdatedState(onFilesDropped)
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                currentOnDrag(true)
            }

            override fun onMoved(event: DragAndDropEvent) {
                currentOnDrag(true)
            }

            override fun onExited(event: DragAndDropEvent) {
                currentOnDrag(false)
            }

            override fun onEnded(event: DragAndDropEvent) {
                currentOnDrag(false)
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                currentOnDrag(false)
                val files = WindowDropExtractor.extractDroppedFiles(event)
                return if (files.isNotEmpty()) currentOnDrop(files) else false
            }
        }
    }
    return this.dragAndDropTarget(shouldStartDragAndDrop = { true }, target = target)
}

object WindowDropExtractor {

    @OptIn(ExperimentalComposeUiApi::class)
    fun extractDroppedFiles(event: DragAndDropEvent): List<File> {
        val dragDataFiles = runCatching {
            val data = event.dragData()
            if (data is DragData.FilesList) {
                data.readFiles().mapNotNull { uriStr -> runCatching { File(URI(uriStr)) }.getOrNull() }
            } else emptyList()
        }.getOrDefault(emptyList())
        if (dragDataFiles.isNotEmpty()) return dragDataFiles

        val transferable = runCatching { event.awtTransferable }.getOrNull() ?: return emptyList()

        if (runCatching { transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) }.getOrDefault(false)) {
            val files = runCatching {
                (transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>)
                    ?.mapNotNull { it as? File }
                    .orEmpty()
            }.getOrDefault(emptyList())
            if (files.isNotEmpty()) return files
        }

        val uriListFlavor = runCatching { DataFlavor("text/uri-list;class=java.lang.String") }.getOrNull()
        for (flavor in listOfNotNull(uriListFlavor, DataFlavor.stringFlavor)) {
            if (runCatching { transferable.isDataFlavorSupported(flavor) }.getOrDefault(false)) {
                val raw = runCatching { transferable.getTransferData(flavor) as? String }.getOrNull().orEmpty()
                val parsed = parseDroppedUriLines(raw)
                if (parsed.isNotEmpty()) return parsed
            }
        }
        return emptyList()
    }

    fun parseDroppedUriLines(rawText: String): List<File> {
        return rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                runCatching {
                    if (line.startsWith("file:", ignoreCase = true)) File(URI(line))
                    else File(line.trim('"')).takeIf { it.exists() }
                }.getOrNull()
            }
            .toList()
    }
}
