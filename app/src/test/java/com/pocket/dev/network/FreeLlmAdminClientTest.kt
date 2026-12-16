package com.pocket.dev.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeLlmAdminClientTest {
    @Test
    fun parseKeyRows_mapsStockShape() {
        val body = JSONObject(
            """
            {"keys":[
              {"id":7,"platform":"kilo","label":"Built-in · keyless (Pocket Dev)","enabled":true,"maskedKey":"no-•••key","status":"healthy","modelsAvailable":12},
              {"id":9,"platform":"groq","label":"mine","enabled":false,"maskedKey":"gsk-•••","status":"unknown","modelsAvailable":0}
            ]}
            """.trimIndent(),
        )
        val rows = FreeLlmAdminClient.parseKeyRows(body)
        assertEquals(2, rows.size)
        assertEquals(7L, rows[0].id)
        assertEquals("kilo", rows[0].platform)
        assertTrue(rows[0].enabled)
        assertEquals(12, rows[0].modelsAvailable)
        assertFalse(rows[1].enabled)
    }

    @Test
    fun parsePlatforms_mapsStockShape() {
        val body = JSONObject(
            """
            {"providers":[
              {"platform":"kilo","name":"Kilo Gateway","kind":"chat","keyless":true,"configured":true},
              {"platform":"tavily","name":"Tavily","kind":"search","keyless":false,"configured":false}
            ],"summary":{"total":2,"configured":1,"unconfigured":1}}
            """.trimIndent(),
        )
        val platforms = FreeLlmAdminClient.parsePlatforms(body)
        assertEquals(2, platforms.size)
        assertEquals("Kilo Gateway", platforms[0].name)
        assertTrue(platforms[0].keyless)
        assertEquals("search", platforms[1].kind)
    }

    @Test
    fun parseUsage_mapsStockSummary() {
        val body = JSONObject(
            """
            {"totalRequests":42,"successRate":97.6,"totalInputTokens":12000,
             "totalOutputTokens":3400,"avgLatencyMs":820,
             "p50LatencyMs":700,"p95LatencyMs":1900,"avgTtfbMs":310,
             "estimatedCostSavings":0.87,"pinnedRequests":5,"pinHonoredRequests":4,
             "firstRequestAt":1700000000,"lifetimeTotalRequests":1337}
            """.trimIndent(),
        )
        val usage = FreeLlmAdminClient.parseUsage(body)
        assertEquals(42, usage.totalRequests)
        assertEquals(97.6, usage.successRate, 0.001)
        assertEquals(12000L, usage.totalInputTokens)
        assertEquals(3400L, usage.totalOutputTokens)
        assertEquals(820, usage.avgLatencyMs)
        assertEquals(1337L, usage.lifetimeTotalRequests)
    }

    @Test
    fun parseUsage_emptyBodyFallsBackToZero() {
        val usage = FreeLlmAdminClient.parseUsage(JSONObject("{}"))
        assertEquals(0, usage.totalRequests)
        assertEquals(0.0, usage.successRate, 0.001)
        assertEquals(0L, usage.lifetimeTotalRequests)
    }
}
