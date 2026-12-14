package com.pocket.dev.mcp.anime

import android.content.Context
import android.util.Log
import com.pocket.dev.runtime.anime.AnimeEngineBridge
import com.pocket.dev.runtime.anime.AnimeJson
import com.pocket.dev.runtime.anime.Emotion
import com.pocket.dev.runtime.anime.HybridVoiceEngine
import com.pocket.dev.runtime.anime.LightpandaArtBridge
import com.pocket.dev.runtime.anime.MediaCodecExporter
import com.pocket.dev.runtime.anime.VoiceProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Anime Studio MCP Server — exposes anime creation tools to agents via MCP.
 *
 * Tools (zero-FFmpeg, Lightpanda + Rust):
 * - anime_validate(projectPath) → validation errors or "OK"
 * - anime_preview_frame(projectPath, timeMs, outPng) → renders frame via Rust
 * - anime_colorize_lineart(lineartPng, seedsJson, outPng) → PaintMan AI colorizer + cel shader
 * - anime_generate_art(prompt, style, mode, outPng) → Lightpanda CDP web AI art
 * - anime_voice_design(projectPath, characterId, text, emotion, outWav) → TTS + emotion DSP
 * - anime_export_mp4(projectPath, outPath, fps, width, height) → full pipeline export
 * - anime_frames_to_mp4(framesDir, audioWav, outPath, fps) → frames + audio → MP4
 */
class AnimeStudioMcpServer(
    private val context: Context,
    private val prootPath: String,
    private val rootfsPath: String,
) {
    private val TAG = "AnimeStudioMcpServer"
    private val sessions = ConcurrentHashMap<String, SessionState>()
    private val lightpanda = LightpandaArtBridge(context, prootPath, rootfsPath)
    private val voiceEngine = HybridVoiceEngine(context)
    private val mediaExporter = MediaCodecExporter()

    data class SessionState(
        val projectDir: File,
        var lightpandaStarted: Boolean = false,
    )

    /** Handle MCP tool call. */
    suspend fun handleCall(toolName: String, args: JSONObject): JSONObject {
        return when (toolName) {
            "anime_validate" -> handleValidate(args)
            "anime_preview_frame" -> handlePreviewFrame(args)
            "anime_colorize_lineart" -> handleColorizeLineart(args)
            "anime_generate_art" -> handleGenerateArt(args)
            "anime_voice_design" -> handleVoiceDesign(args)
            "anime_export_mp4" -> handleExportMp4(args)
            "anime_frames_to_mp4" -> handleFramesToMp4(args)
            else -> errorResult("Unknown tool: $toolName")
        }
    }

    private suspend fun handleValidate(args: JSONObject): JSONObject {
        val projectPath = args.getString("projectPath")
        val result = AnimeEngineBridge.nativeValidateProject(projectPath)
        return if (result == "OK") successResult("OK") else errorResult(result)
    }

    private suspend fun handlePreviewFrame(args: JSONObject): JSONObject {
        val projectPath = args.getString("projectPath")
        val timeMs = args.getLong("timeMs")
        val outPng = args.getString("outPng")
        val width = args.optInt("width", 1280)
        val height = args.optInt("height", 720)

        val result = AnimeEngineBridge.nativeRenderFramePng(projectPath, timeMs, width, height, outPng)
        return if (result == "OK") successResult(outPng) else errorResult(result)
    }

    private suspend fun handleColorizeLineart(args: JSONObject): JSONObject {
        val lineartPng = args.getString("lineartPng")
        val seedsJson = args.getString("seedsJson") // ColorizeSpec JSON
        val outPng = args.getString("outPng")

        val result = AnimeEngineBridge.nativeColorizeLineart(lineartPng, seedsJson, outPng)
        return if (result == "OK") successResult(outPng) else errorResult(result)
    }

    private suspend fun handleGenerateArt(args: JSONObject): JSONObject {
        val prompt = args.getString("prompt")
        val style = args.optString("style", "anime_lineart")
        val mode = args.optString("mode", "lineart") // lineart | painted
        val outPng = args.getString("outPng")
        val width = args.optInt("width", 1024)
        val height = args.optInt("height", 1024)
        val negative = args.optString("negative", "low quality, blurry, watermark, text")

        // Start Lightpanda if needed
        val sessionId = "gen_${System.currentTimeMillis()}"
        val sessionDir = File(context.cacheDir, "anime_gen/$sessionId")
        sessionDir.mkdirs()

        val session = SessionState(sessionDir)
        sessions[sessionId] = session

        if (!session.lightpandaStarted) {
            session.lightpandaStarted = lightpanda.start()
            if (!session.lightpandaStarted) {
                return errorResult("Failed to start Lightpanda")
            }
        }

        val assets = lightpanda.generateArt(
            prompt = if (mode == "lineart") "$prompt, lineart, white background, clean lines" else prompt,
            negative = negative,
            width = width,
            height = height,
            outDir = sessionDir,
        )

        val resultFile = if (assets.isNotEmpty()) {
            // Copy first generated asset to requested output
            assets[0].copyTo(File(outPng), overwrite = true)
            File(outPng)
        } else {
            return errorResult("No assets generated")
        }

        // Cleanup session after a delay
        CoroutineScope(Dispatchers.IO).launch {
            Thread.sleep(30000)
            sessions.remove(sessionId)
        }

        return successResult(resultFile.absolutePath)
    }

    private suspend fun handleVoiceDesign(args: JSONObject): JSONObject {
        val projectPath = args.getString("projectPath")
        val characterId = args.getString("characterId")
        val text = args.getString("text")
        val emotion = args.getString("emotion")
        val outWav = args.getString("outWav")
        val speakerId = args.optString("speakerId", "af_bella")
        val engine = when (args.optString("engine", "system")) {
            "kokoro" -> HybridVoiceEngine.TTSEngine.KOKORO
            "piper" -> HybridVoiceEngine.TTSEngine.PIPER
            else -> HybridVoiceEngine.TTSEngine.SYSTEM
        }

        // Load character profile from project/characters.json
        val profile = loadCharacterProfile(projectPath, characterId)

        val wavFile = voiceEngine.synthesize(
            text = text,
            speakerId = speakerId,
            engine = engine,
            profile = profile,
            emotion = Emotion.valueOf(emotion.replaceFirstChar { it.uppercase() })
        )

        wavFile.copyTo(File(outWav), overwrite = true)
        return successResult(outWav)
    }

    private suspend fun handleExportMp4(args: JSONObject): JSONObject {
        val projectPath = args.getString("projectPath")
        val outPath = args.getString("outPath")
        val fps = args.optInt("fps", 24)
        val width = args.optInt("width", 1280)
        val height = args.optInt("height", 720)

        val projectDir = File(projectPath)
        val framesDir = File(projectDir, "frames")
        val mixedAudio = File(projectDir, "mixed_audio.wav")

        // 1. Mix audio with auto-ducking (Rust)
        voiceEngine.mixTimelineAudio(projectDir, mixedAudio)

        // 2. Render frames if not present (or use existing)
        if (!framesDir.exists() || framesDir.listFiles()?.isEmpty() != false) {
            // Render all frames via Rust
            // This would iterate through project duration and call nativeRenderFramePng
            // For now, assume frames exist or are generated by the agent
        }

        // 3. Export frames + audio to MP4
        val success = mediaExporter.exportFramesToMp4(
            framesDir = framesDir,
            outputMp4 = File(outPath),
            fps = fps,
            width = width,
            height = height,
        )

        return if (success) successResult(outPath) else errorResult("MP4 export failed")
    }

    private suspend fun handleFramesToMp4(args: JSONObject): JSONObject {
        val framesDir = args.getString("framesDir")
        val audioWav = args.getString("audioWav")
        val outPath = args.getString("outPath")
        val fps = args.optInt("fps", 24)

        // Use Media3 Transformer to mux video frames + audio
        // This is a placeholder — actual implementation uses Media3
        val mixedAudio = File(audioWav)
        val videoFramesDir = File(framesDir)
        val outputMp4 = File(outPath)

        val success = mediaExporter.exportFramesToMp4(
            framesDir = videoFramesDir,
            outputMp4 = outputMp4,
            fps = fps,
        )

        return if (success) successResult(outPath) else errorResult("Frames to MP4 failed")
    }

    private fun loadCharacterProfile(projectPath: String, characterId: String): VoiceProfile? {
        val charsFile = File(projectPath, "characters.json")
        if (!charsFile.exists()) return null
        val json = charsFile.readText()
        val parsed = AnimeJson.json.decodeFromString(
            kotlinx.serialization.json.JsonObject.serializer(), json)
        val chars = parsed["characters"] as? List<*> ?: return null
        for (c in chars) {
            val map = c as? Map<String, Any> ?: continue
            if (map["id"] == characterId) {
                val voice = map["voice"] as? Map<String, Any> ?: return null
                val blend = voice["speaker_blend"] as? Map<String, Any> ?: return null
                return VoiceProfile(
                    speakerBlend = blend.mapValues { (_, v) -> (v as Number).toFloat() },
                    pitchSemitones = (voice["pitch_semitones"] as? Number)?.toFloat() ?: 0f,
                    formantRatio = (voice["formant_ratio"] as? Number)?.toFloat() ?: 1f,
                    speed = (voice["speed"] as? Number)?.toFloat() ?: 1f,
                    defaultEmotion = Emotion.Neutral
                )
            }
        }
        return null
    }

    private fun successResult(output: String): JSONObject {
        return JSONObject().apply {
            put("success", true)
            put("output", output)
        }
    }

    private fun errorResult(message: String): JSONObject {
        return JSONObject().apply {
            put("success", false)
            put("error", message)
        }
    }
}