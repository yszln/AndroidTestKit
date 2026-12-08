package com.yszln.android.androidkit.keystore.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.JvmProcessExecutor
import com.yszln.android.androidkit.core.service.ProcessExecutor
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.security.UnrecoverableKeyException
import java.util.UUID

class KeystoreService(
    private val executor: ProcessExecutor = JvmProcessExecutor(),
    private val logBus: LogBus? = null
) {

    /**
     * 按照 Android Studio Create New KeyStore 默认签名规则自动生成随机签名证书：
     * - 格式：`PKCS12` (`.jks`)
     * - 算法：`RSA` `2048` bits (`SHA256withRSA`)
     * - 默认密钥别名：`key0`
     * - 有效期：`25` 年（`9125` 天）
     * - 随机安全密码（Store Password 与 Key Password 一致，12 位字母数字）
     */
    suspend fun generateAndroidStudioKeystore(
        outputDir: File,
        packageName: String = "",
        existingId: String? = null,
        configuredJavaPath: String = ""
    ): Result<KeystoreProfile> = withContext(Dispatchers.IO) {
        runCatching {
            outputDir.mkdirs()
            val keytool = resolveKeytoolExecutable(configuredJavaPath)
                ?: error("未找到 JDK keytool 工具，请确认当前运行环境或 JAVA_HOME 包含 bin/keytool")

            val cleanPkg = packageName.trim()
            val safePrefix = cleanPkg
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .trim('_')
                .take(60)
                .ifBlank { "aab_signing" }
            val shortToken = generateRandomToken(6).lowercase()
            val keystoreFile = File(outputDir, "${safePrefix}_$shortToken.jks")
            if (keystoreFile.exists()) keystoreFile.delete()

            val password = generateRandomToken(12)
            val dname = buildDistinguishedName(cleanPkg)

            val cmd = listOf(
                keytool,
                "-genkeypair",
                "-noprompt",
                "-keystore", keystoreFile.absolutePath,
                "-storetype", AS_DEFAULT_STORE_TYPE,
                "-storepass", password,
                "-keypass", password,
                "-alias", AS_DEFAULT_KEY_ALIAS,
                "-keyalg", AS_DEFAULT_KEY_ALG,
                "-keysize", AS_DEFAULT_KEY_SIZE,
                "-sigalg", AS_DEFAULT_SIG_ALG,
                "-validity", AS_DEFAULT_VALIDITY_DAYS,
                "-dname", dname
            )
            logBus?.command("Keytool", cmd)

            val res = executor.execute(cmd, timeoutMs = 25_000L)
            if (!res.isSuccess || !keystoreFile.isFile || keystoreFile.length() == 0L) {
                runCatching { keystoreFile.delete() }
                val detail = res.combinedOutput.ifBlank { "keytool 退出码 ${res.exitCode}" }
                logBus?.error("Keytool", "生成随机签名失败: $detail")
                error("生成随机签名失败: $detail")
            }

            val profile = KeystoreProfile(
                id = existingId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                packageName = cleanPkg,
                name = if (cleanPkg.isNotBlank()) "$cleanPkg (AS随机签名)" else "AS随机签名 ($shortToken)",
                keystorePath = keystoreFile.absolutePath,
                storePassword = password,
                keyAlias = AS_DEFAULT_KEY_ALIAS,
                keyPassword = password,
                updatedAt = System.currentTimeMillis()
            )

            validateProfile(profile).getOrThrow()
            logBus?.success("Keytool", "已按 Android Studio 规则生成签名: ${keystoreFile.name} (Alias: $AS_DEFAULT_KEY_ALIAS)")
            profile
        }
    }

    suspend fun loadKeyAliases(keystorePath: String, storePassword: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(keystorePath.trim())
                require(file.isFile) { "签名文件不存在: ${file.path}" }
                require(storePassword.isNotEmpty()) { "请输入 Keystore 密码 (Store Password)" }

                val keyStore = openKeystore(file, storePassword.toCharArray())
                val aliases = mutableListOf<String>()
                val enumeration = keyStore.aliases()
                while (enumeration.hasMoreElements()) {
                    val alias = enumeration.nextElement()
                    if (keyStore.isKeyEntry(alias)) aliases.add(alias)
                }
                if (aliases.isEmpty()) error("该 Keystore 中未找到可用的私钥条目 (Key Entry)")
                aliases
            }.recoverCatching { e ->
                throw IllegalArgumentException(translateKeystoreException(e), e)
            }
        }

    suspend fun validateProfile(profile: KeystoreProfile): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(profile.keystorePath.trim())
                require(file.isFile) { "签名文件不存在: ${profile.keystorePath}" }
                require(profile.storePassword.isNotEmpty()) { "Keystore 密码不能为空" }
                require(profile.keyAlias.isNotBlank()) { "Key Alias (密钥别名) 不能为空" }
                val effectiveKeyPass = profile.keyPassword.ifEmpty { profile.storePassword }

                val keyStore = openKeystore(file, profile.storePassword.toCharArray())
                require(keyStore.containsAlias(profile.keyAlias.trim())) {
                    "Keystore 中不存在别名 '${profile.keyAlias}'，请核对别名"
                }
                require(keyStore.isKeyEntry(profile.keyAlias.trim())) {
                    "别名 '${profile.keyAlias}' 不是私钥条目，无法用于应用签名"
                }
                val key = try {
                    keyStore.getKey(profile.keyAlias.trim(), effectiveKeyPass.toCharArray())
                } catch (e: UnrecoverableKeyException) {
                    throw IllegalArgumentException("Key Password (密钥密码) 错误，无法解锁别名 '${profile.keyAlias}'", e)
                }
                requireNotNull(key) { "无法读取别名 '${profile.keyAlias}' 的签名私钥" }
                Unit
            }.recoverCatching { e ->
                if (e is IllegalArgumentException) throw e
                throw IllegalArgumentException(translateKeystoreException(e), e)
            }
        }

    private fun resolveKeytoolExecutable(configuredJavaPath: String): String? {
        val isWin = System.getProperty("os.name").orEmpty().lowercase().contains("win")
        val exeName = if (isWin) "keytool.exe" else "keytool"

        if (configuredJavaPath.isNotBlank()) {
            val sibling = File(configuredJavaPath.trim()).parentFile?.resolve(exeName)
            if (sibling != null && sibling.isFile) return sibling.absolutePath
        }

        for (home in listOf(System.getProperty("java.home").orEmpty(), System.getenv("JAVA_HOME").orEmpty())) {
            if (home.isNotBlank()) {
                val candidate = File(home, "bin/$exeName")
                if (candidate.isFile) return candidate.absolutePath
            }
        }

        val pathEnv = System.getenv("PATH").orEmpty()
        for (dir in pathEnv.split(File.pathSeparator).filter { it.isNotBlank() }) {
            val f = File(dir.trim('"'), exeName)
            if (f.isFile) return f.absolutePath
        }
        return null
    }

    private fun openKeystore(file: File, password: CharArray): KeyStore {
        val primary = runCatching { KeyStore.getInstance(file, password) }
        if (primary.isSuccess) return primary.getOrThrow()

        for (type in listOf("PKCS12", "JKS")) {
            val fallback = runCatching {
                KeyStore.getInstance(type).apply { file.inputStream().use { load(it, password) } }
            }
            if (fallback.isSuccess) return fallback.getOrThrow()
        }
        throw primary.exceptionOrNull() ?: IllegalArgumentException("无法解析该签名文件")
    }

    private fun translateKeystoreException(e: Throwable): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("password was incorrect", true) ||
                msg.contains("Keystore was tampered", true) ||
                e.cause is UnrecoverableKeyException -> "Keystore 密码不正确，请检查 Store Password"
            msg.contains("Unrecognized keystore format", true) -> "不支持的签名格式，请选择标准的 .jks / .keystore / .p12 文件"
            else -> msg.ifBlank { "Keystore 校验失败: ${e.javaClass.simpleName}" }
        }
    }

    companion object {
        const val AS_DEFAULT_KEY_ALIAS = "key0"
        const val AS_DEFAULT_STORE_TYPE = "PKCS12"
        const val AS_DEFAULT_KEY_ALG = "RSA"
        const val AS_DEFAULT_KEY_SIZE = "2048"
        const val AS_DEFAULT_SIG_ALG = "SHA256withRSA"
        const val AS_DEFAULT_VALIDITY_DAYS = "9125" // Android Studio default: 25 years

        private const val PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        private val secureRandom = SecureRandom()

        fun generateRandomToken(length: Int = 12): String {
            val chars = CharArray(length)
            for (i in 0 until length) {
                chars[i] = PASSWORD_ALPHABET[secureRandom.nextInt(PASSWORD_ALPHABET.length)]
            }
            return String(chars)
        }

        fun buildDistinguishedName(packageName: String): String {
            val safeCn = packageName.trim()
                .replace(Regex("[^a-zA-Z0-9._-]"), "")
                .take(64)
                .ifBlank { "AndroidDebugRelease" }
            return "CN=$safeCn, OU=Android, O=AndroidStudio, L=Unknown, ST=Unknown, C=CN"
        }
    }
}
