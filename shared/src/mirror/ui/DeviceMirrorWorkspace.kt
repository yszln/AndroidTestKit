package com.yszln.android.androidkit.mirror.ui

import com.yszln.android.androidkit.core.ui.FluentButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.Dismiss
import fluent.ui.system.icons.regular.ErrorCircle
import fluent.ui.system.icons.regular.LinkDismiss
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.Warning
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.mirror.model.*
import com.yszln.android.androidkit.mirror.service.MappedKeyAction
import com.yszln.android.androidkit.mirror.service.MirrorKeyMapper
import kotlin.math.min
import kotlin.math.roundToInt

private data class ViewportRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    fun contains(pos: Offset): Boolean =
        width > 0f && height > 0f &&
            pos.x in left..(left + width) &&
            pos.y in top..(top + height)

    fun toNormalized(pos: Offset): Pair<Float, Float> {
        val nx = ((pos.x - left) / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val ny = ((pos.y - top) / height.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return nx to ny
    }
}

@Composable
fun DeviceMirrorWorkspace(
    targetDevice: AdbDevice,
    uiState: MirrorUiState,
    currentFrame: MirrorFrame?,
    isDraggingFile: Boolean,
    onStartOrReconnect: () -> Unit,
    onDismissPermissionWarning: () -> Unit,
    onTouchDown: (Float, Float) -> Unit,
    onTouchMove: (Float, Float) -> Unit,
    onTouchUp: (Float, Float) -> Unit,
    onTouchCancel: () -> Unit,
    onScroll: (Float, Float, Float, Float) -> Unit,
    onKeyAction: (MappedKeyAction) -> Unit,
    onBackClick: () -> Unit,
    onHomeClick: () -> Unit,
    onRecentsClick: () -> Unit,
    onPowerClick: () -> Unit,
    onVolumeUpClick: () -> Unit,
    onVolumeDownClick: () -> Unit,
    onRotateClick: () -> Unit,
    onScreenshotClick: () -> Unit,
    onToggleScreenOff: () -> Unit,
    onExpandNotifications: () -> Unit,
    onExpandQuickSettings: () -> Unit,
    onToggleTextInputBar: () -> Unit,
    onSendTextToDevice: (String) -> Unit,
    onPushClipboardToDevice: (Boolean) -> Unit,
    onPullClipboardFromDevice: () -> Unit,
    onSelectQuality: (MirrorQualityPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val canvasFocusRequester = remember { FocusRequester() }

    LaunchedEffect(targetDevice.serial, targetDevice.isOnline) {
        if (targetDevice.isOnline &&
            (uiState.status == MirrorConnectionStatus.IDLE || uiState.status == MirrorConnectionStatus.DISCONNECTED)
        ) {
            onStartOrReconnect()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        DeviceMirrorToolbar(
            isOnline = targetDevice.isOnline,
            status = uiState.status,
            qualityPreset = uiState.qualityPreset,
            deviceScreenOff = uiState.deviceScreenOff,
            showTextInputBar = uiState.showTextInputBar,
            onPowerClick = onPowerClick,
            onVolumeUpClick = onVolumeUpClick,
            onVolumeDownClick = onVolumeDownClick,
            onRotateClick = onRotateClick,
            onBackClick = onBackClick,
            onHomeClick = onHomeClick,
            onRecentsClick = onRecentsClick,
            onScreenshotClick = onScreenshotClick,
            onToggleScreenOff = onToggleScreenOff,
            onExpandNotifications = onExpandNotifications,
            onExpandQuickSettings = onExpandQuickSettings,
            onToggleTextInputBar = onToggleTextInputBar,
            onSendTextToDevice = onSendTextToDevice,
            onPushClipboardToDevice = onPushClipboardToDevice,
            onPullClipboardFromDevice = onPullClipboardFromDevice,
            onSelectQuality = onSelectQuality,
            onReconnect = onStartOrReconnect
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

        uiState.inputPermissionWarning?.let { warn ->
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(FluentIcons.Regular.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                    Text(
                        text = warn,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissPermissionWarning, modifier = Modifier.size(22.dp)) {
                        Icon(FluentIcons.Regular.Dismiss, "关闭提示", Modifier.size(14.dp))
                    }
                }
            }
        }

        if (uiState.isBusyAction && uiState.busyActionText.isNotBlank()) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(uiState.busyActionText, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Interactive Mirror Display Stage
        MirrorDisplayStage(
            targetDevice = targetDevice,
            uiState = uiState,
            currentFrame = currentFrame,
            isDraggingFile = isDraggingFile,
            focusRequester = canvasFocusRequester,
            onReconnect = onStartOrReconnect,
            onTouchDown = onTouchDown,
            onTouchMove = onTouchMove,
            onTouchUp = onTouchUp,
            onTouchCancel = onTouchCancel,
            onScroll = onScroll,
            onRightClickBack = onBackClick,
            onMiddleClickHome = onHomeClick,
            onKeyAction = onKeyAction,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}

@Composable
internal fun MirrorDisplayStage(
    targetDevice: AdbDevice,
    uiState: MirrorUiState,
    currentFrame: MirrorFrame?,
    isDraggingFile: Boolean,
    focusRequester: FocusRequester,
    onReconnect: () -> Unit,
    onTouchDown: (Float, Float) -> Unit,
    onTouchMove: (Float, Float) -> Unit,
    onTouchUp: (Float, Float) -> Unit,
    onTouchCancel: () -> Unit,
    onScroll: (Float, Float, Float, Float) -> Unit,
    onRightClickBack: () -> Unit,
    onMiddleClickHome: () -> Unit,
    onKeyAction: (MappedKeyAction) -> Unit,
    modifier: Modifier = Modifier,
    /** 为 false 时仅显示画面，不向手机下发触控、滚轮与键盘事件。 */
    controlEnabled: Boolean = true,
    /** 内嵌小尺寸画布：取消四周留白并使用精简的状态提示。 */
    compact: Boolean = false
) {
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var activeTouchPoint by remember { mutableStateOf<Offset?>(null) }

    val viewport = remember(containerSize, currentFrame?.logicalWidth, currentFrame?.logicalHeight, currentFrame?.bitmap?.width, currentFrame?.bitmap?.height) {
        val frame = currentFrame
        if (frame == null || containerSize.width <= 0 || containerSize.height <= 0) {
            ViewportRect(0f, 0f, 0f, 0f)
        } else {
            val pad = if (compact) 0f else 16f
            val availW = (containerSize.width - pad * 2f).coerceAtLeast(1f)
            val availH = (containerSize.height - pad * 2f).coerceAtLeast(1f)
            val srcW = (if (frame.logicalWidth > 0) frame.logicalWidth else frame.bitmap.width).toFloat()
            val srcH = (if (frame.logicalHeight > 0) frame.logicalHeight else frame.bitmap.height).toFloat()
            val scale = min(availW / srcW, availH / srcH)
            val dstW = srcW * scale
            val dstH = srcH * scale
            val left = (containerSize.width - dstW) / 2f
            val top = (containerSize.height - dstH) / 2f
            ViewportRect(left, top, dstW, dstH)
        }
    }

    val currentViewport by rememberUpdatedState(viewport)
    val isStreaming by rememberUpdatedState(targetDevice.isOnline && uiState.status == MirrorConnectionStatus.STREAMING)
    val inputActive by rememberUpdatedState(isStreaming && controlEnabled)

    Box(
        modifier = modifier
            .background(Color(0xFF12161C))
            .onSizeChanged { containerSize = it }
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (!inputActive) return@onPreviewKeyEvent false
                if (keyEvent.type == KeyEventType.KeyDown) {
                    val mapped = MirrorKeyMapper.mapComposeKeyDown(keyEvent)
                    if (mapped != null) {
                        onKeyAction(mapped)
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .pointerInput(targetDevice.serial) {
                var isPrimaryDragging = false
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val vp = currentViewport
                        if (!inputActive || vp.width <= 0f) {
                            if (isPrimaryDragging) {
                                isPrimaryDragging = false
                                activeTouchPoint = null
                                onTouchCancel()
                            }
                            continue
                        }

                        val change = event.changes.firstOrNull() ?: continue
                        val pos = change.position

                        when (event.type) {
                            PointerEventType.Press -> {
                                focusRequester.requestFocus()
                                when {
                                    event.buttons.isPrimaryPressed && vp.contains(pos) -> {
                                        isPrimaryDragging = true
                                        activeTouchPoint = pos
                                        val (nx, ny) = vp.toNormalized(pos)
                                        onTouchDown(nx, ny)
                                        change.consume()
                                    }
                                    event.buttons.isSecondaryPressed && vp.contains(pos) -> {
                                        onRightClickBack()
                                        change.consume()
                                    }
                                    event.buttons.isTertiaryPressed && vp.contains(pos) -> {
                                        onMiddleClickHome()
                                        change.consume()
                                    }
                                }
                            }

                            PointerEventType.Move -> {
                                if (isPrimaryDragging) {
                                    if (event.buttons.isPrimaryPressed) {
                                        activeTouchPoint = Offset(
                                            pos.x.coerceIn(vp.left, vp.left + vp.width),
                                            pos.y.coerceIn(vp.top, vp.top + vp.height)
                                        )
                                        val (nx, ny) = vp.toNormalized(pos)
                                        onTouchMove(nx, ny)
                                        change.consume()
                                    } else {
                                        isPrimaryDragging = false
                                        activeTouchPoint = null
                                        val (nx, ny) = vp.toNormalized(pos)
                                        onTouchUp(nx, ny)
                                    }
                                }
                            }

                            PointerEventType.Release -> {
                                if (isPrimaryDragging && !event.buttons.isPrimaryPressed) {
                                    isPrimaryDragging = false
                                    activeTouchPoint = null
                                    val (nx, ny) = vp.toNormalized(pos)
                                    onTouchUp(nx, ny)
                                    change.consume()
                                }
                            }

                            PointerEventType.Scroll -> {
                                if (vp.contains(pos)) {
                                    val delta = change.scrollDelta
                                    val (nx, ny) = vp.toNormalized(pos)
                                    onScroll(nx, ny, -delta.x, -delta.y)
                                    change.consume()
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (currentFrame != null && viewport.width > 0f && viewport.height > 0f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dstOffset = IntOffset(viewport.left.roundToInt(), viewport.top.roundToInt())
                val dstSize = IntSize(viewport.width.roundToInt(), viewport.height.roundToInt())

                drawImage(
                    image = currentFrame.bitmap,
                    dstOffset = dstOffset,
                    dstSize = dstSize,
                    filterQuality = FilterQuality.Medium
                )

                // Subtle device bezel outline
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.18f),
                    topLeft = Offset(viewport.left - 1f, viewport.top - 1f),
                    size = androidx.compose.ui.geometry.Size(viewport.width + 2f, viewport.height + 2f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                    style = Stroke(width = 1.5f)
                )

                // Visual touch feedback dot while pressing/dragging
                activeTouchPoint?.let { pt ->
                    drawCircle(
                        color = Color.White.copy(alpha = 0.32f),
                        radius = 16f,
                        center = pt
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.78f),
                        radius = 16f,
                        center = pt,
                        style = Stroke(width = 2f)
                    )
                }
            }
        }

        // Connection / Offline / Error Overlays
        when {
            !targetDevice.isOnline -> {
                MirrorStatusOverlay(
                    icon = FluentIcons.Regular.LinkDismiss,
                    title = "设备已断开连接",
                    subtitle = "${targetDevice.displayName} (${targetDevice.serial}) 当前离线，重新连接后将自动恢复画面",
                    actionLabel = null,
                    onAction = {},
                    compact = compact
                )
            }

            uiState.status == MirrorConnectionStatus.CONNECTING && currentFrame == null -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = Color(0xFF58A6FF), strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                    Text(
                        text = uiState.statusDetail.ifBlank { "正在启动真机镜像控制..." },
                        color = Color(0xFFC9D1D9),
                        fontSize = 13.sp
                    )
                }
            }

            uiState.status == MirrorConnectionStatus.ERROR || uiState.status == MirrorConnectionStatus.DISCONNECTED -> {
                MirrorStatusOverlay(
                    icon = FluentIcons.Regular.ErrorCircle,
                    title = uiState.status.label,
                    subtitle = uiState.statusDetail.ifBlank { "投屏连接中断，请点击重连" },
                    actionLabel = "重新连接",
                    onAction = onReconnect,
                    compact = compact
                )
            }
        }

        if (isDraggingFile) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xCC0D1117)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FluentIcons.Regular.PhoneUpdate, null, tint = Color(0xFF58A6FF), modifier = Modifier.size(42.dp))
                    Text("松开鼠标直传手机", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("APK 安装包将直接安装 · 其他文件将推送至 /sdcard/Download", color = Color(0xFF8B949E), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun MirrorStatusOverlay(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: () -> Unit,
    compact: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xE6161B22),
        modifier = Modifier.padding(if (compact) 8.dp else 24.dp)
    ) {
        Column(
            modifier = if (compact) Modifier.padding(12.dp) else Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, null, tint = Color(0xFFF85149), modifier = Modifier.size(36.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
            Text(subtitle, color = Color(0xFF8B949E), fontSize = if (compact) 10.5.sp else 12.sp, maxLines = if (compact) 4 else Int.MAX_VALUE)
            if (actionLabel != null) {
                FluentButton(onClick = onAction, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(FluentIcons.Regular.ArrowSync, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(actionLabel, fontSize = 12.5.sp)
                }
            }
        }
    }
}
