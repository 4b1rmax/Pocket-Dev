package com.pocket.dev.ui

import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pocket.dev.R
import com.pocket.dev.model.HyperframesBlock
import com.pocket.dev.model.HyperframesBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Task 10 Hyperframes studio: lists the bundled (or user-imported) catalog
 * blocks and renders a chosen block's 1920×1080 composition in a WebView
 * (WebGL + autoplay enabled, scaled to fit the phone preview).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HyperframesPanelScreen(
    blocks: List<HyperframesBlock>,
    selected: HyperframesBlock?,
    imported: Boolean,
    onBack: () -> Unit,
    onSelect: (HyperframesBlock) -> Unit,
    onImportZip: (android.net.Uri) -> Unit,
    onUseBundled: () -> Unit,
) {
    HandleSystemBack { onBack() }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onImportZip(uri)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(top = 8.dp),
                title = {
                    Text(
                        stringResource(R.string.hyperframes_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (imported) {
                        TextButton(onClick = onUseBundled) {
                            Text(
                                stringResource(R.string.hyperframes_use_bundled),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    IconButton(onClick = { importLauncher.launch("*/*") }) {
                        Icon(Icons.Default.Upload, contentDescription = stringResource(R.string.hyperframes_import))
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
                stringResource(
                    if (imported) R.string.hyperframes_imported_subtitle else R.string.hyperframes_subtitle,
                ),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            if (selected == null) {
                if (blocks.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.hyperframes_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(blocks, key = { it.id }) { block ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onSelect(block) },
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(block.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                    if (block.description.isNotBlank()) {
                                        Text(
                                            block.description,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        block.id,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    )
                                }
                            }
                        }
                        item {
                            Text(
                                stringResource(R.string.hyperframes_attribution),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            } else {
                HyperframesBlockPreview(block = selected, imported = imported)
            }
        }
    }
}

@Composable
private fun HyperframesBlockPreview(block: HyperframesBlock, imported: Boolean) {
    val context = LocalContext.current
    var reloadToken by remember(block.id, imported) { mutableIntStateOf(0) }
    var entryFile by remember(block.id, imported) { mutableStateOf<File?>(null) }
    var entryLoading by remember(block.id, imported) { mutableStateOf(true) }
    // Extract the bundle once to filesDir so relative scripts (lib/gsap.min.js)
    // resolve from a real file:// base URL.
    LaunchedEffect(block.id, imported) {
        entryLoading = true
        entryFile = withContext(Dispatchers.IO) {
            extractBlock(context.applicationContext, block, imported)
        }
        entryLoading = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(block.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (block.description.isNotBlank()) {
                    Text(
                        block.description,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Button(onClick = { reloadToken += 1 }) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.hyperframes_reload))
            }
        }
        when {
            entryLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            entryFile == null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.hyperframes_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                val file = entryFile!!
                val viewKey = "${block.id}:${if (imported) "imported" else "bundled"}:$reloadToken"
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.allowContentAccess = true
                            @Suppress("DEPRECATION")
                            settings.allowFileAccessFromFileURLs = true
                            @Suppress("DEPRECATION")
                            settings.allowUniversalAccessFromFileURLs = true
                            // Hyperframes compositions autoplay and may use WebGL.
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            // 1920×1080 compositions: lay out at their viewport width
                            // and scale down to fit the phone preview.
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                            setBackgroundColor(android.graphics.Color.BLACK)
                            webViewClient = WebViewClient()
                            webChromeClient = WebChromeClient()
                            tag = viewKey
                            loadUrl("file://" + file.absolutePath)
                        }
                    },
                    update = { view ->
                        if (view.tag != viewKey) {
                            view.tag = viewKey
                            view.loadUrl("file://" + file.absolutePath)
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** Extracts the bundled or imported zip to filesDir and returns the block's HTML file. */
private fun extractBlock(context: android.content.Context, block: HyperframesBlock, imported: Boolean): File? {
    val root = File(context.filesDir, if (imported) "hyperframes/imported" else "hyperframes/bundled")
    val target = File(root, block.htmlFile)
    if (target.isFile) return target
    val zipBytes = runCatching {
        if (imported) {
            File(context.filesDir, HyperframesBundle.IMPORTED_ZIP_NAME).inputStream().use { it.readBytes() }
        } else {
            context.assets.open(HyperframesBundle.BUNDLED_ASSET).use { it.readBytes() }
        }
    }.getOrNull() ?: return null
    if (!HyperframesBundle.extractToDirectory(zipBytes, root)) return null
    return File(root, block.htmlFile).takeIf { it.isFile }
}
