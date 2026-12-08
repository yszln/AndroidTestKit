package com.yszln.android.androidkit.environment.model

/** SDK 下载源。镜像站与 Google 官方仓库目录结构一致，可直接替换基础地址。 */
enum class SdkMirror(val id: String, val label: String, val baseUrl: String) {
    OFFICIAL("official", "Google 官方", "https://dl.google.com/android/repository/"),
    ALIYUN("aliyun", "阿里云", "https://mirrors.aliyun.com/android/repository/"),
    TSINGHUA("tsinghua", "清华大学", "https://mirrors.tuna.tsinghua.edu.cn/android/repository/"),
    TENCENT("tencent", "腾讯云", "https://mirrors.cloud.tencent.com/AndroidSDK/"),
    USTC("ustc", "中科大", "https://mirrors.ustc.edu.cn/android/repository/");

    val isOfficial: Boolean get() = this == OFFICIAL

    /** 用于探测镜像是否可用的索引文件（sdkmanager 启动时第一个读取的文件）。 */
    val probeUrl: String get() = baseUrl + "repository2-3.xml"

    companion object {
        /** 默认使用国内镜像（腾讯云，经实测目录与官方完全一致，可用于 sdkmanager）。 */
        val DEFAULT = TENCENT

        fun fromId(id: String?): SdkMirror = entries.firstOrNull { it.id == id } ?: DEFAULT

        /** 尝试顺序：所选项 → 腾讯云 → 其它国内镜像 → 官方。 */
        fun candidates(selectedId: String?): List<SdkMirror> {
            val selected = fromId(selectedId)
            return (listOf(selected, TENCENT) + entries.filter { it != OFFICIAL } + OFFICIAL).distinct()
        }
    }
}