package app.mymusclemap.domain.schedule

import java.time.Instant

/**
 * One verified half-open PRO interval. Access is on at [startInclusive] and off at [endExclusive].
 * Touching boundaries (`end == next start`) are continuous. A later expiry alone is not an interval.
 */
data class VerifiedCoverageInterval(
    val startInclusive: Instant,
    val endExclusive: Instant
)

/** PRO that has no verified end, beginning at [startInclusive]. */
data class OpenEndedCoverage(
    val startInclusive: Instant
)

/**
 * Provider-backed history used to tell a renewal from a real gap.
 * [subscriptionHistoryKnown] is false until a successful verification supplies every Play
 * interval, including a replacement chain. Incomplete history is not treated as continuity.
 */
data class ProContinuityHistory(
    val subscriptionIntervals: List<VerifiedCoverageInterval> = emptyList(),
    val subscriptionHistoryKnown: Boolean = false,
    val otherIntervals: List<VerifiedCoverageInterval> = emptyList(),
    val openEnded: List<OpenEndedCoverage> = emptyList(),
    val unprovenActiveCoverage: Boolean = false
) {
    companion object {
        val Unknown = ProContinuityHistory()
    }
}

enum class EntitlementContinuity {
    CONTINUOUS,
    VERIFIED_GAP,
    UNKNOWN
}

data class ContinuityFinding(
    val continuity: EntitlementContinuity,
    val gapStart: Instant? = null
)

object ProContinuity {
    fun between(
        history: ProContinuityHistory,
        fromInclusive: Instant,
        untilExclusive: Instant
    ): ContinuityFinding {
        if (!untilExclusive.isAfter(fromInclusive)) {
            return ContinuityFinding(EntitlementContinuity.CONTINUOUS)
        }
        val trusted = segments(history.otherIntervals, history.openEnded)
        if (!history.subscriptionHistoryKnown) {
            return if (firstGap(trusted, fromInclusive, untilExclusive) == null) {
                ContinuityFinding(EntitlementContinuity.CONTINUOUS)
            } else {
                ContinuityFinding(EntitlementContinuity.UNKNOWN)
            }
        }
        val coveredBy = trusted + segments(history.subscriptionIntervals, emptyList())
        val gap = firstGap(coveredBy, fromInclusive, untilExclusive)
        if (gap == null) {
            return ContinuityFinding(EntitlementContinuity.CONTINUOUS)
        }
        if (history.unprovenActiveCoverage || !endsAt(coveredBy, gap)) {
            return ContinuityFinding(EntitlementContinuity.UNKNOWN)
        }
        return ContinuityFinding(EntitlementContinuity.VERIFIED_GAP, gap)
    }

    private fun segments(
        intervals: List<VerifiedCoverageInterval>,
        openEnded: List<OpenEndedCoverage>
    ): List<Segment> {
        val finite = intervals.mapNotNull { interval ->
            if (!interval.endExclusive.isAfter(interval.startInclusive)) {
                null
            } else {
                Segment(interval.startInclusive, interval.endExclusive)
            }
        }
        val open = openEnded.map { Segment(it.startInclusive, null) }
        return finite + open
    }

    /**
     * The first instant in [[fromInclusive], [untilExclusive]) that no segment covers.
     * A segment ending at T and another starting at T leave no gap.
     */
    private fun firstGap(segments: List<Segment>, fromInclusive: Instant, untilExclusive: Instant): Instant? {
        var cursor = fromInclusive
        while (cursor.isBefore(untilExclusive)) {
            var advanced = cursor
            for (segment in segments) {
                val end = segment.endExclusive
                val covers = !segment.startInclusive.isAfter(cursor) && (end == null || cursor.isBefore(end))
                if (!covers) {
                    continue
                }
                if (end == null || !end.isBefore(untilExclusive)) {
                    return null
                }
                if (end.isAfter(advanced)) {
                    advanced = end
                }
            }
            if (!advanced.isAfter(cursor)) {
                return cursor
            }
            cursor = advanced
        }
        return null
    }

    /** A gap is verified only where a known interval actually ends. A missing earlier interval is not one. */
    private fun endsAt(segments: List<Segment>, instant: Instant): Boolean {
        return segments.any { it.endExclusive == instant }
    }

    private data class Segment(val startInclusive: Instant, val endExclusive: Instant?)
}
