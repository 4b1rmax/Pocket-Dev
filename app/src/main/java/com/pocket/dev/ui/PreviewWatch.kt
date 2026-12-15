package com.pocket.dev.ui

import java.io.File

/**
 * Change signature for auto-refreshing the project preview: the entry file
 * plus its sibling web assets (html/css/js/json). When the agent rewrites
 * any of them the signature changes and the preview reloads itself — for
 * file:// previews directly, and for dev-server URLs by refetching.
 */
internal fun previewWatchSignature(entryFile: File): String {
    if (!entryFile.isFile) return "missing"
    val signature = StringBuilder()
    signature.append(entryFile.name).append(':').append(entryFile.length()).append(':').append(entryFile.lastModified())
    val siblings = entryFile.parentFile?.listFiles()
        ?.filter { it.isFile && it.extension.lowercase() in PREVIEW_WATCH_EXTENSIONS }
        ?.sortedBy { it.name }
        .orEmpty()
    for (sibling in siblings) {
        signature.append('|').append(sibling.name).append(':')
            .append(sibling.length()).append(':').append(sibling.lastModified())
    }
    return signature.toString()
}

private val PREVIEW_WATCH_EXTENSIONS = setOf("html", "htm", "css", "js", "mjs", "json")
