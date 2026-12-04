package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.domain.workout.statusFromSession
import java.time.LocalDate

/**
 * Combines [RecurrenceEngine] output with stored scheduled workouts.
 * It does not write rows and it does not read entitlement state itself.
 *
 * A stored recurring row replaces the virtual occurrence with the same
 * [OccurrenceIdentity]. Rows are not merged because they share a date or a template.
 * The calendar date is [StoredScheduledWorkout.scheduledDate], so a Wednesday
 * obligation moved to Friday leaves Wednesday and appears once on Friday, even
 * when Wednesday is outside the requested window.
 *
 * Two non-cancelled rows may share a scheduled date and a template when their
 * canonical identities differ. One active manual entry occupies a date and
 * template. A cancelled or entitlement-suspended manual row leaves that slot
 * open. The backup rule `scheduled_workouts.date_template` follows that split.
 */
object SchedulingProjection {
    fun project(request: ProjectionRequest): List<ProjectedOccurrence> {
        if (request.endInclusive.isBefore(request.start)) {
            return emptyList()
        }
        if (request.purpose == ScheduleQueryPurpose.ACTIVE_PLANNING && !request.access.canActivelySchedule) {
            return emptyList()
        }
        val names = request.schedules.associate { it.id to it.name }
        val activations = request.activations.filter { activation ->
            intersects(activation, request.start, request.endInclusive)
        }
        val activationsById = request.activations.associateBy { it.id }
        val revisions = request.revisions.filter { revision ->
            !revision.effectiveFrom.isAfter(request.endInclusive)
        }
        val virtuals = RecurrenceEngine.occurrences(
            start = request.start,
            endInclusive = request.endInclusive,
            activations = activations,
            revisions = revisions
        )
        val virtualByIdentity = virtuals.associateBy { it.identity }
        val storedByIdentity = request.stored.mapNotNull { row ->
            val identity = row.recurringIdentity ?: return@mapNotNull null
            identity to row
        }.toMap()

        val projected = mutableListOf<ProjectedOccurrence>()
        for (virtual in virtuals) {
            val stored = storedByIdentity[virtual.identity]
            if (stored == null) {
                val activation = activationsById[virtual.activationId]
                projected += fromVirtual(virtual, names, activation)
                continue
            }
            if (userSkipped(stored)) {
                val occurrence = fromRecurring(
                    row = stored,
                    virtual = virtual,
                    scheduleId = virtual.scheduleId,
                    names = names,
                    revisions = request.revisions,
                    activation = activationsById[virtual.activationId]
                ).copy(skipped = true)
                if (inRange(occurrence.scheduledDate, request)) {
                    projected += occurrence
                }
                continue
            }
            if (!obligation(stored)) {
                continue
            }
            val occurrence = fromRecurring(
                row = stored,
                virtual = virtual,
                scheduleId = virtual.scheduleId,
                names = names,
                revisions = request.revisions,
                activation = activationsById[virtual.activationId]
            )
            if (inRange(occurrence.scheduledDate, request)) {
                projected += occurrence
            }
        }
        for (row in request.stored) {
            val identity = row.recurringIdentity
            if (identity == null || identity in virtualByIdentity) {
                continue
            }
            if (!inRange(row.scheduledDate, request)) {
                continue
            }
            if (userSkipped(row)) {
                if (nominalInsideActivation(row, activationsById) || row.sessionId != null) {
                    projected += fromRecurring(
                        row = row,
                        virtual = null,
                        scheduleId = activationsById[row.activationId]?.scheduleId,
                        names = names,
                        revisions = request.revisions,
                        activation = activationsById[row.activationId]
                    ).copy(skipped = true)
                }
                continue
            }
            if (!obligation(row)) {
                continue
            }
            if (!nominalInsideActivation(row, activationsById) && row.sessionId == null) {
                continue
            }
            projected += fromRecurring(
                row = row,
                virtual = null,
                scheduleId = activationsById[row.activationId]?.scheduleId,
                names = names,
                revisions = request.revisions,
                activation = activationsById[row.activationId]
            )
        }
        for (row in request.stored) {
            if (!row.isManual || !inRange(row.scheduledDate, request) || !obligation(row)) {
                continue
            }
            projected += fromManual(row)
        }
        projected.sortWith(ORDER)
        return projected
    }

    private fun obligation(row: StoredScheduledWorkout): Boolean {
        return row.cancelledAt == null && row.entitlementSuspendedOn == null
    }

    private fun userSkipped(row: StoredScheduledWorkout): Boolean {
        return row.cancelledAt != null && row.entitlementSuspendedOn == null
    }

    private fun open(activation: RecurrenceActivation?): Boolean {
        return activation != null && activation.stoppedOn == null
    }

    private fun inRange(date: LocalDate, request: ProjectionRequest): Boolean {
        return !date.isBefore(request.start) && !date.isAfter(request.endInclusive)
    }

    private fun intersects(activation: RecurrenceActivation, start: LocalDate, end: LocalDate): Boolean {
        if (activation.startsOn.isAfter(end)) {
            return false
        }
        val planned = activation.plannedEndsOn
        if (planned != null && planned.isBefore(start)) {
            return false
        }
        val stopped = activation.stoppedOn
        return stopped == null || stopped.isAfter(start)
    }

    private fun nominalInsideActivation(
        row: StoredScheduledWorkout,
        activations: Map<Long, RecurrenceActivation>
    ): Boolean {
        val activation = activations[row.activationId] ?: return true
        val nominal = row.nominalDate ?: return false
        if (nominal.isBefore(activation.startsOn)) {
            return false
        }
        val planned = activation.plannedEndsOn
        if (planned != null && nominal.isAfter(planned)) {
            return false
        }
        val stopped = activation.stoppedOn
        return stopped == null || nominal.isBefore(stopped)
    }

    private fun fromVirtual(
        virtual: RecurrenceOccurrence,
        names: Map<Long, String>,
        activation: RecurrenceActivation?
    ): ProjectedOccurrence {
        return ProjectedOccurrence(
            identity = ProjectedIdentity.Recurring(virtual.activationId, virtual.slotId, virtual.nominalDate),
            source = ProjectedSource.RECURRING,
            scheduleId = virtual.scheduleId,
            scheduleName = names[virtual.scheduleId],
            activationId = virtual.activationId,
            slotId = virtual.slotId,
            revisionId = virtual.revisionId,
            periodIndex = virtual.periodIndex,
            nominalDate = virtual.nominalDate,
            scheduledDate = virtual.nominalDate,
            templateId = virtual.templateId,
            templateName = virtual.templateName,
            position = virtual.position,
            materializedId = null,
            sessionId = null,
            sessionStatus = null,
            status = ScheduledWorkoutStatus.PLANNED,
            dayIndex = virtual.dayIndex,
            cycleMode = activation?.cycleMode,
            cycleLengthDays = activation?.cycleLengthDays,
            activationOpen = open(activation),
            plannedEndsOn = activation?.plannedEndsOn
        )
    }

    private fun fromRecurring(
        row: StoredScheduledWorkout,
        virtual: RecurrenceOccurrence?,
        scheduleId: Long?,
        names: Map<Long, String>,
        revisions: List<RecurrenceRevision>,
        activation: RecurrenceActivation?
    ): ProjectedOccurrence {
        val identity = row.recurringIdentity!!
        val revisionId = virtual?.revisionId ?: revisionOn(scheduleId, identity.nominalDate, revisions)
        return ProjectedOccurrence(
            identity = ProjectedIdentity.Recurring(identity.activationId, identity.slotId, identity.nominalDate),
            source = ProjectedSource.RECURRING,
            scheduleId = scheduleId,
            scheduleName = scheduleId?.let { names[it] },
            activationId = identity.activationId,
            slotId = identity.slotId,
            revisionId = revisionId,
            periodIndex = row.periodIndex ?: virtual?.periodIndex,
            nominalDate = identity.nominalDate,
            scheduledDate = row.scheduledDate,
            templateId = row.templateId,
            templateName = row.templateName,
            position = virtual?.position ?: 0,
            materializedId = row.id,
            sessionId = row.sessionId,
            sessionStatus = row.sessionStatus,
            status = statusFromSession(row.sessionStatus),
            dayIndex = virtual?.dayIndex,
            cycleMode = activation?.cycleMode,
            cycleLengthDays = activation?.cycleLengthDays,
            activationOpen = open(activation),
            plannedEndsOn = activation?.plannedEndsOn
        )
    }

    private fun fromManual(row: StoredScheduledWorkout): ProjectedOccurrence {
        return ProjectedOccurrence(
            identity = ProjectedIdentity.Manual(row.id),
            source = ProjectedSource.MANUAL,
            scheduleId = null,
            scheduleName = null,
            activationId = null,
            slotId = null,
            revisionId = null,
            periodIndex = null,
            nominalDate = row.originalScheduledDate,
            scheduledDate = row.scheduledDate,
            templateId = row.templateId,
            templateName = row.templateName,
            position = 0,
            materializedId = row.id,
            sessionId = row.sessionId,
            sessionStatus = row.sessionStatus,
            status = statusFromSession(row.sessionStatus)
        )
    }

    private fun revisionOn(
        scheduleId: Long?,
        date: LocalDate,
        revisions: List<RecurrenceRevision>
    ): Long? {
        if (scheduleId == null) {
            return null
        }
        return revisions
            .filter { it.scheduleId == scheduleId && !it.effectiveFrom.isAfter(date) }
            .maxWithOrNull(compareBy<RecurrenceRevision> { it.effectiveFrom }.thenBy { it.id })
            ?.id
    }

    private val ORDER = compareBy<ProjectedOccurrence> { it.scheduledDate }
        .thenBy { it.scheduleId ?: Long.MAX_VALUE }
        .thenBy { it.position }
        .thenBy { it.slotId ?: Long.MAX_VALUE }
        .thenBy { it.nominalDate }
        .thenBy { it.materializedId ?: Long.MAX_VALUE }
}
