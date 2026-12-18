# Task 9 — JCode Teams Design

> **For agentic workers:** This is the approved design for Task 9. The implementation plan is `docs/superpowers/plans/2026-12-15-jcode-teams.md`.

## Intent

প্ল্যানের Task 9: **Teams tab শুধু তখনই দেখা যাবে যখন JCode installed**। User একটা team তৈরি করবেন (name + goal + 1–5 subagents), leader = JCode coordinator, subagents = JCode workers। প্রতিটা subagent নিজের sandbox PTY-তে চলে, leader তাদের report পায়, আর live panel-এ এক row per subagent (name, current task, status dot, elapsed time) দেখা যায় (collapsible)। Leader↔subagent messages chat-এ grouped আকারে দেখা যায় (raw JSON নয়)।

## What I verified from JCode's docs (2026-12-15)

- JCode-এ কোনো `--multi-agent` **flag নেই**। Multi-agent এর আসল নাম **Swarm** (README "Swarm" section + `docs/SWARM_ARCHITECTURE.md`, status: "Largely implemented")।
- Swarm চালু হয় **model-side tool দিয়ে**: coordinator (root) session-এর `swarm` tool দিয়ে workers spawn করে; `swarm_prompt.md` বলে "Only the root session may spawn agents. Workers report back. The root owns the outcome... `await_members` before yielding while workers run."
- Workers নিজে থেকে spawn করতে পারে না (one-level fan-out)। Worker finish হলে server **bounded output tail coordinator-কে auto-forward করে** — special reporting format লাগে না।
- `[features] swarm = true` config.toml-এ (default অন করা হয়েছে বলে ধরা হচ্ছে; `AGENTS.md` অনুযায়ী feature flag দিয়ে বন্ধ করা যায়)। Worker count cap/enforce হয় `[agents]` config দিয়ে (`spawn mode`, `concurrency cap`) — app-specific CLI flag নেই।
- Debug socket দিয়ে status পড়া যায়: `swarm` / `swarm_status` / `swarm:members` command JSON দেয় — প্রতি member-এ `session_id`, `friendly_name`, `swarm_id`, `working_dir`, `status`, `detail` (current task/intent), `role`, `is_headless`, `provider`, `model`, `joined_secs_ago`, `status_changed_secs_secs_ago`। `swarm:list` দিয়ে live swarm directory পাওয়া যায় (id, label, coordinator, member count)।
- Swarm-এর নিজস্ব state machine: `spawned → ready → running → blocked/completed/failed/stopped/crashed`।

## Approach (chosen)

**Approach A — Coordinator prompt injection + swarm status readout (recommended, chosen)**

App-side orchestrator মূলত coordinator session-এ একটা **structured kickoff prompt** পাঠায় যেখানে goal + subagent count (1–5) স্পষ্টভাবে বলা থাকে ("You are the coordinator. Use your swarm tool to spawn exactly N workers in parallel...")। JCode-এর native swarm machinery spawn/report-back সামলায়। App-এর কাজ: (1) team create-এর পর coordinator session start করা, (2) debug socket (`swarm_status`) poll করে member status panel ভরা, (3) `RuntimeEvent`-এর মাধ্যমে worker reports chat-এ grouped দেখানো।

Trade-off: worker spawn app সরাসরি নিয়ন্ত্রণ করে না — coordinator-এর model আচরণের উপর নির্ভর করে। কিন্তু এটাই JCode-এর designed flow; app-side PTY orchestration (Approach B) JCode-এর swarm-এর সাথে double-spawn/conflict তৈরি করত।

**Approach B — App-side separate processes (plan-এর fallback)**
প্রতিটা subagent-এর জন্য aloাদা `jcode run "<task>"` process, app নিজে report collect করে leader-কে খাওয়ায়। Plan-এ fallback হিসেবে ছিল ("if the flag differs, orchestrator uses separate processes")। **Reject করা হয়েছে** কারণ flag আসলে নেই কিন্তু swarm tool আছে — B শুধু তখনই দরকার হবে যদি coordinator prompt দিয়ে spawn না হয় (field test-এ প্রমাণ হবে)।

**Approach C — SDK bridge (`jcode api-bridge` + Unix socket protocol)**
TypeScript SDK-এর protocol reverse-engineer করে Kotlin থেকে socket client লেখা। সবচেয়ে "proper" কিন্তু protocol v1 handshake/frame format reverse-engineering-এর খরচ বেশি, আর phone-এর sandbox-এ socket path/JCODE_HOME ম্যানেজমেন্ট জটিল। **Reject করা হয়েছে এই task-এর জন্য** — Approach A-এর সাথে debug socket-এর JSON status read যথেষ্ট; SDK bridge ভবিষ্যতের কাজ হতে পারে।

## Design

### 1. Team model + state machine (`app/src/main/java/com/pocket/dev/model/TeamModels.kt`, নতুন)

```kotlin
enum class SubagentStatus { QUEUED, RUNNING, DONE, FAILED, STOPPED }

data class TeamSubagent(
    val id: String,              // UUID
    val name: String,            // "Worker 1" ... বা friendly_name debug socket থেকে
    val task: String,            // current task (swarm_status detail)
    val status: SubagentStatus,
    val startedAtMillis: Long,
    val finishedAtMillis: Long? = null,
    val report: String? = null,  // leader-কে পাঠানো summarized output
)

data class Team(
    val id: String,
    val name: String,
    val goal: String,
    val projectId: String,
    val subagentCount: Int,      // 1..5, validated
    val coordinatorSessionId: String? = null,
    val swarmId: String? = null, // debug socket swarm:list থেকে
    val createdAtMillis: Long,
    val subagents: List<TeamSubagent> = emptyList(),
)
```

State machine (unit-tested, plan verify):
- `QUEUED → RUNNING → DONE | FAILED` (main path)
- `FAILED → QUEUED` (retry), `RUNNING|QUEUED → STOPPED` (manual stop)
- Illegal transition (যেমন DONE → RUNNING) ignored/no-op — `transitionTo()` pure function, testable Android ছাড়া।

### 2. TeamStore (`app/src/main/java/com/pocket/dev/data/TeamStore.kt` বা AppPreferences extension)

- `teams_json` prefs key-তে `List<Team>` JSON persist (projects-এর pattern অনুযায়ী)।
- Secrets এখানে নয় — JCode-এর provider login sandbox-এর `~/.jcode` config-এ থাকে (Task 7b installer যেভাবে binary এনে দেয়)।

### 3. JCode availability gate

- `AgentCatalog` থেকে `supportsTeams=true` entry (id `jcode`) খোঁজা; `AgentInstaller` state থেকে installed কিনা check।
- JCode installed না হলে Teams entry point **পুরোপুরি hidden** (tab/card দুটোই নয় — plan: "Teams tab appears only when JCode is installed")।

### 4. Orchestrator (`app/src/main/java/com/pocket/dev/runtime/JcodeTeamOrchestrator.kt`, নতুন)

দায়িত্ব সীমিত রাখা হয়েছে (Approach A):

- `createTeam(name, goal, count, projectId)`: validation (count 1..5, name/goal non-blank), Team তৈরি, `QUEUED` subagents তৈরি, persist।
- `startTeam(teamId)`: coordinator session-এর জন্য kickoff prompt তৈরি করে `RuntimeBridge.startSession`-এর generic path ব্যবহার করে (নতুন `JcodeRuntimeBridge` — দেখুন §6)।
- Kickoff prompt template (English, model-এর জন্য): goal, exact worker count, "spawn in parallel with your swarm tool... report back as each finishes, integrate results, don't finish until all workers have reported"।
- `pollSwarmStatus(teamId)`: debug socket-এ `swarm_status` পাঠিয়ে JSON parse → members-কে `TeamSubagent`-এ map (status string → enum, `detail` → task, `joined_secs_ago` → startedAt, `friendly_name` → name)। Coordinator session-এর `swarm_id` জানা থাকলে `swarm:list` থেকে match।
- Worker report গুলো `RuntimeEvent` হিসেবে emit: leader chat-এ grouped message-এর জন্য `AssistantDelta`-এর বদলে team-specific event (দেখুন §5)।
- `stopTeam(teamId)`: coordinator session stop + সব subagent `STOPPED`।

Debug socket access: existing sandbox PTY/service infrastructure দিয়ে `jcode` binary-কে... actually debug command গুলো daemon socket-এ যায় — sandbox-এর ভিতরে `jcode` CLI দিয়ে `swarm_status` পড়ার সুবিধা থাকলে সেখান থেকে; না থাকলে socket file সরাসরি। **Implementation-এর সময় যাচাই** (build-time verification plan-এ আছে): প্রথম ধাপে PTY command `jcode swarm_status` চেষ্টা করা, না হলে socket JSON। Status parse fail হলে panel "status unavailable" দেখাবে, team ভাঙবে না।

### 5. Events

`RuntimeEvent`-এ নতুন case যোগ (Models.kt):

```kotlin
data class TeamWorkerReport(
    override val sessionId: String,
    val teamId: String,
    val workerName: String,
    val task: String,
    val report: String,
    val succeeded: Boolean,
) : RuntimeEvent
```

Chat-এ এটা grouped card হিসেবে render হয় (worker name + task + report snippet), raw JSON নয়।

### 6. JCode runtime bridge (`app/src/main/java/com/pocket/dev/runtime/JcodeRuntimeBridge.kt`, নতুন)

Task 7b-এর deferred generic-cli bridge-এর এই অংশ এই task-এ আসছে — কারণ ছাড়া teams চলবে না:

- `RuntimeBridge` implement করে: sandbox-এ `/opt/agents/jcode/bin/jcode run "<prompt>"` (headless single prompt; `jcode run` docs-এ আছে) — output stream parse করে `RuntimeEvent` (SessionStarted/AssistantDelta/SessionCompleted/SessionFailed)।
- Env: provider profile থেকে — JCode-এর convention অনুযায়ী `JCODE_HOME` sandbox-এর ভিতরে, provider key `~/.jcode/config.toml`-এর profile বা `jcode provider add` — এই task-এ **সরলীকরণ**: active provider profile-এর API key OpenAI-compatible হলে env-এ `OPENAI_API_KEY` + `--model` flag (docs: "Pick the model with `/model` or `--model`")। Anthropic profile হলে `jcode login --provider claude` flow এই task-এর scope-এর বাইরে — team start-এ স্পষ্ট error message ("JCode needs an OpenAI-compatible provider or a Claude login — configure it in JCode first")।
- `AgentAdapter.GENERIC_CLI` এখনো null `supportedKind` থাকবে (generic bridge শুধু JCode entry-র জন্য বিশেষায়িত) — catalog-এ jcode entry-তে নতুন adapter `"jcode"` যোগ করে `AgentAdapter.JCODE` করা হবে, `supportedKind` = null-ই থাকবে (agent picker-এ JCode আলাদা agent হিসেবে দেখাবে না; শুধু Teams-এর জন্য)।

### 7. UI (`app/src/main/java/com/pocket/dev/ui/TeamsScreen.kt`, নতুন)

- **Entry point**: Home screen (Projects)-এ একটা "Teams" card — **শুধু JCode installed থাকলে**। Card-এ tap → TeamsScreen। (RootScreen enum-এ TEAMS যোগ করা-ও বিকল্প, কিন্তু card pattern AnimeStudio-এর সাথে মেলে এবং bottom-nav-বিহীন design-এর সাথে সামঞ্জস্যপূর্ণ।)
- **TeamsScreen**:
  - Top: "New team" button → create sheet (name, goal multiline, subagent count stepper 1–5)।
  - Team list: নাম, goal snippet, status summary (x/5 done), created time।
  - Team detail (expand/নতুন screen): leader row (coordinator name/session, status dot), subagent rows — name, current task, status dot (QUEUED grey/RUNNING orange/DONE green/FAILED red/STOPPED muted), elapsed time (live ticking), collapsible panel হিসাবে।
  - Start/Stop buttons; stop হলে confirm dialog।
  - Polling: screen visible থাকলে প্রতি ~3s `pollSwarmStatus` (ViewModel coroutine), elapsed timer প্রতি 1s update শুধু UI-তে (state churn কমাতে local `remember` ticker)।
- **Chat integration**: project chat-এ `TeamWorkerReport` event এলে grouped card (worker badge + task + report, expandable)।

### 8. ViewModel

`MainViewModel`-এ:
- state: `teams: List<Team>`, `jcodeInstalled: Boolean`, `activeTeamId: String?`
- `createTeam(...)`, `startTeam(teamId)`, `stopTeam(teamId)`, `refreshTeamStatuses()` (poll), `deleteTeam(teamId)`
- JCode installed check: catalog entry + installer marker (`AgentInstaller.isInstalled("jcode")`-ধাঁচের existing API ব্যবহার করে — নাম implementation-এ যাচাই)।

### 9. Files

| File | Change |
|---|---|
| `model/TeamModels.kt` | নতুন: Team, TeamSubagent, SubagentStatus + `transitionTo` state machine + JSON |
| `model/Models.kt` | `RuntimeEvent.TeamWorkerReport` যোগ |
| `model/AgentCatalog.kt` | `AgentAdapter.JCODE("jcode")` যোগ; jcode entry adapter update (catalog.json) |
| `assets/catalog.json` | jcode `adapter: "jcode"` |
| `data/TeamStore.kt` | নতুন: teams_json persist/load |
| `runtime/JcodeRuntimeBridge.kt` | নতুন: RuntimeBridge impl (`jcode run`) |
| `runtime/JcodeTeamOrchestrator.kt` | নতুন: create/start/poll/stop + swarm_status parser (pure function + test) |
| `ui/TeamsScreen.kt` | নতুন: list + create sheet + detail panel |
| `ui/MainViewModel.kt` | teams state + actions + polling |
| `ui/PocketDevApp.kt` | Home-এ Teams card (JCode-only) + chat-এ worker report card |
| `res/values/strings.xml` | Teams UI strings |
| `test/.../TeamStateMachineTest.kt` | নতুন: transition/validation/parse tests |

## Verify (plan-এর শর্ত)

- CI green
- Unit test: team state machine (`Queued → Running → Done/Failed`), count validation 1–5, swarm_status JSON parse → TeamSubagent mapping, illegal transition no-op।

## Out of scope

- অন্য কোনো agent-এর জন্য teams (শুধু JCode)।
- JCode login wizard (provider key JCode-এর নিজের config-এ; app শুধু OpenAI-compatible profile key env/`--provider-profile`-এ পাঠায়)।
- Worktree splitting / plan DAG UI (`swarm:list` polish) — status panel-এ member rows যথেষ্ট।
- Teams-এর জন্য আলাদা chat history persistence — worker reports session chat transcript-এ `TeamWorkerReport` হিসেবে গেলে যথেষ্ট; transcript model-এ নতুন type যোগ হলে সেটা আলাদা ধাপে।

## Risks

1. **Coordinator spawn আচরণ**: model prompt অনুসরণ না করলে workers spawn হবে না → panel-এ শুধু leader QUEUED থাকবে; poll-এ member না পেলে "Waiting for leader to spawn workers…" state দেখানো হবে, crash নয়। Field-এ JCode install করে manually যাচাই করা এই task-এর CI-এর বাইরে (phone-only) — তাই graceful degradation জরুরি।
2. **Debug socket access sandbox-এ**: `swarm_status` CLI না থাকলে socket path লাগতে পারে — parser fail-safe (empty list) রাখা হবে।
3. **Provider auth**: JCode-এর login state sandbox-এর `~/.jcode`-এ; app শুধু key পাস করে। Claude OAuth profile হলে স্পষ্ট error।
