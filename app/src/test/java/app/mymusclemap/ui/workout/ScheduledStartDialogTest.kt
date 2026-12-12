package app.mymusclemap.ui.workout

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.mymusclemap.R
import app.mymusclemap.domain.workout.QuickStartOccurrence
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.testString
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ScheduledStartDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun oneMatchOffersScheduledAndExtraActions() {
        var scheduled: String? = null
        var extra = false
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduledStartDialog(
                    prompt = ScheduledStartPrompt(7, "Push Day", listOf(choice("morning", "Morning"))),
                    starting = false,
                    onScheduled = { scheduled = it.key },
                    onExtra = { extra = true },
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText(testString(R.string.scheduled_start_title, "Push Day")).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.scheduled_start_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULED_START_SCHEDULED).performClick()
        assertEquals("morning", scheduled)
        assertEquals(false, extra)
    }

    @Test
    fun severalMatchesStaySeparateAndExtraStartsNothingScheduled() {
        var chosen: String? = null
        var extra = false
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduledStartDialog(
                    prompt = ScheduledStartPrompt(
                        7,
                        "Push Day",
                        listOf(
                            choice("morning", "Morning"),
                            choice("evening", "Evening", dayIndex = 3)
                        )
                    ),
                    starting = false,
                    onScheduled = { chosen = it.key },
                    onExtra = { extra = true },
                    onDismiss = {}
                )
            }
        }
        composeRule.onNodeWithText(testString(R.string.scheduled_start_which)).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduledStartChoiceTag("morning")).assertIsDisplayed()
        composeRule.onNodeWithTag(scheduledStartChoiceTag("evening")).assertIsDisplayed()
        composeRule.onNodeWithText("Morning", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Evening", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULED_START_EXTRA).performClick()
        assertNull(chosen)
        assertEquals(true, extra)
    }

    @Test
    fun scheduledAndExtraButtonsShareOneCenteredWidth() {
        showSingle()
        val scheduled = composeRule.onNodeWithTag(SCHEDULED_START_SCHEDULED).getUnclippedBoundsInRoot()
        val extra = composeRule.onNodeWithTag(SCHEDULED_START_EXTRA).getUnclippedBoundsInRoot()
        assertEquals(scheduled.left, extra.left)
        assertEquals(scheduled.right, extra.right)
        assertEquals(scheduled.right - scheduled.left, extra.right - extra.left)
        assertEquals(scheduled.bottom - scheduled.top, extra.bottom - extra.top)
        composeRule.onNodeWithTag(SCHEDULED_START_SCHEDULED).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag(SCHEDULED_START_EXTRA).assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(qualifiers = "hu")
    fun hungarianCopyKeepsTheSharedButtonWidth() {
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduledStartDialog(
                    prompt = ScheduledStartPrompt(7, "Mellnap", listOf(choice("reggel", "Reggel"))),
                    starting = false,
                    onScheduled = {},
                    onExtra = {},
                    onDismiss = {}
                )
            }
        }
        val scheduled = composeRule.onNodeWithTag(SCHEDULED_START_SCHEDULED).getUnclippedBoundsInRoot()
        val extra = composeRule.onNodeWithTag(SCHEDULED_START_EXTRA).getUnclippedBoundsInRoot()
        assertEquals(scheduled.left, extra.left)
        assertEquals(scheduled.right - scheduled.left, extra.right - extra.left)
        assertEquals(scheduled.bottom - scheduled.top, extra.bottom - extra.top)
        composeRule.onNodeWithTag(SCHEDULED_START_SCHEDULED).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(testString(R.string.scheduled_start_scheduled)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.scheduled_start_extra)).assertIsDisplayed()
    }

    private fun showSingle() {
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ScheduledStartDialog(
                    prompt = ScheduledStartPrompt(7, "Push Day", listOf(choice("morning", "Morning"))),
                    starting = false,
                    onScheduled = {},
                    onExtra = {},
                    onDismiss = {}
                )
            }
        }
    }

    private fun choice(key: String, schedule: String, dayIndex: Int? = 0): QuickStartOccurrence {
        return QuickStartOccurrence(
            key = key,
            templateId = 7,
            templateName = "Push Day",
            scheduleName = schedule,
            manual = false,
            materializedId = null,
            activationId = 1,
            slotId = 2,
            nominalDate = LocalDate.of(2026, 9, 15),
            sessionId = null,
            inProgress = false,
            dayIndex = dayIndex,
            cycleMode = ScheduleCycleMode.WEEKLY,
            cycleLengthDays = 7
        )
    }
}
