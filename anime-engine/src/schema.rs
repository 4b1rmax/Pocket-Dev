use serde::{Deserialize, Serialize};
use std::collections::HashMap;

/// Emotion presets applied by Rust DSP + prosody pacing.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum Emotion {
    #[default]
    Neutral,
    Happy,
    Angry,
    Crying,
    Whisper,
    Flashback,
    MechaRadio,
}

/// Blend modes for Hybrid Anime cel compositing (Multiply ink, Screen/Add glow, etc.).
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum BlendMode {
    #[default]
    Normal,
    Multiply,
    Screen,
    Add,
    Overlay,
}

/// Voice synthesis & DSP recipe stored per character (for 30+ unique voices).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VoiceProfile {
    /// Base speaker IDs & weights, e.g. {"af_bella": 0.6, "am_adam": 0.4}
    #[serde(default)]
    pub speaker_blend: HashMap<String, f32>,
    /// Pitch shift in semitones (-12.0 .. +12.0)
    #[serde(default)]
    pub pitch_semitones: f32,
    /// Vocal tract formant ratio (<1.0 = deeper/older, >1.0 = brighter/younger)
    #[serde(default = "default_one")]
    pub formant_ratio: f32,
    /// Speaking rate multiplier (0.5 .. 1.6)
    #[serde(default = "default_one")]
    pub speed: f32,
    #[serde(default)]
    pub default_emotion: Emotion,
}

impl Default for VoiceProfile {
    fn default() -> Self {
        Self {
            speaker_blend: HashMap::new(),
            pitch_semitones: 0.0,
            formant_ratio: 1.0,
            speed: 1.0,
            default_emotion: Emotion::Neutral,
        }
    }
}

/// Hybrid Cutout/Portrait Rig part paths (.png, .webp, or .svg) for an anime character.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct CharacterRig {
    /// Optional unified hand-drawn portrait (.png/.webp/.svg) to animate with overlays & hair sway.
    #[serde(default)]
    pub portrait: Option<String>,
    #[serde(default)]
    pub body_svg: String,
    #[serde(default)]
    pub head_svg: String,
    #[serde(default)]
    pub back_hair: Option<String>,
    #[serde(default)]
    pub front_hair: Option<String>,
    #[serde(default)]
    pub eyebrows: Option<String>,
    #[serde(default)]
    pub eyes_open_svg: Option<String>,
    #[serde(default)]
    pub eyes_closed_svg: Option<String>,
    /// 4 mouth flap paths (.svg/.png/.webp): closed, small, open, wide
    #[serde(default)]
    pub mouth_closed_svg: Option<String>,
    #[serde(default)]
    pub mouth_small_svg: Option<String>,
    #[serde(default)]
    pub mouth_open_svg: Option<String>,
    #[serde(default)]
    pub mouth_wide_svg: Option<String>,
    #[serde(default)]
    pub left_arm_svg: Option<String>,
    #[serde(default)]
    pub right_arm_svg: Option<String>,
    /// Optional skin-match oval behind mouth flap when animating a unified portrait
    #[serde(default)]
    pub mouth_patch_bg_hex: Option<String>,
    /// Anchor offsets relative to rig center
    #[serde(default)]
    pub head_offset: [f32; 2],
    #[serde(default)]
    pub back_hair_offset: [f32; 2],
    #[serde(default)]
    pub front_hair_offset: [f32; 2],
    #[serde(default)]
    pub eyebrows_offset: [f32; 2],
    #[serde(default)]
    pub left_arm_offset: [f32; 2],
    #[serde(default)]
    pub right_arm_offset: [f32; 2],
    #[serde(default)]
    pub mouth_offset: [f32; 2],
    #[serde(default)]
    pub eyes_offset: [f32; 2],
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CharacterDef {
    pub id: String,
    pub name: String,
    pub rig: CharacterRig,
    #[serde(default)]
    pub voice: VoiceProfile,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CharactersFile {
    pub characters: Vec<CharacterDef>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum Easing {
    #[default]
    Linear,
    EaseIn,
    EaseOut,
    EaseInOut,
    Step,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Keyframe {
    pub time_ms: u64,
    #[serde(default)]
    pub x: Option<f32>,
    #[serde(default)]
    pub y: Option<f32>,
    #[serde(default)]
    pub scale_x: Option<f32>,
    #[serde(default)]
    pub scale_y: Option<f32>,
    #[serde(default)]
    pub rotation_deg: Option<f32>,
    #[serde(default)]
    pub opacity: Option<f32>,
    #[serde(default)]
    pub easing: Easing,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum LayerKind {
    Svg,
    Image,
    Character,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Layer {
    pub id: String,
    pub kind: LayerKind,
    /// Path to .svg/.png/.webp (when kind == Svg|Image) or character id in characters.json
    pub source: String,
    #[serde(default)]
    pub z_index: i32,
    #[serde(default)]
    pub x: f32,
    #[serde(default)]
    pub y: f32,
    #[serde(default = "default_one")]
    pub scale_x: f32,
    #[serde(default = "default_one")]
    pub scale_y: f32,
    #[serde(default)]
    pub rotation_deg: f32,
    #[serde(default = "default_one")]
    pub opacity: f32,
    #[serde(default)]
    pub blend_mode: BlendMode,
    /// Optional tint color (#RRGGBB) multiplied onto layer pixels for instant palette shifts
    #[serde(default)]
    pub tint_hex: Option<String>,
    #[serde(default)]
    pub keyframes: Vec<Keyframe>,
    /// Enable idle breathing + speech-reactive head/arm micro-motion for Character layers
    #[serde(default = "default_true")]
    pub subtle_body_motion: bool,
    #[serde(default = "default_true")]
    pub auto_blink: bool,
    #[serde(default = "default_true")]
    pub hair_sway: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AudioCue {
    pub id: String,
    #[serde(default)]
    pub character_id: Option<String>,
    pub wav_path: String,
    pub start_ms: u64,
    #[serde(default)]
    pub duration_ms: Option<u64>,
    #[serde(default = "default_one")]
    pub volume: f32,
    #[serde(default)]
    pub emotion: Emotion,
    #[serde(default)]
    pub is_bgm: bool,
    #[serde(default)]
    pub fade_in_ms: u64,
    #[serde(default)]
    pub fade_out_ms: u64,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum ParticleKind {
    #[default]
    None,
    Sakura,
    Rain,
    Embers,
    Dust,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum ColorGrade {
    #[default]
    None,
    NightMoon,
    GoldenSunset,
    SakuraSpring,
    DramaticRain,
    CyberNeon,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum TransitionKind {
    #[default]
    None,
    Crossfade,
    DipToBlack,
    ZoomThrough,
    SlideLeft,
    SlideRight,
}

/// Anime Compositor Post-FX settings applied deterministically per scene.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SceneFx {
    #[serde(default)]
    pub bloom_strength: f32,
    #[serde(default)]
    pub vignette: f32,
    #[serde(default)]
    pub color_grade: ColorGrade,
    #[serde(default)]
    pub particles: ParticleKind,
    #[serde(default)]
    pub particle_count: u32,
    #[serde(default)]
    pub rim_light_hex: Option<String>,
    #[serde(default)]
    pub rim_light_strength: f32,
    /// Subtle deterministic camera shake amplitude in pixels (0.0 = off)
    #[serde(default)]
    pub camera_shake: f32,
    /// Optional scene transition into this scene from the previous scene
    #[serde(default)]
    pub transition_in: TransitionKind,
    #[serde(default)]
    pub transition_ms: u64,
    /// Cinematic widescreen letterbox bar height fraction per edge (0.0 = off, 0.10 = 10% top/bottom)
    #[serde(default)]
    pub letterbox_pct: f32,
    /// Scene time-scale / speed ramp multiplier (default 1.0; <1.0 = slow-mo, >1.0 = fast)
    #[serde(default = "default_one")]
    pub time_scale: f32,
}

impl Default for SceneFx {
    fn default() -> Self {
        Self {
            bloom_strength: 0.0,
            vignette: 0.0,
            color_grade: ColorGrade::None,
            particles: ParticleKind::None,
            particle_count: 0,
            rim_light_hex: None,
            rim_light_strength: 0.0,
            camera_shake: 0.0,
            transition_in: TransitionKind::None,
            transition_ms: 0,
            letterbox_pct: 0.0,
            time_scale: 1.0,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Scene {
    pub id: String,
    pub start_ms: u64,
    pub end_ms: u64,
    #[serde(default = "default_bg")]
    pub background_hex: String,
    #[serde(default)]
    pub layers: Vec<Layer>,
    #[serde(default)]
    pub audio: Vec<AudioCue>,
    #[serde(default)]
    pub fx: SceneFx,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProjectFile {
    pub title: String,
    #[serde(default = "default_fps")]
    pub fps: u32,
    #[serde(default = "default_width")]
    pub width: u32,
    #[serde(default = "default_height")]
    pub height: u32,
    pub duration_ms: u64,
    pub scenes: Vec<Scene>,
}

/// Material hint for PaintMan-style offline AI lineart colorizer & 2-tone cel shader.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum RegionKind {
    Skin,
    Hair,
    #[default]
    Cloth,
    Eye,
    Metal,
    Background,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ColorSeed {
    pub x: u32,
    pub y: u32,
    pub hex: String,
    #[serde(default)]
    pub shadow_hex: Option<String>,
    #[serde(default)]
    pub kind: RegionKind,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ColorizeSpec {
    #[serde(default = "default_light_angle")]
    pub light_angle_deg: f32,
    #[serde(default = "default_gap_close")]
    pub gap_close_px: u8,
    #[serde(default = "default_line_threshold")]
    pub line_threshold: u8,
    #[serde(default = "default_underfill")]
    pub underfill_px: u8,
    #[serde(default = "default_true")]
    pub add_hair_highlight: bool,
    #[serde(default)]
    pub blush_hex: Option<String>,
    #[serde(default)]
    pub preserve_paper_alpha: bool,
    pub seeds: Vec<ColorSeed>,
}

impl Default for ColorizeSpec {
    fn default() -> Self {
        Self {
            light_angle_deg: -45.0,
            gap_close_px: 1,
            line_threshold: 90,
            underfill_px: 1,
            add_hair_highlight: true,
            blush_hex: Some("#f472b6".to_string()),
            preserve_paper_alpha: false,
            seeds: Vec::new(),
        }
    }
}

fn default_one() -> f32 {
    1.0
}
fn default_true() -> bool {
    true
}
fn default_bg() -> String {
    "#0F172A".to_string()
}
fn default_fps() -> u32 {
    24
}
fn default_width() -> u32 {
    1280
}
fn default_height() -> u32 {
    720
}
fn default_light_angle() -> f32 {
    -45.0
}
fn default_gap_close() -> u8 {
    1
}
fn default_line_threshold() -> u8 {
    90
}
fn default_underfill() -> u8 {
    1
}
