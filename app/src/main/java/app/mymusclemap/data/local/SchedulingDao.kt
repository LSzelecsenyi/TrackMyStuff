package app.mymusclemap.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class SchedulingStoredRow(
    val id: Long,
    val scheduledDate: String,
    val originalScheduledDate: String,
    val nominalDate: String?,
    val templateId: Long?,
    val templateName: String,
    val activationId: Long?,
    val slotId: Long?,
    val periodIndex: Int?,
    val cancelledAt: Long?,
    val entitlementSuspendedOn: String?,
    val createdAt: Long,
    val sessionId: Long?,
    val sessionStatus: String?
)

@Dao
interface SchedulingDao {
    @Query("SELECT * FROM workout_schedules")
    fun observeSchedules(): Flow<List<WorkoutScheduleEntity>>

    @Query("SELECT * FROM workout_schedules WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE, id")
    fun observeVisibleSchedules(): Flow<List<WorkoutScheduleEntity>>

    @Query("SELECT * FROM workout_schedules WHERE id = :id")
    suspend fun getSchedule(id: Long): WorkoutScheduleEntity?

    @Insert
    suspend fun insertSchedule(row: WorkoutScheduleEntity): Long

    @Query(
        """
        UPDATE workout_schedules
        SET name = :name, updatedAt = :updatedAt
        WHERE id = :id AND deletedAt IS NULL
        """
    )
    suspend fun renameSchedule(id: Long, name: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE workout_schedules
        SET deletedAt = :deletedAt, updatedAt = :updatedAt
        WHERE id = :id AND deletedAt IS NULL
        """
    )
    suspend fun softDeleteSchedule(id: Long, deletedAt: Long, updatedAt: Long): Int

    @Query("SELECT * FROM workout_schedule_slots WHERE scheduleId = :scheduleId ORDER BY id")
    suspend fun slotsForSchedule(scheduleId: Long): List<WorkoutScheduleSlotEntity>

    @Insert
    suspend fun insertSlot(row: WorkoutScheduleSlotEntity): Long

    @Query("SELECT * FROM workout_schedule_revisions WHERE scheduleId = :scheduleId ORDER BY id")
    suspend fun revisionsForSchedule(scheduleId: Long): List<WorkoutScheduleRevisionEntity>

    @Insert
    suspend fun insertRevision(row: WorkoutScheduleRevisionEntity): Long

    @Query(
        """
        UPDATE workout_schedule_revisions
        SET cycleMode = :cycleMode, cycleLengthDays = :cycleLengthDays
        WHERE id = :id
        """
    )
    suspend fun updateRevision(id: Long, cycleMode: String, cycleLengthDays: Int)

    @Query(
        """
        UPDATE workout_schedule_revisions
        SET effectiveFrom = :effectiveFrom, cycleMode = :cycleMode, cycleLengthDays = :cycleLengthDays
        WHERE id = :id
        """
    )
    suspend fun retargetRevision(id: Long, effectiveFrom: String, cycleMode: String, cycleLengthDays: Int)

    @Query("DELETE FROM workout_schedule_placements WHERE revisionId = :revisionId")
    suspend fun deletePlacementsForRevision(revisionId: Long)

    @Query(
        """
        DELETE FROM workout_schedule_placements
        WHERE revisionId IN (
            SELECT id FROM workout_schedule_revisions
            WHERE scheduleId = :scheduleId AND effectiveFrom > :today AND id != :keepId
        )
        """
    )
    suspend fun deletePlacementsForLaterRevisions(scheduleId: Long, today: String, keepId: Long)

    @Query(
        """
        DELETE FROM workout_schedule_revisions
        WHERE scheduleId = :scheduleId AND effectiveFrom > :today AND id != :keepId
        """
    )
    suspend fun deleteLaterRevisions(scheduleId: Long, today: String, keepId: Long)

    @Query("SELECT * FROM workout_schedule_activations WHERE scheduleId = :scheduleId ORDER BY id")
    suspend fun activationsForSchedule(scheduleId: Long): List<WorkoutScheduleActivationEntity>

    @Insert
    suspend fun insertActivation(row: WorkoutScheduleActivationEntity): Long

    @Query(
        """
        UPDATE scheduled_workouts
        SET cancelledAt = :cancelledAt
        WHERE activationId = :activationId
          AND cancelledAt IS NULL
          AND entitlementSuspendedOn IS NULL
          AND COALESCE(nominalDate, scheduledDate) >= :fromDate
          AND id NOT IN (
              SELECT scheduledWorkoutId FROM workout_sessions
              WHERE scheduledWorkoutId IS NOT NULL
                AND status IN ('COMPLETED', 'IN_PROGRESS')
          )
        """
    )
    suspend fun cancelOutstandingFrom(activationId: Long, fromDate: String, cancelledAt: Long)

    @Query(
        """
        UPDATE workout_schedules
        SET updatedAt = :updatedAt
        WHERE id = :id AND deletedAt IS NULL
        """
    )
    suspend fun touchSchedule(id: Long, updatedAt: Long)

    @Query("SELECT * FROM workout_schedule_placements WHERE revisionId = :revisionId ORDER BY id")
    suspend fun placementsForRevision(revisionId: Long): List<WorkoutSchedulePlacementEntity>

    @Insert
    suspend fun insertPlacement(row: WorkoutSchedulePlacementEntity): Long

    @Query(
        """
        SELECT COUNT(*) FROM workout_schedule_activations
        WHERE scheduleId = :scheduleId AND stoppedOn IS NULL
        """
    )
    suspend fun openActivationCount(scheduleId: Long): Int

    @Query("SELECT * FROM workout_schedules")
    suspend fun getSchedules(): List<WorkoutScheduleEntity>

    @Query("SELECT * FROM workout_schedule_activations")
    fun observeActivations(): Flow<List<WorkoutScheduleActivationEntity>>

    @Query("SELECT * FROM workout_schedule_activations")
    suspend fun getActivations(): List<WorkoutScheduleActivationEntity>

    @Query("SELECT * FROM workout_schedule_revisions")
    fun observeRevisions(): Flow<List<WorkoutScheduleRevisionEntity>>

    @Query("SELECT * FROM workout_schedule_revisions")
    suspend fun getRevisions(): List<WorkoutScheduleRevisionEntity>

    @Query("SELECT * FROM workout_schedule_placements")
    fun observePlacements(): Flow<List<WorkoutSchedulePlacementEntity>>

    @Query("SELECT * FROM workout_schedule_placements")
    suspend fun getPlacements(): List<WorkoutSchedulePlacementEntity>

    @Query(
        """
        SELECT
            sw.id AS id,
            sw.scheduledDate AS scheduledDate,
            sw.originalScheduledDate AS originalScheduledDate,
            sw.nominalDate AS nominalDate,
            sw.templateId AS templateId,
            sw.templateName AS templateName,
            sw.activationId AS activationId,
            sw.slotId AS slotId,
            sw.periodIndex AS periodIndex,
            sw.cancelledAt AS cancelledAt,
            sw.entitlementSuspendedOn AS entitlementSuspendedOn,
            sw.createdAt AS createdAt,
            sess.id AS sessionId,
            sess.status AS sessionStatus
        FROM scheduled_workouts sw
        LEFT JOIN workout_sessions sess ON sess.id = (
            SELECT id FROM workout_sessions
            WHERE scheduledWorkoutId = sw.id
            ORDER BY id
            LIMIT 1
        )
        WHERE sw.scheduledDate BETWEEN :startInclusive AND :endInclusive
           OR (
                sw.nominalDate IS NOT NULL
                AND sw.nominalDate BETWEEN :startInclusive AND :endInclusive
           )
        """
    )
    fun observeTouching(startInclusive: String, endInclusive: String): Flow<List<SchedulingStoredRow>>

    @Query(
        """
        SELECT
            sw.id AS id,
            sw.scheduledDate AS scheduledDate,
            sw.originalScheduledDate AS originalScheduledDate,
            sw.nominalDate AS nominalDate,
            sw.templateId AS templateId,
            sw.templateName AS templateName,
            sw.activationId AS activationId,
            sw.slotId AS slotId,
            sw.periodIndex AS periodIndex,
            sw.cancelledAt AS cancelledAt,
            sw.entitlementSuspendedOn AS entitlementSuspendedOn,
            sw.createdAt AS createdAt,
            sess.id AS sessionId,
            sess.status AS sessionStatus
        FROM scheduled_workouts sw
        LEFT JOIN workout_sessions sess ON sess.id = (
            SELECT id FROM workout_sessions
            WHERE scheduledWorkoutId = sw.id
            ORDER BY id
            LIMIT 1
        )
        WHERE sw.scheduledDate BETWEEN :startInclusive AND :endInclusive
           OR (
                sw.nominalDate IS NOT NULL
                AND sw.nominalDate BETWEEN :startInclusive AND :endInclusive
           )
        """
    )
    suspend fun getTouching(startInclusive: String, endInclusive: String): List<SchedulingStoredRow>

    @Query("SELECT * FROM scheduling_entitlement_ledger WHERE id = 1")
    suspend fun getEntitlementLedger(): SchedulingEntitlementLedgerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntitlementLedger(row: SchedulingEntitlementLedgerEntity)

    @Query(
        """
        UPDATE workout_schedule_activations
        SET stoppedOn = :stoppedOn, stopReason = :stopReason, openScheduleId = NULL
        WHERE id = :id AND stoppedOn IS NULL
        """
    )
    suspend fun closeOpenActivation(id: Long, stoppedOn: String, stopReason: String)

    @Query(
        """
        UPDATE workout_schedule_activations
        SET stoppedOn = :stoppedOn
        WHERE id = :id AND stopReason = :stopReason AND stoppedOn IS NOT NULL AND stoppedOn > :stoppedOn
        """
    )
    suspend fun tightenEntitlementStop(id: Long, stoppedOn: String, stopReason: String)

    @Query(
        """
        UPDATE scheduled_workouts
        SET entitlementSuspendedOn = :suspendedOn
        WHERE id = :id AND entitlementSuspendedOn IS NULL AND cancelledAt IS NULL
        """
    )
    suspend fun suspendOutstandingForEntitlement(id: Long, suspendedOn: String)

    @Query(
        """
        SELECT
            sw.id AS id,
            sw.scheduledDate AS scheduledDate,
            sw.cancelledAt AS cancelledAt,
            sw.entitlementSuspendedOn AS entitlementSuspendedOn,
            sess.status AS sessionStatus,
            sw.activationId AS activationId
        FROM scheduled_workouts sw
        LEFT JOIN workout_sessions sess ON sess.id = (
            SELECT id FROM workout_sessions
            WHERE scheduledWorkoutId = sw.id
            ORDER BY id
            LIMIT 1
        )
        """
    )
    suspend fun workoutsForEntitlement(): List<EntitlementWorkoutRow>
}

data class EntitlementWorkoutRow(
    val id: Long,
    val scheduledDate: String,
    val cancelledAt: Long?,
    val entitlementSuspendedOn: String?,
    val sessionStatus: String?,
    val activationId: Long?
)
