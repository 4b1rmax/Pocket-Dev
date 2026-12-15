package com.pocket.dev.freellmapi

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeLlmServerManagerTest {
    @Test
    fun seedConfig_createsAdminAndOnlyBuiltInFreeProviders() {
        val json = JSONObject(freeLlmSeedConfigJson("admin@pocket.dev", "password-123456"))
        val admin = json.getJSONObject("admin")
        assertEquals("admin@pocket.dev", admin.getString("email"))
        assertEquals("password-123456", admin.getString("password"))

        val keys = json.getJSONArray("keys")
        val platforms = (0 until keys.length()).map { keys.getJSONObject(it).getString("platform") }
        assertEquals(listOf("kilo", "ovh", "aihorde", "halx", "aisense"), platforms)
        // Keyless sentinel rows: no key material is seeded for any platform.
        for (index in 0 until keys.length()) {
            assertTrue(!keys.getJSONObject(index).has("key"))
        }
    }

    @Test
    fun serverEnvironment_bindsLoopbackOnly() {
        val env = freeLlmServerEnvironment(
            encryptionKeyHex = "a".repeat(64),
            adminEmail = "admin@pocket.dev",
            adminPassword = "password-123456",
        )
        assertEquals("127.0.0.1", env["HOST"])
        assertEquals("3001", env["PORT"])
        assertEquals("a".repeat(64), env["ENCRYPTION_KEY"])
        assertEquals("/opt/freellmapi/freellmapi.db", env["FREEAPI_DB_PATH"])
        val seeded = JSONObject(env["FREEAPI_CONFIG_JSON"].orEmpty())
        assertEquals(5, seeded.getJSONArray("keys").length())
    }
}
