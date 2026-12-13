# Pocket Dev — Full Rebuild Plan

> Repo: `abironfire1820/MOBILEHARNESS` · Base commit: `d4b508d` (CI green)
> Target: new app **pocket Dev**, package `com.pocket.dev`, all-new design.
> The old Mobile Harness skeleton stays as the runtime engine; UI, branding, models and flows are rebuilt.

---

## 0. Ground rules for this rebuild

1. **Never lose work again.** Every task ends with `git commit` + push. The previous rebuild was lost because it lived only in an un-committed folder.
2. **Build on GitHub Actions only.** The phone's Termux cannot build this project reliably. Every push runs CI (compile → tests → APK → lint). APKs come from the `mobile-harness-debug-apk` artifact.
3. **No questions mid-task.** Everything needed is decided below. If a detail must be chosen, the plan states the choice.
4. **One task per commit.** Task N is finished only when CI is green.
5. **No legacy text anywhere.** No "Mobile Harness", no version 1.0.11 strings, no "techjarves", no privacy policy from upstream, no old README.

---

## 1. Identity & branding (Task 1)

| Item | Decision |
|---|---|
| App name | **pocket Dev** |
| Package / applicationId / namespace | `com.pocket.dev` |
| Kotlin source package | `com.pocket.dev` (moved from `com.jarves.mh`) |
| Native libs | keep same names (`libproot.so` etc.) — internal only |
| Version | `1.0.0` / versionCode 1 (fresh start) |
| Language | **system only** (see Task 2) |
| Privacy policy | new, short, 4 paragraphs, in-app dialog; no URL, no old file |
| README | rewritten from scratch |
| Theme | new deep-purple glassmorphic design tokens |

Includes:
- `git mv` the whole `app/src/main/java/com/jarves/mh` tree → `com/pocket/dev`; fix imports.
- `namespace`, `applicationId`, `BuildConfig` fields.
- Delete `PRIVACY.md`, `mobile-harness-update.json`, `fastlane/`, `fdroid/`, `docs/play/` (upstream artefacts).
- Rewrite `README.md`, add fresh `LICENSE` header text unchanged (Apache-2.0 stays — license terms don't change with the name).
- Purge all upstream URLs (`techjarves/Mobile-Harness`), update-channel references, `IS_PLAY_BUILD` logic.

**Verify:** CI green + `aapt2 dump badging` shows `package: name='com.pocket.dev'`.

---

## 2. Strip the old UX (Task 2)

Remove, not hide:

| Removed | Action |
|---|---|
| Language picker (all languages) | delete `LocaleHelper.kt`, `AppLanguage.kt`, `LanguagePickerAction`, `LanguagePickerDialog`, `InitialLanguageSetupScreen`, `locales_config.xml`, values-ar/el/es/hi/ru/zh; `language_code` preference |
| Quick Project | delete `ProjectKind.QUICK_PROJECT`, `createQuickProject`, quick-chat identity generator + its tests |
| Project type selection | delete `ProjectType.ANDROID/GENERAL`, `AndroidTemplate`, Android onboarding choice |
| Android project creation flow | delete `createAndroidProject`, `AndroidProjectTemplateGenerator`, `AndroidDashboardScreen` (the agent may still build Android apps; the UI just no longer has a special project kind) |
| WhatsNew | delete `WhatsNewDialog`, `showWhatsNew`, `whats_new_seen_code` |
| Backup/Restore UI extras | keep backup (useful) but rewrite later; remove the "seen" badge logic |
| Old home grid | replaced in Task 4 |

**Verify:** CI green; grep for removed symbols = 0.

---

## 3. Project model & "Bring an existing project" (Task 3)

New model:

```kotlin
data class Project(
    val id: String,
    val name: String,
    val description: String,
    val language: String,
    val slug: String,
    val rootPath: String,      // absolute path on phone storage (e.g. /sdcard/Projects/foo)
    val updatedAtMillis: Long,
)
```

- **New project**: asks only for **name** (and optional description). No type, no template, no language dropdown. Path is generated: `/sdcard/Projects/<slug>` (falls back to app-private storage if not writable, with a one-time permission request).
- **Bring an existing project**: opens Android's folder picker (`ACTION_OPEN_DOCUMENT_TREE` / SAF) → user picks any folder → the app asks:
  1. Use this folder as-is, **or**
  2. Copy a GitHub repository into it (paste URL) right after creation.
  - **No zip import feature at all.** Delete `importZipProject`, `GetContent` launcher, zip handling code.
- GitHub clone: uses existing `WorkspaceGit` / `GitHubClient`; clones into the chosen folder, shows progress, then opens the project.
- Project cards: new glass style (Task 4).

**Verify:** CI green + unit test for `deriveProjectPath()` and slug rules.

---

## 4. New home screen (Task 4)

Structure (single dark glassmorphic look, deep purple):

```
┌────────────────────────────┐
│  pocket Dev          ⌕ ⚙︎  │   ← top bar, no bottom nav labels
├────────────────────────────┤
│  [ Your projects ]         │
│  ● card  ● card            │   ← 2-col grid of projects
│                            │
│  ┌──────────┐ ┌──────────┐ │
│  │ New      │ │ Bring an │ │   ← two equal buttons
│  │ project  │ │ existing │ │
│  └──────────┘ └──────────┘ │
└────────────────────────────┘
```

- **Agent drawer**: a floating pill at the bottom ("No agent · tap to start") opening the Agent screen. No bottom navigation bar (saves height, feels lighter).
- Settings reached from the gear; Terminal is a full-screen sheet opened from inside a project, not a global FAB.
- Colors: background `#12101B`, surface `#1C1929`, primary `#8B5CF6`, secondary `#22D3EE`, glass borders `#FFFFFF12`.
- Typography scaled down one step; no heavy shadows; every list uses `LazyColumn` with stable keys.

**Performance targets (the "lag" complaint):**
- Remove all `animateContentSize`/shared-element animation on list items.
- Single `Surface` per card, no nested shadows, no `blur()`.
- Project list loaded on IO dispatcher, cached in memory, never re-scanned on recomposition.
- `AppUiState` split so project-list changes don't recompose the whole tree.
- Add a "low-motion" toggle in settings that disables all animations.

**Verify:** CI green; manual scroll test on the phone with the new APK (release artifact).

---

## 5. Terminal (Task 5)

Rewrite the terminal panel to AntiGem's style:

- Black `#0A0A0F` background, monospace 12 sp, 1 px padding, no borders.
- **Read-only for users.** One "input bar" removed entirely — the user cannot type commands.
- **Agent-only:** shows the command stream the agent runs (`$ npm install`, output lines) with a `▍` cursor at the live end.
- Top strip: session name · project · agent · elapsed time · stop button.
- Auto-scroll with a "jump to bottom" pill; copy-all button; clear on new session.
- Inside a project only (no global terminal).

Implementation: `TerminalScreen.kt` rewritten to consume `viewModel.terminalLines` (already exists) but with `BasicTextField` → removed; no keyboard handling at all.

**Verify:** CI green.

---

## 6. Preview (Task 6)

Project preview tab shows the **actual project UI**, not a placeholder:

- **Web projects**: WebView loads `http://127.0.0.1:<port>` started from the project's dev server, or a chosen `index.html` via `file://` with WebView settings enabled.
- **Android projects**: build APK → `AndroidAppInstaller` installs → preview shows a live **screenshot** of the installed app (via `AccessibilityService`-free approach: launch via intent + `MediaProjection` only if user allows; otherwise show the last build screen with install/open buttons).
- **Hyperframes / HTML motion projects**: same WebView with GPU/WebGL flags enabled, autoplay, and a "reload" button.
- Preview toolbar: project design toggle (mobile / desktop width), reload, open externally, error log.

No preview placeholders like the current `PreviewTab(ready, url)`.

**Verify:** CI green.

---

## 7. Agent catalog (on-demand download only) (Task 7)

**Nothing built in.** First launch = zero agents. User opens **Agents** screen and downloads what they need.

`app/src/main/assets/catalog.json`:

```json
{
  "version": 3,
  "agents": [
    { "id": "claude-code", "name": "Claude Code", "kind": "npm",
      "package": "@anthropic-ai/claude-code", "binary": "claude",
      "agents": ["claude-code"], "sizeMB": 72, "color": "#D97757", "mark": "CC" },
    { "id": "jcode", "name": "JCode", "kind": "tarball",
      "url": "https://github.com/1jehuang/jcode/releases/download/v1.7.0/jcode-linux-aarch64.tar.gz",
      "binary": "jcode", "sizeMB": 18, "color": "#8B5CF6", "mark": "JC",
      "supportsTeams": true },
    { "id": "codex", ... }, { "id": "gemini-cli", ... }, { "id": "qwen-code", ... },
    { "id": "aider", ... }, { "id": "cline", ... }, { "id": "opencode", ... },
    { "id": "goose", ... }, { "id": "continue-cli", ... }
  ]
}
```

- `AgentInstaller.kt` (new): downloads to `filesDir/agents/<id>`, verifies SHA-256 (recorded in catalog when known; otherwise HTTPS + size check), unpacks tarball into the sandbox at `/opt/agents/<id>`, exposes a launcher.
- Agent screen: install / uninstall / enable / disable per agent, version, size, download progress. No agent row shown as "built-in".
- `AgentKind` enum becomes data-driven (`AgentDefinition`) so adding an agent means editing JSON only.
- Remove `AgentRegistry.builtIns` hard-coding; runtime bridge is chosen from catalog entry `adapter` field (`claude`, `antigravity`, `generic-cli`, `jcode`).

**Verify:** CI green + a unit test that every catalog entry has id/name/binary and a valid checksum format.

---

## 8. Custom providers, AntiGem style (Task 8)

- Provider screen rebuilt: list of saved providers with "+ Add provider" card.
- **Unlimited custom providers.** Fields: name, base URL, API key, model, headers, protocol (Anthropic / OpenAI-compatible). Saved in encrypted vault. Editable, duplicatable, deletable, reorderable for failover.
- Preset quick-add buttons (Anthropic, OpenRouter, DeepSeek, Kimi, NVIDIA, Ollama/local) that just fill the form.
- Failover: multiple keys per provider (already exists) + ordered list of providers to try.
- Storage format: `provider_profiles` JSON array in prefs (`AppPreferences`), secrets in `ApiKeyVault`.

**Verify:** CI green + tests for save/load/migrate old single-provider prefs.

---

## 9. Teams — JCode only (Task 9)

- **Teams** tab appears only when JCode is installed.
- Create team: name + goal + number of subagents (1–5). Leader = JCode; subagents = JCode workers.
- Orchestrator runs each subagent in its own sandbox PTY, leader receives their reports.
- Live panel: one row per subagent (name, current task, status dot, elapsed time), collapsible.
- Messages between leader and subagents are visible in chat (grouped, not raw JSON).
- JCode multi-agent: use `jcode --multi-agent` / its documented subagent flag (verified from its docs at build time; if the flag differs, orchestrator uses separate processes).

**Verify:** CI green + unit test for team state machine (`Queued → Running → Done/Failed`).

---

## 10. Storage, Documents & Hyperframes in-app (Task 10)

Three new panels, reachable from the drawer:

1. **Storage** — a file browser rooted at `/sdcard` (SAF), with read-only preview for images, video, audio, text, PDF (`PdfRenderer`), and "set as project folder".
2. **Documents** — same browser filtered to documents (md, txt, doc, docx, pdf, html) with in-app viewer.
3. **Hyperframes** — a studio panel:
   - Load `hyperframes-main` bundle (bundled zip from `assets/hyperframes.zip` or user-importable).
   - Lists catalog blocks (`docs/catalog/blocks/*.mdx` → parsed to a list).
   - Renders a block in the preview WebView (HTML/WebGL) — so the user sees motion designs inside the app.

**Verify:** CI green; hyperframes zip is present in assets and small enough (must trim assets → keep only `docs/catalog/blocks/*.mdx` + a lightweight runtime; no fonts/videos).

---

## 11. Light "engine" cleanup (Task 11)

Keep the working engine (proot + Ubuntu rootfs + PTY), remove weight:

- Drop unused bundled rea assets from APK (download on demand).
- Remove `ReaWorkspace.kt` old UI; REA stays as MCP server only.
- Remove `Checkpoints` UI duplication; keep engine.
- Startup: no "runtime setup" screens with 6 steps; one progress dialog with two lines. Runtime installs only when the user opens a project for the first time.
- Delete `BackgroundTaskSetupScreen`, `RuntimeSetupPromptScreen`, `WorkspaceLaunchExperience` and replace with a single `FirstRunScreen`.

**Verify:** CI green + APK size goal < 25 MB (upstream debug was 66 MB because of huge assets; trim).

---

## 12. Final verification (Task 12)

- Full CI green.
- Release APK via `release.yml` tag `v1.0.0` with signing secrets (needs user-provided keystore — I will ask then).
- `aapt2 dump badging` shows `com.pocket.dev`.
- README, Privacy Policy, in-app About all show "pocket Dev".
- APK installed on the phone and screenshots captured for the user.

---

## Task order & commits

| # | Commit message | Depends on |
|---|---|---|
| 1 | `feat: rename app to pocket Dev (com.pocket.dev)` | — |
| 2 | `refactor: strip languages, quick project, project types, whats-new` | 1 |
| 3 | `feat: new project model with storage folder + GitHub import` | 2 |
| 4 | `feat: new home screen design (glass, grid, agent pill)` | 3 |
| 5 | `feat: read-only agent terminal (AntiGem style)` | 4 |
| 6 | `feat: real project preview (web, android, hyperframes)` | 5 |
| 7 | `feat: catalog-driven agents, nothing built in` | 6 |
| 8 | `feat: unlimited custom providers` | 7 |
| 9 | `feat: JCode-only teams` | 7 |
| 10 | `feat: storage/documents/hyperframes panels` | 6 |
| 11 | `perf: slim startup, drop legacy screens, shrink APK` | 4 |
| 12 | `chore: final verification and release` | all |

Each row = one push = one CI run that must be green before the next task starts.

---

## What is explicitly NOT in scope

- No zip import.
- No project type or Android template selection.
- No language selection.
- No built-in agent.
- No upstream privacy policy / docs / fastlane.
- No "quick project".
