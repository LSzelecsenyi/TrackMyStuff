package app.mymusclemap.ui.plan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.mymusclemap.R
import app.mymusclemap.domain.calendar.CalendarWorkoutMark
import app.mymusclemap.domain.locale.AppLocale
import app.mymusclemap.domain.schedule.PlanDayState
import app.mymusclemap.domain.schedule.PlanWorkoutAction
import app.mymusclemap.domain.schedule.PlanWorkoutRow
import app.mymusclemap.domain.schedule.PlanWorkoutSource
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.testString
import app.mymusclemap.ui.components.UiFormatters
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class PlanCalendarScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val thursday = LocalDate.of(2026, 4, 9)
    private val friday = LocalDate.of(2026, 4, 10)

    @Test
    fun todayIsMarkedAndTheWeekStartsOnMonday() {
        composeRule.setContent { Host(selected = thursday) }
        composeRule.onAllNodesWithTag("calendar-today-marker", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithTag("plan-day-2026-04-09").assertIsDisplayed()
        composeRule.onNodeWithText(UiFormatters.longDateWithWeekday(thursday)).assertIsDisplayed()
        composeRule.onNodeWithTag("plan-day-2026-04-06").assertIsDisplayed()
        val monday = DayOfWeek.MONDAY.getDisplayName(TextStyle.SHORT, AppLocale.UI)
        composeRule.onAllNodesWithTag("calendar-weekday")[0].assertTextEquals(monday)
    }

    @Test
    fun expandingShowsTheMonthAndCollapseReturnsToTheWeek() {
        val ranges = mutableListOf<Pair<LocalDate, LocalDate>>()
        composeRule.setContent {
            Host(selected = thursday, onRange = { start, end -> ranges += start to end })
        }
        composeRule.onNodeWithTag(PLAN_CALENDAR_EXPAND).performClick()
        composeRule.onNodeWithTag("calendar-month-grid").assertIsDisplayed()
        composeRule.onNodeWithTag(PLAN_CALENDAR_PAGER).assertDoesNotExist()
        assertTrue(ranges.last().first.isBefore(LocalDate.of(2026, 4, 1)))
        assertTrue(ranges.last().second.isAfter(LocalDate.of(2026, 4, 30)))
        composeRule.onNodeWithTag("overview-calendar-collapse").performClick()
        composeRule.onNodeWithTag(PLAN_CALENDAR_PAGER).assertIsDisplayed()
        composeRule.onNodeWithTag("calendar-month-grid").assertDoesNotExist()
    }

    @Test
    fun monthAndYearArrowsMoveTheVisibleGrid() {
        composeRule.setContent {
            Host(selected = LocalDate.of(2026, 12, 16), month = YearMonth.of(2026, 12), startExpanded = true)
        }
        composeRule.onNodeWithText(UiFormatters.monthTitle(YearMonth.of(2026, 12))).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(testString(R.string.calendar_next_month)).performClick()
        composeRule.onNodeWithText(UiFormatters.monthTitle(YearMonth.of(2027, 1))).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(testString(R.string.calendar_previous_month)).performClick()
        composeRule.onNodeWithText(UiFormatters.monthTitle(YearMonth.of(2026, 12))).assertIsDisplayed()
    }

    @Test
    fun selectedDaySurvivesRestoration() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Host(selected = thursday) }
        composeRule.onNodeWithTag("plan-day-2026-04-10").performClick()
        composeRule.onNodeWithText(UiFormatters.longDateWithWeekday(friday)).assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText(UiFormatters.longDateWithWeekday(friday)).assertIsDisplayed()
    }

    @Test
    fun emptyDayShowsTheEmptyMessage() {
        composeRule.setContent { Host(selected = friday) }
        composeRule.onNodeWithText(testString(R.string.plan_calendar_empty)).assertIsDisplayed()
    }

    @Test
    fun severalWorkoutsStayOnSeparateRowsAndTheCounterStaysReadable() {
        composeRule.setContent { Host(selected = thursday, rows = sampleRows(), days = sampleDays()) }
        composeRule.onNodeWithText("1/3").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar-planned-outline").assertIsDisplayed()
        composeRule.onNodeWithText("Push Day").assertIsDisplayed()
        composeRule.onNodeWithText("Upper Body").assertIsDisplayed()
        composeRule.onNodeWithText("Zone 2 Cycling").assertIsDisplayed()
        composeRule.onNodeWithText("Easy Run").assertIsDisplayed()
        val thursdayName = DayOfWeek.THURSDAY.getDisplayName(TextStyle.FULL, AppLocale.UI)
        composeRule.onNodeWithText(
            testString(R.string.plan_calendar_source, "Strength", thursdayName)
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            testString(
                R.string.plan_calendar_source,
                "Strength A/B",
                testString(R.string.schedule_editor_week_a)
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(
            testString(
                R.string.plan_calendar_source,
                "Cycling",
                testString(R.string.plan_calendar_custom_day, 4, 10)
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("plan-workout-source-manual-9").assertDoesNotExist()
        composeRule.onAllNodesWithText(testString(R.string.plan_calendar_planned))[0].assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.plan_calendar_in_progress)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.workout_status_completed)).assertIsDisplayed()
    }

    @Test
    fun aCompletedWorkoutOpensItsExistingDetail() {
        var opened: Long? = null
        composeRule.setContent {
            Host(
                selected = thursday,
                rows = sampleRows(),
                onOpen = { opened = it }
            )
        }
        composeRule.onNodeWithTag("plan-workout-manual-9").performClick()
        assertEquals(9L, opened)
    }

    @Test
    fun selectedDayShowsOnlyTheActionsThatApply() {
        var skipped = false
        var restored = false
        var removed = false
        var started: String? = null
        composeRule.setContent {
            Host(
                selected = thursday,
                rows = actionRows(),
                canEdit = true,
                onAdd = {},
                onSkip = { skipped = true },
                onRestore = { restored = true },
                onRemove = { removed = true },
                onStart = { started = it.key }
            )
        }
        composeRule.onNodeWithTag("plan-add-workout").assertIsDisplayed()
        composeRule.onNodeWithTag("plan-action-start-push").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan-action-start-manual").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("plan-action-resume-ab").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("plan-action-start-skipped").assertCountEquals(0)
        composeRule.onNodeWithTag("plan-action-skip-push").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan-action-restore-skipped").performScrollTo().performClick()
        composeRule.onNodeWithTag("plan-action-remove-manual").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("plan-action-skip-skipped").assertCountEquals(0)
        composeRule.onAllNodesWithTag("plan-action-move-ab").assertCountEquals(0)
        assertTrue("skip=$skipped restore=$restored remove=$removed", skipped && restored && removed)
        assertEquals("push", started)
    }

    @Test
    fun aFutureDayDoesNotOfferStartForAPlannedOccurrence() {
        composeRule.setContent {
            Host(
                selected = friday,
                rows = actionRows(),
                canEdit = true,
                showSelectedRows = true
            )
        }
        composeRule.onAllNodesWithTag("plan-action-start-push").assertCountEquals(0)
        composeRule.onAllNodesWithTag("plan-action-start-manual").assertCountEquals(0)
        composeRule.onNodeWithTag("plan-action-resume-ab").performScrollTo().assertIsDisplayed()
    }

    @androidx.compose.runtime.Composable
    private fun Host(
        selected: LocalDate,
        month: YearMonth = YearMonth.of(2026, 4),
        startExpanded: Boolean = false,
        rows: List<PlanWorkoutRow> = emptyList(),
        days: Map<LocalDate, PlanDayState> = emptyMap(),
        canEdit: Boolean = false,
        onAdd: (() -> Unit)? = null,
        onSkip: (PlanWorkoutAction.Recurring) -> Unit = {},
        onRestore: (PlanWorkoutAction.Recurring) -> Unit = {},
        onRemove: (PlanWorkoutAction.Manual) -> Unit = {},
        onStart: (PlanWorkoutRow) -> Unit = {},
        showSelectedRows: Boolean = false,
        onRange: (LocalDate, LocalDate) -> Unit = { _, _ -> },
        onOpen: (Long) -> Unit = {}
    ) {
        var selectedText by rememberSaveable { mutableStateOf(selected.toString()) }
        var expanded by rememberSaveable { mutableStateOf(startExpanded) }
        var monthText by rememberSaveable { mutableStateOf(month.toString()) }
        val current = LocalDate.parse(selectedText)
        WeightTrackerThemeForPreview {
            PlanCalendarPane(
                today = thursday,
                selectedDate = current,
                expanded = expanded,
                displayedMonth = YearMonth.parse(monthText),
                days = days,
                rows = if (current == thursday || showSelectedRows) rows else emptyList(),
                onStart = onStart,
                failed = false,
                canEdit = canEdit,
                onAdd = onAdd,
                onSelect = { selectedText = it.toString() },
                onExpanded = { expanded = it },
                onMonth = { monthText = it.toString() },
                onVisibleRange = onRange,
                onOpenSession = onOpen,
                onSkip = onSkip,
                onRestore = onRestore,
                onRemove = onRemove
            )
        }
    }

    private fun sampleDays(): Map<LocalDate, PlanDayState> {
        return mapOf(thursday to PlanDayState(CalendarWorkoutMark.Planned, completed = 1, scheduled = 3))
    }

    private fun sampleRows(): List<PlanWorkoutRow> {
        return listOf(
            PlanWorkoutRow(
                key = "push",
                templateName = "Push Day",
                source = PlanWorkoutSource.Schedule("Strength", ScheduleCycleMode.WEEKLY, 3, 7),
                status = ScheduledWorkoutStatus.PLANNED,
                sessionId = null
            ),
            PlanWorkoutRow(
                key = "ab",
                templateName = "Upper Body",
                source = PlanWorkoutSource.Schedule("Strength A/B", ScheduleCycleMode.AB, 3, 14),
                status = ScheduledWorkoutStatus.IN_PROGRESS,
                sessionId = 4
            ),
            PlanWorkoutRow(
                key = "cycle",
                templateName = "Zone 2 Cycling",
                source = PlanWorkoutSource.Schedule("Cycling", ScheduleCycleMode.CUSTOM, 3, 10),
                status = ScheduledWorkoutStatus.PLANNED,
                sessionId = null
            ),
            PlanWorkoutRow(
                key = "manual-9",
                templateName = "Easy Run",
                source = PlanWorkoutSource.None,
                status = ScheduledWorkoutStatus.COMPLETED,
                sessionId = 9
            )
        )
    }

    private fun actionRows(): List<PlanWorkoutRow> {
        return listOf(
            PlanWorkoutRow(
                key = "push",
                templateName = "Push Day",
                source = PlanWorkoutSource.Schedule("Strength", ScheduleCycleMode.WEEKLY, 3, 7),
                status = ScheduledWorkoutStatus.PLANNED,
                sessionId = null,
                action = PlanWorkoutAction.Recurring(5, 11, thursday, skipped = false, mutable = true),
                templateId = 1L
            ),
            PlanWorkoutRow(
                key = "skipped",
                templateName = "Pull Day",
                source = PlanWorkoutSource.Schedule("Strength", ScheduleCycleMode.WEEKLY, 3, 7),
                status = ScheduledWorkoutStatus.PLANNED,
                sessionId = null,
                skipped = true,
                action = PlanWorkoutAction.Recurring(5, 12, thursday, skipped = true, mutable = true)
            ),
            PlanWorkoutRow(
                key = "ab",
                templateName = "Upper Body",
                source = PlanWorkoutSource.Schedule("Strength A/B", ScheduleCycleMode.AB, 3, 14),
                status = ScheduledWorkoutStatus.IN_PROGRESS,
                sessionId = 4,
                action = PlanWorkoutAction.Recurring(5, 13, thursday, skipped = false, mutable = false)
            ),
            PlanWorkoutRow(
                key = "manual",
                templateName = "Easy Run",
                source = PlanWorkoutSource.None,
                status = ScheduledWorkoutStatus.PLANNED,
                sessionId = null,
                action = PlanWorkoutAction.Manual(9, mutable = true),
                templateId = 9L
            )
        )
    }
}
