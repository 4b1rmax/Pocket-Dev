package com.pocket.dev.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentInstallerArchiveTest {

    @Test
    fun `normal archive paths are accepted`() {
        assertTrue(isSafeArchiveEntry("jcode"))
        assertTrue(isSafeArchiveEntry("./bin/jcode"))
        assertTrue(isSafeArchiveEntry("lib/share/doc/readme.txt"))
    }

    @Test
    fun `path traversal is rejected`() {
        assertFalse(isSafeArchiveEntry("../etc/passwd"))
        assertFalse(isSafeArchiveEntry("bin/../../etc/passwd"))
        assertFalse(isSafeArchiveEntry("./../escape"))
        assertFalse(isSafeArchiveEntry("a/./../../b"))
    }

    @Test
    fun `absolute paths and backslashes are rejected`() {
        assertFalse(isSafeArchiveEntry("/usr/local/bin/jcode"))
        assertFalse(isSafeArchiveEntry("\\windows\\system32"))
        assertFalse(isSafeArchiveEntry("bin\\jcode"))
    }

    @Test
    fun `blank entries are rejected`() {
        assertFalse(isSafeArchiveEntry(""))
        assertFalse(isSafeArchiveEntry("./"))
        assertFalse(isSafeArchiveEntry("."))
    }
}
