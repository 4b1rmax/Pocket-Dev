# FreeLLMAPI Integration Design Document

**Date:** 2026-12-15  
**Project:** Pocket Dev (com.pocket.dev)  
**Status:** Design Phase - Awaiting Approval

---

## 1. Intent & Why

**Goal:** Build a lightweight, embedded **FreeLLMAPI gateway** inside Pocket Dev that:
- Runs automatically as an in-app HTTP proxy (Ktor/Coroutine-based, no external binary)
- Normalizes all agent requests (Claude Code, OpenCode, Antigravity, future agents) to provider-specific formats
- Manages multiple provider API keys (HAL-X, AI SENSE, AI Horde, OVH AI Endpoints, Kilo Gateway) centrally
- Provides a beautiful, dedicated dashboard screen for key management and monitoring
- Keeps app startup fast and memory-low for low-end devices via lazy loading

**Why now:** Current architecture has provider logic scattered across `ProviderApiClient`, `AgentScreen`, `SettingsScreenModern`, `ProviderProfilesScreen`. A unified gateway eliminates duplication, enables failover/load-balancing across providers, and gives users a single "source of truth" for all API keys.

---

## 2. Goals, Non-Goals, Anti-Goals

### Goals
- [ ] Embedded Ktor HTTP server starts on app launch (background coroutine, <50ms overhead)
- [ ] Single `/v1/chat/completions` endpoint accepts OpenAI format; translates to Anthropic/OpenAI/Claude Login per provider
- [ ] Provider registry: HAL-X, AI SENSE, AI Horde, OVH AI, Kilo Gateway + Custom
- [ ] Dedicated `FreeLLMAPIScreen` with: key vault, health checks, usage stats, failover ordering
- [ ] All existing agents (Claude Code, OpenCode, Antigravity) route through gateway transparently
- [ ] WebView-based preview for hyperframes + web designs (hot reload via WebSocket)
- [ ] Startup <2s on low-end (deferred init, baseline profiles, lazy screens)

### Non-Goals
- ❌ No external binary bundling (Termux/Go/Rust)
- ❌ No self-hosted model inference (this is a gateway, not ollama)
- ❌ No breaking changes to existing agent runtimes (they keep working)

### Anti-Goals
- 🚫 Heavy dependencies (no Netty, no full Spring)
- 🚫 Blocking I/O on main thread
- 🚫 Duplicate key storage (FreeLLMAPI becomes *the* vault; `ApiKeyVault` wraps it)

---

## 3. Constraints

| Constraint | Detail |
|------------|--------|
| **Min SDK** | 28 (Android 9) |
| **Target SDK** | 36 |
| **Arch** | arm64-v8a only |
| **Runtime** | Kotlin Coroutines + Ktor 3.x (CIO engine) |
| **Storage** | EncryptedSharedPreferences + Android Keystore (existing `ApiKeyVault`) |
| **Network** | Cleartext only for localhost/10.0.2.2 (existing `LocalNetwork.isPlainHttpAllowed`) |
| **Build** | Must not increase APK >500KB; no new native libs |

---

## 4. Approaches Considered

### Approach A: Embedded Ktor Proxy (Selected)
- **Pros:** Pure Kotlin, coroutine-native, zero native deps, hot reload friendly, testable
- **Cons:** Slightly larger than raw `ServerSocket` (~200KB)
- **Verdict:** Best balance of maintainability and performance

### Approach B: External Binary (Go/Rust)
- **Pros:** Tiny memory footprint, mature HTTP stacks
- **Cons:** JNI complexity, binary size, ARM64-only builds, harder to update, Termux dependency
- **Verdict:** Rejected - user explicitly chose embedded

### Approach C: OkHttp Interceptor Only
- **Pros:** No server, just request rewriting
- **Cons:** Can't do failover/load-balancing, no central health monitoring, each agent needs own config
- **Verdict:** Rejected - doesn't meet "single gateway" goal

---

## 5. Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                      Pocket Dev App                             │
├─────────────────────────────────────────────────────────────────┤
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐              │
│  │Claude Code  │  │  OpenCode   │  │ Antigravity │   Agents    │
│  │  Runtime    │  │  Runtime    │  │   Runtime   │              │
│  └──────┬──────┘  └──────┬──────┘  └──────┬──────┘              │
│         │                │                │                      │
│         ▼                ▼                ▼                      │
│  ┌─────────────────────────────────────────────────────────┐    │
│  │              FreeLLMAPI Gateway (Ktor Server)           │    │
│  │  localhost:8765/v1/chat/completions                     │    │
│  │  ├── Request Normalizer (OpenAI → Provider Format)      │    │
│  │  ├── Provider Router (Failover, Round-Robin, Priority)  │    │
│  │  ├── Key Vault Adapter (wraps ApiKeyVault)              │    │
│  │  ├── Health Monitor (periodic /models ping)             │    │
│  │  └── Usage Tracker (tokens, latency, errors)            │    │
│  └────────────────────────┬────────────────────────────────┘    │
│                           │                                      │
│         ┌─────────────────┼─────────────────┐                   │
│         ▼                 ▼                 ▼                   │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐              │
│  │  HAL-X      │  │ AI SENSE    │  │ AI Horde    │  Providers  │
│  │  (Anthropic)│  │ (OpenAI)    │  │ (OpenAI)    │              │
│  └─────────────┘  └─────────────┘  └─────────────┘              │
│  ┌─────────────┐  ┌─────────────┐                               │
│  │ OVH AI      │  │ Kilo Gateway│                               │
│  │ (OpenAI)    │  │ (OpenAI)    │                               │
│  └─────────────┘  └─────────────┘                               │
└─────────────────────────────────────────────────────────────────┘
```

### 5.1 Request Flow

```
Agent Request (any format)
        │
        ▼
┌───────────────────┐
│ FreeLLMAPI Client │  (injected into each runtime's HTTP client)
│  - Base URL: http://localhost:8765/v1
│  - Auth: Bearer <gateway-token>
└─────────┬─────────┘
          │
          ▼
┌─────────────────────────────────────┐
│ FreeLLMAPI Gateway (Ktor)           │
│ 1. Parse OpenAI ChatCompletion req  │
│ 2. Select provider (failover order) │
│ 3. Get active key from KeyVault     │
│ 4. Transform to provider format:    │
│    - Anthropic: /v1/messages        │
│    - OpenAI:   /chat/completions    │
│    - Claude:   CLI token exchange   │
│ 5. Forward, stream response back    │
│ 6. Record usage/latency             │
└─────────────────────────────────────┘
```

### 5.2 Provider Protocol Mapping

| Provider | Protocol | Endpoint Pattern | Auth |
|----------|----------|------------------|------|
| HAL-X | Anthropic | `https://api.hal-x.com/anthropic/v1/messages` | Bearer |
| AI SENSE | OpenAI | `https://api.aisense.io/v1/chat/completions` | Bearer |
| AI Horde | OpenAI | `https://aihorde.net/api/v1/chat/completions` | Bearer |
| OVH AI | OpenAI | `https://ai.endpoints.ovh.net/v1/chat/completions` | Bearer |
| Kilo Gateway | OpenAI | `https://api.kilo.ai/v1/chat/completions` | Bearer |
| Custom | Configurable | User-defined | Bearer/Custom |

---

## 6. Components

### 6.1 `FreeLLMAPIServer` (Core)
```kotlin
class FreeLLMAPIServer(
    private val context: Context,
    private val keyVault: ApiKeyVault,
    private val preferences: AppPreferences,
) {
    private val server = embeddedServer(CIO, port = 8765, host = "127.0.0.1") {
        install(ContentNegotiation) { json() }
        install(CORS) { anyHost() }
        routing {
            post("/v1/chat/completions") { handleChatCompletion() }
            get("/v1/models") { handleListModels() }
            get("/health") { call.respondText("OK") }
            get("/v1/providers/health") { handleProviderHealth() }
        }
    }
    
    fun start() = server.start()
    fun stop() = server.stop()
}
```
- **Lifecycle:** Started in `MainViewModel.init()` via `viewModelScope.launch(Dispatchers.IO)`
- **Port:** Fixed 8765 (localhost only, no firewall issues)
- **Auth:** Gateway token stored in `AppPreferences` (auto-generated on first run)

### 6.2 `ProviderRegistry` (Configuration)
```kotlin
@Serializable
data class ProviderConfig(
    val id: String,           // "hal-x", "ai-sense", "ai-horde", "ovh-ai", "kilo"
    val name: String,
    val protocol: ProviderProtocol,
    val baseUrl: String,
    val defaultModel: String,
    val modelsEndpoint: String,
    val chatEndpoint: String,
    val supportsStreaming: Boolean = true,
    val capabilities: Set<ModelCapability> = emptySet(),
)

object BuiltInProviders {
    val HAL_X = ProviderConfig(...)
    val AI_SENSE = ProviderConfig(...)
    val AI_HORDE = ProviderConfig(...)
    val OVH_AI = ProviderConfig(...)
    val KILO_GATEWAY = ProviderConfig(...)
    val ALL = listOf(HAL_X, AI_SENSE, AI_HORDE, OVH_AI, KILO_GATEWAY)
}
```

### 6.3 `RequestTransformer` (Format Normalization)
```kotlin
interface RequestTransformer {
    fun toProviderRequest(openAiReq: ChatCompletionRequest, config: ProviderConfig): HttpRequest
    fun fromProviderResponse(response: HttpResponse, stream: Boolean): ChatCompletionResponse
}

class AnthropicTransformer : RequestTransformer { ... }
class OpenAITransformer : RequestTransformer { ... }
class ClaudeLoginTransformer : RequestTransformer { ... } // Special: uses CLI token
```

### 6.4 `ProviderRouter` (Failover & Load Balancing)
```kotlin
class ProviderRouter(
    private val registry: ProviderRegistry,
    private val keyVault: ApiKeyVault,
    private val healthMonitor: HealthMonitor,
) {
    enum class Strategy { PRIORITY_FAILOVER, ROUND_ROBIN, LEAST_LATENCY }
    
    suspend fun selectProvider(
        requestedModel: String?,
        strategy: Strategy = Strategy.PRIORITY_FAILOVER
    ): ProviderSelectionResult
}
```
- **Priority order** = user-defined in `FreeLLMAPIScreen` (drag-reorder)
- **Health-aware:** Skips providers with `healthMonitor.isHealthy(providerId) == false`
- **Fallback:** If all fail, returns last error with provider message

### 6.5 `HealthMonitor`
- Periodic (every 5 min) `GET /v1/models` to each provider
- Updates `ProviderHealth` state (latency, lastSuccess, errorCount)
- Exposes `StateFlow<Map<String, ProviderHealth>>` for UI

### 6.6 `FreeLLMAPIScreen` (Dashboard UI)
**Tabs:**
1. **Providers** - Grid of provider cards (status, latency, active key, enable/disable, reorder)
2. **Keys** - Per-provider key management (add/edit/delete/activate, test connection)
3. **Usage** - Charts: tokens/day, latency p50/p99, error rate, cost estimate
4. **Settings** - Gateway token, port, logging level, auto-start

**Design:** Material 3, bento-grid cards, PocketOrange accent, dark/light support

### 6.7 `PreviewWebView` (Unified Preview)
```kotlin
@Composable
fun PreviewWebView(
    url: String,           // http://localhost:8765/preview/{sessionId}
    onConsoleMessage: (String) -> Unit,
    onError: (String) -> Unit,
) {
    AndroidView(factory = { ctx ->
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = PreviewWebViewClient(onConsoleMessage, onError)
            webChromeClient = PreviewWebChromeClient()
            loadUrl(url)
        }
    }, update = { it.reload() })
}
```
- **Hyperframe preview:** Serves `hyperframe://` assets via gateway's static file handler
- **Web preview:** Proxies `http://localhost:<dev-port>/` with hot-reload WebSocket injection
- **Single component** used in `WorkspaceScreen` (PREVIEW tab) and `HyperframesPanel`

---

## 7. Integration Points

| Existing Component | Change |
|-------------------|--------|
| `MainViewModel` | Start/stop `FreeLLMAPIServer` in `init()` / `onCleared()` |
| `ProviderApiClient` | New `FreeLLMAPIClient` impl; `discoverModels`/`validate` delegate to gateway |
| `AgentScreen` | Provider config UI reads from `FreeLLMAPIScreen` state; "Test Connection" calls gateway `/health` |
| `SettingsScreenModern` | "Provider Profiles" → opens `FreeLLMAPIScreen` |
| `ApiKeyVault` | New `FreeLLMAPIKeyVault` wrapper; `providerId` = gateway provider ID |
| `AppPreferences` | Store `gatewayToken`, `enabledProviders`, `providerOrder` |
| `RuntimeExecutionService` | Inject `baseUrl = "http://10.0.2.2:8765/v1"` + gateway token for all agents |

---

## 8. Data Models

```kotlin
@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Float? = null,
    val max_tokens: Int? = null,
    val stream: Boolean = false,
    val provider: String? = null,  // Optional: force specific provider
)

@Serializable
data class ChatCompletionResponse(
    val id: String,
    val object: String = "chat.completion",
    val created: Long = System.currentTimeMillis() / 1000,
    val model: String,
    val choices: List<Choice>,
    val usage: Usage,
)

@Serializable
data class ProviderHealth(
    val providerId: String,
    val isHealthy: Boolean,
    val latencyMs: Long,
    val lastCheck: Long,
    val errorCount: Int,
    val lastError: String?,
)

@Serializable
data class GatewayConfig(
    val token: String,
    val port: Int = 8765,
    val enabledProviderIds: List<String> = BuiltInProviders.ALL.map { it.id },
    val providerOrder: List<String> = BuiltInProviders.ALL.map { it.id },
    val logLevel: LogLevel = LogLevel.INFO,
)
```

---

## 9. UI/UX Design (Text Sketch)

```
┌─────────────────────────────────────────────────────┐
│ FreeLLMAPI Dashboard                    [Settings]  │
├─────────────────────────────────────────────────────┤
│ [Providers] [Keys] [Usage] [Logs]                   │
├─────────────────────────────────────────────────────┤
│  ┌─────────────────┐  ┌─────────────────┐          │
│  │ 🟢 HAL-X        │  │ 🟡 AI SENSE     │  ...     │
│  │ Anthropic       │  │ OpenAI          │          │
│  │ 120ms · 2.4k tok│  │ 240ms · 1.1k tok│          │
│  │ [●●●] Key: main │  │ [●○○] Key: prod │          │
│  │ [↑][↓][✎][🗑]   │  │ [↑][↓][✎][🗑]   │          │
│  └─────────────────┘  └─────────────────┘          │
│                                                     │
│  + Add Custom Provider                              │
└─────────────────────────────────────────────────────┘
```

---

## 10. Performance Optimizations (Low-End Devices)

| Technique | Implementation |
|-----------|----------------|
| **Lazy Screen Loading** | `FreeLLMAPIScreen` loaded via `rememberLazyState` only when tab selected |
| **Deferred Server Start** | `FreeLLMAPIServer.start()` in `viewModelScope.launch(Dispatchers.IO)` after `STARTUP_READY` |
| **Baseline Profiles** | Add `FreeLLMAPIServer` hot paths to `baseline-prof.txt` |
| **Coroutines Optimization** | `SupervisorJob` + `CorroutineExceptionHandler` for gateway; `distinctUntilChanged` on all StateFlows |
| **Memory** | Ktor CIO engine (no Netty), response streaming (no full body buffer), `weakReference` for WebView callbacks |
| **APK Size** | `minifyEnabled = true` for release; Ktor modules: `ktor-server-cio`, `ktor-server-core`, `ktor-serialization-kotlinx-json` only |

---

## 11. Migration Plan

1. **Phase 1:** Add `FreeLLMAPIServer` + `ProviderRegistry` + `RequestTransformer` (no UI)
2. **Phase 2:** Wire `ProviderApiClient` → gateway; add `FreeLLMAPIKeyVault` wrapper
3. **Phase 3:** Build `FreeLLMAPIScreen` (Providers + Keys tabs)
4. **Phase 4:** Add Usage/Logs tabs + `PreviewWebView` integration
5. **Phase 5:** Deprecate `ProviderProfilesScreen`; migrate settings entry point
6. **Phase 6:** Performance tuning + baseline profiles + low-end testing

---

## 12. Risks & Mitigations

| Risk | Mitigation |
|------|------------|
| Port 8765 conflict | Randomize on conflict (8765-8799); persist chosen port |
| Keystore encryption fails on old Android | Fallback to AES-GCM with derived key (existing `ApiKeyVault` logic) |
| Streaming response corruption | Use `ByteReadChannel` + `decodeExact` for SSE parsing; unit test with mocked responses |
| WebView memory leak | `WebView.destroy()` in `DisposableEffect`; `setWebViewClient(null)` |
| Gateway token leakage | Token never logged; stored in encrypted prefs; rotated on app reinstall |

---

## 13. Open Questions (Resolved by User)

| Question | Decision |
|----------|----------|
| Architecture | Embedded Ktor proxy |
| Request format | OpenAI format base; Anthropic only for Claude Code |
| Preview engine | WebView-based |
| Performance priority | Ultra-lightweight; lazy load everything |

---

## 14. Approval

**Design approved by:** _______________  
**Date:** _______________  
**Next step:** Invoke `superpowers:writing-plans` for implementation plan