package com.pocket.dev.network

import android.content.Context
import com.pocket.dev.data.ApiKeyVault
import com.pocket.dev.freellmapi.FreeLlmServerManager
import com.pocket.dev.freellmapi.FREE_LLM_ADMIN_EMAIL
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One provider key row as shown in the Pocket Dev FreeLLMAPI dashboard. */
data class FreeLlmKeyRow(
    val id: Long,
    val platform: String,
    val label: String,
    val enabled: Boolean,
    val maskedKey: String,
    val status: String,
    val modelsAvailable: Int,
)

/** One selectable provider platform (from the server's provider catalog). */
data class FreeLlmPlatformOption(
    val platform: String,
    val name: String,
    val keyless: Boolean,
    val kind: String = "chat",
)

/** Headline usage numbers from the stock server's `/api/analytics/summary`. */
data class FreeLlmUsageSummary(
    val totalRequests: Int,
    val successRate: Double,
    val totalInputTokens: Long,
    val totalOutputTokens: Long,
    val avgLatencyMs: Int,
    val lifetimeTotalRequests: Long,
)

/**
 * Admin client for the in-sandbox FreeLLMAPI server (stock REST API under
 * /api). Session token is kept in the encrypted vault; when it expires the
 * client logs in again with the seeded dashboard admin created at first boot.
 */
class FreeLlmAdminClient(
    context: Context,
    private val baseUrl: String = FreeLlmServerManager.HOST_URL,
) {
    private val appContext = context.applicationContext
    private val vault = ApiKeyVault(appContext)
    private val manager = FreeLlmServerManager(appContext)

    suspend fun status(): JSONObject? = withContext(Dispatchers.IO) {
        request("GET", "/api/auth/status", authorized = false)?.second
    }

    suspend fun loginWithSeededAdmin(): String? = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("email", FREE_LLM_ADMIN_EMAIL)
            .put("password", manager.adminPassword())
            .toString()
        val token = request("POST", "/api/auth/login", body)?.second?.optString("token").orEmpty()
        token.takeIf(String::isNotBlank)?.also { vault.put(SESSION_KEY, it) }
    }

    /** Valid cached session token, or a fresh seeded-admin login. */
    suspend fun ensureSession(): String? = withContext(Dispatchers.IO) {
        val cached = vault.get(SESSION_KEY)?.takeIf(String::isNotBlank)
        if (cached != null && request("GET", "/api/auth/me", token = cached) != null) return@withContext cached
        loginWithSeededAdmin()
    }

    suspend fun listKeys(): List<FreeLlmKeyRow> = withContext(Dispatchers.IO) {
        val token = ensureSession() ?: return@withContext emptyList()
        val body = request("GET", "/api/keys", token = token)?.second ?: return@withContext emptyList()
        parseKeyRows(body)
    }

    suspend fun listPlatforms(): List<FreeLlmPlatformOption> = withContext(Dispatchers.IO) {
        val token = ensureSession() ?: return@withContext emptyList()
        val body = request("GET", "/api/keys/providers", token = token)?.second
            ?: return@withContext emptyList()
        parsePlatforms(body)
    }

    suspend fun addKey(platform: String, key: String, label: String): Boolean = withContext(Dispatchers.IO) {
        val token = ensureSession() ?: return@withContext false
        val body = JSONObject()
            .put("platform", platform)
            .put("key", key)
            .put("label", label)
            .toString()
        request("POST", "/api/keys", body, token)?.first in 200..299
    }

    suspend fun deleteKey(id: Long): Boolean = withContext(Dispatchers.IO) {
        val token = ensureSession() ?: return@withContext false
        request("DELETE", "/api/keys/$id", token = token)?.first in 200..299
    }

    suspend fun setPlatformEnabled(platform: String, enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        val token = ensureSession() ?: return@withContext false
        val body = JSONObject().put("enabled", enabled).toString()
        request("PATCH", "/api/keys/platform/$platform", body, token)?.first in 200..299
    }

    /** The unified key agents present to the gateway (Settings → API key). */
    suspend fun unifiedKey(): String? = withContext(Dispatchers.IO) {
        val token = ensureSession() ?: return@withContext null
        request("GET", "/api/settings/api-key", token = token)?.second
            ?.optString("apiKey")?.takeIf(String::isNotBlank)
    }

    /**
     * Usage totals for the dashboard. `range` follows the stock server's
     * accepted windows (24h / 7d / 30d / all); the default matches its own.
     */
    suspend fun usage(range: String = "7d"): FreeLlmUsageSummary? = withContext(Dispatchers.IO) {
        val token = ensureSession() ?: return@withContext null
        val body = request("GET", "/api/analytics/summary?range=$range", token = token)?.second
            ?: return@withContext null
        parseUsage(body)
    }

    private fun request(
        method: String,
        path: String,
        body: String? = null,
        token: String? = null,
        authorized: Boolean = true,
    ): Pair<Int, JSONObject?>? = runCatching {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 20_000
            requestMethod = method
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            if (authorized && !token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) doOutput = true
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.readText().orEmpty()
            code to runCatching { JSONObject(text) }.getOrNull()
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    companion object {
        const val SESSION_KEY = "freellmapi-session"

        /** Parses `GET /api/keys` rows leniently (field names mirror the stock server). */
        internal fun parseKeyRows(body: JSONObject): List<FreeLlmKeyRow> {
            val array = body.optJSONArray("keys") ?: JSONArray()
            return (0 until array.length()).mapNotNull { index ->
                val row = array.optJSONObject(index) ?: return@mapNotNull null
                FreeLlmKeyRow(
                    id = row.optLong("id"),
                    platform = row.optString("platform"),
                    label = row.optString("label"),
                    enabled = row.optBoolean("enabled", true),
                    maskedKey = row.optString("maskedKey"),
                    status = row.optString("status"),
                    modelsAvailable = row.optInt("modelsAvailable"),
                )
            }
        }

        /** Parses `GET /api/keys/providers` leniently across envelope shapes. */
        internal fun parsePlatforms(body: JSONObject): List<FreeLlmPlatformOption> {
            val array = body.optJSONArray("providers") ?: body.optJSONArray("platforms")
                ?: body.optJSONArray("data") ?: JSONArray()
            return (0 until array.length()).mapNotNull { index ->
                val row = array.optJSONObject(index) ?: return@mapNotNull null
                val platform = row.optString("platform").ifBlank { row.optString("id") }
                if (platform.isBlank()) return@mapNotNull null
                FreeLlmPlatformOption(
                    platform = platform,
                    name = row.optString("name").ifBlank { platform },
                    keyless = row.optBoolean("keyless", false),
                    kind = row.optString("kind", "chat").ifBlank { "chat" },
                )
            }
        }

        /** Parses `/api/analytics/summary` headline totals. */
        internal fun parseUsage(body: JSONObject): FreeLlmUsageSummary = FreeLlmUsageSummary(
            totalRequests = body.optInt("totalRequests"),
            successRate = body.optDouble("successRate", 0.0),
            totalInputTokens = body.optLong("totalInputTokens"),
            totalOutputTokens = body.optLong("totalOutputTokens"),
            avgLatencyMs = body.optInt("avgLatencyMs"),
            lifetimeTotalRequests = body.optLong("lifetimeTotalRequests"),
        )
    }
}
