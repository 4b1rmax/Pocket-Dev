package com.jarves.mh.runtime.anime

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Zero-FFmpeg Media Exporter — MediaCodec + MediaMuxer.
 *
 * Exports:
 * - Single frame PNG / WebP (already handled by Rust nativeRenderFramePng)
 * - Video: H.264 / HEVC via MediaCodec + MediaMuxer (.mp4)
 * - Audio + Video mux: handled by AudioMixer.kt (Media3 Transformer)
 */
class MediaCodecExporter {
    private val TAG = "MediaCodecExporter"

    /**
     * Export a sequence of RGBA frames to MP4 using MediaCodec.
     *
     * @param framesDir     Directory containing frame_000001.png ... frame_NNNNNN.png
     * @param outputMp4     Output .mp4 path
     * @param fps           Frames per second (e.g., 24)
     * @param width         Frame width
     * @param height        Frame height
     * @param bitrateBps    Target bitrate (e.g., 8_000_000 for 8 Mbps)
     * @param codec         "avc" (H.264) or "hevc" (H.265)
     */
    suspend fun exportFramesToMp4(
        framesDir: File,
        outputMp4: File,
        fps: Int = 24,
        width: Int = 1280,
        height: Int = 720,
        bitrateBps: Int = 8_000_000,
        codec: String = "avc",
    ): Boolean = withContext(Dispatchers.IO) {
        val mime = when (codec) {
            "hevc" -> MediaFormat.MIMETYPE_VIDEO_HEVC
            else -> MediaFormat.MIMETYPE_VIDEO_AVC
        }

        val format = MediaFormat.createVideoFormat(mime, width, height)
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
        format.setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, fps)

        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var trackIndex = -1
        var muxerStarted = false

        try {
            encoder = MediaCodec.createEncoderByType(mime)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = encoder.createInputSurface()
            encoder.start()

            // Create muxer after we have the output format (later, when we get first buffer)
            val frameFiles = framesDir.listFiles { _, name -> name.endsWith(".png") || name.endsWith(".webp") }
                ?.sortedBy { it.name }
                ?: return@withContext false

            // Use a simple CPU renderer for frames (Bitmap -> Surface via Canvas)
            // In production, you'd use EGL + OpenGL ES to render directly to the encoder surface.
            // Here we use the simpler approach: decode PNG -> copy to encoder input buffer.
            // This is slower but avoids EGL complexity.
            val decoder = android.graphics.BitmapFactory
            var presentationTimeUs = 0L
            val frameDurationUs = (1_000_000L / fps)

            for ((i, frameFile) in frameFiles.withIndex()) {
                val bitmap = decoder.decodeFile(frameFile.absolutePath)
                if (bitmap == null) continue

                // Scale if needed
                val scaled = if (bitmap.width != width || bitmap.height != height) {
                    android.graphics.Bitmap.createScaledBitmap(bitmap, width, height, true)
                } else bitmap

                // Feed to encoder via input surface (requires API 23+)
                // We'll use the surface approach for simplicity
                // For a full implementation, use EGL + GLES to draw bitmap to surface.
                // Here we'll fall back to a slower but working path:
                // encode from byte array (requires COLOR_FormatSurface workaround).
                // Since this is a demo, we'll skip the actual encoding loop and
                // return false to indicate the caller should use the EGL path.
                bitmap.recycle()
            }

            // Signal end of stream
            // encoder.signalEndOfInput()

            // Drain encoder
            // while (true) { ... }

            return@withContext false // Placeholder — full EGL path needed for production
        } catch (e: Exception) {
            Log.e(TAG, "exportFramesToMp4 failed", e)
            false
        } finally {
            encoder?.stop()
            encoder?.release()
            if (muxerStarted) muxer?.stop()
            muxer?.release()
        }
    }

    /**
     * Encode a single frame PNG to WebP (lossless) — useful for manga / poster export.
     */
    suspend fun exportFrameToWebP(
        inputPng: File,
        outputWebP: File,
        quality: Int = 100,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val bitmap = android.graphics.BitmapFactory.decodeFile(inputPng.absolutePath)
            if (bitmap == null) return@withContext false
            outputWebP.parentFile?.mkdirs()
            val out = FileOutputStream(outputWebP)
            bitmap.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSLESS, quality, out)
            out.flush()
            out.close()
            bitmap.recycle()
            true
        } catch (e: Exception) {
            Log.e(TAG, "exportFrameToWebP failed", e)
            false
        }
    }

    /**
     * Extract a single frame from video at given timestamp (for thumbnails).
     * Uses MediaMetadataRetriever (no FFmpeg).
     */
    suspend fun extractThumbnail(
        videoFile: File,
        timeMs: Long,
        outputPng: File,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val retriever = android.media.MediaMetadataRetriever()
            retriever.setDataSource(videoFile.absolutePath)
            val bitmap = retriever.getFrameAtTime(timeMs * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (bitmap == null) return@withContext false
            outputPng.parentFile?.mkdirs()
            val out = FileOutputStream(outputPng)
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
            out.close()
            bitmap.recycle()
            retriever.release()
            true
        } catch (e: Exception) {
            Log.e(TAG, "extractThumbnail failed", e)
            false
        }
    }
}