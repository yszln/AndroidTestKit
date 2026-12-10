package com.yszln.android.androidkit.ios.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentSelect
import com.yszln.android.androidkit.core.ui.FluentSwitch
import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.ios.model.IosApp
import com.yszln.android.androidkit.ios.model.IosDevice
import com.yszln.android.androidkit.ios.service.IosMirrorController
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Camera
import fluent.ui.system.icons.regular.CursorClick
import fluent.ui.system.icons.regular.Home
import fluent.ui.system.icons.regular.Power
import fluent.ui.system.icons.regular.RecordStop
import fluent.ui.system.icons.regular.Speaker1
import fluent.ui.system.icons.regular.Speaker2
import fluent.ui.system.icons.regular.Video

private data class QualityPreset(val label: String, val fps: Int, val scalePercent: Int)

private val QUALITY_PRESETS = listOf(
    QualityPreset("流畅（8 帧 · 40%）", 8, 40),
    QualityPreset("均衡（6 帧 · 60%）", 6, 60),
    QualityPreset("清晰（4 帧 · 100%）", 4, 100)
)

internal fun findWdaRunner(apps: List<IosApp>): IosApp? =
    apps.firstOrNull { it.bundleId.contains("WebDriverAgentRunner", ignoreCase = true) }
        ?: apps.firstOrNull { it.bundleId.endsWith(".xctrunner", ignoreCase = true) }

/**
 * 屏幕页：实时画面（截图流，约 4~8 帧/秒，不是视频流）+ 控制。
 * 查看画面不需要额外安装；点按、滑动、按键与输入依赖设备上运行的 WebDriverAgent。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun IosScreenTab(
    device: IosDevice,
    apps: List<IosApp>,
    mirror: IosMirrorController,
    onInstallWda: () -> Unit
) {
    val state by mirror.state.collectAsStateWithLifecycle()
    val frame by mirror.frame.collectAsStateWithLifecycle()
    var controlEnabled by remember(device.udid) { mutableStateOf(true) }
    var quality by remember { mutableStateOf(QUALITY_PRESETS[0]) }
    var textInput by remember { mutableStateOf("") }
    val runner = remember(apps) { findWdaRunner(apps) }

    // 进入屏幕页才拉起桥，离开或切换设备立即停止，避免后台持续截屏
    DisposableEffect(device.udid) {
        mirror.start(device)
        onDispose { mirror.stop() }
    }

    val canControl = controlEnabled && state.wdaAvailable

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        // ---- 画面 ----
        Box(Modifier.fillMaxHeight().weight(1f), contentAlignment = Alignment.Center) {
            val bmp = frame
            if (bmp == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.error == null) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(
                        state.error ?: state.statusText.ifBlank { "正在获取画面..." },
                        fontSize = 12.sp,
                        color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.error != null) FluentOutlinedButton({ mirror.start(device) }) { Text("重试", fontSize = 12.sp) }
                }
            } else {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val ratio = bmp.width.toFloat() / bmp.height.toFloat()
                    val fitByHeight = maxHeight * ratio <= maxWidth
                    val shape = RoundedCornerShape(18.dp)
                    val borderColor = if (canControl) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    var size by remember { mutableStateOf(IntSize.Zero) }
                    var lastScroll by remember { mutableStateOf(0L) }
                    var dragStart by remember { mutableStateOf(Offset.Zero) }
                    var dragLast by remember { mutableStateOf(Offset.Zero) }
                    var dragStartedAt by remember { mutableStateOf(0L) }

                    fun nx(o: Offset) = (o.x / size.width).toDouble().coerceIn(0.0, 1.0)
                    fun ny(o: Offset) = (o.y / size.height).toDouble().coerceIn(0.0, 1.0)

                    Box(
                        Modifier
                            .then(if (fitByHeight) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
                            .aspectRatio(ratio)
                            .clip(shape)
                            .background(Color.Black)
                            .border(BorderStroke(if (canControl) 2.dp else 1.dp, borderColor), shape)
                            .onSizeChanged { size = it }
                            .pointerInput(canControl) {
                                if (!canControl) return@pointerInput
                                detectTapGestures(
                                    onTap = { mirror.tap(nx(it), ny(it)) },
                                    onLongPress = { mirror.longPress(nx(it), ny(it)) }
                                )
                            }
                            .pointerInput(canControl) {
                                if (!canControl) return@pointerInput
                                detectDragGestures(
                                    onDragStart = { dragStart = it; dragLast = it; dragStartedAt = System.currentTimeMillis() },
                                    onDrag = { change, _ -> dragLast = change.position },
                                    onDragEnd = {
                                        val seconds = ((System.currentTimeMillis() - dragStartedAt) / 1000.0).coerceIn(0.1, 1.0)
                                        mirror.swipe(nx(dragStart), ny(dragStart), nx(dragLast), ny(dragLast), seconds)
                                    }
                                )
                            }
                            .onPointerEvent(PointerEventType.Scroll) { event ->
                                if (!canControl) return@onPointerEvent
                                val now = System.currentTimeMillis()
                                if (now - lastScroll < 350) return@onPointerEvent
                                lastScroll = now
                                val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
                                // 滚轮向下 = 内容向上滚 = 手指自下向上滑
                                if (dy > 0) mirror.swipe(0.5, 0.7, 0.5, 0.3, 0.2) else mirror.swipe(0.5, 0.3, 0.5, 0.7, 0.2)
                            }
                    ) {
                        Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                        if (state.isRecording) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Black.copy(alpha = 0.55f),
                                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
                            ) {
                                Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFF85149)))
                                    Spacer(Modifier.width(5.dp))
                                    Text("录制中", color = Color.White, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---- 侧栏 ----
        Column(
            Modifier.width(220.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                buildString {
                    append(if (frame != null) "实时画面" else "未连接")
                    if (state.mode.isNotBlank()) append(" · ").append(modeLabel(state.mode))
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )

            if (state.wdaAvailable) {
                ToggleRow("控制设备", controlEnabled) { controlEnabled = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallAction(FluentIcons.Regular.Home, "主屏幕", canControl) { mirror.pressButton("home") }
                    SmallAction(FluentIcons.Regular.Power, "锁屏", canControl) { mirror.pressButton("lock") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallAction(FluentIcons.Regular.Speaker2, "音量+", canControl) { mirror.pressButton("volumeUp") }
                    SmallAction(FluentIcons.Regular.Speaker1, "音量-", canControl) { mirror.pressButton("volumeDown") }
                }
                FluentTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    placeholder = { Text("向当前输入框发送文字", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FluentOutlinedButton(
                    { mirror.typeText(textInput); textInput = "" },
                    Modifier.fillMaxWidth(),
                    enabled = canControl && textInput.isNotEmpty()
                ) { Text("发送文字", fontSize = 12.sp) }
            } else {
                WdaHint(runner, state.isStartingWda, state.running, onStart = { runner?.let { mirror.startWda(it.bundleId) } }, onInstall = onInstallWda)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(FluentIcons.Regular.Camera, "截图", frame != null) { mirror.snapshot() }
                SmallAction(
                    if (state.isRecording) FluentIcons.Regular.RecordStop else FluentIcons.Regular.Video,
                    if (state.isRecording) "停止" else "录屏",
                    frame != null
                ) { mirror.toggleRecord() }
            }

            FluentSelect(
                label = "画质",
                options = QUALITY_PRESETS,
                selected = QUALITY_PRESETS.firstOrNull { it.fps == state.fps && it.scalePercent == state.scalePercent } ?: quality,
                optionText = { it.label },
                onSelect = { quality = it; mirror.setQuality(it.fps, it.scalePercent) }
            )
            Text(
                "iOS 画面通过截图获取，帧率有限；录屏按 10 帧/秒合成 MP4。",
                fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.error?.takeIf { frame != null }?.let {
                Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.error, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun modeLabel(mode: String) = when (mode) {
    "dvt" -> "开发者截图"
    "wda" -> "WDA 截图"
    "fake" -> "测试"
    else -> mode
}

@Composable
private fun WdaHint(runner: IosApp?, starting: Boolean, bridgeRunning: Boolean, onStart: () -> Unit, onInstall: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("当前仅查看", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "iOS 没有官方的触控注入通道。要在电脑上点按、滑动、按键，设备需要运行 WebDriverAgent（WDA）。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (runner != null) {
                Text("已检测到 ${runner.name}", fontSize = 11.sp, color = InfoColors.Android)
                FluentButton(onStart, Modifier.fillMaxWidth(), enabled = bridgeRunning && !starting) {
                    Text(if (starting) "启动中..." else "启动 WDA", fontSize = 12.sp)
                }
            } else {
                Text("设备上还没有 WDA。选择一个已用你的开发者证书签名的 WebDriverAgentRunner IPA 安装。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FluentOutlinedButton(onInstall, Modifier.fillMaxWidth()) { Text("安装 WDA（选择 IPA）", fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    FluentOutlinedButton(
        onClick,
        Modifier.width(107.dp).height(32.dp),
        enabled = enabled,
        shape = RoundedCornerShape(4.dp),
        contentPadding = PaddingValues(horizontal = 8.dp)
    ) {
        Icon(icon, null, Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(FluentIcons.Regular.CursorClick, null, Modifier.size(15.dp), tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, modifier = Modifier.weight(1f))
        FluentSwitch(checked = checked, onCheckedChange = onChange)
    }
}
