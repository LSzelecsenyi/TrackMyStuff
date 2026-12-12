package app.mymusclemap.data.repository

import androidx.room.withTransaction
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.schedule.ScheduleCatalogAccess
import app.mymusclemap.domain.schedule.CycleDrafts
import app.mymusclemap.domain.schedule.CycleSavePlan
import app.mymusclemap.domain.schedule.CycleSlot
import app.mymusclemap.domain.schedule.OpenCycleGeometry
import app.mymusclemap.domain.schedule.ScheduleNameError
import app.mymusclemap.domain.schedule.ScheduleNaming
import app.mymusclemap.domain.schedule.StoredCycleRevision
import app.mymusclemap.domain.schedule.scheduleCycle
import app.mymusclemap.domain.workout.ScheduleCycleMode
import java.time.Clock
import java.time.LocalDate

data class CycleTemplateOption(
    val id: Long,
    val name: String
)

data class CycleEditorDocument(
    val scheduleId: Long,
    val name: String,
    val active: Boolean,
    val activationCount: Int,
    val openGeometry: OpenCycleGeometry?,
    val draft: CycleDraft,
    val templates: List<CycleTemplateOption>
)

sealed interface CycleEditorLoad {
    data class Ready(val document: CycleEditorDocument) : CycleEditorLoad
    data object NotFound : CycleEditorLoad
}

sealed interface CycleEditorSave {
    data object Saved : CycleEditorSave
    data object NotFound : CycleEditorSave
    data object GeometryBlocked : CycleEditorSave
    data object InvalidCycle : CycleEditorSave
    data object ReadOnly : CycleEditorSave
    data class InvalidName(val error: ScheduleNameError) : CycleEditorSave
}

interface ScheduleCycleStore {
    suspend fun load(scheduleId: Long): CycleEditorLoad

    suspend fun save(scheduleId: Long, rawName: String, draft: CycleDraft): CycleEditorSave
}

/**
 * Reads and writes one schedule's cycle draft in the account database already open
 * on this process. Slot rows are never deleted. A pending revision for the same
 * effective date is replaced in place so its id stays valid for anything that
 * already points at it. Materialized workouts are not rewritten.
 */
class ScheduleCycleRepository(
    private val database: WeightDatabase,
    private val clock: Clock,
    private val dates: DateProvider,
    private val entitlements: FeatureEntitlements = OpenFeatureEntitlements
) : ScheduleCycleStore {
    private val dao = database.schedulingDao()

    override suspend fun load(scheduleId: Long): CycleEditorLoad {
        val schedule = dao.getSchedule(scheduleId)
        if (schedule == null || schedule.deletedAt != null) {
            return CycleEditorLoad.NotFound
        }
        val today = dates.today()
        val activations = dao.activationsForSchedule(scheduleId)
        val revisions = dao.revisionsForSchedule(scheduleId).mapNotNull { row ->
            val cycle = scheduleCycle(row.cycleMode, row.cycleLengthDays) ?: return@mapNotNull null
            StoredCycleRevision(row.id, LocalDate.parse(row.effectiveFrom), cycle.mode, cycle.lengthDays)
        }
        val open = activations.firstOrNull { it.stoppedOn == null }
        val openGeometry = open?.let { row ->
            val cycle = scheduleCycle(row.cycleMode, row.cycleLengthDays) ?: return CycleEditorLoad.NotFound
            OpenCycleGeometry(cycle.mode, cycle.lengthDays)
        }
        val source = CycleDrafts.sourceRevision(today, activations.size, revisions)
        val sourceRow = source?.let { chosen ->
            dao.revisionsForSchedule(scheduleId).firstOrNull { it.id == chosen.id }
        }
        val placements = sourceRow?.let { dao.placementsForRevision(it.id) }.orEmpty()
        val templates = database.workoutTemplateDao().activeTemplates()
        val knownTemplates = templates.associateBy { it.id }
        val draftGeometry = openGeometry
            ?: source?.let { OpenCycleGeometry(it.mode, it.lengthDays) }
            ?: OpenCycleGeometry(ScheduleCycleMode.WEEKLY, ScheduleCycleMode.WEEKLY_LENGTH_DAYS)
        val slots = placements.mapNotNull { placement ->
            if (placement.dayIndex !in 0 until draftGeometry.lengthDays) {
                return@mapNotNull null
            }
            val template = placement.templateId?.let { knownTemplates[it] }
            val missing = placement.templateId == null || template == null
            CycleSlot(
                slotId = placement.slotId,
                key = placement.slotId,
                dayIndex = placement.dayIndex,
                position = placement.position,
                templateId = template?.id ?: placement.templateId,
                templateName = template?.name ?: placement.templateName,
                templateMissing = missing
            )
        }
        return CycleEditorLoad.Ready(
            CycleEditorDocument(
                scheduleId = schedule.id,
                name = schedule.name,
                active = open != null,
                activationCount = activations.size,
                openGeometry = openGeometry,
                draft = CycleDraft(draftGeometry.mode, draftGeometry.lengthDays, slots),
                templates = templates.map { CycleTemplateOption(it.id, it.name) }
            )
        )
    }

    override suspend fun save(scheduleId: Long, rawName: String, draft: CycleDraft): CycleEditorSave {
        if (!ScheduleCatalogAccess.canManage(entitlements)) {
            return CycleEditorSave.ReadOnly
        }
        val name = ScheduleNaming.displayName(rawName)
        val nameError = ScheduleNaming.validate(name)
        if (nameError != null) {
            return CycleEditorSave.InvalidName(nameError)
        }
        return database.withTransaction {
            val schedule = dao.getSchedule(scheduleId)
            if (schedule == null || schedule.deletedAt != null) {
                return@withTransaction CycleEditorSave.NotFound
            }
            val today = dates.today()
            val activations = dao.activationsForSchedule(scheduleId)
            val revisions = dao.revisionsForSchedule(scheduleId).mapNotNull { row ->
                val cycle = scheduleCycle(row.cycleMode, row.cycleLengthDays) ?: return@mapNotNull null
                StoredCycleRevision(row.id, LocalDate.parse(row.effectiveFrom), cycle.mode, cycle.lengthDays)
            }
            val open = activations.firstOrNull { it.stoppedOn == null }
            val openGeometry = open?.let { row ->
                scheduleCycle(row.cycleMode, row.cycleLengthDays)?.let { OpenCycleGeometry(it.mode, it.lengthDays) }
            }
            when (
                val plan = CycleDrafts.planSave(
                    today = today,
                    openActivation = openGeometry,
                    activationCount = activations.size,
                    revisions = revisions,
                    draft = draft
                )
            ) {
                CycleSavePlan.GeometryBlocked -> CycleEditorSave.GeometryBlocked
                CycleSavePlan.InvalidCycle -> CycleEditorSave.InvalidCycle
                is CycleSavePlan.Write -> {
                    val now = clock.instant().toEpochMilli()
                    if (schedule.name != name) {
                        dao.renameSchedule(scheduleId, name, now)
                    } else {
                        dao.touchSchedule(scheduleId, now)
                    }
                    val revisionId = if (plan.revisionId == null) {
                        dao.insertRevision(
                            WorkoutScheduleRevisionEntity(
                                scheduleId = scheduleId,
                                effectiveFrom = checkNotNull(plan.effectiveFrom).toString(),
                                cycleMode = plan.mode.name,
                                cycleLengthDays = plan.lengthDays
                            )
                        )
                    } else {
                        if (plan.effectiveFrom != null) {
                            dao.retargetRevision(
                                plan.revisionId,
                                plan.effectiveFrom.toString(),
                                plan.mode.name,
                                plan.lengthDays
                            )
                        } else {
                            dao.updateRevision(plan.revisionId, plan.mode.name, plan.lengthDays)
                        }
                        dao.deletePlacementsForRevision(plan.revisionId)
                        plan.revisionId
                    }
                    val ownedSlots = dao.slotsForSchedule(scheduleId).map { it.id }.toSet()
                    plan.slots.forEach { slot ->
                        val slotId = resolveSlot(scheduleId, slot, ownedSlots, now)
                        val templateId = slot.templateId?.takeIf { database.workoutTemplateDao().getById(it) != null }
                        dao.insertPlacement(
                            WorkoutSchedulePlacementEntity(
                                revisionId = revisionId,
                                slotId = slotId,
                                dayIndex = slot.dayIndex,
                                position = slot.position,
                                templateId = templateId,
                                templateName = slot.templateName
                            )
                        )
                    }
                    if (plan.discardLater) {
                        dao.deletePlacementsForLaterRevisions(scheduleId, today.toString(), revisionId)
                        dao.deleteLaterRevisions(scheduleId, today.toString(), revisionId)
                    }
                    CycleEditorSave.Saved
                }
            }
        }
    }

    private suspend fun resolveSlot(
        scheduleId: Long,
        slot: CycleSlot,
        ownedSlots: Set<Long>,
        now: Long
    ): Long {
        val existing = slot.slotId
        if (existing != null && existing in ownedSlots) {
            return existing
        }
        return dao.insertSlot(WorkoutScheduleSlotEntity(scheduleId = scheduleId, createdAt = now))
    }
}
