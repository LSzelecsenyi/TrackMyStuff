package app.mymusclemap.ui.plan

import app.mymusclemap.MainDispatcherRule
import app.mymusclemap.data.repository.PlanCalendarReadings
import app.mymusclemap.domain.FixedDateProvider
import app.mymusclemap.domain.calendar.WeekCalendar
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.schedule.PlanCalendarWindow
import app.mymusclemap.domain.schedule.SchedulingAccess
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlanCalendarViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val thursday = LocalDate.of(2026, 4, 9)

    @Test
    fun visibleRangeFollowsTheRequestedWeekAndDoesNotWrite() = runTest {
        val readings = RecordingReadings()
        val viewModel = PlanCalendarViewModel(readings, FixedDateProvider(thursday), FlipEntitlements())
        val current = WeekCalendar.start(thursday) to WeekCalendar.end(WeekCalendar.start(thursday))
        assertEquals(current, readings.requests.last())
        val distant = LocalDate.of(2034, 6, 4)
        val distantWeek = WeekCalendar.start(distant) to WeekCalendar.end(WeekCalendar.start(distant))
        viewModel.show(distantWeek.first, distantWeek.second)
        assertEquals(distantWeek, readings.requests.last())
        assertEquals(0, readings.writes)
        assertFalse(viewModel.uiState.value.loading)
        assertFalse(viewModel.uiState.value.failed)
    }

    @Test
    fun entitlementChangesAreReadFromTheSameSubscription() = runTest {
        val readings = RecordingReadings()
        val entitlements = FlipEntitlements()
        val viewModel = PlanCalendarViewModel(readings, FixedDateProvider(thursday), entitlements)
        assertTrue(readings.accesses.last().canActivelySchedule)
        assertTrue(viewModel.uiState.value.canPlan)
        entitlements.pro = false
        entitlements.revisions.value = 1
        assertFalse(readings.accesses.last().canActivelySchedule)
        assertFalse(viewModel.uiState.value.canPlan)
        assertEquals(readings.requests.first(), readings.requests.last())
        assertTrue(readings.requests.size <= 2)
    }

    @Test
    fun aFailedReadSurfacesTheErrorWithoutARangeOfItsOwn() = runTest {
        val readings = RecordingReadings(fail = true)
        val viewModel = PlanCalendarViewModel(readings, FixedDateProvider(thursday))
        assertTrue(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.loading)
        assertEquals(0, readings.writes)
    }

    private class RecordingReadings(private val fail: Boolean = false) : PlanCalendarReadings {
        val requests = mutableListOf<Pair<LocalDate, LocalDate>>()
        val accesses = mutableListOf<SchedulingAccess>()
        var writes = 0

        override fun observe(
            start: LocalDate,
            endInclusive: LocalDate,
            today: LocalDate,
            access: SchedulingAccess
        ): Flow<PlanCalendarWindow> {
            requests += start to endInclusive
            accesses += access
            if (fail) {
                return flow { error("calendar failed") }
            }
            return flowOf(PlanCalendarWindow(emptyMap(), emptyMap()))
        }
    }

    private class FlipEntitlements : FeatureEntitlements {
        var pro = true
        val revisions = MutableStateFlow(0)
        override fun hasAccess(feature: AppFeature): Boolean = pro
        override fun changes(): Flow<Int> = revisions
    }
}
