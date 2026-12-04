package app.mymusclemap.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mymusclemap.data.repository.ActivationPreview
import app.mymusclemap.data.repository.ActivationResult
import app.mymusclemap.data.repository.DeactivationResult
import app.mymusclemap.data.repository.ScheduleActivationStore
import app.mymusclemap.data.repository.ScheduleCatalogStore
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.FixedDateProvider
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.ScheduleCatalogAccess
import app.mymusclemap.domain.schedule.ScheduleDeleteResult
import app.mymusclemap.domain.schedule.ScheduleMutation
import app.mymusclemap.domain.schedule.ScheduleNameError
import app.mymusclemap.domain.schedule.SchedulePhase
import app.mymusclemap.domain.schedule.ScheduleSummary
import app.mymusclemap.domain.workout.ScheduleCycleMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ScheduleListUiState(
    val loading: Boolean = true,
    val items: List<ScheduleSummary> = emptyList(),
    val canManage: Boolean = false,
    val editor: ScheduleEditor? = null,
    val nameError: ScheduleNameError? = null,
    val pendingDelete: ScheduleSummary? = null,
    val blockedActive: ScheduleSummary? = null,
    val activation: ActivationForm? = null,
    val pendingDeactivate: ScheduleSummary? = null,
    val message: ScheduleMessage? = null
)

enum class ActivationFormError {
    Dates,
    NoCycle,
    Empty,
    Overlap
}

data class ActivationForm(
    val scheduleId: Long,
    val name: String,
    val mode: ScheduleCycleMode,
    val lengthDays: Int,
    val startsOn: LocalDate,
    val noEnd: Boolean,
    val endsOn: LocalDate,
    val error: ActivationFormError? = null
)

sealed interface ScheduleEditor {
    data object Create : ScheduleEditor
    data class Rename(val id: Long, val name: String) : ScheduleEditor
}

sealed interface ScheduleMessage {
    data class Created(val id: Long) : ScheduleMessage
    data object Renamed : ScheduleMessage
    data object Duplicated : ScheduleMessage
    data object Deleted : ScheduleMessage
    data object ReadOnly : ScheduleMessage
    data object Missing : ScheduleMessage
    data object Activated : ScheduleMessage
    data object Deactivated : ScheduleMessage
}

class ScheduleListViewModel(
    private val store: ScheduleCatalogStore,
    private val entitlements: FeatureEntitlements = OpenFeatureEntitlements,
    private val activations: ScheduleActivationStore = IdleScheduleActivations,
    private val dates: DateProvider = FixedDateProvider(LocalDate.now())
) : ViewModel() {
    private val editor = MutableStateFlow<ScheduleEditor?>(null)
    private val nameError = MutableStateFlow<ScheduleNameError?>(null)
    private val pendingDelete = MutableStateFlow<ScheduleSummary?>(null)
    private val blockedActive = MutableStateFlow<ScheduleSummary?>(null)
    private val activation = MutableStateFlow<ActivationForm?>(null)
    private val pendingDeactivate = MutableStateFlow<ScheduleSummary?>(null)
    private val message = MutableStateFlow<ScheduleMessage?>(null)

    val uiState: StateFlow<ScheduleListUiState> = combine(
        store.observe(),
        entitlements.changes(),
        editor,
        nameError,
        pendingDelete,
        blockedActive,
        activation,
        pendingDeactivate,
        message
    ) { values ->
        val items = values[0] as List<*>
        ScheduleListUiState(
            loading = false,
            items = items.filterIsInstance<ScheduleSummary>(),
            canManage = ScheduleCatalogAccess.canManage(entitlements),
            editor = values[2] as ScheduleEditor?,
            nameError = values[3] as ScheduleNameError?,
            pendingDelete = values[4] as ScheduleSummary?,
            blockedActive = values[5] as ScheduleSummary?,
            activation = values[6] as ActivationForm?,
            pendingDeactivate = values[7] as ScheduleSummary?,
            message = values[8] as ScheduleMessage?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ScheduleListUiState(
            canManage = ScheduleCatalogAccess.canManage(entitlements)
        )
    )

    init {
        viewModelScope.launch { activations.releaseExpired() }
    }

    fun startCreate() {
        if (!guardManage()) {
            return
        }
        nameError.value = null
        editor.value = ScheduleEditor.Create
    }

    fun startRename(item: ScheduleSummary) {
        if (!guardManage()) {
            return
        }
        nameError.value = null
        editor.value = ScheduleEditor.Rename(item.id, item.name)
    }

    fun dismissEditor() {
        editor.value = null
        nameError.value = null
    }

    fun submitName(rawName: String) {
        val current = editor.value ?: return
        if (!guardManage()) {
            return
        }
        viewModelScope.launch {
            val result = when (current) {
                ScheduleEditor.Create -> store.create(rawName)
                is ScheduleEditor.Rename -> store.rename(current.id, rawName)
            }
            when (result) {
                is ScheduleMutation.Saved -> {
                    editor.value = null
                    nameError.value = null
                    message.value = if (current is ScheduleEditor.Create) {
                        ScheduleMessage.Created(result.id)
                    } else {
                        ScheduleMessage.Renamed
                    }
                }
                is ScheduleMutation.Invalid -> nameError.value = result.error
                ScheduleMutation.NotFound -> {
                    editor.value = null
                    message.value = ScheduleMessage.Missing
                }
                ScheduleMutation.ReadOnly -> {
                    editor.value = null
                    message.value = ScheduleMessage.ReadOnly
                }
            }
        }
    }

    fun duplicate(item: ScheduleSummary) {
        if (!guardManage()) {
            return
        }
        viewModelScope.launch {
            when (store.duplicate(item.id)) {
                is ScheduleMutation.Saved -> message.value = ScheduleMessage.Duplicated
                is ScheduleMutation.Invalid -> Unit
                ScheduleMutation.NotFound -> message.value = ScheduleMessage.Missing
                ScheduleMutation.ReadOnly -> message.value = ScheduleMessage.ReadOnly
            }
        }
    }

    fun requestDelete(item: ScheduleSummary) {
        if (!guardManage()) {
            return
        }
        if (item.active) {
            blockedActive.value = item
        } else {
            pendingDelete.value = item
        }
    }

    fun dismissDelete() {
        pendingDelete.value = null
        blockedActive.value = null
    }

    fun confirmDelete() {
        val item = pendingDelete.value ?: return
        if (!guardManage()) {
            return
        }
        viewModelScope.launch {
            pendingDelete.value = null
            when (store.delete(item.id)) {
                ScheduleDeleteResult.Deleted -> message.value = ScheduleMessage.Deleted
                ScheduleDeleteResult.Active -> blockedActive.value = item
                ScheduleDeleteResult.NotFound -> message.value = ScheduleMessage.Missing
                ScheduleDeleteResult.ReadOnly -> message.value = ScheduleMessage.ReadOnly
            }
        }
    }

    fun startActivation(item: ScheduleSummary) {
        if (!guardManage()) {
            return
        }
        if (item.phase != SchedulePhase.INACTIVE &&
            item.phase != SchedulePhase.ENDED &&
            item.phase != SchedulePhase.ENTITLEMENT
        ) {
            return
        }
        viewModelScope.launch {
            openActivation(item.id, dates.today())
        }
    }

    fun onActivationStart(date: LocalDate) {
        val current = activation.value ?: return
        viewModelScope.launch { openActivation(current.scheduleId, date, current) }
    }

    fun onActivationNoEnd(noEnd: Boolean) {
        activation.value = activation.value?.copy(noEnd = noEnd, error = null)
    }

    fun onActivationEnd(date: LocalDate) {
        activation.value = activation.value?.copy(endsOn = date, noEnd = false, error = null)
    }

    fun dismissActivation() {
        activation.value = null
    }

    fun confirmActivation() {
        val current = activation.value ?: return
        if (!guardManage()) {
            return
        }
        if (current.error != null) {
            return
        }
        val end = if (current.noEnd) null else current.endsOn
        viewModelScope.launch {
            when (val result = activations.activate(current.scheduleId, current.startsOn, end)) {
                is ActivationResult.Activated -> {
                    activation.value = null
                    message.value = ScheduleMessage.Activated
                }
                ActivationResult.ReadOnly -> {
                    activation.value = null
                    message.value = ScheduleMessage.ReadOnly
                }
                ActivationResult.NotFound -> {
                    activation.value = null
                    message.value = ScheduleMessage.Missing
                }
                ActivationResult.NoRevision -> activation.value = current.copy(error = ActivationFormError.NoCycle)
                ActivationResult.NoPlacements -> activation.value = current.copy(error = ActivationFormError.Empty)
                ActivationResult.InvalidDates -> activation.value = current.copy(error = ActivationFormError.Dates)
                ActivationResult.Overlaps -> activation.value = current.copy(error = ActivationFormError.Overlap)
            }
        }
    }

    fun requestDeactivate(item: ScheduleSummary) {
        if (item.phase != SchedulePhase.ACTIVE && item.phase != SchedulePhase.SCHEDULED) {
            return
        }
        pendingDeactivate.value = item
    }

    fun dismissDeactivate() {
        pendingDeactivate.value = null
    }

    fun confirmDeactivate() {
        val item = pendingDeactivate.value ?: return
        viewModelScope.launch {
            pendingDeactivate.value = null
            when (activations.deactivate(item.id)) {
                DeactivationResult.Deactivated -> message.value = ScheduleMessage.Deactivated
                DeactivationResult.NotFound -> message.value = ScheduleMessage.Missing
            }
        }
    }

    fun consumeMessage() {
        message.value = null
    }

    private suspend fun openActivation(scheduleId: Long, startsOn: LocalDate, previous: ActivationForm? = null) {
        when (val preview = activations.preview(scheduleId, startsOn)) {
            is ActivationPreview.Ready -> {
                val review = preview.review
                activation.value = ActivationForm(
                    scheduleId = scheduleId,
                    name = review.name,
                    mode = review.mode,
                    lengthDays = review.lengthDays,
                    startsOn = startsOn,
                    noEnd = previous?.noEnd ?: true,
                    endsOn = previous?.endsOn ?: startsOn,
                    error = null
                )
            }
            ActivationPreview.NotFound -> {
                activation.value = null
                message.value = ScheduleMessage.Missing
            }
            ActivationPreview.NoRevision -> activation.value = formOrBlank(scheduleId, startsOn, previous)
                ?.copy(error = ActivationFormError.NoCycle)
            ActivationPreview.NoPlacements -> activation.value = formOrBlank(scheduleId, startsOn, previous)
                ?.copy(error = ActivationFormError.Empty)
        }
    }

    private fun formOrBlank(
        scheduleId: Long,
        startsOn: LocalDate,
        previous: ActivationForm?
    ): ActivationForm? {
        val base = previous ?: return ActivationForm(
            scheduleId = scheduleId,
            name = "",
            mode = ScheduleCycleMode.WEEKLY,
            lengthDays = ScheduleCycleMode.WEEKLY_LENGTH_DAYS,
            startsOn = startsOn,
            noEnd = true,
            endsOn = startsOn
        )
        return base.copy(startsOn = startsOn)
    }

    private fun guardManage(): Boolean {
        if (ScheduleCatalogAccess.canManage(entitlements)) {
            return true
        }
        editor.value = null
        pendingDelete.value = null
        activation.value = null
        message.value = ScheduleMessage.ReadOnly
        return false
    }
}

internal object IdleScheduleActivations : ScheduleActivationStore {
    override suspend fun preview(scheduleId: Long, startsOn: LocalDate): ActivationPreview {
        return ActivationPreview.NotFound
    }

    override suspend fun activate(
        scheduleId: Long,
        startsOn: LocalDate,
        plannedEndsOn: LocalDate?
    ): ActivationResult = ActivationResult.ReadOnly

    override suspend fun deactivate(scheduleId: Long): DeactivationResult = DeactivationResult.NotFound

    override suspend fun releaseExpired() = Unit
}
