package com.yszln.android.androidkit

import java.io.File
import java.util.jar.Attributes
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

/**
 * 打包用：把 JVM 运行时 classpath 暂存为一组 jar，并按 Windows x64 目标裁剪体积。
 *
 * 用法：`PackagingClasspath <输出目录> [已使用图标名列表文件]`
 * 裁剪项：
 * - 丢弃其它系统的 skiko 原生库 jar（macOS / Linux）；
 * - sqlite-jdbc 只保留 Windows x86_64 原生库；
 * - JNA 只保留 win32-x86-64 原生库；
 * - Fluent 图标库（约 5800 个类）只保留代码中实际 import 的 regular 图标。
 */
internal object PackagingClasspath {
    private val foreignJnaPlatform = Regex("^(linux|darwin|android|freebsd|openbsd|sunos|aix|dragonflybsd|w32ce|kfreebsd|gnu)-.*")
    private const val ICON_PACKAGE = "fluent/ui/system/icons/"

    @JvmStatic
    fun main(args: Array<String>) {
        val output = File(args[0])
        val usedIcons: Set<String>? = args.getOrNull(1)?.let(::File)?.takeIf { it.isFile }
            ?.readLines()?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
        val classpath = System.getProperty("java.class.path").split(File.pathSeparator)

        var originalBytes = 0L
        var keptBytes = 0L
        val jars = classpath.mapIndexedNotNull { index, path ->
            val source = File(path)
            val jar = output.resolve("classpath-$index.jar")
            if (source.isDirectory) {
                JarOutputStream(jar.outputStream().buffered()).use { archive ->
                    source.walkTopDown().filter(File::isFile).forEach { file ->
                        archive.putNextEntry(JarEntry(file.relativeTo(source).invariantSeparatorsPath))
                        file.inputStream().use { it.copyTo(archive) }
                        archive.closeEntry()
                    }
                }
            } else {
                originalBytes += source.length()
                if (!trimJar(source, jar, usedIcons)) return@mapIndexedNotNull null
                keptBytes += jar.length()
            }
            jar.name
        }
        println("Staged ${jars.size}/${classpath.size} classpath entries; jars ${originalBytes / 1_048_576} MB -> ${keptBytes / 1_048_576} MB")

        val manifest = Manifest().apply {
            mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
            mainAttributes[Attributes.Name.MAIN_CLASS] = "com.yszln.android.androidkit.MainKt"
            mainAttributes[Attributes.Name.CLASS_PATH] = jars.joinToString(" ")
        }
        JarOutputStream(output.resolve("AndroidKit.jar").outputStream(), manifest).close()
    }

    /** 复制并裁剪 jar；返回 false 表示整个 jar 都应丢弃。 */
    private fun trimJar(source: File, target: File, usedIcons: Set<String>?): Boolean {
        JarFile(source).use { jar ->
            val names = jar.entries().asSequence().map { it.name }.toList()
            // 其它系统的 skiko 原生库（本项目只发布 Windows x64）
            if (names.any { it.startsWith("libskiko-macos") || it.startsWith("libskiko-linux") }) return false
            val keep = names.filter { shouldKeep(it, usedIcons) }.toSet()
            if (keep.size == names.size) {
                source.copyTo(target, overwrite = true)
                return true
            }
            if (keep.none { !it.startsWith("META-INF/") && !it.endsWith("/") }) return false
            JarOutputStream(target.outputStream().buffered()).use { out ->
                jar.entries().asSequence().filter { it.name in keep }.forEach { entry ->
                    out.putNextEntry(JarEntry(entry.name))
                    if (!entry.isDirectory) jar.getInputStream(entry).use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
            return true
        }
    }

    private fun shouldKeep(name: String, usedIcons: Set<String>?): Boolean {
        if (name.startsWith("org/sqlite/native/")) {
            return name == "org/sqlite/native/" || name.startsWith("org/sqlite/native/Windows/x86_64/") ||
                name == "org/sqlite/native/Windows/"
        }
        if (name.startsWith("com/sun/jna/")) {
            val segment = name.removePrefix("com/sun/jna/").substringBefore('/')
            if (foreignJnaPlatform.matches(segment)) return false
            if (segment.startsWith("win32-") && segment != "win32-x86-64") return false
        }
        if (usedIcons != null && name.startsWith(ICON_PACKAGE)) {
            val rest = name.removePrefix(ICON_PACKAGE)
            val dir = rest.substringBefore('/', missingDelimiterValue = "")
            // 顶层 FluentIcons 等类必须保留；filled / light / color 全部丢弃；regular 只留用到的图标
            if (dir.isEmpty()) return true
            if (dir != "regular") return false
            val file = rest.removePrefix("regular/")
            if (file.isEmpty()) return true
            val simple = file.substringBefore("Kt.").substringBefore("Kt$")
            return simple in usedIcons
        }
        return true
    }
}