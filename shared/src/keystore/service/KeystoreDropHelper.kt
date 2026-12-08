package com.yszln.android.androidkit.keystore.service

import java.io.File

data class ParsedPasswordFileResult(
    val storePassword: String,
    val keyPassword: String = storePassword,
    val keyAlias: String = "",
    val keystorePath: String = ""
)

/**
 * 处理签名文件（Keystore）与密码文本文件的拖拽分类和内容提取。
 */
object KeystoreDropHelper {

    val KEYSTORE_EXTENSIONS: Set<String> = setOf("jks", "keystore", "p12", "pfx", "ks", "bks")
    private val PACKAGE_ARCHIVE_EXTENSIONS: Set<String> = setOf("apk", "aab", "apks", "zip", "jar", "so", "dex", "png", "jpg", "webp")
    private const val MAX_PASSWORD_FILE_BYTES: Long = 256 * 1024L

    private val STORE_PASS_KEYS = setOf(
        "storepassword", "storepass", "keystorepassword", "keystorepass",
        "kspass", "ks_pass", "ks-pass", "password", "pass", "pwd",
        "密码", "签名密码", "签名库密码", "库密码", "store_password"
    )
    private val KEY_PASS_KEYS = setOf(
        "keypassword", "keypass", "key_password", "key_pass", "key-pass",
        "密钥密码", "别名密码", "私钥密码"
    )
    private val KEY_ALIAS_KEYS = setOf(
        "keyalias", "alias", "key_alias", "kskeyalias", "ks-key-alias", "ks_key_alias",
        "别名", "密钥别名", "签名别名"
    )
    private val STORE_FILE_KEYS = setOf(
        "storefile", "keystore", "keystorepath", "ks", "store_file", "签名文件"
    )

    fun isKeystoreFile(file: File): Boolean {
        if (!file.isFile) return false
        val ext = file.extension.lowercase()
        return ext in KEYSTORE_EXTENSIONS
    }

    fun isApkOrAabFile(file: File): Boolean {
        if (!file.isFile) return false
        val ext = file.extension.lowercase()
        return ext == "apk" || ext == "aab"
    }

    fun isLikelyPasswordTextFile(file: File): Boolean {
        if (!file.isFile) return false
        val ext = file.extension.lowercase()
        if (ext in KEYSTORE_EXTENSIONS || ext in PACKAGE_ARCHIVE_EXTENSIONS) return false
        val len = file.length()
        return len in 1L..MAX_PASSWORD_FILE_BYTES
    }

    /**
     * 从拖入的本地文本/配置文件中提取签名密码（兼容单行纯密码文本、`.properties` 键值对及中英文冒号说明文件）。
     */
    fun parsePasswordFile(file: File): Result<ParsedPasswordFileResult> = runCatching {
        require(file.isFile) { "密码文件不存在: ${file.path}" }
        val ext = file.extension.lowercase()
        require(ext !in KEYSTORE_EXTENSIONS && ext !in PACKAGE_ARCHIVE_EXTENSIONS) {
            "不支持将 .${ext} 二进制文件作为密码文本读取"
        }
        require(file.length() <= MAX_PASSWORD_FILE_BYTES) {
            "文件过大 (${file.length() / 1024} KB)，请拖入包含密码的文本或配置文件"
        }

        val bytes = file.readBytes()
        require(bytes.isNotEmpty()) { "密码文件内容为空" }
        // 拒绝包含 NUL 字节的二进制文件
        val sampleLimit = minOf(bytes.size, 4096)
        for (i in 0 until sampleLimit) {
            if (bytes[i] == 0.toByte()) {
                error("该文件为二进制文件，无法作为密码文本解析")
            }
        }

        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        parsePasswordTextContent(text, baseDir = file.parentFile)
    }

    fun parsePasswordTextContent(rawText: String, baseDir: File? = null): ParsedPasswordFileResult {
        val nonEmptyLines = rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
            .toList()

        require(nonEmptyLines.isNotEmpty()) { "密码文件中未找到有效内容" }

        // 单行且不含键值分隔符（或整行就是密码）
        if (nonEmptyLines.size == 1 && !looksLikeKeyValueLine(nonEmptyLines.first())) {
            val pwd = cleanValueToken(nonEmptyLines.first())
            require(pwd.isNotEmpty()) { "密码内容为空" }
            return ParsedPasswordFileResult(storePassword = pwd, keyPassword = pwd)
        }

        var storePwd: String? = null
        var keyPwd: String? = null
        var alias: String? = null
        var ksPath: String? = null

        for (line in nonEmptyLines) {
            val pair = splitKeyValue(line) ?: continue
            val normKey = normalizeKey(pair.first)
            val value = cleanValueToken(pair.second)
            if (value.isEmpty()) continue

            when {
                normKey in STORE_PASS_KEYS && storePwd == null -> {
                    storePwd = value.removePrefix("pass:")
                }
                normKey in KEY_PASS_KEYS && keyPwd == null -> {
                    keyPwd = value.removePrefix("pass:")
                }
                normKey in KEY_ALIAS_KEYS && alias == null -> {
                    alias = value
                }
                normKey in STORE_FILE_KEYS && ksPath == null -> {
                    val candidate = File(value)
                    val resolved = if (candidate.isAbsolute || baseDir == null) candidate else File(baseDir, value)
                    if (resolved.isFile) ksPath = resolved.absolutePath
                }
            }
        }

        val resolvedStore = storePwd ?: keyPwd ?: cleanValueToken(nonEmptyLines.first())
        require(resolvedStore.isNotEmpty()) { "未能从文件中提取到密码" }

        return ParsedPasswordFileResult(
            storePassword = resolvedStore,
            keyPassword = (keyPwd ?: resolvedStore).ifEmpty { resolvedStore },
            keyAlias = alias.orEmpty(),
            keystorePath = ksPath.orEmpty()
        )
    }

    private fun looksLikeKeyValueLine(line: String): Boolean {
        val pair = splitKeyValue(line) ?: return false
        val normKey = normalizeKey(pair.first)
        return normKey in STORE_PASS_KEYS ||
            normKey in KEY_PASS_KEYS ||
            normKey in KEY_ALIAS_KEYS ||
            normKey in STORE_FILE_KEYS
    }

    private fun splitKeyValue(line: String): Pair<String, String>? {
        val eqIdx = line.indexOf('=')
        val colonIdx = line.indexOf(':')
        val cnColonIdx = line.indexOf('：')
        val sepIdx = listOf(eqIdx, colonIdx, cnColonIdx).filter { it > 0 }.minOrNull() ?: return null
        val key = line.substring(0, sepIdx).trim()
        val value = line.substring(sepIdx + 1).trim()
        return if (key.isNotEmpty()) key to value else null
    }

    private fun normalizeKey(rawKey: String): String =
        rawKey.trim().lowercase().replace(" ", "").replace(".", "")

    private fun cleanValueToken(rawValue: String): String {
        val trimmed = rawValue.trim()
        return when {
            trimmed.length >= 2 && trimmed.startsWith('"') && trimmed.endsWith('"') ->
                trimmed.substring(1, trimmed.length - 1)
            trimmed.length >= 2 && trimmed.startsWith('\'') && trimmed.endsWith('\'') ->
                trimmed.substring(1, trimmed.length - 1)
            else -> trimmed
        }
    }
}
