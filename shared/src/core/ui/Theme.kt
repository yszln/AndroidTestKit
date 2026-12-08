package com.yszln.android.androidkit.core.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Color(0xFF0F6CBD),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEAFE),
    onPrimaryContainer = Color(0xFF003A6B),
    secondary = Color(0xFF107C10),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7F5E5),
    onSecondaryContainer = Color(0xFF063D22),
    tertiary = Color(0xFF7B57E0),
    tertiaryContainer = Color(0xFFEDE7FF),
    background = Color(0xFFF5F5F5),
    onBackground = Color(0xFF242424),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF242424),
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF616161),
    outline = Color(0xFFD1D1D1),
    error = Color(0xFFC50F1F),
    errorContainer = Color(0xFFFCE8E6),
    onErrorContainer = Color(0xFF5F110C)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF479EF5),
    onPrimary = Color(0xFF042B5E),
    primaryContainer = Color(0xFF123B7A),
    onPrimaryContainer = Color(0xFFDCEAFE),
    secondary = Color(0xFF4CD08D),
    onSecondary = Color(0xFF04381E),
    secondaryContainer = Color(0xFF0E5230),
    onSecondaryContainer = Color(0xFFD7F5E5),
    tertiary = Color(0xFFB59DFF),
    tertiaryContainer = Color(0xFF39237A),
    background = Color(0xFF1F1F1F),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF292929),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF333333),
    onSurfaceVariant = Color(0xFFC7C7C7),
    outline = Color(0xFF525252),
    error = Color(0xFFFF7B72),
    errorContainer = Color(0xFF5A1A16),
    onErrorContainer = Color(0xFFFFDAD6)
)

// Fluent UI 圆角规范：控件 4dp，卡片/对话框 8dp
private val FluentShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(8.dp)
)

@Composable
fun AndroidKitTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = FluentShapes,
        content = content
    )
}
