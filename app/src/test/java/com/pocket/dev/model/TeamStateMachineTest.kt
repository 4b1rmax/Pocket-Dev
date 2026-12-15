package com.pocket.dev.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamStateMachineTest {

    @Test
    fun queuedToRunningToDone() {
        val worker = TeamSubagent(name = "Worker 1")
        val running = worker.transitionTo(SubagentStatus.RUNNING, nowMillis = 1_000L)
        assertEquals(SubagentStatus.RUNNING, running.status)
        assertEquals(1_000L, running.startedAtMillis)
        val done = running.transitionTo(SubagentStatus.DONE, nowMillis = 2_500L)
        assertEquals(SubagentStatus.DONE, done.status)
        assertEquals(2_500L, done.finishedAtMillis)
    }

    @Test
    fun failedCanRetryToQueued() {
        val failed = TeamSubagent(name = "W", status = SubagentStatus.FAILED, startedAtMillis = 100L, finishedAtMillis = 200L, report = "boom")
        val retried = failed.transitionTo(SubagentStatus.QUEUED, nowMillis = 300L)
        assertEquals(SubagentStatus.QUEUED, retried.status)
        assertNull(retried.report)
        assertNull(retried.finishedAtMillis)
        assertEquals(0L, retried.startedAtMillis)
    }

    @Test
    fun doneCannotGoBackToRunning() {
        val done = TeamSubagent(name = "W", status = SubagentStatus.DONE, startedAtMillis = 1L, finishedAtMillis = 2L)
        val attempt = done.transitionTo(SubagentStatus.RUNNING, nowMillis = 3L)
        assertTrue(attempt === done)
        assertEquals(SubagentStatus.DONE, attempt.status)
    }

    @Test
    fun stoppedIsTerminalForRunningAndQueued() {
        val queued = TeamSubagent(name = "Q")
        val stopped = queued.transitionTo(SubagentStatus.STOPPED, nowMillis = 10L)
        assertEquals(SubagentStatus.STOPPED, stopped.status)
        assertEquals(10L, stopped.finishedAtMillis)
        assertTrue(stopped.transitionTo(SubagentStatus.RUNNING, nowMillis = 20L) === stopped)
        val running = TeamSubagent(name = "R", status = SubagentStatus.RUNNING, startedAtMillis = 5L)
        assertEquals(SubagentStatus.STOPPED, running.transitionTo(SubagentStatus.STOPPED, nowMillis = 15L).status)
    }

    @Test
    fun createTeamRejectsInvalidCounts() {
        listOf(0, 6, -1, 100).forEach { count ->
            assertThrows(IllegalArgumentException::class.java) {
                Team.create(name = "T", goal = "G", subagentCount = count)
            }
        }
    }

    @Test
    fun createTeamRejectsBlankNameGoal() {
        assertThrows(IllegalArgumentException::class.java) { Team.create(name = " ", goal = "G", subagentCount = 1) }
        assertThrows(IllegalArgumentException::class.java) { Team.create(name = "T", goal = "", subagentCount = 1) }
    }

    @Test
    fun createTeamMakesNumberedSubagents() {
        val team = Team.create(name = "Alpha", goal = "Build it", subagentCount = 3, projectId = "p1", nowMillis = 42L)
        assertEquals(3, team.subagents.size)
        assertEquals(listOf("Worker 1", "Worker 2", "Worker 3"), team.subagents.map { it.name })
        assertTrue(team.subagents.all { it.status == SubagentStatus.QUEUED })
        assertEquals("p1", team.projectId)
        assertEquals(42L, team.createdAtMillis)
    }

    @Test
    fun teamJsonRoundtrip() {
        val original = Team.create(name = "Alpha", goal = "Build it", subagentCount = 2, projectId = "p1", nowMillis = 42L)
            .copy(
                coordinatorSessionId = "sess-1",
                swarmId = "swarm-9",
                subagents = originalSubagents(),
            )
        val parsed = teamFromJson(original.toJson())
        assertEquals(original.id, parsed?.id)
        assertEquals(original.name, parsed?.name)
        assertEquals(original.goal, parsed?.goal)
        assertEquals(original.projectId, parsed?.projectId)
        assertEquals(original.subagentCount, parsed?.subagentCount)
        assertEquals("sess-1", parsed?.coordinatorSessionId)
        assertEquals("swarm-9", parsed?.swarmId)
        assertEquals(42L, parsed?.createdAtMillis)
        assertEquals(2, parsed?.subagents?.size)
        assertEquals(SubagentStatus.RUNNING, parsed?.subagents?.get(0)?.status)
        assertEquals("fix parser", parsed?.subagents?.get(0)?.task)
        assertEquals(SubagentStatus.DONE, parsed?.subagents?.get(1)?.status)
        assertEquals("all good", parsed?.subagents?.get(1)?.report)
        assertEquals(9L, parsed?.subagents?.get(1)?.finishedAtMillis)
    }

    @Test
    fun teamFromJsonRejectsInvalidCountAndBlankFields() {
        val badCount = Team.create(name = "T", goal = "G", subagentCount = 2).toJson().put("subagentCount", 9)
        assertNull(teamFromJson(badCount))
        val blank = Team.create(name = "T", goal = "G", subagentCount = 2).toJson().put("name", " ")
        assertNull(teamFromJson(blank))
    }

    private fun originalSubagents(): List<TeamSubagent> = listOf(
        TeamSubagent(name = "Worker 1", task = "fix parser", status = SubagentStatus.RUNNING, startedAtMillis = 100L),
        TeamSubagent(name = "Worker 2", task = "tests", status = SubagentStatus.DONE, startedAtMillis = 100L, finishedAtMillis = 9L, report = "all good"),
    )
}
