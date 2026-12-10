package com.yszln.android.androidkit.ios.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.DeviceToolType
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoChipFlow
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.model.IosDeviceAction
import com.yszln.android.androidkit.ios.model.IosDeviceState
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Battery5
import fluent.ui.system.icons.regular.NumberSymbol
import fluent.ui.system.icons.regular.Phone

@Composable
internal fun IosBadge() {
    Surface(shape = RoundedCornerShape(4.dp), color = InfoColors.Resolution.copy(alpha = 0.16f)) {
        Text(
            "iOS",
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = InfoColors.Resolution,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
fun IosDeviceCard(
    device: IosDevice,
    isActiveFocused: Boolean,
    openToolTypes: Set<DeviceToolType> = emptySet(),
    onFocus: () -> Unit,
    onOpenTool: (DeviceToolType) -> Unit = {},
    onAction: (IosDeviceAction) -> Unit = {}
) {
    val density = LocalDensity.current
    var menuExpanded by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }
    // 重启与关机需要二次确认，先记录待执行的动作。
    var pendingPower by remember(device.udid) { mutableStateOf<IosDeviceAction?>(null) }

    val borderColor = when {
        isActiveFocused -> MaterialTheme.colorScheme.primary
        !device.isOnline -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    }
    val containerColor =
        if (isActiveFocused) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f) else MaterialTheme.colorScheme.surface

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(if (isActiveFocused) 1.8.dp else 1.dp, borderColor),
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .pointerInput(device.udid) {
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
                .clickable { onFocus() }
        ) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        device.displayName,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    IosBadge()
                }
                InfoChipFlow {
                    InfoChip(FluentIcons.Regular.NumberSymbol, device.udid.take(18) + if (device.udid.length > 18) "…" else "", InfoColors.Serial, fontSize = 9.5.sp, monospace = true)
                }
                if (device.isOnline) {
                    InfoChipFlow {
                        if (device.osVersion.isNotBlank()) {
                            InfoChip(
                                FluentIcons.Regular.Phone, "${device.systemName} ${device.osVersion}", InfoColors.Resolution,
                                fontSize = 11.5.sp, iconSize = 13.dp, textColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (device.productType.isNotBlank()) {
                            InfoChip(FluentIcons.Regular.Phone, device.productType, InfoColors.Abi, fontSize = 9.5.sp, iconSize = 10.dp)
                        }
                        device.batteryLevel?.let {
                            InfoChip(
                                FluentIcons.Regular.Battery5, "$it%",
                                if (it <= 15) InfoColors.BatteryLow else InfoColors.BatteryOk,
                                fontSize = 9.5.sp, iconSize = 10.dp
                            )
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            Modifier.size(6.dp).clip(CircleShape).background(
                                if (device.state == IosDeviceState.UNTRUSTED) Color(0xFFF29900) else MaterialTheme.colorScheme.error
                            )
                        )
                        Text(
                            device.state.label,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        IosDeviceContextMenu(
            device = device,
            expanded = menuExpanded,
            offset = menuOffset,
            openToolTypes = openToolTypes,
            onDismiss = { menuExpanded = false },
            onOpenTool = onOpenTool,
            onAction = { action ->
                if (action == IosDeviceAction.RESTART || action == IosDeviceAction.SHUTDOWN) {
                    pendingPower = action
                } else {
                    onAction(action)
                }
            }
        )
    }

    pendingPower?.let { action ->
        val label = if (action == IosDeviceAction.RESTART) "重启" else "关机"
        AlertDialog(
            onDismissRequest = { pendingPower = null },
            title = { Text("确认$label", fontWeight = FontWeight.Bold) },
            text = { Text("确定要让「${device.displayName}」$label 吗？") },
            confirmButton = {
                FluentButton(
                    onClick = {
                        pendingPower = null
                        onAction(action)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("确认$label") }
            },
            dismissButton = { FluentTextButton(onClick = { pendingPower = null }) { Text("取消") } }
        )
    }
}
