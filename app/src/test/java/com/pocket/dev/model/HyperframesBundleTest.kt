package com.pocket.dev.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Guards the bundled `assets/hyperframes.zip`: present, small, trimmed,
 * and every listed block has a matching HTML file in the same zip.
 *
 * On the CI machine the working directory is the project root; locally the
 * test tolerates being run from `app/` as well.
 */
class HyperframesBundleTest {

    private fun locateZip(): File {
        val candidates = listOf(
            File("app/src/main/assets/hyperframes.zip"),
            File("src/main/assets/hyperframes.zip"),
            File("../app/src/main/assets/hyperframes.zip"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("hyperframes.zip not found in any of: $candidates (cwd=${File(".").absolutePath})")
    }

    @Test
    fun bundleExistsAndIsTrimmed() {
        val zip = locateZip()
        val bytes = zip.readBytes()
        // Trimmed target: keep the APK lean (spec: no fonts/videos).
        assertTrue("zip too large: ${bytes.size}", bytes.size < 300_000)

        val blocks = HyperframesBundle.loadFromZip(bytes)
        assertTrue("expected bundled blocks, got ${blocks.size}", blocks.isNotEmpty())

        val names = mutableSetOf<String>()
        java.util.zip.ZipInputStream(bytes.inputStream()).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                names += File(entry.name).name
                entry = input.nextEntry
            }
        }
        blocks.forEach { block ->
            assertTrue("missing html for ${block.id}", block.htmlFile in names)
            assertTrue("missing mdx for ${block.id}", block.fileName in names)
        }
        // Attribution must ship with the bundle (Apache-2.0).
        assertTrue("LICENSE missing from bundle", "LICENSE" in names)
        // The GSAP runtime the blocks depend on ships inside the zip (offline).
        assertTrue("lib/gsap.min.js missing", "gsap.min.js" in names)
        assertFalse("bundle must not contain videos/fonts",
            names.any { it.endsWith(".mp4") || it.endsWith(".woff2") || it.endsWith(".ttf") })
    }

    @Test
    fun importedZipExtractsNestedMdxHtmlAndBlocksTraversal() {
        val mdx = "---\ntitle: \"Aurora\"\ndescription: \"Night sky.\"\n---\n\n" +
            "```html aurora.html\n<!doctype html><html><body>Aurora</body></html>\n```\n"
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("docs/catalog/blocks/aurora.mdx"))
                z.write(mdx.toByteArray(Charsets.UTF_8))
                z.closeEntry()
                z.putNextEntry(ZipEntry("lib/gsap.min.js"))
                z.write("window.gsap = {};".toByteArray(Charsets.UTF_8))
                z.closeEntry()
                z.putNextEntry(ZipEntry("../escape.txt"))
                z.write("no".toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
        }.toByteArray()

        val blocks = HyperframesBundle.loadFromZip(zip)
        assertEquals(1, blocks.size)
        assertEquals("aurora", blocks[0].id)
        assertEquals("aurora.html", blocks[0].htmlFile)

        val dir = File(System.getProperty("java.io.tmpdir"), "hf-extract-${System.nanoTime()}")
        try {
            assertTrue(HyperframesBundle.extractToDirectory(zip, dir))
            val html = File(dir, "aurora.html")
            assertTrue("nested mdx HTML not extracted", html.isFile)
            assertTrue(html.readText().contains("Aurora"))
            assertTrue("zip lib/ not preserved", File(dir, "lib/gsap.min.js").isFile)
            assertFalse("path traversal escaped root", File(dir.parentFile, "escape.txt").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
