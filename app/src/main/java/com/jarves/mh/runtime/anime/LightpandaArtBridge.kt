package com.jarves.mh.runtime.anime

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * Lightpanda Art Bridge — CDP automation to fetch AI-generated art assets.
 *
 * Flow:
 * 1. Start `lightpanda serve --port 9222` inside the Ubuntu sandbox (proot)
 * 2. Connect via CDP (Chrome DevTools Protocol) to `localhost:9222`
 * 3. Navigate to free/local web AI art endpoints, generate lineart / painted backgrounds
 * 4. Download resulting PNG/WebP assets into `project/assets/`
 *
 * Zero Headless Chrome, zero FFmpeg. Lightpanda binary ~25.6 MB (Zig + V8, no renderer).
 */
class LightpandaArtBridge(
    private val context: Context,
    private val prootPath: String,
    private val rootfsPath: String,
) {
    private val TAG = "LightpandaArtBridge"
    private val lightpandaBin = File(rootfsPath, "usr/local/bin/lightpanda")
    private val cdpPort = 9222
    private var process: Process? = null

    companion object {
        /** Free / local AI art endpoints (no API key required). */
        val DEFAULT_ENDPOINTS = listOf(
            "https://api.openwebui.com/v1/images/generations", // example; replace with actual
            "http://10.0.2.2:7860/sdapi/v1/txt2img", // local Stable Diffusion WebUI
            "http://10.0.2.2:8188/prompt", // local ComfyUI
        )
    }

    /** Start Lightpanda in the sandbox (background). */
    suspend fun start(): Boolean = withContext(Dispatchers.IO) {
        if (process != null) return@withContext true
        if (!lightpandaBin.exists()) {
            Log.w(TAG, "Lightpanda binary not found at ${lightpandaBin.absolutePath}")
            return@withContext false
        }
        try {
            val pb = ProcessBuilder(
                prootPath,
                "-r", rootfsPath,
                "-b", "/dev:/dev",
                "-b", "/proc:/proc",
                "-b", "/sys:/sys",
                "-b", "/data:/data",
                "-w", "/root",
                lightpandaBin.absolutePath,
                "serve", "--port", cdpPort.toString()
            )
            pb.redirectErrorStream(true)
            process = pb.start()
            Log.i(TAG, "Lightpanda started on port $cdpPort (PID=${process.pid})")
            Thread.sleep(1500) // give it a moment to bind
            isHealthy()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start Lightpanda", e)
            false
        }
    }

    /** Stop Lightpanda process. */
    fun stop() {
        process?.destroy()
        process = null
        Log.i(TAG, "Lightpanda stopped")
    }

    /** Check if Lightpanda CDP endpoint is reachable. */
    suspend fun isHealthy(): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("http://127.0.0.1:$cdpPort/json/version")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            conn.requestMethod = "GET"
            val code = conn.responseCode
            conn.disconnect()
            code == 200
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Generate anime lineart / painted background via a web AI endpoint.
     *
     * @param prompt       Text prompt ("anime girl, solo, white background, lineart")
     * @param negative     Negative prompt
     * @param width        Output width (e.g., 1024)
     * @param height       Output height (e.g., 1024)
     * @param steps        Diffusion steps
     * @param cfgScale     CFG scale
     * @param outDir       Destination directory (project/assets/)
     * @param endpointIdx  Which endpoint to try (0 = first in DEFAULT_ENDPOINTS)
     * @return List of downloaded asset files
     */
    suspend fun generateArt(
        prompt: String,
        negative: String = "low quality, blurry, watermark, text, signature, ugly, deformed",
        width: Int = 1024,
        height: Int = 1024,
        steps: Int = 20,
        cfgScale: Float = 7.0f,
        outDir: File,
        endpointIdx: Int = 0,
    ): List<File> = withContext(Dispatchers.IO) {
        val endpoint = if (endpointIdx < DEFAULT_ENDPOINTS.size) DEFAULT_ENDPOINTS[endpointIdx]
        else DEFAULT_ENDPOINTS[0]
        val assets = mutableListOf<File>()
        outDir.mkdirs()

        // Build JSON payload (SD WebUI / ComfyUI compatible subset)
        val payload = Json { ignoreUnknownKeys = true }.encodeToString(
            kotlinx.serialization.json.JsonObject(
                mapOf(
                    "prompt" to kotlinx.serialization.json.JsonPrimitive(prompt),
                    "negative_prompt" to kotlinx.serialization.json.JsonPrimitive(negative),
                    "width" to kotlinx.serialization.json.JsonPrimitive(width),
                    "height" to kotlinx.serialization.json.JsonPrimitive(height),
                    "steps" to kotlinx.serialization.json.JsonPrimitive(steps),
                    "cfg_scale" to kotlinx.serialization.json.JsonPrimitive(cfgScale),
                    "sampler_name" to kotlinx.serialization.json.JsonPrimitive("DPM++ 2M Karras"),
                    "batch_size" to kotlinx.serialization.json.JsonPrimitive(1),
                    "save_images" to kotlinx.serialization.json.JsonPrimitive(true),
                )
            )
        )

        try {
            val url = URL(endpoint)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.connectTimeout = 10_000
            conn.readTimeout = 180_000 // generation can take a while
            conn.outputStream.use { it.write(payload.toByteArray()) }

            val code = conn.responseCode
            if (code != 200) {
                val err = conn.errorStream?.bufferedReader()?.readText() ?: "HTTP $code"
                Log.e(TAG, "Art generation failed ($code): $err")
                return@withContext assets
            }

            val response = conn.inputStream.bufferedReader().readText()
            Log.d(TAG, "Generation response length: ${response.length}")

            // Parse for image URLs or base64 data (endpoint-specific)
            val parsed = Json { ignoreUnknownKeys = true }.decodeFromString<Map<String, Any>>(response)
            val images = parsed["images"] as? List<*> ?: parsed["output"] as? List<*> ?: emptyList()

            for ((i, img) in images.withIndex()) {
                val imgMap = img as? Map<String, Any> ?: continue
                val dataUrl = imgMap["url"] as? String ?: imgMap["base64"] as? String ?: imgMap["b64"] as? String ?: continue
                val file = saveImage(dataUrl, outDir, "art_${System.currentTimeMillis()}_$i.png")
                assets.add(file)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Art generation error", e)
        }
        assets
    }

    /**
     * Save base64 or URL image to file.
     */
    private fun saveImage(dataUrl: String, dir: File, name: String): File {
        val file = File(dir, name)
        if (dataUrl.startsWith("http")) {
            // Download from URL
            URL(dataUrl).openStream().use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        } else if (dataUrl.startsWith("data:")) {
            // data:image/png;base64,...
            val base64 = dataUrl.substringAfter(",")
            val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            file.outputStream().use { it.write(bytes) }
        } else {
            // Assume pure base64
            val bytes = android.util.Base64.decode(dataUrl, android.util.Base64.DEFAULT)
            file.outputStream().use { it.write(bytes) }
        }
        Log.i(TAG, "Saved asset: ${file.absolutePath} (${file.length()} bytes)")
        return file
    }
}