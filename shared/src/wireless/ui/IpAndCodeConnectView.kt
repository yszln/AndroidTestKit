package com.yszln.android.androidkit.wireless.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTonalButton
import com.yszln.android.androidkit.core.ui.FluentButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Dismiss
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.WirelessEndpoint

@Composable
fun IpAndCodeConnectView(
    wirelessHistory: List<WirelessEndpoint>,
    isBusy: Boolean,
    onConnectSubmit: (String) -> Unit,
    onPairSubmit: (pairEndpoint: String, code: String, connectEndpoint: String) -> Unit,
    onRemoveHistory: (String) -> Unit
) {
    var connectEndpoint by remember { mutableStateOf("") }
    var pairEndpoint by remember { mutableStateOf("") }
    var pairCode by remember { mutableStateOf("") }
    var optionalConnectEndpoint by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("无线 IP:端口 直连（已配对设备或 5555 端口设备）", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    FluentTextField(
                        value = connectEndpoint,
                        onValueChange = { connectEndpoint = it },
                        label = { Text("设备 IP 或 IP:端口（默认端口 5555）", fontSize = 12.sp) },
                        placeholder = { Text("如 192.168.1.25 或 192.168.1.25:41235", fontSize = 12.sp) },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                        modifier = Modifier.weight(1f)
                    )
                    FluentButton(
                        onClick = { onConnectSubmit(connectEndpoint) },
                        enabled = !isBusy && connectEndpoint.isNotBlank(),
                        modifier = Modifier.height(48.dp)
                    ) { Text("立即连接") }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Android 11+ 配对码配对", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FluentTextField(
                        value = pairEndpoint,
                        onValueChange = { pairEndpoint = it },
                        label = { Text("配对弹窗 IP:端口 (如 192.168.1.25:39123)", fontSize = 11.5.sp) },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                        modifier = Modifier.weight(1.6f)
                    )
                    FluentTextField(
                        value = pairCode,
                        onValueChange = { pairCode = it.filter(Char::isDigit).take(6) },
                        label = { Text("6位配对码", fontSize = 11.5.sp) },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FluentTextField(
                        value = optionalConnectEndpoint,
                        onValueChange = { optionalConnectEndpoint = it },
                        label = { Text("无线调试主页 IP:连接端口（选填，留空自动发现）", fontSize = 11.5.sp) },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                        modifier = Modifier.weight(1f)
                    )
                    FluentButton(
                        onClick = { onPairSubmit(pairEndpoint, pairCode, optionalConnectEndpoint) },
                        enabled = !isBusy && pairEndpoint.contains(":") && pairCode.length >= 4,
                        modifier = Modifier.height(48.dp)
                    ) { Text("配对并连接") }
                }
            }
        }

        if (wirelessHistory.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("历史无线设备（一键重连）", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                wirelessHistory.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(item.address, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                            if (item.deviceName.isNotBlank()) {
                                Text(item.deviceName, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            FluentTonalButton(
                                onClick = { onConnectSubmit(item.address) },
                                enabled = !isBusy,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) { Text("重连", fontSize = 12.sp) }
                            IconButton(onClick = { onRemoveHistory(item.address) }, modifier = Modifier.size(26.dp)) {
                                Icon(FluentIcons.Regular.Dismiss, "移除", Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
