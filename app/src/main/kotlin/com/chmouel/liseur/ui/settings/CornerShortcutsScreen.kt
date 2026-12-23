package com.chmouel.liseur.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.chmouel.liseur.R
import com.chmouel.liseur.data.settings.CornerPosition
import com.chmouel.liseur.data.settings.CornerShortcutAction
import com.chmouel.liseur.data.settings.CornerShortcuts
import com.chmouel.liseur.data.settings.CornerTrigger
import com.chmouel.liseur.ui.LiseurModalBottomSheet
import com.chmouel.liseur.ui.contentWidthCap
import com.chmouel.liseur.ui.settings.search.SettingsEntries
import com.chmouel.liseur.ui.settings.search.settingsAnchor
import com.chmouel.liseur.ui.windowWidth

private data class CornerPickerTarget(
    val corner: CornerPosition,
    val trigger: CornerTrigger,
    val current: CornerShortcutAction,
)

/**
 * Configures independent `Single-Tap`, `Long-Press`, and `Double-Tap` actions
 * across the 4 physical viewport corners. Device-local per ADR-0009.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CornerShortcutsScreen(
    shortcuts: CornerShortcuts,
    onSetShortcut: (CornerPosition, CornerTrigger, CornerShortcutAction) -> Unit,
    onResetDefaults: () -> Unit,
    onDisableAll: () -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val width = windowWidth()
    var pickerTarget by remember { mutableStateOf<CornerPickerTarget?>(null) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.settings_corner_shortcuts)) },
                navigationIcon = { PaneBackButton(onBack) },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = contentWidthCap(width))
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_corner_shortcuts_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .settingsAnchor(SettingsEntries.CornerShortcuts)
                        .padding(top = 8.dp, bottom = 8.dp),
                )
                Text(
                    text = stringResource(R.string.corner_shortcuts_long_press_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    text = stringResource(R.string.corner_shortcuts_double_tap_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )

                CornerPosition.entries.forEach { corner ->
                    var expanded by remember(corner) { mutableStateOf(corner == CornerPosition.TOP_LEFT || corner == CornerPosition.TOP_RIGHT) }
                    val binding = shortcuts.bindingFor(corner)
                    SettingsExpandableSection(
                        title = stringResource(corner.labelRes),
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                    ) {
                        Card(Modifier.fillMaxWidth()) {
                            Column {
                                CornerTrigger.entries.forEachIndexed { index, trigger ->
                                    if (index > 0) RowDivider()
                                    val action = binding.actionFor(trigger)
                                    ListItem(
                                        headlineContent = { Text(stringResource(trigger.labelRes)) },
                                        supportingContent = { Text(stringResource(action.labelRes)) },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        modifier = Modifier.clickable(role = Role.Button) {
                                            pickerTarget = CornerPickerTarget(corner, trigger, action)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onResetDefaults,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.corner_shortcuts_reset_defaults))
                    }
                    OutlinedButton(
                        onClick = onDisableAll,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.corner_shortcuts_disable_all))
                    }
                }
            }
        }
    }

    pickerTarget?.let { target ->
        LiseurModalBottomSheet(
            onDismissRequest = { pickerTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = "${stringResource(target.corner.labelRes)} · ${stringResource(target.trigger.labelRes)}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
                CornerShortcutAction.entries.forEach { option ->
                    val selected = option == target.current
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(option.labelRes),
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Unspecified,
                            )
                        },
                        leadingContent = {
                            RadioButton(selected = selected, onClick = null)
                        },
                        trailingContent = if (selected) {
                            { Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                        } else {
                            null
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = {
                                onSetShortcut(target.corner, target.trigger, option)
                                pickerTarget = null
                            },
                        ),
                    )
                }
            }
        }
    }
}

@get:StringRes
internal val CornerPosition.labelRes: Int
    get() = when (this) {
        CornerPosition.TOP_LEFT -> R.string.corner_position_top_left
        CornerPosition.TOP_RIGHT -> R.string.corner_position_top_right
        CornerPosition.BOTTOM_LEFT -> R.string.corner_position_bottom_left
        CornerPosition.BOTTOM_RIGHT -> R.string.corner_position_bottom_right
    }

@get:StringRes
internal val CornerTrigger.labelRes: Int
    get() = when (this) {
        CornerTrigger.SINGLE_TAP -> R.string.corner_trigger_single_tap
        CornerTrigger.LONG_PRESS -> R.string.corner_trigger_long_press
        CornerTrigger.DOUBLE_TAP -> R.string.corner_trigger_double_tap
    }

@get:StringRes
internal val CornerShortcutAction.labelRes: Int
    get() = when (this) {
        CornerShortcutAction.NONE -> R.string.corner_action_none
        CornerShortcutAction.OPEN_BOOKMARKS -> R.string.corner_action_open_bookmarks
        CornerShortcutAction.GO_TO_REFERENCE_BOOKMARK -> R.string.corner_action_go_to_reference
        CornerShortcutAction.PING_PONG_JUMP_BACK -> R.string.corner_action_ping_pong_jump_back
        CornerShortcutAction.HISTORY_BACK -> R.string.corner_action_history_back
        CornerShortcutAction.TOGGLE_BOOKMARK -> R.string.corner_action_toggle_bookmark
        CornerShortcutAction.OPEN_CONTENTS -> R.string.corner_action_open_contents
    }
