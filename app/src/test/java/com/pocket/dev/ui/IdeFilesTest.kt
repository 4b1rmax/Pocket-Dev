package com.pocket.dev.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class IdeFilesTest {
    @Test
    fun runCommand_mapsRunnableExtensions() {
        assertEquals("python3 'main.py'", ideRunCommand("main.py"))
        assertEquals("node 'scripts/app.js'", ideRunCommand("scripts/app.js"))
        assertEquals("bash 'run.sh'", ideRunCommand("run.sh"))
        assertEquals("php 'index.php'", ideRunCommand("index.php"))
        assertEquals("ruby 'tool.rb'", ideRunCommand("tool.rb"))
    }

    @Test
    fun runCommand_quotesSpacesAndNullForCompiledTypes() {
        assertEquals("python3 'my dir/a b.py'", ideRunCommand("my dir/a b.py"))
        assertNull(ideRunCommand("Main.kt"))
        assertNull(ideRunCommand("main.go"))
        assertNull(ideRunCommand("index.html"))
    }

    @Test
    fun listIdeFiles_findsSourcesAndSkipsNoise() {
        val root = Files.createTempDirectory("ide-test").toFile()
        try {
            File(root, "main.py").writeText("print(1)")
            File(root, "src").mkdirs()
            File(root, "src/app.js").writeText("console.log(1)")
            File(root, "src/binary.bin").writeBytes(byteArrayOf(1, 2, 3))
            File(root, "node_modules/pkg").mkdirs()
            File(root, "node_modules/pkg/index.js").writeText("ignored")
            File(root, ".hidden.py").writeText("ignored")
            val files = listIdeFiles(root)
            assertTrue(files.containsAll(listOf("main.py", "src/app.js")))
            assertTrue(files.none { it.contains("node_modules") || it.startsWith(".") || it.endsWith(".bin") })
        } finally {
            root.deleteRecursively()
        }
    }
}
