package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.SessionStatus
import java.time.LocalDate
import kotlin.math.round

/**
 * Scheduling adherence for one reporting window.
 *
 * The denominator is eligible obligations whose effective [ProjectedOccurrence.scheduledDate]
 * is before [the as-of date][SchedulingAdherenceCalculator.summarize]. Completed, missed
 * and still in-progress obligations all belong in that denominator. Only a linked
 * COMPLETED session counts in the numerator, even when the session date differs.
 * Completion is never inferred from a template id or name. An in-progress obligation
 * stays labelled in progress.
 *
 * Current day: a workout scheduled for the as-of date is activity for that day.
 * It stays out of the denominator until the day has passed, so an unfinished
 * workout today cannot turn a settled history into a partial percentage.
 * Future dates stay out of the denominator. Skipped, cancelled and
 * entitlement-suspended obligations stay out of it as well.
 *
 * An empty denominator has no percentage. It is neither 0% nor 100%.
 */
data class SchedulingAdherenceSummary(
    val scheduledCount: Int = 0,
    val completedCount: Int = 0,
    val missedCount: Int = 0,
    val skippedCount: Int = 0,
    val inProgressCount: Int = 0,
    val todayCompletedCount: Int = 0,
    val todayOutstandingCount: Int = 0,
    val futureCount: Int = 0,
    val recurringScheduledCount: Int = 0,
    val manualScheduledCount: Int = 0,
    val hasOccurrences: Boolean = false
) {
    val percent: Int?
        get() = if (scheduledCount == 0) {
            null
        } else {
            round(100.0 * completedCount / scheduledCount).toInt()
        }
}

object SchedulingAdherenceCalculator {
    /** Earliest date a product history can contain. Not a rolling cutoff. */
    val EARLIEST: LocalDate = LocalDate.of(1970, 1, 1)

    fun summarize(
        occurrences: List<ProjectedOccurrence>,
        rangeStart: LocalDate?,
        rangeEndInclusive: LocalDate,
        asOf: LocalDate
    ): SchedulingAdherenceSummary {
        val selected = occurrences
            .filter { occurrence -> inRange(occurrence.scheduledDate, rangeStart, rangeEndInclusive) }
            .distinctBy { it.identity }
        if (selected.isEmpty()) {
            return SchedulingAdherenceSummary()
        }
        var completed = 0
        var missed = 0
        var skipped = 0
        var inProgress = 0
        var todayCompleted = 0
        var todayOutstanding = 0
        var future = 0
        var recurringScheduled = 0
        var manualScheduled = 0
        selected.forEach { occurrence ->
            when (classify(occurrence, asOf)) {
                Class.COMPLETED -> {
                    completed += 1
                    if (occurrence.source == ProjectedSource.MANUAL) {
                        manualScheduled += 1
                    } else {
                        recurringScheduled += 1
                    }
                }
                Class.MISSED -> {
                    missed += 1
                    if (occurrence.source == ProjectedSource.MANUAL) {
                        manualScheduled += 1
                    } else {
                        recurringScheduled += 1
                    }
                }
                Class.SKIPPED -> skipped += 1
                Class.IN_PROGRESS -> {
                    inProgress += 1
                    if (occurrence.source == ProjectedSource.MANUAL) {
                        manualScheduled += 1
                    } else {
                        recurringScheduled += 1
                    }
                }
                Class.TODAY_COMPLETED -> todayCompleted += 1
                Class.TODAY_OUTSTANDING -> todayOutstanding += 1
                Class.FUTURE -> future += 1
            }
        }
        return SchedulingAdherenceSummary(
            scheduledCount = completed + missed + inProgress,
            completedCount = completed,
            missedCount = missed,
            skippedCount = skipped,
            inProgressCount = inProgress,
            todayCompletedCount = todayCompleted,
            todayOutstandingCount = todayOutstanding,
            futureCount = future,
            recurringScheduledCount = recurringScheduled,
            manualScheduledCount = manualScheduled,
            hasOccurrences = true
        )
    }

    private fun inRange(date: LocalDate, start: LocalDate?, endInclusive: LocalDate): Boolean {
        if (date.isAfter(endInclusive)) {
            return false
        }
        return start == null || !date.isBefore(start)
    }

    private fun classify(occurrence: ProjectedOccurrence, asOf: LocalDate): Class {
        if (occurrence.skipped) {
            return Class.SKIPPED
        }
        if (occurrence.scheduledDate.isAfter(asOf)) {
            return Class.FUTURE
        }
        if (occurrence.scheduledDate == asOf) {
            return if (occurrence.sessionStatus == SessionStatus.COMPLETED) {
                Class.TODAY_COMPLETED
            } else {
                Class.TODAY_OUTSTANDING
            }
        }
        return when (occurrence.sessionStatus) {
            SessionStatus.COMPLETED -> Class.COMPLETED
            SessionStatus.IN_PROGRESS -> Class.IN_PROGRESS
            SessionStatus.ABANDONED, null -> Class.MISSED
        }
    }

    private enum class Class {
        COMPLETED,
        MISSED,
        SKIPPED,
        IN_PROGRESS,
        TODAY_COMPLETED,
        TODAY_OUTSTANDING,
        FUTURE
    }
}
