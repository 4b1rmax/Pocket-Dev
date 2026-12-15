package com.pocket.dev.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
}
