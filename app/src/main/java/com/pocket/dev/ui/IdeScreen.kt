package com.pocket.dev.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.dev.R
import com.pocket.dev.ui.theme.PocketMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Source/text extensions the IDE tab offers, mirroring what agents typically write. */
internal val IDE_EXTENSIONS = setOf(
    "py", "js", "mjs", "ts", "sh", "php", "rb",
    "kt", "java", "c", "cpp", "h", "go", "rs",
    "html", "css", "json", "md", "txt",
)

/**
 * Terminal command that runs [relativePath] in the project sandbox, or null
 * when the file type needs a compile step first (use the Terminal tab).
 * The path is single-quoted for the guest shell.
 */
internal fun ideRunCommand(relativePath: String): String? {
    val fileName = relativePath.substringAfterLast('/').lowercase()
    val quoted = "'" + relativePath.replace("'", "'\\''") + "'"
    return when (fileName.substringAfterLast('.', "")) {
        "py" -> "python3 $quoted"
        "js", "mjs" -> "node $quoted"
        "sh" -> "bash $quoted"
        "php" -> "php $quoted"
        "rb" -> "ruby $quoted"
        else -> null
    }
}

/** Project-relative paths of editable files under [root], depth- and count-limited. */
internal fun listIdeFiles(root: File, maxDepth: Int = 3, limit: Int = 200): List<String> {
    if (!root.isDirectory) return emptyList()
    val base = root.canonicalFile.toPath()
    val results = mutableListOf<String>()
    fun walk(dir: File, depth: Int) {
        if (depth > maxDepth || results.size >= limit) return
        val entries = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) ?: return
        for (entry in entries) {
            if (results.size >= limit) return
            if (entry.name.startsWith(".")) continue
            if (entry.isDirectory) {
                if (entry.name !in setOf("node_modules", "build", "dist", "target", ".git")) walk(entry, depth + 1)
            } else if (entry.extension.lowercase() in IDE_EXTENSIONS) {
                runCatching {
                    val relative = entry.canonicalFile.toPath().relativeTo(base).toString()
                    results += relative
                }
            }
        }
    }
    walk(root.canonicalFile, 0)
    return results
}

/**
 * Minimal IDE tab: pick a project source file, edit it, save, and run it in
 * the sandbox terminal (Python/Node/shell/PHP/Ruby). Output appears in the
 * Terminal tab, which the caller switches to after [onRunCommand].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeScreen(
    state: AppUiState,
    onRunCommand: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val project = state.activeProject
    val root = remember(project?.id, project?.rootPath) {
        runCatching {
            val base = File(context.filesDir, "workspaces/${project?.id}").canonicalFile
            val selected = if (project?.rootPath.isNullOrBlank()) base
            else File(base, project.rootPath).canonicalFile
            if (selected.toPath().startsWith(base.toPath())) selected else base
        }.getOrNull()
    }

    var files by remember(project?.id) { mutableStateOf<List<String>>(emptyList()) }
    var selectedPath by remember(project?.id) { mutableStateOf<String?>(null) }
    var content by remember(project?.id) { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(project?.id) {
        files = if (root == null) emptyList() else withContext(Dispatchers.IO) { listIdeFiles(root) }
        if (selectedPath == null) selectedPath = files.firstOrNull()
    }

    LaunchedEffect(selectedPath) {
        val path = selectedPath
        status = null
        if (path != null && root != null) {
            content = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(root, path).canonicalFile
                    if (file.toPath().startsWith(root.canonicalFile.toPath()) && file.isFile && file.length() <= 512 * 1024) {
                        file.readText()
                    } else ""
                }.getOrDefault("")
            }
        } else {
            content = ""
        }
    }

    fun save(onDone: () -> Unit = {}) {
        val path = selectedPath ?: return
        val targetRoot = root ?: return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(targetRoot, path).canonicalFile
                    if (!file.toPath().startsWith(targetRoot.canonicalFile.toPath())) return@runCatching false
                    file.parentFile?.mkdirs()
                    file.writeText(content)
                    true
                }.getOrDefault(false)
            }
            status = if (ok) context.getString(R.string.ide_saved) else null
            if (ok) onDone()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                OutlinedButton(onClick = { menuOpen = true }) {
                    Text(selectedPath ?: stringResource(R.string.ide_open_file), maxLines = 1)
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    files.forEach { path ->
                        DropdownMenuItem(
                            text = { Text(path) },
                            onClick = {
                                selectedPath = path
                                menuOpen = false
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { save() }, enabled = selectedPath != null) {
                Icon(Icons.Default.Save, contentDescription = stringResource(R.string.ide_save))
            }
            val runCommand = selectedPath?.let(::ideRunCommand)
            Button(
                onClick = {
                    val command = runCommand ?: return@Button
                    save { onRunCommand(command) }
                },
                enabled = runCommand != null && !state.projectTerminalRunning,
            ) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ide_run))
            }
        }

        if (selectedPath != null && ideRunCommand(selectedPath!!) == null) {
            Text(
                stringResource(R.string.ide_no_runnable_hint),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        status?.let { text ->
            Text(
                text,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        Surface(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp, vertical = 8.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box(Modifier.fillMaxSize()) {
                BasicTextField(
                    value = content,
                    onValueChange = { content = it },
                    textStyle = TextStyle(
                        fontFamily = PocketMono,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                )
                if (selectedPath == null) {
                    Text(
                        stringResource(R.string.ide_no_files),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
