package com.yszln.android.androidkit.ios.service

import java.io.InputStream
import java.util.concurrent.TimeUnit

/** 可双向通信的常驻子进程（屏幕桥、定位模拟、抓包）。抽象出来以便单元测试注入假进程。 */
interface IosProcessHandle {
    /** 子进程标准输出（可能是二进制协议）。 */
    val stdout: InputStream
    val isAlive: Boolean
    fun writeLine(line: String)

    /** 最近的标准错误输出，用于报错提示。 */
    fun stderrTail(): String

    /** 请求优雅退出：关闭 stdin 并等待，超时后强制结束。 */
    fun close(graceMs: Long = 2_000L)
}

fun interface IosProcessLauncher {
    fun launch(command: List<String>): IosProcessHandle
}

class JvmIosProcessLauncher : IosProcessLauncher {
    override fun launch(command: List<String>): IosProcessHandle {
        val process = ProcessBuilder(command).redirectErrorStream(false).start()
        return JvmHandle(process)
    }

    private class JvmHandle(private val process: Process) : IosProcessHandle {
        private val stderrBuffer = StringBuilder()

        init {
            Thread({
                runCatching {
                    process.errorStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                        synchronized(stderrBuffer) {
                            stderrBuffer.appendLine(line)
                            if (stderrBuffer.length > 8_000) stderrBuffer.delete(0, stderrBuffer.length - 6_000)
                        }
                    }
                }
            }, "ios-process-stderr").apply { isDaemon = true }.start()
        }

        override val stdout: InputStream get() = process.inputStream
        override val isAlive: Boolean get() = process.isAlive

        override fun writeLine(line: String) {
            runCatching {
                process.outputStream.write((line + "\n").toByteArray(Charsets.UTF_8))
                process.outputStream.flush()
            }
        }

        override fun stderrTail(): String = synchronized(stderrBuffer) { stderrBuffer.toString().trim() }

        override fun close(graceMs: Long) {
            runCatching { process.outputStream.close() }
            if (!process.waitFor(graceMs, TimeUnit.MILLISECONDS)) process.destroyForcibly()
        }
    }
}
