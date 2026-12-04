package app.mymusclemap.qa

import app.mymusclemap.WeightTrackerApplication
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutSessionEntity
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking

/** Historical QA rows for Statistics and Reports. The owner's database is not opened. */
internal object QaHistory {
    fun clearAndSeed(pushTemplateId: Long, scenario: Scenario) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as WeightTrackerApplication
        val database = app.container!!.database
        runBlocking {
            val schedules = database.schedulingDao()
            val workouts = database.scheduledWorkoutDao()
            val sessions = database.workoutSessionDao()
            database.openHelper.writableDatabase.apply {
                execSQL("DELETE FROM workout_session_sets")
                execSQL("DELETE FROM workout_session_exercise_muscles")
                execSQL("DELETE FROM workout_session_exercises")
                execSQL("DELETE FROM workout_sessions")
                execSQL("DELETE FROM scheduled_workouts")
                execSQL("DELETE FROM workout_schedule_activations")
                execSQL("DELETE FROM workout_schedule_placements")
                execSQL("DELETE FROM workout_schedule_slots")
                execSQL("DELETE FROM workout_schedule_revisions")
                execSQL("DELETE FROM workout_schedules")
            }
            when (scenario) {
                Scenario.MISSED -> {
                    val ids = weekly(schedules, pushTemplateId, "November", "2026-11-16", "2026-11-30")
                    completed(workouts, sessions, pushTemplateId, ids, "2026-11-16", "2026-11-16")
                    completed(workouts, sessions, pushTemplateId, ids, "2026-11-23", "2026-11-24")
                }
                Scenario.SKIPPED -> {
                    val ids = weekly(schedules, pushTemplateId, "November", "2026-11-16", "2026-11-30")
                    completed(workouts, sessions, pushTemplateId, ids, "2026-11-16", "2026-11-16")
                    completed(workouts, sessions, pushTemplateId, ids, "2026-11-23", "2026-11-23")
                    val skipped = workouts.insert(
                        scheduled(pushTemplateId, ids, "2026-11-30", "2026-11-30", cancelledAt = 30L)
                    )
                    check(skipped > 0)
                }
                Scenario.IN_PROGRESS -> {
                    val ids = weekly(schedules, pushTemplateId, "November", "2026-11-16", "2026-11-30")
                    completed(workouts, sessions, pushTemplateId, ids, "2026-11-16", "2026-11-16")
                    completed(workouts, sessions, pushTemplateId, ids, "2026-11-23", "2026-11-23")
                    val open = workouts.insert(scheduled(pushTemplateId, ids, "2026-11-30", "2026-11-30", cancelledAt = null))
                    sessions.insertSession(session(pushTemplateId, open, "IN_PROGRESS", "2026-11-30"))
                }
                Scenario.COMPARISON -> {
                    val october = weekly(schedules, pushTemplateId, "October", "2026-10-05", "2026-10-12")
                    completed(workouts, sessions, pushTemplateId, october, "2026-10-05", "2026-10-05")
                    completed(workouts, sessions, pushTemplateId, october, "2026-10-12", "2026-10-12")
                    val november = weekly(schedules, pushTemplateId, "November", "2026-11-16", "2026-11-30")
                    completed(workouts, sessions, pushTemplateId, november, "2026-11-16", "2026-11-16")
                    completed(workouts, sessions, pushTemplateId, november, "2026-11-23", "2026-11-24")
                }
                Scenario.SKIPPED_ONLY -> {
                    val ids = weekly(schedules, pushTemplateId, "November", "2026-11-30", "2026-11-30")
                    workouts.insert(scheduled(pushTemplateId, ids, "2026-11-30", "2026-11-30", cancelledAt = 30L))
                }
            }
        }
    }

    private suspend fun weekly(
        schedules: app.mymusclemap.data.local.SchedulingDao,
        templateId: Long,
        name: String,
        starts: String,
        plannedEnd: String
    ): Ids {
        val scheduleId = schedules.insertSchedule(
            WorkoutScheduleEntity(name = name, createdAt = 1, updatedAt = 1)
        )
        val slotId = schedules.insertSlot(WorkoutScheduleSlotEntity(scheduleId = scheduleId, createdAt = 1))
        val revisionId = schedules.insertRevision(
            WorkoutScheduleRevisionEntity(
                scheduleId = scheduleId,
                effectiveFrom = starts,
                cycleMode = "WEEKLY",
                cycleLengthDays = 7
            )
        )
        schedules.insertPlacement(
            WorkoutSchedulePlacementEntity(
                revisionId = revisionId,
                slotId = slotId,
                dayIndex = 0,
                position = 0,
                templateId = templateId,
                templateName = "Push Day"
            )
        )
        val activationId = schedules.insertActivation(
            WorkoutScheduleActivationEntity(
                scheduleId = scheduleId,
                startsOn = starts,
                plannedEndsOn = plannedEnd,
                stoppedOn = null,
                stopReason = null,
                cycleMode = "WEEKLY",
                cycleLengthDays = 7,
                createdAt = 1,
                openScheduleId = scheduleId
            )
        )
        return Ids(activationId, slotId)
    }

    private suspend fun completed(
        workouts: app.mymusclemap.data.local.ScheduledWorkoutDao,
        sessions: app.mymusclemap.data.local.WorkoutSessionDao,
        templateId: Long,
        ids: Ids,
        nominal: String,
        scheduled: String
    ) {
        val id = workouts.insert(scheduled(templateId, ids, nominal, scheduled, cancelledAt = null))
        sessions.insertSession(session(templateId, id, "COMPLETED", scheduled))
    }

    private fun scheduled(
        templateId: Long,
        ids: Ids,
        nominal: String,
        scheduled: String,
        cancelledAt: Long?
    ): ScheduledWorkoutEntity {
        return ScheduledWorkoutEntity(
            scheduledDate = scheduled,
            originalScheduledDate = nominal,
            templateId = templateId,
            templateName = "Push Day",
            createdAt = 1,
            cancelledAt = cancelledAt,
            activationId = ids.activationId,
            slotId = ids.slotId,
            periodIndex = 0,
            nominalDate = nominal
        )
    }

    private fun session(templateId: Long, scheduledWorkoutId: Long, status: String, date: String): WorkoutSessionEntity {
        return WorkoutSessionEntity(
            templateId = templateId,
            templateName = "Push Day",
            status = status,
            workoutDate = date,
            startedAt = 10,
            finishedAt = if (status == "COMPLETED") 20 else null,
            abandonedAt = null,
            notes = null,
            bodyWeightKg = null,
            bodyWeightSource = "UNKNOWN",
            bodyWeightSourceDate = null,
            createdAt = 10,
            updatedAt = 20,
            activeLock = if (status == "IN_PROGRESS") 1 else null,
            scheduledWorkoutId = scheduledWorkoutId,
            clientWorkoutId = "qa-$status-$scheduledWorkoutId"
        )
    }

    private data class Ids(val activationId: Long, val slotId: Long)

    enum class Scenario {
        MISSED,
        SKIPPED,
        IN_PROGRESS,
        COMPARISON,
        SKIPPED_ONLY
    }
}
