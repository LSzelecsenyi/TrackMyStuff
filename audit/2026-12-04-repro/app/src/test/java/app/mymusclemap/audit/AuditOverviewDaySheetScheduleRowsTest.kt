package app.mymusclemap.audit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.MainDispatcherRule
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.data.repository.ActivationResult
import app.mymusclemap.data.repository.PlanCalendarRepository
import app.mymusclemap.data.repository.ScheduleActivationRepository
import app.mymusclemap.data.repository.ScheduleCatalogRepository
import app.mymusclemap.data.repository.ScheduleOccurrenceRepository
import app.mymusclemap.data.repository.ScheduledWorkoutRepository
import app.mymusclemap.data.repository.SchedulingRepository
import app.mymusclemap.data.repository.WeightRepository
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.data.repository.WorkoutTemplateRepository
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.calendar.MonthGridCalculator
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.OccurrenceEditResult
import app.mymusclemap.domain.schedule.RecurringOccurrenceTarget
import app.mymusclemap.domain.schedule.ScheduleMutation
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.workout.RescheduleWorkoutResult
import app.mymusclemap.domain.workout.ScheduledStatusLabel
import app.mymusclemap.domain.workout.ScheduledWorkoutUiLogic
import app.mymusclemap.ui.components.UserMessage
import app.mymusclemap.ui.dashboard.DashboardViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * AUDIT REPRO. The Overview day sheet reads scheduled_workouts through
 * ScheduledWorkoutDao, whose shared filter only excludes cancelled rows and whose
 * row type has no entitlementSuspendedOn / activationId. The Plan calendar reads the
 * projection, which drops suspended rows and handles recurring rows.
 */
@RunWith(RobolectricTestRunner::class)
class AuditOverviewDaySheetScheduleRowsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(Instant.parse("2026-04-09T12:00:00Z"), ZoneOffset.UTC)
    private val monday = LocalDate.of(2026, 4, 6)
    private val thursday = LocalDate.of(2026, 4, 9)
    private val friday = LocalDate.of(2026, 4, 10)
    private val saturday = LocalDate.of(2026, 4, 11)
    private val today = thursday
    private lateinit var database: WeightDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun suspendedManualWorkoutIsOfferedAsStartablePlannedRowInOverviewDaySheet() = runTest {
        database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = 30,
                scheduledDate = thursday.toString(),
                originalScheduledDate = thursday.toString(),
                templateId = 1,
                templateName = "Push",
                createdAt = 30,
                entitlementSuspendedOn = thursday.toString()
            )
        )

        assertTrue("Plan calendar hides the suspended row", plan().rows[thursday].orEmpty().isEmpty())

        val viewModel = dashboard()
        viewModel.selectDay(thursday)
        val sheet = viewModel.uiState.first { state -> state.daySheet?.scheduledWorkouts?.isNotEmpty() == true }.daySheet!!
        val row = sheet.scheduledWorkouts.single()
        assertEquals(30L, row.id)
        val actions = ScheduledWorkoutUiLogic.actions(row, today)
        assertEquals(ScheduledStatusLabel.PLANNED, actions.status)
        assertTrue(actions.canStart)
        assertTrue(actions.canReschedule)
        assertTrue(actions.canUnschedule)

        viewModel.startScheduled(30)
        val message = viewModel.uiState.first { it.userMessage != null }.userMessage
        assertEquals("start fails with 'The workout plan could not be found.'", UserMessage.ScheduleTemplateNotFound, message)
        assertNull(database.workoutSessionDao().getInProgress())
        assertEquals(RescheduleWorkoutResult.NotFound, scheduled().reschedule(30, saturday))
    }

    @Test
    fun movedRecurringOccurrenceInOverviewDaySheetCannotBeRescheduledThere() = runTest {
        val schedule = cycle()
        val activation = (ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements)
            .activate(schedule, monday, null) as ActivationResult.Activated).id
        val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
        val moved = ScheduleOccurrenceRepository(database, clock, dates(), OpenFeatureEntitlements)
            .moveRecurring(RecurringOccurrenceTarget(activation, slot, thursday), friday)
        val movedId = (moved as OccurrenceEditResult.Saved).id

        val viewModel = dashboard()
        viewModel.selectDay(friday)
        val sheet = viewModel.uiState.first { state -> state.daySheet?.scheduledWorkouts?.isNotEmpty() == true }.daySheet!!
        val row = sheet.scheduledWorkouts.single()
        assertEquals(movedId, row.id)
        assertTrue(ScheduledWorkoutUiLogic.actions(row, today).canReschedule)

        viewModel.openReschedule(row)
        viewModel.confirmReschedule(saturday)
        val error = viewModel.uiState.first { it.scheduleActionError != null }.scheduleActionError
        assertEquals(UserMessage.ScheduleTemplateNotFound, error)
        assertEquals(RescheduleWorkoutResult.NotFound, scheduled().reschedule(movedId, saturday))
        assertEquals(friday.toString(), database.scheduledWorkoutDao().getEntity(movedId)!!.scheduledDate)
    }

    private fun scheduled() = ScheduledWorkoutRepository(
        database.scheduledWorkoutDao(),
        database.workoutTemplateDao(),
        database.workoutSessionDao(),
        clock
    )

    private suspend fun plan() = PlanCalendarRepository(
        SchedulingRepository(database.schedulingDao()),
        database.workoutSessionDao()
    ).observe(
        MonthGridCalculator.gridStart(YearMonth.from(today)),
        MonthGridCalculator.gridEnd(YearMonth.from(today)),
        today,
        SchedulingAccess(canActivelySchedule = true)
    ).first()

    private suspend fun cycle(): Long {
        val id = (ScheduleCatalogRepository(database, clock).create("Strength") as ScheduleMutation.Saved).id
        database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
        val revision = database.schedulingDao().insertRevision(
            WorkoutScheduleRevisionEntity(scheduleId = id, effectiveFrom = monday.toString(), cycleMode = "WEEKLY", cycleLengthDays = 7)
        )
        val slot = database.schedulingDao().insertSlot(WorkoutScheduleSlotEntity(scheduleId = id, createdAt = 1))
        database.schedulingDao().insertPlacement(
            WorkoutSchedulePlacementEntity(revisionId = revision, slotId = slot, dayIndex = 3, position = 0, templateId = 1, templateName = "Push")
        )
        return id
    }

    private fun dashboard(): DashboardViewModel {
        val weights = WeightRepository(database.weightMeasurementDao(), clock)
        return DashboardViewModel(
            repository = weights,
            sessionRepository = WorkoutSessionRepository(
                database.workoutSessionDao(),
                database.workoutTemplateDao(),
                database.exerciseDao(),
                weights,
                clock,
                dates()
            ),
            dateProvider = dates(),
            scheduledWorkoutRepository = scheduled(),
            templateRepository = WorkoutTemplateRepository(
                database.workoutTemplateDao(),
                database.exerciseDao(),
                clock,
                database.workoutSessionDao(),
                database.scheduledWorkoutDao()
            ),
            entitlements = OpenFeatureEntitlements,
            planCalendar = PlanCalendarRepository(
                SchedulingRepository(database.schedulingDao()),
                database.workoutSessionDao()
            )
        )
    }

    private fun dates(): DateProvider {
        return object : DateProvider {
            override fun today(): LocalDate = today
            override fun now(): LocalDateTime = today.atStartOfDay()
            override fun observeToday() = flowOf(today)
        }
    }
}
