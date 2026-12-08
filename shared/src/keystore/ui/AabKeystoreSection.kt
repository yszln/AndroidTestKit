package com.yszln.android.androidkit.keystore.ui

import com.yszln.android.androidkit.core.ui.FluentTextField
import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import com.yszln.android.androidkit.core.ui.FluentTonalButton
import com.yszln.android.androidkit.core.ui.FluentButton
import com.yszln.android.androidkit.core.ui.FluentDropdownMenu
import com.yszln.android.androidkit.core.ui.FluentMenuItem
import com.yszln.android.androidkit.core.ui.FluentCheckbox
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.CaretDown
import fluent.ui.system.icons.regular.CheckmarkCircle
import fluent.ui.system.icons.regular.DocumentArrowUp
import fluent.ui.system.icons.regular.Eye
import fluent.ui.system.icons.regular.EyeOff
import fluent.ui.system.icons.regular.FolderOpen
import fluent.ui.system.icons.regular.Key
import fluent.ui.system.icons.regular.PhoneUpdate
import fluent.ui.system.icons.regular.Wrench
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import com.yszln.android.androidkit.keystore.model.AabSigningDraft
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import com.yszln.android.androidkit.keystore.service.KeystoreDropHelper
import java.io.File

private val MatchedGreen = Color(0xFF2DA44E)

/**
 * 安装包详情内展示的单行轻量签名状态条（不再在列表卡片内平铺复杂表单，点击「配置签名 / 更换签名」打开独立设置弹窗）。
 */
@Composable
fun CompactPackageSigningBar(
    currentPackageName: String,
    draft: AabSigningDraft,
    keystoreProfiles: List<KeystoreProfile>,
    isForUnsignedApk: Boolean,
    isBundletoolReady: Boolean,
    isDownloadingBundletool: Boolean,
    bundletoolDownloadPercent: Int,
    onOpenSigningDialog: () -> Unit,
    onDownloadBundletool: () -> Unit,
    onOpenEnvironmentSettings: () -> Unit
) {
    val cleanPkg = currentPackageName.trim()
    val isConfigured = remember(cleanPkg, keystoreProfiles, draft.keystorePath, draft.storePassword, draft.matchedProfileId, draft.isAutoMatched) {
        draft.isReadyToInstall ||
            draft.isAutoMatched ||
            draft.matchedProfileId != null ||
            (cleanPkg.isNotEmpty() && keystoreProfiles.any { it.packageName == cleanPkg })
    }

    val summaryText = remember(isConfigured, draft.keystorePath, draft.keyAlias, isForUnsignedApk) {
        if (isConfigured) {
            val ksName = File(draft.keystorePath).name.ifBlank { draft.keystorePath }
            val aliasPart = if (draft.keyAlias.isNotBlank()) " · Alias: ${draft.keyAlias}" else ""
            "已绑定签名: $ksName$aliasPart"
        } else {
            if (isForUnsignedApk) "该 APK 尚未签名，请点击右侧配置或随机生成签名"
            else "该 AAB 尚未绑定签名，请点击右侧选择、自定义或随机生成签名"
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!isForUnsignedApk && !isBundletoolReady) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isDownloadingBundletool) "正在下载官方 bundletool.jar ($bundletoolDownloadPercent%)..."
                        else "尚未配置 bundletool.jar（安装 AAB 必需）",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FluentTextButton(onClick = onOpenEnvironmentSettings, enabled = !isDownloadingBundletool) {
                            Text("手动指定", fontSize = 11.5.sp)
                        }
                        FluentButton(
                            onClick = onDownloadBundletool,
                            enabled = !isDownloadingBundletool,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(if (isDownloadingBundletool) "$bundletoolDownloadPercent%" else "一键下载 Bundletool", fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (isConfigured) MatchedGreen.copy(alpha = 0.09f)
            else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
            border = BorderStroke(
                1.dp,
                if (isConfigured) MatchedGreen.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isConfigured) FluentIcons.Regular.CheckmarkCircle else FluentIcons.Regular.Key,
                        contentDescription = null,
                        tint = if (isConfigured) MatchedGreen else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = summaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isConfigured) MatchedGreen else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isConfigured) {
                    FluentOutlinedButton(
                        onClick = onOpenSigningDialog,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(FluentIcons.Regular.Key, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("签名设置", fontSize = 11.5.sp)
                    }
                } else {
                    FluentButton(
                        onClick = onOpenSigningDialog,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Icon(FluentIcons.Regular.Key, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("配置签名", fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

/**
 * 独立的「应用签名设置」弹窗：
 * 界面规整清爽，支持从签名库下拉选用、按 Android Studio 规则一键随机生成绑定、拖入签名文件、手动输入或拖入密码文件。
 */
@Composable
fun PackageSigningDialog(
    currentPackageName: String,
    isForUnsignedApk: Boolean,
    draft: AabSigningDraft,
    keystoreProfiles: List<KeystoreProfile>,
    hasSelectedOnlineDevices: Boolean,
    canInstallAfterSave: Boolean,
    packageIndex: List<PackageIndexEntry> = emptyList(),
    isLoadingPackageIndex: Boolean = false,
    onRefreshPackageIndex: (Boolean) -> Unit = {},
    onUpdateDraft: ((AabSigningDraft) -> AabSigningDraft) -> Unit,
    onDropKeystoreFile: (File) -> Unit,
    onDropPasswordFile: (file: File, keyPasswordOnly: Boolean) -> Unit,
    onGenerateRandomKeystore: () -> Unit,
    onRefreshAliases: () -> Unit,
    onSelectSavedProfile: (String) -> Unit,
    onOpenManageKeystores: () -> Unit,
    onSaveOnly: () -> Unit,
    onSaveAndInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    var showPasswords by remember { mutableStateOf(false) }
    var savedMenuExpanded by remember { mutableStateOf(false) }
    var sameKeyPassword by remember(draft.matchedProfileId) {
        mutableStateOf(draft.keyPassword.isEmpty() || draft.keyPassword == draft.storePassword)
    }

    var isDraggingKeystore by remember { mutableStateOf(false) }
    var isDraggingStorePwd by remember { mutableStateOf(false) }
    var isDraggingKeyPwd by remember { mutableStateOf(false) }

    // 若从外部拖入的配置文件包含不同的 keyPassword，自动展开独立密钥密码框
    LaunchedEffect(draft.storePassword, draft.keyPassword) {
        if (draft.keyPassword.isNotEmpty() && draft.keyPassword != draft.storePassword) {
            sameKeyPassword = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(FluentIcons.Regular.Key, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isForUnsignedApk) "配置未签名 APK 签名" else "配置 AAB 应用签名",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                }

                FluentTonalButton(
                    onClick = onGenerateRandomKeystore,
                    enabled = !draft.isGeneratingRandom,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (draft.isGeneratingRandom) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(FluentIcons.Regular.Wrench, null, Modifier.size(14.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(if (draft.isGeneratingRandom) "正在生成..." else "随机生成签名并绑定", fontSize = 12.sp)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.width(540.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 快捷选择栏：当签名库已有记录时提供清爽的下拉选择与管理库入口
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "首次保存后将与包名绑定，后续安装同包名应用自动默认复用",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (keystoreProfiles.isNotEmpty()) {
                            Box {
                                FluentOutlinedButton(
                                    onClick = { savedMenuExpanded = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("选用已存签名 (${keystoreProfiles.size})", fontSize = 11.5.sp)
                                    Icon(FluentIcons.Regular.CaretDown, null, Modifier.size(16.dp))
                                }
                                FluentDropdownMenu(
                                    expanded = savedMenuExpanded,
                                    onDismissRequest = { savedMenuExpanded = false },
                                    modifier = Modifier.widthIn(min = 320.dp, max = 460.dp).heightIn(max = 280.dp)
                                ) {
                                    keystoreProfiles.forEach { profile ->
                                        FluentMenuItem(
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                    Text(
                                                        text = profile.displayTitle,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontFamily = FontFamily.Monospace
                                                    )
                                                    Text(
                                                        text = "${File(profile.keystorePath).name} · Alias: ${profile.keyAlias}",
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            },
                                            onClick = {
                                                savedMenuExpanded = false
                                                onSelectSavedProfile(profile.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        FluentTextButton(
                            onClick = onOpenManageKeystores,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("管理签名库", fontSize = 11.5.sp)
                        }
                    }
                }

                // 1. 绑定包名（整行清晰展示）
                PackageIndexTextField(
                    value = draft.packageName.ifBlank { currentPackageName },
                    onValueChange = { pkg -> onUpdateDraft { it.copy(packageName = pkg, isAutoMatched = false) } },
                    packageIndex = packageIndex,
                    isLoadingIndex = isLoadingPackageIndex,
                    hasOnlineDevice = hasSelectedOnlineDevices,
                    label = { Text("绑定应用包名 (Package Name)") },
                    placeholder = { Text("如 com.example.app") },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                    onRequestRefreshIndex = onRefreshPackageIndex,
                    modifier = Modifier.fillMaxWidth()
                )

                // 2. 签名文件路径（整行宽敞，支持直接拖入签名文件）
                Box(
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
                                val pwdFile = files.firstOrNull { it != ks && KeystoreDropHelper.isLikelyPasswordTextFile(it) }
                                if (ks != null) {
                                    onDropKeystoreFile(ks)
                                    if (pwdFile != null) onDropPasswordFile(pwdFile, false)
                                    true
                                } else false
                            }
                        )
                ) {
                    FluentTextField(
                        value = draft.keystorePath,
                        onValueChange = { p -> onUpdateDraft { it.copy(keystorePath = p) } },
                        singleLine = true,
                        label = {
                            Text(
                                if (isDraggingKeystore) "松开鼠标拖入签名文件"
                                else "签名文件路径 (.jks / .keystore / .p12，可直接拖入文件)"
                            )
                        },
                        placeholder = { Text("将签名文件拖入此处，或点击右侧浏览...") },
                        trailingIcon = {
                            FluentTextButton(
                                onClick = {
                                    DesktopDialogs.pickFile(
                                        title = "选择自定义 Keystore 签名文件",
                                        extensions = KeystoreDropHelper.KEYSTORE_EXTENSIONS.toList(),
                                        description = "Android Keystore"
                                    )?.let { picked -> onDropKeystoreFile(File(picked)) }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(FluentIcons.Regular.FolderOpen, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("浏览", fontSize = 12.sp)
                            }
                        },
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 3. 签名密码 + 密钥别名（左右两列 1:1 规整排布）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isDraggingStorePwd) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                                else Color.Transparent
                            )
                            .fileDropTarget(
                                onDraggingChange = { isDraggingStorePwd = it },
                                onFilesDropped = { files ->
                                    val f = files.firstOrNull { it.isFile } ?: return@fileDropTarget false
                                    onDropPasswordFile(f, false)
                                    true
                                }
                            )
                    ) {
                        FluentTextField(
                            value = draft.storePassword,
                            onValueChange = { pwd ->
                                onUpdateDraft {
                                    it.copy(
                                        storePassword = pwd,
                                        keyPassword = if (sameKeyPassword) pwd else it.keyPassword
                                    )
                                }
                            },
                            singleLine = true,
                            visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                            label = {
                                Text(
                                    if (isDraggingStorePwd) "松开从文件读取密码"
                                    else "签名密码 (可输入或拖入文件)"
                                )
                            },
                            placeholder = { Text("输入密码或拖入 .txt") },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 2.dp)) {
                                    IconButton(
                                        onClick = {
                                            DesktopDialogs.pickFile(
                                                title = "选择密码文本或配置文件",
                                                extensions = listOf("txt", "properties", "cfg", "ini", "conf", "env"),
                                                description = "Password Text File"
                                            )?.let { picked -> onDropPasswordFile(File(picked), false) }
                                        },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(FluentIcons.Regular.DocumentArrowUp, contentDescription = "导入密码文件", modifier = Modifier.size(14.dp))
                                    }
                                    IconButton(
                                        onClick = { showPasswords = !showPasswords },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (showPasswords) FluentIcons.Regular.EyeOff else FluentIcons.Regular.Eye,
                                            contentDescription = "显示或隐藏密码",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            },
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    FluentTextField(
                        value = draft.keyAlias,
                        onValueChange = { alias -> onUpdateDraft { it.copy(keyAlias = alias) } },
                        singleLine = true,
                        label = { Text("密钥别名 (Key Alias)") },
                        placeholder = { Text("自动读取或手动输入") },
                        trailingIcon = {
                            if (draft.isLoadingAliases) {
                                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            } else {
                                FluentTextButton(
                                    onClick = onRefreshAliases,
                                    enabled = draft.keystorePath.isNotBlank() && draft.storePassword.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text("读取", fontSize = 11.5.sp)
                                }
                            }
                        },
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                        modifier = Modifier.weight(1f)
                    )
                }

                if (draft.discoveredAliases.size > 1) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("可选别名:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        draft.discoveredAliases.forEach { alias ->
                            FilterChip(
                                selected = draft.keyAlias == alias,
                                onClick = { onUpdateDraft { it.copy(keyAlias = alias) } },
                                label = { Text(alias, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace) }
                            )
                        }
                    }
                }

                // 默认勾选密钥密码与签名密码一致，隐藏多余输入框保持弹窗简洁
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FluentCheckbox(
                            checked = sameKeyPassword,
                            onCheckedChange = { checked ->
                                sameKeyPassword = checked
                                if (checked) {
                                    onUpdateDraft { it.copy(keyPassword = it.storePassword) }
                                }
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("密钥密码 (Key Password) 与签名密码相同", fontSize = 12.sp)
                    }
                }

                if (!sameKeyPassword) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isDraggingKeyPwd) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                                else Color.Transparent
                            )
                            .fileDropTarget(
                                onDraggingChange = { isDraggingKeyPwd = it },
                                onFilesDropped = { files ->
                                    val f = files.firstOrNull { it.isFile } ?: return@fileDropTarget false
                                    onDropPasswordFile(f, true)
                                    true
                                }
                            )
                    ) {
                        FluentTextField(
                            value = draft.keyPassword,
                            onValueChange = { kp -> onUpdateDraft { it.copy(keyPassword = kp) } },
                            singleLine = true,
                            visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                            label = {
                                Text(
                                    if (isDraggingKeyPwd) "松开读取密钥密码" else "独立密钥密码 (Key Password，支持拖入密码文件)"
                                )
                            },
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                draft.statusMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (draft.isStatusError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            color = if (draft.isStatusError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (canInstallAfterSave) {
                    FluentOutlinedButton(
                        onClick = onSaveOnly,
                        enabled = draft.isReadyToInstall
                    ) {
                        Text("仅保存配置")
                    }
                    FluentButton(
                        onClick = onSaveAndInstall,
                        enabled = draft.isReadyToInstall
                    ) {
                        Icon(FluentIcons.Regular.PhoneUpdate, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("保存并立即安装")
                    }
                } else {
                    FluentButton(
                        onClick = onSaveOnly,
                        enabled = draft.isReadyToInstall
                    ) {
                        Text("校验并保存")
                    }
                }
            }
        },
        dismissButton = {
            FluentTextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
