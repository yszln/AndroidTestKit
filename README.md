# AndroidTestKit - 面向测试人员的 ADB 设备管理与 APK/AAB 安装工具

基于 **Kotlin Multiplatform + Compose Multiplatform (Desktop JVM)** 构建的桌面端测试工作台，专为客户端测试同学日常多机管理、无线调试连接以及 `.apk` / `.aab` 快速安装验证设计。

## 核心功能

### 1. 统一设备管理中心（有线 + 无线 + Android 模拟器）
- **左侧一体化设备中心**：顶部切换 **「已连设备」** 与 **「模拟器」** 视图，并排提供 `连接设备 / 新建模拟器` 与 `刷新` 操作，所有设备强关联操作（安装、Logcat 日志、ADB 文件管理、快捷管控、截图、转无线/断开、重启）均挂载在设备的 **鼠标右键菜单** 中。
- **Android 模拟器 (AVD) 全生命周期管理**：
  - 自动扫描本机 Android SDK 已装系统镜像与现有模拟器，自动关联运行中 `emulator-XXXX` 状态。
  - 支持 **新建模拟器**（选择系统镜像、主流机型分辨率预设、内存/存储分配，缺失镜像支持直接调用 `sdkmanager` 下载）、**打开模拟器**（快速启动 / 冷启动 `-no-snapshot-load` / 重置出厂数据启动 `-wipe-data`）、**一键关闭模拟器** (`adb emu kill`)、**修改硬件配置**（内存、存储、分辨率/DPI）及 **删除模拟器**。
- **全场景无线连接支持**：
  - **Android 11+ 二维码扫码配对**：内置标准无线调试二维码生成与局域网多网卡 `JmDNS` + `adb mdns` 双引擎自动发现、自动配对并自动连接。
  - **Android 11+ 配对码配对**：支持输入手机无线调试弹窗中的 `IP:配对端口` 与 6 位配对码完成配对连接。
  - **USB 一键转无线 (`tcpip 5555`)**：插线状态下自动探测手机 Wi-Fi IP，一键开启端口并建立无线连接，随后即可拔掉数据线。
  - **IP:端口直连与历史记录重连**：自动保存常用无线测试机地址，支持一键重连或批量断开。

### 2. APK 与 AAB 安装工具
- **全局拖拽加载**：支持将 `.apk` 或 `.aab` 文件直接拖拽至窗口任意位置解析，保留最近使用安装包列表。
- **安装包预检与架构校验**：安装前自动提取图标、应用名、包名、版本名/版本号、Min/Target SDK 及 Native ABI，并与所选设备的 CPU 架构比对提示，同时展示目标设备当前已安装版本。
- **AAB 自定义 Keystore 签名安装**：
  - 严格采用自定义 Keystore (`.jks` / `.keystore` / `.p12`) 签名安装，支持本地保存多套签名配置方案。
  - 内置 **自动读取密钥别名 (Key Alias)** 与保存前私钥密码校验，避免因别名或密码填错导致构建失败。
  - 支持 **按设备配置构建下发**、**Universal 通用全量包** 与 **`--local-testing` 本地测试模式**，并支持一键下载官方 `bundletool.jar`。
- **多设备并发批量安装与智能容错**：
  - 支持勾选多台设备同步并发安装，内置 `-r`（覆盖保留数据）、`-d`（允许降级）、`-g`（自动授予全部运行时权限）、`-t`（允许 testOnly 包）、签名/降级冲突自动卸载重装、安装后自动拉起应用等开关。
  - 自动将常见 ADB 安装报错码翻译为清晰的中文排查提示。

### 3. Android Logcat 实时日志查看器
- **实时流式采集与控制**：支持按设备实时查看 `logcat -v threadtime` 日志，提供启动、暂停/继续、清屏、**清空手机系统日志缓冲 (`adb logcat -c`)**、自动跟随滚动及一键导出 `.log` 文件。
- **面向测试的精准过滤**：支持按日志级别 (`V/D/I/W/E/F`)、**被测应用包名（自动关联运行进程 PID）**、Tag（支持点击任意日志 Tag 快速筛选）、关键字检索，以及 **一键「仅看 Crash / ANR」** 开关。

### 4. 设备文件管理（纯 ADB Sync 协议直连，非普通 USB MTP）
- **原生 ADB Sync 二进制协议**：直连本机 ADB Server (`127.0.0.1:5037`) 使用 `sync:` 协议 (`LIST` / `STAT` / `SEND` / `RECV`) 读写设备文件，**完全不依赖系统 USB MTP 传输文件模式**，在手机「仅充电」有线模式与无线 Wi-Fi ADB 下均通用。
- **完整系统目录树与应用私有沙盒 (`run-as`)**：默认展示完整 Android 根目录 (`/`)，内置 `/data/data` 已装三方应用包自动枚举及 **`adb shell run-as <包名>` 免 Root 读写 Debug 应用私有沙盒目录**（`shared_prefs`、`databases`、`files`、`cache`），并支持测试固件一键 **`ADB Root`** 提权。
- **实时流式上传下载与在线预览**：支持多选文件/递归目录上传（支持直接拖入窗口推送）与下载并实时展示字节传输进度，支持 `.log` / `.txt` / `.json` / `.xml` 等文本文件在线弹窗预览。

### 5. 测试快捷工具箱与实时命令日志
- **被测包快捷操作**：一键启动应用、强行停止 (`force-stop`)、清空应用数据与缓存 (`pm clear`)、打开手机端系统应用详情页、保留数据卸载 / 彻底卸载。
- **设备常用工具**：一键屏幕截图（自动保存至桌面 `AndroidKit-Screenshots` 并打开目录）、重启设备、一键重启本机 ADB 服务。
- **实时脱敏命令日志**：底部日志面板实时展示所有执行的命令与返回结果（自动脱敏签名密码），支持一键复制排查。

## 构建与运行

在 Windows 上将 `JAVA_HOME` 指向 JDK 25，在项目根目录运行 `.\build-local.bat`。脚本会编译项目、运行单元测试并生成 Windows 安装包和便携版。首次执行需要联网下载 Kotlin 工具链、依赖和 WiX。测试报告位于 `build/reports/`，Windows 产物位于 `build/distributions/windows/`。

- `AndroidKit-0.1.0-windows-setup.exe` 用于安装应用并添加开始菜单入口。
- `AndroidKit-0.1.0-windows-portable.zip` 解压后运行 `AndroidKit\AndroidKit.exe`。请保留同目录下的 `app` 和 `runtime` 文件夹。

两种产物均自带 Java 运行时。GitHub Actions 使用同一脚本，可从运行详情下载 `AndroidKit-windows` 构建产物。

也可以单独执行以下命令。

```powershell
# 编译项目
.\kotlin.bat build

# 运行桌面客户端
.\kotlin.bat run -m desktopApp

# 运行单元测试
.\kotlin.bat test
```

## 发布与版本更新

将 `v主版本.次版本.修订号` 格式的标签推送到 GitHub，例如 `v0.2.0`。GitHub Actions 会使用标签版本完成构建和测试，并创建同名 Release，上传 EXE 安装包和便携 ZIP。

应用的「版本更新」会检查同一公开仓库的最新正式 Release。发现新版本时，可以通过浏览器下载安装包或便携版，再手动安装或解压。

本地构建默认使用仓库 `yszln/AndroidTestKit`（https://github.com/yszln/AndroidTestKit），也可通过环境变量 `ANDROIDKIT_GITHUB_REPOSITORY` 覆盖为其它公开的 GitHub 仓库（格式为 `owner/repository`），通过 `ANDROIDKIT_VERSION` 指定包版本。直接从源码运行时显示为开发构建。

### 体积与内存优化

`packaging/windows.ps1` 针对体积和内存做了以下处理（同一套产物，安装包与便携版均生效）：

- 运行时只包含必需的 JDK 模块（不再使用 `java.se`），并用 jlink 去除调试信息、头文件与手册后以 zip-9 压缩。
- 暂存 classpath 时只保留 Windows x64 需要的内容：丢弃其它系统的 skiko 原生库，sqlite-jdbc 与 JNA 只留 Windows 原生库，Fluent 图标库只保留代码中实际 import 的图标（约 5800 个类裁剪到约 100 个）。
- 默认 JVM 参数偏向低内存：串行 GC、堆 32 MB 起步 / 768 MB 上限、更积极的堆回收、64 MB 代码缓存、紧凑对象头、仅用 C1 编译器。

实测（JDK 25，应用启动后空闲）：应用目录约 198 MB → 97 MB，便携 ZIP 约 138 MB → 78 MB，内存（工作集）约 460 MB → 360 MB。
