package com.jarves.mh.runtime.anime

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Data models matching rust-anime-engine/src/schema.rs
 * Used for JNI communication with libanime_engine.so
 */

@Serializable
data class ColorSeed(
    val x: Int,
    val y: Int,
    val hex: String,
    val shadowHex: String? = null,
    val kind: RegionKind = RegionKind.Cloth
)

@Serializable
enum class RegionKind {
    Skin, Hair, Cloth, Eye, Metal, Background
}

@Serializable
data class ColorizeSpec(
    val lightAngleDeg: Float = -45.0f,
    val gapClosePx: Int = 1,
    val lineThreshold: Int = 90,
    val underfillPx: Int = 1,
    val addHairHighlight: Boolean = true,
    val blushHex: String? = "#f472b6",
    val preservePaperAlpha: Boolean = false,
    val seeds: List<ColorSeed> = emptyList()
)

@Serializable
data class LineartRegionInfo(
    val id: Int,
    val areaPx: Int,
    val seedX: Int,
    val seedY: Int,
    val bbox: IntArray, // [minX, minY, maxX, maxY]
    val touchesTopOrSideBorder: Boolean
)

@Serializable
data class LineartAnalysis(
    val width: Int,
    val height: Int,
    val regions: List<LineartRegionInfo>
)

@Serializable
enum class Emotion {
    Neutral, Happy, Angry, Crying, Whisper, Flashback, MechaRadio
}

@Serializable
data class VoiceProfile(
    val speakerBlend: Map<String, Float> = emptyMap(), // e.g. {"af_bella": 0.6, "am_adam": 0.4}
    val pitchSemitones: Float = 0.0f,
    val formantRatio: Float = 1.0f,
    val speed: Float = 1.0f,
    val defaultEmotion: Emotion = Emotion.Neutral
)

@Serializable
enum class BlendMode {
    Normal, Multiply, Screen, Add, Overlay
}

@Serializable
enum class LayerKind {
    Svg, Image, Character
}

@Serializable
enum class Easing {
    Linear, EaseIn, EaseOut, EaseInOut, Step
}

@Serializable
data class Keyframe(
    val timeMs: Long,
    val x: Float? = null,
    val y: Float? = null,
    val scaleX: Float? = null,
    val scaleY: Float? = null,
    val rotationDeg: Float? = null,
    val opacity: Float? = null,
    val easing: Easing = Easing.Linear
)

@Serializable
data class Layer(
    val id: String,
    val kind: LayerKind,
    val source: String, // Path to .svg/.png/.webp or character ID
    val zIndex: Int = 0,
    val x: Float = 0f,
    val y: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val blendMode: BlendMode = BlendMode.Normal,
    val tintHex: String? = null,
    val keyframes: List<Keyframe> = emptyList(),
    val subtleBodyMotion: Boolean = true,
    val autoBlink: Boolean = true,
    val hairSway: Boolean = true
)

@Serializable
enum class ParticleKind {
    None, Sakura, Rain, Embers, Dust
}

@Serializable
enum class ColorGrade {
    None, NightMoon, GoldenSunset, SakuraSpring, DramaticRain, CyberNeon
}

@Serializable
enum class TransitionKind {
    None, Crossfade, DipToBlack, ZoomThrough, SlideLeft, SlideRight
}

@Serializable
data class SceneFx(
    val bloomStrength: Float = 0f,
    val vignette: Float = 0f,
    val colorGrade: ColorGrade = ColorGrade.None,
    val particles: ParticleKind = ParticleKind.None,
    val particleCount: Int = 0,
    val rimLightHex: String? = null,
    val rimLightStrength: Float = 0f,
    val cameraShake: Float = 0f,
    val transitionIn: TransitionKind = TransitionKind.None,
    val transitionMs: Long = 0,
    val letterboxPct: Float = 0f,
    val timeScale: Float = 1f
)

@Serializable
data class AudioCue(
    val id: String,
    val characterId: String? = null,
    val wavPath: String,
    val startMs: Long,
    val durationMs: Long? = null,
    val volume: Float = 1f,
    val emotion: Emotion = Emotion.Neutral,
    val isBgm: Boolean = false,
    val fadeInMs: Long = 0,
    val fadeOutMs: Long = 0
)

@Serializable
data class Scene(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val backgroundHex: String = "#0F172A",
    val layers: List<Layer> = emptyList(),
    val audio: List<AudioCue> = emptyList(),
    val fx: SceneFx = SceneFx()
)

@Serializable
data class ProjectFile(
    val title: String,
    val fps: Int = 24,
    val width: Int = 1280,
    val height: Int = 720,
    val durationMs: Long,
    val scenes: List<Scene> = emptyList()
)

@Serializable
data class CharacterRig(
    val portrait: String? = null,
    val bodySvg: String = "",
    val headSvg: String = "",
    val backHair: String? = null,
    val frontHair: String? = null,
    val eyebrows: String? = null,
    val eyesOpenSvg: String? = null,
    val eyesClosedSvg: String? = null,
    val mouthClosedSvg: String? = null,
    val mouthSmallSvg: String? = null,
    val mouthOpenSvg: String? = null,
    val mouthWideSvg: String? = null,
    val leftArmSvg: String? = null,
    val rightArmSvg: String? = null,
    val mouthPatchBgHex: String? = null,
    val headOffset: FloatArray = floatArrayOf(0f, 0f),
    val backHairOffset: FloatArray = floatArrayOf(0f, 0f),
    val frontHairOffset: FloatArray = floatArrayOf(0f, 0f),
    val eyebrowsOffset: FloatArray = floatArrayOf(0f, 0f),
    val leftArmOffset: FloatArray = floatArrayOf(0f, 0f),
    val rightArmOffset: FloatArray = floatArrayOf(0f, 0f),
    val mouthOffset: FloatArray = floatArrayOf(0f, 0f),
    val eyesOffset: FloatArray = floatArrayOf(0f, 0f)
)

@Serializable
data class CharacterDef(
    val id: String,
    val name: String,
    val rig: CharacterRig,
    val voice: VoiceProfile = VoiceProfile()
)

@Serializable
data class CharactersFile(
    val characters: List<CharacterDef> = emptyList()
)

// JSON helper object
object AnimeJson {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun <T> toJson(value: T): String = json.encodeToString(value)
    fun <T> fromJson(jsonString: String, type: kotlinx.serialization.KSerializer<T>): T =
        json.decodeFromString(type, jsonString)
}