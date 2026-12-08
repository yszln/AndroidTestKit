package com.yszln.android.androidkit.emulator.ui

import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.AndroidRobotIcon
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoChipFlow
import com.yszln.android.androidkit.core.ui.InfoColors
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Desktop
import fluent.ui.system.icons.regular.DeveloperBoard
import fluent.ui.system.icons.regular.Memory
import fluent.ui.system.icons.regular.NumberSymbol
import fluent.ui.system.icons.regular.Phone
import fluent.ui.system.icons.regular.Tag
import fluent.ui.system.icons.regular.MoreVertical
import fluent.ui.system.icons.regular.Play
import fluent.ui.system.icons.regular.Power
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.emulator.model.AvdItem
import com.yszln.android.androidkit.emulator.model.EmulatorLaunchMode

@Composable
fun AvdItemCard(
    avd: AvdItem,
    isActiveFocused: Boolean,
    openToolTypes: Set<DeviceToolType>,
    onFocusRunning: () -> Unit,
    onLaunch: (EmulatorLaunchMode) -> Unit,
    onStop: () -> Unit,
    onEditConfig: () -> Unit,
    onOpenFolder: () -> Unit,
    onRequestDelete: () -> Unit,
    onOpenInstaller: () -> Unit,
    onOpenToolWindow: (DeviceToolType) -> Unit,
    onScreenshotRunning: () -> Unit
) {
    val density = LocalDensity.current
    var menuExpanded by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }

    val runningColor = Color(0xFF107C10)

    val borderColor = when {
        isActiveFocused -> MaterialTheme.colorScheme.primary
        avd.isRunning -> runningColor.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    }
    val containerColor = when {
        isActiveFocused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
        avd.isRunning -> runningColor.copy(alpha = 0.07f)
        else -> MaterialTheme.colorScheme.surface
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(if (isActiveFocused) 1.8.dp else 1.dp, borderColor),
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .pointerInput(avd.name, avd.isRunning) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                event.changes.firstOrNull()?.position?.let { pos ->
                                    with(density) { menuOffset = DpOffset(pos.x.toDp(), pos.y.toDp()) }
                                }
                                event.changes.forEach { it.consume() }
                                menuExpanded = true
                            }
                        }
                    }
                }
                .clickable(enabled = avd.isRunning) { onFocusRunning() }
        ) {
            Column(
                modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = avd.displayName,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (avd.isRunning) runningColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(5.dp).clip(CircleShape)
                                        .background(if (avd.isRunning) runningColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                )
                                Text(
                                    if (avd.isRunning) "运行中" else "已停止",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (avd.isRunning) runningColor else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (avd.isRunning) {
                            // 关闭：红色实心，提示这是破坏性操作
                            FluentButton(
                                onClick = onStop,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                shape = RoundedCornerShape(4.dp),
                                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                                modifier = Modifier.height(22.dp)
                            ) {
                                Icon(FluentIcons.Regular.Power, null, modifier = Modifier.size(12.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("关闭", fontSize = 10.sp)
                            }
                        } else {
                            // 打开：主题蓝色实心
                            FluentButton(
                                onClick = { onLaunch(EmulatorLaunchMode.NORMAL) },
                                shape = RoundedCornerShape(4.dp),
                                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                                modifier = Modifier.height(22.dp)
                            ) {
                                Icon(FluentIcons.Regular.Play, null, Modifier.size(12.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("打开", fontSize = 10.sp)
                            }
                        }

                        IconButton(
                            onClick = { menuOffset = DpOffset(160.dp, 28.dp); menuExpanded = true },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(FluentIcons.Regular.MoreVertical, "菜单", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // 系统版本：与名称同级强调；其余参数用「图标 + 数值」小标签，按参数类型使用不同颜色
                InfoChipFlow {
                    if (avd.androidVersion.isNotBlank()) {
                        InfoChip(
                            AndroidRobotIcon, avd.androidVersion, InfoColors.Android,
                            fontSize = 11.5.sp, iconSize = 13.dp,
                            textColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    avd.apiLevel?.let {
                        InfoChip(FluentIcons.Regular.Phone, "API $it", InfoColors.Sdk, fontSize = 9.5.sp, iconSize = 10.dp)
                    }
                    if (avd.tagLabel.isNotBlank()) {
                        InfoChip(FluentIcons.Regular.Tag, avd.tagLabel, InfoColors.Tag, fontSize = 9.5.sp, iconSize = 10.dp)
                    }
                }
                InfoChipFlow {
                    if (avd.abi.isNotBlank()) {
                        InfoChip(FluentIcons.Regular.DeveloperBoard, avd.abi, InfoColors.Abi, fontSize = 9.5.sp, iconSize = 10.dp)
                    }
                    if (avd.width != null && avd.height != null) {
                        InfoChip(FluentIcons.Regular.Desktop, "${avd.width}x${avd.height}", InfoColors.Resolution, fontSize = 9.5.sp, iconSize = 10.dp)
                    }
                    avd.ramMb?.let {
                        InfoChip(FluentIcons.Regular.Memory, "${it}MB", InfoColors.Memory, fontSize = 9.5.sp, iconSize = 10.dp)
                    }
                    if (avd.isRunning) {
                        InfoChip(
                            FluentIcons.Regular.NumberSymbol, avd.runningDeviceSerial.orEmpty(), InfoColors.Serial,
                            fontSize = 9.5.sp, iconSize = 10.dp, monospace = true
                        )
                    }
                }            }
        }
        AvdContextMenu(
            avd = avd,
            expanded = menuExpanded,
            offset = menuOffset,
            openToolTypes = openToolTypes,
            onDismiss = { menuExpanded = false },
            onLaunch = onLaunch,
            onStop = onStop,
            onEditConfig = onEditConfig,
            onOpenFolder = onOpenFolder,
            onRequestDelete = onRequestDelete,
            onOpenInstaller = onOpenInstaller,
            onOpenToolWindow = onOpenToolWindow,
            onScreenshotRunning = onScreenshotRunning
        )
    }
}
