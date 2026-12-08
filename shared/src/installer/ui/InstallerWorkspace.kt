package com.yszln.android.androidkit.installer.ui

import com.yszln.android.androidkit.core.ui.FluentTextButton
import com.yszln.android.androidkit.core.ui.FluentOutlinedButton
import fluent.ui.system.icons.FluentIcons
import fluent.ui.system.icons.regular.ArrowDownload
import fluent.ui.system.icons.regular.DeleteLines
import fluent.ui.system.icons.regular.DocumentArrowUp
import fluent.ui.system.icons.regular.History
import fluent.ui.system.icons.regular.Key
import fluent.ui.system.icons.regular.Options
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.core.model.RecentPackageRecord
import com.yszln.android.androidkit.device.model.AdbDevice
import com.yszln.android.androidkit.environment.model.ResolvedToolsStatus
import com.yszln.android.androidkit.installer.model.DeviceInstallResult
import com.yszln.android.androidkit.installer.model.InstallOptions
import com.yszln.android.androidkit.installer.model.PackageType
import com.yszln.android.androidkit.installer.model.ParsedPackageInfo
import com.yszln.android.androidkit.installer.service.PackageIconExtractor
import com.yszln.android.androidkit.keystore.model.AabSigningDraft
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import com.yszln.android.androidkit.keystore.ui.CompactPackageSigningBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun InstallerWorkspace(
    currentPackage: ParsedPackageInfo?,
    isParsing: Boolean,
    isDraggingFile: Boolean,
    recentPackages: List<RecentPackageRecord>,
    selectedDevices: List<AdbDevice>,
    options: InstallOptions,
    signingDraft: AabSigningDraft = AabSigningDraft(),
    keystoreProfiles: List<KeystoreProfile>,
    selectedKeystoreId: String?,
    toolsStatus: ResolvedToolsStatus,
    isDownloadingBundletool: Boolean,
    bundletoolDownloadPercent: Int,
    isInstalling: Boolean,
    installProgressText: String,
    installResults: List<DeviceInstallResult>,
    packageIndex: List<PackageIndexEntry> = emptyList(),
    isLoadingPackageIndex: Boolean = false,
    onRefreshPackageIndex: (Boolean) -> Unit = {},
    onPickPackageFile: () -> Unit,
    onSelectRecentPackage: (String) -> Unit,
    onPreviewRecentPackage: (String) -> Unit = {},
    onResolveRecentIcon: suspend (RecentPackageRecord) -> ByteArray? = { rec ->
        withContext(Dispatchers.IO) { PackageIconExtractor.extractIconBytes(File(rec.filePath)) }
    },
    onRemoveRecentPackage: (String) -> Unit = {},
    onClearRecentPackages: () -> Unit = {},
    onOptionsChange: ((InstallOptions) -> InstallOptions) -> Unit,
    onUpdateSigningDraft: ((AabSigningDraft) -> AabSigningDraft) -> Unit = {},
    onDropKeystoreFile: (File) -> Unit = {},
    onDropPasswordFile: (File, Boolean) -> Unit = { _, _ -> },
    onGenerateRandomKeystore: () -> Unit = {},
    onRefreshSigningAliases: () -> Unit = {},
    onSaveSigningDraft: () -> Unit = {},
    onSelectKeystore: (String) -> Unit,
    onOpenNewKeystore: () -> Unit,
    onEditKeystore: (KeystoreProfile) -> Unit,
    onDeleteKeystore: (String) -> Unit,
    onOpenPackageSigningDialog: (String) -> Unit = {},
    onOpenManageKeystores: () -> Unit = {},
    onDownloadBundletool: () -> Unit,
    onOpenSettings: () -> Unit,
    onInstallClick: () -> Unit,
    onQuickLaunch: (String) -> Unit,
    onQuickUninstall: (String) -> Unit,
    onQuickClearData: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showInstallOptionsDialog by remember { mutableStateOf(false) }
    var showAllHistory by remember { mutableStateOf(false) }

    // 合并当前加载包与历史列表，确保第 0 项始终是最新的安装包记录
    val mergedRecords = remember(currentPackage, recentPackages) {
        if (currentPackage == null) {
            recentPackages
        } else {
            val idx = recentPackages.indexOfFirst { it.filePath.equals(currentPackage.filePath, ignoreCase = true) }
            if (idx >= 0) {
                recentPackages
            } else {
                listOf(
                    RecentPackageRecord(
                        filePath = currentPackage.filePath,
                        appName = currentPackage.appName,
                        packageName = currentPackage.packageName,
                        versionName = currentPackage.versionName,
                        packageType = currentPackage.type.name,
                        versionCode = currentPackage.versionCode,
                        fileSizeBytes = currentPackage.fileSizeBytes,
                        minSdk = currentPackage.minSdk,
                        targetSdk = currentPackage.targetSdk,
                        supportedAbis = currentPackage.supportedAbis,
                        isSigned = currentPackage.isSigned
                    )
                ) + recentPackages
            }
        }
    }

    val latestTopPath = mergedRecords.firstOrNull()?.filePath
    // 默认展开最新的那一条记录（当拖入新包使顶部最新项变化时，自动切换为展开最新项）
    var expandedFilePath by remember { mutableStateOf(latestTopPath) }

    LaunchedEffect(latestTopPath) {
        if (latestTopPath != null) {
            expandedFilePath = latestTopPath
            // 首次进入页面尚未加载 currentPackage 时，静默预热最新那一条的完整包信息与签名上下文
            if (currentPackage == null && File(latestTopPath).isFile) {
                onPreviewRecentPackage(latestTopPath)
            }
        } else {
            expandedFilePath = null
        }
    }

    val displayedRecords = remember(mergedRecords, showAllHistory) {
        if (showAllHistory) mergedRecords else mergedRecords.take(6)
    }

    val hasReadySigning = if (currentPackage?.requiresCustomSigning == true) {
        signingDraft.isReadyToInstall
    } else {
        true
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(
                if (isDraggingFile) 2.dp else 1.dp,
                if (isDraggingFile) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            ),
            color = if (isDraggingFile) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPickPackageFile() }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isParsing) {
                    CircularProgressIndicator(Modifier.size(32.dp))
                    Text("正在解析最新安装包信息...", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Icon(
                        imageVector = if (isDraggingFile) FluentIcons.Regular.ArrowDownload else FluentIcons.Regular.DocumentArrowUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = if (isDraggingFile) "松开鼠标即可覆盖加载新安装包 / 签名文件 / 密码文件" else "拖拽 .apk / .aab 到窗口自动覆盖旧包，已签名包将自动安装",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "APK 有签名自动安装，无签名走签名流程；AAB 已存签名自动安装，未存签名可选择、自定义或随机生成绑定",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 合并后的统一「安装包版本与历史记录」模块（标题右侧同一行放置「安装参数设置」与「AAB 包名签名密码库」）
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = FluentIcons.Regular.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "安装包与历史记录 (${mergedRecords.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (mergedRecords.size > 6) {
                            FluentTextButton(
                                onClick = { showAllHistory = !showAllHistory },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (showAllHistory) "收起早期记录" else "显示全部 (${mergedRecords.size})",
                                    fontSize = 12.sp
                                )
                            }
                        }

                        if (mergedRecords.isNotEmpty()) {
                            FluentTextButton(
                                onClick = onClearRecentPackages,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = FluentIcons.Regular.DeleteLines,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("清空记录", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }

                        FluentOutlinedButton(
                            onClick = { showInstallOptionsDialog = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(FluentIcons.Regular.Options, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("安装参数设置", fontSize = 11.5.sp)
                        }

                        FluentOutlinedButton(
                            onClick = onOpenManageKeystores,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(FluentIcons.Regular.Key, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("AAB 包名签名密码库 (${keystoreProfiles.size})", fontSize = 11.5.sp)
                        }
                    }
                }

                if (mergedRecords.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "暂无安装包记录，请拖入或点击上方区域选择 .apk / .aab 文件",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        displayedRecords.forEachIndexed { index, rec ->
                            key(rec.filePath) {
                                val isCurrentLoaded = currentPackage != null &&
                                    currentPackage.filePath.equals(rec.filePath, ignoreCase = true)
                                val isExpanded = expandedFilePath != null &&
                                    expandedFilePath.equals(rec.filePath, ignoreCase = true)
                                val isAab = (if (isCurrentLoaded) currentPackage?.type == PackageType.AAB else false) ||
                                    rec.packageType.equals("AAB", ignoreCase = true) ||
                                    rec.filePath.endsWith(".aab", ignoreCase = true)
                                val isSigned = if (isCurrentLoaded) currentPackage?.isSigned ?: true else (rec.isSigned ?: true)
                                val needsSigningSection = isAab || !isSigned

                                MergedPackageRecordCard(
                                    record = rec,
                                    liveParsedInfo = if (isCurrentLoaded) currentPackage else null,
                                    isLatest = index == 0,
                                    isExpanded = isExpanded,
                                    selectedDevices = selectedDevices,
                                    hasReadySigningForActive = if (isCurrentLoaded) hasReadySigning else true,
                                    isInstallingThis = isCurrentLoaded && isInstalling,
                                    installProgressText = if (isCurrentLoaded) installProgressText else "",
                                    onToggleExpand = {
                                        if (isExpanded) {
                                            expandedFilePath = null
                                        } else {
                                            expandedFilePath = rec.filePath
                                            if (!isCurrentLoaded && File(rec.filePath).isFile) {
                                                onPreviewRecentPackage(rec.filePath)
                                            }
                                        }
                                    },
                                    onInstallClick = {
                                        expandedFilePath = rec.filePath
                                        if (isCurrentLoaded && !isParsing) {
                                            onInstallClick()
                                        } else {
                                            onSelectRecentPackage(rec.filePath)
                                        }
                                    },
                                    onRemoveClick = {
                                        onRemoveRecentPackage(rec.filePath)
                                    },
                                    onResolveIconBytes = onResolveRecentIcon,
                                    onQuickLaunch = onQuickLaunch,
                                    onQuickClearData = onQuickClearData,
                                    onQuickUninstall = onQuickUninstall,
                                    signingContent = if (needsSigningSection) {
                                        {
                                            val rowPkgName = (if (isCurrentLoaded) currentPackage?.packageName else null)
                                                ?.takeIf { it.isNotBlank() } ?: rec.packageName
                                            CompactPackageSigningBar(
                                                currentPackageName = rowPkgName,
                                                draft = if (isCurrentLoaded) signingDraft else {
                                                    val saved = keystoreProfiles.firstOrNull { rowPkgName.isNotBlank() && it.packageName == rowPkgName }
                                                    if (saved != null) {
                                                        AabSigningDraft(
                                                            matchedProfileId = saved.id,
                                                            packageName = saved.packageName,
                                                            keystorePath = saved.keystorePath,
                                                            storePassword = saved.storePassword,
                                                            keyAlias = saved.keyAlias,
                                                            keyPassword = saved.keyPassword,
                                                            isAutoMatched = true
                                                        )
                                                    } else AabSigningDraft(packageName = rowPkgName)
                                                },
                                                keystoreProfiles = keystoreProfiles,
                                                isForUnsignedApk = !isAab && !isSigned,
                                                isBundletoolReady = toolsStatus.isBundletoolReady,
                                                isDownloadingBundletool = isDownloadingBundletool,
                                                bundletoolDownloadPercent = bundletoolDownloadPercent,
                                                onOpenSigningDialog = {
                                                    if (!isCurrentLoaded && File(rec.filePath).isFile) {
                                                        onPreviewRecentPackage(rec.filePath)
                                                    }
                                                    onOpenPackageSigningDialog(rowPkgName)
                                                },
                                                onDownloadBundletool = onDownloadBundletool,
                                                onOpenEnvironmentSettings = onOpenSettings
                                            )
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }

        InstallResultsCard(installResults = installResults)
    }

    if (showInstallOptionsDialog) {
        InstallOptionsDialog(
            options = options,
            onOptionsChange = onOptionsChange,
            onDismiss = { showInstallOptionsDialog = false }
        )
    }
}
