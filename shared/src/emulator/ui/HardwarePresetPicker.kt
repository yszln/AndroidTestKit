package com.yszln.android.androidkit.emulator.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yszln.android.androidkit.core.ui.FluentActionButton
import com.yszln.android.androidkit.core.ui.IconSize
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Apps
import fluent.ui.system.icons.regular.Dismiss
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.ui.InfoColors
import com.yszln.android.androidkit.emulator.model.HardwarePreset
import com.yszln.android.androidkit.emulator.model.PresetKind

private fun PresetKind.color(): Color = when (this) {
    PresetKind.SMALL -> InfoColors.Abi
    PresetKind.PHONE -> InfoColors.Resolution
    PresetKind.FOLDABLE -> InfoColors.Memory
    PresetKind.TABLET -> InfoColors.Android
}

/** 主列表只展示每档分辨率的代表机型，其余通过「更多机型」弹窗选择。 */
private val FeaturedPresetIds = listOf(
    "small_400x800",
    "small_540x960",
    "hd_plus_720x1600",
    "pixel_8",
    "qhd_plus_1440x3120",
    "pixel_fold",
    "pixel_tablet"
)

/**
 * 机型预设：每档分辨率只放一个代表（400×800 / 540×960 / 720×1600 / 1080×2400 / 1440×3120 / 折叠屏 / 平板），
 * 其余机型点击「更多机型」在弹窗中按设备类型选择。已选中但不在代表列表里的机型会置顶显示。
 */
@Composable
fun HardwarePresetPicker(
    selected: HardwarePreset,
    onSelect: (HardwarePreset) -> Unit,
    modifier: Modifier = Modifier
) {
    var showMore by remember { mutableStateOf(false) }
    val featured = FeaturedPresetIds.mapNotNull { id -> HardwarePreset.BUILT_IN_PRESETS.firstOrNull { it.id == id } }
    val cards = if (featured.any { it.id == selected.id }) featured else listOf(selected) + featured

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { preset ->
                    PresetCard(preset, preset.id == selected.id, { onSelect(preset) }, Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        FluentActionButton(
            icon = FluentIcons.Regular.Apps,
            label = "更多机型 (${HardwarePreset.BUILT_IN_PRESETS.size - featured.size})",
            onClick = { showMore = true },
            tint = InfoColors.Resolution
        )
    }

    if (showMore) {
        Dialog(onDismissRequest = { showMore = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier.width(620.dp).heightIn(max = 600.dp)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("选择机型", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { showMore = false }, modifier = Modifier.size(28.dp)) {
                            Icon(FluentIcons.Regular.Dismiss, "关闭", Modifier.size(IconSize.Regular))
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(16.dp)) {
                        PresetGroupedList(selected) { onSelect(it); showMore = false }
                    }
                }
            }
        }
    }
}

/** 全部机型，按设备类型分组。 */
@Composable
private fun PresetGroupedList(selected: HardwarePreset, onSelect: (HardwarePreset) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PresetKind.entries.forEach { kind ->
            val list = HardwarePreset.BUILT_IN_PRESETS.filter { it.kind == kind }
                .sortedBy { it.width * it.height }
            if (list.isEmpty()) return@forEach
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(width = 3.dp, height = 12.dp).background(kind.color(), RoundedCornerShape(2.dp)))
                    Text(kind.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = kind.color())
                    Text("${list.size} 款", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                list.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { preset ->
                            PresetCard(preset, preset.id == selected.id, { onSelect(preset) }, Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
@Composable
private fun PresetCard(preset: HardwarePreset, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tint = preset.kind.color()
    Surface(
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(if (chosen) 1.5.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        color = if (chosen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surface,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DeviceGlyph(preset, tint)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    preset.displayName,
                    fontSize = 12.5.sp,
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${preset.width}×${preset.height}  ·  ${preset.densityDpi}dpi",
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    "${preset.aspectLabel}  ·  ${preset.defaultRamMb / 1024}GB",
                    fontSize = 10.5.sp,
                    color = tint,
                    maxLines = 1
                )
            }
        }
    }
}

/** 52dp 方框内按真实宽高比绘制设备轮廓；设备类型决定整体缩放与细节（摄像头、折痕、底部横条）。 */
@Composable
private fun DeviceGlyph(preset: HardwarePreset, tint: Color) {
    Canvas(Modifier.size(52.dp)) {
        val box = size.minDimension
        val scale = when (preset.kind) {
            PresetKind.SMALL -> 0.66f
            PresetKind.PHONE -> 0.82f
            PresetKind.FOLDABLE -> 0.92f
            PresetKind.TABLET -> 1f
        }
        val maxSide = box * scale
        val w = preset.width.toFloat()
        val h = preset.height.toFloat()
        val rw: Float
        val rh: Float
        if (h >= w) { rh = maxSide; rw = maxSide * w / h } else { rw = maxSide; rh = maxSide * h / w }
        val left = (box - rw) / 2f
        val top = (box - rh) / 2f
        val corner = CornerRadius(if (preset.kind == PresetKind.TABLET) 3.dp.toPx() else 5.dp.toPx())
        drawRoundRect(tint.copy(alpha = 0.12f), Offset(left, top), Size(rw, rh), corner)
        drawRoundRect(tint, Offset(left, top), Size(rw, rh), corner, style = Stroke(width = 1.6.dp.toPx()))
        when (preset.kind) {
            PresetKind.FOLDABLE -> {
                val x = left + rw / 2f
                drawLine(tint, Offset(x, top + 2.dp.toPx()), Offset(x, top + rh - 2.dp.toPx()), strokeWidth = 1.2.dp.toPx())
            }
            PresetKind.TABLET -> drawLine(
                tint, Offset(left + rw * 0.4f, top + rh - 3.5.dp.toPx()), Offset(left + rw * 0.6f, top + rh - 3.5.dp.toPx()),
                strokeWidth = 1.2.dp.toPx()
            )
            else -> drawCircle(tint, radius = 1.3.dp.toPx(), center = Offset(left + rw / 2f, top + 4.dp.toPx()))
        }
    }
}