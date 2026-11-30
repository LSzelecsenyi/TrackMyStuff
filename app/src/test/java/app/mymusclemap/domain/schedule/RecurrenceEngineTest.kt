package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduleCycleMode
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurrenceEngineTest {
    private val monday = LocalDate.of(2026, 3, 2)
    private val thursday = LocalDate.of(2026, 3, 5)
    private val friday = LocalDate.of(2026, 3, 6)
    private val sunday = LocalDate.of(2026, 3, 8)
    private val nextMonday = LocalDate.of(2026, 3, 9)

    @Test
    fun weeklyCycleCoversMondayThroughSunday() {
        val result = occurrences(
            monday,
            sunday,
            listOf(weeklyActivation(startsOn = monday)),
            listOf(revision(1, monday, *(0..6).map { day -> place(slotId = 10L + day, dayIndex = day, templateName = "Day$day") }.toTypedArray()))
        )

        assertEquals((0..6).toList(), result.map { it.dayIndex })
        assertEquals((0..6).map { monday.plusDays(it.toLong()) }, result.map { it.nominalDate })
        assertTrue(result.all { it.periodIndex == 0 && it.revisionId == 1L })
        assertEquals(0, result.first().dayIndex)
        assertEquals(6, result.last().dayIndex)
    }

    @Test
    fun weeklyActivationStartingThursdaySkipsEarlierWeekdays() {
        val result = occurrences(
            monday,
            nextMonday,
            listOf(weeklyActivation(startsOn = thursday)),
            listOf(
                revision(
                    1,
                    monday,
                    place(slotId = 1, dayIndex = 0, templateName = "Monday"),
                    place(slotId = 2, dayIndex = 3, templateName = "Thursday"),
                    place(slotId = 3, dayIndex = 6, templateName = "Sunday")
                )
            )
        )

        assertEquals(listOf(thursday, sunday, nextMonday), result.map { it.nominalDate })
        assertEquals(listOf("Thursday", "Sunday", "Monday"), result.map { it.templateName })
        assertEquals(listOf(0, 0, 1), result.map { it.periodIndex })
        assertEquals(3, result.first().dayIndex)
    }

    @Test
    fun alternatingWeeksUseAFourteenDayCycleAnchoredOnTheActivationWeek() {
        val result = occurrences(
            monday,
            monday.plusDays(27),
            listOf(activation(startsOn = monday, mode = ScheduleCycleMode.AB, length = 14)),
            listOf(
                revision(
                    1,
                    monday,
                    place(slotId = 1, dayIndex = 0, templateName = "A-Mon"),
                    place(slotId = 2, dayIndex = 9, templateName = "B-Wed")
                )
            )
        )

        assertEquals(
            listOf(monday, LocalDate.of(2026, 3, 11), LocalDate.of(2026, 3, 16), LocalDate.of(2026, 3, 25)),
            result.map { it.nominalDate }
        )
        assertEquals(listOf(0, 0, 1, 1), result.map { it.periodIndex })
        assertEquals(listOf(0, 9, 0, 9), result.map { it.dayIndex })
        assertEquals(listOf("A-Mon", "B-Wed", "A-Mon", "B-Wed"), result.map { it.templateName })
    }

    @Test
    fun alternatingActivationStartingThursdayBeginsInWeekA() {
        val result = occurrences(
            monday,
            monday.plusDays(13),
            listOf(activation(startsOn = thursday, mode = ScheduleCycleMode.AB, length = 14)),
            listOf(
                revision(
                    1,
                    monday,
                    place(slotId = 1, dayIndex = 0, templateName = "A-Mon"),
                    place(slotId = 2, dayIndex = 3, templateName = "A-Thu"),
                    place(slotId = 3, dayIndex = 7, templateName = "B-Mon")
                )
            )
        )

        assertEquals(listOf(thursday, nextMonday), result.map { it.nominalDate })
        assertEquals(listOf("A-Thu", "B-Mon"), result.map { it.templateName })
        assertEquals(listOf(0, 0), result.map { it.periodIndex })
        assertEquals(listOf(3, 7), result.map { it.dayIndex })
    }

    @Test
    fun customCyclesAnchorOnTheActivationStart() {
        val start = thursday
        val cases = listOf(1, 7, 10, 14)
        for (length in cases) {
            val result = occurrences(
                start,
                start.plusDays(20),
                listOf(activation(startsOn = start, mode = ScheduleCycleMode.CUSTOM, length = length)),
                listOf(revision(1, start, place(slotId = 1, dayIndex = 0, templateName = "Anchor")))
            )
            val dates = result.map { it.nominalDate }
            assertEquals(start, dates.first())
            assertEquals(0, result.first().periodIndex)
            assertTrue(dates.zipWithNext().all { (left, right) -> right == left.plusDays(length.toLong()) })
            assertEquals(dates.indices.toList(), result.map { it.periodIndex })
        }
    }

    @Test
    fun customWeekDoesNotSnapToCalendarMonday() {
        val result = occurrences(
            monday,
            nextMonday,
            listOf(activation(startsOn = thursday, mode = ScheduleCycleMode.CUSTOM, length = 7)),
            listOf(
                revision(
                    1,
                    thursday,
                    place(slotId = 1, dayIndex = 0, templateName = "Start"),
                    place(slotId = 2, dayIndex = 4, templateName = "Plus4")
                )
            )
        )

        assertEquals(listOf(thursday, LocalDate.of(2026, 3, 9)), result.map { it.nominalDate })
        assertTrue(result.none { it.nominalDate == monday })
    }

    @Test
    fun severalPlacementsShareOneCycleDayInPositionOrder() {
        val result = occurrences(
            monday,
            monday,
            listOf(weeklyActivation(startsOn = monday)),
            listOf(
                revision(
                    1,
                    monday,
                    place(slotId = 12, dayIndex = 0, position = 1, templateId = 2, templateName = "Second"),
                    place(slotId = 11, dayIndex = 0, position = 0, templateId = 1, templateName = "First")
                )
            )
        )

        assertEquals(listOf(11L, 12L), result.map { it.slotId })
        assertEquals(listOf(0, 1), result.map { it.position })
        assertEquals(listOf(1L, 2L), result.map { it.templateId })
        assertTrue(result.all { it.nominalDate == monday && it.dayIndex == 0 })
    }

    @Test
    fun theSameTemplateCanComeFromTwoActiveSchedules() {
        val shared = place(slotId = 1, dayIndex = 0, templateId = 80, templateName = "Pull")
        val other = place(slotId = 2, dayIndex = 0, templateId = 80, templateName = "Pull")
        val result = occurrences(
            monday,
            monday,
            listOf(
                weeklyActivation(id = 5, scheduleId = 1, startsOn = monday),
                weeklyActivation(id = 6, scheduleId = 2, startsOn = monday)
            ),
            listOf(
                revision(1, monday, shared, scheduleId = 1),
                revision(2, monday, other, scheduleId = 2)
            )
        )

        assertEquals(listOf(1L, 2L), result.map { it.scheduleId })
        assertEquals(listOf(5L, 6L), result.map { it.activationId })
        assertTrue(result.all { it.templateId == 80L && it.nominalDate == monday })
    }

    @Test
    fun plannedEndDateIncludesThatDay() {
        val result = occurrences(
            monday,
            nextMonday.plusDays(7),
            listOf(weeklyActivation(startsOn = monday, plannedEndsOn = nextMonday)),
            listOf(revision(1, monday, place(slotId = 1, dayIndex = 0)))
        )

        assertEquals(listOf(monday, nextMonday), result.map { it.nominalDate })
    }

    @Test
    fun stopDateExcludesThatDay() {
        val result = occurrences(
            monday,
            nextMonday.plusDays(7),
            listOf(weeklyActivation(startsOn = monday, stoppedOn = nextMonday)),
            listOf(revision(1, monday, place(slotId = 1, dayIndex = 0)))
        )

        assertEquals(listOf(monday), result.map { it.nominalDate })
    }

    @Test
    fun indefiniteActivationContinuesPastTheFirstCycle() {
        val result = occurrences(
            monday.plusDays(70),
            monday.plusDays(70),
            listOf(weeklyActivation(startsOn = monday)),
            listOf(revision(1, monday, place(slotId = 1, dayIndex = 0)))
        )

        assertEquals(monday.plusDays(70), result.single().nominalDate)
        assertEquals(10, result.single().periodIndex)
    }

    @Test
    fun reactivationStartsANewPeriodIndex() {
        val result = occurrences(
            monday,
            LocalDate.of(2026, 3, 16),
            listOf(
                weeklyActivation(id = 1, startsOn = monday, stoppedOn = LocalDate.of(2026, 3, 16)),
                weeklyActivation(id = 2, startsOn = LocalDate.of(2026, 3, 16))
            ),
            listOf(revision(1, monday, place(slotId = 4, dayIndex = 0)))
        )

        assertEquals(
            listOf(1L to 0, 1L to 1, 2L to 0),
            result.map { it.activationId to it.periodIndex }
        )
        assertEquals(listOf(monday, nextMonday, LocalDate.of(2026, 3, 16)), result.map { it.nominalDate })
        assertTrue(result.all { it.slotId == 4L })
    }

    @Test
    fun aStoppedActivationStillProducesItsHistoricalOccurrences() {
        val pastMonday = LocalDate.of(2024, 1, 1)
        val result = occurrences(
            pastMonday,
            pastMonday,
            listOf(weeklyActivation(startsOn = pastMonday, stoppedOn = pastMonday.plusDays(7))),
            listOf(revision(1, pastMonday, place(slotId = 1, dayIndex = 0, templateName = "Old")))
        )

        assertEquals(pastMonday, result.single().nominalDate)
        assertEquals(0, result.single().periodIndex)
    }

    @Test
    fun weekCrossingTheYearUsesOnePeriod() {
        val weekStart = LocalDate.of(2025, 12, 29)
        val result = occurrences(
            weekStart,
            LocalDate.of(2026, 1, 4),
            listOf(weeklyActivation(startsOn = weekStart)),
            listOf(
                revision(
                    1,
                    weekStart,
                    place(slotId = 1, dayIndex = 0, templateName = "Monday"),
                    place(slotId = 2, dayIndex = 3, templateName = "Thursday")
                )
            )
        )

        assertEquals(listOf(weekStart, LocalDate.of(2026, 1, 1)), result.map { it.nominalDate })
        assertEquals(listOf(0, 0), result.map { it.periodIndex })
    }

    @Test
    fun leapDayIsARealNominalDate() {
        val weekStart = LocalDate.of(2024, 2, 26)
        val leapDay = LocalDate.of(2024, 2, 29)
        val weekly = occurrences(
            weekStart,
            leapDay.plusDays(7),
            listOf(weeklyActivation(startsOn = weekStart)),
            listOf(revision(1, weekStart, place(slotId = 1, dayIndex = 3, templateName = "Thursday")))
        )
        val daily = occurrences(
            LocalDate.of(2024, 2, 28),
            LocalDate.of(2024, 3, 1),
            listOf(activation(startsOn = LocalDate.of(2024, 2, 28), mode = ScheduleCycleMode.CUSTOM, length = 1)),
            listOf(revision(1, LocalDate.of(2024, 2, 28), place(slotId = 2, dayIndex = 0)))
        )

        assertEquals(listOf(leapDay, LocalDate.of(2024, 3, 7)), weekly.map { it.nominalDate })
        assertEquals(listOf(0, 1), weekly.map { it.periodIndex })
        assertEquals(
            listOf(LocalDate.of(2024, 2, 28), leapDay, LocalDate.of(2024, 3, 1)),
            daily.map { it.nominalDate }
        )
        assertEquals(listOf(0, 1, 2), daily.map { it.periodIndex })
    }

    @Test
    fun revisionAppliesFromItsEffectiveDate() {
        val result = occurrences(
            monday,
            nextMonday,
            listOf(weeklyActivation(startsOn = monday)),
            listOf(
                revision(1, LocalDate.of(2026, 1, 5), place(slotId = 1, dayIndex = 0, templateName = "Old")),
                revision(2, nextMonday, place(slotId = 1, dayIndex = 0, templateName = "New"))
            )
        )

        assertEquals(listOf("Old", "New"), result.map { it.templateName })
        assertEquals(listOf(1L, 2L), result.map { it.revisionId })
        assertEquals(listOf(monday, nextMonday), result.map { it.nominalDate })
    }

    @Test
    fun reorderingPlacementsKeepsSlotIds() {
        val result = occurrences(
            monday,
            nextMonday,
            listOf(weeklyActivation(startsOn = monday)),
            listOf(
                revision(
                    1,
                    LocalDate.of(2026, 1, 5),
                    place(slotId = 11, dayIndex = 0, position = 0, templateName = "First"),
                    place(slotId = 12, dayIndex = 0, position = 1, templateName = "Second")
                ),
                revision(
                    2,
                    nextMonday,
                    place(slotId = 12, dayIndex = 0, position = 0, templateName = "Second"),
                    place(slotId = 11, dayIndex = 0, position = 1, templateName = "First")
                )
            )
        )

        val firstWeek = result.filter { it.nominalDate == monday }
        val secondWeek = result.filter { it.nominalDate == nextMonday }
        assertEquals(listOf(11L, 12L), firstWeek.map { it.slotId })
        assertEquals(listOf(12L, 11L), secondWeek.map { it.slotId })
        assertEquals(setOf(11L, 12L), result.map { it.slotId }.toSet())
    }

    @Test
    fun movingASlotMidCycleKeepsBothOccurrences() {
        val wednesday = LocalDate.of(2026, 3, 4)
        val result = occurrences(
            monday,
            sunday,
            listOf(weeklyActivation(id = 5, startsOn = monday)),
            listOf(
                revision(1, LocalDate.of(2026, 1, 5), place(slotId = 11, dayIndex = 2, templateId = 7, templateName = "Pull")),
                revision(2, thursday, place(slotId = 11, dayIndex = 4, templateId = 7, templateName = "Pull"))
            )
        )

        assertEquals(listOf(wednesday, friday), result.map { it.nominalDate })
        assertEquals(listOf(1L, 2L), result.map { it.revisionId })
        assertEquals(listOf(2, 4), result.map { it.dayIndex })
        assertEquals(listOf(0, 0), result.map { it.periodIndex })
        assertTrue(result.all { it.activationId == 5L && it.slotId == 11L && it.scheduleId == 1L })
        assertEquals(1, result.map { Triple(it.activationId, it.slotId, it.periodIndex) }.toSet().size)
        assertEquals(2, result.map { it.identity }.toSet().size)
        assertEquals(
            listOf(
                OccurrenceIdentity(5, 11, wednesday),
                OccurrenceIdentity(5, 11, friday)
            ),
            result.map { it.identity }
        )
    }

    @Test
    fun occurrenceIdentityStaysStableAcrossWindowsAndInputOrder() {
        val activations = listOf(weeklyActivation(startsOn = monday))
        val revisions = listOf(
            revision(1, LocalDate.of(2026, 1, 5), place(slotId = 11, dayIndex = 2, position = 1, templateName = "Pull")),
            revision(3, LocalDate.of(2025, 12, 1), place(slotId = 9, dayIndex = 0, templateName = "Earlier"))
        )
        val wide = occurrences(monday, sunday, activations, revisions)
        val reversed = occurrences(monday, sunday, activations.reversed(), revisions.reversed())
        val oneDay = occurrences(LocalDate.of(2026, 3, 4), LocalDate.of(2026, 3, 4), activations, revisions)

        assertEquals(wide, reversed)
        assertEquals(wide.single { it.nominalDate == LocalDate.of(2026, 3, 4) }.identity, oneDay.single().identity)
        assertEquals(wide.single { it.slotId == 11L }.revisionId, oneDay.single().revisionId)
        assertEquals(wide.single { it.slotId == 11L }.periodIndex, oneDay.single().periodIndex)
    }

    @Test
    fun emptyAndSingleDayRanges() {
        val activation = listOf(weeklyActivation(startsOn = monday))
        val revisions = listOf(revision(1, monday, place(slotId = 1, dayIndex = 0, templateName = "Monday")))

        assertTrue(occurrences(sunday, monday, activation, revisions).isEmpty())
        assertTrue(occurrences(thursday, thursday, activation, revisions).isEmpty())
        assertEquals(monday, occurrences(monday, monday, activation, revisions).single().nominalDate)
    }

    @Test
    fun aDateFarAheadKeepsTheWeeklyPeriod() {
        val future = LocalDate.of(2099, 3, 2)
        val result = occurrences(
            future,
            future,
            listOf(weeklyActivation(startsOn = monday)),
            listOf(revision(1, monday, place(slotId = 1, dayIndex = 0, templateName = "Monday")))
        )

        assertEquals(future, result.single().nominalDate)
        assertEquals(3809, result.single().periodIndex)
        assertEquals(0, result.single().dayIndex)
    }

    @Test
    fun aLaterEmptyRevisionRemovesFollowingOccurrences() {
        val result = occurrences(
            monday,
            nextMonday,
            listOf(weeklyActivation(startsOn = monday)),
            listOf(
                revision(1, monday, place(slotId = 1, dayIndex = 0)),
                revision(2, nextMonday)
            )
        )

        assertEquals(listOf(monday), result.map { it.nominalDate })
    }

    private fun occurrences(
        start: LocalDate,
        endInclusive: LocalDate,
        activations: List<RecurrenceActivation>,
        revisions: List<RecurrenceRevision>
    ): List<RecurrenceOccurrence> {
        return RecurrenceEngine.occurrences(start, endInclusive, activations, revisions)
    }

    private fun weeklyActivation(
        id: Long = 1,
        scheduleId: Long = 1,
        startsOn: LocalDate,
        plannedEndsOn: LocalDate? = null,
        stoppedOn: LocalDate? = null
    ): RecurrenceActivation {
        return activation(id, scheduleId, startsOn, plannedEndsOn, stoppedOn, ScheduleCycleMode.WEEKLY, 7)
    }

    private fun activation(
        id: Long = 1,
        scheduleId: Long = 1,
        startsOn: LocalDate,
        plannedEndsOn: LocalDate? = null,
        stoppedOn: LocalDate? = null,
        mode: ScheduleCycleMode,
        length: Int
    ): RecurrenceActivation {
        return RecurrenceActivation(
            id = id,
            scheduleId = scheduleId,
            startsOn = startsOn,
            plannedEndsOn = plannedEndsOn,
            stoppedOn = stoppedOn,
            cycleMode = mode,
            cycleLengthDays = length
        )
    }

    private fun revision(
        id: Long,
        effectiveFrom: LocalDate,
        vararg placements: RecurrencePlacement,
        scheduleId: Long = 1
    ): RecurrenceRevision {
        return RecurrenceRevision(
            id = id,
            scheduleId = scheduleId,
            effectiveFrom = effectiveFrom,
            placements = placements.toList()
        )
    }

    private fun place(
        slotId: Long,
        dayIndex: Int,
        position: Int = 0,
        templateId: Long? = 80,
        templateName: String = "Pull"
    ): RecurrencePlacement {
        return RecurrencePlacement(
            slotId = slotId,
            dayIndex = dayIndex,
            position = position,
            templateId = templateId,
            templateName = templateName
        )
    }
}
