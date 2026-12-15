package com.pocket.dev.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AgentCatalogTest {

    private val catalogFile = File("src/main/assets/catalog.json")

    private fun loadCatalog(): List<AgentDefinition> {
        assertTrue("catalog.json is missing at ${catalogFile.absolutePath}", catalogFile.isFile)
        return AgentCatalog.parse(catalogFile.readText())
    }

    @Test
    fun `catalog asset parses into agents`() {
        val agents = loadCatalog()
        assertFalse("catalog.json has no usable agents", agents.isEmpty())
    }

    @Test
    fun `every entry has id name and binary`() {
        loadCatalog().forEach { agent ->
            assertTrue("blank id", agent.id.isNotBlank())
            assertTrue("blank name for ${agent.id}", agent.name.isNotBlank())
            assertTrue("blank binary for ${agent.id}", agent.binary.isNotBlank())
            assertTrue("missing size for ${agent.id}", agent.sizeMB > 0)
            assertTrue("missing mark for ${agent.id}", agent.mark.isNotBlank())
        }
    }

    @Test
    fun `ids are unique`() {
        val ids = loadCatalog().map { it.id }
        assertEquals("duplicate agent ids", ids.distinct().size, ids.size)
    }

    @Test
    fun `checksum is empty or a valid sha256`() {
        val sha256 = Regex("^[a-fA-F0-9]{64}$")
        loadCatalog().forEach { agent ->
            assertTrue(
                "invalid checksum format for ${agent.id}: '${agent.sha256}'",
                agent.sha256.isEmpty() || sha256.matches(agent.sha256),
            )
        }
    }

    @Test
    fun `download sources match the install kind`() {
        loadCatalog().forEach { agent ->
            when (agent.kind) {
                AgentInstallKind.NPM, AgentInstallKind.PIP ->
                    assertTrue("missing package for ${agent.id}", agent.packageName.isNotBlank())
                AgentInstallKind.TARBALL -> {
                    assertTrue("missing url for ${agent.id}", agent.url.startsWith("https://"))
                }
                AgentInstallKind.INSTALLER -> Unit
            }
        }
    }

    @Test
    fun `color is a hex triplet`() {
        val hex = Regex("^#[0-9A-Fa-f]{6}$")
        loadCatalog().forEach { agent ->
            assertTrue("invalid color for ${agent.id}: '${agent.color}'", hex.matches(agent.color))
        }
    }

    @Test
    fun `every runnable agent kind is present in the catalog`() {
        val supported = loadCatalog().mapNotNull { it.supportedKind }.toSet()
        AgentKind.entries.forEach { kind ->
            assertTrue("$kind is missing from catalog.json", kind in supported)
        }
    }

    @Test
    fun `malformed rows are skipped and duplicates dropped`() {
        val json = """
            {
              "agents": [
                {"id": "a", "name": "A", "kind": "npm", "package": "a", "binary": "a", "adapter": "generic-cli"},
                {"id": "a", "name": "A again", "kind": "npm", "package": "a", "binary": "a", "adapter": "generic-cli"},
                {"id": "b", "name": "B", "kind": "npm", "package": "b", "adapter": "generic-cli"},
                {"name": "no id", "kind": "npm", "binary": "c", "adapter": "generic-cli"},
                {"id": "d", "name": "D", "kind": "unknown", "binary": "d", "adapter": "generic-cli"},
                {"id": "e", "name": "E", "kind": "npm", "package": "e", "binary": "e", "adapter": "made-up"}
              ]
            }
        """.trimIndent()

        val agents = AgentCatalog.parse(json)
        assertEquals(1, agents.size)
        assertEquals("a", agents.single().id)
        assertNull("generic-cli is not runnable yet", agents.single().supportedKind)
    }

    @Test
    fun `broken json returns an empty catalog instead of throwing`() {
        assertTrue(AgentCatalog.parse("{not json").isEmpty())
        assertTrue(AgentCatalog.parse("{}").isEmpty())
    }
}
