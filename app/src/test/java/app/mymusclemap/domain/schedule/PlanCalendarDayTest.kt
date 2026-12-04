package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.calendar.CalendarCell
import app.mymusclemap.domain.calendar.CalendarWorkoutMark
import app.mymusclemap.domain.calendar.MonthGridCalculator
import app.mymusclemap.domain.calendar.WeekCalendar
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.domain.workout.SessionStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlanCalendarDayTest {
    private val monday = LocalDate.of(2026, 4, 6)
    private val thursday = LocalDate.of(2026, 4, 9)

    @Test
    fun weeksStartOnMondayAndTheNextPageIsTheNextMonday() {
        assertEquals(DayOfWeek.MONDAY, WeekCalendar.start(thursday).dayOfWeek)
        assertEquals(monday, PlanCalendarRange.weekStart(thursday, PlanCalendarRange.CenterPage))
        assertEquals(monday.plusWeeks(1), PlanCalendarRange.weekStart(thursday, PlanCalendarRange.CenterPage + 1))
        assertEquals(monday.minusWeeks(1), PlanCalendarRange.weekStart(thursday, PlanCalendarRange.CenterPage - 1))
    }

    @Test
    fun decemberAndJanuaryGridsStartOnMonday() {
        val december = MonthGridCalculator.grid(YearMonth.of(2026, 12), thursday)
        val january = MonthGridCalculator.grid(YearMonth.of(2027, 1), thursday)
        assertEquals(DayOfWeek.MONDAY, december.cells.first().date.dayOfWeek)
        assertEquals(DayOfWeek.MONDAY, january.cells.first().date.dayOfWeek)
        assertEquals(42, december.cells.size)
        assertEquals(december.cells.first().date.plusDays(41), december.cells.last().date)
        assertEquals(YearMonth.of(2026, 12), WeekCalendar.primaryMonth(LocalDate.of(2026, 12, 28)))
        assertEquals(YearMonth.of(2027, 1), WeekCalendar.primaryMonth(LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun emptyDayHasNoMarkOrCounter() {
        val state = PlanCalendarDay.state(emptyList())
        assertEquals(CalendarWorkoutMark.None, state.mark)
        assertNull(state.counter)
    }

    @Test
    fun onePlannedWorkoutIsAnOutlineWithoutACounter() {
        val state = PlanCalendarDay.state(listOf(PlanItem.PLANNED))
        assertEquals(CalendarWorkoutMark.Planned, state.mark)
        assertEquals(0, state.completed)
        assertEquals(1, state.scheduled)
        assertNull(state.counter)
    }

    @Test
    fun partialCompletionKeepsTheOutline() {
        val one = PlanCalendarDay.state(listOf(PlanItem.COMPLETED, PlanItem.PLANNED, PlanItem.PLANNED))
        val two = PlanCalendarDay.state(listOf(PlanItem.COMPLETED, PlanItem.COMPLETED, PlanItem.IN_PROGRESS))
        assertEquals("1/3", one.counter)
        assertEquals(CalendarWorkoutMark.Planned, one.mark)
        assertEquals("2/3", two.counter)
        assertEquals(CalendarWorkoutMark.Planned, two.mark)
    }

    @Test
    fun fullCompletionFillsTheDay() {
        val state = PlanCalendarDay.state(listOf(PlanItem.COMPLETED, PlanItem.COMPLETED, PlanItem.COMPLETED))
        assertEquals("3/3", state.counter)
        assertEquals(CalendarWorkoutMark.Completed, state.mark)
    }

    @Test
    fun skippedWorkoutLeavesTheDenominator() {
        val state = PlanCalendarDay.state(listOf(PlanItem.COMPLETED, PlanItem.COMPLETED, PlanItem.SKIPPED))
        assertEquals("2/2", state.counter)
        assertEquals(CalendarWorkoutMark.Completed, state.mark)
    }

    @Test
    fun inProgressScheduledWorkoutStaysOutstanding() {
        val state = PlanCalendarDay.state(listOf(PlanItem.IN_PROGRESS))
        assertEquals(CalendarWorkoutMark.Planned, state.mark)
        assertEquals(0, state.completed)
        assertNull(state.counter)
    }

    @Test
    fun completedScheduledWorkoutFillsASingleDay() {
        val state = PlanCalendarDay.state(listOf(PlanItem.COMPLETED))
        assertEquals(CalendarWorkoutMark.Completed, state.mark)
        assertNull(state.counter)
    }

    @Test
    fun completedUnscheduledWorkoutFillsOnlyWhenNothingIsOutstanding() {
        val alone = PlanCalendarDay.state(listOf(PlanItem.UNSCHEDULED_COMPLETED))
        val besidePlan = PlanCalendarDay.state(listOf(PlanItem.PLANNED, PlanItem.UNSCHEDULED_COMPLETED))
        assertEquals(CalendarWorkoutMark.Completed, alone.mark)
        assertNull(alone.counter)
        assertEquals(CalendarWorkoutMark.Planned, besidePlan.mark)
        assertEquals(0, besidePlan.completed)
        assertEquals(1, besidePlan.scheduled)
    }

    @Test
    fun separateSchedulesSlotsAndManualWorkoutsStayDistinct() {
        val strength = occurrence("Push", thursday, activationId = 1, slotId = 1, schedule = "Strength")
        val cycling = occurrence("Push", thursday, activationId = 2, slotId = 8, schedule = "Cycling")
        val secondSlot = occurrence("Pull", thursday, activationId = 1, slotId = 2, schedule = "Strength")
        val manual = occurrence("Easy Run", thursday, manual = true, materializedId = 40)
        val window = PlanCalendarMerge.window(
            today = thursday,
            start = thursday,
            endInclusive = thursday,
            active = listOf(strength, cycling, secondSlot, manual),
            historical = emptyList(),
            sessions = emptyList()
        )
        val rows = window.rows.getValue(thursday)
        assertEquals(listOf("Push", "Push", "Pull", "Easy Run"), rows.map { it.templateName })
        assertEquals(
            listOf("Strength", "Cycling", "Strength"),
            rows.mapNotNull { (it.source as? PlanWorkoutSource.Schedule)?.name }
        )
        assertEquals(PlanWorkoutSource.None, rows.last().source)
        assertEquals("0/4", window.days.getValue(thursday).counter)
    }

    @Test
    fun anUnlinkedCompletionDoesNotCompleteTheScheduledOccurrence() {
        val planned = occurrence("Push", thursday, activationId = 1, slotId = 1, schedule = "Strength")
        val window = PlanCalendarMerge.window(
            today = thursday,
            start = thursday,
            endInclusive = thursday,
            active = listOf(planned),
            historical = emptyList(),
            sessions = listOf(
                PlanSessionFact(9, thursday, "Easy Run", SessionStatus.COMPLETED, scheduledWorkoutId = null)
            )
        )
        val rows = window.rows.getValue(thursday)
        assertEquals(ScheduledWorkoutStatus.PLANNED, rows.first().status)
        assertEquals(ScheduledWorkoutStatus.COMPLETED, rows.last().status)
        assertEquals(CalendarWorkoutMark.Planned, window.days.getValue(thursday).mark)
    }

    @Test
    fun aLinkedSessionIsNotListedTwice() {
        val done = occurrence(
            "Push",
            thursday,
            activationId = 1,
            slotId = 1,
            schedule = "Strength",
            status = ScheduledWorkoutStatus.COMPLETED,
            sessionId = 4,
            materializedId = 12
        )
        val window = PlanCalendarMerge.window(
            today = thursday,
            start = thursday,
            endInclusive = thursday,
            active = listOf(done),
            historical = emptyList(),
            sessions = listOf(PlanSessionFact(4, thursday, "Push", SessionStatus.COMPLETED, scheduledWorkoutId = 12))
        )
        assertEquals(1, window.rows.getValue(thursday).size)
        assertEquals(4L, window.rows.getValue(thursday).single().sessionId)
    }

    @Test
    fun freePlanningHidesTodayAndTheFutureButKeepsHistory() {
        val past = occurrence("Push", monday, activationId = 1, slotId = 1, schedule = "Strength", dayIndex = 0)
        val todayPlan = occurrence("Pull", thursday, activationId = 1, slotId = 2, schedule = "Strength")
        val future = occurrence("Legs", monday.plusWeeks(1), activationId = 1, slotId = 1, schedule = "Strength")
        val completedToday = occurrence(
            "Push",
            thursday,
            activationId = 4,
            slotId = 9,
            schedule = "Old",
            status = ScheduledWorkoutStatus.COMPLETED,
            sessionId = 3,
            materializedId = 30
        )
        val window = PlanCalendarMerge.window(
            today = thursday,
            start = monday,
            endInclusive = monday.plusWeeks(1),
            active = emptyList(),
            historical = listOf(past, todayPlan, future, completedToday),
            sessions = emptyList()
        )
        assertEquals("Push", window.rows.getValue(monday).single().templateName)
        assertEquals(listOf("Push"), window.rows.getValue(thursday).map { it.templateName })
        assertEquals(ScheduledWorkoutStatus.COMPLETED, window.rows.getValue(thursday).single().status)
        assertEquals("Old", (window.rows.getValue(thursday).single().source as PlanWorkoutSource.Schedule).name)
        assertEquals(emptyList<PlanWorkoutRow>(), window.rows.getValue(monday.plusWeeks(1)))
    }

    @Test
    fun overviewMarkStillFillsWhenAnyWorkoutIsComplete() {
        val cell = CalendarCell(
            date = thursday,
            inDisplayedMonth = true,
            isToday = true,
            completedWorkoutCount = 1,
            plannedWorkoutCount = 2,
            isFuture = false
        )
        assertEquals(CalendarWorkoutMark.Completed, cell.workoutMark())
        assertEquals(
            CalendarWorkoutMark.Planned,
            cell.copy(markOverride = CalendarWorkoutMark.Planned).workoutMark()
        )
    }

    private fun occurrence(
        name: String,
        date: LocalDate,
        activationId: Long = 1,
        slotId: Long = 1,
        schedule: String? = "Strength",
        dayIndex: Int? = 3,
        status: ScheduledWorkoutStatus = ScheduledWorkoutStatus.PLANNED,
        sessionId: Long? = null,
        materializedId: Long? = null,
        manual: Boolean = false
    ): ProjectedOccurrence {
        return ProjectedOccurrence(
            identity = if (manual) {
                ProjectedIdentity.Manual(materializedId ?: 1)
            } else {
                ProjectedIdentity.Recurring(activationId, slotId, date)
            },
            source = if (manual) ProjectedSource.MANUAL else ProjectedSource.RECURRING,
            scheduleId = if (manual) null else activationId,
            scheduleName = if (manual) null else schedule,
            activationId = if (manual) null else activationId,
            slotId = if (manual) null else slotId,
            revisionId = if (manual) null else 1,
            periodIndex = if (manual) null else 0,
            nominalDate = date,
            scheduledDate = date,
            templateId = 1,
            templateName = name,
            position = 0,
            materializedId = materializedId,
            sessionId = sessionId,
            sessionStatus = null,
            status = status,
            dayIndex = if (manual) null else dayIndex,
            cycleMode = if (manual) null else ScheduleCycleMode.WEEKLY,
            cycleLengthDays = if (manual) null else 7
        )
    }
}
