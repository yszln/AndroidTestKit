package com.yszln.android.androidkit.wireless.ui

import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Dismiss
import fluent.ui.system.icons.regular.LinkAdd
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yszln.android.androidkit.core.model.WirelessEndpoint
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.device.model.ConnectionType
import com.yszln.android.androidkit.wireless.model.QrPairingState

private enum class ConnectMethodTab(val label: String) {
    QR_PAIR("扫码配对 (Android 11+)"),
    IP_AND_CODE("IP 直连 / 配对码"),
    USB_TO_WIFI("USB 有线转无线")
}

@Composable
fun ConnectDeviceDialog(
    devices: List<AdbDevice>,
    wirelessHistory: List<WirelessEndpoint>,
    qrPairingState: QrPairingState,
    isBusyWireless: Boolean,
    switchingUsbSerial: String?,
    onStartQrPairing: () -> Unit,
    onPairWithCode: (pairEndpoint: String, code: String, connectEndpoint: String) -> Unit,
    onConnectByIp: (String) -> Unit,
    onSwitchUsbToWireless: (AdbDevice, Int) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(ConnectMethodTab.QR_PAIR) }
    val usbDevices = remember(devices) {
        devices.filter { it.connectionType == ConnectionType.WIRED && it.isOnline }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.width(680.dp).heightIn(min = 480.dp, max = 660.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(FluentIcons.Regular.LinkAdd, null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("连接 Android 测试设备", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("有线设备插上 USB 开启调试自动识别；无线连接请选择下方任一方式", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = onDismiss) { Icon(FluentIcons.Regular.Dismiss, "关闭") }
                }

                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConnectMethodTab.entries.forEach { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            label = { Text(tab.label, fontSize = 12.5.sp) }
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Column(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (selectedTab) {
                        ConnectMethodTab.QR_PAIR -> QrPairingView(qrState = qrPairingState, onRefreshQr = onStartQrPairing)
                        ConnectMethodTab.IP_AND_CODE -> IpAndCodeConnectView(
                            wirelessHistory = wirelessHistory,
                            isBusy = isBusyWireless,
                            onConnectSubmit = onConnectByIp,
                            onPairSubmit = onPairWithCode,
                            onRemoveHistory = onRemoveHistory
                        )
                        ConnectMethodTab.USB_TO_WIFI -> UsbToWirelessView(
                            usbDevices = usbDevices,
                            switchingUsbSerial = switchingUsbSerial,
                            onSwitch = onSwitchUsbToWireless
                        )
                    }
                }
            }
        }
    }
}
