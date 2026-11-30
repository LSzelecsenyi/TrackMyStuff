package app.mymusclemap.data.appbackup

import app.mymusclemap.domain.entitlement.FreeAccessPhase
import app.mymusclemap.domain.entitlement.FreeAccessState
import app.mymusclemap.data.local.AchievementStateEntity
import app.mymusclemap.data.local.BodyMeasurementEntity
import app.mymusclemap.data.local.ExerciseEntity
import app.mymusclemap.data.local.ExerciseMuscleEntity
import app.mymusclemap.data.local.ProgressEventEntity
import app.mymusclemap.data.local.ProgressPhotoEntity
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.SchedulingEntitlementLedgerEntity
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.TargetWeightGoalEntity
import app.mymusclemap.data.local.UnlockedAchievementEntity
import app.mymusclemap.data.local.WeightMeasurementEntity
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.data.local.WorkoutSessionExerciseEntity
import app.mymusclemap.data.local.WorkoutSessionExerciseMuscleEntity
import app.mymusclemap.data.local.WorkoutSessionSetEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.data.local.WorkoutTemplateExerciseEntity
import app.mymusclemap.data.local.WeeklyWorkoutGoalEntity
import app.mymusclemap.data.local.WorkoutTemplateSetEntity
import app.mymusclemap.domain.exercise.ExerciseEnumCodec
import app.mymusclemap.domain.exercise.StarterCatalog
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.time.DateTimeException
import java.time.Instant
import java.time.format.DateTimeParseException

object AppBackupJson {
    fun encode(snapshot: AppBackupSnapshot): String {
        val root = JSONObject()
        root.put("format", AppBackupFormat.FORMAT)
        root.put("formatVersion", snapshot.formatVersion)
        root.put("schemaVersion", snapshot.schemaVersion)
        root.put("exportedAt", snapshot.exportedAt.toString())
        val source = snapshot.source
        if (source != null) {
            root.put(
                "source",
                JSONObject()
                    .put("applicationId", source.applicationId)
                    .put("versionName", source.versionName)
            )
        }
        val tables = JSONObject()
        tables.put(
            AppBackupFormat.TABLE_WEIGHT_MEASUREMENTS,
            JSONArray().also { array ->
                snapshot.tables.weightMeasurements.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("date", row.date)
                            .put("weightKg", row.weightKg)
                            .put("createdAt", row.createdAt)
                            .put("updatedAt", row.updatedAt)
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_BODY_MEASUREMENTS,
            JSONArray().also { array ->
                snapshot.tables.bodyMeasurements.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("type", row.type)
                            .put("date", row.date)
                            .put("value", row.value)
                            .put("source", row.source)
                            .put("externalId", nullable(row.externalId))
                            .put("createdAt", row.createdAt)
                            .put("updatedAt", row.updatedAt)
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WEEKLY_WORKOUT_GOALS,
            JSONArray().also { array ->
                snapshot.tables.weeklyWorkoutGoals.sortedBy { it.effectiveWeekStart }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("effectiveWeekStart", row.effectiveWeekStart)
                            .put("workoutsPerWeek", nullable(row.workoutsPerWeek))
                            .put("graceWeek", row.graceWeek)
                            .put("createdAt", row.createdAt)
                            .put("updatedAt", row.updatedAt)
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_EXERCISES,
            JSONArray().also { array ->
                snapshot.tables.exercises.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("name", row.name)
                            .put("normalizedName", row.normalizedName)
                            .put("category", row.category)
                            .put("movementPattern", row.movementPattern)
                            .put("measurementType", row.measurementType)
                            .put("resistanceBasis", row.resistanceBasis)
                            .put("weightInterpretation", row.weightInterpretation)
                            .put("notes", nullable(row.notes))
                            .put("archived", row.archived)
                            .put("custom", row.custom)
                            .apply {
                                if (row.catalogKey != null) {
                                    put("catalogKey", row.catalogKey)
                                }
                            }
                            .put("createdAt", row.createdAt)
                            .put("updatedAt", row.updatedAt)
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_EXERCISE_MUSCLES,
            JSONArray().also { array ->
                snapshot.tables.exerciseMuscles
                    .sortedWith(
                        compareBy(
                            { it.exerciseId },
                            { ExerciseEnumCodec.canonicalMuscleName(it.muscleGroup) }
                        )
                    )
                    .forEach { row ->
                        array.put(
                            JSONObject()
                                .put("exerciseId", row.exerciseId)
                                .put("muscleGroup", ExerciseEnumCodec.canonicalMuscleName(row.muscleGroup))
                                .put("role", row.role)
                        )
                    }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_TEMPLATES,
            JSONArray().also { array ->
                snapshot.tables.workoutTemplates.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("name", row.name)
                            .put("normalizedName", row.normalizedName)
                            .put("notes", nullable(row.notes))
                            .put("archived", row.archived)
                            .put("createdAt", row.createdAt)
                            .put("updatedAt", row.updatedAt)
                            .apply {
                                if (row.restProgressionMode != "STRICT") {
                                    put("restProgressionMode", row.restProgressionMode)
                                }
                            }
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_TEMPLATE_EXERCISES,
            JSONArray().also { array ->
                snapshot.tables.workoutTemplateExercises.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("templateId", row.templateId)
                            .put("exerciseId", row.exerciseId)
                            .put("position", row.position)
                            .put("notes", nullable(row.notes))
                            .put("createdAt", row.createdAt)
                            .apply {
                                if (row.restSeconds != null) put("restSeconds", row.restSeconds)
                            }
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_TEMPLATE_SETS,
            JSONArray().also { array ->
                snapshot.tables.workoutTemplateSets.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("templateExerciseId", row.templateExerciseId)
                            .put("position", row.position)
                            .put("minReps", nullable(row.minReps))
                            .put("maxReps", nullable(row.maxReps))
                            .put("loadKind", row.loadKind)
                            .put("weightKg", nullable(row.weightKg))
                            .put("durationSeconds", nullable(row.durationSeconds))
                            .put("distanceMeters", nullable(row.distanceMeters))
                            .apply {
                                if (row.restSeconds != null) put("restSeconds", row.restSeconds)
                                if (row.timedWork) put("timedWork", true)
                            }
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_SCHEDULED_WORKOUTS,
            JSONArray().also { array ->
                snapshot.tables.scheduledWorkouts.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("scheduledDate", row.scheduledDate)
                            .put("originalScheduledDate", row.originalScheduledDate)
                            .put("templateId", nullable(row.templateId))
                            .put("templateName", row.templateName)
                            .put("createdAt", row.createdAt)
                            .put("cancelledAt", nullable(row.cancelledAt))
                            .apply {
                                if (snapshot.schemaVersion >= AppBackupFormat.ARCHIVE_SCHEDULE_SCHEMA_VERSION) {
                                    put("activationId", nullable(row.activationId))
                                    put("slotId", nullable(row.slotId))
                                    put("periodIndex", nullable(row.periodIndex))
                                    put("nominalDate", nullable(row.nominalDate))
                                    put("entitlementSuspendedOn", nullable(row.entitlementSuspendedOn))
                                }
                            }
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SESSIONS,
            JSONArray().also { array ->
                snapshot.tables.workoutSessions.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("templateId", nullable(row.templateId))
                            .put("templateName", row.templateName)
                            .put("status", row.status)
                            .put("workoutDate", row.workoutDate)
                            .put("startedAt", row.startedAt)
                            .put("finishedAt", nullable(row.finishedAt))
                            .put("abandonedAt", nullable(row.abandonedAt))
                            .put("notes", nullable(row.notes))
                            .put("bodyWeightKg", nullable(row.bodyWeightKg))
                            .put("bodyWeightSource", row.bodyWeightSource)
                            .put("bodyWeightSourceDate", nullable(row.bodyWeightSourceDate))
                            .put("createdAt", row.createdAt)
                            .put("updatedAt", row.updatedAt)
                            .put("activeLock", nullable(row.activeLock))
                            .put("importFingerprint", nullable(row.importFingerprint))
                            .put("scheduledWorkoutId", nullable(row.scheduledWorkoutId))
                            .put("clientWorkoutId", row.clientWorkoutId)
                            .put("planProgressionApplied", row.planProgressionApplied)
                            .apply {
                                if (row.restProgressionMode != "STRICT") {
                                    put("restProgressionMode", row.restProgressionMode)
                                }
                                if (row.restPhase != null) put("restPhase", row.restPhase)
                                if (row.restOriginSetId != null) put("restOriginSetId", row.restOriginSetId)
                                if (row.restNextSetId != null) put("restNextSetId", row.restNextSetId)
                                if (row.restAnchorElapsedRealtimeMillis != null) {
                                    put("restAnchorElapsedRealtimeMillis", row.restAnchorElapsedRealtimeMillis)
                                }
                                if (row.restDeadlineElapsedRealtimeMillis != null) {
                                    put("restDeadlineElapsedRealtimeMillis", row.restDeadlineElapsedRealtimeMillis)
                                }
                                if (row.restDeadlineWallClockMillis != null) {
                                    put("restDeadlineWallClockMillis", row.restDeadlineWallClockMillis)
                                }
                                if (row.restDurationMillis != null) put("restDurationMillis", row.restDurationMillis)
                                if (row.restGeneration != 0L) put("restGeneration", row.restGeneration)
                                if (row.workPhase != null) put("workPhase", row.workPhase)
                                if (row.workSetId != null) put("workSetId", row.workSetId)
                                if (row.workTargetMillis != null) put("workTargetMillis", row.workTargetMillis)
                                if (row.workElapsedActiveMillis != null) {
                                    put("workElapsedActiveMillis", row.workElapsedActiveMillis)
                                }
                                if (row.workAnchorElapsedRealtimeMillis != null) {
                                    put("workAnchorElapsedRealtimeMillis", row.workAnchorElapsedRealtimeMillis)
                                }
                                if (row.workDeadlineElapsedRealtimeMillis != null) {
                                    put("workDeadlineElapsedRealtimeMillis", row.workDeadlineElapsedRealtimeMillis)
                                }
                                if (row.workDeadlineWallClockMillis != null) {
                                    put("workDeadlineWallClockMillis", row.workDeadlineWallClockMillis)
                                }
                                if (row.workGeneration != 0L) put("workGeneration", row.workGeneration)
                            }
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SESSION_EXERCISES,
            JSONArray().also { array ->
                snapshot.tables.workoutSessionExercises.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("sessionId", row.sessionId)
                            .put("exerciseId", row.exerciseId)
                            .put("position", row.position)
                            .put("name", row.name)
                            .put("category", row.category)
                            .put("movementPattern", row.movementPattern)
                            .put("measurementType", row.measurementType)
                            .put("resistanceBasis", row.resistanceBasis)
                            .put("weightInterpretation", row.weightInterpretation)
                            .put("primaryMuscle", ExerciseEnumCodec.canonicalMuscleName(row.primaryMuscle))
                            .put("notes", nullable(row.notes))
                            .put("addedDuringWorkout", row.addedDuringWorkout)
                            .put("sourceTemplateExerciseId", nullable(row.sourceTemplateExerciseId))
                            .apply {
                                if (row.restSeconds != null) put("restSeconds", row.restSeconds)
                            }
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SESSION_EXERCISE_MUSCLES,
            JSONArray().also { array ->
                snapshot.tables.workoutSessionExerciseMuscles
                    .sortedWith(
                        compareBy(
                            { it.sessionExerciseId },
                            { ExerciseEnumCodec.canonicalMuscleName(it.muscleGroup) }
                        )
                    )
                    .forEach { row ->
                        array.put(
                            JSONObject()
                                .put("sessionExerciseId", row.sessionExerciseId)
                                .put("muscleGroup", ExerciseEnumCodec.canonicalMuscleName(row.muscleGroup))
                                .put("role", row.role)
                        )
                    }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SESSION_SETS,
            JSONArray().also { array ->
                snapshot.tables.workoutSessionSets.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("sessionExerciseId", row.sessionExerciseId)
                            .put("position", row.position)
                            .put("plannedMinReps", nullable(row.plannedMinReps))
                            .put("plannedMaxReps", nullable(row.plannedMaxReps))
                            .put("plannedLoadKind", row.plannedLoadKind)
                            .put("plannedWeightKg", nullable(row.plannedWeightKg))
                            .put("plannedDurationSeconds", nullable(row.plannedDurationSeconds))
                            .put("plannedDistanceMeters", nullable(row.plannedDistanceMeters))
                            .put("actualReps", nullable(row.actualReps))
                            .put("actualLoadKind", nullable(row.actualLoadKind))
                            .put("actualWeightKg", nullable(row.actualWeightKg))
                            .put("actualDurationSeconds", nullable(row.actualDurationSeconds))
                            .put("actualDistanceMeters", nullable(row.actualDistanceMeters))
                            .put("status", row.status)
                            .put("completedAt", nullable(row.completedAt))
                            .put("addedDuringWorkout", row.addedDuringWorkout)
                            .put("sourceTemplateSetId", nullable(row.sourceTemplateSetId))
                            .apply {
                                if (row.restSeconds != null) put("restSeconds", row.restSeconds)
                                if (row.timedWork) put("timedWork", true)
                            }
                    )
                }
            }
        )
        if (snapshot.schemaVersion >= AppBackupFormat.ARCHIVE_PHOTO_SCHEMA_VERSION) {
            tables.put(
                AppBackupFormat.TABLE_PROGRESS_PHOTOS,
                JSONArray().also { array ->
                    snapshot.tables.progressPhotos.sortedBy { it.id }.forEach { row ->
                        array.put(
                            JSONObject()
                                .put("id", row.id)
                                .put("date", row.date)
                                .put("fileName", row.fileName)
                                .put("createdAt", row.createdAt)
                                .put("updatedAt", row.updatedAt)
                                .apply {
                                    if (snapshot.schemaVersion >= AppBackupFormat.ARCHIVE_PHOTO_SOURCE_SCHEMA_VERSION) {
                                        row.sourceUri?.let { put("sourceUri", it) }
                                        row.sourceFingerprint?.let { put("sourceFingerprint", it) }
                                    }
                                }
                        )
                    }
                }
            )
        }
        if (snapshot.schemaVersion >= AppBackupFormat.ARCHIVE_ACHIEVEMENT_SCHEMA_VERSION) {
            tables.put(
                AppBackupFormat.TABLE_UNLOCKED_ACHIEVEMENTS,
                JSONArray().also { array ->
                    snapshot.tables.unlockedAchievements.sortedBy { it.achievementId }.forEach { row ->
                        array.put(
                            JSONObject()
                                .put("achievementId", row.achievementId)
                                .put("unlockedAt", row.unlockedAt)
                                .put("celebratedAt", nullable(row.celebratedAt))
                                .put("triggerClientWorkoutId", nullable(row.triggerClientWorkoutId))
                        )
                    }
                }
            )
            tables.put(
                AppBackupFormat.TABLE_PROGRESS_EVENTS,
                JSONArray().also { array ->
                    snapshot.tables.progressEvents.sortedBy { it.id }.forEach { row ->
                        array.put(
                            JSONObject()
                                .put("id", row.id)
                                .put("dedupeKey", row.dedupeKey)
                                .put("kind", row.kind)
                                .put("payload", row.payload)
                                .put("occurredAt", row.occurredAt)
                                .put("celebratedAt", nullable(row.celebratedAt))
                                .put("triggerClientWorkoutId", nullable(row.triggerClientWorkoutId))
                        )
                    }
                }
            )
            tables.put(
                AppBackupFormat.TABLE_ACHIEVEMENT_STATE,
                JSONArray().also { array ->
                    snapshot.tables.achievementState.sortedBy { it.id }.forEach { row ->
                        array.put(
                            JSONObject()
                                .put("id", row.id)
                                .put("initialized", row.initialized)
                                .put("updatedAt", row.updatedAt)
                        )
                    }
                }
            )
        }
        if (snapshot.schemaVersion >= AppBackupFormat.ARCHIVE_DATA_SCHEMA_VERSION) {
            tables.put(
                AppBackupFormat.TABLE_TARGET_WEIGHT_GOALS,
                JSONArray().also { array ->
                    snapshot.tables.targetWeightGoals.sortedBy { it.id }.forEach { row ->
                        array.put(
                            JSONObject()
                                .put("id", row.id)
                                .put("targetKg", row.targetKg)
                                .put("baselineKg", nullable(row.baselineKg))
                                .put("direction", nullable(row.direction))
                                .put("createdAt", row.createdAt)
                                .put("updatedAt", row.updatedAt)
                                .put("retiredAt", nullable(row.retiredAt))
                        )
                    }
                }
            )
        }
        if (snapshot.schemaVersion >= AppBackupFormat.ARCHIVE_SCHEDULE_SCHEMA_VERSION) {
            putScheduleTables(tables, snapshot)
        }
        snapshot.tables.freeAccess?.let { access ->
            tables.put(
                AppBackupFormat.TABLE_FREE_ACCESS,
                JSONObject()
                    .put("periodId", access.periodId)
                    .put("lastKnownPro", access.lastKnownPro ?: JSONObject.NULL)
                    .put("phase", access.phase.name)
                    .put("planIds", JSONArray(access.selectedPlanIds.sorted()))
                    .put("exerciseIds", JSONArray(access.selectedCustomExerciseIds.sorted()))
                    .put("releasedExerciseIds", JSONArray(access.releasedCustomExerciseIds.sorted()))
                    .put("knownExerciseIds", JSONArray(access.knownCustomExerciseIds.sorted()))
                    .put("catalogCaptured", access.catalogCaptured)
            )
        }
        root.put("tables", tables)
        val settings = JSONObject()
        snapshot.settings.toSortedMap().forEach { (key, value) ->
            settings.put(key, value)
        }
        root.put("settings", settings)
        return root.toString(2) + "\n"
    }

    private fun putScheduleTables(tables: JSONObject, snapshot: AppBackupSnapshot) {
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SCHEDULES,
            JSONArray().also { array ->
                snapshot.tables.workoutSchedules.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("name", row.name)
                            .put("createdAt", row.createdAt)
                            .put("updatedAt", row.updatedAt)
                            .put("deletedAt", nullable(row.deletedAt))
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SCHEDULE_SLOTS,
            JSONArray().also { array ->
                snapshot.tables.workoutScheduleSlots.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("scheduleId", row.scheduleId)
                            .put("createdAt", row.createdAt)
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SCHEDULE_REVISIONS,
            JSONArray().also { array ->
                snapshot.tables.workoutScheduleRevisions.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("scheduleId", row.scheduleId)
                            .put("effectiveFrom", row.effectiveFrom)
                            .put("cycleMode", row.cycleMode)
                            .put("cycleLengthDays", row.cycleLengthDays)
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SCHEDULE_PLACEMENTS,
            JSONArray().also { array ->
                snapshot.tables.workoutSchedulePlacements.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("revisionId", row.revisionId)
                            .put("slotId", row.slotId)
                            .put("dayIndex", row.dayIndex)
                            .put("position", row.position)
                            .put("templateId", nullable(row.templateId))
                            .put("templateName", row.templateName)
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_WORKOUT_SCHEDULE_ACTIVATIONS,
            JSONArray().also { array ->
                snapshot.tables.workoutScheduleActivations.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("scheduleId", row.scheduleId)
                            .put("startsOn", row.startsOn)
                            .put("plannedEndsOn", nullable(row.plannedEndsOn))
                            .put("stoppedOn", nullable(row.stoppedOn))
                            .put("stopReason", nullable(row.stopReason))
                            .put("cycleMode", row.cycleMode)
                            .put("cycleLengthDays", row.cycleLengthDays)
                            .put("createdAt", row.createdAt)
                            .put("openScheduleId", nullable(row.openScheduleId))
                    )
                }
            }
        )
        tables.put(
            AppBackupFormat.TABLE_SCHEDULING_ENTITLEMENT_LEDGER,
            JSONArray().also { array ->
                snapshot.tables.schedulingEntitlementLedger.sortedBy { it.id }.forEach { row ->
                    array.put(
                        JSONObject()
                            .put("id", row.id)
                            .put("openEnded", row.openEnded)
                            .put("horizonUntilEpochMillis", nullable(row.horizonUntilEpochMillis))
                            .put("lastReconciledAtEpochMillis", nullable(row.lastReconciledAtEpochMillis))
                    )
                }
            }
        )
    }

    fun parse(bytes: ByteArray): AppBackupParseResult {
        if (bytes.size > AppBackupFormat.MAX_UTF8_BYTES) {
            return AppBackupParseResult.Failure(
                listOf(AppBackupError(AppBackupErrorCode.FileTooLarge, bytes.size.toString()))
            )
        }
        val text = decodeUtf8(bytes) ?: return AppBackupParseResult.Failure(
            listOf(AppBackupError(AppBackupErrorCode.InvalidJson, "utf8"))
        )
        return parse(text)
    }

    fun parse(
        content: String,
        maxSchemaVersion: Int = AppBackupFormat.SCHEMA_VERSION
    ): AppBackupParseResult {
        val text = content.removePrefix("\uFEFF")
        if (text.isBlank()) {
            return AppBackupParseResult.Failure(listOf(AppBackupError(AppBackupErrorCode.EmptyFile)))
        }
        val utf8Size = text.toByteArray(StandardCharsets.UTF_8).size
        if (utf8Size > AppBackupFormat.MAX_UTF8_BYTES) {
            return AppBackupParseResult.Failure(
                listOf(AppBackupError(AppBackupErrorCode.FileTooLarge, utf8Size.toString()))
            )
        }
        val root = try {
            JSONObject(text)
        } catch (_: JSONException) {
            return AppBackupParseResult.Failure(listOf(AppBackupError(AppBackupErrorCode.InvalidJson)))
        }
        val errors = mutableListOf<AppBackupError>()
        val format = root.optionalString("format")
        if (format == null) {
            errors += AppBackupError(AppBackupErrorCode.MissingField, "format")
        } else if (format != AppBackupFormat.FORMAT) {
            errors += AppBackupError(AppBackupErrorCode.InvalidFormat, format)
        }
        val formatVersion = root.optionalInt("formatVersion")
        if (formatVersion == null) {
            errors += AppBackupError(AppBackupErrorCode.MissingField, "formatVersion")
        } else if (formatVersion != AppBackupFormat.FORMAT_VERSION) {
            errors += AppBackupError(
                AppBackupErrorCode.UnsupportedFormatVersion,
                formatVersion.toString()
            )
        }
        val schemaVersion = root.optionalInt("schemaVersion")
        if (schemaVersion == null) {
            errors += AppBackupError(AppBackupErrorCode.MissingField, "schemaVersion")
        } else if (schemaVersion !in AppBackupFormat.MIN_SUPPORTED_SCHEMA_VERSION..maxSchemaVersion) {
            errors += AppBackupError(
                AppBackupErrorCode.UnsupportedSchemaVersion,
                schemaVersion.toString()
            )
        }
        val exportedAtRaw = root.optionalString("exportedAt")
        val exportedAt = if (exportedAtRaw == null) {
            errors += AppBackupError(AppBackupErrorCode.MissingField, "exportedAt")
            null
        } else {
            try {
                Instant.parse(exportedAtRaw)
            } catch (_: DateTimeParseException) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "exportedAt")
                null
            } catch (_: DateTimeException) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "exportedAt")
                null
            }
        }
        val source = parseSource(root, errors)
        val tablesObject = root.optionalObject("tables")
        if (tablesObject == null) {
            errors += AppBackupError(AppBackupErrorCode.MissingField, "tables")
        }
        val settingsObject = root.optionalObject("settings")
        if (settingsObject == null) {
            errors += AppBackupError(AppBackupErrorCode.MissingField, "settings")
        }
        if (errors.isNotEmpty() || tablesObject == null || settingsObject == null || exportedAt == null) {
            return AppBackupParseResult.Failure(errors)
        }
        AppBackupFormat.TABLE_NAMES.forEach { name ->
            if (!tablesObject.has(name) || tablesObject.isNull(name)) {
                errors += AppBackupError(AppBackupErrorCode.MissingField, "tables.$name")
            } else if (tablesObject.opt(name) !is JSONArray) {
                errors += AppBackupError(AppBackupErrorCode.InvalidType, "tables.$name")
            }
        }
        val version = schemaVersion!!
        val replacesProgressPhotos = version >= AppBackupFormat.ARCHIVE_PHOTO_SCHEMA_VERSION
        val replacesAchievements = version >= AppBackupFormat.ARCHIVE_ACHIEVEMENT_SCHEMA_VERSION
        val replacesTargetWeightGoals = version >= AppBackupFormat.ARCHIVE_DATA_SCHEMA_VERSION
        if (replacesProgressPhotos) {
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_PROGRESS_PHOTOS, errors)
        }
        if (replacesAchievements) {
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_UNLOCKED_ACHIEVEMENTS, errors)
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_PROGRESS_EVENTS, errors)
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_ACHIEVEMENT_STATE, errors)
        }
        if (replacesTargetWeightGoals) {
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_TARGET_WEIGHT_GOALS, errors)
        }
        val replacesScheduleDefinitions = version >= AppBackupFormat.ARCHIVE_SCHEDULE_SCHEMA_VERSION
        if (replacesScheduleDefinitions) {
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULES, errors)
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULE_SLOTS, errors)
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULE_REVISIONS, errors)
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULE_PLACEMENTS, errors)
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULE_ACTIVATIONS, errors)
            requireJsonArray(tablesObject, AppBackupFormat.TABLE_SCHEDULING_ENTITLEMENT_LEDGER, errors)
        }
        if (errors.isNotEmpty()) {
            return AppBackupParseResult.Failure(errors)
        }
        val parsedTables = AppBackupTables(
            weightMeasurements = parseArray(tablesObject, AppBackupFormat.TABLE_WEIGHT_MEASUREMENTS, errors) {
                parseWeight(it, errors)
            },
            bodyMeasurements = parseOptionalBodyMeasurements(tablesObject, errors),
            weeklyWorkoutGoals = parseOptionalWeeklyGoals(tablesObject, errors),
            exercises = parseArray(tablesObject, AppBackupFormat.TABLE_EXERCISES, errors) {
                parseExercise(it, errors)
            },
            exerciseMuscles = parseArray(tablesObject, AppBackupFormat.TABLE_EXERCISE_MUSCLES, errors) {
                parseExerciseMuscle(it, errors)
            },
            workoutTemplates = parseArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_TEMPLATES, errors) {
                parseTemplate(it, errors)
            },
            workoutTemplateExercises = parseArray(
                tablesObject,
                AppBackupFormat.TABLE_WORKOUT_TEMPLATE_EXERCISES,
                errors
            ) { parseTemplateExercise(it, errors) },
            workoutTemplateSets = parseArray(
                tablesObject,
                AppBackupFormat.TABLE_WORKOUT_TEMPLATE_SETS,
                errors
            ) { parseTemplateSet(it, errors) },
            scheduledWorkouts = parseArray(
                tablesObject,
                AppBackupFormat.TABLE_SCHEDULED_WORKOUTS,
                errors
            ) { parseScheduled(it, errors) },
            workoutSessions = parseArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SESSIONS, errors) {
                parseSession(it, errors)
            },
            workoutSessionExercises = parseArray(
                tablesObject,
                AppBackupFormat.TABLE_WORKOUT_SESSION_EXERCISES,
                errors
            ) { parseSessionExercise(it, errors) },
            workoutSessionExerciseMuscles = parseArray(
                tablesObject,
                AppBackupFormat.TABLE_WORKOUT_SESSION_EXERCISE_MUSCLES,
                errors
            ) { parseSessionMuscle(it, errors) },
            workoutSessionSets = parseArray(
                tablesObject,
                AppBackupFormat.TABLE_WORKOUT_SESSION_SETS,
                errors
            ) { parseSessionSet(it, errors) },
            progressPhotos = if (replacesProgressPhotos) {
                parseArray(tablesObject, AppBackupFormat.TABLE_PROGRESS_PHOTOS, errors) {
                    parseProgressPhoto(it, errors)
                }
            } else {
                emptyList()
            },
            replacesProgressPhotos = replacesProgressPhotos,
            unlockedAchievements = if (replacesAchievements) {
                parseArray(tablesObject, AppBackupFormat.TABLE_UNLOCKED_ACHIEVEMENTS, errors) {
                    parseUnlockedAchievement(it, errors)
                }
            } else {
                emptyList()
            },
            progressEvents = if (replacesAchievements) {
                parseArray(tablesObject, AppBackupFormat.TABLE_PROGRESS_EVENTS, errors) {
                    parseProgressEvent(it, errors)
                }
            } else {
                emptyList()
            },
            achievementState = if (replacesAchievements) {
                parseArray(tablesObject, AppBackupFormat.TABLE_ACHIEVEMENT_STATE, errors) {
                    parseAchievementState(it, errors)
                }
            } else {
                emptyList()
            },
            replacesAchievements = replacesAchievements,
            targetWeightGoals = if (replacesTargetWeightGoals) {
                parseArray(tablesObject, AppBackupFormat.TABLE_TARGET_WEIGHT_GOALS, errors) {
                    parseTargetWeightGoal(it, errors)
                }
            } else {
                emptyList()
            },
            replacesTargetWeightGoals = replacesTargetWeightGoals,
            freeAccess = parseFreeAccess(tablesObject, errors),
            workoutSchedules = if (replacesScheduleDefinitions) {
                parseArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULES, errors) {
                    parseWorkoutSchedule(it, errors)
                }
            } else {
                emptyList()
            },
            workoutScheduleSlots = if (replacesScheduleDefinitions) {
                parseArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULE_SLOTS, errors) {
                    parseWorkoutScheduleSlot(it, errors)
                }
            } else {
                emptyList()
            },
            workoutScheduleRevisions = if (replacesScheduleDefinitions) {
                parseArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULE_REVISIONS, errors) {
                    parseWorkoutScheduleRevision(it, errors)
                }
            } else {
                emptyList()
            },
            workoutSchedulePlacements = if (replacesScheduleDefinitions) {
                parseArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULE_PLACEMENTS, errors) {
                    parseWorkoutSchedulePlacement(it, errors)
                }
            } else {
                emptyList()
            },
            workoutScheduleActivations = if (replacesScheduleDefinitions) {
                parseArray(tablesObject, AppBackupFormat.TABLE_WORKOUT_SCHEDULE_ACTIVATIONS, errors) {
                    parseWorkoutScheduleActivation(it, errors)
                }
            } else {
                emptyList()
            },
            schedulingEntitlementLedger = if (replacesScheduleDefinitions) {
                parseArray(tablesObject, AppBackupFormat.TABLE_SCHEDULING_ENTITLEMENT_LEDGER, errors) {
                    parseSchedulingEntitlementLedger(it, errors)
                }
            } else {
                emptyList()
            },
            replacesScheduleDefinitions = replacesScheduleDefinitions
        )
        val hydratedScheduled = hydrateScheduledTemplateNames(
            parsedTables.scheduledWorkouts,
            parsedTables.workoutTemplates
        )
        val tables = parsedTables.copy(
            exercises = CatalogKeyClaims.sanitize(parsedTables.exercises),
            scheduledWorkouts = if (replacesScheduleDefinitions) {
                hydratedScheduled
            } else {
                hydratedScheduled.map { row ->
                    row.copy(
                        activationId = null,
                        slotId = null,
                        periodIndex = null,
                        nominalDate = null,
                        entitlementSuspendedOn = null
                    )
                }
            }
        )
        val settings = parseSettings(settingsObject, errors)
        if (errors.isNotEmpty()) {
            return AppBackupParseResult.Failure(errors)
        }
        val snapshot = AppBackupSnapshot(
            formatVersion = formatVersion!!,
            schemaVersion = schemaVersion!!,
            exportedAt = exportedAt,
            source = source,
            tables = tables,
            settings = settings
        )
        errors += AppBackupValidator.validate(snapshot)
        return if (errors.isEmpty()) {
            AppBackupParseResult.Success(snapshot)
        } else {
            AppBackupParseResult.Failure(errors)
        }
    }

    private fun parseSource(root: JSONObject, errors: MutableList<AppBackupError>): AppBackupSource? {
        if (!root.has("source") || root.isNull("source")) {
            return null
        }
        val obj = root.opt("source") as? JSONObject
        if (obj == null) {
            errors += AppBackupError(AppBackupErrorCode.InvalidType, "source")
            return null
        }
        val applicationId = obj.optionalString("applicationId").orEmpty()
        val versionName = obj.optionalString("versionName").orEmpty()
        return AppBackupSource(applicationId, versionName)
    }

    private fun parseSettings(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (obj.isNull(key)) {
                errors += AppBackupError(AppBackupErrorCode.InvalidType, "settings.$key")
            } else {
                val value = obj.opt(key)
                if (value is String) {
                    result[key] = value
                } else {
                    errors += AppBackupError(AppBackupErrorCode.InvalidType, "settings.$key")
                }
            }
        }
        return result
    }

    private fun <T> parseArray(
        tables: JSONObject,
        name: String,
        errors: MutableList<AppBackupError>,
        parseRow: (JSONObject) -> T?
    ): List<T> {
        val array = tables.optJSONArray(name) ?: return emptyList()
        val rows = ArrayList<T>(array.length())
        for (index in 0 until array.length()) {
            val item = array.opt(index)
            if (item !is JSONObject) {
                errors += AppBackupError(AppBackupErrorCode.InvalidType, "$name[$index]")
            } else {
                parseRow(item)?.let { rows += it }
            }
        }
        return rows
    }

    private fun parseOptionalBodyMeasurements(
        tables: JSONObject,
        errors: MutableList<AppBackupError>
    ): List<BodyMeasurementEntity> {
        if (!tables.has(AppBackupFormat.TABLE_BODY_MEASUREMENTS) || tables.isNull(AppBackupFormat.TABLE_BODY_MEASUREMENTS)) {
            return emptyList()
        }
        if (tables.opt(AppBackupFormat.TABLE_BODY_MEASUREMENTS) !is JSONArray) {
            errors += AppBackupError(AppBackupErrorCode.InvalidType, "tables.${AppBackupFormat.TABLE_BODY_MEASUREMENTS}")
            return emptyList()
        }
        return parseArray(tables, AppBackupFormat.TABLE_BODY_MEASUREMENTS, errors) { parseBodyMeasurement(it, errors) }
    }

    private fun parseOptionalWeeklyGoals(
        tables: JSONObject,
        errors: MutableList<AppBackupError>
    ): List<WeeklyWorkoutGoalEntity> {
        if (!tables.has(AppBackupFormat.TABLE_WEEKLY_WORKOUT_GOALS) ||
            tables.isNull(AppBackupFormat.TABLE_WEEKLY_WORKOUT_GOALS)
        ) {
            return emptyList()
        }
        if (tables.opt(AppBackupFormat.TABLE_WEEKLY_WORKOUT_GOALS) !is JSONArray) {
            errors += AppBackupError(
                AppBackupErrorCode.InvalidType,
                "tables.${AppBackupFormat.TABLE_WEEKLY_WORKOUT_GOALS}"
            )
            return emptyList()
        }
        return parseArray(tables, AppBackupFormat.TABLE_WEEKLY_WORKOUT_GOALS, errors) {
            parseWeeklyGoal(it, errors)
        }
    }

    private fun requireJsonArray(
        tables: JSONObject,
        name: String,
        errors: MutableList<AppBackupError>
    ) {
        if (!tables.has(name) || tables.isNull(name)) {
            errors += AppBackupError(AppBackupErrorCode.MissingField, "tables.$name")
        } else if (tables.opt(name) !is JSONArray) {
            errors += AppBackupError(AppBackupErrorCode.InvalidType, "tables.$name")
        }
    }

    private fun parseUnlockedAchievement(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): UnlockedAchievementEntity? {
        val achievementId = obj.requiredString("achievementId", errors) ?: return null
        val unlockedAt = obj.requiredLong("unlockedAt", errors) ?: return null
        val celebratedAt = obj.optionalNullableLong("celebratedAt", errors)
        val triggerClientWorkoutId = obj.optionalNullableString("triggerClientWorkoutId", errors)
        return UnlockedAchievementEntity(
            achievementId = achievementId,
            unlockedAt = unlockedAt,
            celebratedAt = celebratedAt,
            triggerClientWorkoutId = triggerClientWorkoutId
        )
    }

    private fun parseProgressEvent(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): ProgressEventEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val dedupeKey = obj.requiredString("dedupeKey", errors) ?: return null
        val kind = obj.requiredString("kind", errors) ?: return null
        val payload = obj.requiredString("payload", errors) ?: return null
        val occurredAt = obj.requiredLong("occurredAt", errors) ?: return null
        val celebratedAt = obj.optionalNullableLong("celebratedAt", errors)
        val triggerClientWorkoutId = obj.optionalNullableString("triggerClientWorkoutId", errors)
        return ProgressEventEntity(
            id = id,
            dedupeKey = dedupeKey,
            kind = kind,
            payload = payload,
            occurredAt = occurredAt,
            celebratedAt = celebratedAt,
            triggerClientWorkoutId = triggerClientWorkoutId
        )
    }

    private fun parseAchievementState(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): AchievementStateEntity? {
        val id = obj.requiredInt("id", errors) ?: return null
        val initialized = obj.requiredBoolean("initialized", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        return AchievementStateEntity(
            id = id,
            initialized = initialized,
            updatedAt = updatedAt
        )
    }

    private fun parseTargetWeightGoal(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): TargetWeightGoalEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val targetKg = obj.requiredDouble("targetKg", errors) ?: return null
        val baselineKg = obj.optionalNullableDouble("baselineKg", errors)
        val direction = obj.optionalNullableString("direction", errors)
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        val retiredAt = obj.optionalNullableLong("retiredAt", errors)
        return TargetWeightGoalEntity(
            id = id,
            targetKg = targetKg,
            baselineKg = baselineKg,
            direction = direction,
            createdAt = createdAt,
            updatedAt = updatedAt,
            retiredAt = retiredAt
        )
    }

    private fun parseWeeklyGoal(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WeeklyWorkoutGoalEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val effectiveWeekStart = obj.requiredString("effectiveWeekStart", errors) ?: return null
        val workoutsPerWeek = obj.optionalNullableInt("workoutsPerWeek", errors)
        val graceWeek = obj.requiredBoolean("graceWeek", errors) ?: return null
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        return WeeklyWorkoutGoalEntity(
            id = id,
            effectiveWeekStart = effectiveWeekStart,
            workoutsPerWeek = workoutsPerWeek,
            graceWeek = graceWeek,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun parseBodyMeasurement(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): BodyMeasurementEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val type = obj.requiredString("type", errors) ?: return null
        val date = obj.requiredString("date", errors) ?: return null
        val value = obj.requiredDouble("value", errors) ?: return null
        val source = obj.requiredString("source", errors) ?: return null
        val externalId = obj.optionalNullableString("externalId", errors)
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        return BodyMeasurementEntity(id, type, date, value, source, externalId, createdAt, updatedAt)
    }

    private fun parseWeight(obj: JSONObject, errors: MutableList<AppBackupError>): WeightMeasurementEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val date = obj.requiredString("date", errors) ?: return null
        val weightKg = obj.requiredDouble("weightKg", errors) ?: return null
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        return WeightMeasurementEntity(id, date, weightKg, createdAt, updatedAt)
    }

    private fun parseExercise(obj: JSONObject, errors: MutableList<AppBackupError>): ExerciseEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val name = obj.requiredString("name", errors) ?: return null
        val normalizedName = obj.requiredString("normalizedName", errors) ?: return null
        val category = obj.requiredString("category", errors) ?: return null
        val movementPattern = obj.requiredString("movementPattern", errors) ?: return null
        val measurementType = obj.requiredString("measurementType", errors) ?: return null
        val resistanceBasis = obj.requiredString("resistanceBasis", errors) ?: return null
        val weightInterpretation = obj.requiredString("weightInterpretation", errors) ?: return null
        val notes = obj.optionalNullableString("notes", errors)
        val archived = obj.requiredBoolean("archived", errors) ?: return null
        val custom = if (!obj.has("custom") || obj.isNull("custom")) {
            normalizedName !in StarterCatalog.normalizedNames
        } else {
            obj.requiredBoolean("custom", errors) ?: return null
        }
        val claimedCatalogKey = if (!obj.has("catalogKey") || obj.isNull("catalogKey")) {
            null
        } else {
            obj.requiredString("catalogKey", errors)
        }
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        if (errors.any { it.detail?.startsWith("notes") == true && it.code == AppBackupErrorCode.InvalidType }) {
            return null
        }
        return ExerciseEntity(
            id,
            name,
            normalizedName,
            category,
            movementPattern,
            measurementType,
            resistanceBasis,
            weightInterpretation,
            notes,
            archived,
            createdAt,
            updatedAt,
            custom,
            claimedCatalogKey
        )
    }

    private fun parseExerciseMuscle(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): ExerciseMuscleEntity? {
        val exerciseId = obj.requiredId("exerciseId", errors) ?: return null
        val muscleGroup = obj.requiredString("muscleGroup", errors)?.let(ExerciseEnumCodec::canonicalMuscleName)
            ?: return null
        val role = obj.requiredString("role", errors) ?: return null
        return ExerciseMuscleEntity(exerciseId, muscleGroup, role)
    }

    private fun parseTemplate(obj: JSONObject, errors: MutableList<AppBackupError>): WorkoutTemplateEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val name = obj.requiredString("name", errors) ?: return null
        val normalizedName = obj.requiredString("normalizedName", errors) ?: return null
        val notes = obj.optionalNullableString("notes", errors)
        val archived = obj.requiredBoolean("archived", errors) ?: return null
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        val restProgressionMode = obj.optionalString("restProgressionMode") ?: "STRICT"
        return WorkoutTemplateEntity(
            id,
            name,
            normalizedName,
            notes,
            archived,
            createdAt,
            updatedAt,
            restProgressionMode = restProgressionMode
        )
    }

    private fun parseTemplateExercise(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutTemplateExerciseEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val templateId = obj.requiredId("templateId", errors) ?: return null
        val exerciseId = obj.requiredId("exerciseId", errors) ?: return null
        val position = obj.requiredInt("position", errors) ?: return null
        val notes = obj.optionalNullableString("notes", errors)
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val restSeconds = obj.optionalNullableInt("restSeconds", errors)
        return WorkoutTemplateExerciseEntity(
            id,
            templateId,
            exerciseId,
            position,
            notes,
            createdAt,
            restSeconds = restSeconds
        )
    }

    private fun parseTemplateSet(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutTemplateSetEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val templateExerciseId = obj.requiredId("templateExerciseId", errors) ?: return null
        val position = obj.requiredInt("position", errors) ?: return null
        val minReps = obj.optionalNullableInt("minReps", errors)
        val maxReps = obj.optionalNullableInt("maxReps", errors)
        val loadKind = obj.requiredString("loadKind", errors) ?: return null
        val weightKg = obj.optionalNullableDouble("weightKg", errors)
        val durationSeconds = obj.optionalNullableInt("durationSeconds", errors)
        val distanceMeters = obj.optionalNullableDouble("distanceMeters", errors)
        val restSeconds = obj.optionalNullableInt("restSeconds", errors)
        return WorkoutTemplateSetEntity(
            id,
            templateExerciseId,
            position,
            minReps,
            maxReps,
            loadKind,
            weightKg,
            durationSeconds,
            distanceMeters,
            restSeconds = restSeconds,
            timedWork = obj.optionalBoolean("timedWork") ?: false
        )
    }

    private fun parseScheduled(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): ScheduledWorkoutEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val scheduledDate = obj.requiredString("scheduledDate", errors) ?: return null
        val templateId = obj.optionalNullableId("templateId", errors)
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val originalScheduledDate = obj.optionalNullableString("originalScheduledDate", errors)
            ?: scheduledDate
        val templateName = obj.optionalNullableString("templateName", errors).orEmpty()
        val cancelledAt = obj.optionalNullableLong("cancelledAt", errors)
        return ScheduledWorkoutEntity(
            id = id,
            scheduledDate = scheduledDate,
            originalScheduledDate = originalScheduledDate,
            templateId = templateId,
            templateName = templateName,
            createdAt = createdAt,
            cancelledAt = cancelledAt,
            activationId = obj.optionalNullableId("activationId", errors),
            slotId = obj.optionalNullableId("slotId", errors),
            periodIndex = obj.optionalNullableInt("periodIndex", errors),
            nominalDate = obj.optionalNullableString("nominalDate", errors),
            entitlementSuspendedOn = obj.optionalNullableString("entitlementSuspendedOn", errors)
        )
    }

    private fun parseWorkoutSchedule(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutScheduleEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val name = obj.requiredString("name", errors) ?: return null
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        return WorkoutScheduleEntity(
            id = id,
            name = name,
            createdAt = createdAt,
            updatedAt = updatedAt,
            deletedAt = obj.optionalNullableLong("deletedAt", errors)
        )
    }

    private fun parseWorkoutScheduleSlot(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutScheduleSlotEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val scheduleId = obj.requiredId("scheduleId", errors) ?: return null
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        return WorkoutScheduleSlotEntity(id = id, scheduleId = scheduleId, createdAt = createdAt)
    }

    private fun parseWorkoutScheduleRevision(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutScheduleRevisionEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val scheduleId = obj.requiredId("scheduleId", errors) ?: return null
        val effectiveFrom = obj.requiredString("effectiveFrom", errors) ?: return null
        val cycleMode = obj.requiredString("cycleMode", errors) ?: return null
        val cycleLengthDays = obj.requiredInt("cycleLengthDays", errors) ?: return null
        return WorkoutScheduleRevisionEntity(
            id = id,
            scheduleId = scheduleId,
            effectiveFrom = effectiveFrom,
            cycleMode = cycleMode,
            cycleLengthDays = cycleLengthDays
        )
    }

    private fun parseWorkoutSchedulePlacement(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutSchedulePlacementEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val revisionId = obj.requiredId("revisionId", errors) ?: return null
        val slotId = obj.requiredId("slotId", errors) ?: return null
        val dayIndex = obj.requiredInt("dayIndex", errors) ?: return null
        val position = obj.requiredInt("position", errors) ?: return null
        val templateName = obj.requiredString("templateName", errors) ?: return null
        return WorkoutSchedulePlacementEntity(
            id = id,
            revisionId = revisionId,
            slotId = slotId,
            dayIndex = dayIndex,
            position = position,
            templateId = obj.optionalNullableId("templateId", errors),
            templateName = templateName
        )
    }

    private fun parseWorkoutScheduleActivation(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutScheduleActivationEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val scheduleId = obj.requiredId("scheduleId", errors) ?: return null
        val startsOn = obj.requiredString("startsOn", errors) ?: return null
        val cycleMode = obj.requiredString("cycleMode", errors) ?: return null
        val cycleLengthDays = obj.requiredInt("cycleLengthDays", errors) ?: return null
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        return WorkoutScheduleActivationEntity(
            id = id,
            scheduleId = scheduleId,
            startsOn = startsOn,
            plannedEndsOn = obj.optionalNullableString("plannedEndsOn", errors),
            stoppedOn = obj.optionalNullableString("stoppedOn", errors),
            stopReason = obj.optionalNullableString("stopReason", errors),
            cycleMode = cycleMode,
            cycleLengthDays = cycleLengthDays,
            createdAt = createdAt,
            openScheduleId = obj.optionalNullableId("openScheduleId", errors)
        )
    }

    private fun parseSchedulingEntitlementLedger(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): SchedulingEntitlementLedgerEntity? {
        val id = obj.requiredInt("id", errors) ?: return null
        val openEnded = obj.requiredBoolean("openEnded", errors) ?: return null
        return SchedulingEntitlementLedgerEntity(
            id = id,
            openEnded = openEnded,
            horizonUntilEpochMillis = obj.optionalNullableLong("horizonUntilEpochMillis", errors),
            lastReconciledAtEpochMillis = obj.optionalNullableLong("lastReconciledAtEpochMillis", errors)
        )
    }

    private fun parseProgressPhoto(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): ProgressPhotoEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val date = obj.requiredString("date", errors) ?: return null
        val fileName = obj.requiredString("fileName", errors) ?: return null
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        return ProgressPhotoEntity(
            id = id,
            date = date,
            fileName = fileName,
            createdAt = createdAt,
            updatedAt = updatedAt,
            sourceUri = obj.optionalNullableString("sourceUri", errors),
            sourceFingerprint = obj.optionalNullableString("sourceFingerprint", errors)
        )
    }

    private fun hydrateScheduledTemplateNames(
        rows: List<ScheduledWorkoutEntity>,
        templates: List<WorkoutTemplateEntity>
    ): List<ScheduledWorkoutEntity> {
        if (rows.none { it.templateName.isBlank() }) {
            return rows
        }
        val names = templates.associate { it.id to it.name }
        return rows.map { row ->
            if (row.templateName.isNotBlank()) {
                row
            } else {
                row.copy(templateName = names[row.templateId].orEmpty())
            }
        }
    }

    private fun parseSession(obj: JSONObject, errors: MutableList<AppBackupError>): WorkoutSessionEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val templateId = obj.optionalNullableId("templateId", errors)
        val templateName = obj.requiredString("templateName", errors) ?: return null
        val status = obj.requiredString("status", errors) ?: return null
        val workoutDate = obj.requiredString("workoutDate", errors) ?: return null
        val startedAt = obj.requiredLong("startedAt", errors) ?: return null
        val finishedAt = obj.optionalNullableLong("finishedAt", errors)
        val abandonedAt = obj.optionalNullableLong("abandonedAt", errors)
        val notes = obj.optionalNullableString("notes", errors)
        val bodyWeightKg = obj.optionalNullableDouble("bodyWeightKg", errors)
        val bodyWeightSource = obj.requiredString("bodyWeightSource", errors) ?: return null
        val bodyWeightSourceDate = obj.optionalNullableString("bodyWeightSourceDate", errors)
        val createdAt = obj.requiredLong("createdAt", errors) ?: return null
        val updatedAt = obj.requiredLong("updatedAt", errors) ?: return null
        val activeLock = obj.optionalNullableInt("activeLock", errors)
        val importFingerprint = obj.optionalNullableString("importFingerprint", errors)
        val scheduledWorkoutId = obj.optionalNullableId("scheduledWorkoutId", errors)
        val rawClientWorkoutId = if (obj.has("clientWorkoutId") && !obj.isNull("clientWorkoutId")) {
            obj.optionalNullableString("clientWorkoutId", errors)
        } else {
            null
        }
        val clientWorkoutId = if (rawClientWorkoutId.isNullOrBlank()) {
            java.util.UUID.randomUUID().toString()
        } else {
            val parsed = runCatching { java.util.UUID.fromString(rawClientWorkoutId) }.getOrNull()
            if (parsed == null) {
                errors += AppBackupError(AppBackupErrorCode.InvalidValue, "workout_sessions.clientWorkoutId")
                return null
            }
            parsed.toString()
        }
        val planProgressionApplied = if (!obj.has("planProgressionApplied") || obj.isNull("planProgressionApplied")) {
            false
        } else {
            obj.requiredBoolean("planProgressionApplied", errors) ?: return null
        }
        return WorkoutSessionEntity(
            id,
            templateId,
            templateName,
            status,
            workoutDate,
            startedAt,
            finishedAt,
            abandonedAt,
            notes,
            bodyWeightKg,
            bodyWeightSource,
            bodyWeightSourceDate,
            createdAt,
            updatedAt,
            activeLock,
            importFingerprint,
            scheduledWorkoutId,
            clientWorkoutId,
            planProgressionApplied,
            restProgressionMode = obj.optionalString("restProgressionMode") ?: "STRICT",
            restPhase = obj.optionalNullableString("restPhase", errors),
            restOriginSetId = obj.optionalNullableId("restOriginSetId", errors),
            restNextSetId = obj.optionalNullableId("restNextSetId", errors),
            restAnchorElapsedRealtimeMillis = obj.optionalNullableLong("restAnchorElapsedRealtimeMillis", errors),
            restDeadlineElapsedRealtimeMillis = obj.optionalNullableLong(
                "restDeadlineElapsedRealtimeMillis",
                errors
            ),
            restDeadlineWallClockMillis = obj.optionalNullableLong("restDeadlineWallClockMillis", errors),
            restDurationMillis = obj.optionalNullableLong("restDurationMillis", errors),
            restGeneration = obj.optionalNullableLong("restGeneration", errors) ?: 0L,
            workPhase = obj.optionalNullableString("workPhase", errors),
            workSetId = obj.optionalNullableId("workSetId", errors),
            workTargetMillis = obj.optionalNullableLong("workTargetMillis", errors),
            workElapsedActiveMillis = obj.optionalNullableLong("workElapsedActiveMillis", errors),
            workAnchorElapsedRealtimeMillis = obj.optionalNullableLong("workAnchorElapsedRealtimeMillis", errors),
            workDeadlineElapsedRealtimeMillis = obj.optionalNullableLong(
                "workDeadlineElapsedRealtimeMillis",
                errors
            ),
            workDeadlineWallClockMillis = obj.optionalNullableLong("workDeadlineWallClockMillis", errors),
            workGeneration = obj.optionalNullableLong("workGeneration", errors) ?: 0L
        )
    }

    private fun parseSessionExercise(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutSessionExerciseEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val sessionId = obj.requiredId("sessionId", errors) ?: return null
        val exerciseId = obj.requiredId("exerciseId", errors) ?: return null
        val position = obj.requiredInt("position", errors) ?: return null
        val name = obj.requiredString("name", errors) ?: return null
        val category = obj.requiredString("category", errors) ?: return null
        val movementPattern = obj.requiredString("movementPattern", errors) ?: return null
        val measurementType = obj.requiredString("measurementType", errors) ?: return null
        val resistanceBasis = obj.requiredString("resistanceBasis", errors) ?: return null
        val weightInterpretation = obj.requiredString("weightInterpretation", errors) ?: return null
        val primaryMuscle = obj.requiredString("primaryMuscle", errors)?.let(ExerciseEnumCodec::canonicalMuscleName)
            ?: return null
        val notes = obj.optionalNullableString("notes", errors)
        val addedDuringWorkout = if (!obj.has("addedDuringWorkout") || obj.isNull("addedDuringWorkout")) {
            false
        } else {
            obj.requiredBoolean("addedDuringWorkout", errors) ?: return null
        }
        val sourceTemplateExerciseId = obj.optionalNullableId("sourceTemplateExerciseId", errors)
        return WorkoutSessionExerciseEntity(
            id,
            sessionId,
            exerciseId,
            position,
            name,
            category,
            movementPattern,
            measurementType,
            resistanceBasis,
            weightInterpretation,
            primaryMuscle,
            notes,
            addedDuringWorkout,
            sourceTemplateExerciseId,
            restSeconds = obj.optionalNullableInt("restSeconds", errors)
        )
    }

    private fun parseSessionMuscle(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutSessionExerciseMuscleEntity? {
        val sessionExerciseId = obj.requiredId("sessionExerciseId", errors) ?: return null
        val muscleGroup = obj.requiredString("muscleGroup", errors)?.let(ExerciseEnumCodec::canonicalMuscleName)
            ?: return null
        val role = obj.requiredString("role", errors) ?: return null
        return WorkoutSessionExerciseMuscleEntity(sessionExerciseId, muscleGroup, role)
    }

    private fun parseSessionSet(
        obj: JSONObject,
        errors: MutableList<AppBackupError>
    ): WorkoutSessionSetEntity? {
        val id = obj.requiredId("id", errors) ?: return null
        val sessionExerciseId = obj.requiredId("sessionExerciseId", errors) ?: return null
        val position = obj.requiredInt("position", errors) ?: return null
        val plannedMinReps = obj.optionalNullableInt("plannedMinReps", errors)
        val plannedMaxReps = obj.optionalNullableInt("plannedMaxReps", errors)
        val plannedLoadKind = obj.requiredString("plannedLoadKind", errors) ?: return null
        val plannedWeightKg = obj.optionalNullableDouble("plannedWeightKg", errors)
        val plannedDurationSeconds = obj.optionalNullableInt("plannedDurationSeconds", errors)
        val plannedDistanceMeters = obj.optionalNullableDouble("plannedDistanceMeters", errors)
        val actualReps = obj.optionalNullableInt("actualReps", errors)
        val actualLoadKind = obj.optionalNullableString("actualLoadKind", errors)
        val actualWeightKg = obj.optionalNullableDouble("actualWeightKg", errors)
        val actualDurationSeconds = obj.optionalNullableInt("actualDurationSeconds", errors)
        val actualDistanceMeters = obj.optionalNullableDouble("actualDistanceMeters", errors)
        val status = obj.requiredString("status", errors) ?: return null
        val completedAt = obj.optionalNullableLong("completedAt", errors)
        val addedDuringWorkout = obj.requiredBoolean("addedDuringWorkout", errors) ?: return null
        val sourceTemplateSetId = obj.optionalNullableId("sourceTemplateSetId", errors)
        return WorkoutSessionSetEntity(
            id,
            sessionExerciseId,
            position,
            plannedMinReps,
            plannedMaxReps,
            plannedLoadKind,
            plannedWeightKg,
            plannedDurationSeconds,
            plannedDistanceMeters,
            actualReps,
            actualLoadKind,
            actualWeightKg,
            actualDurationSeconds,
            actualDistanceMeters,
            status,
            completedAt,
            addedDuringWorkout,
            sourceTemplateSetId = sourceTemplateSetId,
            restSeconds = obj.optionalNullableInt("restSeconds", errors),
            timedWork = obj.optionalBoolean("timedWork") ?: false
        )
    }

    private fun parseFreeAccess(
        tables: JSONObject,
        errors: MutableList<AppBackupError>
    ): FreeAccessState? {
        if (!tables.has(AppBackupFormat.TABLE_FREE_ACCESS) || tables.isNull(AppBackupFormat.TABLE_FREE_ACCESS)) {
            return null
        }
        val obj = tables.optJSONObject(AppBackupFormat.TABLE_FREE_ACCESS) ?: run {
            errors += AppBackupError(AppBackupErrorCode.InvalidType, AppBackupFormat.TABLE_FREE_ACCESS)
            return null
        }
        val periodId = obj.requiredLong("periodId", errors) ?: return null
        val phaseName = obj.requiredString("phase", errors) ?: return null
        val phase = try {
            FreeAccessPhase.valueOf(phaseName)
        } catch (_: IllegalArgumentException) {
            errors += AppBackupError(AppBackupErrorCode.InvalidValue, "phase")
            return null
        }
        val lastKnown = obj.opt("lastKnownPro")
        val lastKnownPro = when {
            !obj.has("lastKnownPro") || lastKnown == null || lastKnown == JSONObject.NULL -> null
            lastKnown is Boolean -> lastKnown
            else -> {
                errors += AppBackupError(AppBackupErrorCode.InvalidType, "lastKnownPro")
                return null
            }
        }
        val planIds = longIdSet(obj, "planIds", errors) ?: return null
        val exerciseIds = longIdSet(obj, "exerciseIds", errors) ?: return null
        val releasedIds = if (!obj.has("releasedExerciseIds") || obj.isNull("releasedExerciseIds")) {
            emptySet()
        } else {
            longIdSet(obj, "releasedExerciseIds", errors) ?: return null
        }
        val knownIds = if (!obj.has("knownExerciseIds") || obj.isNull("knownExerciseIds")) {
            emptySet()
        } else {
            longIdSet(obj, "knownExerciseIds", errors) ?: return null
        }
        val catalogCaptured = if (!obj.has("catalogCaptured") || obj.isNull("catalogCaptured")) {
            false
        } else {
            obj.optBoolean("catalogCaptured", false)
        }
        return FreeAccessState(
            periodId = periodId,
            lastKnownPro = lastKnownPro,
            phase = phase,
            selectedPlanIds = planIds,
            selectedCustomExerciseIds = exerciseIds,
            releasedCustomExerciseIds = releasedIds,
            knownCustomExerciseIds = knownIds,
            catalogCaptured = catalogCaptured
        )
    }

    private fun longIdSet(
        obj: JSONObject,
        key: String,
        errors: MutableList<AppBackupError>
    ): Set<Long>? {
        val array = obj.optJSONArray(key) ?: run {
            errors += AppBackupError(AppBackupErrorCode.MissingField, key)
            return null
        }
        return buildSet {
            for (index in 0 until array.length()) {
                val value = array.opt(index)
                if (value is Number) {
                    add(value.toLong())
                } else {
                    errors += AppBackupError(AppBackupErrorCode.InvalidType, key)
                    return null
                }
            }
        }
    }

    private fun nullable(value: Any?): Any {
        return value ?: JSONObject.NULL
    }

    private fun decodeUtf8(bytes: ByteArray): String? {
        return try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}

private fun JSONObject.optionalBoolean(key: String): Boolean? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Boolean -> value
        else -> null
    }
}

private fun JSONObject.optionalString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return opt(key) as? String
}

private fun JSONObject.optionalInt(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return (opt(key) as? Number)?.toInt()
}

private fun JSONObject.optionalObject(key: String): JSONObject? {
    if (!has(key) || isNull(key)) return null
    return opt(key) as? JSONObject
}

private fun JSONObject.requiredString(key: String, errors: MutableList<AppBackupError>): String? {
    if (!has(key) || isNull(key)) {
        errors += AppBackupError(AppBackupErrorCode.MissingField, key)
        return null
    }
    val value = opt(key)
    if (value !is String) {
        errors += AppBackupError(AppBackupErrorCode.InvalidType, key)
        return null
    }
    return value
}

private fun JSONObject.requiredBoolean(key: String, errors: MutableList<AppBackupError>): Boolean? {
    if (!has(key) || isNull(key)) {
        errors += AppBackupError(AppBackupErrorCode.MissingField, key)
        return null
    }
    val value = opt(key)
    if (value is Boolean) {
        return value
    }
    errors += AppBackupError(AppBackupErrorCode.InvalidType, key)
    return null
}

private fun JSONObject.requiredId(key: String, errors: MutableList<AppBackupError>): Long? {
    val value = requiredLong(key, errors) ?: return null
    if (value <= 0L) {
        errors += AppBackupError(AppBackupErrorCode.InvalidValue, key)
        return null
    }
    return value
}

private fun JSONObject.requiredLong(key: String, errors: MutableList<AppBackupError>): Long? {
    if (!has(key) || isNull(key)) {
        errors += AppBackupError(AppBackupErrorCode.MissingField, key)
        return null
    }
    val value = opt(key)
    if (value is Number) {
        return value.toLong()
    }
    errors += AppBackupError(AppBackupErrorCode.InvalidType, key)
    return null
}

private fun JSONObject.requiredInt(key: String, errors: MutableList<AppBackupError>): Int? {
    val value = requiredLong(key, errors) ?: return null
    return value.toInt()
}

private fun JSONObject.requiredDouble(key: String, errors: MutableList<AppBackupError>): Double? {
    if (!has(key) || isNull(key)) {
        errors += AppBackupError(AppBackupErrorCode.MissingField, key)
        return null
    }
    val value = opt(key)
    if (value is Number) {
        return value.toDouble()
    }
    errors += AppBackupError(AppBackupErrorCode.InvalidType, key)
    return null
}

private fun JSONObject.optionalNullableString(key: String, errors: MutableList<AppBackupError>): String? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key)
    if (value is String) return value
    errors += AppBackupError(AppBackupErrorCode.InvalidType, key)
    return null
}

private fun JSONObject.optionalNullableLong(key: String, errors: MutableList<AppBackupError>): Long? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key)
    if (value is Number) return value.toLong()
    errors += AppBackupError(AppBackupErrorCode.InvalidType, key)
    return null
}

private fun JSONObject.optionalNullableInt(key: String, errors: MutableList<AppBackupError>): Int? {
    return optionalNullableLong(key, errors)?.toInt()
}

private fun JSONObject.optionalNullableDouble(key: String, errors: MutableList<AppBackupError>): Double? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key)
    if (value is Number) return value.toDouble()
    errors += AppBackupError(AppBackupErrorCode.InvalidType, key)
    return null
}

private fun JSONObject.optionalNullableId(key: String, errors: MutableList<AppBackupError>): Long? {
    val value = optionalNullableLong(key, errors) ?: return null
    if (value <= 0L) {
        errors += AppBackupError(AppBackupErrorCode.InvalidValue, key)
        return null
    }
    return value
}
