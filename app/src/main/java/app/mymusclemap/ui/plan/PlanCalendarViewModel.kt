package app.mymusclemap.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mymusclemap.data.repository.IdleScheduleOccurrenceEdits
import app.mymusclemap.data.repository.PlanCalendarReadings
import app.mymusclemap.data.repository.ScheduleOccurrenceEdits
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.calendar.WeekCalendar
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.OccurrenceEditResult
import app.mymusclemap.domain.schedule.PlanCalendarWindow
import app.mymusclemap.domain.schedule.PlanWorkoutAction
import app.mymusclemap.domain.schedule.PlanWorkoutRow
import app.mymusclemap.domain.schedule.RecurringOccurrenceTarget
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.domain.workout.StartWorkoutResult
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlanTemplateChoice(
    val id: Long,
    val name: String
)

enum class PlanCalendarNotice {
    Saved,
    ReadOnly,
    Rejected,
    Duplicate
}

sealed interface PlanCalendarDialog {
    data class Move(
        val recurring: PlanWorkoutAction.Recurring?,
        val manualId: Long?,
        val initial: LocalDate
    ) : PlanCalendarDialog

    data class PickTemplate(
        val recurring: PlanWorkoutAction.Recurring?,
        val manualId: Long?,
        val addOn: LocalDate?
    ) : PlanCalendarDialog

    data class ConfirmSkip(val action: PlanWorkoutAction.Recurring) : PlanCalendarDialog
    data class ConfirmRestore(val action: PlanWorkoutAction.Recurring) : PlanCalendarDialog
    data class ConfirmRemove(val id: Long) : PlanCalendarDialog
}

data class PlanCalendarUiState(
    val today: LocalDate,
    val window: PlanCalendarWindow = PlanCalendarWindow(emptyMap(), emptyMap()),
    val loading: Boolean = true,
    val failed: Boolean = false,
    val canPlan: Boolean = false,
    val templates: List<PlanTemplateChoice> = emptyList(),
    val dialog: PlanCalendarDialog? = null,
    val notice: PlanCalendarNotice? = null
)

/**
 * Reads the visible calendar range and applies one occurrence edit at a time.
 * Browsing does not write. A command writes only the targeted row.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanCalendarViewModel(
    private val readings: PlanCalendarReadings,
    private val dates: DateProvider,
    entitlements: FeatureEntitlements = OpenFeatureEntitlements,
    private val edits: ScheduleOccurrenceEdits = IdleScheduleOccurrenceEdits,
    templates: Flow<List<PlanTemplateChoice>> = flowOf(emptyList()),
    private val sessions: WorkoutSessionRepository? = null
) : ViewModel() {
    private val bounds = MutableStateFlow(currentWeek(dates.today()))
    private val dialog = MutableStateFlow<PlanCalendarDialog?>(null)
    private val notice = MutableStateFlow<PlanCalendarNotice?>(null)
    private val startedSessionId = MutableStateFlow<Long?>(null)
    private val starting = MutableStateFlow(false)
    val startedSession: StateFlow<Long?> = startedSessionId

    private val calendar = combine(
        bounds,
        dates.observeToday(),
        entitlements.changes()
    ) { range, today, _ ->
        Triple(range, today, SchedulingAccess.from(entitlements))
    }.flatMapLatest { (range, today, access) ->
        readings.observe(range.first, range.second, today, access)
            .map { window ->
                PlanCalendarUiState(
                    today = today,
                    window = window,
                    loading = false,
                    failed = false,
                    canPlan = access.canActivelySchedule
                )
            }
            .catch {
                emit(
                    PlanCalendarUiState(
                        today = today,
                        loading = false,
                        failed = true,
                        canPlan = access.canActivelySchedule
                    )
                )
            }
    }

    val uiState: StateFlow<PlanCalendarUiState> = combine(
        calendar,
        dialog,
        notice,
        templates
    ) { base, currentDialog, currentNotice, choices ->
        base.copy(dialog = currentDialog, notice = currentNotice, templates = choices)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        PlanCalendarUiState(today = dates.today())
    )

    fun show(start: LocalDate, endInclusive: LocalDate) {
        if (endInclusive.isBefore(start)) {
            return
        }
        bounds.value = start to endInclusive
    }

    fun beginAdd(date: LocalDate) {
        if (!uiState.value.canPlan) {
            notice.value = PlanCalendarNotice.ReadOnly
            return
        }
        dialog.value = PlanCalendarDialog.PickTemplate(recurring = null, manualId = null, addOn = date)
    }

    fun beginMove(action: PlanWorkoutAction.Recurring, current: LocalDate) {
        dialog.value = PlanCalendarDialog.Move(action, manualId = null, initial = current)
    }

    fun beginManualDate(action: PlanWorkoutAction.Manual, current: LocalDate) {
        dialog.value = PlanCalendarDialog.Move(recurring = null, manualId = action.id, initial = current)
    }

    fun beginReplace(action: PlanWorkoutAction.Recurring) {
        dialog.value = PlanCalendarDialog.PickTemplate(action, manualId = null, addOn = null)
    }

    fun beginManualReplace(action: PlanWorkoutAction.Manual) {
        dialog.value = PlanCalendarDialog.PickTemplate(recurring = null, manualId = action.id, addOn = null)
    }

    fun beginSkip(action: PlanWorkoutAction.Recurring) {
        dialog.value = PlanCalendarDialog.ConfirmSkip(action)
    }

    fun beginRestore(action: PlanWorkoutAction.Recurring) {
        dialog.value = PlanCalendarDialog.ConfirmRestore(action)
    }

    fun beginRemove(action: PlanWorkoutAction.Manual) {
        dialog.value = PlanCalendarDialog.ConfirmRemove(action.id)
    }

    fun dismissDialog() {
        dialog.value = null
    }

    fun dismissNotice() {
        notice.value = null
    }

    fun start(row: PlanWorkoutRow) {
        if (row.status == ScheduledWorkoutStatus.IN_PROGRESS) {
            val sessionId = row.sessionId ?: return
            startedSessionId.value = sessionId
            return
        }
        if (!uiState.value.canPlan) {
            notice.value = PlanCalendarNotice.ReadOnly
            return
        }
        if (row.skipped || row.status != ScheduledWorkoutStatus.PLANNED || row.templateId == null) {
            return
        }
        val templateId = row.templateId
        val sessionRepository = sessions ?: run {
            notice.value = PlanCalendarNotice.Rejected
            return
        }
        if (starting.value) {
            return
        }
        starting.value = true
        viewModelScope.launch {
            try {
                val prepared = when (val action = row.action) {
                    is PlanWorkoutAction.Recurring -> edits.prepareRecurringStart(action.toTarget())
                    is PlanWorkoutAction.Manual -> edits.prepareManualStart(action.id)
                    null -> OccurrenceEditResult.NotFound
                }
                when (prepared) {
                    is OccurrenceEditResult.Saved -> {
                        when (val result = sessionRepository.start(templateId, prepared.id)) {
                            is StartWorkoutResult.Started -> startedSessionId.value = result.sessionId
                            else -> notice.value = PlanCalendarNotice.Rejected
                        }
                    }
                    else -> notice.value = prepared.toNotice()
                }
            } finally {
                starting.value = false
            }
        }
    }

    fun consumeStartedSession() {
        startedSessionId.value = null
    }

    fun confirmMove(date: LocalDate) {
        val current = dialog.value as? PlanCalendarDialog.Move ?: return
        dialog.value = null
        val recurring = current.recurring
        val manualId = current.manualId
        launch {
            if (recurring != null) {
                edits.moveRecurring(recurring.toTarget(), date)
            } else if (manualId != null) {
                edits.rescheduleManual(manualId, date)
            } else {
                OccurrenceEditResult.NotFound
            }
        }
    }

    fun confirmTemplate(templateId: Long) {
        val current = dialog.value as? PlanCalendarDialog.PickTemplate ?: return
        dialog.value = null
        launch {
            when {
                current.addOn != null -> edits.scheduleManual(templateId, current.addOn)
                current.recurring != null -> edits.replaceRecurring(current.recurring.toTarget(), templateId)
                current.manualId != null -> edits.replaceManual(current.manualId, templateId)
                else -> OccurrenceEditResult.NotFound
            }
        }
    }

    fun confirmSkip() {
        val current = dialog.value as? PlanCalendarDialog.ConfirmSkip ?: return
        dialog.value = null
        launch { edits.skipRecurring(current.action.toTarget()) }
    }

    fun confirmRestore() {
        val current = dialog.value as? PlanCalendarDialog.ConfirmRestore ?: return
        dialog.value = null
        launch { edits.restoreRecurring(current.action.toTarget()) }
    }

    fun confirmRemove() {
        val current = dialog.value as? PlanCalendarDialog.ConfirmRemove ?: return
        dialog.value = null
        launch { edits.cancelManual(current.id) }
    }

    private fun launch(command: suspend () -> OccurrenceEditResult) {
        viewModelScope.launch {
            notice.value = command().toNotice()
        }
    }

    private fun currentWeek(today: LocalDate): Pair<LocalDate, LocalDate> {
        val start = WeekCalendar.start(today)
        return start to WeekCalendar.end(start)
    }
}

private fun PlanWorkoutAction.Recurring.toTarget(): RecurringOccurrenceTarget {
    return RecurringOccurrenceTarget(activationId, slotId, nominalDate)
}

private fun OccurrenceEditResult.toNotice(): PlanCalendarNotice {
    return when (this) {
        is OccurrenceEditResult.Saved, OccurrenceEditResult.Unchanged -> PlanCalendarNotice.Saved
        OccurrenceEditResult.ReadOnly -> PlanCalendarNotice.ReadOnly
        OccurrenceEditResult.Duplicate -> PlanCalendarNotice.Duplicate
        OccurrenceEditResult.NotFound,
        OccurrenceEditResult.TemplateNotFound,
        OccurrenceEditResult.TemplateArchived,
        OccurrenceEditResult.LinkedToSession,
        OccurrenceEditResult.ClosedActivation,
        OccurrenceEditResult.OutsideActivation,
        OccurrenceEditResult.Suspended -> PlanCalendarNotice.Rejected
    }
}
