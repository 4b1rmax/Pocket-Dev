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

/** Keyless platforms a stock server auto-enables on a fresh install that are NOT in [BUILT_IN_FREE_PLATFORMS]. */
private val EXTRA_KEYLESS_PLATFORMS = setOf("classifierdev", "tanod", "keenable", "parallel")

internal const val FREE_LLM_ADMIN_EMAIL = "admin@pocket.dev"

/**
 * Declarative seed config (stock FreeLLMAPI `FREEAPI_CONFIG_JSON`): creates the
 * first dashboard account before the listener starts and stores the sentinel
 * key for each built-in free platform. No stock code is modified.
 */
internal fun freeLlmSeedConfigJson(email: String, password: String): String {
    val keys = JSONArray()
    for (platform in BUILT_IN_FREE_PLATFORMS) {
        keys.put(JSONObject().put("platform", platform).put("label", "Built-in · keyless (Pocket Dev)"))
    }
    return JSONObject()
        .put("admin", JSONObject().put("email", email).put("password", password))
        .put("keys", keys)
        .toString()
}

/**
 * Environment for the in-sandbox server process. The gateway binds
 * 127.0.0.1 only — it is never reachable from the LAN, and the stock
 * dashboard login still applies on top of that.
 */
internal fun freeLlmServerEnvironment(
    encryptionKeyHex: String,
    adminEmail: String,
    adminPassword: String,
): Map<String, String> = linkedMapOf(
    "HOST" to "127.0.0.1",
    "PORT" to FreeLlmServerManager.PORT.toString(),
    "NODE_ENV" to "production",
    "ENCRYPTION_KEY" to encryptionKeyHex,
    "FREEAPI_DB_PATH" to "/opt/freellmapi/freellmapi.db",
    "FREEAPI_CONFIG_JSON" to freeLlmSeedConfigJson(adminEmail, adminPassword),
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

    fun isServerInstalled(): Boolean = File(serverDir, "server.mjs").isFile

    /** True once the user enabled the gateway (dashboard toggle or FreeLLMAPI profile). */
    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun setEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()

    /** Stable 64-char hex encryption key for the server DB, generated once and vaulted. */
    fun encryptionKeyHex(): String {
        vault.get(VAULT_ENCRYPTION_KEY)?.takeIf { it.matches(HEX_64) }?.let { return it }
        val generated = ByteArray(32).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        vault.put(VAULT_ENCRYPTION_KEY, generated)
        return generated
    }

    /** Dashboard admin password, generated once and vaulted (shown in the dashboard screen). */
    fun adminPassword(): String {
        vault.get(VAULT_ADMIN_PASSWORD)?.takeIf { it.length >= 12 }?.let { return it }
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!@#%*+="
        val generated = buildString(20) {
            val random = SecureRandom()
            repeat(20) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
        vault.put(VAULT_ADMIN_PASSWORD, generated)
        return generated
    }

    fun serverEnvironment(): Map<String, String> = freeLlmServerEnvironment(
        encryptionKeyHex = encryptionKeyHex(),
        adminEmail = FREE_LLM_ADMIN_EMAIL,
        adminPassword = adminPassword(),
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

    /**
     * One-time cleanup after first boot: a stock fresh install auto-enables
     * every keyless platform in its catalog. Pocket Dev keeps exactly the
     * five built-in free providers, so other auto-added sentinel rows are
     * removed once (before the user has added anything of their own).
     */
    suspend fun pruneExtraKeylessOnce() = withContext(Dispatchers.IO) {
        if (prefs.getBoolean(KEY_PRUNED, false)) return@withContext
        runCatching {
            val token = login() ?: return@runCatching
            val keys = listKeys(token)
            for (row in keys) {
                val platform = row.optString("platform")
                val label = row.optString("label")
                if (platform in EXTRA_KEYLESS_PLATFORMS && label.isBlank()) {
                    deleteKey(token, row.optLong("id"))
                }
            }
        }
        prefs.edit().putBoolean(KEY_PRUNED, true).apply()
    }

    private fun login(): String? = runCatching {
        val body = JSONObject()
            .put("email", FREE_LLM_ADMIN_EMAIL)
            .put("password", adminPassword())
            .toString()
        val connection = (URL("http://127.0.0.1:$PORT/api/auth/login").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 10_000
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            doOutput = true
        }
        connection.outputStream.use { it.write(body.toByteArray()) }
        val text = (if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.readText().orEmpty()
        connection.disconnect()
        JSONObject(text).optString("token").takeIf(String::isNotBlank)
    }.getOrNull()

    private fun listKeys(token: String): List<JSONObject> {
        val connection = (URL("http://127.0.0.1:$PORT/api/keys").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("Authorization", "Bearer $token")
        }
        val text = connection.inputStream.bufferedReader().readText()
        connection.disconnect()
        val array = JSONObject(text).optJSONArray("keys") ?: JSONArray()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    private fun deleteKey(token: String, id: Long) {
        if (id <= 0L) return
        val connection = (URL("http://127.0.0.1:$PORT/api/keys/$id").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 10_000
            requestMethod = "DELETE"
            setRequestProperty("Authorization", "Bearer $token")
        }
        if (connection.responseCode in 200..299) connection.inputStream.read()
        connection.disconnect()
    }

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
        const val BUNDLE_VERSION = "2026.12.1"
        const val BUNDLE_FILE = "freellmapi-server-arm64-$BUNDLE_VERSION.tar.zst"

        // SHA-256 of freellmapi-server-arm64-$BUNDLE_VERSION.tar.zst as published
        // by .github/workflows/freellmapi-bundle.yml (17309164 bytes).
        const val BUNDLE_SHA256 = "012773794de3e6bf6655566545c1ae86de0949f59dbd977130ed33463de09f99"

        private const val PREFS = "freellmapi_server"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PRUNED = "extra_keyless_pruned_v1"
        private const val VAULT_ENCRYPTION_KEY = "freellmapi-server-enc"
        private const val VAULT_ADMIN_PASSWORD = "freellmapi-admin"
        private val HEX_64 = Regex("[0-9a-f]{64}")
    }
}
