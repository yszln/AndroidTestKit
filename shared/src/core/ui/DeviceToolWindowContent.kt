package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yszln.android.androidkit.core.service.FileExplorerWindowSession
import com.yszln.android.androidkit.core.service.LogcatWindowSession
import com.yszln.android.androidkit.core.service.MirrorWindowSession
import com.yszln.android.androidkit.core.service.AdbWindowSession
import com.yszln.android.androidkit.debug.ui.AppDebugWorkspace
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.DeviceState
import com.yszln.android.androidkit.filemanager.ui.FileExplorerWorkspace
import com.yszln.android.androidkit.logcat.ui.LogcatWorkspace
import com.yszln.android.androidkit.mirror.ui.DeviceMirrorWorkspace
import com.yszln.android.androidkit.toolbox.ui.QaToolboxWorkspace
import com.yszln.android.androidkit.AppCoordinator

@Composable
fun AdbToolWindowContent(
    session: AdbWindowSession,
    liveDevice: AdbDevice?,
    darkTheme: Boolean,
    onRestartAdb: () -> Unit
) {
    val toolbox = session.toolbox
    val state by toolbox.state.collectAsStateWithLifecycle()
    val banner by session.notifications.banner.collectAsStateWithLifecycle()
    val commandOutput by session.commands.state.collectAsStateWithLifecycle()
    val targets = listOfNotNull(liveDevice?.takeIf { it.isOnline })

    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                StatusBannerBar(banner, session.notifications::dismiss)
                QaToolboxWorkspace(
                    selectedDevices = targets,
                    packageNameInput = state.targetPackageInput,
                    isRunningAction = state.isRunningAction,
                    onPackageNameChange = toolbox::updateTargetPackage,
                    onLaunchApp = { toolbox.launchOnSelected() },
                    onForceStopApp = { toolbox.forceStopOnSelected() },
                    onClearData = { toolbox.clearDataOnSelected() },
                    onUninstallApp = { toolbox.uninstallOnSelected(keepData = it) },
                    onOpenAppSettings = { toolbox.openAppDetailsOnSelected() },
                    onCaptureScreenshot = { toolbox.captureScreenshotForDevices() },
                    onRebootDevice = { toolbox.rebootDevices(mode = it) },
                    onRestartAdb = onRestartAdb,
                    packageIndex = state.packageIndex,
                    isLoadingPackageIndex = state.isLoadingPackageIndex,
                    onRefreshPackageIndex = { toolbox.refreshPackageIndex(it) },
                    onDeviceCommand = { session.commands.run(session.deviceSerial, it) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        commandOutput?.let { output ->
            AlertDialog(
                onDismissRequest = session.commands::close,
                title = { Text(output.title) },
                text = {
                    SelectionContainer {
                        Text(
                            output.text ?: "正在执行…",
                            Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                            fontFamily = FontFamily.Monospace
                        )
                    }
                },
                confirmButton = { FluentTextButton(onClick = session.commands::close) { Text("关闭") } }
            )
        }
    }
}

@Composable
fun AppDebugToolWindowContent(
    coordinator: AppCoordinator,
    deviceSerial: String,
    isOnline: Boolean,
    darkTheme: Boolean,
    suggestedPackageName: String
) {
    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (isOnline) {
                AppDebugWorkspace(deviceSerial, coordinator.appDebug, suggestedPackageName)
            } else {
                Text("设备已离线", Modifier.padding(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MirrorToolWindowContent(
    session: MirrorWindowSession,
    liveDevice: AdbDevice?,
    darkTheme: Boolean
) {
    val targetDevice = remember(liveDevice, session.initialDevice) {
        liveDevice ?: session.initialDevice.copy(state = DeviceState.OFFLINE)
    }
    val banner by session.notifications.banner.collectAsStateWithLifecycle()
    val mirrorState by session.controller.state.collectAsStateWithLifecycle()
    val currentFrame by session.controller.currentFrame.collectAsStateWithLifecycle()
    var isDraggingFile by remember { mutableStateOf(false) }

    val dropTarget = remember(session.controller) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { isDraggingFile = true }
            override fun onMoved(event: DragAndDropEvent) { if (!isDraggingFile) isDraggingFile = true }
            override fun onExited(event: DragAndDropEvent) { isDraggingFile = false }
            override fun onEnded(event: DragAndDropEvent) { isDraggingFile = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDraggingFile = false
                val files = WindowDropExtractor.extractDroppedFiles(event)
                if (files.isNotEmpty()) {
                    session.controller.handleDroppedFiles(files)
                    return true
                }
                return false
            }
        }
    }

    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(
            modifier = Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { true }, target = dropTarget),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                StatusBannerBar(banner = banner, onDismiss = session.notifications::dismiss)

                DeviceMirrorWorkspace(
                    targetDevice = targetDevice,
                    uiState = mirrorState,
                    currentFrame = currentFrame,
                    isDraggingFile = isDraggingFile,
                    onStartOrReconnect = session.controller::reconnect,
                    onDismissPermissionWarning = session.controller::dismissPermissionWarning,
                    onTouchDown = session.controller::sendTouchDown,
                    onTouchMove = session.controller::sendTouchMove,
                    onTouchUp = session.controller::sendTouchUp,
                    onTouchCancel = session.controller::sendTouchCancel,
                    onScroll = session.controller::sendScroll,
                    onKeyAction = session.controller::handleMappedKeyAction,
                    onBackClick = session.controller::pressNavBack,
                    onHomeClick = session.controller::pressNavHome,
                    onRecentsClick = session.controller::pressNavRecents,
                    onPowerClick = session.controller::pressPower,
                    onVolumeUpClick = session.controller::pressVolumeUp,
                    onVolumeDownClick = session.controller::pressVolumeDown,
                    onRotateClick = session.controller::rotateScreen,
                    onScreenshotClick = session.controller::captureLosslessScreenshot,
                    onToggleScreenOff = session.controller::toggleDeviceScreenOff,
                    onExpandNotifications = session.controller::expandNotifications,
                    onExpandQuickSettings = session.controller::expandQuickSettings,
                    onToggleTextInputBar = session.controller::toggleTextInputBar,
                    onSendTextToDevice = session.controller::pasteTextToDevice,
                    onPushClipboardToDevice = session.controller::pushHostClipboardToDevice,
                    onPullClipboardFromDevice = session.controller::pullDeviceClipboardToHost,
                    onSelectQuality = session.controller::setQualityPreset,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun LogcatToolWindowContent(
    session: LogcatWindowSession,
    liveDevice: AdbDevice?,
    darkTheme: Boolean,
    suggestedPackageName: String
) {
    val targetDevice = remember(liveDevice, session.initialDevice) {
        liveDevice ?: session.initialDevice.copy(state = DeviceState.OFFLINE)
    }
    val banner by session.notifications.banner.collectAsStateWithLifecycle()
    val logcatState by session.controller.state.collectAsStateWithLifecycle()
    val entries by session.controller.entries.collectAsStateWithLifecycle()
    val isStreaming by session.controller.isStreaming.collectAsStateWithLifecycle()
    val resolvedPids by session.controller.resolvedPids.collectAsStateWithLifecycle()

    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                StatusBannerBar(banner = banner, onDismiss = session.notifications::dismiss)

                LogcatWorkspace(
                    targetDevice = targetDevice,
                    entries = entries,
                    resolvedPids = resolvedPids,
                    filter = logcatState.filter,
                    isStreaming = isStreaming,
                    isPaused = logcatState.isPaused,
                    suggestedPackageName = suggestedPackageName,
                    packageIndex = logcatState.packageIndex,
                    isLoadingPackageIndex = logcatState.isLoadingPackageIndex,
                    onRefreshPackageIndex = session.controller::refreshPackageIndex,
                    onStartOrReconnect = session.controller::startForActiveDevice,
                    onTogglePause = session.controller::togglePause,
                    onStop = session.controller::stop,
                    onClearLocal = session.controller::clearLocal,
                    onClearDeviceBuffer = session.controller::clearDeviceBuffer,
                    onUpdateFilter = session.controller::updateFilter,
                    onExportFilteredLogs = session.controller::exportFilteredLogs,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FileExplorerToolWindowContent(
    session: FileExplorerWindowSession,
    liveDevice: AdbDevice?,
    darkTheme: Boolean
) {
    val targetDevice = remember(liveDevice, session.initialDevice) {
        liveDevice ?: session.initialDevice.copy(state = DeviceState.OFFLINE)
    }
    val banner by session.notifications.banner.collectAsStateWithLifecycle()
    val fileState by session.controller.state.collectAsStateWithLifecycle()
    var isDraggingFile by remember { mutableStateOf(false) }

    val dropTarget = remember(session.controller) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { isDraggingFile = true }
            override fun onMoved(event: DragAndDropEvent) { if (!isDraggingFile) isDraggingFile = true }
            override fun onExited(event: DragAndDropEvent) { isDraggingFile = false }
            override fun onEnded(event: DragAndDropEvent) { isDraggingFile = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDraggingFile = false
                val files = WindowDropExtractor.extractDroppedFiles(event)
                if (files.isNotEmpty()) {
                    session.controller.uploadLocalFiles(files)
                    return true
                }
                return false
            }
        }
    }

    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(
            modifier = Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { true }, target = dropTarget),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                StatusBannerBar(banner = banner, onDismiss = session.notifications::dismiss)

                FileExplorerWorkspace(
                    targetDevice = targetDevice,
                    currentPath = fileState.currentPath,
                    sandboxPackageInput = fileState.sandboxPackageInput,
                    installedPackages = fileState.installedPackages,
                    packageIndex = fileState.packageIndex,
                    isLoadingPackageIndex = fileState.isLoadingPackageIndex,
                    entries = fileState.entries,
                    isLoading = fileState.isLoading,
                    isTransferring = fileState.isTransferring,
                    transferStatusText = fileState.transferStatusText,
                    errorMessage = fileState.errorMessage,
                    isDraggingFile = isDraggingFile,
                    previewTitle = fileState.previewTitle,
                    previewContent = fileState.previewContent,
                    onSandboxPackageChange = session.controller::updateSandboxPackageInput,
                    onLoadInstalledPackages = session.controller::loadInstalledPackages,
                    onRefreshPackageIndex = session.controller::refreshPackageIndex,
                    onJumpToAppSandbox = session.controller::jumpToAppSandbox,
                    onEnableAdbRoot = { session.controller.enableAdbRoot() },
                    onNavigateToPath = session.controller::navigatePath,
                    onNavigateUp = session.controller::navigateUp,
                    onRefresh = { session.controller.refreshDirectory() },
                    onUploadClick = session.controller::pickAndUploadToCurrentDir,
                    onDownloadEntry = session.controller::downloadEntry,
                    onPreviewEntry = session.controller::previewTextFile,
                    onClosePreview = session.controller::closePreview,
                    onCreateDirectory = session.controller::createFolder,
                    onDeleteEntry = session.controller::deleteEntry,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }
}
