package app.mymusclemap.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "scheduled_workouts",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.SET_NULL,
            onUpdate = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = WorkoutScheduleActivationEntity::class,
            parentColumns = ["id"],
            childColumns = ["activationId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = WorkoutScheduleSlotEntity::class,
            parentColumns = ["id"],
            childColumns = ["slotId"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["scheduledDate"]),
        Index(value = ["templateId"]),
        Index(value = ["cancelledAt"]),
        Index(value = ["slotId"]),
        // Recurring identity is the nominal date, not the cycle ordinal. One slot can
        // land twice in the same period after a mid-cycle revision. SQLite treats NULLs
        // as distinct, so manual rows (these columns null) do not collide. Room 2.8
        // cannot express a partial index; this full unique index matches fresh and
        // migrated databases.
        Index(value = ["activationId", "slotId", "nominalDate"], unique = true)
    ]
)
data class ScheduledWorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scheduledDate: String,
    val originalScheduledDate: String,
    val templateId: Long?,
    val templateName: String,
    val createdAt: Long,
    val cancelledAt: Long? = null,
    val activationId: Long? = null,
    val slotId: Long? = null,
    val periodIndex: Int? = null,
    val nominalDate: String? = null,
    val entitlementSuspendedOn: String? = null
)
