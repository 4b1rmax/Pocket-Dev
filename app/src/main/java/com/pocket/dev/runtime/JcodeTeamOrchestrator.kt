package com.pocket.dev.runtime

import com.pocket.dev.model.RuntimeEvent
import com.pocket.dev.model.SubagentStatus
import com.pocket.dev.model.Team
import com.pocket.dev.model.TeamSubagent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses JCode's debug-socket `swarm_status` payload into app subagents.
 *
 * The debug output is a JSON array (or an object wrapping one under `members`) where
 * each member carries `session_id`, `friendly_name`, `status`, `detail` (current task)
 * and `joined_secs_ago`. Anything malformed degrades to an empty list — the panel
 * simply shows its waiting state instead of breaking the team.
 */
object SwarmStatusParser {
    fun parse(json: String, nowMillis: Long): List<TeamSubagent> {
        val text = json.trim()
        if (text.isEmpty()) return emptyList()
        val members: JSONArray = when {
            text.startsWith("[") -> runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
            else -> {
                val root = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
                root.optJSONArray("members")
                    ?: root.optJSONArray("swarm_members")
                    ?: root.optJSONArray("agents")
                    ?: return emptyList()
            }
        }
        val result = mutableListOf<TeamSubagent>()
        for (index in 0 until members.length()) {
            val member = members.optJSONObject(index) ?: continue
            val sessionId = member.optString("session_id").ifBlank { member.optString("sessionId") }
            val name = member.optString("friendly_name").ifBlank { member.optString("name") }
                .ifBlank { if (sessionId.isNotBlank()) sessionId else "Worker ${index + 1}" }
            val detail = member.optString("detail").ifBlank { member.optString("task") }
            val joinedSecsAgo = member.optLong("joined_secs_ago", -1L)
            val startedAt = if (joinedSecsAgo >= 0L) (nowMillis - joinedSecsAgo * 1_000L).coerceAtLeast(0L) else 0L
            val status = mapStatus(member.optString("status"))
            result += TeamSubagent(
                id = sessionId.ifBlank { "worker-$index" },
                name = name,
                task = detail,
                status = status,
                startedAtMillis = startedAt,
                finishedAtMillis = if (status == SubagentStatus.DONE || status == SubagentStatus.FAILED) nowMillis else null,
            )
        }
        return result
    }

    private fun mapStatus(raw: String): SubagentStatus = when (raw.trim().lowercase()) {
        "running", "busy", "working" -> SubagentStatus.RUNNING
        "completed", "complete", "done", "finished" -> SubagentStatus.DONE
        "failed", "crashed", "blocked", "error" -> SubagentStatus.FAILED
        "stopped", "cancelled", "canceled" -> SubagentStatus.STOPPED
        else -> SubagentStatus.QUEUED // spawned / ready / unknown
    }
}

/**
 * App-side Teams orchestration (Approach A). The app starts ONE coordinator session
 * with a structured kickoff prompt; JCode's native swarm machinery spawns the workers
 * and forwards each worker's output tail back to the coordinator. This orchestrator
 * creates teams, starts/stops the coordinator, and polls `swarm_status` to fill the
 * live panel. Poll failures never mutate the team — the panel just waits.
 */
class JcodeTeamOrchestrator(
    private val runtime: RuntimeInstaller? = null,
) {
    val reports: MutableSharedFlow<RuntimeEvent.TeamWorkerReport> =
        MutableSharedFlow(extraBufferCapacity = 32)

    fun kickoffPrompt(team: Team): String = buildString {
        appendLine("You are the coordinator of team \"${team.name}\".")
        appendLine("Goal: ${team.goal}")
        appendLine()
        appendLine("Use your swarm tool to spawn exactly ${team.subagentCount} worker${if (team.subagentCount == 1) "" else "s"} in parallel, one per independent part of the goal.")
        appendLine("Give each worker a clear, self-contained task. When a worker finishes, integrate its result, reassign idle workers if work remains, and await all members before finishing.")
        appendLine("Do not report the goal complete until every worker has reported back.")
    }

    /**
     * Merges freshly parsed members into the stored subagents. Stored rows start with
     * placeholder names ("Worker 1"…) and random ids, so before JCode reports back a
     * still-queued row binds positionally to the next unclaimed member and adopts its
     * session id + friendly name; after that, matching is by id/name.
     */
    fun mergeMembers(team: Team, members: List<TeamSubagent>, nowMillis: Long): Team {
        if (members.isEmpty()) return team
        val unclaimed = members.toMutableList()
        val merged = team.subagents.map { existing ->
            val exact = unclaimed.firstOrNull { it.id == existing.id }
                ?: unclaimed.firstOrNull { it.name == existing.name }
            val match = exact ?: if (existing.status == SubagentStatus.QUEUED && existing.startedAtMillis == 0L) {
                unclaimed.firstOrNull()
            } else {
                null
            }
            if (match != null) unclaimed.remove(match)
            if (match == null) {
                existing
            } else {
                val status = when {
                    existing.status == SubagentStatus.STOPPED -> SubagentStatus.STOPPED
                    match.status == existing.status && existing.status != SubagentStatus.QUEUED -> existing.status
                    else -> match.status
                }
                // Force through the state machine; direct DONE from QUEUED goes via RUNNING.
                val stepped = when {
                    status == existing.status -> existing
                    existing.status == SubagentStatus.QUEUED && (status == SubagentStatus.DONE || status == SubagentStatus.FAILED) ->
                        existing.transitionTo(SubagentStatus.RUNNING, nowMillis).transitionTo(status, nowMillis)
                    else -> existing.transitionTo(status, nowMillis)
                }
                stepped.copy(
                    id = match.id.ifBlank { existing.id },
                    name = match.name.ifBlank { existing.name },
                    task = match.task.ifBlank { existing.task },
                    startedAtMillis = if (stepped.startedAtMillis > 0L) stepped.startedAtMillis else match.startedAtMillis,
                )
            }
        }
        return team.copy(subagents = merged + unclaimed)
    }

    suspend fun pollTeam(team: Team, nowMillis: Long = System.currentTimeMillis()): Team = withContext(Dispatchers.IO) {
        val installer = runtime ?: return@withContext team
        if (team.coordinatorSessionId.isNullOrBlank()) return@withContext team
        val raw = runCatching {
            installer.verifyGuestForAgent(
                command = "${JcodeRuntimeBridge.GUEST_BINARY} swarm_status 2>/dev/null || true",
                failureMessage = "swarm_status unavailable",
            )
        }.getOrDefault("")
        // Debug output may be prefixed by shell noise; keep from the first JSON opener.
        val jsonStart = raw.indexOfFirst { it == '[' || it == '{' }
        if (jsonStart < 0) return@withContext team
        val members = SwarmStatusParser.parse(raw.substring(jsonStart), nowMillis)
        val before = team.subagents.associateBy { it.id }
        val merged = mergeMembers(team, members, nowMillis)
        merged.subagents.forEach { worker ->
            val previous = before[worker.id]
            val justFinished = previous != null &&
                previous.status != SubagentStatus.DONE && previous.status != SubagentStatus.FAILED &&
                (worker.status == SubagentStatus.DONE || worker.status == SubagentStatus.FAILED)
            if (justFinished) {
                reports.tryEmit(
                    RuntimeEvent.TeamWorkerReport(
                        sessionId = team.coordinatorSessionId.orEmpty(),
                        teamId = team.id,
                        workerName = worker.name,
                        task = worker.task,
                        report = worker.report ?: if (worker.status == SubagentStatus.DONE) "Completed." else "Failed.",
                        succeeded = worker.status == SubagentStatus.DONE,
                    ),
                )
            }
        }
        merged
    }
}
