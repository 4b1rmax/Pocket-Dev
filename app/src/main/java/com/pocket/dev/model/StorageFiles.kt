package com.pocket.dev.model

import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

/** Where a storage entry belongs in the in-app preview surface. */
enum class StoragePreviewKind {
    IMAGE,
    VIDEO,
    AUDIO,
    TEXT,
    PDF,
    HTML,
    DOCX_TEXT,
    EXTERNAL,
    UNSUPPORTED,
}

/** Pure classification for SAF browser entries; unit-testable without Android. */
object StorageFileClassifier {

    val documentExtensions: Set<String> = setOf("md", "txt", "doc", "docx", "pdf", "html", "htm")

    private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "avif")
    private val videoExtensions = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v")
    private val audioExtensions = setOf("mp3", "wav", "ogg", "m4a", "flac", "aac", "opus")
    private val textExtensions = setOf(
        "txt", "md", "markdown", "log", "json", "xml", "csv", "kt", "kts", "java", "py", "js", "ts",
        "html", "htm", "css", "sha", "yaml", "yml", "toml", "ini", "properties", "gradle",
    )

    fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.US)

    fun isDocument(name: String): Boolean = extensionOf(name) in documentExtensions

    fun mimeFor(name: String): String = when (extensionOf(name)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "heic" -> "image/heic"
        "avif" -> "image/avif"
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg", "opus" -> "audio/ogg"
        "m4a" -> "audio/mp4"
        "flac" -> "audio/flac"
        "aac" -> "audio/aac"
        "pdf" -> "application/pdf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "html", "htm" -> "text/html"
        "md", "markdown" -> "text/markdown"
        "json" -> "application/json"
        "xml" -> "application/xml"
        else -> "application/octet-stream"
    }

    fun previewKind(name: String, mimeType: String?): StoragePreviewKind {
        val ext = extensionOf(name)
        return when {
            ext in imageExtensions || mimeType?.startsWith("image/") == true -> StoragePreviewKind.IMAGE
            ext in videoExtensions || mimeType?.startsWith("video/") == true -> StoragePreviewKind.VIDEO
            ext in audioExtensions || mimeType?.startsWith("audio/") == true -> StoragePreviewKind.AUDIO
            ext == "pdf" || mimeType == "application/pdf" -> StoragePreviewKind.PDF
            ext == "docx" -> StoragePreviewKind.DOCX_TEXT
            ext == "html" || ext == "htm" || mimeType == "text/html" -> StoragePreviewKind.HTML
            ext in textExtensions || mimeType?.startsWith("text/") == true -> StoragePreviewKind.TEXT
            ext == "doc" -> StoragePreviewKind.EXTERNAL
            else -> StoragePreviewKind.UNSUPPORTED
        }
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 0 -> "—"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        bytes < 1024 * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}

/**
 * Reads plain text out of a .docx (zip of [word/document.xml]) without a word
 * processor. Paragraph ends and tabs collapse to readable line breaks.
 */
object DocxTextExtractor {

    const val MAX_CHARS = 200_000

    fun extract(bytes: ByteArray): String? {
        val xml = runCatching {
            ZipInputStream(bytes.inputStream()).use { zip ->
                var entry = zip.nextEntry
                var found: String? = null
                while (entry != null && found == null) {
                    if (entry.name == "word/document.xml") {
                        found = zip.readBytes().toString(Charsets.UTF_8)
                    } else {
                        entry = zip.nextEntry
                    }
                }
                found
            }
        }.getOrNull() ?: return null
        return xmlToText(xml)
    }

    fun xmlToText(xml: String): String? {
        val withBreaks = xml
            .replace(Regex("<w:p[ >]"), "\n<w:p ")
            .replace("</w:p>", "\n")
            .replace("<w:tab/>", "\t")
            .replace("<w:br/>", "\n")
        val text = withBreaks.replace(Regex("<[^>]*>"), "")
        val decoded = text
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
        return decoded
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .take(MAX_CHARS)
            .ifBlank { null }
    }
}

/** A block inside the bundled Hyperframes catalog. */
data class HyperframesBlock(
    val id: String,
    val title: String,
    val description: String,
    val htmlFile: String,
    val fileName: String,
)

/**
 * Parses the catalog mdx frontmatter (title/description) plus the embedded
 * html composition block so the panel can list blocks. Pure string work,
 * unit-testable with fixtures.
 */
object HyperframesCatalogParser {

    fun parseMdx(fileName: String, mdx: String): HyperframesBlock? {
        val body = mdx.trim()
        if (!body.startsWith("---")) return null
        val end = body.indexOf("\n---", 3)
        if (end < 0) return null
        val frontmatter = body.substring(3, end)
        fun field(key: String): String? =
            Regex("""(?m)^$key:\s*["']?(.*?)["']?\s*$""").find(frontmatter)?.groupValues?.get(1)?.trim()
        val id = fileName.removeSuffix(".mdx")
        val title = field("title")?.takeIf { it.isNotBlank() } ?: id
        val description = field("description")?.takeIf { it.isNotBlank() } ?: ""
        return HyperframesBlock(
            id = id,
            title = title,
            description = description,
            htmlFile = "$id.html",
            fileName = fileName,
        )
    }

    fun extractHtml(mdx: String): String? {
        val match = Regex("(?s)```html[^\\n]*\\n(.*?)\\n```").find(mdx) ?: return null
        val html = match.groupValues[1]
        return html.takeIf { it.contains("<html") || it.contains("<!doctype", ignoreCase = true) }
    }
}

/** Loads the bundled `assets/hyperframes.zip` produced at build time. */
object HyperframesBundle {

    const val BUNDLED_ASSET = "hyperframes.zip"
    const val IMPORTED_ZIP_NAME = "hyperframes-import.zip"

    fun loadFromZip(zipBytes: ByteArray): List<HyperframesBlock> {
        val blocks = mutableListOf<HyperframesBlock>()
        runCatching {
            ZipInputStream(zipBytes.inputStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name.endsWith(".mdx")) {
                        val mdx = zip.readBytes().toString(Charsets.UTF_8)
                        val fileName = File(entry.name).name
                        parseMdxSafe(fileName, mdx)?.let { blocks += it }
                    }
                    entry = zip.nextEntry
                }
            }
        }
        return blocks.sortedBy { it.title.lowercase(Locale.US) }
    }

    private fun parseMdxSafe(fileName: String, mdx: String): HyperframesBlock? =
        HyperframesCatalogParser.parseMdx(fileName, mdx)

    /**
     * Extracts a Hyperframes zip (bundled or user-imported) into [rootDir],
     * preserving relative files (scripts/libs) and flattening composition HTML
     * to `<rootDir>/<id>.html` for both flat bundles and upstream
     * `docs/catalog/blocks/*.mdx` layouts where the HTML is fenced inside MDX.
     */
    fun extractToDirectory(zipBytes: ByteArray, rootDir: File): Boolean {
        val canonicalRoot = rootDir.canonicalPath + File.separator
        fun safeTarget(relative: String): File? {
            val out = File(rootDir, relative)
            return out.takeIf { it.canonicalPath.startsWith(canonicalRoot) }
        }
        return runCatching {
            rootDir.mkdirs()
            val htmlFromMdx = mutableMapOf<String, String>()
            val presentHtml = mutableSetOf<String>()
            ZipInputStream(zipBytes.inputStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.replace('\\', '/')
                        val fileName = File(name).name
                        val bytes = zip.readBytes()
                        val out = safeTarget(name)
                        if (out != null) {
                            out.parentFile?.mkdirs()
                            out.writeBytes(bytes)
                        }
                        when {
                            name.endsWith(".html", ignoreCase = true) -> {
                                presentHtml += fileName.lowercase(Locale.US)
                                safeTarget(fileName)?.let { flat ->
                                    flat.parentFile?.mkdirs()
                                    flat.writeBytes(bytes)
                                }
                            }
                            name.endsWith(".mdx", ignoreCase = true) -> {
                                val id = fileName.substringBeforeLast('.')
                                HyperframesCatalogParser.extractHtml(bytes.toString(Charsets.UTF_8))?.let {
                                    htmlFromMdx[id] = it
                                }
                            }
                        }
                    }
                    entry = zip.nextEntry
                }
            }
            htmlFromMdx.forEach { (id, html) ->
                if ("$id.html".lowercase(Locale.US) !in presentHtml) {
                    safeTarget("$id.html")?.let { target ->
                        target.parentFile?.mkdirs()
                        target.writeText(html, Charsets.UTF_8)
                    }
                }
            }
            rootDir.listFiles()?.isNotEmpty() == true
        }.getOrDefault(false)
    }
}
