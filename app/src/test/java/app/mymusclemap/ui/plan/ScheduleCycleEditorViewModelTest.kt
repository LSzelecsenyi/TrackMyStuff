package app.mymusclemap.ui.plan

import app.mymusclemap.MainDispatcherRule
import app.mymusclemap.data.repository.CycleTemplateOption
import app.mymusclemap.data.repository.CycleEditorDocument
import app.mymusclemap.data.repository.CycleEditorLoad
import app.mymusclemap.data.repository.CycleEditorSave
import app.mymusclemap.data.repository.ScheduleCycleStore
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.FeatureEntitlements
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

    @Test
    fun activeCycleSaveWaitsForConfirmationAndCancelKeepsTheDraft() = runTest {
        val store = FakeCycles(active = true, templates = listOf(CycleTemplateOption(2, "Pull")))
        val viewModel = ScheduleCycleEditorViewModel(
            scheduleId = 1,
            store = store,
            entitlements = SelectiveFeatureEntitlements(setOf(AppFeature.AdvancedPlanning))
        )
        viewModel.startAdd(5)
        viewModel.pickTemplate(2)
        viewModel.save()
        assertTrue(store.saved.isEmpty())
        assertTrue(viewModel.uiState.value.confirmActiveUpdate)
        assertEquals(listOf("Pull"), viewModel.uiState.value.draft.onDay(5).map { it.templateName })
        viewModel.dismissActiveUpdate()
        assertFalse(viewModel.uiState.value.confirmActiveUpdate)
        assertEquals(listOf("Pull"), viewModel.uiState.value.draft.onDay(5).map { it.templateName })
        assertTrue(viewModel.uiState.value.dirty)
        viewModel.save()
        viewModel.confirmActiveUpdate()
        assertEquals(listOf("Push"), store.saved)
        assertEquals(5, store.drafts.single().onDay(5).single().dayIndex)
        assertFalse(viewModel.uiState.value.dirty)
    }

    @Test
    fun losingProDuringConfirmationRejectsTheUpdateAndKeepsTheDraft() = runTest {
        val access = MutableAccess(true)
        val store = FakeCycles(active = true, templates = listOf(CycleTemplateOption(2, "Pull")))
        val viewModel = ScheduleCycleEditorViewModel(
            scheduleId = 1,
            store = store,
            entitlements = access
        )
        viewModel.startAdd(5)
        viewModel.pickTemplate(2)
        viewModel.save()
        access.allowed = false
        viewModel.confirmActiveUpdate()
        assertTrue(store.saved.isEmpty())
        assertFalse(viewModel.uiState.value.confirmActiveUpdate)
        assertEquals(CycleEditorMessage.ReadOnly, viewModel.uiState.value.message)
        assertEquals(listOf("Pull"), viewModel.uiState.value.draft.onDay(5).map { it.templateName })
    }

    private class MutableAccess(var allowed: Boolean) : FeatureEntitlements {
        override fun hasAccess(feature: AppFeature): Boolean = allowed
    }

    private class FakeCycles(
        private val active: Boolean = false,
        private val templates: List<CycleTemplateOption> = emptyList()
    ) : ScheduleCycleStore {
        val saved = mutableListOf<String>()
        val modes = mutableListOf<ScheduleCycleMode>()
        val drafts = mutableListOf<CycleDraft>()

        override suspend fun load(scheduleId: Long): CycleEditorLoad {
            return CycleEditorLoad.Ready(
                CycleEditorDocument(
                    scheduleId = scheduleId,
                    name = "Push",
                    active = active,
                    activationCount = if (active) 1 else 0,
                    openGeometry = null,
                    draft = CycleDrafts.emptyWeekly(),
                    templates = templates
                )
            )
        }

        override suspend fun save(scheduleId: Long, rawName: String, draft: CycleDraft): CycleEditorSave {
            saved += rawName
            modes += draft.mode
            drafts += draft
            return CycleEditorSave.Saved
        }
    }
}
