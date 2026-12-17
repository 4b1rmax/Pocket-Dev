package com.pocket.dev.runtime

import com.pocket.dev.model.AgentDefinition
import com.pocket.dev.model.AgentInstallKind
import com.pocket.dev.model.AgentUpdateSource
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** One vendor-published release for a catalog agent. */
internal data class AgentRelease(
    /** Clean version string, e.g. `0.74.0`. */
    val version: String,
    /** Direct archive URL for tarball agents; empty for registry installs. */
    val downloadUrl: String = "",
)

/** Network operations the release resolver needs; injected so tests never touch the network. */
internal interface AgentReleaseFetcher {
    /** Body of an HTTPS GET, or null when the request fails. */
    fun fetchText(url: String): String?

    /** Final URL after redirects, or null. Used to read the tag behind `/releases/latest`. */
    fun finalUrl(url: String): String?

    /** Whether an HTTPS HEAD request succeeds (used to confirm a release asset exists). */
    fun exists(url: String): Boolean
}

/**
 * Finds the newest release a vendor actually publishes for one catalog entry.
 *
 * Every agent asks its own upstream source — npm, PyPI or its GitHub releases page — so the
 * app never needs a hardcoded version list, and an update offered here is one the vendor
 * itself has published. GitHub tags are validated against their Linux ARM64 asset: some
 * releases (jcode v1.10.0) publish a tag without binaries, and offering those would download
 * a 404.
 */
internal object AgentReleaseResolver {
    private const val NPM_LATEST = "https://registry.npmjs.org/%s/latest"
    private const val PYPI_JSON = "https://pypi.org/pypi/%s/json"
    private const val GITHUB_LATEST = "https://github.com/%s/releases/latest"
    private const val GITHUB_ASSET = "https://github.com/%s/releases/download/%s/%s"
    private const val GITHUB_FEED = "https://github.com/%s/releases.atom"

    /** How many recent tags to test when the newest one has no ARM64 asset. */
    private const val MAX_TAG_CANDIDATES = 6

    private val VERSION = Regex("\\d+(?:\\.\\d+)+")
    private val TAGGED_VERSION = Regex("(\\d+(?:\\.\\d+)+)")

    fun resolve(definition: AgentDefinition, fetcher: AgentReleaseFetcher): AgentRelease? {
        val spec = definition.update ?: return null
        return when (spec.source) {
            AgentUpdateSource.NPM -> {
                val packageName = definition.packageName.takeIf { it.isNotBlank() } ?: return null
                val body = fetcher.fetchText(NPM_LATEST.format(packageName)) ?: return null
                cleanVersion(runCatching { JSONObject(body).optString("version") }.getOrNull())
                    ?.let { AgentRelease(it) }
            }

            AgentUpdateSource.PYPI -> {
                val packageName = definition.packageName.takeIf { it.isNotBlank() } ?: return null
                val body = fetcher.fetchText(PYPI_JSON.format(packageName)) ?: return null
                cleanVersion(
                    runCatching { JSONObject(body).optJSONObject("info")?.optString("version") }.getOrNull(),
                )?.let { AgentRelease(it) }
            }

            AgentUpdateSource.GITHUB_RELEASE -> resolveGitHub(definition, fetcher)
        }
    }

    private fun resolveGitHub(definition: AgentDefinition, fetcher: AgentReleaseFetcher): AgentRelease? {
        val spec = definition.update ?: return null
        val repo = spec.repo.takeIf { it.contains('/') } ?: return null
        val asset = spec.asset.takeIf { it.isNotBlank() } ?: return null
        val candidates = buildList {
            fetcher.finalUrl(GITHUB_LATEST.format(repo))
                ?.substringAfter("/releases/tag/", "")
                ?.takeIf { it.isNotBlank() }
                ?.let(::add)
            addAll(recentTags(repo, fetcher))
        }.distinct().take(MAX_TAG_CANDIDATES)

        for (tag in candidates) {
            val url = GITHUB_ASSET.format(repo, tag, asset)
            if (!fetcher.exists(url)) continue
            val version = cleanVersion(tag) ?: continue
            return AgentRelease(version, url)
        }
        return null
    }

    /** Tags listed on the releases page, newest first, used only when the latest tag lacks binaries. */
    private fun recentTags(repo: String, fetcher: AgentReleaseFetcher): List<String> {
        val feed = fetcher.fetchText(GITHUB_FEED.format(repo)) ?: return emptyList()
        return Regex("<link[^>]+href=\"[^\"]*/releases/tag/([^\"]+)\"")
            .findAll(feed)
            .map { it.groupValues[1] }
            .filter { VERSION.containsMatchIn(it) }
            .toList()
    }

    /** Keeps only the version part of a tag such as `rust-v0.178.0` or `Release v0.74.0`. */
    private fun cleanVersion(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        return TAGGED_VERSION.find(value)?.groupValues?.get(1)
    }
}

/** HTTPS implementation used by the app; every failure returns null instead of throwing. */
internal object HttpAgentReleaseFetcher : AgentReleaseFetcher {
    override fun fetchText(url: String): String? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json, text/html")
        connection.setRequestProperty("User-Agent", "pocket-dev")
        if (connection.responseCode !in 200..299) return@runCatching null
        connection.inputStream.bufferedReader().use { it.readText() }
            .also { connection.disconnect() }
    }.getOrNull()

    override fun finalUrl(url: String): String? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.instanceFollowRedirects = true
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "pocket-dev")
        connection.inputStream.close()
        connection.url?.toString().also { connection.disconnect() }
    }.getOrNull()

    override fun exists(url: String): Boolean = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.instanceFollowRedirects = true
        connection.requestMethod = "HEAD"
        connection.setRequestProperty("User-Agent", "pocket-dev")
        connection.responseCode in 200..299
    }.getOrDefault(false)
}

/** Install kinds whose update can reuse the vendor feed's direct archive URL. */
internal fun AgentDefinition.canUpdateFromFeed(): Boolean =
    update != null && kind != AgentInstallKind.INSTALLER
