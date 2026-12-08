package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 参数图标配色：同一张卡片内不同参数使用不同色相，便于一眼区分。亮/暗主题下都有足够对比度。 */
object InfoColors {
    val Android = Color(0xFF2EA66A)   // 系统版本：安卓绿
    val Abi = Color(0xFFD97A2B)       // CPU 架构：橙
    val Resolution = Color(0xFF2B88D8) // 分辨率：蓝
    val Memory = Color(0xFF8764B8)    // 内存：紫
    val Network = Color(0xFF0E8A9A)   // 网络 / IP：青
    val Serial = Color(0xFF7A8794)    // 序列号 / 编号：灰蓝
    val Tag = Color(0xFFC239B3)       // 镜像类型 / 标签：品红
    val Size = Color(0xFFB8860B)      // 体积：金
    val Time = Color(0xFF8A8F98)      // 时间：灰
    val Package = Color(0xFF5B6FD6)   // 包名：靛
    val Sdk = Color(0xFF3A9E8F)       // SDK 版本：青绿
    val Sign = Color(0xFFCB4B4B)      // 签名：红
    val BatteryOk = Color(0xFF2EA66A)
    val BatteryLow = Color(0xFFD13438)
}

/** Material 风格 Android 机器人图标（Fluent 图标库没有品牌图标）。 */
val AndroidRobotIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "AndroidRobot",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(
            "M6,18c0,0.55 0.45,1 1,1h1v3.5c0,0.83 0.67,1.5 1.5,1.5s1.5,-0.67 1.5,-1.5L11,19h2v3.5c0,0.83 0.67,1.5 1.5,1.5" +
                "s1.5,-0.67 1.5,-1.5L16,19h1c0.55,0 1,-0.45 1,-1L18,8L6,8v10zM3.5,8C2.67,8 2,8.67 2,9.5v7c0,0.83 0.67,1.5 1.5,1.5" +
                "S5,17.33 5,16.5v-7C5,8.67 4.33,8 3.5,8zM20.5,8c-0.83,0 -1.5,0.67 -1.5,1.5v7c0,0.83 0.67,1.5 1.5,1.5s1.5,-0.67 1.5,-1.5" +
                "v-7c0,-0.83 -0.67,-1.5 -1.5,-1.5zM15.53,2.16l1.3,-1.3c0.2,-0.2 0.2,-0.51 0,-0.71c-0.2,-0.2 -0.51,-0.2 -0.71,0l-1.48,1.48" +
                "C13.85,1.23 12.95,1 12,1c-0.96,0 -1.86,0.23 -2.66,0.63L7.85,0.15c-0.2,-0.2 -0.51,-0.2 -0.71,0c-0.2,0.2 -0.2,0.51 0,0.71" +
                "l1.31,1.31C6.97,3.26 6,5.01 6,7h12c0,-1.99 -1.97,-3.75 -2.47,-4.84zM10,5L9,5L9,4h1v1zM15,5h-1L14,4h1v1z"
        ),
        fill = SolidColor(Color.Black)
    ).build()
}

/**
 * 「图标 + 文本」小标签：用于把「Android 16 (API 36)」「1080x2400」「Wi-Fi 192.168.1.1」等参数压缩成紧凑的一项。
 */
@Composable
fun InfoChip(
    icon: ImageVector,
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 10.sp,
    iconSize: Dp = 11.dp,
    monospace: Boolean = false,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
        Text(
            text = text,
            fontSize = fontSize,
            fontFamily = if (monospace) FontFamily.Monospace else null,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 自动换行的信息标签行。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InfoChipFlow(
    modifier: Modifier = Modifier,
    content: @Composable FlowRowScope.() -> Unit
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
        content = content
    )
}
