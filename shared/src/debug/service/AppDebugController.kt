package com.yszln.android.androidkit.debug.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class AppDebugState(
    val packages: List<String> = emptyList(),
    val app: DebugAppData? = null,
    val kind: DebugDataKind = DebugDataKind.PREFERENCES,
    val file: String? = null,
    val database: DebugDatabase? = null,
    val data: DebugTable? = null,
    val page: Int = 0,
    val busy: Boolean = false,
    val error: String? = null
)

internal class AppDebugController(
    private val serial: String,
    private val scope: CoroutineScope,
    private val service: AppDebugService
) {
    private val current = MutableStateFlow(AppDebugState())
    val state = current.asStateFlow()
    private var job: Job? = null

    fun listApps() = load(current.value) {
        it.copy(packages = service.listApps(serial))
    }

    fun inspect(packageName: String) = load(AppDebugState(packages = current.value.packages)) {
        it.copy(app = service.inspect(serial, packageName.trim()))
    }

    fun changeKind(kind: DebugDataKind) {
        job?.cancel()
        current.update { it.copy(kind = kind, file = null, database = null, data = null, page = 0, busy = false, error = null) }
    }

    fun open(file: String, table: String? = null, page: Int = 0) {
        val previous = current.value
        val app = previous.app ?: return
        load(previous.copy(file = file, database = previous.database.takeIf { file == previous.file }, data = null, page = page)) { pending ->
            if (pending.kind == DebugDataKind.DATABASE) {
                val database = service.readDatabase(app, file, table, page)
                pending.copy(database = database, data = database.data)
            } else {
                pending.copy(data = service.readText(app, pending.kind, file))
            }
        }
    }

    private fun load(base: AppDebugState, task: suspend (AppDebugState) -> AppDebugState) {
        job?.cancel()
        val pending = base.copy(busy = true, error = null)
        current.value = pending
        job = scope.launch {
            current.value = try {
                task(pending).copy(busy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pending.copy(busy = false, error = e.message?.take(500) ?: "读取失败")
            }
        }
    }
}
