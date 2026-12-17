package com.pocket.dev.runtime

import android.content.Context
import com.pocket.dev.model.HyperframesBundle
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Built-in `hyperframes` MCP server. There is no Hyperframes screen: an agent calls the
 * tools, and `hyperframes_render` writes `hyperframes/index.html` inside the project,
 * which is exactly what the workspace Preview tab opens.
 */
internal object HyperframesMcp {
    const val SERVER_NAME = "hyperframes"

    /** Where the sandbox sees the extracted block catalog (read-only bind). */
    internal const val guestBlocksDir = "/opt/hyperframes-blocks"
    private const val scriptName = "hyperframes-mcp.cjs"
    private const val manifestName = "blocks.json"

    /** Bump when the extraction layout changes so existing installs re-extract. */
    private const val bundleVersion = "1"

    /**
     * Prepares the block catalog, copies the MCP script into [staging] and returns the
     * bind plus the stdio server config, or null when no blocks are bundled.
     */
    fun prepare(
        context: Context,
        staging: File,
        sessionPath: String,
        guestWorkspace: String,
    ): Pair<File, JSONObject>? {
        val blocksRoot = blocksDirectory(context) ?: return null
        val script = File(staging, scriptName)
        context.assets.open("hyperframes/$scriptName").use { source ->
            script.outputStream().use { source.copyTo(it) }
        }
        val home = File(staging, "hyperframes-home").apply { mkdir() }
        val server = JSONObject()
            .put("command", "/usr/local/bin/node")
            .put(
                "args",
                JSONArray(
                    listOf(
                        "$sessionPath/$scriptName",
                        guestWorkspace,
                        guestBlocksDir,
                    ),
                ),
            )
            .put(
                "env",
                JSONObject()
                    .put("PATH", "$sessionPath/bin:/usr/local/bin:/usr/bin:/bin")
                    .put("HOME", "$sessionPath/hyperframes-home")
                    .put("TMPDIR", "$sessionPath/hyperframes-home"),
            )
        check(home.isDirectory)
        return blocksRoot to server
    }

    /**
     * Extracts the bundled `assets/hyperframes.zip` once and writes the `blocks.json`
     * manifest the MCP script reads. Returns null when the bundle cannot be read.
     */
    private fun blocksDirectory(context: Context): File? {
        val root = File(context.filesDir, "hyperframes/blocks")
        val manifest = File(root, manifestName)
        val versionMarker = File(root, ".bundle-version")
        val current = versionMarker.takeIf(File::isFile)?.readText()
        if (current == bundleVersion && manifest.isFile) return root

        val blocks = runCatching {
            context.assets.open(HyperframesBundle.BUNDLED_ASSET).use { input ->
                val bytes = input.readBytes()
                val parsed = HyperframesBundle.loadFromZip(bytes)
                if (parsed.isEmpty()) return@runCatching emptyList()
                root.deleteRecursively()
                if (!HyperframesBundle.extractToDirectory(bytes, root)) return@runCatching emptyList()
                parsed
            }
        }.getOrDefault(emptyList())
        if (blocks.isEmpty()) return null
        manifest.writeText(blocksManifest(blocks))
        versionMarker.writeText(bundleVersion)
        return root
    }

    /** Manifest rows for the MCP script: id/title/description plus the HTML file name. */
    internal fun blocksManifest(blocks: List<com.pocket.dev.model.HyperframesBlock>): String {
        val rows = JSONArray()
        blocks.forEach { block ->
            rows.put(
                JSONObject()
                    .put("id", block.id)
                    .put("title", block.title)
                    .put("description", block.description)
                    .put("html", block.htmlFile),
            )
        }
        return rows.toString(2)
    }
}
