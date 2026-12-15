package com.pocket.dev.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LocalSandboxTest {
    @Test
    fun candidates_preferSandboxFolder() {
        val downloads = File("/downloads")
        val candidates = sandboxArchiveCandidates(downloads)
        assertEquals(File(downloads, "sandbox/sandbox.tar.gz"), candidates[0])
        assertEquals(File(downloads, "sandbox.tar.gz"), candidates[1])
    }

    @Test
    fun find_returnsNullWhenAbsent() {
        val dir = Files.createTempDirectory("sandbox-test").toFile()
        try {
            assertNull(findLocalSandboxIn(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun find_returnsSandboxFolderFileWhenPresent() {
        val dir = Files.createTempDirectory("sandbox-test").toFile()
        try {
            val sandboxDir = File(dir, "sandbox").apply { mkdirs() }
            val archive = File(sandboxDir, "sandbox.tar.gz").apply { writeText("fake-rootfs") }
            assertEquals(archive, findLocalSandboxIn(dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun find_skipsEmptyFiles() {
        val dir = Files.createTempDirectory("sandbox-test").toFile()
        try {
            File(dir, "sandbox").mkdirs()
            File(dir, "sandbox/sandbox.tar.gz").writeText("")
            val fallback = File(dir, "sandbox.tar.gz").apply { writeText("real") }
            assertEquals(fallback, findLocalSandboxIn(dir))
        } finally {
            dir.deleteRecursively()
        }
    }
}
