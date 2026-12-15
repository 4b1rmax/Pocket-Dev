package com.pocket.dev.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class SubagentStatus { QUEUED, RUNNING, DONE, FAILED, STOPPED }

data class TeamSubagent(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val task: String = "",
    val status: SubagentStatus = SubagentStatus.QUEUED,
    val startedAtMillis: Long = 0L,
    val finishedAtMillis: Long? = null,
    val report: String? = null,
) {
    fun transitionTo(newStatus: SubagentStatus, nowMillis: Long = System.currentTimeMillis()): TeamSubagent {
        val allowed = when (status) {
            SubagentStatus.QUEUED -> newStatus == SubagentStatus.RUNNING || newStatus == SubagentStatus.STOPPED
            SubagentStatus.RUNNING -> newStatus == SubagentStatus.DONE || newStatus == SubagentStatus.FAILED || newStatus == SubagentStatus.STOPPED
            SubagentStatus.FAILED -> newStatus == SubagentStatus.QUEUED || newStatus == SubagentStatus.STOPPED
            SubagentStatus.DONE, SubagentStatus.STOPPED -> false
        }
        if (!allowed) return this
        return when (newStatus) {
            SubagentStatus.QUEUED -> copy(status = newStatus, finishedAtMillis = null, report = null, startedAtMillis = 0L)
            SubagentStatus.RUNNING -> copy(status = newStatus, startedAtMillis = if (startedAtMillis > 0L) startedAtMillis else nowMillis, finishedAtMillis = null)
            SubagentStatus.DONE, SubagentStatus.FAILED, SubagentStatus.STOPPED -> copy(status = newStatus, finishedAtMillis = nowMillis)
        }
    }
}

data class Team(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val goal: String,
    val projectId: String = "",
    val subagentCount: Int,
    val coordinatorSessionId: String? = null,
    val swarmId: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val subagents: List<TeamSubagent> = emptyList(),
) {
    val doneCount: Int get() = subagents.count { it.status == SubagentStatus.DONE }
    val isRunning: Boolean get() = subagents.any { it.status == SubagentStatus.RUNNING || it.status == SubagentStatus.QUEUED } && coordinatorSessionId != null

    companion object {
        fun create(name: String, goal: String, subagentCount: Int, projectId: String = "", nowMillis: Long = System.currentTimeMillis()): Team {
            require(name.isNotBlank()) { "Team name must not be blank" }
            require(goal.isNotBlank()) { "Team goal must not be blank" }
            require(subagentCount in 1..5) { "Subagent count must be between 1 and 5" }
            return Team(
                name = name.trim(),
                goal = goal.trim(),
                projectId = projectId,
                subagentCount = subagentCount,
                createdAtMillis = nowMillis,
                subagents = (1..subagentCount).map { i -> TeamSubagent(name = "Worker $i") },
            )
        }
    }
}

fun Team.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("goal", goal)
    put("projectId", projectId)
    put("subagentCount", subagentCount)
    coordinatorSessionId?.let { put("coordinatorSessionId", it) }
    swarmId?.let { put("swarmId", it) }
    put("createdAtMillis", createdAtMillis)
    val workers = JSONArray()
    subagents.forEach { w ->
        workers.put(JSONObject().apply {
            put("id", w.id)
            put("name", w.name)
            put("task", w.task)
            put("status", w.status.name)
            put("startedAtMillis", w.startedAtMillis)
            w.finishedAtMillis?.let { put("finishedAtMillis", it) }
            w.report?.let { put("report", it) }
        })
    }
    put("subagents", workers)
}

fun teamFromJson(obj: JSONObject): Team? {
    val name = obj.optString("name").trim()
    val goal = obj.optString("goal").trim()
    if (name.isBlank() || goal.isBlank()) return null
    val count = obj.optInt("subagentCount", 0)
    if (count !in 1..5) return null
    val workers = mutableListOf<TeamSubagent>()
    val arr = obj.optJSONArray("subagents") ?: JSONArray()
    for (i in 0 until arr.length()) {
        val w = arr.optJSONObject(i) ?: continue
        val status = runCatching { SubagentStatus.valueOf(w.optString("status", "QUEUED")) }.getOrDefault(SubagentStatus.QUEUED)
        workers += TeamSubagent(
            id = w.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = w.optString("name").ifBlank { "Worker ${i + 1}" },
            task = w.optString("task"),
            status = status,
            startedAtMillis = w.optLong("startedAtMillis", 0L),
            finishedAtMillis = if (w.has("finishedAtMillis") && !w.isNull("finishedAtMillis")) w.optLong("finishedAtMillis").takeIf { it > 0L } else null,
            report = w.optString("report").takeIf { it.isNotEmpty() },
        )
    }
    if (workers.isEmpty()) {
        repeat(count) { i -> workers += TeamSubagent(name = "Worker ${i + 1}") }
    }
    return Team(
        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
        name = name,
        goal = goal,
        projectId = obj.optString("projectId"),
        subagentCount = count,
        coordinatorSessionId = obj.optString("coordinatorSessionId").takeIf { it.isNotBlank() },
        swarmId = obj.optString("swarmId").takeIf { it.isNotBlank() },
        createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
        subagents = workers,
    )
}
