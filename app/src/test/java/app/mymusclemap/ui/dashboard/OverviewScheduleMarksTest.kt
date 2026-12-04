package app.mymusclemap.ui.dashboard

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.MainDispatcherRule
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.data.repository.ActivationResult
import app.mymusclemap.data.repository.PlanCalendarRepository
import app.mymusclemap.data.repository.ScheduleActivationRepository
import app.mymusclemap.data.repository.ScheduleCatalogRepository
import app.mymusclemap.data.repository.ScheduleOccurrenceRepository
import app.mymusclemap.data.repository.SchedulingEntitlementReconciler
import app.mymusclemap.data.repository.SchedulingRepository
import app.mymusclemap.data.repository.WeightRepository
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.data.repository.WorkoutTemplateRepository
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.calendar.CalendarCell
import app.mymusclemap.domain.calendar.CalendarWorkoutMark
import app.mymusclemap.domain.calendar.MonthGridCalculator
import app.mymusclemap.domain.calendar.WeekCalendar
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.schedule.OccurrenceEditResult
import app.mymusclemap.domain.schedule.ProContinuityHistory
import app.mymusclemap.domain.schedule.RecurringOccurrenceTarget
import app.mymusclemap.domain.schedule.ScheduleMutation
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import app.mymusclemap.domain.workout.ScheduleStopReason
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OverviewScheduleMarksTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(Instant.parse("2026-04-09T12:00:00Z"), ZoneOffset.UTC)
    private val monday = LocalDate.of(2026, 4, 6)
    private val wednesday = LocalDate.of(2026, 4, 8)
    private val thursday = LocalDate.of(2026, 4, 9)
    private val friday = LocalDate.of(2026, 4, 10)
    private val nextMonday = LocalDate.of(2026, 4, 13)
    private var today = thursday

    @Test
    fun anEmptyDateStaysUnmarked() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push")))
            val cell = cell(dashboard(database), monday, CalendarWorkoutMark.None)
            assertNull(cell.progressLabel)
            assertEquals(0, cell.plannedWorkoutCount)
        } finally {
            database.close()
        }
    }

    @Test
    fun oneOutstandingScheduledWorkoutIsAnOutline() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push")))
            val viewModel = dashboard(database)
            val cell = cell(viewModel, thursday, CalendarWorkoutMark.Planned)
            assertNull(cell.progressLabel)
            val window = plan(database)
            assertEquals(window.days.getValue(thursday).mark, cell.workoutMark())
            assertEquals(0, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun oneCompletedScheduledWorkoutFillsTheDate() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single()
            finish(database, activation, slot.id, thursday, 11, "COMPLETED")
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Completed)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun anInProgressScheduledWorkoutStaysOutlined() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single()
            finish(database, activation, slot.id, thursday, 12, "IN_PROGRESS")
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Planned)
            assertEquals(1, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun threeScheduledWorkoutsWithNoneCompletedStayOutlinedWithoutACounter() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push", 3 to "Pull", 3 to "Legs")))
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Planned)
            assertEquals(3, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
            assertEquals("0/3", plan(database).days.getValue(thursday).counter)
            assertEquals(CalendarWorkoutMark.Planned, plan(database).days.getValue(thursday).mark)
        } finally {
            database.close()
        }
    }

    @Test
    fun oneOfThreeCompletedKeepsTheOutline() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push", 3 to "Pull", 3 to "Legs"))
            val activation = activate(database, schedule)
            finish(database, activation, database.schedulingDao().slotsForSchedule(schedule)[0].id, thursday, 21, "COMPLETED")
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Planned)
            assertEquals(2, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun twoOfThreeCompletedKeepTheOutline() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push", 3 to "Pull", 3 to "Legs"))
            val activation = activate(database, schedule)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            finish(database, activation, slots[0].id, thursday, 31, "COMPLETED")
            finish(database, activation, slots[1].id, thursday, 32, "COMPLETED")
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Planned)
            assertEquals(1, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun allThreeScheduledWorkoutsFillTheDate() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push", 3 to "Pull", 3 to "Legs"))
            val activation = activate(database, schedule)
            database.schedulingDao().slotsForSchedule(schedule).forEachIndexed { index, slot ->
                finish(database, activation, slot.id, thursday, 40L + index, "COMPLETED")
            }
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Completed)
            assertEquals(0, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun aCompletedUnscheduledWorkoutFillsADayWithNoPlan() = runTest {
        val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
            database.workoutSessionDao().insertSession(session(8, null, "COMPLETED", wednesday.toString(), "Push"))
            val cell = cell(dashboard(database), wednesday, CalendarWorkoutMark.Completed)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun anUnscheduledCompletionDoesNotFinishADifferentOccurrence() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push")))
            database.workoutSessionDao().insertSession(session(9, null, "COMPLETED", thursday.toString(), "Other"))
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Planned)
            assertEquals(1, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun twoSchedulesWithTheSameTemplateStayIndependent() = runTest {
        val database = open()
        try {
            val first = cycle(database, "Strength", listOf(3 to "Push"))
            val second = cycle(database, "Hypertrophy", listOf(3 to "Push"))
            val firstActivation = activate(database, first)
            activate(database, second)
            val viewModel = dashboard(database)
            assertEquals(2, cell(viewModel, thursday, CalendarWorkoutMark.Planned).plannedWorkoutCount)
            finish(database, firstActivation, database.schedulingDao().slotsForSchedule(first).single().id, thursday, 51, "COMPLETED")
            val partial = viewModel.uiState.first { state ->
                state.monthGrid.cells.any { it.date == thursday && it.plannedWorkoutCount == 1 }
            }.monthGrid.cells.first { it.date == thursday }
            assertEquals(CalendarWorkoutMark.Planned, partial.workoutMark())
            assertEquals(1, partial.plannedWorkoutCount)
            assertNull(partial.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun multipleSlotsInOneScheduleBothRemainOutstanding() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push", 3 to "Pull")))
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Planned)
            assertEquals(2, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun aManualWorkoutAndARecurringWorkoutOnTheSameDateBothCount() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push")))
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    id = 70,
                    scheduledDate = thursday.toString(),
                    originalScheduledDate = thursday.toString(),
                    templateId = 1,
                    templateName = "Push",
                    createdAt = 70
                )
            )
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Planned)
            assertEquals(2, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun aSkippedOccurrenceIsNotOutstanding() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push", 3 to "Pull", 3 to "Legs"))
            val activation = activate(database, schedule)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            finish(database, activation, slots[0].id, thursday, 81, "COMPLETED")
            finish(database, activation, slots[1].id, thursday, 82, "COMPLETED")
            finish(database, activation, slots[2].id, thursday, 83, null, cancelled = true)
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.Completed)
            assertEquals(0, cell.plannedWorkoutCount)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun aCancelledManualWorkoutIsNotOutstanding() = runTest {
        val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    scheduledDate = thursday.toString(),
                    originalScheduledDate = thursday.toString(),
                    templateId = 1,
                    templateName = "Push",
                    createdAt = 1,
                    cancelledAt = 5
                )
            )
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.None)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun anEntitlementSuspendedOccurrenceIsNotOutstanding() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single()
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    id = 90,
                    scheduledDate = thursday.toString(),
                    originalScheduledDate = thursday.toString(),
                    templateId = 1,
                    templateName = "Push",
                    createdAt = 90,
                    activationId = activation,
                    slotId = slot.id,
                    periodIndex = 0,
                    nominalDate = thursday.toString(),
                    entitlementSuspendedOn = thursday.toString()
                )
            )
            val cell = cell(dashboard(database), thursday, CalendarWorkoutMark.None)
            assertNull(cell.progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun deactivationKeepsThePastDateAndDropsTheFuture() = runTest {
        val database = open()
        try {
            today = friday
            val schedule = cycle(database, "Strength", listOf(0 to "Push"))
            activate(database, schedule)
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).deactivate(schedule)
            val viewModel = dashboard(database)
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, monday, CalendarWorkoutMark.Planned).workoutMark())
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, friday, CalendarWorkoutMark.None).workoutMark())
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, nextMonday, CalendarWorkoutMark.None).workoutMark())
        } finally {
            database.close()
        }
    }

    @Test
    fun naturalExpirationStopsFutureMarksAndKeepsThePast() = runTest {
        val database = open()
        try {
            today = monday
            val schedule = cycle(database, "Strength", listOf(0 to "Push"))
            activate(database, schedule, LocalDate.of(2026, 4, 8))
            today = friday
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).releaseExpired()
            assertEquals(ScheduleStopReason.COMPLETED.name, database.schedulingDao().getActivations().single().stopReason)
            val viewModel = dashboard(database)
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, monday, CalendarWorkoutMark.Planned).workoutMark())
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, friday, CalendarWorkoutMark.None).workoutMark())
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, nextMonday, CalendarWorkoutMark.None).workoutMark())
        } finally {
            database.close()
        }
    }

    @Test
    fun proExpirationHidesTheLivePlanAndKeepsThePast() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(0 to "Push"))
            activate(database, schedule)
            SchedulingEntitlementReconciler(
                database = database,
                clock = clock,
                sources = { EntitlementSources() },
                subscriptionEvidence = {
                    SubscriptionReconciliationEvidence(false, null, false, true, false)
                },
                continuity = { ProContinuityHistory.Unknown }
            ).reconcile()
            val viewModel = dashboard(database, SelectiveFeatureEntitlements(emptySet()))
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, monday, CalendarWorkoutMark.Planned).workoutMark())
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, thursday, CalendarWorkoutMark.None).workoutMark())
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, nextMonday, CalendarWorkoutMark.None).workoutMark())
        } finally {
            database.close()
        }
    }

    @Test
    fun aFreeAccountKeepsCompletedHistoryAndHidesTheLivePlan() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(0 to "Push", 3 to "Pull"))
            val activation = activate(database, schedule)
            finish(database, activation, database.schedulingDao().slotsForSchedule(schedule).first().id, monday, 33, "COMPLETED")
            database.workoutSessionDao().insertSession(session(34, null, "COMPLETED", wednesday.toString(), "Easy"))
            val viewModel = dashboard(database, SelectiveFeatureEntitlements(emptySet()))
            assertEquals(CalendarWorkoutMark.Completed, cell(viewModel, monday, CalendarWorkoutMark.Completed).workoutMark())
            assertEquals(CalendarWorkoutMark.Completed, cell(viewModel, wednesday, CalendarWorkoutMark.Completed).workoutMark())
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, thursday, CalendarWorkoutMark.None).workoutMark())
            assertNull(cell(viewModel, wednesday, CalendarWorkoutMark.Completed).progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun movingAnOccurrenceIntoADateOutlinesThatDate() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(2 to "Push"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val moved = ScheduleOccurrenceRepository(database, clock, dates(), OpenFeatureEntitlements)
                .moveRecurring(RecurringOccurrenceTarget(activation, slot, wednesday), thursday)
            assertTrue(moved is OccurrenceEditResult.Saved)
            val viewModel = dashboard(database)
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, wednesday, CalendarWorkoutMark.None).workoutMark())
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, thursday, CalendarWorkoutMark.Planned).workoutMark())
        } finally {
            database.close()
        }
    }

    @Test
    fun movingAnOccurrenceOutOfADateClearsThatDate() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            ScheduleOccurrenceRepository(database, clock, dates(), OpenFeatureEntitlements)
                .moveRecurring(RecurringOccurrenceTarget(activation, slot, thursday), friday)
            val viewModel = dashboard(database)
            assertEquals(CalendarWorkoutMark.None, cell(viewModel, thursday, CalendarWorkoutMark.None).workoutMark())
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, friday, CalendarWorkoutMark.Planned).workoutMark())
        } finally {
            database.close()
        }
    }

    @Test
    fun completingALinkedSessionUpdatesTheOverviewMark() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", listOf(3 to "Push"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val saved = ScheduleOccurrenceRepository(database, clock, dates(), OpenFeatureEntitlements)
                .prepareRecurringStart(RecurringOccurrenceTarget(activation, slot, thursday)) as OccurrenceEditResult.Saved
            val viewModel = dashboard(database)
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, thursday, CalendarWorkoutMark.Planned).workoutMark())
            val running = session(101, saved.id, "IN_PROGRESS", thursday.toString(), "Push")
            database.workoutSessionDao().insertSession(running)
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, thursday, CalendarWorkoutMark.Planned).workoutMark())
            database.workoutSessionDao().updateSession(running.copy(status = "COMPLETED", finishedAt = 20, activeLock = null))
            val filled = cell(viewModel, thursday, CalendarWorkoutMark.Completed)
            assertNull(filled.progressLabel)
            assertEquals(101L, plan(database).rows.getValue(thursday).single().sessionId)
            assertEquals(101L, database.workoutSessionDao().getSessionIdByScheduledWorkoutId(saved.id))
        } finally {
            database.close()
        }
    }

    @Test
    fun theVisibleWeekUsesTheSharedMarks() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push")))
            val viewModel = dashboard(database)
            WeekCalendar.dates(monday).forEach { date ->
                val expected = if (date == thursday) CalendarWorkoutMark.Planned else CalendarWorkoutMark.None
                val shown = cell(viewModel, date, expected)
                assertEquals(expected, shown.workoutMark())
                assertNull(shown.progressLabel)
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun monthNavigationReloadsTheVisibleGrid() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push")))
            val viewModel = dashboard(database)
            cell(viewModel, thursday, CalendarWorkoutMark.Planned)
            viewModel.onNextMonth()
            viewModel.uiState.first { it.displayedMonth == YearMonth.of(2026, 5) }
            viewModel.onPreviousMonth()
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, thursday, CalendarWorkoutMark.Planned).workoutMark())
        } finally {
            database.close()
        }
    }

    @Test
    fun decemberAndJanuaryKeepMarksAcrossTheYearBoundary() = runTest {
        val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
            val december = LocalDate.of(2026, 12, 31)
            val january = LocalDate.of(2027, 1, 1)
            database.scheduledWorkoutDao().insert(manual(120, december))
            database.scheduledWorkoutDao().insert(manual(121, january))
            val viewModel = dashboard(database)
            viewModel.showMonth(YearMonth.of(2026, 12))
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, december, CalendarWorkoutMark.Planned).workoutMark())
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, january, CalendarWorkoutMark.Planned).workoutMark())
            viewModel.showMonth(YearMonth.of(2027, 1))
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, december, CalendarWorkoutMark.Planned).workoutMark())
            assertEquals(CalendarWorkoutMark.Planned, cell(viewModel, january, CalendarWorkoutMark.Planned).workoutMark())
            assertNull(cell(viewModel, january, CalendarWorkoutMark.Planned).progressLabel)
        } finally {
            database.close()
        }
    }

    @Test
    fun browsingTheOverviewWritesNoOccurrences() = runTest {
        val database = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push")))
            val before = stored(database)
            val viewModel = dashboard(database)
            cell(viewModel, thursday, CalendarWorkoutMark.Planned)
            viewModel.onNextMonth()
            viewModel.onPreviousMonth()
            viewModel.showMonth(YearMonth.of(2026, 12))
            viewModel.showMonth(YearMonth.of(2027, 1))
            viewModel.showMonth(YearMonth.from(thursday))
            cell(viewModel, thursday, CalendarWorkoutMark.Planned)
            assertEquals(0, before)
            assertEquals(before, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun anotherAccountDoesNotSeeThisOverview() = runTest {
        val database = open()
        val other = open()
        try {
            activate(database, cycle(database, "Strength", listOf(3 to "Push")))
            val here = dashboard(database)
            val there = dashboard(other)
            assertEquals(CalendarWorkoutMark.Planned, cell(here, thursday, CalendarWorkoutMark.Planned).workoutMark())
            assertEquals(CalendarWorkoutMark.None, cell(there, thursday, CalendarWorkoutMark.None).workoutMark())
        } finally {
            database.close()
            other.close()
        }
    }

    private suspend fun cell(
        viewModel: DashboardViewModel,
        date: LocalDate,
        mark: CalendarWorkoutMark
    ): CalendarCell {
        return viewModel.uiState.first { state ->
            state.monthGrid.cells.any { it.date == date && it.markOverride == mark }
        }.monthGrid.cells.first { it.date == date }
    }

    private suspend fun plan(database: WeightDatabase) = PlanCalendarRepository(
        SchedulingRepository(database.schedulingDao()),
        database.workoutSessionDao()
    ).observe(
        MonthGridCalculator.gridStart(YearMonth.from(today)),
        MonthGridCalculator.gridEnd(YearMonth.from(today)),
        today,
        SchedulingAccess(canActivelySchedule = true)
    ).first()

    private fun dashboard(
        database: WeightDatabase,
        entitlements: FeatureEntitlements = OpenFeatureEntitlements
    ): DashboardViewModel {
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
            scheduledWorkoutRepository = app.mymusclemap.data.repository.ScheduledWorkoutRepository(
                database.scheduledWorkoutDao(),
                database.workoutTemplateDao(),
                database.workoutSessionDao(),
                clock
            ),
            templateRepository = WorkoutTemplateRepository(
                database.workoutTemplateDao(),
                database.exerciseDao(),
                clock,
                database.workoutSessionDao(),
                database.scheduledWorkoutDao()
            ),
            entitlements = entitlements,
            planCalendar = PlanCalendarRepository(
                SchedulingRepository(database.schedulingDao()),
                database.workoutSessionDao()
            )
        )
    }

    private suspend fun stored(database: WeightDatabase) =
        database.schedulingDao().observeTouching("2000-01-01", "2099-12-31").first().size

    private suspend fun activate(database: WeightDatabase, scheduleId: Long, plannedEnd: LocalDate? = null): Long {
        val result = ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements)
            .activate(scheduleId, monday, plannedEnd)
        return (result as ActivationResult.Activated).id
    }

    private suspend fun cycle(database: WeightDatabase, name: String, days: List<Pair<Int, String>>): Long {
        val id = (ScheduleCatalogRepository(database, clock).create(name) as ScheduleMutation.Saved).id
        if (database.workoutTemplateDao().getById(1) == null) {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
        }
        val revision = database.schedulingDao().insertRevision(
            WorkoutScheduleRevisionEntity(
                scheduleId = id,
                effectiveFrom = monday.toString(),
                cycleMode = "WEEKLY",
                cycleLengthDays = 7
            )
        )
        days.forEachIndexed { index, (day, templateName) ->
            val slot = database.schedulingDao().insertSlot(WorkoutScheduleSlotEntity(scheduleId = id, createdAt = 1))
            database.schedulingDao().insertPlacement(
                WorkoutSchedulePlacementEntity(
                    revisionId = revision,
                    slotId = slot,
                    dayIndex = day,
                    position = index,
                    templateId = 1,
                    templateName = templateName
                )
            )
        }
        return id
    }

    private suspend fun finish(
        database: WeightDatabase,
        activationId: Long,
        slotId: Long,
        date: LocalDate,
        workoutId: Long,
        status: String?,
        cancelled: Boolean = false
    ) {
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = workoutId,
                scheduledDate = date.toString(),
                originalScheduledDate = date.toString(),
                templateId = 1,
                templateName = "Push",
                createdAt = workoutId,
                cancelledAt = if (cancelled) 1L else null,
                activationId = activationId,
                slotId = slotId,
                periodIndex = 0,
                nominalDate = date.toString()
            )
        )
        if (status != null) {
            database.workoutSessionDao().insertSession(session(workoutId, workoutId, status, date.toString(), "Push"))
        }
    }

    private fun manual(id: Long, date: LocalDate) = ScheduledWorkoutEntity(
        id = id,
        scheduledDate = date.toString(),
        originalScheduledDate = date.toString(),
        templateId = 1,
        templateName = "Push",
        createdAt = id
    )

    private fun session(
        id: Long,
        scheduledWorkoutId: Long?,
        status: String,
        date: String,
        name: String
    ) = WorkoutSessionEntity(
        id = id,
        templateId = 1,
        templateName = name,
        status = status,
        workoutDate = date,
        startedAt = 10,
        finishedAt = if (status == "COMPLETED") 20 else null,
        abandonedAt = null,
        notes = null,
        bodyWeightKg = null,
        bodyWeightSource = "UNKNOWN",
        bodyWeightSourceDate = null,
        createdAt = 10,
        updatedAt = 20,
        activeLock = if (status == "IN_PROGRESS") 1 else null,
        scheduledWorkoutId = scheduledWorkoutId,
        clientWorkoutId = "overview-$id"
    )

    private fun dates(): DateProvider {
        return object : DateProvider {
            override fun today(): LocalDate = today
            override fun now(): LocalDateTime = today.atStartOfDay()
            override fun observeToday() = flowOf(today)
        }
    }

    private fun open(): WeightDatabase {
        return Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
    }
}
