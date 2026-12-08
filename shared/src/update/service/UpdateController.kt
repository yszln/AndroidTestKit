package com.yszln.android.androidkit.update.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val release: UpdateRelease) : UpdateState
    data class Failed(val message: String) : UpdateState
}

internal class UpdateController(
    private val scope: CoroutineScope,
    private val service: GitHubUpdateService = GitHubUpdateService(),
    val currentVersion: String? = System.getProperty("jpackage.app-version")
) {
    val canCheck = service.canCheck && currentVersion != null
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()

    fun check() {
        if (!canCheck || mutableState.value == UpdateState.Checking) return
        mutableState.value = UpdateState.Checking
        scope.launch {
            mutableState.value = try {
                val release = service.check(checkNotNull(currentVersion))
                if (release == null) UpdateState.Current else UpdateState.Available(release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateRequestException) {
                UpdateState.Failed(e.message.orEmpty())
            } catch (_: Exception) {
                UpdateState.Failed("无法检查更新，请稍后重试。")
            }
        }
    }
}

