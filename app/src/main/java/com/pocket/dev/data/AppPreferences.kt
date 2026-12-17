package com.pocket.dev.data

import android.content.Context
import com.pocket.dev.model.AgentKind
import com.pocket.dev.model.ChatMessage
import com.pocket.dev.model.ChatAttachment
import com.pocket.dev.model.Project
import com.pocket.dev.model.ProjectChat
import com.pocket.dev.model.ProviderKind
import com.pocket.dev.model.ProviderProfile
import com.pocket.dev.model.ProviderProtocol
import com.pocket.dev.model.Team
import com.pocket.dev.model.projectSlug
import com.pocket.dev.model.providerProfileFromJson
import com.pocket.dev.model.resolveActiveProviderProfileId
import com.pocket.dev.model.teamFromJson
import com.pocket.dev.model.toJson
import com.pocket.dev.model.providersForAgent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

private const val CLAUDE_CUSTOM_HEADERS_ID = "claude_custom_provider_headers"

class AppPreferences(private val context: Context) {
    private val preferences = context.getSharedPreferences("pocket_preferences", Context.MODE_PRIVATE)

    var onboardingComplete: Boolean
        get() = preferences.getBoolean("onboarding_complete", false)
        set(value) { preferences.edit().putBoolean("onboarding_complete", value).apply() }

    var runtimeSetupComplete: Boolean
        get() = preferences.getBoolean("runtime_setup_complete", false)
        set(value) { preferences.edit().putBoolean("runtime_setup_complete", value).apply() }

    var backgroundSetupComplete: Boolean
        get() = preferences.getBoolean("background_setup_complete", false)
        set(value) { preferences.edit().putBoolean("background_setup_complete", value).apply() }

    /** Coding agent engine the user picked during setup. Absent = pre-agent-choice install → Claude. */
    var agentKind: String
        get() = preferences.getString("agent_kind", AgentKind.CLAUDE_CODE.stableId) ?: AgentKind.CLAUDE_CODE.stableId
        set(value) { preferences.edit().putString("agent_kind", value).apply() }

    /** Agent chosen for the initial runtime installation; used as the leading UI tab. */
    var primaryAgentKind: String
        get() = preferences.getString("primary_agent_kind", "") ?: ""
        set(value) { preferences.edit().putString("primary_agent_kind", value).apply() }

    var antigravityModel: String
        get() = preferences.getString("agent_antigravity_model", "") ?: ""
        set(value) { preferences.edit().putString("agent_antigravity_model", value).apply() }

    var antigravityEffort: String
        get() = preferences.getString("agent_antigravity_effort", "high") ?: "high"
        set(value) { preferences.edit().putString("agent_antigravity_effort", value).apply() }

    /** Raw MCP server configuration ({"mcpServers": {...}}) passed to Claude Code (#78). */
    var mcpServersJson: String
        get() = preferences.getString("agent_mcp_servers_json", "").orEmpty()
        set(value) { preferences.edit().putString("agent_mcp_servers_json", value).apply() }

    /** Models the signed-in account offered on the last `agy models` run, in agy's order. */
    var antigravityModels: List<String>
        get() = preferences.getString("agent_antigravity_models", "").orEmpty()
            .split('\n').map(String::trim).filter(String::isNotEmpty)
        set(value) { preferences.edit().putString("agent_antigravity_models", value.joinToString("\n")).apply() }

    var antigravityModelsRefreshedMillis: Long
        get() = preferences.getLong("agent_antigravity_models_refreshed", 0L)
        set(value) { preferences.edit().putLong("agent_antigravity_models_refreshed", value).apply() }

    fun clearAntigravityModelCache() {
        preferences.edit()
            .remove("agent_antigravity_model")
            .remove("agent_antigravity_models")
            .remove("agent_antigravity_models_refreshed")
            .apply()
    }

    var antigravitySignedIn: Boolean
        get() = preferences.getBoolean("agent_antigravity_signed_in", false)
        set(value) { preferences.edit().putBoolean("agent_antigravity_signed_in", value).apply() }

    var antigravityAccountEmail: String
        get() = preferences.getString("agent_antigravity_account_email", "") ?: ""
        set(value) { preferences.edit().putString("agent_antigravity_account_email", value).apply() }

    /** Whether the user has opened Backup & Restore since it was introduced (clears the "new" dot). */
    var backupFeatureSeen: Boolean
        get() = preferences.getBoolean("backup_feature_seen", false)
        set(value) { preferences.edit().putBoolean("backup_feature_seen", value).apply() }

    var githubLogin: String
        get() = preferences.getString("github_login", "") ?: ""
        set(value) { preferences.edit().putString("github_login", value).apply() }

    fun saveAgentConversation(agent: AgentKind, projectId: String, chatId: String, conversationId: String?) {
        val key = agentConversationKey(agent, projectId, chatId)
        preferences.edit().apply {
            if (conversationId.isNullOrBlank()) remove(key) else putString(key, conversationId)
        }.commit()
    }

    fun loadAgentConversation(agent: AgentKind, projectId: String, chatId: String): String? =
        preferences.getString(agentConversationKey(agent, projectId, chatId), null)

    fun clearAgentConversations(agent: AgentKind) {
        val stable = agent.stableId
        val keys = preferences.all.keys.filter { key ->
            key.startsWith("agent_conversation_${stable}_") ||
                key.startsWith("agent_conversation_v2_${stable}_")
        }
        if (keys.isEmpty()) return
        preferences.edit().apply { keys.forEach(::remove) }.apply()
    }

    private fun agentConversationKey(agent: AgentKind, projectId: String, chatId: String): String {
        // Antigravity v2 sessions are created with an explicit CLI project so
        // old default-project conversations cannot redirect writes to scratch.
        val version = if (agent == AgentKind.ANTIGRAVITY) "v2_" else ""
        return "agent_conversation_${version}${agent.stableId}_${projectId}_$chatId"
    }

    var themeMode: String
        get() = preferences.getString("theme_mode", "dark") ?: "dark"
        set(value) { preferences.edit().putString("theme_mode", value).apply() }

    var legacySeededCredentialRemoved: Boolean
        get() = preferences.getBoolean("legacy_seeded_credential_removed", false)
        set(value) { preferences.edit().putBoolean("legacy_seeded_credential_removed", value).apply() }

    var testProviderDefaultsVersion: Int
        get() = preferences.getInt("test_provider_defaults_version", 0)
        set(value) { preferences.edit().putInt("test_provider_defaults_version", value).apply() }

    var lastAppUpdateCheckMillis: Long
        get() = preferences.getLong("last_app_update_check_millis", 0L)
        set(value) { preferences.edit().putLong("last_app_update_check_millis", value).apply() }

    /**
     * Debug-only manifest URL override. Empty in release builds; populated via
     * Settings → Update channel in debug builds so a local server (exposed via
     * Cloudflare Tunnel or ngrok) can be tested without publishing a release.
     */
    var debugUpdateManifestUrl: String
        get() = preferences.getString("debug_update_manifest_url", "") ?: ""
        set(value) { preferences.edit().putString("debug_update_manifest_url", value).apply() }

    /** Development stacks the user picked during onboarding (names of DevStack). */
    var selectedDevStacks: Set<String>
        get() {
            val raw = preferences.getString("selected_dev_stacks", null) ?: return emptySet()
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.toSet()
            }.getOrDefault(emptySet())
        }
        set(value) {
            val arr = JSONArray()
            value.sorted().forEach(arr::put)
            preferences.edit().putString("selected_dev_stacks", arr.toString()).apply()
        }


    /** Every portable setting, typed, for backups. Device-only state stays out. */
    fun exportAll(): JSONObject {
        val result = JSONObject()
        preferences.all.forEach { (key, value) ->
            if (key in DEVICE_ONLY_KEYS || value == null) return@forEach
            val (type, encoded) = when (value) {
                is Boolean -> "bool" to value
                is Int -> "int" to value
                is Long -> "long" to value
                is Float -> "float" to value.toDouble()
                is String -> "string" to value
                is Set<*> -> "set" to JSONArray(value.filterIsInstance<String>())
                else -> return@forEach
            }
            result.put(key, JSONObject().put("t", type).put("v", encoded))
        }
        return result
    }

    /** Replaces portable settings with [backup] while keeping this device's install state. */
    fun importAll(backup: JSONObject) {
        val kept = preferences.all.filterKeys { it in DEVICE_ONLY_KEYS }
        val editor = preferences.edit().clear()
        kept.forEach { (key, value) -> editor.putTyped(key, value) }
        backup.keys().forEach { key ->
            if (key in DEVICE_ONLY_KEYS) return@forEach
            val item = backup.optJSONObject(key) ?: return@forEach
            when (item.optString("t")) {
                "bool" -> editor.putBoolean(key, item.optBoolean("v"))
                "int" -> editor.putInt(key, item.optInt("v"))
                "long" -> editor.putLong(key, item.optLong("v"))
                "float" -> editor.putFloat(key, item.optDouble("v").toFloat())
                "string" -> editor.putString(key, item.optString("v"))
                "set" -> item.optJSONArray("v")?.let { array ->
                    editor.putStringSet(key, (0 until array.length()).map(array::optString).toSet())
                }
            }
        }
        editor.commit()
    }

    private fun android.content.SharedPreferences.Editor.putTyped(key: String, value: Any?) {
        when (value) {
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Float -> putFloat(key, value)
            is String -> putString(key, value)
            is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
        }
    }

    fun saveProvider(profile: ProviderProfile, agent: AgentKind? = null) {
        val editor = preferences.edit()
            .putString("provider_kind", profile.kind.name)
            .putString("provider_base_url", profile.baseUrl)
            .putString("provider_model", profile.model)
            .putString("provider_openrouter_order", profile.openRouterProviderOrder)
            .putBoolean("provider_openrouter_allow_fallbacks", profile.openRouterAllowFallbacks)
        if (agent != null) {
            val prefix = providerPrefix(agent)
            editor
                .putString("${prefix}kind", profile.kind.name)
                .putString("${prefix}base_url", profile.baseUrl)
                .putString("${prefix}model", profile.model)
                .putString("${prefix}openrouter_order", profile.openRouterProviderOrder)
                .putBoolean("${prefix}openrouter_allow_fallbacks", profile.openRouterAllowFallbacks)
        }
        editor.apply()
    }

    fun saveClaudeCustomHeaders(vault: ApiKeyVault, profile: ProviderProfile) {
        if (profile.customHeaders.isBlank()) {
            vault.remove(CLAUDE_CUSTOM_HEADERS_ID)
        } else {
            val value = "${profile.resolvedBaseUrl.trim().trimEnd('/')}\n${profile.customHeaders}"
            vault.put(CLAUDE_CUSTOM_HEADERS_ID, java.util.Base64.getUrlEncoder().encodeToString(value.toByteArray()))
        }
    }

    private fun loadClaudeCustomHeaders(vault: ApiKeyVault, baseUrl: String): String {
        val encoded = vault.get(CLAUDE_CUSTOM_HEADERS_ID) ?: return ""
        val decoded = runCatching { java.util.Base64.getUrlDecoder().decode(encoded).decodeToString() }
            .getOrDefault("")
        val prefix = "${baseUrl.trim().trimEnd('/')}\n"
        return if (decoded.startsWith(prefix)) decoded.removePrefix(prefix) else ""
    }

    fun loadProvider(vault: ApiKeyVault, agent: AgentKind? = null): ProviderProfile {
        val prefix = agent?.let(::providerPrefix)
        val hasAgentProfile = prefix != null && preferences.contains("${prefix}kind")
        val sourcePrefix = if (hasAgentProfile) prefix.orEmpty() else "provider_"
        val storedKind = runCatching {
            ProviderKind.valueOf(preferences.getString("${sourcePrefix}kind", null).orEmpty())
        }.getOrNull()
        val storedBaseUrl = storedKind?.let {
            preferences.getString("${sourcePrefix}base_url", it.defaultBaseUrl) ?: it.defaultBaseUrl
        }.orEmpty()
        val storedModel = storedKind?.let {
            preferences.getString("${sourcePrefix}model", it.defaultModel) ?: it.defaultModel
        }.orEmpty()
        val kind = when {
            agent == null -> storedKind ?: ProviderKind.ANTHROPIC
            storedKind != null && storedKind in providersForAgent(agent) -> storedKind
            else -> ProviderKind.ANTHROPIC
        }
        val useStoredValues = storedKind == kind
        val savedModel = if (useStoredValues) {
            preferences.getString("${sourcePrefix}model", kind.defaultModel) ?: kind.defaultModel
        } else {
            kind.defaultModel
        }
        // DeepSeek retired its legacy alias. Migrate only DeepSeek profiles so
        // custom and gateway providers keep their independently selected model.
        val model = if (
            kind == ProviderKind.DEEPSEEK &&
            savedModel in setOf("deepseek-chat", "deepseek-reasoner")
        ) {
            kind.defaultModel.also {
                preferences.edit().putString("${sourcePrefix}model", it).apply()
            }
        } else {
            savedModel
        }
        val baseUrl = if (useStoredValues) {
            preferences.getString("${sourcePrefix}base_url", kind.defaultBaseUrl) ?: kind.defaultBaseUrl
        } else {
            kind.defaultBaseUrl
        }
        return ProviderProfile(
            kind = kind,
            baseUrl = baseUrl,
            customHeaders = if (agent == AgentKind.CLAUDE_CODE && kind == ProviderKind.CUSTOM) {
                loadClaudeCustomHeaders(vault, baseUrl)
            } else {
                ""
            },
            model = model,
            hasSecret = vault.contains(kind.name),
            openRouterProviderOrder = if (useStoredValues) {
                preferences.getString("${sourcePrefix}openrouter_order", "").orEmpty()
            } else {
                ""
            },
            openRouterAllowFallbacks = if (useStoredValues) {
                preferences.getBoolean("${sourcePrefix}openrouter_allow_fallbacks", true)
            } else {
                true
            },
        )
    }

    private fun providerPrefix(agent: AgentKind): String = "provider_${agent.stableId.replace('-', '_')}_"

    // ---- Task 8: unlimited provider profiles (ordered = failover order) ----

    private fun providerProfilesKey(agent: AgentKind): String =
        "provider_profiles_${agent.stableId.replace('-', '_')}"

    fun saveProviderProfiles(agent: AgentKind, profiles: List<ProviderProfile>) {
        val arr = JSONArray()
        profiles.forEach { arr.put(it.toJson()) }
        preferences.edit().putString(providerProfilesKey(agent), arr.toString()).apply()
        // Only reset the active profile when it no longer exists. Editing or reordering
        // must not silently switch the user's active provider back to the first row.
        val active = resolveActiveProviderProfileId(profiles, loadActiveProviderProfileId(agent))
        saveActiveProviderProfileId(agent, active)
    }

    fun saveActiveProviderProfileId(agent: AgentKind, profileId: String?) {
        val key = activeProviderProfileKey(agent)
        if (profileId.isNullOrBlank()) {
            preferences.edit().remove(key).apply()
        } else {
            preferences.edit().putString(key, profileId).apply()
        }
    }

    fun loadActiveProviderProfileId(agent: AgentKind): String? =
        preferences.getString(activeProviderProfileKey(agent), null)

    private fun activeProviderProfileKey(agent: AgentKind): String =
        "active_provider_profile_${agent.stableId.replace('-', '_')}"

    /**
     * Stored profiles in saved order, annotated with `hasSecret` from the vault.
     * First call after an update migrates the legacy single provider (if it has a
     * saved secret) into this array — secrets move from `kind.name` to the
     * profile id; the old vault pool is left in place as a safe fallback copy.
     */
    fun loadProviderProfiles(agent: AgentKind, vault: ApiKeyVault): List<ProviderProfile> {
        val key = providerProfilesKey(agent)
        val raw = preferences.getString(key, null)
        val parsed = if (raw != null) {
            runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::providerProfileFromJson) }
            }.getOrDefault(emptyList())
        } else {
            migrateLegacyProvider(agent, vault)
        }
        return parsed.map { profile ->
            profile.copy(
                hasSecret = vault.list(profile.id).isNotEmpty() ||
                    vault.list(profile.kind.name).isNotEmpty(),
            )
        }
    }

    /**
     * Builds the first `provider_profiles` entry from the legacy single-provider prefs.
     * Returns empty when the user never saved a provider — onboarding supplies the first one.
     */
    private fun migrateLegacyProvider(agent: AgentKind, vault: ApiKeyVault): List<ProviderProfile> {
        val legacy = loadProvider(vault, agent)
        if (!legacy.hasSecret) return emptyList()
        // Carry the legacy per-kind API keys over to the stable profile id.
        // Skipped for CUSTOM: that per-kind pool was removed in an earlier cleanup.
        if (legacy.kind != ProviderKind.CUSTOM && vault.list(legacy.id).isEmpty()) {
            val legacyCredentials = vault.credentials(legacy.kind.name)
            legacyCredentials.forEach { credential ->
                runCatching { vault.add(legacy.id, credential.name, credential.secret) }
            }
            val activeLegacy = legacyCredentials.firstOrNull { it.isActive }
            val migratedActive = vault.list(legacy.id).firstOrNull { it.name == activeLegacy?.name }
            if (migratedActive != null) vault.activate(legacy.id, migratedActive.id)
        }
        val migrated = legacy.copy(
            name = legacy.kind.title,
            protocol = if (agent == AgentKind.CLAUDE_CODE && legacy.kind == ProviderKind.CUSTOM) {
                ProviderProtocol.ANTHROPIC_GATEWAY
            } else {
                legacy.kind.protocol
            },
        )
        saveProviderProfiles(agent, listOf(migrated))
        return listOf(migrated)
    }

    /** Imports a full provider pool (old vault keyspace `kind.name` is preserved by caller when needed). */
    fun hasProviderProfiles(agent: AgentKind): Boolean =
        preferences.getString(providerProfilesKey(agent), null) != null

    fun saveTeams(teams: List<Team>) {
        val arr = JSONArray()
        teams.forEach { arr.put(it.toJson()) }
        preferences.edit().putString("teams_json", arr.toString()).apply()
    }

    /** SAF tree URI granted for the Storage/Documents panels (Task 10). Empty = not granted yet. */
    var storageTreeUri: String
        get() = preferences.getString("storage_tree_uri", "").orEmpty()
        set(value) { preferences.edit().putString("storage_tree_uri", value).apply() }

    fun loadTeams(): List<Team> {
        val raw = preferences.getString("teams_json", null) ?: return emptyList()
        var droppedEntries = false
        val list = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching { teamFromJson(arr.getJSONObject(i)) }
                    .onFailure { droppedEntries = true }
                    .getOrNull()
            }
        }.getOrElse {
            droppedEntries = true
            emptyList()
        }
        if (droppedEntries) {
            preferences.edit().putString("teams_json_corrupt_backup", raw).apply()
        }
        return list
    }

    fun saveProjects(projects: List<Project>) {
        val arr = JSONArray()
        projects.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("description", p.description)
                put("language", p.language)
                put("slug", p.slug)
                put("rootPath", p.rootPath)
                put("updatedAtMillis", p.updatedAtMillis)
            })
        }
        preferences.edit().putString("projects_json", arr.toString()).apply()
    }

    fun loadProjects(): List<Project> {
        val raw = preferences.getString("projects_json", null) ?: return emptyList()
        var needsSave = false
        var droppedEntries = false
        val list = runCatching {
            val arr = JSONArray(raw)
            val usedSlugs = mutableSetOf<String>()
            (0 until arr.length()).mapNotNull { i -> runCatching {
                val obj = arr.getJSONObject(i)
                val id = obj.getString("id")
                val name = obj.getString("name")
                if (!obj.has("kind")) needsSave = true
                val requestedSlug = obj.optString("slug").ifBlank { projectSlug(name) }
                var slug = requestedSlug
                if (!usedSlugs.add(slug)) {
                    slug = "$requestedSlug-${id.take(6)}"
                    var suffix = 2
                    while (!usedSlugs.add(slug)) slug = "$requestedSlug-${suffix++}"
                }
                if (slug != obj.optString("slug")) needsSave = true
                var millis = obj.optLong("updatedAtMillis", 0L)
                if (millis <= 0L) {
                    val workspaceDir = File(context.filesDir, "workspaces/$id")
                    millis = if (workspaceDir.exists() && workspaceDir.lastModified() > 0L) {
                        workspaceDir.lastModified()
                    } else {
                        System.currentTimeMillis() - 3600_000L
                    }
                    needsSave = true
                }
                Project(
                    id = id,
                    name = name,
                    description = obj.optString("description", ""),
                    language = obj.optString("language", ""),
                    slug = slug,
                    rootPath = obj.optString("rootPath", "").takeIf { root ->
                        root.isBlank() || (!root.startsWith('/') && !root.contains(".."))
                    } ?: "",
                    updatedAtMillis = millis,
                )
            }.onFailure { droppedEntries = true }.getOrNull() }
        }.getOrElse {
            droppedEntries = true
            emptyList()
        }

        if (droppedEntries) {
            // Keep the unreadable original so a later save can never silently destroy it.
            preferences.edit().putString("projects_json_corrupt_backup", raw).apply()
            android.util.Log.w("AppPreferences", "Skipped unreadable project entries; original kept as backup")
        }
        if (needsSave && list.isNotEmpty() && !droppedEntries) {
            saveProjects(list)
        }
        return list
    }

    private val chatsDir = File(context.filesDir, "chats").also { it.mkdirs() }

    fun saveProjectChats(projectId: String, chats: List<ProjectChat>) {
        val projectDir = File(chatsDir, projectId).also { it.mkdirs() }
        val arr = JSONArray()
        chats.forEach { chat ->
            arr.put(JSONObject().apply {
                put("id", chat.id)
                put("title", chat.title)
                put("createdAtMillis", chat.createdAtMillis)
                put("updatedAtMillis", chat.updatedAtMillis)
            })
        }
        File(projectDir, "index.json").writeText(arr.toString())
    }

    fun loadProjectChats(projectId: String): List<ProjectChat> {
        val projectDir = File(chatsDir, projectId).also { it.mkdirs() }
        val index = File(projectDir, "index.json")
        if (index.exists()) {
            val parsed = runCatching {
                val arr = JSONArray(index.readText())
                (0 until arr.length()).mapNotNull { i ->
                    runCatching {
                        val obj = arr.getJSONObject(i)
                        ProjectChat(
                            id = obj.getString("id"),
                            title = obj.optString("title", "Chat"),
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis()),
                        )
                    }.getOrNull()
                }.sortedByDescending { it.updatedAtMillis }
            }.getOrNull()
            if (parsed != null) return parsed
            // The index is unreadable: rebuild it from the chat files so conversations are not lost.
            runCatching { index.copyTo(File(projectDir, "index.json.corrupt-${System.currentTimeMillis()}")) }
            val rebuilt = rebuildChatIndex(projectDir)
            saveProjectChats(projectId, rebuilt)
            return rebuilt
        }

        // Migrate the original one-file-per-project conversation without losing it.
        val legacy = File(chatsDir, "$projectId.json")
        val legacyMessages = loadLegacyMessages(legacy)
        val now = System.currentTimeMillis()
        val chat = ProjectChat(
            id = "main",
            title = legacyMessages.firstOrNull { it.fromUser }?.text?.toChatTitle() ?: "Main chat",
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        saveProjectChats(projectId, listOf(chat))
        if (legacyMessages.isNotEmpty()) saveMessages(projectId, chat.id, legacyMessages)
        return listOf(chat)
    }

    private fun rebuildChatIndex(projectDir: File): List<ProjectChat> =
        projectDir.listFiles { file ->
            file.isFile && file.name.endsWith(".json") && file.name != "index.json" && !file.name.startsWith(".")
        }.orEmpty().map { file ->
            val id = file.name.removeSuffix(".json")
            val firstUserText = loadLegacyMessages(file).firstOrNull { it.fromUser }?.text
            ProjectChat(
                id = id,
                title = firstUserText?.toChatTitle() ?: "Recovered chat",
                createdAtMillis = file.lastModified(),
                updatedAtMillis = file.lastModified(),
            )
        }.sortedByDescending { it.updatedAtMillis }

    /** True when the project has at least one chat transcript file with content, without parsing it. */
    fun hasChatContent(projectId: String): Boolean {
        val projectDir = File(chatsDir, projectId)
        val legacy = File(chatsDir, "$projectId.json")
        if (legacy.isFile && legacy.length() > 2) return true
        return projectDir.listFiles { file ->
            file.isFile && file.name.endsWith(".json") && file.name != "index.json" &&
                !file.name.startsWith(".") && file.length() > 2
        }?.isNotEmpty() == true
    }

    @Synchronized
    fun saveMessages(projectId: String, chatId: String, messages: List<ChatMessage>) {
        val arr = JSONArray()
        messages.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("fromUser", m.fromUser)
                put("text", m.text)
                put("createdAt", m.createdAt.toString())
                put("attachments", JSONArray().apply {
                    m.attachments.forEach { attachment ->
                        put(JSONObject().apply {
                            put("id", attachment.id)
                            put("displayName", attachment.displayName)
                            put("relativePath", attachment.relativePath)
                            put("mimeType", attachment.mimeType)
                            put("sizeBytes", attachment.sizeBytes)
                        })
                    }
                })
                put("workedMillis", m.workedMillis)
                put("workItems", JSONArray().apply {
                    m.workItems.forEach { item ->
                        put(JSONObject().apply {
                            put("title", item.title)
                            put("detail", item.detail)
                            put("isComplete", item.isComplete)
                            put("isCommand", item.isCommand)
                        })
                    }
                })
            })
        }
        val projectDir = File(chatsDir, projectId).also { it.mkdirs() }
        val destination = File(projectDir, "$chatId.json")
        val temporary = File(projectDir, ".$chatId.json.tmp")
        temporary.writeText(arr.toString())
        if (!temporary.renameTo(destination)) {
            temporary.copyTo(destination, overwrite = true)
            temporary.delete()
        }
    }

    fun loadMessages(projectId: String, chatId: String): List<ChatMessage> {
        val file = File(File(chatsDir, projectId), "$chatId.json")
        return loadLegacyMessages(file)
    }

    fun deleteProjectChats(projectId: String) {
        File(chatsDir, projectId).deleteRecursively()
        File(chatsDir, "$projectId.json").delete()
    }

    private fun loadLegacyMessages(file: File): List<ChatMessage> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { i -> runCatching {
                val obj = arr.getJSONObject(i)
                ChatMessage(
                    id = obj.getString("id"),
                    fromUser = obj.getBoolean("fromUser"),
                    text = obj.getString("text"),
                    createdAt = runCatching { Instant.parse(obj.getString("createdAt")) }
                        .getOrDefault(Instant.now()),
                    attachments = obj.optJSONArray("attachments")?.let { attachments ->
                        (0 until attachments.length()).mapNotNull { index ->
                            runCatching {
                                attachments.getJSONObject(index).let { attachment ->
                                    ChatAttachment(
                                        id = attachment.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                                        displayName = attachment.getString("displayName"),
                                        relativePath = attachment.getString("relativePath"),
                                        mimeType = attachment.optString("mimeType", "application/octet-stream"),
                                        sizeBytes = attachment.optLong("sizeBytes", 0L),
                                    )
                                }
                            }.getOrNull()
                        }
                    }.orEmpty(),
                    workedMillis = obj.optLong("workedMillis", 0L),
                    workItems = obj.optJSONArray("workItems")?.let { workItems ->
                        (0 until workItems.length()).mapNotNull { index ->
                            runCatching {
                                workItems.getJSONObject(index).let { item ->
                                    com.pocket.dev.model.ActivityItem(
                                        title = item.optString("title"),
                                        detail = item.optString("detail"),
                                        isComplete = item.optBoolean("isComplete", true),
                                        isCommand = item.optBoolean("isCommand", false),
                                    )
                                }
                            }.getOrNull()
                        }
                    }.orEmpty(),
                )
            }.getOrNull() }
        }.getOrElse {
            // Keep a copy before a later save overwrites the unreadable transcript.
            runCatching { file.copyTo(File(file.parentFile, "${file.name}.corrupt-${System.currentTimeMillis()}")) }
            emptyList()
        }
    }

    private fun String.toChatTitle(): String {
        val clean = replace(Regex("\\s+"), " ").trim()
        return if (clean.length <= 42) clean else clean.take(39).trimEnd() + "…"
    }

    companion object {
        /** Install and update state that describes this phone, not the user's work. */
        val DEVICE_ONLY_KEYS = setOf(
            "runtime_setup_complete",
            "background_setup_complete",
            "last_app_update_check_millis",
            "debug_update_manifest_url",
            "test_provider_defaults_version",
            "backup_feature_seen",
        )
    }
}
