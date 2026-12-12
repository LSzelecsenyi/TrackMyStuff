package app.mymusclemap.ui.plan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.mymusclemap.R
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.schedule.CycleDrafts
import app.mymusclemap.domain.schedule.CycleEdit
import app.mymusclemap.domain.schedule.CycleSlot
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.testString
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class ScheduleCycleEditorScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun oneWorkoutUsesDirectDayMovesAndKeepsItsIdentity() {
        val harness = Harness(weekly(placed(1, 0, 0, "Push")))
        show(harness)
        composeRule.onNodeWithTag(scheduleEditorMoveTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMoveUpTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMoveDownTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMovePreviousTag(1)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(testString(R.string.schedule_editor_change, "Push")).assertIsDisplayed()
        clickTagged(scheduleEditorMoveNextTag(1))
        assertEquals(listOf(1L), harness.draft.onDay(1).map { it.slotId })
        assertTrue(harness.draft.onDay(0).isEmpty())
        composeRule.onNodeWithTag(scheduleEditorMoveTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_SAVE).assertIsDisplayed()
        composeRule.onNodeWithText("Morning plan").assertIsDisplayed()
    }

    @Test
    fun multiWorkoutPopupShowsOnlyPossibleMoves() {
        val harness = Harness(
            weekly(
                placed(1, 0, 0, "Push"),
                placed(2, 0, 1, "Pull"),
                placed(3, 0, 2, "Legs")
            )
        )
        show(harness)
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(1)).assertDoesNotExist()
        openMove(1)
        composeRule.onNodeWithTag(scheduleEditorMoveUpTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMoveDownTag(1)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMovePreviousTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(1)).assertIsDisplayed()
        dismissMove(1, scheduleEditorMoveDownTag(1))
        openMove(2)
        composeRule.onNodeWithTag(scheduleEditorMoveUpTag(2)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveDownTag(2)).assertIsDisplayed()
        dismissMove(2, scheduleEditorMoveUpTag(2))
        openMove(3)
        composeRule.onNodeWithTag(scheduleEditorMoveDownTag(3)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMoveUpTag(3)).performClick()
        menuClosed(scheduleEditorMoveUpTag(3))
        assertEquals(listOf(1L, 3L, 2L), harness.draft.onDay(0).map { it.slotId })
        val upper = composeRule.onNodeWithTag(scheduleEditorSlotTag(3)).fetchSemanticsNode().boundsInRoot.top
        val lower = composeRule.onNodeWithTag(scheduleEditorSlotTag(2)).fetchSemanticsNode().boundsInRoot.top
        assertTrue(upper < lower)
    }

    @Test
    fun directPreviousDayAppendsTheSlotAndSwitchesBothDays() {
        val harness = Harness(
            weekly(
                placed(1, 0, 0, "Push"),
                placed(2, 1, 0, "Pull")
            )
        )
        show(harness)
        composeRule.onNodeWithTag(scheduleEditorMoveTag(2)).assertDoesNotExist()
        clickTagged(scheduleEditorMovePreviousTag(2))
        assertEquals(listOf(1L, 2L), harness.draft.onDay(0).map { it.slotId })
        assertTrue(harness.draft.onDay(1).isEmpty())
        composeRule.onNodeWithTag(scheduleEditorMoveTag(1)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveTag(2)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(1)).assertDoesNotExist()
    }

    @Test
    fun sundayDoesNotOfferADayBeyondTheWeeklyCycle() {
        val harness = Harness(weekly(placed(7, 6, 0, "Rest")))
        show(harness)
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_LIST)
            .performScrollToNode(hasTestTag(scheduleEditorMovePreviousTag(7)))
        composeRule.onNodeWithTag(scheduleEditorMovePreviousTag(7)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(7)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMoveTag(7)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMoveUpTag(7)).assertDoesNotExist()
        assertEquals(6, harness.draft.slots.single().dayIndex)
    }

    @Test
    fun dayLayoutFollowsTheWorkoutCount() {
        val harness = Harness(weekly(placed(1, 0, 0, "Push")))
        show(harness)
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(1)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorAddTag(0)).performClick()
        composeRule.onNodeWithTag(scheduleEditorMoveTag(1)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveTag(-9)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorRemoveTag(-9)).performClick()
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(1)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveTag(1)).assertDoesNotExist()
        assertEquals(listOf(1L), harness.draft.slots.map { it.slotId })
    }

    @Test
    fun twoSlotsWithTheSameTemplateReplaceAndRemoveIndependently() {
        val harness = Harness(
            weekly(
                placed(1, 0, 0, "Push", templateId = 5),
                placed(2, 0, 1, "Push", templateId = 5)
            )
        )
        show(harness)
        composeRule.onNodeWithTag(scheduleEditorSlotTag(1)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorSlotTag(2)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorReplaceTag(2)).performClick()
        assertEquals(2L, harness.replaced)
        assertEquals(2L, harness.draft.slots.single { it.templateName == "Legs" }.slotId)
        assertEquals("Push", harness.draft.slots.single { it.slotId == 1L }.templateName)
        composeRule.onNodeWithTag(scheduleEditorRemoveTag(1)).performClick()
        assertEquals(listOf(2L), harness.draft.slots.map { it.slotId })
        composeRule.onNodeWithTag(scheduleEditorSlotTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorSlotTag(2)).assertIsDisplayed()
    }

    @Test
    fun emptyDayOffersAddAndCreatesAnIndependentSlot() {
        val harness = Harness(CycleDraft(ScheduleCycleMode.CUSTOM, 1, emptyList()))
        show(harness)
        composeRule.onNodeWithText(testString(R.string.schedule_editor_day, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.schedule_editor_empty_day)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorAddTag(0)).performClick()
        composeRule.onNodeWithText(testString(R.string.schedule_editor_empty_day)).assertDoesNotExist()
        composeRule.onNodeWithText("New").assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorSlotTag(-9)).assertIsDisplayed()
        assertNull(harness.draft.slots.single().slotId)
        assertEquals(0, harness.draft.slots.single().dayIndex)
        composeRule.onNodeWithTag(scheduleEditorSlotTag(1)).assertDoesNotExist()
    }

    @Test
    fun weeklyEditorUsesWeekdayHeadings() {
        val harness = Harness(weekly(placed(1, 0, 0, "Push")))
        show(harness)
        composeRule.onNodeWithText(testString(R.string.schedule_editor_monday)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorModeTag(ScheduleCycleMode.WEEKLY)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorSlotTag(1)).assertIsDisplayed()
    }

    @Test
    fun abWeeksStayIndependentWhenASlotMovesAcrossTheBoundary() {
        val harness = Harness(
            CycleDraft(
                ScheduleCycleMode.AB,
                14,
                listOf(placed(1, 0, 0, "Push"), placed(2, 7, 0, "Pull"))
            )
        )
        show(harness)
        composeRule.onNodeWithText("Push").assertIsDisplayed()
        composeRule.onNodeWithText("Pull").assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.schedule_editor_week_b)).performClick()
        composeRule.onNodeWithText("Pull").assertIsDisplayed()
        composeRule.onNodeWithText("Push").assertDoesNotExist()
        clickTagged(scheduleEditorMovePreviousTag(2))
        assertEquals(6, harness.draft.slots.single { it.slotId == 2L }.dayIndex)
        assertEquals(0, harness.draft.slots.single { it.slotId == 1L }.dayIndex)
        val weekA = testString(R.string.schedule_editor_week_a)
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_LIST).performScrollToNode(hasText(weekA))
        composeRule.onNodeWithText(weekA).performClick()
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_LIST)
            .performScrollToNode(hasTestTag(scheduleEditorSlotTag(1)))
        composeRule.onNodeWithText("Push").assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_LIST)
            .performScrollToNode(hasTestTag(scheduleEditorSlotTag(2)))
        composeRule.onNodeWithText("Pull").assertIsDisplayed()
    }

    @Test
    fun customCycleOmitsTheMovePastItsLastDay() {
        val harness = Harness(
            CycleDraft(
                ScheduleCycleMode.CUSTOM,
                4,
                listOf(placed(1, 0, 0, "Start"), placed(4, 3, 0, "End"))
            )
        )
        show(harness)
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_LIST)
            .performScrollToNode(hasTestTag(scheduleEditorMovePreviousTag(4)))
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(4)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMovePreviousTag(4)).performClick()
        assertEquals(2, harness.draft.slots.single { it.slotId == 4L }.dayIndex)
        assertEquals(0, harness.draft.slots.single { it.slotId == 1L }.dayIndex)
        composeRule.onNodeWithText(testString(R.string.schedule_editor_day, 3)).assertIsDisplayed()
    }

    @Test
    fun freeInspectionHidesEditingActions() {
        val harness = Harness(weekly(placed(1, 0, 0, "Push")))
        show(harness, canManage = false)
        composeRule.onNodeWithText("Push").assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULE_READ_ONLY).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleEditorMoveTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorAddTag(0)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorReplaceTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorRemoveTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleEditorMoveNextTag(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_SAVE).assertDoesNotExist()
    }

    @Test
    fun dismissingTheMovePopupLeavesTheDraftUnchanged() {
        val harness = Harness(weekly(placed(1, 0, 0, "Push"), placed(2, 0, 1, "Pull")))
        show(harness)
        openMove(2)
        composeRule.onNodeWithTag(scheduleEditorMoveUpTag(2)).assertIsDisplayed()
        dismissMove(2, scheduleEditorMoveUpTag(2))
        assertFalse(harness.backed)
        assertEquals(listOf(1L, 2L), harness.draft.onDay(0).map { it.slotId })
        composeRule.onNodeWithText("Morning plan").assertIsDisplayed()
    }

    private fun clickTagged(tag: String) {
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_LIST).performScrollToNode(hasTestTag(tag))
        composeRule.onNodeWithTag(tag).performClick()
    }

    private fun openMove(key: Long) {
        clickTagged(scheduleEditorMoveTag(key))
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(scheduleEditorMoveUpTag(key)).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag(scheduleEditorMoveDownTag(key)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun dismissMove(key: Long, openTag: String) {
        composeRule.onNodeWithTag(scheduleEditorMoveTag(key)).performClick()
        menuClosed(openTag)
    }

    private fun menuClosed(tag: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun activeUpdateConfirmationCanBeDismissedWithoutSaving() {
        val harness = Harness(CycleDrafts.emptyWeekly())
        show(harness, confirmActiveUpdate = true)
        composeRule.onNodeWithText(testString(R.string.schedule_editor_active_update_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.schedule_editor_active_update_message)).assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULE_EDITOR_ACTIVE_KEEP).performClick()
        assertTrue(harness.keptEditing)
        assertFalse(harness.confirmedUpdate)
    }

    private fun show(
        harness: Harness,
        canManage: Boolean = true,
        confirmActiveUpdate: Boolean = false
    ) {
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduleCycleEditorScreen(
                    state = CycleEditorUiState(
                        loading = false,
                        canManage = canManage,
                        name = "Morning plan",
                        draft = harness.draft,
                        dirty = true,
                        showingWeekB = harness.weekB,
                        confirmActiveUpdate = confirmActiveUpdate
                    ),
                    onNameChange = {},
                    onMode = {},
                    onStepLength = {},
                    onShowWeekB = { harness.weekB = it },
                    onCopyWeek = {},
                    onAdd = { day ->
                        harness.draft = updated(CycleDrafts.addWorkout(harness.draft, day, 9, "New", -9))
                    },
                    onRemove = { key ->
                        harness.draft = updated(CycleDrafts.remove(harness.draft, key, -9))
                    },
                    onReplace = { key ->
                        harness.replaced = key
                        harness.draft = updated(CycleDrafts.replaceTemplate(harness.draft, key, 8, "Legs", -9))
                    },
                    onMove = { key, direction ->
                        harness.draft = updated(CycleDrafts.moveInDay(harness.draft, key, direction, -9))
                    },
                    onMoveDay = { key, day ->
                        harness.draft = updated(CycleDrafts.moveToDay(harness.draft, key, day, -9))
                    },
                    onPickTemplate = {},
                    onDismissPicker = {},
                    onSave = {},
                    onBack = { harness.backed = true },
                    onConfirmLeave = {},
                    onDismissLeave = {},
                    onConfirmTruncate = {},
                    onDismissTruncate = {},
                    onConfirmWeekReplace = {},
                    onDismissWeekReplace = {},
                    onConfirmActiveUpdate = { harness.confirmedUpdate = true },
                    onDismissActiveUpdate = { harness.keptEditing = true },
                    onDismissGeometry = {},
                    onMessageConsumed = {}
                )
            }
        }
    }

    private class Harness(initial: CycleDraft) {
        var draft by mutableStateOf(initial)
        var weekB by mutableStateOf(false)
        var replaced: Long? = null
        var backed = false
        var keptEditing = false
        var confirmedUpdate = false
    }

    private fun weekly(vararg slots: CycleSlot): CycleDraft {
        return CycleDraft(ScheduleCycleMode.WEEKLY, 7, slots.toList())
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
