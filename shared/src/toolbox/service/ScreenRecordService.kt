package com.yszln.android.androidkit.toolbox.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.core.service.ProcessExecutor
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 基于 `adb shell screenrecord` 的录屏：先写入手机 /sdcard，停止后拉取到电脑并清理手机上的临时文件。
 * `screenrecord` 单次最长 [MAX_SECONDS] 秒，到时会自动结束并照常保存。
 */
class ScreenRecordService(
    private val requireAdb: () -> String,
    private val executor: ProcessExecutor,
    private val logBus: LogBus
) {
    /** 阻塞到录屏结束（手动停止或到达时长上限），随后拉取视频到 [output]。 */
    suspend fun record(serial: String, output: File): Result<File> = runCatching {
        val adb = requireAdb()
        val remote = "/sdcard/akit_record_${System.currentTimeMillis()}.mp4"
        try {
            val cmd = listOf(adb, "-s", serial, "shell", "screenrecord", "--time-limit", MAX_SECONDS.toString(), remote)
            logBus.command("ADB", cmd)
            val rec = executor.execute(cmd, timeoutMs = (MAX_SECONDS + 20) * 1000L)

            output.parentFile?.mkdirs()
            val pull = withContext(NonCancellable) {
                executor.execute(listOf(adb, "-s", serial, "pull", remote, output.absolutePath), timeoutMs = 120_000L)
            }
            if (!pull.isSuccess || !output.exists() || output.length() == 0L) {
                output.delete()
                val reason = rec.combinedOutput.ifBlank { pull.combinedOutput }.ifBlank { "未生成视频文件" }
                logBus.error("ADB", "[$serial] 录屏失败: $reason")
                error("录屏失败: $reason")
            }
            logBus.success("ADB", "[$serial] 录屏已保存至: ${output.absolutePath}")
            output
        } finally {
            withContext(NonCancellable) {
                executor.execute(listOf(adb, "-s", serial, "shell", "rm", "-f", remote), timeoutMs = 10_000L)
            }
        }
    }

    /** 向手机上的 screenrecord 发送 SIGINT，使其正常封装 mp4 后退出。 */
    suspend fun requestStop(serial: String): Boolean {
        val adb = requireAdb()
        val byName = executor.execute(listOf(adb, "-s", serial, "shell", "pkill", "-2", "screenrecord"), timeoutMs = 8_000L)
        if (byName.isSuccess) return true
        val byPid = executor.execute(listOf(adb, "-s", serial, "shell", "kill -2 \$(pidof screenrecord)"), timeoutMs = 8_000L)
        return byPid.isSuccess
    }

    companion object {
        const val MAX_SECONDS = 180
    }
}
