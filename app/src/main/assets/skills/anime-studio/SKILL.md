# Anime Studio MCP Skill

> **Purpose:** Provide agents with a complete toolkit for creating hand-drawn Japanese anime content — lineart colorization, cel shading, character rigging, lip-sync, voice synthesis, and MP4 export — all **without FFmpeg or Headless Chrome**.

---

## Architecture Overview

```
Android App (Kotlin + Jetpack Compose)
    │
    ├── AnimeStudioMcpServer.kt  ← MCP tool registry
    │
    ├── LightpandaArtBridge.kt   ← CDP automation via Lightpanda (~25.6 MB)
    │       └── lightpanda serve --port 9222 (inside proot Ubuntu sandbox)
    │
    ├── HybridVoiceEngine.kt     ← TTS + Rust emotion DSP
    │       ├── System TTS (built-in)
    │       ├── Kokoro ONNX (on-demand, ~85 MB)
    │       └── Piper ONNX (on-demand, ~45 MB)
    │
    ├── AnimeEngineBridge.kt     ← JNI → libanime_engine.so
    │       ├── nativeColorizeLineart (PaintMan AI + 2-tone cel shader)
    │       ├── nativeProcessVoice (pitch/formant/speed + emotions)
    │       ├── nativeMixTimelineAudio (dialogue + BGM auto-ducking)
    │       └── nativeGenerateSfx (procedural: footsteps, impact, magic…)
    │
    └── MediaCodecExporter.kt    ← MediaCodec (H.264/HEVC) + MediaMuxer (.mp4)
            └── Zero FFmpeg — Android native codec pipeline
```

---

## MCP Tools

All tools return JSON: `{ "success": true, "output": "..." }` or `{ "success": false, "error": "..." }`.

### 1. `anime_validate`
Validate an anime project directory (`scene.json` + `characters.json` + assets).

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `projectPath` | string | yes | Absolute path to project directory |

```json
{
  "tool": "anime_validate",
  "arguments": { "projectPath": "/sdcard/Projects/my-anime" }
}
```

### 2. `anime_preview_frame`
Render a single preview frame at a given timestamp.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `projectPath` | string | yes | Project directory |
| `timeMs` | integer | yes | Frame timestamp in milliseconds |
| `outPng` | string | yes | Output PNG path |
| `width` | integer | no | Width (default: 1280) |
| `height` | integer | no | Height (default: 720) |

### 3. `anime_colorize_lineart`
PaintMan-style offline AI lineart colorizer + 2-tone Japanese cel shader.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `lineartPng` | string | yes | Input lineart (PNG/WebP/JPG) |
| `seedsJson` | string | yes | ColorizeSpec JSON (seeds with x, y, hex, shadow_hex, kind) |
| `outPng` | string | yes | Output colored PNG |

**ColorizeSpec example:**
```json
{
  "lightAngleDeg": -45,
  "gapClosePx": 1,
  "lineThreshold": 90,
  "underfillPx": 1,
  "addHairHighlight": true,
  "blushHex": "#f472b6",
  "seeds": [
    { "x": 512, "y": 300, "hex": "#ffe4c4", "kind": "Skin" },
    { "x": 512, "y": 150, "hex": "#8b4513", "shadowHex": "#4a2511", "kind": "Hair" },
    { "x": 300, "y": 400, "hex": "#4169e1", "shadowHex": "#1a3a8c", "kind": "Cloth" }
  ]
}
```

### 4. `anime_generate_art`
Generate anime lineart or painted backgrounds via Lightpanda CDP + free/local web AI endpoints.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `prompt` | string | yes | Text prompt (e.g., "anime girl, solo, white background, clean lineart") |
| `style` | string | no | Style hint (default: "anime_lineart") |
| `mode` | string | no | "lineart" or "painted" (default: "lineart") |
| `outPng` | string | yes | Output PNG path |
| `width` | integer | no | Width (default: 1024) |
| `height` | integer | no | Height (default: 1024) |
| `negative` | string | no | Negative prompt |

**Endpoints tried (in order):**
1. Local Stable Diffusion WebUI (`http://10.0.2.2:7860/sdapi/v1/txt2img`)
2. Local ComfyUI (`http://10.0.2.2:8188/prompt`)
3. Configurable free endpoints

> **Note:** Lightpanda binary must be installed in the sandbox at `/usr/local/bin/lightpanda`.

### 5. `anime_voice_design`
Synthesize character voice with emotion DSP.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `projectPath` | string | yes | Project directory (for `characters.json`) |
| `characterId` | string | yes | Character ID from `characters.json` |
| `text` | string | yes | Text to speak |
| `emotion` | string | yes | `neutral`, `happy`, `angry`, `crying`, `whisper`, `flashback`, `mecha_radio` |
| `outWav` | string | yes | Output WAV path |
| `speakerId` | string | no | Voice ID (default: "af_bella") |
| `engine` | string | no | `system`, `kokoro`, `piper` (default: "system") |

**Emotion DSP effects (Rust):**
- `crying` — 5.5 Hz tremolo + breath catches
- `angry` — +4% pitch, +8% speed, tanh saturation
- `whisper` — high-pass + noise modulation
- `flashback` — dual-tap echo reverb
- `mecha_radio` — 95 Hz ring modulation

**Speaker blending (30+ voices):**
```json
{
  "speaker_blend": { "af_bella": 0.6, "am_adam": 0.4 },
  "pitch_semitones": 0,
  "formant_ratio": 1.0,
  "speed": 1.0
}
```

### 6. `anime_export_mp4`
Full pipeline export: mix audio → render frames → mux to MP4.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `projectPath` | string | yes | Project directory |
| `outPath` | string | yes | Output MP4 path |
| `fps` | integer | no | Frames per second (default: 24) |
| `width` | integer | no | Width (default: 1280) |
| `height` | integer | no | Height (default: 720) |

**Pipeline:**
1. `nativeMixTimelineAudio` — dialogue + BGM with auto-ducking (25% BGM when speech active)
2. `nativeRenderFramePng` — render all frames via Rust (Hybrid PNG/WebP/SVG + cel shader)
3. `MediaCodecExporter` — MediaCodec (H.264) + MediaMuxer → MP4
4. Media3 Transformer — mux video + mixed audio

### 7. `anime_frames_to_mp4`
Mux existing PNG frames + audio WAV to MP4.

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `framesDir` | string | yes | Directory with frame_000001.png … |
| `audioWav` | string | yes | Mixed audio WAV |
| `outPath` | string | yes | Output MP4 path |
| `fps` | integer | no | FPS (default: 24) |

---

## Project Structure

```
/sdcard/Projects/my-anime/
├── scene.json          # ProjectFile: title, fps, width, height, duration_ms, scenes[]
├── characters.json     # CharactersFile: characters[] with rig + voice profiles
├── assets/
│   ├── lineart/        # Lineart PNGs for colorization
│   ├── backgrounds/    # Painted background PNG/WebP
│   ├── characters/     # Character rig parts (SVG/PNG/WebP)
│   └── audio/          # WAV files for dialogue, BGM, SFX
├── frames/             # Rendered frames (auto-generated)
└── mixed_audio.wav     # Auto-generated mixed audio
```

---

## Key Constraints (Agent Must Follow)

1. **Zero FFmpeg** — All video/audio via Android MediaCodec/MediaMuxer/Media3
2. **Zero Headless Chrome** — Web automation via Lightpanda CDP only
3. **On-demand models** — Kokoro/Piper ONNX downloaded only when first used
4. **Speaker blending** — Use `speaker_blend` map in `VoiceProfile` for 30+ voices
5. **Deterministic rendering** — Rust engine is frame-accurate; same inputs = same output
6. **Git checkpoints** — Every agent action creates a Git commit for instant undo

---

## Installation Requirements

| Component | Location | Size |
|-----------|----------|------|
| `libanime_engine.so` | `jniLibs/arm64-v8a/` | ~4.4 MB |
| `lightpanda` binary | Sandbox `/usr/local/bin/` | ~25.6 MB |
| Kokoro ONNX model | `filesDir/tts/kokoro/` | ~85 MB (on-demand) |
| Piper ONNX model | `filesDir/tts/piper/` | ~45 MB (on-demand) |

---

## Version

**Skill version:** 1.0.0  
**Requires:** Pocket Dev app with Anime Studio runtime (libanime_engine.so + Lightpanda)