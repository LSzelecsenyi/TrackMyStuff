package app.mymusclemap.ui.founder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mymusclemap.data.auth.FounderReportSubmission
import app.mymusclemap.data.founder.FounderJoinResult
import app.mymusclemap.data.founder.FounderProgramCoordinator
import app.mymusclemap.data.preferences.FounderMilestoneAcknowledgementStore
import app.mymusclemap.data.preferences.FounderMilestoneAcknowledgements
import app.mymusclemap.domain.entitlement.FounderProgramAvailability
import app.mymusclemap.domain.entitlement.FounderProgramRules
import app.mymusclemap.domain.entitlement.FounderProgramStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

const val FOUNDER_FEEDBACK_MAX_LENGTH = 8000

/** Trusted recognition facts for program copy. Reading this does not grant Pro. */
data class FounderMemberAccess(
    val recognized: Boolean = false,
    val lifetime: Boolean = false,
    val proActive: Boolean = false,
    val proExpiresAt: Instant? = null
)

data class FounderProgramUiState(
    val loading: Boolean = true,
    val status: FounderProgramStatus = FounderProgramStatus.NotEnrolled,
    val rules: FounderProgramRules,
    val nativeWorkouts: Int = 0,
    val distinctDays: Int = 0,
    val temporaryProActive: Boolean = false,
    val feedbackRecorded: Boolean = false,
    val reportSubmitted: Boolean = false,
    val requirementsComplete: Boolean = false,
    val enrolledOn: LocalDate? = null,
    val deadline: LocalDate? = null,
    val deadlineAt: Instant? = null,
    val enrollmentWelcome: Boolean = false,
    val enrollmentOpen: Boolean = true,
    val founderRecognized: Boolean = false,
    val founderLifetime: Boolean = false,
    val founderProActive: Boolean = false,
    val founderProExpiresAt: Instant? = null,
    val rejectionReason: String? = null,
    val feedbackDraft: String = "",
    val feedbackBlank: Boolean = false,
    val feedbackTooLong: Boolean = false,
    val submittingReport: Boolean = false,
    val reportSubmitFailed: Boolean = false,
    val storedFeedback: String = "",
    val founderBadge: Boolean = false,
    val joining: Boolean = false,
    val joinNotice: FounderJoinNotice = FounderJoinNotice.None,
    val sessionRequired: Boolean = false,
    val journey: FounderJourney
)

enum class FounderJoinNotice {
    None,
    GoogleFailed,
    Unavailable,
    Closed,
    Full,
    AlreadyUsed,
    Rejected,
    NotConfigured
}

fun FounderJoinResult.toNotice(): FounderJoinNotice {
    return when (this) {
        FounderJoinResult.Enrolled,
        FounderJoinResult.Cancelled,
        FounderJoinResult.InProgress -> FounderJoinNotice.None
        FounderJoinResult.GoogleFailed -> FounderJoinNotice.GoogleFailed
        FounderJoinResult.Unavailable -> FounderJoinNotice.Unavailable
        FounderJoinResult.Closed -> FounderJoinNotice.Closed
        FounderJoinResult.Full -> FounderJoinNotice.Full
        FounderJoinResult.AlreadyUsed -> FounderJoinNotice.AlreadyUsed
        FounderJoinResult.Rejected -> FounderJoinNotice.Rejected
        FounderJoinResult.NotConfigured -> FounderJoinNotice.NotConfigured
    }
}

/**
 * The welcome is shown once, after this screen enrolls a new participant.
 * Reopening the program, resuming a session, and process recreation do not set it.
 */
internal fun showEnrollmentWelcome(
    statusBefore: FounderProgramStatus,
    result: FounderJoinResult
): Boolean {
    return statusBefore == FounderProgramStatus.NotEnrolled &&
        result == FounderJoinResult.Enrolled
}

class FounderProgramViewModel(
    private val coordinator: FounderProgramCoordinator,
    private val rules: FounderProgramRules,
    private val versionName: String,
    private val milestoneAcknowledgements: FounderMilestoneAcknowledgementStore,
    private val availability: FounderProgramAvailability = FounderProgramAvailability.Open,
    private val enrollmentOpen: () -> Boolean = { availability == FounderProgramAvailability.Open },
    private val availabilityTicks: Flow<Int> = flowOf(0),
    private val joinFounder: suspend () -> FounderJoinResult = { FounderJoinResult.Rejected },
    private val sessionRevision: Flow<Int> = flowOf(0),
    private val sessionPresent: () -> Boolean = { true },
    private val submitReport: suspend (submissionId: String, feedback: String, appVersion: String) -> FounderReportSubmission =
        { _, _, _ -> FounderReportSubmission.Unavailable },
    private val refreshAuthority: suspend () -> Unit = {}
) : ViewModel() {
    private val feedbackDraft = MutableStateFlow("")
    private val feedbackBlank = MutableStateFlow(false)
    private val feedbackTooLong = MutableStateFlow(false)
    private val submittingReport = MutableStateFlow(false)
    private val reportSubmitFailed = MutableStateFlow(false)
    private val submissionInFlight = AtomicBoolean(false)
    private val authorityRefreshInFlight = AtomicBoolean(false)
    private val acknowledgements = MutableStateFlow<FounderMilestoneAcknowledgements?>(null)
    private val joining = MutableStateFlow(false)
    private val joinNotice = MutableStateFlow(FounderJoinNotice.None)
    private val enrollmentWelcome = MutableStateFlow(false)

    private val programUi: StateFlow<FounderProgramUiState> = combine(
        coordinator.view,
        feedbackDraft,
        feedbackBlank,
        combine(feedbackTooLong, submittingReport, reportSubmitFailed) { tooLong, submitting, failed ->
            Triple(tooLong, submitting, failed)
        },
        acknowledgements
    ) { program, draft, blank, submit, acks ->
        val (tooLong, submitting, failed) = submit
        val state = program.state
        val qualification = program.qualification
        val journey = founderJourney(
            status = state.status,
            qualification = qualification,
            acknowledgements = acks ?: FounderMilestoneAcknowledgements(),
            authoritative = state.backendOwned,
            trainingCompleteOverride = if (state.backendOwned) {
                state.serverTrainingRequirementsComplete
            } else {
                null
            }
        ).let { presented ->
            if (acks == null) presented.copy(milestone = null) else presented
        }
        FounderProgramUiState(
            loading = !program.ready || acks == null,
            status = state.status,
            rules = qualification.rules,
            nativeWorkouts = qualification.nativeCompletedWorkouts,
            distinctDays = qualification.distinctNativeWorkoutDays,
            temporaryProActive = state.status.grantsTemporaryPro(),
            feedbackRecorded = state.feedbackRecorded,
            reportSubmitted = state.testerAnalyticsReportSubmitted,
            requirementsComplete = qualification.testerRequirementsComplete ||
                state.status == FounderProgramStatus.PendingApproval ||
                state.status == FounderProgramStatus.Approved,
            enrolledOn = state.enrolledOn,
            deadline = state.deadline,
            deadlineAt = state.deadlineAt,
            rejectionReason = state.rejectionReason,
            feedbackDraft = draft,
            feedbackBlank = blank,
            feedbackTooLong = tooLong,
            submittingReport = submitting,
            reportSubmitFailed = failed,
            storedFeedback = program.feedbackText,
            founderBadge = state.status == FounderProgramStatus.Approved,
            journey = journey
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = FounderProgramUiState(
            rules = rules,
            journey = founderJourney(
                status = FounderProgramStatus.NotEnrolled,
                qualification = FounderProgramCoordinator.emptyView(rules).qualification,
                acknowledgements = FounderMilestoneAcknowledgements()
            ).copy(milestone = null)
        )
    )

    val uiState: StateFlow<FounderProgramUiState> = combine(
        programUi,
        joining,
        joinNotice,
        enrollmentWelcome,
        combine(sessionRevision, availabilityTicks) { _, _ -> Unit }
    ) { program, active, notice, welcome, _ ->
        program.copy(
            joining = active,
            joinNotice = notice,
            enrollmentWelcome = welcome && program.status != FounderProgramStatus.NotEnrolled,
            enrollmentOpen = enrollmentOpen(),
            sessionRequired = program.status != FounderProgramStatus.NotEnrolled &&
                coordinator.currentState().backendOwned &&
                !sessionPresent()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = programUi.value.copy(enrollmentOpen = enrollmentOpen())
    )

    init {
        viewModelScope.launch {
            acknowledgements.value = milestoneAcknowledgements.load()
        }
        viewModelScope.launch {
            coordinator.refresh()
            if (feedbackDraft.value.isEmpty()) {
                feedbackDraft.value = coordinator.loadFeedbackDraft()
            }
        }
    }

    fun onFeedbackChange(value: String) {
        feedbackDraft.value = value
        feedbackBlank.value = false
        feedbackTooLong.value = false
        reportSubmitFailed.value = false
        viewModelScope.launch {
            coordinator.saveFeedbackDraft(value)
        }
    }

    fun enroll() {
        if (joining.value || joinNotice.value == FounderJoinNotice.AlreadyUsed) {
            return
        }
        if (!enrollmentOpen() ||
            !founderEnrollmentAllowed(
                if (enrollmentOpen()) FounderProgramAvailability.Open else FounderProgramAvailability.Closed,
                coordinator.currentState().status
            )
        ) {
            if (!enrollmentOpen()) {
                joinNotice.value = FounderJoinNotice.Closed
            }
            return
        }
        joining.value = true
        joinNotice.value = FounderJoinNotice.None
        viewModelScope.launch {
            val statusBefore = coordinator.currentState().status
            val result = joinFounder()
            if (result == FounderJoinResult.InProgress) {
                return@launch
            }
            joining.value = false
            joinNotice.value = result.toNotice()
            if (showEnrollmentWelcome(statusBefore, result)) {
                enrollmentWelcome.value = true
            }
        }
    }

    fun dismissEnrollmentWelcome() {
        enrollmentWelcome.value = false
    }

    /**
     * Explicit sign-in for an enrolled Founder whose bearer is gone.
     * Completing a workout does not call this.
     */
    fun resumeSession() {
        if (joining.value) {
            return
        }
        if (!coordinator.currentState().backendOwned || sessionPresent()) {
            return
        }
        joining.value = true
        joinNotice.value = FounderJoinNotice.None
        viewModelScope.launch {
            val result = joinFounder()
            if (result == FounderJoinResult.InProgress) {
                return@launch
            }
            joining.value = false
            joinNotice.value = result.toNotice()
        }
    }

    fun submitTesterReport() {
        val trimmed = feedbackDraft.value.trim()
        if (trimmed.isEmpty()) {
            feedbackBlank.value = true
            feedbackTooLong.value = false
            return
        }
        if (trimmed.length > FOUNDER_FEEDBACK_MAX_LENGTH) {
            feedbackBlank.value = false
            feedbackTooLong.value = true
            return
        }
        if (!submissionInFlight.compareAndSet(false, true)) {
            return
        }
        submittingReport.value = true
        reportSubmitFailed.value = false
        feedbackBlank.value = false
        feedbackTooLong.value = false
        viewModelScope.launch {
            try {
                coordinator.saveFeedbackDraft(trimmed)
                val submissionId = coordinator.loadOrCreateSubmissionId()
                when (submitReport(submissionId, trimmed, versionName)) {
                    is FounderReportSubmission.Accepted -> {
                        coordinator.clearFeedbackDraft()
                        feedbackDraft.value = ""
                        reportSubmitFailed.value = false
                    }
                    FounderReportSubmission.Unauthenticated,
                    FounderReportSubmission.NoSession,
                    FounderReportSubmission.Rejected,
                    FounderReportSubmission.Unavailable -> reportSubmitFailed.value = true
                }
            } finally {
                submittingReport.value = false
                submissionInFlight.set(false)
            }
        }
    }

    /**
     * Reloads account entitlements for the signed-in user, and the Founder snapshot
     * when this program is backend-owned. One call runs at a time. A failure leaves
     * the last stored state in place.
     */
    fun refreshFromBackend() {
        if (!authorityRefreshInFlight.compareAndSet(false, true)) {
            return
        }
        viewModelScope.launch {
            try {
                refreshAuthority()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Unit
            } finally {
                authorityRefreshInFlight.set(false)
            }
        }
    }

    fun acknowledgeMilestone() {
        val milestone = uiState.value.journey.milestone ?: return
        val current = acknowledgements.value ?: return
        viewModelScope.launch {
            val updated = when (milestone) {
                FounderMilestone.TemporaryProUnlocked -> current.copy(temporaryProUnlocked = true)
                FounderMilestone.TrainingComplete -> current.copy(trainingComplete = true)
                FounderMilestone.QualificationComplete -> current.copy(qualificationComplete = true)
                FounderMilestone.FounderApproved -> current.copy(founderApproved = true)
            }
            milestoneAcknowledgements.save(updated)
            acknowledgements.value = updated
        }
    }
}
