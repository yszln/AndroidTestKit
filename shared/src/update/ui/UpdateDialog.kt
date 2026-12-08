package com.yszln.android.androidkit.update.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.yszln.android.androidkit.update.service.UpdateState

@Composable
internal fun UpdateDialog(
    version: String?,
    canCheck: Boolean,
    state: UpdateState,
    onCheck: () -> Unit,
    onClose: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var browserError by remember(state) { mutableStateOf(false) }
    fun download(url: String) {
        browserError = runCatching { uriHandler.openUri(url) }.isFailure
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("版本更新") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("当前版本 ${version ?: "开发构建"}")
                when (state) {
                    UpdateState.Idle -> if (!canCheck) Text("此构建未配置更新来源。")
                    UpdateState.Checking -> Text("正在检查更新…")
                    UpdateState.Current -> Text("当前已是最新正式版。")
                    is UpdateState.Failed -> Text(state.message)
                    is UpdateState.Available -> {
                        Text("发现新版本 ${state.release.version}")
                        state.release.installerUrl?.let { url ->
                            FluentTextButton(onClick = { download(url) }) { Text("下载安装包") }
                        }
                        state.release.portableUrl?.let { url ->
                            FluentTextButton(onClick = { download(url) }) { Text("下载便携版") }
                        }
                    }
                }
                if (browserError) Text("无法打开浏览器。")
            }
        },
        confirmButton = { FluentTextButton(onClick = onClose) { Text("关闭") } },
        dismissButton = {
            if (canCheck && state != UpdateState.Checking) {
                FluentTextButton(onClick = onCheck) { Text("重新检查") }
            }
        }
    )
}
