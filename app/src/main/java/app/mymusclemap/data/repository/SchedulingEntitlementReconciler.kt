package app.mymusclemap.data.repository

import androidx.room.withTransaction
import app.mymusclemap.data.local.EntitlementWorkoutRow
import app.mymusclemap.data.local.SchedulingEntitlementLedgerEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.schedule.ActivationPeriodState
import app.mymusclemap.domain.schedule.ProContinuityHistory
import app.mymusclemap.domain.schedule.SchedulingEntitlementReconciliation
import app.mymusclemap.domain.schedule.SchedulingLedgerCursor
import app.mymusclemap.domain.schedule.ScheduledWorkoutEntitlementState
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import app.mymusclemap.domain.workout.ScheduleStopReason
import app.mymusclemap.domain.workout.SessionStatus
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Applies [SchedulingEntitlementReconciliation] to the account database already open
 * for this account. [sources] must be the raw entitlement sources.
 * [debugMaintainsScheduling] only pauses entitlement stops while debug Force PRO
 * is selected. It is not stored as subscription evidence, and the next reconcile
 * after that mode ends uses the raw sources again.
 * Repeated calls leave stopped periods and suspended rows unchanged, and never reopen them.
 *
 * [SchedulingReconciliationPolicy] is variant-specific. Release always allows reconciliation.
 * Debug skips it only while the isolated QA marker is present, so missing Play coverage
 * cannot invent an entitlement stop. A debug test can force one real reconciliation.
 */
class SchedulingEntitlementReconciler(
    private val database: WeightDatabase,
    private val clock: Clock,
    private val sources: () -> EntitlementSources,
    private val subscriptionEvidence: () -> SubscriptionReconciliationEvidence,
    private val continuity: () -> ProContinuityHistory = { ProContinuityHistory.Unknown },
    private val founderAuthorityPending: () -> Boolean = { false },
    private val debugMaintainsScheduling: () -> Boolean = { false }
) {
    @Volatile
    private var trustedSubscriptionExpiry: Instant? = null

    suspend fun reconcile() {
        if (!SchedulingReconciliationPolicy.allowed()) {
            return
        }
        val now = clock.instant().truncatedTo(ChronoUnit.MILLIS)
        val evidence = subscriptionEvidence()
        val currentSources = sources()
        val rawCoverage = SchedulingEntitlementReconciliation.coverage(currentSources, now)
        val coverage = if (founderAuthorityPending()) {
            rawCoverage.copy(founderAuthorityUnknown = true)
        } else {
            rawCoverage
        }
        val observed = trustedSubscriptionExpiry != null &&
            evidence.hasSnapshot &&
            evidence.entitled &&
            evidence.paidUntil == trustedSubscriptionExpiry &&
            !now.isBefore(trustedSubscriptionExpiry)
        if (coverage.grantsPro) {
            trustedSubscriptionExpiry = evidence.paidUntil?.takeIf {
                evidence.entitled && now.isBefore(it)
            }
        }
        if (!coverage.grantsPro && debugMaintainsScheduling()) {
            database.withTransaction {
                releaseNaturallyEndedActivations(
                    database.schedulingDao(),
                    java.time.LocalDate.now(clock),
                    now.toEpochMilli()
                )
            }
            return
        }
        database.withTransaction {
            val dao = database.schedulingDao()
            releaseNaturallyEndedActivations(
                dao,
                java.time.LocalDate.now(clock),
                now.toEpochMilli()
            )
            val storedLedger = dao.getEntitlementLedger()
            val decision = SchedulingEntitlementReconciliation.reconcile(
                now = now,
                zone = clock.zone,
                coverage = coverage,
                evidence = evidence,
                subscriptionExpiryObserved = observed,
                ledger = storedLedger?.toCursor(),
                activations = dao.getActivations().mapNotNull { it.toState() },
                workouts = dao.workoutsForEntitlement().mapNotNull { it.toState() },
                history = continuity()
            )
            if (decision.deferred) {
                return@withTransaction
            }
            val reason = ScheduleStopReason.ENTITLEMENT.name
            for (stop in decision.stops) {
                val date = stop.stoppedOn.toString()
                dao.closeOpenActivation(stop.id, date, reason)
                dao.tightenEntitlementStop(stop.id, date, reason)
            }
            for (suspension in decision.suspensions) {
                dao.suspendOutstandingForEntitlement(suspension.id, suspension.suspendedOn.toString())
            }
            val ledger = decision.ledger?.toEntity()
            if (ledger != null && ledger != storedLedger) {
                dao.upsertEntitlementLedger(ledger)
            }
        }
    }
}

private fun SchedulingEntitlementLedgerEntity.toCursor(): SchedulingLedgerCursor {
    return SchedulingLedgerCursor(
        openEnded = openEnded,
        horizonUntil = horizonUntilEpochMillis?.let(Instant::ofEpochMilli),
        lastReconciledAt = lastReconciledAtEpochMillis?.let(Instant::ofEpochMilli)
    )
}

private fun SchedulingLedgerCursor.toEntity(): SchedulingEntitlementLedgerEntity {
    return SchedulingEntitlementLedgerEntity(
        id = SchedulingEntitlementLedgerEntity.SINGLETON_ID,
        openEnded = openEnded,
        horizonUntilEpochMillis = horizonUntil?.toEpochMilli(),
        lastReconciledAtEpochMillis = lastReconciledAt?.toEpochMilli()
    )
}

private fun WorkoutScheduleActivationEntity.toState(): ActivationPeriodState? {
    val starts = runCatching { LocalDate.parse(startsOn) }.getOrNull() ?: return null
    return ActivationPeriodState(
        id = id,
        startsOn = starts,
        plannedEndsOn = plannedEndsOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        stoppedOn = stoppedOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        stopReason = stopReason?.let { runCatching { ScheduleStopReason.valueOf(it) }.getOrNull() },
        createdAt = Instant.ofEpochMilli(createdAt)
    )
}

private fun EntitlementWorkoutRow.toState(): ScheduledWorkoutEntitlementState? {
    val date = runCatching { LocalDate.parse(scheduledDate) }.getOrNull() ?: return null
    return ScheduledWorkoutEntitlementState(
        id = id,
        scheduledDate = date,
        cancelledAt = cancelledAt,
        entitlementSuspendedOn = entitlementSuspendedOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        sessionStatus = sessionStatus?.let { runCatching { SessionStatus.valueOf(it) }.getOrNull() },
        activationId = activationId
    )
}
