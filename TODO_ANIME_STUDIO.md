# Anime Studio Integration — Remaining Tasks (Tasks 3-6)

> Base: CI green at commit `880fb2c` (Task 2 complete: rust-anime-engine v0.2 integrated)

---

## ✅ Completed
| Task | Commit | Description |
|------|--------|-------------|
| 1 | `095d29a` | `tools_catalog.json` — Lightpanda, Kokoro/Piper ONNX, JCode + 9 agents, no FFmpeg |
| 2 | `880fb2c` | `libanime_engine.so` + `AnimeEngineBridge.kt` + `AnimeModels.kt` (JNI bridge, Hybrid PNG/WebP/SVG, cel shader, lip-sync, bloom, particles, color grading) |

---

## 📋 Remaining Anime Studio Tasks

### Task 3 — Hybrid Voice & Emotion DSP (`voice_dsp.rs` + `HybridVoiceEngine.kt`)
**Files to create:**
- `app/src/main/java/com/jarves/mh/runtime/anime/HybridVoiceEngine.kt` — Kotlin wrapper for:
  - On-demand Kokoro TTS (ONNX) download + inference via `libanime_engine.so` JNI
  - On-demand Piper TTS (ONNX) download + inference
  - Speaker Vector Blending (30+ voices from `VoiceProfile.speaker_blend`)
  - Rust Emotion DSP: `crying`, `angry`, `whisper`, `flashback`, `mecha_radio`
  - Procedural SFX generation
  - Timeline audio mixing with BGM auto-ducking (already in Rust `mix_timeline_audio`)

**JNI bindings needed in `AnimeEngineBridge.kt`:**
- `nativeProcessVoice` ✅ (already exists)
- `nativeMixTimelineAudio` ✅ (already exists)
- Add: `nativeGenerateTtsKokoro(text, speakerId, outWav)`
- Add: `nativeGenerateTtsPiper(text, speakerId, outWav)`
- Add: `nativeGenerateSfx(kind, paramsJson, outWav)`

**Assets:** Download ONNX models on-demand to `filesDir/tts/` (Kokoro ~85 MB, Piper ~45 MB)

---

### Task 4 — Lightpanda Art Bridge + Native Image/Video Exporter
**Files to create:**
- `app/src/main/java/com/jarves/mh/runtime/anime/LightpandaArtBridge.kt`
  - Start Lightpanda binary (`lightpanda serve --port 9222`) in sandbox
  - CDP client to automate web AI art tools (free/local endpoints)
  - Download generated PNG/WebP assets to `project/assets/`
- `app/src/main/java/com/jarves/mh/runtime/anime/MediaCodecExporter.kt`
  - Single-frame PNG/WebP export (manga/poster/thumbnail)
  - Video export: `MediaCodec` (H.264/HEVC) + `MediaMuxer` (.mp4) — **zero FFmpeg**
- `app/src/main/java/com/jarves/mh/runtime/anime/AudioMixer.kt`
  - AndroidX Media3 `Transformer` for voiceover + BGM auto-ducking
  - PNG sequence → MP4 with audio

**JNI bindings:** Already covered by `nativeRenderFramePng`, `nativeMixTimelineAudio`

---

### Task 5 — `AnimeStudioMcpServer.kt` + `skills/anime-studio/SKILL.md`
**Files to create:**
- `app/src/main/java/com/jarves/mh/mcp/anime/AnimeStudioMcpServer.kt`
  - Tools to register:
    - `anime_validate(projectPath)`
    - `anime_preview_frame(projectPath, timeMs, outPng)`
    - `anime_colorize_lineart(lineartPng, seedsJson, outPng)`
    - `anime_generate_art(prompt, style, mode, outPng)` — Lightpanda/free/local AI
    - `anime_voice_design(projectPath, characterId, text, emotion, outWav)`
    - `anime_export_mp4(projectPath, outPath, fps, width, height)`
    - `anime_frames_to_mp4(framesDir, audioWav, outPath, fps)`
- `app/src/main/assets/skills/anime-studio/SKILL.md`
  - No-FFmpeg rule, on-demand TTS, Lightpanda CDP usage

---

### Task 6 — `AnimeStudioScreen.kt` + Pages UI + Full Verification
**Files to create:**
- `app/src/main/java/com/jarves/mh/ui/anime/AnimeStudioScreen.kt` — Jetpack Compose:
  - **Top:** Live Preview Player (Draft 480p @ 15-24fps) + `FileObserver` hot-reload
  - **Mid:** Interactive Sketch/Color Tap Canvas + Diff + Git Undo (1-tap checkpoint rollback)
  - **Bot:** Instant Feedback Bar → send feedback to running agent
- `app/src/main/java/com/jarves/mh/ui/PagesScreen.kt` — Add "Anime Studio" card
- **Verification:** `./gradlew testDebugUnitTest lintDebug assembleDebug` must pass

---

## 🔗 Pocket Dev Rebuild (12 tasks) — Starts After Anime Studio
> From `docs/POCKET_DEV_PLAN.md`

| # | Task | Depends On |
|---|------|------------|
| 1 | Rename to pocket Dev (`com.pocket.dev`) | — |
| 2 | Strip languages, quick project, project types, whats-new | 1 |
| 3 | New project model + SAF folder + GitHub import | 2 |
| 4 | New home screen (glass, grid, agent pill) | 3 |
| 5 | Read-only agent terminal (AntiGem style) | 4 |
| 6 | Real project preview (web, Android, hyperframes) | 5 |
| 7 | Catalog-driven agents (nothing built-in) | 6 |
| 8 | Unlimited custom providers | 7 |
| 9 | JCode-only teams | 7 |
| 10 | Storage/Documents/Hyperframes panels | 6 |
| 11 | Slim startup, drop legacy screens, shrink APK | 4 |
| 12 | Final verification + release | all |

---

## 🎯 Next Action
**Start Task 3** — Create `HybridVoiceEngine.kt` with on-demand Kokoro/Piper ONNX TTS + Speaker Vector Blending + Emotion DSP wrapper.