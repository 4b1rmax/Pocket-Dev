package com.pocket.dev.runtime

import android.content.Context
import android.util.Log
import com.pocket.dev.model.ChangeItem
import com.pocket.dev.model.ChatMessage
import com.pocket.dev.model.ProviderProfile
import com.pocket.dev.model.ProviderProtocol
import com.pocket.dev.model.RuntimeEvent
import com.pocket.dev.model.ToolRequest
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext

/**
 * Builds the guest launch for `jcode run`. JCode speaks OpenAI-compatible provider
 * config through `~/.jcode/config.toml`; the app can only hand it a key + model.
 * Profiles that authenticate through Claude login / Anthropic-native flows cannot
 * drive JCode from here, so they fail fast with a clear reason.
 */
internal object JcodeLaunchConfigBuilder {
    const val CLAUDE_LOGIN_ERROR = "JCode needs an OpenAI-compatible provider or a Claude login configured in JCode first."
    const val ANTHROPIC_NATIVE_ERROR = "JCode needs an OpenAI-compatible provider. Configure an Anthropic profile inside JCode instead."

    sealed interface Result {
        data class Ready(val config: RuntimeLaunchConfig) : Result
        data class Unsupported(val reason: String) : Result
    }

    fun build(
        profile: ProviderProfile,
        secret: String?,
        guestBinaryPath: String = JcodeRuntimeBridge.GUEST_BINARY,
        prompt: String,
        history: List<ChatMessage> = emptyList(),
    ): Result {
        return when (profile.resolvedProtocol) {
            ProviderProtocol.CLAUDE_LOGIN -> Result.Unsupported(CLAUDE_LOGIN_ERROR)
            ProviderProtocol.ANTHROPIC -> Result.Unsupported(ANTHROPIC_NATIVE_ERROR)
            else -> {
                val key = secret.orEmpty().ifBlank { localServerPlaceholderKey(profile) }
                if (key.isBlank()) {
                    return Result.Unsupported("No API key is saved for ${profile.kind.title}. Add one before starting a JCode team.")
                }
                val environment = linkedMapOf<String, String>(
                    "OPENAI_API_KEY" to key,
                    "DISABLE_AUTOUPDATER" to "1",
                    "DISABLE_TELEMETRY" to "1",
                )
                if (profile.resolvedBaseUrl.isNotBlank()) {
                    environment["OPENAI_BASE_URL"] = profile.resolvedBaseUrl.trim().trimEnd('/')
                }
                val fullPrompt = buildString {
                    val recent = history.recentWithinCharacterBudget(12_000)
                    if (recent.isNotEmpty()) {
                        appendLine("Conversation so far:")
                        recent.forEach { message ->
                            appendLine(if (message.fromUser) "User: ${message.text}" else "Assistant: ${message.text}")
                        }
                        appendLine()
                    }
                    append(prompt)
                }
                val arguments = mutableListOf("run")
                if (profile.model.isNotBlank()) {
                    arguments += listOf("--model", profile.model)
                }
                arguments += fullPrompt
                Result.Ready(
                    RuntimeLaunchConfig(
                        executable = guestBinaryPath,
                        arguments = arguments,
                        environment = environment,
                    ),
                )
            }
        }
    }
}

/**
 * Headless JCode driver used only by Teams (Task 9). The coordinator session is a
 * single `jcode run "<prompt>"` turn; JCode's own swarm machinery spawns workers and
 * auto-forwards their reports back to the coordinator. Output is parsed as plain
 * text lines and streamed as AssistantDelta; a non-zero exit becomes SessionFailed.
 */
class JcodeRuntimeBridge(
    private val context: Context,
    private val secretFor: (ProviderProfile) -> String?,
) : RuntimeBridge {
    private val installer = RuntimeInstaller(context)
    private val eventBus = MutableSharedFlow<RuntimeEvent>(extraBufferCapacity = 64)
    override val events: Flow<RuntimeEvent> = eventBus
    private val finishedSessions = ConcurrentHashMap.newKeySet<String>()
    private val processes = ConcurrentHashMap<String, Process>()
    @Volatile private var activeSessionId: String? = null
    @Volatile private var userStopRequested = false

    companion object {
        const val GUEST_BINARY_DIR = "/opt/pocket-agents/jcode"
        const val GUEST_BINARY = "$GUEST_BINARY_DIR/jcode"
    }

    override suspend fun startSession(
        projectId: String,
        projectSlug: String,
        prompt: String,
        conversationHistory: List<ChatMessage>,
        provider: ProviderProfile,
        selectedSkill: String?,
    ): String = withContext(Dispatchers.IO + NonCancellable) {
        val sessionId = UUID.randomUUID().toString()
        finishedSessions.remove(sessionId)
        activeSessionId = sessionId
        userStopRequested = false
        eventBus.emit(RuntimeEvent.SessionStarted(sessionId))

        val secret = secretFor(provider).orEmpty()
        val guestBinary = listOf(GUEST_BINARY, "/usr/local/bin/jcode", "/usr/bin/jcode")
            .firstOrNull { path -> runCatching { installer.guestFile(path).isFile }.getOrDefault(false) }
            ?: GUEST_BINARY
        val launch = when (val built = JcodeLaunchConfigBuilder.build(provider, secret, guestBinary, prompt, conversationHistory)) {
            is JcodeLaunchConfigBuilder.Result.Unsupported -> {
                emitFailureOnce(sessionId, built.reason)
                return@withContext sessionId
            }
            is JcodeLaunchConfigBuilder.Result.Ready -> built.config
        }

        var failure: String? = null
        var lastDiagnostic = ""
        try {
            val installed = installer.installedRuntime()
            val workspace = File(context.filesDir, "workspaces/$projectId").apply { mkdirs() }
            val guestWorkspacePath = "/workspace/$projectSlug"
            val command = listOf(launch.executable) + launch.arguments
            Log.d("JcodeBridge", "Launching: $command")
            val process = installer.process(
                installed.proot,
                installed.rootfs,
                workspace,
                launch.environment,
                command,
                guestWorkspacePath = guestWorkspacePath,
            )
            processes[sessionId] = process
            runCatching { process.outputStream.close() }

            val outputFile = (process as? NativeSpawnProcess)?.outputFile
            val pendingOutput = StringBuilder()
            var outputOffset = 0L
            val streamed = StringBuilder()
            while (process.isAlive || (outputFile != null && outputFile.length() > outputOffset)) {
                val available = if (outputFile != null) outputFile.length() - outputOffset else 0L
                if (available <= 0L) {
                    delay(50)
                    continue
                }
                val bytes = ByteArray(minOf(available, 16L * 1024).toInt())
                val count = RandomAccessFile(outputFile, "r").use { file ->
                    file.seek(outputOffset)
                    file.read(bytes)
                }
                if (count > 0) {
                    outputOffset += count
                    pendingOutput.append(bytes.decodeToString(0, count))
                    var newline = pendingOutput.indexOf("\n")
                    while (newline >= 0) {
                        val line = pendingOutput.substring(0, newline).trimEnd('\r')
                        pendingOutput.delete(0, newline + 1)
                        if (line.isNotBlank()) {
                            lastDiagnostic = line.takeLast(500)
                            streamed.append(line).append("\n")
                            eventBus.emit(RuntimeEvent.AssistantDelta(sessionId, line))
                        }
                        newline = pendingOutput.indexOf("\n")
                    }
                }
            }
            pendingOutput.toString().trim().takeIf(String::isNotBlank)?.let { line ->
                eventBus.emit(RuntimeEvent.AssistantDelta(sessionId, line))
            }
            val exit = process.waitFor()
            Log.d("JcodeBridge", "Process exited with code $exit")
            when {
                exit == 0 -> emitCompletedOnce(sessionId)
                userStopRequested -> failure = "Stopped by user"
                else -> failure = "JCode stopped with exit code $exit" +
                    lastDiagnostic.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
            }
        } catch (error: Throwable) {
            Log.e("JcodeBridge", "Session failed", error)
            failure = error.message?.takeIf { it.isNotBlank() } ?: "JCode failed to start."
        } finally {
            processes.remove(sessionId)
            if (activeSessionId == sessionId) activeSessionId = null
        }
        failure?.let { emitFailureOnce(sessionId, it) }
        sessionId
    }

    override suspend fun respondToApproval(request: ToolRequest, approved: Boolean) = withContext(Dispatchers.IO) {
        // `jcode run` is headless: there is no interactive approval channel to answer.
        eventBus.emit(
            if (approved) RuntimeEvent.ToolApproved(request.sessionId, request.approvalId)
            else RuntimeEvent.ToolRejected(request.sessionId, request.approvalId),
        )
    }

    override suspend fun stopSession(sessionId: String) = withContext(Dispatchers.IO) {
        val process = processes[sessionId] ?: return@withContext
        userStopRequested = true
        process.destroy()
        delay(500)
        if (process.isAlive) process.destroyForcibly()
        emitFailureOnce(sessionId, "Stopped by user")
    }

    override suspend fun stopActiveSession() {
        activeSessionId?.let { stopSession(it) }
    }

    override suspend fun undoLastChanges(projectId: String): Boolean = false
    override suspend fun acceptLastChanges(projectId: String) = Unit
    override suspend fun loadPendingChanges(projectId: String): List<ChangeItem> = emptyList()
    override suspend fun undoFileChange(projectId: String, path: String): Boolean = false
    override suspend fun acceptFileChange(projectId: String, path: String): Boolean = false

    private suspend fun emitCompletedOnce(sessionId: String) {
        if (finishedSessions.add(sessionId)) {
            eventBus.emit(RuntimeEvent.SessionCompleted(sessionId))
        }
    }

    private suspend fun emitFailureOnce(sessionId: String, reason: String) {
        if (finishedSessions.add(sessionId)) {
            eventBus.emit(RuntimeEvent.SessionFailed(sessionId, reason))
        }
    }
}
