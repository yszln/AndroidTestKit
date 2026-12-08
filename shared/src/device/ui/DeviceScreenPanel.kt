package com.yszln.android.androidkit.device.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentDropdownMenu
import com.yszln.android.androidkit.core.ui.FluentMenuItem
import com.yszln.android.androidkit.core.ui.FluentMenuDivider
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Alert
import fluent.ui.system.icons.regular.ArrowLeft
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.Camera
import fluent.ui.system.icons.regular.Checkmark
import fluent.ui.system.icons.regular.Circle
import fluent.ui.system.icons.regular.ClipboardPaste
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.CursorClick
import fluent.ui.system.icons.regular.Eye
import fluent.ui.system.icons.regular.EyeOff
import fluent.ui.system.icons.regular.Keyboard
import fluent.ui.system.icons.regular.MoreVertical
import fluent.ui.system.icons.regular.Options
import fluent.ui.system.icons.regular.Phone
import fluent.ui.system.icons.regular.Power
import fluent.ui.system.icons.regular.RecordStop
import fluent.ui.system.icons.regular.RotateRight
import fluent.ui.system.icons.regular.Speaker1
import fluent.ui.system.icons.regular.Speaker2
import fluent.ui.system.icons.regular.Square
import fluent.ui.system.icons.regular.Video
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.mirror.model.AndroidKeyCodes
import com.yszln.android.androidkit.mirror.model.MirrorConnectionStatus
import com.yszln.android.androidkit.mirror.model.MirrorFrame
import com.yszln.android.androidkit.mirror.model.MirrorQualityPreset
import com.yszln.android.androidkit.mirror.model.MirrorUiState
import com.yszln.android.androidkit.mirror.service.DeviceMirrorController
import com.yszln.android.androidkit.mirror.ui.MirrorDisplayStage
import com.yszln.android.androidkit.toolbox.service.ScreenRecordPhase
import com.yszln.android.androidkit.toolbox.service.ScreenRecordService
import com.yszln.android.androidkit.toolbox.service.ScreenRecordUiState

/**
 * 设备管理页的内嵌真机屏幕：外框尺寸固定，在线时实时串流手机画面，默认可操控，
 * 点击右侧手指图标关闭控制后为只读，开启后才会把鼠标触控、滚轮、键盘与硬件按键下发到手机。
 * 右上角为控制开关、电源、音量、截图与更多菜单，右下角为返回、主页、多任务。
 */
@Composable
internal fun DeviceScreenPanel(
    device: AdbDevice?,
    mirrorState: MirrorUiState,
    frame: MirrorFrame?,
    mirror: DeviceMirrorController,
    recordState: ScreenRecordUiState,
    onToggleRecord: () -> Unit,
    controlEnabled: Boolean,
    onControlEnabledChange: (Boolean) -> Unit,
    onFallbackKey: (Int) -> Unit,
    onScreenshot: () -> Unit,
    previewHeight: Dp = PREVIEW_HEIGHT
) {
    val previewWidth = previewHeight / 2
    val online = device?.isOnline == true
    val streaming = online && mirrorState.status == MirrorConnectionStatus.STREAMING
    val controlOn = online && controlEnabled
    val shape = RoundedCornerShape(14.dp)
    val focusRequester = remember { FocusRequester() }

    fun press(keyCode: Int) {
        if (streaming) mirror.clickKey(keyCode) else onFallbackKey(keyCode)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Spacer(Modifier.width(KEY_COLUMN_WIDTH))
        Box(
            Modifier
                .size(previewWidth, previewHeight)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                .border(
                    if (controlOn) 2.dp else 1.dp,
                    if (controlOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                    shape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (device != null && online) {
                MirrorDisplayStage(
                    targetDevice = device,
                    uiState = mirrorState,
                    currentFrame = frame,
                    isDraggingFile = false,
                    focusRequester = focusRequester,
                    onReconnect = mirror::reconnect,
                    onTouchDown = mirror::sendTouchDown,
                    onTouchMove = mirror::sendTouchMove,
                    onTouchUp = mirror::sendTouchUp,
                    onTouchCancel = mirror::sendTouchCancel,
                    onScroll = mirror::sendScroll,
                    onRightClickBack = mirror::pressNavBack,
                    onMiddleClickHome = mirror::pressNavHome,
                    onKeyAction = mirror::handleMappedKeyAction,
                    modifier = Modifier.fillMaxSize(),
                    controlEnabled = controlOn,
                    compact = true
                )
                if (recordState.serial == device.serial && recordState.phase != ScreenRecordPhase.IDLE) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
                    ) {
                        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFF85149)))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (recordState.phase == ScreenRecordPhase.SAVING) "正在保存…" else formatElapsed(recordState.elapsedSeconds),
                                color = Color.White,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                if (streaming && !controlOn) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    ) {
                        Text(
                            "仅查看 · 点右侧手指图标开启控制",
                            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            color = Color.White,
                            fontSize = 10.sp
                        )
                    }
                }
            } else {
                Icon(FluentIcons.Regular.Phone, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }

        Column(Modifier.width(KEY_COLUMN_WIDTH).height(previewHeight), verticalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ControlToggleButton(controlOn, online) { onControlEnabledChange(!controlEnabled) }
                KeyButton(FluentIcons.Regular.Power, "电源", controlOn) { press(AndroidKeyCodes.KEYCODE_POWER) }
                KeyButton(FluentIcons.Regular.Speaker2, "音量 +", controlOn) { press(AndroidKeyCodes.KEYCODE_VOLUME_UP) }
                KeyButton(FluentIcons.Regular.Speaker1, "音量 -", controlOn) { press(AndroidKeyCodes.KEYCODE_VOLUME_DOWN) }
                KeyButton(FluentIcons.Regular.Camera, "屏幕截图", online, onScreenshot)
                RecordButton(recordState, device?.serial, online, onToggleRecord)
                MirrorMoreMenu(mirrorState, mirror, online, streaming, controlOn && streaming)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                KeyButton(FluentIcons.Regular.ArrowLeft, "返回", controlOn) { press(AndroidKeyCodes.KEYCODE_BACK) }
                KeyButton(FluentIcons.Regular.Circle, "主页", controlOn) { press(AndroidKeyCodes.KEYCODE_HOME) }
                KeyButton(FluentIcons.Regular.Square, "多任务", controlOn) { press(AndroidKeyCodes.KEYCODE_APP_SWITCH) }
            }
        }
    }
    }
}

/** 录屏开关：未录制时为摄像机图标，录制中变为红色停止图标；其他设备正在录制时置灰。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordButton(state: ScreenRecordUiState, serial: String?, online: Boolean, onToggle: () -> Unit) {
    val mine = state.serial == serial
    val recording = mine && state.phase == ScreenRecordPhase.RECORDING
    val saving = mine && state.phase == ScreenRecordPhase.SAVING
    val busyElsewhere = state.phase != ScreenRecordPhase.IDLE && !mine
    val label = when {
        recording -> "停止录屏 ${formatElapsed(state.elapsedSeconds)}"
        saving -> "正在保存录屏…"
        busyElsewhere -> "其他设备正在录屏"
        else -> "ADB 录屏（最长 ${ScreenRecordService.MAX_SECONDS / 60} 分钟）"
    }
    val enabled = online && !saving && !busyElsewhere
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Left, 4.dp),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState()
    ) {
        IconButton(onToggle, Modifier.size(32.dp), enabled = enabled) {
            Icon(
                if (recording) FluentIcons.Regular.RecordStop else FluentIcons.Regular.Video,
                label,
                Modifier.size(18.dp),
                tint = when {
                    recording -> Color(0xFFF85149)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f)
                }
            )
        }
    }
}

private fun formatElapsed(seconds: Int): String = "%02d:%02d".format(seconds / 60, seconds % 60)

@Composable
private fun MirrorMoreMenu(
    state: MirrorUiState,
    mirror: DeviceMirrorController,
    online: Boolean,
    streaming: Boolean,
    canControl: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    var showTextDialog by remember { mutableStateOf(false) }
    Box {
        KeyButton(FluentIcons.Regular.MoreVertical, "更多", online) { expanded = true }
        FluentDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MenuItem(FluentIcons.Regular.RotateRight, "旋转屏幕", canControl) { expanded = false; mirror.rotateScreen() }
            MenuItem(
                if (state.deviceScreenOff) FluentIcons.Regular.Eye else FluentIcons.Regular.EyeOff,
                if (state.deviceScreenOff) "点亮手机物理屏幕" else "熄屏控制 (关闭手机屏幕)",
                canControl
            ) { expanded = false; mirror.toggleDeviceScreenOff() }
            MenuItem(FluentIcons.Regular.Alert, "展开通知栏", canControl) { expanded = false; mirror.expandNotifications() }
            MenuItem(FluentIcons.Regular.Options, "展开快捷设置", canControl) { expanded = false; mirror.expandQuickSettings() }
            FluentMenuDivider()
            MenuItem(FluentIcons.Regular.Keyboard, "发送中文/文本…", canControl) { expanded = false; showTextDialog = true }
            MenuItem(FluentIcons.Regular.ClipboardPaste, "粘贴电脑剪贴板至手机", canControl) { expanded = false; mirror.pushHostClipboardToDevice(true) }
            MenuItem(FluentIcons.Regular.Copy, "读取手机剪贴板至电脑", canControl) { expanded = false; mirror.pullDeviceClipboardToHost() }
            FluentMenuDivider()
            MirrorQualityPreset.entries.forEach { preset ->
                FluentMenuItem(
                    leadingIcon = {
                        if (preset == state.qualityPreset) Icon(FluentIcons.Regular.Checkmark, null, Modifier.size(16.dp))
                        else Spacer(Modifier.size(16.dp))
                    },
                    text = {
                        Text(
                            "画质：${preset.label}",
                            fontSize = 12.5.sp,
                            fontWeight = if (preset == state.qualityPreset) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    enabled = streaming,
                    onClick = { expanded = false; mirror.setQualityPreset(preset) }
                )
            }
            FluentMenuDivider()
            MenuItem(FluentIcons.Regular.ArrowSync, "重新连接投屏", online) { expanded = false; mirror.reconnect() }
        }
    }
    if (showTextDialog) {
        var draft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text("发送文本到手机") },
            text = {
                FluentTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("输入中文或长文本，将粘贴到手机当前输入框") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                FluentTextButton(
                    enabled = draft.isNotEmpty(),
                    onClick = { mirror.pasteTextToDevice(draft); showTextDialog = false }
                ) { Text("发送") }
            },
            dismissButton = { FluentTextButton(onClick = { showTextDialog = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    FluentMenuItem(
        leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) },
        text = { Text(label, fontSize = 12.5.sp) },
        enabled = enabled,
        onClick = onClick
    )
}

/** 控制开关小图标：默认开启，点击关闭后仅查看；开启时高亮。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControlToggleButton(checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val label = if (checked) "关闭控制" else "开启控制"
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Left, 4.dp),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState()
    ) {
        IconToggleButton(
            checked = checked,
            onCheckedChange = { onToggle() },
            modifier = Modifier.size(32.dp),
            enabled = enabled,
            colors = IconButtonDefaults.iconToggleButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Icon(FluentIcons.Regular.CursorClick, label, Modifier.size(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeyButton(icon: ImageVector, tooltip: String, enabled: Boolean, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Left, 4.dp),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState()
    ) {
        IconButton(onClick, Modifier.size(32.dp), enabled = enabled) {
            Icon(
                icon, tooltip, Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f)
            )
        }
    }
}

private val PREVIEW_HEIGHT = 540.dp
private val KEY_COLUMN_WIDTH = 32.dp
