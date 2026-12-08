package com.yszln.android.androidkit.console.model

enum class LogLevel {
    INFO,
    COMMAND,
    SUCCESS,
    WARNING,
    ERROR
}

data class CommandLogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val tag: String,
    val message: String
)
