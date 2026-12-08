package app.mymusclemap.ui.founder

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.R
import app.mymusclemap.data.preferences.FounderMilestoneAcknowledgements
import app.mymusclemap.domain.entitlement.FounderProgramRules
import app.mymusclemap.domain.entitlement.FounderProgramStatus
import app.mymusclemap.domain.entitlement.FounderQualification
import app.mymusclemap.testString
import app.mymusclemap.ui.components.UiFormatters
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2000dp")
class FounderProgramScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val fastRules = FounderProgramRules(
        temporaryProWorkoutCount = 1,
        founderWorkoutCount = 2,
        requiredDistinctWorkoutDays = 1,
        qualificationWindowDays = 45,
        feedbackRequired = true,
        testerAnalyticsReportRequired = true
    )

    @Test
    fun welcomeUsesTheActiveRulesAndJoinsWithoutAPurchaseLabel() {
        var enrolled = false
        render(ui(FounderProgramRules.Production), onEnroll = { enrolled = true })
        composeRule.onNodeWithTag(FOUNDER_MARK).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(testString(R.string.founder_mark_content_description)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_welcome_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_welcome_lead)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_unlock_early_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_welcome_native)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_welcome_upload)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_welcome_review)).assertIsDisplayed()
        show(bullet(R.plurals.founder_challenge_workouts, FounderProgramRules.Production.founderWorkoutCount))
        show(bullet(R.plurals.founder_challenge_days, FounderProgramRules.Production.requiredDistinctWorkoutDays))
        show(bullet(R.plurals.founder_challenge_window, FounderProgramRules.Production.qualificationWindowDays))
        show(offer(FounderProgramRules.Production.temporaryProWorkoutCount))
        composeRule.onNodeWithText(bullet(R.plurals.founder_challenge_workouts, fastRules.founderWorkoutCount)).assertDoesNotExist()
        composeRule.onNodeWithText(offer(fastRules.temporaryProWorkoutCount)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_enroll)).performScrollTo().assertIsDisplayed().performClick()
        assertTrue(enrolled)
        composeRule.onNodeWithText(testString(R.string.founder_invitation_not_now)).assertDoesNotExist()
        composeRule.onNodeWithText("Approved").assertDoesNotExist()
    }

    @Test
    fun alreadyUsedShowsTheFinalExplanationAndLeavesEnrollmentUnavailable() {
        var continued = 0
        render(
            ui(fastRules).copy(joinNotice = FounderJoinNotice.AlreadyUsed),
            onBack = { continued += 1 }
        )
        composeRule.onNodeWithText(testString(R.string.founder_already_used_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_already_used_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_ENROLL).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_enroll)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_join_rejected)).assertDoesNotExist()
        composeRule.onNodeWithTag(FOUNDER_BADGE).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_already_used_action)).performClick()
        assertEquals(1, continued)
        composeRule.onNodeWithTag(FOUNDER_ENROLL).assertDoesNotExist()
    }

    @Test
    fun aNetworkFailureKeepsTheRetryableEnrollmentAction() {
        render(ui(fastRules).copy(joinNotice = FounderJoinNotice.Unavailable))
        composeRule.onNodeWithText(testString(R.string.founder_join_unavailable)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_ENROLL).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_already_used_title)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_join_rejected)).assertDoesNotExist()
    }

    @Test
    fun welcomeCanShowTheFastRulesWithoutHardcodingProductionCounts() {
        render(ui(fastRules))
        show(bullet(R.plurals.founder_challenge_workouts, fastRules.founderWorkoutCount))
        show(bullet(R.plurals.founder_challenge_days, fastRules.requiredDistinctWorkoutDays))
        show(offer(fastRules.temporaryProWorkoutCount))
        composeRule.onNodeWithText(bullet(R.plurals.founder_challenge_workouts, FounderProgramRules.Production.founderWorkoutCount)).assertDoesNotExist()
        composeRule.onNodeWithText(offer(FounderProgramRules.Production.temporaryProWorkoutCount)).assertDoesNotExist()
    }

    @Test
    fun activeFreeExplainsTheTemporaryProStep() {
        val deadline = LocalDate.of(2026, 11, 17)
        render(ui(fastRules, status = FounderProgramStatus.ActiveFree, deadline = deadline))
        composeRule.onNodeWithText(testString(R.string.founder_in_title)).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_GET_STARTED).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_enrolled_welcome_title)).assertDoesNotExist()
        composeRule.onNodeWithText(unlock(fastRules.temporaryProWorkoutCount)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_deadline, UiFormatters.longDate(deadline))).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_next_first_workout)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_why)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_save)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_report_submit)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_saved)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_report_submitted)).assertDoesNotExist()
    }

    @Test
    fun trainingCompleteRevealsFeedbackAndKeepsTheReportHidden() {
        render(
            ui(
                fastRules,
                status = FounderProgramStatus.ActivePro,
                workouts = 2,
                days = 1,
                acknowledgements = FounderMilestoneAcknowledgements(temporaryProUnlocked = true)
            )
        )
        composeRule.onNodeWithText(testString(R.string.founder_training_complete_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_why)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_FEEDBACK_FIELD).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_SUBMIT_REPORT).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_report_submit)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_save)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_share)).assertDoesNotExist()
    }

    @Test
    fun savedFeedbackStaysHiddenWhileTrainingIsIncomplete() {
        render(
            ui(
                fastRules,
                status = FounderProgramStatus.ActivePro,
                workouts = 1,
                days = 1,
                feedback = true,
                acknowledgements = FounderMilestoneAcknowledgements(temporaryProUnlocked = true)
            )
        )
        composeRule.onNodeWithText(nextWorkouts(1)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_saved)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_save)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_report_submit)).assertDoesNotExist()
    }

    @Test
    fun temporaryProMilestoneIsDismissedWithoutLeavingTheProgress() {
        var state by mutableStateOf(
            ui(fastRules, status = FounderProgramStatus.ActivePro, workouts = 1, days = 1)
        )
        render(state = { state }, onAcknowledge = {
            state = ui(
                fastRules,
                status = FounderProgramStatus.ActivePro,
                workouts = 1,
                days = 1,
                acknowledgements = FounderMilestoneAcknowledgements(temporaryProUnlocked = true)
            )
        })
        composeRule.onNodeWithTag(FOUNDER_MILESTONE).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_pro_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_pro_body)).assertIsDisplayed()
        composeRule.onNodeWithText(unlock(1)).assertDoesNotExist()
        composeRule.onNodeWithTag(FOUNDER_MILESTONE_CONTINUE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_pro_title)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_temporary_pro_active)).assertIsDisplayed()
        composeRule.onNodeWithText(nextWorkouts(1)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_check_temporary_pro_done)).assertIsDisplayed()
    }

    @Test
    fun activeProNamesTheRemainingTrainingDays() {
        render(
            ui(
                FounderProgramRules.Production,
                status = FounderProgramStatus.ActivePro,
                workouts = 10,
                days = 4,
                acknowledgements = FounderMilestoneAcknowledgements(temporaryProUnlocked = true)
            )
        )
        composeRule.onNodeWithText(nextDays(2)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_pro_title)).assertDoesNotExist()
    }

    @Test
    fun savedFeedbackIsCompleteAndTheReportIsTheNextStep() {
        render(
            ui(
                fastRules,
                status = FounderProgramStatus.ActivePro,
                workouts = 2,
                days = 1,
                feedback = true,
                acknowledgements = FounderMilestoneAcknowledgements(temporaryProUnlocked = true)
            )
        )
        composeRule.onNodeWithText(testString(R.string.founder_feedback_complete_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_next_report)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_report_submit)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_share)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_share_optional)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_report_share_again)).assertDoesNotExist()
    }

    @Test
    fun pendingReviewExplainsThatRequirementsAreFinished() {
        var state by mutableStateOf(
            ui(
                fastRules,
                status = FounderProgramStatus.PendingApproval,
                workouts = 2,
                days = 1,
                feedback = true,
                report = true,
                deadline = LocalDate.of(2026, 11, 17)
            )
        )
        render(state = { state }, onAcknowledge = {
            state = ui(
                fastRules,
                status = FounderProgramStatus.PendingApproval,
                workouts = 2,
                days = 1,
                feedback = true,
                report = true,
                deadline = LocalDate.of(2026, 11, 17),
                acknowledgements = FounderMilestoneAcknowledgements(qualificationComplete = true)
            )
        })
        composeRule.onNodeWithText(testString(R.string.founder_milestone_qualified_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_qualified_pro)).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_MILESTONE_CONTINUE).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_qualified_title)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_pending_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_pending_complete)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_pending_review)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_pending_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_REMAINING).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_save)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_report_submit)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_deadline, UiFormatters.longDate(LocalDate.of(2026, 11, 17)))).assertDoesNotExist()
        composeRule.onNodeWithText("Debug review").assertDoesNotExist()
        composeRule.onNodeWithText("Approve Founder").assertDoesNotExist()
        composeRule.onNodeWithText("Reject").assertDoesNotExist()
    }

    @Test
    fun approvedScreenPresentsPermanentRecognitionWithoutALifetimePromise() {
        var state by mutableStateOf(
            ui(
                fastRules,
                status = FounderProgramStatus.Approved,
                workouts = 2,
                days = 1,
                feedback = true,
                report = true
            )
        )
        render(state = { state }, onAcknowledge = {
            state = ui(
                fastRules,
                status = FounderProgramStatus.Approved,
                workouts = 2,
                days = 1,
                feedback = true,
                report = true,
                acknowledgements = FounderMilestoneAcknowledgements(founderApproved = true)
            )
        })
        composeRule.onNodeWithText(testString(R.string.founder_approval_title)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_member_title)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_member_pro)).assertDoesNotExist()
        composeRule.onNodeWithTag(FOUNDER_MILESTONE_CONTINUE).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_member_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_member_pro)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_member_pro_unconfirmed)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_member_lifetime)).assertDoesNotExist()
        composeRule.onNodeWithTag(FOUNDER_MEMBER_ART).assertIsDisplayed()
        composeRule.onAllNodesWithText(testString(R.string.founder_badge)).assertCountEquals(1)
        composeRule.onNodeWithText("Approved").assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_feedback_save)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_report_submit)).assertDoesNotExist()
        composeRule.onNodeWithText("Approve Founder").assertDoesNotExist()
        composeRule.onNodeWithText("Debug review").assertDoesNotExist()
        composeRule.onNodeWithText("Reject").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(testString(R.string.founder_mark_content_description)).assertDoesNotExist()
    }

    @Test
    fun expiredExplainsThatTheWindowEnded() {
        render(ui(FounderProgramRules.Production, status = FounderProgramStatus.Expired, workouts = 1, days = 1))
        composeRule.onNodeWithText(testString(R.string.founder_expired_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_expired_body)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_expired_open)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_enroll)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_progress_title)).assertDoesNotExist()
        composeRule.onNodeWithTag(FOUNDER_REMAINING).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_pro_title)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_pending_review)).assertDoesNotExist()
    }

    @Test
    fun rejectedExplainsTheDecisionAndShowsAReviewNote() {
        val reason = "The report was incomplete"
        render(
            ui(
                fastRules,
                status = FounderProgramStatus.Rejected,
                workouts = 2,
                days = 1,
                feedback = true,
                report = true,
                rejectionReason = reason
            )
        )
        composeRule.onNodeWithText(testString(R.string.founder_rejected_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_rejected_body)).assertIsDisplayed()
        composeRule.onNodeWithText(reason).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_enroll)).assertDoesNotExist()
        composeRule.onNodeWithTag(FOUNDER_REMAINING).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_member_title)).assertDoesNotExist()
    }

    @Test
    fun closedEnrollmentKeepsTheIntroductionAndHidesJoin() {
        render(ui(FounderProgramRules.Production).copy(enrollmentOpen = false))
        composeRule.onNodeWithText(testString(R.string.founder_welcome_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_welcome_lead)).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_ENROLL).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_join_closed)).assertIsDisplayed()
    }

    @Test
    fun aBackendClosedResponseRemovesTheJoinAction() {
        render(ui(FounderProgramRules.Production).copy(joinNotice = FounderJoinNotice.Closed))
        composeRule.onNodeWithTag(FOUNDER_ENROLL).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_join_closed)).assertIsDisplayed()
    }

    @Test
    fun aFullProgramKeepsTheIntroductionAndExplainsCapacity() {
        render(ui(FounderProgramRules.Production).copy(joinNotice = FounderJoinNotice.Full))
        composeRule.onNodeWithTag(FOUNDER_ENROLL).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_join_full)).assertIsDisplayed()
    }

    @Test
    fun aNetworkFailureNoticeKeepsJoinAvailable() {
        render(ui(FounderProgramRules.Production).copy(joinNotice = FounderJoinNotice.Unavailable))
        composeRule.onNodeWithTag(FOUNDER_ENROLL).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_join_unavailable)).assertIsDisplayed()
    }

    @Test
    fun recognizedFounderWithoutALocalRecordSeesMemberCopy() {
        render(ui(fastRules).copy(founderRecognized = true))
        composeRule.onNodeWithTag(FOUNDER_MEMBER_ART).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_member_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_member_pro_unconfirmed)).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_ENROLL).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_welcome_title)).assertDoesNotExist()
    }

    @Test
    fun legacyLifetimeExplainsANonExpiringGrant() {
        render(
            ui(fastRules, status = FounderProgramStatus.Approved, workouts = 2, days = 1, feedback = true, report = true)
                .copy(founderLifetime = true)
        )
        composeRule.onNodeWithText(testString(R.string.founder_member_lifetime)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_member_pro_unconfirmed)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_member_pro_ended, "x")).assertDoesNotExist()
    }

    @Test
    fun activeFounderProShowsTheConfirmedEnd() {
        val expiresAt = Instant.parse("2026-12-01T15:30:00Z")
        val zone = ZoneOffset.UTC
        render(
            ui(fastRules, status = FounderProgramStatus.Approved, workouts = 2, days = 1, feedback = true, report = true)
                .copy(founderProActive = true, founderProExpiresAt = expiresAt),
            zone = zone
        )
        composeRule.onNodeWithText(
            testString(R.string.founder_member_pro_until, UiFormatters.dateTime(expiresAt.atZone(zone)))
        ).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_member_lifetime)).assertDoesNotExist()
    }

    @Test
    fun expiredFounderProKeepsRecognitionWithoutActivePro() {
        val expiresAt = Instant.parse("2026-06-01T15:30:00Z")
        val zone = ZoneOffset.UTC
        render(
            ui(fastRules, status = FounderProgramStatus.Approved, workouts = 2, days = 1, feedback = true, report = true)
                .copy(founderProActive = false, founderProExpiresAt = expiresAt),
            zone = zone
        )
        val ended = testString(
            R.string.founder_member_pro_ended,
            UiFormatters.dateTime(expiresAt.atZone(zone))
        )
        composeRule.onNodeWithText(ended).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_member_lifetime)).assertDoesNotExist()
        composeRule.onNodeWithText(
            testString(R.string.founder_member_pro_until, UiFormatters.dateTime(expiresAt.atZone(zone)))
        ).assertDoesNotExist()
    }

    @Test
    fun anActiveDeadlineUsesTheInstantInTheDeviceZone() {
        val deadlineAt = Instant.parse("2026-07-16T02:00:00Z")
        val now = Instant.parse("2026-07-15T18:00:00Z")
        val zone = ZoneId.of("America/Los_Angeles")
        render(
            ui(fastRules, status = FounderProgramStatus.ActiveFree, deadline = LocalDate.of(2026, 7, 16))
                .copy(deadlineAt = deadlineAt),
            now = now,
            zone = zone
        )
        composeRule.onNodeWithText(
            testString(R.string.founder_deadline_at, UiFormatters.dateTime(deadlineAt.atZone(zone)))
        ).performScrollTo().assertIsDisplayed()
        val hours = ApplicationProvider.getApplicationContext<Context>()
            .resources
            .getQuantityString(R.plurals.founder_remaining_hours, 8, 8)
        composeRule.onNodeWithText(testString(R.string.founder_remaining_left, hours)).assertIsDisplayed()
        composeRule.onNodeWithText(
            testString(R.string.founder_deadline, UiFormatters.longDate(LocalDate.of(2026, 7, 16)))
        ).assertDoesNotExist()
    }

    @Test
    fun minutesLeftAreNotRoundedToAnotherCalendarDay() {
        val deadlineAt = Instant.parse("2026-07-16T02:00:00Z")
        val now = Instant.parse("2026-07-16T01:20:00Z")
        val zone = ZoneId.of("America/Los_Angeles")
        render(
            ui(
                fastRules,
                status = FounderProgramStatus.ActivePro,
                deadline = LocalDate.of(2026, 7, 15),
                acknowledgements = FounderMilestoneAcknowledgements(temporaryProUnlocked = true)
            ).copy(deadlineAt = deadlineAt),
            now = now,
            zone = zone
        )
        val minutes = ApplicationProvider.getApplicationContext<Context>()
            .resources
            .getQuantityString(R.plurals.founder_remaining_minutes, 40, 40)
        composeRule.onNodeWithText(testString(R.string.founder_remaining_left, minutes))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_deadline_reached)).assertDoesNotExist()
    }

    @Test
    fun aStoredDateWithoutAnInstantStaysDateOnly() {
        val deadline = LocalDate.of(2026, 7, 16)
        render(
            ui(fastRules, status = FounderProgramStatus.ActiveFree, deadline = deadline)
        )
        composeRule.onNodeWithText(
            testString(R.string.founder_deadline, UiFormatters.longDate(deadline))
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_REMAINING).assertDoesNotExist()
    }

    @Test
    fun trainingCompleteDialogPointsToSettingsAndContinuesOnce() {
        var continued = 0
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                FounderTrainingCompleteDialog(onAcknowledge = { continued += 1 })
            }
        }
        composeRule.onNodeWithText(testString(R.string.founder_milestone_training_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_training_body)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_milestone_training_next)).assertIsDisplayed()
        composeRule.onNodeWithText(
            "Next, submit your Tester Report to complete your application."
        ).assertDoesNotExist()
        composeRule.onNodeWithTag(FOUNDER_MILESTONE_CONTINUE).performClick()
        composeRule.waitForIdle()
        assertEquals(1, continued)
    }

    @Test
    fun focusedFeedbackStaysAboveTheKeyboardAndTheReportStaysEditable() {
        val keyboard = 240.dp
        var state by mutableStateOf(
            ui(
                fastRules,
                status = FounderProgramStatus.ActivePro,
                workouts = 2,
                days = 1,
                acknowledgements = FounderMilestoneAcknowledgements(
                    temporaryProUnlocked = true,
                    trainingComplete = true
                )
            ).copy(feedbackDraft = "The rest timer was easy to find.")
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = density.density, fontScale = 1f)
            ) {
                WeightTrackerThemeForPreview {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(640.dp)
                    ) {
                        FounderProgramScreen(
                            state = state,
                            onBack = {},
                            onEnroll = {},
                            onFeedbackChange = { state = state.copy(feedbackDraft = it) },
                            onSubmitReport = {},
                            onAcknowledgeMilestone = {},
                            bottomContentInsets = WindowInsets(
                                bottom = with(density) { keyboard.roundToPx() }
                            )
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FOUNDER_FEEDBACK_FIELD).performScrollTo().performClick()
        composeRule.onNodeWithTag(FOUNDER_FEEDBACK_FIELD).performTextInput("\nSets stayed visible.")
        composeRule.waitForIdle()
        assertTrue(state.feedbackDraft.contains("The rest timer was easy to find."))
        assertTrue(state.feedbackDraft.contains("Sets stayed visible."))
        val keyboardPx = with(composeRule.density) { keyboard.toPx() }
        val root = composeRule.onNodeWithTag(FOUNDER_ROOT).fetchSemanticsNode().boundsInRoot
        val field = composeRule.onNodeWithTag(FOUNDER_FEEDBACK_FIELD).fetchSemanticsNode().boundsInRoot
        assertTrue(field.bottom <= root.bottom - keyboardPx + 1f)
        assertTrue(field.top < field.bottom)
        composeRule.onNodeWithTag(FOUNDER_SUBMIT_REPORT).performScrollTo().assertIsDisplayed()
        val submit = composeRule.onNodeWithTag(FOUNDER_SUBMIT_REPORT).fetchSemanticsNode().boundsInRoot
        assertTrue(submit.bottom <= root.bottom - keyboardPx + 1f)
    }

    @Test
    fun successfulEnrollmentShowsAWelcomeAndGetStartedReturnsWithoutEnrollingAgain() {
        var started = 0
        var enrolled = 0
        val deadlineAt = Instant.parse("2026-07-16T02:00:00Z")
        val now = Instant.parse("2026-07-15T18:00:00Z")
        val zone = ZoneOffset.UTC
        render(
            ui(fastRules, status = FounderProgramStatus.ActiveFree, deadline = LocalDate.of(2026, 7, 16))
                .copy(deadlineAt = deadlineAt, enrollmentWelcome = true),
            onEnroll = { enrolled += 1 },
            onGetStarted = { started += 1 },
            now = now,
            zone = zone
        )
        composeRule.onNodeWithContentDescription(testString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_MARK).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_enrolled_welcome_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_in_title)).assertDoesNotExist()
        composeRule.onNodeWithText(testString(R.string.founder_enrolled_welcome_message)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_progress_title)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_next_first_workout)).assertDoesNotExist()
        composeRule.onNodeWithText(
            ApplicationProvider.getApplicationContext<Context>()
                .resources
                .getQuantityString(R.plurals.founder_progress_temporary_pro, 1, 0, 1)
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            testString(R.string.founder_deadline_at, UiFormatters.dateTime(deadlineAt.atZone(zone)))
        ).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_REMAINING).assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_GET_STARTED).assertIsDisplayed().performClick()
        composeRule.onNodeWithText(testString(R.string.founder_enrolled_progress_hint)).assertIsDisplayed()
        assertEquals(1, started)
        assertEquals(0, enrolled)
    }

    @Test
    fun enrollmentWelcomeKeepsGetStartedReachableOnAShortScreen() {
        render(
            ui(fastRules, status = FounderProgramStatus.ActiveFree, deadline = LocalDate.of(2026, 7, 16))
                .copy(
                    deadlineAt = Instant.parse("2026-07-16T02:00:00Z"),
                    enrollmentWelcome = true
                ),
            viewportWidth = 320.dp,
            viewportHeight = 480.dp
        )
        composeRule.onNodeWithTag(FOUNDER_GET_STARTED).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_enrolled_progress_hint)).assertIsDisplayed()
        composeRule.onNodeWithText(testString(R.string.founder_progress_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(FOUNDER_GET_STARTED).assertIsDisplayed()
    }

    private fun render(
        state: FounderProgramUiState = ui(fastRules),
        onEnroll: () -> Unit = {},
        onGetStarted: () -> Unit = {},
        onAcknowledge: () -> Unit = {},
        onBack: () -> Unit = {},
        now: Instant = Instant.parse("2026-06-01T12:00:00Z"),
        zone: ZoneId = ZoneOffset.UTC,
        viewportWidth: Dp = 360.dp,
        viewportHeight: Dp = 2000.dp
    ) {
        render(
            state = { state },
            onEnroll = onEnroll,
            onGetStarted = onGetStarted,
            onAcknowledge = onAcknowledge,
            onBack = onBack,
            now = now,
            zone = zone,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )
    }

    private fun render(
        state: () -> FounderProgramUiState,
        onEnroll: () -> Unit = {},
        onGetStarted: () -> Unit = {},
        onAcknowledge: () -> Unit = {},
        onBack: () -> Unit = {},
        now: Instant = Instant.parse("2026-06-01T12:00:00Z"),
        zone: ZoneId = ZoneOffset.UTC,
        viewportWidth: Dp = 360.dp,
        viewportHeight: Dp = 2000.dp
    ) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = density.density, fontScale = 1f)
            ) {
                WeightTrackerThemeForPreview {
                    Box(
                        modifier = Modifier
                            .width(viewportWidth)
                            .height(viewportHeight)
                            .fillMaxSize()
                    ) {
                        FounderProgramScreen(
                            state = state(),
                            onBack = onBack,
                            onEnroll = onEnroll,
                            onGetStarted = onGetStarted,
                            onFeedbackChange = {},
                            onSubmitReport = {},
                            onAcknowledgeMilestone = onAcknowledge,
                            now = now,
                            zone = zone
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun show(text: String) {
        composeRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    private fun bullet(@PluralsRes id: Int, count: Int): String {
        return testString(R.string.founder_bullet, quantity(id, count))
    }

    private fun offer(count: Int): String = quantity(R.plurals.founder_temporary_pro_offer, count)

    private fun unlock(count: Int): String = quantity(R.plurals.founder_unlock_temporary_pro, count)

    private fun nextWorkouts(count: Int): String = quantity(R.plurals.founder_next_workouts, count)

    private fun nextDays(count: Int): String = quantity(R.plurals.founder_next_days, count)

    private fun quantity(@PluralsRes id: Int, count: Int): String {
        return ApplicationProvider.getApplicationContext<Context>()
            .resources
            .getQuantityString(id, count, count)
    }

    private fun ui(
        rules: FounderProgramRules,
        status: FounderProgramStatus = FounderProgramStatus.NotEnrolled,
        workouts: Int = 0,
        days: Int = 0,
        feedback: Boolean = false,
        report: Boolean = false,
        acknowledgements: FounderMilestoneAcknowledgements = FounderMilestoneAcknowledgements(),
        deadline: LocalDate? = null,
        rejectionReason: String? = null
    ): FounderProgramUiState {
        val qualification = FounderQualification(
            nativeCompletedWorkouts = workouts,
            distinctNativeWorkoutDays = days,
            feedbackRecorded = feedback,
            testerAnalyticsReportSubmitted = report,
            rules = rules
        )
        return FounderProgramUiState(
            loading = false,
            status = status,
            rules = rules,
            nativeWorkouts = workouts,
            distinctDays = days,
            temporaryProActive = status.grantsTemporaryPro(),
            feedbackRecorded = feedback,
            reportSubmitted = report,
            requirementsComplete = qualification.testerRequirementsComplete,
            deadline = deadline,
            rejectionReason = rejectionReason,
            storedFeedback = if (feedback) "Keep the rest timer visible." else "",
            founderBadge = status == FounderProgramStatus.Approved,
            journey = founderJourney(status, qualification, acknowledgements)
        )
    }
}
