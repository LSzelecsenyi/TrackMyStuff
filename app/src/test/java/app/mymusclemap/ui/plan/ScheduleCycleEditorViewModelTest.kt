package app.mymusclemap.ui.plan

import app.mymusclemap.MainDispatcherRule
import app.mymusclemap.data.repository.CycleEditorDocument
import app.mymusclemap.data.repository.CycleEditorLoad
import app.mymusclemap.data.repository.CycleEditorSave
import app.mymusclemap.data.repository.ScheduleCycleStore
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.schedule.CycleDrafts
import app.mymusclemap.domain.workout.ScheduleCycleMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ScheduleCycleEditorViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun freeUserCanReadAndCannotSaveOrEdit() = runTest {
        val store = FakeCycles()
        val viewModel = ScheduleCycleEditorViewModel(
            scheduleId = 1,
            store = store,
            entitlements = SelectiveFeatureEntitlements(emptySet())
        )
        assertEquals("Push", viewModel.uiState.value.name)
        assertFalse(viewModel.uiState.value.canManage)
        viewModel.onNameChange("Legs")
        viewModel.selectMode(ScheduleCycleMode.AB)
        viewModel.save()
        assertTrue(store.saved.isEmpty())
        assertEquals("Push", viewModel.uiState.value.name)
        assertEquals(ScheduleCycleMode.WEEKLY, viewModel.uiState.value.draft.mode)
        assertEquals(CycleEditorMessage.ReadOnly, viewModel.uiState.value.message)
    }

    @Test
    fun proUserSavesAndAnActiveScheduleRefusesAGeometryChange() = runTest {
        val store = FakeCycles(active = true)
        val viewModel = ScheduleCycleEditorViewModel(
            scheduleId = 1,
            store = store,
            entitlements = SelectiveFeatureEntitlements(setOf(AppFeature.AdvancedPlanning))
        )
        viewModel.selectMode(ScheduleCycleMode.AB)
        assertTrue(viewModel.uiState.value.geometryBlocked)
        assertEquals(ScheduleCycleMode.WEEKLY, viewModel.uiState.value.draft.mode)
        viewModel.onNameChange("Legs")
        viewModel.save()
        assertEquals(listOf("Legs"), store.saved)
        assertEquals(ScheduleCycleMode.WEEKLY, store.modes.single())
    }

    private class FakeCycles(private val active: Boolean = false) : ScheduleCycleStore {
        val saved = mutableListOf<String>()
        val modes = mutableListOf<ScheduleCycleMode>()

        override suspend fun load(scheduleId: Long): CycleEditorLoad {
            return CycleEditorLoad.Ready(
                CycleEditorDocument(
                    scheduleId = scheduleId,
                    name = "Push",
                    active = active,
                    activationCount = if (active) 1 else 0,
                    openGeometry = null,
                    draft = CycleDrafts.emptyWeekly(),
                    templates = emptyList()
                )
            )
        }

        override suspend fun save(scheduleId: Long, rawName: String, draft: CycleDraft): CycleEditorSave {
            saved += rawName
            modes += draft.mode
            return CycleEditorSave.Saved
        }
    }
}
