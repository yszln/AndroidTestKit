package com.yszln.android.androidkit.core.ui

import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowSync
import fluent.ui.system.icons.regular.CaretDown
import fluent.ui.system.icons.regular.CaretUp
import fluent.ui.system.icons.regular.Dismiss
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.service.PackageIndexService

private val RunningBadgeGreen = Color(0xFF2DA44E)

/**
 * 统一的包名输入与智能索引下拉框：
 * - 聚焦、输入或点击下拉箭头时打开包名索引列表（不抢占输入框键盘焦点，支持边输入边过滤）
 * - 正在运行的 App 包名始终排在前面
 * - 最多显示 [maxDisplayCount]（默认 20）个包名
 * - 支持键盘上下方向键切换高亮、回车选中、Esc 关闭
 */
@Composable
fun PackageIndexTextField(
    value: String,
    onValueChange: (String) -> Unit,
    packageIndex: List<PackageIndexEntry>,
    isLoadingIndex: Boolean = false,
    enabled: Boolean = true,
    hasOnlineDevice: Boolean = true,
    maxDisplayCount: Int = PackageIndexService.MAX_DISPLAY_COUNT,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    textStyle: TextStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
    extraTrailingContent: (@Composable () -> Unit)? = null,
    onRequestRefreshIndex: (force: Boolean) -> Unit = {},
    onPackageSelected: (String) -> Unit = onValueChange,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val density = LocalDensity.current
    val listState = rememberLazyListState()

    var anchorSize by remember { mutableStateOf(IntSize.Zero) }
    var isFocused by remember { mutableStateOf(false) }
    var dropdownOpen by remember { mutableStateOf(false) }
    var highlightedIndex by remember { mutableIntStateOf(-1) }
    var lastPopupDismissMs by remember { mutableLongStateOf(0L) }

    val displayedItems = remember(packageIndex, value, maxDisplayCount) {
        PackageIndexService.filterAndRank(packageIndex, value, maxDisplayCount)
    }

    LaunchedEffect(displayedItems.size) {
        if (highlightedIndex >= displayedItems.size) {
            highlightedIndex = displayedItems.lastIndex
        }
    }

    LaunchedEffect(highlightedIndex) {
        if (highlightedIndex >= 0 && highlightedIndex < displayedItems.size) {
            listState.scrollToItem(highlightedIndex)
        }
    }

    Box(modifier = modifier) {
        FluentTextField(
            value = value,
            onValueChange = { next ->
                onValueChange(next)
                highlightedIndex = -1
                if (!dropdownOpen) {
                    dropdownOpen = true
                }
                if (hasOnlineDevice && packageIndex.isEmpty() && !isLoadingIndex) {
                    onRequestRefreshIndex(false)
                }
            },
            enabled = enabled,
            singleLine = true,
            label = label,
            placeholder = placeholder,
            textStyle = textStyle,
            trailingIcon = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    if (value.isNotEmpty() && enabled) {
                        IconButton(
                            onClick = {
                                onValueChange("")
                                highlightedIndex = -1
                                focusRequester.requestFocus()
                                dropdownOpen = true
                                if (hasOnlineDevice) onRequestRefreshIndex(false)
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(FluentIcons.Regular.Dismiss, contentDescription = "清空包名", modifier = Modifier.size(14.dp))
                        }
                    } else if (extraTrailingContent != null) {
                        extraTrailingContent()
                    }

                    IconButton(
                        onClick = {
                            val now = System.currentTimeMillis()
                            if (dropdownOpen) {
                                dropdownOpen = false
                                highlightedIndex = -1
                            } else if (now - lastPopupDismissMs > 180L) {
                                focusRequester.requestFocus()
                                dropdownOpen = true
                                highlightedIndex = -1
                                if (hasOnlineDevice) onRequestRefreshIndex(true)
                            }
                        },
                        enabled = enabled,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = if (dropdownOpen) FluentIcons.Regular.CaretUp else FluentIcons.Regular.CaretDown,
                            contentDescription = if (dropdownOpen) "收起包名索引" else "打开包名索引",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onGloballyPositioned { coords -> anchorSize = coords.size }
                .onFocusChanged { focusState ->
                    val nowFocused = focusState.isFocused
                    if (!isFocused && nowFocused && enabled) {
                        dropdownOpen = true
                        highlightedIndex = -1
                        if (hasOnlineDevice) {
                            onRequestRefreshIndex(false)
                        }
                    } else if (isFocused && !nowFocused) {
                        dropdownOpen = false
                        highlightedIndex = -1
                    }
                    isFocused = nowFocused
                }
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown || !enabled) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionDown -> {
                            if (!dropdownOpen) {
                                dropdownOpen = true
                                if (hasOnlineDevice) onRequestRefreshIndex(false)
                            } else if (displayedItems.isNotEmpty()) {
                                highlightedIndex = (highlightedIndex + 1).coerceAtMost(displayedItems.lastIndex)
                            }
                            true
                        }

                        Key.DirectionUp -> {
                            if (dropdownOpen && displayedItems.isNotEmpty()) {
                                highlightedIndex = if (highlightedIndex <= 0) 0 else highlightedIndex - 1
                                true
                            } else {
                                false
                            }
                        }

                        Key.Enter, Key.NumPadEnter -> {
                            if (dropdownOpen && highlightedIndex in displayedItems.indices) {
                                val chosen = displayedItems[highlightedIndex].packageName
                                dropdownOpen = false
                                highlightedIndex = -1
                                onPackageSelected(chosen)
                                true
                            } else {
                                false
                            }
                        }

                        Key.Escape -> {
                            if (dropdownOpen) {
                                dropdownOpen = false
                                highlightedIndex = -1
                                true
                            } else {
                                false
                            }
                        }

                        else -> false
                    }
                }
        )

        if (dropdownOpen && enabled && anchorSize.width > 0) {
            val popupWidthDp = with(density) { anchorSize.width.toDp() }.coerceAtLeast(280.dp)
            val yOffsetPx = anchorSize.height + with(density) { 4.dp.roundToPx() }

            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, yOffsetPx),
                onDismissRequest = {
                    lastPopupDismissMs = System.currentTimeMillis()
                    dropdownOpen = false
                    highlightedIndex = -1
                },
                properties = PopupProperties(focusable = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .width(popupWidthDp)
                        .heightIn(max = 330.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        PackageIndexPopupHeader(
                            hasOnlineDevice = hasOnlineDevice,
                            isLoading = isLoadingIndex,
                            displayedItems = displayedItems,
                            maxDisplayCount = maxDisplayCount,
                            onRefreshClick = { onRequestRefreshIndex(true) }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        when {
                            !hasOnlineDevice -> {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = "请先连接并选择在线设备以读取包名索引",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            isLoadingIndex && displayedItems.isEmpty() -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "正在读取设备运行中与已安装应用...",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            displayedItems.isEmpty() -> {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = if (value.isBlank()) "未检测到已安装的三方应用包名" else "无匹配「${value.trim()}」的三方应用包名",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            else -> {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    itemsIndexed(
                                        items = displayedItems,
                                        key = { _, item -> item.packageName }
                                    ) { index, item ->
                                        val isHighlighted = index == highlightedIndex
                                        PackageIndexRow(
                                            entry = item,
                                            isHighlighted = isHighlighted,
                                            isSelected = item.packageName == value.trim(),
                                            onClick = {
                                                dropdownOpen = false
                                                highlightedIndex = -1
                                                onPackageSelected(item.packageName)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackageIndexPopupHeader(
    hasOnlineDevice: Boolean,
    isLoading: Boolean,
    displayedItems: List<PackageIndexEntry>,
    maxDisplayCount: Int,
    onRefreshClick: () -> Unit
) {
    val runningShown = displayedItems.count { it.isRunning }
    val summaryText = when {
        !hasOnlineDevice -> "三方应用索引 · 设备未就绪"
        isLoading && displayedItems.isEmpty() -> "三方应用索引 · 正在同步..."
        else -> buildString {
            append("三方应用索引（运行中优先，最多 $maxDisplayCount 项）")
            if (displayedItems.isNotEmpty()) {
                append(" · 当前 ${displayedItems.size} 项")
                if (runningShown > 0) append("，运行中 $runningShown")
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = summaryText,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (hasOnlineDevice) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(horizontal = 4.dp).size(12.dp),
                    strokeWidth = 1.8.dp
                )
            } else {
                IconButton(
                    onClick = onRefreshClick,
                    modifier = Modifier.size(20.dp)
                ) {
                    Icon(
                        imageVector = FluentIcons.Regular.ArrowSync,
                        contentDescription = "刷新运行状态",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PackageIndexRow(
    entry: PackageIndexEntry,
    isHighlighted: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val bgColor = when {
        isHighlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        isSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    if (entry.isRunning) RunningBadgeGreen
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                )
        )

        Text(
            text = entry.packageName,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = if (entry.isRunning) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        when {
            entry.isForeground -> {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = RunningBadgeGreen.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "前台运行",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RunningBadgeGreen,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            entry.isRunning -> {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = RunningBadgeGreen.copy(alpha = 0.13f)
                ) {
                    Text(
                        text = "运行中",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = RunningBadgeGreen,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}
