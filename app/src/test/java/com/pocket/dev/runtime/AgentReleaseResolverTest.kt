package com.pocket.dev.runtime

import com.pocket.dev.model.AgentCatalog
import com.pocket.dev.model.AgentDefinition
import com.pocket.dev.model.AgentInstallKind
import com.pocket.dev.model.AgentUpdateSource
import com.pocket.dev.model.AgentUpdateSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AgentReleaseResolverTest {

    private class FakeFetcher(
        private val bodies: Map<String, String> = emptyMap(),
        private val finals: Map<String, String> = emptyMap(),
        private val existing: Set<String> = emptySet(),
    ) : AgentReleaseFetcher {
        val textRequests = mutableListOf<String>()
        val headRequests = mutableListOf<String>()

        override fun fetchText(url: String): String? {
            textRequests += url
            return bodies[url]
        }

        override fun finalUrl(url: String): String? = finals[url]

        override fun exists(url: String): Boolean {
            headRequests += url
            return url in existing
        }
    }

    private fun npmAgent(packageName: String) = AgentDefinition(
        id = "codex",
        name = "Codex",
        kind = AgentInstallKind.NPM,
        binary = "codex",
        adapter = com.pocket.dev.model.AgentAdapter.GENERIC_CLI,
        packageName = packageName,
        update = AgentUpdateSpec(AgentUpdateSource.NPM),
    )

    private fun tarballAgent(repo: String, asset: String, url: String) = AgentDefinition(
        id = "goose",
        name = "Goose",
        kind = AgentInstallKind.TARBALL,
        binary = "goose",
        adapter = com.pocket.dev.model.AgentAdapter.GENERIC_CLI,
        url = url,
        update = AgentUpdateSpec(AgentUpdateSource.GITHUB_RELEASE, repo = repo, asset = asset),
    )

    @Test
    fun npmVersionComesFromTheRegistryDocument() {
        val fetcher = FakeFetcher(bodies = mapOf("https://registry.npmjs.org/@openai/codex/latest" to """{"version":"0.178.0"}"""))
        val release = AgentReleaseResolver.resolve(npmAgent("@openai/codex"), fetcher)
        assertEquals("0.178.0", release?.version)
    }

    @Test
    fun pypiVersionComesFromInfoBlock() {
        val agent = AgentDefinition(
            id = "aider",
            name = "Aider",
            kind = AgentInstallKind.PIP,
            binary = "aider",
            adapter = com.pocket.dev.model.AgentAdapter.GENERIC_CLI,
            packageName = "aider-chat",
            update = AgentUpdateSpec(AgentUpdateSource.PYPI),
        )
        val fetcher = FakeFetcher(bodies = mapOf("https://pypi.org/pypi/aider-chat/json" to """{"info":{"version":"0.86.2"}}"""))
        assertEquals("0.86.2", AgentReleaseResolver.resolve(agent, fetcher)?.version)
    }

    @Test
    fun gitHubTagKeepsOnlyTheVersionPart() {
        val agent = tarballAgent("block/goose", "goose-aarch64-unknown-linux-gnu.tar.gz", "")
        val asset = "https://github.com/block/goose/releases/download/v1.63.0/goose-aarch64-unknown-linux-gnu.tar.gz"
        val fetcher = FakeFetcher(
            finals = mapOf("https://github.com/block/goose/releases/latest" to "https://github.com/block/goose/releases/tag/v1.63.0"),
            existing = setOf(asset),
        )
        val release = AgentReleaseResolver.resolve(agent, fetcher)
        assertEquals("1.63.0", release?.version)
        assertEquals(asset, release?.downloadUrl)
    }

    @Test
    fun taggedPrefixSuchAsRustVIsNormalised() {
        val agent = tarballAgent("openai/codex", "codex-aarch64-unknown-linux-gnu.tar.gz", "")
        val fetcher = FakeFetcher(
            finals = mapOf("https://github.com/openai/codex/releases/latest" to "https://github.com/openai/codex/releases/tag/rust-v0.178.0"),
            existing = setOf("https://github.com/openai/codex/releases/download/rust-v0.178.0/codex-aarch64-unknown-linux-gnu.tar.gz"),
        )
        assertEquals("0.178.0", AgentReleaseResolver.resolve(agent, fetcher)?.version)
    }

    @Test
    fun latestTagWithoutTheArm64AssetFallsBackToAnOlderRelease() {
        // jcode v1.10.0 publishes a tag but no binaries; v1.9.0 has the archive.
        val agent = tarballAgent("1jehuang/jcode", "jcode-linux-aarch64.tar.gz", "")
        val fetcher = FakeFetcher(
            finals = mapOf("https://github.com/1jehuang/jcode/releases/latest" to "https://github.com/1jehuang/jcode/releases/tag/v1.10.0"),
            bodies = mapOf(
                "https://github.com/1jehuang/jcode/releases.atom" to """
                    <feed>
                      <entry><link rel="alternate" href="https://github.com/1jehuang/jcode/releases/tag/v1.10.0"/></entry>
                      <entry><link rel="alternate" href="https://github.com/1jehuang/jcode/releases/tag/v1.9.0"/></entry>
                    </feed>
                """.trimIndent(),
            ),
            existing = setOf("https://github.com/1jehuang/jcode/releases/download/v1.9.0/jcode-linux-aarch64.tar.gz"),
        )
        val release = AgentReleaseResolver.resolve(agent, fetcher)
        assertEquals("1.9.0", release?.version)
        assertTrue(release?.downloadUrl?.endsWith("/v1.9.0/jcode-linux-aarch64.tar.gz") == true)
    }

    @Test
    fun entryWithoutAnUpdateSpecNeverHitsTheNetwork() {
        val agent = AgentDefinition(
            id = "claude-code",
            name = "Claude Code",
            kind = AgentInstallKind.NPM,
            binary = "claude",
            adapter = com.pocket.dev.model.AgentAdapter.CLAUDE,
            packageName = "@anthropic-ai/claude-code",
        )
        val fetcher = FakeFetcher()
        assertNull(AgentReleaseResolver.resolve(agent, fetcher))
        assertTrue(fetcher.textRequests.isEmpty())
    }

    @Test
    fun unreadableRegistryResponseResolvesToNull() {
        val fetcher = FakeFetcher(bodies = mapOf("https://registry.npmjs.org/@openai/codex/latest" to "<html>nope"))
        assertNull(AgentReleaseResolver.resolve(npmAgent("@openai/codex"), fetcher))
    }

    @Test
    fun shippedCatalogHasAUsableUpdateSourceForEveryRegistryAndTarballEntry() {
        val catalog = AgentCatalog.parse(File("src/main/assets/catalog.json").readText())
        catalog.filter { it.kind != AgentInstallKind.INSTALLER }.forEach { agent ->
            assertNotNull("${agent.id} has no update source", agent.update)
        }
        catalog.filter { it.update?.source == AgentUpdateSource.GITHUB_RELEASE }.forEach { agent ->
            assertTrue("${agent.id} repo", agent.update!!.repo.contains('/'))
            assertTrue("${agent.id} asset", agent.update!!.asset.isNotBlank())
        }
        catalog.filter { it.update?.source == AgentUpdateSource.NPM || it.update?.source == AgentUpdateSource.PYPI }
            .forEach { agent ->
                assertTrue("${agent.id} package", agent.packageName.isNotBlank())
            }
    }

    @Test
    fun installKindAndUpdateSourceAgree() {
        val catalog = AgentCatalog.parse(File("src/main/assets/catalog.json").readText())
        catalog.forEach { agent ->
            when (agent.update?.source) {
                AgentUpdateSource.NPM -> assertEquals(AgentInstallKind.NPM, agent.kind)
                AgentUpdateSource.PYPI -> assertEquals(AgentInstallKind.PIP, agent.kind)
                else -> Unit
            }
        }
    }

    @Test
    fun cleanVersionDropsSurroundingWords() {
        assertEquals("0.74.0", cleanAgentVersionText("gemini 0.74.0"))
        assertEquals("1.63.0", cleanAgentVersionText("goose-cli v1.63.0"))
        assertNull(cleanAgentVersionText("not installed"))
    }
}
