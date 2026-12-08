package app.mymusclemap.domain.entitlement

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Display-only remainder until the server deadline.
 *
 * This does not create a deadline, and it does not change [FounderProgramStatus].
 */
data class QualificationCountdown(
    val days: Long = 0,
    val hours: Long = 0,
    val minutes: Long = 0,
    val lessThanMinute: Boolean = false,
    val reached: Boolean = false
)

fun qualificationCountdown(deadlineAt: Instant, now: Instant): QualificationCountdown {
    val remaining = Duration.between(now, deadlineAt)
    if (remaining.isZero || remaining.isNegative) {
        return QualificationCountdown(reached = true)
    }
    if (remaining.seconds < 60) {
        return QualificationCountdown(lessThanMinute = true)
    }
    val totalMinutes = remaining.toMinutes()
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes % (24 * 60)) / 60
    val minutes = totalMinutes % 60
    return QualificationCountdown(days = days, hours = hours, minutes = minutes)
}

fun qualificationDeadlineLocal(deadlineAt: Instant, zone: ZoneId): ZonedDateTime {
    return deadlineAt.atZone(zone)
}
