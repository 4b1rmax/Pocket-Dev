package com.pocket.dev.runtime

import com.pocket.dev.model.SubagentStatus
import com.pocket.dev.model.Team
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwarmStatusParserTest {

    private val fixture = """
        [
          {
            "session_id": "sess-a",
            "friendly_name": "alpha-worker",
            "swarm_id": "sw-1",
            "working_dir": "/workspace/demo",
            "status": "running",
            "detail": "fix the parser",
            "role": "worker",
            "is_headless": true,
            "provider": "openai",
            "model": "gpt-test",
            "joined_secs_ago": 90,
            "status_changed_secs_ago": 12
          },
          {
            "session_id": "sess-b",
            "friendly_name": "beta-worker",
            "status": "completed",
            "detail": "write tests",
            "joined_secs_ago": 240
          }
        ]
    """.trimIndent()

    @Test
    fun parsesArrayFixtureIntoSubagents() {
        val parsed = SwarmStatusParser.parse(fixture, nowMillis = 1_000_000L)
        assertEquals(2, parsed.size)
        val first = parsed[0]
        assertEquals("sess-a", first.id)
        assertEquals("alpha-worker", first.name)
        assertEquals("fix the parser", first.task)
        assertEquals(SubagentStatus.RUNNING, first.status)
        assertEquals(1_000_000L - 90_000L, first.startedAtMillis)
        val second = parsed[1]
        assertEquals(SubagentStatus.DONE, second.status)
        assertEquals(1_000_000L, second.finishedAtMillis)
    }

    @Test
    fun parsesMembersWrappedObject() {
        val wrapped = """{"members":[{"session_id":"s1","friendly_name":"w1","status":"spawned","detail":"","joined_secs_ago":5}]}"""
        val parsed = SwarmStatusParser.parse(wrapped, nowMillis = 10_000L)
        assertEquals(1, parsed.size)
        assertEquals(SubagentStatus.QUEUED, parsed[0].status)
        assertEquals(5_000L, parsed[0].startedAtMillis)
    }

    @Test
    fun mapsEveryStatusSpelling() {
        val cases = mapOf(
            "running" to SubagentStatus.RUNNING,
            "completed" to SubagentStatus.DONE,
            "failed" to SubagentStatus.FAILED,
            "crashed" to SubagentStatus.FAILED,
            "blocked" to SubagentStatus.FAILED,
            "stopped" to SubagentStatus.STOPPED,
            "spawned" to SubagentStatus.QUEUED,
            "ready" to SubagentStatus.QUEUED,
            "something-new" to SubagentStatus.QUEUED,
        )
        cases.forEach { (raw, expected) ->
            val json = JSONArray().put(org.json.JSONObject().put("status", raw).put("session_id", "s")).toString()
            val parsed = SwarmStatusParser.parse(json, nowMillis = 0L)
            assertEquals("status $raw", expected, parsed.single().status)
        }
    }

    @Test
    fun malformedAndEmptyInputsDegradeToEmpty() {
        assertTrue(SwarmStatusParser.parse("", nowMillis = 0L).isEmpty())
        assertTrue(SwarmStatusParser.parse("not json at all", nowMillis = 0L).isEmpty())
        assertTrue(SwarmStatusParser.parse("[]", nowMillis = 0L).isEmpty())
        assertTrue(SwarmStatusParser.parse("""{"nope":true}""", nowMillis = 0L).isEmpty())
        assertTrue(SwarmStatusParser.parse("[{bad json", nowMillis = 0L).isEmpty())
    }

    @Test
    fun mergeFillsSpawnedWorkersAndAdvancesStatuses() {
        val orchestrator = JcodeTeamOrchestrator()
        val team = Team.create(name = "Alpha", goal = "Ship it", subagentCount = 2)
        val members = SwarmStatusParser.parse(fixture, nowMillis = 1_000_000L)
        val merged = orchestrator.mergeMembers(team, members, nowMillis = 1_000_000L)
        assertEquals(2, merged.subagents.size)
        assertEquals("fix the parser", merged.subagents[0].task)
        assertEquals(SubagentStatus.RUNNING, merged.subagents[0].status)
        assertEquals(SubagentStatus.DONE, merged.subagents[1].status)
        val again = orchestrator.mergeMembers(merged, emptyList(), nowMillis = 2_000_000L)
        assertEquals(merged.subagents, again.subagents)
    }

    @Test
    fun kickoffPromptCarriesGoalAndExactWorkerCount() {
        val orchestrator = JcodeTeamOrchestrator()
        val team = Team.create(name = "Alpha", goal = "Build the thing", subagentCount = 3)
        val prompt = orchestrator.kickoffPrompt(team)
        assertTrue(prompt.contains("Alpha"))
        assertTrue(prompt.contains("Build the thing"))
        assertTrue(prompt.contains("exactly 3"))
        assertTrue(prompt.contains("swarm tool"))
    }
}
