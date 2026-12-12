package app.mymusclemap.ui.plan

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.mymusclemap.R
import app.mymusclemap.domain.schedule.ScheduleCycleSummary
import app.mymusclemap.domain.schedule.SchedulePhase
import app.mymusclemap.domain.schedule.ScheduleSummary
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.testString
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class ScheduleListScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun freeListShowsARetainedCycleAndTheUpgradeRoute() {
        var explored = false
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduleListScreen(
                    state = ScheduleListUiState(
                        loading = false,
                        canManage = false,
                        items = listOf(
                            ScheduleSummary(
                                id = 4,
                                name = "Push",
                                active = false,
                                cycle = ScheduleCycleSummary(ScheduleCycleMode.WEEKLY, 7),
                                phase = SchedulePhase.ENTITLEMENT
                            )
                        )
                    ),
                    onCreate = {},
                    onRename = {},
                    onDuplicate = {},
                    onRequestDelete = {},
                    onDismissEditor = {},
                    onSubmitName = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                    onMessageConsumed = {},
                    onExplorePro = { explored = true }
                )
            }
        }
        composeRule.onNodeWithText("Push").assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.schedules_status_entitlement)).assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULE_READ_ONLY).assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULE_LIST_ADD).assertDoesNotExist()
        composeRule.onNodeWithTag(SCHEDULE_REACTIVATE_HINT).assertDoesNotExist()
        composeRule.onNodeWithTag(SCHEDULE_UPGRADE).performClick()
        assertTrue(explored)
    }

    @Test
    fun proListOffersReactivationWithoutAnUpgradePrompt() {
        var explored = false
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduleListScreen(
                    state = ScheduleListUiState(
                        loading = false,
                        canManage = true,
                        items = listOf(
                            ScheduleSummary(
                                id = 4,
                                name = "Push",
                                active = false,
                                cycle = ScheduleCycleSummary(ScheduleCycleMode.AB, 14),
                                phase = SchedulePhase.ENTITLEMENT
                            )
                        )
                    ),
                    onCreate = {},
                    onRename = {},
                    onDuplicate = {},
                    onRequestDelete = {},
                    onDismissEditor = {},
                    onSubmitName = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                    onMessageConsumed = {},
                    onExplorePro = { explored = true }
                )
            }
        }
        composeRule.onNodeWithTag(SCHEDULE_LIST_ADD).assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULE_REACTIVATE_HINT).assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULE_UPGRADE).assertDoesNotExist()
        composeRule.onNodeWithTag(SCHEDULE_READ_ONLY).assertDoesNotExist()
        assertFalse(explored)
    }

    @Test
    fun editOpensTheExistingScheduleWhenPlanningIsAvailable() {
        var opened: Long? = null
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduleListScreen(
                    state = ScheduleListUiState(
                        loading = false,
                        canManage = true,
                        items = listOf(
                            ScheduleSummary(
                                id = 4,
                                name = "Push",
                                active = true,
                                cycle = ScheduleCycleSummary(ScheduleCycleMode.WEEKLY, 7),
                                phase = SchedulePhase.ACTIVE
                            )
                        )
                    ),
                    onCreate = {},
                    onRename = {},
                    onDuplicate = {},
                    onRequestDelete = {},
                    onDismissEditor = {},
                    onSubmitName = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                    onMessageConsumed = {},
                    onOpen = { opened = it.id }
                )
            }
        }
        composeRule.onNodeWithTag(scheduleOverflowTag(4)).performClick()
        composeRule.onNodeWithTag(scheduleEditTag(4)).assertIsDisplayed().performClick()
        assertTrue(opened == 4L)
    }

    @Test
    fun freeOverflowKeepsInspectionWithoutAnEditAction() {
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduleListScreen(
                    state = ScheduleListUiState(
                        loading = false,
                        canManage = false,
                        items = listOf(
                            ScheduleSummary(
                                id = 4,
                                name = "Push",
                                active = true,
                                cycle = ScheduleCycleSummary(ScheduleCycleMode.WEEKLY, 7),
                                phase = SchedulePhase.ACTIVE
                            )
                        )
                    ),
                    onCreate = {},
                    onRename = {},
                    onDuplicate = {},
                    onRequestDelete = {},
                    onDismissEditor = {},
                    onSubmitName = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                    onMessageConsumed = {}
                )
            }
        }
        composeRule.onNodeWithTag(scheduleOverflowTag(4)).performClick()
        composeRule.onNodeWithTag(scheduleEditTag(4)).assertDoesNotExist()
        composeRule.onNodeWithTag(scheduleDeactivateTag(4)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduleDeleteTag(4)).assertIsDisplayed()
    }
}
