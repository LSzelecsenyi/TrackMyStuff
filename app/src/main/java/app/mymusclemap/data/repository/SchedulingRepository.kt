package app.mymusclemap.data.repository

import app.mymusclemap.data.local.SchedulingDao
import app.mymusclemap.data.local.SchedulingStoredRow
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.domain.schedule.ProjectionRequest
import app.mymusclemap.domain.schedule.ProjectedOccurrence
import app.mymusclemap.domain.schedule.RecurrenceActivation
import app.mymusclemap.domain.schedule.RecurrencePlacement
import app.mymusclemap.domain.schedule.RecurrenceRevision
import app.mymusclemap.domain.schedule.ScheduleDefinition
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.schedule.SchedulingProjection
import app.mymusclemap.domain.schedule.StoredScheduledWorkout
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

/**
 * Read side of the account database already opened for this account.
 * The projection does not insert virtual occurrences.
 */
class SchedulingRepository(
    private val schedulingDao: SchedulingDao
) {
    fun observe(
        start: LocalDate,
        endInclusive: LocalDate,
        purpose: ScheduleQueryPurpose,
        access: SchedulingAccess
    ): Flow<List<ProjectedOccurrence>> {
        if (endInclusive.isBefore(start)) {
            return flowOf(emptyList())
        }
        return combine(
            schedulingDao.observeSchedules(),
            schedulingDao.observeActivations(),
            schedulingDao.observeRevisions(),
            schedulingDao.observePlacements(),
            schedulingDao.observeTouching(start.toString(), endInclusive.toString())
        ) { schedules, activations, revisions, placements, stored ->
            project(start, endInclusive, purpose, access, schedules, activations, revisions, placements, stored)
        }
    }

    suspend fun project(
        start: LocalDate,
        endInclusive: LocalDate,
        purpose: ScheduleQueryPurpose,
        access: SchedulingAccess
    ): List<ProjectedOccurrence> {
        if (endInclusive.isBefore(start)) {
            return emptyList()
        }
        return project(
            start = start,
            endInclusive = endInclusive,
            purpose = purpose,
            access = access,
            schedules = schedulingDao.getSchedules(),
            activations = schedulingDao.getActivations(),
            revisions = schedulingDao.getRevisions(),
            placements = schedulingDao.getPlacements(),
            stored = schedulingDao.getTouching(start.toString(), endInclusive.toString())
        )
    }

    private fun project(
        start: LocalDate,
        endInclusive: LocalDate,
        purpose: ScheduleQueryPurpose,
        access: SchedulingAccess,
        schedules: List<WorkoutScheduleEntity>,
        activations: List<WorkoutScheduleActivationEntity>,
        revisions: List<WorkoutScheduleRevisionEntity>,
        placements: List<WorkoutSchedulePlacementEntity>,
        stored: List<SchedulingStoredRow>
    ): List<ProjectedOccurrence> {
        val placementsByRevision = placements.groupBy { it.revisionId }
        return SchedulingProjection.project(
            ProjectionRequest(
                start = start,
                endInclusive = endInclusive,
                purpose = purpose,
                access = access,
                schedules = schedules.map { ScheduleDefinition(it.id, it.name) },
                activations = activations.mapNotNull { it.toRecurrence() },
                revisions = revisions.map { it.toRecurrence(placementsByRevision[it.id].orEmpty()) },
                stored = stored.map { it.toStored() }
            )
        )
    }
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

private fun WorkoutScheduleRevisionEntity.toRecurrence(
    placements: List<WorkoutSchedulePlacementEntity>
): RecurrenceRevision {
    return RecurrenceRevision(
        id = id,
        scheduleId = scheduleId,
        effectiveFrom = LocalDate.parse(effectiveFrom),
        placements = placements.map { placement ->
            RecurrencePlacement(
                slotId = placement.slotId,
                dayIndex = placement.dayIndex,
                position = placement.position,
                templateId = placement.templateId,
                templateName = placement.templateName
            )
        }
    )
}

private fun SchedulingStoredRow.toStored(): StoredScheduledWorkout {
    return StoredScheduledWorkout(
        id = id,
        scheduledDate = LocalDate.parse(scheduledDate),
        originalScheduledDate = LocalDate.parse(originalScheduledDate),
        nominalDate = nominalDate?.let(LocalDate::parse),
        templateId = templateId,
        templateName = templateName,
        activationId = activationId,
        slotId = slotId,
        periodIndex = periodIndex,
        cancelledAt = cancelledAt,
        entitlementSuspendedOn = entitlementSuspendedOn?.let(LocalDate::parse),
        sessionId = sessionId,
        sessionStatus = sessionStatus?.let { status ->
            SessionStatus.entries.firstOrNull { it.name == status }
        },
        createdAt = createdAt
    )
}
