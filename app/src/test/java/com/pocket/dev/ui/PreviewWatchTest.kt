package com.pocket.dev.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PreviewWatchTest {
    @Test
    fun signature_changesWhenEntryOrSiblingChanges() {
        val dir = Files.createTempDirectory("preview-watch").toFile()
        try {
            val entry = File(dir, "index.html").apply { writeText("<html>v1</html>") }
            val sibling = File(dir, "app.js").apply { writeText("console.log(1)") }
            entry.setLastModified(1_000_000L)
            sibling.setLastModified(1_000_000L)
            val first = previewWatchSignature(entry)

            // Unchanged files keep the same signature.
            assertEquals(first, previewWatchSignature(entry))

            // Agent rewrites a sibling asset.
            sibling.writeText("console.log(2); // changed")
            sibling.setLastModified(2_000_000L)
            val second = previewWatchSignature(entry)
            assertNotEquals(first, second)

            // Entry file itself changes.
            entry.writeText("<html>v2 with more content</html>")
            entry.setLastModified(3_000_000L)
            assertNotEquals(second, previewWatchSignature(entry))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun signature_missingFileIsStable() {
        val dir = Files.createTempDirectory("preview-watch").toFile()
        try {
            assertEquals("missing", previewWatchSignature(File(dir, "nope.html")))
        } finally {
            dir.deleteRecursively()
        }
    }
}
