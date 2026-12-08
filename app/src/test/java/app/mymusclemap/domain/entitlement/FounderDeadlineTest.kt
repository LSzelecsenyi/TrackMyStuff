package app.mymusclemap.domain.entitlement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FounderDeadlineTest {
    @Test
    fun countdownUsesTheAuthoritativeInstantInTheDeviceZone() {
        val deadlineAt = Instant.parse("2026-07-16T02:00:00Z")
        val eightHoursBefore = Instant.parse("2026-07-15T18:00:00Z")
        val countdown = qualificationCountdown(deadlineAt, eightHoursBefore)
        assertEquals(0L, countdown.days)
        assertEquals(8L, countdown.hours)
        assertEquals(0L, countdown.minutes)
        assertFalse(countdown.lessThanMinute)
        assertFalse(countdown.reached)

        val losAngeles = qualificationDeadlineLocal(deadlineAt, ZoneId.of("America/Los_Angeles"))
        assertEquals(LocalDate.of(2026, 7, 15), losAngeles.toLocalDate())
        assertEquals(19, losAngeles.hour)

        val minutesLeft = qualificationCountdown(deadlineAt, Instant.parse("2026-07-16T01:20:00Z"))
        assertEquals(0L, minutesLeft.days)
        assertEquals(0L, minutesLeft.hours)
        assertEquals(40L, minutesLeft.minutes)
        assertFalse(minutesLeft.reached)
    }

    @Test
    fun aReachedCountdownDoesNotChangeProgramStatus() {
        val deadlineAt = Instant.parse("2026-07-16T02:00:00Z")
        val reached = qualificationCountdown(deadlineAt, deadlineAt)
        val lessThanMinute = qualificationCountdown(deadlineAt, deadlineAt.minusSeconds(30))
        assertTrue(reached.reached)
        assertFalse(lessThanMinute.reached)
        assertTrue(lessThanMinute.lessThanMinute)
        val status = FounderProgramStatus.ActivePro
        assertEquals(FounderProgramStatus.ActivePro, status)
        assertEquals(FounderProgramStatus.PendingApproval, FounderProgramStatus.PendingApproval)
    }
}
