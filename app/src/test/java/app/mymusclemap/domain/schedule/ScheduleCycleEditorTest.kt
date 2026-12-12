package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduleCycleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class ScheduleCycleEditorTest {
    private val monday = LocalDate.of(2026, 4, 6)
    private val thursday = LocalDate.of(2026, 4, 9)

    @Test
    fun initialDraftIsSevenDaysFromMonday() {
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)
        val draft = CycleDrafts.emptyWeekly()
        assertEquals(ScheduleCycleMode.WEEKLY, draft.mode)
        assertEquals(7, draft.lengthDays)
        assertTrue(draft.slots.isEmpty())
        val plan = CycleDrafts.planSave(monday, null, 0, emptyList(), draft)
        val write = plan as CycleSavePlan.Write
        assertNull(write.revisionId)
        assertEquals(monday, write.effectiveFrom)
        assertEquals(7, write.lengthDays)
    }

    @Test
    fun inactiveScheduleCanSwitchToAbAndCustom() {
        val weekly = CycleDrafts.emptyWeekly()
        val ab = updated(CycleDrafts.changeMode(weekly, ScheduleCycleMode.AB, -1, false))
        assertEquals(ScheduleCycleMode.AB, ab.mode)
        assertEquals(14, ab.lengthDays)
        val custom = updated(CycleDrafts.changeMode(ab, ScheduleCycleMode.CUSTOM, -1, false))
        assertEquals(ScheduleCycleMode.CUSTOM, custom.mode)
        assertEquals(14, custom.lengthDays)
        val shorter = updated(CycleDrafts.resize(custom, 3, -1, true))
        assertEquals(3, shorter.lengthDays)
    }

    @Test
    fun customLengthRejectsZeroAndTheUpperBound() {
        val custom = CycleDraft(ScheduleCycleMode.CUSTOM, 7, emptyList())
        assertTrue(CycleDrafts.resize(custom, 0, -1, true) is CycleEdit.InvalidLength)
        assertTrue(CycleDrafts.resize(custom, CycleDrafts.CUSTOM_MAX_DAYS + 1, -1, true) is CycleEdit.InvalidLength)
        assertTrue(CycleDrafts.resize(custom, CycleDrafts.CUSTOM_MAX_DAYS, -1, true) is CycleEdit.Updated)
        val plan = CycleDrafts.planSave(
            monday,
            null,
            0,
            emptyList(),
            custom.copy(lengthDays = 0)
        )
        assertTrue(plan is CycleSavePlan.InvalidCycle)
    }

    @Test
    fun oneDayCanHoldSeveralWorkoutsAndAnotherDayCanStayEmpty() {
        var draft = CycleDrafts.emptyWeekly()
        draft = updated(CycleDrafts.addWorkout(draft, 0, 1, "Push", -1))
        draft = updated(CycleDrafts.addWorkout(draft, 0, 2, "Pull", -2))
        assertEquals(listOf(0, 1), draft.onDay(0).map { it.position })
        assertEquals(listOf("Push", "Pull"), draft.onDay(0).map { it.templateName })
        assertTrue(draft.onDay(1).isEmpty())
        assertTrue(draft.onDay(6).isEmpty())
    }

    @Test
    fun addingRemovingReorderingAndMovingKeepSlotIdentity() {
        var draft = CycleDrafts.emptyWeekly()
        draft = updated(CycleDrafts.addWorkout(draft, 2, 1, "Pull", -1))
        val first = draft.onDay(2).single().copy(slotId = 11, key = 11)
        draft = draft.copy(slots = listOf(first))
        draft = updated(CycleDrafts.addWorkout(draft, 2, 2, "Push", -1))
        val added = draft.onDay(2).last()
        assertNull(added.slotId)
        draft = updated(CycleDrafts.moveInDay(draft, added.key, -1, -2))
        assertEquals(listOf(added.key, 11L), draft.onDay(2).map { it.key })
        assertEquals(listOf(0, 1), draft.onDay(2).map { it.position })
        assertEquals(11L, draft.onDay(2).single { it.key == 11L }.slotId)
        draft = updated(CycleDrafts.moveToDay(draft, 11, 4, -2))
        assertEquals(4, draft.slots.first { it.slotId == 11L }.dayIndex)
        assertEquals(11L, draft.slots.first { it.key == 11L }.slotId)
        draft = updated(CycleDrafts.replaceTemplate(draft, 11, 9, "Legs", -2))
        val replaced = draft.slots.single { it.slotId == 11L }
        assertEquals(9L, replaced.templateId)
        assertEquals("Legs", replaced.templateName)
        draft = updated(CycleDrafts.remove(draft, added.key, -2))
        assertEquals(listOf(11L), draft.slots.map { it.slotId })
    }

    @Test
    fun copyingWeekACreatesIndependentWeekBSlots() {
        var draft = updated(CycleDrafts.changeMode(CycleDrafts.emptyWeekly(), ScheduleCycleMode.AB, -1, false))
        draft = updated(CycleDrafts.addWorkout(draft, 0, 1, "Push", -1))
        val original = draft.onDay(0).single().copy(slotId = 4, key = 4)
        draft = draft.copy(slots = listOf(original))
        val copied = updated(CycleDrafts.copyWeekAToB(draft, -1, false))
        val weekB = copied.onDay(7).single()
        assertNull(weekB.slotId)
        assertTrue(weekB.key != original.key)
        assertEquals("Push", weekB.templateName)
        assertEquals(4L, copied.onDay(0).single().slotId)
        val replaced = CycleDrafts.copyWeekAToB(copied, -2, false)
        assertTrue(replaced is CycleEdit.ConfirmWeekReplace)
        val confirmed = updated(CycleDrafts.copyWeekAToB(copied, -2, true))
        assertEquals(1, confirmed.onDay(7).size)
        assertNull(confirmed.onDay(7).single().slotId)
        assertTrue(confirmed.onDay(7).single().key != weekB.key)
    }

    @Test
    fun shorteningAsksBeforeDroppingConfiguredDays() {
        var draft = updated(CycleDrafts.changeMode(CycleDrafts.emptyWeekly(), ScheduleCycleMode.AB, -1, false))
        draft = updated(CycleDrafts.addWorkout(draft, 8, 1, "Pull", -1))
        val edit = CycleDrafts.changeMode(draft, ScheduleCycleMode.WEEKLY, -2, false)
        val confirm = edit as CycleEdit.ConfirmTruncate
        assertEquals(1, confirm.droppedSlots)
        assertTrue(confirm.pending.slots.isEmpty())
        assertEquals(7, confirm.pending.lengthDays)
    }

    @Test
    fun repeatedInactiveSavesUpdateOneRevisionAndActiveSavesUseTomorrow() {
        val draft = CycleDrafts.emptyWeekly()
        val first = CycleDrafts.planSave(monday, null, 0, emptyList(), draft) as CycleSavePlan.Write
        val stored = StoredCycleRevision(3, monday, ScheduleCycleMode.WEEKLY, 7)
        val again = CycleDrafts.planSave(thursday, null, 0, listOf(stored), draft) as CycleSavePlan.Write
        assertEquals(3L, again.revisionId)
        assertNull(again.effectiveFrom)
        val open = OpenCycleGeometry(ScheduleCycleMode.WEEKLY, 7)
        val tomorrow = CycleDrafts.planSave(thursday, open, 1, listOf(stored), draft) as CycleSavePlan.Write
        assertNull(tomorrow.revisionId)
        assertEquals(thursday.plusDays(1), tomorrow.effectiveFrom)
        val pending = StoredCycleRevision(8, thursday.plusDays(1), ScheduleCycleMode.WEEKLY, 7)
        val repeat = CycleDrafts.planSave(
            thursday,
            open,
            1,
            listOf(stored, pending),
            draft
        ) as CycleSavePlan.Write
        assertEquals(8L, repeat.revisionId)
        assertNull(repeat.effectiveFrom)
    }

    @Test
    fun inactiveEditAfterActivationIsEffectiveTodayAndDropsAPendingTomorrowRevision() {
        val draft = CycleDrafts.emptyWeekly()
        val history = StoredCycleRevision(3, monday, ScheduleCycleMode.WEEKLY, 7)
        val fresh = CycleDrafts.planSave(thursday, null, 1, listOf(history), draft) as CycleSavePlan.Write
        assertNull(fresh.revisionId)
        assertEquals(thursday, fresh.effectiveFrom)
        assertFalse(fresh.discardLater)
        val pending = StoredCycleRevision(8, thursday.plusDays(1), ScheduleCycleMode.WEEKLY, 7)
        val folded = CycleDrafts.planSave(
            thursday,
            null,
            1,
            listOf(history, pending),
            draft
        ) as CycleSavePlan.Write
        assertEquals(8L, folded.revisionId)
        assertEquals(thursday, folded.effectiveFrom)
        assertTrue(folded.discardLater)
        val todayRevision = StoredCycleRevision(4, thursday, ScheduleCycleMode.WEEKLY, 7)
        val replaced = CycleDrafts.planSave(
            thursday,
            null,
            1,
            listOf(history, todayRevision, pending),
            draft
        ) as CycleSavePlan.Write
        assertEquals(4L, replaced.revisionId)
        assertNull(replaced.effectiveFrom)
        assertTrue(replaced.discardLater)
        val again = CycleDrafts.planSave(thursday, null, 1, listOf(history, todayRevision), draft) as CycleSavePlan.Write
        assertEquals(4L, again.revisionId)
        assertFalse(again.discardLater)
    }

    @Test
    fun activeGeometryChangeIsBlockedAndHistoryStaysOutOfThePlan() {
        val open = OpenCycleGeometry(ScheduleCycleMode.WEEKLY, 7)
        val history = StoredCycleRevision(3, monday, ScheduleCycleMode.WEEKLY, 7)
        val blocked = CycleDrafts.planSave(
            thursday,
            open,
            1,
            listOf(history),
            CycleDraft(ScheduleCycleMode.AB, 14, emptyList())
        )
        assertTrue(blocked is CycleSavePlan.GeometryBlocked)
        val source = CycleDrafts.sourceRevision(thursday, 1, listOf(history))
        assertEquals(3L, source!!.id)
    }

    @Test
    fun midCycleRevisionKeepsBothOccurrencesAndTheProjectionAgrees() {
        val slot = RecurrencePlacement(11, 2, 0, 1, "Pull")
        val moved = RecurrencePlacement(11, 4, 0, 1, "Pull")
        val first = RecurrenceRevision(3, 1, monday, listOf(slot))
        val second = RecurrenceRevision(8, 1, thursday.plusDays(1), listOf(moved))
        val activation = RecurrenceActivation(
            id = 5,
            scheduleId = 1,
            startsOn = monday,
            cycleMode = ScheduleCycleMode.WEEKLY,
            cycleLengthDays = 7
        )
        val occurrences = RecurrenceEngine.occurrences(
            monday,
            monday.plusDays(6),
            listOf(activation),
            listOf(first, second)
        )
        assertEquals(listOf(LocalDate.of(2026, 4, 8), LocalDate.of(2026, 4, 10)), occurrences.map { it.nominalDate })
        assertEquals(listOf(11L, 11L), occurrences.map { it.slotId })
        assertEquals(listOf(3L, 8L), occurrences.map { it.revisionId })
        val projected = SchedulingProjection.project(
            ProjectionRequest(
                start = monday,
                endInclusive = monday.plusDays(6),
                purpose = ScheduleQueryPurpose.ACTIVE_PLANNING,
                access = SchedulingAccess(canActivelySchedule = true),
                schedules = listOf(ScheduleDefinition(1, "Push")),
                activations = listOf(activation),
                revisions = listOf(first, second),
                stored = emptyList()
            )
        )
        assertEquals(occurrences.map { it.nominalDate }, projected.map { it.nominalDate })
        assertEquals(listOf(11L, 11L), projected.map { it.slotId })
    }

    @Test
    fun moveChoicesFollowOrderAndCycleBounds() {
        val push = placed(1, day = 0, position = 0, name = "Push")
        val pull = placed(2, day = 0, position = 1, name = "Pull")
        val legs = placed(3, day = 0, position = 2, name = "Legs")
        val weekly = CycleDraft(ScheduleCycleMode.WEEKLY, 7, listOf(push, pull, legs))
        assertEquals(CycleMoveChoices(up = false, down = false, previousDay = false, nextDay = true), choicesOf(push, weekly.copy(slots = listOf(push))))
        assertFalse(CycleDrafts.moveChoices(weekly, push.key).up)
        assertTrue(CycleDrafts.moveChoices(weekly, push.key).down)
        assertFalse(CycleDrafts.moveChoices(weekly, push.key).previousDay)
        assertTrue(CycleDrafts.moveChoices(weekly, pull.key).up)
        assertTrue(CycleDrafts.moveChoices(weekly, pull.key).down)
        assertTrue(CycleDrafts.moveChoices(weekly, legs.key).up)
        assertFalse(CycleDrafts.moveChoices(weekly, legs.key).down)
        assertFalse(CycleDrafts.moveChoices(weekly, 99).any)
        val sunday = weekly.copy(slots = listOf(placed(4, day = 6, position = 0, name = "Rest")))
        assertFalse(CycleDrafts.moveChoices(sunday, 4).nextDay)
        assertTrue(CycleDrafts.moveChoices(sunday, 4).previousDay)
    }

    @Test
    fun sameDayReorderAndDayMovesKeepDistinctSlots() {
        val first = placed(10, day = 0, position = 0, name = "Push", templateId = 5)
        val second = placed(11, day = 0, position = 1, name = "Push", templateId = 5)
        var draft = CycleDraft(ScheduleCycleMode.WEEKLY, 7, listOf(first, second))
        draft = updated(CycleDrafts.moveInDay(draft, 10, 1, -1))
        assertEquals(listOf(11L, 10L), draft.onDay(0).map { it.slotId })
        assertEquals(listOf(5L, 5L), draft.onDay(0).map { it.templateId })
        draft = updated(CycleDrafts.moveToDay(draft, 10, 1, -1))
        assertEquals(listOf(11L), draft.onDay(0).map { it.slotId })
        assertEquals(listOf(10L), draft.onDay(1).map { it.slotId })
        assertTrue(CycleDrafts.moveToDay(draft, 10, 1, -1) is CycleEdit.Unchanged)
        assertTrue(CycleDrafts.moveToDay(draft, 10, -1, -1) is CycleEdit.Unchanged)
        assertTrue(CycleDrafts.moveToDay(draft, 10, 7, -1) is CycleEdit.Unchanged)
        assertTrue(CycleDrafts.moveInDay(draft, 11, -1, -1) is CycleEdit.Unchanged)
        draft = updated(CycleDrafts.replaceTemplate(draft, 11, 9, "Legs", -1))
        assertEquals("Push", draft.onDay(1).single().templateName)
        assertEquals(10L, draft.onDay(1).single().slotId)
        assertEquals("Legs", draft.onDay(0).single().templateName)
        draft = updated(CycleDrafts.remove(draft, 11, -1))
        assertEquals(listOf(10L), draft.slots.map { it.slotId })
        val open = OpenCycleGeometry(ScheduleCycleMode.WEEKLY, 7)
        val stored = StoredCycleRevision(3, monday, ScheduleCycleMode.WEEKLY, 7)
        val plan = CycleDrafts.planSave(thursday, open, 1, listOf(stored), draft) as CycleSavePlan.Write
        assertNull(plan.revisionId)
        assertEquals(thursday.plusDays(1), plan.effectiveFrom)
        assertEquals(listOf(10L), plan.slots.map { it.slotId })
        assertEquals(1, plan.slots.single().dayIndex)
    }

    @Test
    fun customAndAbMovementStayInsideTheCycle() {
        val custom = CycleDraft(
            ScheduleCycleMode.CUSTOM,
            3,
            listOf(placed(1, day = 2, position = 0, name = "Push"))
        )
        assertFalse(CycleDrafts.moveChoices(custom, 1).nextDay)
        assertTrue(CycleDrafts.moveChoices(custom, 1).previousDay)
        val moved = updated(CycleDrafts.moveToDay(custom, 1, 1, -1))
        assertEquals(1, moved.slots.single().dayIndex)
        assertTrue(CycleDrafts.moveToDay(moved, 1, 3, -1) is CycleEdit.Unchanged)
        val singleDay = CycleDraft(ScheduleCycleMode.CUSTOM, 1, listOf(placed(1, day = 0, position = 0, name = "Push")))
        assertFalse(CycleDrafts.moveChoices(singleDay, 1).any)

        val weekA = placed(6, day = 6, position = 0, name = "Push")
        val weekB = placed(7, day = 7, position = 0, name = "Pull")
        val ending = placed(13, day = 13, position = 0, name = "Legs")
        val ab = CycleDraft(ScheduleCycleMode.AB, 14, listOf(weekA, weekB, ending))
        assertTrue(CycleDrafts.moveChoices(ab, 6).nextDay)
        assertTrue(CycleDrafts.moveChoices(ab, 6).previousDay)
        assertTrue(CycleDrafts.moveChoices(ab, 7).previousDay)
        assertFalse(CycleDrafts.moveChoices(ab, 13).nextDay)
        assertFalse(CycleDrafts.moveChoices(CycleDraft(ScheduleCycleMode.AB, 14, listOf(placed(1, day = 0, position = 0, name = "A"))), 1).previousDay)
        val crossed = updated(CycleDrafts.moveToDay(ab, 6, 7, -1))
        assertEquals(listOf(7L, 6L), crossed.onDay(7).map { it.slotId })
        assertTrue(crossed.onDay(6).isEmpty())
        assertEquals(13, crossed.slots.single { it.slotId == 13L }.dayIndex)
        assertTrue(CycleDrafts.moveToDay(crossed, 13, 14, -1) is CycleEdit.Unchanged)
    }

    private fun choicesOf(slot: CycleSlot, draft: CycleDraft): CycleMoveChoices {
        return CycleDrafts.moveChoices(draft, slot.key)
    }

    private fun placed(
        id: Long,
        day: Int,
        position: Int,
        name: String,
        templateId: Long = id
    ): CycleSlot {
        return CycleSlot(
            slotId = id,
            key = id,
            dayIndex = day,
            position = position,
            templateId = templateId,
            templateName = name
        )
    }

    private fun updated(edit: CycleEdit): CycleDraft = (edit as CycleEdit.Updated).draft
}
