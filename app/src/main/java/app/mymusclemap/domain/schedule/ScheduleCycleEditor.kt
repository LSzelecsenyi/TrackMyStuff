package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduleCycleMode
import java.time.LocalDate

/**
 * A workout placed on one day of a cycle draft.
 * [slotId] is the durable identity once the slot has been stored. A new slot keeps it
 * null until save. [key] identifies the row inside one editor session and is never written.
 */
data class CycleSlot(
    val slotId: Long?,
    val key: Long,
    val dayIndex: Int,
    val position: Int,
    val templateId: Long?,
    val templateName: String,
    val templateMissing: Boolean = false
)

data class CycleMoveChoices(
    val up: Boolean,
    val down: Boolean,
    val previousDay: Boolean,
    val nextDay: Boolean
) {
    val any: Boolean get() = up || down || previousDay || nextDay
}

data class CycleDraft(
    val mode: ScheduleCycleMode,
    val lengthDays: Int,
    val slots: List<CycleSlot>
) {
    fun onDay(dayIndex: Int): List<CycleSlot> {
        return slots.filter { it.dayIndex == dayIndex }.sortedBy { it.position }
    }
}

data class StoredCycleRevision(
    val id: Long,
    val effectiveFrom: LocalDate,
    val mode: ScheduleCycleMode,
    val lengthDays: Int
)

data class OpenCycleGeometry(
    val mode: ScheduleCycleMode,
    val lengthDays: Int
)

sealed interface CycleEdit {
    data class Updated(val draft: CycleDraft, val nextKey: Long) : CycleEdit
    data class ConfirmTruncate(val droppedSlots: Int, val pending: CycleDraft, val nextKey: Long) : CycleEdit
    data class ConfirmWeekReplace(val pending: CycleDraft, val nextKey: Long) : CycleEdit
    data object Unchanged : CycleEdit
    data object InvalidLength : CycleEdit
}

sealed interface CycleSavePlan {
    data class Write(
        val revisionId: Long?,
        val effectiveFrom: LocalDate?,
        val mode: ScheduleCycleMode,
        val lengthDays: Int,
        val slots: List<CycleSlot>,
        val discardLater: Boolean = false
    ) : CycleSavePlan

    data object GeometryBlocked : CycleSavePlan
    data object InvalidCycle : CycleSavePlan
}

/**
 * Draft edits for a training cycle. The recurrence engine is not reimplemented here:
 * day 0 is Monday for weekly and A/B cycles, and day 0 is the first custom day.
 */
object CycleDrafts {
    const val CUSTOM_MAX_DAYS = 28

    fun emptyWeekly(): CycleDraft {
        return CycleDraft(ScheduleCycleMode.WEEKLY, ScheduleCycleMode.WEEKLY_LENGTH_DAYS, emptyList())
    }

    fun changeMode(draft: CycleDraft, mode: ScheduleCycleMode, nextKey: Long, confirmTruncate: Boolean): CycleEdit {
        val length = when (mode) {
            ScheduleCycleMode.WEEKLY -> ScheduleCycleMode.WEEKLY_LENGTH_DAYS
            ScheduleCycleMode.AB -> ScheduleCycleMode.AB_LENGTH_DAYS
            ScheduleCycleMode.CUSTOM -> when (draft.mode) {
                ScheduleCycleMode.CUSTOM -> draft.lengthDays
                ScheduleCycleMode.AB -> ScheduleCycleMode.AB_LENGTH_DAYS
                ScheduleCycleMode.WEEKLY -> ScheduleCycleMode.WEEKLY_LENGTH_DAYS
            }
        }
        if (mode == draft.mode && length == draft.lengthDays) {
            return CycleEdit.Unchanged
        }
        return resize(draft.copy(mode = mode), length, nextKey, confirmTruncate)
    }

    fun resize(draft: CycleDraft, lengthDays: Int, nextKey: Long, confirmTruncate: Boolean): CycleEdit {
        if (draft.mode == ScheduleCycleMode.CUSTOM && lengthDays !in 1..CUSTOM_MAX_DAYS) {
            return CycleEdit.InvalidLength
        }
        if (draft.mode != ScheduleCycleMode.CUSTOM &&
            lengthDays != fixedLength(draft.mode)
        ) {
            return CycleEdit.InvalidLength
        }
        val dropped = draft.slots.filter { it.dayIndex !in 0 until lengthDays }
        val pending = normalize(draft.copy(lengthDays = lengthDays, slots = draft.slots.filter { it.dayIndex in 0 until lengthDays }))
        if (dropped.isNotEmpty() && !confirmTruncate) {
            return CycleEdit.ConfirmTruncate(dropped.size, pending, nextKey)
        }
        return CycleEdit.Updated(pending, nextKey)
    }

    fun addWorkout(
        draft: CycleDraft,
        dayIndex: Int,
        templateId: Long,
        templateName: String,
        nextKey: Long
    ): CycleEdit {
        if (dayIndex !in 0 until draft.lengthDays) {
            return CycleEdit.Unchanged
        }
        val slot = CycleSlot(
            slotId = null,
            key = nextKey,
            dayIndex = dayIndex,
            position = Int.MAX_VALUE,
            templateId = templateId,
            templateName = templateName
        )
        return CycleEdit.Updated(normalize(draft.copy(slots = draft.slots + slot)), nextKey - 1)
    }

    fun remove(draft: CycleDraft, key: Long, nextKey: Long): CycleEdit {
        if (draft.slots.none { it.key == key }) {
            return CycleEdit.Unchanged
        }
        return CycleEdit.Updated(
            normalize(draft.copy(slots = draft.slots.filter { it.key != key })),
            nextKey
        )
    }

    fun replaceTemplate(
        draft: CycleDraft,
        key: Long,
        templateId: Long,
        templateName: String,
        nextKey: Long
    ): CycleEdit {
        val slot = draft.slots.firstOrNull { it.key == key } ?: return CycleEdit.Unchanged
        val replaced = slot.copy(templateId = templateId, templateName = templateName, templateMissing = false)
        return CycleEdit.Updated(
            draft.copy(slots = draft.slots.map { if (it.key == key) replaced else it }),
            nextKey
        )
    }

    fun moveChoices(draft: CycleDraft, key: Long): CycleMoveChoices {
        val slot = draft.slots.firstOrNull { it.key == key }
            ?: return CycleMoveChoices(up = false, down = false, previousDay = false, nextDay = false)
        val day = draft.onDay(slot.dayIndex)
        val index = day.indexOfFirst { it.key == key }
        return CycleMoveChoices(
            up = index > 0,
            down = index >= 0 && index < day.lastIndex,
            previousDay = slot.dayIndex > 0,
            nextDay = slot.dayIndex < draft.lengthDays - 1
        )
    }

    fun moveInDay(draft: CycleDraft, key: Long, direction: Int, nextKey: Long): CycleEdit {
        val slot = draft.slots.firstOrNull { it.key == key } ?: return CycleEdit.Unchanged
        val day = draft.onDay(slot.dayIndex).toMutableList()
        val index = day.indexOfFirst { it.key == key }
        val target = index + direction
        if (target !in day.indices) {
            return CycleEdit.Unchanged
        }
        val moved = day.removeAt(index)
        day.add(target, moved)
        val rest = draft.slots.filter { it.dayIndex != slot.dayIndex }
        val reordered = day.mapIndexed { position, item -> item.copy(position = position) }
        return CycleEdit.Updated(
            normalize(draft.copy(slots = rest + reordered)),
            nextKey
        )
    }

    fun moveToDay(draft: CycleDraft, key: Long, dayIndex: Int, nextKey: Long): CycleEdit {
        val slot = draft.slots.firstOrNull { it.key == key } ?: return CycleEdit.Unchanged
        if (dayIndex !in 0 until draft.lengthDays || dayIndex == slot.dayIndex) {
            return CycleEdit.Unchanged
        }
        val moved = slot.copy(dayIndex = dayIndex, position = Int.MAX_VALUE)
        return CycleEdit.Updated(
            normalize(draft.copy(slots = draft.slots.map { if (it.key == key) moved else it })),
            nextKey
        )
    }

    fun copyWeekAToB(draft: CycleDraft, nextKey: Long, confirmReplace: Boolean): CycleEdit {
        if (draft.mode != ScheduleCycleMode.AB || draft.lengthDays != ScheduleCycleMode.AB_LENGTH_DAYS) {
            return CycleEdit.Unchanged
        }
        val weekB = draft.slots.filter { it.dayIndex in WEEK_B }
        var key = nextKey
        val copies = draft.onDaySequence(WEEK_A).map { source ->
            val copy = source.copy(
                slotId = null,
                key = key,
                dayIndex = source.dayIndex + ScheduleCycleMode.WEEKLY_LENGTH_DAYS,
                templateMissing = source.templateMissing
            )
            key -= 1
            copy
        }
        val pending = normalize(draft.copy(slots = draft.slots.filter { it.dayIndex !in WEEK_B } + copies))
        if (weekB.isNotEmpty() && !confirmReplace) {
            return CycleEdit.ConfirmWeekReplace(pending, key)
        }
        return CycleEdit.Updated(pending, key)
    }

    /**
     * Where a save lands.
     * A never-activated schedule keeps one mutable draft revision.
     * An inactive schedule that was activated before writes a definition effective today,
     * so the next activation can use it from its start. Future pending revisions are discarded
     * because they would otherwise hide that definition from tomorrow onward.
     * An open activation writes tomorrow and replaces that pending revision.
     * An open activation does not change geometry here.
     */
    fun planSave(
        today: LocalDate,
        openActivation: OpenCycleGeometry?,
        activationCount: Int,
        revisions: List<StoredCycleRevision>,
        draft: CycleDraft
    ): CycleSavePlan {
        val lengthAllowed = draft.mode.acceptsLength(draft.lengthDays) &&
            (draft.mode != ScheduleCycleMode.CUSTOM || draft.lengthDays <= CUSTOM_MAX_DAYS)
        if (!lengthAllowed) {
            return CycleSavePlan.InvalidCycle
        }
        if (openActivation != null &&
            (draft.mode != openActivation.mode || draft.lengthDays != openActivation.lengthDays)
        ) {
            return CycleSavePlan.GeometryBlocked
        }
        val slots = normalize(draft).slots.filter { it.dayIndex in 0 until draft.lengthDays }
        if (openActivation == null) {
            if (activationCount == 0) {
                val latest = revisions.maxWithOrNull(compareBy({ it.effectiveFrom }, { it.id }))
                return if (latest == null) {
                    CycleSavePlan.Write(null, today, draft.mode, draft.lengthDays, slots)
                } else {
                    CycleSavePlan.Write(latest.id, null, draft.mode, draft.lengthDays, slots)
                }
            }
            return inactiveRevision(today, revisions, draft.mode, draft.lengthDays, slots)
        }
        val tomorrow = today.plusDays(1)
        val pending = revisions.firstOrNull { it.effectiveFrom == tomorrow }
        return if (pending == null) {
            CycleSavePlan.Write(null, tomorrow, openActivation.mode, openActivation.lengthDays, slots)
        } else {
            CycleSavePlan.Write(pending.id, null, openActivation.mode, openActivation.lengthDays, slots)
        }
    }

    private fun inactiveRevision(
        today: LocalDate,
        revisions: List<StoredCycleRevision>,
        mode: ScheduleCycleMode,
        lengthDays: Int,
        slots: List<CycleSlot>
    ): CycleSavePlan.Write {
        val todayRevision = revisions.firstOrNull { it.effectiveFrom == today }
        val future = revisions
            .filter { it.effectiveFrom.isAfter(today) }
            .minWithOrNull(compareBy({ it.effectiveFrom }, { it.id }))
        val hasLater = revisions.any { it.effectiveFrom.isAfter(today) }
        return when {
            todayRevision != null -> CycleSavePlan.Write(
                todayRevision.id,
                null,
                mode,
                lengthDays,
                slots,
                discardLater = hasLater
            )
            future != null -> CycleSavePlan.Write(
                future.id,
                today,
                mode,
                lengthDays,
                slots,
                discardLater = true
            )
            else -> CycleSavePlan.Write(null, today, mode, lengthDays, slots)
        }
    }

    fun sourceRevision(
        today: LocalDate,
        activationCount: Int,
        revisions: List<StoredCycleRevision>
    ): StoredCycleRevision? {
        if (revisions.isEmpty()) {
            return null
        }
        if (activationCount == 0) {
            return revisions.maxWithOrNull(compareBy({ it.effectiveFrom }, { it.id }))
        }
        val tomorrow = today.plusDays(1)
        return revisions.firstOrNull { it.effectiveFrom == tomorrow }
            ?: revisions.filter { !it.effectiveFrom.isAfter(today) }
                .maxWithOrNull(compareBy({ it.effectiveFrom }, { it.id }))
    }

    private fun fixedLength(mode: ScheduleCycleMode): Int {
        return when (mode) {
            ScheduleCycleMode.WEEKLY -> ScheduleCycleMode.WEEKLY_LENGTH_DAYS
            ScheduleCycleMode.AB -> ScheduleCycleMode.AB_LENGTH_DAYS
            ScheduleCycleMode.CUSTOM -> CUSTOM_MAX_DAYS
        }
    }

    private fun normalize(draft: CycleDraft): CycleDraft {
        val ordered = draft.slots
            .groupBy { it.dayIndex }
            .toSortedMap()
            .flatMap { (_, daySlots) ->
                daySlots.sortedBy { it.position }.mapIndexed { index, slot -> slot.copy(position = index) }
            }
        return draft.copy(slots = ordered)
    }

    private fun CycleDraft.onDaySequence(days: IntRange): List<CycleSlot> {
        return days.flatMap { onDay(it) }
    }

    private val WEEK_A = 0 until ScheduleCycleMode.WEEKLY_LENGTH_DAYS
    private val WEEK_B = ScheduleCycleMode.WEEKLY_LENGTH_DAYS until ScheduleCycleMode.AB_LENGTH_DAYS
}
