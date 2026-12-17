package com.pocket.dev.model

import android.content.Context
import org.json.JSONObject

/** How a catalog entry is fetched into the sandbox. */
enum class AgentInstallKind(val id: String) {
    NPM("npm"),
    TARBALL("tarball"),
    PIP("pip"),
    /** Installed by an in-app installer for that vendor, not from a package registry. */
    INSTALLER("installer"),
    ;

    companion object {
        fun fromId(value: String?): AgentInstallKind? = entries.firstOrNull { it.id == value }
    }
}

/** Where an installed entry asks its own vendor for the current release. */
enum class AgentUpdateSource(val id: String) {
    /** `registry.npmjs.org/<package>/latest` */
    NPM("npm"),

    /** `pypi.org/pypi/<package>/json` */
    PYPI("pypi"),

    /** `github.com/<repo>/releases` — tag plus a Linux ARM64 asset. */
    GITHUB_RELEASE("github-release"),
    ;

    companion object {
        fun fromId(value: String?): AgentUpdateSource? = entries.firstOrNull { it.id == value }
    }
}

/**
 * Vendor release feed for one catalog entry. The app never guesses a version: it reads the
 * version the vendor publishes and compares it with what is installed in the sandbox.
 */
data class AgentUpdateSpec(
    val source: AgentUpdateSource,
    /** GitHub `owner/repo`, only for [AgentUpdateSource.GITHUB_RELEASE]. */
    val repo: String = "",
    /** Release asset file name for Linux ARM64, only for [AgentUpdateSource.GITHUB_RELEASE]. */
    val asset: String = "",
)

/** Which runtime bridge can actually run this entry. */
enum class AgentAdapter(val id: String) {
    CLAUDE("claude"),
    ANTIGRAVITY("antigravity"),
    /** Any CLI that is driven with a one-shot prompt and streams plain text. */
    GENERIC_CLI("generic-cli"),
    /** JCode: driven only by the Teams coordinator bridge, not as a standalone chat agent. */
    JCODE("jcode"),
    ;

    companion object {
        fun fromId(value: String?): AgentAdapter? = entries.firstOrNull { it.id == value }
    }
}

/**
 * One row of `assets/catalog.json`. Nothing is built into the APK: the agent list, sizes and
 * download sources all come from the catalog, and adding an agent means editing that JSON.
 */
data class AgentDefinition(
    val id: String,
    val name: String,
    val kind: AgentInstallKind,
    val binary: String,
    val adapter: AgentAdapter,
    val packageName: String = "",
    val url: String = "",
    val sha256: String = "",
    val sizeMB: Int = 0,
    val color: String = "",
    val mark: String = "",
    val supportsTeams: Boolean = false,
    val update: AgentUpdateSpec? = null,
) {
    /** True for entries installed/updated through [com.pocket.dev.runtime.AgentInstaller]. */
    val isCatalogManaged: Boolean
        get() = adapter == AgentAdapter.GENERIC_CLI || adapter == AgentAdapter.JCODE

    /** The runtime this build can already drive, or null while its adapter is still missing. */
    val supportedKind: AgentKind?
        get() = when (adapter) {
            AgentAdapter.CLAUDE -> AgentKind.CLAUDE_CODE
            AgentAdapter.ANTIGRAVITY -> AgentKind.ANTIGRAVITY
            AgentAdapter.JCODE -> null
            AgentAdapter.GENERIC_CLI -> when (id) {
                "codex" -> AgentKind.CODEX
                "gemini-cli" -> AgentKind.GEMINI_CLI
                "qwen-code" -> AgentKind.QWEN_CODE
                "aider" -> AgentKind.AIDER
                "cline" -> AgentKind.CLINE
                "opencode" -> AgentKind.OPENCODE
                "goose" -> AgentKind.GOOSE
                "continue-cli" -> AgentKind.CONTINUE_CLI
                else -> null
            }
        }
}

object AgentCatalog {
    const val ASSET_NAME = "catalog.json"

    /** Entries that can be parsed; malformed rows are skipped instead of crashing the screen. */
    fun parse(json: String): List<AgentDefinition> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val agents = root.optJSONArray("agents") ?: return emptyList()
        val seen = mutableSetOf<String>()
        val result = mutableListOf<AgentDefinition>()
        for (index in 0 until agents.length()) {
            val item = agents.optJSONObject(index) ?: continue
            val definition = parseEntry(item) ?: continue
            if (!seen.add(definition.id)) continue
            result += definition
        }
        return result
    }

    private fun parseEntry(item: JSONObject): AgentDefinition? {
        val id = item.optString("id").trim()
        val name = item.optString("name").trim()
        val binary = item.optString("binary").trim()
        val kind = AgentInstallKind.fromId(item.optString("kind").trim())
        val adapter = AgentAdapter.fromId(item.optString("adapter").trim())
        if (id.isEmpty() || name.isEmpty() || binary.isEmpty() || kind == null || adapter == null) {
            return null
        }
        return AgentDefinition(
            id = id,
            name = name,
            kind = kind,
            binary = binary,
            adapter = adapter,
            packageName = item.optString("package").trim(),
            url = item.optString("url").trim(),
            sha256 = item.optString("sha256").trim(),
            sizeMB = item.optInt("sizeMB", 0),
            color = item.optString("color").trim(),
            mark = item.optString("mark").trim().ifEmpty { name.take(2).uppercase() },
            supportsTeams = item.optBoolean("supportsTeams", false),
            update = parseUpdateSpec(item.optJSONObject("update")),
        )
    }

    private fun parseUpdateSpec(item: JSONObject?): AgentUpdateSpec? {
        if (item == null) return null
        val source = AgentUpdateSource.fromId(item.optString("source").trim()) ?: return null
        val spec = AgentUpdateSpec(
            source = source,
            repo = item.optString("repo").trim(),
            asset = item.optString("asset").trim(),
        )
        // A release feed without its coordinate can never resolve a version; drop it so the
        // UI shows "no update source" instead of a check that always fails.
        val usable = when (source) {
            AgentUpdateSource.NPM, AgentUpdateSource.PYPI -> true
            AgentUpdateSource.GITHUB_RELEASE -> spec.repo.contains('/') && spec.asset.isNotBlank()
        }
        return spec.takeIf { usable }
    }

    fun load(context: Context): List<AgentDefinition> {
        val json = runCatching {
            context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return emptyList()
        return parse(json)
    }
}
