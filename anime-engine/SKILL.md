---
name: rust-anime-engine
description: Lightweight 100% offline Japanese Anime & Voice Studio using rust-anime-engine (Zero-Chrome, Zero-FFmpeg). Use when creating, colorizing, animating, or mixing anime scenes, characters, or voiceovers.
---

# Rust Anime Engine — AI Agent Skill Guide (10/10 Quality)

## 1. Strict Rules (Never Violate)
1. **ZERO Chrome / Chromium / Puppeteer / Playwright** for rendering pixels.
2. **ZERO FFmpeg / ImageMagick** for frames or audio. Use `anime-engine` CLI or JNI (`AnimeEngineBridge`) + Android `MediaCodec`/`MediaMuxer`.
3. **Deterministic `time_ms` Contract:** Every frame must be reproducible from `time_ms` alone (never use `Date.now()` or unseeded randomness).
4. **Always `validate` before `render`:** Run `anime-engine validate <project_dir>` and fix all missing paths before rendering frames.

---

## 2. CLI Commands (`anime-engine`)
- `anime-engine validate <project_dir>` — Validate `scene.json`, `characters.json`, and all asset paths.
- `anime-engine analyze <lineart.png|jpg|webp> [threshold=110] [gap_close_px=1] [min_area=30]` — Extract closed interior regions with guaranteed `(seed_x, seed_y)` coordinates and `bbox`.
- `anime-engine colorize <lineart.png|jpg|webp> <color_spec.json> <out.png>` — PaintMan-style flood-fill, underfill, pinhole healing, 2-tone cel shading, hair shine, eye gloss, and transparent cutout.
- `anime-engine render <project_dir> <time_ms> <width> <height> <out.png>` — Render a single deterministic frame.
- `anime-engine voice <in.wav> <out.wav> <pitch_semitones> <formant_ratio> <emotion>` — Apply character pitch/formant & emotion DSP (`neutral`, `happy`, `angry`, `crying`, `whisper`, `flashback`, `mecha_radio`).
- `anime-engine mix <project_dir> <out.wav>` — Mix dialogue + BGM with automatic BGM ducking and `fade_in_ms`/`fade_out_ms`.

---

## 3. Real Hand-Art Anime Workflow (Step-by-Step)
1. **Never use primitive geometric SVGs for characters or backgrounds** when real anime art is available. Use `.png`, `.webp`, or `.jpg` hand-drawn/AI-generated art.
2. **If starting from B&W G-pen lineart:**
   - Step A: Run `anime-engine analyze assets/lineart.jpg 110 1 30` to get exact interior `(seed_x, seed_y)` points.
   - Step B: Build `color_spec.json` mapping each region to `hex`, optional `shadow_hex`, and `kind` (`skin`, `hair`, `cloth`, `eye`, `metal`, `background`), with `light_angle_deg: 55.0` (top-left light).
   - Step C: Run `anime-engine colorize assets/lineart.jpg color_spec.json assets/char_colored.png`.
3. **Choose the right Rig Mode in `characters.json`:**
   - **Unified Portrait Hybrid Rig (Recommended for hand-drawn art):** Set `"portrait": "assets/char_colored.png"` plus optional `"eyes_closed_svg"`, `"mouth_open_svg"`, `"mouth_wide_svg"`, `"mouth_patch_bg_hex"`, `"back_hair"`, `"front_hair"`. Avoids detached limbs.
   - **Multi-Part Cutout Rig:** Use `body_svg`, `head_svg`, `left_arm_svg`, `right_arm_svg`, `back_hair`, `front_hair`, `eyebrows`, `eyes_open_svg`/`eyes_closed_svg`, `mouth_*_svg` (all accept `.png`, `.webp`, `.jpg`, or `.svg`).

---

## 4. 10/10 Scene Polish Checklist (`scene.json`)
- **Color Harmony:** Match character `tint_hex` to the scene lighting (e.g., `"#dce6ff"` for night moonlight, `"#ffedd5"` for golden sunset).
- **Cinematic `fx` Block:**
  - `bloom_strength`: `0.35`–`0.50` for glowing moon/magic/city lights.
  - `color_grade`: `"night_moon"`, `"golden_sunset"`, `"sakura_spring"`, `"dramatic_rain"`, or `"cyber_neon"`.
  - `particles`: `"sakura"`, `"rain"`, `"embers"`, or `"dust"` (`particle_count`: `25`–`50`).
  - `vignette`: `0.25`–`0.40`; `letterbox_pct`: `0.0` (TV) or `0.08`–`0.11` (theatrical movie).
  - `camera_shake`: `0.0` (calm) or `1.5`–`4.0` (impact/action).
  - `time_scale`: `1.0` (normal), `0.5` (slow-mo), `1.5` (fast).
- **Scene Transitions:** On scene 2+, set `"transition_in": "crossfade" | "dip_to_black" | "zoom_through" | "slide_left" | "slide_right"` and `"transition_ms": 400..700`.
- **Audio Polish:** Set `"fade_in_ms": 250` and `"fade_out_ms": 400` on BGM cues; `"is_bgm": true` enables automatic ducking during dialogue.
