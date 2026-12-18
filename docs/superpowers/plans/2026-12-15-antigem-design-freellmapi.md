# Pocket Dev v2 — Design, Back Navigation, FreeLLMAPI Spine, Sandbox, IDE, Performance

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** সুন্দর কাস্টম ডিজাইন (বর্তমান Pocket + AntiGem পোলিশ, কপি নয়), সব স্ক্রিনে back button, FreeLLMAPI-কে একমাত্র spine করে agent routing, built-in ৫টি free keyless provider (HAL-X, AI SENSE, AI Horde, OVH, Kilo), native FreeLLMAPI dashboard screen, user-এর sandbox.tar.gz rootfs support, IDE tab, auto-refresh preview, এবং lightweight/fast startup (low-end device friendly)।

**Architecture:**
- FreeLLMAPI server (stock, unmodified, pinned commit `3251ddd`) sandbox (proot Ubuntu)-এর ভেতরে Node 24 দিয়ে `127.0.0.1:3001`-এ চলে — LAN থেকে unreachable, login system থাকে। App foreground service হিসেবে auto-start করে (user enable করলে)।
- Agent-রা সরাসরি provider API-তে যায় না; `RuntimeLaunchConfigBuilder` FreeLLMAPI profile-এর জন্য `ANTHROPIC_BASE_URL=http://127.0.0.1:3001` (Claude Code, Anthropic format) / `OPENAI_BASE_URL=.../v1` (JCode/OpenAI format) + unified key পাঠায়। FreeLLMAPI নিজে HAL-X/AI SENSE (decision-only), Kilo/OVH/AI Horde (chat, keyless) সহ user-এর যোগ করা provider keys handle করে।
- App-এ শুধু FreeLLMAPI unified key (`ApiKeyVault`-এ encrypted) + admin session থাকে। Dashboard screen native Compose UI (`/api/auth`, `/api/keys`, `/v1/usage`)।
- Runtime: core rootfs-এর জন্য user-এর `Download/sandbox/sandbox.tar.gz` থাকলে সেটা ব্যবহার, না হলে GitHub release থেকে core bundle download (আগের মতো)। কোনো agent pre-download হয় না — first-run শুধু core (+ user-selected stacks); agent on-demand (`ensureAgentInstalled`)।
- Language stacks (Python/Android/etc.) আগের মতো on-demand-ই থাকে — AI code লেখে, চালানোর জন্য runtime লাগে, তাই forced download নেই, দরকার হলে user নেয়।

**Tech Stack:** Kotlin, Jetpack Compose Material3, proot (libproot.so), Node 24 (sandbox), FreeLLMAPI server (Express 5, stock build), R8/minify, GitHub Actions CI/releases।

## Global Constraints

- সব উত্তর বাংলায়; technical terms/commands/errors English-এ।
- এক task = commit + push + CI green, তারপর পরের task। Verification শুধু GitHub Actions CI (phone-এ local Gradle নয়)।
- FreeLLMAPI source code-এ কোনো পরিবর্তন নয় — stock build, pinned commit।
- Built-in provider keys শুধু ৫টি: `halx`, `aisense`, `aihorde`, `ovh`, `kilo` (সব keyless)। অন্য সব provider key user নিজে dashboard থেকে add করবে।
- Gateway সবসময় `127.0.0.1` bind — LAN exposure কখনোই নয়; dashboard login session আবশ্যক।
- APK target < 25 MB (release, R8 minify সহ); কোনো agent binary APK-তে bundle নয়।
- Design: বর্তমান Pocket violet/cyan identity ধরে AntiGem-ধাঁচের polish (glass surface, soft shadow, বড় radius, refined typography/spacing) — নিজস্ব token, AntiGem copy নয়।
- Back button: system back + toolbar back icon সব non-root screen-এ; root (Projects)-এ নয়।

## Review Focus

| Input / Condition | Expected Behavior |
|---|---|
| Low-end device-এ fresh install + first run | শুধু core runtime download হয়; কোনো agent/stack auto-download নয় |
| User নতুন device-এ app খোলে, কিছুই download করেনি | Home screen তাৎক্ষণিক আসে (runtime deferred, Task 11 pattern) |
| Agent session শুরু, FreeLLMAPI profile active | `ANTHROPIC_BASE_URL=http://127.0.0.1:3001`, token = unified key; request FreeLLMAPI-তেই যায় |
| FreeLLMAPI server বন্ধ, agent prompt পাঠানো | Clear error/toast "FreeLLMAPI gateway not running — dashboard থেকে start করুন", crash নয় |
| LAN-এর অন্য device থেকে 3001-এ connect | Connection refused (localhost-only bind যাচাই) |
| HAL-X/AI SENSE model chat-এ select | এরা decision-only — chat model list-এ `auto` routing-এ আসবে না; dashboard-এ "decision" badge দেখাবে, crash নয় |
| User custom model id manually লেখে | Discover ছাড়াই save + ব্যবহার করা যায় (AntiGem-style) |
| Theme light/dark switch | সব token swap, hardcoded color leak নেই |
| Agent web/hyperframe file লিখলে | Preview tab auto-refresh হয় |

---

### Task 1: Performance — R8 Minify + Shrink + Lightweight Release

**Files:**
- Modify: `app/build.gradle.kts` (release: `isMinifyEnabled = true`, `isShrinkResources = true`)
- Modify: `app/proguard-rules.pro` (serialization/zstd/media3/sonner reflection keep rules — যা দরকার যাচাই করে)
- Test: CI `assembleOnlineRelease` artifact size + `testDebugUnitTest` (unit tests decoupled)

**Interfaces:**
- Produces: release APK < 25 MB (target), debug workflow অপরিবর্তিত

- [ ] Step 1: `proguard-rules.pro` review — kotlinx.serialization (`-keepattributes Signature, InnerClasses` + model keeps), zstd-jni native keep, Media3 keep, `org.json` keep
- [ ] Step 2: build.gradle.kts release block-এ minify+shrink চালু
- [ ] Step 3: icon trim assessment — ব্যবহৃত `Icons.*` গণনা; `material-icons-extended` থাকলেও R8+shrinkResources unused resources কাটবে কিনা CI artifact size দিয়ে যাচাই (কাটলে extended রাখা, না কাটলে core-এ migration পরের step)
- [ ] Step 4: Push → CI green; release artifact size যাচাই (< 25 MB না হলে icon subset migration এই task-এই)
- [ ] Step 5: Commit `perf: enable R8 minify + shrink resources for lightweight release`

### Task 2: No Pre-installed Agents — On-Demand Agent Install Only

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/runtime/RuntimeInstaller.kt` (`ensureInstalled` থেকে agent install block সরানো, lines ~246-249)
- Modify: `app/src/main/java/com/pocket/dev/runtime/RuntimeSetupService.kt` (agent extra পাঠানো বন্ধ/উপেক্ষা)
- Modify: `app/src/main/java/com/pocket/dev/ui/MainViewModel.kt` (session start / agent screen open-এ `ensureAgentInstalled` on-demand call — যদি ইতিমধ্যে bridge-এ থাকে যাচাই, না থাকলে যোগ)
- Test: unit test — `ensureInstalled` আর agent bundle obtain করে না (logic extract করে testable করা)

**Interfaces:**
- Consumes: `ensureAgentInstalled(agent, onProgress)` (existing, RuntimeInstaller.kt:258)
- Produces: first-run = core + selected stacks only; agent download = user agent ব্যবহার শুরু করলেই

- [ ] Step 1: Failing test — setup flow agent install trigger করে না
- [ ] Step 2: `ensureInstalled(stacks, proot)` signature থেকে agent সরানো; বাকি callers update
- [ ] Step 3: Session/agent-start path-এ `ensureAgentInstalled` নিশ্চিত করা (ClaudeRuntimeBridge/AgentScreen open)
- [ ] Step 4: Push → CI green
- [ ] Step 5: Commit `feat: agents install on demand only, never pre-downloaded on first run`

### Task 3: Design v2 — Pocket + AntiGem Polish (Custom Tokens)

**Files:**
- Create: `app/src/main/java/com/pocket/dev/ui/theme/PocketDesign.kt` (shapes, typography scale, elevation/glass helpers, spacing tokens)
- Modify: `app/src/main/java/com/pocket/dev/ui/theme/Theme.kt` (LightColors-ও violet/cyan family-তে আনা — বর্তমান orange/blue light theme বদলে unified palette; dark refined)
- Modify (apply): `PocketDevApp.kt` (Home cards, agent pill), `TerminalScreen.kt` (console colors theme-token থেকে), `SettingsScreenModern.kt` (section cards)
- Test: `PocketDesignTest` — token sanity (radius/elevation/color contrast pairs)

- [ ] Step 1: Failing token test
- [ ] Step 2: `PocketDesign.kt` — `PocketShapes` (16/20/28dp), `PocketTypography` (headline/title/body/label + mono), `Modifier.pocketGlass()` (surface + gradient border + soft shadow), spacing scale
- [ ] Step 3: Theme.kt light scheme unified violet/cyan; `MaterialTheme(shapes=..., typography=...)`
- [ ] Step 4: Home/agent pill/terminal/settings-এ apply (একবারে সব screen নয় — মূল surfaces)
- [ ] Step 5: Push → CI green
- [ ] Step 6: Commit `feat: Pocket design v2 — custom glass surfaces, unified palette, refined type & shapes`

### Task 4: Universal Back Button

**Files:**
- Create: `app/src/main/java/com/pocket/dev/ui/navigation/BackNavigation.kt` (`BackNavigationHost`, `ToolbarBackButton`, `ScaffoldWithBack`)
- Modify: screens lacking back — `SettingsScreenModern.kt` sections, `ProviderProfilesScreen.kt` (verify), panels (`StoragePanelScreen`, `HyperframesPanelScreen`, `TeamsScreen` — onBack আছে, system BackHandler verify), `AnimeStudioScreen.kt`, workspace sub-tabs, `ProviderSetupScreen.kt` (utility দিয়ে standardize)
- Test: `BackNavigationTest` (system back → callback; toolbar button visible flag)

- [ ] Step 1: Failing test
- [ ] Step 2: Utility implement
- [ ] Step 3: সব non-root screen audit + apply (RootScreenHost-এর existing BackHandler AGENT/SETTINGS→PROJECTS-এর সাথে সামঞ্জস্য রেখে; double-back conflict যাচাই)
- [ ] Step 4: Push → CI green
- [ ] Step 5: Commit `feat: universal back button — system + toolbar on every non-root screen`

### Task 5: sandbox.tar.gz Rootfs Support

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/runtime/RuntimeInstaller.kt` (`obtainRuntimeBundle`/core install path: local `Download/sandbox/sandbox.tar.gz` থাকলে gzip-tar extract, marker/validation একই `isValidCoreRootfs`)
- Test: unit — source selection logic (local file exists → local path; absent → download), gzip extract helper

**Interfaces:**
- Consumes: `extractZstdTar` pattern (commons-compress দিয়ে gzip tar), `RootfsRepair.activate`
- Produces: user-এর sandbox.tar.gz-ই rootfs হয়; Node/git missing হলে existing `installNodeIfNeeded`+apt git path পূরণ করে

- [ ] Step 1: Failing test (selection logic)
- [ ] Step 2: Local sandbox detection + gzip extract + staging activation
- [ ] Step 3: `isValidCoreRootfs` sandbox layout-এ pass করে যাচাই (bash + compatibility links)
- [ ] Step 4: Push → CI green
- [ ] Step 5: Commit `feat: use local sandbox.tar.gz as core rootfs when present`

### Task 6: FreeLLMAPI Provider Profile + Client + Agent Routing

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/model/Models.kt` (`ProviderProtocol.FREELLM_API`, `ProviderKind.FREELLMAPI` base `http://127.0.0.1:3001/v1` default, model `auto`, editable baseUrl for remote instance)
- Create: `app/src/main/java/com/pocket/dev/network/FreeLlmApiClient.kt` (`GET /v1/models?execution_status=ready` fetch, validate via models/chat probe, unified-key auth header)
- Modify: `app/src/main/java/com/pocket/dev/network/ProviderApiClient.kt` (FREELLM_API routing)
- Modify: `app/src/main/java/com/pocket/dev/runtime/RuntimeBridge.kt` (FREELLM_API branch: strip `/v1` → ANTHROPIC_BASE_URL; Jcode bridge-এ OPENAI_BASE_URL)
- Modify: `ProviderSetupScreen.kt`/`ProviderProfilesScreen.kt` (FreeLLMAPI card: unified key field, "Fetch models" + custom model manual entry, no-key-needed hint শুধু যখন key blank তবু gateway ছাড়া কাজ করবে না — সঠিক hint: "FreeLLMAPI থেকে unified key নিন")
- Test: `FreeLlmApiClientTest` (request URL/headers for auto + pinned model; models parse execution_status), `RuntimeLaunchConfigBuilderTest` (env assertions)

- [ ] Step 1: Failing tests
- [ ] Step 2: Models + client implement
- [ ] Step 3: ProviderApiClient routing + RuntimeBridge/Jcode env routing
- [ ] Step 4: Provider UI: fetch models list + custom model text add (AntiGem-style) — discover result-এ manual entry সবসময় visible
- [ ] Step 5: Push → CI green
- [ ] Step 6: Commit `feat: FreeLLMAPI as spine provider — model fetch + custom models + agent env routing`

### Task 7: FreeLLMAPI Server Bundle (CI) + In-Sandbox Lifecycle Service

**Files:**
- Create: `.github/workflows/freellmapi-bundle.yml` (pinned commit `3251ddd19b5a2b23d3cf9c321bb844290116384e` clone → `npm ci` (server+shared) → build server+shared → prod prune → tar.zst → upload to `runtime-2026.09.4` release asset / new release tag)
- Create: `app/src/main/java/com/pocket/dev/freellmapi/FreeLlmServerManager.kt` (download bundle via runtime-bundle infra, extract `/opt/freellmapi`, env: `HOST=127.0.0.1 PORT=3001`, encryption key vault-এ, health poll `GET /api/status` or `/v1/models`, start/stop)
- Create: `app/src/main/java/com/pocket/dev/freellmapi/FreeLlmService.kt` (foreground service, proot node process, notification "FreeLLMAPI gateway running")
- Modify: `dist/runtime-bundles/manifest.json` (+ freellmapi bundle entry sha/size)
- Modify: `AndroidManifest.xml` (service declaration)
- Test: unit — env map construction, health URL, seed payloads (5 platform POST bodies)

**Interfaces:**
- Produces: `FreeLlmServerManager.start()/stop()/health()`; seed: `kilo, ovh, aihorde, halx, aisense` keyless rows (declarative env config অথবা admin API — implementation-এ `.env.example`/keys route যাচাই করে সিদ্ধান্ত, stock code অপরিবর্তিত)

- [ ] Step 1: Failing unit tests (env/seed payloads)
- [ ] Step 2: CI bundle workflow + প্রথম bundle build (workflow_dispatch)
- [ ] Step 3: ServerManager + Service implement; auto-start app open-এ (FreeLLMAPI enabled flag থাকলে), 127.0.0.1 bind যাচাই CI-তে নয় — code-level env assertion test-এ
- [ ] Step 4: ৫টি built-in keyless platform seed
- [ ] Step 5: Push → CI green (+ bundle workflow green)
- [ ] Step 6: Commit `feat: FreeLLMAPI server runs in sandbox on 127.0.0.1, auto-start service, 5 built-in free providers seeded`

### Task 8: Native FreeLLMAPI Dashboard Screen

**Files:**
- Create: `app/src/main/java/com/pocket/dev/ui/FreeLlmDashboardScreen.kt`
- Create: `app/src/main/java/com/pocket/dev/network/FreeLlmAdminClient.kt` (`POST /api/auth/login|setup`, session cookie/Bearer handling, `GET/POST/DELETE /api/keys`, `GET /v1/usage`, status)
- Modify: `PocketDevApp.kt` (Settings থেকে entry + RootScreen wiring, back button Task 4 utility দিয়ে), `SettingsScreenModern.kt` (FreeLLMAPI section card)
- Test: `FreeLlmAdminClientTest` (login body, key add payload per platform incl. keyless sentinel, usage parse)

**Interfaces:**
- Consumes: Task 7 server (`127.0.0.1:3001`) অথবা user-এর remote instance URL (profile baseUrl)
- Produces: dashboard — server status + start/stop, login, providers list (5 built-in badge "Built-in · keyless free", user keys add/edit/delete, platform picker), unified key copy, usage summary

- [ ] Step 1: Failing tests
- [ ] Step 2: AdminClient implement (session সফল হলে vault-এ token store)
- [ ] Step 3: Dashboard UI (state: loading/login/list/error; back → Settings)
- [ ] Step 4: Push → CI green
- [ ] Step 5: Commit `feat: native FreeLLMAPI dashboard — login, provider keys, usage, server control`

### Task 9: IDE Tab (Code + Run in Sandbox)

**Files:**
- Create: `app/src/main/java/com/pocket/dev/ui/IdeScreen.kt`
- Modify: `PocketDevApp.kt` (`WorkspaceTab.IDE`), `MainViewModel.kt` (run-file action: guest command `python3|node|bash <file>` extension অনুযায়ী, existing terminal/session infra reuse)
- Test: unit — extension→command mapping, run output state reducer

- [ ] Step 1: Failing test (mapping)
- [ ] Step 2: IdeScreen — project file list, editor (monospace multi-line), Run button, output pane; back/tab navigation workspace pattern-এ
- [ ] Step 3: MainViewModel run action (sandbox guest exec; runtime/stack না থাকলে on-demand prompt — Task 2/5 pattern)
- [ ] Step 4: Push → CI green
- [ ] Step 5: Commit `feat: IDE tab — edit and run Python/Node/shell in sandbox`

### Task 10: Auto-Refresh Preview

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/ui/PocketDevApp.kt` (preview WebView: agent turn complete event + entry-file mtime poll → reload; hyperframe files change detect)
- Test: unit — refresh-trigger logic (mtime change / turn-complete → reload counter)

- [ ] Step 1: Failing test
- [ ] Step 2: Turn-complete hook (RuntimeEvent stream থেকে) + preview-visible polling (2s) implement
- [ ] Step 3: Push → CI green
- [ ] Step 4: Commit `feat: preview auto-refreshes on agent changes (web + hyperframes)`

### Task 11: Final Verification + Release v1.0.1

**Files:**
- Modify: `TODO.md` (local only — commit নয়)
- Test: full CI, release workflow artifact size + aapt2 badging

- [ ] Step 1: Push all → CI green (build+test+lint)
- [ ] Step 2: Release workflow → APK size < 25 MB যাচাই, `aapt2 dump badging` `com.pocket.dev`
- [ ] Step 3: v1.0.1 draft release (signed হলে signed, নইলে unsigned note)
- [ ] Step 4: Commit (যদি code fix বাকি থাকে) `chore: v1.0.1 final verification`

## Self-Review

1. **Spec coverage:** design v2 (T3) ✓, back everywhere (T4) ✓, FreeLLMAPI spine + agent routing (T6) ✓, ৫ built-in free providers + বাকি user-add (T7 seed + T8 dashboard) ✓, stock freellmapi অপরিবর্তিত (T7 CI bundle) ✓, sandbox.tar.gz (T5) ✓, IDE tab (T9) ✓, auto preview (T10) ✓, perf/lightweight/no preinstalled agents (T1+T2) ✓, model fetch + custom model (T6) ✓, language runtime unchanged (Global + T2 stacks on-demand) ✓
2. **Step scan:** প্রতিটি task-এ test→implement→CI→commit স্পষ্ট; TBD নেই (seed পদ্ধতি T7-এ implementation-time যাচাই হিসেবে চিহ্নিত — দুটো সম্ভাব্য পথের একটা বেছে নেওয়া হবে, stock code untouched)
3. **Type consistency:** `ProviderKind.FREELLMAPI`/`ProviderProtocol.FREELLM_API` (T6) → T7/T8 client একই নাম; `FreeLlmServerManager.start/stop/health` (T7) → T8 dashboard একই API; `ensureAgentInstalled` (existing) → T2
4. **Review Focus:** প্রতিটি row-এর test T1–T10-এ pin করা (localhost bind = env assertion; server-down = clear error state T8; decision-only badge T8)
5. **Proportion:** ~11 task, প্রতিটি এক CI cycle — user-এর "একটা task শেষ = commit+push+CI green" rule-এর সাথে মেলে

## Assumptions (user-এর কথা থেকে)

1. FreeLLMAPI server sandbox-এর ভেতরে চলবে (`127.0.0.1:3001`), LAN-এ expose হবে না — network theft প্রশ্নের উত্তর এটাই; login system stock-ই থাকছে।
2. ৫টি built-in provider server-এ seed হবে (keyless sentinel); অন্য provider keys user dashboard থেকে add করবে।
3. sandbox.tar.gz থাকলে সেটাই core rootfs; না থাকলে download path আগের মতো।
4. Language stack download যেমন আছে তেমনই (on-demand, forced নয়)।
