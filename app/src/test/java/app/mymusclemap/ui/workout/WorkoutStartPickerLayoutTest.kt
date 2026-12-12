package app.mymusclemap.ui.workout

import app.mymusclemap.R
import app.mymusclemap.testString
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mymusclemap.domain.workout.QuickStartOccurrence
import app.mymusclemap.domain.workout.ScheduledWorkout
import app.mymusclemap.domain.workout.SessionStatus
import app.mymusclemap.domain.workout.TemplateListItem
import app.mymusclemap.domain.workout.TemplateMuscleSummary
import app.mymusclemap.domain.workout.WorkoutTemplate
import app.mymusclemap.domain.theme.ThemeSeeds
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2000dp")
class WorkoutStartPickerLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun givenActiveTemplatesWhenPickerOpensThenRowsAreFullWidthSortedAndHaveNoPlayButtons() {
        render(
            templates = listOf(
                templateItem(2, "Alma", 2, 6),
                templateItem(1, "Álló evezés", 4, 14),
                templateItem(3, "Záró", 1, 2)
            )
        )
        composeRule.onNodeWithTag(START_PICKER_SHEET).assertIsDisplayed()
        composeRule.onNodeWithTag(START_PICKER_TITLE).assertIsDisplayed()
        val alma = composeRule.onNodeWithTag(startPickerRowTag(2)).getBoundsInRoot()
        val allo = composeRule.onNodeWithTag(startPickerRowTag(1)).getBoundsInRoot()
        val zaro = composeRule.onNodeWithTag(startPickerRowTag(3)).getBoundsInRoot()
        assertTrue(alma.top < allo.top)
        assertTrue(allo.top < zaro.top)
        composeRule.onNodeWithText(testString(R.string.template_row_meta, 4, 14)).assertIsDisplayed()
        assertTrue("row height ${alma.bottom - alma.top}", alma.bottom - alma.top >= 48.dp)
        assertTrue("row width ${alma.right - alma.left}", alma.right - alma.left >= 300.dp)
        composeRule.onNodeWithText(testString(R.string.action_manage_templates)).assertIsDisplayed()
    }

    @Test
    fun givenATemplateWhenTheRowIsTappedThenNoBodyWeightFieldOrDialogAppears() {
        render(templates = listOf(templateItem(4, "Push – Kondipark", 3, 8)))
        composeRule.onNodeWithTag(startPickerRowTag(4)).performClick()
        composeRule.onNodeWithTag(START_PICKER_SHEET).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.field_weight)).assertDoesNotExist()
        composeRule.onAllNodesWithTag("workout-hub-start-weight").assertCountEquals(0)
        composeRule.onAllNodesWithTag("workout-hub-start-sheet").assertCountEquals(0)
    }

    @Test
    fun givenATemplateWhenTheRowIsTappedTwiceThenStartRunsOnce() {
        var starts = 0
        render(
            templates = listOf(templateItem(4, "Push – Kondipark", 3, 8)),
            onSelect = { starts += 1 }
        )
        composeRule.onNodeWithTag(startPickerRowTag(4)).performClick()
        composeRule.onNodeWithTag(startPickerRowTag(4)).performClick()
        assertEquals(1, starts)
        composeRule.onNodeWithTag(START_PICKER_SHEET).assertIsDisplayed()
    }

    @Test
    fun givenNoTemplatesWhenPickerOpensThenEmptyStateAndCreateActionAreVisible() {
        var created = 0
        render(
            templates = emptyList(),
            onCreate = { created += 1 }
        )
        composeRule.onNodeWithTag(START_PICKER_EMPTY).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.template_empty_active_title)).assertIsDisplayed()
        composeRule.onNodeWithTag(START_PICKER_CREATE).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.action_create_template)).performClick()
        composeRule.onNodeWithText(testString(R.string.action_create_template)).performClick()
        assertEquals(1, created)
        composeRule.onAllNodesWithText(testString(R.string.action_manage_templates)).assertCountEquals(0)
    }

    @Test
    fun givenManageActionWhenTappedTwiceThenItFiresOnce() {
        var managed = 0
        render(
            templates = listOf(templateItem(1, "Push", 1, 2)),
            onManage = { managed += 1 }
        )
        composeRule.onNodeWithTag(START_PICKER_MANAGE).performClick()
        composeRule.onNodeWithTag(START_PICKER_MANAGE).performClick()
        assertEquals(1, managed)
    }

    @Test
    fun givenTodaySchedulesWhenPickerOpensThenTheySitAboveTemplatesWithoutDuplication() {
        render(
            templates = listOf(templateItem(3, "Záró", 1, 2)),
            todayPlanned = listOf(scheduled(10, "Push A")),
            todayInProgress = listOf(scheduled(11, "Pull A", inProgress = true))
        )
        composeRule.onNodeWithTag(START_PICKER_TODAY_SECTION).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.quick_start_today_section)).assertIsDisplayed()
        val planned = composeRule.onNodeWithTag(startPickerScheduledRowTag(10)).getBoundsInRoot()
        val inProgress = composeRule.onNodeWithTag(startPickerScheduledRowTag(11)).getBoundsInRoot()
        val remaining = composeRule.onNodeWithTag(startPickerRowTag(3)).getBoundsInRoot()
        assertTrue(planned.top < inProgress.top)
        assertTrue(inProgress.top < remaining.top)
        composeRule.onNodeWithTag(startPickerScheduledRowTag(10)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.set_status_pending)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.action_continue)).assertIsDisplayed()
        composeRule.onAllNodesWithText("Push A").assertCountEquals(1)
        composeRule.onAllNodesWithTag(START_PICKER_TODAY_SECTION).assertCountEquals(1)
        assertTrue(planned.bottom - planned.top >= 48.dp)
    }

    @Test
    fun givenNoTodaySchedulesWhenPickerOpensThenTodayHeaderIsAbsent() {
        render(templates = listOf(templateItem(4, "Push – Kondipark", 3, 8)))
        composeRule.onAllNodesWithTag(START_PICKER_TODAY_SECTION).assertCountEquals(0)
        composeRule.onAllNodesWithText(testString(R.string.quick_start_today_section)).assertCountEquals(0)
        composeRule.onNodeWithTag(startPickerRowTag(4)).assertIsDisplayed()
    }

    @Test
    fun givenFontScale13WhenPickerAppearsThenRowsStay48DpWithoutOverflow() {
        render(
            templates = listOf(templateItem(9, "Nagyon hosszú edzéstervnév keskeny telefonra", 2, 4)),
            fontScale = 1.3f
        )
        val row = composeRule.onNodeWithTag(startPickerRowTag(9)).getBoundsInRoot()
        val manage = composeRule.onNodeWithTag(START_PICKER_MANAGE).getBoundsInRoot()
        assertTrue(row.bottom - row.top >= 48.dp)
        assertTrue(manage.bottom - manage.top >= 48.dp)
        assertTrue("row overflow $row", row.right <= 360.dp + 8.dp)
        assertTrue(manage.right <= 360.dp + 8.dp)
    }

    @Test
    fun quickActionsResumeAScheduledRowAndOpenPlanWithoutStartingIt() {
        var resumed = 0
        var plans = 0
        var starts = 0
        val planned = QuickStartOccurrence(
            key = "r-5-11-2026-04-09",
            templateId = 1,
            templateName = "Pull",
            scheduleName = "Strength",
            manual = false,
            materializedId = null,
            activationId = 5,
            slotId = 11,
            nominalDate = java.time.LocalDate.of(2026, 4, 9),
            sessionId = null,
            inProgress = false
        )
        render(
            templates = emptyList(),
            occurrences = listOf(planned),
            resumeAvailable = true,
            onResume = { resumed += 1 },
            onStartOccurrence = { starts += 1 },
            onOpenPlan = { plans += 1 }
        )
        composeRule.onNodeWithTag(START_PICKER_RESUME).assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("workout-quick-r-5-11-2026-04-09").assertIsNotEnabled()
        composeRule.onNodeWithText("Strength").assertIsDisplayed()
        composeRule.onNodeWithTag(START_PICKER_PLAN).assertIsDisplayed()
        assertEquals(1, resumed)
        assertEquals(0, starts)
        assertEquals(0, plans)
    }

    @Test
    fun openPlanIsAvailableWhileAnActiveWorkoutBlocksScheduledStart() {
        var plans = 0
        var starts = 0
        val planned = QuickStartOccurrence(
            key = "r-5-11-2026-04-09",
            templateId = 1,
            templateName = "Pull",
            scheduleName = "Strength",
            manual = false,
            materializedId = null,
            activationId = 5,
            slotId = 11,
            nominalDate = java.time.LocalDate.of(2026, 4, 9),
            sessionId = null,
            inProgress = false
        )
        render(
            templates = emptyList(),
            occurrences = listOf(planned),
            resumeAvailable = true,
            onStartOccurrence = { starts += 1 },
            onOpenPlan = { plans += 1 }
        )
        composeRule.onNodeWithTag("workout-quick-r-5-11-2026-04-09").assertIsNotEnabled()
        composeRule.onNodeWithTag(START_PICKER_PLAN).performClick()
        assertEquals(0, starts)
        assertEquals(1, plans)
    }

    @Test
    fun oneScheduledWorkoutUsesAHighlightedCardAboveTheOrdinaryList() {
        var started: String? = null
        val planned = occurrence("today", templateId = 1, name = "Plan 1", schedule = "Schedule")
        render(
            templates = listOf(templateItem(1, "Plan 1", 1, 4)),
            occurrences = listOf(planned),
            onStartOccurrence = { started = it.key },
            darkTheme = true
        )
        val card = composeRule.onNodeWithTag(startPickerPlannedCardTag("today"))
        val cardBounds = card.getBoundsInRoot()
        val label = composeRule.onNodeWithTag(START_PICKER_TODAY_SECTION).getBoundsInRoot()
        val other = composeRule.onNodeWithTag(START_PICKER_OTHER).getBoundsInRoot()
        val row = composeRule.onNodeWithTag(startPickerRowTag(1)).getBoundsInRoot()
        assertTrue(label.top >= cardBounds.top && label.bottom <= cardBounds.bottom)
        assertTrue(cardBounds.bottom < other.top)
        assertTrue(other.bottom < row.top)
        composeRule.onNodeWithText(testString(R.string.quick_start_today_section)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.quick_start_other_section)).assertIsDisplayed()
        composeRule.onNodeWithText("Schedule").assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.template_row_meta, 1, 4)).assertIsDisplayed()
        composeRule.onAllNodesWithText("Plan 1").assertCountEquals(2)
        composeRule.onNodeWithTag("workout-quick-today").performClick()
        assertEquals("today", started)
        val button = composeRule.onNodeWithTag("workout-quick-today").getBoundsInRoot()
        assertTrue(button.bottom - button.top >= 48.dp)
        assertTrue(button.right <= cardBounds.right)
        assertTrue(button.bottom <= cardBounds.bottom)
    }

    @Test
    fun severalScheduledWorkoutsKeepIndependentCardsAndOneHeading() {
        val started = mutableListOf<String>()
        val morning = occurrence("morning", templateId = 7, name = "Plan 1", schedule = "Morning")
        val evening = occurrence("evening", templateId = 7, name = "Plan 1", schedule = "Evening")
        render(
            templates = listOf(templateItem(7, "Plan 1", 1, 4), templateItem(8, "Later", 2, 6)),
            occurrences = listOf(morning, evening),
            onStartOccurrence = { started += it.key }
        )
        composeRule.onAllNodesWithTag(START_PICKER_TODAY_SECTION).assertCountEquals(1)
        composeRule.onAllNodesWithText(testString(R.string.quick_start_today_section)).assertCountEquals(1)
        val heading = composeRule.onNodeWithTag(START_PICKER_TODAY_SECTION).getBoundsInRoot()
        val first = composeRule.onNodeWithTag(startPickerPlannedCardTag("morning")).getBoundsInRoot()
        val second = composeRule.onNodeWithTag(startPickerPlannedCardTag("evening")).getBoundsInRoot()
        assertTrue(heading.bottom <= first.top)
        assertTrue(first.bottom < second.top)
        composeRule.onNodeWithText("Morning").assertIsDisplayed()
        composeRule.onNodeWithText("Evening").assertIsDisplayed()
        composeRule.onNodeWithTag(startPickerRowTag(7)).assertIsDisplayed()
        composeRule.onAllNodesWithText("Plan 1").assertCountEquals(3)
        composeRule.onNodeWithTag("workout-quick-evening").performClick()
        composeRule.onNodeWithTag("workout-quick-morning").performClick()
        assertEquals(listOf("evening"), started)
    }

    @Test
    fun noScheduledWorkoutOmitsThePlannedCardAndKeepsOrdinaryStarts() {
        render(templates = listOf(templateItem(4, "Push", 3, 8)))
        composeRule.onAllNodesWithTag(START_PICKER_TODAY_SECTION).assertCountEquals(0)
        composeRule.onAllNodesWithTag(START_PICKER_OTHER).assertCountEquals(0)
        composeRule.onNodeWithTag(startPickerRowTag(4)).assertIsDisplayed()
        composeRule.onNodeWithTag(START_PICKER_MANAGE).assertIsDisplayed()
    }

    @Test
    fun choosingAnOrdinaryTemplateDoesNotStartTheScheduledOccurrence() {
        var selected = 0
        var starts = 0
        render(
            templates = listOf(templateItem(1, "Plan 1", 1, 4)),
            occurrences = listOf(occurrence("today", 1, "Plan 1", "Schedule")),
            onSelect = { selected += 1 },
            onStartOccurrence = { starts += 1 }
        )
        composeRule.onNodeWithTag(startPickerRowTag(1)).performClick()
        assertEquals(1, selected)
        assertEquals(0, starts)
    }

    @Test
    @Config(qualifiers = "hu-rHU-w320dp-h1200dp")
    fun hungarianPlannedCopyFitsInsideTheCard() {
        render(
            templates = listOf(templateItem(1, "Hosszú edzésterv neve a keskeny lapon", 1, 4)),
            occurrences = listOf(occurrence("today", 1, "Hosszú edzésterv neve a keskeny lapon", "Reggeli erősítés")),
            fontScale = 1.3f
        )
        composeRule.onNodeWithText(testString(R.string.quick_start_today_section)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.quick_start_other_section)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.quick_start_open_plan)).assertIsDisplayed()
        val card = composeRule.onNodeWithTag(startPickerPlannedCardTag("today")).getBoundsInRoot()
        val button = composeRule.onNodeWithTag("workout-quick-today").getBoundsInRoot()
        val plan = composeRule.onNodeWithTag(START_PICKER_PLAN).getBoundsInRoot()
        assertTrue("card $card", card.right <= 328.dp)
        assertTrue("button $button", button.right <= card.right && button.bottom <= card.bottom)
        assertTrue("plan $plan", plan.left >= card.left && plan.bottom <= card.bottom)
        assertTrue(button.bottom - button.top >= 48.dp)
        assertTrue(plan.bottom - plan.top >= 48.dp)
    }

    @Test
    @Config(qualifiers = "w360dp-h480dp")
    fun manyPlansRemainScrollableBelowTheScheduledCard() {
        render(
            templates = (1..8).map { templateItem(it.toLong(), "Plan $it", 1, it) },
            occurrences = listOf(occurrence("today", 1, "Plan 1", "Schedule"))
        )
        composeRule.onNodeWithTag(START_PICKER_MANAGE).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(startPickerRowTag(8)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(startPickerPlannedCardTag("today")).performScrollTo().assertIsDisplayed()
    }

    private fun render(
        templates: List<TemplateListItem>,
        fontScale: Float = 1f,
        width: Dp = 360.dp,
        darkTheme: Boolean = false,
        onManage: () -> Unit = {},
        onCreate: () -> Unit = {},
        onSelect: (TemplateListItem) -> Unit = {},
        todayPlanned: List<ScheduledWorkout> = emptyList(),
        todayInProgress: List<ScheduledWorkout> = emptyList(),
        occurrences: List<QuickStartOccurrence> = emptyList(),
        resumeAvailable: Boolean = false,
        onResume: () -> Unit = {},
        onStartOccurrence: (QuickStartOccurrence) -> Unit = {},
        onOpenPlan: () -> Unit = {}
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = density.density, fontScale = fontScale)
            ) {
                WeightTrackerThemeForPreview(
                    seeds = if (darkTheme) ThemeSeeds.DefaultDark else ThemeSeeds.DefaultLight,
                    darkTheme = darkTheme
                ) {
                    Box(modifier = Modifier.width(width).fillMaxSize()) {
                        WorkoutStartPickerSheet(
                            templates = templates,
                            starting = false,
                            onDismiss = {},
                            onSelectTemplate = onSelect,
                            onManageTemplates = onManage,
                            onCreateTemplate = onCreate,
                            todayPlanned = todayPlanned,
                            todayInProgress = todayInProgress,
                            occurrences = occurrences,
                            resumeAvailable = resumeAvailable,
                            onResume = onResume,
                            onStartOccurrence = onStartOccurrence,
                            onOpenPlan = onOpenPlan
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun occurrence(
        key: String,
        templateId: Long,
        name: String,
        schedule: String
    ): QuickStartOccurrence {
        return QuickStartOccurrence(
            key = key,
            templateId = templateId,
            templateName = name,
            scheduleName = schedule,
            manual = false,
            materializedId = null,
            activationId = 5,
            slotId = 11,
            nominalDate = java.time.LocalDate.of(2026, 12, 12),
            sessionId = null,
            inProgress = false
        )
    }

    private fun templateItem(
        id: Long,
        name: String,
        exercises: Int,
        sets: Int
    ): TemplateListItem {
        return TemplateListItem(
            template = WorkoutTemplate(
                id = id,
                name = name,
                normalizedName = name.lowercase(),
                notes = null,
                archived = false,
                createdAt = 1L,
                updatedAt = 1L
            ),
            exerciseCount = exercises,
            setCount = sets,
            primaryMuscles = emptyList(),
            muscleSummary = TemplateMuscleSummary(emptyList(), emptyList())
        )
    }

    private fun scheduled(
        id: Long,
        name: String,
        inProgress: Boolean = false
    ): ScheduledWorkout {
        return ScheduledWorkout(
            id = id,
            scheduledDate = java.time.LocalDate.of(2026, 9, 15),
            templateId = id,
            templateName = name,
            exerciseCount = 2,
            plannedSetCount = 6,
            templateArchived = false,
            sessionId = if (inProgress) id + 100 else null,
            sessionStatus = if (inProgress) SessionStatus.IN_PROGRESS else null,
            createdAt = id
        )
    }
}
