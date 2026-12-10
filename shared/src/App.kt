package com.yszln.android.androidkit

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yszln.android.androidkit.console.ui.CommandLogPanel
import com.yszln.android.androidkit.core.ui.AndroidKitTheme
import com.yszln.android.androidkit.core.ui.SettingsDialog
import com.yszln.android.androidkit.core.ui.StatusBannerBar
import com.yszln.android.androidkit.core.ui.WorkspaceNavRail
import com.yszln.android.androidkit.device.ui.DeviceSidebarPanel
import com.yszln.android.androidkit.device.ui.DeviceManagementOverview
import com.yszln.android.androidkit.emulator.ui.CreateAvdDialog
import com.yszln.android.androidkit.emulator.ui.EditAvdConfigDialog
import com.yszln.android.androidkit.environment.model.EnvironmentSection
import com.yszln.android.androidkit.environment.model.SdkPackageCategory
import com.yszln.android.androidkit.environment.ui.EnvironmentDialog
import com.yszln.android.androidkit.environment.ui.SetupWizardDialog
import com.yszln.android.androidkit.ios.ui.IosSetupDialog
import com.yszln.android.androidkit.ios.ui.IosWorkspace
import com.yszln.android.androidkit.update.ui.UpdateDialog
import com.yszln.android.androidkit.wireless.ui.ConnectDeviceDialog
import org.jetbrains.compose.reload.DevelopmentEntryPoint

@OptIn(ExperimentalComposeUiApi::class)
@Composable
@Preview
@DevelopmentEntryPoint
fun App(coordinator: AppCoordinator = viewModel { AppCoordinator() }) {
    var showUpdates by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val updateState by coordinator.updates.state.collectAsStateWithLifecycle()

    val windowDropTarget = rememberInstallerDropTarget(coordinator)

    val darkTheme by coordinator.darkTheme.collectAsStateWithLifecycle()
    val appConfig by coordinator.configRepository.config.collectAsStateWithLifecycle()
    val banner by coordinator.notifications.banner.collectAsStateWithLifecycle()
    val logs by coordinator.logBus.logs.collectAsStateWithLifecycle()

    val envState by coordinator.environment.state.collectAsStateWithLifecycle()
    val deviceState by coordinator.devices.state.collectAsStateWithLifecycle()
    val wirelessState by coordinator.wireless.state.collectAsStateWithLifecycle()
    val qrState by coordinator.wireless.qrState.collectAsStateWithLifecycle()
    val emulatorState by coordinator.emulator.state.collectAsStateWithLifecycle()
    val installerState by coordinator.installer.state.collectAsStateWithLifecycle()
    val mirrorState by coordinator.screenMirror.state.collectAsStateWithLifecycle()
    val recordState by coordinator.screenRecord.state.collectAsStateWithLifecycle()
    val mirrorFrame by coordinator.screenMirror.currentFrame.collectAsStateWithLifecycle()
    val openWindowSessions by coordinator.toolWindows.sessions.collectAsStateWithLifecycle()

    val activeDevice = deviceState.devices.firstOrNull { it.serial == deviceState.activeSingleSerial }
    val focusedOnlineDevices = listOfNotNull(activeDevice?.takeIf { it.isOnline })
    val iosState by coordinator.ios.state.collectAsStateWithLifecycle()
    val iosActive = resolveIosWorkspace(iosState, activeDevice)
    val openWindowKeys = remember(openWindowSessions) {
        openWindowSessions.mapTo(mutableSetOf()) { it.key }
    }

    AndroidKitTheme(darkTheme = darkTheme) {
        Surface(
            modifier = Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { true }, target = windowDropTarget),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                StatusBannerBar(banner = banner, onDismiss = coordinator.notifications::dismiss)

                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    DeviceSidebarPanel(
                        devices = deviceState.devices,
                        avdList = emulatorState.avdList,
                        selectedSerials = deviceState.selectedSerials,
                        activeSingleSerial = if (iosActive != null) null else deviceState.activeSingleSerial,
                        openWindowKeys = openWindowKeys,
                        installedVersions = installerState.installedVersionsBySerial,
                        isRefreshing = deviceState.isRefreshing,
                        switchingUsbSerial = wirelessState.switchingUsbSerial,
                        autoRefresh = appConfig.autoRefreshDevices,
                        onOpenConnectDialog = coordinator.wireless::openConnectDialog,
                        onOpenCreateAvdDialog = { coordinator.emulator.openCreateDialog { coordinator.environment.refreshToolsStatus() } },
                        onRefresh = { coordinator.refreshAllDevices(manual = true) },
                        onFocusDevice = coordinator::focusAndroidDevice,
                        onToggleSelectCheckbox = coordinator.devices::toggleCheckboxSelection,
                        onSelectAll = coordinator.devices::selectAllOnline,
                        onAutoRefreshChange = coordinator.devices::setAutoRefresh,
                        onOpenDeviceInstaller = coordinator::openDeviceInstaller,
                        onOpenDeviceToolWindow = coordinator::openDeviceToolWindow,
                        onScreenshotDevice = { dev -> coordinator.toolbox.captureScreenshotForDevices(listOf(dev)) },
                        onSwitchUsbToWireless = { dev -> coordinator.wireless.switchUsbToWireless(dev) },
                        onDisconnectWireless = coordinator.wireless::disconnectDevice,
                        onDisconnectAllWireless = coordinator.wireless::disconnectAll,
                        onStopEmulatorBySerial = coordinator.emulator::stopBySerial,
                        onEnableAdbRootDevice = coordinator::enableAdbRootForDevice,
                        onRebootDevice = { dev, mode -> coordinator.toolbox.rebootDevices(listOf(dev), mode) },
                        onLaunchAvd = coordinator.emulator::launchAvd,
                        onStopAvd = coordinator.emulator::stopAvd,
                        onEditAvdConfig = coordinator.emulator::openEditDialog,
                        onDeleteAvd = coordinator.emulator::deleteAvd,
                        onOpenAvdFolder = coordinator.emulator::openFolderInExplorer,
                        onOpenAvdInstaller = coordinator::openAvdInstaller,
                        onOpenAvdToolWindow = coordinator::openAvdToolWindow,
                        iosDevices = iosState.devices,
                        activeIosUdid = iosActive?.udid,
                        onFocusIosDevice = coordinator::focusIosDevice,
                        onIosOpenTool = coordinator::openIosToolWindow,
                        onIosAction = coordinator::runIosDeviceAction,
                        modifier = Modifier.width(340.dp)
                    )

                    VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

                    WorkspaceNavRail(
                        darkTheme = darkTheme,
                        onToggleTheme = coordinator::toggleDarkTheme,
                        onOpenEnvironment = { coordinator.environment.open(EnvironmentSection.OVERVIEW) },
                        onOpenIosEnvironment = coordinator.ios::openEnvDialog,
                        onOpenUpdates = {
                            showUpdates = true
                            coordinator.updates.check()
                        },
                        onOpenSettings = { showSettings = true }
                    )

                    VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (iosActive != null) {
                            IosWorkspace(
                                device = iosActive,
                                ios = coordinator.ios,
                                mirror = coordinator.iosMirror,
                                syslog = coordinator.iosSyslog,
                                files = coordinator.iosFiles,
                                tools = coordinator.iosTools,
                                onPickIpa = coordinator::pickAndInstallIpa,
                                onStartLog = coordinator::startIosLog
                            )
                        } else {
                            DeviceManagementOverview(
                                device = activeDevice,
                                mirrorState = mirrorState,
                                mirrorFrame = mirrorFrame,
                                mirror = coordinator.screenMirror,
                                recordState = recordState,
                                onToggleRecord = { activeDevice?.let(coordinator.screenRecord::toggle) },
                                onDeviceKey = coordinator::sendDeviceKey,
                                onOpenInstaller = coordinator::openInstallerWindow,
                                onOpenTool = coordinator::openActiveDeviceToolWindow,
                                onScreenshot = { coordinator.toolbox.captureScreenshotForDevices(focusedOnlineDevices) },
                                onRefresh = { coordinator.devices.refreshDevices(manual = true) },
                                onOpenConnectDialog = coordinator.wireless::openConnectDialog,
                                onOpenCreateAvdDialog = { coordinator.emulator.openCreateDialog { coordinator.environment.refreshToolsStatus() } }
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                CommandLogPanel(
                    logs = logs,
                    onClear = coordinator.logBus::clear,
                    modifier = Modifier.height(170.dp)
                )
            }

            if (iosState.showEnvDialog) {
                IosSetupDialog(
                    state = iosState,
                    onRecheck = coordinator.ios::checkEnvironment,
                    onInstallTools = coordinator.ios::installTools,
                    onDismiss = coordinator.ios::closeEnvDialog
                )
            }

            if (showUpdates) {
                UpdateDialog(
                    version = coordinator.updates.currentVersion,
                    canCheck = coordinator.updates.canCheck,
                    state = updateState,
                    onCheck = coordinator.updates::check,
                    onClose = { showUpdates = false }
                )
            }

            if (wirelessState.showConnectDialog) {
                ConnectDeviceDialog(
                    devices = deviceState.devices,
                    wirelessHistory = appConfig.wirelessHistory,
                    qrPairingState = qrState,
                    isBusyWireless = wirelessState.isBusy,
                    switchingUsbSerial = wirelessState.switchingUsbSerial,
                    onStartQrPairing = coordinator.wireless::startQrPairing,
                    onPairWithCode = coordinator.wireless::pairWithCode,
                    onConnectByIp = coordinator.wireless::connectByIp,
                    onSwitchUsbToWireless = coordinator.wireless::switchUsbToWireless,
                    onRemoveHistory = coordinator.wireless::removeHistory,
                    onDismiss = coordinator.wireless::closeConnectDialog
                )
            }

            if (emulatorState.showCreateDialog) {
                CreateAvdDialog(
                    sdkRootDir = envState.toolsStatus.sdkRootDir,
                    installedImages = emulatorState.installedImages,
                    isCreating = emulatorState.isCreating,
                    isDownloadingImage = emulatorState.isDownloadingImage,
                    downloadImageStatus = emulatorState.downloadImageStatus,
                    onRefreshImages = coordinator.emulator::refreshImages,
                    onDownloadSystemImage = coordinator.emulator::downloadImage,
                    googleImagesLocked = envState.googleImagesLocked,
                    onUnlockGoogleImages = { coordinator.environment.setGoogleImagesLocked(false) },
                    onOpenEnvironment = { section ->
                        coordinator.emulator.closeCreateDialog()
                        coordinator.environment.open(
                            section = section,
                            category = if (section == EnvironmentSection.SDK_PACKAGES) SdkPackageCategory.SYSTEM_IMAGE else null
                        )
                    },
                    onCreate = coordinator.emulator::createAvd,
                    onDismiss = coordinator.emulator::closeCreateDialog
                )
            }

            emulatorState.editingAvd?.let { editing ->
                EditAvdConfigDialog(
                    avd = editing,
                    onSave = coordinator.emulator::saveConfig,
                    onDismiss = coordinator.emulator::closeEditDialog
                )
            }

            if (showSettings) {
                SettingsDialog(
                    configRepository = coordinator.configRepository,
                    onClearCache = coordinator::clearCache,
                    onWipeAllData = coordinator::wipeAllData,
                    configuredSdkRoot = appConfig.sdkRootPath,
                    onDeleteSdk = { coordinator.environment.deleteConfiguredSdk() },
                    onDismiss = { showSettings = false }
                )
            }

            if (envState.showSetupWizard) {
                SetupWizardDialog(
                    state = envState,
                    defaultSdkPathHint = coordinator.environment.defaultRecommendedSdkPath,
                    onConfirmSdkPath = coordinator.environment::confirmWizardSdkPath,
                    onInstall = coordinator.environment::installWizardComponents,
                    sdkMirrorId = appConfig.sdkMirror,
                    onSdkMirrorChange = coordinator.environment::setSdkMirror,
                    githubMirrorId = appConfig.githubMirror,
                    onGithubMirrorChange = coordinator.environment::setGithubMirror,
                    onPickBundletool = coordinator.environment::setBundletoolPath,
                    onFinish = coordinator.environment::finishSetupWizard,
                    onOpenFullEnvironment = {
                        coordinator.environment.finishSetupWizard()
                        coordinator.environment.open()
                    }
                )
            }

            if (envState.visible) {
                EnvironmentDialog(
                    state = envState,
                    configuredSdkRootPath = appConfig.sdkRootPath,
                    configuredBundletoolPath = appConfig.bundletoolPath,
                    defaultSdkPathHint = coordinator.environment.defaultRecommendedSdkPath,
                    onSelectSection = coordinator.environment::selectSection,
                    onSavePaths = { sdk, bt -> coordinator.environment.savePaths(sdk, bt) },
                    onDownloadCmdlineTools = coordinator.environment::downloadCmdlineTools,
                    onInstallSdkPackages = coordinator.environment::installSdkPackages,
                    onInstallBasics = coordinator.environment::installBasics,
                    onRestartAdb = coordinator.environment::restartAdbServer,
                    onStopAdb = coordinator.environment::stopAdbServer,
                    onAcceptLicenses = coordinator.environment::acceptLicenses,
                    onReloadPackages = coordinator.environment::reloadPackages,
                    onSelectCategory = coordinator.environment::setCategory,
                    onQueryChange = coordinator.environment::setQuery,
                    onInstalledOnlyChange = coordinator.environment::setInstalledOnly,
                    onGoogleImagesLockedChange = coordinator.environment::setGoogleImagesLocked,
                    onImageFormFactorChange = coordinator.environment::setImageFormFactor,
                    onInstallPackage = coordinator.environment::installPackage,
                    onUninstallPackage = coordinator.environment::uninstallPackage,
                    onDownloadBundletool = {
                        coordinator.environment.downloadBundletool { coordinator.installer.reloadCurrentIfPresent(deviceState.devices) }
                    },
                    sdkMirrorId = appConfig.sdkMirror,
                    onSdkMirrorChange = coordinator.environment::setSdkMirror,
                    githubMirrorId = appConfig.githubMirror,
                    onGithubMirrorChange = coordinator.environment::setGithubMirror,
                    onDismiss = coordinator.environment::close
                )
            }
        }
    }
}
