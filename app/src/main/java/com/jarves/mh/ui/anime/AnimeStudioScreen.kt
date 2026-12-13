package com.jarves.mh.ui.anime

import android.content.Context
import android.graphics.Bitmap as AndroidBitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.PointF
import android.net.Uri
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image as FilledImage
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.px
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.drawContext
import androidx.compose.ui.graphics.drawscope.drawPath
import androidx.compose.ui.graphics.drawscope.fill
import androidx.compose.ui.graphics.drawscope.stroke
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.jarves.mh.BuildConfig
import com.jarves.mh.R
import com.jarves.mh.runtime.anime.AnimeEngineBridge
import com.jarves.mh.runtime.anime.AnimeJson
import com.jarves.mh.runtime.anime.MediaCodecExporter
import com.jarves.mh.runtime.anime.HybridVoiceEngine
import com.jarves.mh.runtime.anime.LightpandaArtBridge
import com.jarves.mh.runtime.WorkspaceGit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

// ──────────────────────────────────────────────────────────────────
// Data classes and utilities
// ──────────────────────────────────────────────────────────────────

data class StrokePath(
    val color: Color,
    val width: Float,
    val points: MutableList<PointF>,
    val isEraser: Boolean = false,
)

enum class Tool { BRUSH, ERASER, SELECT }

// ──────────────────────────────────────────────────────────────────
// AndroidCanvasRenderer — Renders frame via JNI on background thread
// ──────────────────────────────────────────────────────────────────

object AndroidCanvasRenderer {
    @Volatile
    private var renderJob: kotlinx.coroutines.Job? = null

    fun renderFrame(
        projectPath: String,
        timeMs: Long,
        width: Int,
        height: Int,
    ): AndroidBitmap {
        // Call JNI nativeRenderFrameRgba
        val byteArray = AnimeEngineBridge.nativeRenderFrameRgba(projectPath, timeMs, width, height)
        if (byteArray.size != width * height * 4) {
            return AndroidBitmap.createBitmap(width, height, AndroidBitmap.Config.ARGB_8888)
        }
        val bitmap = AndroidBitmap.createBitmap(width, height, AndroidBitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(byteArray.asByteBuffer())
        return bitmap
    }
}

fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
}

/**
 * Anime Studio Screen — Live AI Anime Studio with:
 * - Top: Live Preview Player (Draft 480p @ 15-24fps) + FileObserver hot-reload
 * - Mid: Interactive Sketch/Color Tap Canvas + Diff + Git Undo (1-tap checkpoint rollback)
 * - Bot: Instant Feedback Bar → send feedback to running agent
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun AnimeStudioScreen(
    projectPath: String,
    onBack: () -> Unit,
    onOpenFile: (File) -> Unit,
    onSendFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val handler = Handler(Looper.getMainLooper())

    // ──────────────────────────────────────────────────────────────────
    // State
    // ──────────────────────────────────────────────────────────────────

    var currentTimeMs by remember { mutableStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableStateOf(1.0f) }
    var projectDurationMs by remember { mutableStateOf(30000L) } // 30s default

    // Sketch canvas state
    var strokePaths by remember { mutableStateListOf<StrokePath>() }
    var currentStroke by remember { mutableStateOf<StrokePath?>(null) }
    var selectedColor by remember { mutableStateOf(Color(0xFF000000)) }
    var strokeWidth by remember { mutableStateOf(4f) }
    var isEraser by remember { mutableStateOf(false) }
    var selectedTool by remember { mutableStateOf(Tool.BRUSH) }
    var showColorPicker by remember { mutableStateOf(false) }
    var showBrushSettings by remember { mutableStateOf(false) }

    // Preview frame
    var previewBitmap by remember { mutableStateOf<AndroidBitmap?>(null) }
    var previewLoading by remember { mutableStateOf(false) }

    // Git undo
    var lastCheckpoint by remember { mutableStateOf<String?>(null) }
    var showGitUndoToast by remember { mutableStateOf(false) }

    // Feedback bar
    var feedbackText by remember { mutableStateOf("") }
    var isSendingFeedback by remember { mutableStateOf(false) }

    // Live reload
    val fileObserverJob = remember { mutableStateOf<Job?>(null) }

    // ──────────────────────────────────────────────────────────────────
    // Helpers
    // ──────────────────────────────────────────────────────────────────

    fun renderPreviewFrame() {
        scope.launch(Dispatchers.IO) {
            previewLoading = true
            try {
                val projectDir = File(projectPath)
                val sceneFile = File(projectDir, "scene.json")
                if (!sceneFile.exists()) {
                    previewLoading = false
                    return@launch
                }

                val json = sceneFile.readText()
                val parsed = AnimeJson.json.decodeFromString(
                    kotlinx.serialization.json.JsonObject.serializer(), json)
                val duration = (parsed["durationMs"] as? Number)?.toLong() ?: 30000L
                projectDurationMs = duration

                val bitmap = AndroidCanvasRenderer.renderFrame(
                    projectPath = projectPath,
                    timeMs = currentTimeMs,
                    width = 480,
                    height = 270,
                )
                previewBitmap = bitmap
            } catch (e: Exception) {
                Log.e("AnimeStudio", "Render failed", e)
            } finally {
                previewLoading = false
            }
        }
    }

    fun startFileObserver() {
        fileObserverJob.value?.cancel()
        fileObserverJob.value = scope.launch(Dispatchers.IO) {
            val observer = FileObserver(
                projectPath,
                FileObserver.CLOSE_WRITE or
                    FileObserver.MOVED_TO or
                    FileObserver.CREATE or
                    FileObserver.DELETE
            ) { event, path ->
                handler.post {
                    renderPreviewFrame()
                }
            }
            observer.startWatching()
            try {
                while (isActive) {
                    kotlinx.coroutines.delay(1000)
                }
            } finally {
                observer.stopWatching()
            }
        }
    }

    fun createGitCheckpoint() {
        scope.launch(Dispatchers.IO) {
            try {
                val installer = com.jarves.mh.runtime.RuntimeInstaller(context)
                val git = WorkspaceGit(installer, context.cacheDir)
                val workspace = File(projectPath)
                val guestPath = "/workspace/${File(projectPath).name}"
                // Use a generic git command executor
                val runtime = installer.installedRuntime()
                val logFile = File(context.cacheDir, "anime-git-${System.nanoTime()}.log")
                try {
                    val process = installer.process(
                        runtime.proot, runtime.rootfs, workspace, emptyMap(),
                        listOf("/usr/bin/git", "add", "-A"),
                        guestPath, outputFile = logFile
                    )
                    process.waitFor()

                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                    val process2 = installer.process(
                        runtime.proot, runtime.rootfs, workspace, emptyMap(),
                        listOf("/usr/bin/git", "commit", "-m", "Checkpoint: $timestamp"),
                        guestPath, outputFile = logFile
                    )
                    process2.waitFor()

                    lastCheckpoint = timestamp
                    handler.post { showGitUndoToast = true }
                } finally {
                    logFile.delete()
                }
            } catch (e: Exception) {
                Log.e("AnimeStudio", "Git checkpoint failed", e)
            }
        }
    }

    fun undoLastCheckpoint() {
        scope.launch(Dispatchers.IO) {
            try {
                val installer = com.jarves.mh.runtime.RuntimeInstaller(context)
                val workspace = File(projectPath)
                val guestPath = "/workspace/${File(projectPath).name}"
                val runtime = installer.installedRuntime()
                val logFile = File(context.cacheDir, "anime-git-${System.nanoTime()}.log")
                try {
                    val process = installer.process(
                        runtime.proot, runtime.rootfs, workspace, emptyMap(),
                        listOf("/usr/bin/git", "reset", "--hard", "HEAD~1"),
                        guestPath, outputFile = logFile
                    )
                    process.waitFor()

                    handler.post {
                        renderPreviewFrame()
                        showGitUndoToast = true
                    }
                } finally {
                    logFile.delete()
                }
            } catch (e: Exception) {
                Log.e("AnimeStudio", "Git undo failed", e)
            }
        }
    }

    fun sendFeedback() {
        if (feedbackText.trim().isEmpty() || isSendingFeedback) return
        isSendingFeedback = true
        scope.launch {
            try {
                onSendFeedback("[Anime Studio] $feedbackText")
                feedbackText = ""
            } finally {
                isSendingFeedback = false
            }
        }
    }

    // ──────────────────────────────────────────────────────────────────
    // Lifecycle
    // ──────────────────────────────────────────────────────────────────

    LaunchedEffect(Unit) {
        renderPreviewFrame()
        startFileObserver()
        createGitCheckpoint()
    }

    DisposableEffect(Unit) {
        onDispose {
            fileObserverJob.value?.cancel()
        }
    }

    // Auto-render on time change
    LaunchedEffect(currentTimeMs) {
        if (!isPlaying) {
            renderPreviewFrame()
        }
    }

    // Playback loop
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        val job = scope.launch {
            while (isPlaying) {
                val frameDuration = (1000f / 24f / playbackSpeed).toLong() // 24fps base
                kotlinx.coroutines.delay(frameDuration)
                currentTimeMs += frameDuration.toLong()
                if (currentTimeMs >= projectDurationMs) {
                    currentTimeMs = 0
                }
            }
        }
        DisposableEffect(isPlaying) {
            onDispose { job.cancel() }
        }
    }

    // ──────────────────────────────────────────────────────────────────
    // UI
    // ──────────────────────────────────────────────────────────────────

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("Anime Studio", fontWeight = FontWeight.Bold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    // Git checkpoint
                    IconButton(onClick = createGitCheckpoint, contentDescription = "Git checkpoint") {
                        Icon(Icons.Default.Save, contentDescription = "Checkpoint")
                    }
                    // Git undo
                    IconButton(onClick = undoLastCheckpoint, contentDescription = "Undo") {
                        Icon(Icons.Default.Undo, contentDescription = "Undo last checkpoint")
                    }
                    // Playback speed
                    IconButton(onClick = { playbackSpeed = when(playbackSpeed) { 1.0f -> 2.0f; 2.0f -> 0.5f; else -> 1.0f } }) {
                        Text("${playbackSpeed}x", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    // Settings
                    IconButton(onClick = { /* TODO */ }, contentDescription = "Settings") {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(bottom = 120.dp) // Space for feedback bar
        ) {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // ──────────────────────────────────────────────────
                // TOP: Live Preview Player
                // ──────────────────────────────────────────────────
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    if (previewLoading) {
                        Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else {
                        previewBitmap?.let { bitmap ->
                            val composeBitmap = bitmap.asImageBitmap()
                            androidx.compose.foundation.layout.Box(
                                Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.compose.foundation.Image(
                                    bitmap = composeBitmap,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                    contentDescription = "Preview frame"
                                )
                            }
                        } ?: Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "No preview — render a frame",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                }

                // Preview controls overlay
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .padding(12.dp)
                ) {
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Time scrubber
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                formatTime(currentTimeMs),
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            androidx.compose.foundation.layout.Slider(
                                value = currentTimeMs.toFloat() / projectDurationMs.max(1).toFloat(),
                                onValueChange = { v ->
                                    currentTimeMs = (v * projectDurationMs.toFloat()).toLong()
                                },
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                            )
                            Text(
                                formatTime(projectDurationMs),
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                        // Playback controls
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { currentTimeMs = 0; renderPreviewFrame() }) {
                                Icon(Icons.Default.FastForward, contentDescription = "Restart", tint = Color.White)
                            }
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = { isPlaying = !isPlaying; if (!isPlaying) renderPreviewFrame() },
                                colors = androidx.compose.material3.ButtonDefaults.iconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(8.dp)
                }

                // ──────────────────────────────────────────────────
                // MID: Interactive Sketch / Color Tap Canvas
                // ──────────────────────────────────────────────────
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    SketchCanvas(
                        modifier = Modifier.fillMaxSize(),
                        strokePaths = strokePaths,
                        currentStroke = currentStroke,
                        selectedColor = selectedColor,
                        strokeWidth = strokeWidth,
                        isEraser = isEraser,
                        onStrokeChange = { newPaths -> strokePaths = newPaths },
                        onCurrentStrokeChange = { newStroke -> currentStroke = newStroke },
                    )
                }

                // Tool palette
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .horizontalScroll(rememberScrollState())
                ) {
                    ToolButton(
                        icon = Icons.Default.Edit,
                        label = "Brush",
                        selected = selectedTool == Tool.BRUSH,
                        onClick = { selectedTool = Tool.BRUSH; isEraser = false }
                    )
                    ToolButton(
                        icon = Icons.Default.Delete,
                        label = "Eraser",
                        selected = isEraser,
                        onClick = { isEraser = !isEraser }
                    )
                    ToolButton(
                        icon = Icons.Default.Undo,
                        label = "Undo",
                        selected = false,
                        onClick = {
                            if (strokePaths.isNotEmpty()) {
                                strokePaths.removeAt(strokePaths.lastIndex)
                            }
                        }
                    )
                    ToolButton(
                        icon = Icons.Default.Check,
                        label = "Commit",
                        selected = false,
                        onClick = createGitCheckpoint
                    )
                    // Color picker toggle
                    ToolButton(
                        icon = FilledImage,
                        label = "Colors",
                        selected = showColorPicker,
                        onClick = { showColorPicker = !showColorPicker }
                    )
                    // Color swatches
                    if (showColorPicker) {
                        listOf(
                            Color(0xFF000000), Color(0xFF8B4513), Color(0xFFFF0000),
                            Color(0xFF00FF00), Color(0xFF0000FF), Color(0xFFFFFF00),
                            Color(0xFFFF00FF), Color(0xFF00FFFF), Color(0xFFFFFFFF)
                        ).forEach { color ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = color,
                                border = if (selectedColor == color) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.size(32.dp).padding(4.dp).clickable { selectedColor = color; isEraser = false }
                            ) {}
                        }
                    }
                }
            }
        }

        // ──────────────────────────────────────────────────
        // BOT: Instant Feedback Bar (overlay)
        // ──────────────────────────────────────────────────
        Box(
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
        ) {
            Card(
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Favorite, contentDescription = "Feedback", tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.material3.TextField(
                        value = feedbackText,
                        onValueChange = { feedbackText = it },
                        placeholder = { Text("Tell the agent what to change...", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .fillMaxWidth(),
                        singleLine = true,
                        colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = sendFeedback,
                        enabled = !isSendingFeedback && feedbackText.trim().isNotEmpty(),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        if (isSendingFeedback) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Text("Send", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Git undo toast
        if (showGitUndoToast) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 200.dp)
            ) {
                Card(
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Done", tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Git checkpoint ${lastCheckpoint ?: "created"}",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = { showGitUndoToast = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }
            // Auto-dismiss
            LaunchedEffect(showGitUndoToast) {
                if (showGitUndoToast) {
                    kotlinx.coroutines.delay(3000)
                    showGitUndoToast = false
                }
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────
// Helper Composables
// ──────────────────────────────────────────────────────────────────

@Composable
fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .size(56.dp)
            .padding(4.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(2.dp))
            Text(label, fontSize = 9.sp, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SketchCanvas(
    modifier: Modifier,
    strokePaths: MutableState<MutableList<StrokePath>>,
    currentStroke: MutableState<StrokePath?>,
    selectedColor: Color,
    strokeWidth: Float,
    isEraser: Boolean,
    onStrokeChange: (MutableList<StrokePath>) -> Unit,
    onCurrentStrokeChange: (StrokePath?) -> Unit,
) {
    val density = androidx.compose.ui.unit.LocalDensity.current
    val pathWidth = strokeWidth * density.density

    Canvas(modifier = modifier
        .fillMaxSize()
        .pointerInput(Unit) {
            awaitPointerEventScope {
    val start = awaitFirstDown()
    var points = mutableListOf<PointF>()
    points.add(PointF(start.x, start.y))
    var lastPoint = PointF(start.x, start.y)

    val stroke = StrokePath(
        color = if (isEraser) Color.Transparent else selectedColor,
        width = pathWidth,
        points = points,
        isEraser = isEraser,
    )
    currentStroke.value = stroke

    var lastUpdate = System.currentTimeMillis()

    while (true) {
        val result = awaitPointerEvent()
        if (!result.changes.any { it.pressed }) break
        val pos = result.changes.last().position
        points.add(PointF(pos.x, pos.y))
        lastPoint = PointF(pos.x, pos.y)

        // Update current stroke
        val updatedStroke = stroke.copy(points = points.toMutableList())
        currentStroke.value = updatedStroke

        // Throttle UI updates
        if (System.currentTimeMillis() - lastUpdate > 16) {
            lastUpdate = System.currentTimeMillis()
        }
    }

    // Finalize stroke
    if (points.size >= 2) {
        val finalStroke = stroke.copy(points = points.toMutableList())
        onStrokeChange(strokePaths.value + finalStroke)
    }
    currentStroke.value = null
}
        .background(Color.White)
    ) {
        // Render all completed strokes
        drawBehind {
            strokePaths.value.forEach { sp ->
                if (sp.points.size < 2) return@forEach
                val path = Path()
                path.moveTo(sp.points[0].x, sp.points[0].y)
                for (i in 1 until sp.points.size) {
                    val p = sp.points[i]
                    path.lineTo(p.x, p.y)
                }
                val paint = Paint().apply {
                    color = sp.color
                    style = androidx.compose.ui.graphics.Paint.Style.Stroke
                    strokeWidth = sp.width
                    isAntiAlias = true
                    if (sp.isEraser) {
                        colorFilter = PorterDuffColorFilter(Color.Transparent, PorterDuff.Mode.CLEAR)
                    }
                }
                drawPath(path, paint)
            }
        }

        // Render current in-progress stroke
        currentStroke.value?.let { sp ->
            if (sp.points.size < 2) return@Canvas
            val path = Path()
            path.moveTo(sp.points[0].x, sp.points[0].y)
            for (i in 1 until sp.points.size) {
                val p = sp.points[i]
                path.lineTo(p.x, p.y)
            }
            val paint = Paint().apply {
                color = sp.color
                style = androidx.compose.ui.graphics.Paint.Style.Stroke
                strokeWidth = sp.width
                isAntiAlias = true
                if (sp.isEraser) {
                    colorFilter = PorterDuffColorFilter(Color.Transparent, PorterDuff.Mode.CLEAR)
                }
            }
            drawPath(path, paint)
        }
    }
}

data class StrokePath(
    val color: Color,
    val width: Float,
    val points: MutableList<PointF>,
    val isEraser: Boolean = false,
)

enum class Tool { BRUSH, ERASER, SELECT }

// ──────────────────────────────────────────────────────────────────
// AndroidCanvasRenderer — Renders frame via JNI on background thread
// ──────────────────────────────────────────────────────────────────

object AndroidCanvasRenderer {
    @Volatile
    private var renderJob: kotlinx.coroutines.Job? = null

    fun renderFrame(
        projectPath: String,
        timeMs: Long,
        width: Int,
        height: Int,
    ): AndroidBitmap {
        // Call JNI nativeRenderFrameRgba
        val byteArray = AnimeEngineBridge.nativeRenderFrameRgba(projectPath, timeMs, width, height)
        if (byteArray.size != width * height * 4) {
            return AndroidBitmap.createBitmap(width, height, AndroidBitmap.Config.ARGB_8888)
        }
        val bitmap = AndroidBitmap.createBitmap(width, height, AndroidBitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(byteArray.asByteBuffer())
        return bitmap
    }
}

fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
}