package com.pocket.dev.runtime

import com.pocket.dev.model.HyperframesBlock
import java.io.File
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HyperframesMcpTest {
    @Test
    fun manifestCarriesIdTitleDescriptionAndHtmlForTheMcpScript() {
        val blocks = listOf(
            HyperframesBlock(
                id = "glitch",
                title = "Glitch",
                description = "Shader transition",
                htmlFile = "glitch.html",
                fileName = "glitch.mdx",
            ),
            HyperframesBlock(
                id = "aurora",
                title = "Aurora",
                description = "",
                htmlFile = "aurora.html",
                fileName = "aurora.mdx",
            ),
        )
        val rows = JSONArray(HyperframesMcp.blocksManifest(blocks))
        assertEquals(2, rows.length())
        val first = rows.getJSONObject(0)
        assertEquals("glitch", first.getString("id"))
        assertEquals("Glitch", first.getString("title"))
        assertEquals("Shader transition", first.getString("description"))
        assertEquals("glitch.html", first.getString("html"))
        // The script reads `html` from the manifest, never `fileName`.
        assertEquals("aurora.html", rows.getJSONObject(1).getString("html"))
    }

    @Test
    fun serverNameStaysStableForAgentConfigs() {
        assertEquals("hyperframes", HyperframesMcp.SERVER_NAME)
        assertEquals("/opt/hyperframes-blocks", HyperframesMcp.guestBlocksDir)
    }

    @Test
    fun bundledMcpScriptExposesTheThreeToolsAndRendersIntoTheProject() {
        val script = locate("app/src/main/assets/hyperframes/skill-mcp.cjs")
        val text = script.readText()
        listOf("hyperframes_list", "hyperframes_render", "hyperframes_source").forEach { tool ->
            assertTrue("missing tool $tool", text.contains("name: '$tool'"))
        }
        // The render must land where MainViewModel.findPreviewEntryFile looks.
        assertTrue("render target changed", text.contains("const OUTPUT_DIR = 'hyperframes';"))
        assertTrue("missing manifest name", text.contains("blocks.json"))
    }

    private fun locate(relative: String): File {
        val candidates = listOf(File(relative), File("../$relative"))
        return candidates.firstOrNull { it.isFile }
            ?: error("$relative not found (cwd=${File(".").absolutePath})")
    }
}
