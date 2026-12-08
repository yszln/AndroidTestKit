package com.yszln.android.androidkit.keystore.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTonalButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.Add
import fluent.ui.system.icons.regular.Dismiss
import fluent.ui.system.icons.regular.DocumentArrowUp
import fluent.ui.system.icons.regular.Edit
import fluent.ui.system.icons.regular.Eye
import fluent.ui.system.icons.regular.EyeOff
import fluent.ui.system.icons.regular.Key
import fluent.ui.system.icons.regular.Search
import fluent.ui.system.icons.regular.Wrench
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.core.ui.PackageIndexTextField
import com.yszln.android.androidkit.core.ui.fileDropTarget
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import com.yszln.android.androidkit.keystore.service.KeystoreDropHelper
import com.yszln.android.androidkit.keystore.service.KeystoreService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * 新增或手动编辑单条「包名 - 签名 - 密码」记录的弹窗。
 * 支持直接拖入签名文件（Keystore），也支持输入密码或拖入密码文件。
 */
@Composable
fun KeystoreProfileDialog(
    initial: KeystoreProfile?,
    keystoreService: KeystoreService,
    keystoresDir: File = File(System.getProperty("user.home"), ".androidkit/keystores"),
    configuredJavaPath: String = "",
    packageIndex: List<PackageIndexEntry> = emptyList(),
    isLoadingPackageIndex: Boolean = false,
    hasOnlineDevice: Boolean = false,
    onRefreshPackageIndex: (Boolean) -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (KeystoreProfile) -> Unit
) {
    val scope = rememberCoroutineScope()
    var packageName by remember(initial) { mutableStateOf(initial?.packageName ?: "") }
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var keystorePath by remember(initial) { mutableStateOf(initial?.keystorePath ?: "") }
    var storePassword by remember(initial) { mutableStateOf(initial?.storePassword ?: "") }
    var keyAlias by remember(initial) { mutableStateOf(initial?.keyAlias ?: "") }
    var keyPassword by remember(initial) { mutableStateOf(initial?.keyPassword ?: "") }
    var showPasswords by remember { mutableStateOf(false) }

    var isDraggingKeystore by remember { mutableStateOf(false) }
    var isDraggingStorePwd by remember { mutableStateOf(false) }
    var isDraggingKeyPwd by remember { mutableStateOf(false) }

    var discoveredAliases by remember { mutableStateOf<List<String>>(emptyList()) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var isFeedbackError by remember { mutableStateOf(false) }
    var isVerifying by remember { mutableStateOf(false) }
    var isGeneratingRandom by remember { mutableStateOf(false) }

    // 签名文件与密码齐备时自动解析别名
    LaunchedEffect(keystorePath, storePassword) {
        val cleanPath = keystorePath.trim()
        if (cleanPath.isEmpty() || storePassword.isEmpty() || !File(cleanPath).isFile) return@LaunchedEffect
        delay(220L)
        keystoreService.loadKeyAliases(cleanPath, storePassword)
            .onSuccess { aliases ->
                discoveredAliases = aliases
                if (keyAlias.isBlank() || keyAlias !in aliases) {
                    keyAlias = aliases.first()
                }
                if (keyPassword.isBlank()) {
                    keyPassword = storePassword
                }
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initial == null || initial.keystorePath.isBlank()) "新增包名 · 签名 · 密码记录" else "编辑包名 · 签名 · 密码记录",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
                FluentTonalButton(
                    onClick = {
                        scope.launch {
                            isGeneratingRandom = true
                            keystoreService.generateAndroidStudioKeystore(
                                outputDir = keystoresDir,
                                packageName = packageName,
                                existingId = initial?.id,
                                configuredJavaPath = configuredJavaPath
                            ).onSuccess { generated ->
                                isGeneratingRandom = false
                                keystorePath = generated.keystorePath
                                storePassword = generated.storePassword
                                keyAlias = generated.keyAlias
                                keyPassword = generated.keyPassword
                                discoveredAliases = listOf(generated.keyAlias)
                                if (name.isBlank() || name.endsWith("(AS随机签名)")) {
                                    name = generated.name
                                }
                                isFeedbackError = false
                                feedbackMessage = "已按 Android Studio 规则自动生成签名 (PKCS12 / RSA 2048 / Alias: key0 / 25年)，点击「校验并保存」即可完成绑定"
                            }.onFailure { e ->
                                isGeneratingRandom = false
                                isFeedbackError = true
                                feedbackMessage = e.message ?: "自动生成签名失败"
                            }
                        }
                    },
                    enabled = !isGeneratingRandom && !isVerifying,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (isGeneratingRandom) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(FluentIcons.Regular.Wrench, null, Modifier.size(14.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(if (isGeneratingRandom) "正在生成..." else "按 AS 规则随机生成", fontSize = 12.sp)
                }
            }
        },
        text = {
            Column(modifier = Modifier.width(540.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PackageIndexTextField(
                        value = packageName,
                        onValueChange = { packageName = it },
                        packageIndex = packageIndex,
                        isLoadingIndex = isLoadingPackageIndex,
                        hasOnlineDevice = hasOnlineDevice,
                        label = { Text("应用包名 (Package Name，默认匹配此包名)") },
                        placeholder = { Text("如 com.example.app") },
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                        onRequestRefreshIndex = onRefreshPackageIndex,
                        modifier = Modifier.weight(1.35f)
                    )

                    FluentTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("备注名称 (选填)") },
                        placeholder = { Text("如 正式签名") },
                        singleLine = true,
                        modifier = Modifier.weight(0.85f)
                    )
                }

                // Keystore 文件框（支持拖入签名文件）
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isDraggingKeystore) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                            else Color.Transparent
                        )
                        .fileDropTarget(
                            onDraggingChange = { isDraggingKeystore = it },
                            onFilesDropped = { files ->
                                val ks = files.firstOrNull { KeystoreDropHelper.isKeystoreFile(it) }
                                    ?: files.firstOrNull { it.isFile && !KeystoreDropHelper.isApkOrAabFile(it) }
                                if (ks != null) {
                                    keystorePath = ks.absolutePath
                                    if (name.isBlank()) name = ks.nameWithoutExtension
                                    isFeedbackError = false
                                    feedbackMessage = "已拖入签名文件: ${ks.name}"
                                    true
                                } else false
                            }
                        )
                ) {
                    FluentTextField(
                        value = keystorePath,
                        onValueChange = { keystorePath = it },
                        label = {
                            Text(
                                if (isDraggingKeystore) "松开鼠标拖入签名文件"
                                else "签名文件路径 (.jks / .keystore / .p12，可直接拖入文件)"
                            )
                        },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                        modifier = Modifier.weight(1f)
                    )
                    FluentTonalButton(
                        onClick = {
                            DesktopDialogs.pickFile(
                                title = "选择自定义 Keystore 签名文件",
                                extensions = KeystoreDropHelper.KEYSTORE_EXTENSIONS.toList(),
                                description = "Android Keystore"
                            )?.let { picked ->
                                keystorePath = picked
                                if (name.isBlank()) name = File(picked).nameWithoutExtension
                            }
                        }
                    ) { Text("浏览...") }
                }

                // Store Password 框（支持手输 + 支持拖入密码文件）
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isDraggingStorePwd) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                            else Color.Transparent
                        )
                        .fileDropTarget(
                            onDraggingChange = { isDraggingStorePwd = it },
                            onFilesDropped = { files ->
                                val f = files.firstOrNull { it.isFile } ?: return@fileDropTarget false
                                KeystoreDropHelper.parsePasswordFile(f)
                                    .onSuccess { parsed ->
                                        storePassword = parsed.storePassword
                                        keyPassword = parsed.keyPassword
                                        if (parsed.keyAlias.isNotBlank() && keyAlias.isBlank()) keyAlias = parsed.keyAlias
                                        if (parsed.keystorePath.isNotBlank() && keystorePath.isBlank()) keystorePath = parsed.keystorePath
                                        isFeedbackError = false
                                        feedbackMessage = "已从文件 ${f.name} 读取签名密码"
                                    }
                                    .onFailure { e ->
                                        isFeedbackError = true
                                        feedbackMessage = e.message ?: "读取密码文件失败"
                                    }
                                true
                            }
                        )
                ) {
                    FluentTextField(
                        value = storePassword,
                        onValueChange = { storePassword = it },
                        label = {
                            Text(
                                if (isDraggingStorePwd) "松开鼠标从文件读取密码"
                                else "Store Password (支持输入，或直接拖入密码文件)"
                            )
                        },
                        singleLine = true,
                        visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    DesktopDialogs.pickFile(
                                        title = "选择密码文本或配置文件",
                                        extensions = listOf("txt", "properties", "cfg", "ini", "conf", "env"),
                                        description = "Password Text File"
                                    )?.let { path ->
                                        KeystoreDropHelper.parsePasswordFile(File(path))
                                            .onSuccess { parsed ->
                                                storePassword = parsed.storePassword
                                                keyPassword = parsed.keyPassword
                                                if (parsed.keyAlias.isNotBlank() && keyAlias.isBlank()) keyAlias = parsed.keyAlias
                                                isFeedbackError = false
                                                feedbackMessage = "已从文件读取签名密码"
                                            }
                                            .onFailure { e ->
                                                isFeedbackError = true
                                                feedbackMessage = e.message ?: "读取密码文件失败"
                                            }
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(FluentIcons.Regular.DocumentArrowUp, contentDescription = "导入密码文件", modifier = Modifier.size(16.dp))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    FluentTonalButton(
                        onClick = {
                            scope.launch {
                                keystoreService.loadKeyAliases(keystorePath, storePassword)
                                    .onSuccess { aliases ->
                                        discoveredAliases = aliases
                                        if (keyAlias.isBlank() || keyAlias !in aliases) keyAlias = aliases.first()
                                        if (keyPassword.isBlank()) keyPassword = storePassword
                                        isFeedbackError = false
                                        feedbackMessage = "成功读取到 ${aliases.size} 个密钥别名: ${aliases.joinToString()}"
                                    }
                                    .onFailure { e ->
                                        isFeedbackError = true
                                        feedbackMessage = e.message ?: "读取别名失败"
                                    }
                            }
                        },
                        enabled = keystorePath.isNotBlank() && storePassword.isNotEmpty()
                    ) { Text("读取别名", fontSize = 12.sp) }
                }

                if (discoveredAliases.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("选择别名:", fontSize = 12.sp)
                        discoveredAliases.forEach { alias ->
                            FilterChip(selected = keyAlias == alias, onClick = { keyAlias = alias }, label = { Text(alias, fontSize = 12.sp) })
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FluentTextField(
                        value = keyAlias,
                        onValueChange = { keyAlias = it },
                        label = { Text("Key Alias (密钥别名，留空保存时自动识别)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isDraggingKeyPwd) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                                else Color.Transparent
                            )
                            .fileDropTarget(
                                onDraggingChange = { isDraggingKeyPwd = it },
                                onFilesDropped = { files ->
                                    val f = files.firstOrNull { it.isFile } ?: return@fileDropTarget false
                                    KeystoreDropHelper.parsePasswordFile(f)
                                        .onSuccess { parsed ->
                                            keyPassword = parsed.keyPassword
                                            isFeedbackError = false
                                            feedbackMessage = "已从 ${f.name} 填入密钥密码"
                                        }
                                        .onFailure { e ->
                                            isFeedbackError = true
                                            feedbackMessage = e.message ?: "读取密钥密码文件失败"
                                        }
                                    true
                                }
                            )
                    ) {
                        FluentTextField(
                            value = keyPassword,
                            onValueChange = { keyPassword = it },
                            label = {
                                Text(
                                    if (isDraggingKeyPwd) "松开读取密钥密码"
                                    else "Key Password (留空默认同库密码)"
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    FluentCheckbox(checked = showPasswords, onCheckedChange = { showPasswords = it }, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("显示密码明文", fontSize = 12.sp)
                }

                feedbackMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isFeedbackError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            color = if (isFeedbackError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            FluentButton(
                onClick = {
                    scope.launch {
                        isVerifying = true
                        val resolvedAlias = if (keyAlias.isNotBlank()) {
                            keyAlias.trim()
                        } else {
                            keystoreService.loadKeyAliases(keystorePath.trim(), storePassword).getOrElse { e ->
                                isVerifying = false
                                isFeedbackError = true
                                feedbackMessage = e.message ?: "无法自动识别密钥别名"
                                return@launch
                            }.first()
                        }
                        val cleanPkg = packageName.trim()
                        val candidate = KeystoreProfile(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            packageName = cleanPkg,
                            name = name.trim().ifBlank {
                                cleanPkg.ifBlank { File(keystorePath.trim()).nameWithoutExtension.ifBlank { "自定义签名" } }
                            },
                            keystorePath = keystorePath.trim(),
                            storePassword = storePassword,
                            keyAlias = resolvedAlias,
                            keyPassword = keyPassword.ifEmpty { storePassword }
                        )
                        keystoreService.validateProfile(candidate)
                            .onSuccess {
                                isVerifying = false
                                onSave(candidate)
                            }
                            .onFailure { e ->
                                isVerifying = false
                                isFeedbackError = true
                                feedbackMessage = e.message ?: "签名校验未通过"
                            }
                    }
                },
                enabled = !isVerifying && keystorePath.isNotBlank() && storePassword.isNotEmpty()
            ) { Text(if (isVerifying) "正在校验签名..." else "校验并保存") }
        },
        dismissButton = {
            FluentTextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/**
 * 独立的「包名 - 签名 - 密码」数据库管理列表弹窗，支持查看所有已存配置、显隐密码、搜索、新增、手动编辑与删除。
 */
@Composable
fun KeystoreDatabaseDialog(
    profiles: List<KeystoreProfile>,
    onAddNew: () -> Unit,
    onEdit: (KeystoreProfile) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }

    val filtered = remember(profiles, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) profiles
        else profiles.filter {
            it.packageName.lowercase().contains(q) ||
                it.name.lowercase().contains(q) ||
                it.keystorePath.lowercase().contains(q) ||
                it.keyAlias.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FluentIcons.Regular.Key, null, tint = MaterialTheme.colorScheme.primary)
                    Text("AAB 包名 · 签名 · 密码数据库 (${profiles.size})", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
                FluentButton(
                    onClick = onAddNew,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(FluentIcons.Regular.Add, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新增配置", fontSize = 12.sp)
                }
            }
        },
        text = {
            Column(modifier = Modifier.width(660.dp).heightIn(min = 240.dp, max = 460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FluentTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        placeholder = { Text("按包名、备注、签名文件名或别名筛选...", fontSize = 12.sp) },
                        leadingIcon = { Icon(FluentIcons.Regular.Search, null, Modifier.size(16.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(22.dp)) {
                                    Icon(FluentIcons.Regular.Dismiss, null, Modifier.size(14.dp))
                                }
                            }
                        },
                        textStyle = LocalTextStyle.current.copy(fontSize = 12.5.sp),
                        modifier = Modifier.weight(1f)
                    )

                    FilterChip(
                        selected = showPasswords,
                        onClick = { showPasswords = !showPasswords },
                        leadingIcon = {
                            Icon(
                                if (showPasswords) FluentIcons.Regular.EyeOff else FluentIcons.Regular.Eye,
                                null,
                                Modifier.size(15.dp)
                            )
                        },
                        label = { Text(if (showPasswords) "隐藏密码" else "显示密码", fontSize = 12.sp) }
                    )
                }

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (profiles.isEmpty()) "暂无保存的包名签名记录，首次安装 AAB 时设置签名密码会自动保存，也可点击右上角手动新增"
                            else "未找到匹配的签名记录",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = item.packageName.ifBlank { "未绑定包名（通用）" },
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                color = if (item.packageName.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                            if (item.name.isNotBlank() && item.name != item.packageName) {
                                                Text("· ${item.name}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Text(
                                            text = "签名文件: ${item.keystorePath}",
                                            fontSize = 11.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val storePwdView = if (showPasswords) item.storePassword else "••••••"
                                        val keyPwdView = if (showPasswords) item.keyPassword else "••••••"
                                        Text(
                                            text = "Alias: ${item.keyAlias}   |   签名密码: $storePwdView   |   密钥密码: $keyPwdView",
                                            fontSize = 11.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    FluentOutlinedButton(
                                        onClick = { onEdit(item) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(FluentIcons.Regular.Edit, null, Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("编辑", fontSize = 12.sp)
                                    }
                                    FluentTextButton(
                                        onClick = { onDelete(item.id) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Text("删除", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FluentTextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
