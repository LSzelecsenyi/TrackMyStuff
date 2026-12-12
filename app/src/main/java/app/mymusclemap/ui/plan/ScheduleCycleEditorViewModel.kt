package app.mymusclemap.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mymusclemap.data.repository.CycleEditorLoad
import app.mymusclemap.data.repository.CycleEditorSave
import app.mymusclemap.data.repository.CycleTemplateOption
import app.mymusclemap.data.repository.ScheduleCycleStore
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.schedule.CycleDrafts
import app.mymusclemap.domain.schedule.CycleEdit
import app.mymusclemap.domain.schedule.ScheduleCatalogAccess
import app.mymusclemap.domain.schedule.ScheduleNameError
import app.mymusclemap.domain.workout.ScheduleCycleMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CycleEditorUiState(
    val loading: Boolean = true,
    val missing: Boolean = false,
    val canManage: Boolean = false,
    val active: Boolean = false,
    val name: String = "",
    val draft: CycleDraft = CycleDrafts.emptyWeekly(),
    val templates: List<CycleTemplateOption> = emptyList(),
    val nameError: ScheduleNameError? = null,
    val picker: CyclePicker? = null,
    val showingWeekB: Boolean = false,
    val confirmLeave: Boolean = false,
    val confirmTruncate: Boolean = false,
    val truncateSlots: Int = 0,
    val confirmWeekReplace: Boolean = false,
    val confirmActiveUpdate: Boolean = false,
    val geometryBlocked: Boolean = false,
    val message: CycleEditorMessage? = null,
    val close: Boolean = false,
    val dirty: Boolean = false
)

sealed interface CyclePicker {
    data class Add(val dayIndex: Int) : CyclePicker
    data class Replace(val key: Long) : CyclePicker
}

sealed interface CycleEditorMessage {
    data object Saved : CycleEditorMessage
    data object ReadOnly : CycleEditorMessage
    data object Missing : CycleEditorMessage
}

class ScheduleCycleEditorViewModel(
    private val scheduleId: Long,
    private val store: ScheduleCycleStore,
    private val entitlements: FeatureEntitlements = OpenFeatureEntitlements
) : ViewModel() {
    private val state = MutableStateFlow(
        CycleEditorUiState(canManage = ScheduleCatalogAccess.canManage(entitlements))
    )
    private var savedName: String = ""
    private var savedDraft: CycleDraft = CycleDrafts.emptyWeekly()
    private var nextKey: Long = -1
    private var pendingDraft: CycleDraft? = null
    private var pendingKey: Long = -1

    val uiState: StateFlow<CycleEditorUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            entitlements.changes().collect {
                state.update { current ->
                    current.copy(canManage = ScheduleCatalogAccess.canManage(entitlements))
                }
            }
        }
        viewModelScope.launch { reload() }
    }

    fun onNameChange(value: String) {
        if (!guardManage()) {
            return
        }
        state.update { it.copy(name = value, nameError = null, dirty = dirty(value, it.draft)) }
    }

    fun selectMode(mode: ScheduleCycleMode) {
        if (!guardManage()) {
            return
        }
        val current = state.value
        if (current.active && mode != current.draft.mode) {
            state.update { it.copy(geometryBlocked = true) }
            return
        }
        apply(CycleDrafts.changeMode(current.draft, mode, nextKey, confirmTruncate = false))
    }

    fun stepLength(delta: Int) {
        if (!guardManage()) {
            return
        }
        val current = state.value
        if (current.draft.mode != ScheduleCycleMode.CUSTOM) {
            return
        }
        if (current.active) {
            state.update { it.copy(geometryBlocked = true) }
            return
        }
        apply(
            CycleDrafts.resize(
                current.draft,
                current.draft.lengthDays + delta,
                nextKey,
                confirmTruncate = false
            )
        )
    }

    fun showWeekB(weekB: Boolean) {
        state.update { it.copy(showingWeekB = weekB) }
    }

    fun copyWeekAToB() {
        if (!guardManage()) {
            return
        }
        apply(CycleDrafts.copyWeekAToB(state.value.draft, nextKey, confirmReplace = false))
    }

    fun startAdd(dayIndex: Int) {
        if (!guardManage()) {
            return
        }
        state.update { it.copy(picker = CyclePicker.Add(dayIndex)) }
    }

    fun startReplace(key: Long) {
        if (!guardManage()) {
            return
        }
        state.update { it.copy(picker = CyclePicker.Replace(key)) }
    }

    fun dismissPicker() {
        state.update { it.copy(picker = null) }
    }

    fun pickTemplate(templateId: Long) {
        if (!guardManage()) {
            return
        }
        val template = state.value.templates.firstOrNull { it.id == templateId } ?: return
        val picker = state.value.picker ?: return
        val edit = when (picker) {
            is CyclePicker.Add -> CycleDrafts.addWorkout(
                state.value.draft,
                picker.dayIndex,
                template.id,
                template.name,
                nextKey
            )
            is CyclePicker.Replace -> CycleDrafts.replaceTemplate(
                state.value.draft,
                picker.key,
                template.id,
                template.name,
                nextKey
            )
        }
        state.update { it.copy(picker = null) }
        apply(edit)
    }

    fun remove(key: Long) {
        if (!guardManage()) {
            return
        }
        apply(CycleDrafts.remove(state.value.draft, key, nextKey))
    }

    fun move(key: Long, direction: Int) {
        if (!guardManage()) {
            return
        }
        apply(CycleDrafts.moveInDay(state.value.draft, key, direction, nextKey))
    }

    fun moveDay(key: Long, dayIndex: Int) {
        if (!guardManage()) {
            return
        }
        apply(CycleDrafts.moveToDay(state.value.draft, key, dayIndex, nextKey))
    }

    fun save() {
        if (!guardManage()) {
            return
        }
        val current = state.value
        if (current.active && current.draft != savedDraft) {
            state.update { it.copy(confirmActiveUpdate = true) }
            return
        }
        persist()
    }

    fun confirmActiveUpdate() {
        if (!state.value.confirmActiveUpdate) {
            return
        }
        if (!canManage()) {
            state.update {
                it.copy(
                    confirmActiveUpdate = false,
                    canManage = false,
                    message = CycleEditorMessage.ReadOnly,
                    picker = null
                )
            }
            return
        }
        state.update { it.copy(confirmActiveUpdate = false) }
        persist()
    }

    fun dismissActiveUpdate() {
        state.update { it.copy(confirmActiveUpdate = false) }
    }

    private fun persist() {
        val current = state.value
        viewModelScope.launch {
            when (val result = store.save(scheduleId, current.name, current.draft)) {
                CycleEditorSave.Saved -> {
                    state.update { it.copy(message = CycleEditorMessage.Saved, close = true, dirty = false) }
                }
                CycleEditorSave.NotFound -> state.update {
                    it.copy(missing = true, message = CycleEditorMessage.Missing)
                }
                CycleEditorSave.GeometryBlocked -> state.update { it.copy(geometryBlocked = true) }
                CycleEditorSave.InvalidCycle -> Unit
                CycleEditorSave.ReadOnly -> state.update {
                    it.copy(canManage = false, message = CycleEditorMessage.ReadOnly, picker = null)
                }
                is CycleEditorSave.InvalidName -> state.update { it.copy(nameError = result.error) }
            }
        }
    }

    fun requestClose() {
        if (state.value.dirty && state.value.canManage) {
            state.update { it.copy(confirmLeave = true) }
        } else {
            state.update { it.copy(close = true) }
        }
    }

    fun confirmLeave() {
        state.update { it.copy(confirmLeave = false, close = true) }
    }

    fun dismissLeave() {
        state.update { it.copy(confirmLeave = false) }
    }

    fun confirmTruncate() {
        val pending = pendingDraft ?: return
        nextKey = pendingKey
        pendingDraft = null
        publish(pending)
        state.update { it.copy(confirmTruncate = false) }
    }

    fun dismissTruncate() {
        pendingDraft = null
        state.update { it.copy(confirmTruncate = false) }
    }

    fun confirmWeekReplace() {
        val pending = pendingDraft ?: return
        nextKey = pendingKey
        pendingDraft = null
        publish(pending)
        state.update { it.copy(confirmWeekReplace = false) }
    }

    fun dismissWeekReplace() {
        pendingDraft = null
        state.update { it.copy(confirmWeekReplace = false) }
    }

    fun dismissGeometry() {
        state.update { it.copy(geometryBlocked = false) }
    }

    fun consumeMessage() {
        state.update { it.copy(message = null) }
    }

    private suspend fun reload() {
        when (val loaded = store.load(scheduleId)) {
            CycleEditorLoad.NotFound -> state.update {
                it.copy(loading = false, missing = true, canManage = canManage())
            }
            is CycleEditorLoad.Ready -> {
                val document = loaded.document
                savedName = document.name
                savedDraft = document.draft
                nextKey = -1
                state.update {
                    it.copy(
                        loading = false,
                        missing = false,
                        canManage = canManage(),
                        active = document.active,
                        name = document.name,
                        draft = document.draft,
                        templates = document.templates,
                        dirty = false
                    )
                }
            }
        }
    }

    private fun apply(edit: CycleEdit) {
        when (edit) {
            is CycleEdit.Updated -> {
                nextKey = edit.nextKey
                publish(edit.draft)
            }
            is CycleEdit.ConfirmTruncate -> {
                pendingDraft = edit.pending
                pendingKey = edit.nextKey
                state.update { it.copy(confirmTruncate = true, truncateSlots = edit.droppedSlots) }
            }
            is CycleEdit.ConfirmWeekReplace -> {
                pendingDraft = edit.pending
                pendingKey = edit.nextKey
                state.update { it.copy(confirmWeekReplace = true) }
            }
            CycleEdit.Unchanged -> Unit
            CycleEdit.InvalidLength -> Unit
        }
    }

    private fun publish(draft: CycleDraft) {
        state.update { current ->
            current.copy(draft = draft, dirty = dirty(current.name, draft), nameError = null)
        }
    }

    private fun dirty(name: String, draft: CycleDraft): Boolean {
        return name != savedName || draft != savedDraft
    }

    private fun guardManage(): Boolean {
        if (canManage()) {
            return true
        }
        state.update { it.copy(canManage = false, message = CycleEditorMessage.ReadOnly, picker = null) }
        return false
    }

    private fun canManage(): Boolean = ScheduleCatalogAccess.canManage(entitlements)
}
