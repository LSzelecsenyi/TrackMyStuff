package app.mymusclemap.data.local

import androidx.room.Dao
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
}
