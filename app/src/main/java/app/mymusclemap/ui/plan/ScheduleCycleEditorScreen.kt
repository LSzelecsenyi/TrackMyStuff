package app.mymusclemap.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mymusclemap.R
import app.mymusclemap.data.repository.CycleTemplateOption
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.schedule.CycleDrafts
import app.mymusclemap.domain.schedule.CycleMoveChoices
import app.mymusclemap.domain.schedule.CycleSlot
import app.mymusclemap.domain.schedule.ScheduleNameError
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.ui.components.SegmentedControl
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.AppShapeTokens
import app.mymusclemap.ui.theme.AppTypeTokens

internal const val SCHEDULE_EDITOR_ROOT = "schedule-editor-root"
internal const val SCHEDULE_EDITOR_LIST = "schedule-editor-list"
internal const val SCHEDULE_EDITOR_NAME = "schedule-editor-name"
internal const val SCHEDULE_EDITOR_SAVE = "schedule-editor-save"
internal const val SCHEDULE_EDITOR_ACTIVE_UPDATE = "schedule-editor-active-update"
internal const val SCHEDULE_EDITOR_ACTIVE_CONFIRM = "schedule-editor-active-confirm"
internal const val SCHEDULE_EDITOR_ACTIVE_KEEP = "schedule-editor-active-keep"
internal const val SCHEDULE_EDITOR_BACK = "schedule-editor-back"
internal const val SCHEDULE_EDITOR_EMPTY = "schedule-editor-empty"
internal const val SCHEDULE_EDITOR_COPY = "schedule-editor-copy"
internal const val SCHEDULE_EDITOR_UPGRADE = "schedule-editor-upgrade"
internal const val SCHEDULE_EDITOR_GEOMETRY = "schedule-editor-geometry"

internal fun scheduleEditorModeTag(mode: ScheduleCycleMode): String = "schedule-editor-mode-${mode.name}"
internal fun scheduleEditorDayTag(dayIndex: Int): String = "schedule-editor-day-$dayIndex"
internal fun scheduleEditorAddTag(dayIndex: Int): String = "schedule-editor-add-$dayIndex"
internal fun scheduleEditorSlotTag(key: Long): String = "schedule-editor-slot-$key"
internal fun scheduleEditorMoveTag(key: Long): String = "schedule-editor-move-$key"
internal fun scheduleEditorReplaceTag(key: Long): String = "schedule-editor-replace-$key"
internal fun scheduleEditorRemoveTag(key: Long): String = "schedule-editor-remove-$key"
internal fun scheduleEditorMoveUpTag(key: Long): String = "schedule-editor-move-up-$key"
internal fun scheduleEditorMoveDownTag(key: Long): String = "schedule-editor-move-down-$key"
internal fun scheduleEditorMovePreviousTag(key: Long): String = "schedule-editor-move-previous-$key"
internal fun scheduleEditorMoveNextTag(key: Long): String = "schedule-editor-move-next-$key"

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
    onConfirmActiveUpdate: () -> Unit = {},
    onDismissActiveUpdate: () -> Unit = {},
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
                .fillMaxSize()
                .testTag(SCHEDULE_EDITOR_LIST),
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
                    draft = state.draft,
                    dayIndex = day,
                    label = dayLabel(state.draft.mode, day),
                    canManage = state.canManage,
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
            dismiss = stringResource(R.string.action_cancel),
            onConfirm = onConfirmLeave,
            onDismiss = onDismissLeave
        )
    }
    if (state.confirmTruncate) {
        ConfirmDialog(
            title = stringResource(R.string.schedule_editor_truncate_title),
            message = stringResource(R.string.schedule_editor_truncate_message, state.truncateSlots),
            confirm = stringResource(R.string.action_continue),
            dismiss = stringResource(R.string.action_cancel),
            onConfirm = onConfirmTruncate,
            onDismiss = onDismissTruncate
        )
    }
    if (state.confirmWeekReplace) {
        ConfirmDialog(
            title = stringResource(R.string.schedule_editor_copy_title),
            message = stringResource(R.string.schedule_editor_copy_message),
            confirm = stringResource(R.string.action_continue),
            dismiss = stringResource(R.string.action_cancel),
            onConfirm = onConfirmWeekReplace,
            onDismiss = onDismissWeekReplace
        )
    }
    if (state.confirmActiveUpdate) {
        ConfirmDialog(
            title = stringResource(R.string.schedule_editor_active_update_title),
            message = stringResource(R.string.schedule_editor_active_update_message),
            confirm = stringResource(R.string.schedule_editor_active_update_confirm),
            dismiss = stringResource(R.string.schedule_editor_active_update_keep),
            onConfirm = onConfirmActiveUpdate,
            onDismiss = onDismissActiveUpdate,
            dialogTag = SCHEDULE_EDITOR_ACTIVE_UPDATE,
            confirmTag = SCHEDULE_EDITOR_ACTIVE_CONFIRM,
            dismissTag = SCHEDULE_EDITOR_ACTIVE_KEEP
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
    draft: CycleDraft,
    dayIndex: Int,
    label: String,
    canManage: Boolean,
    onAdd: () -> Unit,
    onRemove: (Long) -> Unit,
    onReplace: (Long) -> Unit,
    onMove: (Long, Int) -> Unit,
    onMoveDay: (Long, Int) -> Unit
) {
    val slots = draft.onDay(dayIndex)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(scheduleEditorDayTag(dayIndex)),
        verticalArrangement = Arrangement.spacedBy(AppDimens.headerStackGap)
    ) {
        Text(
            text = label,
            style = AppTypeTokens.statSecondary.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        if (slots.isEmpty()) {
            Text(
                text = stringResource(R.string.schedule_editor_empty_day),
                style = AppTypeTokens.statCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        slots.forEach { slot ->
            key(slot.key) {
                WorkoutCard(
                    slot = slot,
                    choices = CycleDrafts.moveChoices(draft, slot.key),
                    single = slots.size == 1,
                    canManage = canManage,
                    onRemove = { onRemove(slot.key) },
                    onReplace = { onReplace(slot.key) },
                    onMove = { direction -> onMove(slot.key, direction) },
                    onMoveDay = { target -> onMoveDay(slot.key, target) }
                )
            }
        }
        if (canManage) {
            TextButton(
                onClick = onAdd,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppDimens.minTouch)
                    .testTag(scheduleEditorAddTag(dayIndex)),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(AppDimens.headerStackGap))
                Text(stringResource(R.string.schedule_editor_add))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun WorkoutCard(
    slot: CycleSlot,
    choices: CycleMoveChoices,
    single: Boolean,
    canManage: Boolean,
    onRemove: () -> Unit,
    onReplace: () -> Unit,
    onMove: (Int) -> Unit,
    onMoveDay: (Int) -> Unit
) {
    val title = slotTitle(slot)
    var menuOpen by remember(slot.key) { mutableStateOf(false) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(scheduleEditorSlotTag(slot.key)),
        shape = AppShapeTokens.compact,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (canManage) {
                                    Modifier
                                        .defaultMinSize(minHeight = AppDimens.minTouch)
                                        .clickable(onClick = onReplace)
                                        .testTag(scheduleEditorReplaceTag(slot.key))
                                } else {
                                    Modifier
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = AppTypeTokens.sectionTitle,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (canManage) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = stringResource(R.string.schedule_editor_change, title),
                                modifier = Modifier
                                    .padding(start = AppDimens.headerStackGap)
                                    .size(16.dp),
                                tint = quiet
                            )
                        }
                    }
                    if (slot.templateMissing && slot.templateName.isNotBlank()) {
                        Text(
                            text = slot.templateName,
                            style = AppTypeTokens.statCaption,
                            color = quiet
                        )
                    }
                    if (canManage) {
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = AppDimens.minTouch)
                                .clickable(onClick = onRemove)
                                .testTag(scheduleEditorRemoveTag(slot.key)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.schedule_editor_delete_named, title),
                                modifier = Modifier.size(18.dp),
                                tint = quiet
                            )
                            Spacer(Modifier.width(AppDimens.headerStackGap))
                            Text(
                                text = stringResource(R.string.schedule_editor_delete),
                                style = AppTypeTokens.statSecondary,
                                color = quiet
                            )
                        }
                    }
                }
                if (canManage && single && (choices.previousDay || choices.nextDay)) {
                    Column(horizontalAlignment = Alignment.End) {
                        if (choices.previousDay) {
                            DirectionAction(
                                icon = Icons.Filled.KeyboardArrowUp,
                                label = stringResource(R.string.schedule_editor_previous_day),
                                tag = scheduleEditorMovePreviousTag(slot.key),
                                onClick = { onMoveDay(slot.dayIndex - 1) }
                            )
                        }
                        if (choices.nextDay) {
                            DirectionAction(
                                icon = Icons.Filled.KeyboardArrowDown,
                                label = stringResource(R.string.schedule_editor_next_day),
                                tag = scheduleEditorMoveNextTag(slot.key),
                                onClick = { onMoveDay(slot.dayIndex + 1) }
                            )
                        }
                    }
                }
                if (canManage && !single && choices.any) {
                    Box {
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minHeight = AppDimens.minTouch)
                                .clickable { menuOpen = !menuOpen }
                                .padding(horizontal = AppDimens.headerStackGap)
                                .testTag(scheduleEditorMoveTag(slot.key)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowUp,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = quiet
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.schedule_editor_move_title, title),
                                modifier = Modifier.size(16.dp),
                                tint = quiet
                            )
                            Spacer(Modifier.width(AppDimens.statSecondaryGap))
                            Text(
                                text = stringResource(R.string.schedule_editor_move),
                                style = AppTypeTokens.statSecondary,
                                color = quiet
                            )
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = quiet
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            if (choices.up) {
                                MoveMenuItem(
                                    icon = Icons.Filled.KeyboardArrowUp,
                                    label = stringResource(R.string.schedule_editor_move_up),
                                    tag = scheduleEditorMoveUpTag(slot.key),
                                    onClick = {
                                        menuOpen = false
                                        onMove(-1)
                                    }
                                )
                            }
                            if (choices.down) {
                                MoveMenuItem(
                                    icon = Icons.Filled.KeyboardArrowDown,
                                    label = stringResource(R.string.schedule_editor_move_down),
                                    tag = scheduleEditorMoveDownTag(slot.key),
                                    onClick = {
                                        menuOpen = false
                                        onMove(1)
                                    }
                                )
                            }
                            if (choices.previousDay) {
                                MoveMenuItem(
                                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                                    label = stringResource(R.string.schedule_editor_previous_day),
                                    tag = scheduleEditorMovePreviousTag(slot.key),
                                    onClick = {
                                        menuOpen = false
                                        onMoveDay(slot.dayIndex - 1)
                                    }
                                )
                            }
                            if (choices.nextDay) {
                                MoveMenuItem(
                                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                                    label = stringResource(R.string.schedule_editor_next_day),
                                    tag = scheduleEditorMoveNextTag(slot.key),
                                    onClick = {
                                        menuOpen = false
                                        onMoveDay(slot.dayIndex + 1)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectionAction(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = AppDimens.minTouch)
            .clickable(onClick = onClick)
            .padding(horizontal = AppDimens.headerStackGap)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(AppDimens.statSecondaryGap))
        Text(
            text = label,
            style = AppTypeTokens.statSecondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun MoveMenuItem(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = {
            Icon(imageVector = icon, contentDescription = null)
        },
        onClick = onClick,
        modifier = Modifier.testTag(tag)
    )
}

@Composable
private fun slotTitle(slot: CycleSlot): String {
    return if (slot.templateMissing) {
        stringResource(R.string.schedule_editor_missing_template)
    } else {
        slot.templateName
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
    dismiss: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dialogTag: String? = null,
    confirmTag: String? = null,
    dismissTag: String? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = if (dialogTag == null) Modifier else Modifier.testTag(dialogTag),
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = if (confirmTag == null) Modifier else Modifier.testTag(confirmTag)
            ) { Text(confirm) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = if (dismissTag == null) Modifier else Modifier.testTag(dismissTag)
            ) {
                Text(dismiss)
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
