package com.yszln.android.androidkit

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.core.model.DeviceToolWindowTitleFormatter
import com.yszln.android.androidkit.core.service.AdbWindowSession
import com.yszln.android.androidkit.core.service.AppDebugWindowSession
import com.yszln.android.androidkit.core.service.FileExplorerWindowSession
import com.yszln.android.androidkit.core.service.IosFilesWindowSession
import com.yszln.android.androidkit.core.service.IosLogWindowSession
import com.yszln.android.androidkit.core.service.LogcatWindowSession
import com.yszln.android.androidkit.core.service.MirrorWindowSession
import com.yszln.android.androidkit.core.ui.FileExplorerToolWindowContent
import com.yszln.android.androidkit.core.ui.AdbToolWindowContent
import com.yszln.android.androidkit.core.ui.AppDebugToolWindowContent
import com.yszln.android.androidkit.core.ui.LogcatToolWindowContent
import com.yszln.android.androidkit.core.ui.MirrorToolWindowContent
import com.yszln.android.androidkit.ios.ui.IosFilesToolWindowContent
import com.yszln.android.androidkit.ios.ui.IosLogToolWindowContent
import java.awt.Dimension
import java.awt.Frame
import javax.imageio.ImageIO

fun main() = application {
    val coordinator = remember { AppCoordinator() }
    val appIcon = remember {
        AppCoordinator::class.java.getResourceAsStream("/androidkit-icon.png")?.use { stream ->
            BitmapPainter(ImageIO.read(stream).toComposeImageBitmap())
        }
    }

    DisposableEffect(coordinator) {
        onDispose { coordinator.dispose() }
    }

    val openSessions by coordinator.toolWindows.sessions.collectAsState()
    val installerFocus by coordinator.installerWindowFocus.collectAsState()
    val deviceState by coordinator.devices.state.collectAsState()
    val iosState by coordinator.ios.state.collectAsState()
    val darkTheme by coordinator.darkTheme.collectAsState()
    val installerState by coordinator.installer.state.collectAsState()
    val toolboxState by coordinator.toolbox.state.collectAsState()

    val suggestedPackageName = installerState.currentPackage?.packageName?.takeIf { it.isNotBlank() }
        ?: toolboxState.targetPackageInput

    val mainWindowState = rememberWindowState(
        size = DpSize(1260.dp, 830.dp),
        position = WindowPosition.Aligned(Alignment.Center)
    )

    Window(
        onCloseRequest = {
            coordinator.dispose()
            exitApplication()
        },
        state = mainWindowState,
        icon = appIcon,
        title = "安卓工具箱"
    ) {
        LaunchedEffect(window) {
            window.minimumSize = Dimension(1000, 660)
        }

        App(coordinator = coordinator)
    }

    installerFocus?.let { focusToken ->
        val installerWindowState = rememberWindowState(
            size = DpSize(1080.dp, 760.dp),
            position = WindowPosition.Aligned(Alignment.Center)
        )
        Window(
            onCloseRequest = coordinator::closeInstallerWindow,
            state = installerWindowState,
            icon = appIcon,
            title = "应用安装"
        ) {
            LaunchedEffect(window) { window.minimumSize = Dimension(820, 560) }
            LaunchedEffect(focusToken) {
                if (focusToken > 0L) window.restoreAndFocus()
            }
            InstallerWindowContent(coordinator, darkTheme)
        }
    }

    openSessions.forEach { session ->
        key(session.key) {
            val liveDevice = deviceState.devices.firstOrNull { it.serial == session.deviceSerial }
            val liveIosDevice = iosState.devices.firstOrNull { it.udid == session.deviceSerial }
            val windowTitle = when (session) {
                is IosLogWindowSession -> DeviceToolWindowTitleFormatter.formatIosWindowTitle(
                    device = liveIosDevice,
                    fallbackDevice = session.initialDevice,
                    toolType = session.toolType
                )
                is IosFilesWindowSession -> DeviceToolWindowTitleFormatter.formatIosWindowTitle(
                    device = liveIosDevice,
                    fallbackDevice = session.initialDevice,
                    toolType = session.toolType
                )
                is MirrorWindowSession -> DeviceToolWindowTitleFormatter.formatWindowTitle(
                    device = liveDevice,
                    fallbackDevice = session.initialDevice,
                    toolType = session.toolType
                )
                is LogcatWindowSession -> DeviceToolWindowTitleFormatter.formatWindowTitle(
                    device = liveDevice,
                    fallbackDevice = session.initialDevice,
                    toolType = session.toolType
                )
                is FileExplorerWindowSession -> DeviceToolWindowTitleFormatter.formatWindowTitle(
                    device = liveDevice,
                    fallbackDevice = session.initialDevice,
                    toolType = session.toolType
                )
                is AdbWindowSession -> DeviceToolWindowTitleFormatter.formatWindowTitle(
                    device = liveDevice,
                    fallbackDevice = session.initialDevice,
                    toolType = session.toolType
                )
                is AppDebugWindowSession -> DeviceToolWindowTitleFormatter.formatWindowTitle(
                    device = liveDevice,
                    fallbackDevice = session.initialDevice,
                    toolType = session.toolType
                )
            }
            val defaultSize = when (session.toolType) {
                DeviceToolType.MIRROR -> DpSize(470.dp, 860.dp)
                DeviceToolType.LOGCAT -> DpSize(1120.dp, 740.dp)
                DeviceToolType.FILES -> DpSize(1060.dp, 720.dp)
                DeviceToolType.ADB, DeviceToolType.APP_DEBUG -> DpSize(960.dp, 700.dp)
            }
            val minDimension = when (session.toolType) {
                DeviceToolType.MIRROR -> Dimension(390, 620)
                DeviceToolType.LOGCAT, DeviceToolType.FILES, DeviceToolType.ADB, DeviceToolType.APP_DEBUG -> Dimension(820, 520)
            }
            val toolWindowState = rememberWindowState(
                size = defaultSize,
                position = WindowPosition.Aligned(Alignment.Center)
            )

            Window(
                onCloseRequest = { coordinator.closeToolWindow(session.key) },
                state = toolWindowState,
                icon = appIcon,
                title = windowTitle
            ) {
                LaunchedEffect(window) {
                    window.minimumSize = minDimension
                    val offsetStep = (session.openSequence % 6) + 1
                    val offsetPx = offsetStep * 28
                    window.setLocation(window.x + offsetPx, window.y + offsetPx)
                }

                LaunchedEffect(session.focusRequestToken) {
                    if (session.focusRequestToken > 0L) window.restoreAndFocus()
                }

                when (session) {
                    is IosLogWindowSession -> IosLogToolWindowContent(
                        session = session,
                        liveDevice = liveIosDevice,
                        darkTheme = darkTheme
                    )

                    is IosFilesWindowSession -> IosFilesToolWindowContent(
                        session = session,
                        liveDevice = liveIosDevice,
                        darkTheme = darkTheme
                    )

                    is MirrorWindowSession -> MirrorToolWindowContent(
                        session = session,
                        liveDevice = liveDevice,
                        darkTheme = darkTheme
                    )

                    is LogcatWindowSession -> LogcatToolWindowContent(
                        session = session,
                        liveDevice = liveDevice,
                        darkTheme = darkTheme,
                        suggestedPackageName = suggestedPackageName
                    )

                    is FileExplorerWindowSession -> FileExplorerToolWindowContent(
                        session = session,
                        liveDevice = liveDevice,
                        darkTheme = darkTheme
                    )

                    is AdbWindowSession -> AdbToolWindowContent(
                        session = session,
                        liveDevice = liveDevice,
                        darkTheme = darkTheme,
                        onRestartAdb = coordinator.environment::restartAdbServer
                    )

                    is AppDebugWindowSession -> AppDebugToolWindowContent(
                        coordinator = coordinator,
                        deviceSerial = session.deviceSerial,
                        isOnline = liveDevice?.isOnline == true,
                        darkTheme = darkTheme,
                        suggestedPackageName = suggestedPackageName
                    )
                }
            }
        }
    }
}

private fun Frame.restoreAndFocus() {
    if (extendedState and Frame.ICONIFIED != 0) {
        extendedState = extendedState and Frame.ICONIFIED.inv()
    }
    isVisible = true
    toFront()
    requestFocus()
}
