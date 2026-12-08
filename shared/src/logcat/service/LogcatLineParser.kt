package com.yszln.android.androidkit.logcat.service

import com.yszln.android.androidkit.logcat.model.LogcatEntry
import com.yszln.android.androidkit.logcat.model.LogcatPriority

object LogcatLineParser {

    private val THREADTIME_REGEX = Regex(
        """^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEFA])\s+(.*?):\s?(.*)$"""
    )

    fun parseThreadtimeLine(id: Long, line: String): LogcatEntry {
        val match = THREADTIME_REGEX.matchEntire(line)
        if (match != null) {
            val (timestamp, pid, tid, levelStr, rawTag, message) = match.destructured
            return LogcatEntry(
                id = id,
                timestamp = timestamp,
                pid = pid,
                tid = tid,
                priority = LogcatPriority.fromChar(levelStr[0]),
                tag = rawTag.trim(),
                message = message,
                rawLine = line
            )
        }
        return LogcatEntry(id, "", "-", "-", LogcatPriority.INFO, "System", line, line)
    }

    fun parsePidsOutput(output: String, packageName: String): Set<String> {
        val pids = linkedSetOf<String>()
        output.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            if (line.all { it.isDigit() || it.isWhitespace() }) {
                line.split(Regex("""\s+""")).filter { it.isNotBlank() }.forEach { pids.add(it) }
            } else if (line.contains(packageName)) {
                val cols = line.split(Regex("""\s+"""))
                if (cols.size >= 2 && cols[1].all { it.isDigit() }) pids.add(cols[1])
            }
        }
        return pids
    }
}
