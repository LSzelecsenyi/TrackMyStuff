package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.reports.ReportInputs
import app.mymusclemap.domain.reports.ReportKind
import app.mymusclemap.domain.reports.ReportLogic
import app.mymusclemap.domain.reports.ReportPeriod
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.SessionStatus
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulingAdherenceTest {
    private val asOf = LocalDate.of(2026, 4, 10)
    private val monday = LocalDate.of(2026, 4, 6)
    private val wednesday = LocalDate.of(2026, 4, 8)
    private val thursday = LocalDate.of(2026, 4, 9)
    private val friday = asOf

    @Test
    fun noScheduledObligationsHaveNoPercentage() {
        val summary = summarize(emptyList())
        assertFalse(summary.hasOccurrences)
        assertEquals(0, summary.scheduledCount)
        assertNull(summary.percent)
    }

    @Test
    fun oneCompletedObligationIsFullAdherence() {
        val summary = summarize(listOf(done(monday)))
        assertEquals(1, summary.scheduledCount)
        assertEquals(1, summary.completedCount)
        assertEquals(0, summary.missedCount)
        assertEquals(100, summary.percent)
    }

    @Test
    fun oneMissedObligationIsZeroAdherence() {
        val summary = summarize(listOf(missed(monday)))
        assertEquals(1, summary.missedCount)
        assertEquals(0, summary.completedCount)
        assertEquals(0, summary.percent)
    }

    @Test
    fun mixedObligationsUseTheExactRoundedPercentage() {
        val summary = summarize(listOf(done(monday), missed(wednesday), done(thursday)))
        assertEquals(3, summary.scheduledCount)
        assertEquals(2, summary.completedCount)
        assertEquals(1, summary.missedCount)
        assertEquals(67, summary.percent)
    }

    @Test
    fun emptyDenominatorIsNeitherZeroNorFull() {
        val onlySkipped = summarize(listOf(skipped(monday)))
        assertEquals(0, onlySkipped.scheduledCount)
        assertNull(onlySkipped.percent)
        assertTrue(onlySkipped.hasOccurrences)
        assertEquals(1, onlySkipped.skippedCount)
    }

    @Test
    fun todaysUnfinishedObligationStaysOutOfTheDenominator() {
        val summary = summarize(listOf(done(monday), missed(friday), openToday(friday)))
        assertEquals(1, summary.scheduledCount)
        assertEquals(1, summary.completedCount)
        assertEquals(100, summary.percent)
        assertEquals(0, summary.missedCount)
        assertEquals(1, summary.todayOutstandingCount)
    }

    @Test
    fun todaysCompletedObligationIsCurrentActivityNotHistoricalAdherence() {
        val summary = summarize(listOf(done(friday)))
        assertEquals(1, summary.todayCompletedCount)
        assertEquals(0, summary.scheduledCount)
        assertEquals(0, summary.missedCount)
        assertNull(summary.percent)
    }

    @Test
    fun futureOccurrencesAreExcluded() {
        val summary = summarize(
            occurrences = listOf(missed(friday.plusDays(3))),
            end = friday.plusDays(7)
        )
        assertEquals(1, summary.futureCount)
        assertEquals(0, summary.scheduledCount)
        assertNull(summary.percent)
    }

    @Test
    fun aNeverMaterializedVirtualOccurrenceCountsAsMissed() {
        val projected = project(monday, thursday)
        val summary = summarize(projected)
        assertEquals(1, summary.missedCount)
        assertNull(projected.single().materializedId)
        assertEquals(0, summary.percent)
    }

    @Test
    fun aMaterializedCompletedOccurrenceCountsOnce() {
        val projected = project(
            monday,
            thursday,
            stored = listOf(stored(day = monday, sessionStatus = SessionStatus.COMPLETED))
        )
        val summary = summarize(projected)
        assertEquals(20L, projected.single().materializedId)
        assertEquals(1, summary.completedCount)
        assertEquals(100, summary.percent)
    }

    @Test
    fun anInProgressPastOccurrenceIsNotMissed() {
        val summary = summarize(listOf(open(monday, SessionStatus.IN_PROGRESS)))
        assertEquals(1, summary.inProgressCount)
        assertEquals(0, summary.missedCount)
        assertEquals(1, summary.scheduledCount)
        assertEquals(0, summary.completedCount)
        assertEquals(0, summary.percent)
    }

    @Test
    fun twoCompletedAndOneSkippedUseADenominatorOfTwo() {
        val summary = summarize(listOf(done(monday), done(wednesday), skipped(thursday)))
        assertEquals(2, summary.scheduledCount)
        assertEquals(2, summary.completedCount)
        assertEquals(0, summary.missedCount)
        assertEquals(1, summary.skippedCount)
        assertEquals(100, summary.percent)
    }

    @Test
    fun twoCompletedAndOnePastInProgressAreSixtySevenPercent() {
        val summary = summarize(
            listOf(done(monday), done(wednesday), open(thursday, SessionStatus.IN_PROGRESS))
        )
        assertEquals(3, summary.scheduledCount)
        assertEquals(2, summary.completedCount)
        assertEquals(0, summary.missedCount)
        assertEquals(1, summary.inProgressCount)
        assertEquals(67, summary.percent)
    }

    @Test
    fun completedMissedAndInProgressShareOneDenominator() {
        val summary = summarize(
            listOf(done(monday), missed(wednesday), open(thursday, SessionStatus.IN_PROGRESS))
        )
        assertEquals(3, summary.scheduledCount)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.missedCount)
        assertEquals(1, summary.inProgressCount)
        assertEquals(33, summary.percent)
    }

    @Test
    fun aSkippedOccurrenceStaysOutOfTheDenominator() {
        val projected = project(
            monday,
            thursday,
            stored = listOf(stored(day = monday, cancelledAt = 9L))
        )
        val summary = summarize(projected)
        assertTrue(projected.single().skipped)
        assertEquals(1, summary.skippedCount)
        assertEquals(0, summary.missedCount)
        assertNull(summary.percent)
    }

    @Test
    fun aCancelledManualOccurrenceIsNotAnObligation() {
        val projected = project(
            monday,
            thursday,
            revisions = emptyList(),
            activations = emptyList(),
            stored = listOf(manual(id = 4, date = monday, cancelledAt = 3L))
        )
        val summary = summarize(projected)
        assertTrue(projected.isEmpty())
        assertFalse(summary.hasOccurrences)
        assertNull(summary.percent)
    }

    @Test
    fun anEntitlementSuspendedOccurrenceIsNotMissed() {
        val projected = project(
            monday,
            thursday,
            stored = listOf(stored(day = monday, suspendedOn = monday))
        )
        val summary = summarize(projected)
        assertTrue(projected.isEmpty())
        assertEquals(0, summary.missedCount)
        assertNull(summary.percent)
    }

    @Test
    fun aManualScheduledWorkoutUsesItsOwnId() {
        val projected = project(
            monday,
            thursday,
            revisions = emptyList(),
            activations = emptyList(),
            stored = listOf(manual(id = 4, date = monday, sessionStatus = SessionStatus.COMPLETED))
        )
        val summary = summarize(projected)
        assertEquals(ProjectedIdentity.Manual(4), projected.single().identity)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.manualScheduledCount)
        assertEquals(0, summary.recurringScheduledCount)
    }

    @Test
    fun anUnscheduledCompletionDoesNotSatisfyAnotherObligation() {
        val summary = summarize(listOf(missed(monday), missed(wednesday)))
        assertEquals(2, summary.missedCount)
        assertEquals(0, summary.completedCount)
        assertEquals(0, summary.percent)
    }

    @Test
    fun twoSchedulesSharingATemplateStayIndependent() {
        val projected = project(
            monday,
            monday,
            schedules = listOf(ScheduleDefinition(1, "A"), ScheduleDefinition(2, "B")),
            activations = listOf(activation(id = 5, scheduleId = 1), activation(id = 6, scheduleId = 2)),
            revisions = listOf(
                revision(place(slotId = 11), id = 1, scheduleId = 1),
                revision(place(slotId = 12), id = 2, scheduleId = 2)
            ),
            stored = listOf(
                stored(day = monday, activationId = 5, slotId = 11, sessionStatus = SessionStatus.COMPLETED)
            )
        )
        val summary = summarize(projected)
        assertEquals(2, projected.size)
        assertEquals(2, summary.scheduledCount)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.missedCount)
        assertEquals(50, summary.percent)
    }

    @Test
    fun twoSlotsOnTheSameDateAreSeparateObligations() {
        val projected = project(
            monday,
            monday,
            revisions = listOf(
                revision(place(slotId = 11, position = 0), place(slotId = 12, position = 1, templateName = "Push"))
            ),
            stored = listOf(
                stored(day = monday, slotId = 11, sessionStatus = SessionStatus.COMPLETED)
            )
        )
        val summary = summarize(projected)
        assertEquals(2, summary.scheduledCount)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.missedCount)
        assertEquals(50, summary.percent)
    }

    @Test
    fun aRescheduledOccurrenceIsCountedOnItsEffectiveDate() {
        val moved = stored(day = wednesday, scheduledDate = friday, nominalDate = wednesday)
        val fridayOnly = summarize(project(friday, friday, stored = listOf(moved)), start = friday, end = friday)
        val wednesdayOnly = summarize(
            project(wednesday, wednesday, stored = listOf(moved)),
            start = wednesday,
            end = wednesday
        )
        val settledFriday = summarize(
            project(friday, friday, stored = listOf(moved)),
            start = friday,
            end = friday,
            asOf = friday.plusDays(1)
        )
        assertEquals(1, fridayOnly.todayOutstandingCount)
        assertEquals(0, fridayOnly.missedCount)
        assertEquals(1, settledFriday.missedCount)
        assertFalse(wednesdayOnly.hasOccurrences)
    }

    @Test
    fun aCompletionOnAnotherDateStillCompletesTheObligation() {
        val summary = summarize(listOf(done(monday)))
        assertEquals(1, summary.completedCount)
        assertEquals(0, summary.missedCount)
    }

    @Test
    fun aMidCycleRevisionKeepsBothOccurrences() {
        val later = LocalDate.of(2026, 4, 12)
        val projected = project(
            monday,
            later,
            revisions = listOf(
                revision(place(dayIndex = 2), effectiveFrom = LocalDate.of(2026, 1, 5)),
                revision(
                    place(dayIndex = 4, templateName = "Push"),
                    id = 2,
                    effectiveFrom = thursday
                )
            ),
            stored = listOf(stored(day = wednesday, sessionStatus = SessionStatus.COMPLETED))
        )
        val summary = summarize(projected, end = later, asOf = later)
        assertEquals(listOf(wednesday, friday), projected.map { it.scheduledDate })
        assertEquals(2, summary.scheduledCount)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.missedCount)
        assertEquals(50, summary.percent)
    }

    @Test
    fun userDeactivationKeepsObligationsBeforeTheStop() {
        val projected = project(
            monday,
            friday,
            activations = listOf(activation(stoppedOn = thursday))
        )
        val summary = summarize(projected)
        assertEquals(listOf(monday), projected.map { it.scheduledDate })
        assertEquals(1, summary.missedCount)
    }

    @Test
    fun naturalCompletionIncludesThePlannedEndAndNothingAfter() {
        val projected = project(
            monday,
            friday.plusDays(7),
            activations = listOf(activation(plannedEndsOn = thursday)),
            revisions = listOf(revision(place(dayIndex = 0), place(dayIndex = 3, slotId = 12)))
        )
        val summary = summarize(projected, end = friday.plusDays(7))
        assertEquals(listOf(monday, thursday), projected.map { it.scheduledDate })
        assertEquals(2, summary.missedCount)
    }

    @Test
    fun proExpirationStopsNewObligationsAtTheVerifiedBoundary() {
        val projected = project(
            monday,
            friday,
            activations = listOf(activation(stoppedOn = thursday)),
            access = SchedulingAccess(canActivelySchedule = false)
        )
        val active = project(
            monday,
            friday,
            activations = listOf(activation(stoppedOn = thursday)),
            purpose = ScheduleQueryPurpose.ACTIVE_PLANNING,
            access = SchedulingAccess(canActivelySchedule = false)
        )
        val summary = summarize(projected)
        assertTrue(active.isEmpty())
        assertEquals(1, summary.missedCount)
    }

    @Test
    fun aHistoricalProGapDoesNotInventObligations() {
        val renewal = LocalDate.of(2026, 4, 13)
        val projected = project(
            monday,
            renewal,
            activations = listOf(
                activation(id = 5, stoppedOn = thursday),
                activation(id = 6, startsOn = renewal)
            ),
            stored = listOf(stored(day = thursday, suspendedOn = thursday))
        )
        val summary = summarize(projected, end = renewal, asOf = renewal.plusDays(1))
        assertEquals(listOf(monday, renewal), projected.map { it.scheduledDate })
        assertEquals(2, summary.missedCount)
        assertEquals(0, summary.completedCount)
    }

    @Test
    fun reactivationUsesANewActivationAndDoesNotDuplicateTheOldPeriod() {
        val renewal = LocalDate.of(2026, 4, 13)
        val projected = project(
            monday,
            renewal,
            activations = listOf(
                activation(id = 5, stoppedOn = thursday),
                activation(id = 6, startsOn = renewal)
            )
        )
        val summary = summarize(projected, end = renewal, asOf = renewal.plusDays(1))
        assertEquals(
            listOf(
                ProjectedIdentity.Recurring(5, 11, monday),
                ProjectedIdentity.Recurring(6, 11, renewal)
            ),
            projected.map { it.identity }
        )
        assertEquals(2, summary.missedCount)
    }

    @Test
    fun crossMonthAndCrossYearWindowsCountTheEffectiveDates() {
        val start = LocalDate.of(2025, 12, 1)
        val end = LocalDate.of(2026, 1, 31)
        val asOfYear = LocalDate.of(2026, 2, 1)
        val summary = summarize(
            occurrences = listOf(
                missed(LocalDate.of(2025, 12, 20)),
                done(LocalDate.of(2026, 1, 5))
            ),
            start = start,
            end = end,
            asOf = asOfYear
        )
        assertEquals(2, summary.scheduledCount)
        assertEquals(1, summary.completedCount)
        assertEquals(50, summary.percent)
    }

    @Test
    fun statisticsAndReportsUseTheSameAdherence() {
        val marchStart = LocalDate.of(2026, 3, 1)
        val marchEnd = LocalDate.of(2026, 3, 31)
        val projected = project(
            marchStart,
            marchEnd,
            activations = listOf(activation(startsOn = marchStart)),
            stored = listOf(
                stored(
                    day = LocalDate.of(2026, 3, 2),
                    sessionStatus = SessionStatus.COMPLETED
                )
            )
        )
        val direct = SchedulingAdherenceCalculator.summarize(projected, marchStart, marchEnd, asOf)
        val report = ReportLogic.summarize(
            period = ReportPeriod(ReportKind.Monthly, marchStart, marchEnd),
            inputs = ReportInputs(projected = projected),
            today = asOf,
            historyStart = marchStart
        )
        assertEquals(direct, report.scheduling)
        assertTrue(direct.completedCount >= 1)
        assertTrue(direct.missedCount >= 1)
        assertEquals(direct.percent, report.scheduling.percent)
    }

    @Test
    fun reportComparisonsUseSchedulingPercentsAndLeaveAnEmptyDenominatorUnavailable() {
        val today = LocalDate.of(2026, 5, 1)
        val march = ReportPeriod(ReportKind.Monthly, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31))
        val april = ReportPeriod(ReportKind.Monthly, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 30))
        val may = ReportPeriod(ReportKind.Monthly, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31))
        val occurrences = listOf(
            done(LocalDate.of(2026, 2, 2)),
            done(LocalDate.of(2026, 3, 2)),
            done(LocalDate.of(2026, 3, 9)),
            missed(LocalDate.of(2026, 3, 16))
        )
        val compared = ReportLogic.summarize(
            period = march,
            inputs = ReportInputs(projected = occurrences),
            today = today,
            historyStart = LocalDate.of(2026, 2, 1)
        )
        assertEquals(67, compared.scheduling.percent)
        assertEquals(100, SchedulingAdherenceCalculator.summarize(
            occurrences,
            LocalDate.of(2026, 2, 1),
            LocalDate.of(2026, 2, 28),
            today
        ).percent)
        assertEquals(-33, compared.previous!!.adherencePointDelta)
        val missingCurrent = ReportLogic.summarize(
            period = april,
            inputs = ReportInputs(projected = occurrences),
            today = today,
            historyStart = LocalDate.of(2026, 2, 1)
        )
        assertNull(missingCurrent.scheduling.percent)
        assertNull(missingCurrent.previous!!.adherencePointDelta)
        val bothEmpty = ReportLogic.summarize(
            period = may,
            inputs = ReportInputs(),
            today = LocalDate.of(2026, 6, 1),
            historyStart = LocalDate.of(2026, 4, 1)
        )
        assertNull(bothEmpty.scheduling.percent)
        assertNull(bothEmpty.previous!!.adherencePointDelta)
    }

    @Test
    fun theSameIdentityIsCountedOnce() {
        val row = missed(monday)
        val summary = summarize(listOf(row, row))
        assertEquals(1, summary.missedCount)
    }

    private fun summarize(
        occurrences: List<ProjectedOccurrence>,
        start: LocalDate? = monday,
        end: LocalDate = friday,
        asOf: LocalDate = this.asOf
    ) = SchedulingAdherenceCalculator.summarize(occurrences, start, end, asOf)

    private fun done(date: LocalDate) = open(date, SessionStatus.COMPLETED)

    private fun missed(date: LocalDate) = open(date, null)

    private fun openToday(date: LocalDate) = open(date, SessionStatus.IN_PROGRESS)

    private fun skipped(date: LocalDate) = open(date, null).copy(skipped = true)

    private fun open(date: LocalDate, status: SessionStatus?): ProjectedOccurrence {
        return ProjectedOccurrence(
            identity = ProjectedIdentity.Recurring(5, 11, date),
            source = ProjectedSource.RECURRING,
            scheduleId = 1,
            scheduleName = "Strength",
            activationId = 5,
            slotId = 11,
            revisionId = 1,
            periodIndex = 0,
            nominalDate = date,
            scheduledDate = date,
            templateId = 80,
            templateName = "Pull",
            position = 0,
            materializedId = if (status == null) null else 20L,
            sessionId = if (status == null) null else 8L,
            sessionStatus = status,
            status = app.mymusclemap.domain.workout.statusFromSession(status)
        )
    }

    private fun project(
        start: LocalDate,
        end: LocalDate,
        purpose: ScheduleQueryPurpose = ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS,
        access: SchedulingAccess = SchedulingAccess(canActivelySchedule = true),
        schedules: List<ScheduleDefinition> = listOf(ScheduleDefinition(1, "Strength")),
        activations: List<RecurrenceActivation> = listOf(activation()),
        revisions: List<RecurrenceRevision> = listOf(revision(place())),
        stored: List<StoredScheduledWorkout> = emptyList()
    ): List<ProjectedOccurrence> {
        return SchedulingProjection.project(
            ProjectionRequest(start, end, purpose, access, schedules, activations, revisions, stored)
        )
    }

    private fun activation(
        id: Long = 5,
        scheduleId: Long = 1,
        startsOn: LocalDate = monday,
        plannedEndsOn: LocalDate? = null,
        stoppedOn: LocalDate? = null
    ): RecurrenceActivation {
        return RecurrenceActivation(
            id = id,
            scheduleId = scheduleId,
            startsOn = startsOn,
            plannedEndsOn = plannedEndsOn,
            stoppedOn = stoppedOn,
            cycleMode = ScheduleCycleMode.WEEKLY,
            cycleLengthDays = 7
        )
    }

    private fun revision(
        vararg placements: RecurrencePlacement,
        id: Long = 1,
        scheduleId: Long = 1,
        effectiveFrom: LocalDate = LocalDate.of(2026, 1, 5)
    ): RecurrenceRevision {
        return RecurrenceRevision(id, scheduleId, effectiveFrom, placements.toList())
    }

    private fun place(
        slotId: Long = 11,
        dayIndex: Int = 0,
        position: Int = 0,
        templateName: String = "Pull"
    ): RecurrencePlacement {
        return RecurrencePlacement(slotId, dayIndex, position, 80, templateName)
    }

    private fun stored(
        day: LocalDate,
        scheduledDate: LocalDate? = null,
        nominalDate: LocalDate? = null,
        activationId: Long = 5,
        slotId: Long = 11,
        cancelledAt: Long? = null,
        suspendedOn: LocalDate? = null,
        sessionStatus: SessionStatus? = null
    ): StoredScheduledWorkout {
        val nominal = nominalDate ?: day
        return StoredScheduledWorkout(
            id = 20,
            scheduledDate = scheduledDate ?: nominal,
            originalScheduledDate = nominal,
            nominalDate = nominal,
            templateId = 80,
            templateName = "Pull",
            activationId = activationId,
            slotId = slotId,
            periodIndex = 0,
            cancelledAt = cancelledAt,
            entitlementSuspendedOn = suspendedOn,
            sessionId = sessionStatus?.let { 8L },
            sessionStatus = sessionStatus,
            createdAt = 40
        )
    }

    private fun manual(
        id: Long,
        date: LocalDate,
        cancelledAt: Long? = null,
        sessionStatus: SessionStatus? = null
    ): StoredScheduledWorkout {
        return StoredScheduledWorkout(
            id = id,
            scheduledDate = date,
            originalScheduledDate = date,
            nominalDate = null,
            templateId = 80,
            templateName = "Pull",
            activationId = null,
            slotId = null,
            periodIndex = null,
            cancelledAt = cancelledAt,
            entitlementSuspendedOn = null,
            sessionId = sessionStatus?.let { 8L },
            sessionStatus = sessionStatus,
            createdAt = 41
        )
    }
}
