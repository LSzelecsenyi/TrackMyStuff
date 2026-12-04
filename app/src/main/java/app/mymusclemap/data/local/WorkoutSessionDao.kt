package app.mymusclemap.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class WorkoutSessionDao {
    @Query("SELECT * FROM workout_sessions ORDER BY startedAt DESC, id DESC")
    abstract fun observeAll(): Flow<List<WorkoutSessionEntity>>

    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE workoutDate BETWEEN :startInclusive AND :endInclusive
        ORDER BY workoutDate DESC, startedAt DESC, id DESC
        """
    )
    abstract fun observeBetween(startInclusive: String, endInclusive: String): Flow<List<WorkoutSessionEntity>>

    @Query(
        """
        SELECT workoutDate AS date, COUNT(*) AS completedCount
        FROM workout_sessions
        WHERE status = 'COMPLETED' AND workoutDate BETWEEN :startInclusive AND :endInclusive
        GROUP BY workoutDate
        """
    )
    abstract fun observeCompletedCountsBetween(
        startInclusive: String,
        endInclusive: String
    ): Flow<List<WorkoutDateCount>>

    @Query(
        """
        SELECT workoutDate AS date, COUNT(*) AS completedCount
        FROM workout_sessions
        WHERE status = 'COMPLETED'
        GROUP BY workoutDate
        """
    )
    abstract fun observeAllCompletedCounts(): Flow<List<WorkoutDateCount>>

    @Query(
        """
        SELECT workoutDate AS date, COUNT(*) AS completedCount
        FROM workout_sessions
        WHERE status = 'COMPLETED'
        GROUP BY workoutDate
        """
    )
    abstract suspend fun allCompletedCounts(): List<WorkoutDateCount>

    @Query("SELECT COUNT(*) FROM workout_sessions WHERE status = 'COMPLETED'")
    abstract fun observeCompletedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM workout_sessions WHERE status = 'COMPLETED'")
    abstract suspend fun countCompleted(): Int

    @Query("SELECT COUNT(*) FROM workout_sessions")
    abstract suspend fun countAll(): Int

    @Query("SELECT MIN(workoutDate) FROM workout_sessions WHERE status = 'COMPLETED'")
    abstract suspend fun earliestCompletedWorkoutDate(): String?

    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE workoutDate = :date
        ORDER BY startedAt DESC, id DESC
        """
    )
    abstract fun observeByWorkoutDate(date: String): Flow<List<WorkoutSessionEntity>>

    @Query(
        """
        SELECT * FROM workout_sessions
        WHERE status = 'COMPLETED'
        ORDER BY finishedAt DESC, startedAt DESC, id DESC
        LIMIT 1
        """
    )
    abstract fun observeLatestCompleted(): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE status = 'IN_PROGRESS'")
    abstract fun observeInProgress(): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_sessions WHERE id = :id LIMIT 1")
    abstract fun observeById(id: Long): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_sessions WHERE id = :id LIMIT 1")
    abstract suspend fun getById(id: Long): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE clientWorkoutId = :clientWorkoutId LIMIT 1")
    abstract suspend fun getByClientWorkoutId(clientWorkoutId: String): WorkoutSessionEntity?

    @Query("SELECT workoutDate AS date, templateName AS name FROM workout_sessions WHERE status = 'COMPLETED'")
    abstract suspend fun getCompletedDateNames(): List<ImportedWorkoutName>

    @Query("SELECT * FROM workout_sessions WHERE status = 'IN_PROGRESS' LIMIT 1")
    abstract suspend fun getInProgress(): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session_exercises WHERE sessionId = :sessionId ORDER BY position ASC, id ASC")
    abstract fun observeExercises(sessionId: Long): Flow<List<WorkoutSessionExerciseEntity>>

    @Query("SELECT * FROM workout_session_exercises WHERE sessionId = :sessionId ORDER BY position ASC, id ASC")
    abstract suspend fun getExercises(sessionId: Long): List<WorkoutSessionExerciseEntity>

    @Query("SELECT * FROM workout_session_exercises ORDER BY sessionId ASC, position ASC, id ASC")
    abstract fun observeAllExercises(): Flow<List<WorkoutSessionExerciseEntity>>

    @Query("SELECT * FROM workout_session_sets ORDER BY sessionExerciseId ASC, position ASC, id ASC")
    abstract fun observeAllSets(): Flow<List<WorkoutSessionSetEntity>>

    @Query("SELECT * FROM workout_session_exercise_muscles")
    abstract fun observeAllMuscles(): Flow<List<WorkoutSessionExerciseMuscleEntity>>

    @Query("SELECT * FROM workout_sessions WHERE status = 'COMPLETED' ORDER BY workoutDate DESC, id DESC")
    abstract fun observeCompletedSessions(): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_sessions WHERE status = 'COMPLETED'")
    abstract suspend fun getCompletedSessions(): List<WorkoutSessionEntity>

    @Query(
        """
        SELECT e.* FROM workout_session_exercises e
        INNER JOIN workout_sessions s ON s.id = e.sessionId
        WHERE s.status = 'COMPLETED'
        """
    )
    abstract suspend fun getCompletedExercises(): List<WorkoutSessionExerciseEntity>

    @Query(
        """
        SELECT st.* FROM workout_session_sets st
        INNER JOIN workout_session_exercises e ON e.id = st.sessionExerciseId
        INNER JOIN workout_sessions s ON s.id = e.sessionId
        WHERE s.status = 'COMPLETED'
        """
    )
    abstract suspend fun getCompletedSets(): List<WorkoutSessionSetEntity>

    @Query(
        """
        SELECT id, workoutDate, templateName FROM workout_sessions
        WHERE status = 'COMPLETED' AND importFingerprint IS NULL
        ORDER BY workoutDate ASC, id ASC
        """
    )
    abstract suspend fun completedNativeWorkouts(): List<NativeCompletedWorkoutRow>

    @Query(
        """
        SELECT finishedAt, startedAt FROM workout_sessions
        WHERE status = 'COMPLETED' AND importFingerprint IS NULL
        ORDER BY COALESCE(finishedAt, startedAt) ASC, id ASC
        LIMIT 1
        """
    )
    abstract suspend fun earliestNativeCompleted(): NativeCompletedStamp?

    @Query(
        """
        SELECT COALESCE(finishedAt, startedAt) FROM workout_sessions
        WHERE status = 'COMPLETED' AND importFingerprint IS NULL
        """
    )
    abstract suspend fun nativeCompletionEpochMillis(): List<Long>

    @Query(
        """
        SELECT clientWorkoutId, COALESCE(finishedAt, startedAt) AS completedAt
        FROM workout_sessions
        WHERE status = 'COMPLETED' AND importFingerprint IS NULL
        ORDER BY COALESCE(finishedAt, startedAt) ASC, id ASC
        """
    )
    abstract suspend fun nativeCompletionRows(): List<NativeCompletionRow>

    @Query(
        """
        SELECT e.* FROM workout_session_exercises e
        INNER JOIN workout_sessions s ON s.id = e.sessionId
        WHERE s.status = 'COMPLETED'
        ORDER BY e.sessionId ASC, e.position ASC, e.id ASC
        """
    )
    abstract fun observeCompletedExercises(): Flow<List<WorkoutSessionExerciseEntity>>

    @Query(
        """
        SELECT st.* FROM workout_session_sets st
        INNER JOIN workout_session_exercises e ON e.id = st.sessionExerciseId
        INNER JOIN workout_sessions s ON s.id = e.sessionId
        WHERE s.status = 'COMPLETED'
        ORDER BY st.sessionExerciseId ASC, st.position ASC, st.id ASC
        """
    )
    abstract fun observeCompletedSets(): Flow<List<WorkoutSessionSetEntity>>

    @Query(
        """
        SELECT m.* FROM workout_session_exercise_muscles m
        INNER JOIN workout_session_exercises e ON e.id = m.sessionExerciseId
        INNER JOIN workout_sessions s ON s.id = e.sessionId
        WHERE s.status = 'COMPLETED'
        """
    )
    abstract fun observeCompletedMuscles(): Flow<List<WorkoutSessionExerciseMuscleEntity>>

    @Query("SELECT * FROM workout_session_sets WHERE sessionExerciseId = :sessionExerciseId ORDER BY position ASC, id ASC")
    abstract suspend fun getSets(sessionExerciseId: Long): List<WorkoutSessionSetEntity>

    @Query(
        """
        SELECT workout_session_sets.* FROM workout_session_sets
        INNER JOIN workout_session_exercises
            ON workout_session_exercises.id = workout_session_sets.sessionExerciseId
        WHERE workout_session_exercises.sessionId = :sessionId
        """
    )
    abstract suspend fun getSetsForSession(sessionId: Long): List<WorkoutSessionSetEntity>

    @Query("SELECT * FROM workout_session_sets WHERE id = :id LIMIT 1")
    abstract suspend fun getSet(id: Long): WorkoutSessionSetEntity?

    @Query("SELECT * FROM workout_session_exercises WHERE id = :id LIMIT 1")
    abstract suspend fun getExercise(id: Long): WorkoutSessionExerciseEntity?

    @Query("SELECT * FROM workout_session_exercise_muscles WHERE sessionExerciseId = :sessionExerciseId")
    abstract suspend fun getMuscles(sessionExerciseId: Long): List<WorkoutSessionExerciseMuscleEntity>

    @Query(
        """
        SELECT
            s.id AS sessionId,
            s.templateId AS templateId,
            s.templateName AS templateName,
            s.workoutDate AS workoutDate,
            s.startedAt AS startedAt,
            s.status AS status,
            e.id AS sessionExerciseId,
            e.exerciseId AS exerciseId,
            e.position AS exercisePosition,
            e.measurementType AS measurementType,
            e.resistanceBasis AS resistanceBasis,
            e.weightInterpretation AS weightInterpretation
        FROM workout_session_exercises e
        INNER JOIN workout_sessions s ON s.id = e.sessionId
        WHERE e.exerciseId = :exerciseId
            AND s.id != :currentSessionId
            AND s.status = 'COMPLETED'
            AND (
                s.startedAt < :currentStartedAt
                OR (s.startedAt = :currentStartedAt AND s.id < :currentSessionId)
            )
        ORDER BY s.startedAt DESC, s.id DESC, e.position ASC, e.id ASC
        """
    )
    abstract suspend fun previousExerciseOccurrences(
        exerciseId: Long,
        currentSessionId: Long,
        currentStartedAt: Long
    ): List<PreviousExerciseOccurrenceRow>

    @Query(
        """
        SELECT
            st.sessionExerciseId AS sessionExerciseId,
            st.position AS position,
            st.status AS status,
            st.actualReps AS actualReps,
            st.actualLoadKind AS actualLoadKind,
            st.actualWeightKg AS actualWeightKg,
            st.actualDurationSeconds AS actualDurationSeconds,
            st.actualDistanceMeters AS actualDistanceMeters,
            st.timedWork AS timedWork
        FROM workout_session_sets st
        INNER JOIN workout_session_exercises e ON e.id = st.sessionExerciseId
        INNER JOIN workout_sessions s ON s.id = e.sessionId
        WHERE e.exerciseId = :exerciseId
            AND s.id != :currentSessionId
            AND s.status = 'COMPLETED'
            AND (
                s.startedAt < :currentStartedAt
                OR (s.startedAt = :currentStartedAt AND s.id < :currentSessionId)
            )
        ORDER BY st.sessionExerciseId ASC, st.position ASC, st.id ASC
        """
    )
    abstract suspend fun previousExerciseSets(
        exerciseId: Long,
        currentSessionId: Long,
        currentStartedAt: Long
    ): List<PreviousExerciseSetRow>

    @Query("SELECT COUNT(*) FROM workout_sessions WHERE templateId = :templateId")
    abstract suspend fun countTemplateReferences(templateId: Long): Int

    @Query("SELECT COUNT(*) FROM workout_session_exercises WHERE exerciseId = :exerciseId")
    abstract suspend fun countExerciseReferences(exerciseId: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM workout_session_sets AS s
        INNER JOIN workout_session_exercises AS e ON e.id = s.sessionExerciseId
        INNER JOIN workout_sessions AS w ON w.id = e.sessionId
        WHERE w.status = 'IN_PROGRESS' AND e.exerciseId = :exerciseId AND s.status = 'PENDING'
        """
    )
    abstract suspend fun pendingWorkCount(exerciseId: Long): Int

    @Query("SELECT DISTINCT templateId FROM workout_sessions WHERE templateId IS NOT NULL")
    abstract fun observeReferencedTemplateIds(): Flow<List<Long>>

    @Query("SELECT importFingerprint FROM workout_sessions WHERE importFingerprint IS NOT NULL")
    abstract suspend fun getImportFingerprints(): List<String>

    @Query(
        """
        SELECT importFingerprint FROM workout_sessions
        WHERE importFingerprint IN (:fingerprints)
        """
    )
    abstract suspend fun findExistingImportFingerprints(fingerprints: List<String>): List<String>

    @Query("SELECT DISTINCT exerciseId FROM workout_session_exercises")
    abstract fun observeReferencedExerciseIds(): Flow<List<Long>>

    @Query("SELECT * FROM scheduled_workouts WHERE id = :id LIMIT 1")
    abstract suspend fun getScheduledWorkout(id: Long): ScheduledWorkoutEntity?

    @Query("SELECT id FROM workout_sessions WHERE scheduledWorkoutId = :scheduledWorkoutId LIMIT 1")
    abstract suspend fun getSessionIdByScheduledWorkoutId(scheduledWorkoutId: Long): Long?

    @Query("SELECT * FROM workout_templates WHERE id = :id LIMIT 1")
    abstract suspend fun getTemplate(id: Long): WorkoutTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSession(entity: WorkoutSessionEntity): Long

    @Update
    abstract suspend fun updateSession(entity: WorkoutSessionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertExercise(entity: WorkoutSessionExerciseEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertMuscles(entities: List<WorkoutSessionExerciseMuscleEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSet(entity: WorkoutSessionSetEntity): Long

    @Update
    abstract suspend fun updateSet(entity: WorkoutSessionSetEntity)

    @Query("DELETE FROM workout_session_sets WHERE id = :id")
    abstract suspend fun deleteSet(id: Long)

    @Query("DELETE FROM workout_session_exercises WHERE id = :id")
    abstract suspend fun deleteExercise(id: Long)

    @Query("UPDATE workout_session_exercises SET position = :position WHERE id = :id")
    abstract suspend fun updateExercisePosition(id: Long, position: Int)

    @Transaction
    open suspend fun insertAddedExercise(
        exercise: WorkoutSessionExerciseEntity,
        muscles: List<WorkoutSessionExerciseMuscleEntity>,
        set: WorkoutSessionSetEntity
    ): InsertedSessionExercise {
        val sessionExerciseId = insertExercise(exercise)
        if (muscles.isNotEmpty()) {
            insertMuscles(muscles.map { it.copy(sessionExerciseId = sessionExerciseId) })
        }
        val setId = insertSet(set.copy(sessionExerciseId = sessionExerciseId))
        return InsertedSessionExercise(sessionExerciseId, setId)
    }

    @Transaction
    open suspend fun deleteExerciseAndReindex(sessionExerciseId: Long, sessionId: Long) {
        deleteExercise(sessionExerciseId)
        getExercises(sessionId).sortedBy { it.position }.forEachIndexed { index, remaining ->
            if (remaining.position != index) {
                updateExercisePosition(remaining.id, index)
            }
        }
    }

    @Query("DELETE FROM workout_sessions WHERE id = :id")
    abstract suspend fun deleteSessionById(id: Long): Int

    @Transaction
    open suspend fun deleteSessionAggregate(id: Long): Int {
        return deleteSessionById(id)
    }

    /**
     * Skips every still-pending set and marks the session completed in one transaction.
     * Returns 1 when finished, -1 when the session is already terminal, -2 when pending
     * sets remain and [skipRemaining] is false, 0 when the session does not exist.
     */
    @Transaction
    open suspend fun finishActiveSession(sessionId: Long, finishedAt: Long, skipRemaining: Boolean): Int {
        val session = getById(sessionId) ?: return 0
        if (session.status != "IN_PROGRESS") {
            return -1
        }
        val pending = getExercises(sessionId)
            .flatMap { getSets(it.id) }
            .filter { it.status == "PENDING" }
        if (pending.isNotEmpty() && !skipRemaining) {
            return -2
        }
        pending.forEach { set ->
            updateSet(
                set.copy(
                    actualReps = null,
                    actualLoadKind = null,
                    actualWeightKg = null,
                    actualDurationSeconds = null,
                    actualDistanceMeters = null,
                    status = "SKIPPED",
                    completedAt = null,
                    draftPayload = null
                )
            )
        }
        updateSession(
            session.copy(
                status = "COMPLETED",
                finishedAt = finishedAt,
                updatedAt = finishedAt,
                activeLock = null,
                restPhase = null,
                restOriginSetId = null,
                restNextSetId = null,
                restAnchorElapsedRealtimeMillis = null,
                restDeadlineElapsedRealtimeMillis = null,
                restDeadlineWallClockMillis = null,
                restDurationMillis = null,
                workPhase = null,
                workSetId = null,
                workTargetMillis = null,
                workElapsedActiveMillis = null,
                workAnchorElapsedRealtimeMillis = null,
                workDeadlineElapsedRealtimeMillis = null,
                workDeadlineWallClockMillis = null
            )
        )
        return 1
    }

    @Query("UPDATE workout_session_sets SET position = :position WHERE id = :id")
    abstract suspend fun updateSetPosition(id: Long, position: Int)

    @Transaction
    open suspend fun insertAggregate(
        session: WorkoutSessionEntity,
        exercises: List<Triple<WorkoutSessionExerciseEntity, List<WorkoutSessionExerciseMuscleEntity>, List<WorkoutSessionSetEntity>>>
    ): Long {
        val sessionId = insertSession(session)
        exercises.forEachIndexed { exercisePosition, (exercise, muscles, sets) ->
            val exerciseId = insertExercise(
                exercise.copy(id = 0L, sessionId = sessionId, position = exercisePosition)
            )
            if (muscles.isNotEmpty()) {
                insertMuscles(muscles.map { it.copy(sessionExerciseId = exerciseId) })
            }
            sets.forEachIndexed { setPosition, set ->
                insertSet(set.copy(id = 0L, sessionExerciseId = exerciseId, position = setPosition))
            }
        }
        return sessionId
    }

    @Transaction
    open suspend fun insertImportedAggregates(
        sessions: List<Pair<WorkoutSessionEntity, List<Triple<WorkoutSessionExerciseEntity, List<WorkoutSessionExerciseMuscleEntity>, List<WorkoutSessionSetEntity>>>>>
    ): List<Long> {
        return sessions.map { (session, exercises) -> insertAggregate(session, exercises) }
    }

    @Transaction
    open suspend fun insertStartedSession(
        session: WorkoutSessionEntity,
        exercises: List<Triple<WorkoutSessionExerciseEntity, List<WorkoutSessionExerciseMuscleEntity>, List<WorkoutSessionSetEntity>>>,
        scheduledWorkoutId: Long?,
        expectedTemplateId: Long,
        todayIso: String
    ): InsertStartedSessionResult {
        if (getInProgress() != null) {
            return InsertStartedSessionResult.AlreadyActive
        }
        val template = getTemplate(expectedTemplateId) ?: return InsertStartedSessionResult.TemplateNotFound
        if (template.archived) {
            return InsertStartedSessionResult.TemplateArchived
        }
        if (scheduledWorkoutId != null) {
            val scheduled = getScheduledWorkout(scheduledWorkoutId)
                ?: return InsertStartedSessionResult.ScheduleNotFound
            if (scheduled.templateId != expectedTemplateId) {
                return InsertStartedSessionResult.ScheduleTemplateMismatch
            }
            if (scheduled.cancelledAt != null || scheduled.entitlementSuspendedOn != null) {
                return if (scheduled.entitlementSuspendedOn != null) {
                    InsertStartedSessionResult.ScheduleSuspended
                } else {
                    InsertStartedSessionResult.ScheduleNotFound
                }
            }
            if (scheduled.scheduledDate > todayIso) {
                return InsertStartedSessionResult.ScheduleNotOnToday
            }
            if (getSessionIdByScheduledWorkoutId(scheduledWorkoutId) != null) {
                return InsertStartedSessionResult.ScheduleAlreadyStarted
            }
        }
        val sessionId = insertAggregate(
            session.copy(scheduledWorkoutId = scheduledWorkoutId),
            exercises
        )
        return InsertStartedSessionResult.Inserted(sessionId)
    }

    @Query("SELECT * FROM workout_template_exercises WHERE id = :id LIMIT 1")
    abstract suspend fun getTemplateExercise(id: Long): WorkoutTemplateExerciseEntity?

    @Query("SELECT * FROM workout_template_sets WHERE id = :id LIMIT 1")
    abstract suspend fun getTemplateSet(id: Long): WorkoutTemplateSetEntity?

    @Query(
        """
        UPDATE workout_template_sets
        SET minReps = :minReps, maxReps = :maxReps, weightKg = :weightKg
        WHERE id = :id
        """
    )
    abstract suspend fun updateTemplateSetTarget(
        id: Long,
        minReps: Int?,
        maxReps: Int?,
        weightKg: Double?
    ): Int

    @Query("UPDATE workout_templates SET updatedAt = :updatedAt WHERE id = :id")
    abstract suspend fun touchTemplate(id: Long, updatedAt: Long)

    @Query(
        """
        UPDATE workout_sessions
        SET planProgressionApplied = 1, updatedAt = :updatedAt
        WHERE id = :id AND planProgressionApplied = 0
        """
    )
    abstract suspend fun markPlanProgressionApplied(id: Long, updatedAt: Long): Int

    /**
     * Writes every still-matching plan target, then marks the session.
     * A lost row or a changed baseline is skipped. An unexpected write failure
     * aborts the whole transaction, including targets already updated in this call.
     */
    @Transaction
    open suspend fun applyPlanProgression(
        sessionId: Long,
        templateId: Long,
        updatedAt: Long,
        updates: List<PlanSetTargetWrite>
    ): PlanProgressionWriteResult {
        val session = getById(sessionId) ?: return PlanProgressionWriteResult.SessionMissing
        if (session.planProgressionApplied) {
            return PlanProgressionWriteResult.AlreadyApplied
        }
        if (session.templateId != templateId || getTemplate(templateId) == null) {
            return PlanProgressionWriteResult.PlanMissing
        }
        val accepted = ArrayList<PlanSetTargetWrite>()
        var skipped = 0
        updates.forEach { update ->
            val exercise = getTemplateExercise(update.sourceTemplateExerciseId)
            val set = getTemplateSet(update.sourceTemplateSetId)
            if (exercise == null ||
                set == null ||
                exercise.templateId != templateId ||
                set.templateExerciseId != exercise.id ||
                !update.matches(set)
            ) {
                skipped += 1
            } else {
                accepted += update
            }
        }
        if (accepted.isEmpty()) {
            return PlanProgressionWriteResult.NothingApplied(skipped)
        }
        accepted.forEach { update ->
            val rows = updateTemplateSetTarget(
                id = update.sourceTemplateSetId,
                minReps = update.newMinReps,
                maxReps = update.newMaxReps,
                weightKg = update.newWeightKg
            )
            if (rows != 1) {
                throw PlanProgressionWriteException()
            }
        }
        if (markPlanProgressionApplied(sessionId, updatedAt) != 1) {
            throw PlanProgressionWriteException()
        }
        touchTemplate(templateId, updatedAt)
        return PlanProgressionWriteResult.Applied(accepted.size, skipped)
    }
}

data class InsertedSessionExercise(
    val sessionExerciseId: Long,
    val setId: Long
)

sealed class InsertStartedSessionResult {
    data class Inserted(val sessionId: Long) : InsertStartedSessionResult()
    data object AlreadyActive : InsertStartedSessionResult()
    data object TemplateNotFound : InsertStartedSessionResult()
    data object TemplateArchived : InsertStartedSessionResult()
    data object ScheduleNotFound : InsertStartedSessionResult()
    data object ScheduleTemplateMismatch : InsertStartedSessionResult()
    data object ScheduleAlreadyStarted : InsertStartedSessionResult()
    data object ScheduleNotOnToday : InsertStartedSessionResult()
    data object ScheduleSuspended : InsertStartedSessionResult()
}

data class PlanSetTargetWrite(
    val sourceTemplateExerciseId: Long,
    val sourceTemplateSetId: Long,
    val baselineMinReps: Int?,
    val baselineMaxReps: Int?,
    val baselineLoadKind: String,
    val baselineWeightKg: Double?,
    val baselineDurationSeconds: Int?,
    val baselineDistanceMeters: Double?,
    val newMinReps: Int?,
    val newMaxReps: Int?,
    val newWeightKg: Double?
) {
    fun matches(set: WorkoutTemplateSetEntity): Boolean {
        return set.minReps == baselineMinReps &&
            set.maxReps == baselineMaxReps &&
            set.loadKind == baselineLoadKind &&
            sameNumber(set.weightKg, baselineWeightKg) &&
            set.durationSeconds == baselineDurationSeconds &&
            sameNumber(set.distanceMeters, baselineDistanceMeters)
    }

    private fun sameNumber(left: Double?, right: Double?): Boolean {
        if (left == null || right == null) {
            return left == right
        }
        return kotlin.math.abs(left - right) < 0.000_000_1
    }
}

sealed class PlanProgressionWriteResult {
    data class Applied(val updated: Int, val skipped: Int) : PlanProgressionWriteResult()
    data class NothingApplied(val skipped: Int) : PlanProgressionWriteResult()
    data object AlreadyApplied : PlanProgressionWriteResult()
    data object PlanMissing : PlanProgressionWriteResult()
    data object SessionMissing : PlanProgressionWriteResult()
}

class PlanProgressionWriteException : RuntimeException()

