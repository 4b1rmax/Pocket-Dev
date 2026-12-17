package com.pocket.dev.runtime

import com.pocket.dev.model.AgentKind
import com.pocket.dev.model.ProviderKind
import com.pocket.dev.model.ProviderProfile
import com.pocket.dev.model.ProviderProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenericCliLaunchConfigTest {

    private fun customProfile(model: String = "gpt-test") = ProviderProfile(
        kind = ProviderKind.CUSTOM,
        baseUrl = "https://gateway.example/v1/",
        model = model,
        protocol = ProviderProtocol.OPENAI_CHAT,
        id = "p1",
    )

    private fun ready(result: GenericCliLaunchConfigBuilder.Result): RuntimeLaunchConfig {
        assertTrue(result is GenericCliLaunchConfigBuilder.Result.Ready)
        return (result as GenericCliLaunchConfigBuilder.Result.Ready).config
    }

    @Test
    fun codexUsesExecWithModelAndOpenAiEnvironment() {
        val config = ready(
            GenericCliLaunchConfigBuilder.build(
                AgentKind.CODEX,
                customProfile(),
                secret = "sk-test",
                guestBinaryPath = "/usr/local/bin/codex",
                prompt = "Do the thing",
            ),
        )
        assertEquals("/usr/local/bin/codex", config.executable)
        assertEquals("exec", config.arguments.first())
        assertTrue(config.arguments.containsAll(listOf("--model", "gpt-test")))
        assertEquals("Do the thing", config.arguments.last())
        assertEquals("sk-test", config.environment["OPENAI_API_KEY"])
        assertEquals("https://gateway.example/v1", config.environment["OPENAI_BASE_URL"])
        assertEquals("gpt-test", config.environment["OPENAI_MODEL"])
    }

    @Test
    fun geminiUsesPromptFlagAndGeminiKeyEnvironment() {
        val config = ready(
            GenericCliLaunchConfigBuilder.build(
                AgentKind.GEMINI_CLI,
                customProfile(model = "gemini-test"),
                secret = "g-key",
                guestBinaryPath = "/usr/local/bin/gemini",
                prompt = "Say hi",
            ),
        )
        assertTrue(config.arguments.containsAll(listOf("-p", "Say hi")))
        assertEquals("g-key", config.environment["GEMINI_API_KEY"])
        assertEquals("g-key", config.environment["GOOGLE_API_KEY"])
    }

    @Test
    fun aiderAutoAcceptsAndSendsOneMessage() {
        val config = ready(
            GenericCliLaunchConfigBuilder.build(
                AgentKind.AIDER,
                customProfile(),
                secret = "sk-test",
                guestBinaryPath = "/usr/local/bin/aider",
                prompt = "Fix the bug",
            ),
        )
        assertTrue(config.arguments.containsAll(listOf("--yes", "--message", "Fix the bug")))
    }

    @Test
    fun gooseUsesRunTextFlag() {
        val config = ready(
            GenericCliLaunchConfigBuilder.build(
                AgentKind.GOOSE,
                customProfile(model = "gpt-test"),
                secret = "sk-test",
                guestBinaryPath = "/usr/local/bin/goose",
                prompt = "Build it",
            ),
        )
        assertEquals(listOf("run", "-t", "Build it"), config.arguments)
        assertEquals("gpt-test", config.environment["GOOSE_MODEL"])
    }

    @Test
    fun continueUsesPrintFlagWithCnBinary() {
        val config = ready(
            GenericCliLaunchConfigBuilder.build(
                AgentKind.CONTINUE_CLI,
                customProfile(),
                secret = "sk-test",
                guestBinaryPath = "/usr/local/bin/cn",
                prompt = "Explain this",
            ),
        )
        assertEquals("/usr/local/bin/cn", config.executable)
        assertEquals(listOf("-p", "Explain this"), config.arguments)
    }

    @Test
    fun anthropicGatewayBaseIsUnwrappedForOpenAiClients() {
        val profile = ProviderProfile(kind = ProviderKind.DEEPSEEK)
        val config = ready(
            GenericCliLaunchConfigBuilder.build(
                AgentKind.QWEN_CODE,
                profile,
                secret = "ds-key",
                guestBinaryPath = "/usr/local/bin/qwen",
                prompt = "Hi",
            ),
        )
        assertEquals("https://api.deepseek.com/v1", config.environment["OPENAI_BASE_URL"])
        assertEquals("https://api.deepseek.com/anthropic", config.environment["ANTHROPIC_BASE_URL"])
        assertEquals("ds-key", config.environment["ANTHROPIC_API_KEY"])
    }

    @Test
    fun claudeLoginProfileIsUnsupportedForGenericClis() {
        val result = GenericCliLaunchConfigBuilder.build(
            AgentKind.OPENCODE,
            ProviderProfile(kind = ProviderKind.CLAUDE),
            secret = "token",
            guestBinaryPath = "/usr/local/bin/opencode",
            prompt = "hi",
        )
        assertTrue(result is GenericCliLaunchConfigBuilder.Result.Unsupported)
        val reason = (result as GenericCliLaunchConfigBuilder.Result.Unsupported).reason
        assertTrue(reason.contains("Claude subscription"))
    }

    @Test
    fun blankKeyForRemoteProfileIsUnsupported() {
        val result = GenericCliLaunchConfigBuilder.build(
            AgentKind.CLINE,
            ProviderProfile(kind = ProviderKind.NVIDIA_NIM),
            secret = "",
            guestBinaryPath = "/usr/local/bin/cline",
            prompt = "hi",
        )
        assertTrue(result is GenericCliLaunchConfigBuilder.Result.Unsupported)
    }

    @Test
    fun terminalControlSequencesAreStrippedFromOutput() {
        assertEquals("hi", sanitizeGenericOutput("\u001B[31mhi\u001B[0m"))
        assertEquals("a\tb", sanitizeGenericOutput("a\tb"))
    }
}
