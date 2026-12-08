package com.yszln.android.androidkit.environment.service

import com.yszln.android.androidkit.environment.model.SdkPackage

/** 解析 `sdkmanager --list` 输出：已安装包 + 可用包（去重合并）。 */
object SdkPackageListParser {

    fun parse(output: String): List<SdkPackage> {
        var section = ""
        val installed = linkedMapOf<String, SdkPackage>()
        val available = linkedMapOf<String, SdkPackage>()

        for (raw in output.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("Installed packages", true) -> section = "installed"
                line.startsWith("Available Packages", true) -> section = "available"
                line.startsWith("Available Updates", true) -> section = "updates"
                line.isEmpty() || line.startsWith("Path") || line.startsWith("---") -> Unit
                '|' in line && (section == "installed" || section == "available") -> {
                    val cols = line.split('|').map { it.trim() }
                    if (cols.size < 3 || cols[0].isEmpty()) continue
                    val pkg = SdkPackage(cols[0], cols[1], cols[2], isInstalled = section == "installed")
                    if (section == "installed") installed[pkg.id] = pkg else available[pkg.id] = pkg
                }
            }
        }

        val merged = installed.values + available.values.filter { it.id !in installed }
        return merged.sortedWith(
            compareBy<SdkPackage> { it.category.ordinal }
                .thenByDescending { it.apiLevel ?: 0 }
                .thenBy { it.id }
        )
    }
}
