package app.mymusclemap.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mymusclemap.R
import app.mymusclemap.data.repository.ExerciseRepository
import app.mymusclemap.data.repository.IdleScheduleOccurrenceEdits
import app.mymusclemap.data.repository.ScheduleOccurrenceEdits
import app.mymusclemap.data.repository.ScheduledWorkoutRepository
import app.mymusclemap.data.repository.SchedulingRepository
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.data.repository.WorkoutTemplateRepository
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.FreeAccessDecision
import app.mymusclemap.domain.entitlement.FreeAccessLogic
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.entitlement.WorkoutPlanAccess
import app.mymusclemap.domain.locale.LocalizedLabelOrder
import app.mymusclemap.domain.schedule.OccurrenceEditResult
import app.mymusclemap.domain.schedule.RecurringOccurrenceTarget
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.workout.QuickStartOccurrence
import app.mymusclemap.domain.workout.StartWorkoutGrouping
import app.mymusclemap.domain.workout.toQuickStartOrNull
import app.mymusclemap.domain.workout.ActiveSessionSummary
import app.mymusclemap.domain.workout.ScheduledWorkout
import app.mymusclemap.domain.workout.StartWorkoutResult
import app.mymusclemap.domain.workout.TemplateListItem
import app.mymusclemap.domain.workout.WorkoutSessionSummary
import app.mymusclemap.domain.workout.ScheduledWorkoutUiLogic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WorkoutHubUiState(
    val loading: Boolean = true,
    val activeCount: Int = 0,
    val archivedCount: Int = 0,
    val activeTemplateCount: Int = 0,
    val archivedTemplateCount: Int = 0,
    val templates: List<TemplateListItem> = emptyList(),
    val lockedTemplates: List<TemplateListItem> = emptyList(),
    val todayPlanned: List<ScheduledWorkout> = emptyList(),
    val todayInProgress: List<ScheduledWorkout> = emptyList(),
    val quickStarts: List<QuickStartOccurrence> = emptyList(),
    val activeSession: ActiveSessionSummary? = null,
    val isStarting: Boolean = false,
    val message: WorkoutHubMessage? = null,
    val startedSessionId: Long? = null,
    val recentCompleted: WorkoutSessionSummary? = null,
    val pickerVisible: Boolean = false,
    val lockedFeature: AppFeature? = null
) {
    val isEmpty: Boolean
        get() = !loading &&
            activeCount == 0 &&
            archivedCount == 0 &&
            activeTemplateCount == 0 &&
            archivedTemplateCount == 0
}

sealed interface WorkoutHubMessage {
    data object AlreadyActive : WorkoutHubMessage
    data object TemplateArchived : WorkoutHubMessage
    data object TemplateEmpty : WorkoutHubMessage
    data object TemplateNotFound : WorkoutHubMessage
    data object WorkoutFinished : WorkoutHubMessage
    data object WorkoutAbandoned : WorkoutHubMessage
    data object Unavailable : WorkoutHubMessage
}

sealed interface WorkoutPrimaryAction {
    data class Resume(val sessionId: Long) : WorkoutPrimaryAction
    data object ShowPicker : WorkoutPrimaryAction
    data object Ignored : WorkoutPrimaryAction
}

class WorkoutHubViewModel(
    exerciseRepository: ExerciseRepository,
    private val templateRepository: WorkoutTemplateRepository,
    private val sessionRepository: WorkoutSessionRepository,
    scheduledWorkoutRepository: ScheduledWorkoutRepository,
    private val dateProvider: DateProvider,
    private val entitlements: FeatureEntitlements = OpenFeatureEntitlements,
    accessDecisions: Flow<FreeAccessDecision> = flowOf(FreeAccessLogic.unknown()),
    scheduling: SchedulingRepository? = null,
    private val occurrenceEdits: ScheduleOccurrenceEdits = IdleScheduleOccurrenceEdits
) : ViewModel() {
    private val starting = MutableStateFlow(false)
    private val preparingStart = MutableStateFlow(false)
    private val message = MutableStateFlow<WorkoutHubMessage?>(null)
    private val startedSessionId = MutableStateFlow<Long?>(null)
    private val pickerOpen = MutableStateFlow(false)
    private val lockedFeature = MutableStateFlow<AppFeature?>(null)
    private var inProgressWhenPickerOpened: Long? = null

    private data class Counts(
        val exercises: Int,
        val archivedExercises: Int,
        val templates: Int,
        val archivedTemplates: Int
    )

    private data class StartExtras(
        val currentMessage: WorkoutHubMessage?,
        val started: Long?,
        val isStarting: Boolean,
        val pickerVisible: Boolean,
        val lockedFeature: AppFeature?
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<WorkoutHubUiState> = combine(
        combine(
            exerciseRepository.observeActiveCount(),
            exerciseRepository.observeArchivedCount(),
            templateRepository.observeActiveCount(),
            templateRepository.observeArchivedCount()
        ) { exercises, archivedExercises, templates, archivedTemplates ->
            Counts(exercises, archivedExercises, templates, archivedTemplates)
        },
        combine(templateRepository.observeActive(), accessDecisions) { templates, decision ->
            templates to decision
        },
        sessionRepository.observeInProgress(),
        combine(message, startedSessionId, starting, pickerOpen, lockedFeature) {
            currentMessage, started, isStarting, pickerVisible, locked ->
            StartExtras(currentMessage, started, isStarting, pickerVisible, locked)
        },
        combine(
            sessionRepository.observeLatestCompleted(),
            dateProvider.observeToday().flatMapLatest { today ->
                scheduledWorkoutRepository.observeOnDate(today)
            },
            quickStarts(scheduling)
        ) { recent, todaySchedules, starts ->
            Triple(recent, todaySchedules, starts)
        }
    ) { counts, templatesAndAccess, active, extras, recentAndToday ->
        val (templates, decision) = templatesAndAccess
        val (recent, todaySchedules, starts) = recentAndToday
        val orderedTemplates = LocalizedLabelOrder.sorted(
            templates,
            label = { it.template.name },
            key = { it.template.id.toString() }
        )
        val grouped = StartWorkoutGrouping.group(
            orderedTemplates = orderedTemplates,
            todaySchedules = todaySchedules,
            decision = decision
        )
        WorkoutHubUiState(
            loading = false,
            activeCount = counts.exercises,
            archivedCount = counts.archivedExercises,
            activeTemplateCount = counts.templates,
            archivedTemplateCount = counts.archivedTemplates,
            templates = StartWorkoutGrouping.pickerTemplates(
                orderedTemplates = orderedTemplates,
                grouped = grouped,
                canSchedule = WorkoutPlanAccess.canSchedule(entitlements)
            ),
            lockedTemplates = grouped.locked,
            todayPlanned = grouped.todayPlanned,
            todayInProgress = grouped.todayInProgress,
            quickStarts = starts,
            activeSession = active,
            isStarting = extras.isStarting,
            message = extras.currentMessage,
            startedSessionId = extras.started,
            recentCompleted = recent,
            pickerVisible = extras.pickerVisible,
            lockedFeature = extras.lockedFeature
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = WorkoutHubUiState()
    )

    init {
        viewModelScope.launch {
            sessionRepository.observeInProgress().collect { summary ->
                val id = summary?.session?.id
                if (pickerOpen.value && inProgressWhenPickerOpened == null && id != null) {
                    pickerOpen.value = false
                }
            }
        }
    }

    fun onPrimaryWorkoutAction(): WorkoutPrimaryAction {
        if (starting.value || preparingStart.value || pickerOpen.value) {
            return WorkoutPrimaryAction.Ignored
        }
        inProgressWhenPickerOpened = uiState.value.activeSession?.session?.id
        pickerOpen.value = true
        return WorkoutPrimaryAction.ShowPicker
    }

    fun resumeActive() {
        val sessionId = uiState.value.activeSession?.session?.id
            ?: uiState.value.quickStarts.firstOrNull { it.inProgress }?.sessionId
            ?: return
        pickerOpen.value = false
        startedSessionId.value = sessionId
    }

    fun dismissPicker() {
        if (starting.value || preparingStart.value) {
            return
        }
        pickerOpen.value = false
    }

    fun requestCreatePlan(onAllowed: () -> Unit) {
        viewModelScope.launch {
            if (WorkoutPlanAccess.canCreateAnother(templateRepository.planCount(), entitlements)) {
                onAllowed()
            } else {
                pickerOpen.value = false
                lockedFeature.value = AppFeature.UnlimitedWorkoutPlans
            }
        }
    }

    fun consumeLockedFeature() {
        lockedFeature.value = null
    }

    private fun denyScheduledStart(): Boolean {
        if (WorkoutPlanAccess.canSchedule(entitlements)) {
            return false
        }
        pickerOpen.value = false
        lockedFeature.value = AppFeature.AdvancedPlanning
        return true
    }

    fun chooseTemplate(item: TemplateListItem) {
        if (uiState.value.activeSession != null) {
            pickerOpen.value = false
            message.value = WorkoutHubMessage.AlreadyActive
            return
        }
        if (!pickerOpen.value) {
            return
        }
        requestStart(item.template.id, scheduledWorkoutId = null)
    }

    fun startScheduled(item: ScheduledWorkout) {
        if (uiState.value.activeSession != null) {
            pickerOpen.value = false
            message.value = WorkoutHubMessage.AlreadyActive
            return
        }
        if (!pickerOpen.value) {
            return
        }
        if (!ScheduledWorkoutUiLogic.actions(item, dateProvider.today()).canStart) {
            return
        }
        if (denyScheduledStart()) {
            return
        }
        requestStart(item.templateId ?: return, scheduledWorkoutId = item.id)
    }

    fun startQuick(item: QuickStartOccurrence) {
        if (uiState.value.activeSession != null) {
            pickerOpen.value = false
            message.value = WorkoutHubMessage.AlreadyActive
            return
        }
        if (!pickerOpen.value || starting.value || preparingStart.value) {
            return
        }
        if (item.inProgress) {
            val sessionId = item.sessionId ?: return
            pickerOpen.value = false
            startedSessionId.value = sessionId
            return
        }
        if (denyScheduledStart()) {
            return
        }
        preparingStart.value = true
        starting.value = true
        viewModelScope.launch {
            try {
                if (uiState.value.activeSession != null) {
                    pickerOpen.value = false
                    message.value = WorkoutHubMessage.AlreadyActive
                    return@launch
                }
                val prepared = if (item.manual) {
                    val id = item.materializedId ?: return@launch
                    occurrenceEdits.prepareManualStart(id)
                } else {
                    val activationId = item.activationId ?: return@launch
                    val slotId = item.slotId ?: return@launch
                    val nominalDate = item.nominalDate ?: return@launch
                    occurrenceEdits.prepareRecurringStart(
                        RecurringOccurrenceTarget(activationId, slotId, nominalDate)
                    )
                }
                when (prepared) {
                    is OccurrenceEditResult.Saved -> requestStartBody(item.templateId, prepared.id)
                    OccurrenceEditResult.ReadOnly -> {
                        if (WorkoutPlanAccess.canSchedule(entitlements)) {
                            message.value = WorkoutHubMessage.Unavailable
                        } else {
                            pickerOpen.value = false
                            lockedFeature.value = AppFeature.AdvancedPlanning
                        }
                    }
                    OccurrenceEditResult.Suspended,
                    OccurrenceEditResult.ClosedActivation,
                    OccurrenceEditResult.LinkedToSession,
                    OccurrenceEditResult.NotFound -> {
                        message.value = WorkoutHubMessage.Unavailable
                    }
                    else -> message.value = WorkoutHubMessage.Unavailable
                }
            } finally {
                starting.value = false
                preparingStart.value = false
            }
        }
    }

    fun continueScheduled(item: ScheduledWorkout) {
        val sessionId = item.sessionId ?: return
        pickerOpen.value = false
        startedSessionId.value = sessionId
    }

    fun requestStart(item: TemplateListItem) {
        requestStart(item.template.id, scheduledWorkoutId = null)
    }

    private fun requestStart(templateId: Long, scheduledWorkoutId: Long?) {
        if (uiState.value.activeSession != null) {
            pickerOpen.value = false
            message.value = WorkoutHubMessage.AlreadyActive
            return
        }
        if (starting.value || preparingStart.value) {
            return
        }
        preparingStart.value = true
        starting.value = true
        viewModelScope.launch {
            try {
                requestStartBody(templateId, scheduledWorkoutId)
            } finally {
                starting.value = false
                preparingStart.value = false
            }
        }
    }

    private suspend fun requestStartBody(templateId: Long, scheduledWorkoutId: Long?) {
        if (uiState.value.activeSession != null) {
            pickerOpen.value = false
            message.value = WorkoutHubMessage.AlreadyActive
            return
        }
        when (val result = sessionRepository.start(templateId, scheduledWorkoutId)) {
                    is StartWorkoutResult.Started -> {
                        pickerOpen.value = false
                        startedSessionId.value = result.sessionId
                    }
                    StartWorkoutResult.AlreadyActive -> {
                        pickerOpen.value = false
                        message.value = WorkoutHubMessage.AlreadyActive
                    }
                    StartWorkoutResult.TemplateArchived -> message.value = WorkoutHubMessage.TemplateArchived
                    StartWorkoutResult.TemplateEmpty -> message.value = WorkoutHubMessage.TemplateEmpty
                    StartWorkoutResult.TemplateNotFound -> message.value = WorkoutHubMessage.TemplateNotFound
                    StartWorkoutResult.ScheduleNotFound,
                    StartWorkoutResult.ScheduleNotOnToday,
                    StartWorkoutResult.ScheduleTemplateMismatch,
                    StartWorkoutResult.ScheduleSuspended -> {
                        message.value = WorkoutHubMessage.Unavailable
                    }
                    StartWorkoutResult.ScheduleAlreadyStarted -> {
                        pickerOpen.value = false
                        message.value = WorkoutHubMessage.AlreadyActive
                    }
                    is StartWorkoutResult.InvalidBodyWeight -> {
                        message.value = WorkoutHubMessage.TemplateEmpty
                    }
                    StartWorkoutResult.PlanLocked -> {
                        lockedFeature.value = AppFeature.UnlimitedWorkoutPlans
                    }
                }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun quickStarts(scheduling: SchedulingRepository?): Flow<List<QuickStartOccurrence>> {
        val repository = scheduling ?: return flowOf(emptyList())
        return combine(dateProvider.observeToday(), entitlements.changes()) { today, _ ->
            today to SchedulingAccess.from(entitlements)
        }.flatMapLatest { (today, access) ->
            repository.observe(today, today, ScheduleQueryPurpose.ACTIVE_PLANNING, access)
                .map { rows -> rows.mapNotNull { it.toQuickStartOrNull() } }
        }
    }

    fun consumeStartedSession() {
        startedSessionId.value = null
    }

    fun consumeMessage() {
        message.value = null
    }

    fun showFinished() {
        message.value = WorkoutHubMessage.WorkoutFinished
    }

    fun showAbandoned() {
        message.value = WorkoutHubMessage.WorkoutAbandoned
    }
}

fun WorkoutHubMessage.labelRes(): Int {
    return when (this) {
        WorkoutHubMessage.AlreadyActive -> R.string.message_workout_already_active
        WorkoutHubMessage.TemplateArchived -> R.string.message_workout_template_archived
        WorkoutHubMessage.TemplateEmpty -> R.string.message_workout_template_empty
        WorkoutHubMessage.TemplateNotFound -> R.string.message_workout_template_empty
        WorkoutHubMessage.WorkoutFinished -> R.string.message_workout_finished
        WorkoutHubMessage.WorkoutAbandoned -> R.string.message_workout_abandoned
        WorkoutHubMessage.Unavailable -> R.string.message_schedule_unavailable
    }
}
