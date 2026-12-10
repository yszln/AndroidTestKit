package com.yszln.android.androidkit.ios.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yszln.android.androidkit.core.service.IosFilesWindowSession
import com.yszln.android.androidkit.core.service.IosLogWindowSession
import com.yszln.android.androidkit.core.ui.AndroidKitTheme
import com.yszln.android.androidkit.core.ui.StatusBannerBar
import com.yszln.android.androidkit.ios.model.IosApp
import com.yszln.android.androidkit.ios.model.IosDevice

/** iOS 系统日志独立窗口：复用工作台中的日志页。 */
@Composable
fun IosLogToolWindowContent(
    session: IosLogWindowSession,
    liveDevice: IosDevice?,
    darkTheme: Boolean
) {
    val device = liveDevice ?: session.initialDevice
    val banner by session.notifications.banner.collectAsStateWithLifecycle()
    val syslogState by session.syslog.state.collectAsStateWithLifecycle()

    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                StatusBannerBar(banner = banner, onDismiss = session.notifications::dismiss)
                Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                    LogsTab(
                        syslog = syslogState,
                        onStart = {
                            if (device.isOnline) {
                                session.syslog.start(device.udid)
                            } else {
                                session.notifications.show("设备未就绪：${device.state.label}", isError = true)
                            }
                        },
                        onStop = session.syslog::stop,
                        onClear = session.syslog::clear,
                        onFilterChange = session.syslog::setFilter
                    )
                }
            }
        }
    }
}

/** iOS 文件管理独立窗口：复用工作台中的文件页，应用列表由本窗口自行读取。 */
@Composable
fun IosFilesToolWindowContent(
    session: IosFilesWindowSession,
    liveDevice: IosDevice?,
    darkTheme: Boolean
) {
    val device = liveDevice ?: session.initialDevice
    val banner by session.notifications.banner.collectAsStateWithLifecycle()
    var apps by remember(session.deviceSerial) { mutableStateOf<List<IosApp>>(emptyList()) }

    LaunchedEffect(session.deviceSerial, device.isOnline) {
        if (device.isOnline) {
            apps = session.service.listApps(device.udid).getOrDefault(emptyList())
        }
    }

    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                StatusBannerBar(banner = banner, onDismiss = session.notifications::dismiss)
                Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                    IosFilesTab(device = device, apps = apps, files = session.files)
                }
            }
        }
    }
}
