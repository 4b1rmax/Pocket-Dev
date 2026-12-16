package com.pocket.dev.freellmapi

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeLlmServerManagerTest {
    @Test
    fun seedConfig_seedsOnlyBuiltInFreeProvidersAndNoAdmin() {
        val json = JSONObject(freeLlmSeedConfigJson())
        assertFalse("no preset dashboard admin", json.has("admin"))

        val keys = json.getJSONArray("keys")
        val enabled = mutableListOf<String>()
        val disabled = mutableListOf<String>()
        for (index in 0 until keys.length()) {
            val row = keys.getJSONObject(index)
            val platform = row.getString("platform")
            if (row.optBoolean("enabled", true)) enabled.add(platform) else disabled.add(platform)
            if (platform in BUILT_IN_FREE_PLATFORMS) {
                assertTrue(row.optBoolean("enabled", true))
                // Keyless sentinel rows: no key material is seeded for any platform.
                assertFalse(row.has("key"))
            }
        }
        assertEquals(listOf("kilo", "ovh", "aihorde", "halx", "aisense"), enabled)
        // Stock auto-defaults would enable other keyless platforms; keep them disabled.
        assertTrue(disabled.isNotEmpty())
        assertFalse(disabled.any { it in BUILT_IN_FREE_PLATFORMS })
    }

    @Test
    fun serverEnvironment_bindsLoopbackOnlyAndServesStockDashboard() {
        val env = freeLlmServerEnvironment(encryptionKeyHex = "a".repeat(64))
        assertEquals("127.0.0.1", env["HOST"])
        assertEquals("3001", env["PORT"])
        assertEquals("a".repeat(64), env["ENCRYPTION_KEY"])
        assertEquals("/opt/freellmapi/freellmapi.db", env["FREEAPI_DB_PATH"])
        assertEquals("/opt/freellmapi/client", env["CLIENT_DIST"])
        val seeded = JSONObject(env["FREEAPI_CONFIG_JSON"].orEmpty())
        assertFalse(seeded.has("admin"))
        // 5 built-in keyless providers + 5 stock auto-default platforms pinned off.
        assertEquals(10, seeded.getJSONArray("keys").length())
    }
}
