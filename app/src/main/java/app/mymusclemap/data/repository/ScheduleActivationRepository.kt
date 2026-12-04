package app.mymusclemap.data.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import app.mymusclemap.data.local.SchedulingDao
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.ActivationFacts
import app.mymusclemap.domain.schedule.ScheduleLifecycle
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduleStopReason
import java.time.Clock
import java.time.LocalDate

data class ActivationReview(
    val name: String,
    val mode: ScheduleCycleMode,
    val lengthDays: Int
)

sealed interface ActivationPreview {
    data class Ready(val review: ActivationReview) : ActivationPreview
    data object NotFound : ActivationPreview
    data object NoRevision : ActivationPreview
    data object NoPlacements : ActivationPreview
}

sealed interface ActivationResult {
    data class Activated(val id: Long) : ActivationResult
    data object ReadOnly : ActivationResult
    data object NotFound : ActivationResult
    data object NoRevision : ActivationResult
    data object NoPlacements : ActivationResult
    data object InvalidDates : ActivationResult
    data object Overlaps : ActivationResult
}

sealed interface DeactivationResult {
    data object Deactivated : DeactivationResult
    data object NotFound : DeactivationResult
}

interface ScheduleActivationStore {
    suspend fun preview(scheduleId: Long, startsOn: LocalDate): ActivationPreview

    suspend fun activate(
        scheduleId: Long,
        startsOn: LocalDate,
        plannedEndsOn: LocalDate?
    ): ActivationResult

    suspend fun deactivate(scheduleId: Long): DeactivationResult

    suspend fun releaseExpired()
}

/**
 * Opens and closes activation periods in the account database already open
 * on this process. Recurrence dates are not calculated here. The stored
 * [startsOn] is the anchor [app.mymusclemap.domain.schedule.RecurrenceEngine] already uses.
 * Materialized workouts keep their activation, slot and nominal date.
 */
class ScheduleActivationRepository(
    private val database: WeightDatabase,
    private val clock: Clock,
    private val dates: DateProvider,
    private val entitlements: FeatureEntitlements = OpenFeatureEntitlements
) : ScheduleActivationStore {
    private val dao = database.schedulingDao()

    override suspend fun preview(scheduleId: Long, startsOn: LocalDate): ActivationPreview {
        val schedule = dao.getSchedule(scheduleId)
        if (schedule == null || schedule.deletedAt != null) {
            return ActivationPreview.NotFound
        }
        val revision = applicableRevision(dao.revisionsForSchedule(scheduleId), startsOn)
            ?: return ActivationPreview.NoRevision
        if (dao.placementsForRevision(revision.id).isEmpty()) {
            return ActivationPreview.NoPlacements
        }
        val mode = ScheduleCycleMode.entries.firstOrNull { it.name == revision.cycleMode }
            ?: return ActivationPreview.NoRevision
        return ActivationPreview.Ready(
            ActivationReview(schedule.name, mode, revision.cycleLengthDays)
        )
    }

    override suspend fun activate(
        scheduleId: Long,
        startsOn: LocalDate,
        plannedEndsOn: LocalDate?
    ): ActivationResult {
        if (!entitlements.hasAccess(AppFeature.AdvancedPlanning)) {
            return ActivationResult.ReadOnly
        }
        if (plannedEndsOn != null && plannedEndsOn.isBefore(startsOn)) {
            return ActivationResult.InvalidDates
        }
        return try {
            database.withTransaction {
                writeActivation(scheduleId, startsOn, plannedEndsOn)
            }
        } catch (error: SQLiteException) {
            if (uniqueConflict(error)) ActivationResult.Overlaps else throw error
        }
    }

    override suspend fun deactivate(scheduleId: Long): DeactivationResult {
        return database.withTransaction {
            val schedule = dao.getSchedule(scheduleId)
            if (schedule == null || schedule.deletedAt != null) {
                return@withTransaction DeactivationResult.NotFound
            }
            val today = dates.today()
            releaseNaturallyEndedActivations(dao, today, clock.instant().toEpochMilli())
            val open = dao.activationsForSchedule(scheduleId).firstOrNull { it.stoppedOn == null }
            if (open == null) {
                return@withTransaction DeactivationResult.Deactivated
            }
            val startsOn = LocalDate.parse(open.startsOn)
            val stoppedOn = ScheduleLifecycle.userStop(today, startsOn)
            dao.closeOpenActivation(open.id, stoppedOn.toString(), ScheduleStopReason.USER.name)
            dao.cancelOutstandingFrom(open.id, stoppedOn.toString(), clock.instant().toEpochMilli())
            DeactivationResult.Deactivated
        }
    }

    override suspend fun releaseExpired() {
        database.withTransaction {
            releaseNaturallyEndedActivations(dao, dates.today(), clock.instant().toEpochMilli())
        }
    }

    private suspend fun writeActivation(
        scheduleId: Long,
        startsOn: LocalDate,
        plannedEndsOn: LocalDate?
    ): ActivationResult {
        val schedule = dao.getSchedule(scheduleId)
        if (schedule == null || schedule.deletedAt != null) {
            return ActivationResult.NotFound
        }
        releaseNaturallyEndedActivations(dao, dates.today(), clock.instant().toEpochMilli())
        val revision = applicableRevision(dao.revisionsForSchedule(scheduleId), startsOn)
            ?: return ActivationResult.NoRevision
        val mode = ScheduleCycleMode.entries.firstOrNull { it.name == revision.cycleMode }
            ?: return ActivationResult.NoRevision
        if (!mode.acceptsLength(revision.cycleLengthDays)) {
            return ActivationResult.NoRevision
        }
        if (dao.placementsForRevision(revision.id).isEmpty()) {
            return ActivationResult.NoPlacements
        }
        val existing = dao.activationsForSchedule(scheduleId).mapNotNull { it.toActivationFacts() }
        if (ScheduleLifecycle.blockedByExisting(startsOn, plannedEndsOn, existing)) {
            return ActivationResult.Overlaps
        }
        val now = clock.instant().toEpochMilli()
        val id = dao.insertActivation(
            WorkoutScheduleActivationEntity(
                scheduleId = scheduleId,
                startsOn = startsOn.toString(),
                plannedEndsOn = plannedEndsOn?.toString(),
                stoppedOn = null,
                stopReason = null,
                cycleMode = mode.name,
                cycleLengthDays = revision.cycleLengthDays,
                createdAt = now,
                openScheduleId = scheduleId
            )
        )
        return ActivationResult.Activated(id)
    }
}

internal suspend fun releaseNaturallyEndedActivations(
    dao: SchedulingDao,
    today: LocalDate,
    cancelledAt: Long
) {
    val completions = ScheduleLifecycle.naturalCompletions(
        today,
        dao.getActivations().mapNotNull { it.toActivationFacts() }
    )
    completions.forEach { completion ->
        dao.closeOpenActivation(
            completion.id,
            completion.stoppedOn.toString(),
            ScheduleStopReason.COMPLETED.name
        )
        dao.cancelOutstandingFrom(completion.id, completion.stoppedOn.toString(), cancelledAt)
    }
}

internal fun WorkoutScheduleActivationEntity.toActivationFacts(): ActivationFacts? {
    val starts = runCatching { LocalDate.parse(startsOn) }.getOrNull() ?: return null
    return ActivationFacts(
        id = id,
        scheduleId = scheduleId,
        startsOn = starts,
        plannedEndsOn = plannedEndsOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        stoppedOn = stoppedOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        stopReason = stopReason?.let { reason ->
            ScheduleStopReason.entries.firstOrNull { it.name == reason }
        }
    )
}

private fun applicableRevision(
    revisions: List<WorkoutScheduleRevisionEntity>,
    startsOn: LocalDate
): WorkoutScheduleRevisionEntity? {
    return revisions
        .mapNotNull { row ->
            val effective = runCatching { LocalDate.parse(row.effectiveFrom) }.getOrNull()
                ?: return@mapNotNull null
            row to effective
        }
        .filter { !it.second.isAfter(startsOn) }
        .maxWithOrNull(compareBy<Pair<WorkoutScheduleRevisionEntity, LocalDate>> { it.second }.thenBy { it.first.id })
        ?.first
}

private fun uniqueConflict(error: Throwable): Boolean {
    var current: Throwable? = error
    while (current != null) {
        if (current is SQLiteConstraintException) {
            return true
        }
        val message = current.message.orEmpty()
        if (message.contains("UNIQUE", ignoreCase = true)) {
            return true
        }
        current = current.cause
    }
    return false
}
