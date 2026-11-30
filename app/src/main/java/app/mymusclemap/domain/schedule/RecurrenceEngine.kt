package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.calendar.WeekCalendar
import app.mymusclemap.domain.workout.ScheduleCycleMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Pure recurrence calculation. Dates advance with [LocalDate] arithmetic.
 * The caller supplies the window, activations and revisions; entitlement state is ignored.
 */
object RecurrenceEngine {
    fun occurrences(
        start: LocalDate,
        endInclusive: LocalDate,
        activations: List<RecurrenceActivation>,
        revisions: List<RecurrenceRevision>
    ): List<RecurrenceOccurrence> {
        if (endInclusive.isBefore(start)) {
            return emptyList()
        }
        val revisionsBySchedule = revisions
            .groupBy { it.scheduleId }
            .mapValues { (_, rows) ->
                rows.sortedWith(compareBy<RecurrenceRevision> { it.effectiveFrom }.thenBy { it.id })
            }
        val found = mutableListOf<RecurrenceOccurrence>()
        for (activation in activations) {
            if (!activation.cycleMode.acceptsLength(activation.cycleLengthDays)) {
                continue
            }
            val windowStart = later(start, activation.startsOn)
            val windowEnd = earlierEnd(endInclusive, activation)
            if (windowStart.isAfter(windowEnd)) {
                continue
            }
            val scheduleRevisions = revisionsBySchedule[activation.scheduleId].orEmpty()
            var date = windowStart
            while (!date.isAfter(windowEnd)) {
                val coordinate = coordinate(activation, date)
                val revision = if (coordinate == null) {
                    null
                } else {
                    applicableRevision(scheduleRevisions, date)
                }
                if (coordinate != null && revision != null) {
                    for (placement in revision.placements) {
                        if (placement.dayIndex != coordinate.dayIndex) {
                            continue
                        }
                        if (placement.dayIndex !in 0 until activation.cycleLengthDays) {
                            continue
                        }
                        found += RecurrenceOccurrence(
                            scheduleId = activation.scheduleId,
                            activationId = activation.id,
                            slotId = placement.slotId,
                            revisionId = revision.id,
                            periodIndex = coordinate.periodIndex,
                            nominalDate = date,
                            templateId = placement.templateId,
                            templateName = placement.templateName,
                            position = placement.position,
                            dayIndex = placement.dayIndex
                        )
                    }
                }
                date = date.plusDays(1)
            }
        }
        found.sortWith(
            compareBy<RecurrenceOccurrence> { it.nominalDate }
                .thenBy { it.scheduleId }
                .thenBy { it.activationId }
                .thenBy { it.position }
                .thenBy { it.slotId }
                .thenBy { it.revisionId }
        )
        return found
    }

    private fun later(left: LocalDate, right: LocalDate): LocalDate {
        return if (left.isBefore(right)) right else left
    }

    /** Last nominal date still inside the request and the activation bounds. */
    private fun earlierEnd(rangeEnd: LocalDate, activation: RecurrenceActivation): LocalDate {
        var end = rangeEnd
        val planned = activation.plannedEndsOn
        if (planned != null && planned.isBefore(end)) {
            end = planned
        }
        val stopped = activation.stoppedOn
        if (stopped != null) {
            val lastIncluded = stopped.minusDays(1)
            if (lastIncluded.isBefore(end)) {
                end = lastIncluded
            }
        }
        return end
    }

    private data class CycleCoordinate(val periodIndex: Int, val dayIndex: Int)

    private fun coordinate(activation: RecurrenceActivation, date: LocalDate): CycleCoordinate? {
        return when (activation.cycleMode) {
            ScheduleCycleMode.WEEKLY -> alignedWeek(activation.startsOn, date, weekLength = 1)
            ScheduleCycleMode.AB -> alignedWeek(activation.startsOn, date, weekLength = 2)
            ScheduleCycleMode.CUSTOM -> custom(activation.startsOn, date, activation.cycleLengthDays)
        }
    }

    /**
     * Monday-aligned cycles. [weekLength] is 1 for a calendar week and 2 for an A/B pair.
     * The activation week is always the first week of period 0, so a Thursday start
     * still uses Monday–Wednesday indexes of that week; those dates are excluded by [startsOn].
     */
    private fun alignedWeek(startsOn: LocalDate, date: LocalDate, weekLength: Int): CycleCoordinate? {
        val origin = WeekCalendar.start(startsOn)
        val week = WeekCalendar.start(date)
        val weeks = ChronoUnit.DAYS.between(origin, week) / ScheduleCycleMode.WEEKLY_LENGTH_DAYS
        val period = weeks / weekLength
        val weekInPeriod = (weeks % weekLength).toInt()
        val dayIndex = weekInPeriod * ScheduleCycleMode.WEEKLY_LENGTH_DAYS + weekdayIndex(date)
        val periodIndex = period.toPeriodIndex() ?: return null
        return CycleCoordinate(periodIndex, dayIndex)
    }

    private fun custom(startsOn: LocalDate, date: LocalDate, length: Int): CycleCoordinate? {
        val days = ChronoUnit.DAYS.between(startsOn, date)
        val periodIndex = (days / length).toPeriodIndex() ?: return null
        val dayIndex = (days % length).toInt()
        return CycleCoordinate(periodIndex, dayIndex)
    }

    private fun weekdayIndex(date: LocalDate): Int = date.dayOfWeek.value - 1

    private fun applicableRevision(
        sorted: List<RecurrenceRevision>,
        date: LocalDate
    ): RecurrenceRevision? {
        var low = 0
        var high = sorted.lastIndex
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (!sorted[mid].effectiveFrom.isAfter(date)) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return sorted.getOrNull(found)
    }

    private fun Long.toPeriodIndex(): Int? {
        return if (this < 0 || this > Int.MAX_VALUE) null else toInt()
    }
}
