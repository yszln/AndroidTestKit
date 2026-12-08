package com.yszln.android.androidkit.core.service

import java.io.File

data class CommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false
) {
    val isSuccess: Boolean
        get() = !timedOut && exitCode == 0

    val combinedOutput: String
        get() = buildString {
            if (stdout.isNotBlank()) append(stdout.trim())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) appendLine()
                append(stderr.trim())
            }
        }
}

interface ProcessExecutor {
    suspend fun execute(
        command: List<String>,
        workingDir: File? = null,
        timeoutMs: Long = 60_000L,
        onLine: ((String) -> Unit)? = null
    ): CommandResult

    suspend fun executeBinaryToFile(
        command: List<String>,
        outputFile: File,
        timeoutMs: Long = 30_000L
    ): CommandResult

    companion object {
        fun maskSensitiveArgs(command: List<String>): String {
            val masked = ArrayList<String>(command.size)
            var maskNext = false
            for (arg in command) {
                if (maskNext) {
                    masked.add("******")
                    maskNext = false
                    continue
                }
                when {
                    arg.equals("-storepass", ignoreCase = true) ||
                        arg.equals("-keypass", ignoreCase = true) -> {
                        masked.add(arg)
                        maskNext = true
                    }
                    arg.startsWith("--ks-pass=pass:", ignoreCase = true) -> masked.add("--ks-pass=pass:******")
                    arg.startsWith("--key-pass=pass:", ignoreCase = true) -> masked.add("--key-pass=pass:******")
                    arg.contains(' ') -> masked.add("\"$arg\"")
                    else -> masked.add(arg)
                }
            }
            return masked.joinToString(" ")
        }
    }
}
