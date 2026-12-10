package com.yszln.android.androidkit.ios.service

import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.ios.model.IosFileDomain
import com.yszln.android.androidkit.ios.model.IosFileEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class IosFilePreview(val name: String, val text: String, val truncated: Boolean)

data class IosFilesUiState(
    val domain: IosFileDomain = IosFileDomain.MEDIA,
    /** 应用沙盒域需要的 Bundle ID。 */
    val bundleId: String = "",
    val path: String = "/",
    val entries: List<IosFileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val busy: String? = null,
    val error: String? = null,
    val preview: IosFilePreview? = null
) {
    val needsBundle: Boolean get() = domain == IosFileDomain.APP || domain == IosFileDomain.APP_DOCS
    val breadcrumbs: List<Pair<String, String>>
        get() {
            val parts = path.split('/').filter { it.isNotEmpty() }
            return buildList {
                add("根目录" to "/")
                var acc = ""
                parts.forEach { acc += "/$it"; add(it to acc) }
            }
        }
}

/** iOS 文件管理：相册与媒体（AFC）、崩溃日志、应用沙盒（house_arrest）。 */
class IosFileController(
    private val scope: CoroutineScope,
    private val service: IosDeviceService,
    private val notifications: NotificationCenter,
    private val udidProvider: () -> String?
) {
    private val _state = MutableStateFlow(IosFilesUiState())
    val state: StateFlow<IosFilesUiState> = _state.asStateFlow()
    private var listJob: Job? = null

    fun join(dir: String, name: String): String = if (dir == "/") "/$name" else "${dir.trimEnd('/')}/$name"

    private fun parent(path: String): String = path.trimEnd('/').substringBeforeLast('/', "").ifEmpty { "/" }

    /** 切换设备后重置浏览位置。 */
    fun reset() {
        listJob?.cancel()
        _state.update { IosFilesUiState(domain = it.domain, bundleId = "") }
    }

    fun setDomain(domain: IosFileDomain) {
        _state.update { it.copy(domain = domain, path = "/", entries = emptyList(), error = null, preview = null) }
        if (!_state.value.needsBundle) refresh()
    }

    fun setBundleId(bundleId: String) {
        _state.update { it.copy(bundleId = bundleId.trim()) }
    }

    /** 应用沙盒域：选定应用后进入根目录。 */
    fun openApp(bundleId: String) {
        _state.update { it.copy(bundleId = bundleId.trim(), path = "/", entries = emptyList(), error = null) }
        refresh()
    }

    fun refresh() = navigate(_state.value.path)

    fun navigate(path: String) {
        val udid = udidProvider() ?: return notifications.show("请先选择一台在线的 iOS 设备", isError = true)
        val s = _state.value
        if (s.needsBundle && s.bundleId.isBlank()) {
            _state.update { it.copy(error = "请先选择或输入应用的 Bundle ID") }
            return
        }
        listJob?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        listJob = scope.launch {
            service.fsList(udid, s.domain, s.bundleId, path)
                .onSuccess { entries -> _state.update { it.copy(path = path, entries = entries, isLoading = false) } }
                .onFailure { e -> _state.update { it.copy(isLoading = false, entries = emptyList(), path = path, error = friendly(e.message)) } }
        }
    }

    fun goUp() = navigate(parent(_state.value.path))

    fun open(entry: IosFileEntry) {
        if (entry.isDir) navigate(join(_state.value.path, entry.name)) else preview(entry)
    }

    fun preview(entry: IosFileEntry) {
        val udid = udidProvider() ?: return
        val s = _state.value
        runBusy("正在读取 ${entry.name}") {
            service.fsReadText(udid, s.domain, s.bundleId, join(s.path, entry.name))
                .onSuccess { (text, truncated) -> _state.update { it.copy(preview = IosFilePreview(entry.name, text, truncated)) } }
                .onFailure { notifications.show(friendly(it.message), isError = true) }
        }
    }

    fun closePreview() = _state.update { it.copy(preview = null) }

    /** 下载：文件保存为 [targetDir]/名称；目录保存到 [targetDir] 下以原名命名的子目录。 */
    fun download(entry: IosFileEntry, targetDir: File, onDone: (File) -> Unit = {}) {
        val udid = udidProvider() ?: return
        val s = _state.value
        val local = if (entry.isDir) targetDir else File(targetDir, entry.name)
        runBusy("正在下载 ${entry.name}") {
            service.fsPull(udid, s.domain, s.bundleId, join(s.path, entry.name), local)
                .onSuccess {
                    notifications.show("已下载: ${entry.name}")
                    onDone(targetDir)
                }
                .onFailure { notifications.show(friendly(it.message), isError = true) }
        }
    }

    fun upload(files: List<File>) {
        val udid = udidProvider() ?: return
        if (files.isEmpty()) return
        val s = _state.value
        runBusy("正在上传 ${files.size} 项") {
            var failed: String? = null
            for (f in files) {
                val remote = if (f.isDirectory) s.path else join(s.path, f.name)
                service.fsPush(udid, s.domain, s.bundleId, f, remote).onFailure { failed = friendly(it.message) }
                if (failed != null) break
            }
            failed?.let { notifications.show(it, isError = true) } ?: notifications.show("已上传 ${files.size} 项")
            refresh()
        }
    }

    fun delete(entry: IosFileEntry) {
        val udid = udidProvider() ?: return
        val s = _state.value
        runBusy("正在删除 ${entry.name}") {
            service.fsRemove(udid, s.domain, s.bundleId, join(s.path, entry.name))
                .onSuccess { notifications.show("已删除: ${entry.name}") }
                .onFailure { notifications.show(friendly(it.message), isError = true) }
            refresh()
        }
    }

    fun makeDirectory(name: String) {
        val udid = udidProvider() ?: return
        val clean = name.trim().trim('/')
        if (clean.isEmpty()) return
        val s = _state.value
        runBusy("正在新建文件夹") {
            service.fsMkdir(udid, s.domain, s.bundleId, join(s.path, clean))
                .onFailure { notifications.show(friendly(it.message), isError = true) }
            refresh()
        }
    }

    fun rename(entry: IosFileEntry, newName: String) {
        val udid = udidProvider() ?: return
        val clean = newName.trim().trim('/')
        if (clean.isEmpty() || clean == entry.name) return
        val s = _state.value
        runBusy("正在重命名") {
            service.fsRename(udid, s.domain, s.bundleId, join(s.path, entry.name), join(s.path, clean))
                .onFailure { notifications.show(friendly(it.message), isError = true) }
            refresh()
        }
    }

    private fun runBusy(label: String, block: suspend () -> Unit) {
        if (_state.value.busy != null) {
            notifications.show("当前正在${_state.value.busy}，请稍候", isError = true)
            return
        }
        _state.update { it.copy(busy = label) }
        scope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    private fun friendly(raw: String?): String {
        val msg = raw.orEmpty()
        return when {
            "ApplicationLookupFailed" in msg || "AppNotInstalled" in msg -> "未找到该应用，请检查 Bundle ID"
            "InstallationLookupFailed" in msg -> "无法访问该应用的沙盒：只有开发签名（可调试）的应用才允许访问完整沙盒，可改用「应用 Documents」"
            "VendContainer" in msg || "VendDocuments" in msg -> "该应用不允许访问沙盒（需开发签名，或启用文件共享后使用「应用 Documents」）"
            msg.isBlank() -> "操作失败"
            else -> msg
        }
    }
}
