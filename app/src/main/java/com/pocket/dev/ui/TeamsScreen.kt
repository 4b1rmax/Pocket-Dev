package com.pocket.dev.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.dev.R
import com.pocket.dev.model.SubagentStatus
import com.pocket.dev.model.Team
import com.pocket.dev.model.TeamSubagent
import com.pocket.dev.ui.theme.PocketPrimary
import com.pocket.dev.ui.theme.PocketSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Task 9 Teams (JCode only). The caller only shows this screen when JCode is installed.
 * Team list + create sheet (name / goal / 1–5 subagents) + live detail panel with one
 * row per subagent: name, current task, status dot and elapsed time (collapsible).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamsScreen(
    teams: List<Team>,
    activeTeamId: String?,
    teamReports: List<com.pocket.dev.model.RuntimeEvent.TeamWorkerReport>,
    onBack: () -> Unit,
    onCreateTeam: (String, String, Int) -> Unit,
    onStartTeam: (String) -> Unit,
    onStopTeam: (String) -> Unit,
    onDeleteTeam: (String) -> Unit,
    onSelectTeam: (String) -> Unit,
    onRefreshStatuses: () -> Unit,
) {
    HandleSystemBack { onBack() }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var expandedId by rememberSaveable(activeTeamId) { mutableStateOf(activeTeamId) }
    var nowTick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        onRefreshStatuses()
        while (true) {
            delay(1_000)
            nowTick = System.currentTimeMillis()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.padding(top = 8.dp),
                title = { Text(stringResource(R.string.teams_title), fontWeight = FontWeight.Bold) },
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.teams_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Button(
                    onClick = { showCreate = true },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.teams_new), fontWeight = FontWeight.SemiBold)
                }
            }
            if (teams.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            stringResource(R.string.teams_empty),
                            modifier = Modifier.padding(20.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(teams, key = { it.id }) { team ->
                TeamCard(
                    team = team,
                    expanded = expandedId == team.id,
                    nowMillis = nowTick,
                    reports = teamReports.filter { it.teamId == team.id },
                    onToggle = {
                        expandedId = if (expandedId == team.id) null else team.id
                        onSelectTeam(team.id)
                    },
                    onStart = { onStartTeam(team.id) },
                    onStop = { onStopTeam(team.id) },
                    onDelete = { onDeleteTeam(team.id) },
                )
            }
        }
    }

    if (showCreate) {
        TeamCreateDialog(
            onDismiss = { showCreate = false },
            onCreate = { name, goal, count ->
                onCreateTeam(name, goal, count)
                showCreate = false
            },
        )
    }
}

@Composable
private fun TeamCreateDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, Int) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var goal by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableIntStateOf(2) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.teams_new)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.teams_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = goal,
                    onValueChange = { goal = it },
                    label = { Text(stringResource(R.string.teams_goal)) },
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.teams_workers), style = MaterialTheme.typography.titleSmall)
                    Text(
                        count.toString(),
                        color = PocketPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                }
                Slider(
                    value = count.toFloat(),
                    onValueChange = { count = it.toInt().coerceIn(1, 5) },
                    valueRange = 1f..5f,
                    steps = 3,
                )
                Text(
                    stringResource(R.string.teams_workers_hint, count),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name.trim(), goal.trim(), count.coerceIn(1, 5)) },
                enabled = name.isNotBlank() && goal.isNotBlank(),
            ) { Text(stringResource(R.string.teams_create)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun TeamCard(
    team: Team,
    expanded: Boolean,
    nowMillis: Long,
    reports: List<com.pocket.dev.model.RuntimeEvent.TeamWorkerReport>,
    onToggle: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmStop by remember(team.id) { mutableStateOf(false) }
    var confirmDelete by remember(team.id) { mutableStateOf(false) }
    val running = team.subagents.any {
        it.status == SubagentStatus.RUNNING || it.status == SubagentStatus.QUEUED
    } && team.coordinatorSessionId != null
    val waitingForWorkers = team.coordinatorSessionId != null &&
        team.subagents.all { it.status == SubagentStatus.QUEUED } &&
        team.subagents.none { it.startedAtMillis > 0L }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(if (running) SubagentStatus.RUNNING else SubagentStatus.QUEUED)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(team.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        team.goal,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    stringResource(R.string.teams_progress, team.doneCount, team.subagentCount),
                    fontSize = 12.sp,
                    color = PocketSecondary,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(
                    R.string.teams_created,
                    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(team.createdAtMillis)),
                ),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (waitingForWorkers) {
                Text(
                    stringResource(R.string.teams_waiting_for_workers),
                    fontSize = 12.sp,
                    color = PocketPrimary,
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (running) SubagentStatus.RUNNING else SubagentStatus.QUEUED)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.teams_leader),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            team.coordinatorSessionId?.take(8)?.let { "· $it" } ?: "",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        )
                    }
                    team.subagents.forEach { worker ->
                        SubagentRow(worker, nowMillis)
                    }
                    if (reports.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.teams_reports),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        reports.takeLast(5).forEach { report ->
                            WorkerReportCard(report)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (running) {
                    OutlinedButton(
                        onClick = { confirmStop = true },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.teams_stop))
                    }
                } else {
                    Button(
                        onClick = onStart,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.teams_start))
                    }
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                }
            }
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(stringResource(R.string.teams_stop_title)) },
            text = { Text(stringResource(R.string.teams_stop_desc, team.name)) },
            confirmButton = {
                TextButton(onClick = { confirmStop = false; onStop() }) {
                    Text(stringResource(R.string.teams_stop))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.action_delete)) },
            text = { Text(stringResource(R.string.teams_delete_desc, team.name)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun SubagentRow(worker: TeamSubagent, nowMillis: Long) {
    var reportExpanded by remember(worker.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(worker.status)
            Spacer(Modifier.width(8.dp))
            Text(worker.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                formatElapsed(worker, nowMillis),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            )
        }
        if (worker.task.isNotBlank()) {
            Text(
                worker.task,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            stringResource(statusLabelRes(worker.status)),
            fontSize = 11.sp,
            color = statusColor(worker.status),
            fontWeight = FontWeight.SemiBold,
        )
        worker.report?.takeIf { it.isNotBlank() }?.let { report ->
            TextButton(onClick = { reportExpanded = !reportExpanded }) {
                Text(stringResource(if (reportExpanded) R.string.teams_report_hide else R.string.teams_report_show))
            }
            AnimatedVisibility(visible = reportExpanded) {
                Text(report, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun WorkerReportCard(report: com.pocket.dev.model.RuntimeEvent.TeamWorkerReport) {
    var expanded by remember(report.sessionId, report.workerName, report.task) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp).clickable { expanded = !expanded },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .background(
                            if (report.succeeded) PocketSecondary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.errorContainer,
                            RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        report.workerName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (report.succeeded) PocketSecondary else MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    report.task.ifBlank { stringResource(R.string.teams_worker_task) },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Text(report.report, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun StatusDot(status: SubagentStatus) {
    Box(
        modifier = Modifier
            .size(10.dp)
            .background(statusColor(status), CircleShape),
    )
}

@Composable
private fun statusColor(status: SubagentStatus): Color = when (status) {
    SubagentStatus.QUEUED -> MaterialTheme.colorScheme.onSurfaceVariant
    SubagentStatus.RUNNING -> PocketPrimary
    SubagentStatus.DONE -> PocketSecondary
    SubagentStatus.FAILED -> MaterialTheme.colorScheme.error
    SubagentStatus.STOPPED -> MaterialTheme.colorScheme.outline
}

private fun statusLabelRes(status: SubagentStatus): Int = when (status) {
    SubagentStatus.QUEUED -> R.string.teams_status_queued
    SubagentStatus.RUNNING -> R.string.teams_status_running
    SubagentStatus.DONE -> R.string.teams_status_done
    SubagentStatus.FAILED -> R.string.teams_status_failed
    SubagentStatus.STOPPED -> R.string.teams_status_stopped
}

private fun formatElapsed(worker: TeamSubagent, nowMillis: Long): String {
    if (worker.startedAtMillis <= 0L) return "—"
    val end = worker.finishedAtMillis ?: nowMillis
    val seconds = ((end - worker.startedAtMillis).coerceAtLeast(0L)) / 1_000L
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        hours > 0 -> "${hours}h ${minutes % 60}m"
        minutes > 0 -> "${minutes}m ${seconds % 60}s"
        else -> "${seconds}s"
    }
}
