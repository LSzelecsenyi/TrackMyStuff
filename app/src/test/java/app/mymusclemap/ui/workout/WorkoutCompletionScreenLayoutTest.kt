package app.mymusclemap.ui.workout

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mymusclemap.R
import app.mymusclemap.domain.achievements.AchievementId
import app.mymusclemap.domain.achievements.CelebrationAcknowledgement
import app.mymusclemap.domain.achievements.HighlightMeasure
import app.mymusclemap.domain.achievements.PendingCelebration
import app.mymusclemap.domain.achievements.PerformanceHighlight
import app.mymusclemap.domain.achievements.PerformanceRecordKind
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import app.mymusclemap.domain.exercise.WeightInterpretation
import app.mymusclemap.domain.workout.PlanProgressionProposal
import app.mymusclemap.domain.workout.PlanSetProgression
import app.mymusclemap.domain.workout.PlannedLoadKind
import app.mymusclemap.domain.workout.SessionSet
import app.mymusclemap.domain.workout.SessionSetStatus
import app.mymusclemap.domain.theme.ThemeSeeds
import app.mymusclemap.domain.workout.WorkoutSummary
import app.mymusclemap.domain.workout.WorkoutSummaryExercise
import app.mymusclemap.testString
import app.mymusclemap.ui.achievements.CELEBRATION_DIALOG
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class WorkoutCompletionScreenLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun successfulSummaryAndActionsAreReadableAtFontScale13() {
        var left = 0
        render(
            ready(exercises = 4, sets = 14, durationMillis = 3_020_000L, name = "Push"),
            width = 360.dp,
            fontScale = 1.3f,
            onLeave = { _ -> left += 1 }
        )
        composeRule.onNodeWithText(testString(R.string.workout_complete_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Push").assertIsDisplayed()
        composeRule.onNodeWithText("50:20").assertIsDisplayed()
        composeRule.onNodeWithText("4").assertIsDisplayed()
        composeRule.onNodeWithText("14").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(testString(R.string.workout_complete_mark_a11y)).assertIsDisplayed()
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_BACK).assertCountEquals(1)
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_HEATMAP).assertCountEquals(0)
        composeRule.onAllNodesWithText(testString(R.string.workout_complete_see_trained)).assertCountEquals(0)
        val title = composeRule.onNodeWithTag(WORKOUT_COMPLETE_TITLE).getBoundsInRoot()
        val stats = composeRule.onNodeWithTag(WORKOUT_COMPLETE_SUMMARY).getBoundsInRoot()
        val action = composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).getBoundsInRoot()
        val mark = composeRule.onNodeWithTag(WORKOUT_COMPLETE_MARK).getBoundsInRoot()
        assertTrue("title=$title stats=$stats", title.bottom <= stats.top + 1.dp)
        assertTrue("stats=$stats action=$action", stats.bottom <= action.top + 1.dp)
        assertTrue("mark=$mark title=$title", mark.bottom <= title.top + 1.dp)
        assertTrue(action.right - action.left >= 48.dp)
        assertTrue(action.bottom - action.top >= 48.dp)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(1, left)
    }

    @Test
    fun reducedMotionShowsStableEndStateAndKeepsNavigation() {
        var left = 0
        render(
            ready(1, 1, 80_000L),
            width = 360.dp,
            fontScale = 1f,
            onLeave = { _ -> left += 1 }
        )
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_MARK).assertIsDisplayed()
        composeRule.onNodeWithText("1:20").assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(1, left)
    }

    @Test
    fun completionHasOneExitAndDoesNotLeaveUntilTheUserAsks() {
        var left = 0
        render(
            ready(2, 8, 600_000L),
            width = 360.dp,
            fontScale = 1f,
            onLeave = { _ -> left += 1 }
        )
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_BACK).assertCountEquals(1)
        composeRule.onAllNodesWithText(testString(R.string.workout_complete_see_trained)).assertCountEquals(0)
        assertEquals(0, left)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(1, left)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(1, left)
    }

    @Test
    fun workoutCelebrationsStayUntilTheUserLeaves() {
        var left = 0
        render(
            ready(1, 3, 60_000L, name = "First workout"),
            width = 360.dp,
            fontScale = 1f,
            onLeave = { _ -> left += 1 },
            celebrations = listOf(firstStep(), thirtyWorkouts())
        )
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_CELEBRATIONS).assertIsDisplayed()
        composeRule.onNodeWithText(kicker(R.string.workout_complete_achievement_many)).assertIsDisplayed()
        composeRule.onAllNodesWithTag(CELEBRATION_DIALOG).assertCountEquals(0)
        composeRule.onNodeWithText(testString(R.string.achievement_first_step_name)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.achievement_first_step_requirement)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.achievements_workouts_name, 30)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.achievements_workouts_requirement, 30)).assertIsDisplayed()
        composeRule.onNodeWithTag("workout-complete-badge-${AchievementId.FIRST_WORKOUT.name}").assertIsDisplayed()
        composeRule.onNodeWithTag("workout-complete-badge-${AchievementId.WORKOUTS_30.name}").assertIsDisplayed()
        assertEquals(0, left)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(1, left)
    }

    @Test
    fun performedSetsKeepMeasurementOrderAndOmitMeaninglessVolume() {
        val summary = WorkoutSummary(
            workoutName = "Mixed",
            durationMillis = 90_000L,
            exercises = listOf(
                WorkoutSummaryExercise(
                    name = "Ring Dips",
                    completedSets = listOf(performed(id = 2, position = 1, reps = 12, kind = PlannedLoadKind.BODYWEIGHT_ONLY)),
                    interpretation = WeightInterpretation.NOT_APPLICABLE
                ),
                WorkoutSummaryExercise(
                    name = "Plank",
                    completedSets = listOf(
                        performed(id = 4, position = 0, reps = null, kind = PlannedLoadKind.NONE, duration = 45)
                    ),
                    interpretation = WeightInterpretation.NOT_APPLICABLE
                )
            ),
            volumeKg = null,
            highlights = emptyList()
        )
        render(WorkoutSummaryUiState.Ready(summary), width = 360.dp, fontScale = 1f, onLeave = { _ -> })
        composeRule.onAllNodesWithText(testString(R.string.workout_summary_exercises_section)).assertCountEquals(0)
        composeRule.onAllNodesWithText("Ring Dips").assertCountEquals(0)
        composeRule.onAllNodesWithText("Plank").assertCountEquals(0)
        composeRule.onNodeWithTag("workout-complete-exercise-count").assertIsDisplayed()
        composeRule.onNodeWithTag("workout-complete-set-count").assertIsDisplayed()
        composeRule.onAllNodesWithTag("workout-complete-volume").assertCountEquals(0)
        composeRule.onAllNodesWithText(testString(R.string.workout_summary_highlights)).assertCountEquals(0)
    }

    @Test
    fun highlightsShowPreviousAndNewValues() {
        val summary = WorkoutSummary(
            workoutName = "Strength",
            durationMillis = 60_000L,
            exercises = listOf(
                WorkoutSummaryExercise(
                    name = "Weighted Dips",
                    completedSets = listOf(
                        performed(
                            id = 1,
                            position = 0,
                            reps = 5,
                            kind = PlannedLoadKind.ADDED_WEIGHT,
                            weight = 25.0
                        )
                    ),
                    interpretation = WeightInterpretation.TOTAL
                )
            ),
            volumeKg = 125.0,
            highlights = listOf(
                PerformanceHighlight(
                    kind = PerformanceRecordKind.WEIGHT,
                    exerciseName = "Weighted Dips",
                    previous = 20.0,
                    current = 25.0,
                    measure = HighlightMeasure.ADDED_KG
                )
            )
        )
        render(WorkoutSummaryUiState.Ready(summary), width = 360.dp, fontScale = 1f, onLeave = { _ -> })
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_HIGHLIGHTS).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.workout_summary_weight_pr)).assertIsDisplayed()
        composeRule.onAllNodesWithText("Weighted Dips").assertCountEquals(1)
        composeRule.onNodeWithText(
            testString(
                R.string.workout_summary_record_change,
                testString(R.string.set_copy_added_weight, "20"),
                testString(R.string.set_copy_added_weight, "25")
            )
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText(
            testString(R.string.workout_summary_previous, testString(R.string.set_copy_added_weight, "20"))
        ).assertCountEquals(0)
        composeRule.onNodeWithText(testString(R.string.set_copy_weight, "125")).assertIsDisplayed()
    }

    @Test
    fun loadingDoesNotInventValuesOrLeave() {
        var left = 0
        render(WorkoutSummaryUiState.Loading, width = 360.dp, fontScale = 1f, onLeave = { _ -> left += 1 })
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_LOADING).assertIsDisplayed()
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_SUMMARY).assertCountEquals(0)
        assertEquals(0, left)
    }

    @Test
    fun aMissingSessionDoesNotInventValuesOrLeave() {
        var left = 0
        render(WorkoutSummaryUiState.Unavailable, width = 360.dp, fontScale = 1f, onLeave = { _ -> left += 1 })
        composeRule.onNodeWithText(testString(R.string.workout_summary_unavailable)).assertIsDisplayed()
        composeRule.onAllNodesWithTag("workout-complete-exercise-count").assertCountEquals(0)
        assertEquals(0, left)
    }

    @Test
    fun backFromTheFinishDialogDoesNotLeave() {
        var left = 0
        var pressedEarly = false
        val dispatcher = AtomicReference<OnBackPressedDispatcher?>(null)
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                val owner = LocalOnBackPressedDispatcherOwner.current
                SideEffect { dispatcher.set(owner?.onBackPressedDispatcher) }
                WorkoutCompletionScreen(
                    state = ready(1, 3, 60_000L),
                    onLeave = { _ -> left += 1 },
                    playAnimation = false,
                    celebrations = listOf(thirtyWorkouts())
                )
                SideEffect {
                    if (!pressedEarly) {
                        pressedEarly = true
                        owner?.onBackPressedDispatcher?.onBackPressed()
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, left)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_SCREEN).assertIsDisplayed()
        composeRule.runOnIdle { dispatcher.get()!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, left)
        composeRule.runOnIdle { dispatcher.get()!!.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, left)
    }

    @Test
    fun progressionSectionStartsUncheckedAndDoesNotApplyUntilApproved() {
        var applied: Boolean? = null
        render(
            progressionReady(listOf(oneChange())),
            width = 360.dp,
            fontScale = 1f,
            onLeave = { applied = it }
        )
        composeRule.onAllNodesWithText(testString(R.string.plan_progress_title)).assertCountEquals(0)
        composeRule.onAllNodesWithText(testString(R.string.plan_progress_subtitle)).assertCountEquals(0)
        composeRule.onNodeWithText(testString(R.string.plan_progress_card_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.plan_progress_improved_count_one)).assertIsDisplayed()
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertCountEquals(0)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performClick()
        composeRule.onNodeWithText(testString(R.string.plan_progress_apply_label)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.plan_progress_apply_support)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.plan_progress_update_detail)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(planLine(1, "10", "15")).assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOff()
        composeRule.onAllNodesWithText(testString(R.string.workout_summary_exercises_section)).assertCountEquals(0)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(false, applied)
    }

    @Test
    fun approvedLeaveRequestsThePlanUpdateAndANewWorkoutStartsUnchecked() {
        var applied: Boolean? = null
        render(
            progressionReady(listOf(oneChange())),
            width = 360.dp,
            fontScale = 1f,
            onLeave = { applied = it }
        )
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performClick()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).performScrollTo().performClick()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOn()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(true, applied)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(true, applied)
    }

    @Test
    fun aNewCompletionStartsWithThePlanUpdateUnchecked() {
        var applied: Boolean? = null
        render(
            progressionReady(listOf(oneChange())),
            width = 360.dp,
            fontScale = 1f,
            onLeave = { applied = it },
            approvalEpoch = 1
        )
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performClick()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOff()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(false, applied)
    }

    @Test
    fun collapsedPreviewCanShowEveryProposedChange() {
        val updates = List(4) { index ->
            oneChange().copy(
                sourceTemplateSetId = index + 1L,
                setNumber = index + 1,
                beforeReps = 8,
                afterReps = 9 + index
            )
        }
        render(
            progressionReady(updates),
            width = 360.dp,
            fontScale = 1f,
            onLeave = { _ -> }
        )
        composeRule.onNodeWithText(testString(R.string.plan_progress_improved_count_many, 4)).performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(planLine(4, "8", "12")).assertCountEquals(0)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performScrollTo().performClick()
        composeRule.onNodeWithText(planLine(4, "8", "12")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOff()
    }

    @Test
    fun oneAchievementUsesTheLargeBadgeAndSingularLabel() {
        render(
            ready(1, 3, 60_000L, name = "First workout"),
            width = 360.dp,
            fontScale = 1f,
            onLeave = {},
            celebrations = listOf(firstStep())
        )
        composeRule.onNodeWithText(kicker(R.string.workout_complete_achievement_one)).assertIsDisplayed()
        composeRule.onAllNodesWithText(kicker(R.string.workout_complete_achievement_many)).assertCountEquals(0)
        val badge = composeRule.onNodeWithTag("workout-complete-badge-${AchievementId.FIRST_WORKOUT.name}")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val width = badge.right - badge.left
        val height = badge.bottom - badge.top
        assertTrue("badge=$badge", width in 112.dp..128.dp && height in 112.dp..128.dp)
        val title = composeRule.onNodeWithTag(WORKOUT_COMPLETE_TITLE).getBoundsInRoot()
        val celebrations = composeRule.onNodeWithTag(WORKOUT_COMPLETE_CELEBRATIONS).getBoundsInRoot()
        val stats = composeRule.onNodeWithTag(WORKOUT_COMPLETE_SUMMARY).getBoundsInRoot()
        assertTrue(title.bottom <= celebrations.top + 1.dp)
        assertTrue(celebrations.bottom <= stats.top + 1.dp)
    }

    @Test
    fun sectionsFollowCelebrationThenStatsThenHighlightsThenPlan() {
        val summary = WorkoutSummary(
            workoutName = "Push",
            durationMillis = 60_000L,
            exercises = emptyList(),
            volumeKg = 100.0,
            highlights = listOf(
                PerformanceHighlight(
                    kind = PerformanceRecordKind.REPS,
                    exerciseName = "Decline Pushup",
                    previous = 32.0,
                    current = 33.0,
                    measure = HighlightMeasure.REPS
                )
            )
        )
        render(
            WorkoutSummaryUiState.Ready(summary, PlanProgressionProposal(listOf(oneChange()))),
            width = 360.dp,
            fontScale = 1f,
            onLeave = {},
            celebrations = listOf(firstStep())
        )
        val title = composeRule.onNodeWithTag(WORKOUT_COMPLETE_TITLE).getUnclippedBoundsInRoot()
        val celebrations = composeRule.onNodeWithTag(WORKOUT_COMPLETE_CELEBRATIONS).getUnclippedBoundsInRoot()
        val stats = composeRule.onNodeWithTag(WORKOUT_COMPLETE_SUMMARY).getUnclippedBoundsInRoot()
        val highlights = composeRule.onNodeWithTag(WORKOUT_COMPLETE_HIGHLIGHTS).getUnclippedBoundsInRoot()
        val plan = composeRule.onNodeWithTag(WORKOUT_COMPLETE_PROGRESS).getUnclippedBoundsInRoot()
        assertTrue("title=$title celebrations=$celebrations", title.bottom <= celebrations.top + 1.dp)
        assertTrue("celebrations=$celebrations stats=$stats", celebrations.bottom <= stats.top + 1.dp)
        assertTrue("stats=$stats highlights=$highlights", stats.bottom <= highlights.top + 1.dp)
        assertTrue("highlights=$highlights plan=$plan", highlights.bottom <= plan.top + 1.dp)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PROGRESS).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).assertIsDisplayed()
    }

    @Test
    fun multipleRecordsShareOneHighlightsCard() {
        val summary = WorkoutSummary(
            workoutName = "Strength",
            durationMillis = 60_000L,
            exercises = emptyList(),
            volumeKg = 200.0,
            highlights = listOf(
                PerformanceHighlight(
                    kind = PerformanceRecordKind.REPS,
                    exerciseName = "Decline Pushup",
                    previous = 32.0,
                    current = 33.0,
                    measure = HighlightMeasure.REPS
                ),
                PerformanceHighlight(
                    kind = PerformanceRecordKind.VOLUME,
                    exerciseName = null,
                    previous = 150.0,
                    current = 200.0,
                    measure = HighlightMeasure.VOLUME_KG
                )
            )
        )
        render(WorkoutSummaryUiState.Ready(summary), width = 360.dp, fontScale = 1f, onLeave = {})
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_HIGHLIGHTS).assertCountEquals(1)
        composeRule.onNodeWithText("Decline Pushup").assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.workout_summary_rep_record)).assertIsDisplayed()
        composeRule.onNodeWithText(
            testString(
                R.string.workout_summary_record_change,
                testString(R.string.set_copy_reps, "32"),
                testString(R.string.set_copy_reps, "33")
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.workout_summary_volume_record)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            testString(
                R.string.workout_summary_record_change,
                testString(R.string.set_copy_weight, "150"),
                testString(R.string.set_copy_weight, "200")
            )
        ).assertIsDisplayed()
    }

    @Test
    fun expandingThePlanDoesNotSelectItAndCollapsingKeepsTheSelection() {
        var applied: Boolean? = null
        render(
            progressionReady(listOf(oneChange())),
            width = 360.dp,
            fontScale = 1f,
            onLeave = { applied = it }
        )
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performClick()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOff()
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_PLAN_SELECTED).assertCountEquals(0)
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).performClick()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOn()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performClick()
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertCountEquals(0)
        composeRule.onNodeWithText(testString(R.string.plan_progress_selected)).assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performClick()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOn()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).performClick()
        assertEquals(true, applied)
    }

    @Test
    fun planSelectionAndExpansionSurviveRecreation() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            WeightTrackerThemeForPreview {
                WorkoutCompletionScreen(
                    state = progressionReady(listOf(oneChange())),
                    onLeave = {},
                    playAnimation = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performClick()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).performClick()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOn()
        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertIsOn()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_PLAN_TOGGLE).performClick()
        composeRule.onNodeWithText(testString(R.string.plan_progress_selected)).assertIsDisplayed()
        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(testString(R.string.plan_progress_selected)).assertIsDisplayed()
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_PLAN_CHECKBOX).assertCountEquals(0)
    }

    @Test
    fun freestyleWorkoutHidesEmptyConditionalSections() {
        render(
            ready(2, 6, 90_000L, name = "Freestyle"),
            width = 360.dp,
            fontScale = 1f,
            onLeave = {}
        )
        composeRule.onNodeWithText("Freestyle").assertIsDisplayed()
        composeRule.onNodeWithTag("workout-complete-duration").assertIsDisplayed()
        composeRule.onAllNodesWithTag("workout-complete-volume").assertCountEquals(0)
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_CELEBRATIONS).assertCountEquals(0)
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_HIGHLIGHTS).assertCountEquals(0)
        composeRule.onAllNodesWithTag(WORKOUT_COMPLETE_PROGRESS).assertCountEquals(0)
        composeRule.onAllNodesWithText(testString(R.string.plan_progress_card_title)).assertCountEquals(0)
        composeRule.onAllNodesWithText(testString(R.string.plan_progress_title)).assertCountEquals(0)
        composeRule.onAllNodesWithText(testString(R.string.workout_summary_highlights)).assertCountEquals(0)
    }

    @Test
    fun longNamesAndLargeValuesRemainReadable() {
        val name = "Push + Delts with a very long workout name that wraps"
        val summary = WorkoutSummary(
            workoutName = name,
            durationMillis = 20_622_000L,
            exercises = List(5) { index ->
                WorkoutSummaryExercise(
                    name = "Exercise",
                    completedSets = List(3) { position ->
                        performed(
                            id = index * 10L + position,
                            position = position,
                            reps = null,
                            kind = PlannedLoadKind.NONE
                        )
                    },
                    interpretation = WeightInterpretation.NOT_APPLICABLE
                )
            },
            volumeKg = 5122.5,
            highlights = listOf(
                PerformanceHighlight(
                    kind = PerformanceRecordKind.REPS,
                    exerciseName = "Decline push-up with a deliberately long exercise name",
                    previous = 32.0,
                    current = 33.0,
                    measure = HighlightMeasure.REPS
                )
            )
        )
        render(WorkoutSummaryUiState.Ready(summary), width = 360.dp, fontScale = 1.3f, onLeave = {})
        composeRule.onNodeWithText(name).assertIsDisplayed()
        composeRule.onNodeWithText("5:43:42").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.set_copy_weight, "5122.5")).assertIsDisplayed()
        composeRule.onNodeWithText("Decline push-up with a deliberately long exercise name")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).assertIsDisplayed()
    }

    @Test
    fun largeFontScaleKeepsTheActionFixedWhileStatsScroll() {
        render(
            ready(4, 14, 3_020_000L, name = "Push"),
            width = 360.dp,
            fontScale = 2f,
            onLeave = {}
        )
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).assertIsDisplayed()
        composeRule.onNodeWithTag("workout-complete-duration").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("50:20").assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp")
    fun smallScreenKeepsTheActionVisibleWhileContentScrolls() {
        render(
            ready(4, 14, 3_020_000L, name = "Push"),
            width = 320.dp,
            fontScale = 1f,
            onLeave = {},
            celebrations = listOf(firstStep())
        )
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_SUMMARY).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).assertIsDisplayed()
    }

    @Test
    fun darkThemeShowsTheSameCompletionContent() {
        render(
            progressionReady(listOf(oneChange())),
            width = 360.dp,
            fontScale = 1f,
            onLeave = {},
            celebrations = listOf(firstStep()),
            darkTheme = true
        )
        composeRule.onNodeWithText(testString(R.string.workout_complete_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Push").assertIsDisplayed()
        composeRule.onNodeWithText(kicker(R.string.workout_complete_achievement_one)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.plan_progress_card_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(WORKOUT_COMPLETE_BACK).assertIsDisplayed()
    }

    private fun kicker(resId: Int): String = testString(resId).uppercase(Locale.getDefault())

    private fun planLine(setNumber: Int, beforeReps: String, afterReps: String): String {
        return testString(
            R.string.plan_progress_set_line,
            setNumber,
            testString(R.string.set_copy_reps, beforeReps),
            testString(R.string.set_copy_reps, afterReps)
        )
    }

    private fun progressionReady(updates: List<PlanSetProgression>): WorkoutSummaryUiState.Ready {
        return WorkoutSummaryUiState.Ready(
            summary = WorkoutSummary(
                workoutName = "Push",
                durationMillis = 60_000L,
                exercises = emptyList(),
                volumeKg = 100.0,
                highlights = emptyList()
            ),
            progression = PlanProgressionProposal(updates)
        )
    }

    private fun oneChange(): PlanSetProgression {
        return PlanSetProgression(
            sourceTemplateExerciseId = 1,
            sourceTemplateSetId = 1,
            sessionSetId = 1,
            displayName = "Biceps Curl",
            planExercisePosition = 0,
            setNumber = 1,
            beforeReps = 10,
            afterReps = 15,
            beforeWeightKg = 15.0,
            afterWeightKg = 15.0,
            loadKind = PlannedLoadKind.EXTERNAL_WEIGHT,
            weightInterpretation = WeightInterpretation.TOTAL,
            repsChanged = true,
            weightChanged = false,
            newMinReps = 15,
            newMaxReps = 15,
            newWeightKg = 15.0
        )
    }

    private fun firstStep(): PendingCelebration.JourneyUnlocked {
        return PendingCelebration.JourneyUnlocked(
            achievementId = AchievementId.FIRST_WORKOUT,
            triggerClientWorkoutId = "cw-1",
            acknowledgement = CelebrationAcknowledgement(achievementId = AchievementId.FIRST_WORKOUT.name)
        )
    }

    private fun thirtyWorkouts(): PendingCelebration.WorkoutCountUnlocked {
        return PendingCelebration.WorkoutCountUnlocked(
            achievementId = AchievementId.WORKOUTS_30,
            threshold = 30,
            triggerClientWorkoutId = "cw-30",
            acknowledgement = CelebrationAcknowledgement(achievementId = AchievementId.WORKOUTS_30.name)
        )
    }

    private fun ready(
        exercises: Int,
        sets: Int,
        durationMillis: Long,
        name: String? = null
    ): WorkoutSummaryUiState.Ready {
        val counts = if (exercises == 0) {
            emptyList()
        } else {
            val base = sets / exercises
            val extra = sets % exercises
            List(exercises) { index -> base + if (index < extra) 1 else 0 }
        }
        return WorkoutSummaryUiState.Ready(
            WorkoutSummary(
                workoutName = name,
                durationMillis = durationMillis,
                exercises = counts.mapIndexed { index, count ->
                    WorkoutSummaryExercise(
                        name = "Exercise ${index + 1}",
                        completedSets = List(count) { position ->
                            performed(id = index * 100L + position, position = position, reps = null, kind = PlannedLoadKind.NONE)
                        },
                        interpretation = WeightInterpretation.NOT_APPLICABLE
                    )
                },
                volumeKg = null,
                highlights = emptyList()
            )
        )
    }

    private fun performed(
        id: Long,
        position: Int,
        reps: Int?,
        kind: PlannedLoadKind,
        weight: Double? = null,
        duration: Int? = null
    ): SessionSet {
        return SessionSet(
            id = id,
            sessionExerciseId = 1,
            position = position,
            plannedMinReps = reps,
            plannedMaxReps = reps,
            plannedLoadKind = kind,
            plannedWeightKg = weight,
            plannedDurationSeconds = duration,
            plannedDistanceMeters = null,
            actualReps = reps,
            actualLoadKind = kind,
            actualWeightKg = weight,
            actualDurationSeconds = duration,
            actualDistanceMeters = null,
            status = SessionSetStatus.COMPLETED,
            completedAt = 1L,
            addedDuringWorkout = false
        )
    }

    private fun render(
        state: WorkoutSummaryUiState,
        width: Dp,
        fontScale: Float,
        onLeave: (Boolean) -> Unit,
        playAnimation: Boolean = false,
        celebrations: List<PendingCelebration> = emptyList(),
        approvalEpoch: Int = 0,
        notice: PlanProgressionNotice? = null,
        darkTheme: Boolean = false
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
                    Box(
                        modifier = Modifier
                            .width(width)
                            .fillMaxSize()
                    ) {
                        WorkoutCompletionScreen(
                            state = state,
                            onLeave = onLeave,
                            playAnimation = playAnimation,
                            celebrations = celebrations,
                            notice = notice,
                            approvalEpoch = approvalEpoch
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }
}
