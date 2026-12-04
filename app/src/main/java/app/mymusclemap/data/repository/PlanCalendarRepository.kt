package app.mymusclemap.data.repository

import app.mymusclemap.data.local.WorkoutSessionDao
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.domain.schedule.PlanCalendarMerge
import app.mymusclemap.domain.schedule.PlanCalendarWindow
import app.mymusclemap.domain.schedule.PlanSessionFact
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.workout.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

interface PlanCalendarReadings {
    fun observe(
        start: LocalDate,
        endInclusive: LocalDate,
        today: LocalDate,
        access: SchedulingAccess
    ): Flow<PlanCalendarWindow>
}

/**
 * One read of the visible calendar range. Active and historical projections are
 * combined here so the screen does not query schedule tables itself.
 * Browsing does not insert occurrences.
 */
class PlanCalendarRepository(
    private val scheduling: SchedulingRepository,
    private val sessions: WorkoutSessionDao
) : PlanCalendarReadings {
    override fun observe(
        start: LocalDate,
        endInclusive: LocalDate,
        today: LocalDate,
        access: SchedulingAccess
    ): Flow<PlanCalendarWindow> {
        if (endInclusive.isBefore(start)) {
            return flowOf(PlanCalendarWindow(emptyMap(), emptyMap()))
        }
        val startText = start.toString()
        val endText = endInclusive.toString()
        return combine(
            scheduling.observe(start, endInclusive, ScheduleQueryPurpose.ACTIVE_PLANNING, access),
            scheduling.observe(start, endInclusive, ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS, access),
            sessions.observeBetween(startText, endText)
        ) { active, historical, sessionRows ->
            PlanCalendarMerge.window(
                today = today,
                start = start,
                endInclusive = endInclusive,
                active = active,
                historical = historical,
                sessions = sessionRows.mapNotNull { it.toFact() },
                canPlan = access.canActivelySchedule
            )
        }
    }
}

internal object IdlePlanCalendarReadings : PlanCalendarReadings {
    override fun observe(
        start: LocalDate,
        endInclusive: LocalDate,
        today: LocalDate,
        access: SchedulingAccess
    ): Flow<PlanCalendarWindow> = flowOf(PlanCalendarWindow(emptyMap(), emptyMap()))
}

private fun WorkoutSessionEntity.toFact(): PlanSessionFact? {
    val parsed = runCatching { LocalDate.parse(workoutDate) }.getOrNull() ?: return null
    val sessionStatus = SessionStatus.entries.firstOrNull { it.name == status } ?: return null
    if (sessionStatus != SessionStatus.COMPLETED && sessionStatus != SessionStatus.IN_PROGRESS) {
        return null
    }
    return PlanSessionFact(
        id = id,
        date = parsed,
        templateName = templateName,
        status = sessionStatus,
        scheduledWorkoutId = scheduledWorkoutId
    )
}
