package com.pocket.dev.freellmapi

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FreeLlmLogsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun logTail_keepsOnlyTheNewestLines() {
        val text = (1..200).joinToString("\n") { "line $it" }
        val tail = logTail(text, maxLines = 10)
        assertEquals((191..200).joinToString("\n") { "line $it" }, tail)
    }

    @Test fun logTail_returnsEmptyForBlankInput() {
        assertEquals("", logTail("", maxLines = 10))
        assertEquals("", logTail("abc", maxLines = 0))
    }

    @Test fun readLogTail_returnsEmptyWhenTheLogDoesNotExistYet() {
        assertEquals("", readLogTail(File(temp.root, "missing.log")))
    }

    @Test fun readLogTail_readsTheEndOfALargeFile() {
        val file = temp.newFile("server.log")
        file.writeText((1..5000).joinToString("\n") { "startup step $it" })
        val tail = readLogTail(file, maxBytes = 1024, maxLines = 5)
        val lines = tail.lines()
        assertTrue(lines.size <= 5)
        assertTrue(tail.contains("startup step 5000"))
        assertFalse(tail.contains("startup step 1\n"))
        // A mid-file cut must not leave a half line at the top.
        assertTrue(lines.first().startsWith("startup step "))
    }
}
