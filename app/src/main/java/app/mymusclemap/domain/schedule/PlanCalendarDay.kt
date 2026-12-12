package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.calendar.CalendarWorkoutMark
import app.mymusclemap.domain.calendar.WeekCalendar
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.domain.workout.SessionStatus
import java.time.LocalDate

/**
 * One workout fact used by the Plan calendar day mark.
 * [SKIPPED] and cancelled facts are omitted from both the counter and the outline.
 * An unscheduled completion never completes a different scheduled occurrence.
 */
enum class PlanItem {
    PLANNED,
    IN_PROGRESS,
    COMPLETED,
    SKIPPED,
    UNSCHEDULED_COMPLETED,
    UNSCHEDULED_ACTIVE
}

data class PlanDayState(
    val mark: CalendarWorkoutMark,
    val completed: Int,
    val scheduled: Int,
    val unscheduledCompleted: Int = 0
) {
    /** Kept for adherence and tests. Calendar date cells do not draw it. */
    val counter: String?
        get() = if (scheduled > 1) "$completed/$scheduled" else null
}

/** Where a listed workout came from. Manual rows have no schedule. */
sealed interface PlanWorkoutSource {
    data object None : PlanWorkoutSource

    data class Schedule(
        val name: String,
        val mode: ScheduleCycleMode?,
        val dayIndex: Int?,
        val lengthDays: Int?
    ) : PlanWorkoutSource
}

data class PlanWorkoutRow(
    val key: String,
    val templateName: String,
    val source: PlanWorkoutSource,
    val status: ScheduledWorkoutStatus,
    val sessionId: Long?,
    val skipped: Boolean = false,
    val action: PlanWorkoutAction? = null,
    val templateId: Long? = null,
    val materializedId: Long? = null
)

sealed interface PlanWorkoutAction {
    val mutable: Boolean

    data class Recurring(
        val activationId: Long,
        val slotId: Long,
        val nominalDate: LocalDate,
        val skipped: Boolean,
        override val mutable: Boolean
    ) : PlanWorkoutAction

    data class Manual(
        val id: Long,
        override val mutable: Boolean
    ) : PlanWorkoutAction
}

data class PlanSessionFact(
    val id: Long,
    val date: LocalDate,
    val templateName: String,
    val status: SessionStatus,
    val scheduledWorkoutId: Long?
)

data class PlanCalendarWindow(
    val days: Map<LocalDate, PlanDayState>,
    val rows: Map<LocalDate, List<PlanWorkoutRow>>
)

/**
 * Shared day mark for the Plan calendar and the Overview calendar.
 * Overview copies [PlanDayState.mark] and leaves [PlanDayState.counter] off the cell.
 */
object PlanCalendarDay {
    fun state(items: List<PlanItem>): PlanDayState {
        val scheduled = items.filter { it == PlanItem.PLANNED || it == PlanItem.IN_PROGRESS || it == PlanItem.COMPLETED }
        val completed = scheduled.count { it == PlanItem.COMPLETED }
        val outstanding = scheduled.size - completed
        val unscheduledCompleted = items.count { it == PlanItem.UNSCHEDULED_COMPLETED }
        val mark = when {
            outstanding > 0 -> CalendarWorkoutMark.Planned
            completed + unscheduledCompleted > 0 -> CalendarWorkoutMark.Completed
            else -> CalendarWorkoutMark.None
        }
        return PlanDayState(mark, completed, scheduled.size, unscheduledCompleted)
    }
}

/**
 * Chooses active planning for today and the future, and historical obligations
 * only for earlier dates. Completed sessions that are not already on an occurrence
 * stay visible on their own.
 */
object PlanCalendarMerge {
    fun window(
        today: LocalDate,
        start: LocalDate,
        endInclusive: LocalDate,
        active: List<ProjectedOccurrence>,
        historical: List<ProjectedOccurrence>,
        sessions: List<PlanSessionFact>,
        canPlan: Boolean = false
    ): PlanCalendarWindow {
        if (endInclusive.isBefore(start)) {
            return PlanCalendarWindow(emptyMap(), emptyMap())
        }
        val days = linkedMapOf<LocalDate, PlanDayState>()
        val rows = linkedMapOf<LocalDate, List<PlanWorkoutRow>>()
        var date = start
        while (!date.isAfter(endInclusive)) {
            val occurrences = occurrencesOn(date, today, active, historical)
            val linked = sessions.filter { session ->
                session.date == date && occurrences.any { covers(it, session) }
            }.map { it.id }.toSet()
            val extra = sessions.filter { it.date == date && it.id !in linked && it.status.countsOnCalendar() }
            val items = occurrences.map { it.toItem() } + extra.map { it.toItem() }
            days[date] = PlanCalendarDay.state(items)
            rows[date] = rowsFor(occurrences, extra, canPlan, today)
            date = date.plusDays(1)
        }
        return PlanCalendarWindow(days, rows)
    }

    private fun occurrencesOn(
        date: LocalDate,
        today: LocalDate,
        active: List<ProjectedOccurrence>,
        historical: List<ProjectedOccurrence>
    ): List<ProjectedOccurrence> {
        val source = if (date.isBefore(today)) {
            historical.filter { it.scheduledDate == date }
        } else {
            val live = active.filter { it.scheduledDate == date }
            val liveKeys = live.map { it.identity.key() }.toSet()
            val retainedHistory = historical.filter { occurrence ->
                occurrence.scheduledDate == date &&
                    occurrence.status != ScheduledWorkoutStatus.PLANNED &&
                    occurrence.identity.key() !in liveKeys
            }
            live + retainedHistory
        }
        return source
    }

    private fun covers(occurrence: ProjectedOccurrence, session: PlanSessionFact): Boolean {
        if (occurrence.sessionId == session.id) {
            return true
        }
        val scheduledId = session.scheduledWorkoutId ?: return false
        return occurrence.materializedId == scheduledId
    }

    private fun rowsFor(
        occurrences: List<ProjectedOccurrence>,
        extra: List<PlanSessionFact>,
        canPlan: Boolean,
        today: LocalDate
    ): List<PlanWorkoutRow> {
        val planned = occurrences.map { occurrence ->
            PlanWorkoutRow(
                key = occurrence.identity.key(),
                templateName = occurrence.templateName,
                source = occurrence.sourceLabel(),
                status = occurrence.status,
                sessionId = occurrence.sessionId,
                skipped = occurrence.skipped,
                action = occurrence.action(canPlan, today),
                templateId = occurrence.templateId,
                materializedId = occurrence.materializedId
            )
        }
        val added = extra.map { session ->
            PlanWorkoutRow(
                key = "session-${session.id}",
                templateName = session.templateName,
                source = PlanWorkoutSource.None,
                status = if (session.status == SessionStatus.COMPLETED) {
                    ScheduledWorkoutStatus.COMPLETED
                } else {
                    ScheduledWorkoutStatus.IN_PROGRESS
                },
                sessionId = session.id
            )
        }
        return planned + added
    }

    private fun ProjectedOccurrence.toItem(): PlanItem {
        if (skipped) {
            return PlanItem.SKIPPED
        }
        return when (status) {
            ScheduledWorkoutStatus.PLANNED -> PlanItem.PLANNED
            ScheduledWorkoutStatus.IN_PROGRESS -> PlanItem.IN_PROGRESS
            ScheduledWorkoutStatus.COMPLETED -> PlanItem.COMPLETED
        }
    }

    private fun PlanSessionFact.toItem(): PlanItem {
        return if (status == SessionStatus.COMPLETED) {
            PlanItem.UNSCHEDULED_COMPLETED
        } else {
            PlanItem.UNSCHEDULED_ACTIVE
        }
    }

    private fun SessionStatus.countsOnCalendar(): Boolean {
        return this == SessionStatus.COMPLETED || this == SessionStatus.IN_PROGRESS
    }

    private fun ProjectedOccurrence.action(canPlan: Boolean, today: LocalDate): PlanWorkoutAction? {
        val linked = sessionStatus == SessionStatus.COMPLETED || sessionStatus == SessionStatus.IN_PROGRESS
        val scheduleOpen = when (identity) {
            is ProjectedIdentity.Manual -> true
            is ProjectedIdentity.Recurring ->
                activationOpen && (plannedEndsOn == null || !plannedEndsOn.isBefore(today))
        }
        val mutable = canPlan && scheduleOpen && !linked
        return when (val identity = identity) {
            is ProjectedIdentity.Recurring -> PlanWorkoutAction.Recurring(
                activationId = identity.activationId,
                slotId = identity.slotId,
                nominalDate = identity.nominalDate,
                skipped = skipped,
                mutable = mutable
            )
            is ProjectedIdentity.Manual -> PlanWorkoutAction.Manual(
                id = identity.scheduledWorkoutId,
                mutable = mutable && !skipped
            )
        }
    }

    private fun ProjectedIdentity.key(): String {
        return when (this) {
            is ProjectedIdentity.Recurring -> "recurring-$activationId-$slotId-$nominalDate"
            is ProjectedIdentity.Manual -> "manual-$scheduledWorkoutId"
        }
    }

    private fun ProjectedOccurrence.sourceLabel(): PlanWorkoutSource {
        val name = scheduleName
        if (source != ProjectedSource.RECURRING || name.isNullOrBlank()) {
            return PlanWorkoutSource.None
        }
        return PlanWorkoutSource.Schedule(name, cycleMode, dayIndex, cycleLengthDays)
    }
}

/** Week pager math shared by the Plan calendar. Pages are centered on the current week. */
object PlanCalendarRange {
    const val CenterPage = 500
    const val PageCount = 1001

    fun weekStart(today: LocalDate, page: Int): LocalDate {
        return WeekCalendar.start(today).plusWeeks((page - CenterPage).toLong())
    }
}
