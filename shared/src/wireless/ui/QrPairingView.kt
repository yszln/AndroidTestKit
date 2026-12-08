package com.yszln.android.androidkit.wireless.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.QrCode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.wireless.model.QrCodeMatrix
import com.yszln.android.androidkit.wireless.model.QrPairingState

@Composable
fun QrPairingView(
    qrState: QrPairingState,
    onRefreshQr: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val matrix: QrCodeMatrix? = when (qrState) {
            is QrPairingState.WaitingForScan -> qrState.matrix
            is QrPairingState.Pairing -> qrState.matrix
            is QrPairingState.Connecting -> qrState.matrix
            else -> null
        }

        if (matrix != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.White,
                border = BorderStroke(1.dp, Color(0xFFE0E4E8)),
                modifier = Modifier.size(210.dp)
            ) {
                QrMatrixCanvas(matrix = matrix, modifier = Modifier.fillMaxSize().padding(12.dp))
            }
        } else {
            Box(
                modifier = Modifier.size(210.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (qrState is QrPairingState.PairedSuccess) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(FluentIcons.Regular.CheckmarkCircle, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(48.dp))
                        Text("扫码配对连接成功！", fontWeight = FontWeight.Bold)
                        FluentOutlinedButton(onClick = onRefreshQr) { Text("继续配对下一台", fontSize = 12.sp) }
                    }
                } else {
                    FluentButton(onClick = onRefreshQr) {
                        Icon(FluentIcons.Regular.QrCode, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("生成配对二维码")
                    }
                }
            }
        }

        when (qrState) {
            is QrPairingState.WaitingForScan -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "等待手机扫码... (本机 IP: ${qrState.localLanIps.joinToString().ifBlank { "自动侦测" }})",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                    FluentTextButton(onClick = onRefreshQr, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Icon(FluentIcons.Regular.ArrowSync, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("刷新二维码", fontSize = 12.sp)
                    }
                }
            }
            is QrPairingState.Pairing -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                    Text("发现手机 ${qrState.endpoint}，正在自动执行配对...", fontSize = 12.5.sp)
                }
            }
            is QrPairingState.Connecting -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                    Text("配对成功，正在自动建立无线连接 ${qrState.host}...", fontSize = 12.5.sp)
                }
            }
            is QrPairingState.PairedSuccess -> Text(qrState.message, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.secondary)
            is QrPairingState.Failed -> Text(qrState.message, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            QrPairingState.Idle -> Unit
        }

        Text(
            "手机端路径：设置 → 开发者选项 → 无线调试 → 使用二维码配对设备\n请确保手机与电脑连接在同一局域网 Wi-Fi（未开启 AP 隔离）",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun QrMatrixCanvas(matrix: QrCodeMatrix, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cols = matrix.width
        val rows = matrix.height
        if (cols <= 0 || rows <= 0) return@Canvas
        val cellW = size.width / cols
        val cellH = size.height / rows
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                if (matrix.get(x, y)) {
                    drawRect(
                        color = Color(0xFF111418),
                        topLeft = Offset(x * cellW, y * cellH),
                        size = Size(cellW + 0.4f, cellH + 0.4f)
                    )
                }
            }
        }
    }
}
