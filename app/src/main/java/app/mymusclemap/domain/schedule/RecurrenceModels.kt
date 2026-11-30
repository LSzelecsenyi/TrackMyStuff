package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduleCycleMode
import java.time.LocalDate

/**
 * One activation period. Cycle geometry is fixed for the period: [cycleMode] and
 * [cycleLengthDays] are the anchor, including after a later revision of placements.
 * A new run of the same schedule is a new activation with its own anchor.
 */
data class RecurrenceActivation(
    val id: Long,
    val scheduleId: Long,
    val startsOn: LocalDate,
    val plannedEndsOn: LocalDate? = null,
    val stoppedOn: LocalDate? = null,
    val cycleMode: ScheduleCycleMode,
    val cycleLengthDays: Int
)

/**
 * Placements of one append-only revision. [effectiveFrom] is inclusive.
 * The revision does not carry cycle geometry; that stays on the activation.
 */
data class RecurrenceRevision(
    val id: Long,
    val scheduleId: Long,
    val effectiveFrom: LocalDate,
    val placements: List<RecurrencePlacement>
)

/** Where one stable slot sits inside a revision. [dayIndex] is interpreted in the activation geometry. */
data class RecurrencePlacement(
    val slotId: Long,
    val dayIndex: Int,
    val position: Int,
    val templateId: Long?,
    val templateName: String
)

/**
 * One calculated occurrence. Nothing is written to the database.
 *
 * [periodIndex] is the cycle ordinal inside this activation, starting at 0 for the
 * cycle that contains [RecurrenceActivation.startsOn]. Two appearances of the same
 * slot in that cycle share the period index. [identity] separates them by nominal date.
 */
data class RecurrenceOccurrence(
    val scheduleId: Long,
    val activationId: Long,
    val slotId: Long,
    val revisionId: Long,
    val periodIndex: Int,
    val nominalDate: LocalDate,
    val templateId: Long?,
    val templateName: String,
    val position: Int,
    val dayIndex: Int
) {
    val identity: OccurrenceIdentity
        get() = OccurrenceIdentity(activationId, slotId, nominalDate)
}

/**
 * Identity of a generated occurrence. The Room unique index matches this key.
 * Only one revision applies on a given date, so the nominal date separates two
 * appearances of the same slot inside one cycle.
 */
data class OccurrenceIdentity(
    val activationId: Long,
    val slotId: Long,
    val nominalDate: LocalDate
)
