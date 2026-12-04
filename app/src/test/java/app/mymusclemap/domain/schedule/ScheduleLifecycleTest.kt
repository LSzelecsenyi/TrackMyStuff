package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduleStopReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScheduleLifecycleTest {
    private val thursday = LocalDate.of(2026, 4, 9)
    private val friday = LocalDate.of(2026, 4, 10)

    @Test
    fun phaseFollowsTheOpenPeriodAndAPassedPlannedEnd() {
        assertEquals(SchedulePhase.INACTIVE, ScheduleLifecycle.phase(thursday, emptyList()))
        val open = fact(1, thursday, null, null, null)
        assertEquals(SchedulePhase.ACTIVE, ScheduleLifecycle.phase(thursday, listOf(open)))
        val later = fact(2, friday, null, null, null)
        assertEquals(SchedulePhase.SCHEDULED, ScheduleLifecycle.phase(thursday, listOf(later)))
        val ended = fact(3, thursday.minusDays(7), thursday.minusDays(1), null, null)
        assertEquals(SchedulePhase.ENDED, ScheduleLifecycle.phase(thursday, listOf(ended)))
        val stopped = fact(4, thursday.minusDays(7), null, thursday, ScheduleStopReason.ENTITLEMENT)
        assertEquals(SchedulePhase.ENTITLEMENT, ScheduleLifecycle.phase(thursday, listOf(stopped)))
    }

    @Test
    fun naturalCompletionReleasesTheDayAfterTheInclusiveEnd() {
        val row = fact(8, thursday.minusDays(3), thursday, null, null)
        assertTrue(ScheduleLifecycle.naturalCompletions(thursday, listOf(row)).isEmpty())
        val completion = ScheduleLifecycle.naturalCompletions(friday, listOf(row)).single()
        assertEquals(friday, completion.stoppedOn)
        assertEquals(friday.plusDays(3), ScheduleLifecycle.userStop(friday, friday.plusDays(3)))
        assertEquals(friday, ScheduleLifecycle.userStop(friday, thursday))
    }

    @Test
    fun anOpenPeriodBlocksAndAClosedPeriodOnlyBlocksSharedDates() {
        val open = fact(1, friday, null, null, null)
        assertTrue(ScheduleLifecycle.blockedByExisting(thursday, null, listOf(open)))
        val closed = fact(2, thursday.minusDays(14), null, thursday, ScheduleStopReason.USER)
        assertFalse(ScheduleLifecycle.blockedByExisting(thursday, null, listOf(closed)))
        assertTrue(ScheduleLifecycle.blockedByExisting(thursday.minusDays(1), thursday, listOf(closed)))
    }

    private fun fact(
        id: Long,
        startsOn: LocalDate,
        plannedEndsOn: LocalDate?,
        stoppedOn: LocalDate?,
        reason: ScheduleStopReason?
    ): ActivationFacts {
        return ActivationFacts(id, 1, startsOn, plannedEndsOn, stoppedOn, reason)
    }
}
