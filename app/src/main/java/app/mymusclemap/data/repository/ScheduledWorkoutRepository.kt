package app.mymusclemap.data.repository

import app.mymusclemap.data.local.ScheduledWorkoutDao
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.ScheduledWorkoutQueryRow
import app.mymusclemap.data.local.WorkoutSessionDao
import app.mymusclemap.data.local.WorkoutTemplateDao
import app.mymusclemap.domain.workout.RescheduleWorkoutResult
import app.mymusclemap.domain.workout.ScheduleWorkoutResult
import app.mymusclemap.domain.workout.ScheduledWorkout
import app.mymusclemap.domain.workout.SessionStatus
import app.mymusclemap.domain.workout.UnscheduleWorkoutResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate

class ScheduledWorkoutRepository(
    private val scheduledWorkoutDao: ScheduledWorkoutDao,
    private val templateDao: WorkoutTemplateDao,
    private val sessionDao: WorkoutSessionDao,
    private val clock: Clock
) {
    private val mutex = Mutex()

    fun observeOnDate(date: LocalDate): Flow<List<ScheduledWorkout>> {
        return scheduledWorkoutDao.observeOnDate(date.toString()).map { rows -> rows.map { it.toModel() } }
    }

    fun observeBetween(start: LocalDate, end: LocalDate): Flow<List<ScheduledWorkout>> {
        return scheduledWorkoutDao.observeBetween(start.toString(), end.toString()).map { rows ->
            rows.map { it.toModel() }
        }
    }

    fun observeUpcoming(fromDate: LocalDate): Flow<List<ScheduledWorkout>> {
        return scheduledWorkoutDao.observeUpcoming(fromDate.toString()).map { rows ->
            rows.map { it.toModel() }
        }
    }

    fun observeAll(): Flow<List<ScheduledWorkout>> {
        return scheduledWorkoutDao.observeAll().map { rows -> rows.map { it.toModel() } }
    }

    fun observeHistorical(): Flow<List<ScheduledWorkout>> {
        return scheduledWorkoutDao.observeHistorical().map { rows -> rows.map { it.toModel() } }
    }

    fun observeById(id: Long): Flow<ScheduledWorkout?> {
        return scheduledWorkoutDao.observeById(id).map { it?.toModel() }
    }

    suspend fun getById(id: Long): ScheduledWorkout? {
        return scheduledWorkoutDao.getById(id)?.toModel()
    }

    suspend fun schedule(templateId: Long, date: LocalDate): ScheduleWorkoutResult = mutex.withLock {
        val template = templateDao.getById(templateId) ?: return ScheduleWorkoutResult.TemplateNotFound
        if (template.archived) {
            return ScheduleWorkoutResult.TemplateArchived
        }
        if (scheduledWorkoutDao.findActiveByDateAndTemplate(date.toString(), templateId) != null) {
            return ScheduleWorkoutResult.Duplicate
        }
        return try {
            val id = scheduledWorkoutDao.insert(
                ScheduledWorkoutEntity(
                    scheduledDate = date.toString(),
                    originalScheduledDate = date.toString(),
                    templateId = templateId,
                    templateName = template.name,
                    createdAt = clock.millis()
                )
            )
            ScheduleWorkoutResult.Scheduled(id)
        } catch (error: Exception) {
            if (isUniqueConstraint(error)) {
                ScheduleWorkoutResult.Duplicate
            } else {
                throw error
            }
        }
    }

    suspend fun reschedule(id: Long, date: LocalDate): RescheduleWorkoutResult = mutex.withLock {
        val existing = scheduledWorkoutDao.getEntity(id) ?: return RescheduleWorkoutResult.NotFound
        if (existing.cancelledAt != null || existing.entitlementSuspendedOn != null) {
            return RescheduleWorkoutResult.NotFound
        }
        if (existing.activationId != null || existing.slotId != null || existing.nominalDate != null) {
            return RescheduleWorkoutResult.NotFound
        }
        if (sessionDao.getSessionIdByScheduledWorkoutId(id) != null) {
            return RescheduleWorkoutResult.LinkedToSession
        }
        if (existing.scheduledDate == date.toString()) {
            return RescheduleWorkoutResult.Moved
        }
        val templateId = existing.templateId ?: return RescheduleWorkoutResult.NotFound
        if (scheduledWorkoutDao.findActiveByDateAndTemplate(date.toString(), templateId) != null) {
            return RescheduleWorkoutResult.Duplicate
        }
        return try {
            scheduledWorkoutDao.update(existing.copy(scheduledDate = date.toString()))
            RescheduleWorkoutResult.Moved
        } catch (error: Exception) {
            when {
                isUniqueConstraint(error) -> RescheduleWorkoutResult.Duplicate
                isForeignKeyConstraint(error) -> RescheduleWorkoutResult.LinkedToSession
                else -> throw error
            }
        }
    }

    suspend fun unschedule(id: Long): UnscheduleWorkoutResult = mutex.withLock {
        val existing = scheduledWorkoutDao.getEntity(id) ?: return UnscheduleWorkoutResult.NotFound
        if (existing.cancelledAt != null || existing.entitlementSuspendedOn != null) {
            return UnscheduleWorkoutResult.NotFound
        }
        if (sessionDao.getSessionIdByScheduledWorkoutId(id) != null) {
            return UnscheduleWorkoutResult.LinkedToSession
        }
        scheduledWorkoutDao.update(existing.copy(cancelledAt = clock.millis()))
        return UnscheduleWorkoutResult.Removed
    }

    private fun isUniqueConstraint(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            val message = current.message.orEmpty()
            if (message.contains("UNIQUE", ignoreCase = true)) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun isForeignKeyConstraint(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            val message = current.message.orEmpty()
            if (message.contains("FOREIGN KEY", ignoreCase = true)) {
                return true
            }
            current = current.cause
        }
        return false
    }
}

internal fun ScheduledWorkoutQueryRow.toModel(): ScheduledWorkout {
    val date = LocalDate.parse(scheduledDate)
    return ScheduledWorkout(
        id = id,
        scheduledDate = date,
        templateId = templateId,
        templateName = templateName,
        exerciseCount = exerciseCount,
        plannedSetCount = plannedSetCount,
        templateArchived = templateArchived ?: true,
        sessionId = sessionId,
        sessionStatus = sessionStatus?.let { raw ->
            runCatching { SessionStatus.valueOf(raw) }.getOrNull()
        },
        createdAt = createdAt,
        originalScheduledDate = LocalDate.parse(originalScheduledDate),
        cancelledAt = cancelledAt
    )
}
