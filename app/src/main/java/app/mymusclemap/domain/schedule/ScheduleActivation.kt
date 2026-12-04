package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduleStopReason
import java.time.LocalDate

/** How a schedule appears in Plan / Schedules. */
enum class SchedulePhase {
    INACTIVE,
    SCHEDULED,
    ACTIVE,
    ENDED,
    ENTITLEMENT
}

/** One stored activation period, used for phase and overlap decisions. */
data class ActivationFacts(
    val id: Long,
    val scheduleId: Long,
    val startsOn: LocalDate,
    val plannedEndsOn: LocalDate?,
    val stoppedOn: LocalDate?,
    val stopReason: ScheduleStopReason?
)

/** A planned end that has passed and must release [ActivationFacts] so another period can open. */
data class NaturalCompletion(
    val id: Long,
    val stoppedOn: LocalDate
)

/**
 * Activation lifecycle that does not calculate recurrence.
 * Day alignment stays in [RecurrenceEngine]. This object only decides whether a period
 * is open, how it stops, and whether two inclusive ranges share a date.
 */
object ScheduleLifecycle {
    fun naturalCompletions(today: LocalDate, activations: List<ActivationFacts>): List<NaturalCompletion> {
        return activations.mapNotNull { row ->
            val planned = row.plannedEndsOn ?: return@mapNotNull null
            if (row.stoppedOn != null || !planned.isBefore(today)) {
                return@mapNotNull null
            }
            NaturalCompletion(row.id, planned.plusDays(1))
        }
    }

    fun phase(today: LocalDate, activations: List<ActivationFacts>): SchedulePhase {
        if (activations.isEmpty()) {
            return SchedulePhase.INACTIVE
        }
        val current = activations.firstOrNull { it.stoppedOn == null }
            ?: activations.maxWith(compareBy<ActivationFacts> { it.startsOn }.thenBy { it.id })
        if (current.stoppedOn == null) {
            val planned = current.plannedEndsOn
            if (planned != null && planned.isBefore(today)) {
                return SchedulePhase.ENDED
            }
            if (current.startsOn.isAfter(today)) {
                return SchedulePhase.SCHEDULED
            }
            return SchedulePhase.ACTIVE
        }
        return if (current.stopReason == ScheduleStopReason.ENTITLEMENT) {
            SchedulePhase.ENTITLEMENT
        } else {
            SchedulePhase.ENDED
        }
    }

    fun blocksDelete(phase: SchedulePhase): Boolean {
        return phase == SchedulePhase.ACTIVE || phase == SchedulePhase.SCHEDULED
    }

    /**
     * Exclusive first day that should no longer generate.
     * A stop cannot be stored before [startsOn].
     */
    fun userStop(today: LocalDate, startsOn: LocalDate): LocalDate {
        return if (today.isBefore(startsOn)) startsOn else today
    }

    fun rangesOverlap(
        start: LocalDate,
        endInclusive: LocalDate?,
        otherStart: LocalDate,
        otherEndInclusive: LocalDate?
    ): Boolean {
        if (endInclusive != null && endInclusive.isBefore(start)) {
            return false
        }
        if (otherEndInclusive != null && otherEndInclusive.isBefore(otherStart)) {
            return false
        }
        if (otherEndInclusive != null && otherEndInclusive.isBefore(start)) {
            return false
        }
        if (endInclusive != null && endInclusive.isBefore(otherStart)) {
            return false
        }
        return true
    }

    /** Last inclusive day of a period. Null means the period has no end. */
    fun coveredEnd(row: ActivationFacts): LocalDate? {
        val stopped = row.stoppedOn ?: return row.plannedEndsOn
        return stopped.minusDays(1)
    }

    fun blockedByExisting(
        start: LocalDate,
        endInclusive: LocalDate?,
        existing: List<ActivationFacts>
    ): Boolean {
        if (existing.any { it.stoppedOn == null }) {
            return true
        }
        return existing.any { row ->
            rangesOverlap(start, endInclusive, row.startsOn, coveredEnd(row))
        }
    }
}
