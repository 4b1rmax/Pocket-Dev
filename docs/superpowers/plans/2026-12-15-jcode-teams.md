# JCode Teams Implementation Plan (Task 9)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** JCode-only Teams — tab/card শুধু JCode installed থাকলে; team create (name + goal + 1–5 subagents); leader = JCode coordinator (native swarm), subagents = JCode workers; live panel এক row per subagent; worker reports chat-এ grouped দেখানো।

**Architecture:** App-side orchestrator coordinator session-এ structured kickoff prompt পাঠায় (JCode-এর native `/swarm` machinery spawn/report-back সামলায় — কোনো `--multi-agent` flag নেই, যাচাই করা হয়েছে)। App debug socket-এর `swarm_status` JSON poll করে panel ভরে। JCode চালানোর জন্য নতুন `JcodeRuntimeBridge` (`jcode run "<prompt>"`) — Task 7b-এর deferred generic-cli অংশের JCode-বিশেষায়িত রূপ।

**Tech Stack:** Kotlin, Jetpack Compose, AndroidX SharedPreferences, proot sandbox (`/opt/pocket-agents/jcode`), existing `RuntimeBridge`/`RuntimeEvent`/`AgentInstaller` infrastructure।

**Spec:** `docs/superpowers/specs/2026-12-15-jcode-teams-design.md` (design doc — approach A chosen, B/C rejected with reasons)

## Global Constraints

- Package: `com.pocket.dev`; theme deep purple glass (`PocketPrimary 0xFF8B5CF6`, bg `0xFF12101B`, surface `0xFF1C1929`)
- No local Gradle build — CI only; one task = commit + push + CI green
- Teams entry point **hidden** যতক্ষণ JCode installed না (catalog `supportsTeams=true` + `AgentInstaller.isInstalled`)
- Subagent count strictly 1–5 (validated in model layer, not just UI)
- No new dependencies; use existing icons (`Icons.Default.*` — এই project-এ সব icon নেই, `Link`/`SmartToy`/`Terminal` আছে, `Groups`/`Key` নেই)
- এই task-এর সাথে Task 8-এর TODO line cleanup (CI pending → green) একই commit-এ

## Review Focus (design doc থেকে)

1. **Coordinator spawn নির্ভরতা** — model kickoff prompt না মানলে worker spawn হবে না; panel-এ "Waiting for leader…" graceful state, crash নয়
2. **Debug socket access** — `swarm_status` CLI/sandbox-এ না পেলে parser fail-safe (empty list), team state অপরিবর্তিত
3. **Provider auth** — Claude OAuth profile-এ JCode team start হলে স্পষ্ট error (OpenAI-compatible key বা JCode login দরকার), silent hang নয়
4. **State machine legality** — DONE/FAILED থেকে RUNNING-এ ফেরা illegal; retry শুধু FAILED → QUEUED
5. **Count validation** — 0/6+ subagent model layer-এ reject (`require`), UI bypass হলেও

---

### Task 9.1: Team model + state machine + JSON persistence

**Files:**
- Create: `app/src/main/java/com/pocket/dev/model/TeamModels.kt`
- Modify: `app/src/main/java/com/pocket/dev/data/AppPreferences.kt` (teams_json save/load, projects pattern-এ)
- Test: `app/src/test/java/com/pocket/dev/model/TeamStateMachineTest.kt`

**Interfaces:**
- Produces: `Team`, `TeamSubagent`, `SubagentStatus` (QUEUED/RUNNING/DONE/FAILED/STOPPED), `TeamSubagent.transitionTo(newStatus): TeamSubagent` (illegal হলে `this` return), `Team.create(...)` factory (count 1..5 validate), JSON `toJson()`/`teamFromJson()` (Models.kt-এর ProviderProfile pattern অনুযায়ী)

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun queuedToRunningToDone() // QUEUED→RUNNING→DONE legal, elapsed/finishedAt set হয়
@Test fun failedCanRetryToQueued() // FAILED→QUEUED legal, report cleared
@Test fun doneCannotGoBackToRunning() // DONE→RUNNING no-op (same instance/status)
@Test fun stoppedIsTerminalForRunningAndQueued()
@Test fun createTeamRejectsInvalidCounts() // 0, 6, -1 → IllegalArgumentException
@Test fun createTeamMakesNumberedSubagents() // count=3 → Worker 1..3, সব QUEUED
@Test fun teamJsonRoundtrip() // id/name/goal/count/subagents persist
@Test fun parseSwarmStatusFixture() // Orchestrator parser (§9.3) — এখানে নয়, 9.3-তে
```

- [ ] **Step 2: Run test — fails (model নেই)**
- [ ] **Step 3: Implement `TeamModels.kt`** — data classes + transition table (`QUEUED→RUNNING|STOPPED`, `RUNNING→DONE|FAILED|STOPPED`, `FAILED→QUEUED|STOPPED`, `DONE→∅`, `STOPPED→∅`) + JSON
- [ ] **Step 4: Run test — passes**
- [ ] **Step 5: `AppPreferences.saveTeams/loadTeams`** (`teams_json` key, corrupt entry skip + backup pattern projects-এর মতো)
- [ ] **Step 6: Commit** — `feat: Task 9.1 team model, state machine, JSON persistence`

### Task 9.2: JCode adapter + runtime bridge

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/model/AgentCatalog.kt` (`AgentAdapter.JCODE("jcode")`, jcode entry-র `supportedKind` null-ই থাকে)
- Modify: `app/src/main/assets/catalog.json` (jcode `adapter: "jcode"`)
- Create: `app/src/main/java/com/pocket/dev/runtime/JcodeRuntimeBridge.kt`
- Test: `app/src/test/java/com/pocket/dev/runtime/JcodeLaunchConfigTest.kt` (launch args/env builder — Claude bridge-এর pattern)

**Interfaces:**
- Consumes: `RuntimeBridge`, `RuntimeInstaller` guest paths (`/opt/pocket-agents/jcode`), active `ProviderProfile` + vault key
- Produces: `JcodeRuntimeBridge : RuntimeBridge` — `startSession` → `jcode run --model <model> "<prompt>"` sandbox-এ; stdout stream → `RuntimeEvent.AssistantDelta`; exit≠0 → `SessionFailed`; approvals auto-allow (headless run-এর ক্ষেত্রে `jcode run`-এর permission behavior অনুযায়ী — build-time যাচাই: `--help` output fixture দিয়ে)

- [ ] **Step 1: Write failing tests** — launch config: OpenAI-compatible profile হলে `OPENAI_API_KEY` env + `--model`; Claude-login profile হলে error message key; blank key হলে `SessionFailed` reason
- [ ] **Step 2: Run — fails**
- [ ] **Step 3: Implement bridge** — ClaudeRuntimeBridge-এর process/stream skeleton copy করে JCode-নির্দিষ্ট অংশ বদলে (`stopSession` → process destroy; `undoLastChanges` ইত্যাদি → no-op/`false` — Task 9 scope-এ file-diff undo দরকার নেই)
- [ ] **Step 4: Run — passes**
- [ ] **Step 5: Commit** — `feat: Task 9.2 JCode runtime bridge (jcode run)`

### Task 9.3: Orchestrator + swarm_status parser

**Files:**
- Create: `app/src/main/java/com/pocket/dev/runtime/JcodeTeamOrchestrator.kt`
- Modify: `app/src/main/java/com/pocket/dev/model/Models.kt` (`RuntimeEvent.TeamWorkerReport`)
- Test: `app/src/test/java/com/pocket/dev/runtime/SwarmStatusParserTest.kt`

**Interfaces:**
- Consumes: `Team`/`TeamSubagent` (§9.1), `RuntimeBridge` (§9.2), sandbox debug socket access
- Produces:
  - `object SwarmStatusParser { fun parse(json: String, nowMillis: Long): List<TeamSubagent> }` — `swarm_status` JSON array (`session_id`, `friendly_name`, `status`, `detail`, `joined_secs_ago`) → subagents; status string map: `running→RUNNING`, `completed→DONE`, `failed/crashed/blocked→FAILED`, `spawned/ready→QUEUED`; malformed/empty → emptyList (fail-safe)
  - `class JcodeTeamOrchestrator` — `createTeam`, `startTeam` (kickoff prompt: "You are the coordinator of team '<name>'. Goal: <goal>. Use your swarm tool to spawn exactly <N> workers in parallel..."), `pollTeam(team)` (debug socket command → parser → merge: নতুন member যোগ, status/task আপডেট, report-less completed → DONE), `stopTeam`

- [ ] **Step 1: Write failing parser tests** — fixture JSON (design doc §verified থেকে): 2 member array → 2 subagents, status mapping প্রতিটা case, খালি array → empty, ভাঙা JSON → empty
- [ ] **Step 2: Run — fails**
- [ ] **Step 3: Implement parser** (pure, Android-free)
- [ ] **Step 4: Run — passes**
- [ ] **Step 5: Implement orchestrator** — debug command sandbox-এ কীভাবে পাঠানো হবে তা build-time যাচাই করে ঠিক করা (`jcode swarm_status` CLI থাকলে সেটা; না হলে runtime socket file-এ JSON line)। দুটো পথই fail-safe।
- [ ] **Step 6: Commit** — `feat: Task 9.3 team orchestrator + swarm_status parser`

### Task 9.4: Teams UI + ViewModel + Home card

**Files:**
- Create: `app/src/main/java/com/pocket/dev/ui/TeamsScreen.kt`
- Modify: `app/src/main/java/com/pocket/dev/ui/MainViewModel.kt` (state: `teams`, `jcodeInstalled`, `activeTeamId`; actions: `createTeam/startTeam/stopTeam/deleteTeam/refreshTeamStatuses`)
- Modify: `app/src/main/java/com/pocket/dev/ui/PocketDevApp.kt` (Home-এ Teams card — `state.installedCatalogAgents.containsKey("jcode")` শর্তে; screen overlay AnimeStudio pattern-এ; chat-এ `TeamWorkerReport` grouped card)
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `TODO.md` (Task 8 CI line cleanup + Task 9 tick)

**Interfaces:**
- Consumes: §9.1 model, §9.3 orchestrator, `AppPreferences.loadTeams`
- Produces: `TeamsScreen(state, onBack, onCreateTeam, onStartTeam, onStopTeam, onDeleteTeam)` — list, create sheet (name/goal/count stepper 1–5), detail: leader row + subagent rows (name, task, status dot, elapsed-live), collapsible; screen visible থাকলে ViewModel ~3s poll

- [ ] **Step 1: ViewModel state + actions wiring** (load teams init-এ, jcodeInstalled = catalog supportsTeams entry installed কিনা)
- [ ] **Step 2: TeamsScreen** — list + create form + detail panel; elapsed time UI-local ticker দিয়ে (state churn নেই)
- [ ] **Step 3: Home card** — ProjectsScreen-এ (AnimeStudio card-এর পাশে/নিচে), শুধু `jcodeInstalled` হলে; tap → overlay screen
- [ ] **Step 4: Chat worker-report card** — `RuntimeEvent.TeamWorkerReport` → grouped card (worker badge, task, report expandable)
- [ ] **Step 5: Strings** — `teams_title`, `teams_new`, `teams_name`, `teams_goal`, `teams_workers`, `teams_start`, `teams_stop`, `teams_delete`, `teams_waiting_for_workers`, status labels ইত্যাদি
- [ ] **Step 6: Commit + push + CI** — `feat: Task 9 JCode-only teams`

### Task 9.5: Final verification

- [ ] CI green (compile + unit tests + lint + APK)
- [ ] Compile error থাকলে fix commit (icon/import) — আগের অভিজ্ঞতা অনুযায়ী শুধু existing icon ব্যবহার
- [ ] `TODO.md` Task 9 tick + run id

## File summary

| File | Action |
|---|---|
| `model/TeamModels.kt` | Create |
| `model/Models.kt` | Modify (TeamWorkerReport event) |
| `model/AgentCatalog.kt` + `assets/catalog.json` | Modify (JCODE adapter) |
| `data/AppPreferences.kt` | Modify (teams_json) |
| `runtime/JcodeRuntimeBridge.kt` | Create |
| `runtime/JcodeTeamOrchestrator.kt` | Create |
| `ui/TeamsScreen.kt` | Create |
| `ui/MainViewModel.kt` | Modify |
| `ui/PocketDevApp.kt` | Modify (card + chat card) |
| `res/values/strings.xml` | Modify |
| `test/.../TeamStateMachineTest.kt`, `SwarmStatusParserTest.kt`, `JcodeLaunchConfigTest.kt` | Create |

এক commit-এ পুরো Task 9 (plan-এর "one task = one commit" rule) — তবে মাঝখানে compile-fix দরকার হলে আলাদা ছোট fix commit।
