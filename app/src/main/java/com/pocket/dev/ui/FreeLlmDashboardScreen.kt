package com.pocket.dev.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.dev.R
import com.pocket.dev.freellmapi.BUILT_IN_FREE_PLATFORMS
import com.pocket.dev.freellmapi.FREE_LLM_ADMIN_EMAIL
import com.pocket.dev.freellmapi.FreeLlmServerManager
import com.pocket.dev.freellmapi.FreeLlmService
import com.pocket.dev.network.FreeLlmAdminClient
import com.pocket.dev.network.FreeLlmKeyRow
import com.pocket.dev.network.FreeLlmPlatformOption
import com.pocket.dev.network.FreeLlmUsageSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Native FreeLLMAPI dashboard (no web dashboard needed): gateway start/stop,
 * the unified agent key, built-in free providers, and the user's own keys.
 * Talks to the stock server's admin API on 127.0.0.1:3001.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreeLlmDashboardScreen(
    onBack: () -> Unit,
    onSaveUnifiedKey: (String) -> Unit,
) {
    HandleSystemBack { onBack() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val manager = remember { FreeLlmServerManager(context) }
    val client = remember { FreeLlmAdminClient(context) }

    var loading by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf(false) }
    var keys by remember { mutableStateOf<List<FreeLlmKeyRow>>(emptyList()) }
    var platforms by remember { mutableStateOf<List<FreeLlmPlatformOption>>(emptyList()) }
    var unifiedKey by remember { mutableStateOf<String?>(null) }
    var usage by remember { mutableStateOf<FreeLlmUsageSummary?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var showPassword by remember { mutableStateOf(false) }
    var unifiedSaved by remember { mutableStateOf(false) }

    suspend fun refresh() {
        running = manager.healthCheck()
        if (running) {
            keys = client.listKeys()
            if (platforms.isEmpty()) platforms = client.listPlatforms()
            unifiedKey = client.unifiedKey()
            usage = client.usage()
        } else {
            keys = emptyList()
            unifiedKey = null
            usage = null
        }
        loading = false
    }

    LaunchedEffect(Unit) { refresh() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(top = 8.dp),
                navigationIcon = { ToolbarBackButton(onClick = onBack) },
                title = {
                    Column {
                        Text(stringResource(R.string.freellm_dashboard_title), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.freellm_dashboard_subtitle), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DashboardCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(10.dp).background(
                                if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                CircleShape,
                            ),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(if (running) R.string.freellm_gateway_running else R.string.freellm_gateway_stopped),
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
                            onClick = {
                                loading = true
                                manager.setEnabled(true)
                                FreeLlmService.start(context)
                                scope.launch {
                                    manager.awaitHealthy(attempts = 30)
                                    refresh()
                                }
                            },
                            enabled = !running && !loading,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.freellm_start)) }
                        OutlinedButton(
                            onClick = {
                                manager.setEnabled(false)
                                FreeLlmService.stop(context)
                                running = false
                                keys = emptyList()
                                unifiedKey = null
                            },
                            enabled = running,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.freellm_stop)) }
                    }
                    if (!manager.isServerInstalled()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.freellm_unreachable),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Text(stringResource(R.string.freellm_admin_email), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(FREE_LLM_ADMIN_EMAIL, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.freellm_admin_password), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (showPassword) manager.adminPassword() else "••••••••••••••••",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                            )
                        }
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null,
                            )
                        }
                        IconButton(onClick = { clipboard.setText(AnnotatedString(manager.adminPassword())) }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                        }
                    }
                }
            }

            if (loading) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (!running) {
                item {
                    DashboardCard {
                        Text(stringResource(R.string.freellm_unreachable), fontSize = 13.sp)
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { loading = true; scope.launch { refresh() } }) {
                            Text(stringResource(R.string.freellm_retry))
                        }
                    }
                }
            } else {
                item {
                    DashboardCard {
                        Text(stringResource(R.string.freellm_unified_key), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                        val keyText = unifiedKey
                        if (keyText.isNullOrBlank()) {
                            Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    maskUnifiedKey(keyText),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { clipboard.setText(AnnotatedString(keyText)) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    onSaveUnifiedKey(keyText)
                                    unifiedSaved = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.freellm_use_for_agent)) }
                            if (unifiedSaved) {
                                Spacer(Modifier.height(6.dp))
                                Text(stringResource(R.string.freellm_unified_saved), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }

                usage?.let { summary ->
                    item {
                        DashboardCard {
                            Text(
                                stringResource(R.string.freellm_usage),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                UsageStat(
                                    value = summary.totalRequests.toString(),
                                    label = stringResource(R.string.freellm_usage_requests),
                                    modifier = Modifier.weight(1f),
                                )
                                UsageStat(
                                    value = "${summary.successRate}%",
                                    label = stringResource(R.string.freellm_usage_success),
                                    modifier = Modifier.weight(1f),
                                )
                                UsageStat(
                                    value = "${summary.avgLatencyMs} ms",
                                    label = stringResource(R.string.freellm_usage_latency),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                stringResource(
                                    R.string.freellm_usage_tokens,
                                    summary.totalInputTokens,
                                    summary.totalOutputTokens,
                                ),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(R.string.freellm_usage_lifetime, summary.lifetimeTotalRequests),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item {
                    Text(
                        stringResource(R.string.freellm_providers),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
                items(keys, key = { it.id }) { row ->
                    val platformName = platforms.firstOrNull { it.platform == row.platform }?.name ?: row.platform
                    val builtIn = row.platform in BUILT_IN_FREE_PLATFORMS
                    DashboardCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(platformName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    if (builtIn) {
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                stringResource(R.string.freellm_built_in),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    listOfNotNull(
                                        row.label.ifBlank { null },
                                        row.maskedKey.ifBlank { null },
                                        row.status.ifBlank { null },
                                        if (row.modelsAvailable > 0) {
                                            context.getString(R.string.freellm_models_count, row.modelsAvailable)
                                        } else null,
                                    ).joinToString(" · "),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = row.enabled,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        client.setPlatformEnabled(row.platform, enabled)
                                        refresh()
                                    }
                                },
                            )
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        client.deleteKey(row.id)
                                        refresh()
                                    }
                                },
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                item {
                    AddProviderKeyForm(
                        platforms = platforms.filter { it.kind == "chat" },
                        onAdd = { platform, key, label ->
                            scope.launch {
                                val ok = client.addKey(platform, key, label)
                                message = context.getString(if (ok) R.string.freellm_added else R.string.freellm_add_failed)
                                if (ok) refresh()
                            }
                        },
                    )
                    message?.let { text ->
                        Spacer(Modifier.height(8.dp))
                        Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private fun maskUnifiedKey(key: String): String =
    if (key.length <= 14) "••••••••" else key.take(10) + "••••" + key.takeLast(4)

@Composable
private fun UsageStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DashboardCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddProviderKeyForm(
    platforms: List<FreeLlmPlatformOption>,
    onAdd: (platform: String, key: String, label: String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<FreeLlmPlatformOption?>(null) }
    var apiKey by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }

    DashboardCard {
        Text(stringResource(R.string.freellm_add_provider), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
            OutlinedTextField(
                value = selected?.name ?: "",
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.freellm_platform)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(),
                singleLine = true,
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                platforms.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.name) },
                        onClick = {
                            selected = option
                            expanded = false
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = {
                Text(
                    if (selected?.keyless == true) stringResource(R.string.freellm_api_key_optional)
                    else stringResource(R.string.provider_api_key),
                )
            },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text(stringResource(R.string.freellm_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                val platform = selected?.platform ?: return@Button
                onAdd(platform, apiKey.trim(), label.trim())
                apiKey = ""
                label = ""
            },
            enabled = selected != null && (apiKey.isNotBlank() || selected?.keyless == true),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.freellm_add)) }
    }
}
