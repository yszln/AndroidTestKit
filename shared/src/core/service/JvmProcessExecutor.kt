package com.yszln.android.androidkit.core.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

class JvmProcessExecutor : ProcessExecutor {

    override suspend fun execute(
        command: List<String>,
        workingDir: File?,
        timeoutMs: Long,
        onLine: ((String) -> Unit)?
    ): CommandResult = withContext(Dispatchers.IO) {
        if (command.isEmpty()) return@withContext CommandResult(-1, "", "Empty command")

        val process = try {
            ProcessBuilder(command).apply {
                if (workingDir != null && workingDir.exists()) directory(workingDir)
            }.start()
        } catch (e: Exception) {
            return@withContext CommandResult(-1, "", e.message ?: e.javaClass.simpleName)
        }

        try {
            coroutineScope {
                val stdoutDeferred = async(Dispatchers.IO) {
                    val sb = StringBuilder()
                    process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.forEach { line ->
                            sb.appendLine(line)
                            onLine?.invoke(line)
                        }
                    }
                    sb.toString()
                }
                val stderrDeferred = async(Dispatchers.IO) {
                    val sb = StringBuilder()
                    process.errorStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                        lines.forEach { line ->
                            sb.appendLine(line)
                            onLine?.invoke(line)
                        }
                    }
                    sb.toString()
                }

                val exitCode = withTimeoutOrNull(timeoutMs) { awaitProcessExit(process) }
                if (exitCode == null) {
                    process.destroyForcibly()
                    val partialOut = runCatching { stdoutDeferred.await() }.getOrDefault("")
                    val partialErr = runCatching { stderrDeferred.await() }.getOrDefault("")
                    val msg = "命令执行超时 (${timeoutMs / 1000}s)"
                    CommandResult(-1, partialOut, if (partialErr.isNotBlank()) "$partialErr\n$msg" else msg, timedOut = true)
                } else {
                    CommandResult(exitCode, stdoutDeferred.await(), stderrDeferred.await(), timedOut = false)
                }
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    override suspend fun executeBinaryToFile(
        command: List<String>,
        outputFile: File,
        timeoutMs: Long
    ): CommandResult = withContext(Dispatchers.IO) {
        val process = try {
            ProcessBuilder(command).start()
        } catch (e: Exception) {
            return@withContext CommandResult(-1, "", e.message ?: e.javaClass.simpleName)
        }

        try {
            outputFile.parentFile?.mkdirs()
            coroutineScope {
                val writeJob = async(Dispatchers.IO) {
                    outputFile.outputStream().use { out -> process.inputStream.copyTo(out) }
                }
                val stderrDeferred = async(Dispatchers.IO) {
                    process.errorStream.bufferedReader(Charset.defaultCharset()).readText()
                }
                if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly()
                    return@coroutineScope CommandResult(-1, "", "导出二进制输出超时", timedOut = true)
                }
                writeJob.await()
                CommandResult(process.exitValue(), outputFile.absolutePath, stderrDeferred.await())
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }

    private suspend fun awaitProcessExit(process: Process): Int =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { if (process.isAlive) process.destroyForcibly() }
            process.onExit().whenComplete { p, err ->
                if (cont.isActive) cont.resume(if (err != null) -1 else p.exitValue())
            }
        }
}
