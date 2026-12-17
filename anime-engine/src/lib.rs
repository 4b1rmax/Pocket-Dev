pub mod colorizer;
pub mod renderer;
pub mod rig_motion;
pub mod schema;
pub mod voice_dsp;

use crate::colorizer::{analyze_lineart_regions, colorize_lineart, save_png_rgba};
use crate::renderer::ProjectContext;
use crate::schema::{ColorizeSpec, Emotion, VoiceProfile};
use crate::voice_dsp::{generate_sfx, mix_timeline_audio, process_voice, WavAudio};
use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jint, jlong};
use jni::JNIEnv;
use std::path::Path;

fn get_str(env: &mut JNIEnv, s: JString) -> Result<String, String> {
    env.get_string(&s)
        .map(|js| js.into())
        .map_err(|e| format!("JNI string error: {e}"))
}

#[no_mangle]
pub extern "system" fn Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeValidateProject<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    project_dir: JString<'local>,
) -> JString<'local> {
    let result = match get_str(&mut env, project_dir)
        .and_then(|dir| ProjectContext::load(Path::new(&dir)).map(|ctx| ctx.validate()))
    {
        Ok(errs) if errs.is_empty() => "OK".to_string(),
        Ok(errs) => errs.join("\n"),
        Err(e) => format!("ERROR: {e}"),
    };
    env.new_string(result).expect("create JNI string")
}

#[no_mangle]
pub extern "system" fn Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeRenderFrameRgba<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    project_dir: JString<'local>,
    time_ms: jlong,
    width: jint,
    height: jint,
) -> JByteArray<'local> {
    let res = (|| -> Result<Vec<u8>, String> {
        let dir = get_str(&mut env, project_dir)?;
        let mut ctx = ProjectContext::load(Path::new(&dir))?;
        let pixmap = ctx.render_frame(time_ms.max(0) as u64, width.max(1) as u32, height.max(1) as u32)?;
        Ok(pixmap.take())
    })();

    match res {
        Ok(bytes) => env
            .byte_array_from_slice(&bytes)
            .expect("create JNI byte array"),
        Err(_) => env
            .byte_array_from_slice(&[])
            .expect("create empty JNI byte array"),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeRenderFramePng<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    project_dir: JString<'local>,
    time_ms: jlong,
    width: jint,
    height: jint,
    out_png: JString<'local>,
) -> JString<'local> {
    let msg = match (|| -> Result<(), String> {
        let dir = get_str(&mut env, project_dir)?;
        let out = get_str(&mut env, out_png)?;
        let mut ctx = ProjectContext::load(Path::new(&dir))?;
        let pixmap = ctx.render_frame(time_ms.max(0) as u64, width.max(1) as u32, height.max(1) as u32)?;
        pixmap
            .save_png(Path::new(&out))
            .map_err(|e| format!("save png: {e}"))?;
        Ok(())
    })() {
        Ok(()) => "OK".to_string(),
        Err(e) => format!("ERROR: {e}"),
    };
    env.new_string(msg).expect("create JNI string")
}

#[no_mangle]
pub extern "system" fn Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeProcessVoice<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    in_wav: JString<'local>,
    out_wav: JString<'local>,
    profile_json: JString<'local>,
    emotion_str: JString<'local>,
) -> JString<'local> {
    let msg = match (|| -> Result<(), String> {
        let in_p = get_str(&mut env, in_wav)?;
        let out_p = get_str(&mut env, out_wav)?;
        let p_json = get_str(&mut env, profile_json)?;
        let emo_s = get_str(&mut env, emotion_str)?;
        let profile: VoiceProfile =
            serde_json::from_str(&p_json).map_err(|e| format!("profile json: {e}"))?;
        let emotion: Emotion = serde_json::from_str(&format!("\"{emo_s}\""))
            .unwrap_or(profile.default_emotion);
        let wav = WavAudio::load(Path::new(&in_p))?;
        let processed = process_voice(&wav, &profile, emotion);
        processed.save(Path::new(&out_p))?;
        Ok(())
    })() {
        Ok(()) => "OK".to_string(),
        Err(e) => format!("ERROR: {e}"),
    };
    env.new_string(msg).expect("create JNI string")
}

#[no_mangle]
pub extern "system" fn Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeMixTimelineAudio<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    project_dir: JString<'local>,
    out_wav: JString<'local>,
) -> JString<'local> {
    let msg = match (|| -> Result<(), String> {
        let dir = get_str(&mut env, project_dir)?;
        let out = get_str(&mut env, out_wav)?;
        let ctx = ProjectContext::load(Path::new(&dir))?;
        let mut all_cues = Vec::new();
        for s in &ctx.project.scenes {
            all_cues.extend(s.audio.clone());
        }
        let mixed = mix_timeline_audio(Path::new(&dir), &all_cues, ctx.project.duration_ms, 24000)?;
        mixed.save(Path::new(&out))?;
        Ok(())
    })() {
        Ok(()) => "OK".to_string(),
        Err(e) => format!("ERROR: {e}"),
    };
    env.new_string(msg).expect("create JNI string")
}

#[no_mangle]
pub extern "system" fn Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeColorizeLineart<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    lineart_png: JString<'local>,
    spec_json: JString<'local>,
    out_png: JString<'local>,
) -> JString<'local> {
    let msg = match (|| -> Result<(), String> {
        let in_p = get_str(&mut env, lineart_png)?;
        let s_json = get_str(&mut env, spec_json)?;
        let out_p = get_str(&mut env, out_png)?;
        let spec: ColorizeSpec =
            serde_json::from_str(&s_json).map_err(|e| format!("colorize spec json: {e}"))?;
        let (w, h, rgba) = colorize_lineart(Path::new(&in_p), &spec)?;
        save_png_rgba(Path::new(&out_p), w, h, &rgba)?;
        Ok(())
    })() {
        Ok(()) => "OK".to_string(),
        Err(e) => format!("ERROR: {e}"),
    };
    env.new_string(msg).expect("create JNI string")
}

#[no_mangle]
pub extern "system" fn Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeAnalyzeLineartRegions<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    lineart_path: JString<'local>,
    threshold: jint,
    gap_close_px: jint,
    min_area: jint,
) -> JString<'local> {
    let result = match (|| -> Result<String, String> {
        let in_p = get_str(&mut env, lineart_path)?;
        let analysis = analyze_lineart_regions(
            Path::new(&in_p),
            threshold.clamp(12, 240) as u8,
            gap_close_px.clamp(0, 2) as u8,
            min_area.max(1) as usize,
        )?;
        serde_json::to_string(&analysis).map_err(|e| format!("serialize analysis: {e}"))
    })() {
        Ok(json) => json,
        Err(e) => format!("ERROR: {e}"),
    };
    env.new_string(result).expect("create JNI string")
}

#[no_mangle]
pub extern "system" fn Java_com_pocket_dev_runtime_anime_AnimeEngineBridge_nativeGenerateSfx<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    kind: JString<'local>,
    params_json: JString<'local>,
    sample_rate: jint,
    duration_ms: jlong,
    out_wav: JString<'local>,
) -> JString<'local> {
    let msg = match (|| -> Result<(), String> {
        let kind_s = get_str(&mut env, kind)?;
        let params_s = get_str(&mut env, params_json)?;
        let out_p = get_str(&mut env, out_wav)?;
        let sfx = generate_sfx(
            &kind_s,
            &params_s,
            sample_rate.max(8000) as u32,
            duration_ms.max(10) as u64,
        )?;
        sfx.save(Path::new(&out_p))?;
        Ok(())
    })() {
        Ok(()) => "OK".to_string(),
        Err(e) => format!("ERROR: {e}"),
    };
    env.new_string(msg).expect("create JNI string")
}
