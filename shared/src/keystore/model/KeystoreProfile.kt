package com.yszln.android.androidkit.keystore.model

/**
 * 持久化的「包名 - 签名文件 - 密码 - 别名」记录。
 */
data class KeystoreProfile(
    val id: String,
    val name: String = "",
    val keystorePath: String,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
    val packageName: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    val displayTitle: String
        get() = when {
            packageName.isNotBlank() && name.isNotBlank() && name != packageName -> "$packageName ($name)"
            packageName.isNotBlank() -> packageName
            name.isNotBlank() -> name
            else -> "自定义签名"
        }
}

/**
 * AAB 安装页当前正在填写或自动匹配的签名草稿状态。
 */
data class AabSigningDraft(
    val matchedProfileId: String? = null,
    val packageName: String = "",
    val name: String = "",
    val keystorePath: String = "",
    val storePassword: String = "",
    val keyAlias: String = "",
    val keyPassword: String = "",
    val discoveredAliases: List<String> = emptyList(),
    val isAutoMatched: Boolean = false,
    val isLoadingAliases: Boolean = false,
    val isGeneratingRandom: Boolean = false,
    val statusMessage: String? = null,
    val isStatusError: Boolean = false
) {
    /**
     * 只要签名文件路径与密码均已填写即可发起安装（若别名留空，安装前会自动解析首个私钥别名并校验保存）。
     */
    val isReadyToInstall: Boolean
        get() = keystorePath.isNotBlank() && storePassword.isNotEmpty()
}
