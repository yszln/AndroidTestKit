package com.yszln.android.androidkit.core.ui

import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.Dismiss
import fluent.ui.system.icons.regular.Warning
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.StatusBanner

@Composable
fun StatusBannerBar(
    banner: StatusBanner?,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(visible = banner != null) {
        if (banner != null) {
            val bg = if (banner.isError) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.secondaryContainer
            val fg = if (banner.isError) MaterialTheme.colorScheme.onErrorContainer
            else MaterialTheme.colorScheme.onSecondaryContainer

            Row(
                modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (banner.isError) FluentIcons.Regular.Warning else FluentIcons.Regular.CheckmarkCircle,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(banner.message, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                    Icon(FluentIcons.Regular.Dismiss, contentDescription = "关闭提示", tint = fg, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
