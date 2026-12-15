package com.pocket.dev.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocket.dev.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ConsoleBackground = Color(0xFF0A0A0F)
private val ConsolePrompt = Color(0xFF22D3EE)
private val ConsoleCommand = Color(0xFFF0F6FC)
private val ConsoleOutput = Color(0xFFC9D1D9)
private val ConsoleMuted = Color(0xFF6E7681)

/**
 * Read-only console for the commands the agent runs.
 *
 * There is intentionally no input field: the phone keyboard never opens here and the user
 * cannot type commands. Stopping and clearing are the only user actions.
 */
@Composable
fun TerminalScreen(
    lines: List<TerminalOutputLine>,
    isRunning: Boolean,
    projectName: String,
    agentName: String,
    liveOutput: String = "",
    currentCommand: String? = null,
    onClear: () -> Unit,
    onStop: (() -> Unit)? = null,
) {
    val scrollState = rememberScrollState()
    val clipboard = LocalClipboardManager.current

    val scope = rememberCoroutineScope()
    var startedAtMillis by remember { mutableStateOf<Long?>(null) }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isRunning) {
        if (isRunning) {
            if (startedAtMillis == null) startedAtMillis = System.currentTimeMillis()
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(1000)
            }
        } else {
            startedAtMillis = null
        }
    }
    val elapsedLabel = startedAtMillis?.let { formatElapsedMillis(nowMillis - it) }

    // Follow the live end unless the user scrolled up to read something.
    val followedToBottom by remember {
        derivedStateOf { scrollState.maxValue - scrollState.value < 250 }
    }
    LaunchedEffect(lines.size, liveOutput.length, currentCommand) {
        if (followedToBottom) scrollState.scrollTo(scrollState.maxValue)
    }

    val plainText = remember(lines, liveOutput, currentCommand) {
        buildString {
            lines.forEach { line ->
                append("$ ").append(line.command).append('\n')
                if (line.output.isNotEmpty()) append(line.output).append('\n')
            }
            if (currentCommand != null && isRunning) append("$ ").append(currentCommand).append('\n')
            if (liveOutput.isNotBlank()) append(liveOutput).append('\n')
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(ConsolePrompt.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Terminal, null, tint = ConsolePrompt, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "$projectName · ${stringResource(R.string.ws_terminal_session)}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    text = listOfNotNull(agentName.takeIf { it.isNotBlank() }, elapsedLabel ?: stringResource(R.string.ws_terminal_idle))
                        .joinToString(" · "),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (isRunning && onStop != null) TerminalStopChip(onClick = onStop)
            IconButton(
                onClick = { clipboard.setText(AnnotatedString(plainText)) },
                enabled = plainText.isNotBlank(),
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.ws_terminal_copy_all),
                    modifier = Modifier.size(17.dp),
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.ws_terminal_clear_output),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().background(ConsoleBackground)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (lines.isEmpty() && liveOutput.isBlank() && !isRunning) {
                            Text(
                                stringResource(R.string.workspace_terminal_ready),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = ConsoleMuted,
                            )
                        }
                        lines.forEach { line ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                CommandLine(line.command)
                                if (line.output.isNotEmpty()) {
                                    Text(
                                        text = sanitizeTerminalOutput(line.output),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = if (line.exitCode != 0) MaterialTheme.colorScheme.error else ConsoleOutput,
                                    )
                                }
                            }
                        }
                        if (currentCommand != null && isRunning) CommandLine(currentCommand)
                        if (liveOutput.isNotBlank()) {
                            Text(
                                text = sanitizeTerminalOutput(liveOutput).trimEnd(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = ConsoleOutput,
                            )
                        }
                        if (isRunning) {
                            Text(
                                text = "▍",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = ConsolePrompt,
                            )
                        }
                    }
                }
            }
            if (!followedToBottom) {
                Surface(
                    onClick = { scope.launch { scrollState.scrollTo(scrollState.maxValue) } },
                    shape = CircleShape,
                    color = Color(0xFF1C1929),
                    contentColor = ConsolePrompt,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 13.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.ws_terminal_jump_to_bottom), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandLine(command: String) {
    val text = remember(command) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = ConsolePrompt, fontWeight = FontWeight.Bold)) { append("$ ") }
            withStyle(SpanStyle(color = ConsoleCommand, fontWeight = FontWeight.SemiBold)) { append(command) }
        }
    }
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    )
}

private fun formatElapsedMillis(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes > 0) "${minutes}m ${seconds.toString().padStart(2, '0')}s" else "${seconds}s"
}

// Small stop pill shown in the console header while a command is running.
@Composable
private fun TerminalStopChip(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.chat_stop), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
