package com.yszln.android.androidkit.core.service

import com.yszln.android.androidkit.core.model.PackageIndexEntry
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 采集设备已安装应用与实时运行进程，构建「运行中 App 排在前面、最多显示 20 个」的包名索引服务。
 */
class PackageIndexService(
    private val toolLocator: SdkToolLocator,
    private val executor: ProcessExecutor
) {
    suspend fun loadPackageIndex(serial: String): Result<List<PackageIndexEntry>> = runCatching {
        val cleanSerial = serial.trim()
        require(cleanSerial.isNotEmpty()) { "设备序列号不能为空" }
        val adb = toolLocator.resolveAdbExecutable()
            ?: error("未检测到 adb，请在「环境设置」中配置 Android SDK 根目录")

        val res = executor.execute(
            command = listOf(adb, "-s", cleanSerial, "shell", SNAPSHOT_SHELL_COMMAND),
            timeoutMs = 10_000L
        )
        if (!res.isSuccess && res.stdout.isBlank()) {
            error("读取设备应用索引失败: ${res.stderr.ifBlank { "未知错误" }}")
        }
        parsePackageIndexSnapshot(res.stdout)
    }

    suspend fun loadPackageIndexForDevices(serials: List<String>): Result<List<PackageIndexEntry>> = runCatching {
        val uniqueSerials = serials.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (uniqueSerials.isEmpty()) return@runCatching emptyList()
        if (uniqueSerials.size == 1) {
            return loadPackageIndex(uniqueSerials.first())
        }

        val perDevice = coroutineScope {
            uniqueSerials.map { serial ->
                async { loadPackageIndex(serial).getOrNull() }
            }.awaitAll().filterNotNull()
        }
        mergeDeviceIndices(perDevice)
    }

    companion object {
        const val MAX_DISPLAY_COUNT: Int = 20

        private const val MARKER_TOP = "__AKIT_TOP__"
        private const val MARKER_PROC = "__AKIT_PROC__"
        private const val MARKER_3P = "__AKIT_3P__"

        internal const val SNAPSHOT_SHELL_COMMAND: String =
            "echo '$MARKER_TOP'; " +
                "dumpsys window displays 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -n 8; " +
                "echo '$MARKER_PROC'; " +
                "out=\$(ps -A 2>/dev/null); [ \$(printf '%s\\n' \"\$out\" | wc -l) -gt 2 ] && printf '%s\\n' \"\$out\" || ps 2>/dev/null; " +
                "echo '$MARKER_3P'; " +
                "pm list packages -3 2>/dev/null"

        private val PACKAGE_NAME_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$""")
        private val COMPONENT_PKG_REGEX = Regex("""([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/""")
        private val WHITESPACE_REGEX = Regex("""\s+""")

        /**
         * 解析单次 `adb shell` 快照输出，仅保留三方应用（过滤系统应用），合并运行态信息并预排序。
         */
        fun parsePackageIndexSnapshot(rawOutput: String): List<PackageIndexEntry> {
            var currentSection = ""
            val topLines = ArrayList<String>()
            val procLines = ArrayList<String>()
            val thirdPartyPackages = HashSet<String>()

            for (rawLine in rawOutput.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                when (line) {
                    MARKER_TOP -> {
                        currentSection = MARKER_TOP
                        continue
                    }
                    MARKER_PROC -> {
                        currentSection = MARKER_PROC
                        continue
                    }
                    MARKER_3P -> {
                        currentSection = MARKER_3P
                        continue
                    }
                }

                when (currentSection) {
                    MARKER_TOP -> topLines.add(line)
                    MARKER_PROC -> procLines.add(line)
                    MARKER_3P -> extractPackageFromPmLine(line)?.let {
                        thirdPartyPackages.add(it)
                    }
                }
            }

            if (thirdPartyPackages.isEmpty()) return emptyList()

            val foregroundPackages = HashSet<String>()
            for (line in topLines) {
                for (match in COMPONENT_PKG_REGEX.findAll(line)) {
                    val pkg = match.groupValues[1]
                    if (pkg in thirdPartyPackages) {
                        foregroundPackages.add(pkg)
                    }
                }
            }

            val runningPackages = HashSet<String>(foregroundPackages)
            for (line in procLines) {
                if (line.startsWith("USER ") || line.startsWith("PID ") || line == "NAME" || line == "ARGS") continue
                val tokens = line.split(WHITESPACE_REGEX)
                if (tokens.isEmpty()) continue
                // `ps -A` 与经典 `ps` 的进程名均位于末列（偶有参数时回退扫描含 `.` 的词元）
                val candidates = listOf(tokens.last()) +
                    if (tokens.size > 1) tokens.asReversed().drop(1).filter { '.' in it } else emptyList()

                for (rawToken in candidates) {
                    val baseName = rawToken
                        .trim()
                        .removePrefix("[")
                        .removeSuffix("]")
                        .substringBefore(':')
                        .substringBefore('@')
                    if (baseName in thirdPartyPackages) {
                        runningPackages.add(baseName)
                        break
                    }
                }
            }

            val entries = thirdPartyPackages.map { pkg ->
                PackageIndexEntry(
                    packageName = pkg,
                    isRunning = pkg in runningPackages,
                    isForeground = pkg in foregroundPackages,
                    isThirdParty = true
                )
            }

            return sortEntries(entries, normalizedQuery = "")
        }

        /**
         * 合并多台设备的包名索引：过滤非三方包，任一设备上处于运行中即视为运行中。
         */
        fun mergeDeviceIndices(perDeviceLists: List<List<PackageIndexEntry>>): List<PackageIndexEntry> {
            if (perDeviceLists.isEmpty()) return emptyList()
            if (perDeviceLists.size == 1) {
                return sortEntries(perDeviceLists.first().filter { it.isThirdParty }, normalizedQuery = "")
            }

            val mergedMap = LinkedHashMap<String, PackageIndexEntry>()
            for (list in perDeviceLists) {
                for (entry in list) {
                    if (!entry.isThirdParty) continue
                    val prev = mergedMap[entry.packageName]
                    mergedMap[entry.packageName] = if (prev == null) {
                        entry
                    } else {
                        PackageIndexEntry(
                            packageName = entry.packageName,
                            isRunning = prev.isRunning || entry.isRunning,
                            isForeground = prev.isForeground || entry.isForeground,
                            isThirdParty = true
                        )
                    }
                }
            }
            return sortEntries(mergedMap.values, normalizedQuery = "")
        }

        /**
         * 过滤系统应用并按输入关键字匹配包名，严格将运行中的 App 排在前面，最多返回 [maxCount]（默认 20）个。
         */
        fun filterAndRank(
            entries: List<PackageIndexEntry>,
            query: String,
            maxCount: Int = MAX_DISPLAY_COUNT
        ): List<PackageIndexEntry> {
            if (maxCount <= 0 || entries.isEmpty()) return emptyList()
            val normalizedQuery = query.trim().lowercase()
            val thirdPartyOnly = entries.asSequence().filter { it.isThirdParty }
            val filtered = if (normalizedQuery.isEmpty()) {
                thirdPartyOnly.toList()
            } else {
                thirdPartyOnly.filter { it.packageName.lowercase().contains(normalizedQuery) }.toList()
            }
            return sortEntries(filtered, normalizedQuery).take(maxCount)
        }

        private fun sortEntries(
            entries: Collection<PackageIndexEntry>,
            normalizedQuery: String
        ): List<PackageIndexEntry> {
            val comparator = Comparator<PackageIndexEntry> { a, b ->
                // 1. 铁律：运行中的 App 永远排在未运行的 App 前面
                if (a.isRunning != b.isRunning) {
                    return@Comparator if (a.isRunning) -1 else 1
                }
                // 2. 有搜索词时，在同一运行态组内按匹配紧密程度排序
                if (normalizedQuery.isNotEmpty()) {
                    val rankA = matchRank(a.packageName.lowercase(), normalizedQuery)
                    val rankB = matchRank(b.packageName.lowercase(), normalizedQuery)
                    if (rankA != rankB) return@Comparator rankA.compareTo(rankB)
                }
                // 3. 当前前台交互窗口优先
                if (a.isForeground != b.isForeground) {
                    return@Comparator if (a.isForeground) -1 else 1
                }
                // 4. 三方被测应用优先于底层系统组件包
                if (a.isThirdParty != b.isThirdParty) {
                    return@Comparator if (a.isThirdParty) -1 else 1
                }
                // 5. 按包名忽略大小写字典升序
                val ci = a.packageName.compareTo(b.packageName, ignoreCase = true)
                if (ci != 0) ci else a.packageName.compareTo(b.packageName)
            }
            return entries.sortedWith(comparator)
        }

        private fun matchRank(pkgLower: String, queryLower: String): Int = when {
            pkgLower == queryLower -> 0
            pkgLower.startsWith(queryLower) -> 1
            pkgLower.substringAfterLast('.').startsWith(queryLower) -> 2
            else -> 3
        }

        private fun extractPackageFromPmLine(line: String): String? {
            if (!line.startsWith("package:")) return null
            val raw = line.removePrefix("package:").substringAfterLast('=').trim()
            return raw.takeIf { PACKAGE_NAME_REGEX.matches(it) }
        }
    }
}
