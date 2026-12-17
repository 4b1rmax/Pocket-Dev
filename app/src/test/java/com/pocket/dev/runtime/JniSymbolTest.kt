package com.pocket.dev.runtime

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Guards against the com.jarves.mh -> com.pocket.dev rename regressing JNI method names.
 * The JVM resolves native methods by the mangled `Java_<package>_<Class>_<method>` symbol,
 * so a stale package in the C/Rust sources compiles fine but crashes at runtime with
 * UnsatisfiedLinkError. This test inspects the native sources that ship in the repository.
 */
class JniSymbolTest {
    /** Unit tests run from the module directory, but be tolerant of other working dirs. */
    private fun sourceRoot(relative: String): File? {
        val candidates = listOf(File(relative), File("../$relative"), File("app/$relative"))
        return candidates.firstOrNull { it.isDirectory }
    }

    private fun nativeSources(): List<File> {
        val cpp = sourceRoot("src/main/cpp")
        val anime = sourceRoot("../anime-engine/src") ?: sourceRoot("anime-engine/src")
        return listOfNotNull(cpp, anime).flatMap { root ->
            root.walkTopDown().filter { it.isFile && (it.extension == "c" || it.extension == "rs") }.toList()
        }
    }

    @Test
    fun nativeSourcesUseTheCurrentPackageForJniSymbols() {
        val sources = nativeSources()
        assumeTrue("Native sources are not part of this checkout", sources.isNotEmpty())
        val offenders = sources.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (line.contains("Java_com_jarves_mh_")) "${file.path}:${index + 1}: ${line.trim()}" else null
            }
        }
        assertTrue(
            "Stale JNI symbols from the com.jarves.mh package crash with UnsatisfiedLinkError:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    @Test
    fun expectedJniEntryPointsExist() {
        val spawn = listOfNotNull(
            sourceRoot("src/main/cpp")?.let { File(it, "pocket_spawn.c") },
        ).firstOrNull { it.isFile }
        val anime = listOfNotNull(
            sourceRoot("../anime-engine/src")?.let { File(it, "lib.rs") },
            sourceRoot("anime-engine/src")?.let { File(it, "lib.rs") },
        ).firstOrNull { it.isFile }
        assumeTrue("Native sources are not part of this checkout", spawn != null && anime != null)

        val spawnText = spawn!!.readText()
        assertTrue(spawnText.contains("Java_com_pocket_dev_runtime_NativeSpawn_spawn"))
        assertTrue(spawnText.contains("Java_com_pocket_dev_runtime_NativeSpawn_waitFor"))
        assertTrue(spawnText.contains("Java_com_pocket_dev_runtime_NativeSpawn_kill"))

        val animeText = anime!!.readText()
        assertTrue(animeText.contains("Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeValidateProject"))
        assertTrue(animeText.contains("Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeRenderFrameRgba"))
        assertTrue(animeText.contains("Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeProcessVoice"))
    }
}
