package com.pocket.dev.runtime.anime

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Hybrid Voice Engine — Rust emotion DSP + on-demand neural TTS + procedural SFX.
 *
 * Layers:
 *  1. TTS backend (text -> raw WAV)
 *     - Android system TTS: always available, 0 MB extra (default)
 *     - Kokoro ONNX / Piper ONNX: optional on-demand models (higher quality)
 *  2. Rust voice DSP (nativeProcessVoice): pitch / formant / speed + emotion
 *     (crying, angry, whisper, flashback, mecha_radio)
 *  3. Speaker Vector Blending: 30+ voices as weighted mixes
 *  4. Procedural SFX (nativeGenerateSfx): footsteps, impact, magic, ambient, ui
 *  5. Timeline mixing (nativeMixTimelineAudio): dialogue + BGM auto-ducking
 */
class HybridVoiceEngine(private val context: Context) {
    private val TAG = "HybridVoiceEngine"
    private val ttsDir = File(context.filesDir, "tts")
    private val kokoroDir = File(ttsDir, "kokoro")
    private val piperDir = File(ttsDir, "piper")

    init {
        ttsDir.mkdirs()
        kokoroDir.mkdirs()
        piperDir.mkdirs()
        AnimeEngineBridge.load()
    }

    enum class TTSEngine { SYSTEM, KOKORO, PIPER }

    enum class SFXKind { FOOTSTEPS, IMPACT, MAGIC, AMBIENT, UI }

    // ──────────────────────────────────────────────────────────────────
    // Speaker Vector Blending (30+ voices)
    // ──────────────────────────────────────────────────────────────────

    /** Kokoro voice names (hexgrad/kokoro v0.1). */
    val kokoroVoices: List<String> = listOf(
        "af_bella", "af_nicole", "af_sarah", "af_sky", "af_heart",
        "am_adam", "am_michael", "am_echo",
        "bf_emma", "bf_isabella", "bf_alice",
        "bm_george", "bm_lewis", "bm_daniel",
        "jf_alpha", "jf_gongtsungen", "jm_kumo",
        "zf_xiaobei", "zm_yunjian",
    )

    /** Piper voice names (rhasspy/piper en_US + more). */
    val piperVoices: List<String> = listOf(
        "amy", "kate", "ryan", "david", "ljspeech", "joe",
        "lessac", "libritts", "hfc_female", "hfc_male",
    )

    /**
     * Blend one or more speakers into a single VoiceProfile.
     * Weights are normalized to sum to 1.0.
     */
    fun blendSpeakers(speakerWeights: Map<String, Float>): VoiceProfile {
        require(speakerWeights.isNotEmpty()) { "speakerWeights must not be empty" }
        require(speakerWeights.values.all { it > 0f }) { "weights must be positive" }
        val total = speakerWeights.values.sum()
        return VoiceProfile(
            speakerBlend = speakerWeights.mapValues { (_, v) -> v / total },
        )
    }

    // ──────────────────────────────────────────────────────────────────
    // TTS + Emotion pipeline
    // ──────────────────────────────────────────────────────────────────

    /**
     * Synthesize text to speech, then apply character profile + emotion DSP.
     *
     * @param text         What to say.
     * @param speakerId    Voice id for the chosen engine.
     * @param engine       TTS backend (SYSTEM works everywhere with no download).
     * @param profile      Character voice profile (blending, pitch, formant, speed).
     * @param emotion      Emotion preset applied by Rust DSP.
     * @return Final WAV file (caller owns cleanup).
     */
    suspend fun synthesize(
        text: String,
        speakerId: String,
        engine: TTSEngine = TTSEngine.SYSTEM,
        profile: VoiceProfile? = null,
        emotion: Emotion = Emotion.Neutral,
    ): File {
        require(text.isNotBlank()) { "text must not be blank" }
        val raw = when (engine) {
            TTSEngine.SYSTEM -> systemTtsToWav(text, speakerId, File(context.cacheDir, "tts_raw_${System.currentTimeMillis()}.wav"))
            TTSEngine.KOKORO -> throw UnsupportedOperationException(
                "Kokoro ONNX backend is not bundled yet. Install the model in ${kokoroDir.path} and wire its runner, or use TTSEngine.SYSTEM."
            )
            TTSEngine.PIPER -> throw UnsupportedOperationException(
                "Piper ONNX backend is not bundled yet. Install the model in ${piperDir.path} and wire its runner, or use TTSEngine.SYSTEM."
            )
        }
        val effectiveProfile = profile ?: VoiceProfile()
        return applyVoiceDsp(raw, effectiveProfile, emotion)
    }

    /** Render text with the Android system TTS engine into a WAV file. */
    private suspend fun systemTtsToWav(text: String, speakerId: String, outFile: File): File =
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { cont ->
                var tts: TextToSpeech? = null
                var resumed = false
                fun finish(file: File?, error: String?) {
                    if (resumed) return
                    resumed = true
                    tts?.shutdown()
                    if (file != null) cont.resume(file) else cont.cancel(
                        IllegalStateException(error ?: "System TTS failed")
                    )
                }
                tts = TextToSpeech(context) { status ->
                    val engine = tts
                    if (status != TextToSpeech.SUCCESS || engine == null) {
                        finish(null, "System TTS engine unavailable (status=$status)")
                        return@TextToSpeech
                    }
                    engine.language = Locale.getDefault()
                    engine.setSpeechRate(1.0f)
                    val utteranceId = "hybrid_${System.currentTimeMillis()}"
                    engine.setOnUtteranceProgressListener(
                        object : android.speech.tts.UtteranceProgressListener() {
                            override fun onStart(id: String?) {}
                            override fun onDone(id: String?) {
                                if (outFile.exists() && outFile.length() > 44) finish(outFile, null)
                                else finish(null, "System TTS produced an empty file")
                            }
                            @Deprecated("Deprecated in Java")
                            override fun onError(id: String?) = finish(null, "System TTS error")
                        }
                    )
                    val result = engine.synthesizeToFile(text, null, outFile, utteranceId)
                    if (result != TextToSpeech.SUCCESS) {
                        finish(null, "System TTS synthesizeToFile failed (code=$result)")
                    }
                }
            }
        }

    /**
     * Apply character profile (pitch / formant / speed) and emotion DSP via
     * the Rust engine. Deletes the raw file on success.
     */
    suspend fun applyVoiceDsp(
        rawWav: File,
        profile: VoiceProfile,
        emotion: Emotion,
    ): File = withContext(Dispatchers.IO) {
        val outFile = File(context.cacheDir, "tts_dsp_${System.currentTimeMillis()}.wav")
        val profileJson = AnimeJson.json.encodeToString(VoiceProfile.serializer(), profile)
        val result = AnimeEngineBridge.nativeProcessVoice(
            rawWav.absolutePath,
            outFile.absolutePath,
            profileJson,
            emotion.name.lowercase(Locale.US),
        )
        if (!result.startsWith("OK")) {
            throw RuntimeException("Voice DSP failed: $result")
        }
        if (rawWav != outFile) rawWav.delete()
        outFile
    }

    // ──────────────────────────────────────────────────────────────────
    // Procedural SFX
    // ──────────────────────────────────────────────────────────────────

    suspend fun generateSfx(
        kind: SFXKind,
        params: Map<String, Any?> = emptyMap(),
        durationMs: Long = 1000,
        sampleRate: Int = 24000,
    ): File = withContext(Dispatchers.IO) {
        val outFile = File(context.cacheDir, "sfx_${kind.name.lowercase(Locale.US)}_${System.currentTimeMillis()}.wav")
        val paramsJson = AnimeJson.json.encodeToString(
            kotlinx.serialization.json.JsonObject.serializer(),
            kotlinx.serialization.json.JsonObject(
                params.mapValues { (_, v) ->
                    when (v) {
                        is Number -> kotlinx.serialization.json.JsonPrimitive(v)
                        is Boolean -> kotlinx.serialization.json.JsonPrimitive(v)
                        else -> kotlinx.serialization.json.JsonPrimitive(v.toString())
                    }
                }
            )
        )
        val result = AnimeEngineBridge.nativeGenerateSfx(
            kind.name.lowercase(Locale.US),
            paramsJson,
            sampleRate,
            durationMs,
            outFile.absolutePath,
        )
        if (!result.startsWith("OK")) throw RuntimeException("SFX generation failed: $result")
        outFile
    }

    // ──────────────────────────────────────────────────────────────────
    // Timeline audio mixing (BGM auto-ducking)
    // ──────────────────────────────────────────────────────────────────

    suspend fun mixTimelineAudio(projectDir: File, outputWav: File): File = withContext(Dispatchers.IO) {
        val result = AnimeEngineBridge.nativeMixTimelineAudio(projectDir.absolutePath, outputWav.absolutePath)
        if (!result.startsWith("OK")) throw RuntimeException("Timeline mix failed: $result")
        outputWav
    }

    // ──────────────────────────────────────────────────────────────────
    // Optional model download (Kokoro / Piper) — used only if the backend
    // is wired. Kept tiny and dependency-free.
    // ──────────────────────────────────────────────────────────────────

    suspend fun downloadModel(url: String, dest: File): Boolean = withContext(Dispatchers.IO) {
        try {
            val connection = URL(url).openConnection()
            connection.connectTimeout = 30_000
            connection.readTimeout = 120_000
            connection.getInputStream().use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            Log.i(TAG, "Downloaded ${dest.name} (${dest.length()} bytes)")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Download failed: $url", e)
            dest.delete()
            false
        }
    }
}