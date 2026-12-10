package com.yszln.android.androidkit.core.ui

import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Phone
import fluent.ui.system.icons.regular.PhoneLaptop
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.Settings
import fluent.ui.system.icons.regular.WeatherMoon
import fluent.ui.system.icons.regular.WeatherSunny
import fluent.ui.system.icons.regular.Wrench
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun WorkspaceNavRail(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onOpenEnvironment: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenIosEnvironment: (() -> Unit)? = null,
    onOpenUpdates: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null
) {
    NavigationRail(
        modifier = modifier.width(72.dp).fillMaxHeight(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Spacer(Modifier.height(8.dp))

        NavigationRailItem(
            selected = true,
            onClick = {},
            icon = { Icon(FluentIcons.Regular.PhoneLaptop, contentDescription = null, modifier = Modifier.size(20.dp)) },
            label = {
                Text(
                    text = "设备管理",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            },
            alwaysShowLabel = true
        )
        Spacer(Modifier.height(4.dp))

        Spacer(Modifier.weight(1f))

        HorizontalDivider(
            modifier = Modifier.width(40.dp).padding(vertical = 6.dp),
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            NavigationRailItem(
                selected = false,
                onClick = onToggleTheme,
                icon = {
                    Icon(
                        if (darkTheme) FluentIcons.Regular.WeatherSunny else FluentIcons.Regular.WeatherMoon,
                        contentDescription = "切换深浅色主题",
                        modifier = Modifier.size(20.dp)
                    )
                },
                label = { Text(if (darkTheme) "浅色" else "深色", fontSize = 11.sp, maxLines = 1) },
                alwaysShowLabel = true
            )

            NavigationRailItem(
                selected = false,
                onClick = onOpenEnvironment,
                icon = {
                    Icon(
                        FluentIcons.Regular.Wrench,
                        contentDescription = "安卓环境",
                        modifier = Modifier.size(20.dp)
                    )
                },
                label = { Text("安卓环境", fontSize = 11.sp, maxLines = 1) },
                alwaysShowLabel = true
            )
            if (onOpenIosEnvironment != null) {
                NavigationRailItem(
                    selected = false,
                    onClick = onOpenIosEnvironment,
                    icon = { Icon(FluentIcons.Regular.Phone, contentDescription = "iOS环境", modifier = Modifier.size(20.dp)) },
                    label = { Text("iOS环境", fontSize = 11.sp, maxLines = 1) },
                    alwaysShowLabel = true
                )
            }
            if (onOpenSettings != null) {
                NavigationRailItem(
                    selected = false,
                    onClick = onOpenSettings,
                    icon = { Icon(FluentIcons.Regular.Settings, contentDescription = "设置", modifier = Modifier.size(20.dp)) },
                    label = { Text("设置", fontSize = 11.sp, maxLines = 1) },
                    alwaysShowLabel = true
                )
            }
            if (onOpenUpdates != null) {
                NavigationRailItem(
                    selected = false,
                    onClick = onOpenUpdates,
                    icon = { Icon(FluentIcons.Regular.PhoneUpdate, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    label = { Text("版本更新", fontSize = 11.sp, maxLines = 1) },
                    alwaysShowLabel = true
                )
            }
        }
    }
}
