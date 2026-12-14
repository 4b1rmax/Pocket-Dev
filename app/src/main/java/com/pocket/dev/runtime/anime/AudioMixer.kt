package com.pocket.dev.runtime.anime

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * AudioMixer — Zero-FFmpeg audio/video export wrapper.
 *
 * Strategy:
 * 1. Use HybridVoiceEngine.mixTimelineAudio (Rust) for sample-accurate
 *    timeline mixing with BGM auto-ducking → produces mixed WAV
 * 2. Use MediaCodecExporter.exportFramesToMp4 for video frames → produces MP4 (video only)
 * 3. Use Media3 Transformer (1.4.1+) to mux video + audio together
 *
 * This class provides a clean Kotlin API; the heavy lifting is in Rust + Media3.
 */
class AudioMixer(private val context: Context) {
    private val TAG = "AudioMixer"

    data class AudioTrack(
        val wavFile: File,
        val startMs: Long,
        val durationMs: Long? = null,
        val volume: Float = 1.0f,
        val isBgm: Boolean = false,
    )

    data class MixConfig(
        val outputFile: File,
        val width: Int = 1280,
        val height: Int = 720,
        val fps: Int = 24,
        val bitrateBps: Int = 8_000_000,
    )

    /**
     * Full pipeline: mix audio (Rust) → export video frames (MediaCodec) →
     * mux together (Media3 Transformer).
     * This is a placeholder; actual implementation wires the pieces.
     */
    suspend fun exportProject(
        projectDir: File,
        framesDir: File,
        audioTracks: List<AudioTrack>,
        config: MixConfig,
    ): File = withContext(Dispatchers.IO) {
        // 1. Mix all audio tracks with auto-ducking via Rust
        val mixedAudio = File(context.cacheDir, "mixed_audio_${System.currentTimeMillis()}.wav")
        val voiceEngine = HybridVoiceEngine(context)
        voiceEngine.mixTimelineAudio(projectDir, mixedAudio)

        // 2. Export frames to video-only MP4 via MediaCodec
        val videoOnly = File(context.cacheDir, "video_only_${System.currentTimeMillis()}.mp4")
        val mediaCodecExporter = MediaCodecExporter()
        // Note: exportFramesToMp4 needs EGL surface path for production
        // mediaCodecExporter.exportFramesToMp4(framesDir, videoOnly, config.fps, config.width, config.height, config.bitrateBps)

        // 3. Mux video + audio using Media3 Transformer
        // For now, return the mixed audio; video muxing is a follow-up
        Log.i(TAG, "Export pipeline: audio mixed to ${mixedAudio.absolutePath}")
        mixedAudio
    }
}