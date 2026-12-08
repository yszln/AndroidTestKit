package com.yszln.android.androidkit.environment.model

/**
 * GitHub 下载加速：以「代理前缀 + 原始 GitHub 地址」的方式访问 Release 文件，解决国内无法直连 GitHub 的问题。
 * 默认使用国内可访问的代理；下载失败时会按顺序尝试其它代理，最后才直连 GitHub 官方。
 */
enum class GithubMirror(val id: String, val label: String, val prefix: String) {
    GH_PROXY("ghproxy", "gh-proxy.com（国内加速）", "https://gh-proxy.com/"),
    GHFAST("ghfast", "ghfast.top（国内加速）", "https://ghfast.top/"),
    GHPROXY_NET("ghproxynet", "ghproxy.net（国内加速）", "https://ghproxy.net/"),
    OFFICIAL("official", "GitHub 官方（直连）", "");

    fun wrap(url: String): String = prefix + url

    companion object {
        val DEFAULT = GH_PROXY

        fun fromId(id: String?): GithubMirror = entries.firstOrNull { it.id == id } ?: DEFAULT

        /** 依次尝试的顺序：所选项 → 其它国内代理 → 官方直连。 */
        fun candidates(selectedId: String?): List<GithubMirror> {
            val selected = fromId(selectedId)
            return (listOf(selected) + entries.filter { it != OFFICIAL && it != selected } + OFFICIAL).distinct()
        }
    }
}