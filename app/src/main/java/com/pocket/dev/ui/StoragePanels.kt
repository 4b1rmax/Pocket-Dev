package com.pocket.dev.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pocket.dev.R
import com.pocket.dev.data.StorageBrowser
import com.pocket.dev.data.StorageEntry
import com.pocket.dev.model.StorageFileClassifier
import com.pocket.dev.model.StoragePreviewKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Task 10: SAF storage/documents browser. Read-only previews only; the one
 * write-ish action is "set as project folder", which reuses the existing
 * bring-existing-project flow from the ViewModel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoragePanelScreen(
    titleRes: Int,
    subtitleRes: Int,
    treeUri: String,
    entries: List<StorageEntry>,
    path: List<StorageEntry>,
    searchQuery: String,
    loading: Boolean,
    preview: StorageEntry?,
    onBack: () -> Unit,
    onGrantTree: (Uri) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenFolder: (StorageEntry) -> Unit,
    onNavigatePath: (Int) -> Unit,
    onOpenFile: (StorageEntry) -> Unit,
    onClosePreview: () -> Unit,
    onSetAsProject: (StorageEntry) -> Unit,
) {
    // System back closes an open preview first, then the panel itself.
    HandleSystemBack {
        if (preview != null) onClosePreview() else onBack()
    }
    val pickTreeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) onGrantTree(uri) }

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(top = 8.dp),
                title = { Text(stringResource(titleRes), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                stringResource(subtitleRes),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            if (treeUri.isBlank()) {
                Column(
                    Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.storage_grant_desc), style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = { pickTreeLauncher.launch(null) }) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.storage_grant))
                            }
                        }
                    }
                }
            } else if (preview != null) {
                StoragePreviewHost(
                    entry = preview,
                    modifier = Modifier.weight(1f),
                    onClose = onClosePreview,
                    onSetAsProject = { onSetAsProject(preview) },
                )
            } else {
                // Breadcrumb: Root > folder > …
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { onNavigatePath(-1) }) {
                        Text(stringResource(R.string.storage_root))
                    }
                    path.forEachIndexed { index, folder ->
                        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { onNavigatePath(index) }) {
                            Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(stringResource(R.string.storage_search_hint)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )

                if (loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                if (entries.isEmpty() && !loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.storage_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(entries, key = { it.uri.toString() }) { entry ->
                            StorageEntryRow(
                                entry = entry,
                                onClick = {
                                    if (entry.isDirectory) onOpenFolder(entry) else onOpenFile(entry)
                                },
                                onSetAsProject = { onSetAsProject(entry) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageEntryRow(
    entry: StorageEntry,
    onClick: () -> Unit,
    onSetAsProject: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                contentDescription = null,
                tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (entry.isDirectory) entry.mimeType ?: "" else StorageFileClassifier.formatSize(entry.sizeBytes),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (entry.isDirectory) {
                TextButton(onClick = onSetAsProject) {
                    Text(stringResource(R.string.storage_set_as_project), fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun StoragePreviewHost(
    entry: StorageEntry,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    onSetAsProject: () -> Unit,
) {
    val context = LocalContext.current
    val browser = remember { StorageBrowser(context.applicationContext) }
    var bitmap by remember(entry.uri) { mutableStateOf<Bitmap?>(null) }
    var text by remember(entry.uri) { mutableStateOf<String?>(null) }
    var pdfPage by remember(entry.uri) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(entry.uri) { mutableStateOf(true) }
    var player by remember(entry.uri) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(entry.uri) { mutableStateOf(false) }

    DisposableEffect(entry.uri) {
        onDispose {
            player?.release()
            player = null
        }
    }

    LaunchedEffect(entry.uri) {
        loading = true
        withContext(Dispatchers.IO) {
            when (entry.previewKind) {
                StoragePreviewKind.IMAGE -> bitmap = browser.loadBitmap(entry.uri)
                StoragePreviewKind.TEXT, StoragePreviewKind.HTML -> text = browser.readText(entry.uri)
                StoragePreviewKind.DOCX_TEXT -> text = browser.readDocxText(entry.uri)
                StoragePreviewKind.PDF -> {
                    val pfd: ParcelFileDescriptor? = browser.openFileDescriptor(entry.uri)
                    if (pfd != null) {
                        runCatching {
                            PdfRenderer(pfd).use { renderer ->
                                if (renderer.pageCount > 0) {
                                    renderer.openPage(0).use { page ->
                                        val scale = 2f
                                        val pageBitmap = Bitmap.createBitmap(
                                            (page.width * scale).toInt().coerceAtLeast(1),
                                            (page.height * scale).toInt().coerceAtLeast(1),
                                            Bitmap.Config.ARGB_8888,
                                        )
                                        page.render(pageBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        pdfPage = pageBitmap
                                    }
                                }
                            }
                        }
                        pfd.close()
                    }
                }
                else -> Unit
            }
        }
        loading = false
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(entry.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            when (entry.previewKind) {
                StoragePreviewKind.IMAGE -> {
                    val bmp = bitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = entry.name,
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            contentScale = ContentScale.FillWidth,
                        )
                    } else {
                        PreviewUnavailable()
                    }
                }
                StoragePreviewKind.VIDEO -> {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(entry.uri)
                                start()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(300.dp),
                    )
                }
                StoragePreviewKind.AUDIO -> {
                    val mp = MediaPlayer()
                    LaunchedEffect(entry.uri) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                mp.setAudioStreamType(AudioManager.STREAM_MUSIC)
                                mp.setDataSource(context, entry.uri)
                                mp.prepare()
                                player = mp
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            val current = player
                            if (current != null) {
                                if (current.isPlaying) {
                                    current.pause()
                                    playing = false
                                } else {
                                    current.start()
                                    playing = true
                                }
                            }
                        }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (playing) stringResource(R.string.teams_stop) else stringResource(R.string.teams_start))
                        }
                        Text(entry.name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                StoragePreviewKind.PDF -> {
                    val bmp = pdfPage
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = entry.name,
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            contentScale = ContentScale.FillWidth,
                        )
                    } else {
                        PreviewUnavailable()
                    }
                }
                StoragePreviewKind.HTML -> {
                    val content = text
                    if (content != null) {
                        HtmlPreviewWebView(html = content)
                    } else {
                        PreviewUnavailable()
                    }
                }
                StoragePreviewKind.TEXT, StoragePreviewKind.DOCX_TEXT -> {
                    val content = text
                    if (content != null) {
                        LazyColumn(
                            Modifier.fillMaxSize().padding(16.dp),
                        ) {
                            item {
                                Text(
                                    content,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    } else {
                        PreviewUnavailable()
                    }
                }
                StoragePreviewKind.EXTERNAL -> {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.storage_preview_unavailable))
                        Button(onClick = {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(entry.uri, entry.mimeType ?: StorageFileClassifier.mimeFor(entry.name))
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(intent) }
                        }) {
                            Text(stringResource(R.string.storage_external_open))
                        }
                    }
                }
                StoragePreviewKind.UNSUPPORTED -> PreviewUnavailable()
            }
        }
    }
}

/** Local HTML viewer: file/content access only, no network required. */
@Composable
fun HtmlPreviewWebView(html: String) {
    AndroidView(
        factory = { ctx ->
            android.webkit.WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = true
                loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun PreviewUnavailable() {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.storage_preview_unavailable),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
