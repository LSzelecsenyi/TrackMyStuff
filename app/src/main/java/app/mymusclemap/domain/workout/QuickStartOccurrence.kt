package app.mymusclemap.domain.workout

import app.mymusclemap.domain.schedule.ProjectedIdentity
import app.mymusclemap.domain.schedule.ProjectedOccurrence
import app.mymusclemap.domain.schedule.ProjectedSource
import java.time.LocalDate

/**
 * One workout the quick-start sheet can start or resume today.
 * Recurring rows keep their canonical identity. Manual rows do not invent one.
 */
data class QuickStartOccurrence(
    val key: String,
    val templateId: Long,
    val templateName: String,
    val scheduleName: String?,
    val manual: Boolean,
    val materializedId: Long?,
    val activationId: Long?,
    val slotId: Long?,
    val nominalDate: LocalDate?,
    val sessionId: Long?,
    val inProgress: Boolean,
    val dayIndex: Int? = null,
    val cycleMode: ScheduleCycleMode? = null,
    val cycleLengthDays: Int? = null,
    val position: Int = 0
)

fun ProjectedOccurrence.toQuickStartOrNull(): QuickStartOccurrence? {
    val template = templateId ?: return null
    if (skipped || status == ScheduledWorkoutStatus.COMPLETED) {
        return null
    }
    if (status != ScheduledWorkoutStatus.PLANNED && status != ScheduledWorkoutStatus.IN_PROGRESS) {
        return null
    }
    val identity = identity
    return QuickStartOccurrence(
        key = when (identity) {
            is ProjectedIdentity.Recurring ->
                "r-${identity.activationId}-${identity.slotId}-${identity.nominalDate}"
            is ProjectedIdentity.Manual -> "m-${identity.scheduledWorkoutId}"
        },
        templateId = template,
        templateName = templateName,
        scheduleName = scheduleName,
        manual = source == ProjectedSource.MANUAL,
        materializedId = materializedId,
        activationId = activationId,
        slotId = slotId,
        nominalDate = if (source == ProjectedSource.RECURRING) nominalDate else null,
        sessionId = sessionId,
        inProgress = status == ScheduledWorkoutStatus.IN_PROGRESS,
        dayIndex = dayIndex,
        cycleMode = cycleMode,
        cycleLengthDays = cycleLengthDays,
        position = position
    )
}

/**
 * Startable scheduled matches for one template.
 * The caller already limited the rows to today's effective scheduled date.
 * Completed, skipped and in-progress rows are not choices.
 */
fun scheduledStartChoices(
    occurrences: List<QuickStartOccurrence>,
    templateId: Long
): List<QuickStartOccurrence> {
    return occurrences.filter { it.templateId == templateId && !it.inProgress }
}

fun projectedStartChoices(
    occurrences: List<ProjectedOccurrence>,
    templateId: Long
): List<QuickStartOccurrence> {
    return scheduledStartChoices(occurrences.mapNotNull { it.toQuickStartOrNull() }, templateId)
}
