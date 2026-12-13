use anime_engine::colorizer::{analyze_lineart_regions, colorize_lineart, save_png_rgba};
use anime_engine::renderer::ProjectContext;
use anime_engine::schema::{ColorizeSpec, Emotion, VoiceProfile};
use anime_engine::voice_dsp::{mix_timeline_audio, process_voice, WavAudio};
use std::env;
use std::path::Path;

fn main() {
    let args: Vec<String> = env::args().collect();
    if args.len() < 2 {
        eprintln!(
            "Usage:\n  \
            anime-engine validate <project_dir>\n  \
            anime-engine render <project_dir> <time_ms> <width> <height> <out.png>\n  \
            anime-engine analyze <lineart.png|jpg> [threshold] [gap_close_px] [min_area]\n  \
            anime-engine colorize <lineart.png|jpg> <spec.json> <out.png>\n  \
            anime-engine voice <in.wav> <out.wav> <pitch_semitones> <formant_ratio> <emotion>\n  \
            anime-engine mix <project_dir> <out.wav>"
        );
        std::process::exit(1);
    }

    match args[1].as_str() {
        "validate" => {
            let dir = Path::new(&args[2]);
            match ProjectContext::load(dir) {
                Ok(ctx) => {
                    let errs = ctx.validate();
                    if errs.is_empty() {
                        println!("OK");
                    } else {
                        for e in errs {
                            eprintln!("ERROR: {e}");
                        }
                        std::process::exit(2);
                    }
                }
                Err(e) => {
                    eprintln!("ERROR: {e}");
                    std::process::exit(2);
                }
            }
        }
        "render" => {
            let dir = Path::new(&args[2]);
            let time_ms: u64 = args[3].parse().expect("time_ms");
            let width: u32 = args[4].parse().expect("width");
            let height: u32 = args[5].parse().expect("height");
            let out = Path::new(&args[6]);
            let mut ctx = ProjectContext::load(dir).expect("load project");
            let pixmap = ctx.render_frame(time_ms, width, height).expect("render");
            pixmap.save_png(out).expect("save png");
            println!("Rendered {} ({}x{} @ {}ms)", out.display(), width, height, time_ms);
        }
        "analyze" => {
            let in_p = Path::new(&args[2]);
            let thresh: u8 = args.get(3).and_then(|s| s.parse().ok()).unwrap_or(90);
            let gap: u8 = args.get(4).and_then(|s| s.parse().ok()).unwrap_or(1);
            let min_area: usize = args.get(5).and_then(|s| s.parse().ok()).unwrap_or(30);
            let analysis =
                analyze_lineart_regions(in_p, thresh, gap, min_area).expect("analyze lineart");
            println!("{}", serde_json::to_string_pretty(&analysis).unwrap());
        }
        "colorize" => {
            let in_p = Path::new(&args[2]);
            let spec_p = Path::new(&args[3]);
            let out_p = Path::new(&args[4]);
            let spec_str = std::fs::read_to_string(spec_p).expect("read spec.json");
            let spec: ColorizeSpec = serde_json::from_str(&spec_str).expect("parse ColorizeSpec");
            let (w, h, rgba) = colorize_lineart(in_p, &spec).expect("colorize lineart");
            save_png_rgba(out_p, w, h, &rgba).expect("save colorized png");
            println!("Colorized {} ({}x{}) -> {}", in_p.display(), w, h, out_p.display());
        }
        "voice" => {
            let in_p = Path::new(&args[2]);
            let out_p = Path::new(&args[3]);
            let pitch: f32 = args[4].parse().expect("pitch");
            let formant: f32 = args[5].parse().expect("formant");
            let emo_str = &args[6];
            let emotion: Emotion = serde_json::from_str(&format!("\"{emo_str}\""))
                .unwrap_or(Emotion::Neutral);
            let profile = VoiceProfile {
                pitch_semitones: pitch,
                formant_ratio: formant,
                ..Default::default()
            };
            let wav = WavAudio::load(in_p).expect("load wav");
            let out = process_voice(&wav, &profile, emotion);
            out.save(out_p).expect("save wav");
            println!("Processed voice -> {}", out_p.display());
        }
        "mix" => {
            let dir = Path::new(&args[2]);
            let out = Path::new(&args[3]);
            let ctx = ProjectContext::load(dir).expect("load project");
            let mut all_cues = Vec::new();
            for s in &ctx.project.scenes {
                all_cues.extend(s.audio.clone());
            }
            let mixed = mix_timeline_audio(dir, &all_cues, ctx.project.duration_ms, 24000)
                .expect("mix audio");
            mixed.save(out).expect("save mixed wav");
            println!("Mixed audio -> {}", out.display());
        }
        other => {
            eprintln!("Unknown command: {other}");
            std::process::exit(1);
        }
    }
}
