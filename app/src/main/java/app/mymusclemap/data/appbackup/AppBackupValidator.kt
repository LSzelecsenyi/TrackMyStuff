package app.mymusclemap.data.appbackup

import app.mymusclemap.data.local.ProgressEventEntity
import app.mymusclemap.data.local.WeeklyWorkoutGoalEntity
import app.mymusclemap.data.progress.ProgressPhotoStore
import app.mymusclemap.domain.achievements.AchievementId
import app.mymusclemap.domain.achievements.JourneyEvaluator
import app.mymusclemap.domain.achievements.ProgressEventKind
import app.mymusclemap.domain.achievements.TargetWeightDirection
import app.mymusclemap.domain.achievements.TargetWeightProgressEvaluator
import app.mymusclemap.domain.achievements.WeeklyGoalCompletionEvaluator
import app.mymusclemap.domain.achievements.WeightMilestone
import app.mymusclemap.domain.exercise.ExerciseCategory
import app.mymusclemap.domain.exercise.StarterCatalog
import app.mymusclemap.domain.exercise.MeasurementType
import app.mymusclemap.domain.exercise.MovementPattern
import app.mymusclemap.domain.exercise.MuscleGroup
import app.mymusclemap.domain.exercise.MuscleRole
import app.mymusclemap.domain.exercise.ResistanceBasis
import app.mymusclemap.domain.exercise.WeightInterpretation
import app.mymusclemap.data.local.SchedulingEntitlementLedgerEntity
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.domain.workout.BodyWeightSource
import app.mymusclemap.domain.workout.PlannedLoadKind
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduleStopReason
import app.mymusclemap.domain.workout.SessionSetStatus
import app.mymusclemap.domain.workout.SessionStatus
import app.mymusclemap.domain.workout.WeeklyGoalLogic
import java.time.DayOfWeek
import java.time.DateTimeException
import java.time.LocalDate
import java.time.format.DateTimeParseException

object AppBackupValidator {
    private val BODY_CODE = Regex("""[A-Z][A-Z0-9_]{0,63}""")

    fun validate(snapshot: AppBackupSnapshot): List<AppBackupError> {
        val errors = mutableListOf<AppBackupError>()
        val tables = snapshot.tables
        requireUnique(tables.weightMeasurements.map { it.id }, "weight_measurements.id", errors)
        requireUnique(tables.weightMeasurements.map { it.date }, "weight_measurements.date", errors)
        requireUnique(tables.bodyMeasurements.map { it.id }, "body_measurements.id", errors)
        requireUnique(
            tables.bodyMeasurements.map { it.type to it.date },
            "body_measurements.type_date",
            errors
        )
        requireUnique(
            tables.bodyMeasurements.mapNotNull { row ->
                row.externalId?.let { row.source to it }
            },
            "body_measurements.source_externalId",
            errors
        )
        requireUnique(tables.weeklyWorkoutGoals.map { it.id }, "weekly_workout_goals.id", errors)
        requireUnique(
            tables.weeklyWorkoutGoals.map { it.effectiveWeekStart },
            "weekly_workout_goals.effectiveWeekStart",
            errors
        )
        tables.weeklyWorkoutGoals.forEach { row ->
            validateWeeklyGoal(row, errors)
        }
        requireUnique(tables.exercises.map { it.id }, "exercises.id", errors)
        requireUnique(
            tables.exercises.filter { it.catalogKey == null }.map { it.normalizedName },
            "exercises.normalizedName",
            errors
        )
        requireUnique(
            tables.exercises.mapNotNull { it.catalogKey },
            "exercises.catalogKey",
            errors
        )
        tables.exercises.forEach { row ->
            val key = row.catalogKey ?: return@forEach
            if (!StarterCatalog.isOfficialKey(key)) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "exercises.catalogKey")
            }
        }
        requireUnique(
            tables.exerciseMuscles.map { it.exerciseId to it.muscleGroup },
            "exercise_muscles",
            errors
        )
        requireUnique(tables.workoutTemplates.map { it.id }, "workout_templates.id", errors)
        requireUnique(
            tables.workoutTemplates.map { it.normalizedName },
            "workout_templates.normalizedName",
            errors
        )
        requireUnique(tables.workoutTemplateExercises.map { it.id }, "workout_template_exercises.id", errors)
        requireUnique(
            tables.workoutTemplateExercises.map { it.templateId to it.position },
            "workout_template_exercises.position",
            errors
        )
        requireUnique(tables.workoutTemplateSets.map { it.id }, "workout_template_sets.id", errors)
        requireUnique(
            tables.workoutTemplateSets.map { it.templateExerciseId to it.position },
            "workout_template_sets.position",
            errors
        )
        requireUnique(tables.scheduledWorkouts.map { it.id }, "scheduled_workouts.id", errors)
        requireUnique(
            tables.scheduledWorkouts
                .filter { row ->
                    row.cancelledAt == null &&
                        row.entitlementSuspendedOn == null &&
                        row.templateId != null &&
                        row.activationId == null &&
                        row.slotId == null &&
                        row.nominalDate == null &&
                        row.periodIndex == null
                }
                .map { it.scheduledDate to it.templateId },
            "scheduled_workouts.date_template",
            errors
        )
        requireUnique(tables.workoutSessions.map { it.id }, "workout_sessions.id", errors)
        requireUnique(tables.workoutSessions.map { it.clientWorkoutId }, "workout_sessions.clientWorkoutId", errors)
        requireUnique(
            tables.workoutSessions.mapNotNull { it.importFingerprint },
            "workout_sessions.importFingerprint",
            errors
        )
        requireUnique(
            tables.workoutSessions.mapNotNull { it.scheduledWorkoutId },
            "workout_sessions.scheduledWorkoutId",
            errors
        )
        requireUnique(tables.workoutSessionExercises.map { it.id }, "workout_session_exercises.id", errors)
        requireUnique(
            tables.workoutSessionExercises.map { it.sessionId to it.position },
            "workout_session_exercises.position",
            errors
        )
        requireUnique(
            tables.workoutSessionExerciseMuscles.map { it.sessionExerciseId to it.muscleGroup },
            "workout_session_exercise_muscles",
            errors
        )
        requireUnique(tables.workoutSessionSets.map { it.id }, "workout_session_sets.id", errors)
        requireUnique(
            tables.workoutSessionSets.map { it.sessionExerciseId to it.position },
            "workout_session_sets.position",
            errors
        )

        tables.weightMeasurements.forEach { requireIsoDate(it.date, "weight_measurements.date", errors) }
        tables.bodyMeasurements.forEach { row ->
            if (!row.type.matches(BODY_CODE)) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "body_measurements.type")
            }
            requireIsoDate(row.date, "body_measurements.date", errors)
            if (!row.value.isFinite()) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "body_measurements.value")
            }
            if (!row.source.matches(BODY_CODE)) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "body_measurements.source")
            }
            if (row.externalId != null && row.externalId.isBlank()) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "body_measurements.externalId")
            }
        }
        tables.scheduledWorkouts.forEach {
            requireIsoDate(it.scheduledDate, "scheduled_workouts.scheduledDate", errors)
            requireIsoDate(it.originalScheduledDate, "scheduled_workouts.originalScheduledDate", errors)
            if (it.templateName.isBlank()) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "scheduled_workouts.templateName")
            }
            validateScheduledOccurrence(it, errors)
        }
        requireUnique(
            tables.scheduledWorkouts.mapNotNull { row ->
                val activationId = row.activationId
                val slotId = row.slotId
                val nominalDate = row.nominalDate
                if (activationId == null || slotId == null || nominalDate == null) {
                    null
                } else {
                    Triple(activationId, slotId, nominalDate)
                }
            },
            "scheduled_workouts.occurrence",
            errors
        )
        tables.workoutSessions.forEach {
            requireIsoDate(it.workoutDate, "workout_sessions.workoutDate", errors)
            it.bodyWeightSourceDate?.let { date ->
                requireIsoDate(date, "workout_sessions.bodyWeightSourceDate", errors)
            }
        }

        tables.exercises.forEach { exercise ->
            requireEnum(exercise.category, ExerciseCategory.entries, "exercises.category", errors)
            requireEnum(exercise.movementPattern, MovementPattern.entries, "exercises.movementPattern", errors)
            requireEnum(exercise.measurementType, MeasurementType.entries, "exercises.measurementType", errors)
            requireEnum(exercise.resistanceBasis, ResistanceBasis.entries, "exercises.resistanceBasis", errors)
            requireEnum(
                exercise.weightInterpretation,
                WeightInterpretation.entries,
                "exercises.weightInterpretation",
                errors
            )
        }
        tables.exerciseMuscles.forEach { muscle ->
            requireEnum(muscle.muscleGroup, MuscleGroup.entries, "exercise_muscles.muscleGroup", errors)
            requireEnum(muscle.role, MuscleRole.entries, "exercise_muscles.role", errors)
        }
        tables.workoutTemplateSets.forEach { set ->
            requireEnum(set.loadKind, PlannedLoadKind.entries, "workout_template_sets.loadKind", errors)
        }
        tables.workoutSessions.forEach { session ->
            requireEnum(session.status, SessionStatus.entries, "workout_sessions.status", errors)
            requireEnum(
                session.bodyWeightSource,
                BodyWeightSource.entries,
                "workout_sessions.bodyWeightSource",
                errors
            )
        }
        tables.workoutSessionExercises.forEach { exercise ->
            requireEnum(exercise.category, ExerciseCategory.entries, "workout_session_exercises.category", errors)
            requireEnum(
                exercise.movementPattern,
                MovementPattern.entries,
                "workout_session_exercises.movementPattern",
                errors
            )
            requireEnum(
                exercise.measurementType,
                MeasurementType.entries,
                "workout_session_exercises.measurementType",
                errors
            )
            requireEnum(
                exercise.resistanceBasis,
                ResistanceBasis.entries,
                "workout_session_exercises.resistanceBasis",
                errors
            )
            requireEnum(
                exercise.weightInterpretation,
                WeightInterpretation.entries,
                "workout_session_exercises.weightInterpretation",
                errors
            )
            requireEnum(
                exercise.primaryMuscle,
                MuscleGroup.entries,
                "workout_session_exercises.primaryMuscle",
                errors
            )
        }
        tables.workoutSessionExerciseMuscles.forEach { muscle ->
            requireEnum(
                muscle.muscleGroup,
                MuscleGroup.entries,
                "workout_session_exercise_muscles.muscleGroup",
                errors
            )
            requireEnum(muscle.role, MuscleRole.entries, "workout_session_exercise_muscles.role", errors)
        }
        tables.workoutSessionSets.forEach { set ->
            requireEnum(set.plannedLoadKind, PlannedLoadKind.entries, "workout_session_sets.plannedLoadKind", errors)
            set.actualLoadKind?.let {
                requireEnum(it, PlannedLoadKind.entries, "workout_session_sets.actualLoadKind", errors)
            }
            requireEnum(set.status, SessionSetStatus.entries, "workout_session_sets.status", errors)
        }

        val exerciseIds = tables.exercises.map { it.id }.toSet()
        val templateIds = tables.workoutTemplates.map { it.id }.toSet()
        val templateExerciseIds = tables.workoutTemplateExercises.map { it.id }.toSet()
        val scheduledIds = tables.scheduledWorkouts.map { it.id }.toSet()
        val sessionIds = tables.workoutSessions.map { it.id }.toSet()
        val sessionExerciseIds = tables.workoutSessionExercises.map { it.id }.toSet()

        tables.exerciseMuscles.forEach { muscle ->
            if (muscle.exerciseId !in exerciseIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "exercise_muscles.exerciseId")
            }
        }
        tables.workoutTemplateExercises.forEach { row ->
            if (row.templateId !in templateIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_template_exercises.templateId")
            }
            if (row.exerciseId !in exerciseIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_template_exercises.exerciseId")
            }
        }
        tables.workoutTemplateSets.forEach { row ->
            if (row.templateExerciseId !in templateExerciseIds) {
                errors += AppBackupError(
                    AppBackupErrorCode.MissingRelation,
                    "workout_template_sets.templateExerciseId"
                )
            }
        }
        tables.scheduledWorkouts.forEach { row ->
            val templateId = row.templateId
            if (templateId != null && templateId !in templateIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "scheduled_workouts.templateId")
            }
        }
        if (tables.replacesScheduleDefinitions) {
            validateScheduleDefinitions(tables, templateIds, errors)
        }
        tables.workoutSessions.forEach { session ->
            val templateId = session.templateId
            if (templateId != null && templateId !in templateIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_sessions.templateId")
            }
            val scheduledId = session.scheduledWorkoutId
            if (scheduledId != null && scheduledId !in scheduledIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_sessions.scheduledWorkoutId")
            }
            val inProgress = session.status == SessionStatus.IN_PROGRESS.name
            val locked = session.activeLock == 1
            if (inProgress != locked || (session.activeLock != null && session.activeLock != 1)) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_sessions.activeLock")
            }
        }
        val activeLocks = tables.workoutSessions.count { it.activeLock == 1 }
        if (activeLocks > 1) {
            errors += AppBackupError(AppBackupErrorCode.DuplicateKey, "workout_sessions.activeLock")
        }
        tables.workoutSessionExercises.forEach { row ->
            if (row.sessionId !in sessionIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_session_exercises.sessionId")
            }
            if (row.exerciseId !in exerciseIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_session_exercises.exerciseId")
            }
        }
        tables.workoutSessionExerciseMuscles.forEach { row ->
            if (row.sessionExerciseId !in sessionExerciseIds) {
                errors += AppBackupError(
                    AppBackupErrorCode.MissingRelation,
                    "workout_session_exercise_muscles.sessionExerciseId"
                )
            }
        }
        tables.workoutSessionSets.forEach { row ->
            if (row.sessionExerciseId !in sessionExerciseIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_session_sets.sessionExerciseId")
            }
        }
        if (tables.replacesProgressPhotos) {
            requireUnique(tables.progressPhotos.map { it.id }, "progress_photos.id", errors)
            requireUnique(tables.progressPhotos.map { it.fileName }, "progress_photos.fileName", errors)
            if (tables.progressPhotos.size > AppBackupFormat.MAX_PROGRESS_PHOTOS) {
                errors += AppBackupError(AppBackupErrorCode.FileTooLarge, "progress_photos")
            }
            tables.progressPhotos.forEach { row ->
                requireIsoDate(row.date, "progress_photos.date", errors)
                if (!ProgressPhotoStore.isPortableFileName(row.fileName)) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_photos.fileName")
                }
                if (row.createdAt < 0 || row.updatedAt < 0) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_photos.timestamp")
                }
            }
        }
        if (tables.replacesAchievements) {
            requireUnique(
                tables.unlockedAchievements.map { it.achievementId },
                "unlocked_achievements.achievementId",
                errors
            )
            requireUnique(tables.progressEvents.map { it.id }, "progress_events.id", errors)
            requireUnique(tables.progressEvents.map { it.dedupeKey }, "progress_events.dedupeKey", errors)
            requireUnique(tables.achievementState.map { it.id }, "achievement_state.id", errors)
            if (tables.achievementState.size > 1) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "achievement_state")
            }
            tables.unlockedAchievements.forEach { row ->
                if (AchievementId.fromStorage(row.achievementId) == null) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "unlocked_achievements.achievementId")
                }
                if (row.unlockedAt < 0L) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "unlocked_achievements.unlockedAt")
                }
                if (row.celebratedAt != null && row.celebratedAt < 0L) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "unlocked_achievements.celebratedAt")
                }
                if (row.triggerClientWorkoutId != null && row.triggerClientWorkoutId.isBlank()) {
                    errors += AppBackupError(
                        AppBackupErrorCode.InvalidValue,
                        "unlocked_achievements.triggerClientWorkoutId"
                    )
                }
            }
            tables.progressEvents.forEach { row ->
                validateProgressEvent(row, errors)
            }
            tables.achievementState.forEach { row ->
                if (row.id != app.mymusclemap.data.local.AchievementStateEntity.SINGLETON_ID) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "achievement_state.id")
                }
                if (row.updatedAt < 0L) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "achievement_state.updatedAt")
                }
            }
        }
        if (tables.replacesTargetWeightGoals) {
            requireUnique(tables.targetWeightGoals.map { it.id }, "target_weight_goals.id", errors)
            val active = tables.targetWeightGoals.count { it.retiredAt == null }
            if (active > 1) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "target_weight_goals.active")
            }
            tables.targetWeightGoals.forEach { row ->
                if (!row.targetKg.isFinite() || row.createdAt < 0L || row.updatedAt < 0L) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "target_weight_goals")
                }
                if (row.baselineKg != null && !row.baselineKg.isFinite()) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "target_weight_goals.baselineKg")
                }
                if (row.direction != null && TargetWeightDirection.fromStorage(row.direction) == null) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "target_weight_goals.direction")
                }
                if (row.retiredAt != null && row.retiredAt < 0L) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "target_weight_goals.retiredAt")
                }
            }
        }
        return errors.distinct()
    }

    private fun validateScheduledOccurrence(
        row: app.mymusclemap.data.local.ScheduledWorkoutEntity,
        errors: MutableList<AppBackupError>
    ) {
        val linked = listOf(row.activationId, row.slotId, row.periodIndex)
        val present = linked.count { it != null }
        if (present != 0 && present != linked.size) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "scheduled_workouts.occurrence")
        }
        val materialized = present == linked.size
        if (materialized) {
            if (row.periodIndex != null && row.periodIndex < 0) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "scheduled_workouts.periodIndex")
            }
            val nominalDate = row.nominalDate
            if (nominalDate == null) {
                errors += AppBackupError(AppBackupErrorCode.MissingField, "scheduled_workouts.nominalDate")
            } else {
                requireIsoDate(nominalDate, "scheduled_workouts.nominalDate", errors)
            }
        } else if (row.nominalDate != null) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "scheduled_workouts.nominalDate")
        }
        row.entitlementSuspendedOn?.let { date ->
            requireIsoDate(date, "scheduled_workouts.entitlementSuspendedOn", errors)
        }
    }

    private fun validateScheduleDefinitions(
        tables: AppBackupTables,
        templateIds: Set<Long>,
        errors: MutableList<AppBackupError>
    ) {
        requireUnique(tables.workoutSchedules.map { it.id }, "workout_schedules.id", errors)
        requireUnique(tables.workoutScheduleSlots.map { it.id }, "workout_schedule_slots.id", errors)
        requireUnique(tables.workoutScheduleRevisions.map { it.id }, "workout_schedule_revisions.id", errors)
        requireUnique(
            tables.workoutScheduleRevisions.map { it.scheduleId to it.effectiveFrom },
            "workout_schedule_revisions.effectiveFrom",
            errors
        )
        requireUnique(tables.workoutSchedulePlacements.map { it.id }, "workout_schedule_placements.id", errors)
        requireUnique(
            tables.workoutSchedulePlacements.map { it.revisionId to it.slotId },
            "workout_schedule_placements.slot",
            errors
        )
        requireUnique(
            tables.workoutSchedulePlacements.map { Triple(it.revisionId, it.dayIndex, it.position) },
            "workout_schedule_placements.position",
            errors
        )
        requireUnique(tables.workoutScheduleActivations.map { it.id }, "workout_schedule_activations.id", errors)
        requireUnique(
            tables.workoutScheduleActivations.mapNotNull { it.openScheduleId },
            "workout_schedule_activations.openScheduleId",
            errors
        )
        requireUnique(
            tables.schedulingEntitlementLedger.map { it.id },
            "scheduling_entitlement_ledger.id",
            errors
        )
        if (tables.schedulingEntitlementLedger.size > 1) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "scheduling_entitlement_ledger")
        }
        tables.workoutSchedules.forEach { row ->
            if (row.name.isBlank() || row.createdAt < 0L || row.updatedAt < 0L) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedules")
            }
            if (row.deletedAt != null && row.deletedAt < 0L) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedules.deletedAt")
            }
        }
        val scheduleIds = tables.workoutSchedules.map { it.id }.toSet()
        tables.workoutScheduleSlots.forEach { row ->
            if (row.createdAt < 0L) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_slots.createdAt")
            }
            if (row.scheduleId !in scheduleIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_schedule_slots.scheduleId")
            }
        }
        val slotsById = tables.workoutScheduleSlots.associateBy { it.id }
        tables.workoutScheduleRevisions.forEach { row ->
            validateCycle(row.cycleMode, row.cycleLengthDays, "workout_schedule_revisions", errors)
            requireIsoDate(row.effectiveFrom, "workout_schedule_revisions.effectiveFrom", errors)
            if (row.scheduleId !in scheduleIds) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_schedule_revisions.scheduleId")
            }
        }
        val revisionsById = tables.workoutScheduleRevisions.associateBy { it.id }
        tables.workoutSchedulePlacements.forEach { row ->
            validatePlacement(row, revisionsById, slotsById, templateIds, errors)
        }
        val activationsById = tables.workoutScheduleActivations.associateBy { it.id }
        tables.workoutScheduleActivations.forEach { row ->
            validateActivation(row, scheduleIds, errors)
        }
        tables.schedulingEntitlementLedger.forEach { row ->
            validateLedger(row, errors)
        }
        tables.scheduledWorkouts.forEach { row ->
            val activationId = row.activationId ?: return@forEach
            val activation = activationsById[activationId]
            if (activation == null) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "scheduled_workouts.activationId")
                return@forEach
            }
            val slot = row.slotId?.let { slotsById[it] }
            if (slot == null) {
                errors += AppBackupError(AppBackupErrorCode.MissingRelation, "scheduled_workouts.slotId")
            } else if (slot.scheduleId != activation.scheduleId) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "scheduled_workouts.slotId")
            }
        }
    }

    private fun validatePlacement(
        row: WorkoutSchedulePlacementEntity,
        revisionsById: Map<Long, WorkoutScheduleRevisionEntity>,
        slotsById: Map<Long, app.mymusclemap.data.local.WorkoutScheduleSlotEntity>,
        templateIds: Set<Long>,
        errors: MutableList<AppBackupError>
    ) {
        if (row.templateName.isBlank() || row.position < 0 || row.dayIndex < 0) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_placements")
        }
        val templateId = row.templateId
        if (templateId != null && templateId !in templateIds) {
            errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_schedule_placements.templateId")
        }
        val revision = revisionsById[row.revisionId]
        if (revision == null) {
            errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_schedule_placements.revisionId")
        } else if (row.dayIndex !in 0 until revision.cycleLengthDays) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_placements.dayIndex")
        }
        val slot = slotsById[row.slotId]
        if (slot == null) {
            errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_schedule_placements.slotId")
        } else if (revision != null && slot.scheduleId != revision.scheduleId) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_placements.slotId")
        }
    }

    private fun validateActivation(
        row: WorkoutScheduleActivationEntity,
        scheduleIds: Set<Long>,
        errors: MutableList<AppBackupError>
    ) {
        validateCycle(row.cycleMode, row.cycleLengthDays, "workout_schedule_activations", errors)
        requireIsoDate(row.startsOn, "workout_schedule_activations.startsOn", errors)
        if (row.createdAt < 0L) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_activations.createdAt")
        }
        if (row.scheduleId !in scheduleIds) {
            errors += AppBackupError(AppBackupErrorCode.MissingRelation, "workout_schedule_activations.scheduleId")
        }
        val startsOn = runCatching { LocalDate.parse(row.startsOn) }.getOrNull()
        row.plannedEndsOn?.let { date ->
            requireIsoDate(date, "workout_schedule_activations.plannedEndsOn", errors)
            val parsed = runCatching { LocalDate.parse(date) }.getOrNull()
            if (startsOn != null && parsed != null && parsed < startsOn) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_activations.plannedEndsOn")
            }
        }
        val open = row.stoppedOn == null
        if (open) {
            if (row.stopReason != null || row.openScheduleId != row.scheduleId) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_activations.openScheduleId")
            }
        } else {
            if (row.openScheduleId != null) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_activations.openScheduleId")
            }
            val reason = row.stopReason
            if (reason == null) {
                errors += AppBackupError(AppBackupErrorCode.MissingField, "workout_schedule_activations.stopReason")
            } else {
                requireEnum(reason, ScheduleStopReason.entries, "workout_schedule_activations.stopReason", errors)
            }
            val stoppedOn = row.stoppedOn
            if (stoppedOn != null) {
                requireIsoDate(stoppedOn, "workout_schedule_activations.stoppedOn", errors)
                val parsed = runCatching { LocalDate.parse(stoppedOn) }.getOrNull()
                if (startsOn != null && parsed != null && parsed < startsOn) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_schedule_activations.stoppedOn")
                }
            }
        }
    }

    private fun validateLedger(
        row: SchedulingEntitlementLedgerEntity,
        errors: MutableList<AppBackupError>
    ) {
        if (row.id != SchedulingEntitlementLedgerEntity.SINGLETON_ID) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "scheduling_entitlement_ledger.id")
        }
        if (row.horizonUntilEpochMillis != null && row.horizonUntilEpochMillis < 0L) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "scheduling_entitlement_ledger.horizonUntilEpochMillis")
        }
        if (row.lastReconciledAtEpochMillis != null && row.lastReconciledAtEpochMillis < 0L) {
            errors += AppBackupError(
                AppBackupErrorCode.InvalidValue,
                "scheduling_entitlement_ledger.lastReconciledAtEpochMillis"
            )
        }
    }

    private fun validateCycle(
        mode: String,
        lengthDays: Int,
        field: String,
        errors: MutableList<AppBackupError>
    ) {
        val parsed = ScheduleCycleMode.entries.firstOrNull { it.name == mode }
        if (parsed == null || !parsed.acceptsLength(lengthDays)) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "$field.cycle")
        }
    }

    private fun validateProgressEvent(row: ProgressEventEntity, errors: MutableList<AppBackupError>) {
        val kind = ProgressEventKind.fromStorage(row.kind)
        if (kind == null) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events.kind")
            return
        }
        if (row.dedupeKey.isBlank() || row.payload.isBlank() || row.occurredAt < 0L) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events")
        }
        if (row.celebratedAt != null && row.celebratedAt < 0L) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events.celebratedAt")
        }
        if (row.triggerClientWorkoutId != null && row.triggerClientWorkoutId.isBlank()) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events.triggerClientWorkoutId")
        }
        when (kind) {
            ProgressEventKind.HISTORY_RECOGNIZED -> {
                if (row.dedupeKey != WeeklyGoalCompletionEvaluator.HISTORY_RECOGNIZED_KEY) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events.dedupeKey")
                }
                val count = row.payload.toIntOrNull()
                if (count == null || count <= 0) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events.payload")
                }
            }
            ProgressEventKind.WEEKLY_GOAL_COMPLETED -> {
                if (WeeklyGoalCompletionEvaluator.weekStartFromKey(row.dedupeKey) == null ||
                    WeeklyGoalCompletionEvaluator.parsePayload(row.payload) == null
                ) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events.dedupeKey")
                }
            }
            ProgressEventKind.WEIGHT_GOAL_MILESTONE -> {
                val milestone = WeightMilestone.fromPayload(row.payload)
                val goalId = TargetWeightProgressEvaluator.goalIdFromKey(row.dedupeKey)
                val suffix = row.dedupeKey.substringAfterLast(':')
                if (milestone == null || goalId == null || milestone.keySuffix != suffix) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events.dedupeKey")
                }
            }
            ProgressEventKind.JOURNEY_MARKER -> {
                if (row.dedupeKey != JourneyEvaluator.MONTHLY_REPORT_KEY ||
                    row.payload != JourneyEvaluator.MONTHLY_REPORT_PAYLOAD
                ) {
                    errors += AppBackupError(AppBackupErrorCode.InvalidValue, "progress_events.dedupeKey")
                }
            }
        }
    }

    private fun validateWeeklyGoal(row: WeeklyWorkoutGoalEntity, errors: MutableList<AppBackupError>) {
        val date = runCatching { LocalDate.parse(row.effectiveWeekStart) }.getOrNull()
        if (date == null || date.dayOfWeek != DayOfWeek.MONDAY) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "weekly_workout_goals.effectiveWeekStart")
        }
        val workouts = row.workoutsPerWeek
        if (workouts != null && workouts !in WeeklyGoalLogic.MIN_GOAL..WeeklyGoalLogic.MAX_GOAL) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "weekly_workout_goals.workoutsPerWeek")
        }
        if (workouts == null && row.graceWeek) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "weekly_workout_goals.graceWeek")
        }
    }

    private fun requireIsoDate(value: String, field: String, errors: MutableList<AppBackupError>) {
        try {
            LocalDate.parse(value)
        } catch (_: DateTimeParseException) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, field)
        } catch (_: DateTimeException) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, field)
        }
    }

    private fun <E : Enum<E>> requireEnum(
        value: String,
        entries: List<E>,
        field: String,
        errors: MutableList<AppBackupError>
    ) {
        if (entries.none { it.name == value }) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, field)
        }
    }

    private fun <T> requireUnique(values: List<T>, field: String, errors: MutableList<AppBackupError>) {
        if (values.size != values.toSet().size) {
            errors += AppBackupError(AppBackupErrorCode.DuplicateKey, field)
        }
    }
}
