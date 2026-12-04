package app.mymusclemap.data.repository

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.OccurrenceEditResult
import app.mymusclemap.domain.schedule.RecurrenceActivation
import app.mymusclemap.domain.schedule.RecurrenceEngine
import app.mymusclemap.domain.schedule.RecurrenceOccurrence
import app.mymusclemap.domain.schedule.RecurringOccurrenceTarget
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.SessionStatus
import java.time.Clock
import java.time.LocalDate

/**
 * Date-specific writes for one recurring occurrence or one manual workout.
 * The schedule definition, its slots and its revisions are not changed.
 */
interface ScheduleOccurrenceEdits {
    suspend fun moveRecurring(target: RecurringOccurrenceTarget, scheduledDate: LocalDate): OccurrenceEditResult

    suspend fun replaceRecurring(target: RecurringOccurrenceTarget, templateId: Long): OccurrenceEditResult

    suspend fun skipRecurring(target: RecurringOccurrenceTarget): OccurrenceEditResult

    suspend fun restoreRecurring(target: RecurringOccurrenceTarget): OccurrenceEditResult

    suspend fun scheduleManual(templateId: Long, date: LocalDate): OccurrenceEditResult

    suspend fun rescheduleManual(id: Long, date: LocalDate): OccurrenceEditResult

    suspend fun replaceManual(id: Long, templateId: Long): OccurrenceEditResult

    suspend fun cancelManual(id: Long): OccurrenceEditResult

    suspend fun prepareRecurringStart(target: RecurringOccurrenceTarget): OccurrenceEditResult

    suspend fun prepareManualStart(id: Long): OccurrenceEditResult
}

class ScheduleOccurrenceRepository(
    private val database: WeightDatabase,
    private val clock: Clock,
    private val dates: DateProvider,
    private val entitlements: FeatureEntitlements = OpenFeatureEntitlements
) : ScheduleOccurrenceEdits {
    private val workouts = database.scheduledWorkoutDao()
    private val sessions = database.workoutSessionDao()
    private val templates = database.workoutTemplateDao()
    private val scheduling = database.schedulingDao()

    override suspend fun moveRecurring(
        target: RecurringOccurrenceTarget,
        scheduledDate: LocalDate
    ): OccurrenceEditResult {
        return editRecurring(target) { existing, virtual ->
            val activation = scheduling.getActivations().firstOrNull { it.id == target.activationId }
                ?: return@editRecurring OccurrenceEditResult.NotFound
            if (!contains(activation, scheduledDate)) {
                return@editRecurring OccurrenceEditResult.OutsideActivation
            }
            if (existing == null) {
                val occurrence = virtual ?: return@editRecurring OccurrenceEditResult.NotFound
                if (scheduledDate == occurrence.nominalDate) {
                    return@editRecurring OccurrenceEditResult.Unchanged
                }
                val current = insertVirtual(occurrence)
                workouts.update(current.copy(scheduledDate = scheduledDate.toString()))
                return@editRecurring OccurrenceEditResult.Saved(current.id)
            }
            if (existing.scheduledDate == scheduledDate.toString()) {
                return@editRecurring OccurrenceEditResult.Unchanged
            }
            workouts.update(existing.copy(scheduledDate = scheduledDate.toString()))
            OccurrenceEditResult.Saved(existing.id)
        }
    }

    override suspend fun replaceRecurring(
        target: RecurringOccurrenceTarget,
        templateId: Long
    ): OccurrenceEditResult {
        val template = templates.getById(templateId) ?: return guard(OccurrenceEditResult.TemplateNotFound)
        if (template.archived) {
            return guard(OccurrenceEditResult.TemplateArchived)
        }
        return editRecurring(target) { existing, virtual ->
            if (existing == null && virtual?.templateId == template.id) {
                return@editRecurring OccurrenceEditResult.Unchanged
            }
            val current = existing ?: virtual?.let { insertVirtual(it) }
                ?: return@editRecurring OccurrenceEditResult.NotFound
            if (current.templateId == template.id && current.templateName == template.name) {
                return@editRecurring OccurrenceEditResult.Unchanged
            }
            workouts.update(current.copy(templateId = template.id, templateName = template.name))
            OccurrenceEditResult.Saved(current.id)
        }
    }

    override suspend fun skipRecurring(target: RecurringOccurrenceTarget): OccurrenceEditResult {
        return editRecurring(target) { existing, virtual ->
            val current = existing ?: virtual?.let { insertVirtual(it) }
                ?: return@editRecurring OccurrenceEditResult.NotFound
            if (current.cancelledAt != null) {
                return@editRecurring OccurrenceEditResult.Unchanged
            }
            workouts.update(current.copy(cancelledAt = clock.millis()))
            OccurrenceEditResult.Saved(current.id)
        }
    }

    override suspend fun restoreRecurring(target: RecurringOccurrenceTarget): OccurrenceEditResult {
        if (!canWrite()) {
            return OccurrenceEditResult.ReadOnly
        }
        return write {
            val activation = scheduling.getActivations().firstOrNull { it.id == target.activationId }
                ?: return@write OccurrenceEditResult.NotFound
            if (closed(activation, dates.today())) {
                return@write OccurrenceEditResult.ClosedActivation
            }
            val existing = workouts.findRecurring(
                target.activationId,
                target.slotId,
                target.nominalDate.toString()
            ) ?: return@write OccurrenceEditResult.NotFound
            if (existing.entitlementSuspendedOn != null) {
                return@write OccurrenceEditResult.Suspended
            }
            if (existing.cancelledAt == null) {
                return@write OccurrenceEditResult.Unchanged
            }
            if (linkedSession(existing.id)) {
                return@write OccurrenceEditResult.LinkedToSession
            }
            if (!acceptedPersisted(activation, existing, target)) {
                return@write OccurrenceEditResult.NotFound
            }
            workouts.update(existing.copy(cancelledAt = null))
            OccurrenceEditResult.Saved(existing.id)
        }
    }

    override suspend fun scheduleManual(templateId: Long, date: LocalDate): OccurrenceEditResult {
        val template = templates.getById(templateId) ?: return guard(OccurrenceEditResult.TemplateNotFound)
        if (template.archived) {
            return guard(OccurrenceEditResult.TemplateArchived)
        }
        if (!canWrite()) {
            return OccurrenceEditResult.ReadOnly
        }
        return write {
            if (workouts.findActiveByDateAndTemplate(date.toString(), template.id) != null) {
                return@write OccurrenceEditResult.Duplicate
            }
            val id = workouts.insert(
                ScheduledWorkoutEntity(
                    scheduledDate = date.toString(),
                    originalScheduledDate = date.toString(),
                    templateId = template.id,
                    templateName = template.name,
                    createdAt = clock.millis()
                )
            )
            OccurrenceEditResult.Saved(id)
        }
    }

    override suspend fun rescheduleManual(id: Long, date: LocalDate): OccurrenceEditResult {
        if (!canWrite()) {
            return OccurrenceEditResult.ReadOnly
        }
        return write {
            val existing = manualRow(id) ?: return@write OccurrenceEditResult.NotFound
            val blocked = blockedManual(existing) ?: run {
                if (existing.scheduledDate == date.toString()) {
                    OccurrenceEditResult.Unchanged
                } else {
                    val templateId = existing.templateId ?: return@write OccurrenceEditResult.NotFound
                    val occupied = workouts.findActiveByDateAndTemplate(date.toString(), templateId)
                    if (occupied != null && occupied.id != existing.id) {
                        OccurrenceEditResult.Duplicate
                    } else {
                        workouts.update(existing.copy(scheduledDate = date.toString()))
                        OccurrenceEditResult.Saved(existing.id)
                    }
                }
            }
            blocked
        }
    }

    override suspend fun replaceManual(id: Long, templateId: Long): OccurrenceEditResult {
        val template = templates.getById(templateId) ?: return guard(OccurrenceEditResult.TemplateNotFound)
        if (template.archived) {
            return guard(OccurrenceEditResult.TemplateArchived)
        }
        if (!canWrite()) {
            return OccurrenceEditResult.ReadOnly
        }
        return write {
            val existing = manualRow(id) ?: return@write OccurrenceEditResult.NotFound
            blockedManual(existing) ?: run {
                if (existing.templateId == template.id) {
                    OccurrenceEditResult.Unchanged
                } else {
                    val occupied = workouts.findActiveByDateAndTemplate(existing.scheduledDate, template.id)
                    if (occupied != null && occupied.id != existing.id) {
                        OccurrenceEditResult.Duplicate
                    } else {
                        workouts.update(existing.copy(templateId = template.id, templateName = template.name))
                        OccurrenceEditResult.Saved(existing.id)
                    }
                }
            }
        }
    }

    override suspend fun prepareRecurringStart(target: RecurringOccurrenceTarget): OccurrenceEditResult {
        if (!canWrite()) {
            return OccurrenceEditResult.ReadOnly
        }
        return write {
            val activation = scheduling.getActivations().firstOrNull { it.id == target.activationId }
                ?: return@write OccurrenceEditResult.NotFound
            if (closed(activation, dates.today())) {
                return@write OccurrenceEditResult.ClosedActivation
            }
            val existing = workouts.findRecurring(
                target.activationId,
                target.slotId,
                target.nominalDate.toString()
            )
            if (existing != null && !acceptedPersisted(activation, existing, target)) {
                return@write OccurrenceEditResult.NotFound
            }
            if (existing?.entitlementSuspendedOn != null) {
                return@write OccurrenceEditResult.Suspended
            }
            if (existing != null && linkedSession(existing.id)) {
                return@write OccurrenceEditResult.LinkedToSession
            }
            if (existing?.cancelledAt != null) {
                return@write OccurrenceEditResult.NotFound
            }
            if (existing != null) {
                if (existing.scheduledDate != dates.today().toString()) {
                    return@write OccurrenceEditResult.NotFound
                }
                return@write OccurrenceEditResult.Saved(existing.id)
            }
            val virtual = resolveVirtual(activation, target) ?: return@write OccurrenceEditResult.NotFound
            if (virtual.nominalDate.toString() != dates.today().toString()) {
                return@write OccurrenceEditResult.NotFound
            }
            OccurrenceEditResult.Saved(insertVirtual(virtual).id)
        }
    }

    override suspend fun prepareManualStart(id: Long): OccurrenceEditResult {
        if (!canWrite()) {
            return OccurrenceEditResult.ReadOnly
        }
        val existing = manualRow(id) ?: return OccurrenceEditResult.NotFound
        if (existing.entitlementSuspendedOn != null) {
            return OccurrenceEditResult.Suspended
        }
        if (existing.cancelledAt != null || existing.templateId == null) {
            return OccurrenceEditResult.NotFound
        }
        if (linkedSession(existing.id)) {
            return OccurrenceEditResult.LinkedToSession
        }
        if (existing.scheduledDate != dates.today().toString()) {
            return OccurrenceEditResult.NotFound
        }
        return OccurrenceEditResult.Saved(existing.id)
    }

    override suspend fun cancelManual(id: Long): OccurrenceEditResult {
        if (!canWrite()) {
            return OccurrenceEditResult.ReadOnly
        }
        return write {
            val existing = manualRow(id) ?: return@write OccurrenceEditResult.NotFound
            if (existing.entitlementSuspendedOn != null) {
                return@write OccurrenceEditResult.Suspended
            }
            if (linkedSession(existing.id)) {
                return@write OccurrenceEditResult.LinkedToSession
            }
            if (existing.cancelledAt != null) {
                return@write OccurrenceEditResult.Unchanged
            }
            workouts.update(existing.copy(cancelledAt = clock.millis()))
            OccurrenceEditResult.Saved(existing.id)
        }
    }

    private suspend fun editRecurring(
        target: RecurringOccurrenceTarget,
        edit: suspend (ScheduledWorkoutEntity?, RecurrenceOccurrence?) -> OccurrenceEditResult
    ): OccurrenceEditResult {
        if (!canWrite()) {
            return OccurrenceEditResult.ReadOnly
        }
        return write {
            val activation = scheduling.getActivations().firstOrNull { it.id == target.activationId }
                ?: return@write OccurrenceEditResult.NotFound
            if (closed(activation, dates.today())) {
                return@write OccurrenceEditResult.ClosedActivation
            }
            val existing = workouts.findRecurring(
                target.activationId,
                target.slotId,
                target.nominalDate.toString()
            )
            if (existing != null && !acceptedPersisted(activation, existing, target)) {
                return@write OccurrenceEditResult.NotFound
            }
            if (existing?.entitlementSuspendedOn != null) {
                return@write OccurrenceEditResult.Suspended
            }
            if (existing != null && linkedSession(existing.id)) {
                return@write OccurrenceEditResult.LinkedToSession
            }
            val virtual = resolveVirtual(activation, target)
            if (existing == null && virtual == null) {
                return@write OccurrenceEditResult.NotFound
            }
            edit(existing, virtual)
        }
    }

    /**
     * A stored recurring row keeps the identity it was created with.
     * A later revision does not have to emit that nominal date again.
     */
    private suspend fun acceptedPersisted(
        activation: WorkoutScheduleActivationEntity,
        row: ScheduledWorkoutEntity,
        target: RecurringOccurrenceTarget
    ): Boolean {
        if (row.activationId != target.activationId || row.slotId != target.slotId) {
            return false
        }
        val nominal = row.nominalDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
        if (nominal != target.nominalDate || !contains(activation, nominal)) {
            return false
        }
        val slot = scheduling.slotsForSchedule(activation.scheduleId).firstOrNull { it.id == row.slotId }
        return slot?.scheduleId == activation.scheduleId
    }

    private suspend fun resolveVirtual(
        activation: WorkoutScheduleActivationEntity,
        target: RecurringOccurrenceTarget
    ): RecurrenceOccurrence? {
        val recurrence = activation.toRecurrence() ?: return null
        val revisions = scheduling.revisionsForSchedule(activation.scheduleId).mapNotNull { revision ->
            val effective = runCatching { LocalDate.parse(revision.effectiveFrom) }.getOrNull() ?: return@mapNotNull null
            app.mymusclemap.domain.schedule.RecurrenceRevision(
                id = revision.id,
                scheduleId = revision.scheduleId,
                effectiveFrom = effective,
                placements = scheduling.placementsForRevision(revision.id).map { placement ->
                    app.mymusclemap.domain.schedule.RecurrencePlacement(
                        slotId = placement.slotId,
                        dayIndex = placement.dayIndex,
                        position = placement.position,
                        templateId = placement.templateId,
                        templateName = placement.templateName
                    )
                }
            )
        }
        return RecurrenceEngine.occurrences(
            start = target.nominalDate,
            endInclusive = target.nominalDate,
            activations = listOf(recurrence),
            revisions = revisions
        ).firstOrNull { it.slotId == target.slotId && it.nominalDate == target.nominalDate }
    }

    private suspend fun insertVirtual(virtual: RecurrenceOccurrence): ScheduledWorkoutEntity {
        val id = workouts.insert(
            ScheduledWorkoutEntity(
                scheduledDate = virtual.nominalDate.toString(),
                originalScheduledDate = virtual.nominalDate.toString(),
                templateId = virtual.templateId,
                templateName = virtual.templateName,
                createdAt = clock.millis(),
                activationId = virtual.activationId,
                slotId = virtual.slotId,
                periodIndex = virtual.periodIndex,
                nominalDate = virtual.nominalDate.toString()
            )
        )
        return workouts.getEntity(id)!!
    }

    private suspend fun manualRow(id: Long): ScheduledWorkoutEntity? {
        val row = workouts.getEntity(id) ?: return null
        if (row.activationId != null || row.slotId != null || row.nominalDate != null || row.periodIndex != null) {
            return null
        }
        return row
    }

    private suspend fun blockedManual(row: ScheduledWorkoutEntity): OccurrenceEditResult? {
        if (row.entitlementSuspendedOn != null) {
            return OccurrenceEditResult.Suspended
        }
        if (row.cancelledAt != null) {
            return OccurrenceEditResult.NotFound
        }
        if (linkedSession(row.id)) {
            return OccurrenceEditResult.LinkedToSession
        }
        return null
    }

    private suspend fun linkedSession(scheduledWorkoutId: Long): Boolean {
        val sessionId = sessions.getSessionIdByScheduledWorkoutId(scheduledWorkoutId) ?: return false
        val status = sessions.getById(sessionId)?.status ?: return false
        return status == SessionStatus.COMPLETED.name || status == SessionStatus.IN_PROGRESS.name
    }

    private fun canWrite(): Boolean = entitlements.hasAccess(AppFeature.AdvancedPlanning)

    private fun guard(result: OccurrenceEditResult): OccurrenceEditResult {
        return if (canWrite()) result else OccurrenceEditResult.ReadOnly
    }

    private suspend fun write(block: suspend () -> OccurrenceEditResult): OccurrenceEditResult {
        return try {
            database.withTransaction { block() }
        } catch (error: SQLiteException) {
            if (!uniqueConflict(error)) {
                throw error
            }
            database.withTransaction { block() }
        }
    }

    private fun closed(activation: WorkoutScheduleActivationEntity, today: LocalDate): Boolean {
        if (activation.stoppedOn != null) {
            return true
        }
        val planned = activation.plannedEndsOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return planned != null && planned.isBefore(today)
    }

    private fun contains(activation: WorkoutScheduleActivationEntity, date: LocalDate): Boolean {
        val start = runCatching { LocalDate.parse(activation.startsOn) }.getOrNull() ?: return false
        if (date.isBefore(start)) {
            return false
        }
        val planned = activation.plannedEndsOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (planned != null && date.isAfter(planned)) {
            return false
        }
        val stopped = activation.stoppedOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return stopped == null || date.isBefore(stopped)
    }

    private fun uniqueConflict(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current.message.orEmpty().contains("UNIQUE", ignoreCase = true)) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun WorkoutScheduleActivationEntity.toRecurrence(): RecurrenceActivation? {
        val mode = ScheduleCycleMode.entries.firstOrNull { it.name == cycleMode } ?: return null
        return RecurrenceActivation(
            id = id,
            scheduleId = scheduleId,
            startsOn = LocalDate.parse(startsOn),
            plannedEndsOn = plannedEndsOn?.let(LocalDate::parse),
            stoppedOn = stoppedOn?.let(LocalDate::parse),
            cycleMode = mode,
            cycleLengthDays = cycleLengthDays
        )
    }
}

internal object IdleScheduleOccurrenceEdits : ScheduleOccurrenceEdits {
    override suspend fun moveRecurring(target: RecurringOccurrenceTarget, scheduledDate: LocalDate) =
        OccurrenceEditResult.ReadOnly

    override suspend fun replaceRecurring(target: RecurringOccurrenceTarget, templateId: Long) =
        OccurrenceEditResult.ReadOnly

    override suspend fun skipRecurring(target: RecurringOccurrenceTarget) = OccurrenceEditResult.ReadOnly

    override suspend fun restoreRecurring(target: RecurringOccurrenceTarget) = OccurrenceEditResult.ReadOnly

    override suspend fun scheduleManual(templateId: Long, date: LocalDate) = OccurrenceEditResult.ReadOnly

    override suspend fun rescheduleManual(id: Long, date: LocalDate) = OccurrenceEditResult.ReadOnly

    override suspend fun replaceManual(id: Long, templateId: Long) = OccurrenceEditResult.ReadOnly

    override suspend fun cancelManual(id: Long) = OccurrenceEditResult.ReadOnly

    override suspend fun prepareRecurringStart(target: RecurringOccurrenceTarget) = OccurrenceEditResult.ReadOnly

    override suspend fun prepareManualStart(id: Long) = OccurrenceEditResult.ReadOnly
}
