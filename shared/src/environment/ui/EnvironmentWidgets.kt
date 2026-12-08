package com.yszln.android.androidkit.environment.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.core.ui.FluentActionButton
import com.yszln.android.androidkit.core.ui.FluentSelect
import com.yszln.android.androidkit.environment.model.GithubMirror
import com.yszln.android.androidkit.environment.model.SdkMirror
import com.yszln.android.androidkit.core.ui.IconSize
import com.yszln.android.androidkit.core.ui.InfoChip
import com.yszln.android.androidkit.core.ui.InfoColors
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Copy
import fluent.ui.system.icons.regular.FolderOpen
import java.awt.Desktop
import java.io.File

/** 环境页统一分区卡片：标题 + 说明 + 内容。 */
@Composable
fun EnvSection(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(IconSize.Regular), tint = tint)
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

/**
 * 工具状态行：图标 + 名称 + 状态徽章 + 版本/文件名标签；
 * 完整路径不直接展示，改为「复制路径 / 打开目录」。
 */
@Composable
fun EnvToolRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    ready: Boolean,
    readyText: String = "已就绪",
    notReadyText: String = "未安装",
    version: String? = null,
    path: String? = null,
    hint: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val statusColor = if (ready) InfoColors.Android else MaterialTheme.colorScheme.error
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(32.dp).background(tint.copy(alpha = 0.14f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, Modifier.size(IconSize.Regular), tint = tint)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Surface(shape = RoundedCornerShape(4.dp), color = statusColor.copy(alpha = 0.14f)) {
                        Text(
                            if (ready) readyText else notReadyText,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                val sub = listOfNotNull(
                    version?.takeIf { it.isNotBlank() },
                    path?.let { File(it).name }?.takeIf { ready && it.isNotBlank() },
                    hint?.takeIf { !ready }
                ).joinToString("  ·  ")
                if (sub.isNotBlank()) {
                    Text(
                        sub,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            if (ready && !path.isNullOrBlank()) PathActions(path)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

/** 「复制路径」「打开目录」两个带文字的操作按钮。 */
@Composable
fun PathActions(path: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FluentActionButton(FluentIcons.Regular.Copy, "复制路径", { DesktopDialogs.copyToClipboard(path) }, tint = InfoColors.Resolution)
        FluentActionButton(FluentIcons.Regular.FolderOpen, "打开目录", tint = InfoColors.Abi, onClick = {
            runCatching {
                val f = File(path)
                val dir = if (f.isDirectory) f else f.parentFile
                if (dir != null && dir.exists() && Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir)
            }
        })
    }
}

/** SDK 下载源选择：Google 官方 / 阿里云 / 清华 / 腾讯云 / 中科大。镜像失败时 Command-line Tools 会自动回退官方源。 */
@Composable
fun SdkMirrorSelect(mirrorId: String, onChange: (String) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        FluentSelect(
            label = "SDK 下载源",
            options = SdkMirror.entries,
            selected = SdkMirror.fromId(mirrorId),
            optionText = { it.label + if (it.isOfficial) "（默认）" else "（国内镜像）" },
            onSelect = { onChange(it.id) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "用于下载 Command-line Tools、platform-tools、模拟器与系统镜像",
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** GitHub 加速选择：用于下载 bundletool 与检查更新。默认国内代理，失败时自动尝试其它代理并最后直连。 */
@Composable
fun GithubMirrorSelect(mirrorId: String, onChange: (String) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        FluentSelect(
            label = "GitHub 下载加速",
            options = GithubMirror.entries,
            selected = GithubMirror.fromId(mirrorId),
            optionText = { it.label },
            onSelect = { onChange(it.id) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "用于下载 bundletool 和检查应用更新；失败时自动尝试其它代理",
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}