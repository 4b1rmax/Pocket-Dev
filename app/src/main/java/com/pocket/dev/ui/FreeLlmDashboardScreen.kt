package com.pocket.dev.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pocket.dev.R
import com.pocket.dev.freellmapi.FreeLlmServerManager
import com.pocket.dev.freellmapi.FreeLlmService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Stock FreeLLMAPI dashboard in a WebView, served by the in-sandbox gateway on
 * 127.0.0.1:3001. Pocket Dev only hosts the gateway and shows the stock UI:
 * the user creates and enters their own dashboard credentials there, and the
 * app never seeds, stores or displays an admin email or password.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreeLlmDashboardScreen(
    onBack: () -> Unit,
    onSaveUnifiedKey: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { FreeLlmServerManager(context) }

    var running by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(true) }
    var starting by remember { mutableStateOf(false) }
    var pageLoading by remember { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    HandleSystemBack {
        if (webView?.canGoBack() == true) webView?.goBack() else onBack()
    }

    // Keep the gateway status fresh while this screen is open.
    LaunchedEffect(Unit) {
        while (true) {
            val healthy = withContext(Dispatchers.IO) {
                runCatching { manager.healthCheck() }.getOrDefault(false)
            }
            running = healthy
            if (healthy) starting = false
            checking = false
            delay(if (healthy) 3_000 else 1_000)
        }
    }

    val currentSaveKey = rememberUpdatedState(onSaveUnifiedKey)
    val bridge = remember {
        FreeLlmJsBridge { key ->
            Handler(Looper.getMainLooper()).post {
                if (key.isNullOrBlank()) {
                    Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.freellm_key_not_ready),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    currentSaveKey.value(key)
                    Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.freellm_unified_saved),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    fun startGateway() {
        if (starting) return
        starting = true
        manager.setEnabled(true)
        FreeLlmService.start(context)
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { manager.awaitHealthy(attempts = 45) }.getOrDefault(false)
            }
            running = ok
            starting = false
        }
    }

    fun stopGateway() {
        starting = false
        manager.setEnabled(false)
        FreeLlmService.stop(context)
        running = false
    }

    fun requestDashboardKey() {
        val view = webView
        if (view == null) {
            Toast.makeText(
                context.applicationContext,
                context.getString(R.string.freellm_key_not_ready),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        view.evaluateJavascript(DASHBOARD_KEY_SCRIPT, null)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(top = 8.dp),
                navigationIcon = { ToolbarBackButton(onClick = onBack) },
                title = {
                    Column {
                        Text(
                            stringResource(R.string.freellm_dashboard_title),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            stringResource(R.string.freellm_dashboard_subtitle),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(10.dp).background(
                                if (running) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                },
                                CircleShape,
                            ),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(
                                    if (running) R.string.freellm_gateway_running else R.string.freellm_gateway_stopped,
                                ),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                            )
                            Text(
                                "127.0.0.1:${FreeLlmServerManager.PORT} · ${stringResource(R.string.freellm_gateway_loopback)}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { startGateway() },
                            enabled = !running && !starting,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                stringResource(
                                    if (starting) R.string.freellm_starting else R.string.freellm_start,
                                ),
                            )
                        }
                        OutlinedButton(
                            onClick = { stopGateway() },
                            enabled = running || starting,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.freellm_stop)) }
                    }
                    if (running) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { requestDashboardKey() },
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.freellm_use_dashboard_key), fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { webView?.reload() },
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.freellm_reload)) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.freellm_stock_intro),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (running) {
                if (pageLoading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                StockFreeLlmWebView(
                    url = FreeLlmServerManager.HOST_URL,
                    bridge = bridge,
                    onWebView = { webView = it },
                    onPageFinished = { pageLoading = false },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            when {
                                starting || checking -> stringResource(R.string.freellm_unreachable)
                                else -> stringResource(R.string.freellm_stopped_desc)
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun StockFreeLlmWebView(
    url: String,
    bridge: FreeLlmJsBridge,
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
                addJavascriptInterface(bridge, "AndroidFreeLlm")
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
                view.removeJavascriptInterface("AndroidFreeLlm")
                view.stopLoading()
                view.destroy()
            }
            webViewRef.value = null
        }
    }
}

private class FreeLlmJsBridge(private val onKey: (String?) -> Unit) {
    @JavascriptInterface
    fun onUnifiedKey(key: String?) {
        onKey(key)
    }
}

private const val DASHBOARD_KEY_SCRIPT = """
(function () {
  try {
    var token = localStorage.getItem('freellmapi_dashboard_token');
    if (!token) {
      if (window.AndroidFreeLlm) window.AndroidFreeLlm.onUnifiedKey('');
      return;
    }
    fetch('/api/settings/api-key', { headers: { 'Authorization': 'Bearer ' + token } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (j) {
        if (j && j.apiKey && window.AndroidFreeLlm) window.AndroidFreeLlm.onUnifiedKey(j.apiKey);
        else if (window.AndroidFreeLlm) window.AndroidFreeLlm.onUnifiedKey('');
      })
      .catch(function () {
        if (window.AndroidFreeLlm) window.AndroidFreeLlm.onUnifiedKey('');
      });
  } catch (e) {
    if (window.AndroidFreeLlm) window.AndroidFreeLlm.onUnifiedKey('');
  }
})();
"""
