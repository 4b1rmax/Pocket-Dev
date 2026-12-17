package com.pocket.dev.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pocket.dev.R
import com.pocket.dev.freellmapi.FreeLlmServerManager
import com.pocket.dev.freellmapi.FreeLlmService
import com.pocket.dev.freellmapi.freeLlmLogFile
import com.pocket.dev.freellmapi.readLogTail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * FreeLLMAPI panel kept as close to the stock server as possible:
 * tap Start, watch the server's live startup log, and as soon as the gateway
 * answers the stock dashboard opens full screen (first visit: create your own
 * login on the stock sign-up screen). Pocket Dev never sets, stores or shows
 * a dashboard email or password.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreeLlmDashboardScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val manager = remember { FreeLlmServerManager(context) }
    val logFile = remember { freeLlmLogFile(context) }

    var running by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var showDashboard by remember { mutableStateOf(false) }
    var autoOpened by remember { mutableStateOf(false) }
    var pageLoading by remember { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var logText by remember { mutableStateOf("") }

    fun goBack() {
        when {
            showDashboard && webView?.canGoBack() == true -> webView?.goBack()
            showDashboard -> showDashboard = false
            else -> onBack()
        }
    }
    HandleSystemBack { goBack() }

    // Poll the gateway: auto-open the stock dashboard the first time it answers.
    LaunchedEffect(Unit) {
        while (true) {
            val healthy = withContext(Dispatchers.IO) {
                runCatching { manager.healthCheck() }.getOrDefault(false)
            }
            running = healthy
            if (healthy) starting = false
            if (healthy && !autoOpened) {
                autoOpened = true
                showDashboard = true
            }
            delay(if (healthy) 3_000 else 1_000)
        }
    }

    // Live server stdout/stderr while the panel is on screen.
    LaunchedEffect(Unit) {
        while (true) {
            logText = withContext(Dispatchers.IO) { readLogTail(logFile) }
            delay(700)
        }
    }

    fun startGateway() {
        if (starting) return
        starting = true
        autoOpened = false
        manager.setEnabled(true)
        FreeLlmService.start(context)
    }

    fun stopGateway() {
        starting = false
        autoOpened = false
        showDashboard = false
        manager.setEnabled(false)
        FreeLlmService.stop(context)
        running = false
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(top = 8.dp),
                navigationIcon = { ToolbarBackButton(onClick = { goBack() }) },
                title = {
                    Text(
                        stringResource(R.string.freellm_dashboard_title),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        if (showDashboard && running) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                StockFreeLlmWebView(
                    url = FreeLlmServerManager.HOST_URL,
                    onWebView = { webView = it },
                    onPageFinished = { pageLoading = false },
                    modifier = Modifier.fillMaxSize(),
                )
                if (pageLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (running) {
                    Button(
                        onClick = { showDashboard = true },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.freellm_open_dashboard)) }
                    OutlinedButton(
                        onClick = { stopGateway() },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.freellm_stop)) }
                } else {
                    Button(
                        onClick = { startGateway() },
                        enabled = !starting,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            stringResource(
                                if (starting) R.string.freellm_starting else R.string.freellm_start,
                            ),
                        )
                    }
                }
            }
            if (starting) LinearProgressIndicator(Modifier.fillMaxWidth())

            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                if (logText.isBlank()) {
                    Box(Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(
                                if (starting) R.string.freellm_log_waiting else R.string.freellm_log_empty,
                            ),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    val scroll = rememberScrollState()
                    LaunchedEffect(logText) {
                        runCatching { scroll.scrollTo(scroll.maxValue) }
                    }
                    Text(
                        text = logText,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scroll)
                            .padding(12.dp),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun StockFreeLlmWebView(
    url: String,
    onWebView: (WebView?) -> Unit,
    onPageFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val host = request?.url?.host.orEmpty()
                        return host != "127.0.0.1" && host != "localhost"
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        onPageFinished()
                    }
                }
                webViewRef.value = this
                onWebView(this)
                loadUrl(url)
            }
        },
        update = { view ->
            if (webViewRef.value !== view) {
                webViewRef.value = view
                onWebView(view)
            }
        },
    )
    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.let { view ->
                onWebView(null)
                view.stopLoading()
                view.destroy()
            }
            webViewRef.value = null
        }
    }
}
