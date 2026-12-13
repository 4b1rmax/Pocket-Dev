use crate::schema::{AudioCue, Emotion, VoiceProfile};
use std::fs::File;
use std::io::{Read, Write};
use std::path::Path;

#[derive(Debug, Clone)]
pub struct WavAudio {
    pub sample_rate: u32,
    /// Mono normalized samples in [-1.0, 1.0]
    pub samples: Vec<f32>,
}

impl WavAudio {
    pub fn load(path: &Path) -> Result<Self, String> {
        let mut f = File::open(path).map_err(|e| format!("open {}: {e}", path.display()))?;
        let mut buf = Vec::new();
        f.read_to_end(&mut buf)
            .map_err(|e| format!("read {}: {e}", path.display()))?;
        if buf.len() < 44 || &buf[0..4] != b"RIFF" || &buf[8..12] != b"WAVE" {
            return Err(format!("invalid WAV header in {}", path.display()));
        }

        let mut pos = 12usize;
        let mut channels = 1u16;
        let mut sample_rate = 24000u32;
        let mut bits_per_sample = 16u16;
        let mut data_slice: Option<&[u8]> = None;

        while pos + 8 <= buf.len() {
            let chunk_id = &buf[pos..pos + 4];
            let chunk_size =
                u32::from_le_bytes([buf[pos + 4], buf[pos + 5], buf[pos + 6], buf[pos + 7]])
                    as usize;
            let body_start = pos + 8;
            let body_end = body_start.saturating_add(chunk_size).min(buf.len());
            if chunk_id == b"fmt " && body_end - body_start >= 16 {
                channels = u16::from_le_bytes([buf[body_start + 2], buf[body_start + 3]]);
                sample_rate = u32::from_le_bytes([
                    buf[body_start + 4],
                    buf[body_start + 5],
                    buf[body_start + 6],
                    buf[body_start + 7],
                ]);
                bits_per_sample = u16::from_le_bytes([buf[body_start + 14], buf[body_start + 15]]);
            } else if chunk_id == b"data" {
                data_slice = Some(&buf[body_start..body_end]);
            }
            pos = body_start + chunk_size + (chunk_size % 2);
        }

        let data = data_slice.ok_or_else(|| format!("missing data chunk in {}", path.display()))?;
        if bits_per_sample != 16 {
            return Err(format!(
                "only 16-bit PCM WAV supported (got {bits_per_sample}) in {}",
                path.display()
            ));
        }

        let ch = channels.max(1) as usize;
        let frame_bytes = ch * 2;
        let mut samples = Vec::with_capacity(data.len() / frame_bytes);
        for frame in data.chunks_exact(frame_bytes) {
            let mut sum = 0.0f32;
            for c in 0..ch {
                let s = i16::from_le_bytes([frame[c * 2], frame[c * 2 + 1]]) as f32 / 32768.0;
                sum += s;
            }
            samples.push(sum / ch as f32);
        }

        Ok(Self {
            sample_rate,
            samples,
        })
    }

    pub fn save(&self, path: &Path) -> Result<(), String> {
        if let Some(parent) = path.parent() {
            std::fs::create_dir_all(parent)
                .map_err(|e| format!("mkdir {}: {e}", parent.display()))?;
        }
        let mut f = File::create(path).map_err(|e| format!("create {}: {e}", path.display()))?;
        let data_len = (self.samples.len() * 2) as u32;
        let riff_len = 36 + data_len;

        f.write_all(b"RIFF").map_err(|e| e.to_string())?;
        f.write_all(&riff_len.to_le_bytes()).map_err(|e| e.to_string())?;
        f.write_all(b"WAVE").map_err(|e| e.to_string())?;
        f.write_all(b"fmt ").map_err(|e| e.to_string())?;
        f.write_all(&16u32.to_le_bytes()).map_err(|e| e.to_string())?;
        f.write_all(&1u16.to_le_bytes()).map_err(|e| e.to_string())?; // PCM
        f.write_all(&1u16.to_le_bytes()).map_err(|e| e.to_string())?; // Mono
        f.write_all(&self.sample_rate.to_le_bytes())
            .map_err(|e| e.to_string())?;
        let byte_rate = self.sample_rate * 2;
        f.write_all(&byte_rate.to_le_bytes()).map_err(|e| e.to_string())?;
        f.write_all(&2u16.to_le_bytes()).map_err(|e| e.to_string())?;
        f.write_all(&16u16.to_le_bytes()).map_err(|e| e.to_string())?;
        f.write_all(b"data").map_err(|e| e.to_string())?;
        f.write_all(&data_len.to_le_bytes()).map_err(|e| e.to_string())?;

        for &s in &self.samples {
            let clamped = (s.clamp(-1.0, 1.0) * 32767.0) as i16;
            f.write_all(&clamped.to_le_bytes())
                .map_err(|e| e.to_string())?;
        }
        Ok(())
    }

    /// Compute RMS energy in a 30ms window around `local_ms` for lip-sync & speech-reactive motion.
    pub fn rms_at_ms(&self, local_ms: u64) -> f32 {
        if self.samples.is_empty() {
            return 0.0;
        }
        let center = ((local_ms as f64 / 1000.0) * self.sample_rate as f64) as usize;
        let half_win = ((self.sample_rate as usize) * 15) / 1000;
        let start = center.saturating_sub(half_win);
        let end = (center + half_win).min(self.samples.len());
        if start >= end {
            return 0.0;
        }
        let mut sq_sum = 0.0f32;
        for &s in &self.samples[start..end] {
            sq_sum += s * s;
        }
        (sq_sum / (end - start) as f32).sqrt()
    }
}

/// Apply character voice profile (pitch, formant, speed) + emotion DSP.
pub fn process_voice(audio: &WavAudio, profile: &VoiceProfile, emotion: Emotion) -> WavAudio {
    let mut pitch_factor = 2.0f32.powf(profile.pitch_semitones / 12.0);
    let mut speed = profile.speed.clamp(0.5, 1.6);
    let formant = profile.formant_ratio.clamp(0.65, 1.45);

    match emotion {
        Emotion::Angry => {
            pitch_factor *= 1.04;
            speed *= 1.08;
        }
        Emotion::Crying => {
            speed *= 0.88;
        }
        Emotion::Happy => {
            pitch_factor *= 1.06;
            speed *= 1.05;
        }
        _ => {}
    }

    // Step 1: Granular overlap-add pitch + speed scaling
    let mut out = granular_pitch_speed(&audio.samples, audio.sample_rate, pitch_factor * formant, speed);

    // Step 2: Formant compensation via time-domain spectral tilt / resampling approximation
    if (formant - 1.0).abs() > 0.02 {
        out = simple_formant_tilt(&out, formant);
    }

    // Step 3: Emotion-specific DSP
    out = match emotion {
        Emotion::Crying => apply_crying_tremolo(&out, audio.sample_rate),
        Emotion::Angry => apply_angry_boost(&out),
        Emotion::Whisper => apply_whisper_filter(&out, audio.sample_rate),
        Emotion::Flashback => apply_echo_reverb(&out, audio.sample_rate),
        Emotion::MechaRadio => apply_mecha_radio(&out, audio.sample_rate),
        Emotion::Neutral | Emotion::Happy => out,
    };

    WavAudio {
        sample_rate: audio.sample_rate,
        samples: out,
    }
}

fn granular_pitch_speed(samples: &[f32], sample_rate: u32, pitch_ratio: f32, speed: f32) -> Vec<f32> {
    if samples.is_empty() {
        return Vec::new();
    }
    let pitch = pitch_ratio.clamp(0.5, 2.0);
    let spd = speed.clamp(0.5, 1.6);
    let win_len = ((sample_rate as usize) * 40 / 1000).max(256);
    let hop_out = win_len / 2;
    let hop_in = ((hop_out as f32) * spd / pitch).max(1.0);

    let out_len = ((samples.len() as f32) / spd) as usize + win_len;
    let mut out = vec![0.0f32; out_len];
    let mut norm = vec![0.0f32; out_len];

    // Precompute Hann window
    let hann: Vec<f32> = (0..win_len)
        .map(|i| 0.5 * (1.0 - (2.0 * std::f32::consts::PI * i as f32 / win_len as f32).cos()))
        .collect();

    let mut in_pos = 0.0f32;
    let mut out_pos = 0usize;
    while (in_pos as usize) + win_len < samples.len() && out_pos + win_len < out.len() {
        for i in 0..win_len {
            let src_idx = in_pos + (i as f32) * pitch;
            let idx0 = (src_idx as usize).min(samples.len() - 1);
            let idx1 = (idx0 + 1).min(samples.len() - 1);
            let frac = src_idx - (idx0 as f32);
            let val = samples[idx0] * (1.0 - frac) + samples[idx1] * frac;
            out[out_pos + i] += val * hann[i];
            norm[out_pos + i] += hann[i];
        }
        in_pos += hop_in;
        out_pos += hop_out;
    }

    for (o, n) in out.iter_mut().zip(norm.iter()) {
        if *n > 1e-4 {
            *o /= *n;
        }
    }
    out.truncate(((samples.len() as f32) / spd) as usize);
    out
}

fn simple_formant_tilt(samples: &[f32], formant: f32) -> Vec<f32> {
    let mut out = Vec::with_capacity(samples.len());
    let mut prev = 0.0f32;
    let alpha = ((formant - 1.0) * 0.45).clamp(-0.35, 0.35);
    for &s in samples {
        let high = s - prev;
        prev = s;
        out.push((s + alpha * high).clamp(-1.0, 1.0));
    }
    out
}

fn apply_crying_tremolo(samples: &[f32], sample_rate: u32) -> Vec<f32> {
    samples
        .iter()
        .enumerate()
        .map(|(i, &s)| {
            let t = i as f32 / sample_rate as f32;
            // ~5.5 Hz sobbing amplitude & breath modulation
            let sob = 0.78 + 0.22 * (2.0 * std::f32::consts::PI * 5.5 * t).sin();
            // Occasional soft breath dip every 1.4s
            let catch = if (t % 1.4) > 1.25 { 0.45 } else { 1.0 };
            (s * sob * catch).clamp(-1.0, 1.0)
        })
        .collect()
}

fn apply_angry_boost(samples: &[f32]) -> Vec<f32> {
    samples
        .iter()
        .map(|&s| (s * 1.65).tanh().clamp(-1.0, 1.0))
        .collect()
}

fn apply_whisper_filter(samples: &[f32], _sample_rate: u32) -> Vec<f32> {
    let mut out = Vec::with_capacity(samples.len());
    let mut prev = 0.0f32;
    let mut seed: u32 = 0x1234_5678;
    for &s in samples {
        // Simple high-pass to strip fundamental voice pitch
        let hp = s - 0.85 * prev;
        prev = s;
        // Deterministic LCG noise modulated by speech amplitude
        seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
        let noise = ((seed >> 16) as f32 / 32768.0) - 1.0;
        let env = s.abs().min(0.4);
        out.push((hp * 0.7 + noise * env * 0.45).clamp(-1.0, 1.0));
    }
    out
}

fn apply_echo_reverb(samples: &[f32], sample_rate: u32) -> Vec<f32> {
    let d1 = (sample_rate as usize * 110) / 1000;
    let d2 = (sample_rate as usize * 230) / 1000;
    let mut out = samples.to_vec();
    for i in 0..samples.len() {
        let mut acc = samples[i] * 0.85;
        if i >= d1 {
            acc += samples[i - d1] * 0.35;
        }
        if i >= d2 {
            acc += samples[i - d2] * 0.20;
        }
        out[i] = acc.clamp(-1.0, 1.0);
    }
    out
}

fn apply_mecha_radio(samples: &[f32], sample_rate: u32) -> Vec<f32> {
    let mut prev = 0.0f32;
    samples
        .iter()
        .enumerate()
        .map(|(i, &s)| {
            let t = i as f32 / sample_rate as f32;
            let hp = s - 0.65 * prev;
            prev = s;
            let ring = 0.65 + 0.35 * (2.0 * std::f32::consts::PI * 95.0 * t).sin();
            (hp * ring * 1.4).tanh().clamp(-1.0, 1.0)
        })
        .collect()
}

/// Mix dialogue + BGM cues with automatic BGM ducking whenever dialogue plays.
pub fn mix_timeline_audio(
    base_dir: &Path,
    cues: &[AudioCue],
    total_duration_ms: u64,
    sample_rate: u32,
) -> Result<WavAudio, String> {
    let total_samples = ((total_duration_ms as f64 / 1000.0) * sample_rate as f64) as usize;
    let mut speech_bus = vec![0.0f32; total_samples];
    let mut bgm_bus = vec![0.0f32; total_samples];
    let mut speech_active = vec![false; total_samples];

    for cue in cues {
        let wav_path = base_dir.join(&cue.wav_path);
        if !wav_path.exists() {
            continue;
        }
        let wav = WavAudio::load(&wav_path)?;
        let start_idx = ((cue.start_ms as f64 / 1000.0) * sample_rate as f64) as usize;
        let fade_in_samples = ((cue.fade_in_ms as f64 / 1000.0) * wav.sample_rate as f64) as usize;
        let fade_out_samples = ((cue.fade_out_ms as f64 / 1000.0) * wav.sample_rate as f64) as usize;
        let n_src = wav.samples.len();

        for (i, &s) in wav.samples.iter().enumerate() {
            let dst = start_idx + (i * sample_rate as usize / wav.sample_rate.max(1) as usize);
            if dst >= total_samples {
                break;
            }
            let mut env = 1.0f32;
            if fade_in_samples > 0 && i < fade_in_samples {
                env *= i as f32 / fade_in_samples as f32;
            }
            if fade_out_samples > 0 && i + fade_out_samples >= n_src {
                env *= (n_src.saturating_sub(i)) as f32 / fade_out_samples as f32;
            }
            let val = s * cue.volume * env;
            if cue.is_bgm {
                bgm_bus[dst] += val;
            } else {
                speech_bus[dst] += val;
                speech_active[dst] = true;
            }
        }
    }

    // Smooth ducking envelope (1.0 -> 0.25 when speech is active)
    let mut duck_gain = 1.0f32;
    let mut mixed = vec![0.0f32; total_samples];
    for i in 0..total_samples {
        let target = if speech_active[i] { 0.25 } else { 1.0 };
        duck_gain = duck_gain * 0.995 + target * 0.005;
        mixed[i] = (speech_bus[i] + bgm_bus[i] * duck_gain).clamp(-1.0, 1.0);
    }

    Ok(WavAudio {
        sample_rate,
        samples: mixed,
    })
}

/// Generate procedural sound effects.
pub fn generate_sfx(kind: &str, params: &str, sample_rate: u32, duration_ms: u64) -> Result<WavAudio, String> {
    let total_samples = ((duration_ms as f64 / 1000.0) * sample_rate as f64) as usize;
    let mut out = vec![0.0f32; total_samples];
    let params: serde_json::Value = serde_json::from_str(params).unwrap_or(serde_json::json!({}));

    match kind {
        "footsteps" => {
            let interval = params.get("interval_ms").and_then(|v| v.as_u64()).unwrap_or(400) as u64;
            let intensity = params.get("intensity").and_then(|v| v.as_f64()).unwrap_or(0.5) as f32;
            for (i, sample) in out.iter_mut().enumerate() {
                let t = i as f32 / sample_rate as f32;
                let phase = (t * 1000.0 / interval as f32).fract();
                if phase < 0.05 {
                    let click = (1.0 - phase / 0.05) * intensity;
                    let noise = (rand_u32(i as u64) as f32 / u32::MAX as f32) * 2.0 - 1.0;
                    *sample = (click * noise * 0.3).clamp(-1.0, 1.0);
                }
            }
        }
        "impact" => {
            let intensity = params.get("intensity").and_then(|v| v.as_f64()).unwrap_or(1.0) as f32;
            for (i, sample) in out.iter_mut().enumerate() {
                let t = i as f32 / sample_rate as f32;
                let env = (-t * 15.0).exp();
                let noise = (rand_u32(i as u64) as f32 / u32::MAX as f32) * 2.0 - 1.0;
                let thump = (t * 80.0).sin() * (-t * 30.0).exp();
                *sample = (noise * env * 0.7 + thump * 0.3) * intensity;
            }
        }
        "magic" => {
            let intensity = params.get("intensity").and_then(|v| v.as_f64()).unwrap_or(0.7) as f32;
            for (i, sample) in out.iter_mut().enumerate() {
                let t = i as f32 / sample_rate as f32;
                let sparkle = (t * 440.0).sin() * (t * 880.0).cos() * (-t * 5.0).exp();
                let shimmer = (t * 1200.0).sin() * (-t * 8.0).exp();
                *sample = (sparkle * 0.6 + shimmer * 0.4) * intensity;
            }
        }
        "ambient" => {
            let kind = params.get("ambient_kind").and_then(|v| v.as_str()).unwrap_or("wind");
            let intensity = params.get("intensity").and_then(|v| v.as_f64()).unwrap_or(0.3) as f32;
            match kind {
                "wind" => {
                    for (i, sample) in out.iter_mut().enumerate() {
                        let t = i as f32 / sample_rate as f32;
                        let gust = (t * 0.7).sin() * 0.5 + (t * 1.3).cos() * 0.3 + (t * 2.1).sin() * 0.2;
                        let noise = (rand_u32(i as u64 + 1000) as f32 / u32::MAX as f32) * 2.0 - 1.0;
                        *sample = (gust * 0.7 + noise * 0.3) * intensity;
                    }
                }
                "rain" => {
                    for (i, sample) in out.iter_mut().enumerate() {
                        let t = i as f32 / sample_rate as f32;
                        let drop = if (t * 1000.0).fract() < 0.01 { 1.0 } else { 0.0 };
                        let noise = (rand_u32(i as u64 + 2000) as f32 / u32::MAX as f32) * 2.0 - 1.0;
                        *sample = (drop * 0.4 + noise * 0.1) * intensity;
                    }
                }
                _ => {
                    for sample in &mut out {
                        *sample = 0.0;
                    }
                }
            }
        }
        "ui" => {
            let kind = params.get("ui_kind").and_then(|v| v.as_str()).unwrap_or("click");
            let intensity = params.get("intensity").and_then(|v| v.as_f64()).unwrap_or(0.5) as f32;
            match kind {
                "click" => {
                    for (i, sample) in out.iter_mut().enumerate() {
                        let t = i as f32 / sample_rate as f32;
                        *sample = (t * 2000.0).sin() * (-t * 200.0).exp() * intensity;
                    }
                }
                "pop" => {
                    for (i, sample) in out.iter_mut().enumerate() {
                        let t = i as f32 / sample_rate as f32;
                        *sample = (t * 800.0).sin() * (-t * 100.0).exp() * intensity * 0.7;
                    }
                }
                "whoosh" => {
                    for (i, sample) in out.iter_mut().enumerate() {
                        let t = i as f32 / sample_rate as f32;
                        let pitch = 1000.0 + t * 2000.0;
                        *sample = (t * pitch).sin() * (-t * 50.0).exp() * intensity;
                    }
                }
                _ => {}
            }
        }
        _ => {}
    }

    Ok(WavAudio { sample_rate, samples: out })
}

/// Deterministic pseudo-random for procedural SFX
fn rand_u32(seed: u64) -> u32 {
    let mut x = seed.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
    x ^= x >> 33;
    x = x.wrapping_mul(0xff51afd7ed558ccd);
    x ^= x >> 33;
    x = x.wrapping_mul(0xc4ceb9fe1a85ec53);
    x ^= x >> 33;
    x as u32
}
