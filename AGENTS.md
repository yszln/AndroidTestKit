# AndroidKit — Agent Guide (`AGENTS.md`)

AndroidKit（「安卓工具箱」）是基于 **Kotlin Multiplatform + Compose Multiplatform Desktop (JVM)** 构建的桌面端 Android 测试与研发效率工具，内置设备管理、APK/AAB 批量安装、真机实时镜像控制（`app_process` DEX 引擎）、独立多窗口 Logcat 日志、ADB Sync 文件管理、无线调试配对、AVD 模拟器管理与 SDK 环境配置。

---

## 1. Agent 极速执行准则（必读）

为保证任务响应速度、减少无效轮次，在此仓库执行任务时必须严格遵守以下规范：

1. **禁止盲目全盘扫描**：优先查阅本文档第 3 节的目录索引，直接精准读取目标文件，不要执行递归遍历全库文件的命令。
2. **强制并行调用工具**：
   - 同一轮次内将所有需要查看的文件合并为并行的 `read_file` 调用。
   - 修改多个文件时，在同一轮次内并行调用 `edit_file` / `write_file`，严禁逐个文件串行读写。
3. **一次性编译与测试验证（避免重复构建）**：
   - 本项目使用 **JetBrains Amper（Kotlin CLI `0.13.0`）** 构建，入口脚本为根目录 `.\kotlin.bat`（**无 Gradle / `gradlew`**）。
   - **Windows 缓存路径注意**：`kotlin.bat` 默认读写 `%LOCALAPPDATA%\JetBrains\Kotlin\`（含 `cli` 工具链与 `.m2.cache` 依赖缓存），在受限沙盒内执行必然因无法访问 `%LOCALAPPDATA%` 报错退出。完成**全部**代码编辑后，仅在收尾阶段集中执行一次编译/测试验证，切勿每改一个文件就跑一次构建。
   - 常用命令：
     - 编译并运行全量单元测试（同时编译 `shared` 与 `desktopApp`，测试耗时约 1.5s）：`.\kotlin.bat test`
     - 仅编译检查：`.\kotlin.bat build`
     - 仅当修改了 `mirror-agent/src/.../MirrorAgent.java` 时才需重编 DEX 组件：`powershell -ExecutionPolicy Bypass -File .\mirror-agent\build-agent.ps1`（依赖 `ANDROID_HOME` 下的 `platforms/android-*/android.jar` 与 `build-tools/*/d8.bat`）。

---

## 2. 模块结构与关键架构约束

仓库声明于 `project.yaml`，共两个模块，依赖版本统一管理在 `libs.versions.toml`：

| 模块 | 类型 | 配置文件 | 职责说明 |
| :--- | :--- | :--- | :--- |
| `desktopApp` | `jvm/app` | `desktopApp/module.yaml` | 桌面应用入口（`com.yszln.android.androidkit.MainKt`），管理主窗口与动态子窗口宿主 |
| `shared` | `kmp/lib` (`jvm`) | `shared/module.yaml` | 全部核心业务模型、ADB 协议/服务、状态控制器（Controller）、Compose UI 与单元测试 |
| `mirror-agent` | Android DEX 源码 | `mirror-agent/build-agent.ps1` | 手机端 `app_process` 投屏与触控注入引擎源码，产物内置于 `shared/resources/mirror/akit-mirror-agent.jar` |

### 关键技术约束（防踩坑）

- **模块可见性与依赖**：
  - `AppCoordinator` 继承自 `androidx.lifecycle.ViewModel`，而 `shared/module.yaml` 中的依赖默认不透传给上游模块，因此 `desktopApp/module.yaml` 中必须保留 `- $libs.androidx.lifecycle.viewmodel.compose`。
  - Skia 原生运行时（`$compose.desktop.currentOs`）同时存在于 `desktopApp/module.yaml`（正式运行）和 `shared/module.yaml` 的 `test-dependencies`（供 `shared` 单元测试使用 `SkiaImage.makeFromEncoded` 解码图像）。
- **Compose Desktop `application` 作用域限制**：
  - 在 `desktopApp/src/main.kt` 的 `application { ... }` 顶层（即 `Window { ... }` 外部）**不存在** `LocalLifecycleOwner` 与 `LocalViewModelStoreOwner`。
  - 在 `Window` 外部必须使用 `remember { AppCoordinator() }` 与 `collectAsState()`；`collectAsStateWithLifecycle()` 和 `viewModel()` 只能在 `Window { ... }` 内部调用。
- **主窗口与独立子窗口规范**：
  - **主窗口布局**：移除顶部横栏与左侧 Logo；采用「左侧 `DeviceSidebarPanel` + 中间竖向导航栏 `WorkspaceNavRail`（整合 `INSTALLER` 应用安装、`QA_TOOLBOX` 快捷管控、主题切换与环境SDK）+ 右侧内嵌工作台」三栏结构，底部固定常驻 `CommandLogPanel`（跟随主题配色，无隐藏/收起按钮）。
  - **设备管理页内嵌真机镜像**：右侧工作台 `DeviceManagementOverview` 的屏幕外框（`DeviceScreenPanel`）由 `AppCoordinator.screenMirror`（`DeviceMirrorController`）驱动，随当前选中的在线设备自动串流（默认 540P），**默认仅查看**，需点击外框右侧「开启控制」后才下发触控/滚轮/键盘/硬件按键；切换设备后重置为仅查看。主窗口已不再提供独立的「真机控制」入口（`DeviceToolType.MIRROR` 与 `MirrorWindowSession` 仅作为底层能力保留）。
  - **设备级独立窗口（`DeviceToolType`）**：`LOGCAT`（Logcat 日志）、`FILES`（文件管理）等通过 `ToolWindowController` 打开独立 `Window`，由设备管理页按钮或左侧设备卡片右键菜单触发。
  - **多窗口唯一性与标题规范**：按 `(deviceSerial, toolType)` 唯一管理——允许同设备不同功能、或不同设备同功能同时并存打开；同一设备的同一功能重复点击时不新建窗口，而是递增 `focusRequestToken` 将已有窗口恢复并置顶聚焦；系统窗口标题必须将设备信息前置强调（如 `【Xiaomi 14 Pro (R58M4123ABC)】真机控制`，离线时追加 `· 离线`），子窗口内部不再重复渲染设备标题栏。

---

## 3. 源码目录全景索引

基准包名：`com.yszln.android.androidkit`（源码位于 `shared/src/`，目录层级省略包名前缀）

### 入口与全局协调
- `desktopApp/src/main.kt` — 应用启动入口、主窗口与 `MIRROR` / `LOGCAT` / `FILES` 动态多窗口生命周期、窗口阶梯偏移及置顶聚焦。
- `shared/src/App.kt` — 主窗口 UI 框架（`TopWorkspaceBar` + 左侧 `DeviceSidebarPanel` + 右侧内嵌工作台 + 底部 `CommandLogPanel` + 全局弹窗）。
- `shared/src/AppCoordinator.kt` — 全局状态协调器，组装所有 Service 与 Controller。

### 核心基础 (`shared/src/core/`)
- `model/AppConfig.kt` — 本地持久化配置模型（SDK 路径、签名配置、无线历史、最近安装包等）。
- `model/WorkspaceModels.kt` — `WorkspaceTab`、`DeviceToolType`、`DeviceToolWindowKey`、`DeviceToolWindowTitleFormatter`。
- `service/ToolWindowController.kt` — 独立子窗口会话管理（`MirrorWindowSession` / `LogcatWindowSession` / `FileExplorerWindowSession`）、防重聚焦与资源销毁。
- `service/ConfigRepository.kt` — JSON 配置文件读写（`~/.androidkit/config.json`）。
- `service/ProcessExecutor.kt`, `JvmProcessExecutor.kt` — 外部进程（`adb`/`sdkmanager`/`java`）异步执行抽象，便于单元测试 Mock。
- `service/NotificationCenter.kt` — 窗口级顶部横幅通知状态流。
- `ui/TopWorkspaceBar.kt`, `DeviceToolWindowContent.kt`, `DesktopDialogs.kt`, `WindowDropExtractor.kt`, `StatusBannerBar.kt`, `Theme.kt`。

### 设备与模拟器 (`shared/src/device/`, `shared/src/emulator/`, `shared/src/wireless/`)
- `device/`：`AdbDevice.kt`（连接类型与显示名推断）、`AdbDeviceService.kt`、`AdbOutputParser.kt`、`DeviceController.kt`、`DeviceSidebarPanel.kt`、`ConnectedDeviceCard.kt`、`ConnectedDeviceContextMenu.kt`。
- `emulator/`：`AvdLifecycleService.kt`、`AvdIniCodec.kt`、`SystemImageScanner.kt`、`EmulatorController.kt`、`AvdItemCard.kt`、`AvdContextMenu.kt`、`CreateAvdDialog.kt`、`EditAvdConfigDialog.kt`。
- `wireless/`：`AdbWirelessService.kt`、`WirelessQrPairingService.kt`（mDNS TLS 配对）、`QrCodeGenerator.kt`、`WirelessController.kt`、`ConnectDeviceDialog.kt`。

### 真机镜像控制 (`shared/src/mirror/` & `mirror-agent/`)
- `mirror-agent/src/com/yszln/android/androidkit/agent/MirrorAgent.java` — 运行于手机 `shell` (UID 2000) 的常驻代理：`DisplayManager.createVirtualDisplay` / `SurfaceControl` + `ImageReader` 帧采集（含 `screencap` 兜底）、`InputManagerGlobal` 触控/滚轮/按键注入、`IClipboard` 剪贴板读写、`IStatusBarService` 通知栏控制、熄屏控制及 MIUI/vivo/OPPO 模拟点击权限拦截检测。
- `mirror/service/MirrorProtocol.kt` — `AKM1` 魔数握手与全双工二进制帧/指令协议编解码。
- `mirror/service/DeviceMirrorService.kt` — 自动推送 `akit-mirror-agent.jar`、拉起 `app_process`、直连 ADB `localabstract` Socket、Skia 零拷贝解码图像与退出时屏幕电源恢复。
- `mirror/service/MirrorKeyMapper.kt` — 桌面键盘按键、快捷键（`Ctrl+C/V/X/A/Z`）及中英文字符映射。
- `mirror/service/DeviceMirrorController.kt` — 镜像窗口状态流、画质切换（540P–1440P）、无损截图、拖拽 APK 直装或文件推送。
- `mirror/ui/DeviceMirrorWorkspace.kt`, `DeviceMirrorToolbar.kt` — 对齐 Android Studio Running Devices 的单行极简工具栏与触控/滚轮/键盘画布。

### Logcat 日志与 ADB 文件管理 (`shared/src/logcat/`, `shared/src/filemanager/`)
- `logcat/`：`LogcatService.kt`（独立 `adb logcat -v threadtime` 流与包名 PID 轮询）、`LogcatLineParser.kt`、`LogcatController.kt`、`LogcatWorkspace.kt`、`LogcatFilterHeader.kt`、`LogcatEntryRow.kt`。
- `filemanager/`：`AdbSyncProtocol.kt`、`AdbSyncClient.kt`（原生 TCP `127.0.0.1:5037` ADB Sync 二进制协议直连）、`RemotePathParser.kt`、`DeviceFileService.kt`（含 Debug 应用 `/data/data/<pkg>` 免 Root `run-as` 读写）、`FileExplorerController.kt`、`FileExplorerWorkspace.kt`、`FileExplorerToolbar.kt`。

### iOS 设备 (``shared/src/ios/`` + ``shared/resources/ios/``)
- 与 Android 并行的一套能力（不进入 ``DeviceController`` / ``AdbDevice``），右侧工作台 ``IosWorkspace`` 分「概览 / 屏幕 / 应用 / 文件 / 系统日志 / 工具」六页：
  - 概览：设备信息、安装 IPA、截图、重启/关机；应用：列表、启动、强停、卸载；系统日志：``syslog live``。
  - 屏幕：截图流（DVT 截图，或 WDA 截图兜底，约 4~8 帧/秒）+ 录屏（合成 MP4）+ 截图保存；点按/滑动/滚轮/硬件键/输入文字依赖设备上运行的 WebDriverAgent（iOS 无官方触控注入通道），可在界面安装 WDA IPA 并启动。
  - 文件：相册与媒体（AFC）、崩溃日志、应用沙盒 / Documents（house_arrest）；上传、下载、新建、重命名、删除、文本预览。
  - 工具：进程列表与结束、电池、重命名、休眠、允许无线连接（Wi-Fi 同步）、开发者模式/开发者镜像、定位模拟、pcap 抓包。
- 底层通过嵌入式 Python + ``pymobiledevice3``（一键安装到 ``~/.androidkit/tools/ios``，不依赖本机 Python），支持 iOS 17+；Windows 驱动（usbmuxd，端口 27015）由 iTunes 或「Apple 设备」应用提供，仅检测与引导。**get-pip 必须用 bootstrap.pypa.io（阿里云镜像的 get-pip.py 是 pip 20.3 旧版，Python 3.12 下失败）。**
- 内置 Python 脚本（``shared/resources/ios/``，运行时释放到 ``tools/ios/scripts``，内容变化自动覆盖）：``ios_bridge.py`` 常驻屏幕桥（stdout 二进制协议 ``[类型][长度][负载]``，``F``=JPEG 帧、``E``=JSON 事件；stdin 为 JSON 行指令；支持 ``--fake`` 合成画面便于测试）；``ios_tools.py`` 一次性工具（``devices`` / ``fs`` / 常驻的 ``location``、``pcap``，stdin 收到 ``quit`` 即结束）。
- ``service/``：``IosToolLocator``、``IosDriverChecker``、``IosEnvironmentService``、``IosOutputParser``、``IosDeviceService``、``IosController``（设备轮询、缓存、焦点）、``IosSyslogController``、``IosMirrorController`` + ``IosBridgeProtocol``、``IosFileController``、``IosToolsController``、``IosProcessLauncher``（可注入的常驻进程抽象）。
- ``ui/``：``IosDeviceCard``、``IosWorkspace``、``IosScreenTab``、``IosFilesTab``、``IosToolsTab``、``IosSetupDialog``（导航栏「iOS环境」入口，位于「安卓环境」下方）。
- 工作台切换：``AppCoordinator.focusAndroidDevice`` / ``focusIosDevice``；iOS 工作台展示时 Android 镜像流自动暂停；切换 iOS 设备时统一停止镜像/日志并重置文件与工具状态。
### 应用安装、签名、快捷管控与环境 (`installer/`, `keystore/`, `toolbox/`, `environment/`, `console/`)
- `installer/`：`PackageParserService.kt`、`ApkBatchInstaller.kt`、`AabBatchInstaller.kt`、`InstallErrorDiagnoser.kt`、`InstallerController.kt`、`InstallerWorkspace.kt`。
- `keystore/`：`KeystoreService.kt`、`KeystoreController.kt`、`KeystoreProfileDialog.kt`。
- `toolbox/`：`AppControlService.kt`、`ToolboxController.kt`、`QaToolboxWorkspace.kt`、`ScreenRecordService.kt`（`adb shell screenrecord` 录屏，停止时 `pkill -2` 封装后 `adb pull` 并清理手机临时文件，单次上限 180 秒）、`ScreenRecordController.kt`（单设备录制状态与计时）。
- `environment/`：`SdkToolLocator.kt`、`AdbEnvironmentService.kt`、`SdkManagerService.kt`、`CmdlineToolsInstaller.kt`、`BundletoolDownloader.kt`、`EnvironmentController.kt`、`EnvironmentDialog.kt`。
- `console/`：`LogBus.kt`、`CommandLogPanel.kt`。

### 单元测试 (`shared/test@jvm/`)
- `AndroidKitCoreTest.kt` — 设备解析、无线二维码、签名校验、安装参数与错误诊断测试。
- `AvdManagerServiceTest.kt` — 系统镜像扫描与 AVD 全生命周期测试。
- `DeviceMirrorServiceTest.kt` — 内置 DEX 资源校验、按键映射、真实 TCP Socket 投屏与控制双向协议及多窗口防重测试。
- `LogcatAndFileServiceTest.kt` — Logcat 解析过滤、`ls -la` 解析、ADB Sync Socket 上传下载及多窗口状态测试。
- `ScreenRecordTest.kt` — 录屏启动、停止信号、拉取与清理流程测试。
- `SdkPackageListParserTest.kt` — SDK 环境定位与 `sdkmanager` 包列表解析测试。
- `IosSupportTest.kt` — iOS 输出解析、环境脚本补丁、设备服务命令、控制器缓存与日志批处理测试（无需真机）。

---

## 4. 代码风格与扩展约定

1. **Controller / Service 分层**：新增功能遵循 `model/` + `service/XxxService.kt`（纯逻辑与协议，依赖 `ProcessExecutor` 或 Socket）+ `service/XxxController.kt`（接收外部 `CoroutineScope`，暴露不可变 `StateFlow<XxxUiState>`）+ `ui/XxxWorkspace.kt`（无状态或轻量 UI 状态 `@Composable`）。
2. **可测试性**：任何涉及外部进程或 ADB Socket 的新能力，均通过注入 `ProcessExecutor` 或可覆写的 `serverHostOverride` / `serverPortOverride` 编写确定性单元测试，不依赖真机在线即可跑通 `.\kotlin.bat test`。
3. **交互文案**：所有面向用户的 UI 文本、横幅提示与错误诊断均使用简洁直观的中文。
