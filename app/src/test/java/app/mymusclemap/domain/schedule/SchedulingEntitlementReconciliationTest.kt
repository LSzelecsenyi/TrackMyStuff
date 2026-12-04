package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.entitlement.BackendFounderEntitlement
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.FounderLifetimeEntitlement
import app.mymusclemap.domain.entitlement.PromotionalProEntitlement
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.domain.workout.ScheduleStopReason
import app.mymusclemap.domain.workout.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class SchedulingEntitlementReconciliationTest {
    private val zone = ZoneOffset.UTC
    private val march15 = Instant.parse("2026-03-15T00:00:00Z")
    private val march20 = Instant.parse("2026-03-20T12:00:00Z")
    private val april1 = Instant.parse("2026-04-01T00:00:00Z")
    private val april5 = Instant.parse("2026-04-05T12:00:00Z")
    private val april15 = Instant.parse("2026-04-15T00:00:00Z")
    private val starts = LocalDate.parse("2026-03-02")
    private val plannedEnd = LocalDate.parse("2026-06-01")

    @Test
    fun verifiedExpirationClosesEveryOpenPeriodAndSuspendsOutstandingRows() {
        val decision = reconcile(
            now = april5,
            sources = paid(march15),
            evidence = verified(march15),
            activations = listOf(open(1), open(2, startsOn = LocalDate.parse("2026-03-09"))),
            workouts = listOf(
                workout(10, "2026-03-20"),
                workout(11, "2026-03-18"),
                workout(12, "2026-03-22"),
                workout(13, "2026-03-10"),
                workout(14, "2026-03-20", cancelledAt = 4L),
                workout(15, "2026-03-20", session = SessionStatus.COMPLETED),
                workout(16, "2026-04-05", session = SessionStatus.IN_PROGRESS),
                workout(17, "2026-03-20", session = SessionStatus.ABANDONED)
            )
        )

        assertFalse(decision.deferred)
        assertEquals(listOf(1L to date("2026-03-15"), 2L to date("2026-03-15")), decision.stops.map { it.id to it.stoppedOn })
        assertEquals(
            setOf(10L, 11L, 12L, 17L),
            decision.suspensions.map { it.id }.toSet()
        )
        assertTrue(decision.suspensions.all { it.suspendedOn == date("2026-03-15") })
        assertEquals(march15, decision.ledger!!.horizonUntil)
        assertFalse(decision.ledger.openEnded)
    }

    @Test
    fun lateReconciliationUsesTheGrantBoundaryRatherThanTheRunDate() {
        val decision = reconcile(
            now = april5,
            sources = paid(march15),
            evidence = verified(march15),
            ledger = cursor(horizon = march15, reconciledAt = Instant.parse("2026-03-01T00:00:00Z")),
            activations = listOf(open(1, plannedEndsOn = plannedEnd)),
            workouts = listOf(workout(10, "2026-04-02"))
        )

        assertEquals(date("2026-03-15"), decision.stops.single().stoppedOn)
        assertEquals(date("2026-03-15"), decision.suspensions.single().suspendedOn)
        assertEquals(plannedEnd, open(1, plannedEndsOn = plannedEnd).plannedEndsOn)
    }

    @Test
    fun secondDecisionIsEmptyOnceTheStopIsApplied() {
        val first = reconcile(
            now = april5,
            sources = paid(march15),
            evidence = verified(march15),
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-03-20"))
        )
        val second = reconcile(
            now = april5,
            sources = paid(march15),
            evidence = verified(march15),
            ledger = first.ledger,
            activations = listOf(
                ActivationPeriodState(1, starts, plannedEnd, first.stops.single().stoppedOn, ScheduleStopReason.ENTITLEMENT)
            ),
            workouts = listOf(
                workout(10, "2026-03-20", suspendedOn = first.suspensions.single().suspendedOn)
            )
        )

        assertTrue(second.stops.isEmpty())
        assertTrue(second.suspensions.isEmpty())
        assertEquals(first.ledger, second.ledger)
    }

    @Test
    fun renewalDoesNotReopenOrUnsuspend() {
        val stopped = ActivationPeriodState(1, starts, plannedEnd, date("2026-03-15"), ScheduleStopReason.ENTITLEMENT)
        val suspended = workout(10, "2026-03-20", suspendedOn = date("2026-03-15"))
        val decision = reconcile(
            now = april5,
            sources = paid(april15),
            evidence = verified(april15),
            ledger = cursor(horizon = march15, reconciledAt = march15),
            activations = listOf(stopped),
            workouts = listOf(suspended),
            history = known(VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), april15))
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertEquals(april15, decision.ledger!!.horizonUntil)
        assertFalse(decision.ledger.openEnded)
    }

    @Test
    fun newerExpiryWithoutVerifiedHistoryDoesNotStopOrExtendTheHorizon() {
        val ledger = cursor(horizon = march15, reconciledAt = Instant.parse("2026-03-10T00:00:00Z"))
        val decision = reconcile(
            now = april5,
            sources = paid(april15),
            evidence = verified(april15),
            ledger = ledger,
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-04-06"))
        )

        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertNull(decision.ledger)
    }

    @Test
    fun verifiedContinuousRenewalKeepsSchedulingAfterTheAppWasClosed() {
        val decision = reconcile(
            now = april5,
            sources = paid(april15),
            evidence = verified(april15),
            ledger = cursor(horizon = march15, reconciledAt = Instant.parse("2026-03-10T00:00:00Z")),
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-04-06")),
            history = known(VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), april15))
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertEquals(april15, decision.ledger!!.horizonUntil)
    }

    @Test
    fun verifiedGapStopsSchedulingEvenThoughProIsActiveAgain() {
        val decision = reconcile(
            now = april5,
            sources = paid(april15),
            evidence = verified(april15),
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-03-20"), workout(11, "2026-03-10")),
            history = known(
                VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), march15),
                VerifiedCoverageInterval(Instant.parse("2026-04-05T00:00:00Z"), april15)
            )
        )

        assertFalse(decision.deferred)
        assertEquals(date("2026-03-15"), decision.stops.single().stoppedOn)
        assertEquals(listOf(10L), decision.suspensions.map { it.id })
        assertEquals(april15, decision.ledger!!.horizonUntil)
    }

    @Test
    fun aScheduleCreatedAfterTheGapStaysOpen() {
        val decision = reconcile(
            now = april5,
            sources = paid(april15),
            evidence = verified(april15),
            activations = listOf(open(1), open(2, startsOn = date("2026-04-05"))),
            history = known(
                VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), march15),
                VerifiedCoverageInterval(Instant.parse("2026-04-05T00:00:00Z"), april15)
            )
        )

        assertEquals(listOf(1L), decision.stops.map { it.id })
    }

    @Test
    fun aLaterIntervalWithoutAnEarlierEndDoesNotStop() {
        val decision = reconcile(
            now = april5,
            sources = paid(april15),
            evidence = verified(april15),
            activations = listOf(open(1)),
            history = known(VerifiedCoverageInterval(Instant.parse("2026-04-05T00:00:00Z"), april15))
        )

        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
    }

    @Test
    fun repeatingAVerifiedGapDoesNotStopOrSuspendAgain() {
        val stopped = ActivationPeriodState(
            1, starts, plannedEnd, date("2026-03-15"), ScheduleStopReason.ENTITLEMENT
        )
        val decision = reconcile(
            now = april5,
            sources = paid(april15),
            evidence = verified(april15),
            ledger = cursor(horizon = april15, reconciledAt = april5),
            activations = listOf(stopped),
            workouts = listOf(workout(10, "2026-03-20", suspendedOn = date("2026-03-15"))),
            history = known(
                VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), march15),
                VerifiedCoverageInterval(Instant.parse("2026-04-05T00:00:00Z"), april15)
            )
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertEquals(april5, decision.ledger!!.lastReconciledAt)
    }

    @Test
    fun staleSubscriptionCacheDoesNotStopScheduling() {
        val decision = reconcile(
            now = april5,
            sources = paid(march15),
            evidence = stale(march15),
            ledger = cursor(horizon = march15, reconciledAt = Instant.parse("2026-03-10T00:00:00Z")),
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-04-06"))
        )

        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertNull(decision.ledger)
    }

    @Test
    fun expiryWatchedInThisProcessIsVerified() {
        val decision = reconcile(
            now = april5,
            sources = paid(march15),
            evidence = stale(march15),
            subscriptionExpiryObserved = true,
            activations = listOf(open(1))
        )

        assertFalse(decision.deferred)
        assertEquals(date("2026-03-15"), decision.stops.single().stoppedOn)
    }

    @Test
    fun anotherGrantKeepsSchedulingAfterTheSubscriptionEnds() {
        val promo = reconcile(
            now = march20,
            sources = EntitlementSources(
                subscription = SubscriptionEntitlement(paidUntilInclusive = march15),
                promotionalPro = PromotionalProEntitlement(april1)
            ),
            evidence = stale(march15),
            activations = listOf(open(1)),
            history = ProContinuityHistory(
                otherIntervals = listOf(VerifiedCoverageInterval(Instant.parse("2026-03-01T00:00:00Z"), april1))
            )
        )
        val welcome = reconcile(
            now = march20,
            sources = EntitlementSources(welcomeBack = PromotionalProEntitlement(april1)),
            evidence = settledNone(),
            activations = listOf(open(1)),
            history = ProContinuityHistory(
                otherIntervals = listOf(VerifiedCoverageInterval(Instant.parse("2026-03-01T00:00:00Z"), april1))
            )
        )
        val founderPro = reconcile(
            now = march20,
            sources = EntitlementSources(
                subscription = SubscriptionEntitlement(paidUntilInclusive = march15),
                backendFounder = founder(founderProExpiresAt = april1)
            ),
            evidence = stale(march15),
            activations = listOf(open(1)),
            history = ProContinuityHistory(
                otherIntervals = listOf(VerifiedCoverageInterval(Instant.parse("2026-03-01T00:00:00Z"), april1))
            )
        )

        assertTrue(promo.stops.isEmpty())
        assertEquals(april1, promo.ledger!!.horizonUntil)
        assertTrue(welcome.stops.isEmpty())
        assertEquals(april1, welcome.ledger!!.horizonUntil)
        assertTrue(founderPro.stops.isEmpty())
        assertEquals(april1, founderPro.ledger!!.horizonUntil)
    }

    @Test
    fun founderLifetimeIgnoresSubscriptionExpiration() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(
                subscription = SubscriptionEntitlement(paidUntilInclusive = march15),
                founderLifetime = FounderLifetimeEntitlement(active = true),
                backendFounder = founder(founderLifetime = true, founderProExpiresAt = march15)
            ),
            evidence = verified(march15),
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-04-06")),
            history = ProContinuityHistory(
                openEnded = listOf(OpenEndedCoverage(Instant.parse("2026-01-01T00:00:00Z")))
            )
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertTrue(decision.ledger!!.openEnded)
        assertNull(decision.ledger.horizonUntil)
    }

    @Test
    fun temporaryFounderProIsOpenEndedUntilItActuallyEnds() {
        val decision = reconcile(
            now = march20,
            sources = EntitlementSources(backendFounder = founder(temporaryFounderPro = true)),
            evidence = settledNone(),
            activations = listOf(open(1)),
            history = ProContinuityHistory(
                openEnded = listOf(OpenEndedCoverage(Instant.parse("2026-01-01T00:00:00Z")))
            )
        )

        assertTrue(decision.ledger!!.openEnded)
        assertTrue(decision.stops.isEmpty())
    }

    @Test
    fun losingEveryFiniteGrantStopsAtTheLaterBoundary() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(
                subscription = SubscriptionEntitlement(paidUntilInclusive = march15),
                promotionalPro = PromotionalProEntitlement(april1),
                backendFounder = founder(founderProExpiresAt = april1)
            ),
            evidence = verified(march15),
            activations = listOf(open(1))
        )

        assertEquals(date("2026-04-01"), decision.stops.single().stoppedOn)
    }

    @Test
    fun restoredLedgerCannotGrantProOrKeepSchedulingActive() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(),
            evidence = settledNone(),
            ledger = SchedulingLedgerCursor(openEnded = true, horizonUntil = april15, lastReconciledAt = march15),
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-04-06"))
        )

        assertFalse(decision.deferred)
        assertEquals(date("2026-04-05"), decision.stops.single().stoppedOn)
        assertEquals(date("2026-04-05"), decision.suspensions.single().suspendedOn)
        assertFalse(decision.ledger!!.openEnded)
    }

    @Test
    fun unloadedSubscriptionDoesNotStopBeforeBillingSettles() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(promotionalPro = PromotionalProEntitlement(march15)),
            evidence = SubscriptionReconciliationEvidence(
                hasSnapshot = false,
                paidUntil = null,
                entitled = false,
                refreshFinished = false,
                acceptedThisProcess = false
            ),
            activations = listOf(open(1))
        )

        assertTrue(decision.deferred)
    }

    @Test
    fun recordedNotEntitledSnapshotIsVerified() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(),
            evidence = SubscriptionReconciliationEvidence(
                hasSnapshot = true,
                paidUntil = march15,
                entitled = false,
                refreshFinished = true,
                acceptedThisProcess = false
            ),
            ledger = cursor(horizon = march15, reconciledAt = march15),
            activations = listOf(open(1))
        )

        assertFalse(decision.deferred)
        assertEquals(date("2026-03-15"), decision.stops.single().stoppedOn)
    }

    @Test
    fun userStopAndEarlierEntitlementStopStayPut() {
        val decision = reconcile(
            now = april5,
            sources = paid(march15),
            evidence = verified(march15),
            activations = listOf(
                ActivationPeriodState(1, starts, null, date("2026-03-10"), ScheduleStopReason.USER),
                ActivationPeriodState(2, starts, null, date("2026-03-01"), ScheduleStopReason.ENTITLEMENT),
                ActivationPeriodState(3, LocalDate.parse("2026-04-20"), null, null, null)
            )
        )

        assertEquals(3L to date("2026-04-20"), decision.stops.single().let { it.id to it.stoppedOn })
    }

    @Test
    fun laterVerifiedBoundaryTightensAnEntitlementStopOnly() {
        val decision = reconcile(
            now = april5,
            sources = paid(march15),
            evidence = verified(march15),
            activations = listOf(
                ActivationPeriodState(1, starts, plannedEnd, date("2026-04-05"), ScheduleStopReason.ENTITLEMENT)
            )
        )

        assertEquals(date("2026-03-15"), decision.stops.single().stoppedOn)
    }

    @Test
    fun exclusiveAndInclusiveBoundaries() {
        assertEquals(
            date("2026-03-15"),
            SchedulingEntitlementReconciliation.firstIneligibleDate(
                SchedulingBoundary.ExclusiveInstant(march15),
                zone
            )
        )
        assertEquals(
            date("2026-03-16"),
            SchedulingEntitlementReconciliation.firstIneligibleDate(
                SchedulingBoundary.ExclusiveInstant(Instant.parse("2026-03-15T18:00:00Z")),
                zone
            )
        )
        assertEquals(
            date("2026-03-15"),
            SchedulingEntitlementReconciliation.firstIneligibleDate(
                SchedulingBoundary.InclusiveLastEligibleDate(date("2026-03-14")),
                zone
            )
        )
        assertEquals(
            date("2026-04-05"),
            SchedulingEntitlementReconciliation.firstIneligibleDate(
                SchedulingBoundary.ObservedLoss(april5),
                zone
            )
        )
    }

    @Test
    fun observedLossStoredAtLocalMidnightStaysOnThatDate() {
        val first = reconcile(
            now = april5,
            sources = EntitlementSources(),
            evidence = settledNone(),
            activations = listOf(open(1))
        )
        val second = reconcile(
            now = Instant.parse("2026-04-06T09:00:00Z"),
            sources = EntitlementSources(),
            evidence = settledNone(),
            ledger = first.ledger,
            activations = listOf(
                ActivationPeriodState(1, starts, null, first.stops.single().stoppedOn, ScheduleStopReason.ENTITLEMENT)
            )
        )

        assertEquals(date("2026-04-05"), first.stops.single().stoppedOn)
        assertEquals(Instant.parse("2026-04-05T00:00:00Z"), first.ledger!!.horizonUntil)
        assertTrue(second.stops.isEmpty())
        assertEquals(first.ledger.horizonUntil, second.ledger!!.horizonUntil)
    }

    private fun reconcile(
        now: Instant,
        sources: EntitlementSources,
        evidence: SubscriptionReconciliationEvidence,
        subscriptionExpiryObserved: Boolean = false,
        ledger: SchedulingLedgerCursor? = null,
        activations: List<ActivationPeriodState>,
        workouts: List<ScheduledWorkoutEntitlementState> = emptyList(),
        history: ProContinuityHistory = ProContinuityHistory.Unknown
    ): SchedulingReconciliation {
        return SchedulingEntitlementReconciliation.reconcile(
            now = now,
            zone = zone,
            coverage = SchedulingEntitlementReconciliation.coverage(sources, now),
            evidence = evidence,
            subscriptionExpiryObserved = subscriptionExpiryObserved,
            ledger = ledger,
            activations = activations,
            workouts = workouts,
            history = history
        )
    }

    private fun paid(until: Instant): EntitlementSources {
        return EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = until))
    }

    private fun verified(until: Instant): SubscriptionReconciliationEvidence {
        return SubscriptionReconciliationEvidence(
            hasSnapshot = true,
            paidUntil = until,
            entitled = true,
            refreshFinished = true,
            acceptedThisProcess = true
        )
    }

    private fun stale(until: Instant): SubscriptionReconciliationEvidence {
        return SubscriptionReconciliationEvidence(
            hasSnapshot = true,
            paidUntil = until,
            entitled = true,
            refreshFinished = true,
            acceptedThisProcess = false
        )
    }

    private fun settledNone(): SubscriptionReconciliationEvidence {
        return SubscriptionReconciliationEvidence(
            hasSnapshot = false,
            paidUntil = null,
            entitled = false,
            refreshFinished = true,
            acceptedThisProcess = false
        )
    }

    private fun founder(
        founderLifetime: Boolean = false,
        temporaryFounderPro: Boolean = false,
        founderProExpiresAt: Instant? = null
    ): BackendFounderEntitlement {
        return BackendFounderEntitlement(
            temporaryFounderPro = temporaryFounderPro,
            founderLifetime = founderLifetime,
            validUntil = Instant.parse("2027-01-01T00:00:00Z"),
            founderProExpiresAt = founderProExpiresAt
        )
    }

    private fun open(
        id: Long,
        startsOn: LocalDate = starts,
        plannedEndsOn: LocalDate? = null
    ): ActivationPeriodState {
        return ActivationPeriodState(id, startsOn, plannedEndsOn, null, null)
    }

    private fun workout(
        id: Long,
        scheduledDate: String,
        cancelledAt: Long? = null,
        suspendedOn: LocalDate? = null,
        session: SessionStatus? = null
    ): ScheduledWorkoutEntitlementState {
        return ScheduledWorkoutEntitlementState(
            id = id,
            scheduledDate = date(scheduledDate),
            cancelledAt = cancelledAt,
            entitlementSuspendedOn = suspendedOn,
            sessionStatus = session
        )
    }

    private fun cursor(horizon: Instant, reconciledAt: Instant): SchedulingLedgerCursor {
        return SchedulingLedgerCursor(openEnded = false, horizonUntil = horizon, lastReconciledAt = reconciledAt)
    }

    private fun known(vararg intervals: VerifiedCoverageInterval): ProContinuityHistory {
        return ProContinuityHistory(
            subscriptionIntervals = intervals.toList(),
            subscriptionHistoryKnown = true
        )
    }

    private fun date(value: String): LocalDate = LocalDate.parse(value)
}
