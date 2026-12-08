package com.yszln.android.androidkit.mirror.service

import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import com.yszln.android.androidkit.filemanager.service.DeviceFileService
import com.yszln.android.androidkit.installer.model.InstallOptions
import com.yszln.android.androidkit.installer.service.ApkBatchInstaller
import com.yszln.android.androidkit.mirror.model.*
import com.yszln.android.androidkit.toolbox.service.AppControlService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class DeviceMirrorController(
    private val scope: CoroutineScope,
    private val mirrorService: DeviceMirrorService,
    private val appControlService: AppControlService,
    private val apkBatchInstaller: ApkBatchInstaller,
    private val fileService: DeviceFileService,
    private val toolLocator: SdkToolLocator,
    private val notifications: NotificationCenter,
    private val deviceProvider: () -> AdbDevice
) {
    private val _uiExtras = MutableStateFlow(MirrorUiState())

    val state: StateFlow<MirrorUiState> = combine(
        mirrorService.status,
        mirrorService.statusDetail,
        mirrorService.fps,
        mirrorService.warningMessage,
        _uiExtras
    ) { status, detail, fps, warning, extras ->
        extras.copy(
            status = status,
            statusDetail = detail,
            fps = fps,
            inputPermissionWarning = warning ?: extras.inputPermissionWarning
        )
    }.stateIn(scope, SharingStarted.Eagerly, MirrorUiState())

    val currentFrame: StateFlow<MirrorFrame?> = mirrorService.currentFrame

    private var lastMoveSentMs = 0L

    init {
        mirrorService.onDeviceClipboardReceived = { clipText ->
            if (clipText.isNotEmpty()) {
                DesktopDialogs.copyToClipboard(clipText)
                val preview = if (clipText.length > 28) clipText.take(28) + "..." else clipText
                notifications.show("已将手机剪贴板同步至电脑: $preview")
            }
        }
    }

    fun start() {
        val dev = deviceProvider()
        if (!dev.isOnline) {
            notifications.show("设备 ${dev.displayName} 当前离线，无法启动实时投屏", isError = true)
            return
        }
        _uiExtras.update { it.copy(deviceScreenOff = false, inputPermissionWarning = null) }
        mirrorService.startSession(dev.serial, _uiExtras.value.qualityPreset)
    }

    fun reconnect() = start()

    fun stop() {
        _uiExtras.update { it.copy(deviceScreenOff = false) }
        mirrorService.stopSession(restoreScreenIfOff = true)
    }

    fun dismissPermissionWarning() {
        _uiExtras.update { it.copy(inputPermissionWarning = null) }
    }

    fun toggleTextInputBar() {
        _uiExtras.update { it.copy(showTextInputBar = !it.showTextInputBar) }
    }

    fun setQualityPreset(preset: MirrorQualityPreset) {
        _uiExtras.update { it.copy(qualityPreset = preset) }
        mirrorService.sendCommand(
            MirrorCommand.VideoConfig(
                maxDimension = preset.maxDimension,
                jpegQuality = preset.jpegQuality,
                maxFps = preset.maxFps
            )
        )
    }

    // --- Real-time Touch & Scroll ---

    fun sendTouchDown(normX: Float, normY: Float) {
        lastMoveSentMs = 0L
        mirrorService.sendCommand(MirrorCommand.Touch(AndroidKeyCodes.TOUCH_DOWN, normX, normY))
    }

    fun sendTouchMove(normX: Float, normY: Float) {
        val now = System.currentTimeMillis()
        if (now - lastMoveSentMs < 12L) return // Throttle to ~80Hz
        lastMoveSentMs = now
        mirrorService.sendCommand(MirrorCommand.Touch(AndroidKeyCodes.TOUCH_MOVE, normX, normY))
    }

    fun sendTouchUp(normX: Float, normY: Float) {
        mirrorService.sendCommand(MirrorCommand.Touch(AndroidKeyCodes.TOUCH_UP, normX, normY))
    }

    fun sendTouchCancel() {
        mirrorService.sendCommand(MirrorCommand.Touch(AndroidKeyCodes.TOUCH_CANCEL, 0f, 0f))
    }

    fun sendScroll(normX: Float, normY: Float, hScroll: Float, vScroll: Float) {
        mirrorService.sendCommand(MirrorCommand.Scroll(normX, normY, hScroll, vScroll))
    }

    // --- Hardware & Navigation Keys ---

    fun pressNavBack() = clickKey(AndroidKeyCodes.KEYCODE_BACK)
    fun pressNavHome() = clickKey(AndroidKeyCodes.KEYCODE_HOME)
    fun pressNavRecents() = clickKey(AndroidKeyCodes.KEYCODE_APP_SWITCH)
    fun pressPower() = clickKey(AndroidKeyCodes.KEYCODE_POWER)
    fun pressWakeUp() = clickKey(AndroidKeyCodes.KEYCODE_WAKEUP)
    fun pressVolumeUp() = clickKey(AndroidKeyCodes.KEYCODE_VOLUME_UP)
    fun pressVolumeDown() = clickKey(AndroidKeyCodes.KEYCODE_VOLUME_DOWN)
    fun pressVolumeMute() = clickKey(AndroidKeyCodes.KEYCODE_VOLUME_MUTE)

    fun clickKey(keyCode: Int, metaState: Int = 0) {
        mirrorService.sendCommand(MirrorCommand.Key(AndroidKeyCodes.ACTION_CLICK, keyCode, metaState))
    }

    fun handleMappedKeyAction(action: MappedKeyAction) {
        when (action) {
            is MappedKeyAction.KeyEventAction -> clickKey(action.keyCode, action.metaState)
            MappedKeyAction.PasteFromHostClipboard -> {
                val clip = DesktopDialogs.readFromClipboard()
                if (!clip.isNullOrEmpty()) {
                    pasteTextToDevice(clip)
                }
            }
            MappedKeyAction.CopyFromDeviceClipboard -> {
                clickKey(AndroidKeyCodes.KEYCODE_COPY)
                scope.launch {
                    delay(90L)
                    mirrorService.sendCommand(MirrorCommand.GetClipboard)
                }
            }
            MappedKeyAction.CutFromDeviceClipboard -> {
                clickKey(AndroidKeyCodes.KEYCODE_CUT)
                scope.launch {
                    delay(90L)
                    mirrorService.sendCommand(MirrorCommand.GetClipboard)
                }
            }
            is MappedKeyAction.PasteLiteralText -> pasteTextToDevice(action.text)
        }
    }

    // --- Clipboard, Text Input, Status Bar, Rotation, Screen Off ---

    fun pasteTextToDevice(text: String) {
        if (text.isEmpty()) return
        mirrorService.sendCommand(MirrorCommand.SetClipboard(text = text, pasteImmediately = true))
    }

    fun pushHostClipboardToDevice(pasteImmediately: Boolean) {
        val text = DesktopDialogs.readFromClipboard()
        if (text.isNullOrEmpty()) {
            notifications.show("电脑剪贴板当前没有文本内容", isError = true)
            return
        }
        mirrorService.sendCommand(MirrorCommand.SetClipboard(text = text, pasteImmediately = pasteImmediately))
        notifications.show(if (pasteImmediately) "已将电脑剪贴板粘贴至手机输入框" else "已将电脑剪贴板写入手机")
    }

    fun pullDeviceClipboardToHost() {
        mirrorService.sendCommand(MirrorCommand.GetClipboard)
    }

    fun expandNotifications() = mirrorService.sendCommand(MirrorCommand.StatusBar(1))
    fun expandQuickSettings() = mirrorService.sendCommand(MirrorCommand.StatusBar(2))
    fun collapsePanels() = mirrorService.sendCommand(MirrorCommand.StatusBar(0))

    fun rotateScreen() = mirrorService.sendCommand(MirrorCommand.Rotate(0))
    fun enableAutoRotate() {
        mirrorService.sendCommand(MirrorCommand.Rotate(1))
        notifications.show("已恢复手机自动旋转")
    }

    fun toggleDeviceScreenOff() {
        val nextOff = !_uiExtras.value.deviceScreenOff
        _uiExtras.update { it.copy(deviceScreenOff = nextOff) }
        mirrorService.sendCommand(MirrorCommand.ScreenPower(if (nextOff) 0 else 2))
        notifications.show(
            if (nextOff) "已开启熄屏控制：手机物理屏幕已关闭，可继续在电脑窗口操控"
            else "已恢复点亮手机物理屏幕"
        )
    }

    // --- Screenshot & File / APK Drop ---

    fun captureLosslessScreenshot() {
        val dev = deviceProvider()
        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        val safeSerial = dev.serial.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val saveFile = DesktopDialogs.pickSaveFile("保存高清无损截图", "screenshot_${safeSerial}_$ts.png") ?: return

        scope.launch {
            _uiExtras.update { it.copy(isBusyAction = true, busyActionText = "正在截取原画无损截图...") }
            appControlService.captureScreenshot(dev.serial, saveFile)
                .onSuccess { saved ->
                    _uiExtras.update { it.copy(isBusyAction = false, busyActionText = "") }
                    notifications.show("高清截图已保存至: ${saved.absolutePath}")
                    runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(saved.parentFile) }
                }
                .onFailure { e ->
                    _uiExtras.update { it.copy(isBusyAction = false, busyActionText = "") }
                    notifications.show(e.message ?: "截图失败", isError = true)
                }
        }
    }

    fun handleDroppedFiles(files: List<File>) {
        if (files.isEmpty()) return
        val dev = deviceProvider()
        if (!dev.isOnline) {
            notifications.show("设备当前离线，无法处理拖入文件", isError = true)
            return
        }

        val apkFile = files.firstOrNull { it.isFile && it.name.endsWith(".apk", ignoreCase = true) }
        if (apkFile != null) {
            val adb = toolLocator.resolveAdbExecutable() ?: run {
                notifications.show("未检测到 adb，无法安装 APK", isError = true)
                return
            }
            scope.launch {
                _uiExtras.update { it.copy(isBusyAction = true, busyActionText = "正在向手机安装 ${apkFile.name} ...") }
                val results = apkBatchInstaller.installApkBatch(
                    adbPath = adb,
                    apkFile = apkFile,
                    packageName = "",
                    targets = listOf(dev),
                    options = InstallOptions(),
                    onStatusUpdate = { msg -> _uiExtras.update { s -> s.copy(busyActionText = msg) } }
                )
                _uiExtras.update { it.copy(isBusyAction = false, busyActionText = "") }
                val res = results.firstOrNull()
                if (res?.success == true) {
                    notifications.show("已成功安装 ${apkFile.name}")
                } else {
                    notifications.show(res?.message ?: "安装 ${apkFile.name} 失败", isError = true)
                }
            }
            return
        }

        scope.launch {
            _uiExtras.update { it.copy(isBusyAction = true, busyActionText = "正在推送 ${files.size} 个文件至 /sdcard/Download ...") }
            fileService.uploadFilesToDevice(dev.serial, files, "/sdcard/Download") { prog ->
                _uiExtras.update { s -> s.copy(busyActionText = prog) }
            }.onSuccess {
                _uiExtras.update { it.copy(isBusyAction = false, busyActionText = "") }
                notifications.show("已推送至手机 /sdcard/Download 目录")
            }.onFailure { e ->
                _uiExtras.update { it.copy(isBusyAction = false, busyActionText = "") }
                notifications.show(e.message ?: "文件推送失败", isError = true)
            }
        }
    }

    fun dispose() {
        mirrorService.dispose()
    }
}
