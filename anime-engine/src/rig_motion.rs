use crate::schema::{Easing, Keyframe, Layer};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MouthState {
    Closed,
    Small,
    Open,
    Wide,
}

#[derive(Debug, Clone, Copy)]
pub struct EvaluatedTransform {
    pub x: f32,
    pub y: f32,
    pub scale_x: f32,
    pub scale_y: f32,
    pub rotation_deg: f32,
    pub opacity: f32,
}

#[derive(Debug, Clone, Copy)]
pub struct RigMotionOffsets {
    pub mouth: MouthState,
    pub eyes_closed: bool,
    pub body_dy: f32,
    pub body_scale_y: f32,
    pub head_dy: f32,
    pub head_rot_deg: f32,
    pub hair_sway_deg: f32,
    pub eyebrow_dy: f32,
    pub left_arm_rot_deg: f32,
    pub right_arm_rot_deg: f32,
}

pub fn evaluate_layer_transform(layer: &Layer, time_ms: u64) -> EvaluatedTransform {
    let mut res = EvaluatedTransform {
        x: layer.x,
        y: layer.y,
        scale_x: layer.scale_x,
        scale_y: layer.scale_y,
        rotation_deg: layer.rotation_deg,
        opacity: layer.opacity,
    };
    if layer.keyframes.is_empty() {
        return res;
    }

    let mut sorted: Vec<&Keyframe> = layer.keyframes.iter().collect();
    sorted.sort_by_key(|k| k.time_ms);

    res.x = interp_prop(&sorted, time_ms, layer.x, |k| k.x);
    res.y = interp_prop(&sorted, time_ms, layer.y, |k| k.y);
    res.scale_x = interp_prop(&sorted, time_ms, layer.scale_x, |k| k.scale_x);
    res.scale_y = interp_prop(&sorted, time_ms, layer.scale_y, |k| k.scale_y);
    res.rotation_deg = interp_prop(&sorted, time_ms, layer.rotation_deg, |k| k.rotation_deg);
    res.opacity = interp_prop(&sorted, time_ms, layer.opacity, |k| k.opacity).clamp(0.0, 1.0);
    res
}

fn interp_prop<F>(keyframes: &[&Keyframe], time_ms: u64, default_val: f32, pick: F) -> f32
where
    F: Fn(&Keyframe) -> Option<f32>,
{
    let pts: Vec<(u64, f32, Easing)> = keyframes
        .iter()
        .filter_map(|k| pick(k).map(|v| (k.time_ms, v, k.easing)))
        .collect();
    if pts.is_empty() {
        return default_val;
    }
    if time_ms <= pts[0].0 {
        return pts[0].1;
    }
    for win in pts.windows(2) {
        let (t0, v0, _) = win[0];
        let (t1, v1, ease) = win[1];
        if time_ms <= t1 {
            if t1 == t0 {
                return v1;
            }
            let raw_t = (time_ms - t0) as f32 / (t1 - t0) as f32;
            let k = apply_easing(raw_t, ease);
            return v0 + (v1 - v0) * k;
        }
    }
    pts.last().map(|p| p.1).unwrap_or(default_val)
}

fn apply_easing(t: f32, easing: Easing) -> f32 {
    let t = t.clamp(0.0, 1.0);
    match easing {
        Easing::Linear => t,
        Easing::EaseIn => t * t * t,
        Easing::EaseOut => 1.0 - (1.0 - t).powi(3),
        Easing::EaseInOut => {
            if t < 0.5 {
                4.0 * t * t * t
            } else {
                1.0 - (-2.0 * t + 2.0).powi(3) / 2.0
            }
        }
        Easing::Step => {
            if t < 1.0 {
                0.0
            } else {
                1.0
            }
        }
    }
}

/// Deterministic auto lip-sync + idle breathing + speech-reactive subtle body motion + auto-blink.
pub fn compute_rig_motion(
    character_id: &str,
    time_ms: u64,
    speech_rms: f32,
    subtle_body_motion: bool,
    auto_blink: bool,
) -> RigMotionOffsets {
    let mouth = if speech_rms < 0.025 {
        MouthState::Closed
    } else if speech_rms < 0.08 {
        MouthState::Small
    } else if speech_rms < 0.17 {
        MouthState::Open
    } else {
        MouthState::Wide
    };

    // Deterministic character phase hash
    let phase_ms: u64 = character_id
        .bytes()
        .fold(0u64, |acc, b| acc.wrapping_mul(31).wrapping_add(b as u64))
        % 1700;

    let eyes_closed = if auto_blink {
        let cycle = (time_ms + phase_ms) % 3400;
        cycle < 130
    } else {
        false
    };

    if !subtle_body_motion {
        return RigMotionOffsets {
            mouth,
            eyes_closed,
            body_dy: 0.0,
            body_scale_y: 1.0,
            head_dy: 0.0,
            head_rot_deg: 0.0,
            hair_sway_deg: 0.0,
            eyebrow_dy: 0.0,
            left_arm_rot_deg: 0.0,
            right_arm_rot_deg: 0.0,
        };
    }

    let t = (time_ms + phase_ms) as f32 / 1000.0;
    let breath = (2.0 * std::f32::consts::PI * 0.35 * t).sin();
    let speech_energy = ((speech_rms - 0.02).max(0.0) * 4.0).min(1.0);

    // Subtle idle breathing, wind hair flutter & speech-driven micro-gestures
    let body_dy = breath * 1.4 - speech_energy * ((t * 7.5).sin().abs() * 1.5);
    let body_scale_y = 1.0 + breath * 0.008;
    let head_dy = breath * 1.8;
    let head_rot_deg = breath * 0.8 + speech_energy * (t * 8.0).sin() * 3.2;
    let hair_sway_deg = (2.0 * std::f32::consts::PI * 0.42 * t).sin() * 2.2
        + (2.0 * std::f32::consts::PI * 0.95 * t).cos() * 0.8
        + speech_energy * 1.1;
    let eyebrow_dy = breath * 0.5 - speech_energy * 1.4;
    let left_arm_rot_deg = breath * 1.2 + speech_energy * (t * 6.2).sin() * 4.5;
    let right_arm_rot_deg = -breath * 1.2 - speech_energy * (t * 5.8).cos() * 4.5;

    RigMotionOffsets {
        mouth,
        eyes_closed,
        body_dy,
        body_scale_y,
        head_dy,
        head_rot_deg,
        hair_sway_deg,
        eyebrow_dy,
        left_arm_rot_deg,
        right_arm_rot_deg,
    }
}
