package app.mymusclemap.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Saved schedule definition. Whether it is currently running lives in
 * [WorkoutScheduleActivationEntity], not on this row.
 */
@Entity(tableName = "workout_schedules")
data class WorkoutScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

/**
 * Stable slot belonging to one schedule. The id is the slot's identity and does not
 * depend on its day or order. Rows are not deleted in product flows, and AUTOINCREMENT
 * does not reuse an id after a row is removed.
 */
@Entity(
    tableName = "workout_schedule_slots",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutScheduleEntity::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["scheduleId"])
    ]
)
data class WorkoutScheduleSlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scheduleId: Long,
    val createdAt: Long
)

/**
 * Append-only pattern for one schedule. A later edit inserts another row; it does not
 * rewrite this one. [effectiveFrom] is the first local date the pattern applies.
 */
@Entity(
    tableName = "workout_schedule_revisions",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutScheduleEntity::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["scheduleId", "effectiveFrom"], unique = true)
    ]
)
data class WorkoutScheduleRevisionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scheduleId: Long,
    val effectiveFrom: String,
    val cycleMode: String,
    val cycleLengthDays: Int
)

/**
 * Where one stable slot sits inside one revision. Several placements may share a day
 * when their [position] values differ. A slot appears at most once in a revision.
 */
@Entity(
    tableName = "workout_schedule_placements",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutScheduleRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["revisionId"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = WorkoutScheduleSlotEntity::class,
            parentColumns = ["id"],
            childColumns = ["slotId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = WorkoutTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.SET_NULL,
            onUpdate = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["revisionId", "slotId"], unique = true),
        Index(value = ["revisionId", "dayIndex", "position"], unique = true),
        Index(value = ["slotId"]),
        Index(value = ["templateId"])
    ]
)
data class WorkoutSchedulePlacementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val revisionId: Long,
    val slotId: Long,
    val dayIndex: Int,
    val position: Int,
    val templateId: Long?,
    val templateName: String
)

/**
 * One activation period of a schedule. Historical periods stay as their own rows.
 * Different schedules may be open together. The same schedule may have only one open
 * period: [openScheduleId] is [scheduleId] while [stoppedOn] is null, and null once the
 * period has stopped. Room 2.8 cannot declare `WHERE stoppedOn IS NULL`, and a partial
 * index that exists only in migration SQL fails schema equality, so the open period is
 * the unique nullable column instead.
 */
@Entity(
    tableName = "workout_schedule_activations",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutScheduleEntity::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = WorkoutScheduleEntity::class,
            parentColumns = ["id"],
            childColumns = ["openScheduleId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["scheduleId", "startsOn"]),
        Index(value = ["stoppedOn"]),
        Index(value = ["openScheduleId"], unique = true)
    ]
)
data class WorkoutScheduleActivationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scheduleId: Long,
    val startsOn: String,
    val plannedEndsOn: String?,
    val stoppedOn: String?,
    val stopReason: String?,
    val cycleMode: String,
    val cycleLengthDays: Int,
    val createdAt: Long,
    val openScheduleId: Long?
)

/**
 * One entitlement row per account database. The account database is already
 * account-specific, matching [FreeAccessStateEntity]. An empty table means
 * reconciliation has never been stored.
 */
@Entity(tableName = "scheduling_entitlement_ledger")
data class SchedulingEntitlementLedgerEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val openEnded: Boolean = false,
    val horizonUntilEpochMillis: Long? = null,
    val lastReconciledAtEpochMillis: Long? = null
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
