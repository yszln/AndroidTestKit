package com.yszln.android.androidkit.logcat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.logcat.model.LogcatEntry
import com.yszln.android.androidkit.logcat.model.LogcatPriority

@Composable
fun LogcatEntryRow(
    entry: LogcatEntry,
    onFilterByTag: (String) -> Unit
) {
    val (badgeBg, textColor) = when (entry.priority) {
        LogcatPriority.VERBOSE -> Color(0xFF30363D) to Color(0xFF9198A1)
        LogcatPriority.DEBUG -> Color(0xFF1F4B8F) to Color(0xFF79C0FF)
        LogcatPriority.INFO -> Color(0xFF1B5E3A) to Color(0xFF7EE787)
        LogcatPriority.WARN -> Color(0xFF6E4C0E) to Color(0xFFE3B341)
        LogcatPriority.ERROR -> Color(0xFF7A1D1D) to Color(0xFFFF7B72)
        LogcatPriority.FATAL -> Color(0xFF9E1C60) to Color(0xFFFF9BCE)
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (entry.timestamp.isNotEmpty()) {
            Text(
                text = "${entry.timestamp} ${entry.pid.padStart(5)}",
                color = Color(0xFF6E7681),
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Box(
            modifier = Modifier.padding(top = 1.dp).clip(RoundedCornerShape(3.dp))
                .background(badgeBg).padding(horizontal = 4.dp, vertical = 0.5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(entry.priority.code.toString(), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }

        Text(
            text = "${entry.tag}:",
            color = textColor.copy(alpha = 0.92f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(min = 70.dp, max = 190.dp).clickable { onFilterByTag(entry.tag) }
        )

        Text(
            text = entry.message,
            color = if (entry.priority.weight >= LogcatPriority.WARN.weight) textColor else Color(0xFFD9E1E8),
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 16.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
