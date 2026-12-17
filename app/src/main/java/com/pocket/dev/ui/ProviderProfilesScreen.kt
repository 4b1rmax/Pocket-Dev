package com.pocket.dev.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.dev.R
import com.pocket.dev.model.AgentKind
import com.pocket.dev.model.ProviderKind
import com.pocket.dev.model.ProviderProfile
import com.pocket.dev.model.ProviderProtocol
import com.pocket.dev.ui.theme.PocketOrange
import com.pocket.dev.ui.theme.PocketPrimary
import java.util.UUID

/**
 * Task 8 provider list: unlimited saved providers (ordered = failover order),
 * preset quick-add, custom provider form (name/base URL/model/headers/protocol),
 * edit / duplicate / delete / reorder (up-down buttons), active selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderProfilesScreen(
    profiles: List<ProviderProfile>,
    activeProfileId: String?,
    agentKind: AgentKind,
    onBack: () -> Unit,
    onAddProfile: (ProviderProfile) -> Unit,
    onUpdateProfile: (ProviderProfile) -> Unit,
    onRemoveProfile: (String) -> Unit,
    onReorder: (Int, Int) -> Unit,
    onSetActive: (String) -> Unit,
    onSaveWithKey: (ProviderProfile, String) -> Unit,
    onDuplicate: (ProviderProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    HandleSystemBack { onBack() }
    var showForm by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ProviderProfile?>(null) }
    var pendingDelete by remember { mutableStateOf<ProviderProfile?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.provider_profiles_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Text(
                stringResource(R.string.provider_profiles_subtitle),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            if (profiles.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(stringResource(R.string.provider_profiles_empty_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.provider_profiles_empty_desc),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                profiles.forEachIndexed { index, profile ->
                    ProviderProfileRow(
                        profile = profile,
                        isActive = profile.id == (activeProfileId ?: profiles.firstOrNull()?.id),
                        isFirst = index == 0,
                        isLast = index == profiles.lastIndex,
                        onSelect = { onSetActive(profile.id) },
                        onEdit = { editing = profile; showForm = true },
                        onDuplicate = { onDuplicate(profile) },
                        onDelete = { pendingDelete = profile },
                        onMoveUp = { onReorder(index, index - 1) },
                        onMoveDown = { onReorder(index, index + 1) },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }

            OutlinedButton(
                onClick = { editing = null; showForm = true },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.provider_add_provider))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.provider_profiles_presets),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            ProviderPreset.entries.chunked(2).forEach { rowPresets ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowPresets.forEach { preset ->
                        OutlinedButton(
                            onClick = { editing = preset.toProfile(); showForm = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(preset.title)
                        }
                    }
                    if (rowPresets.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
            }

            if (showForm) {
                Spacer(Modifier.height(8.dp))
                ProviderProfileForm(
                    initial = editing,
                    agentKind = agentKind,
                    onDismiss = { showForm = false; editing = null },
                    onSave = { profile, secret ->
                        onSaveWithKey(profile, secret)
                        if (editing == null) {
                            onAddProfile(profile)
                        } else {
                            onUpdateProfile(profile)
                        }
                        showForm = false
                        editing = null
                    },
                )
            }
        }
    }

    pendingDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.provider_delete_title, profile.displayName())) },
            text = { Text(stringResource(R.string.provider_delete_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveProfile(profile.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

private fun ProviderProfile.displayName(): String =
    name.ifBlank { kind.title }

@Composable
private fun ProviderProfileRow(
    profile: ProviderProfile,
    isActive: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onSelect() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isActive) 0.55f else 0.35f),
        ),
        border = BorderStroke(1.dp, if (isActive) PocketPrimary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(profile.displayName(), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        profile.resolvedProtocol.name.replace('_', ' '),
                        fontSize = 11.sp,
                        color = if (isActive) PocketPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        profile.model.ifBlank { stringResource(R.string.st_not_configured) },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isActive) {
                    Text(
                        stringResource(R.string.provider_active),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = PocketPrimary,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.action_edit), fontSize = 12.sp)
                }
                TextButton(onClick = onDuplicate) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.action_duplicate), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.action_duplicate), fontSize = 12.sp)
                }
                IconButton(onClick = onMoveUp, enabled = !isFirst) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.action_move_up))
                }
                IconButton(onClick = onMoveDown, enabled = !isLast) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.action_move_down))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Preset quick-adds from the Task 8 spec. Each fills the form with sensible defaults. */
private enum class ProviderPreset(
    val title: String,
    val kind: ProviderKind,
    val protocol: ProviderProtocol?,
    val baseUrl: String?,
    val model: String?,
) {
    ANTHROPIC("Anthropic", ProviderKind.ANTHROPIC, null, null, null),
    OPENROUTER("OpenRouter", ProviderKind.LLM_ROUTER, null, null, null),
    DEEPSEEK("DeepSeek", ProviderKind.DEEPSEEK, null, null, null),
    KIMI("Kimi", ProviderKind.KIMI, null, null, null),
    NVIDIA("NVIDIA", ProviderKind.NVIDIA_NIM, null, null, null),
    OLLAMA_LOCAL("Ollama / local", ProviderKind.CUSTOM, ProviderProtocol.OPENAI_CHAT, "http://10.0.2.2:11434/v1", "llama3.1"),
    ;

    fun toProfile(): ProviderProfile = ProviderProfile(
        kind = kind,
        name = if (kind == ProviderKind.CUSTOM) title else "",
        baseUrl = baseUrl ?: kind.defaultBaseUrl,
        model = model ?: kind.defaultModel,
        protocol = protocol,
        id = "provider-${UUID.randomUUID()}",
    )
}

@Composable
private fun ProviderProfileForm(
    initial: ProviderProfile?,
    agentKind: AgentKind,
    onDismiss: () -> Unit,
    onSave: (ProviderProfile, String) -> Unit,
) {
    var kind by rememberSaveable(initial?.kind) { mutableStateOf(initial?.kind ?: ProviderKind.CUSTOM) }
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var baseUrl by rememberSaveable(initial?.id, kind) { mutableStateOf(initial?.baseUrl ?: kind.defaultBaseUrl) }
    var model by rememberSaveable(initial?.id, kind) { mutableStateOf(initial?.model ?: kind.defaultModel) }
    var apiKey by rememberSaveable(initial?.id) { mutableStateOf("") }
    var customHeaders by rememberSaveable(initial?.id) { mutableStateOf(initial?.customHeaders.orEmpty()) }
    var protocolMenuExpanded by remember { mutableStateOf(false) }
    var protocol by rememberSaveable(initial?.id, kind) {
        mutableStateOf(initial?.resolvedProtocol ?: kind.protocol)
    }
    var error by remember { mutableStateOf<String?>(null) }
    val visibleKinds = remember(agentKind) { com.pocket.dev.model.providersForAgent(agentKind) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        border = BorderStroke(1.dp, PocketOrange),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (initial == null) stringResource(R.string.provider_add_provider) else stringResource(R.string.provider_edit_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                }
            }
            Spacer(Modifier.height(10.dp))

            // Kind selector (preset kinds + Custom)
            Text(stringResource(R.string.provider_kind_label), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            var kindMenu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { kindMenu = true }, modifier = Modifier.weight(1f)) {
                    Text(kind.title, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
                }
                DropdownMenu(expanded = kindMenu, onDismissRequest = { kindMenu = false }) {
                    visibleKinds.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.title) },
                            onClick = {
                                kind = option
                                if (initial == null || option != initial.kind) {
                                    if (!option.fixedBaseUrl) baseUrl = option.defaultBaseUrl
                                    model = option.defaultModel
                                    if (!option.fixedProtocol) protocol = option.protocol
                                }
                                kindMenu = false
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.provider_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            if (kind.fixedBaseUrl) {
                Text(kind.defaultBaseUrl, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(R.string.provider_base_url)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text(stringResource(R.string.provider_model_id)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text(stringResource(R.string.provider_api_key)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            if (initial != null && initial.hasSecret) {
                Text(
                    stringResource(R.string.provider_key_keep_hint),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = customHeaders,
                onValueChange = { customHeaders = it },
                label = { Text(stringResource(R.string.provider_custom_headers)) },
                modifier = Modifier.fillMaxWidth().height(84.dp),
            )
            Spacer(Modifier.height(8.dp))

            // Protocol selector — only meaningful for mutable kinds (Custom).
            if (!kind.fixedProtocol) {
                Text(stringResource(R.string.provider_protocol_label), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row {
                    OutlinedButton(onClick = { protocolMenuExpanded = true }, modifier = Modifier.weight(1f)) {
                        Text(protocol.name.replace('_', ' '), modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = protocolMenuExpanded, onDismissRequest = { protocolMenuExpanded = false }) {
                        listOf(ProviderProtocol.ANTHROPIC, ProviderProtocol.ANTHROPIC_GATEWAY, ProviderProtocol.OPENAI_CHAT, ProviderProtocol.OPENAI_RESPONSES, ProviderProtocol.OPENROUTER).forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.name.replace('_', ' ')) },
                                onClick = {
                                    protocol = option
                                    protocolMenuExpanded = false
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            error?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                Spacer(Modifier.size(8.dp))
                Button(onClick = {
                    val resolvedBaseUrl = if (kind.fixedBaseUrl) kind.defaultBaseUrl else baseUrl.trim()
                    val resolvedModel = model.trim()
                    if (!kind.fixedBaseUrl && resolvedBaseUrl.isBlank()) {
                        error = "Base URL is required"
                        return@Button
                    }
                    if (kind == ProviderKind.CUSTOM && resolvedModel.isBlank()) {
                        error = "Model is required for custom providers"
                        return@Button
                    }
                    val profile = ProviderProfile(
                        kind = kind,
                        name = name.trim(),
                        baseUrl = resolvedBaseUrl,
                        model = resolvedModel,
                        customHeaders = customHeaders.trim(),
                        protocol = if (kind.fixedProtocol) null else protocol,
                        id = initial?.id ?: "provider-${UUID.randomUUID()}",
                        openRouterProviderOrder = initial?.openRouterProviderOrder.orEmpty(),
                        openRouterAllowFallbacks = initial?.openRouterAllowFallbacks ?: true,
                    )
                    onSave(profile, apiKey.trim())
                }) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}
