package com.pocket.dev.model

import java.time.Instant
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

enum class ProviderProtocol { CLAUDE_LOGIN, ANTHROPIC, ANTHROPIC_GATEWAY, OPENROUTER, OPENAI_RESPONSES, OPENAI_CHAT, FREELLM_API }

enum class ProviderKind(
    val title: String,
    val subtitle: String,
    val protocol: ProviderProtocol,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val experimental: Boolean = false,
    val fixedBaseUrl: Boolean = false,
    val fixedProtocol: Boolean = false,
) {
    CLAUDE("Claude subscription", "Pro, Max, Team or Enterprise", ProviderProtocol.CLAUDE_LOGIN, "", "default"),
    ANTHROPIC("Anthropic API", "Usage billed through Console", ProviderProtocol.ANTHROPIC, "https://api.anthropic.com", "claude-sonnet-4-6"),
    LLM_ROUTER("OpenRouter", "Use your OpenRouter API key", ProviderProtocol.OPENROUTER, "https://openrouter.ai/api", "~anthropic/claude-sonnet-latest"),
    DEEPSEEK("DeepSeek", "Use your DeepSeek API key", ProviderProtocol.ANTHROPIC_GATEWAY, "https://api.deepseek.com/anthropic", "deepseek-v4-flash"),
    KIMI("Kimi", "Anthropic-compatible endpoint", ProviderProtocol.ANTHROPIC_GATEWAY, "https://api.moonshot.ai/anthropic", "kimi-k2.6", true),
    OPENCODE_ZEN(
        "OpenCode Zen",
        "Models through the OpenCode Zen gateway",
        ProviderProtocol.OPENAI_RESPONSES,
        "https://opencode.ai/zen/v1",
        "deepseek-v4-flash",
        fixedBaseUrl = true,
        fixedProtocol = true,
    ),
    OPENCODE_GO(
        "OpenCode Go",
        "Models through the OpenCode Go subscription",
        ProviderProtocol.ANTHROPIC_GATEWAY,
        "https://opencode.ai/inference/go/anthropic",
        "deepseek-v4.1-flash",
        fixedBaseUrl = true,
        fixedProtocol = true,
    ),
    NVIDIA_NIM(
        "NVIDIA NIM",
        "OpenAI-compatible models hosted by NVIDIA",
        ProviderProtocol.OPENAI_CHAT,
        "https://integrate.api.nvidia.com/v1",
        "qwen/qwen2.5-coder-32b-instruct",
        fixedBaseUrl = true,
        fixedProtocol = true,
    ),
    FREELLMAPI(
        "FreeLLMAPI gateway",
        "All providers through one local gateway · one unified key",
        ProviderProtocol.FREELLM_API,
        "http://127.0.0.1:3001/v1",
        "auto",
        fixedProtocol = true,
    ),
    CUSTOM("Custom API", "Anthropic-compatible endpoint", ProviderProtocol.ANTHROPIC_GATEWAY, "", "", true),
}

/**
 * Coding agent engine installed in the private Linux runtime.
 * Each coding agent is installed independently on demand over the shared Core runtime.
 */
enum class AgentKind(
    val stableId: String,
    val title: String,
    val subtitle: String,
    val downloadNote: String,
    /** Guest binary file name inside the sandbox (catalog `binary`). */
    val binaryName: String,
) {
    CLAUDE_CODE(
        "claude-code",
        "Claude Code",
        "Anthropic's coding agent · broad provider support",
        "71.8 MB",
        "claude",
    ),
    ANTIGRAVITY(
        "antigravity",
        "Antigravity CLI",
        "Google's official coding agent · Google account",
        "39.9 MB",
        "antigravity",
    ),
    CODEX(
        "codex",
        "Codex",
        "OpenAI coding agent · OpenAI-compatible provider",
        "65 MB",
        "codex",
    ),
    GEMINI_CLI(
        "gemini-cli",
        "Gemini CLI",
        "Google coding agent · Gemini API key",
        "55 MB",
        "gemini",
    ),
    QWEN_CODE(
        "qwen-code",
        "Qwen Code",
        "Alibaba coding agent · OpenAI-compatible provider",
        "48 MB",
        "qwen",
    ),
    AIDER(
        "aider",
        "Aider",
        "Pair-programming agent · bring your own model",
        "35 MB",
        "aider",
    ),
    CLINE(
        "cline",
        "Cline",
        "Autonomous coding agent · API provider",
        "52 MB",
        "cline",
    ),
    OPENCODE(
        "opencode",
        "OpenCode",
        "Open-source coding agent · provider config",
        "45 MB",
        "opencode",
    ),
    GOOSE(
        "goose",
        "Goose",
        "Block coding agent · provider config",
        "62 MB",
        "goose",
    ),
    CONTINUE_CLI(
        "continue-cli",
        "Continue",
        "Open-source coding agent · API provider",
        "40 MB",
        "cn",
    ),
    ;

    companion object {
        fun fromStored(value: String?): AgentKind {
            // Legacy "deepseek-harness" (and any unknown value) falls back to CLAUDE_CODE so
            // devices upgrading from a build that had DeepSeek Harness do not crash.
            if (value == "deepseek-harness" || value.isNullOrBlank()) return CLAUDE_CODE
            return entries.firstOrNull { it.stableId == value || it.name == value } ?: CLAUDE_CODE
        }
    }
}

fun providerProtocolForAgent(profile: ProviderProfile, agent: AgentKind): ProviderProtocol =
    profile.resolvedProtocol

/**
 * Provider choices shown for the selected coding agent. OpenCode Zen is no longer offered: its
 * gateway does not permit use from third-party clients. The enum entry stays so saved profiles
 * still load; [AppPreferences.loadProvider] moves them to the agent's default provider.
 */
fun providersForAgent(agent: AgentKind): List<ProviderKind> = when (agent) {
    AgentKind.CLAUDE_CODE -> ProviderKind.entries.filterNot { it == ProviderKind.OPENCODE_ZEN }
    AgentKind.ANTIGRAVITY -> emptyList()
    // Generic catalog CLIs ride the same saved provider profiles (API key + base URL + model).
    else -> ProviderKind.entries.filterNot { it == ProviderKind.OPENCODE_ZEN }
}

data class ProviderProfile(
    val kind: ProviderKind,
    val baseUrl: String = kind.defaultBaseUrl,
    val model: String = kind.defaultModel,
    val hasSecret: Boolean = false,
    /** Comma-separated OpenRouter provider slugs, tried in order. Blank keeps automatic routing. */
    val openRouterProviderOrder: String = "",
    /** Whether OpenRouter may use providers outside [openRouterProviderOrder]. */
    val openRouterAllowFallbacks: Boolean = true,
    val customHeaders: String = "",
    /**
     * Stable identity for this saved provider (Task 8). Vault keys are stored under this id.
     * Kept at the end so positional construction in older code/tests stays valid.
     */
    val id: String = "provider-${kind.name.lowercase()}",
    /** Display name; blank falls back to [kind] title (legacy profiles have no stored name). */
    val name: String = "",
    /** User-chosen protocol for mutable kinds (mainly CUSTOM). Null = inherit [kind] protocol. */
    val protocol: ProviderProtocol? = null,
) {
    /** Effective base URL: fixed kinds always resolve to their constant, ignoring stored drift. */
    val resolvedBaseUrl: String get() = if (kind.fixedBaseUrl) kind.defaultBaseUrl else baseUrl

    /** Effective protocol: fixed kinds always use the enum protocol; otherwise the chosen one wins. */
    val resolvedProtocol: ProviderProtocol
        get() = if (kind.fixedProtocol) kind.protocol else (protocol ?: kind.protocol)

    val openRouterProviders: List<String>
        get() = openRouterProviderOrder.split(',')
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()
}

/** Serializes this profile for `provider_profiles` storage. Secrets never live here — see ApiKeyVault. */
fun ProviderProfile.toJson(): org.json.JSONObject = org.json.JSONObject().apply {
    put("id", id)
    put("kind", kind.name)
    put("name", name)
    put("baseUrl", resolvedBaseUrl)
    put("model", model)
    put("customHeaders", customHeaders)
    // Only persist a protocol override when it matters (mutable kinds), to keep JSON readable.
    if (!kind.fixedProtocol) protocol?.let { put("protocol", it.name) }
    put("openRouterProviderOrder", openRouterProviderOrder)
    put("openRouterAllowFallbacks", openRouterAllowFallbacks)
}

fun providerProfileFromJson(obj: org.json.JSONObject): ProviderProfile? {
    val kind = runCatching { ProviderKind.valueOf(obj.optString("kind")) }.getOrNull() ?: return null
    val storedProtocol = runCatching { ProviderProtocol.valueOf(obj.optString("protocol")) }.getOrNull()
    return ProviderProfile(
        id = obj.optString("id").ifBlank { "provider-${kind.name.lowercase()}" },
        kind = kind,
        name = obj.optString("name"),
        baseUrl = obj.optString("baseUrl", kind.defaultBaseUrl).ifBlank { kind.defaultBaseUrl },
        model = obj.optString("model", kind.defaultModel).ifBlank { kind.defaultModel },
        customHeaders = obj.optString("customHeaders"),
        protocol = if (kind.fixedProtocol) null else storedProtocol ?: kind.protocol,
        openRouterProviderOrder = obj.optString("openRouterProviderOrder"),
        openRouterAllowFallbacks = obj.optBoolean("openRouterAllowFallbacks", true),
    )
}

/**
 * Picks the active profile id after the saved list changed (edit, reorder, delete).
 * Keeps [currentId] when it still exists so ordinary edits/reorders do not silently
 * move the active provider back to the first row; otherwise falls back to [fallbackId]
 * (or the first saved profile).
 */
fun resolveActiveProviderProfileId(
    profiles: List<ProviderProfile>,
    currentId: String?,
    fallbackId: String? = null,
): String? {
    val candidate = currentId?.takeIf { id -> profiles.any { it.id == id } }
        ?: fallbackId?.takeIf { id -> profiles.any { it.id == id } }
    return candidate ?: profiles.firstOrNull()?.id
}

/** Parses the same newline-delimited HTTP header format that Claude Code accepts. */
internal fun parseCustomProviderHeaders(text: String): Map<String, String>? {
    val headers = linkedMapOf<String, String>()
    val names = mutableSetOf<String>()
    val headerName = Regex("[!#\$%&'*+.^_`|~0-9A-Za-z-]+")
    for (line in text.lineSequence().filter(String::isNotBlank)) {
        val separator = line.indexOf(':')
        if (separator <= 0) return null
        val name = line.substring(0, separator).trim()
        val value = line.substring(separator + 1).trim(' ', '\t')
        if (!headerName.matches(name) || value.isEmpty() ||
            value.any { it != '\t' && it !in ' '..'~' } ||
            !names.add(name.lowercase(Locale.ROOT))
        ) return null
        headers[name] = value
    }
    return headers
}

data class Project(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String,
    val language: String,
    val slug: String = projectSlug(name),
    val rootPath: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
) {
    val formattedUpdatedAt: String
        get() {
            val diff = System.currentTimeMillis() - updatedAtMillis
            val seconds = diff / 1000
            val minutes = seconds / 60
            val hours = minutes / 60
            val days = hours / 24

            return when {
                diff < 0 || seconds < 60 -> "Just now"
                minutes < 60 -> "${minutes}m ago"
                hours < 24 -> "${hours}h ago"
                days == 1L -> "Yesterday"
                days < 7 -> "${days}d ago"
                else -> {
                    val sdf = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault())
                    sdf.format(java.util.Date(updatedAtMillis))
                }
            }
        }
}

fun projectSlug(name: String): String {
    val ascii = Normalizer.normalize(name, Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.US)
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(48)
        .trimEnd('-')
    return ascii.ifBlank { "project" }
}

/**
 * Derives the on-device path for a project: /sdcard/Projects/<slug>,
 * falling back to app-private storage if external storage isn't writable.
 */
fun deriveProjectPath(slug: String, context: android.content.Context): String {
    val external = android.os.Environment.getExternalStorageDirectory()
    val projectsDir = java.io.File(external, "Projects/$slug")
    return if (projectsDir.parentFile.mkdirs() || projectsDir.parentFile.isDirectory) {
        projectsDir.absolutePath
    } else {
        java.io.File(context.filesDir, "projects/$slug").absolutePath
    }
}

data class QuickChatIdentity(val displayName: String, val slug: String)

fun generateQuickChatIdentity(usedSlugs: Set<String>, random: Random = Random.Default): QuickChatIdentity {
    val adjectives = listOf("bright", "calm", "clever", "curious", "gentle", "nimble", "quiet", "swift", "wise", "bold")
    val pioneers = listOf("turing", "lovelace", "hopper", "tesla", "curie", "ramanujan", "bose", "kalam", "faraday", "darwin")
    repeat(20) {
        val base = "${adjectives.random(random)}-${pioneers.random(random)}"
        if (base !in usedSlugs) return QuickChatIdentity(base.toDisplayName(), base)
    }
    val base = "${adjectives.random(random)}-${pioneers.random(random)}"
    val slug = generateSequence(2) { it + 1 }.map { "$base-$it" }.first { it !in usedSlugs }
    return QuickChatIdentity(slug.toDisplayName(), slug)
}

private fun String.toDisplayName(): String = split('-').joinToString(" ") { word ->
    word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
}

data class WorkspaceEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val depth: Int,
    val sizeBytes: Long = 0,
    /** Null until the directory's direct children have been counted off the UI thread. */
    val childCount: Int? = null,
)

enum class RiskLevel { SAFE, REVIEW, HIGH }

/**
 * Optional development toolchains the user can pick during onboarding.
 * Node.js, npm, Git, and Claude Code itself are always installed because the
 * agent runtime depends on them; these stacks add heavier extras on demand.
 */
enum class DevStack(
    val label: String,
    val description: String,
    val installsSummary: String,
) {
    WEB(
        "Web (JavaScript / TypeScript)",
        "Websites and web apps with HTML, CSS, and JS frameworks.",
        "Node.js and npm (already included)",
    ),
    PYTHON(
        "Python",
        "Scripts, automation, data work, and Python backends.",
        "python3, pip, venv, and build tools",
    ),
    ANDROID(
        "Android (Java / Kotlin)",
        "Build Android app projects and install them directly on this phone.",
        "JDK 17, ARM64 Android SDK 36, Build Tools 35, Gradle 8.14.3, and an offline Maven cache",
    ),
    CPP(
        "C / C++",
        "Fast compiled programs, algorithms, and systems code.",
        "gcc, g++, make, cmake, gdb",
    ),
    PHP(
        "PHP",
        "Websites and apps with PHP — classic sites and Laravel projects.",
        "php-cli, common extensions, and Composer",
    ),
}

data class ToolRequest(
    val approvalId: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val toolName: String,
    val explanation: String,
    val affectedPaths: List<String> = emptyList(),
    val commandPreview: String? = null,
    val risk: RiskLevel,
)

sealed interface RuntimeEvent {
    val sessionId: String

    data class SessionStarted(override val sessionId: String) : RuntimeEvent
    data class AssistantDelta(override val sessionId: String, val text: String) : RuntimeEvent
    data class ReasoningProgress(override val sessionId: String, val estimatedTokens: Int) : RuntimeEvent
    data class ReasoningSummary(
        override val sessionId: String,
        val summary: String,
        val blockId: Long,
        val startsNewBlock: Boolean = false,
        val isFinal: Boolean = false,
    ) : RuntimeEvent
    data class ToolStarted(
        override val sessionId: String,
        val toolName: String,
        val detail: String,
    ) : RuntimeEvent
    data class ToolProgress(
        override val sessionId: String,
        val toolName: String,
        val detail: String,
    ) : RuntimeEvent
    data class RuntimeLog(
        override val sessionId: String,
        val title: String,
        val detail: String,
    ) : RuntimeEvent
    data class ToolRequested(override val sessionId: String, val request: ToolRequest) : RuntimeEvent
    data class ToolApproved(override val sessionId: String, val approvalId: String) : RuntimeEvent
    data class ToolRejected(override val sessionId: String, val approvalId: String) : RuntimeEvent
    data class ToolCompleted(override val sessionId: String, val toolName: String, val summary: String) : RuntimeEvent
    data class FilesChanged(override val sessionId: String, val changes: List<ChangeItem>) : RuntimeEvent {
        val paths: List<String> get() = changes.map { it.path }
    }
    data class PreviewStarted(override val sessionId: String, val url: String) : RuntimeEvent
    data class SessionCompleted(override val sessionId: String) : RuntimeEvent
    data class SessionFailed(override val sessionId: String, val reason: String) : RuntimeEvent
    data class TeamWorkerReport(
        override val sessionId: String,
        val teamId: String,
        val workerName: String,
        val task: String,
        val report: String,
        val succeeded: Boolean,
    ) : RuntimeEvent
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val fromUser: Boolean,
    val text: String,
    val createdAt: Instant = Instant.now(),
    val attachments: List<ChatAttachment> = emptyList(),
    val workItems: List<ActivityItem> = emptyList(),
    val workedMillis: Long = 0L,
)

data class ChatAttachment(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
)

data class ProjectChat(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New chat",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

enum class DiffLineType { CONTEXT, ADDITION, DELETION, INFO }

data class DiffLine(
    val type: DiffLineType,
    val text: String,
    val oldLine: Int? = null,
    val newLine: Int? = null,
)

data class ChangeItem(
    val path: String,
    val additions: Int,
    val deletions: Int,
    val diffLines: List<DiffLine> = emptyList(),
    val binary: Boolean = false,
    val accepted: Boolean? = null,
)

data class ActivityItem(
    val title: String,
    val detail: String,
    val isComplete: Boolean = true,
    val isCommand: Boolean = false,
)
