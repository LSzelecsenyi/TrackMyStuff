package app.mymusclemap.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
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
import app.mymusclemap.ui.theme.StrictBrand

internal const val START_PICKER_SHEET = "workout-start-picker-sheet"
internal const val START_PICKER_TITLE = "workout-start-picker-title"
internal const val START_PICKER_TODAY_SECTION = "workout-start-picker-today"
internal const val START_PICKER_OTHER = "workout-start-picker-other"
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
internal fun startPickerPlannedCardTag(id: String): String = "workout-planned-card-$id"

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
    onOpenPlan: () -> Unit = {},
    holdingChoice: Boolean = false
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val keyboard = LocalSoftwareKeyboardController.current
    var selected by remember { mutableStateOf(false) }
    var explored by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        keyboard?.hide()
    }
    LaunchedEffect(starting, holdingChoice) {
        if (!starting && !holdingChoice) {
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
            val plannedCount = occurrences.size + todayPlanned.size + todayInProgress.size
            val hasPlans = templates.isNotEmpty() || lockedTemplates.isNotEmpty()
            val scheduledStartsEnabled = !starting && !resumeAvailable
            if (plannedCount > 1) {
                PlannedSectionLabel()
                Spacer(Modifier.height(AppDimens.headerStackGap))
            }
            var primaryPlanTagUsed = false
            fun openPlanTag(suffix: String): String {
                if (!primaryPlanTagUsed) {
                    primaryPlanTagUsed = true
                    return START_PICKER_PLAN
                }
                return "workout-quick-open-$suffix"
            }
            occurrences.forEachIndexed { index, item ->
                if (index > 0) {
                    Spacer(Modifier.height(AppDimens.itemGap))
                }
                val source = if (item.manual) {
                    stringResource(R.string.quick_start_manual)
                } else {
                    item.scheduleName ?: stringResource(R.string.quick_start_recurring)
                }
                PlannedWorkoutCard(
                    name = item.templateName,
                    meta = source,
                    actionLabel = stringResource(
                        if (item.inProgress) R.string.action_continue else R.string.action_start_workout
                    ),
                    enabled = scheduledStartsEnabled,
                    actionTag = "workout-quick-${item.key}",
                    cardTag = startPickerPlannedCardTag(item.key),
                    openPlanTag = openPlanTag(item.key),
                    showSectionLabel = plannedCount == 1,
                    compact = plannedCount > 1,
                    onStart = {
                        if (starting || selected || resumeAvailable) {
                            return@PlannedWorkoutCard
                        }
                        selected = true
                        onStartOccurrence(item)
                    },
                    onOpenPlan = {
                        if (selected) {
                            return@PlannedWorkoutCard
                        }
                        selected = true
                        onOpenPlan()
                    }
                )
            }
            todayPlanned.forEachIndexed { index, item ->
                if (occurrences.isNotEmpty() || index > 0) {
                    Spacer(Modifier.height(AppDimens.itemGap))
                }
                PlannedWorkoutCard(
                    name = item.templateName,
                    meta = stringResource(
                        R.string.template_row_meta,
                        item.exerciseCount,
                        item.plannedSetCount
                    ),
                    actionLabel = stringResource(R.string.action_start_workout),
                    enabled = scheduledStartsEnabled,
                    actionTag = startPickerScheduledRowTag(item.id),
                    cardTag = startPickerPlannedCardTag("scheduled-${item.id}"),
                    openPlanTag = openPlanTag("scheduled-${item.id}"),
                    showSectionLabel = plannedCount == 1,
                    compact = plannedCount > 1,
                    onStart = {
                        if (starting || selected || resumeAvailable) {
                            return@PlannedWorkoutCard
                        }
                        selected = true
                        onStartScheduled(item)
                    },
                    onOpenPlan = {
                        if (selected) {
                            return@PlannedWorkoutCard
                        }
                        selected = true
                        onOpenPlan()
                    }
                )
            }
            todayInProgress.forEachIndexed { index, item ->
                if (occurrences.isNotEmpty() || todayPlanned.isNotEmpty() || index > 0) {
                    Spacer(Modifier.height(AppDimens.itemGap))
                }
                PlannedWorkoutCard(
                    name = item.templateName,
                    meta = stringResource(R.string.schedule_status_in_progress),
                    actionLabel = stringResource(R.string.action_continue),
                    enabled = scheduledStartsEnabled,
                    actionTag = startPickerScheduledRowTag(item.id),
                    cardTag = startPickerPlannedCardTag("progress-${item.id}"),
                    openPlanTag = openPlanTag("progress-${item.id}"),
                    showSectionLabel = plannedCount == 1,
                    compact = plannedCount > 1,
                    onStart = {
                        if (starting || selected || resumeAvailable) {
                            return@PlannedWorkoutCard
                        }
                        selected = true
                        onContinueScheduled(item)
                    },
                    onOpenPlan = {
                        if (selected) {
                            return@PlannedWorkoutCard
                        }
                        selected = true
                        onOpenPlan()
                    }
                )
            }
            if (plannedCount > 0 && templates.isNotEmpty()) {
                Spacer(Modifier.height(AppDimens.sectionGap))
                Text(
                    text = stringResource(R.string.quick_start_other_section),
                    style = AppTypeTokens.sectionKicker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(START_PICKER_OTHER)
                )
                Spacer(Modifier.height(AppDimens.headerStackGap))
            } else if (plannedCount == 0) {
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
                    Text(
                        text = stringResource(R.string.quick_start_open_plan),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!hasPlans && plannedCount == 0 && !resumeAvailable) {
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
private fun PlannedSectionLabel() {
    Text(
        text = stringResource(R.string.quick_start_today_section),
        style = AppTypeTokens.sectionKicker,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(START_PICKER_TODAY_SECTION)
    )
}

@Composable
private fun PlannedWorkoutCard(
    name: String,
    meta: String,
    actionLabel: String,
    enabled: Boolean,
    actionTag: String,
    cardTag: String,
    openPlanTag: String,
    showSectionLabel: Boolean,
    compact: Boolean,
    onStart: () -> Unit,
    onOpenPlan: () -> Unit
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = ink.copy(alpha = 0.72f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, AppShapeTokens.surface)
            .testTag(cardTag)
            .padding(if (compact) AppDimens.itemGap else AppDimens.screenPadding)
    ) {
        if (showSectionLabel) {
            Text(
                text = stringResource(R.string.quick_start_today_section),
                style = AppTypeTokens.sectionKicker,
                color = muted,
                modifier = Modifier.testTag(START_PICKER_TODAY_SECTION)
            )
            Spacer(Modifier.height(AppDimens.headerStackGap))
        }
        Text(
            text = name,
            style = AppTypeTokens.statValue,
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(AppDimens.statSecondaryGap))
        Text(
            text = meta,
            style = AppTypeTokens.statCaption,
            color = muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(AppDimens.itemGap))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onOpenPlan,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = StrictBrand.actionContainer()
                ),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = AppDimens.minTouch)
                    .testTag(openPlanTag)
            ) {
                Text(
                    text = stringResource(R.string.quick_start_open_plan),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Button(
                onClick = onStart,
                enabled = enabled,
                shape = AppShapeTokens.button,
                colors = StrictBrand.actionButtonColors(),
                modifier = Modifier
                    .padding(start = AppDimens.headerStackGap)
                    .heightIn(min = AppDimens.minTouch)
                    .widthIn(max = 168.dp)
                    .testTag(actionTag)
                    .semantics { contentDescription = "$actionLabel, $name" }
            ) {
                Text(
                    text = actionLabel,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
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
