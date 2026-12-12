package app.mymusclemap.ui.dashboard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.mymusclemap.R
import app.mymusclemap.testString
import app.mymusclemap.ui.founder.FOUNDER_MILESTONE_CONTINUE
import app.mymusclemap.ui.membership.MembershipBadge
import app.mymusclemap.ui.membership.MembershipDetail
import app.mymusclemap.ui.membership.MembershipPresentation
import app.mymusclemap.ui.membership.MembershipProgramLabel
import app.mymusclemap.ui.membership.MembershipTone
import app.mymusclemap.ui.navigation.BOTTOM_WORKOUT_ACTION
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
class OverviewMembershipUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun freeShowsNoMembershipBadge() {
        show(MembershipPresentation.None)
        composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_BADGE).assertDoesNotExist()
        composeRule.onNodeWithTag(OVERVIEW_SETTINGS).assertIsDisplayed()
        composeRule.onNodeWithTag(BOTTOM_WORKOUT_ACTION).assertDoesNotExist()
    }

    @Test
    fun programPillSitsInTheHeaderAndOpensTheProgram() {
        var opened = 0
        show(
            MembershipPresentation(
                badge = MembershipBadge.Program,
                label = MembershipProgramLabel.TesterPro,
                tone = MembershipTone.Active
            ),
            darkTheme = true,
            onOpenFounderProgram = { opened += 1 }
        )
        val header = composeRule.onNodeWithTag("dashboard_weekly_header").getBoundsInRoot()
        val badge = composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_BADGE).getBoundsInRoot()
        val overflow = composeRule.onNodeWithTag(OVERVIEW_SETTINGS).getBoundsInRoot()
        composeRule.onAllNodesWithTag(OVERVIEW_MEMBERSHIP_BADGE).assertCountEquals(1)
        composeRule.onNodeWithText(testString(R.string.membership_tester_pro)).assertIsDisplayed()
        composeRule.onAllNodesWithText(testString(R.string.membership_badge_pro)).assertCountEquals(0)
        composeRule.onNodeWithTag(BOTTOM_WORKOUT_ACTION).assertDoesNotExist()
        assertTrue(badge.top >= header.top - 1.dp)
        assertTrue(badge.bottom <= header.bottom + 1.dp)
        assertTrue(badge.right <= overflow.left + 1.dp)
        composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_BADGE).performClick()
        assertEquals(1, opened)
        composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_INFO).assertDoesNotExist()
    }

    @Test
    fun testerLabelStaysWhenEffectiveProIsShownBesideIt() {
        show(
            MembershipPresentation(
                badge = MembershipBadge.Program,
                label = MembershipProgramLabel.Tester,
                tone = MembershipTone.Active,
                companionPro = true
            )
        )
        composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_BADGE).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.membership_tester)).assertIsDisplayed()
        composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_PRO).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.membership_badge_pro)).assertIsDisplayed()
        composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_PRO).performClick()
        composeRule.onNodeWithText(testString(R.string.membership_generic_pro_body)).assertIsDisplayed()
    }

    @Test
    fun everyProgramLabelNavigatesAndDoesNotExplainGenericPro() {
        val labels = listOf(
            MembershipProgramLabel.JoinFounder to R.string.membership_join_founder,
            MembershipProgramLabel.Tester to R.string.membership_tester,
            MembershipProgramLabel.Pending to R.string.membership_pending,
            MembershipProgramLabel.Founder to R.string.membership_badge_founder,
            MembershipProgramLabel.ProgramEnded to R.string.membership_program_ended
        )
        var label by mutableStateOf(labels.first().first)
        var opened = 0
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                DashboardScreen(
                    state = DashboardUiState(),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDaySelected = {},
                    onDismissDaySheet = {},
                    onRecordSelectedDay = {},
                    onRequestDayDelete = {},
                    onDismissDayDelete = {},
                    onConfirmDayDelete = {},
                    onEditorDateChange = {},
                    onEditorWeightChange = {},
                    onSave = {},
                    onDismissEditor = {},
                    onDeleteRequest = {},
                    onDeleteDismiss = {},
                    onDeleteConfirm = {},
                    onMessageConsumed = {},
                    onOpenSettings = {},
                    onOpenWorkout = {},
                    onOpenWeightDetails = {},
                    membership = MembershipPresentation(
                        badge = MembershipBadge.Program,
                        label = label,
                        tone = if (label == MembershipProgramLabel.ProgramEnded) {
                            MembershipTone.Terminal
                        } else {
                            MembershipTone.Active
                        }
                    ),
                    onOpenFounderProgram = { opened += 1 }
                )
            }
        }
        labels.forEach { (next, text) ->
            label = next
            opened = 0
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag(OVERVIEW_MEMBERSHIP_BADGE).assertCountEquals(1)
            composeRule.onNodeWithText(testString(text)).performClick()
            assertEquals(1, opened)
            composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_INFO).assertDoesNotExist()
        }
    }

    @Test
    fun genericProExplainsActiveAccess() {
        show(
            MembershipPresentation(
                badge = MembershipBadge.Pro,
                tone = MembershipTone.Pro,
                detail = MembershipDetail.Pro
            )
        )
        composeRule.onNodeWithTag(OVERVIEW_MEMBERSHIP_BADGE).performClick()
        composeRule.onNodeWithText(testString(R.string.membership_generic_pro_body)).assertIsDisplayed()
    }

    @Test
    fun continueAcknowledgesAndRecompositionDoesNotReopen() {
        var showMilestone by mutableStateOf(true)
        var onOverview by mutableStateOf(true)
        var acknowledgements = 0
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                if (onOverview) {
                    DashboardScreen(
                        state = DashboardUiState(),
                        onPreviousMonth = {},
                        onNextMonth = {},
                        onDaySelected = {},
                        onDismissDaySheet = {},
                        onRecordSelectedDay = {},
                        onRequestDayDelete = {},
                        onDismissDayDelete = {},
                        onConfirmDayDelete = {},
                        onEditorDateChange = {},
                        onEditorWeightChange = {},
                        onSave = {},
                        onDismissEditor = {},
                        onDeleteRequest = {},
                        onDeleteDismiss = {},
                        onDeleteConfirm = {},
                        onMessageConsumed = {},
                        onOpenSettings = {},
                        onOpenWorkout = {},
                        onOpenWeightDetails = {},
                        showTemporaryProMilestone = showMilestone,
                        onAcknowledgeTemporaryPro = {
                            acknowledgements += 1
                            showMilestone = false
                        }
                    )
                }
            }
        }
        composeRule.onNodeWithText(testString(R.string.founder_milestone_pro_title)).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_MILESTONE_CONTINUE).performClick()
        composeRule.waitForIdle()
        assertEquals(1, acknowledgements)
        composeRule.onNodeWithText(testString(R.string.founder_milestone_pro_title)).assertDoesNotExist()
        onOverview = false
        composeRule.waitForIdle()
        onOverview = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_pro_title)).assertDoesNotExist()
    }

    private fun show(
        membership: MembershipPresentation,
        darkTheme: Boolean = false,
        onOpenFounderProgram: () -> Unit = {}
    ) {
        composeRule.setContent {
            WeightTrackerThemeForPreview(
                seeds = if (darkTheme) ThemeSeeds.DefaultDark else ThemeSeeds.DefaultLight,
                darkTheme = darkTheme
            ) {
                DashboardScreen(
                    state = DashboardUiState(),
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onDaySelected = {},
                    onDismissDaySheet = {},
                    onRecordSelectedDay = {},
                    onRequestDayDelete = {},
                    onDismissDayDelete = {},
                    onConfirmDayDelete = {},
                    onEditorDateChange = {},
                    onEditorWeightChange = {},
                    onSave = {},
                    onDismissEditor = {},
                    onDeleteRequest = {},
                    onDeleteDismiss = {},
                    onDeleteConfirm = {},
                    onMessageConsumed = {},
                    onOpenSettings = {},
                    onOpenWorkout = {},
                    onOpenWeightDetails = {},
                    membership = membership,
                    onOpenFounderProgram = onOpenFounderProgram
                )
            }
        }
    }
}
