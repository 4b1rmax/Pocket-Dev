package com.pocket.dev.network

import org.json.JSONArray
import org.json.JSONObject

/** One provider key row as shown in the FreeLLMAPI dashboard. */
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
 * Lenient parsers for the stock FreeLLMAPI admin API responses. The app no
 * longer logs in with seeded credentials — the user signs in through the
 * stock web dashboard — so no session or credential handling lives here.
 */
object FreeLlmAdminClient {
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
