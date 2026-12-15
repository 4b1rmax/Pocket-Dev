# Unlimited Custom Providers Implementation Plan (Task 8)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement unlimited custom providers with preset quick-add, encrypted vault storage, failover ordering, and reorderable provider list — migrating from the current single-provider-per-agent system.

**Architecture:** Extend `AppPreferences` to store a `provider_profiles` JSON array (each with unique ID, kind, baseUrl, model, customHeaders, protocol, openRouter settings) per agent. Secrets remain in `ApiKeyVault` keyed by provider profile ID. UI shows a list of saved providers with "+ Add provider" card, preset buttons (Anthropic, OpenRouter, DeepSeek, Kimi, NVIDIA, Ollama/local), drag-to-reorder for failover, and per-provider key management.

**Tech Stack:** Kotlin, Jetpack Compose, AndroidX SharedPreferences, Android Keystore (AES-GCM), existing `ProviderKind`/`ProviderProtocol` enums.

**Spec:** `docs/POCKET_DEV_PLAN.md` (Task 8 section, lines 189-197)

## Global Constraints

- Package: `com.pocket.dev`
- Theme: deep purple glassmorphic (`PocketPrimary 0xFF8B5CF6`, `PocketSecondary 0xFF22D3EE`, bg `0xFF12101B`, surface `0xFF1C1929`)
- No local Gradle build — CI only (GitHub Actions)
- One task = one commit + push + CI green
- Migration must preserve existing single-provider prefs for backward compatibility
- Provider profile IDs must be stable UUIDs
- Custom provider `kind` = `ProviderKind.CUSTOM` with protocol field selecting `ANTHROPIC_GATEWAY` / `OPENAI_CHAT` / `OPENAI_RESPONSES`

## Review Focus

1. **Migration from old prefs** — existing single `provider_kind`/`provider_base_url` etc. must load into new `provider_profiles` array on first run after update
2. **Secret vault key collision** — `ApiKeyVault` keys by providerId; custom providers need unique IDs (UUID), not `ProviderKind.name`
3. **Failover ordering** — provider list order determines try sequence; must persist and restore correctly
4. **Preset quick-add buttons** — must correctly populate all fields including protocol-specific defaults
5. **Empty provider list** — UI must show "+ Add provider" as first item when no providers exist

---

### Task 8.1: Extend AppPreferences with provider_profiles array storage

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/data/AppPreferences.kt`
- Test: `app/src/test/java/com/pocket/dev/data/AppPreferencesProviderTest.kt` (new)

**Interfaces:**
- Consumes: existing `ProviderProfile`, `ProviderKind`, `AgentKind`, `ApiKeyVault`
- Produces: 
  - `fun saveProviderProfiles(agent: AgentKind, profiles: List<ProviderProfile>)`
  - `fun loadProviderProfiles(agent: AgentKind, vault: ApiKeyVault): List<ProviderProfile>`
  - `fun migrateLegacyProviderPrefs(agent: AgentKind, vault: ApiKeyVault)` (internal)

- [ ] **Step 1: Write failing test for provider_profiles save/load**

```kotlin
@Test
fun testSaveAndLoadProviderProfiles() {
    val prefs = AppPreferences(context)
    val profiles = listOf(
        ProviderProfile(kind = ProviderKind.ANTHROPIC, baseUrl = "https://api.anthropic.com", model = "claude-3"),
        ProviderProfile(kind = ProviderKind.CUSTOM, baseUrl = "https://custom.example.com", model = "custom-model", customHeaders = "x-test: value")
    )
    prefs.saveProviderProfiles(AgentKind.CLAUDE_CODE, profiles)
    val loaded = prefs.loadProviderProfiles(AgentKind.CLAUDE_CODE, vault)
    assertEquals(profiles.size, loaded.size)
    assertEquals(profiles[0].kind, loaded[0].kind)
    assertEquals(profiles[0].baseUrl, loaded[0].baseUrl)
    assertEquals(profiles[0].customHeaders, loaded[0].customHeaders)
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.pocket.dev.data.AppPreferencesProviderTest.testSaveAndLoadProviderProfiles"`

Expected: FAIL — methods don't exist

- [ ] **Step 3: Implement `saveProviderProfiles` and `loadProviderProfiles` in AppPreferences.kt**

Add JSON array storage under key `provider_profiles_${agent.stableId}`. Each entry:
```json
{
  "id": "uuid",
  "kind": "ANTHROPIC",
  "baseUrl": "https://api.anthropic.com",
  "model": "claude-3",
  "customHeaders": "",
  "protocol": "ANTHROPIC",
  "openRouterProviderOrder": "",
  "openRouterAllowFallbacks": true
}
```
Use `ProviderProfile.copy()` for defaults. Fixed kinds (OPENCODE_ZEN, OPENCODE_GO, NVIDIA_NIM) always resolve baseUrl/protocol from enum defaults.

- [ ] **Step 4: Implement `migrateLegacyProviderPrefs` in AppPreferences.kt**

On load, if `provider_profiles_${agent}` is empty but legacy `provider_kind`/`provider_${agent}_kind` exists, create a single profile from legacy values, save it, and clear legacy keys. Called from `loadProviderProfiles`.

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew test --tests "com.pocket.dev.data.AppPreferencesProviderTest.testSaveAndLoadProviderProfiles"`

Expected: PASS

- [ ] **Step 6: Add test for migration**

```kotlin
@Test
fun testMigrateLegacyPrefs() {
    val prefs = AppPreferences(context)
    // Set legacy prefs
    prefs.preferences.edit()
        .putString("provider_kind", "ANTHROPIC")
        .putString("provider_base_url", "https://legacy.example.com")
        .putString("provider_model", "legacy-model")
        .apply()
    val loaded = prefs.loadProviderProfiles(AgentKind.CLAUDE_CODE, vault)
    assertEquals(1, loaded.size)
    assertEquals(ProviderKind.ANTHROPIC, loaded[0].kind)
    assertEquals("https://legacy.example.com", loaded[0].baseUrl)
    // Legacy keys should be cleared
    assertFalse(prefs.preferences.contains("provider_kind"))
}
```

- [ ] **Step 7: Run migration test**

Run: `./gradlew test --tests "com.pocket.dev.data.AppPreferencesProviderTest.testMigrateLegacyPrefs"`

Expected: PASS

- [ ] **Step 8: Commit**

```bash
git add app/src/main/java/com/pocket/dev/data/AppPreferences.kt app/src/test/java/com/pocket/dev/data/AppPreferencesProviderTest.kt
git commit -m "feat: add provider_profiles array storage with legacy migration"
```

---

### Task 8.2: Update ProviderProfile model for custom provider support

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/model/Models.kt`
- Test: `app/src/test/java/com/pocket/dev/model/ProviderProfileTest.kt` (new)

**Interfaces:**
- Consumes: existing `ProviderKind`, `ProviderProtocol`
- Produces: `ProviderProfile` with new `id: String` and `protocol: ProviderProtocol` fields

- [ ] **Step 1: Write failing test for custom provider protocol**

```kotlin
@Test
fun testCustomProviderProtocolSelection() {
    val profile = ProviderProfile(
        id = "test-id",
        kind = ProviderKind.CUSTOM,
        baseUrl = "https://custom.example.com",
        model = "custom-model",
        protocol = ProviderProtocol.OPENAI_CHAT
    )
    assertEquals(ProviderProtocol.OPENAI_CHAT, profile.protocol)
    assertEquals(ProviderKind.CUSTOM, profile.kind)
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.pocket.dev.model.ProviderProfileTest.testCustomProviderProtocolSelection"`

Expected: FAIL — `protocol` field doesn't exist

- [ ] **Step 3: Add `id: String` and `protocol: ProviderProtocol` to ProviderProfile data class**

Default `id = UUID.randomUUID().toString()`. Default `protocol = kind.protocol`. For `CUSTOM` kind, protocol is user-selectable (default `ANTHROPIC_GATEWAY`). Update `copy()` to preserve id.

- [ ] **Step 4: Update `resolvedBaseUrl` and add `resolvedProtocol` computed properties**

```kotlin
val resolvedProtocol: ProviderProtocol get() = if (kind.fixedProtocol) kind.protocol else protocol
```

- [ ] **Step 5: Run test to verify it passes**

Run: `./gradlew test --tests "com.pocket.dev.model.ProviderProfileTest.testCustomProviderProtocolSelection"`

Expected: PASS

- [ ] **Step 6: Add JSON serialization test**

```kotlin
@Test
fun testProviderProfileJsonRoundtrip() {
    val profile = ProviderProfile(id = "fixed-id", kind = ProviderKind.CUSTOM, baseUrl = "https://x.com", model = "m", protocol = ProviderProtocol.OPENAI_CHAT)
    val json = profile.toJson()
    val parsed = ProviderProfile.fromJson(json)
    assertEquals(profile.id, parsed.id)
    assertEquals(profile.protocol, parsed.protocol)
}
```

- [ ] **Step 7: Implement `toJson()`/`fromJson()` extension functions in Models.kt**

- [ ] **Step 8: Run JSON test**

Run: `./gradlew test --tests "com.pocket.dev.model.ProviderProfileTest.testProviderProfileJsonRoundtrip"`

Expected: PASS

- [ ] **Step 9: Commit**

```bash
git add app/src/main/java/com/pocket/dev/model/Models.kt app/src/test/java/com/pocket/dev/model/ProviderProfileTest.kt
git commit -m "feat: add id and protocol to ProviderProfile for custom providers"
```

---

### Task 8.3: Update ApiKeyVault to work with provider profile IDs

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/data/ApiKeyVault.kt`
- Test: `app/src/test/java/com/pocket/dev/data/ApiKeyVaultProviderTest.kt` (new)

**Interfaces:**
- Consumes: existing `ApiKeyVault` methods
- Produces: vault keys now use provider profile ID (UUID) instead of `ProviderKind.name` for custom providers

- [ ] **Step 1: Write failing test for custom provider vault keys**

```kotlin
@Test
fun testCustomProviderVaultKeys() {
    val vault = ApiKeyVault(context)
    val customProviderId = "custom-provider-uuid-123"
    vault.add(customProviderId, "Test Key", "sk-test123")
    val keys = vault.list(customProviderId)
    assertEquals(1, keys.size)
    assertEquals("Test Key", keys[0].name)
    val secret = vault.get(customProviderId)
    assertEquals("sk-test123", secret)
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.pocket.dev.data.ApiKeyVaultProviderTest.testCustomProviderVaultKeys"`

Expected: FAIL — vault expects ProviderKind.name format

- [ ] **Step 3: Verify ApiKeyVault already works with arbitrary providerId strings**

The vault already uses `providerId: String` parameter — no code change needed. Just ensure tests pass.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew test --tests "com.pocket.dev.data.ApiKeyVaultProviderTest.testCustomProviderVaultKeys"`

Expected: PASS

- [ ] **Step 5: Add test for multiple custom providers with separate keys**

```kotlin
@Test
fun testMultipleCustomProvidersSeparateKeys() {
    val vault = ApiKeyVault(context)
    vault.add("custom-1", "Key 1", "sk-111")
    vault.add("custom-2", "Key 2", "sk-222")
    assertEquals("sk-111", vault.get("custom-1"))
    assertEquals("sk-222", vault.get("custom-2"))
}
```

- [ ] **Step 6: Run test**

Run: `./gradlew test --tests "com.pocket.dev.data.ApiKeyVaultProviderTest.testMultipleCustomProvidersSeparateKeys"`

Expected: PASS

- [ ] **Step 7: Commit**

```bash
git add app/src/test/java/com/pocket/dev/data/ApiKeyVaultProviderTest.kt
git commit -m "test: verify ApiKeyVault works with custom provider profile IDs"
```

---

### Task 8.4: Update MainViewModel for multi-provider management

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/ui/MainViewModel.kt`
- Test: `app/src/test/java/com/pocket/dev/ui/MainViewModelProviderTest.kt` (new)

**Interfaces:**
- Consumes: `AppPreferences.saveProviderProfiles/loadProviderProfiles`, `ApiKeyVault`
- Produces: 
  - `val providerProfiles: List<ProviderProfile>` (in state)
  - `fun addProviderProfile(profile: ProviderProfile)`
  - `fun updateProviderProfile(profile: ProviderProfile)`
  - `fun removeProviderProfile(profileId: String)`
  - `fun reorderProviderProfiles(fromIndex: Int, toIndex: Int)`
  - `fun setActiveProviderProfile(profileId: String)`
  - `fun getProviderProfile(profileId: String): ProviderProfile?`

- [ ] **Step 1: Write failing test for provider list management**

```kotlin
@Test
fun testAddAndRemoveProviderProfile() {
    val viewModel = createViewModel()
    val initial = viewModel.providerProfiles
    val newProfile = ProviderProfile(id = "new-1", kind = ProviderKind.CUSTOM, baseUrl = "https://x.com", model = "m")
    viewModel.addProviderProfile(newProfile)
    assertEquals(initial.size + 1, viewModel.providerProfiles.size)
    viewModel.removeProviderProfile("new-1")
    assertEquals(initial.size, viewModel.providerProfiles.size)
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew test --tests "com.pocket.dev.ui.MainViewModelProviderTest.testAddAndRemoveProviderProfile"`

Expected: FAIL — methods don't exist

- [ ] **Step 3: Add `providerProfiles` to `AppUiState`**

```kotlin
val providerProfiles: List<ProviderProfile> = emptyList()
val activeProviderProfileId: String? = null
```

- [ ] **Step 4: Implement `loadProviderProfiles` in `initialize()`**

Call `preferences.loadProviderProfiles(agentKind, vault)` and populate state.

- [ ] **Step 5: Implement `addProviderProfile` / `updateProviderProfile` / `removeProviderProfile`**

Each modifies the list, calls `preferences.saveProviderProfiles(agentKind, updatedList)`, updates state. `removeProviderProfile` also calls `vault.remove(profileId)`.

- [ ] **Step 6: Implement `reorderProviderProfiles`**

Swap indices in list, save, update state.

- [ ] **Step 7: Implement `setActiveProviderProfile`**

Update `activeProviderProfileId` in state. Used for failover — first provider in list is primary.

- [ ] **Step 8: Update `pingApi` / `validateProvider` / `discoverModels` to use active profile**

Get active profile via `providerProfiles.firstOrNull { it.id == activeProviderProfileId } ?: providerProfiles.firstOrNull()`.

- [ ] **Step 9: Run test to verify it passes**

Run: `./gradlew test --tests "com.pocket.dev.ui.MainViewModelProviderTest.testAddAndRemoveProviderProfile"`

Expected: PASS

- [ ] **Step 10: Add test for reorder**

```kotlin
@Test
fun testReorderProviderProfiles() {
    val viewModel = createViewModel()
    // add 3 profiles...
    viewModel.reorderProviderProfiles(2, 0) // move last to first
    assertEquals("profile-3", viewModel.providerProfiles[0].id)
}
```

- [ ] **Step 11: Run reorder test**

Run: `./gradlew test --tests "com.pocket.dev.ui.MainViewModelProviderTest.testReorderProviderProfiles"`

Expected: PASS

- [ ] **Step 12: Commit**

```bash
git add app/src/main/java/com/pocket/dev/ui/MainViewModel.kt app/src/test/java/com/pocket/dev/ui/MainViewModelProviderTest.kt
git commit -m "feat: multi-provider management in MainViewModel"
```

---

### Task 8.5: Build Provider List UI (AgentScreen + SettingsScreenModern)

**Files:**
- Modify: `app/src/main/java/com/pocket/dev/ui/AgentScreen.kt`
- Modify: `app/src/main/java/com/pocket/dev/ui/SettingsScreenModern.kt`
- Test: `app/src/androidTest/java/com/pocket/dev/ui/ProviderListUITest.kt` (new)

**Interfaces:**
- Consumes: `MainViewModel.providerProfiles`, `addProviderProfile`, `updateProviderProfile`, `removeProviderProfile`, `reorderProviderProfiles`, `setActiveProviderProfile`
- Produces: Composable `ProviderListScreen` (shared) with:
  - Reorderable list (drag handle) of saved providers
  - "+ Add provider" card at top when empty, or at bottom
  - Preset quick-add buttons: Anthropic, OpenRouter, DeepSeek, Kimi, NVIDIA, Ollama/local
  - Per-provider: edit (pencil), delete (trash), test connection, manage keys
  - Custom provider form: name, base URL, model, API key, headers, protocol dropdown

- [ ] **Step 1: Write failing UI test for provider list rendering**

```kotlin
@Test
fun testProviderListShowsAddButtonWhenEmpty() {
    composeRule.setContent { ProviderListScreen(viewModel = mockViewModel(emptyList())) }
    composeRule.onNodeWithText("Add provider").assertExists()
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew connectedAndroidTest --tests "com.pocket.dev.ui.ProviderListUITest.testProviderListShowsAddButtonWhenEmpty"`

Expected: FAIL — composable doesn't exist

- [ ] **Step 3: Create shared `ProviderListContent` composable**

Extract common UI from AgentScreen/SettingsScreenModern. Takes:
```kotlin
@Composable
fun ProviderListContent(
    profiles: List<ProviderProfile>,
    onAddProvider: () -> Unit,
    onEditProvider: (ProviderProfile) -> Unit,
    onRemoveProvider: (String) -> Unit,
    onReorder: (Int, Int) -> Unit,
    onTestConnection: (ProviderProfile) -> Unit,
    onManageKeys: (ProviderProfile) -> Unit,
)
```

- [ ] **Step 4: Implement provider list with `LazyColumn` + `ItemTouchHelper` for drag-reorder**

Use `Modifier.dragAndDropSource`/`dragAndDropTarget` (Compose 1.7+) or `ItemTouchHelperCallback` via `AndroidView`.

- [ ] **Step 5: Implement "+ Add provider" card with preset buttons**

Grid of 6 preset cards (Anthropic, OpenRouter, DeepSeek, Kimi, NVIDIA, Ollama). Each fills form with defaults:
- Anthropic: kind=ANTHROPIC, protocol=ANTHROPIC, baseUrl=default
- OpenRouter: kind=LLM_ROUTER, protocol=OPENROUTER, baseUrl=default
- DeepSeek: kind=DEEPSEEK, protocol=ANTHROPIC_GATEWAY, baseUrl=default
- Kimi: kind=KIMI, protocol=ANTHROPIC_GATEWAY, baseUrl=default
- NVIDIA: kind=NVIDIA_NIM, protocol=OPENAI_CHAT, baseUrl=default
- Ollama/local: kind=CUSTOM, protocol=OPENAI_CHAT, baseUrl="http://10.0.2.2:11434/v1"

- [ ] **Step 6: Implement custom provider form bottom sheet**

Fields: Name (auto from kind), Base URL, Model, API Key, Headers (textarea), Protocol (dropdown: Anthropic / OpenAI Chat / OpenAI Responses).

- [ ] **Step 7: Wire up AgentScreen to use shared ProviderListContent**

Replace existing provider config section.

- [ ] **Step 8: Wire up SettingsScreenModern to use shared ProviderListContent**

Replace existing provider config section.

- [ ] **Step 9: Run UI test**

Run: `./gradlew connectedAndroidTest --tests "com.pocket.dev.ui.ProviderListUITest.testProviderListShowsAddButtonWhenEmpty"`

Expected: PASS

- [ ] **Step 10: Add test for preset button fills form**

```kotlin
@Test
fun testAnthropicPresetFillsForm() {
    composeRule.setContent { ProviderListScreen(viewModel = mockViewModel(emptyList())) }
    composeRule.onNodeWithText("Anthropic").performClick()
    // Verify form fields populated
    composeRule.onNodeWithTag("base_url_field").assertTextEquals("https://api.anthropic.com")
}
```

- [ ] **Step 11: Run preset test**

Expected: PASS

- [ ] **Step 12: Commit**

```bash
git add app/src/main/java/com/pocket/dev/ui/AgentScreen.kt app/src/main/java/com/pocket/dev/ui/SettingsScreenModern.kt app/src/androidTest/java/com/pocket/dev/ui/ProviderListUITest.kt
git commit -m "feat: provider list UI with presets, reorder, custom provider form"
```

---

### Task 8.6: Integration test for save/load/migrate flow

**Files:**
- Test: `app/src/androidTest/java/com/pocket/dev/ui/ProviderIntegrationTest.kt` (new)

**Interfaces:**
- Consumes: Full stack (AppPreferences → MainViewModel → UI)
- Produces: End-to-end verification

- [ ] **Step 1: Write integration test for legacy migration → add custom provider → reorder → persist**

```kotlin
@Test
fun testLegacyMigrationAndCustomProviderFlow() {
    // 1. Set legacy prefs
    // 2. Launch app
    // 3. Verify provider list has 1 migrated provider
    // 4. Add custom provider via UI
    // 5. Reorder: custom first
    // 6. Kill process, relaunch
    // 7. Verify order persisted, keys in vault
}
```

- [ ] **Step 2: Run test to verify it fails**

Expected: FAIL

- [ ] **Step 3: Fix any integration issues found**

- [ ] **Step 4: Run test to verify it passes**

Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/androidTest/java/com/pocket/dev/ui/ProviderIntegrationTest.kt
git commit -m "test: integration test for provider migration and custom provider flow"
```

---

### Task 8.7: Final verification and CI

**Files:**
- All modified files

- [ ] **Step 1: Run full test suite**

Run: `./gradlew test connectedAndroidTest`

Expected: ALL PASS

- [ ] **Step 2: Build debug APK**

Run: `./gradlew assembleDebug`

Expected: SUCCESS

- [ ] **Step 3: Push to GitHub and watch CI**

```bash
git push origin main
gh run watch <run_id> --exit-status
```

Expected: CI GREEN

- [ ] **Step 4: Final commit message**

```bash
git commit --allow-empty -m "feat: Task 8 complete — unlimited custom providers with presets, vault, failover"
git push origin main
```

---

## Execution Order Summary

| Task | Description | Depends On |
|------|-------------|------------|
| 8.1 | AppPreferences provider_profiles storage + migration | — |
| 8.2 | ProviderProfile model: id + protocol | — |
| 8.3 | ApiKeyVault custom provider keys | — |
| 8.4 | MainViewModel multi-provider management | 8.1, 8.2, 8.3 |
| 8.5 | Provider List UI (shared) | 8.4 |
| 8.6 | Integration test | 8.5 |
| 8.7 | CI verification | 8.6 |

All tasks can be executed sequentially. Each produces a working, testable increment.