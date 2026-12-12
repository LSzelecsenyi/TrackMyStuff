package app.mymusclemap.ui.plan

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import app.mymusclemap.R
import app.mymusclemap.domain.schedule.ScheduleNameError
import app.mymusclemap.domain.schedule.SchedulePhase
import app.mymusclemap.domain.schedule.ScheduleSummary
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.ui.components.UiFormatters
import app.mymusclemap.ui.components.toEpochMillisUtc
import app.mymusclemap.ui.components.toLocalDateUtc
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.AppTypeTokens
import java.time.LocalDate

internal const val SCHEDULE_LIST_ROOT = "schedule-list-root"
internal const val SCHEDULE_LIST_ADD = "schedule-list-add"
internal const val SCHEDULE_LIST_EMPTY = "schedule-list-empty"
internal const val SCHEDULE_LIST = "schedule-list"
internal const val SCHEDULE_NAME_FIELD = "schedule-name-field"
internal const val SCHEDULE_NAME_CONFIRM = "schedule-name-confirm"
internal const val SCHEDULE_DELETE_CONFIRM = "schedule-delete-confirm"
internal const val SCHEDULE_ACTIVE_BLOCK = "schedule-active-block"
internal const val SCHEDULE_READ_ONLY = "schedule-read-only"
internal const val SCHEDULE_UPGRADE = "schedule-upgrade"
internal const val SCHEDULE_REACTIVATE_HINT = "schedule-reactivate-hint"
internal const val SCHEDULE_ACTIVATION_CONFIRM = "schedule-activation-confirm"
internal const val SCHEDULE_ACTIVATION_NO_END = "schedule-activation-no-end"
internal const val SCHEDULE_DEACTIVATE_CONFIRM = "schedule-deactivate-confirm"

internal fun scheduleEditTag(id: Long): String = "schedule-edit-$id"
internal fun scheduleActivateTag(id: Long): String = "schedule-activate-$id"
internal fun scheduleDeactivateTag(id: Long): String = "schedule-deactivate-$id"
internal fun scheduleReactivateTag(id: Long): String = "schedule-reactivate-$id"

internal fun scheduleRowTag(id: Long): String = "schedule-row-$id"
internal fun scheduleOverflowTag(id: Long): String = "schedule-overflow-$id"
internal fun scheduleMenuTag(id: Long): String = "schedule-menu-$id"
internal fun scheduleDeleteTag(id: Long): String = "schedule-delete-$id"

@Composable
fun ScheduleListScreen(
    state: ScheduleListUiState,
    onCreate: () -> Unit,
    onRename: (ScheduleSummary) -> Unit,
    onDuplicate: (ScheduleSummary) -> Unit,
    onRequestDelete: (ScheduleSummary) -> Unit,
    onDismissEditor: () -> Unit,
    onSubmitName: (String) -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onMessageConsumed: () -> Unit,
    onOpen: (ScheduleSummary) -> Unit = {},
    onActivate: (ScheduleSummary) -> Unit = {},
    onActivationStart: (LocalDate) -> Unit = {},
    onActivationEnd: (LocalDate) -> Unit = {},
    onActivationNoEnd: (Boolean) -> Unit = {},
    onConfirmActivation: () -> Unit = {},
    onDismissActivation: () -> Unit = {},
    onRequestDeactivate: (ScheduleSummary) -> Unit = {},
    onConfirmDeactivate: () -> Unit = {},
    onDismissDeactivate: () -> Unit = {},
    onExplorePro: () -> Unit = {},
    modifier: Modifier = Modifier,
    embedded: Boolean = false
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var lastActionAt by remember { mutableLongStateOf(Long.MIN_VALUE / 2) }
    val once: (() -> Unit) -> Unit = { action ->
        val now = SystemClock.elapsedRealtime()
        if (now - lastActionAt >= 700L) {
            lastActionAt = now
            action()
        }
    }
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        if (message is ScheduleMessage.Created) {
            return@LaunchedEffect
        }
        snackbarHostState.showSnackbar(resources.getString(message.labelRes()))
        onMessageConsumed()
    }
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag(SCHEDULE_LIST_ROOT),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(horizontal = AppDimens.screenPadding)
                .fillMaxSize()
        ) {
            if (!embedded || state.canManage) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AppDimens.minTouch),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!embedded) {
                    Text(
                        text = stringResource(R.string.schedules_title),
                        style = AppTypeTokens.sectionTitle,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (state.canManage) {
                    IconButton(
                        onClick = { once(onCreate) },
                        modifier = Modifier
                            .size(AppDimens.minTouch)
                            .testTag(SCHEDULE_LIST_ADD)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.schedules_create)
                        )
                    }
                }
            }
            }
            if (!state.canManage && state.items.isNotEmpty()) {
                SchedulingAccessNote(
                    body = stringResource(R.string.schedules_read_only),
                    bodyTag = SCHEDULE_READ_ONLY,
                    actionTag = SCHEDULE_UPGRADE,
                    onExplorePro = { once(onExplorePro) }
                )
            }
            if (state.canManage && state.items.any { it.phase == SchedulePhase.ENTITLEMENT }) {
                Text(
                    text = stringResource(R.string.schedules_reactivate_hint),
                    style = AppTypeTokens.statCaption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(SCHEDULE_REACTIVATE_HINT)
                )
                Spacer(Modifier.height(AppDimens.itemGap))
            }
            when {
                state.loading -> Unit
                state.items.isEmpty() -> EmptySchedules(
                    canManage = state.canManage,
                    onCreate = { once(onCreate) },
                    onExplorePro = { once(onExplorePro) }
                )
                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(SCHEDULE_LIST),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
                ) {
                    items(state.items, key = { it.id }) { item ->
                        ScheduleRow(
                            item = item,
                            canManage = state.canManage,
                            onOpen = { once { onOpen(item) } },
                            onRename = { onRename(item) },
                            onDuplicate = { once { onDuplicate(item) } },
                            onDelete = { onRequestDelete(item) },
                            onActivate = { once { onActivate(item) } },
                            onDeactivate = { onRequestDeactivate(item) }
                        )
                    }
                }
            }
        }
    }
    state.editor?.let { editor ->
        NameDialog(
            editor = editor,
            error = state.nameError,
            onDismiss = onDismissEditor,
            onConfirm = onSubmitName
        )
    }
    state.pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text(stringResource(R.string.schedules_delete_title)) },
            text = { Text(stringResource(R.string.schedules_delete_message, item.name)) },
            confirmButton = {
                TextButton(
                    onClick = onConfirmDelete,
                    modifier = Modifier.testTag(SCHEDULE_DELETE_CONFIRM)
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
    state.blockedActive?.let {
        AlertDialog(
            onDismissRequest = onDismissDelete,
            modifier = Modifier.testTag(SCHEDULE_ACTIVE_BLOCK),
            title = { Text(stringResource(R.string.schedules_delete_active_title)) },
            text = { Text(stringResource(R.string.schedules_delete_active_message)) },
            confirmButton = {
                TextButton(onClick = onDismissDelete) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
    state.activation?.let { form ->
        ActivationDialog(
            form = form,
            onStart = onActivationStart,
            onEnd = onActivationEnd,
            onNoEnd = onActivationNoEnd,
            onConfirm = onConfirmActivation,
            onDismiss = onDismissActivation
        )
    }
    state.pendingDeactivate?.let { item ->
        AlertDialog(
            onDismissRequest = onDismissDeactivate,
            title = { Text(stringResource(R.string.schedules_deactivate_title)) },
            text = { Text(stringResource(R.string.schedules_deactivate_message, item.name)) },
            confirmButton = {
                TextButton(
                    onClick = onConfirmDeactivate,
                    modifier = Modifier.testTag(SCHEDULE_DEACTIVATE_CONFIRM)
                ) {
                    Text(stringResource(R.string.schedules_action_deactivate))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDeactivate) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun EmptySchedules(
    canManage: Boolean,
    onCreate: () -> Unit,
    onExplorePro: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AppDimens.sectionGap)
            .testTag(SCHEDULE_LIST_EMPTY),
        verticalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
    ) {
        Text(
            text = stringResource(R.string.schedules_empty_title),
            style = AppTypeTokens.sectionTitle
        )
        Text(
            text = stringResource(
                if (canManage) R.string.schedules_empty_body else R.string.schedules_empty_read_only
            ),
            style = AppTypeTokens.statCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (canManage) {
            Button(onClick = onCreate) {
                Text(stringResource(R.string.schedules_create))
            }
        } else {
            ExploreProButton(onClick = onExplorePro, tag = SCHEDULE_UPGRADE)
        }
    }
}

@Composable
private fun SchedulingAccessNote(
    body: String,
    bodyTag: String,
    actionTag: String,
    onExplorePro: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = body,
            style = AppTypeTokens.statCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(bodyTag)
        )
        ExploreProButton(onClick = onExplorePro, tag = actionTag)
        Spacer(Modifier.height(AppDimens.itemGap))
    }
}

@Composable
private fun ExploreProButton(onClick: () -> Unit, tag: String) {
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .defaultMinSize(minHeight = AppDimens.minTouch)
            .testTag(tag)
    ) {
        Text(stringResource(R.string.timed_set_explore_pro))
    }
}

@Composable
private fun ScheduleRow(
    item: ScheduleSummary,
    canManage: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onActivate: () -> Unit,
    onDeactivate: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val canDeactivate = item.phase == SchedulePhase.ACTIVE || item.phase == SchedulePhase.SCHEDULED
    val showMenu = true
    Column(modifier = Modifier.testTag(scheduleRowTag(item.id))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AppDimens.minTouch),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = AppDimens.minTouch)
                    .clickable(onClick = onOpen)
            ) {
                Text(
                    text = item.name,
                    style = AppTypeTokens.sectionTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                item.cycle?.let { cycle ->
                    Text(
                        text = stringResource(
                            R.string.schedules_cycle,
                            stringResource(cycle.mode.labelRes()),
                            cycle.lengthDays
                        ),
                        style = AppTypeTokens.statCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(item.phase.statusRes()),
                    style = AppTypeTokens.statCaption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (showMenu) {
                IconButton(
                    onClick = { menu = true },
                    modifier = Modifier
                        .size(AppDimens.minTouch)
                        .testTag(scheduleOverflowTag(item.id))
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.schedules_actions)
                    )
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    modifier = Modifier.testTag(scheduleMenuTag(item.id))
                ) {
                    if (canManage) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schedules_action_edit)) },
                            onClick = {
                                menu = false
                                onOpen()
                            },
                            modifier = Modifier.testTag(scheduleEditTag(item.id))
                        )
                    }
                    if (canManage && item.phase == SchedulePhase.INACTIVE) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schedules_action_activate)) },
                            onClick = {
                                menu = false
                                onActivate()
                            },
                            modifier = Modifier.testTag(scheduleActivateTag(item.id))
                        )
                    }
                    if (canManage &&
                        (item.phase == SchedulePhase.ENDED || item.phase == SchedulePhase.ENTITLEMENT)
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schedules_action_reactivate)) },
                            onClick = {
                                menu = false
                                onActivate()
                            },
                            modifier = Modifier.testTag(scheduleReactivateTag(item.id))
                        )
                    }
                    if (canDeactivate) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schedules_action_deactivate)) },
                            onClick = {
                                menu = false
                                onDeactivate()
                            },
                            modifier = Modifier.testTag(scheduleDeactivateTag(item.id))
                        )
                    }
                    if (canManage) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schedules_action_rename)) },
                            onClick = {
                                menu = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.schedules_action_duplicate)) },
                            onClick = {
                                menu = false
                                onDuplicate()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete)) },
                        onClick = {
                            menu = false
                            onDelete()
                        },
                        modifier = Modifier.testTag(scheduleDeleteTag(item.id))
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun NameDialog(
    editor: ScheduleEditor,
    error: ScheduleNameError?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(editor) {
        mutableStateOf(if (editor is ScheduleEditor.Rename) editor.name else "")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (editor is ScheduleEditor.Create) {
                        R.string.schedules_create_title
                    } else {
                        R.string.schedules_rename_title
                    }
                )
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.schedules_name_label)) },
                singleLine = true,
                isError = error != null,
                supportingText = {
                    error?.let { Text(stringResource(it.labelRes())) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(SCHEDULE_NAME_FIELD)
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                modifier = Modifier.testTag(SCHEDULE_NAME_CONFIRM)
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private fun ScheduleMessage.labelRes(): Int {
    return when (this) {
        is ScheduleMessage.Created -> R.string.schedules_created
        ScheduleMessage.Renamed -> R.string.schedules_renamed
        ScheduleMessage.Duplicated -> R.string.schedules_duplicated
        ScheduleMessage.Deleted -> R.string.schedules_deleted
        ScheduleMessage.ReadOnly -> R.string.schedules_read_only
        ScheduleMessage.Missing -> R.string.schedules_missing
        ScheduleMessage.Activated -> R.string.schedules_activated
        ScheduleMessage.Deactivated -> R.string.schedules_deactivated
    }
}

private fun SchedulePhase.statusRes(): Int {
    return when (this) {
        SchedulePhase.INACTIVE -> R.string.schedules_status_inactive
        SchedulePhase.SCHEDULED -> R.string.schedules_status_scheduled
        SchedulePhase.ACTIVE -> R.string.schedules_status_active
        SchedulePhase.ENDED -> R.string.schedules_status_ended
        SchedulePhase.ENTITLEMENT -> R.string.schedules_status_entitlement
    }
}

private fun ActivationFormError.labelRes(): Int {
    return when (this) {
        ActivationFormError.Dates -> R.string.schedules_activate_dates
        ActivationFormError.NoCycle -> R.string.schedules_activate_no_cycle
        ActivationFormError.Empty -> R.string.schedules_activate_empty
        ActivationFormError.Overlap -> R.string.schedules_activate_overlap
    }
}

@Composable
private fun ActivationDialog(
    form: ActivationForm,
    onStart: (LocalDate) -> Unit,
    onEnd: (LocalDate) -> Unit,
    onNoEnd: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.schedules_activate_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
            ) {
                Text(text = form.name, style = AppTypeTokens.sectionTitle)
                Text(
                    text = stringResource(
                        R.string.schedules_cycle,
                        stringResource(form.mode.labelRes()),
                        form.lengthDays
                    ),
                    style = AppTypeTokens.statCaption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { pickingStart = true }) {
                    Text(
                        stringResource(
                            R.string.schedules_activate_start,
                            UiFormatters.longDate(form.startsOn)
                        )
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = form.noEnd,
                        onCheckedChange = onNoEnd,
                        modifier = Modifier.testTag(SCHEDULE_ACTIVATION_NO_END)
                    )
                    Text(stringResource(R.string.schedules_activate_no_end))
                }
                if (!form.noEnd) {
                    TextButton(onClick = { pickingEnd = true }) {
                        Text(
                            stringResource(
                                R.string.schedules_activate_end,
                                UiFormatters.longDate(form.endsOn)
                            )
                        )
                    }
                }
                form.error?.let { error ->
                    Text(
                        text = stringResource(error.labelRes()),
                        color = MaterialTheme.colorScheme.error,
                        style = AppTypeTokens.statCaption
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = form.error == null,
                modifier = Modifier.testTag(SCHEDULE_ACTIVATION_CONFIRM)
            ) {
                Text(stringResource(R.string.schedules_activate_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
    if (pickingStart) {
        ActivationDatePicker(
            initial = form.startsOn,
            onDismiss = { pickingStart = false },
            onConfirm = {
                pickingStart = false
                onStart(it)
            }
        )
    }
    if (pickingEnd) {
        ActivationDatePicker(
            initial = form.endsOn,
            onDismiss = { pickingEnd = false },
            onConfirm = {
                pickingEnd = false
                onEnd(it)
            }
        )
    }
}

@Composable
private fun ActivationDatePicker(
    initial: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.toEpochMillisUtc())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val selected = pickerState.selectedDateMillis?.toLocalDateUtc()
                    if (selected != null) {
                        onConfirm(selected)
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    ) {
        DatePicker(state = pickerState)
    }
}

private fun ScheduleNameError.labelRes(): Int {
    return when (this) {
        ScheduleNameError.Blank -> R.string.schedules_name_blank
        ScheduleNameError.TooLong -> R.string.schedules_name_too_long
    }
}

private fun ScheduleCycleMode.labelRes(): Int {
    return when (this) {
        ScheduleCycleMode.WEEKLY -> R.string.schedules_cycle_weekly
        ScheduleCycleMode.AB -> R.string.schedules_cycle_ab
        ScheduleCycleMode.CUSTOM -> R.string.schedules_cycle_custom
    }
}
