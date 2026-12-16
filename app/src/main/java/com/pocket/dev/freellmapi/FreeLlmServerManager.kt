package com.pocket.dev.freellmapi

import android.content.Context
import com.pocket.dev.BuildConfig
import com.pocket.dev.data.ApiKeyVault
import com.pocket.dev.runtime.RuntimeInstaller
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The five keyless free providers Pocket Dev seeds into its bundled
 * FreeLLMAPI install. All work without any API key or payment:
 * Kilo/OVH/AI Horde serve chat; HAL-X and AI SENSE are decision-only
 * endpoints (they never appear as chat models, which is correct).
 * Every other provider key is added by the user in the dashboard.
 */
internal val BUILT_IN_FREE_PLATFORMS = listOf("kilo", "ovh", "aihorde", "halx", "aisense")

/** Keyless platforms stock FreeLLMAPI would auto-enable; kept off so only the five built-ins run. */
private val DISABLED_KEYLESS_PLATFORMS = listOf("classifierdev", "tanod", "keenable", "parallel", "hfspaces")

/**
 * Declarative seed config (stock FreeLLMAPI `FREEAPI_CONFIG_JSON`): stores
 * the sentinel key for each built-in free platform. No dashboard account is
 * seeded — the user creates their own login on the stock first-run setup
 * screen, so Pocket Dev never chooses or stores their credentials.
 */
internal fun freeLlmSeedConfigJson(): String {
    val keys = JSONArray()
    for (platform in BUILT_IN_FREE_PLATFORMS) {
        keys.put(
            JSONObject()
                .put("platform", platform)
                .put("label", "Built-in · keyless (Pocket Dev)")
                .put("enabled", true),
        )
    }
    for (platform in DISABLED_KEYLESS_PLATFORMS) {
        keys.put(
            JSONObject()
                .put("platform", platform)
                .put("label", "Disabled")
                .put("enabled", false),
        )
    }
    return JSONObject()
        .put("keys", keys)
        .toString()
}

/**
 * Environment for the in-sandbox server process. The gateway binds
 * 127.0.0.1 only — it is never reachable from the LAN, and the stock
 * dashboard at `/` keeps its own login flow for the user's account.
 */
internal fun freeLlmServerEnvironment(encryptionKeyHex: String): Map<String, String> = linkedMapOf(
    "HOST" to "127.0.0.1",
    "PORT" to FreeLlmServerManager.PORT.toString(),
    "NODE_ENV" to "production",
    "ENCRYPTION_KEY" to encryptionKeyHex,
    "FREEAPI_DB_PATH" to "/opt/freellmapi/freellmapi.db",
    "CLIENT_DIST" to "/opt/freellmapi/client",
    "FREEAPI_CONFIG_JSON" to freeLlmSeedConfigJson(),
)

/**
 * Downloads, installs and supervises the stock FreeLLMAPI server inside the
 * Pocket Dev Ubuntu sandbox (proot). The server bundle is fetched on demand
 * from the app's runtime release — never bundled into the APK — so installs
 * that don't use FreeLLMAPI pay nothing for it.
 */
class FreeLlmServerManager(private val context: Context) {

    private val vault = ApiKeyVault(context)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val installer = RuntimeInstaller(context)

    private val rootfs: File get() = File(context.filesDir, "runtime/ubuntu")
    private val serverDir: File get() = File(rootfs, "opt/freellmapi")

    fun isServerInstalled(): Boolean =
        File(serverDir, "server.mjs").isFile &&
            runCatching {
                File(serverDir, ".pocket-freellmapi-version").readText().trim()
            }.getOrNull() == BUNDLE_VERSION

    /** True unless the user explicitly stopped the gateway (auto-starts after setup). */
    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    fun setEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()

    /** Stable 64-char hex encryption key for the server DB, generated once and vaulted. */
    fun encryptionKeyHex(): String {
        vault.get(VAULT_ENCRYPTION_KEY)?.takeIf { it.matches(HEX_64) }?.let { return it }
        val generated = ByteArray(32).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        vault.put(VAULT_ENCRYPTION_KEY, generated)
        return generated
    }

    fun serverEnvironment(): Map<String, String> = freeLlmServerEnvironment(
        encryptionKeyHex = encryptionKeyHex(),
    )

    /**
     * Downloads and extracts the server bundle into the sandbox. No-op when
     * already installed. [onProgress] reports (downloadedBytes, totalBytes).
     */
    suspend fun ensureInstalled(
        onProgress: suspend (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): Boolean = withContext(Dispatchers.IO) {
        if (isServerInstalled()) return@withContext true
        val downloadsDir = File(context.cacheDir, "freellmapi-download").apply { mkdirs() }
        val archive = File(downloadsDir, BUNDLE_FILE)
        val partial = File(downloadsDir, "$BUNDLE_FILE.part")
        val url = "${BuildConfig.RUNTIME_RELEASE_BASE_URL}/$BUNDLE_FILE"
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 120_000
            instanceFollowRedirects = true
        }
        try {
            check(connection.responseCode in 200..299) { "FreeLLMAPI bundle download failed (HTTP ${connection.responseCode})" }
            val total = connection.contentLengthLong.coerceAtLeast(0L)
            connection.inputStream.use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var copied = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        copied += count
                        onProgress(copied, total)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        if (BUNDLE_SHA256.isNotBlank()) {
            require(sha256Hex(partial).equals(BUNDLE_SHA256, ignoreCase = true)) {
                "FreeLLMAPI bundle checksum mismatch"
            }
        }
        if (archive.exists()) archive.delete()
        check(partial.renameTo(archive)) { "Could not stage the FreeLLMAPI bundle" }

        val staging = File(rootfs, "opt/freellmapi.installing")
        staging.deleteRecursively()
        staging.mkdirs()
        ZstdCompressorInputStream(BufferedInputStream(archive.inputStream())).use { stream ->
            installer.extractTarEntries(stream, staging)
        }
        check(File(staging, "server.mjs").isFile) { "FreeLLMAPI bundle is missing server.mjs" }
        serverDir.deleteRecursively()
        check(staging.renameTo(serverDir)) { "Could not activate the FreeLLMAPI server" }
        File(serverDir, ".pocket-freellmapi-version").writeText(BUNDLE_VERSION)
        archive.delete()
        true
    }

    /** Polls the unauthenticated status endpoint until the gateway answers (or [attempts] run out). */
    suspend fun awaitHealthy(attempts: Int = 60): Boolean = withContext(Dispatchers.IO) {
        repeat(attempts) {
            if (healthCheck()) return@withContext true
            delay(1_000)
        }
        false
    }

    fun healthCheck(): Boolean = runCatching {
        val connection = (URL("http://127.0.0.1:$PORT/api/auth/status").openConnection() as HttpURLConnection).apply {
            connectTimeout = 3_000
            readTimeout = 3_000
            requestMethod = "GET"
        }
        try {
            connection.responseCode in 200..299
        } finally {
            connection.disconnect()
        }
    }.getOrDefault(false)

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PORT = 3001
        const val HOST_URL = "http://127.0.0.1:3001"
        const val BUNDLE_VERSION = "2026.12.2"
        const val BUNDLE_FILE = "freellmapi-server-arm64-$BUNDLE_VERSION.tar.zst"

        // SHA-256 of freellmapi-server-arm64-$BUNDLE_VERSION.tar.zst as published
        // by .github/workflows/freellmapi-bundle.yml (19492436 bytes).
        const val BUNDLE_SHA256 = "f262719151ef7267f4e7eeaf05d4909281ef56213cc1c4fa60de041cd62c7bc4"

        private const val PREFS = "freellmapi_server"
        private const val KEY_ENABLED = "enabled"
        private const val VAULT_ENCRYPTION_KEY = "freellmapi-server-enc"
        private val HEX_64 = Regex("[0-9a-f]{64}")
    }
}
