package com.pocket.dev.runtime

import android.content.Context
import com.pocket.dev.R
import com.pocket.dev.model.AgentAdapter
import com.pocket.dev.model.AgentDefinition
import com.pocket.dev.model.AgentInstallKind
import com.pocket.dev.model.DevStack
import com.pocket.dev.ui.AppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Installs catalog agents into the Linux sandbox on demand.
 *
 * Only entries whose adapter is not built in are handled here: `claude` and `antigravity` keep
 * their dedicated overlays in [RuntimeInstaller]. Nothing ships inside the APK, and removing an
 * agent deletes the downloaded payload together with its marker.
 */
class AgentInstaller(
    private val context: Context,
    private val runtime: RuntimeInstaller,
) {
    private val agentsDir = File(context.filesDir, "agents")
    private val mutex = Mutex()

    /** Versions of catalog agents that are fully installed, keyed by catalog id. */
    fun installedVersions(definitions: List<AgentDefinition>): Map<String, String> =
        definitions.mapNotNull { definition ->
            readVersion(definition)?.let { version -> definition.id to version }
        }.toMap()

    fun isInstalled(definition: AgentDefinition): Boolean = readVersion(definition) != null

    /** Installs one catalog entry and returns the version reported by its binary. */
    suspend fun install(
        definition: AgentDefinition,
        onProgress: suspend (RuntimeInstallProgress) -> Unit,
    ): String = mutex.withLock {
        require(runtime.isInstalled()) { str(R.string.ai_agent_install_runtime_required) }
        require(definition.kind != AgentInstallKind.INSTALLER) {
            str(R.string.ai_agent_install_kind_unsupported, definition.name)
        }
        if (definition.kind == AgentInstallKind.NPM || definition.kind == AgentInstallKind.PIP) {
            require(definition.packageName.isNotBlank()) {
                str(R.string.ai_agent_install_failed, definition.name)
            }
        }
        if (definition.kind == AgentInstallKind.PIP) {
            require(runtime.isStackInstalled(DevStack.PYTHON)) {
                str(R.string.ai_agent_install_python_required)
            }
        }
        onProgress(RuntimeInstallProgress(str(R.string.ai_agent_install_preparing, definition.name), 0.03f))
        when (definition.kind) {
            AgentInstallKind.NPM -> installFromPackage(definition, npm = true, onProgress)
            AgentInstallKind.PIP -> installFromPackage(definition, npm = false, onProgress)
            AgentInstallKind.TARBALL -> installFromTarball(definition, onProgress)
            AgentInstallKind.INSTALLER -> error(str(R.string.ai_agent_install_kind_unsupported, definition.name))
        }
        onProgress(RuntimeInstallProgress(str(R.string.ai_agent_install_verifying, definition.name), 0.94f, indeterminate = true))
        val version = probeVersion(definition)
        require(binaryFile(definition) != null) {
            str(R.string.ai_agent_install_binary_missing, definition.name)
        }
        val clean = cleanAgentVersion(version)
        markerDir(definition).mkdirs()
        versionMarker(definition).writeText(version)
        clean?.let { cleanVersionMarker(definition).writeText(it) }
        onProgress(RuntimeInstallProgress(str(R.string.ai_agent_install_ready, definition.name, version), 1f))
        version
    }

    /**
     * Checks installed catalog agents against their own vendor release feed and returns the
     * entries whose vendor publishes a newer version than the sandbox has.
     */
    internal suspend fun checkUpdates(
        definitions: List<AgentDefinition>,
        fetcher: AgentReleaseFetcher = HttpAgentReleaseFetcher,
    ): Map<String, AgentUpdateInfo> = withContext(Dispatchers.IO) {
        definitions.mapNotNull { definition ->
            val installed = cleanInstalledVersion(definition) ?: return@mapNotNull null
            if (!definition.canUpdateFromFeed()) return@mapNotNull null
            val release = runCatching { AgentReleaseResolver.resolve(definition, fetcher) }.getOrNull()
                ?: return@mapNotNull null
            release.version
                .takeIf { isVersionNewer(it, installed) }
                ?.let { definition.id to AgentUpdateInfo(installed, it) }
        }.toMap()
    }

    /**
     * Updates an installed catalog agent from its vendor feed: registry installs ask for the
     * latest package, tarball installs download the asset of the tag the resolver just verified.
     */
    internal suspend fun update(
        definition: AgentDefinition,
        fetcher: AgentReleaseFetcher = HttpAgentReleaseFetcher,
        onProgress: suspend (RuntimeInstallProgress) -> Unit,
    ): String = mutex.withLock {
        require(runtime.isInstalled()) { str(R.string.ai_agent_install_runtime_required) }
        val release = AgentReleaseResolver.resolve(definition, fetcher)
            ?: error(str(R.string.ai_agent_update_check_failed, definition.name))
        when (definition.kind) {
            AgentInstallKind.NPM ->
                installFromPackage(definition.copy(packageName = "${definition.packageName}@${release.version}"), npm = true, onProgress)
            AgentInstallKind.PIP ->
                installFromPackage(definition.copy(packageName = "${definition.packageName}==${release.version}"), npm = false, onProgress)
            AgentInstallKind.TARBALL -> installFromTarball(definition.copy(url = release.downloadUrl), onProgress)
            AgentInstallKind.INSTALLER -> error(str(R.string.ai_agent_install_kind_unsupported, definition.name))
        }
        onProgress(RuntimeInstallProgress(str(R.string.ai_agent_install_verifying, definition.name), 0.94f, indeterminate = true))
        val version = probeVersion(definition)
        require(binaryFile(definition) != null) {
            str(R.string.ai_agent_install_binary_missing, definition.name)
        }
        val clean = cleanAgentVersion(version)
        markerDir(definition).mkdirs()
        versionMarker(definition).writeText(version)
        clean?.let { cleanVersionMarker(definition).writeText(it) }
        onProgress(RuntimeInstallProgress(str(R.string.ai_agent_install_ready, definition.name, version), 1f))
        version
    }

    /** Removes a catalog agent and everything it downloaded. */
    suspend fun uninstall(definition: AgentDefinition) = mutex.withLock {
        when (definition.kind) {
            AgentInstallKind.NPM -> if (definition.packageName.isNotBlank()) runCatching {
                removePackage("npm uninstall -g ${definition.packageName}", definition)
            }
            AgentInstallKind.PIP -> if (definition.packageName.isNotBlank()) runCatching {
                removePackage("pip3 uninstall -y ${definition.packageName}", definition)
            }
            AgentInstallKind.TARBALL, AgentInstallKind.INSTALLER -> Unit
        }
        removeSymlink(definition)
        withContext(Dispatchers.IO) {
            runtime.guestFile(guestInstallDir(definition)).deleteRecursively()
            markerDir(definition).deleteRecursively()
        }
    }

    private suspend fun removePackage(command: String, definition: AgentDefinition) {
        runtime.runGuestCommandForAgent(
            command = command,
            displayCommand = command,
            timeoutMs = 5 * 60_000L,
            failureMessage = str(R.string.ai_agent_uninstall_failed, definition.name),
        ) { }
    }

    private suspend fun installFromPackage(
        definition: AgentDefinition,
        npm: Boolean,
        onProgress: suspend (RuntimeInstallProgress) -> Unit,
    ) {
        val command = if (npm) {
            "npm install -g --no-audit --no-fund --prefix /usr/local ${definition.packageName}"
        } else {
            "pip3 install --no-cache-dir --upgrade ${definition.packageName}"
        }
        runtime.runGuestCommandForAgent(
            command = command,
            displayCommand = command,
            timeoutMs = 15 * 60_000L,
            failureMessage = str(R.string.ai_agent_install_failed, definition.name),
            onProgress = { progress ->
                onProgress(progress.copy(fraction = 0.05f + progress.fraction * 0.75f))
            },
        )
    }

    private suspend fun installFromTarball(
        definition: AgentDefinition,
        onProgress: suspend (RuntimeInstallProgress) -> Unit,
    ) {
        val downloadDir = markerDir(definition).apply { mkdirs() }
        val archive = File(downloadDir, "${definition.id}-download.tar.gz")
        onProgress(RuntimeInstallProgress(str(R.string.ai_agent_install_downloading, definition.name), 0.05f))
        runtime.downloadForAgent(definition.url, archive, definition.sha256) { downloaded, total ->
            val ratio = if (total > 0L) downloaded.toFloat() / total else 0f
            onProgress(
                RuntimeInstallProgress(
                    message = str(R.string.ai_agent_install_downloading, definition.name),
                    fraction = 0.05f + ratio * 0.72f,
                    downloadedBytes = downloaded,
                    totalBytes = total.takeIf { it > 0L },
                    event = RuntimeInstallEvent.DOWNLOAD,
                ),
            )
        }

        onProgress(RuntimeInstallProgress(str(R.string.ai_agent_install_extracting, definition.name), 0.8f, indeterminate = true))
        val destination = runtime.guestFile(guestInstallDir(definition))
        destination.deleteRecursively()
        destination.mkdirs()
        try {
            withContext(Dispatchers.IO) { extractArchive(archive, destination) }
        } catch (error: IOException) {
            destination.deleteRecursively()
            throw IllegalStateException(str(R.string.ai_agent_install_archive_invalid, definition.name), error)
        } finally {
            archive.delete()
        }

        val binary = withContext(Dispatchers.IO) { findBinary(destination, definition.binary) }
            ?: run {
                destination.deleteRecursively()
                error(str(R.string.ai_agent_install_binary_missing, definition.name))
            }
        withContext(Dispatchers.IO) {
            binary.setExecutable(true, false)
            linkBinary(definition, binary)
        }
        onProgress(RuntimeInstallProgress(str(R.string.ai_agent_install_extracted, definition.name), 0.9f))
    }

    private fun extractArchive(archive: File, destination: File) {
        val root = destination.canonicalFile.toPath()
        TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(archive.inputStream()))).use { tar ->
            while (true) {
                val entry = tar.nextEntry ?: break
                val name = entry.name.removePrefix("./")
                if (!isSafeArchiveEntry(name)) continue
                val target = File(destination, name).canonicalFile
                if (!target.toPath().startsWith(root)) continue
                when {
                    entry.isDirectory -> target.mkdirs()
                    entry.isFile -> {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { output -> tar.copyTo(output) }
                        if ((entry.mode and 0x40) != 0) target.setExecutable(true, false)
                    }
                    // Symlinks and device nodes from the archive are ignored on purpose.
                }
            }
        }
    }

    private fun findBinary(root: File, binary: String): File? {
        val direct = File(root, binary)
        if (direct.isFile) return direct
        return root.walkTopDown().firstOrNull { it.isFile && it.name == binary }
    }

    private fun linkBinary(definition: AgentDefinition, binary: File) {
        val link = runtime.guestFile("/usr/local/bin/${definition.binary}")
        link.parentFile?.mkdirs()
        if (Files.isSymbolicLink(link.toPath())) link.delete()
        if (link.exists()) return
        runCatching { Files.createSymbolicLink(link.toPath(), binary.toPath()) }
        if (!link.exists()) {
            binary.copyTo(link, overwrite = true).setExecutable(true, false)
        }
    }

    private fun removeSymlink(definition: AgentDefinition) {
        val link = runtime.guestFile("/usr/local/bin/${definition.binary}")
        val path: Path = link.toPath()
        if (!Files.isSymbolicLink(path)) return
        val target = runCatching { Files.readSymbolicLink(path).toString() }.getOrDefault("")
        if (target.contains(guestInstallDir(definition))) link.delete()
    }

    private suspend fun probeVersion(definition: AgentDefinition): String {
        val output = runtime.verifyGuestForAgent(
            command = "${definition.binary} --version",
            failureMessage = str(R.string.ai_agent_install_verify_failed, definition.name),
        )
        return output.lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() }
            ?.take(120)
            ?: "installed"
    }

    private fun binaryFile(definition: AgentDefinition): File? =
        listOf(
            "/usr/local/bin/${definition.binary}",
            "/usr/bin/${definition.binary}",
            "${guestInstallDir(definition)}/${definition.binary}",
        ).map { runtime.guestFile(it) }.firstOrNull { it.isFile && it.canExecute() }

    private fun guestInstallDir(definition: AgentDefinition): String = "/opt/pocket-agents/${definition.id}"

    private fun markerDir(definition: AgentDefinition): File = File(agentsDir, definition.id)

    private fun versionMarker(definition: AgentDefinition): File = File(markerDir(definition), "version")

    private fun cleanVersionMarker(definition: AgentDefinition): File = File(markerDir(definition), "clean-version")

    private fun readVersion(definition: AgentDefinition): String? {
        if (!runtime.isInstalled()) return null
        if (binaryFile(definition) == null) return null
        return runCatching {
            versionMarker(definition).readText().trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** Installed `major.minor.patch`, preferring the parsed marker and falling back to the raw one. */
    private fun cleanInstalledVersion(definition: AgentDefinition): String? {
        val raw = readVersion(definition) ?: return null
        return runCatching { cleanVersionMarker(definition).readText().trim() }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: cleanAgentVersion(raw)
    }

    /** Extracts `major.minor.patch` from `--version` output such as `gemini 0.74.0`. */
    private fun cleanAgentVersion(raw: String): String? = cleanAgentVersionText(raw)

    private fun str(id: Int, vararg args: Any): String = AppStrings.get(context, id, *args)
}

/** Extracts `major.minor.patch` from `--version` output such as `gemini 0.74.0`. */
internal fun cleanAgentVersionText(raw: String): String? =
    Regex("\\d+(?:\\.\\d+)+").find(raw)?.value

/** Rejects absolute paths, backslashes and `..` segments before anything is written to disk. */
internal fun isSafeArchiveEntry(name: String): Boolean {
    val trimmed = name.removePrefix("./")
    if (trimmed.isBlank()) return false
    if (trimmed.startsWith("/") || trimmed.startsWith("\\")) return false
    if (trimmed.contains("\\")) return false
    return trimmed.split('/').none { it == ".." || it == "." }
}
