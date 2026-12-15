package com.pocket.dev.runtime

import com.pocket.dev.model.ProviderKind
import com.pocket.dev.model.ProviderProfile
import org.junit.Assert.assertEquals
import org.junit.Test

class FreeLlmRoutingTest {
    @Test
    fun claudeCode_envPointsAtLocalGatewayRootWithUnifiedKey() {
        val profile = ProviderProfile(
            kind = ProviderKind.FREELLMAPI,
            baseUrl = "http://127.0.0.1:3001/v1",
            model = "auto",
        )
        val config = RuntimeLaunchConfigBuilder.build(profile, authToken = "freellmapi-test-key")
        // Claude Code appends /v1/messages itself, so the base URL is the gateway root.
        assertEquals("http://127.0.0.1:3001", config.environment["ANTHROPIC_BASE_URL"])
        assertEquals("auto", config.environment["ANTHROPIC_MODEL"])
        assertEquals("freellmapi-test-key", config.environment["ANTHROPIC_API_KEY"])
        assertEquals("freellmapi-test-key", config.environment["ANTHROPIC_AUTH_TOKEN"])
    }

    @Test
    fun claudeCode_envStripsTrailingV1Slash() {
        val profile = ProviderProfile(
            kind = ProviderKind.FREELLMAPI,
            baseUrl = "http://127.0.0.1:3001/v1/",
            model = "gemini-2.5-flash",
        )
        val config = RuntimeLaunchConfigBuilder.build(profile, authToken = "k")
        assertEquals("http://127.0.0.1:3001", config.environment["ANTHROPIC_BASE_URL"])
        assertEquals("gemini-2.5-flash", config.environment["ANTHROPIC_MODEL"])
    }
}
