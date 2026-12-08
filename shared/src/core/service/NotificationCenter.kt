package com.yszln.android.androidkit.core.service

import com.yszln.android.androidkit.core.model.StatusBanner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NotificationCenter {
    private val _banner = MutableStateFlow<StatusBanner?>(null)
    val banner: StateFlow<StatusBanner?> = _banner.asStateFlow()

    fun show(message: String, isError: Boolean = false) {
        _banner.value = StatusBanner(message = message, isError = isError)
    }

    fun dismiss() {
        _banner.value = null
    }
}
