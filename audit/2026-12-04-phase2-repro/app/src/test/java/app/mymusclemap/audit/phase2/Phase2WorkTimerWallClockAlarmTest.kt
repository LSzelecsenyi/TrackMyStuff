package app.mymusclemap.audit.phase2

import app.mymusclemap.domain.workout.RestClockSample
import app.mymusclemap.domain.workout.WorkTimerLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PHASE-2 REPRO. WorkTimerLogic stores both a monotonic deadline and a wall-clock
 * deadline. Alarms are scheduled from the wall-clock value (RestTimerEffects uses
 * AlarmManager.RTC_WAKEUP). A forward clock jump makes the wall deadline fire early
 * while elapsedRealtime still shows remaining time.
 */
class Phase2WorkTimerWallClockAlarmTest {
    @Test
    fun wallClockDeadlineDivergesFromMonotonicDeadlineAfterClockJump() {
        val start = RestClockSample(elapsedRealtimeMillis = 60_000L, wallClockMillis = 1_000_000L)
        val snapshot = WorkTimerLogic.started(setId = 1, targetMillis = 30_000L, clock = start, generation = 1)
        assertEquals(90_000L, snapshot.deadlineElapsedRealtimeMillis)
        assertEquals(1_030_000L, snapshot.deadlineWallClockMillis)

        // Device clock jumps +2 minutes; elapsedRealtime is unchanged.
        val afterJump = RestClockSample(elapsedRealtimeMillis = 70_000L, wallClockMillis = 1_120_000L)
        val remaining = WorkTimerLogic.remaining(snapshot, afterJump)
        assertTrue(
            "monotonic clock still has time left: $remaining",
            remaining is app.mymusclemap.domain.workout.RestRemaining.Active
        )
        val active = remaining as app.mymusclemap.domain.workout.RestRemaining.Active
        assertEquals(20_000L, active.remainingMillis)

        // The RTC alarm would already have fired because wall deadline is in the past.
        assertTrue(afterJump.wallClockMillis > snapshot.deadlineWallClockMillis!!)
        assertNotEquals(
            "alarm schedule uses wall clock, UI uses elapsedRealtime",
            snapshot.deadlineElapsedRealtimeMillis!! - afterJump.elapsedRealtimeMillis,
            snapshot.deadlineWallClockMillis!! - afterJump.wallClockMillis
        )
    }
}
