package com.yszln.android.androidkit

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yszln.android.androidkit.core.ui.AndroidKitTheme
import com.yszln.android.androidkit.core.ui.DesktopDialogs
import com.yszln.android.androidkit.core.ui.StatusBannerBar
import com.yszln.android.androidkit.core.ui.WindowDropExtractor
import com.yszln.android.androidkit.environment.model.EnvironmentSection
import com.yszln.android.androidkit.installer.model.PackageType
import com.yszln.android.androidkit.installer.ui.InstallerWorkspace
import com.yszln.android.androidkit.keystore.ui.KeystoreDatabaseDialog
import com.yszln.android.androidkit.keystore.ui.KeystoreProfileDialog
import com.yszln.android.androidkit.keystore.ui.PackageSigningDialog

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun InstallerWindowContent(coordinator: AppCoordinator, darkTheme: Boolean) {
    val appConfig by coordinator.configRepository.config.collectAsStateWithLifecycle()
    val deviceState by coordinator.devices.state.collectAsStateWithLifecycle()
    val installerState by coordinator.installer.state.collectAsStateWithLifecycle()
    val envState by coordinator.environment.state.collectAsStateWithLifecycle()
    val keystoreState by coordinator.keystore.state.collectAsStateWithLifecycle()
    val toolboxState by coordinator.toolbox.state.collectAsStateWithLifecycle()
    val banner by coordinator.notifications.banner.collectAsStateWithLifecycle()
    val selectedOnlineDevices = deviceState.devices.filter { it.isOnline && it.serial in deviceState.selectedSerials }
    var isDraggingFile by remember { mutableStateOf(false) }
    val dropTarget = rememberInstallerDropTarget(coordinator) { isDraggingFile = it }

    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(
            modifier = Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { true }, target = dropTarget),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(Modifier.fillMaxSize()) {
                StatusBannerBar(banner, coordinator.notifications::dismiss)
                InstallerWorkspace(
                    currentPackage = installerState.currentPackage,
                    isParsing = installerState.isParsing,
                    isDraggingFile = isDraggingFile,
                    recentPackages = appConfig.recentPackages,
                    selectedDevices = selectedOnlineDevices,
                    options = installerState.installOptions,
                    signingDraft = keystoreState.draft,
                    keystoreProfiles = appConfig.keystoreProfiles,
                    selectedKeystoreId = appConfig.selectedKeystoreId,
                    toolsStatus = envState.toolsStatus,
                    isDownloadingBundletool = envState.isDownloadingBundletool,
                    bundletoolDownloadPercent = envState.bundletoolPercent,
                    isInstalling = installerState.isInstalling,
                    installProgressText = installerState.installProgressText,
                    installResults = installerState.lastInstallResults,
                    packageIndex = toolboxState.packageIndex,
                    isLoadingPackageIndex = toolboxState.isLoadingPackageIndex,
                    onRefreshPackageIndex = { coordinator.toolbox.refreshPackageIndex(it) },
                    onPickPackageFile = {
                        DesktopDialogs.pickFile("选择 APK 或 AAB 安装包", listOf("apk", "aab"), "Android Package")?.let {
                            coordinator.installer.loadPackage(it, deviceState.devices)
                        }
                    },
                    onSelectRecentPackage = { coordinator.installer.loadPackage(it, deviceState.devices) },
                    onPreviewRecentPackage = { coordinator.installer.previewPackageFromHistory(it, deviceState.devices) },
                    onResolveRecentIcon = coordinator.installer::resolveRecentPackageIconBytes,
                    onRemoveRecentPackage = coordinator.installer::removeRecentPackage,
                    onClearRecentPackages = coordinator.installer::clearRecentPackages,
                    onOptionsChange = coordinator.installer::updateOptions,
                    onUpdateSigningDraft = coordinator.keystore::updateDraft,
                    onDropKeystoreFile = coordinator.keystore::applyDroppedKeystoreFile,
                    onDropPasswordFile = coordinator.keystore::applyDroppedPasswordFile,
                    onGenerateRandomKeystore = {
                        coordinator.keystore.generateAndBindRandomKeystore(
                            installerState.currentPackage?.packageName.orEmpty()
                        )
                    },
                    onRefreshSigningAliases = coordinator.keystore::refreshDraftAliasesManually,
                    onSaveSigningDraft = {
                        coordinator.keystore.saveDraftExplicitly(
                            installerState.currentPackage?.packageName.orEmpty()
                        )
                    },
                    onSelectKeystore = coordinator.keystore::selectProfile,
                    onOpenNewKeystore = {
                        coordinator.keystore.openDialog(
                            profile = null,
                            defaultPackageName = installerState.currentPackage?.packageName.orEmpty()
                        )
                    },
                    onEditKeystore = { profile -> coordinator.keystore.openDialog(profile) },
                    onDeleteKeystore = coordinator.keystore::deleteProfile,
                    onOpenPackageSigningDialog = { pkg ->
                        coordinator.keystore.openPackageSigningDialog(pkg)
                    },
                    onOpenManageKeystores = coordinator.keystore::openManageListDialog,
                    onDownloadBundletool = {
                        coordinator.environment.downloadBundletool { coordinator.installer.reloadCurrentIfPresent(deviceState.devices) }
                    },
                    onOpenSettings = { coordinator.environment.open(EnvironmentSection.OVERVIEW) },
                    onInstallClick = {
                        coordinator.installer.installCurrentPackage(
                            targets = selectedOnlineDevices,
                            keystoreProfile = coordinator.keystore.activeProfileOrNull(),
                            allDevices = deviceState.devices,
                            resolveKeystoreForAab = coordinator.keystore::resolveAndSaveProfileForInstall
                        )
                    },
                    onQuickLaunch = { coordinator.toolbox.launchOnSelected(it) },
                    onQuickUninstall = { pkg -> coordinator.toolbox.uninstallOnSelected(pkg, keepData = false) },
                    onQuickClearData = { coordinator.toolbox.clearDataOnSelected(it) }
                )
            }
        }

        if (keystoreState.showPackageSigningDialog) {
            val curPkg = installerState.currentPackage
            val isUnsignedApk = curPkg?.type == PackageType.APK && !curPkg.isSigned
            val canInstallNow = curPkg != null && selectedOnlineDevices.isNotEmpty() &&
                (isUnsignedApk || envState.toolsStatus.isBundletoolReady)
            PackageSigningDialog(
                currentPackageName = curPkg?.packageName.orEmpty(),
                isForUnsignedApk = isUnsignedApk,
                draft = keystoreState.draft,
                keystoreProfiles = appConfig.keystoreProfiles,
                hasSelectedOnlineDevices = selectedOnlineDevices.isNotEmpty(),
                canInstallAfterSave = canInstallNow,
                packageIndex = toolboxState.packageIndex,
                isLoadingPackageIndex = toolboxState.isLoadingPackageIndex,
                onRefreshPackageIndex = { coordinator.toolbox.refreshPackageIndex(it) },
                onUpdateDraft = coordinator.keystore::updateDraft,
                onDropKeystoreFile = coordinator.keystore::applyDroppedKeystoreFile,
                onDropPasswordFile = coordinator.keystore::applyDroppedPasswordFile,
                onGenerateRandomKeystore = {
                    coordinator.keystore.generateAndBindRandomKeystore(curPkg?.packageName.orEmpty())
                },
                onRefreshAliases = coordinator.keystore::refreshDraftAliasesManually,
                onSelectSavedProfile = coordinator.keystore::selectProfile,
                onOpenManageKeystores = {
                    coordinator.keystore.closePackageSigningDialog()
                    coordinator.keystore.openManageListDialog()
                },
                onSaveOnly = {
                    coordinator.keystore.saveDraftExplicitly(curPkg?.packageName.orEmpty())
                },
                onSaveAndInstall = {
                    coordinator.keystore.saveDraftExplicitly(curPkg?.packageName.orEmpty()) { saved ->
                        coordinator.installer.installCurrentPackage(
                            targets = selectedOnlineDevices,
                            keystoreProfile = saved,
                            allDevices = deviceState.devices
                        )
                    }
                },
                onDismiss = coordinator.keystore::closePackageSigningDialog
            )
        }

        if (keystoreState.showManageListDialog) {
            KeystoreDatabaseDialog(
                profiles = appConfig.keystoreProfiles,
                onAddNew = {
                    coordinator.keystore.openDialog(
                        profile = null,
                        defaultPackageName = installerState.currentPackage?.packageName.orEmpty()
                    )
                },
                onEdit = { profile -> coordinator.keystore.openDialog(profile) },
                onDelete = coordinator.keystore::deleteProfile,
                onDismiss = coordinator.keystore::closeManageListDialog
            )
        }

        if (keystoreState.showDialog) {
            KeystoreProfileDialog(
                initial = keystoreState.editingProfile,
                keystoreService = coordinator.keystore.keystoreService,
                keystoresDir = coordinator.keystore.keystoresDir,
                configuredJavaPath = coordinator.keystore.configuredJavaPath,
                packageIndex = toolboxState.packageIndex,
                isLoadingPackageIndex = toolboxState.isLoadingPackageIndex,
                hasOnlineDevice = selectedOnlineDevices.isNotEmpty(),
                onRefreshPackageIndex = { coordinator.toolbox.refreshPackageIndex(it) },
                onDismiss = coordinator.keystore::closeDialog,
                onSave = coordinator.keystore::saveProfile
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun rememberInstallerDropTarget(
    coordinator: AppCoordinator,
    onDraggingChanged: (Boolean) -> Unit = {}
): DragAndDropTarget {
    val updateDragging by rememberUpdatedState(onDraggingChanged)
    return remember(coordinator) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { updateDragging(true) }
            override fun onExited(event: DragAndDropEvent) { updateDragging(false) }
            override fun onEnded(event: DragAndDropEvent) { updateDragging(false) }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                updateDragging(false)
                val files = WindowDropExtractor.extractDroppedFiles(event)
                if (files.isNotEmpty()) {
                    coordinator.handleWindowDroppedFiles(files)
                    return true
                }
                return false
            }
        }
    }
}
