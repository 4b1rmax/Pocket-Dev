package com.pocket.dev.runtime.anime

import android.util.Log

/**
 * JNI bridge for the Rust anime engine (libanime_engine.so).
 * Provides access to:
 * - Hybrid PNG/WebP/SVG frame rendering
 * - PaintMan-style offline AI lineart colorizer (nativeColorizeLineart)
 * - 2-tone Japanese cel shading + Hair Shine Ring + Blush
 * - Living Portrait rig motion (breathing, hair sway, lip-sync, blink, eyebrows)
 * - Screen-space Bloom, Rim Light, Sakura/Rain particles
 * - Color grading LUTs (NightMoon, GoldenSunset, SakuraSpring, DramaticRain, CyberNeon)
 * - Hybrid Voice DSP (emotion + character voice profiles)
 * - Timeline audio mixing with BGM auto-ducking
 */
object AnimeEngineBridge {
    private const val TAG = "AnimeEngineBridge"
    private var sLoaded = false

    init {
        try {
            System.loadLibrary("anime_engine")
            sLoaded = true
            Log.i(TAG, "libanime_engine.so loaded successfully")
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Failed to load libanime_engine.so", e)
        }
    }

    /** True if the native library was loaded successfully. */
    fun isAvailable(): Boolean = sLoaded

    /**
     * Validates an anime project directory (scene.json + characters.json + assets).
     * Returns "OK" if valid, otherwise a newline-separated list of errors.
     */
    external fun nativeValidateProject(projectDir: String): String

    /**
     * Renders a single frame to RGBA8 byte array.
     * @param projectDir Project directory containing scene.json
     * @param timeMs Frame time in milliseconds
     * @param width Output width in pixels
     * @param height Output height in pixels
     * @return RGBA8 bytes (width * height * 4) or empty array on error
     */
    external fun nativeRenderFrameRgba(
        projectDir: String,
        timeMs: Long,
        width: Int,
        height: Int
    ): ByteArray

    /**
     * Renders a single frame and saves as PNG.
     * @param projectDir Project directory containing scene.json
     * @param timeMs Frame time in milliseconds
     * @param width Output width in pixels
     * @param height Output height in pixels
     * @param outPng Output PNG file path
     * @return "OK" on success, error message on failure
     */
    external fun nativeRenderFramePng(
        projectDir: String,
        timeMs: Long,
        width: Int,
        height: Int,
        outPng: String
    ): String

    /**
     * PaintMan-style offline AI lineart colorizer + 2-tone cel shader.
     * Takes a dark/transparent-bg anime lineart PNG/WebP/JPG + seed points/palette (ColorizeSpec JSON)
     * and outputs clean cel-shaded RGBA8 artwork with ink composited on top.
     * @param lineartPng Path to input lineart image
     * @param specJson ColorizeSpec as JSON (seeds with x, y, hex, shadow_hex, kind)
     * @param outPng Output PNG file path
     * @return "OK" on success, error message on failure
     */
    external fun nativeColorizeLineart(
        lineartPng: String,
        specJson: String,
        outPng: String
    ): String

    /**
     * Analyzes enclosed regions in B&W lineart so an AI agent or UI knows exact (seed_x, seed_y) points.
     * Returns LineartAnalysis JSON with regions (id, area_px, seed_x, seed_y, bbox, touches_top_or_side_border).
     * @param lineartPath Path to input lineart image
     * @param threshold Line threshold (12-240)
     * @param gapClosePx Gap closing pixels (0-2)
     * @param minArea Minimum region area in pixels
     * @return LineartAnalysis JSON
     */
    external fun nativeAnalyzeLineartRegions(
        lineartPath: String,
        threshold: Int,
        gapClosePx: Int,
        minArea: Int
    ): String

    /**
     * Processes a WAV audio file with character voice profile + emotion DSP.
     * Applies: pitch shift, formant shift, speed, emotion effects (crying, angry, whisper, flashback, mecha_radio).
     * @param inWav Input WAV file path
     * @param outWav Output WAV file path
     * @param profileJson VoiceProfile JSON (speaker_blend, pitch_semitones, formant_ratio, speed, default_emotion)
     * @param emotionStr Emotion string (neutral, happy, angry, crying, whisper, flashback, mecha_radio)
     * @return "OK" on success, error message on failure
     */
    external fun nativeProcessVoice(
        inWav: String,
        outWav: String,
        profileJson: String,
        emotionStr: String
    ): String

    /**
     * Mixes timeline audio cues (dialogue + BGM) with automatic BGM ducking.
     * Reads scene.json, loads all audio cues, mixes with ducking envelope (1.0 -> 0.25 when speech active).
     * @param projectDir Project directory containing scene.json and audio files
     * @param outWav Output mixed WAV file path
     * @return "OK" on success, error message on failure
     */
    external fun nativeMixTimelineAudio(
        projectDir: String,
        outWav: String
    ): String

    /**
     * Generates procedural sound effect.
     * @param kind SFX kind (footsteps, impact, magic, ambient, ui)
     * @param paramsJson JSON parameters for the SFX
     * @param sampleRate Sample rate (e.g., 24000)
     * @param durationMs Duration in milliseconds
     * @param outWav Output WAV file path
     * @return "OK" on success, error message on failure
     */
    external fun nativeGenerateSfx(
        kind: String,
        paramsJson: String,
        sampleRate: Int,
        durationMs: Long,
        outWav: String
    ): String

    /** Load the native library explicitly (called automatically on first use). */
    fun load(): Boolean {
        if (!sLoaded) {
            try {
                System.loadLibrary("anime_engine")
                sLoaded = true
            } catch (e: UnsatisfiedLinkError) {
                Log.e(TAG, "Failed to load libanime_engine.so", e)
            }
        }
        return sLoaded
    }
}