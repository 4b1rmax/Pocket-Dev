package com.jarves.mh.runtime.anime

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.transformer.AssetLoader
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * AudioMixer — AndroidX Media3 Transformer for voiceover + BGM with auto-ducking.
 *
 * Features:
 * - Mix multiple audio tracks (dialogue, BGM, SFX)
 * - Automatic BGM ducking when dialogue is present (via Rust nativeMixTimelineAudio)
 * - Export to MP4 (video + audio) using Media3 Transformer
 * - Zero FFmpeg — uses MediaCodec / MediaMuxer under the hood
 */
class AudioMixer(private val context: Context) {
    private val TAG = "AudioMixer"

    data class AudioTrack(
        val uri: Uri,
        val startMs: Long,
        val durationMs: Long? = null,
        val volume: Float = 1.0f,
        val isBgm: Boolean = false,
        val fadeInMs: Long = 0,
        val fadeOutMs: Long = 0,
    )

    data class MixConfig(
        val outputFile: File,
        val videoFile: File? = null, // if null, audio-only export not yet supported in 1.4.1
        val outputMimeType: String = "video/mp4",
    )

    /**
     * Export video with audio tracks using Media3 Transformer.
     * For auto-ducking: use HybridVoiceEngine.mixTimelineAudio first to create
     * a pre-mixed audio file, then add it as a single track here.
     */
    suspend fun exportVideoWithAudio(
        videoFile: File,
        audioTracks: List<AudioTrack>,
        config: MixConfig,
    ): ExportResult = withContext(Dispatchers.IO) {
        val deferred = CompletableDeferred<ExportResult>()

        val videoItem = MediaItem.fromUri(videoFile.toUri().toString())

        // Build audio tracks for the edited media item
        val editedAudioTracks = audioTracks.map { track ->
            val item = MediaItem.fromUri(track.uri.toString())
            EditedMediaItem.Builder(item)
                .setStartPositionMs(track.startMs)
                .setDurationMs(track.durationMs ?: -1)
                .setVolume(track.volume)
                .build()
        }.toTypedArray()

        val editedVideo = EditedMediaItem.Builder(videoItem)
            .setAudioTracks(editedAudioTracks)
            .build()

        val assetLoader = AssetLoader.Builder(context).build()
        val transformer = Transformer.Builder(context)
            .setAssetLoader(assetLoader)
            .build()

        val outputPath = config.outputFile.absolutePath
        val exporter = androidx.media3.transformer.Exporter.Builder(context, transformer)
            .setSource(androidx.media3.transformer.EditedMediaItemSequence(editedVideo))
            .setOutputPath(outputPath)
            .setOutputMimeType(config.outputMimeType)
            .build()

        exporter.addListener(object : androidx.media3.transformer.Exporter.ExporterListener {
            override fun onExportCompleted(composition: ExportResult) {
                deferred.complete(composition)
            }
            override fun onExportCanceled(composition: ExportResult) {
                deferred.completeExceptionally(IllegalStateException("Export canceled"))
            }
            override fun onError(composition: ExportResult, error: Exception) {
                deferred.completeExceptionally(error)
            }
        }, context.mainExecutor)

        exporter.start()
        deferred.await()
    }
}