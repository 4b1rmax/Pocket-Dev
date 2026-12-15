package com.pocket.dev.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pocket.dev.R

/**
 * Standard back affordances for every non-root screen (design v2):
 * a toolbar back button plus the matching system-back handling.
 *
 * Root screens (Projects/Home) must NOT use these — there is nowhere to go back to.
 */

/** Toolbar back arrow for `TopAppBar.navigationIcon`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolbarBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.action_back)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        IconButton(onClick = onClick) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * System-back handling paired with [ToolbarBackButton]. Compose handlers run
 * LIFO, so a screen closer to the top of the back stack (composed later) wins
 * over the root host handler while it is enabled.
 */
@Composable
fun HandleSystemBack(enabled: Boolean = true, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}
