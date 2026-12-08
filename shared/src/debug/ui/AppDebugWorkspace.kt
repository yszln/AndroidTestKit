package com.yszln.android.androidkit.debug.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentDropdownMenu
import com.yszln.android.androidkit.core.ui.FluentMenuItem
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.ui.PackageIndexTextField
import com.yszln.android.androidkit.debug.service.AppDebugController
import com.yszln.android.androidkit.debug.service.AppDebugService
import com.yszln.android.androidkit.debug.service.DebugDataKind
import com.yszln.android.androidkit.debug.service.DebugTable

@Composable
internal fun AppDebugWorkspace(serial: String, service: AppDebugService, suggestedPackage: String) {
    val scope = rememberCoroutineScope()
    val controller = remember(serial, service, scope) { AppDebugController(serial, scope, service) }
    val state by controller.state.collectAsState()
    var packageName by remember { mutableStateOf(suggestedPackage) }
    val packages = remember(state.packages) { state.packages.map { PackageIndexEntry(it, isRunning = false) } }
    LaunchedEffect(controller) { controller.listApps() }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PackageIndexTextField(
                value = packageName,
                onValueChange = { packageName = it },
                packageIndex = packages,
                isLoadingIndex = state.busy && state.app == null,
                enabled = !state.busy,
                label = { Text("应用包名") },
                onRequestRefreshIndex = { force -> if (force) controller.listApps() },
                modifier = Modifier.weight(1f)
            )
            FluentButton(onClick = { controller.inspect(packageName) }, enabled = packageName.isNotBlank() && !state.busy) {
                Text("读取数据")
            }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val app = state.app ?: return@Column
        Text(app.packageName, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DebugDataKind.entries.forEach { kind ->
                FilterChip(selected = state.kind == kind, onClick = { controller.changeKind(kind) }, label = { Text(kind.label) })
            }
        }
        val files = app.files[state.kind].orEmpty()
        if (files.isEmpty()) {
            Text("无可预览的${state.kind.label}文件", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DebugPicker(state.file ?: "选择文件", files, !state.busy, Modifier.weight(1f)) { controller.open(it) }
            val database = state.database
            val file = state.file
            if (database != null && file != null && database.tables.isNotEmpty()) {
                DebugPicker(database.selectedTable ?: "选择数据表", database.tables, !state.busy, Modifier.weight(1f)) {
                    controller.open(file, it)
                }
            }
        }
        if (state.database?.tables?.isEmpty() == true) Text("数据库没有可浏览的表")
        val data = state.data
        if (data != null) {
            DebugDataGrid(data, Modifier.weight(1f))
            if (state.kind == DebugDataKind.DATABASE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FluentTextButton(enabled = state.page > 0 && !state.busy, onClick = {
                        state.file?.let { controller.open(it, state.database?.selectedTable, state.page - 1) }
                    }) { Text("上一页") }
                    Text("第 ${state.page + 1} 页")
                    FluentTextButton(enabled = data.hasMore && !state.busy, onClick = {
                        state.file?.let { controller.open(it, state.database?.selectedTable, state.page + 1) }
                    }) { Text("下一页") }
                }
            } else if (data.hasMore) {
                Text("仅显示前 500 条", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DebugPicker(label: String, options: List<String>, enabled: Boolean, modifier: Modifier, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        FluentOutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        FluentDropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 300.dp)) {
            options.forEach { option ->
                FluentMenuItem(text = { Text(option) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}

@Composable
private fun DebugDataGrid(data: DebugTable, modifier: Modifier) {
    val cellWidth = if (data.columns.size == 1) 540.dp else 170.dp
    Column(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).width(cellWidth * data.columns.size)) {
        Row {
            data.columns.forEach { Text(it, Modifier.width(cellWidth).padding(8.dp), style = MaterialTheme.typography.labelLarge) }
        }
        HorizontalDivider()
        SelectionContainer {
            LazyColumn {
                items(data.rows) { row ->
                    Row {
                        row.forEach { Text(it, Modifier.width(cellWidth).padding(8.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                    }
                    HorizontalDivider()
                }
            }
        }
        if (data.rows.isEmpty()) Text("没有记录", Modifier.padding(8.dp))
    }
}
