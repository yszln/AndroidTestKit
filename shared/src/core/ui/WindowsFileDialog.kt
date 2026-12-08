package com.yszln.android.androidkit.core.ui

import com.sun.jna.Function
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import com.sun.jna.WString
import com.sun.jna.platform.win32.Guid.GUID
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.EventQueue
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.io.File
import java.lang.ref.Reference
import java.util.concurrent.FutureTask

/** Windows Common Item Dialog, backed by IFileOpenDialog and IFileSaveDialog. */
internal object WindowsFileDialog {
    private const val CLSID_FILE_OPEN_DIALOG = "{DC1C5A9C-E88A-4DDE-A5A1-60F82A20AEF7}"
    private const val CLSID_FILE_SAVE_DIALOG = "{C0B4E2F3-BA21-4773-8DBA-335EC946EB8B}"
    private const val IID_FILE_OPEN_DIALOG = "{D57C7288-D4AD-4768-BE02-9D969532D960}"
    private const val IID_FILE_SAVE_DIALOG = "{84BCCD23-5FDE-4CDB-AEA4-AF64B83D78AB}"
    private const val IID_SHELL_ITEM = "{43826D1E-E718-42EE-BC55-A1E261C37BFE}"
    private const val FOS_PICKFOLDERS = 0x20
    private const val FOS_FORCEFILESYSTEM = 0x40
    private const val FOS_ALLOWMULTISELECT = 0x200
    private const val SIGDN_FILESYSPATH = 0x80058000.toInt()
    private const val ERROR_CANCELLED_HRESULT = 0x800704C7.toInt()

    // Slots include the three IUnknown methods at the start of each COM interface.
    private const val RELEASE = 2
    private const val SHOW = 3
    private const val SET_FILE_TYPES = 4
    private const val SET_OPTIONS = 9
    private const val GET_OPTIONS = 10
    private const val SET_DEFAULT_FOLDER = 11
    private const val SET_FILE_NAME = 15
    private const val SET_TITLE = 17
    private const val GET_RESULT = 20
    private const val GET_RESULTS = 27
    private const val SHELL_ITEM_GET_DISPLAY_NAME = 5
    private const val SHELL_ITEM_ARRAY_GET_COUNT = 7
    private const val SHELL_ITEM_ARRAY_GET_ITEM_AT = 8

    private val ole32 get() = Ole32.INSTANCE
    private val shell32 by lazy { Native.load("shell32", ShellItems::class.java) }

    fun show(
        title: String,
        initialDirectory: File,
        directories: Boolean,
        multiple: Boolean,
        defaultFileName: String?,
        extensions: List<String>,
        description: String
    ): List<File> {
        val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
            ?.takeIf { it.isShowing }
            ?.let(Native::getWindowPointer)
        val eventLoop = if (EventQueue.isDispatchThread()) {
            Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
        } else null

        // Keep the AWT event queue responsive while the native dialog owns its STA thread.
        val task = FutureTask {
            try {
                showNative(owner, title, initialDirectory, directories, multiple, defaultFileName, extensions, description)
            } finally {
                eventLoop?.let { EventQueue.invokeLater { it.exit() } }
            }
        }
        Thread(task, "Windows file dialog").apply { isDaemon = true }.start()
        eventLoop?.enter()
        return task.get()
    }

    private fun showNative(
        owner: Pointer?,
        title: String,
        initialDirectory: File,
        directories: Boolean,
        multiple: Boolean,
        defaultFileName: String?,
        extensions: List<String>,
        description: String
    ): List<File> {
        checkResult("CoInitializeEx", ole32.CoInitializeEx(null, Ole32.COINIT_APARTMENTTHREADED).toInt())
        try {
            val save = defaultFileName != null
            val dialogRef = PointerByReference()
            checkResult("CoCreateInstance", ole32.CoCreateInstance(
                GUID(if (save) CLSID_FILE_SAVE_DIALOG else CLSID_FILE_OPEN_DIALOG),
                null,
                1, // CLSCTX_INPROC_SERVER
                GUID(if (save) IID_FILE_SAVE_DIALOG else IID_FILE_OPEN_DIALOG),
                dialogRef
            ).toInt())
            val dialog = dialogRef.value
            try {
                val options = IntByReference()
                checkResult("GetOptions", dialog.call(GET_OPTIONS, options))
                var flags = options.value or FOS_FORCEFILESYSTEM
                if (directories) flags = flags or FOS_PICKFOLDERS
                if (multiple) flags = flags or FOS_ALLOWMULTISELECT
                checkResult("SetOptions", dialog.call(SET_OPTIONS, flags))
                checkResult("SetTitle", dialog.call(SET_TITLE, WString(title)))
                setDefaultFolder(dialog, initialDirectory)

                if (defaultFileName != null) {
                    checkResult("SetFileName", dialog.call(SET_FILE_NAME, WString(defaultFileName)))
                }
                val filters = if (extensions.isNotEmpty()) {
                    val pattern = extensions.joinToString(";") { "*.$it" }
                    StringArray(arrayOf(description, pattern, "所有文件", "*.*"), true)
                } else null
                try {
                    if (filters != null) checkResult("SetFileTypes", dialog.call(SET_FILE_TYPES, 2, filters))
                    val result = dialog.call(SHOW, owner)
                    if (result == ERROR_CANCELLED_HRESULT) return emptyList()
                    checkResult("Show", result)
                    return if (multiple) readMultipleResults(dialog) else {
                        val item = PointerByReference()
                        checkResult("GetResult", dialog.call(GET_RESULT, item))
                        listOf(readFileAndRelease(item.value))
                    }
                } finally {
                    Reference.reachabilityFence(filters)
                }
            } finally {
                dialog.call(RELEASE)
            }
        } finally {
            ole32.CoUninitialize()
        }
    }

    private fun setDefaultFolder(dialog: Pointer, directory: File) {
        val folder = PointerByReference()
        val result = shell32.SHCreateItemFromParsingName(
            WString(directory.absolutePath), null, GUID(IID_SHELL_ITEM), folder
        )
        if (result < 0) return
        try {
            checkResult("SetDefaultFolder", dialog.call(SET_DEFAULT_FOLDER, folder.value))
        } finally {
            folder.value.call(RELEASE)
        }
    }

    private fun readMultipleResults(dialog: Pointer): List<File> {
        val itemsRef = PointerByReference()
        checkResult("GetResults", dialog.call(GET_RESULTS, itemsRef))
        val items = itemsRef.value
        try {
            val count = IntByReference()
            checkResult("GetCount", items.call(SHELL_ITEM_ARRAY_GET_COUNT, count))
            return List(count.value) { index ->
                val item = PointerByReference()
                checkResult("GetItemAt", items.call(SHELL_ITEM_ARRAY_GET_ITEM_AT, index, item))
                readFileAndRelease(item.value)
            }
        } finally {
            items.call(RELEASE)
        }
    }

    private fun readFileAndRelease(item: Pointer): File {
        try {
            val path = PointerByReference()
            checkResult("GetDisplayName", item.call(SHELL_ITEM_GET_DISPLAY_NAME, SIGDN_FILESYSPATH, path))
            try {
                return File(path.value.getWideString(0))
            } finally {
                ole32.CoTaskMemFree(path.value)
            }
        } finally {
            item.call(RELEASE)
        }
    }

    private fun Pointer.call(slot: Int, vararg arguments: Any?): Int {
        val method = getPointer(0).getPointer(slot.toLong() * Native.POINTER_SIZE)
        return Function.getFunction(method, Function.ALT_CONVENTION).invokeInt(arrayOf(this, *arguments))
    }

    private fun checkResult(method: String, result: Int) {
        check(result >= 0) { "$method failed with HRESULT 0x${result.toUInt().toString(16)}" }
    }

    interface ShellItems : StdCallLibrary {
        fun SHCreateItemFromParsingName(
            path: WString,
            bindContext: Pointer?,
            iid: GUID,
            item: PointerByReference
        ): Int
    }
}
