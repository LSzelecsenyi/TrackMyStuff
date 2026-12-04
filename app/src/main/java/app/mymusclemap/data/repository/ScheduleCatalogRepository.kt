package app.mymusclemap.data.repository

import androidx.room.withTransaction
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.ScheduleCatalogAccess
import app.mymusclemap.domain.schedule.ScheduleDeleteResult
import app.mymusclemap.domain.schedule.ScheduleLifecycle
import app.mymusclemap.domain.schedule.ScheduleMutation
import app.mymusclemap.domain.schedule.ScheduleNaming
import app.mymusclemap.domain.schedule.ScheduleSummary
import app.mymusclemap.domain.schedule.scheduleCycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import java.time.LocalDate

interface ScheduleCatalogStore {
    fun observe(): Flow<List<ScheduleSummary>>

    suspend fun create(rawName: String): ScheduleMutation

    suspend fun rename(id: Long, rawName: String): ScheduleMutation

    suspend fun duplicate(id: Long): ScheduleMutation

    suspend fun delete(id: Long): ScheduleDeleteResult
}

/**
 * Saved schedule definitions for the account database already open on this process.
 * Activation periods, materialized workouts, and sessions are not copied or removed.
 */
class ScheduleCatalogRepository(
    private val database: WeightDatabase,
    private val clock: Clock,
    private val entitlements: FeatureEntitlements = OpenFeatureEntitlements
) : ScheduleCatalogStore {
    private val dao = database.schedulingDao()

    override fun observe(): Flow<List<ScheduleSummary>> {
        return combine(
            dao.observeVisibleSchedules(),
            dao.observeActivations(),
            dao.observeRevisions()
        ) { schedules, activations, revisions ->
            val today = LocalDate.now(clock)
            val factsBySchedule = activations.mapNotNull { it.toActivationFacts() }.groupBy { it.scheduleId }
            val cycleBySchedule = revisions
                .groupBy { it.scheduleId }
                .mapValues { (_, rows) ->
                    rows.maxWithOrNull(compareBy({ it.effectiveFrom }, { it.id }))
                }
            schedules.map { schedule ->
                val revision = cycleBySchedule[schedule.id]
                val phase = ScheduleLifecycle.phase(today, factsBySchedule[schedule.id].orEmpty())
                ScheduleSummary(
                    id = schedule.id,
                    name = schedule.name,
                    active = ScheduleLifecycle.blocksDelete(phase),
                    cycle = revision?.let { scheduleCycle(it.cycleMode, it.cycleLengthDays) },
                    phase = phase
                )
            }
        }
    }

    override suspend fun create(rawName: String): ScheduleMutation {
        if (!ScheduleCatalogAccess.canManage(entitlements)) {
            return ScheduleMutation.ReadOnly
        }
        val name = ScheduleNaming.displayName(rawName)
        val error = ScheduleNaming.validate(name)
        if (error != null) {
            return ScheduleMutation.Invalid(error)
        }
        val now = nowMillis()
        val id = dao.insertSchedule(
            WorkoutScheduleEntity(name = name, createdAt = now, updatedAt = now)
        )
        return ScheduleMutation.Saved(id)
    }

    override suspend fun rename(id: Long, rawName: String): ScheduleMutation {
        if (!ScheduleCatalogAccess.canManage(entitlements)) {
            return ScheduleMutation.ReadOnly
        }
        val name = ScheduleNaming.displayName(rawName)
        val error = ScheduleNaming.validate(name)
        if (error != null) {
            return ScheduleMutation.Invalid(error)
        }
        val updated = dao.renameSchedule(id, name, nowMillis())
        return if (updated == 0) ScheduleMutation.NotFound else ScheduleMutation.Saved(id)
    }

    override suspend fun duplicate(id: Long): ScheduleMutation {
        if (!ScheduleCatalogAccess.canManage(entitlements)) {
            return ScheduleMutation.ReadOnly
        }
        return database.withTransaction {
            val source = dao.getSchedule(id)
            if (source == null || source.deletedAt != null) {
                return@withTransaction ScheduleMutation.NotFound
            }
            val now = nowMillis()
            val copyId = dao.insertSchedule(
                WorkoutScheduleEntity(name = source.name, createdAt = now, updatedAt = now)
            )
            val slotIds = mutableMapOf<Long, Long>()
            dao.slotsForSchedule(source.id).forEach { slot ->
                val newId = dao.insertSlot(
                    WorkoutScheduleSlotEntity(scheduleId = copyId, createdAt = now)
                )
                slotIds[slot.id] = newId
            }
            dao.revisionsForSchedule(source.id).forEach { revision ->
                val newRevisionId = dao.insertRevision(
                    WorkoutScheduleRevisionEntity(
                        scheduleId = copyId,
                        effectiveFrom = revision.effectiveFrom,
                        cycleMode = revision.cycleMode,
                        cycleLengthDays = revision.cycleLengthDays
                    )
                )
                dao.placementsForRevision(revision.id).forEach { placement ->
                    val newSlotId = slotIds[placement.slotId] ?: return@forEach
                    dao.insertPlacement(
                        WorkoutSchedulePlacementEntity(
                            revisionId = newRevisionId,
                            slotId = newSlotId,
                            dayIndex = placement.dayIndex,
                            position = placement.position,
                            templateId = placement.templateId,
                            templateName = placement.templateName
                        )
                    )
                }
            }
            ScheduleMutation.Saved(copyId)
        }
    }

    override suspend fun delete(id: Long): ScheduleDeleteResult {
        if (!ScheduleCatalogAccess.canManage(entitlements)) {
            return ScheduleDeleteResult.ReadOnly
        }
        return database.withTransaction {
            val source = dao.getSchedule(id)
            if (source == null || source.deletedAt != null) {
                return@withTransaction ScheduleDeleteResult.NotFound
            }
            releaseNaturallyEndedActivations(dao, LocalDate.now(clock), nowMillis())
            if (dao.openActivationCount(id) > 0) {
                return@withTransaction ScheduleDeleteResult.Active
            }
            val now = nowMillis()
            val updated = dao.softDeleteSchedule(id, now, now)
            if (updated == 0) ScheduleDeleteResult.NotFound else ScheduleDeleteResult.Deleted
        }
    }

    private fun nowMillis(): Long = clock.instant().toEpochMilli()
}
