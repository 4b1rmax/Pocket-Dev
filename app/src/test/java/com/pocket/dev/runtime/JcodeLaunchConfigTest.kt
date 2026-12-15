package com.pocket.dev.runtime

import com.pocket.dev.model.ProviderKind
import com.pocket.dev.model.ProviderProfile
import com.pocket.dev.model.ProviderProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JcodeLaunchConfigTest {

    @Test
    fun openAiCompatibleProfileGetsKeyModelAndPrompt() {
        val profile = ProviderProfile(
            kind = ProviderKind.CUSTOM,
            baseUrl = "https://gateway.example/v1/",
            model = "gpt-test",
            protocol = ProviderProtocol.OPENAI_CHAT,
            id = "p1",
        )
        val result = JcodeLaunchConfigBuilder.build(profile, secret = "sk-test", prompt = "Do the thing")
        assertTrue(result is JcodeLaunchConfigBuilder.Result.Ready)
        val config = (result as JcodeLaunchConfigBuilder.Result.Ready).config
        assertEquals(JcodeRuntimeBridge.GUEST_BINARY, config.executable)
        assertEquals("run", config.arguments.first())
        assertTrue(config.arguments.containsAll(listOf("--model", "gpt-test")))
        assertEquals("Do the thing", config.arguments.last())
        assertEquals("sk-test", config.environment["OPENAI_API_KEY"])
        assertEquals("https://gateway.example/v1", config.environment["OPENAI_BASE_URL"])
    }

    @Test
    fun claudeLoginProfileIsUnsupportedWithClearReason() {
        val profile = ProviderProfile(kind = ProviderKind.CLAUDE)
        val result = JcodeLaunchConfigBuilder.build(profile, secret = "token", prompt = "hi")
        assertTrue(result is JcodeLaunchConfigBuilder.Result.Unsupported)
        assertEquals(
            JcodeLaunchConfigBuilder.CLAUDE_LOGIN_ERROR,
            (result as JcodeLaunchConfigBuilder.Result.Unsupported).reason,
        )
    }

    @Test
    fun anthropicNativeProfileIsUnsupported() {
        val profile = ProviderProfile(kind = ProviderKind.ANTHROPIC)
        val result = JcodeLaunchConfigBuilder.build(profile, secret = "key", prompt = "hi")
        assertTrue(result is JcodeLaunchConfigBuilder.Result.Unsupported)
        assertEquals(
            JcodeLaunchConfigBuilder.ANTHROPIC_NATIVE_ERROR,
            (result as JcodeLaunchConfigBuilder.Result.Unsupported).reason,
        )
    }

    @Test
    fun blankKeyForRemoteProfileIsUnsupported() {
        // NVIDIA_NIM is a fixed OpenAI-chat kind, so it never gets the local-server
        // placeholder key that CUSTOM profiles receive.
        val profile = ProviderProfile(kind = ProviderKind.NVIDIA_NIM)
        val result = JcodeLaunchConfigBuilder.build(profile, secret = "", prompt = "hi")
        assertTrue(result is JcodeLaunchConfigBuilder.Result.Unsupported)
    }

    @Test
    fun customLocalServerWithoutKeyUsesPlaceholder() {
        val profile = ProviderProfile(
            kind = ProviderKind.CUSTOM,
            baseUrl = "http://127.0.0.1:11434/v1",
            model = "llama",
            protocol = ProviderProtocol.OPENAI_CHAT,
            id = "p1",
        )
        val result = JcodeLaunchConfigBuilder.build(profile, secret = "", prompt = "hi")
        assertTrue(result is JcodeLaunchConfigBuilder.Result.Ready)
        val config = (result as JcodeLaunchConfigBuilder.Result.Ready).config
        assertEquals("no-key-required", config.environment["OPENAI_API_KEY"])
    }
}
