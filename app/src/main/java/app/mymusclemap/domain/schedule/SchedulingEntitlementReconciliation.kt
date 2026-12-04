package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.entitlement.BackendFounderEntitlement
import app.mymusclemap.domain.entitlement.EntitlementResolver
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.PromotionalProEntitlement
import app.mymusclemap.domain.workout.ScheduleStopReason
import app.mymusclemap.domain.workout.SessionStatus
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Effective scheduling coverage from the raw entitlement sources.
 * [exclusiveEnd] is the instant at which access is already off. Null when coverage
 * has no finite end, or when no finite end is currently known.
 */
data class SchedulingCoverage(
    val grantsPro: Boolean,
    val openEnded: Boolean,
    val exclusiveEnd: Instant?
)

/**
 * What this process knows about the paid subscription, separate from the debug overlay.
 * A cached expiry that has merely elapsed is not treated as a verified lapse: Play can
 * renew while the process is offline, and an empty purchase list does not replace the cache.
 */
data class SubscriptionReconciliationEvidence(
    val hasSnapshot: Boolean,
    val paidUntil: Instant?,
    val entitled: Boolean,
    val refreshFinished: Boolean,
    val acceptedThisProcess: Boolean
)

/** Last stored reconciliation cursor. It never grants PRO. */
data class SchedulingLedgerCursor(
    val openEnded: Boolean,
    val horizonUntil: Instant?,
    val lastReconciledAt: Instant?
)

data class ActivationPeriodState(
    val id: Long,
    val startsOn: LocalDate,
    val plannedEndsOn: LocalDate?,
    val stoppedOn: LocalDate?,
    val stopReason: ScheduleStopReason?
)

data class ScheduledWorkoutEntitlementState(
    val id: Long,
    val scheduledDate: LocalDate,
    val cancelledAt: Long?,
    val entitlementSuspendedOn: LocalDate?,
    val sessionStatus: SessionStatus?
)

/** How the first ineligible calendar date is derived. Current grants are exclusive instants. */
sealed interface SchedulingBoundary {
    /** Access is off at [instant]. A local day remains eligible if any part of it was still before [instant]. */
    data class ExclusiveInstant(val instant: Instant) : SchedulingBoundary

    /** [date] was the last eligible local day. The next day is the first ineligible day. */
    data class InclusiveLastEligibleDate(val date: LocalDate) : SchedulingBoundary

    /**
     * PRO was observed absent at [instant], and no earlier grant boundary is known.
     * The local date of [instant] is ineligible, because PRO is not available that day.
     */
    data class ObservedLoss(val instant: Instant) : SchedulingBoundary
}

data class ActivationEntitlementStop(
    val id: Long,
    val stoppedOn: LocalDate
)

data class WorkoutEntitlementSuspension(
    val id: Long,
    val suspendedOn: LocalDate
)

data class SchedulingReconciliation(
    val deferred: Boolean = false,
    val ledger: SchedulingLedgerCursor? = null,
    val stops: List<ActivationEntitlementStop> = emptyList(),
    val suspensions: List<WorkoutEntitlementSuspension> = emptyList()
) {
    companion object {
        val Deferred = SchedulingReconciliation(deferred = true)
    }
}

/**
 * Decides how scheduling lifecycle rows follow effective PRO.
 * It does not read the debug overlay and it does not write.
 *
 * A still-valid effective grant never closes a period. A paid subscription whose cached
 * expiry has passed is not a verified gap until this process accepts a verification, the
 * stored snapshot itself says the user is not entitled, or this process previously
 * reconciled that same expiry while it was still valid and has now reached it.
 * An offline renewal that replaces the expiry before the next decision therefore leaves
 * scheduling active. A real gap that is healed before any of those observations is
 * indistinguishable from that renewal and is not inferred.
 */
object SchedulingEntitlementReconciliation {
    fun coverage(sources: EntitlementSources, now: Instant): SchedulingCoverage {
        val decision = EntitlementResolver.resolve(sources, now)
        if (!decision.grantsPro) {
            return SchedulingCoverage(
                grantsPro = false,
                openEnded = false,
                exclusiveEnd = latestPastBoundary(sources, now)
            )
        }
        if (decision.founderLifetime || decision.temporaryTesterPro) {
            return SchedulingCoverage(grantsPro = true, openEnded = true, exclusiveEnd = null)
        }
        val ends = activeFiniteEnds(sources, now, decision.founderProActive)
        if (ends.isEmpty()) {
            return SchedulingCoverage(grantsPro = true, openEnded = true, exclusiveEnd = null)
        }
        return SchedulingCoverage(
            grantsPro = true,
            openEnded = false,
            exclusiveEnd = ends.maxOrNull()
        )
    }

    fun firstIneligibleDate(boundary: SchedulingBoundary, zone: ZoneId): LocalDate {
        return when (boundary) {
            is SchedulingBoundary.ExclusiveInstant -> {
                val local = LocalDateTime.ofInstant(boundary.instant, zone)
                if (local.toLocalTime() == LocalTime.MIDNIGHT) {
                    local.toLocalDate()
                } else {
                    local.toLocalDate().plusDays(1)
                }
            }
            is SchedulingBoundary.InclusiveLastEligibleDate -> boundary.date.plusDays(1)
            is SchedulingBoundary.ObservedLoss ->
                LocalDateTime.ofInstant(boundary.instant, zone).toLocalDate()
        }
    }

    fun reconcile(
        now: Instant,
        zone: ZoneId,
        coverage: SchedulingCoverage,
        evidence: SubscriptionReconciliationEvidence,
        subscriptionExpiryObserved: Boolean,
        ledger: SchedulingLedgerCursor?,
        activations: List<ActivationPeriodState>,
        workouts: List<ScheduledWorkoutEntitlementState>,
        history: ProContinuityHistory = ProContinuityHistory.Unknown
    ): SchedulingReconciliation {
        val judgments = activations.mapNotNull { activation ->
            if (activation.stoppedOn != null && activation.stopReason != ScheduleStopReason.ENTITLEMENT) {
                return@mapNotNull null
            }
            val finding = ProContinuity.between(
                history = history,
                fromInclusive = activation.startsOn.atStartOfDay(zone).toInstant(),
                untilExclusive = now
            )
            activation to finding
        }
        val gapFindings = judgments.filter { it.second.continuity == EntitlementContinuity.VERIFIED_GAP }
        if (gapFindings.isNotEmpty()) {
            return stopForVerifiedGaps(now, zone, coverage, ledger, activations, workouts, gapFindings)
        }
        val anyUnknown = judgments.any { it.second.continuity == EntitlementContinuity.UNKNOWN }
        if (coverage.grantsPro) {
            val historyIsAbsent = !history.subscriptionHistoryKnown &&
                history.otherIntervals.isEmpty() &&
                history.openEnded.isEmpty() &&
                !history.unprovenActiveCoverage
            if (anyUnknown || (judgments.isEmpty() && historyIsAbsent)) {
                return SchedulingReconciliation.Deferred
            }
            return covered(now, coverage, ledger)
        }
        if (subscriptionUnverified(evidence, now, subscriptionExpiryObserved)) {
            return SchedulingReconciliation.Deferred
        }
        val sourceEnd = coverage.exclusiveEnd?.takeIf { !it.isAfter(now) }
        val verifiedSubscriptionEnd = evidence.paidUntil?.takeIf { !it.isAfter(now) }
        val knownEnd = listOfNotNull(sourceEnd, verifiedSubscriptionEnd).maxOrNull()
        val boundary = when {
            knownEnd != null -> SchedulingBoundary.ExclusiveInstant(knownEnd)
            ledger?.horizonUntil != null && !ledger.openEnded && !ledger.horizonUntil.isAfter(now) ->
                SchedulingBoundary.ExclusiveInstant(ledger.horizonUntil)
            else -> SchedulingBoundary.ObservedLoss(now)
        }
        val firstIneligible = firstIneligibleDate(boundary, zone)
        val persistedHorizon = when (boundary) {
            is SchedulingBoundary.ExclusiveInstant -> boundary.instant
            is SchedulingBoundary.InclusiveLastEligibleDate ->
                boundary.date.plusDays(1).atStartOfDay(zone).toInstant()
            is SchedulingBoundary.ObservedLoss ->
                firstIneligible.atStartOfDay(zone).toInstant()
        }
        val stops = activations.mapNotNull { activation ->
            val target = if (firstIneligible.isBefore(activation.startsOn)) {
                activation.startsOn
            } else {
                firstIneligible
            }
            when {
                activation.stoppedOn == null -> ActivationEntitlementStop(activation.id, target)
                activation.stopReason == ScheduleStopReason.ENTITLEMENT &&
                    activation.stoppedOn.isAfter(target) ->
                    ActivationEntitlementStop(activation.id, target)
                else -> null
            }
        }
        val suspensions = workouts.mapNotNull { workout ->
            if (workout.cancelledAt != null || workout.entitlementSuspendedOn != null) {
                return@mapNotNull null
            }
            if (workout.sessionStatus == SessionStatus.IN_PROGRESS ||
                workout.sessionStatus == SessionStatus.COMPLETED
            ) {
                return@mapNotNull null
            }
            if (workout.scheduledDate.isBefore(firstIneligible)) {
                return@mapNotNull null
            }
            WorkoutEntitlementSuspension(workout.id, firstIneligible)
        }
        val next = SchedulingLedgerCursor(
            openEnded = false,
            horizonUntil = persistedHorizon,
            lastReconciledAt = now
        )
        if (stops.isEmpty() && suspensions.isEmpty() && sameCursor(ledger, next)) {
            return SchedulingReconciliation(ledger = ledger)
        }
        return SchedulingReconciliation(ledger = next, stops = stops, suspensions = suspensions)
    }

    private fun stopForVerifiedGaps(
        now: Instant,
        zone: ZoneId,
        coverage: SchedulingCoverage,
        ledger: SchedulingLedgerCursor?,
        activations: List<ActivationPeriodState>,
        workouts: List<ScheduledWorkoutEntitlementState>,
        gapFindings: List<Pair<ActivationPeriodState, ContinuityFinding>>
    ): SchedulingReconciliation {
        val stops = gapFindings.mapNotNull { (activation, finding) ->
            val gapStart = finding.gapStart ?: return@mapNotNull null
            val date = firstIneligibleDate(SchedulingBoundary.ExclusiveInstant(gapStart), zone)
            val target = if (date.isBefore(activation.startsOn)) activation.startsOn else date
            when {
                activation.stoppedOn == null -> ActivationEntitlementStop(activation.id, target)
                activation.stopReason == ScheduleStopReason.ENTITLEMENT &&
                    activation.stoppedOn.isAfter(target) ->
                    ActivationEntitlementStop(activation.id, target)
                else -> null
            }
        }
        val earliestGap = gapFindings.mapNotNull { it.second.gapStart }.minOrNull()
        val firstIneligible = earliestGap?.let {
            firstIneligibleDate(SchedulingBoundary.ExclusiveInstant(it), zone)
        }
        val suspensions = if (firstIneligible == null) {
            emptyList()
        } else {
            suspendOutstanding(workouts, firstIneligible)
        }
        val base = if (coverage.grantsPro) {
            covered(now, coverage, ledger)
        } else {
            val persisted = earliestGap ?: now
            val next = SchedulingLedgerCursor(false, persisted, now)
            if (sameCursor(ledger, next)) {
                SchedulingReconciliation(ledger = ledger)
            } else {
                SchedulingReconciliation(ledger = next)
            }
        }
        if (stops.isEmpty() && suspensions.isEmpty()) {
            return base
        }
        return base.copy(stops = stops, suspensions = suspensions)
    }

    private fun suspendOutstanding(
        workouts: List<ScheduledWorkoutEntitlementState>,
        firstIneligible: LocalDate
    ): List<WorkoutEntitlementSuspension> {
        return workouts.mapNotNull { workout ->
            if (workout.cancelledAt != null || workout.entitlementSuspendedOn != null) {
                return@mapNotNull null
            }
            if (workout.sessionStatus == SessionStatus.IN_PROGRESS ||
                workout.sessionStatus == SessionStatus.COMPLETED
            ) {
                return@mapNotNull null
            }
            if (workout.scheduledDate.isBefore(firstIneligible)) {
                return@mapNotNull null
            }
            WorkoutEntitlementSuspension(workout.id, firstIneligible)
        }
    }

    private fun covered(
        now: Instant,
        coverage: SchedulingCoverage,
        ledger: SchedulingLedgerCursor?
    ): SchedulingReconciliation {
        val openEnded = coverage.openEnded || coverage.exclusiveEnd == null
        val horizon = if (openEnded) null else coverage.exclusiveEnd
        val next = SchedulingLedgerCursor(
            openEnded = openEnded,
            horizonUntil = horizon,
            lastReconciledAt = now
        )
        if (sameCursor(ledger, next)) {
            return SchedulingReconciliation(ledger = ledger)
        }
        return SchedulingReconciliation(ledger = next)
    }

    private fun sameCursor(ledger: SchedulingLedgerCursor?, next: SchedulingLedgerCursor): Boolean {
        return ledger != null && ledger.openEnded == next.openEnded && ledger.horizonUntil == next.horizonUntil
    }

    /**
     * True when a paid subscription might still have been renewed and this process has
     * not verified the loss. Non-renewing grants alone do not take this path.
     */
    private fun subscriptionUnverified(
        evidence: SubscriptionReconciliationEvidence,
        now: Instant,
        subscriptionExpiryObserved: Boolean
    ): Boolean {
        if (subscriptionExpiryObserved || evidence.acceptedThisProcess) {
            return false
        }
        if (!evidence.hasSnapshot) {
            return !evidence.refreshFinished
        }
        if (!evidence.entitled) {
            return false
        }
        val expiry = evidence.paidUntil
        if (expiry != null && now.isBefore(expiry)) {
            return false
        }
        return true
    }

    private fun activeFiniteEnds(
        sources: EntitlementSources,
        now: Instant,
        founderProActive: Boolean
    ): List<Instant> {
        val ends = mutableListOf<Instant>()
        if (sources.subscription.isValid(now)) {
            sources.subscription.paidUntilInclusive?.let { ends += it }
        }
        if (founderProActive) {
            sources.backendFounder.trusted(now).founderProExpiresAt?.let { ends += it }
        }
        if (sources.promotionalPro.isActive(now)) {
            sources.promotionalPro.expiresAt?.let { ends += it }
        }
        if (sources.welcomeBack.isActive(now)) {
            sources.welcomeBack.expiresAt?.let { ends += it }
        }
        return ends
    }

    private fun latestPastBoundary(sources: EntitlementSources, now: Instant): Instant? {
        val ends = mutableListOf<Instant>()
        sources.subscription.paidUntilInclusive?.let { if (!now.isBefore(it)) ends += it }
        trustedFounderEnd(sources.backendFounder, now)?.let { ends += it }
        pastEnd(sources.promotionalPro, now)?.let { ends += it }
        pastEnd(sources.welcomeBack, now)?.let { ends += it }
        return ends.maxOrNull()
    }

    private fun trustedFounderEnd(founder: BackendFounderEntitlement, now: Instant): Instant? {
        val expiresAt = founder.trusted(now).founderProExpiresAt ?: return null
        return expiresAt.takeIf { !now.isBefore(it) }
    }

    private fun pastEnd(grant: PromotionalProEntitlement, now: Instant): Instant? {
        val expiresAt = grant.expiresAt ?: return null
        return expiresAt.takeIf { !now.isBefore(it) }
    }
}
