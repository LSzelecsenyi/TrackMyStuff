package app.mymusclemap.ui.plan

import app.mymusclemap.MainDispatcherRule
import app.mymusclemap.data.repository.ScheduleCatalogStore
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.schedule.ScheduleDeleteResult
import app.mymusclemap.domain.schedule.ScheduleMutation
import app.mymusclemap.domain.schedule.ScheduleSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ScheduleListViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun freeUserSeesTheListAndCannotChangeIt() = runTest {
        val store = FakeStore(listOf(ScheduleSummary(1, "Push", active = false, cycle = null)))
        val viewModel = ScheduleListViewModel(store, SelectiveFeatureEntitlements(emptySet()))
        assertEquals(listOf("Push"), viewModel.uiState.value.items.map { it.name })
        assertEquals(false, viewModel.uiState.value.canManage)
        viewModel.startCreate()
        viewModel.submitName("Legs")
        viewModel.duplicate(viewModel.uiState.value.items.single())
        viewModel.requestDelete(viewModel.uiState.value.items.single())
        assertTrue(store.creates.isEmpty())
        assertTrue(store.duplicates.isEmpty())
        assertTrue(store.deletes.isEmpty())
        assertEquals(ScheduleMessage.ReadOnly, viewModel.uiState.value.message)
    }

    @Test
    fun proUserCreatesAndCannotDeleteAnActiveScheduleFromTheList() = runTest {
        val store = FakeStore(listOf(ScheduleSummary(4, "Current", active = true, cycle = null)))
        val viewModel = ScheduleListViewModel(
            store,
            SelectiveFeatureEntitlements(setOf(AppFeature.AdvancedPlanning))
        )
        viewModel.startCreate()
        viewModel.submitName("Legs")
        assertEquals(listOf("Legs"), store.creates)
        viewModel.requestDelete(viewModel.uiState.value.items.single())
        assertTrue(store.deletes.isEmpty())
        assertEquals("Current", viewModel.uiState.value.blockedActive!!.name)
    }

    private class FakeStore(items: List<ScheduleSummary>) : ScheduleCatalogStore {
        val creates = mutableListOf<String>()
        val duplicates = mutableListOf<Long>()
        val deletes = mutableListOf<Long>()
        private val items = MutableStateFlow(items)

        override fun observe(): Flow<List<ScheduleSummary>> = items

        override suspend fun create(rawName: String): ScheduleMutation {
            creates += rawName
            return ScheduleMutation.Saved(9)
        }

        override suspend fun rename(id: Long, rawName: String): ScheduleMutation {
            return ScheduleMutation.Saved(id)
        }

        override suspend fun duplicate(id: Long): ScheduleMutation {
            duplicates += id
            return ScheduleMutation.Saved(10)
        }

        override suspend fun delete(id: Long): ScheduleDeleteResult {
            deletes += id
            return ScheduleDeleteResult.Deleted
        }
    }
}
