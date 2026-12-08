package com.yszln.android.androidkit.mirror.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentButton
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
import fluent.ui.system.icons.regular.Eye
import fluent.ui.system.icons.regular.EyeOff
import fluent.ui.system.icons.regular.Keyboard
import fluent.ui.system.icons.regular.MoreVertical
import fluent.ui.system.icons.regular.Options
import fluent.ui.system.icons.regular.Power
import fluent.ui.system.icons.regular.RotateRight
import fluent.ui.system.icons.regular.Send
import fluent.ui.system.icons.regular.Speaker1
import fluent.ui.system.icons.regular.Speaker2
import fluent.ui.system.icons.regular.Square
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.mirror.model.MirrorConnectionStatus
import com.yszln.android.androidkit.mirror.model.MirrorQualityPreset

@Composable
fun DeviceMirrorToolbar(
    isOnline: Boolean,
    status: MirrorConnectionStatus,
    qualityPreset: MirrorQualityPreset,
    deviceScreenOff: Boolean,
    showTextInputBar: Boolean,
    onPowerClick: () -> Unit,
    onVolumeUpClick: () -> Unit,
    onVolumeDownClick: () -> Unit,
    onRotateClick: () -> Unit,
    onBackClick: () -> Unit,
    onHomeClick: () -> Unit,
    onRecentsClick: () -> Unit,
    onScreenshotClick: () -> Unit,
    onToggleScreenOff: () -> Unit,
    onExpandNotifications: () -> Unit,
    onExpandQuickSettings: () -> Unit,
    onToggleTextInputBar: () -> Unit,
    onSendTextToDevice: (String) -> Unit,
    onPushClipboardToDevice: (Boolean) -> Unit,
    onPullClipboardFromDevice: () -> Unit,
    onSelectQuality: (MirrorQualityPreset) -> Unit,
    onReconnect: () -> Unit
) {
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var textDraft by remember { mutableStateOf("") }

    val controlsEnabled = isOnline && status == MirrorConnectionStatus.STREAMING

    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Android Studio Running Devices style compact toolbar
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    ToolbarIconAction(
                        icon = FluentIcons.Regular.Power,
                        tooltip = "电源",
                        enabled = controlsEnabled,
                        onClick = onPowerClick
                    )
                    ToolbarIconAction(
                        icon = FluentIcons.Regular.Speaker2,
                        tooltip = "音量 +",
                        enabled = controlsEnabled,
                        onClick = onVolumeUpClick
                    )
                    ToolbarIconAction(
                        icon = FluentIcons.Regular.Speaker1,
                        tooltip = "音量 -",
                        enabled = controlsEnabled,
                        onClick = onVolumeDownClick
                    )
                    ToolbarIconAction(
                        icon = FluentIcons.Regular.RotateRight,
                        tooltip = "旋转屏幕",
                        enabled = controlsEnabled,
                        onClick = onRotateClick
                    )

                    VerticalDivider(
                        modifier = Modifier.height(16.dp).padding(horizontal = 3.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    )

                    ToolbarIconAction(
                        icon = FluentIcons.Regular.ArrowLeft,
                        tooltip = "返回 (右键)",
                        enabled = controlsEnabled,
                        onClick = onBackClick
                    )
                    ToolbarIconAction(
                        icon = FluentIcons.Regular.Circle,
                        tooltip = "主页",
                        enabled = controlsEnabled,
                        onClick = onHomeClick
                    )
                    ToolbarIconAction(
                        icon = FluentIcons.Regular.Square,
                        tooltip = "多任务",
                        enabled = controlsEnabled,
                        onClick = onRecentsClick
                    )

                    VerticalDivider(
                        modifier = Modifier.height(16.dp).padding(horizontal = 3.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    )

                    ToolbarIconAction(
                        icon = FluentIcons.Regular.Camera,
                        tooltip = "保存截图",
                        enabled = isOnline,
                        onClick = onScreenshotClick
                    )
                    ToolbarIconAction(
                        icon = FluentIcons.Regular.Keyboard,
                        tooltip = "发送中文/文本",
                        enabled = controlsEnabled,
                        highlighted = showTextInputBar,
                        onClick = onToggleTextInputBar
                    )
                }

                Box {
                    IconButton(onClick = { moreMenuExpanded = true }, modifier = Modifier.size(28.dp)) {
                        Icon(FluentIcons.Regular.MoreVertical, "更多选项", Modifier.size(16.dp))
                    }
                    FluentDropdownMenu(
                        expanded = moreMenuExpanded,
                        onDismissRequest = { moreMenuExpanded = false }
                    ) {
                        FluentMenuItem(
                            leadingIcon = {
                                Icon(
                                    if (deviceScreenOff) FluentIcons.Regular.Eye else FluentIcons.Regular.EyeOff,
                                    null,
                                    Modifier.size(17.dp)
                                )
                            },
                            text = { Text(if (deviceScreenOff) "点亮手机物理屏幕" else "熄屏控制 (关闭手机屏幕)", fontSize = 12.5.sp) },
                            enabled = controlsEnabled,
                            onClick = { moreMenuExpanded = false; onToggleScreenOff() }
                        )
                        FluentMenuItem(
                            leadingIcon = { Icon(FluentIcons.Regular.Alert, null, Modifier.size(16.dp)) },
                            text = { Text("展开通知栏", fontSize = 12.5.sp) },
                            enabled = controlsEnabled,
                            onClick = { moreMenuExpanded = false; onExpandNotifications() }
                        )
                        FluentMenuItem(
                            leadingIcon = { Icon(FluentIcons.Regular.Options, null, Modifier.size(16.dp)) },
                            text = { Text("展开快捷设置", fontSize = 12.5.sp) },
                            enabled = controlsEnabled,
                            onClick = { moreMenuExpanded = false; onExpandQuickSettings() }
                        )
                        FluentMenuDivider()
                        FluentMenuItem(
                            leadingIcon = { Icon(FluentIcons.Regular.ClipboardPaste, null, Modifier.size(16.dp)) },
                            text = { Text("粘贴剪贴板至手机 (Ctrl+V)", fontSize = 12.5.sp) },
                            enabled = controlsEnabled,
                            onClick = { moreMenuExpanded = false; onPushClipboardToDevice(true) }
                        )
                        FluentMenuItem(
                            leadingIcon = { Icon(FluentIcons.Regular.Copy, null, Modifier.size(16.dp)) },
                            text = { Text("读取手机剪贴板至电脑", fontSize = 12.5.sp) },
                            enabled = controlsEnabled,
                            onClick = { moreMenuExpanded = false; onPullClipboardFromDevice() }
                        )
                        FluentMenuDivider()
                        MirrorQualityPreset.entries.forEach { preset ->
                            FluentMenuItem(
                                leadingIcon = {
                                    if (preset == qualityPreset) Icon(FluentIcons.Regular.Checkmark, null, Modifier.size(16.dp))
                                    else Spacer(Modifier.size(16.dp))
                                },
                                text = {
                                    Text(
                                        "画质：${preset.label}",
                                        fontSize = 12.5.sp,
                                        fontWeight = if (preset == qualityPreset) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    moreMenuExpanded = false
                                    onSelectQuality(preset)
                                }
                            )
                        }
                        FluentMenuDivider()
                        FluentMenuItem(
                            leadingIcon = { Icon(FluentIcons.Regular.ArrowSync, null, Modifier.size(16.dp)) },
                            text = { Text("重新连接投屏", fontSize = 12.5.sp) },
                            enabled = isOnline,
                            onClick = { moreMenuExpanded = false; onReconnect() }
                        )
                    }
                }
            }

            if (showTextInputBar) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FluentTextField(
                            value = textDraft,
                            onValueChange = { textDraft = it },
                            placeholder = { Text("输入中文或长文本，回车发送至手机输入框...", fontSize = 11.5.sp) },
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
                            modifier = Modifier.weight(1f).onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.key == Key.Enter || ev.key == Key.NumPadEnter)) {
                                    if (textDraft.isNotEmpty()) {
                                        onSendTextToDevice(textDraft)
                                        textDraft = ""
                                    }
                                    true
                                } else false
                            }
                        )
                        FluentButton(
                            onClick = {
                                if (textDraft.isNotEmpty()) {
                                    onSendTextToDevice(textDraft)
                                    textDraft = ""
                                }
                            },
                            enabled = controlsEnabled && textDraft.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(FluentIcons.Regular.Send, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("发送", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolbarIconAction(
    icon: ImageVector,
    tooltip: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above,4.dp),
        tooltip = { PlainTooltip { Text(tooltip, fontSize = 11.5.sp) } },
        state = rememberTooltipState()
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                icon,
                contentDescription = tooltip,
                tint = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                    highlighted -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
