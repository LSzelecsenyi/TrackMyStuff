package app.mymusclemap.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import app.mymusclemap.R
import app.mymusclemap.data.repository.CycleTemplateOption
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.schedule.CycleSlot
import app.mymusclemap.domain.schedule.ScheduleNameError
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.ui.components.SegmentedControl
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.AppTypeTokens

internal const val SCHEDULE_EDITOR_ROOT = "schedule-editor-root"
internal const val SCHEDULE_EDITOR_NAME = "schedule-editor-name"
internal const val SCHEDULE_EDITOR_SAVE = "schedule-editor-save"
internal const val SCHEDULE_EDITOR_BACK = "schedule-editor-back"
internal const val SCHEDULE_EDITOR_EMPTY = "schedule-editor-empty"
internal const val SCHEDULE_EDITOR_COPY = "schedule-editor-copy"
internal const val SCHEDULE_EDITOR_UPGRADE = "schedule-editor-upgrade"
internal const val SCHEDULE_EDITOR_GEOMETRY = "schedule-editor-geometry"

internal fun scheduleEditorModeTag(mode: ScheduleCycleMode): String = "schedule-editor-mode-${mode.name}"
internal fun scheduleEditorDayTag(dayIndex: Int): String = "schedule-editor-day-$dayIndex"
internal fun scheduleEditorAddTag(dayIndex: Int): String = "schedule-editor-add-$dayIndex"
internal fun scheduleEditorSlotTag(key: Long): String = "schedule-editor-slot-$key"

@Composable
fun ScheduleCycleEditorScreen(
    state: CycleEditorUiState,
    onNameChange: (String) -> Unit,
    onMode: (ScheduleCycleMode) -> Unit,
    onStepLength: (Int) -> Unit,
    onShowWeekB: (Boolean) -> Unit,
    onCopyWeek: () -> Unit,
    onAdd: (Int) -> Unit,
    onRemove: (Long) -> Unit,
    onReplace: (Long) -> Unit,
    onMove: (Long, Int) -> Unit,
    onMoveDay: (Long, Int) -> Unit,
    onPickTemplate: (Long) -> Unit,
    onDismissPicker: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    onConfirmLeave: () -> Unit,
    onDismissLeave: () -> Unit,
    onConfirmTruncate: () -> Unit,
    onDismissTruncate: () -> Unit,
    onConfirmWeekReplace: () -> Unit,
    onDismissWeekReplace: () -> Unit,
    onDismissGeometry: () -> Unit,
    onMessageConsumed: () -> Unit,
    onExplorePro: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        val label = when (message) {
            CycleEditorMessage.Saved -> R.string.schedule_editor_saved
            CycleEditorMessage.ReadOnly -> R.string.schedules_read_only
            CycleEditorMessage.Missing -> R.string.schedules_missing
        }
        snackbarHostState.showSnackbar(resources.getString(label))
        onMessageConsumed()
    }
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag(SCHEDULE_EDITOR_ROOT),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        if (state.loading) {
            return@Scaffold
        }
        if (state.missing) {
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(AppDimens.screenPadding)
            ) {
                EditorHeader(canSave = false, onBack = onBack, onSave = onSave)
                Text(
                    text = stringResource(R.string.schedules_missing),
                    style = AppTypeTokens.sectionSubtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }
        val days = visibleDays(state.draft, state.showingWeekB)
        LazyColumn(
            modifier = Modifier
                .padding(innerPadding)
                .statusBarsPadding()
                .padding(horizontal = AppDimens.screenPadding)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
        ) {
            item {
                EditorHeader(canSave = state.canManage && state.dirty, onBack = onBack, onSave = onSave)
            }
            item {
                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    enabled = state.canManage,
                    singleLine = true,
                    label = { Text(stringResource(R.string.schedules_name_label)) },
                    supportingText = state.nameError?.let { error ->
                        { Text(stringResource(error.labelRes())) }
                    },
                    isError = state.nameError != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(SCHEDULE_EDITOR_NAME)
                )
            }
            if (!state.canManage) {
                item {
                    Column {
                        Text(
                            text = stringResource(R.string.schedules_read_only),
                            style = AppTypeTokens.statCaption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag(SCHEDULE_READ_ONLY)
                        )
                        TextButton(
                            onClick = onExplorePro,
                            modifier = Modifier
                                .defaultMinSize(minHeight = AppDimens.minTouch)
                                .testTag(SCHEDULE_EDITOR_UPGRADE)
                        ) {
                            Text(stringResource(R.string.timed_set_explore_pro))
                        }
                    }
                }
            }
            item {
                val modes = ScheduleCycleMode.entries
                if (!state.canManage) {
                    Text(
                        text = stringResource(state.draft.mode.editorLabelRes()),
                        style = AppTypeTokens.sectionTitle,
                        modifier = Modifier.testTag(scheduleEditorModeTag(state.draft.mode))
                    )
                } else {
                SegmentedControl(
                    options = modes.map { stringResource(it.editorLabelRes()) },
                    selectedIndex = modes.indexOf(state.draft.mode),
                    onSelected = { index -> onMode(modes[index]) },
                    optionTestTags = modes.map { scheduleEditorModeTag(it) },
                    compact = true
                )
                }
            }
            if (state.draft.mode == ScheduleCycleMode.CUSTOM) {
                item {
                    LengthControl(length = state.draft.lengthDays, enabled = state.canManage, onStep = onStepLength)
                }
            }
            if (state.draft.mode == ScheduleCycleMode.AB) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.itemGap)) {
                        SegmentedControl(
                            options = listOf(
                                stringResource(R.string.schedule_editor_week_a),
                                stringResource(R.string.schedule_editor_week_b)
                            ),
                            selectedIndex = if (state.showingWeekB) 1 else 0,
                            onSelected = { onShowWeekB(it == 1) },
                            compact = true
                        )
                        if (state.canManage) {
                            TextButton(
                                onClick = onCopyWeek,
                                modifier = Modifier.testTag(SCHEDULE_EDITOR_COPY)
                            ) {
                                Text(stringResource(R.string.schedule_editor_copy_week))
                            }
                        }
                    }
                }
            }
            if (state.draft.slots.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.schedule_editor_empty),
                        style = AppTypeTokens.sectionSubtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(SCHEDULE_EDITOR_EMPTY)
                    )
                }
            }
            items(days, key = { it }) { day ->
                DayEditor(
                    dayIndex = day,
                    label = dayLabel(state.draft.mode, day),
                    slots = state.draft.onDay(day),
                    canManage = state.canManage,
                    lengthDays = state.draft.lengthDays,
                    onAdd = { onAdd(day) },
                    onRemove = onRemove,
                    onReplace = onReplace,
                    onMove = onMove,
                    onMoveDay = onMoveDay
                )
            }
            item { Spacer(Modifier.height(AppDimens.scrollEndPadding)) }
        }
    }
    if (state.picker != null) {
        TemplatePickerDialog(
            templates = state.templates,
            onPick = onPickTemplate,
            onDismiss = onDismissPicker
        )
    }
    if (state.confirmLeave) {
        ConfirmDialog(
            title = stringResource(R.string.schedule_editor_leave_title),
            message = stringResource(R.string.schedule_editor_leave_message),
            confirm = stringResource(R.string.schedule_editor_leave_confirm),
            onConfirm = onConfirmLeave,
            onDismiss = onDismissLeave
        )
    }
    if (state.confirmTruncate) {
        ConfirmDialog(
            title = stringResource(R.string.schedule_editor_truncate_title),
            message = stringResource(R.string.schedule_editor_truncate_message, state.truncateSlots),
            confirm = stringResource(R.string.action_continue),
            onConfirm = onConfirmTruncate,
            onDismiss = onDismissTruncate
        )
    }
    if (state.confirmWeekReplace) {
        ConfirmDialog(
            title = stringResource(R.string.schedule_editor_copy_title),
            message = stringResource(R.string.schedule_editor_copy_message),
            confirm = stringResource(R.string.action_continue),
            onConfirm = onConfirmWeekReplace,
            onDismiss = onDismissWeekReplace
        )
    }
    if (state.geometryBlocked) {
        AlertDialog(
            onDismissRequest = onDismissGeometry,
            modifier = Modifier.testTag(SCHEDULE_EDITOR_GEOMETRY),
            title = { Text(stringResource(R.string.schedule_editor_geometry_title)) },
            text = { Text(stringResource(R.string.schedule_editor_geometry_message)) },
            confirmButton = {
                TextButton(onClick = onDismissGeometry) {
                    Text(stringResource(R.string.action_ok))
                }
            }
        )
    }
}

@Composable
private fun EditorHeader(canSave: Boolean, onBack: () -> Unit, onSave: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag(SCHEDULE_EDITOR_BACK)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_back)
            )
        }
        Text(
            text = stringResource(R.string.schedule_editor_title),
            style = AppTypeTokens.sectionTitle,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (canSave) {
            TextButton(onClick = onSave, modifier = Modifier.testTag(SCHEDULE_EDITOR_SAVE)) {
                Text(stringResource(R.string.schedule_editor_save))
            }
        }
    }
}

@Composable
private fun LengthControl(length: Int, enabled: Boolean, onStep: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.schedule_editor_length),
            style = AppTypeTokens.sectionTitle,
            modifier = Modifier.weight(1f)
        )
        if (enabled) {
            TextButton(onClick = { onStep(-1) }) {
                Text("−")
            }
        }
        Text(
            text = stringResource(R.string.schedule_editor_length_value, length),
            style = AppTypeTokens.statValue
        )
        if (enabled) {
            TextButton(onClick = { onStep(1) }) {
                Text("+")
            }
        }
    }
}

@Composable
private fun DayEditor(
    dayIndex: Int,
    label: String,
    slots: List<CycleSlot>,
    canManage: Boolean,
    lengthDays: Int,
    onAdd: () -> Unit,
    onRemove: (Long) -> Unit,
    onReplace: (Long) -> Unit,
    onMove: (Long, Int) -> Unit,
    onMoveDay: (Long, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(scheduleEditorDayTag(dayIndex)),
        verticalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
    ) {
        Text(text = label, style = AppTypeTokens.sectionTitle)
        if (slots.isEmpty()) {
            Text(
                text = stringResource(R.string.schedule_editor_empty_day),
                style = AppTypeTokens.statCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        slots.forEachIndexed { index, slot ->
            SlotRow(
                slot = slot,
                canManage = canManage,
                canUp = index > 0,
                canDown = index < slots.lastIndex,
                canPreviousDay = dayIndex > 0,
                canNextDay = dayIndex < lengthDays - 1,
                onRemove = { onRemove(slot.key) },
                onReplace = { onReplace(slot.key) },
                onMove = { direction -> onMove(slot.key, direction) },
                onMoveDay = { target -> onMoveDay(slot.key, target) },
                dayIndex = dayIndex
            )
        }
        if (canManage) {
            TextButton(
                onClick = onAdd,
                modifier = Modifier.testTag(scheduleEditorAddTag(dayIndex))
            ) {
                Text(stringResource(R.string.schedule_editor_add))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun SlotRow(
    slot: CycleSlot,
    canManage: Boolean,
    canUp: Boolean,
    canDown: Boolean,
    canPreviousDay: Boolean,
    canNextDay: Boolean,
    dayIndex: Int,
    onRemove: () -> Unit,
    onReplace: () -> Unit,
    onMove: (Int) -> Unit,
    onMoveDay: (Int) -> Unit
) {
    Column(modifier = Modifier.testTag(scheduleEditorSlotTag(slot.key))) {
        Text(
            text = if (slot.templateMissing) {
                stringResource(R.string.schedule_editor_missing_template)
            } else {
                slot.templateName
            },
            style = AppTypeTokens.sectionSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (slot.templateMissing && slot.templateName.isNotBlank()) {
            Text(
                text = slot.templateName,
                style = AppTypeTokens.statCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (canManage) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onMove(-1) }, enabled = canUp) {
                    Text(stringResource(R.string.schedule_editor_up))
                }
                TextButton(onClick = { onMove(1) }, enabled = canDown) {
                    Text(stringResource(R.string.schedule_editor_down))
                }
                TextButton(onClick = { onMoveDay(dayIndex - 1) }, enabled = canPreviousDay) {
                    Text(stringResource(R.string.schedule_editor_previous_day))
                }
                TextButton(onClick = { onMoveDay(dayIndex + 1) }, enabled = canNextDay) {
                    Text(stringResource(R.string.schedule_editor_next_day))
                }
            }
            Row {
                TextButton(onClick = onReplace) {
                    Text(stringResource(R.string.schedule_editor_replace))
                }
                TextButton(onClick = onRemove) {
                    Text(stringResource(R.string.schedule_editor_remove))
                }
            }
        }
    }
}

@Composable
private fun TemplatePickerDialog(
    templates: List<CycleTemplateOption>,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.schedule_editor_pick_title)) },
        text = {
            if (templates.isEmpty()) {
                Text(stringResource(R.string.schedule_editor_no_templates))
            } else {
                Column(modifier = Modifier.defaultMinSize(minHeight = AppDimens.minTouch)) {
                    templates.forEach { template ->
                        TextButton(
                            onClick = { onPick(template.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("schedule-editor-template-${template.id}")
                        ) {
                            Text(
                                text = template.name,
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirm) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun dayLabel(mode: ScheduleCycleMode, dayIndex: Int): String {
    if (mode == ScheduleCycleMode.CUSTOM) {
        return stringResource(R.string.schedule_editor_day, dayIndex + 1)
    }
    val weekday = dayIndex % ScheduleCycleMode.WEEKLY_LENGTH_DAYS
    val labels = listOf(
        R.string.schedule_editor_monday,
        R.string.schedule_editor_tuesday,
        R.string.schedule_editor_wednesday,
        R.string.schedule_editor_thursday,
        R.string.schedule_editor_friday,
        R.string.schedule_editor_saturday,
        R.string.schedule_editor_sunday
    )
    return stringResource(labels[weekday])
}

private fun visibleDays(draft: CycleDraft, weekB: Boolean): List<Int> {
    return when {
        draft.mode == ScheduleCycleMode.AB && weekB -> (7 until 14).toList()
        draft.mode == ScheduleCycleMode.AB -> (0 until 7).toList()
        else -> (0 until draft.lengthDays).toList()
    }
}

private fun ScheduleCycleMode.editorLabelRes(): Int {
    return when (this) {
        ScheduleCycleMode.WEEKLY -> R.string.schedules_cycle_weekly
        ScheduleCycleMode.AB -> R.string.schedules_cycle_ab
        ScheduleCycleMode.CUSTOM -> R.string.schedules_cycle_custom
    }
}

private fun ScheduleNameError.labelRes(): Int {
    return when (this) {
        ScheduleNameError.Blank -> R.string.schedules_name_blank
        ScheduleNameError.TooLong -> R.string.schedules_name_too_long
    }
}
