package app.mymusclemap.domain.schedule

import java.time.LocalDate

/** Result of one date-specific scheduling write. */
sealed interface OccurrenceEditResult {
    data class Saved(val id: Long) : OccurrenceEditResult
    data object Unchanged : OccurrenceEditResult
    data object ReadOnly : OccurrenceEditResult
    data object NotFound : OccurrenceEditResult
    data object TemplateNotFound : OccurrenceEditResult
    data object TemplateArchived : OccurrenceEditResult
    data object LinkedToSession : OccurrenceEditResult
    data object ClosedActivation : OccurrenceEditResult
    data object OutsideActivation : OccurrenceEditResult
    data object Suspended : OccurrenceEditResult
    data object Duplicate : OccurrenceEditResult
}

data class RecurringOccurrenceTarget(
    val activationId: Long,
    val slotId: Long,
    val nominalDate: LocalDate
)
