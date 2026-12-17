# Anime Studio Integration — Remaining Tasks (Tasks 3-6)

> Base: CI green at commit `880fb2c` (Task 2 complete: rust-anime-engine v0.2 integrated)

---

## ✅ Completed
| Task | Commit | Description |
|------|--------|-------------|
| 1 | `095d29a` | `tools_catalog.json` — Lightpanda, Kokoro/Piper ONNX, JCode + 9 agents, no FFmpeg |
| 2 | `880fb2c` | `libanime_engine.so` + `AnimeEngineBridge.kt` + `AnimeModels.kt` (JNI bridge, Hybrid PNG/WebP/SVG, cel shader, lip-sync, bloom, particles, color grading) |
| 3 | `da58b84` | `HybridVoiceEngine.kt` + Rust SFX: System TTS + Kokoro/Piper on-demand, speaker blending (30+ voices), emotion DSP (crying/angry/whisper/flashback/mecha_radio), procedural SFX, timeline mixing with auto-ducking |
| 4 | `f273ebc` | `LightpandaArtBridge.kt` + `MediaCodecExporter.kt` + `AudioMixer.kt`: Lightpanda CDP art generation, MediaCodec (H.264/HEVC) + MediaMuxer MP4 export, zero-FFmpeg pipeline |
| 5 | `56f8a42` | `AnimeStudioMcpServer.kt` + `SKILL.md`: 7 MCP tools (validate, preview_frame, colorize_lineart, generate_art, voice_design, export_mp4, frames_to_mp4) with full agent-facing docs |
| 6 | `9a0efbb` | `AnimeStudioScreen.kt` created + integrated in `PocketDevApp.kt` (no separate `PagesScreen.kt`); Settings button removed |

---

## 📋 Remaining Anime Studio Task
> None. All Anime Studio Tasks 1-6 are complete.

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
All Anime Studio tasks complete. Ready to proceed to Pocket Dev rebuild tasks.