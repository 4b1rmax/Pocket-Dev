package com.pocket.dev.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.pocket.dev.model.providersForAgent
import com.pocket.dev.ui.theme.PocketPrimary
import java.util.UUID

/**
 * Provider list, laid out like the Antigem provider screen: one card for the
 * saved providers (active one first, "Use this" on the rest), a two-column
 * "Connect" grid of provider types, and a "Manual" card for custom endpoints.
 * Order still means failover order; reordering and duplicating live in the row menu.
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
    var formKind by rememberSaveable { mutableStateOf<ProviderKind?>(null) }
    var editing by remember { mutableStateOf<ProviderProfile?>(null) }
    var pendingDelete by remember { mutableStateOf<ProviderProfile?>(null) }
    val showForm = formKind != null || editing != null
    val activeId = activeProfileId ?: profiles.firstOrNull()?.id
    val accounts = ProviderSections.accounts(profiles)
    val groups = ProviderSections.groups(accounts)
    val manual = ProviderSections.manual(profiles)
    val connectKinds = remember(agentKind) { ProviderSections.connectKinds(agentKind) }

    fun openNew(kind: ProviderKind) {
        editing = null
        formKind = kind
    }

    fun closeForm() {
        editing = null
        formKind = null
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(top = 8.dp),
                navigationIcon = { ToolbarBackButton(onClick = onBack) },
                title = {
                    Column {
                        Text(
                            stringResource(R.string.provider_profiles_title),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            stringResource(R.string.provider_profiles_header_desc, profiles.size),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            ProviderSectionCard(
                title = stringResource(R.string.provider_section_your_providers),
                description = stringResource(R.string.provider_section_your_providers_desc),
            ) {
                if (accounts.isEmpty()) {
                    Text(
                        stringResource(R.string.provider_profiles_empty_desc),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                } else {
                    groups.forEachIndexed { groupIndex, (kind, groupProfiles) ->
                        if (groupIndex > 0) RowDivider()
                        ProviderGroupHeader(
                            kind = kind,
                            onAddAccount = { openNew(kind) },
                        )
                        groupProfiles.forEachIndexed { index, profile ->
                            if (index > 0) RowDivider()
                            ProviderRow(
                                profile = profile,
                                isActive = profile.id == activeId,
                                isFirst = index == 0,
                                isLast = index == groupProfiles.lastIndex,
                                onUse = { onSetActive(profile.id) },
                                onEdit = { formKind = null; editing = profile },
                                onDuplicate = { onDuplicate(profile) },
                                onDelete = { pendingDelete = profile },
                                onMoveUp = {
                                    groupProfiles.getOrNull(index - 1)?.let { target ->
                                        onReorder(profiles.indexOf(profile), profiles.indexOf(target))
                                    }
                                },
                                onMoveDown = {
                                    groupProfiles.getOrNull(index + 1)?.let { target ->
                                        onReorder(profiles.indexOf(profile), profiles.indexOf(target))
                                    }
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (connectKinds.isNotEmpty()) {
                ProviderSectionCard(
                    title = stringResource(R.string.provider_section_connect),
                    description = stringResource(R.string.provider_section_connect_desc),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                        connectKinds.chunked(2).forEachIndexed { rowIndex, rowKinds ->
                            if (rowIndex > 0) Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                rowKinds.forEach { kind ->
                                    ConnectTile(
                                        kind = kind,
                                        connected = profiles.any { it.kind == kind },
                                        onClick = { openNew(kind) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (rowKinds.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            ProviderSectionCard(
                title = stringResource(R.string.provider_section_manual),
                description = stringResource(R.string.provider_section_manual_desc),
            ) {
                manual.forEach { profile ->
                    RowDivider()
                    ManualRow(
                        profile = profile,
                        isActive = profile.id == activeId,
                        onUse = { onSetActive(profile.id) },
                        onEdit = { formKind = null; editing = profile },
                        onDelete = { pendingDelete = profile },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    onClick = { openNew(ProviderKind.CUSTOM) },
                    modifier = Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.provider_add_manually),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            if (showForm) {
                Spacer(Modifier.height(14.dp))
                ProviderProfileForm(
                    initial = editing,
                    agentKind = agentKind,
                    initialKind = formKind,
                    onDismiss = { closeForm() },
                    onSave = { profile, secret ->
                        onSaveWithKey(profile, secret)
                        if (editing == null) onAddProfile(profile) else onUpdateProfile(profile)
                        closeForm()
                    },
                )
            }
            Spacer(Modifier.height(20.dp))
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

/** Pure list shaping so the screen stays readable and the rules stay testable. */
internal object ProviderSections {
    /** Custom endpoints belong in "Manual"; every preset kind is a "Connect" account. */
    fun manual(profiles: List<ProviderProfile>): List<ProviderProfile> =
        profiles.filter { it.kind == ProviderKind.CUSTOM }

    /**
     * Saved accounts for "Your providers": everything except custom endpoints, which
     * are listed once in "Manual" so the same profile never shows up twice.
     */
    fun accounts(profiles: List<ProviderProfile>): List<ProviderProfile> =
        profiles.filterNot { it.kind == ProviderKind.CUSTOM }

    /**
     * Groups saved accounts by provider type, keeping the first-seen order so the
     * failover order inside a type is preserved. Antigem shows one "Add account"
     * row per type, which is exactly what the header of each group does here.
     */
    fun groups(profiles: List<ProviderProfile>): List<Pair<ProviderKind, List<ProviderProfile>>> =
        profiles.groupBy { it.kind }.map { (kind, list) -> kind to list }

    /**
     * Provider types offered in the Connect grid for this agent. Antigravity has no
     * provider list of its own, so the grid is hidden instead of showing dead tiles.
     */
    fun connectKinds(agentKind: AgentKind): List<ProviderKind> =
        providersForAgent(agentKind).filterNot { it == ProviderKind.CUSTOM }.distinct()
}

private fun ProviderProfile.displayName(): String = name.ifBlank { kind.title }

/** Green used for "connected / in use" affordances, matching the provider accents. */
private val ProviderInUseGreen = Color(0xFF34D399)

@Composable
private fun ProviderSectionCard(
    title: String,
    description: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(3.dp))
                Text(
                    description,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RowDivider()
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun ProviderGroupHeader(    kind: ProviderKind,
    onAddAccount: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            kind.localizedTitle(),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onAddAccount,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
        ) {
            Text(stringResource(R.string.provider_add_account), fontSize = 12.sp)
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
}

@Composable
private fun ProviderRow(
    profile: ProviderProfile,
    isActive: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onUse: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable { if (!isActive) onUse() }
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (isActive) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = if (isActive) ProviderInUseGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                profile.displayName(),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (isActive) stringResource(R.string.provider_in_use) else stringResource(R.string.provider_api_key_only),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!isActive) {
            TextButton(onClick = onUse, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) {
                Text(stringResource(R.string.provider_use_this), fontSize = 12.sp)
            }
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Filled.Edit,
                contentDescription = stringResource(R.string.action_edit),
                modifier = Modifier.size(17.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = stringResource(R.string.action_delete),
                modifier = Modifier.size(17.dp),
                tint = MaterialTheme.colorScheme.error,
            )
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(30.dp)) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.more_options),
                    modifier = Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_duplicate)) },
                    onClick = { menu = false; onDuplicate() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_move_up)) },
                    enabled = !isFirst,
                    onClick = { menu = false; onMoveUp() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_move_down)) },
                    enabled = !isLast,
                    onClick = { menu = false; onMoveDown() },
                )
            }
        }
    }
}

@Composable
private fun ManualRow(
    profile: ProviderProfile,
    isActive: Boolean,
    onUse: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { if (!isActive) onUse() }
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Cloud,
            contentDescription = null,
            tint = ProviderInUseGreen,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    profile.displayName(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isActive) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = stringResource(R.string.provider_active),
                        tint = ProviderInUseGreen,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                profileDetail(profile),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (profile.resolvedBaseUrl.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    profile.resolvedBaseUrl,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!isActive) {
            TextButton(onClick = onUse, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) {
                Text(stringResource(R.string.provider_use_this), fontSize = 12.sp)
            }
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Filled.Edit,
                contentDescription = stringResource(R.string.action_edit),
                modifier = Modifier.size(17.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = stringResource(R.string.action_delete),
                modifier = Modifier.size(17.dp),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** "Anthropic-compatible · claude-sonnet-4-6 · key saved" — one glance per row. */
@Composable
private fun profileDetail(profile: ProviderProfile): String {
    val protocol = protocolLabel(profile.resolvedProtocol)
    val model = profile.model.ifBlank { stringResource(R.string.st_not_configured) }
    val key = stringResource(
        if (profile.hasSecret) R.string.provider_key_saved else R.string.provider_key_missing,
    )
    return "$protocol · $model · $key"
}

/** Human names for the wire protocols, matching the wording used by the presets. */
@Composable
internal fun protocolLabel(protocol: ProviderProtocol): String = stringResource(
    when (protocol) {
        ProviderProtocol.CLAUDE_LOGIN -> R.string.provider_protocol_claude_login
        ProviderProtocol.ANTHROPIC -> R.string.provider_protocol_anthropic
        ProviderProtocol.ANTHROPIC_GATEWAY -> R.string.provider_protocol_anthropic_compatible
        ProviderProtocol.OPENROUTER -> R.string.provider_protocol_openrouter
        ProviderProtocol.OPENAI_RESPONSES -> R.string.provider_protocol_openai_responses
        ProviderProtocol.OPENAI_CHAT -> R.string.provider_protocol_openai_chat
        ProviderProtocol.FREELLM_API -> R.string.provider_protocol_freellmapi
    },
)

@Composable
private fun ConnectTile(
    kind: ProviderKind,
    connected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(
            1.dp,
            if (connected) ProviderInUseGreen.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(ProviderInUseGreen.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Login,
                    contentDescription = null,
                    tint = ProviderInUseGreen,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        kind.localizedTitle(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (connected) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = stringResource(R.string.provider_connected),
                            tint = ProviderInUseGreen,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    if (connected) {
                        stringResource(R.string.provider_connected_tap_more)
                    } else {
                        kind.localizedSubtitle()
                    },
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProviderProfileForm(
    initial: ProviderProfile?,
    agentKind: AgentKind,
    initialKind: ProviderKind?,
    onDismiss: () -> Unit,
    onSave: (ProviderProfile, String) -> Unit,
) {
    val seed = initial?.kind ?: initialKind ?: ProviderKind.CUSTOM
    var kind by rememberSaveable(initial?.id, seed) { mutableStateOf(seed) }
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
    // Custom is always offered (Manual card); agents without their own provider list
    // (Antigravity) therefore get just Custom instead of an empty dropdown.
    val visibleKinds = remember(agentKind) {
        (providersForAgent(agentKind) + ProviderKind.CUSTOM).distinct()
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, PocketPrimary.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (initial == null) stringResource(R.string.provider_add_provider) else stringResource(R.string.provider_edit_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                }
            }
            Spacer(Modifier.height(8.dp))

            // Kind selector (preset kinds + Custom)
            Text(stringResource(R.string.provider_kind_label), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            var kindMenu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { kindMenu = true }, modifier = Modifier.weight(1f)) {
                    Text(kind.localizedTitle(), modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
                }
                DropdownMenu(expanded = kindMenu, onDismissRequest = { kindMenu = false }) {
                    visibleKinds.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.localizedTitle()) },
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
