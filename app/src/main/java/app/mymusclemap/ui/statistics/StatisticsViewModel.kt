package app.mymusclemap.ui.statistics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mymusclemap.data.repository.ScheduledWorkoutRepository
import app.mymusclemap.data.repository.SchedulingRepository
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.entitlement.ProAccess
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.schedule.SchedulingAdherenceCalculator
import app.mymusclemap.domain.schedule.SchedulingAdherenceSummary
import app.mymusclemap.domain.muscleinsights.MuscleInsightsDemo
import app.mymusclemap.domain.muscleinsights.MuscleInsightsLogic
import app.mymusclemap.domain.muscleinsights.MuscleInsightsPreview
import app.mymusclemap.domain.statistics.ExerciseProgressSummary
import app.mymusclemap.domain.statistics.StatisticsRange
import app.mymusclemap.domain.statistics.TrainingStatistics
import app.mymusclemap.domain.statistics.TrainingStatisticsLogic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

data class StatisticsUiState(
    val loading: Boolean = true,
    val range: StatisticsRange = StatisticsRange.Days30,
    val dashboard: TrainingStatistics = TrainingStatistics(),
    val scheduling: SchedulingAdherenceSummary = SchedulingAdherenceSummary(),
    val muscleInsights: MuscleInsightsPreview = MuscleInsightsPreview(),
    val lockedFeature: AppFeature? = null
)

class StatisticsViewModel(
    sessionRepository: WorkoutSessionRepository,
    scheduledWorkoutRepository: ScheduledWorkoutRepository,
    dateProvider: DateProvider,
    private val entitlements: FeatureEntitlements = OpenFeatureEntitlements,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val schedulingRepository: SchedulingRepository? = null
) : ViewModel() {
    private val lockedFeature = MutableStateFlow<AppFeature?>(null)
    private val selectedRange = savedStateHandle.getStateFlow(RANGE, StatisticsRange.Days30.name)
    private val selection = combine(
        dateProvider.observeToday(),
        dateProvider.observeNow(),
        selectedRange,
        entitlements.changes()
    ) { today, now, rangeName, _ ->
        val requested = resolvedRange(rangeName)
        val start = requested.startInclusive(today) ?: SchedulingAdherenceCalculator.EARLIEST
        Selection(today, now, requested, start)
    }
    private val projected = selection.flatMapLatest { selected ->
        schedulingRepository?.observe(
            start = selected.start,
            endInclusive = selected.today,
            purpose = ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS,
            access = SchedulingAccess.from(entitlements)
        ) ?: flowOf(emptyList())
    }

    val uiState: StateFlow<StatisticsUiState> = combine(
        sessionRepository.observeCompletedAggregates(),
        scheduledWorkoutRepository.observeHistorical(),
        selection,
        projected,
        lockedFeature
    ) { aggregates, scheduled, selected, occurrences, locked ->
        val zone = ZoneId.systemDefault()
        val muscleInsights = if (entitlements.hasAccess(AppFeature.AdvancedMuscleAnalytics)) {
            MuscleInsightsLogic.index(aggregates, zone).preview(selected.today, selected.now, selected.range)
        } else {
            MuscleInsightsDemo.preview(selected.today, selected.now, zone)
        }
        StatisticsUiState(
            loading = false,
            range = selected.range,
            dashboard = TrainingStatisticsLogic.assemble(
                aggregates,
                scheduled,
                selected.today,
                selected.range
            ),
            scheduling = SchedulingAdherenceCalculator.summarize(
                occurrences = occurrences,
                rangeStart = selected.start,
                rangeEndInclusive = selected.today,
                asOf = selected.today
            ),
            muscleInsights = muscleInsights,
            lockedFeature = locked
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = StatisticsUiState()
    )

    fun onRangeSelected(range: StatisticsRange) {
        val feature = range.requiredFeature
        if (feature == null) {
            savedStateHandle[RANGE] = range.name
            return
        }
        ProAccess.run(
            entitlements = entitlements,
            feature = feature,
            onLocked = { lockedFeature.value = feature },
            onAllowed = {
                lockedFeature.value = null
                savedStateHandle[RANGE] = range.name
            }
        )
    }

    fun consumeLockedFeature() {
        lockedFeature.value = null
    }

    fun exercise(exerciseId: Long): ExerciseProgressSummary? {
        return uiState.value.dashboard.exercises.firstOrNull { it.exerciseId == exerciseId }
    }

    private fun resolvedRange(rangeName: String): StatisticsRange {
        val requested = StatisticsRange.fromName(rangeName)
        val feature = requested.requiredFeature ?: return requested
        return if (entitlements.hasAccess(feature)) requested else StatisticsRange.Days30
    }

    private data class Selection(
        val today: LocalDate,
        val now: LocalDateTime,
        val range: StatisticsRange,
        val start: LocalDate
    )

    private companion object {
        const val RANGE = "statistics_range"
    }
}
