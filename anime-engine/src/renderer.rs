use crate::colorizer::{load_raster_pixmap, parse_hex_rgb};
use crate::rig_motion::{compute_rig_motion, evaluate_layer_transform, MouthState};
use crate::schema::{
    BlendMode, CharacterDef, CharactersFile, ColorGrade, LayerKind, ParticleKind, ProjectFile,
    SceneFx, TransitionKind,
};
use crate::voice_dsp::WavAudio;
use resvg::tiny_skia::{
    BlendMode as SkiaBlend, Color, FillRule, FilterQuality, Paint, PathBuilder, Pixmap,
    PixmapPaint, Transform,
};
use resvg::usvg::{Options, Tree};
use std::collections::HashMap;
use std::path::Path;

pub enum CachedAsset {
    Svg(Tree),
    Raster(Pixmap),
}

impl CachedAsset {
    fn dimensions(&self) -> (f32, f32) {
        match self {
            CachedAsset::Svg(tree) => {
                let s = tree.size();
                (s.width(), s.height())
            }
            CachedAsset::Raster(px) => (px.width() as f32, px.height() as f32),
        }
    }
}

pub struct ProjectContext {
    pub base_dir: std::path::PathBuf,
    pub project: ProjectFile,
    pub characters: HashMap<String, CharacterDef>,
    pub asset_cache: HashMap<String, CachedAsset>,
    pub wav_cache: HashMap<String, WavAudio>,
}

impl ProjectContext {
    pub fn load(project_dir: &Path) -> Result<Self, String> {
        let scene_path = project_dir.join("scene.json");
        let scene_str = std::fs::read_to_string(&scene_path)
            .map_err(|e| format!("read {}: {e}", scene_path.display()))?;
        let project: ProjectFile =
            serde_json::from_str(&scene_str).map_err(|e| format!("parse scene.json: {e}"))?;

        let mut characters = HashMap::new();
        let chars_path = project_dir.join("characters.json");
        if chars_path.exists() {
            let chars_str = std::fs::read_to_string(&chars_path)
                .map_err(|e| format!("read {}: {e}", chars_path.display()))?;
            let parsed: CharactersFile = serde_json::from_str(&chars_str)
                .map_err(|e| format!("parse characters.json: {e}"))?;
            for c in parsed.characters {
                characters.insert(c.id.clone(), c);
            }
        }

        Ok(Self {
            base_dir: project_dir.to_path_buf(),
            project,
            characters,
            asset_cache: HashMap::new(),
            wav_cache: HashMap::new(),
        })
    }

    pub fn validate(&self) -> Vec<String> {
        let mut errors = Vec::new();
        if self.project.width == 0 || self.project.height == 0 {
            errors.push("project width/height must be > 0".into());
        }
        if self.project.fps == 0 {
            errors.push("project fps must be > 0".into());
        }
        for scene in &self.project.scenes {
            if scene.end_ms <= scene.start_ms {
                errors.push(format!("scene '{}' has end_ms <= start_ms", scene.id));
            }
            for layer in &scene.layers {
                match layer.kind {
                    LayerKind::Svg | LayerKind::Image => {
                        if !self.base_dir.join(&layer.source).exists() {
                            errors.push(format!(
                                "scene '{}' layer '{}' missing asset '{}'",
                                scene.id, layer.id, layer.source
                            ));
                        }
                    }
                    LayerKind::Character => {
                        if let Some(ch) = self.characters.get(&layer.source) {
                            if let Some(portrait) = &ch.rig.portrait {
                                if !self.base_dir.join(portrait).exists() {
                                    errors.push(format!(
                                        "character '{}' missing portrait '{}'",
                                        ch.id, portrait
                                    ));
                                }
                            } else {
                                for p in [&ch.rig.body_svg, &ch.rig.head_svg] {
                                    if p.is_empty() || !self.base_dir.join(p).exists() {
                                        errors.push(format!(
                                            "character '{}' missing rig part '{}'",
                                            ch.id, p
                                        ));
                                    }
                                }
                            }
                            let optionals = [
                                &ch.rig.back_hair,
                                &ch.rig.front_hair,
                                &ch.rig.eyebrows,
                                &ch.rig.eyes_open_svg,
                                &ch.rig.eyes_closed_svg,
                                &ch.rig.mouth_closed_svg,
                                &ch.rig.mouth_small_svg,
                                &ch.rig.mouth_open_svg,
                                &ch.rig.mouth_wide_svg,
                                &ch.rig.left_arm_svg,
                                &ch.rig.right_arm_svg,
                            ];
                            for opt in optionals.into_iter().flatten() {
                                if !self.base_dir.join(opt).exists() {
                                    errors.push(format!(
                                        "character '{}' missing optional rig asset '{}'",
                                        ch.id, opt
                                    ));
                                }
                            }
                        } else {
                            errors.push(format!(
                                "scene '{}' layer '{}' references unknown character '{}'",
                                scene.id, layer.id, layer.source
                            ));
                        }
                    }
                }
            }
        }
        errors
    }

    fn get_or_load_asset(&mut self, rel_path: &str) -> Result<&CachedAsset, String> {
        if !self.asset_cache.contains_key(rel_path) {
            let full = self.base_dir.join(rel_path);
            let ext = full
                .extension()
                .and_then(|s| s.to_str())
                .map(|s| s.to_ascii_lowercase())
                .unwrap_or_default();
            let asset = match ext.as_str() {
                "png" | "webp" | "jpg" | "jpeg" => CachedAsset::Raster(load_raster_pixmap(&full)?),
                _ => {
                    let bytes = std::fs::read(&full)
                        .map_err(|e| format!("read SVG {}: {e}", full.display()))?;
                    let opt = Options::default();
                    let tree = Tree::from_data(&bytes, &opt)
                        .map_err(|e| format!("parse SVG {}: {e}", full.display()))?;
                    CachedAsset::Svg(tree)
                }
            };
            self.asset_cache.insert(rel_path.to_string(), asset);
        }
        Ok(self.asset_cache.get(rel_path).expect("inserted above"))
    }

    fn speech_rms_for_character(&mut self, scene_idx: usize, char_id: &str, time_ms: u64) -> f32 {
        let cues = self.project.scenes[scene_idx].audio.clone();
        let mut max_rms = 0.0f32;
        for cue in cues {
            if cue.is_bgm || cue.character_id.as_deref() != Some(char_id) {
                continue;
            }
            if time_ms < cue.start_ms {
                continue;
            }
            let local_ms = time_ms - cue.start_ms;
            if let Some(dur) = cue.duration_ms {
                if local_ms > dur {
                    continue;
                }
            }
            if !self.wav_cache.contains_key(&cue.wav_path) {
                let p = self.base_dir.join(&cue.wav_path);
                if p.exists() {
                    if let Ok(wav) = WavAudio::load(&p) {
                        self.wav_cache.insert(cue.wav_path.clone(), wav);
                    }
                }
            }
            if let Some(wav) = self.wav_cache.get(&cue.wav_path) {
                max_rms = max_rms.max(wav.rms_at_ms(local_ms));
            }
        }
        max_rms
    }

    /// Render a single deterministic frame at `time_ms` scaled to `(out_w, out_h)`.
    pub fn render_frame(&mut self, time_ms: u64, out_w: u32, out_h: u32) -> Result<Pixmap, String> {
        let scene_idx = self
            .project
            .scenes
            .iter()
            .position(|s| time_ms >= s.start_ms && time_ms < s.end_ms)
            .or_else(|| {
                if !self.project.scenes.is_empty() {
                    Some(self.project.scenes.len() - 1)
                } else {
                    None
                }
            });

        let Some(scene_idx) = scene_idx else {
            let mut empty = Pixmap::new(out_w, out_h).ok_or("failed to allocate pixmap")?;
            empty.fill(Color::from_rgba8(15, 23, 42, 255));
            return Ok(empty);
        };

        let mut curr = self.render_single_scene(scene_idx, time_ms, out_w, out_h)?;

        // HyperFrames-inspired deterministic scene-to-scene transition seams
        let scene_start = self.project.scenes[scene_idx].start_ms;
        let trans_kind = self.project.scenes[scene_idx].fx.transition_in;
        let trans_ms = self.project.scenes[scene_idx].fx.transition_ms;
        if scene_idx > 0 && trans_kind != TransitionKind::None && trans_ms > 0 {
            let elapsed = time_ms.saturating_sub(scene_start);
            if elapsed < trans_ms {
                let raw_t = (elapsed as f32 / trans_ms as f32).clamp(0.0, 1.0);
                // Smooth cubic ease-in-out
                let t = if raw_t < 0.5 {
                    4.0 * raw_t * raw_t * raw_t
                } else {
                    1.0 - (-2.0 * raw_t + 2.0).powi(3) / 2.0
                };
                let prev = self.render_single_scene(scene_idx - 1, time_ms, out_w, out_h)?;
                curr = composite_transition(&prev, &curr, trans_kind, t)?;
            }
        }

        Ok(curr)
    }

    fn render_single_scene(
        &mut self,
        scene_idx: usize,
        time_ms: u64,
        out_w: u32,
        out_h: u32,
    ) -> Result<Pixmap, String> {
        let mut pixmap = Pixmap::new(out_w, out_h).ok_or("failed to allocate pixmap")?;
        let base_w = self.project.width.max(1) as f32;
        let base_h = self.project.height.max(1) as f32;
        let res_scale_x = out_w as f32 / base_w;
        let res_scale_y = out_h as f32 / base_h;

        let scene_bg = self.project.scenes[scene_idx].background_hex.clone();
        let fx = self.project.scenes[scene_idx].fx.clone();
        let scene_start = self.project.scenes[scene_idx].start_ms;
        let scaled_time_ms = if (fx.time_scale - 1.0).abs() > 0.001 && fx.time_scale > 0.0 {
            scene_start + ((time_ms.saturating_sub(scene_start) as f32) * fx.time_scale) as u64
        } else {
            time_ms
        };
        pixmap.fill(parse_hex_color(&scene_bg));

        let (shake_x, shake_y) = if fx.camera_shake > 0.001 {
            let st = scaled_time_ms as f32 * 0.023;
            (
                (st * 1.7).sin() * fx.camera_shake,
                (st * 2.3).cos() * fx.camera_shake,
            )
        } else {
            (0.0, 0.0)
        };

        let mut layers = self.project.scenes[scene_idx].layers.clone();
        layers.sort_by_key(|l| l.z_index);

        for layer in &layers {
            let tr = evaluate_layer_transform(layer, scaled_time_ms);
            if tr.opacity <= 0.001 {
                continue;
            }
            let base_transform = Transform::from_scale(res_scale_x, res_scale_y)
                .pre_translate(tr.x + shake_x, tr.y + shake_y)
                .pre_rotate(tr.rotation_deg)
                .pre_scale(tr.scale_x, tr.scale_y);

            match layer.kind {
                LayerKind::Svg | LayerKind::Image => {
                    self.draw_asset_centered(
                        &layer.source,
                        base_transform,
                        tr.opacity,
                        layer.blend_mode,
                        layer.tint_hex.as_deref(),
                        &mut pixmap,
                    )?;
                }
                LayerKind::Character => {
                    let Some(ch) = self.characters.get(&layer.source).cloned() else {
                        continue;
                    };
                    let rms = self.speech_rms_for_character(scene_idx, &ch.id, time_ms);
                    let motion = compute_rig_motion(
                        &ch.id,
                        time_ms,
                        rms,
                        layer.subtle_body_motion,
                        layer.auto_blink,
                    );
                    let hair_rot = if layer.hair_sway {
                        motion.hair_sway_deg
                    } else {
                        0.0
                    };
                    let tint = layer.tint_hex.as_deref();

                    if let Some(portrait) = &ch.rig.portrait {
                        // Unified hand-drawn anime portrait mode + living overlays
                        if let Some(bh) = &ch.rig.back_hair {
                            let t = base_transform
                                .pre_translate(
                                    ch.rig.back_hair_offset[0],
                                    ch.rig.back_hair_offset[1] + motion.body_dy,
                                )
                                .pre_rotate(hair_rot * 0.85);
                            self.draw_asset_centered(
                                bh,
                                t,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        let body_t = base_transform
                            .pre_translate(0.0, motion.body_dy)
                            .pre_rotate(motion.head_rot_deg * 0.35)
                            .pre_scale(1.0, motion.body_scale_y);
                        self.draw_asset_centered(
                            portrait,
                            body_t,
                            tr.opacity,
                            layer.blend_mode,
                            tint,
                            &mut pixmap,
                        )?;

                        let head_t = body_t.pre_translate(ch.rig.head_offset[0], ch.rig.head_offset[1]);
                        if motion.eyes_closed {
                            if let Some(closed_eye) = &ch.rig.eyes_closed_svg {
                                let et = head_t
                                    .pre_translate(ch.rig.eyes_offset[0], ch.rig.eyes_offset[1]);
                                self.draw_asset_centered(
                                    closed_eye,
                                    et,
                                    tr.opacity,
                                    BlendMode::Normal,
                                    tint,
                                    &mut pixmap,
                                )?;
                            }
                        } else if let Some(open_eye) = &ch.rig.eyes_open_svg {
                            let et =
                                head_t.pre_translate(ch.rig.eyes_offset[0], ch.rig.eyes_offset[1]);
                            self.draw_asset_centered(
                                open_eye,
                                et,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        if let Some(eb) = &ch.rig.eyebrows {
                            let ebt = head_t.pre_translate(
                                ch.rig.eyebrows_offset[0],
                                ch.rig.eyebrows_offset[1] + motion.eyebrow_dy,
                            );
                            self.draw_asset_centered(
                                eb,
                                ebt,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        if let Some(mouth_path) = pick_mouth_asset(&ch, motion.mouth) {
                            let mt = head_t
                                .pre_translate(ch.rig.mouth_offset[0], ch.rig.mouth_offset[1]);
                            if let Some(bg_hex) = &ch.rig.mouth_patch_bg_hex {
                                fill_soft_oval(&mut pixmap, mt, 18.0, 11.0, bg_hex, tr.opacity);
                            }
                            self.draw_asset_centered(
                                mouth_path,
                                mt,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        if let Some(fh) = &ch.rig.front_hair {
                            let ft = head_t
                                .pre_translate(
                                    ch.rig.front_hair_offset[0],
                                    ch.rig.front_hair_offset[1],
                                )
                                .pre_rotate(hair_rot * 1.15);
                            self.draw_asset_centered(
                                fh,
                                ft,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }
                    } else {
                        // Multi-part cutout rig (supports .png, .webp, or .svg parts)
                        if let Some(bh) = &ch.rig.back_hair {
                            let t = base_transform
                                .pre_translate(
                                    ch.rig.head_offset[0] + ch.rig.back_hair_offset[0],
                                    ch.rig.head_offset[1]
                                        + ch.rig.back_hair_offset[1]
                                        + motion.head_dy,
                                )
                                .pre_rotate(motion.head_rot_deg + hair_rot * 0.9);
                            self.draw_asset_centered(
                                bh,
                                t,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        if let Some(arm) = &ch.rig.left_arm_svg {
                            let t = base_transform
                                .pre_translate(
                                    ch.rig.left_arm_offset[0],
                                    ch.rig.left_arm_offset[1] + motion.body_dy,
                                )
                                .pre_rotate(motion.left_arm_rot_deg);
                            self.draw_asset_centered(
                                arm,
                                t,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        let body_t = base_transform
                            .pre_translate(0.0, motion.body_dy)
                            .pre_scale(1.0, motion.body_scale_y);
                        self.draw_asset_centered(
                            &ch.rig.body_svg,
                            body_t,
                            tr.opacity,
                            BlendMode::Normal,
                            tint,
                            &mut pixmap,
                        )?;

                        if let Some(arm) = &ch.rig.right_arm_svg {
                            let t = base_transform
                                .pre_translate(
                                    ch.rig.right_arm_offset[0],
                                    ch.rig.right_arm_offset[1] + motion.body_dy,
                                )
                                .pre_rotate(motion.right_arm_rot_deg);
                            self.draw_asset_centered(
                                arm,
                                t,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        let head_t = base_transform
                            .pre_translate(
                                ch.rig.head_offset[0],
                                ch.rig.head_offset[1] + motion.head_dy,
                            )
                            .pre_rotate(motion.head_rot_deg);
                        self.draw_asset_centered(
                            &ch.rig.head_svg,
                            head_t,
                            tr.opacity,
                            BlendMode::Normal,
                            tint,
                            &mut pixmap,
                        )?;

                        let eye_svg = if motion.eyes_closed {
                            ch.rig.eyes_closed_svg.as_ref().or(ch.rig.eyes_open_svg.as_ref())
                        } else {
                            ch.rig.eyes_open_svg.as_ref()
                        };
                        if let Some(svg) = eye_svg {
                            let t = head_t
                                .pre_translate(ch.rig.eyes_offset[0], ch.rig.eyes_offset[1]);
                            self.draw_asset_centered(
                                svg,
                                t,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        if let Some(eb) = &ch.rig.eyebrows {
                            let t = head_t.pre_translate(
                                ch.rig.eyebrows_offset[0],
                                ch.rig.eyebrows_offset[1] + motion.eyebrow_dy,
                            );
                            self.draw_asset_centered(
                                eb,
                                t,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        if let Some(svg) = pick_mouth_asset(&ch, motion.mouth) {
                            let t = head_t
                                .pre_translate(ch.rig.mouth_offset[0], ch.rig.mouth_offset[1]);
                            self.draw_asset_centered(
                                svg,
                                t,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }

                        if let Some(fh) = &ch.rig.front_hair {
                            let t = head_t
                                .pre_translate(
                                    ch.rig.front_hair_offset[0],
                                    ch.rig.front_hair_offset[1],
                                )
                                .pre_rotate(hair_rot * 1.15);
                            self.draw_asset_centered(
                                fh,
                                t,
                                tr.opacity,
                                BlendMode::Normal,
                                tint,
                                &mut pixmap,
                            )?;
                        }
                    }
                }
            }
        }

        // Scene-wide deterministic Anime Post-FX (particles, rim glow, bloom, color grade, vignette)
        apply_scene_fx(&mut pixmap, &fx, time_ms);

        Ok(pixmap)
    }

    fn draw_asset_centered(
        &mut self,
        rel_path: &str,
        transform: Transform,
        opacity: f32,
        blend_mode: BlendMode,
        tint_hex: Option<&str>,
        pixmap: &mut Pixmap,
    ) -> Result<(), String> {
        let asset = self.get_or_load_asset(rel_path)?;
        let (w, h) = asset.dimensions();
        let centered = transform.pre_translate(-w * 0.5, -h * 0.5);
        let skia_blend = to_skia_blend(blend_mode);

        match asset {
            CachedAsset::Svg(tree) => {
                if blend_mode == BlendMode::Normal && opacity >= 0.999 && tint_hex.is_none() {
                    resvg::render(tree, centered, &mut pixmap.as_mut());
                } else {
                    let mut scratch = Pixmap::new(pixmap.width(), pixmap.height())
                        .ok_or("alloc svg scratch pixmap")?;
                    resvg::render(tree, centered, &mut scratch.as_mut());
                    if let Some(hex) = tint_hex {
                        tint_pixmap_in_place(&mut scratch, hex);
                    }
                    let paint = PixmapPaint {
                        opacity: opacity.clamp(0.0, 1.0),
                        blend_mode: skia_blend,
                        quality: FilterQuality::Bilinear,
                    };
                    pixmap.draw_pixmap(0, 0, scratch.as_ref(), &paint, Transform::identity(), None);
                }
            }
            CachedAsset::Raster(src) => {
                let paint = PixmapPaint {
                    opacity: opacity.clamp(0.0, 1.0),
                    blend_mode: skia_blend,
                    quality: FilterQuality::Bilinear,
                };
                if let Some(hex) = tint_hex {
                    let mut tinted = src.clone();
                    tint_pixmap_in_place(&mut tinted, hex);
                    pixmap.draw_pixmap(0, 0, tinted.as_ref(), &paint, centered, None);
                } else {
                    pixmap.draw_pixmap(0, 0, src.as_ref(), &paint, centered, None);
                }
            }
        }
        Ok(())
    }
}

fn pick_mouth_asset(ch: &CharacterDef, mouth: MouthState) -> Option<&String> {
    match mouth {
        MouthState::Closed => ch.rig.mouth_closed_svg.as_ref(),
        MouthState::Small => ch
            .rig
            .mouth_small_svg
            .as_ref()
            .or(ch.rig.mouth_closed_svg.as_ref()),
        MouthState::Open => ch
            .rig
            .mouth_open_svg
            .as_ref()
            .or(ch.rig.mouth_small_svg.as_ref())
            .or(ch.rig.mouth_closed_svg.as_ref()),
        MouthState::Wide => ch
            .rig
            .mouth_wide_svg
            .as_ref()
            .or(ch.rig.mouth_open_svg.as_ref())
            .or(ch.rig.mouth_closed_svg.as_ref()),
    }
}

fn to_skia_blend(b: BlendMode) -> SkiaBlend {
    match b {
        BlendMode::Normal => SkiaBlend::SourceOver,
        BlendMode::Multiply => SkiaBlend::Multiply,
        BlendMode::Screen => SkiaBlend::Screen,
        BlendMode::Add => SkiaBlend::Plus,
        BlendMode::Overlay => SkiaBlend::Overlay,
    }
}

fn tint_pixmap_in_place(px: &mut Pixmap, hex: &str) {
    let [tr, tg, tb] = parse_hex_rgb(hex);
    let r_f = tr as u16;
    let g_f = tg as u16;
    let b_f = tb as u16;
    for chunk in px.data_mut().chunks_exact_mut(4) {
        if chunk[3] == 0 {
            continue;
        }
        chunk[0] = ((chunk[0] as u16 * r_f) / 255) as u8;
        chunk[1] = ((chunk[1] as u16 * g_f) / 255) as u8;
        chunk[2] = ((chunk[2] as u16 * b_f) / 255) as u8;
    }
}

fn fill_soft_oval(pixmap: &mut Pixmap, center_t: Transform, rx: f32, ry: f32, hex: &str, opacity: f32) {
    let [r, g, b] = parse_hex_rgb(hex);
    let mut pb = PathBuilder::new();
    let k = 0.55228475;
    pb.move_to(0.0, -ry);
    pb.cubic_to(rx * k, -ry, rx, -ry * k, rx, 0.0);
    pb.cubic_to(rx, ry * k, rx * k, ry, 0.0, ry);
    pb.cubic_to(-rx * k, ry, -rx, ry * k, -rx, 0.0);
    pb.cubic_to(-rx, -ry * k, -rx * k, -ry, 0.0, -ry);
    pb.close();
    if let Some(path) = pb.finish() {
        let mut paint = Paint::default();
        paint.set_color_rgba8(r, g, b, (opacity * 255.0).clamp(0.0, 255.0) as u8);
        paint.anti_alias = true;
        pixmap.fill_path(&path, &paint, FillRule::Winding, center_t, None);
    }
}

fn apply_scene_fx(pixmap: &mut Pixmap, fx: &SceneFx, time_ms: u64) {
    if fx.particles != ParticleKind::None && fx.particle_count > 0 {
        render_particles(pixmap, fx.particles, fx.particle_count, time_ms);
    }
    if fx.rim_light_strength > 0.005 {
        if let Some(hex) = &fx.rim_light_hex {
            apply_rim_glow(pixmap, hex, fx.rim_light_strength);
        }
    }
    if fx.bloom_strength > 0.005 {
        apply_bloom(pixmap, fx.bloom_strength);
    }
    if fx.color_grade != ColorGrade::None {
        apply_color_grade(pixmap, fx.color_grade);
    }
    if fx.vignette > 0.005 {
        apply_vignette(pixmap, fx.vignette);
    }
    if fx.letterbox_pct > 0.002 {
        apply_letterbox(pixmap, fx.letterbox_pct);
    }
}

fn apply_letterbox(pixmap: &mut Pixmap, pct: f32) {
    let p = pct.clamp(0.0, 0.25);
    let w = pixmap.width() as usize;
    let h = pixmap.height() as usize;
    let bar_h = ((h as f32) * p).round() as usize;
    if bar_h == 0 {
        return;
    }
    let data = pixmap.data_mut();
    for y in 0..bar_h.min(h) {
        let top_row = y * w * 4;
        let bot_row = (h - 1 - y) * w * 4;
        for x in 0..w {
            let ti = top_row + x * 4;
            data[ti] = 6;
            data[ti + 1] = 6;
            data[ti + 2] = 10;
            data[ti + 3] = 255;
            let bi = bot_row + x * 4;
            data[bi] = 6;
            data[bi + 1] = 6;
            data[bi + 2] = 10;
            data[bi + 3] = 255;
        }
    }
}

fn render_particles(pixmap: &mut Pixmap, kind: ParticleKind, count: u32, time_ms: u64) {
    let w = pixmap.width() as f32;
    let h = pixmap.height() as f32;
    let t = time_ms as f32 / 1000.0;
    let n = count.min(180);

    for i in 0..n {
        let h1 = hash_u32(i.wrapping_mul(73856093) ^ 19349663);
        let h2 = hash_u32(i.wrapping_mul(83492791) ^ 2971215073);
        let h3 = hash_u32(i.wrapping_mul(2654435761) ^ 97);
        let u0 = (h1 % 10000) as f32 / 10000.0;
        let v0 = (h2 % 10000) as f32 / 10000.0;
        let s = 0.65 + ((h3 % 1000) as f32 / 1000.0) * 0.9;

        match kind {
            ParticleKind::None => {}
            ParticleKind::Sakura => {
                let px = ((u0 * w) + t * (28.0 * s) + (t * 1.4 + u0 * 6.28).sin() * 22.0)
                    .rem_euclid(w + 40.0)
                    - 20.0;
                let py = ((v0 * h) + t * (46.0 * s)).rem_euclid(h + 40.0) - 20.0;
                let rot = t * 55.0 * s + u0 * 360.0;
                let tr = Transform::from_translate(px, py).pre_rotate(rot);
                let mut pb = PathBuilder::new();
                pb.move_to(0.0, -5.0 * s);
                pb.quad_to(6.0 * s, -2.0 * s, 3.0 * s, 5.0 * s);
                pb.quad_to(0.0, 2.0 * s, -3.0 * s, 5.0 * s);
                pb.quad_to(-6.0 * s, -2.0 * s, 0.0, -5.0 * s);
                pb.close();
                if let Some(path) = pb.finish() {
                    let mut paint = Paint::default();
                    let alpha = (155.0 + 70.0 * (u0 * 3.14).sin().abs()) as u8;
                    paint.set_color_rgba8(255, 192, 219, alpha);
                    paint.anti_alias = true;
                    pixmap.fill_path(&path, &paint, FillRule::Winding, tr, None);
                }
            }
            ParticleKind::Rain => {
                let speed = 580.0 * s;
                let px = ((u0 * w) - t * 90.0).rem_euclid(w + 60.0) - 30.0;
                let py = ((v0 * h) + t * speed).rem_euclid(h + 60.0) - 30.0;
                let len = 22.0 * s;
                let mut pb = PathBuilder::new();
                pb.move_to(px, py);
                pb.line_to(px - len * 0.22, py + len);
                pb.line_to(px - len * 0.22 + 1.4, py + len);
                pb.line_to(px + 1.4, py);
                pb.close();
                if let Some(path) = pb.finish() {
                    let mut paint = Paint::default();
                    paint.set_color_rgba8(186, 230, 253, (85.0 * s).min(160.0) as u8);
                    paint.anti_alias = true;
                    pixmap.fill_path(&path, &paint, FillRule::Winding, Transform::identity(), None);
                }
            }
            ParticleKind::Embers | ParticleKind::Dust => {
                let is_ember = kind == ParticleKind::Embers;
                let px = ((u0 * w) + (t * 0.8 + v0 * 6.28).sin() * 24.0).rem_euclid(w);
                let py = ((v0 * h) - t * (if is_ember { 55.0 } else { 14.0 }) * s).rem_euclid(h);
                let rad = (if is_ember { 2.8 } else { 2.2 }) * s;
                let pulse = 0.55 + 0.45 * (t * 2.5 + u0 * 12.0).sin().abs();
                if let Some(circle) = PathBuilder::from_circle(px, py, rad) {
                    let mut paint = Paint::default();
                    paint.blend_mode = SkiaBlend::Plus;
                    if is_ember {
                        paint.set_color_rgba8(255, 165, 65, (200.0 * pulse) as u8);
                    } else {
                        paint.set_color_rgba8(190, 225, 255, (140.0 * pulse) as u8);
                    }
                    paint.anti_alias = true;
                    pixmap.fill_path(&circle, &paint, FillRule::Winding, Transform::identity(), None);
                }
            }
        }
    }
}

fn hash_u32(mut x: u32) -> u32 {
    x ^= x >> 16;
    x = x.wrapping_mul(0x7feb352d);
    x ^= x >> 15;
    x = x.wrapping_mul(0x846ca68b);
    x ^ (x >> 16)
}

/// Top-edge atmospheric rim light wash matching anime backlighting.
fn apply_rim_glow(pixmap: &mut Pixmap, hex: &str, strength: f32) {
    let s = strength.clamp(0.0, 1.0);
    let [rr, rg, rb] = parse_hex_rgb(hex);
    let w = pixmap.width() as usize;
    let h = pixmap.height() as usize;
    let data = pixmap.data_mut();
    for y in 0..h {
        let y_falloff = (1.0 - (y as f32 / h.max(1) as f32)).powi(2);
        let boost = s * 0.25 * y_falloff;
        if boost <= 0.001 {
            continue;
        }
        for x in 0..w {
            let i = (y * w + x) * 4;
            data[i] = (data[i] as f32 + rr as f32 * boost).min(255.0) as u8;
            data[i + 1] = (data[i + 1] as f32 + rg as f32 * boost).min(255.0) as u8;
            data[i + 2] = (data[i + 2] as f32 + rb as f32 * boost).min(255.0) as u8;
        }
    }
}

/// Downsampled separable screen-space Bloom pass for luminous anime moon/lights/eyes.
fn apply_bloom(pixmap: &mut Pixmap, strength: f32) {
    let s = strength.clamp(0.0, 1.2);
    let w = pixmap.width() as usize;
    let h = pixmap.height() as usize;
    let dw = (w / 4).max(4);
    let dh = (h / 4).max(4);

    let src = pixmap.data();
    let mut small = vec![[0.0f32; 3]; dw * dh];
    for dy in 0..dh {
        let sy = ((dy * h) / dh).min(h - 1);
        for dx in 0..dw {
            let sx = ((dx * w) / dw).min(w - 1);
            let idx = (sy * w + sx) * 4;
            let r = src[idx] as f32;
            let g = src[idx + 1] as f32;
            let b = src[idx + 2] as f32;
            let luma = 0.299 * r + 0.587 * g + 0.114 * b;
            let keep = ((luma - 165.0) / 90.0).clamp(0.0, 1.0);
            small[dy * dw + dx] = [r * keep, g * keep, b * keep];
        }
    }

    // 2 separable box blur passes (fast approximation to Gaussian halation)
    let mut temp = vec![[0.0f32; 3]; dw * dh];
    for _ in 0..2 {
        for y in 0..dh {
            for x in 0..dw {
                let mut sum = [0.0f32; 3];
                let mut cnt = 0.0f32;
                for ox in -3isize..=3 {
                    let nx = (x as isize + ox).clamp(0, dw as isize - 1) as usize;
                    let c = small[y * dw + nx];
                    sum[0] += c[0];
                    sum[1] += c[1];
                    sum[2] += c[2];
                    cnt += 1.0;
                }
                temp[y * dw + x] = [sum[0] / cnt, sum[1] / cnt, sum[2] / cnt];
            }
        }
        for y in 0..dh {
            for x in 0..dw {
                let mut sum = [0.0f32; 3];
                let mut cnt = 0.0f32;
                for oy in -3isize..=3 {
                    let ny = (y as isize + oy).clamp(0, dh as isize - 1) as usize;
                    let c = temp[ny * dw + x];
                    sum[0] += c[0];
                    sum[1] += c[1];
                    sum[2] += c[2];
                    cnt += 1.0;
                }
                small[y * dw + x] = [sum[0] / cnt, sum[1] / cnt, sum[2] / cnt];
            }
        }
    }

    let data = pixmap.data_mut();
    for y in 0..h {
        let fy = (y as f32 * (dh - 1) as f32) / (h - 1).max(1) as f32;
        let y0 = (fy.floor() as usize).min(dh - 1);
        let y1 = (y0 + 1).min(dh - 1);
        let ty = fy - y0 as f32;
        for x in 0..w {
            let fx = (x as f32 * (dw - 1) as f32) / (w - 1).max(1) as f32;
            let x0 = (fx.floor() as usize).min(dw - 1);
            let x1 = (x0 + 1).min(dw - 1);
            let tx = fx - x0 as f32;

            let c00 = small[y0 * dw + x0];
            let c10 = small[y0 * dw + x1];
            let c01 = small[y1 * dw + x0];
            let c11 = small[y1 * dw + x1];

            let i = (y * w + x) * 4;
            for ch in 0..3 {
                let top = c00[ch] + (c10[ch] - c00[ch]) * tx;
                let bot = c01[ch] + (c11[ch] - c01[ch]) * tx;
                let bloom_c = (top + (bot - top) * ty) * s;
                let orig = data[i + ch] as f32;
                // Screen + soft additive lift
                let screened = 255.0 - ((255.0 - orig) * (255.0 - bloom_c.min(255.0))) / 255.0;
                data[i + ch] = screened.round().clamp(0.0, 255.0) as u8;
            }
        }
    }
}

fn apply_color_grade(pixmap: &mut Pixmap, grade: ColorGrade) {
    let (sh, hi): ([f32; 3], [f32; 3]) = match grade {
        ColorGrade::None => return,
        ColorGrade::NightMoon => ([0.88, 0.92, 1.12], [0.96, 1.00, 1.06]),
        ColorGrade::GoldenSunset => ([0.95, 0.85, 0.98], [1.10, 1.01, 0.88]),
        ColorGrade::SakuraSpring => ([1.02, 0.94, 1.04], [1.05, 0.98, 1.02]),
        ColorGrade::DramaticRain => ([0.84, 0.91, 1.05], [0.90, 0.96, 1.04]),
        ColorGrade::CyberNeon => ([0.82, 0.88, 1.15], [1.08, 0.92, 1.12]),
    };

    for px in pixmap.data_mut().chunks_exact_mut(4) {
        let r = px[0] as f32;
        let g = px[1] as f32;
        let b = px[2] as f32;
        let t = ((0.299 * r + 0.587 * g + 0.114 * b) / 255.0).clamp(0.0, 1.0);
        let mr = sh[0] + (hi[0] - sh[0]) * t;
        let mg = sh[1] + (hi[1] - sh[1]) * t;
        let mb = sh[2] + (hi[2] - sh[2]) * t;
        px[0] = (r * mr).round().clamp(0.0, 255.0) as u8;
        px[1] = (g * mg).round().clamp(0.0, 255.0) as u8;
        px[2] = (b * mb).round().clamp(0.0, 255.0) as u8;
    }
}

fn apply_vignette(pixmap: &mut Pixmap, strength: f32) {
    let s = strength.clamp(0.0, 1.0);
    let w = pixmap.width() as usize;
    let h = pixmap.height() as usize;
    let cx = w as f32 * 0.5;
    let cy = h as f32 * 0.5;
    let inv_rx = 1.0 / cx.max(1.0);
    let inv_ry = 1.0 / cy.max(1.0);
    let data = pixmap.data_mut();

    for y in 0..h {
        let dy = (y as f32 - cy) * inv_ry;
        let dy2 = dy * dy;
        for x in 0..w {
            let dx = (x as f32 - cx) * inv_rx;
            let dist2 = (dx * dx + dy2) * 0.5;
            let factor = (1.0 - s * 0.65 * dist2).clamp(0.25, 1.0);
            let i = (y * w + x) * 4;
            data[i] = (data[i] as f32 * factor) as u8;
            data[i + 1] = (data[i + 1] as f32 * factor) as u8;
            data[i + 2] = (data[i + 2] as f32 * factor) as u8;
        }
    }
}

fn parse_hex_color(hex: &str) -> Color {
    let [r, g, b] = parse_hex_rgb(hex);
    Color::from_rgba8(r, g, b, 255)
}

fn composite_transition(
    prev: &Pixmap,
    curr: &Pixmap,
    kind: TransitionKind,
    t: f32,
) -> Result<Pixmap, String> {
    let w = curr.width();
    let h = curr.height();
    let mut out = Pixmap::new(w, h).ok_or("alloc transition pixmap")?;
    match kind {
        TransitionKind::None => return Ok(curr.clone()),
        TransitionKind::Crossfade => {
            out.draw_pixmap(0, 0, prev.as_ref(), &PixmapPaint::default(), Transform::identity(), None);
            let paint = PixmapPaint {
                opacity: t,
                blend_mode: SkiaBlend::SourceOver,
                quality: FilterQuality::Bilinear,
            };
            out.draw_pixmap(0, 0, curr.as_ref(), &paint, Transform::identity(), None);
        }
        TransitionKind::DipToBlack => {
            out.fill(Color::from_rgba8(8, 8, 16, 255));
            let (src, alpha) = if t < 0.5 {
                (prev, 1.0 - t * 2.0)
            } else {
                (curr, (t - 0.5) * 2.0)
            };
            let paint = PixmapPaint {
                opacity: alpha.clamp(0.0, 1.0),
                blend_mode: SkiaBlend::SourceOver,
                quality: FilterQuality::Bilinear,
            };
            out.draw_pixmap(0, 0, src.as_ref(), &paint, Transform::identity(), None);
        }
        TransitionKind::ZoomThrough => {
            let s_prev = 1.0 + 0.18 * t;
            let tr_prev = Transform::from_translate(w as f32 * 0.5, h as f32 * 0.5)
                .pre_scale(s_prev, s_prev)
                .pre_translate(-(w as f32) * 0.5, -(h as f32) * 0.5);
            out.draw_pixmap(0, 0, prev.as_ref(), &PixmapPaint::default(), tr_prev, None);
            let s_curr = 0.88 + 0.12 * t;
            let tr_curr = Transform::from_translate(w as f32 * 0.5, h as f32 * 0.5)
                .pre_scale(s_curr, s_curr)
                .pre_translate(-(w as f32) * 0.5, -(h as f32) * 0.5);
            let paint = PixmapPaint {
                opacity: t,
                blend_mode: SkiaBlend::SourceOver,
                quality: FilterQuality::Bilinear,
            };
            out.draw_pixmap(0, 0, curr.as_ref(), &paint, tr_curr, None);
        }
        TransitionKind::SlideLeft | TransitionKind::SlideRight => {
            let dir = if kind == TransitionKind::SlideLeft { -1.0 } else { 1.0 };
            let dx = dir * t * (w as f32);
            out.draw_pixmap(
                0,
                0,
                prev.as_ref(),
                &PixmapPaint::default(),
                Transform::from_translate(dx, 0.0),
                None,
            );
            out.draw_pixmap(
                0,
                0,
                curr.as_ref(),
                &PixmapPaint::default(),
                Transform::from_translate(dx - dir * (w as f32), 0.0),
                None,
            );
        }
    }
    Ok(out)
}
