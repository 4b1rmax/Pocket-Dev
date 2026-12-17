package com.pocket.dev.runtime

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import com.pocket.dev.R
import com.pocket.dev.model.AgentDefinition
import com.pocket.dev.model.AgentKind
import com.pocket.dev.model.ChatMessage
import com.pocket.dev.model.ChangeItem
import com.pocket.dev.model.ProviderKind
import com.pocket.dev.model.ProviderProfile
import com.pocket.dev.model.ProviderProtocol
import com.pocket.dev.model.RuntimeEvent
import com.pocket.dev.model.ToolRequest
import com.pocket.dev.ui.AppStrings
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
 * Builds the one-shot guest launch for a catalog generic CLI.
 *
 * Every generic agent is driven the same way the app already drives JCode: the saved
 * [ProviderProfile] (shared with Claude Code) becomes OpenAI-compatible environment
 * (`OPENAI_API_KEY` / `OPENAI_BASE_URL` / model) plus a single prompt argument, recent chat
 * history is folded into that prompt because these CLIs are stateless per invocation, and the
 * plain-text output is streamed back line by line. Per-agent argument shapes live here so a
 * wrong flag is a one-line fix.
 */
internal object GenericCliLaunchConfigBuilder {
    sealed interface Result {
        data class Ready(val config: RuntimeLaunchConfig) : Result
        data class Unsupported(val reason: String) : Result
    }

    fun build(
        kind: AgentKind,
        profile: ProviderProfile,
        secret: String?,
        guestBinaryPath: String,
        prompt: String,
        history: List<ChatMessage> = emptyList(),
    ): Result {
        if (profile.resolvedProtocol == ProviderProtocol.CLAUDE_LOGIN) {
            return Result.Unsupported(
                "${kind.title} needs an API-key provider. Claude subscription login only works with Claude Code.",
            )
        }
        val key = secret.orEmpty().ifBlank { localServerPlaceholderKey(profile) }
        if (key.isBlank()) {
            return Result.Unsupported("No API key is saved for ${profile.kind.title}. Add one before using ${kind.title}.")
        }

        val modelArg = profile.model.trim().takeIf { it.isNotBlank() && !it.equals("default", ignoreCase = true) }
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

        val environment = linkedMapOf(
            "DISABLE_AUTOUPDATER" to "1",
            "DISABLE_TELEMETRY" to "1",
            "OPENAI_API_KEY" to key,
        )
        normalizedOpenAiBase(profile).takeIf(String::isNotBlank)?.let { environment["OPENAI_BASE_URL"] = it }
        modelArg?.let { model ->
            environment["OPENAI_MODEL"] = model
            if (kind == AgentKind.GEMINI_CLI) environment["GEMINI_MODEL"] = model
            if (kind == AgentKind.GOOSE) environment["GOOSE_MODEL"] = model
        }
        when (profile.resolvedProtocol) {
            ProviderProtocol.ANTHROPIC, ProviderProtocol.ANTHROPIC_GATEWAY -> {
                environment["ANTHROPIC_API_KEY"] = key
                profile.resolvedBaseUrl.trim().trimEnd('/').removeSuffix("/v1")
                    .takeIf(String::isNotBlank)
                    ?.let { environment["ANTHROPIC_BASE_URL"] = it }
                modelArg?.let { environment["ANTHROPIC_MODEL"] = it }
            }
            else -> Unit
        }
        if (profile.kind == ProviderKind.LLM_ROUTER) environment["OPENROUTER_API_KEY"] = key
        if (kind == AgentKind.GEMINI_CLI) {
            environment["GEMINI_API_KEY"] = key
            environment["GOOGLE_API_KEY"] = key
        }

        val arguments = buildList {
            when (kind) {
                AgentKind.CODEX -> {
                    add("exec")
                    modelArg?.let { addAll(listOf("--model", it)) }
                    add(fullPrompt)
                }
                AgentKind.GEMINI_CLI -> {
                    modelArg?.let { addAll(listOf("--model", it)) }
                    addAll(listOf("-p", fullPrompt))
                }
                AgentKind.QWEN_CODE -> addAll(listOf("-p", fullPrompt))
                AgentKind.AIDER -> {
                    add("--yes")
                    modelArg?.let { addAll(listOf("--model", it)) }
                    addAll(listOf("--message", fullPrompt))
                }
                AgentKind.CLINE -> add(fullPrompt)
                AgentKind.OPENCODE -> {
                    add("run")
                    modelArg?.let { addAll(listOf("--model", it)) }
                    add(fullPrompt)
                }
                AgentKind.GOOSE -> addAll(listOf("run", "-t", fullPrompt))
                AgentKind.CONTINUE_CLI -> addAll(listOf("-p", fullPrompt))
                else -> add(fullPrompt)
            }
        }
        return Result.Ready(
            RuntimeLaunchConfig(
                executable = guestBinaryPath,
                arguments = arguments,
                environment = environment,
            ),
        )
    }

    /**
     * The same saved profile points a generic CLI at an OpenAI-compatible endpoint. Anthropic
     * gateway URLs (`.../anthropic`) are unwrapped to their OpenAI sibling, and OpenRouter's
     * bare `/api` gains the `/v1` its chat endpoint expects.
     */
    private fun normalizedOpenAiBase(profile: ProviderProfile): String {
        val base = profile.resolvedBaseUrl.trim().trimEnd('/')
        return when (profile.resolvedProtocol) {
            ProviderProtocol.OPENAI_CHAT, ProviderProtocol.OPENAI_RESPONSES -> base
            ProviderProtocol.FREELLM_API -> base
            ProviderProtocol.OPENROUTER -> when {
                base.isBlank() || base.endsWith("/v1") -> base
                base.endsWith("/api") -> "$base/v1"
                else -> base
            }
            ProviderProtocol.ANTHROPIC_GATEWAY -> {
                val stripped = base.removeSuffix("/anthropic")
                if (profile.kind == ProviderKind.DEEPSEEK || profile.kind == ProviderKind.KIMI) {
                    if (stripped.endsWith("/v1")) stripped else "$stripped/v1"
                } else {
                    stripped
                }
            }
            ProviderProtocol.ANTHROPIC, ProviderProtocol.CLAUDE_LOGIN -> ""
        }
    }
}

/**
 * Headless bridge for catalog generic CLIs (Codex, Gemini, Qwen, Aider, Cline, OpenCode,
 * Goose, Continue). One prompt in, streamed plain-text answer out; workspace edits are captured
 * through the shared checkpoint store so the Changes tab offers the same Undo/Keep review as
 * the built-in agents.
 */
class GenericCliRuntimeBridge(
    private val context: Context,
    private val definition: AgentDefinition,
    private val secretFor: (ProviderProfile) -> String?,
) : RuntimeBridge {

    val kind: AgentKind = definition.supportedKind
        ?: error("Generic CLI bridge cannot drive ${definition.id}")

    private val installer = RuntimeInstaller(context)
    private val checkpoints = WorkspaceCheckpoints(context.filesDir, context)
    private val eventBus = MutableSharedFlow<RuntimeEvent>(extraBufferCapacity = 64)
    override val events: Flow<RuntimeEvent> = eventBus
    private val finishedSessions = ConcurrentHashMap.newKeySet<String>()
    private val processes = ConcurrentHashMap<String, Process>()
    @Volatile private var activeSessionId: String? = null
    @Volatile private var activeProcess: Process? = null
    @Volatile private var activeProjectSlug: String = ""
    @Volatile private var userStopRequested = false
    @Volatile private var foregroundResultPosted = false
    @Volatile private var taskStartedAtElapsedRealtime = 0L
    @Volatile private var lastForegroundProgressAt = 0L

    fun configureProjectRoot(projectId: String, rootPath: String) =
        checkpoints.configureProjectRoot(projectId, rootPath)

    private fun resolveGuestBinary(): String? {
        val candidates = listOf(
            "/usr/local/bin/${definition.binary}",
            "/opt/pocket-agents/${definition.id}/${definition.binary}",
            "/usr/bin/${definition.binary}",
        )
        return candidates.firstOrNull { path ->
            runCatching { installer.guestFile(path).isFile }.getOrDefault(false)
        }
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
        activeProjectSlug = projectSlug
        userStopRequested = false
        foregroundResultPosted = false
        taskStartedAtElapsedRealtime = android.os.SystemClock.elapsedRealtime()
        lastForegroundProgressAt = 0L
        eventBus.emit(RuntimeEvent.SessionStarted(sessionId))

        val guestBinary = resolveGuestBinary()
        if (guestBinary == null) {
            emitFailureOnce(sessionId, "${kind.title} is not installed. Open Settings → Coding agent to install it.")
            return@withContext sessionId
        }
        val secret = secretFor(provider).orEmpty()
        when (val built = GenericCliLaunchConfigBuilder.build(kind, provider, secret, guestBinary, prompt, conversationHistory)) {
            is GenericCliLaunchConfigBuilder.Result.Unsupported -> {
                emitFailureOnce(sessionId, built.reason)
                return@withContext sessionId
            }
            is GenericCliLaunchConfigBuilder.Result.Ready -> Unit
        }

        var failure: String? = null
        var lastDiagnostic = ""
        var skillSession: AgentSkillSession? = null
        try {
            RuntimeTaskController.stopAction = {
                userStopRequested = true
                activeProcess?.destroy()
            }
            startForegroundRuntime(projectSlug)
            pushForegroundProgress(R.string.rt_bridge_starting, kind.title)
            val installed = installer.installedRuntime()
            val workspace = checkpoints.ensureWorkspace(projectId)
            checkpoints.createCheckpoint(projectId, workspace)
            val before = checkpoints.snapshot(workspace)
            val guestWorkspacePath = "/workspace/$projectSlug"
            skillSession = AgentSkillSession.prepare(
                context, installed, kind, projectId, workspace, guestWorkspacePath, selectedSkill,
            )
            val selectedPrompt = skillSession?.prompt(prompt, selectedSkill) ?: prompt
            val launch = when (val built = GenericCliLaunchConfigBuilder.build(
                kind, provider, secret, guestBinary, selectedPrompt, conversationHistory,
            )) {
                is GenericCliLaunchConfigBuilder.Result.Unsupported -> error(built.reason)
                is GenericCliLaunchConfigBuilder.Result.Ready -> built.config
            }

            val command = listOf(launch.executable) + launch.arguments
            Log.d("GenericCliBridge", "Launching ${kind.stableId} (${command.size} args)")
            val process = installer.process(
                installed.proot,
                installed.rootfs,
                workspace,
                launch.environment,
                command,
                guestWorkspacePath = guestWorkspacePath,
                extraBinds = skillSession?.binds.orEmpty(),
            )
            activeProcess = process
            processes[sessionId] = process
            if (userStopRequested) process.destroy()
            runCatching { process.outputStream.close() }

            val outputFile = (process as? NativeSpawnProcess)?.outputFile
            val pendingOutput = StringBuilder()
            var outputOffset = 0L
            var streamedAnyText = false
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
                        val rawLine = pendingOutput.substring(0, newline).trimEnd('\r')
                        pendingOutput.delete(0, newline + 1)
                        val line = sanitizeGenericOutput(rawLine)
                        if (line.isBlank()) {
                            if (streamedAnyText) eventBus.emit(RuntimeEvent.AssistantDelta(sessionId, "\n"))
                        } else {
                            streamedAnyText = true
                            lastDiagnostic = line.takeLast(500)
                            pushForegroundProgress(R.string.rt_bridge_working, kind.title)
                            eventBus.emit(RuntimeEvent.AssistantDelta(sessionId, "$line\n"))
                        }
                        newline = pendingOutput.indexOf("\n")
                    }
                }
            }
            sanitizeGenericOutput(pendingOutput.toString().trimEnd('\r')).takeIf(String::isNotBlank)?.let { line ->
                streamedAnyText = true
                lastDiagnostic = line.takeLast(500)
                eventBus.emit(RuntimeEvent.AssistantDelta(sessionId, "$line\n"))
            }

            val exit = process.waitFor()
            Log.d("GenericCliBridge", "${kind.stableId} exited with code $exit")
            when {
                exit == 0 -> {
                    val paths = checkpoints.changedFiles(workspace, before)
                    checkpoints.saveChangedPaths(projectId, paths)
                    if (paths.isNotEmpty()) {
                        eventBus.emit(
                            RuntimeEvent.FilesChanged(
                                sessionId,
                                checkpoints.buildChangeDetails(projectId, workspace, paths),
                            ),
                        )
                    }
                    emitCompletedOnce(sessionId)
                    finishForegroundRuntime(
                        true,
                        projectSlug,
                        AppStrings.get(context, R.string.rt_bridge_finished_in, kind.title, projectSlug),
                    )
                }
                userStopRequested -> failure = "Stopped by user"
                else -> failure = "${kind.title} stopped with exit code $exit" +
                    lastDiagnostic.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
            }
        } catch (error: Throwable) {
            Log.e("GenericCliBridge", "${kind.stableId} session failed", error)
            failure = error.message?.takeIf { it.isNotBlank() } ?: "${kind.title} failed to start."
        } finally {
            processes.remove(sessionId)
            if (activeSessionId == sessionId) {
                activeProcess = null
                activeSessionId = null
            }
            RuntimeTaskController.stopAction = null
            skillSession?.close()
        }
        failure?.let { reason ->
            emitFailureOnce(sessionId, reason)
            if (userStopRequested) cancelForegroundRuntime()
            else finishForegroundRuntime(false, projectSlug, reason)
        }
        sessionId
    }

    override suspend fun respondToApproval(request: ToolRequest, approved: Boolean) = withContext(Dispatchers.IO) {
        // One-shot CLIs have no interactive approval channel to answer.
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

    override suspend fun undoLastChanges(projectId: String): Boolean = withContext(Dispatchers.IO) {
        val checkpoint = checkpoints.checkpointDir(projectId)
        val backup = File(checkpoint, "project")
        val paths = checkpoints.readChangedPaths(projectId)
        if (!backup.isDirectory || paths.isEmpty()) return@withContext false
        val workspace = checkpoints.ensureWorkspace(projectId)
        paths.forEach { restore(workspace, backup, it) }
        checkpoint.deleteRecursively()
        true
    }

    override suspend fun acceptLastChanges(projectId: String): Unit = withContext(Dispatchers.IO) {
        checkpoints.checkpointDir(projectId).deleteRecursively()
        Unit
    }

    override suspend fun loadPendingChanges(projectId: String): List<ChangeItem> = withContext(Dispatchers.IO) {
        val paths = checkpoints.readChangedPaths(projectId)
        if (paths.isEmpty()) emptyList()
        else checkpoints.buildChangeDetails(projectId, checkpoints.ensureWorkspace(projectId), paths)
    }

    override suspend fun undoFileChange(projectId: String, path: String): Boolean = withContext(Dispatchers.IO) {
        if (path !in checkpoints.readChangedPaths(projectId)) return@withContext false
        restore(
            checkpoints.ensureWorkspace(projectId),
            File(checkpoints.checkpointDir(projectId), "project"),
            path,
        )
        checkpoints.removeChangedPath(projectId, path)
        true
    }

    override suspend fun acceptFileChange(projectId: String, path: String): Boolean = withContext(Dispatchers.IO) {
        if (path !in checkpoints.readChangedPaths(projectId)) return@withContext false
        val workspace = checkpoints.ensureWorkspace(projectId)
        val backup = File(checkpoints.checkpointDir(projectId), "project")
        val current = checkpoints.safeWorkspaceFile(workspace, path)
        val baseline = checkpoints.safeWorkspaceFile(backup, path)
        if (current.isFile) {
            baseline.parentFile?.mkdirs()
            current.copyTo(baseline, overwrite = true)
        } else {
            baseline.delete()
        }
        checkpoints.removeChangedPath(projectId, path)
        true
    }

    private fun restore(workspace: File, backup: File, path: String) {
        val target = checkpoints.safeWorkspaceFile(workspace, path)
        val original = checkpoints.safeWorkspaceFile(backup, path)
        if (original.isFile) {
            target.parentFile?.mkdirs()
            original.copyTo(target, overwrite = true)
        } else {
            target.delete()
        }
    }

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

    private fun startForegroundRuntime(projectName: String) {
        ContextCompat.startForegroundService(
            context,
            android.content.Intent(context, RuntimeExecutionService::class.java)
                .setAction(RuntimeExecutionService.ACTION_START)
                .putExtra(RuntimeExecutionService.EXTRA_PROJECT_NAME, projectName),
        )
    }

    private fun pushForegroundProgress(@androidx.annotation.StringRes id: Int, vararg args: Any) {
        pushForegroundProgress(AppStrings.get(context, id, *args))
    }

    private fun pushForegroundProgress(detailRaw: String) {
        if (activeSessionId == null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastForegroundProgressAt < FOREGROUND_PROGRESS_MIN_INTERVAL_MS) return
        lastForegroundProgressAt = now
        val detail = detailRaw.replace(Regex("\\s+"), " ").trim().take(110)
        val elapsed = (now - taskStartedAtElapsedRealtime).coerceAtLeast(0L) / 1_000L
        val minutes = elapsed / 60L
        val seconds = elapsed % 60L
        runCatching {
            context.startService(
                android.content.Intent(context, RuntimeExecutionService::class.java)
                    .setAction(RuntimeExecutionService.ACTION_PROGRESS)
                    .putExtra(RuntimeExecutionService.EXTRA_PROJECT_NAME, activeProjectSlug)
                    .putExtra(
                        RuntimeExecutionService.EXTRA_DETAIL,
                        "$detail · $minutes:${seconds.toString().padStart(2, '0')}",
                    ),
            )
        }
    }

    private fun finishForegroundRuntime(completed: Boolean, projectName: String, detail: String) {
        if (foregroundResultPosted) return
        foregroundResultPosted = true
        runCatching {
            context.startService(
                android.content.Intent(context, RuntimeExecutionService::class.java)
                    .setAction(
                        if (completed) RuntimeExecutionService.ACTION_COMPLETE
                        else RuntimeExecutionService.ACTION_FAILED,
                    )
                    .putExtra(RuntimeExecutionService.EXTRA_PROJECT_NAME, projectName)
                    .putExtra(RuntimeExecutionService.EXTRA_DETAIL, detail),
            )
        }.onFailure { context.stopService(android.content.Intent(context, RuntimeExecutionService::class.java)) }
    }

    private fun cancelForegroundRuntime() {
        if (foregroundResultPosted) return
        foregroundResultPosted = true
        runCatching {
            context.startService(
                android.content.Intent(context, RuntimeExecutionService::class.java)
                    .setAction(RuntimeExecutionService.ACTION_CANCELLED),
            )
        }.onFailure { context.stopService(android.content.Intent(context, RuntimeExecutionService::class.java)) }
    }

    private companion object {
        const val FOREGROUND_PROGRESS_MIN_INTERVAL_MS = 10_000L
    }
}

private val GENERIC_ANSI_ESCAPE = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

/** Strips terminal control sequences so CLI chrome never lands in the chat transcript. */
internal fun sanitizeGenericOutput(line: String): String = line
    .replace(GENERIC_ANSI_ESCAPE, "")
    .filter { it == '\t' || it.code >= 32 }
    .trimEnd('\r')
