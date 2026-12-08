package com.yszln.android.androidkit.wireless.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.device.model.AdbDevice

@Composable
fun UsbToWirelessView(
    usbDevices: List<AdbDevice>,
    switchingUsbSerial: String?,
    onSwitch: (AdbDevice, Int) -> Unit
) {
    var customPort by remember { mutableStateOf("5555") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "先插 USB 线，一键开启 TCP/IP 端口并自动建立无线连接（随后可拔掉数据线）",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            FluentTextField(
                value = customPort,
                onValueChange = { customPort = it.filter(Char::isDigit).take(5) },
                label = { Text("端口", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.width(90.dp)
            )
        }

        if (usbDevices.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "当前未检测到在线的 USB 有线设备。请插入 USB 数据线后再执行一键转无线（也可直接在左侧有线设备卡片上右键选择「USB 转无线连接」）。",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            usbDevices.forEach { dev ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(dev.displayName, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            Text(
                                "序列号: ${dev.serial} · 手机 Wi-Fi IP: ${dev.ipAddress ?: "点击时自动探测"}",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FluentButton(
                            onClick = {
                                val p = customPort.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 5555
                                onSwitch(dev, p)
                            },
                            enabled = switchingUsbSerial != dev.serial
                        ) {
                            Text(if (switchingUsbSerial == dev.serial) "转换中..." else "开启并转无线")
                        }
                    }
                }
            }
        }
    }
}
