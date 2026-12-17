package com.pocket.dev.freellmapi

import java.io.File
import java.io.RandomAccessFile

/**
 * The gateway writes its stdout/stderr into this file (see FreeLlmService), so the
 * panel can show the real startup log instead of a synthetic status list.
 */
internal fun freeLlmLogFile(context: android.content.Context): File =
    File(context.cacheDir, "freellmapi-server.log")

/** Keeps only the newest [maxLines] lines of a log, so a long-running server stays cheap to render. */
internal fun logTail(text: String, maxLines: Int = 120): String {
    if (maxLines <= 0 || text.isEmpty()) return ""
    val lines = text.split('\n')
    val selected = if (lines.size > maxLines) lines.subList(lines.size - maxLines, lines.size) else lines
    return selected.joinToString("\n").trimEnd('\n')
}

/**
 * Reads the end of [file] without loading the whole log into memory. When the read starts
 * mid-file the first (probably partial) line is dropped.
 */
internal fun readLogTail(file: File, maxBytes: Int = 64 * 1024, maxLines: Int = 120): String {
    if (!file.isFile) return ""
    return runCatching {
        RandomAccessFile(file, "r").use { handle ->
            val length = handle.length()
            if (length == 0L) return@use ""
            val start = (length - maxBytes).coerceAtLeast(0L)
            handle.seek(start)
            val bytes = ByteArray((length - start).toInt())
            handle.readFully(bytes)
            var text = String(bytes, Charsets.UTF_8)
            if (start > 0L) text = text.substringAfter('\n', "")
            logTail(text, maxLines)
        }
    }.getOrDefault("")
}
