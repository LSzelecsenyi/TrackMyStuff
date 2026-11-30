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
        // SQLite treats NULLs as distinct, so manual rows (all three null) do not collide.
        // Room 2.8 @Index cannot express WHERE activationId IS NOT NULL, and a partial
        // index created only in SQL would fail TableInfo equality. This unique index is
        // the same constraint for fully populated occurrence keys.
        Index(value = ["activationId", "slotId", "periodIndex"], unique = true)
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
