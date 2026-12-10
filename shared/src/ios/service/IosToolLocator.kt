package com.yszln.android.androidkit.ios.service

import java.io.File

/**
 * 定位 iOS 命令行工具：应用自带一份嵌入式 Python，并在其中安装 `pymobiledevice3`，
 * 全部放在 `~/.androidkit/tools/ios`，不依赖也不污染用户本机的 Python。
 */
class IosToolLocator(
    val iosDir: File,
    private val resourceLoader: (String) -> ByteArray? = { path ->
        IosToolLocator::class.java.classLoader?.getResourceAsStream(path)?.use { it.readBytes() }
    }
) {
    val pythonDir: File get() = File(iosDir, "python")
    val pythonExe: File get() = File(pythonDir, "python.exe")
    val scriptsDir: File get() = File(iosDir, "scripts")
    private val sitePackages: File get() = File(pythonDir, "Lib/site-packages")

    fun isPythonReady(): Boolean = pythonExe.isFile

    fun isPipReady(): Boolean = File(sitePackages, "pip").isDirectory

    fun isPackageReady(): Boolean = File(sitePackages, "pymobiledevice3/__init__.py").isFile

    fun isReady(): Boolean = isPythonReady() && isPackageReady()

    /** `-X utf8` 保证 Python 在 Windows 管道下以 UTF-8 输出（设备名、应用名含中文）；`-u` 关闭输出缓冲，日志才能实时到达。 */
    fun pythonCommand(vararg args: String): List<String> =
        listOf(pythonExe.absolutePath, "-X", "utf8", "-u") + args

    fun cliCommand(vararg args: String): List<String> =
        pythonCommand("-m", "pymobiledevice3", "--no-color", *args)

    /** 把内置脚本释放到磁盘（内容有变化才覆盖），返回脚本文件。 */
    fun script(name: String): File {
        val target = File(scriptsDir, name)
        val bytes = resourceLoader("ios/$name") ?: error("缺少内置脚本资源: ios/$name")
        if (!target.isFile || !target.readBytes().contentEquals(bytes)) {
            scriptsDir.mkdirs()
            target.writeBytes(bytes)
        }
        return target
    }

    /** 一次性工具脚本命令：`python ios_tools.py <args>`。 */
    fun toolsCommand(vararg args: String): List<String> =
        pythonCommand(script(TOOLS_SCRIPT).absolutePath, *args)

    /** 常驻屏幕桥命令：`python ios_bridge.py <args>`。 */
    fun bridgeCommand(vararg args: String): List<String> =
        pythonCommand(script(BRIDGE_SCRIPT).absolutePath, *args)

    companion object {
        const val TOOLS_SCRIPT = "ios_tools.py"
        const val BRIDGE_SCRIPT = "ios_bridge.py"
    }
}
