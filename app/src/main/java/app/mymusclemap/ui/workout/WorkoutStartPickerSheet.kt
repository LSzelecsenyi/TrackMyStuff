package app.mymusclemap.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mymusclemap.R
import app.mymusclemap.domain.workout.QuickStartOccurrence
import app.mymusclemap.domain.workout.ScheduledWorkout
import app.mymusclemap.domain.workout.TemplateListItem
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.sheetContainerColor
import app.mymusclemap.ui.theme.AppShapeTokens
import app.mymusclemap.ui.theme.AppTypeTokens

internal const val START_PICKER_SHEET = "workout-start-picker-sheet"
internal const val START_PICKER_TITLE = "workout-start-picker-title"
internal const val START_PICKER_TODAY_SECTION = "workout-start-picker-today"
internal const val START_PICKER_MANAGE = "workout-start-picker-manage"
internal const val START_PICKER_CREATE = "workout-start-picker-create"
internal const val START_PICKER_EMPTY = "workout-start-picker-empty"
internal const val START_PICKER_LOCKED_HEADER = "workout-start-picker-locked-header"
internal const val START_PICKER_EXPLORE = "workout-start-picker-explore-pro"
internal const val START_PICKER_RESUME = "workout-quick-resume"
internal const val START_PICKER_PLAN = "workout-quick-plan"

internal fun startPickerRowTag(id: Long): String = "workout-start-picker-row-$id"
internal fun startPickerLockedRowTag(id: Long): String = "workout-start-picker-locked-$id"
internal fun startPickerScheduledRowTag(id: Long): String = "workout-start-picker-scheduled-$id"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutStartPickerSheet(
    templates: List<TemplateListItem>,
    starting: Boolean,
    onDismiss: () -> Unit,
    onSelectTemplate: (TemplateListItem) -> Unit,
    onManageTemplates: () -> Unit,
    onCreateTemplate: () -> Unit,
    todayPlanned: List<ScheduledWorkout> = emptyList(),
    todayInProgress: List<ScheduledWorkout> = emptyList(),
    onStartScheduled: (ScheduledWorkout) -> Unit = {},
    onContinueScheduled: (ScheduledWorkout) -> Unit = {},
    lockedTemplates: List<TemplateListItem> = emptyList(),
    onExplorePro: () -> Unit = {},
    resumeAvailable: Boolean = false,
    onResume: () -> Unit = {},
    occurrences: List<QuickStartOccurrence> = emptyList(),
    onStartOccurrence: (QuickStartOccurrence) -> Unit = {},
    onOpenPlan: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val keyboard = LocalSoftwareKeyboardController.current
    var selected by remember { mutableStateOf(false) }
    var explored by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        keyboard?.hide()
    }
    LaunchedEffect(starting) {
        if (!starting) {
            selected = false
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetContainerColor(),
        tonalElevation = 0.dp,
        dragHandle = { CompactSheetHandle() },
        modifier = Modifier.testTag(START_PICKER_SHEET)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppDimens.screenPadding)
                .padding(bottom = AppDimens.itemGap)
        ) {
            Text(
                text = stringResource(R.string.start_workout_title),
                style = AppTypeTokens.sectionTitle,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag(START_PICKER_TITLE)
            )
            Spacer(Modifier.height(AppDimens.itemGap))
            if (resumeAvailable) {
                ScheduledQuickStartRow(
                    name = stringResource(R.string.quick_start_resume),
                    meta = stringResource(R.string.schedule_status_in_progress),
                    actionLabel = stringResource(R.string.action_continue),
                    enabled = !starting,
                    testTag = START_PICKER_RESUME,
                    onClick = {
                        if (starting || selected) {
                            return@ScheduledQuickStartRow
                        }
                        selected = true
                        onResume()
                    }
                )
                Spacer(Modifier.height(AppDimens.itemGap))
            }
            if (occurrences.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.quick_start_today_section),
                    style = AppTypeTokens.sectionKicker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(START_PICKER_TODAY_SECTION)
                )
                Spacer(Modifier.height(AppDimens.headerStackGap))
                occurrences.forEach { item ->
                    val source = if (item.manual) {
                        stringResource(R.string.quick_start_manual)
                    } else {
                        item.scheduleName ?: stringResource(R.string.quick_start_recurring)
                    }
                    ScheduledQuickStartRow(
                        name = item.templateName,
                        meta = source,
                        actionLabel = stringResource(
                            if (item.inProgress) R.string.action_continue else R.string.action_start_workout
                        ),
                        enabled = !starting && !resumeAvailable,
                        testTag = "workout-quick-${item.key}",
                        onClick = {
                            if (starting || selected || resumeAvailable) {
                                return@ScheduledQuickStartRow
                            }
                            selected = true
                            onStartOccurrence(item)
                        }
                    )
                }
                Spacer(Modifier.height(AppDimens.itemGap))
            }
            val hasToday = todayPlanned.isNotEmpty() || todayInProgress.isNotEmpty()
            val hasPlans = templates.isNotEmpty() || lockedTemplates.isNotEmpty()
            if (hasToday) {
                Text(
                    text = stringResource(R.string.quick_start_today_section),
                    style = AppTypeTokens.sectionKicker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(START_PICKER_TODAY_SECTION)
                )
                Spacer(Modifier.height(AppDimens.headerStackGap))
                todayPlanned.forEachIndexed { index, item ->
                    ScheduledQuickStartRow(
                        name = item.templateName,
                        meta = stringResource(
                            R.string.template_row_meta,
                            item.exerciseCount,
                            item.plannedSetCount
                        ),
                        actionLabel = stringResource(R.string.action_start_workout),
                        enabled = !starting,
                        testTag = startPickerScheduledRowTag(item.id),
                        onClick = {
                            if (starting || selected) {
                                return@ScheduledQuickStartRow
                            }
                            selected = true
                            onStartScheduled(item)
                        }
                    )
                    if (index != todayPlanned.lastIndex || todayInProgress.isNotEmpty() || hasPlans) {
                        HorizontalDivider(
                            thickness = AppDimens.strokeThin,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
                todayInProgress.forEachIndexed { index, item ->
                    ScheduledQuickStartRow(
                        name = item.templateName,
                        meta = stringResource(R.string.schedule_status_in_progress),
                        actionLabel = stringResource(R.string.action_continue),
                        enabled = !starting,
                        testTag = startPickerScheduledRowTag(item.id),
                        onClick = {
                            if (starting || selected) {
                                return@ScheduledQuickStartRow
                            }
                            selected = true
                            onContinueScheduled(item)
                        }
                    )
                    if (index != todayInProgress.lastIndex || hasPlans) {
                        HorizontalDivider(
                            thickness = AppDimens.strokeThin,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
                if (hasPlans) {
                    Spacer(Modifier.height(AppDimens.itemGap))
                }
            }
            TextButton(
                onClick = {
                    if (selected) {
                        return@TextButton
                    }
                    selected = true
                    onOpenPlan()
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = AppDimens.minTouch)
                    .testTag(START_PICKER_PLAN)
            ) {
                Text(stringResource(R.string.quick_start_open_plan))
            }
            if (!hasPlans && !hasToday && occurrences.isEmpty() && !resumeAvailable) {
                Text(
                    text = stringResource(R.string.workout_start_picker_empty),
                    style = AppTypeTokens.statSecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(START_PICKER_EMPTY)
                )
                Spacer(Modifier.height(AppDimens.headerStackGap))
                TextButton(
                    onClick = {
                        if (selected) {
                            return@TextButton
                        }
                        selected = true
                        onCreateTemplate()
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = AppDimens.minTouch)
                        .testTag(START_PICKER_CREATE)
                ) {
                    Text(stringResource(R.string.action_create_template))
                }
            } else {
                templates.forEachIndexed { index, item ->
                    PickerTemplateRow(
                        item = item,
                        enabled = !starting,
                        onClick = {
                            if (starting || selected) {
                                return@PickerTemplateRow
                            }
                            selected = true
                            onSelectTemplate(item)
                        }
                    )
                    if (index != templates.lastIndex) {
                        HorizontalDivider(
                            thickness = AppDimens.strokeThin,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
                if (lockedTemplates.isNotEmpty()) {
                    if (templates.isNotEmpty()) {
                        Spacer(Modifier.height(AppDimens.sectionGap))
                    }
                    LockedPlansSection(
                        plans = lockedTemplates,
                        onExplorePro = {
                            if (explored) return@LockedPlansSection
                            explored = true
                            onExplorePro()
                        }
                    )
                }
                Spacer(Modifier.height(AppDimens.itemGap))
                TextButton(
                    onClick = {
                        if (selected) {
                            return@TextButton
                        }
                        selected = true
                        onManageTemplates()
                    },
                    modifier = Modifier
                        .align(Alignment.Start)
                        .defaultMinSize(minHeight = AppDimens.minTouch)
                        .testTag(START_PICKER_MANAGE)
                ) {
                    Text(
                        text = stringResource(R.string.action_manage_templates),
                        style = AppTypeTokens.statCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LockedPlansSection(
    plans: List<TemplateListItem>,
    onExplorePro: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val countLabel = pluralStringResource(R.plurals.start_picker_locked_count, plans.size, plans.size)
    val support = stringResource(R.string.start_picker_locked_support)
    val stateLabel = stringResource(
        if (expanded) R.string.start_picker_locked_expanded else R.string.start_picker_locked_collapsed
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppDimens.minTouch)
            .clickable { expanded = !expanded }
            .testTag(START_PICKER_LOCKED_HEADER)
            .semantics {
                role = Role.Button
                stateDescription = stateLabel
            }
            .padding(vertical = AppDimens.headerStackGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = countLabel,
                style = AppTypeTokens.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = support,
                style = AppTypeTokens.statCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface
        )
    }
    OutlinedButton(
        onClick = onExplorePro,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppDimens.minTouch)
            .testTag(START_PICKER_EXPLORE)
    ) {
        Text(
            text = stringResource(R.string.timed_set_explore_pro),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
    if (expanded) {
        Spacer(Modifier.height(AppDimens.headerStackGap))
        plans.forEach { item ->
            LockedPlanRow(item)
        }
    }
}

@Composable
private fun LockedPlanRow(item: TemplateListItem) {
    val meta = stringResource(R.string.template_row_meta, item.exerciseCount, item.setCount)
    val lockedStatus = stringResource(R.string.free_locked_title)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppDimens.minTouch)
            .testTag(startPickerLockedRowTag(item.template.id))
            .semantics { stateDescription = lockedStatus }
            .padding(vertical = AppDimens.headerStackGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = lockedStatus,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.template.name,
                style = AppTypeTokens.statSecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = meta,
                style = AppTypeTokens.statCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PickerTemplateRow(
    item: TemplateListItem,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppDimens.minTouch)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(startPickerRowTag(item.template.id))
            .semantics { role = Role.Button }
            .padding(vertical = AppDimens.headerStackGap)
    ) {
        Text(
            text = item.template.name,
            style = AppTypeTokens.sectionTitle,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(AppDimens.statSecondaryGap))
        Text(
            text = stringResource(
                R.string.template_row_meta,
                item.exerciseCount,
                item.setCount
            ),
            style = AppTypeTokens.statCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ScheduledQuickStartRow(
    name: String,
    meta: String,
    actionLabel: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AppDimens.minTouch)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
            .semantics { role = Role.Button }
            .padding(vertical = AppDimens.headerStackGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = AppTypeTokens.sectionTitle,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(AppDimens.statSecondaryGap))
            Text(
                text = meta,
                style = AppTypeTokens.statCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = AppDimens.headerStackGap)
        )
    }
}

@Composable
internal fun CompactSheetHandle() {
    Box(
        modifier = Modifier
            .padding(top = 8.dp, bottom = 4.dp)
            .size(width = 32.dp, height = 3.dp)
            .clip(AppShapeTokens.compact)
            .background(MaterialTheme.colorScheme.outline)
    )
}
