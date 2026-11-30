package app.mymusclemap.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.mymusclemap.data.appbackup.AppBackupTables
import app.mymusclemap.domain.entitlement.FreeAccessPhase
import app.mymusclemap.domain.entitlement.FreeAccessState

@Dao
abstract class AppBackupDao {
    @Query("SELECT * FROM weight_measurements ORDER BY id ASC")
    abstract suspend fun getWeightMeasurements(): List<WeightMeasurementEntity>

    @Query("SELECT * FROM body_measurements ORDER BY id ASC")
    abstract suspend fun getBodyMeasurements(): List<BodyMeasurementEntity>

    @Query("SELECT * FROM exercises ORDER BY id ASC")
    abstract suspend fun getExercises(): List<ExerciseEntity>

    @Query("SELECT * FROM exercise_muscles ORDER BY exerciseId ASC, muscleGroup ASC")
    abstract suspend fun getExerciseMuscles(): List<ExerciseMuscleEntity>

    @Query("SELECT * FROM workout_templates ORDER BY id ASC")
    abstract suspend fun getWorkoutTemplates(): List<WorkoutTemplateEntity>

    @Query("SELECT * FROM workout_template_exercises ORDER BY id ASC")
    abstract suspend fun getWorkoutTemplateExercises(): List<WorkoutTemplateExerciseEntity>

    @Query("SELECT * FROM workout_template_sets ORDER BY id ASC")
    abstract suspend fun getWorkoutTemplateSets(): List<WorkoutTemplateSetEntity>

    @Query("SELECT * FROM scheduled_workouts ORDER BY id ASC")
    abstract suspend fun getScheduledWorkouts(): List<ScheduledWorkoutEntity>

    @Query("SELECT * FROM workout_schedules ORDER BY id ASC")
    abstract suspend fun getWorkoutSchedules(): List<WorkoutScheduleEntity>

    @Query("SELECT * FROM workout_schedule_slots ORDER BY id ASC")
    abstract suspend fun getWorkoutScheduleSlots(): List<WorkoutScheduleSlotEntity>

    @Query("SELECT * FROM workout_schedule_revisions ORDER BY id ASC")
    abstract suspend fun getWorkoutScheduleRevisions(): List<WorkoutScheduleRevisionEntity>

    @Query("SELECT * FROM workout_schedule_placements ORDER BY id ASC")
    abstract suspend fun getWorkoutSchedulePlacements(): List<WorkoutSchedulePlacementEntity>

    @Query("SELECT * FROM workout_schedule_activations ORDER BY id ASC")
    abstract suspend fun getWorkoutScheduleActivations(): List<WorkoutScheduleActivationEntity>

    @Query("SELECT * FROM scheduling_entitlement_ledger ORDER BY id ASC")
    abstract suspend fun getSchedulingEntitlementLedger(): List<SchedulingEntitlementLedgerEntity>

    @Query("SELECT * FROM workout_sessions ORDER BY id ASC")
    abstract suspend fun getWorkoutSessions(): List<WorkoutSessionEntity>

    @Query("SELECT * FROM workout_session_exercises ORDER BY id ASC")
    abstract suspend fun getWorkoutSessionExercises(): List<WorkoutSessionExerciseEntity>

    @Query("SELECT * FROM workout_session_exercise_muscles ORDER BY sessionExerciseId ASC, muscleGroup ASC")
    abstract suspend fun getWorkoutSessionExerciseMuscles(): List<WorkoutSessionExerciseMuscleEntity>

    @Query("SELECT * FROM workout_session_sets ORDER BY id ASC")
    abstract suspend fun getWorkoutSessionSets(): List<WorkoutSessionSetEntity>

    @Query("DELETE FROM workout_session_sets")
    abstract suspend fun deleteWorkoutSessionSets()

    @Query("DELETE FROM workout_session_exercise_muscles")
    abstract suspend fun deleteWorkoutSessionExerciseMuscles()

    @Query("DELETE FROM workout_session_exercises")
    abstract suspend fun deleteWorkoutSessionExercises()

    @Query("DELETE FROM workout_sessions")
    abstract suspend fun deleteWorkoutSessions()

    @Query("DELETE FROM scheduled_workouts")
    abstract suspend fun deleteScheduledWorkouts()

    @Query("DELETE FROM workout_schedule_placements")
    abstract suspend fun deleteWorkoutSchedulePlacements()

    @Query("DELETE FROM workout_schedule_revisions")
    abstract suspend fun deleteWorkoutScheduleRevisions()

    @Query("DELETE FROM workout_schedule_activations")
    abstract suspend fun deleteWorkoutScheduleActivations()

    @Query("DELETE FROM workout_schedule_slots")
    abstract suspend fun deleteWorkoutScheduleSlots()

    @Query("DELETE FROM workout_schedules")
    abstract suspend fun deleteWorkoutSchedules()

    @Query("DELETE FROM scheduling_entitlement_ledger")
    abstract suspend fun deleteSchedulingEntitlementLedger()

    @Query("DELETE FROM workout_template_sets")
    abstract suspend fun deleteWorkoutTemplateSets()

    @Query("DELETE FROM workout_template_exercises")
    abstract suspend fun deleteWorkoutTemplateExercises()

    @Query("DELETE FROM workout_templates")
    abstract suspend fun deleteWorkoutTemplates()

    @Query("DELETE FROM exercise_muscles")
    abstract suspend fun deleteExerciseMuscles()

    @Query("DELETE FROM exercises")
    abstract suspend fun deleteExercises()

    @Query("DELETE FROM weight_measurements")
    abstract suspend fun deleteWeightMeasurements()

    @Query("DELETE FROM body_measurements")
    abstract suspend fun deleteBodyMeasurements()

    @Query("SELECT * FROM weekly_workout_goals ORDER BY effectiveWeekStart ASC, id ASC")
    abstract suspend fun getWeeklyWorkoutGoals(): List<WeeklyWorkoutGoalEntity>

    @Query("DELETE FROM weekly_workout_goals")
    abstract suspend fun deleteWeeklyWorkoutGoals()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWeightMeasurements(rows: List<WeightMeasurementEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertBodyMeasurements(rows: List<BodyMeasurementEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertExercises(rows: List<ExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertExerciseMuscles(rows: List<ExerciseMuscleEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutTemplates(rows: List<WorkoutTemplateEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutTemplateExercises(rows: List<WorkoutTemplateExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutTemplateSets(rows: List<WorkoutTemplateSetEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertScheduledWorkouts(rows: List<ScheduledWorkoutEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutSchedules(rows: List<WorkoutScheduleEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutScheduleSlots(rows: List<WorkoutScheduleSlotEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutScheduleRevisions(rows: List<WorkoutScheduleRevisionEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutSchedulePlacements(rows: List<WorkoutSchedulePlacementEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutScheduleActivations(rows: List<WorkoutScheduleActivationEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSchedulingEntitlementLedger(rows: List<SchedulingEntitlementLedgerEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutSessions(rows: List<WorkoutSessionEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutSessionExercises(rows: List<WorkoutSessionExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutSessionExerciseMuscles(rows: List<WorkoutSessionExerciseMuscleEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWorkoutSessionSets(rows: List<WorkoutSessionSetEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertWeeklyWorkoutGoals(rows: List<WeeklyWorkoutGoalEntity>)

    @Query("SELECT * FROM progress_photos ORDER BY id ASC")
    abstract suspend fun getProgressPhotos(): List<ProgressPhotoEntity>

    @Query("DELETE FROM progress_photos")
    abstract suspend fun deleteProgressPhotos()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertProgressPhotos(rows: List<ProgressPhotoEntity>)

    @Query("SELECT * FROM unlocked_achievements ORDER BY achievementId ASC")
    abstract suspend fun getUnlockedAchievements(): List<UnlockedAchievementEntity>

    @Query("DELETE FROM unlocked_achievements")
    abstract suspend fun deleteUnlockedAchievements()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertUnlockedAchievements(rows: List<UnlockedAchievementEntity>)

    @Query("SELECT * FROM progress_events ORDER BY id ASC")
    abstract suspend fun getProgressEvents(): List<ProgressEventEntity>

    @Query("DELETE FROM progress_events")
    abstract suspend fun deleteProgressEvents()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertProgressEvents(rows: List<ProgressEventEntity>)

    @Query("SELECT * FROM achievement_state ORDER BY id ASC")
    abstract suspend fun getAchievementState(): List<AchievementStateEntity>

    @Query("DELETE FROM achievement_state")
    abstract suspend fun deleteAchievementState()

    @Query("SELECT * FROM target_weight_goals ORDER BY id ASC")
    abstract suspend fun getTargetWeightGoals(): List<TargetWeightGoalEntity>

    @Query("DELETE FROM target_weight_goals")
    abstract suspend fun deleteTargetWeightGoals()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertTargetWeightGoals(rows: List<TargetWeightGoalEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertAchievementState(rows: List<AchievementStateEntity>)

    @Query("SELECT * FROM free_access_state WHERE id = 1 LIMIT 1")
    abstract suspend fun getFreeAccessState(): FreeAccessStateEntity?

    @Query("SELECT planId FROM free_access_plans")
    abstract suspend fun getFreeAccessPlanIds(): List<Long>

    @Query("SELECT exerciseId FROM free_access_exercises")
    abstract suspend fun getFreeAccessExerciseIds(): List<Long>

    @Query("SELECT exerciseId FROM free_access_released_exercises")
    abstract suspend fun getFreeAccessReleasedExerciseIds(): List<Long>

    @Query("SELECT exerciseId FROM free_access_known_exercises")
    abstract suspend fun getFreeAccessKnownExerciseIds(): List<Long>

    @Query("DELETE FROM free_access_plans")
    abstract suspend fun deleteFreeAccessPlans()

    @Query("DELETE FROM free_access_exercises")
    abstract suspend fun deleteFreeAccessExercises()

    @Query("DELETE FROM free_access_released_exercises")
    abstract suspend fun deleteFreeAccessReleasedExercises()

    @Query("DELETE FROM free_access_known_exercises")
    abstract suspend fun deleteFreeAccessKnownExercises()

    @Query("DELETE FROM free_access_state")
    abstract suspend fun deleteFreeAccessState()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertFreeAccessState(entity: FreeAccessStateEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertFreeAccessPlans(rows: List<FreeAccessPlanEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertFreeAccessExercises(rows: List<FreeAccessExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertFreeAccessReleasedExercises(rows: List<FreeAccessReleasedExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertFreeAccessKnownExercises(rows: List<FreeAccessKnownExerciseEntity>)

    @Transaction
    open suspend fun loadTables(): AppBackupTables {
        return AppBackupTables(
            weightMeasurements = getWeightMeasurements(),
            exercises = getExercises(),
            exerciseMuscles = getExerciseMuscles(),
            workoutTemplates = getWorkoutTemplates(),
            workoutTemplateExercises = getWorkoutTemplateExercises(),
            workoutTemplateSets = getWorkoutTemplateSets(),
            scheduledWorkouts = getScheduledWorkouts(),
            workoutSessions = getWorkoutSessions(),
            workoutSessionExercises = getWorkoutSessionExercises(),
            workoutSessionExerciseMuscles = getWorkoutSessionExerciseMuscles(),
            workoutSessionSets = getWorkoutSessionSets(),
            bodyMeasurements = getBodyMeasurements(),
            weeklyWorkoutGoals = getWeeklyWorkoutGoals(),
            progressPhotos = getProgressPhotos(),
            unlockedAchievements = getUnlockedAchievements(),
            progressEvents = getProgressEvents(),
            achievementState = getAchievementState(),
            targetWeightGoals = getTargetWeightGoals(),
            freeAccess = readFreeAccess(),
            workoutSchedules = getWorkoutSchedules(),
            workoutScheduleSlots = getWorkoutScheduleSlots(),
            workoutScheduleRevisions = getWorkoutScheduleRevisions(),
            workoutSchedulePlacements = getWorkoutSchedulePlacements(),
            workoutScheduleActivations = getWorkoutScheduleActivations(),
            schedulingEntitlementLedger = getSchedulingEntitlementLedger()
        )
    }

    private suspend fun readFreeAccess(): FreeAccessState? {
        val row = getFreeAccessState() ?: return null
        return FreeAccessState(
            periodId = row.periodId,
            lastKnownPro = row.lastKnownPro,
            phase = FreeAccessPhase.valueOf(row.phase),
            selectedPlanIds = getFreeAccessPlanIds().toSet(),
            selectedCustomExerciseIds = getFreeAccessExerciseIds().toSet(),
            releasedCustomExerciseIds = getFreeAccessReleasedExerciseIds().toSet(),
            knownCustomExerciseIds = getFreeAccessKnownExerciseIds().toSet(),
            catalogCaptured = row.catalogCaptured
        )
    }

    @Transaction
    open suspend fun replaceAll(tables: AppBackupTables) {
        deleteUnlockedAchievements()
        deleteProgressEvents()
        deleteAchievementState()
        deleteTargetWeightGoals()
        deleteWorkoutSessionSets()
        deleteWorkoutSessionExerciseMuscles()
        deleteWorkoutSessionExercises()
        deleteWorkoutSessions()
        deleteScheduledWorkouts()
        deleteWorkoutSchedulePlacements()
        deleteWorkoutScheduleRevisions()
        deleteWorkoutScheduleActivations()
        deleteWorkoutScheduleSlots()
        deleteWorkoutSchedules()
        deleteSchedulingEntitlementLedger()
        deleteWorkoutTemplateSets()
        deleteWorkoutTemplateExercises()
        deleteWorkoutTemplates()
        deleteExerciseMuscles()
        deleteExercises()
        deleteBodyMeasurements()
        deleteWeeklyWorkoutGoals()
        deleteWeightMeasurements()
        deleteFreeAccessPlans()
        deleteFreeAccessExercises()
        deleteFreeAccessReleasedExercises()
        deleteFreeAccessKnownExercises()
        deleteFreeAccessState()
        if (tables.weightMeasurements.isNotEmpty()) {
            insertWeightMeasurements(tables.weightMeasurements)
        }
        if (tables.bodyMeasurements.isNotEmpty()) {
            insertBodyMeasurements(tables.bodyMeasurements)
        }
        if (tables.exercises.isNotEmpty()) {
            insertExercises(tables.exercises)
        }
        if (tables.exerciseMuscles.isNotEmpty()) {
            insertExerciseMuscles(tables.exerciseMuscles)
        }
        if (tables.workoutTemplates.isNotEmpty()) {
            insertWorkoutTemplates(tables.workoutTemplates)
        }
        if (tables.workoutTemplateExercises.isNotEmpty()) {
            insertWorkoutTemplateExercises(tables.workoutTemplateExercises)
        }
        if (tables.workoutTemplateSets.isNotEmpty()) {
            insertWorkoutTemplateSets(tables.workoutTemplateSets)
        }
        if (tables.replacesScheduleDefinitions) {
            if (tables.workoutSchedules.isNotEmpty()) {
                insertWorkoutSchedules(tables.workoutSchedules)
            }
            if (tables.workoutScheduleSlots.isNotEmpty()) {
                insertWorkoutScheduleSlots(tables.workoutScheduleSlots)
            }
            if (tables.workoutScheduleRevisions.isNotEmpty()) {
                insertWorkoutScheduleRevisions(tables.workoutScheduleRevisions)
            }
            if (tables.workoutSchedulePlacements.isNotEmpty()) {
                insertWorkoutSchedulePlacements(tables.workoutSchedulePlacements)
            }
            if (tables.workoutScheduleActivations.isNotEmpty()) {
                insertWorkoutScheduleActivations(tables.workoutScheduleActivations)
            }
            if (tables.schedulingEntitlementLedger.isNotEmpty()) {
                insertSchedulingEntitlementLedger(tables.schedulingEntitlementLedger)
            }
        }
        if (tables.scheduledWorkouts.isNotEmpty()) {
            insertScheduledWorkouts(tables.scheduledWorkouts)
        }
        if (tables.workoutSessions.isNotEmpty()) {
            insertWorkoutSessions(tables.workoutSessions)
        }
        if (tables.workoutSessionExercises.isNotEmpty()) {
            insertWorkoutSessionExercises(tables.workoutSessionExercises)
        }
        if (tables.workoutSessionExerciseMuscles.isNotEmpty()) {
            insertWorkoutSessionExerciseMuscles(tables.workoutSessionExerciseMuscles)
        }
        if (tables.workoutSessionSets.isNotEmpty()) {
            insertWorkoutSessionSets(tables.workoutSessionSets)
        }
        if (tables.weeklyWorkoutGoals.isNotEmpty()) {
            insertWeeklyWorkoutGoals(tables.weeklyWorkoutGoals)
        }
        if (tables.replacesProgressPhotos) {
            deleteProgressPhotos()
            if (tables.progressPhotos.isNotEmpty()) {
                insertProgressPhotos(tables.progressPhotos)
            }
        }
        if (tables.replacesAchievements) {
            if (tables.unlockedAchievements.isNotEmpty()) {
                insertUnlockedAchievements(tables.unlockedAchievements)
            }
            if (tables.progressEvents.isNotEmpty()) {
                insertProgressEvents(tables.progressEvents)
            }
            if (tables.achievementState.isNotEmpty()) {
                insertAchievementState(tables.achievementState)
            }
        }
        if (tables.replacesTargetWeightGoals && tables.targetWeightGoals.isNotEmpty()) {
            insertTargetWeightGoals(tables.targetWeightGoals)
        }
        val access = tables.freeAccess
        if (access != null) {
            insertFreeAccessState(
                FreeAccessStateEntity(
                    periodId = access.periodId,
                    lastKnownPro = access.lastKnownPro,
                    phase = access.phase.name,
                    catalogCaptured = access.catalogCaptured
                )
            )
            if (access.selectedPlanIds.isNotEmpty()) {
                insertFreeAccessPlans(
                    access.selectedPlanIds.map { FreeAccessPlanEntity(access.periodId, it) }
                )
            }
            if (access.selectedCustomExerciseIds.isNotEmpty()) {
                insertFreeAccessExercises(
                    access.selectedCustomExerciseIds.map { FreeAccessExerciseEntity(access.periodId, it) }
                )
            }
            if (access.releasedCustomExerciseIds.isNotEmpty()) {
                insertFreeAccessReleasedExercises(
                    access.releasedCustomExerciseIds.map {
                        FreeAccessReleasedExerciseEntity(access.periodId, it)
                    }
                )
            }
            if (access.knownCustomExerciseIds.isNotEmpty()) {
                insertFreeAccessKnownExercises(
                    access.knownCustomExerciseIds.map {
                        FreeAccessKnownExerciseEntity(access.periodId, it)
                    }
                )
            }
        }
    }
}
