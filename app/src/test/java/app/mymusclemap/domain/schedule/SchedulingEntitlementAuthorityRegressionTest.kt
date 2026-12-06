package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.entitlement.BackendFounderEntitlement
import app.mymusclemap.domain.entitlement.EntitlementResolver
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.FounderAuthorityLookup
import app.mymusclemap.domain.entitlement.FounderLookupEvent
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.domain.entitlement.founderAbsenceUnverified
import app.mymusclemap.domain.entitlement.nextFounderLookup
import app.mymusclemap.domain.workout.ScheduleStopReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Permanent regressions for the entitlement reconciliation defects:
 * an untrusted Founder cache is not a verified loss, and a gap that has already
 * been applied does not suspend later scheduling.
 */
class SchedulingEntitlementAuthorityRegressionTest {
    private val zone = ZoneOffset.UTC
    private val grantedAt = Instant.parse("2026-01-01T00:00:00Z")
    private val march15 = Instant.parse("2026-03-15T00:00:00Z")
    private val april5 = Instant.parse("2026-04-05T12:00:00Z")
    private val april6Noon = Instant.parse("2026-04-06T12:00:00Z")
    private val april15 = Instant.parse("2026-04-15T00:00:00Z")
    private val may5 = Instant.parse("2026-05-05T00:00:00Z")
    private val starts = LocalDate.parse("2026-03-02")

    @Test
    fun expiredFounderLifetimeTrustOfflineDoesNotStopOrGrantPro() {
        val cached = founderLifetime(validUntil = april5.minusSeconds(1))
        val sources = EntitlementSources(backendFounder = cached)
        val resolved = EntitlementResolver.resolve(sources, april5)
        assertFalse(resolved.grantsPro)
        assertFalse(resolved.founderLifetime)

        val decision = reconcile(
            now = april5,
            sources = sources,
            evidence = settledNone(),
            activations = listOf(open(1)),
            workouts = listOf(workout(30, "2026-04-20")),
            history = ProContinuityHistory()
        )

        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertNull(decision.ledger)
    }

    @Test
    fun founderLifetimeReconfirmedAfterAFailedRefreshStaysOpen() {
        val stale = EntitlementSources(backendFounder = founderLifetime(validUntil = april5.minusSeconds(1)))
        val failed = reconcile(
            now = april5,
            sources = stale,
            evidence = settledNone(),
            activations = listOf(open(1)),
            workouts = listOf(workout(30, "2026-04-20"))
        )
        assertTrue(failed.deferred)
        assertTrue(failed.stops.isEmpty())

        val confirmedAt = april5.plusSeconds(60)
        val fresh = EntitlementSources(
            backendFounder = founderLifetime(validUntil = confirmedAt.plusSeconds(86_400))
        )
        assertTrue(EntitlementResolver.resolve(fresh, confirmedAt).grantsPro)
        val decision = reconcile(
            now = confirmedAt,
            sources = fresh,
            evidence = settledNone(),
            activations = listOf(open(1)),
            workouts = listOf(workout(30, "2026-04-20")),
            history = ProContinuityHistory(openEnded = listOf(OpenEndedCoverage(grantedAt)))
        )

        assertFalse(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertTrue(decision.ledger!!.openEnded)
    }

    @Test
    fun authoritativeFounderRevocationStillStops() {
        val revoked = EntitlementSources(
            backendFounder = BackendFounderEntitlement(
                founderLifetime = false,
                founderRecognized = false,
                validUntil = april5.plusSeconds(86_400),
                userId = "founder-user"
            )
        )
        assertFalse(EntitlementResolver.resolve(revoked, april5).grantsPro)
        val decision = reconcile(
            now = april5,
            sources = revoked,
            evidence = settledNone(),
            activations = listOf(open(1)),
            workouts = listOf(workout(30, "2026-04-20"))
        )

        assertFalse(decision.deferred)
        assertEquals(date("2026-04-05"), decision.stops.single().stoppedOn)
        assertEquals(date("2026-04-05"), decision.suspensions.single().suspendedOn)
    }

    @Test
    fun droppedFounderCacheIsAnAuthoritativeStop() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(),
            evidence = settledNone(),
            activations = listOf(open(1))
        )

        assertFalse(decision.deferred)
        assertEquals(date("2026-04-05"), decision.stops.single().stoppedOn)
    }

    @Test
    fun unknownFounderAuthorityWithoutAPlaySnapshotDoesNotStop() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(backendFounder = founderLifetime(validUntil = april5.minusSeconds(60))),
            evidence = SubscriptionReconciliationEvidence(
                hasSnapshot = false,
                paidUntil = null,
                entitled = false,
                refreshFinished = true,
                acceptedThisProcess = false
            ),
            activations = listOf(open(1)),
            workouts = listOf(workout(30, "2026-04-20"))
        )

        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
    }

    @Test
    fun emptyCacheAfterFailedLookupIsNotVerifiedLoss() {
        val empty = BackendFounderEntitlement()
        assertTrue(founderAbsenceUnverified(FounderAuthorityLookup.Failed, empty, april5))
        assertFalse(EntitlementResolver.resolve(EntitlementSources(backendFounder = empty), april5).grantsPro)
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(),
            evidence = settledNone(),
            activations = listOf(open(1)),
            workouts = listOf(workout(30, "2026-04-20")),
            founderAuthorityUnknown = true
        )

        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
    }

    @Test
    fun noAccountAndAVerifiedNegativeAreNotFailedLookups() {
        val empty = BackendFounderEntitlement()
        val negative = BackendFounderEntitlement(
            founderLifetime = false,
            validUntil = april5.minusSeconds(60),
            userId = "free-user"
        )
        assertFalse(founderAbsenceUnverified(FounderAuthorityLookup.NoAccount, empty, april5))
        assertFalse(founderAbsenceUnverified(FounderAuthorityLookup.Verified, empty, april5))
        assertFalse(founderAbsenceUnverified(FounderAuthorityLookup.Failed, negative, april5))
        assertFalse(founderAbsenceUnverified(FounderAuthorityLookup.Unread, empty, april5))

        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(backendFounder = negative),
            evidence = settledNone(),
            activations = listOf(open(1))
        )
        assertFalse(decision.deferred)
        assertEquals(date("2026-04-05"), decision.stops.single().stoppedOn)
    }

    @Test
    fun verifiedPlayLossDoesNotStopAnActiveFounder() {
        val sources = EntitlementSources(
            backendFounder = founderLifetime(validUntil = april5.plusSeconds(3_600))
        )
        assertTrue(EntitlementResolver.resolve(sources, april5).grantsPro)
        val decision = reconcile(
            now = april5,
            sources = sources,
            evidence = SubscriptionReconciliationEvidence(
                hasSnapshot = true,
                paidUntil = march15,
                entitled = false,
                refreshFinished = true,
                acceptedThisProcess = true
            ),
            activations = listOf(open(1)),
            history = ProContinuityHistory(openEnded = listOf(OpenEndedCoverage(grantedAt)))
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertTrue(decision.ledger!!.openEnded)
    }

    @Test
    fun authenticationFailureDoesNotBecomeVerifiedAbsence() {
        val afterRejection = nextFounderLookup(FounderAuthorityLookup.Verified, FounderLookupEvent.Unauthenticated)
        assertEquals(FounderAuthorityLookup.Failed, afterRejection)
        val stillFailed = nextFounderLookup(afterRejection, FounderLookupEvent.NoSession)
        assertEquals(FounderAuthorityLookup.Failed, stillFailed)
        assertTrue(founderAbsenceUnverified(stillFailed, BackendFounderEntitlement(), april5))
        val confirmed = nextFounderLookup(stillFailed, FounderLookupEvent.Loaded)
        assertEquals(FounderAuthorityLookup.Verified, confirmed)
        assertFalse(founderAbsenceUnverified(confirmed, BackendFounderEntitlement(), april5))

        val serverError = nextFounderLookup(FounderAuthorityLookup.Unread, FounderLookupEvent.Unavailable)
        assertEquals(FounderAuthorityLookup.Failed, serverError)
        val signedOut = nextFounderLookup(FounderAuthorityLookup.Unread, FounderLookupEvent.NoSession)
        assertEquals(FounderAuthorityLookup.NoAccount, signedOut)
        assertFalse(founderAbsenceUnverified(signedOut, BackendFounderEntitlement(), april5))
    }

    @Test
    fun failedLookupKeepsATrustedFounderGrantAndDoesNotGrantFromAnEmptyCache() {
        assertTrue(
            founderAbsenceUnverified(
                FounderAuthorityLookup.Failed,
                BackendFounderEntitlement(),
                april5
            )
        )
        val stillTrusted = BackendFounderEntitlement(
            founderLifetime = true,
            validUntil = april5.plusSeconds(60),
            userId = "founder-user"
        )
        assertFalse(founderAbsenceUnverified(FounderAuthorityLookup.Failed, stillTrusted, april5))
        assertTrue(EntitlementResolver.resolve(EntitlementSources(backendFounder = stillTrusted), april5).grantsPro)
    }

    @Test
    fun activePlayMaintainsSchedulingWhileFounderAuthorityIsUnknown() {
        val sources = EntitlementSources(
            subscription = SubscriptionEntitlement(paidUntilInclusive = may5),
            backendFounder = founderLifetime(validUntil = april6Noon.minusSeconds(1))
        )
        val resolved = EntitlementResolver.resolve(sources, april6Noon)
        assertTrue(resolved.grantsPro)
        assertFalse(resolved.founderLifetime)
        val decision = reconcile(
            now = april6Noon,
            sources = sources,
            evidence = verified(may5),
            activations = listOf(
                open(6, startsOn = date("2026-04-06"), createdAt = Instant.parse("2026-04-06T09:00:00Z"))
            ),
            workouts = listOf(workout(31, "2026-04-08")),
            history = known(VerifiedCoverageInterval(Instant.parse("2026-04-05T10:00:00Z"), may5))
        )

        assertFalse(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertEquals(may5, decision.ledger!!.horizonUntil)
        assertFalse(decision.ledger.openEnded)
    }

    @Test
    fun unknownFounderDoesNotApplyAPlayGapWhilePlayIsActive() {
        val decision = reconcile(
            now = april6Noon,
            sources = EntitlementSources(
                subscription = SubscriptionEntitlement(paidUntilInclusive = may5),
                backendFounder = founderLifetime(validUntil = april6Noon.minusSeconds(1))
            ),
            evidence = verified(may5),
            activations = listOf(open(1, startsOn = date("2026-03-01"))),
            workouts = listOf(workout(20, "2026-03-20", activationId = 1), workout(24, "2026-04-08")),
            history = restoredProHistory()
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertEquals(may5, decision.ledger!!.horizonUntil)
    }

    @Test
    fun verifiedPlayExpirationDoesNotStopWhileFounderAuthorityIsUnknown() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(backendFounder = founderLifetime(validUntil = april5.minusSeconds(1))),
            evidence = SubscriptionReconciliationEvidence(
                hasSnapshot = true,
                paidUntil = march15,
                entitled = false,
                refreshFinished = true,
                acceptedThisProcess = true
            ),
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-04-02"))
        )

        assertFalse(EntitlementResolver.resolve(
            EntitlementSources(backendFounder = founderLifetime(validUntil = april5.minusSeconds(1))),
            april5
        ).grantsPro)
        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
    }

    @Test
    fun activeFounderKeepsSchedulingWhenPlayAuthorityIsUnknown() {
        val sources = EntitlementSources(
            subscription = SubscriptionEntitlement(paidUntilInclusive = march15),
            backendFounder = founderLifetime(validUntil = april6Noon.plusSeconds(86_400))
        )
        assertTrue(EntitlementResolver.resolve(sources, april6Noon).grantsPro)
        val decision = reconcile(
            now = april6Noon,
            sources = sources,
            evidence = SubscriptionReconciliationEvidence(
                hasSnapshot = true,
                paidUntil = march15,
                entitled = true,
                refreshFinished = true,
                acceptedThisProcess = false
            ),
            activations = listOf(open(1)),
            workouts = listOf(workout(30, "2026-04-20")),
            history = ProContinuityHistory(openEnded = listOf(OpenEndedCoverage(grantedAt)))
        )

        assertFalse(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
        assertTrue(decision.ledger!!.openEnded)
    }

    @Test
    fun validPlaySubscriptionSurvivesUnknownFounderAuthority() {
        val sources = EntitlementSources(
            subscription = SubscriptionEntitlement(paidUntilInclusive = may5),
            backendFounder = founderLifetime(validUntil = april6Noon.minusSeconds(1))
        )
        val resolved = EntitlementResolver.resolve(sources, april6Noon)
        assertTrue(resolved.grantsPro)
        assertTrue(resolved.subscriptionValid)
        assertFalse(resolved.founderLifetime)

        val decision = reconcile(
            now = april6Noon,
            sources = sources,
            evidence = verified(may5),
            activations = listOf(open(1), open(2, startsOn = date("2026-04-06"))),
            workouts = listOf(workout(31, "2026-04-08")),
            history = known(VerifiedCoverageInterval(Instant.parse("2026-04-05T10:00:00Z"), may5))
        )

        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
    }

    @Test
    fun genuineVerifiedPlayExpirationStillStops() {
        val decision = reconcile(
            now = april5,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = march15)),
            evidence = verified(march15),
            activations = listOf(open(1)),
            workouts = listOf(workout(10, "2026-04-02"))
        )

        assertFalse(decision.deferred)
        assertEquals(date("2026-03-15"), decision.stops.single().stoppedOn)
        assertEquals(date("2026-03-15"), decision.suspensions.single().suspendedOn)
    }

    @Test
    fun trustedFiniteFounderProExpirationStillStops() {
        val expiresAt = march15
        val sources = EntitlementSources(
            backendFounder = BackendFounderEntitlement(
                founderRecognized = true,
                founderGrantedAt = grantedAt,
                founderProExpiresAt = expiresAt,
                validUntil = april5.plusSeconds(86_400),
                userId = "founder-user"
            )
        )
        assertFalse(EntitlementResolver.resolve(sources, april5).grantsPro)
        val decision = reconcile(
            now = april5,
            sources = sources,
            evidence = settledNone(),
            activations = listOf(open(1, startsOn = date("2026-02-01")))
        )

        assertFalse(decision.deferred)
        assertEquals(date("2026-03-15"), decision.stops.single().stoppedOn)
    }

    @Test
    fun elapsedTrustDoesNotTreatAStaleFiniteFounderExpiryAsVerifiedLoss() {
        val sources = EntitlementSources(
            backendFounder = BackendFounderEntitlement(
                founderRecognized = true,
                founderGrantedAt = grantedAt,
                founderProExpiresAt = march15,
                validUntil = april5.minusSeconds(1),
                userId = "founder-user"
            )
        )
        assertFalse(EntitlementResolver.resolve(sources, april5).grantsPro)
        val decision = reconcile(
            now = april5,
            sources = sources,
            evidence = settledNone(),
            activations = listOf(open(1))
        )

        assertTrue(decision.deferred)
        assertTrue(decision.stops.isEmpty())
    }

    @Test
    fun historicalGapDoesNotSuspendAManualWorkoutCreatedUnderRestoredPro() {
        val decision = reconcile(
            now = april6Noon,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5)),
            evidence = verified(may5),
            activations = listOf(stoppedEntitlement(5, "2026-03-01", "2026-03-15")),
            workouts = listOf(workout(31, "2026-04-08")),
            history = restoredProHistory()
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
    }

    @Test
    fun historicalGapDoesNotStopARecurringActivationCreatedAfterProReturned() {
        val decision = reconcile(
            now = april6Noon,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5)),
            evidence = verified(may5),
            activations = listOf(
                stoppedEntitlement(5, "2026-03-01", "2026-03-15"),
                open(6, startsOn = date("2026-04-06"), createdAt = Instant.parse("2026-04-06T09:00:00Z"))
            ),
            history = restoredProHistory()
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
    }

    @Test
    fun repeatedReconciliationWithTheSameInputsAddsNothing() {
        val activations = listOf(stoppedEntitlement(5, "2026-03-01", "2026-03-15"))
        val workouts = listOf(
            workout(31, "2026-04-08"),
            workout(32, "2026-03-20", suspendedOn = date("2026-03-15"))
        )
        val first = reconcile(
            now = april6Noon,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5)),
            evidence = verified(may5),
            activations = activations,
            workouts = workouts,
            history = restoredProHistory()
        )
        val second = reconcile(
            now = april6Noon,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5)),
            evidence = verified(may5),
            ledger = first.ledger,
            activations = activations,
            workouts = workouts,
            history = restoredProHistory()
        )

        assertTrue(first.stops.isEmpty())
        assertTrue(first.suspensions.isEmpty())
        assertTrue(second.stops.isEmpty())
        assertTrue(second.suspensions.isEmpty())
        assertEquals(first.ledger, second.ledger)
    }

    @Test
    fun sameDayRestorationDoesNotStopAnActivationCreatedAfterCoverageReturns() {
        val now = Instant.parse("2026-04-06T15:00:00Z")
        val history = ProContinuityHistory(
            subscriptionIntervals = listOf(
                VerifiedCoverageInterval(Instant.parse("2026-04-06T14:00:00Z"), may5)
            ),
            subscriptionHistoryKnown = true,
            otherIntervals = listOf(
                VerifiedCoverageInterval(Instant.parse("2026-04-01T00:00:00Z"), Instant.parse("2026-04-06T09:00:00Z"))
            )
        )
        val sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5))
        val createdAfter = reconcile(
            now = now,
            sources = sources,
            evidence = verified(may5),
            activations = listOf(
                open(7, startsOn = date("2026-04-06"), createdAt = Instant.parse("2026-04-06T14:30:00Z"))
            ),
            history = history
        )
        val createdDuringTheHole = reconcile(
            now = now,
            sources = sources,
            evidence = verified(may5),
            activations = listOf(
                open(8, startsOn = date("2026-04-06"), createdAt = Instant.parse("2026-04-06T10:00:00Z"))
            ),
            history = history
        )
        val createdBeforeTheGap = reconcile(
            now = now,
            sources = sources,
            evidence = verified(may5),
            activations = listOf(
                open(9, startsOn = date("2026-04-06"), createdAt = Instant.parse("2026-04-06T08:00:00Z"))
            ),
            history = history
        )

        assertTrue(createdAfter.stops.isEmpty())
        assertEquals(date("2026-04-07"), createdDuringTheHole.stops.single().stoppedOn)
        assertEquals(date("2026-04-07"), createdBeforeTheGap.stops.single().stoppedOn)
    }

    @Test
    fun schedulesWithDifferentActivationDatesAreJudgedSeparately() {
        val decision = reconcile(
            now = april6Noon,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5)),
            evidence = verified(may5),
            activations = listOf(
                open(1, startsOn = date("2026-03-01")),
                open(2, startsOn = date("2026-04-05")),
                open(6, startsOn = date("2026-04-06"), createdAt = Instant.parse("2026-04-06T09:00:00Z"))
            ),
            workouts = listOf(
                workout(20, "2026-03-20", activationId = 1),
                workout(21, "2026-04-08", activationId = 1),
                workout(22, "2026-03-20", activationId = 2),
                workout(23, "2026-04-08", activationId = 6),
                workout(24, "2026-04-08")
            ),
            history = restoredProHistory()
        )

        assertEquals(listOf(1L), decision.stops.map { it.id })
        assertEquals(date("2026-03-15"), decision.stops.single().stoppedOn)
        assertEquals(setOf(20L), decision.suspensions.map { it.id }.toSet())
        assertEquals(date("2026-03-15"), decision.suspensions.single().suspendedOn)
    }

    @Test
    fun repeatedFirstApplicationDoesNotSuspendTheSameRowsAgain() {
        val first = reconcile(
            now = april6Noon,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5)),
            evidence = verified(may5),
            activations = listOf(open(1, startsOn = date("2026-03-01"))),
            workouts = listOf(workout(20, "2026-03-20", activationId = 1), workout(24, "2026-04-08")),
            history = restoredProHistory()
        )
        val second = reconcile(
            now = april6Noon,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5)),
            evidence = verified(may5),
            ledger = first.ledger,
            activations = listOf(
                ActivationPeriodState(
                    1,
                    date("2026-03-01"),
                    null,
                    first.stops.single().stoppedOn,
                    ScheduleStopReason.ENTITLEMENT
                )
            ),
            workouts = listOf(
                workout(20, "2026-03-20", activationId = 1, suspendedOn = first.suspensions.single().suspendedOn),
                workout(24, "2026-04-08")
            ),
            history = restoredProHistory()
        )

        assertEquals(setOf(20L), first.suspensions.map { it.id }.toSet())
        assertTrue(second.stops.isEmpty())
        assertTrue(second.suspensions.isEmpty())
    }

    @Test
    fun userCompletedAndEntitlementStopsStayStopped() {
        val decision = reconcile(
            now = april6Noon,
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may5)),
            evidence = verified(may5),
            activations = listOf(
                ActivationPeriodState(1, starts, null, date("2026-03-10"), ScheduleStopReason.USER),
                ActivationPeriodState(2, starts, null, date("2026-03-20"), ScheduleStopReason.COMPLETED),
                stoppedEntitlement(3, "2026-03-01", "2026-03-15")
            ),
            workouts = listOf(workout(40, "2026-03-20", suspendedOn = date("2026-03-15"), activationId = 3)),
            history = restoredProHistory()
        )

        assertTrue(decision.stops.isEmpty())
        assertTrue(decision.suspensions.isEmpty())
    }

    private fun restoredProHistory(): ProContinuityHistory {
        return ProContinuityHistory(
            subscriptionIntervals = listOf(VerifiedCoverageInterval(Instant.parse("2026-04-05T10:00:00Z"), may5)),
            subscriptionHistoryKnown = true,
            otherIntervals = listOf(
                VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), march15)
            )
        )
    }

    private fun reconcile(
        now: Instant,
        sources: EntitlementSources,
        evidence: SubscriptionReconciliationEvidence,
        ledger: SchedulingLedgerCursor? = null,
        activations: List<ActivationPeriodState>,
        workouts: List<ScheduledWorkoutEntitlementState> = emptyList(),
        history: ProContinuityHistory = ProContinuityHistory.Unknown,
        founderAuthorityUnknown: Boolean? = null
    ): SchedulingReconciliation {
        val computed = SchedulingEntitlementReconciliation.coverage(sources, now)
        val coverage = if (founderAuthorityUnknown == null) {
            computed
        } else {
            computed.copy(founderAuthorityUnknown = founderAuthorityUnknown)
        }
        return SchedulingEntitlementReconciliation.reconcile(
            now = now,
            zone = zone,
            coverage = coverage,
            evidence = evidence,
            subscriptionExpiryObserved = false,
            ledger = ledger,
            activations = activations,
            workouts = workouts,
            history = history
        )
    }

    private fun founderLifetime(validUntil: Instant): BackendFounderEntitlement {
        return BackendFounderEntitlement(
            founderLifetime = true,
            founderRecognized = true,
            founderGrantedAt = grantedAt,
            validUntil = validUntil,
            userId = "founder-user"
        )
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

    private fun settledNone(): SubscriptionReconciliationEvidence {
        return SubscriptionReconciliationEvidence(
            hasSnapshot = false,
            paidUntil = null,
            entitled = false,
            refreshFinished = true,
            acceptedThisProcess = false
        )
    }

    private fun open(
        id: Long,
        startsOn: LocalDate = starts,
        createdAt: Instant? = null
    ): ActivationPeriodState {
        return ActivationPeriodState(id, startsOn, null, null, null, createdAt)
    }

    private fun stoppedEntitlement(id: Long, startsOn: String, stoppedOn: String): ActivationPeriodState {
        return ActivationPeriodState(
            id,
            date(startsOn),
            null,
            date(stoppedOn),
            ScheduleStopReason.ENTITLEMENT
        )
    }

    private fun workout(
        id: Long,
        scheduledDate: String,
        suspendedOn: LocalDate? = null,
        activationId: Long? = null
    ): ScheduledWorkoutEntitlementState {
        return ScheduledWorkoutEntitlementState(
            id = id,
            scheduledDate = date(scheduledDate),
            cancelledAt = null,
            entitlementSuspendedOn = suspendedOn,
            sessionStatus = null,
            activationId = activationId
        )
    }

    private fun known(vararg intervals: VerifiedCoverageInterval): ProContinuityHistory {
        return ProContinuityHistory(
            subscriptionIntervals = intervals.toList(),
            subscriptionHistoryKnown = true
        )
    }

    private fun date(value: String): LocalDate = LocalDate.parse(value)
}
