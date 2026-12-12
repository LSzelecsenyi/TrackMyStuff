package app.mymusclemap.ui.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.mymusclemap.R
import app.mymusclemap.domain.calendar.CalendarCell
import app.mymusclemap.domain.calendar.CalendarWorkoutMark
import app.mymusclemap.domain.calendar.MonthGridCalculator
import app.mymusclemap.domain.calendar.WeekCalendar
import app.mymusclemap.domain.calendar.WeekPagerAnchor
import app.mymusclemap.domain.locale.AppLocale
import app.mymusclemap.domain.schedule.PlanCalendarRange
import app.mymusclemap.domain.schedule.PlanDayState
import app.mymusclemap.domain.schedule.PlanWorkoutAction
import app.mymusclemap.domain.schedule.PlanWorkoutRow
import app.mymusclemap.domain.schedule.PlanWorkoutSource
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.ui.components.CalendarDayCell
import app.mymusclemap.ui.components.MonthCalendar
import app.mymusclemap.ui.components.UiFormatters
import app.mymusclemap.ui.components.toEpochMillisUtc
import app.mymusclemap.ui.components.toLocalDateUtc
import app.mymusclemap.ui.components.weekdayOrder
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.AppShapeTokens
import app.mymusclemap.ui.theme.AppTypeTokens
import app.mymusclemap.ui.theme.StrictBrand
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import kotlinx.coroutines.launch

internal const val PLAN_CALENDAR_PAGER = "plan-calendar-pager"
internal const val PLAN_CALENDAR_EXPAND = "plan-calendar-expand"
internal const val PLAN_CALENDAR_LIST = "plan-calendar-list"
internal const val PLAN_CALENDAR_LOCKED = "plan-calendar-locked"
internal const val PLAN_CALENDAR_UPGRADE = "plan-calendar-upgrade"

@Composable
fun PlanCalendarDestination(
    factory: ViewModelProvider.Factory,
    onOpenSession: (Long) -> Unit,
    onSessionStarted: (Long) -> Unit = {},
    onExplorePro: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val viewModel: PlanCalendarViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val startedSession by viewModel.startedSession.collectAsStateWithLifecycle()
    LaunchedEffect(startedSession) {
        val sessionId = startedSession ?: return@LaunchedEffect
        viewModel.consumeStartedSession()
        onSessionStarted(sessionId)
    }
    var selectedText by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var monthText by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = selectedText?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: state.today
    val month = monthText?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: YearMonth.from(state.today)
    PlanCalendarPane(
        today = state.today,
        selectedDate = selected,
        expanded = expanded,
        displayedMonth = month,
        days = state.window.days,
        rows = state.window.rows[selected].orEmpty(),
        failed = state.failed,
        onSelect = { selectedText = it.toString() },
        onExpanded = { expanded = it },
        onMonth = { monthText = it.toString() },
        onVisibleRange = viewModel::show,
        onOpenSession = onOpenSession,
        canEdit = state.canPlan,
        notice = state.notice,
        onAdd = { viewModel.beginAdd(selected) },
        onMove = { action -> viewModel.beginMove(action, selected) },
        onReplace = viewModel::beginReplace,
        onSkip = viewModel::beginSkip,
        onRestore = viewModel::beginRestore,
        onManualDate = { action -> viewModel.beginManualDate(action, selected) },
        onManualReplace = viewModel::beginManualReplace,
        onRemove = viewModel::beginRemove,
        onDismissNotice = viewModel::dismissNotice,
        onStart = viewModel::start,
        onExplorePro = onExplorePro,
        modifier = modifier
    )
    PlanCalendarDialogs(
        dialog = state.dialog,
        templates = state.templates,
        onDismiss = viewModel::dismissDialog,
        onMove = viewModel::confirmMove,
        onTemplate = viewModel::confirmTemplate,
        onSkip = viewModel::confirmSkip,
        onRestore = viewModel::confirmRestore,
        onRemove = viewModel::confirmRemove
    )
}

@Composable
fun PlanCalendarPane(
    today: LocalDate,
    selectedDate: LocalDate,
    expanded: Boolean,
    displayedMonth: YearMonth,
    days: Map<LocalDate, PlanDayState>,
    rows: List<PlanWorkoutRow>,
    failed: Boolean,
    onSelect: (LocalDate) -> Unit,
    onExpanded: (Boolean) -> Unit,
    onMonth: (YearMonth) -> Unit,
    onVisibleRange: (LocalDate, LocalDate) -> Unit,
    onOpenSession: (Long) -> Unit,
    modifier: Modifier = Modifier,
    canEdit: Boolean = false,
    notice: PlanCalendarNotice? = null,
    onAdd: (() -> Unit)? = null,
    onMove: ((PlanWorkoutAction.Recurring) -> Unit)? = null,
    onReplace: ((PlanWorkoutAction.Recurring) -> Unit)? = null,
    onSkip: ((PlanWorkoutAction.Recurring) -> Unit)? = null,
    onRestore: ((PlanWorkoutAction.Recurring) -> Unit)? = null,
    onManualDate: ((PlanWorkoutAction.Manual) -> Unit)? = null,
    onManualReplace: ((PlanWorkoutAction.Manual) -> Unit)? = null,
    onRemove: ((PlanWorkoutAction.Manual) -> Unit)? = null,
    onDismissNotice: () -> Unit = {},
    onStart: (PlanWorkoutRow) -> Unit = {},
    onExplorePro: () -> Unit = {}
) {
    var savedPage by rememberSaveable { mutableIntStateOf(PlanCalendarRange.CenterPage) }
    val pagerState = rememberPagerState(
        initialPage = savedPage,
        pageCount = { PlanCalendarRange.PageCount }
    )
    LaunchedEffect(pagerState.currentPage) {
        savedPage = pagerState.currentPage
    }
    val scope = rememberCoroutineScope()
    var anchoredToday by remember { mutableStateOf(today) }
    LaunchedEffect(today) {
        val page = WeekPagerAnchor.pageAfterTodayChange(
            currentPage = pagerState.currentPage,
            centerPage = PlanCalendarRange.CenterPage,
            previousToday = anchoredToday,
            today = today
        )
        anchoredToday = today
        if (page != pagerState.currentPage) {
            pagerState.scrollToPage(page)
        }
    }
    val weekStart = PlanCalendarRange.weekStart(today, pagerState.currentPage)
    val grid = MonthGridCalculator.grid(displayedMonth, today)
    val visibleStart = if (expanded) grid.cells.first().date else weekStart
    val visibleEnd = if (expanded) grid.cells.last().date else WeekCalendar.end(weekStart)
    val queryStart = minOf(visibleStart, selectedDate)
    val queryEnd = maxOf(visibleEnd, selectedDate)
    LaunchedEffect(queryStart, queryEnd) {
        onVisibleRange(queryStart, queryEnd)
    }
    LaunchedEffect(weekStart, expanded) {
        if (!expanded) {
            onMonth(WeekCalendar.primaryMonth(weekStart))
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppDimens.screenPadding)
            .testTag(PLAN_CALENDAR)
    ) {
        if (expanded) {
            MonthCalendar(
                grid = grid.copy(cells = grid.cells.map { decorate(it, days) }),
                selectedDate = selectedDate,
                onPreviousMonth = { onMonth(displayedMonth.minusMonths(1)) },
                onNextMonth = { onMonth(displayedMonth.plusMonths(1)) },
                onDayClick = onSelect,
                onCollapse = { onExpanded(false) },
                progressForWeek = { null }
            )
        } else {
            PlanWeekHeader(
                weekStart = weekStart,
                today = today,
                onExpand = { onExpanded(true) },
                onToday = {
                    onSelect(today)
                    onMonth(YearMonth.from(today))
                    scope.launch { pagerState.scrollToPage(PlanCalendarRange.CenterPage) }
                }
            )
            PlanWeekdays()
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AppDimens.calendarCell)
                    .testTag(PLAN_CALENDAR_PAGER)
            ) { page ->
                val pageStart = PlanCalendarRange.weekStart(today, page)
                Row(modifier = Modifier.fillMaxWidth()) {
                    WeekCalendar.dates(pageStart).forEach { date ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("plan-day-$date")
                                .clickable { onSelect(date) }
                        ) {
                            CalendarDayCell(
                                cell = weekCell(date, today, days),
                                selected = date == selectedDate,
                                enabled = true,
                                onClick = { onSelect(date) },
                                onTodayBounds = {},
                                modifier = Modifier.fillMaxWidth(),
                                cellHeight = AppDimens.calendarCell
                            )
                        }
                    }
                }
            }
        }
        key(selectedDate) {
            SelectedDay(
                selectedDate = selectedDate,
                today = today,
                rows = rows,
                canEdit = canEdit,
                failed = failed,
                notice = notice,
                onAdd = onAdd,
                onOpenSession = onOpenSession,
                onMove = onMove,
                onReplace = onReplace,
                onSkip = onSkip,
                onRestore = onRestore,
                onManualDate = onManualDate,
                onManualReplace = onManualReplace,
                onRemove = onRemove,
                onDismissNotice = onDismissNotice,
                onStart = onStart,
                onExplorePro = onExplorePro
            )
        }
    }
}

@Composable
private fun SelectedDay(
    selectedDate: LocalDate,
    today: LocalDate,
    rows: List<PlanWorkoutRow>,
    canEdit: Boolean,
    failed: Boolean,
    notice: PlanCalendarNotice?,
    onAdd: (() -> Unit)?,
    onOpenSession: (Long) -> Unit,
    onMove: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onReplace: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onSkip: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onRestore: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onManualDate: ((PlanWorkoutAction.Manual) -> Unit)?,
    onManualReplace: ((PlanWorkoutAction.Manual) -> Unit)?,
    onRemove: ((PlanWorkoutAction.Manual) -> Unit)?,
    onDismissNotice: () -> Unit,
    onStart: (PlanWorkoutRow) -> Unit,
    onExplorePro: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AppDimens.sectionGap, bottom = AppDimens.itemGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = UiFormatters.longDateWithWeekday(selectedDate),
            style = AppTypeTokens.sectionTitle,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .testTag("plan-selected-$selectedDate")
        )
        if (canEdit && onAdd != null) {
            TextButton(
                onClick = onAdd,
                modifier = Modifier.testTag("plan-add-workout")
            ) {
                Text(stringResource(R.string.plan_calendar_add))
            }
        }
    }
    if (!canEdit) {
        Text(
            text = stringResource(R.string.plan_calendar_locked),
            style = AppTypeTokens.sectionSubtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(bottom = AppDimens.headerStackGap)
                .testTag(PLAN_CALENDAR_LOCKED)
        )
        TextButton(
            onClick = onExplorePro,
            modifier = Modifier
                .defaultMinSize(minHeight = AppDimens.minTouch)
                .padding(bottom = AppDimens.itemGap)
                .testTag(PLAN_CALENDAR_UPGRADE)
        ) {
            Text(stringResource(R.string.timed_set_explore_pro))
        }
    }
    notice?.takeUnless { !canEdit && it == PlanCalendarNotice.ReadOnly }?.let { current ->
        Text(
            text = stringResource(current.messageRes()),
            style = AppTypeTokens.sectionSubtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(bottom = AppDimens.itemGap)
                .clickable { onDismissNotice() }
                .testTag("plan-calendar-notice")
        )
    }
    if (failed) {
        Text(
            text = stringResource(R.string.plan_calendar_failed),
            style = AppTypeTokens.sectionSubtitle,
            color = MaterialTheme.colorScheme.error
        )
    }
    Column(modifier = Modifier.testTag(PLAN_CALENDAR_LIST)) {
        if (rows.isEmpty()) {
            Text(
                text = stringResource(R.string.plan_calendar_empty),
                style = AppTypeTokens.sectionSubtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("plan-calendar-empty")
            )
        } else {
            rows.forEach { row ->
                key(row.key) {
                    PlanWorkoutCard(
                        row = row,
                        onOpenSession = onOpenSession,
                        onMove = onMove,
                        onReplace = onReplace,
                        onSkip = onSkip,
                        onRestore = onRestore,
                        onManualDate = onManualDate,
                        onManualReplace = onManualReplace,
                        onRemove = onRemove,
                        showStart = selectedDate == today && canEdit,
                        onStart = onStart
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanWeekHeader(
    weekStart: LocalDate,
    today: LocalDate,
    onExpand: () -> Unit,
    onToday: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = UiFormatters.monthTitle(WeekCalendar.primaryMonth(weekStart)),
                style = AppTypeTokens.sectionTitle,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = UiFormatters.inclusiveDateRange(weekStart, WeekCalendar.end(weekStart)),
                style = AppTypeTokens.sectionSubtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (weekStart != WeekCalendar.start(today)) {
            TextButton(onClick = onToday) {
                Text(stringResource(R.string.calendar_return_today))
            }
        }
        IconButton(
            onClick = onExpand,
            modifier = Modifier.testTag(PLAN_CALENDAR_EXPAND)
        ) {
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = stringResource(R.string.calendar_show_month)
            )
        }
    }
}

@Composable
private fun PlanWeekdays() {
    val locale = AppLocale.UI
    Row(modifier = Modifier.fillMaxWidth()) {
        weekdayOrder().forEach { day ->
            Text(
                text = day.getDisplayName(TextStyle.SHORT, locale),
                style = AppTypeTokens.statCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("calendar-weekday")
            )
        }
    }
}

@Composable
private fun PlanWorkoutCard(
    row: PlanWorkoutRow,
    onOpenSession: (Long) -> Unit,
    onMove: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onReplace: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onSkip: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onRestore: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onManualDate: ((PlanWorkoutAction.Manual) -> Unit)?,
    onManualReplace: ((PlanWorkoutAction.Manual) -> Unit)?,
    onRemove: ((PlanWorkoutAction.Manual) -> Unit)?,
    showStart: Boolean = false,
    onStart: (PlanWorkoutRow) -> Unit = {}
) {
    val sessionId = row.sessionId
    val openable = row.status == ScheduledWorkoutStatus.COMPLETED && sessionId != null
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = AppDimens.itemGap)
            .testTag("plan-workout-${row.key}")
            .then(
                if (openable) {
                    Modifier
                        .semantics { role = Role.Button }
                        .clickable { onOpenSession(sessionId) }
                } else {
                    Modifier
                }
            ),
        shape = AppShapeTokens.compact,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(AppDimens.itemGap)) {
            Text(
                text = row.templateName,
                style = AppTypeTokens.sectionSubtitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val source = row.source.label()
            if (source != null) {
                Text(
                    text = source,
                    style = AppTypeTokens.statCaption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("plan-workout-source-${row.key}")
                )
            }
            Text(
                text = if (row.skipped) {
                    stringResource(R.string.plan_calendar_skipped)
                } else {
                    row.status.label()
                },
                style = AppTypeTokens.statCaption,
                color = if (row.skipped) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    row.status.color()
                },
                modifier = Modifier.testTag("plan-workout-status-${row.key}")
            )
            PlanWorkoutActions(
                row = row,
                onMove = onMove,
                onReplace = onReplace,
                onSkip = onSkip,
                onRestore = onRestore,
                onManualDate = onManualDate,
                onManualReplace = onManualReplace,
                onRemove = onRemove,
                showStart = showStart,
                onStart = onStart
            )
        }
    }
}

@Composable
private fun PlanWorkoutSource.label(): String? {
    val schedule = this as? PlanWorkoutSource.Schedule ?: return null
    val detail = when (schedule.mode) {
        ScheduleCycleMode.WEEKLY -> schedule.dayIndex?.let { weekdayLabel(it) }
        ScheduleCycleMode.AB -> schedule.dayIndex?.let { index ->
            stringResource(
                if (index < ScheduleCycleMode.WEEKLY_LENGTH_DAYS) {
                    R.string.schedule_editor_week_a
                } else {
                    R.string.schedule_editor_week_b
                }
            )
        }
        ScheduleCycleMode.CUSTOM -> {
            val index = schedule.dayIndex
            val length = schedule.lengthDays
            if (index != null && length != null) {
                stringResource(R.string.plan_calendar_custom_day, index + 1, length)
            } else {
                null
            }
        }
        null -> null
    }
    return if (detail == null) {
        schedule.name
    } else {
        stringResource(R.string.plan_calendar_source, schedule.name, detail)
    }
}

@Composable
private fun weekdayLabel(dayIndex: Int): String {
    val day = when (Math.floorMod(dayIndex, 7)) {
        0 -> DayOfWeek.MONDAY
        1 -> DayOfWeek.TUESDAY
        2 -> DayOfWeek.WEDNESDAY
        3 -> DayOfWeek.THURSDAY
        4 -> DayOfWeek.FRIDAY
        5 -> DayOfWeek.SATURDAY
        else -> DayOfWeek.SUNDAY
    }
    return day.getDisplayName(TextStyle.FULL, AppLocale.UI)
}

@Composable
private fun ScheduledWorkoutStatus.label(): String {
    return stringResource(
        when (this) {
            ScheduledWorkoutStatus.PLANNED -> R.string.plan_calendar_planned
            ScheduledWorkoutStatus.IN_PROGRESS -> R.string.plan_calendar_in_progress
            ScheduledWorkoutStatus.COMPLETED -> R.string.workout_status_completed
        }
    )
}

@Composable
private fun ScheduledWorkoutStatus.color() = when (this) {
    ScheduledWorkoutStatus.PLANNED -> MaterialTheme.colorScheme.onSurfaceVariant
    ScheduledWorkoutStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primary
    ScheduledWorkoutStatus.COMPLETED -> StrictBrand.lime
}

@Composable
private fun PlanWorkoutActions(
    row: PlanWorkoutRow,
    onMove: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onReplace: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onSkip: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onRestore: ((PlanWorkoutAction.Recurring) -> Unit)?,
    onManualDate: ((PlanWorkoutAction.Manual) -> Unit)?,
    onManualReplace: ((PlanWorkoutAction.Manual) -> Unit)?,
    onRemove: ((PlanWorkoutAction.Manual) -> Unit)?,
    showStart: Boolean = false,
    onStart: (PlanWorkoutRow) -> Unit = {}
) {
    val resume = row.status == ScheduledWorkoutStatus.IN_PROGRESS && row.sessionId != null
    val start = showStart &&
        !row.skipped &&
        row.status == ScheduledWorkoutStatus.PLANNED &&
        row.templateId != null &&
        row.action != null
    if (!resume && !start && (row.action?.mutable != true)) {
        return
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        if (resume) {
            TextButton(
                onClick = { onStart(row) },
                modifier = Modifier.testTag("plan-action-resume-${row.key}")
            ) {
                Text(stringResource(R.string.action_continue))
            }
        } else if (start) {
            TextButton(
                onClick = { onStart(row) },
                modifier = Modifier.testTag("plan-action-start-${row.key}")
            ) {
                Text(stringResource(R.string.action_start_workout))
            }
        }
        val action = row.action ?: return@Row
        if (!action.mutable) {
            return@Row
        }
        when (action) {
            is PlanWorkoutAction.Recurring -> {
                if (action.skipped) {
                    if (onRestore != null) {
                        TextButton(
                            onClick = { onRestore(action) },
                            modifier = Modifier.testTag("plan-action-restore-${row.key}")
                        ) {
                            Text(stringResource(R.string.plan_calendar_restore))
                        }
                    }
                } else {
                    if (onMove != null) {
                        TextButton(
                            onClick = { onMove(action) },
                            modifier = Modifier.testTag("plan-action-move-${row.key}")
                        ) {
                            Text(stringResource(R.string.plan_calendar_move))
                        }
                    }
                    if (onReplace != null) {
                        TextButton(
                            onClick = { onReplace(action) },
                            modifier = Modifier.testTag("plan-action-replace-${row.key}")
                        ) {
                            Text(stringResource(R.string.plan_calendar_replace))
                        }
                    }
                    if (onSkip != null) {
                        TextButton(
                            onClick = { onSkip(action) },
                            modifier = Modifier.testTag("plan-action-skip-${row.key}")
                        ) {
                            Text(stringResource(R.string.plan_calendar_skip))
                        }
                    }
                }
            }
            is PlanWorkoutAction.Manual -> {
                if (onManualDate != null) {
                    TextButton(
                        onClick = { onManualDate(action) },
                        modifier = Modifier.testTag("plan-action-date-${row.key}")
                    ) {
                        Text(stringResource(R.string.plan_calendar_change_date))
                    }
                }
                if (onManualReplace != null) {
                    TextButton(
                        onClick = { onManualReplace(action) },
                        modifier = Modifier.testTag("plan-action-replace-${row.key}")
                    ) {
                        Text(stringResource(R.string.plan_calendar_replace))
                    }
                }
                if (onRemove != null) {
                    TextButton(
                        onClick = { onRemove(action) },
                        modifier = Modifier.testTag("plan-action-remove-${row.key}")
                    ) {
                        Text(stringResource(R.string.plan_calendar_remove))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanCalendarDialogs(
    dialog: PlanCalendarDialog?,
    templates: List<PlanTemplateChoice>,
    onDismiss: () -> Unit,
    onMove: (LocalDate) -> Unit,
    onTemplate: (Long) -> Unit,
    onSkip: () -> Unit,
    onRestore: () -> Unit,
    onRemove: () -> Unit
) {
    when (dialog) {
        null -> Unit
        is PlanCalendarDialog.Move -> {
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = dialog.initial.toEpochMillisUtc()
            )
            DatePickerDialog(
                onDismissRequest = onDismiss,
                confirmButton = {
                    TextButton(
                        onClick = {
                            val selected = pickerState.selectedDateMillis?.toLocalDateUtc()
                            if (selected != null) {
                                onMove(selected)
                            }
                        },
                        modifier = Modifier.testTag("plan-date-confirm")
                    ) {
                        Text(stringResource(R.string.action_save))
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
        is PlanCalendarDialog.PickTemplate -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.schedule_editor_pick_title)) },
                text = {
                    if (templates.isEmpty()) {
                        Text(stringResource(R.string.schedule_editor_no_templates))
                    } else {
                        Column {
                            templates.forEach { template ->
                                TextButton(
                                    onClick = { onTemplate(template.id) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("plan-template-${template.id}")
                                ) {
                                    Text(template.name, modifier = Modifier.fillMaxWidth())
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
        is PlanCalendarDialog.ConfirmSkip -> ConfirmPlanAction(
            title = stringResource(R.string.plan_calendar_skip_title),
            message = stringResource(R.string.plan_calendar_skip_message),
            confirm = stringResource(R.string.plan_calendar_skip),
            onConfirm = onSkip,
            onDismiss = onDismiss
        )
        is PlanCalendarDialog.ConfirmRestore -> ConfirmPlanAction(
            title = stringResource(R.string.plan_calendar_restore_title),
            message = stringResource(R.string.plan_calendar_restore_message),
            confirm = stringResource(R.string.plan_calendar_restore),
            onConfirm = onRestore,
            onDismiss = onDismiss
        )
        is PlanCalendarDialog.ConfirmRemove -> ConfirmPlanAction(
            title = stringResource(R.string.plan_calendar_remove_title),
            message = stringResource(R.string.plan_calendar_remove_message),
            confirm = stringResource(R.string.plan_calendar_remove),
            onConfirm = onRemove,
            onDismiss = onDismiss
        )
    }
}

@Composable
private fun ConfirmPlanAction(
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
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("plan-confirm-action")) {
                Text(confirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private fun PlanCalendarNotice.messageRes(): Int {
    return when (this) {
        PlanCalendarNotice.Saved -> R.string.plan_calendar_saved
        PlanCalendarNotice.ReadOnly -> R.string.plan_calendar_read_only
        PlanCalendarNotice.Rejected -> R.string.plan_calendar_rejected
        PlanCalendarNotice.Duplicate -> R.string.plan_calendar_duplicate
    }
}

private fun decorate(cell: CalendarCell, days: Map<LocalDate, PlanDayState>): CalendarCell {
    val state = days[cell.date]
    return cell.copy(
        completedWorkoutCount = (state?.completed ?: 0) + (state?.unscheduledCompleted ?: 0),
        plannedWorkoutCount = ((state?.scheduled ?: 0) - (state?.completed ?: 0)).coerceAtLeast(0),
        markOverride = state?.mark ?: CalendarWorkoutMark.None,
        progressLabel = null
    )
}

private fun weekCell(
    date: LocalDate,
    today: LocalDate,
    days: Map<LocalDate, PlanDayState>
): CalendarCell {
    return decorate(
        CalendarCell(
            date = date,
            inDisplayedMonth = true,
            isToday = date == today,
            completedWorkoutCount = 0,
            isFuture = date.isAfter(today)
        ),
        days
    )
}
