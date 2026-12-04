package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.WorkoutPlanAccess
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.domain.workout.SessionStatus
import java.time.LocalDate

/**
 * Why a caller is reading the schedule.
 *
 * [ACTIVE_PLANNING] is the live plan for the calendar, overview and quick start.
 * It is empty when the account cannot actively schedule. Dates come from activations
 * that still cover them: a stopped activation does not produce obligations on or
 * after its stop date.
 *
 * [HISTORICAL_OBLIGATIONS] is for adherence, statistics and reports. It includes
 * missed occurrences that were never stored, including after the schedule was
 * stopped, and it does not require the schedule to still be active. It still stops
 * at the activation's effective end, so nothing is invented past that date.
 *
 * Both purposes drop skipped rows and entitlement-suspended rows. A linked session
 * stays on the occurrence it was started from.
 */
enum class ScheduleQueryPurpose {
    ACTIVE_PLANNING,
    HISTORICAL_OBLIGATIONS
}

/**
 * Whether the account may see an active plan. This is not a billing client.
 * Free accounts keep historical obligations and lose active ones.
 */
data class SchedulingAccess(
    val canActivelySchedule: Boolean
) {
    companion object {
        fun from(entitlements: FeatureEntitlements): SchedulingAccess {
            return SchedulingAccess(WorkoutPlanAccess.canSchedule(entitlements))
        }
    }
}

enum class ProjectedSource {
    RECURRING,
    MANUAL
}

/** Recurring identity is the Room key. A manual workout is its own row. */
sealed interface ProjectedIdentity {
    data class Recurring(
        val activationId: Long,
        val slotId: Long,
        val nominalDate: LocalDate
    ) : ProjectedIdentity

    data class Manual(val scheduledWorkoutId: Long) : ProjectedIdentity
}

data class ScheduleDefinition(
    val id: Long,
    val name: String
)

/**
 * One stored scheduled_workouts row, with the session linked by scheduledWorkoutId.
 * A recurring row has activation, slot and nominal date. A manual row has none of them.
 */
data class StoredScheduledWorkout(
    val id: Long,
    val scheduledDate: LocalDate,
    val originalScheduledDate: LocalDate,
    val nominalDate: LocalDate?,
    val templateId: Long?,
    val templateName: String,
    val activationId: Long?,
    val slotId: Long?,
    val periodIndex: Int?,
    val cancelledAt: Long?,
    val entitlementSuspendedOn: LocalDate?,
    val sessionId: Long?,
    val sessionStatus: SessionStatus?,
    val createdAt: Long
) {
    val recurringIdentity: OccurrenceIdentity?
        get() {
            val activation = activationId ?: return null
            val slot = slotId ?: return null
            val nominal = nominalDate ?: return null
            return OccurrenceIdentity(activation, slot, nominal)
        }

    val isManual: Boolean
        get() = activationId == null && slotId == null && nominalDate == null && periodIndex == null
}

data class ProjectionRequest(
    val start: LocalDate,
    val endInclusive: LocalDate,
    val purpose: ScheduleQueryPurpose,
    val access: SchedulingAccess,
    val schedules: List<ScheduleDefinition>,
    val activations: List<RecurrenceActivation>,
    val revisions: List<RecurrenceRevision>,
    val stored: List<StoredScheduledWorkout>
)

/**
 * One planned workout, whether it exists only as a recurrence or also as a row.
 * [scheduledDate] is where it belongs on the calendar. [nominalDate] is the
 * occurrence identity for a recurring slot and does not move when the row is rescheduled.
 */
data class ProjectedOccurrence(
    val identity: ProjectedIdentity,
    val source: ProjectedSource,
    val scheduleId: Long?,
    val scheduleName: String?,
    val activationId: Long?,
    val slotId: Long?,
    val revisionId: Long?,
    val periodIndex: Int?,
    val nominalDate: LocalDate,
    val scheduledDate: LocalDate,
    val templateId: Long?,
    val templateName: String,
    val position: Int,
    val materializedId: Long?,
    val sessionId: Long?,
    val sessionStatus: SessionStatus?,
    val status: ScheduledWorkoutStatus,
    val dayIndex: Int? = null,
    val cycleMode: ScheduleCycleMode? = null,
    val cycleLengthDays: Int? = null,
    val skipped: Boolean = false,
    val activationOpen: Boolean = false,
    val plannedEndsOn: LocalDate? = null
)
