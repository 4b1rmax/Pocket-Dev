package com.pocket.dev.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderProfileTest {

    @Test
    fun testCustomProviderProtocolSelection() {
        val profile = ProviderProfile(
            kind = ProviderKind.CUSTOM,
            baseUrl = "https://custom.example.com",
            model = "custom-model",
            protocol = ProviderProtocol.OPENAI_CHAT,
            id = "test-id",
        )
        assertEquals(ProviderProtocol.OPENAI_CHAT, profile.resolvedProtocol)
        assertEquals(ProviderKind.CUSTOM, profile.kind)
        assertEquals("test-id", profile.id)
    }

    @Test
    fun testProviderProfileJsonRoundtrip() {
        val profile = ProviderProfile(
            id = "fixed-id",
            kind = ProviderKind.CUSTOM,
            name = "My gateway",
            baseUrl = "https://x.com",
            model = "m",
            protocol = ProviderProtocol.OPENAI_CHAT,
            customHeaders = "x-test: value",
        )
        val parsed = providerProfileFromJson(profile.toJson())
        assertEquals(profile.id, parsed?.id)
        assertEquals(profile.kind, parsed?.kind)
        assertEquals(profile.name, parsed?.name)
        assertEquals(profile.baseUrl, parsed?.baseUrl)
        assertEquals(profile.model, parsed?.model)
        assertEquals(profile.protocol, parsed?.protocol)
        assertEquals(profile.customHeaders, parsed?.customHeaders)
    }

    @Test
    fun testFixedKindResolvesEnumBaseUrlAndProtocol() {
        val profile = ProviderProfile(
            kind = ProviderKind.NVIDIA_NIM,
            baseUrl = "https://evil.example/",
            protocol = ProviderProtocol.ANTHROPIC,
        )
        assertEquals(ProviderKind.NVIDIA_NIM.defaultBaseUrl, profile.resolvedBaseUrl)
        assertEquals(ProviderKind.NVIDIA_NIM.protocol, profile.resolvedProtocol)
        // Fixed kinds don't persist a protocol override.
        assertNull(profile.toJson().optString("protocol").takeIf(String::isNotBlank))
    }

    @Test
    fun testLegacyProfileWithoutIdGetsDeterministicId() {
        val obj = org.json.JSONObject()
            .put("kind", "ANTHROPIC")
            .put("baseUrl", "https://api.anthropic.com")
            .put("model", "claude-sonnet-4-6")
        val parsed = providerProfileFromJson(obj)
        assertEquals("provider-anthropic", parsed?.id)
        assertEquals(ProviderProtocol.ANTHROPIC, parsed?.resolvedProtocol)
    }
}
