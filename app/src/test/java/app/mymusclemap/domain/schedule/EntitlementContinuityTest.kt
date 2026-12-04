package app.mymusclemap.domain.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class EntitlementContinuityTest {
    private val start = Instant.parse("2026-03-02T00:00:00Z")
    private val march10 = Instant.parse("2026-03-10T00:00:00Z")
    private val march15 = Instant.parse("2026-03-15T00:00:00Z")
    private val april5 = Instant.parse("2026-04-05T12:00:00Z")
    private val april15 = Instant.parse("2026-04-15T00:00:00Z")
    private val may15 = Instant.parse("2026-05-15T00:00:00Z")

    @Test
    fun oneExtendedIntervalIsContinuousAcrossAClosedApp() {
        val finding = ProContinuity.between(
            history = known(interval("2026-02-15T00:00:00Z", "2026-04-15T00:00:00Z")),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.CONTINUOUS, finding.continuity)
        assertNull(finding.gapStart)
    }

    @Test
    fun consecutiveRenewalIntervalsStayContinuous() {
        val finding = ProContinuity.between(
            history = known(
                interval("2026-02-15T00:00:00Z", "2026-03-15T00:00:00Z"),
                interval("2026-03-15T00:00:00Z", "2026-04-15T00:00:00Z"),
                interval("2026-04-15T00:00:00Z", "2026-05-15T00:00:00Z")
            ),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.CONTINUOUS, finding.continuity)
        assertEquals(may15, known(
            interval("2026-02-15T00:00:00Z", "2026-03-15T00:00:00Z"),
            interval("2026-03-15T00:00:00Z", "2026-04-15T00:00:00Z"),
            interval("2026-04-15T00:00:00Z", "2026-05-15T00:00:00Z")
        ).subscriptionIntervals.last().endExclusive)
    }

    @Test
    fun aLaterPurchaseAfterExpiryIsAVerifiedGap() {
        val finding = ProContinuity.between(
            history = known(
                interval("2026-02-15T00:00:00Z", "2026-03-15T00:00:00Z"),
                interval("2026-04-05T00:00:00Z", "2026-04-15T00:00:00Z")
            ),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.VERIFIED_GAP, finding.continuity)
        assertEquals(march15, finding.gapStart)
    }

    @Test
    fun aTrialThatEndsWhenPaidProBeginsIsContinuous() {
        val finding = ProContinuity.between(
            history = ProContinuityHistory(
                subscriptionIntervals = listOf(interval("2026-03-15T00:00:00Z", "2026-04-15T00:00:00Z")),
                subscriptionHistoryKnown = true,
                otherIntervals = listOf(interval("2026-03-01T00:00:00Z", "2026-03-15T00:00:00Z"))
            ),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.CONTINUOUS, finding.continuity)
    }

    @Test
    fun aHoleBetweenTrialAndPaidProIsAVerifiedGap() {
        val finding = ProContinuity.between(
            history = ProContinuityHistory(
                subscriptionIntervals = listOf(interval("2026-03-15T00:00:00Z", "2026-04-15T00:00:00Z")),
                subscriptionHistoryKnown = true,
                otherIntervals = listOf(interval("2026-03-01T00:00:00Z", "2026-03-10T00:00:00Z"))
            ),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.VERIFIED_GAP, finding.continuity)
        assertEquals(march10, finding.gapStart)
    }

    @Test
    fun founderLifetimeAndTemporaryProCoverASubscriptionHole() {
        val hole = known(
            interval("2026-02-15T00:00:00Z", "2026-03-15T00:00:00Z"),
            interval("2026-04-05T00:00:00Z", "2026-04-15T00:00:00Z")
        )
        val lifetime = hole.copy(openEnded = listOf(OpenEndedCoverage(Instant.parse("2026-01-01T00:00:00Z"))))
        val temporary = hole.copy(openEnded = listOf(OpenEndedCoverage(Instant.parse("2026-03-15T00:00:00Z"))))
        assertEquals(EntitlementContinuity.CONTINUOUS, ProContinuity.between(lifetime, start, april5).continuity)
        assertEquals(EntitlementContinuity.CONTINUOUS, ProContinuity.between(temporary, start, april5).continuity)
    }

    @Test
    fun missingSubscriptionHistoryStaysUnknown() {
        val finding = ProContinuity.between(
            history = ProContinuityHistory(
                subscriptionIntervals = listOf(interval("2026-04-05T00:00:00Z", "2026-04-15T00:00:00Z")),
                subscriptionHistoryKnown = false
            ),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.UNKNOWN, finding.continuity)
        assertNull(finding.gapStart)
    }

    @Test
    fun aGapBeforeTheActivationDoesNotAffectThatActivation() {
        val finding = ProContinuity.between(
            history = known(
                interval("2026-02-15T00:00:00Z", "2026-03-01T00:00:00Z"),
                interval("2026-03-02T00:00:00Z", "2026-04-15T00:00:00Z")
            ),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.CONTINUOUS, finding.continuity)
    }

    @Test
    fun anActiveSourceWithoutAStartKeepsASubscriptionHoleUnknown() {
        val finding = ProContinuity.between(
            history = known(
                interval("2026-02-15T00:00:00Z", "2026-03-15T00:00:00Z"),
                interval("2026-04-05T00:00:00Z", "2026-04-15T00:00:00Z")
            ).copy(unprovenActiveCoverage = true),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.UNKNOWN, finding.continuity)
        assertNull(finding.gapStart)
    }

    @Test
    fun coverageThatStartsLaterDoesNotInventAGapBeforeIt() {
        val finding = ProContinuity.between(
            history = known(interval("2026-04-05T00:00:00Z", "2026-04-15T00:00:00Z")),
            fromInclusive = start,
            untilExclusive = april5
        )
        assertEquals(EntitlementContinuity.UNKNOWN, finding.continuity)
        assertNull(finding.gapStart)
    }

    private fun known(vararg intervals: VerifiedCoverageInterval): ProContinuityHistory {
        return ProContinuityHistory(intervals.toList(), subscriptionHistoryKnown = true)
    }

    private fun interval(start: String, end: String): VerifiedCoverageInterval {
        return VerifiedCoverageInterval(Instant.parse(start), Instant.parse(end))
    }
}
