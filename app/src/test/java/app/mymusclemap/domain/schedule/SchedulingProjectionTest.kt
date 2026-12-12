package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.domain.workout.SessionStatus
import app.mymusclemap.domain.workout.projectedStartChoices
import app.mymusclemap.domain.workout.toQuickStartOrNull
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulingProjectionTest {
    private val monday = LocalDate.of(2026, 3, 2)
    private val wednesday = LocalDate.of(2026, 3, 4)
    private val thursday = LocalDate.of(2026, 3, 5)
    private val friday = LocalDate.of(2026, 3, 6)
    private val sunday = LocalDate.of(2026, 3, 8)
    private val allowed = SchedulingAccess(canActivelySchedule = true)

    @Test
    fun virtualOccurrenceHasNoDatabaseRow() {
        val result = project(monday, monday)

        val occurrence = result.single()
        assertEquals(ProjectedSource.RECURRING, occurrence.source)
        assertEquals(ProjectedIdentity.Recurring(5, 11, monday), occurrence.identity)
        assertEquals(1L, occurrence.scheduleId)
        assertEquals("Strength", occurrence.scheduleName)
        assertEquals(monday, occurrence.nominalDate)
        assertEquals(monday, occurrence.scheduledDate)
        assertEquals("Pull", occurrence.templateName)
        assertNull(occurrence.materializedId)
        assertNull(occurrence.sessionId)
        assertEquals(ScheduledWorkoutStatus.PLANNED, occurrence.status)
    }

    @Test
    fun materializedRowReplacesTheVirtualOccurrence() {
        val result = project(
            wednesday,
            wednesday,
            revisions = listOf(revision(place(dayIndex = 2, templateName = "Pull"))),
            stored = listOf(recurring(templateName = "Push", day = wednesday))
        )

        val occurrence = result.single()
        assertEquals(20L, occurrence.materializedId)
        assertEquals("Push", occurrence.templateName)
        assertEquals(ProjectedIdentity.Recurring(5, 11, wednesday), occurrence.identity)
    }

    @Test
    fun materializedCompletionComesFromTheLinkedSession() {
        val completed = project(
            wednesday,
            wednesday,
            revisions = listOf(revision(place(dayIndex = 2))),
            stored = listOf(recurring(day = wednesday, sessionId = 8, sessionStatus = SessionStatus.COMPLETED))
        )
        val started = project(
            wednesday,
            wednesday,
            revisions = listOf(revision(place(dayIndex = 2))),
            stored = listOf(recurring(day = wednesday, sessionId = 9, sessionStatus = SessionStatus.IN_PROGRESS))
        )

        assertEquals(ScheduledWorkoutStatus.COMPLETED, completed.single().status)
        assertEquals(8L, completed.single().sessionId)
        assertEquals(ScheduledWorkoutStatus.IN_PROGRESS, started.single().status)
        assertEquals(9L, started.single().sessionId)
    }

    @Test
    fun skippedOccurrenceIsNotAnObligation() {
        val result = project(
            wednesday,
            wednesday,
            revisions = listOf(revision(place(dayIndex = 2))),
            stored = listOf(recurring(day = wednesday, cancelledAt = 50L))
        )

        assertEquals(1, result.size)
        assertTrue(result.single().skipped)
    }

    @Test
    fun rescheduledOccurrenceEntersAndLeavesTheRequestedDay() {
        val moved = recurring(scheduledDate = friday, nominalDate = wednesday)
        val onFriday = project(
            friday,
            friday,
            revisions = listOf(revision(place(dayIndex = 2))),
            stored = listOf(moved)
        )
        val onWednesday = project(
            wednesday,
            wednesday,
            revisions = listOf(revision(place(dayIndex = 2))),
            stored = listOf(moved)
        )

        assertEquals(wednesday, onFriday.single().nominalDate)
        assertEquals(friday, onFriday.single().scheduledDate)
        assertEquals(20L, onFriday.single().materializedId)
        assertTrue(onWednesday.isEmpty())
    }

    @Test
    fun twoSchedulesKeepTheSameTemplateDistinct() {
        val result = project(
            monday,
            monday,
            schedules = listOf(ScheduleDefinition(1, "Strength"), ScheduleDefinition(2, "Conditioning")),
            activations = listOf(
                activation(id = 5, scheduleId = 1),
                activation(id = 6, scheduleId = 2)
            ),
            revisions = listOf(
                revision(place(slotId = 11), id = 1, scheduleId = 1),
                revision(place(slotId = 12), id = 2, scheduleId = 2)
            ),
            stored = listOf(
                recurring(
                    id = 20,
                    activationId = 5,
                    slotId = 11,
                    day = monday,
                    sessionId = 8,
                    sessionStatus = SessionStatus.COMPLETED
                )
            )
        )

        assertEquals(listOf(1L, 2L), result.map { it.scheduleId })
        assertEquals(listOf(ScheduledWorkoutStatus.COMPLETED, ScheduledWorkoutStatus.PLANNED), result.map { it.status })
        assertEquals(setOf(5L, 6L), result.map { it.activationId }.toSet())
        assertTrue(result.all { it.templateId == 80L })
    }

    @Test
    fun oneScheduleCanPlaceSeveralWorkoutsOnTheSameDay() {
        val result = project(
            monday,
            monday,
            revisions = listOf(
                revision(
                    place(slotId = 12, position = 1, templateName = "Second"),
                    place(slotId = 11, position = 0, templateName = "First")
                )
            )
        )

        assertEquals(listOf(11L, 12L), result.map { it.slotId })
        assertEquals(listOf("First", "Second"), result.map { it.templateName })
        assertTrue(result.all { it.scheduledDate == monday && it.scheduleId == 1L })
    }

    @Test
    fun manualAndRecurringWorkoutsStayDistinctOnTheSameDay() {
        val result = project(
            monday,
            monday,
            stored = listOf(manual(id = 9, date = monday, templateName = "Pull"))
        )

        assertEquals(listOf(ProjectedSource.RECURRING, ProjectedSource.MANUAL), result.map { it.source })
        assertEquals(ProjectedIdentity.Recurring(5, 11, monday), result[0].identity)
        assertEquals(ProjectedIdentity.Manual(9), result[1].identity)
        assertTrue(result.all { it.templateName == "Pull" && it.scheduledDate == monday })
    }

    @Test
    fun anUnlinkedSessionDoesNotCompleteTheOccurrence() {
        val result = project(
            monday,
            monday,
            stored = listOf(recurring(day = monday, sessionId = null, sessionStatus = null))
        )

        assertEquals(ScheduledWorkoutStatus.PLANNED, result.single().status)
        assertNull(result.single().sessionId)
    }

    @Test
    fun midCycleRevisionKeepsWednesdayAndFriday() {
        val result = project(
            monday,
            sunday,
            revisions = listOf(
                revision(place(dayIndex = 2), id = 1, effectiveFrom = LocalDate.of(2026, 1, 5)),
                revision(place(dayIndex = 4), id = 2, effectiveFrom = thursday)
            ),
            stored = listOf(
                recurring(
                    day = wednesday,
                    sessionId = 8,
                    sessionStatus = SessionStatus.COMPLETED
                )
            )
        )

        assertEquals(listOf(wednesday, friday), result.map { it.scheduledDate })
        assertEquals(listOf(1L, 2L), result.map { it.revisionId })
        assertEquals(listOf(0, 0), result.map { it.periodIndex })
        assertEquals(listOf(ScheduledWorkoutStatus.COMPLETED, ScheduledWorkoutStatus.PLANNED), result.map { it.status })
        assertEquals(listOf(20L, null), result.map { it.materializedId })
        assertEquals(11L, result.map { it.slotId }.toSet().single())
    }

    @Test
    fun historicalQueryKeepsMissedOccurrencesAfterDeactivation() {
        val stopped = activation(startsOn = monday, stoppedOn = LocalDate.of(2026, 3, 16))
        val historical = project(
            monday,
            LocalDate.of(2026, 3, 22),
            purpose = ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS,
            activations = listOf(stopped)
        )
        val activeAfterStop = project(
            LocalDate.of(2026, 3, 16),
            LocalDate.of(2026, 3, 22),
            activations = listOf(stopped)
        )

        assertEquals(listOf(monday, LocalDate.of(2026, 3, 9)), historical.map { it.nominalDate })
        assertTrue(historical.all { it.materializedId == null && it.status == ScheduledWorkoutStatus.PLANNED })
        assertTrue(activeAfterStop.isEmpty())
    }

    @Test
    fun suspendedManualWorkoutIsExcluded() {
        val result = project(
            monday,
            friday,
            revisions = listOf(revision(place(dayIndex = 0), place(dayIndex = 4, slotId = 12, templateName = "Other"))),
            stored = listOf(
                manual(id = 9, date = monday, suspendedOn = monday),
                manual(id = 10, date = friday, templateName = "Other")
            )
        )

        assertEquals(
            listOf(
                ProjectedIdentity.Recurring(5, 11, monday),
                ProjectedIdentity.Recurring(5, 12, friday),
                ProjectedIdentity.Manual(10)
            ),
            result.map { it.identity }
        )
    }

    @Test
    fun activationBoundsIncludeTheStartAndExcludeTheStop() {
        val startedMidweek = project(
            monday,
            sunday,
            activations = listOf(activation(startsOn = thursday, plannedEndsOn = sunday)),
            revisions = listOf(revision(place(dayIndex = 0, templateName = "Monday"), place(dayIndex = 3, templateName = "Thursday")))
        )
        val stopped = project(
            monday,
            sunday,
            activations = listOf(activation(stoppedOn = thursday)),
            revisions = listOf(revision(place(dayIndex = 0), place(dayIndex = 3, slotId = 12)))
        )

        assertEquals(listOf(thursday), startedMidweek.map { it.nominalDate })
        assertEquals(listOf(monday), stopped.map { it.nominalDate })
    }

    @Test
    fun emptyAndInvertedRanges() {
        assertTrue(project(friday, monday).isEmpty())
        assertTrue(
            project(monday, monday, revisions = listOf(revision())).isEmpty()
        )
    }

    @Test
    fun singleDayAndFortyTwoDayWindowsStayInsideTheRequest() {
        val oneDay = project(monday, monday)
        val monthStart = monday
        val monthEnd = monday.plusDays(41)
        val month = project(monthStart, monthEnd)
        val distant = project(LocalDate.of(2099, 3, 2), LocalDate.of(2099, 3, 2))

        assertEquals(listOf(monday), oneDay.map { it.scheduledDate })
        assertEquals(6, month.size)
        assertTrue(month.all { !it.scheduledDate.isBefore(monthStart) && !it.scheduledDate.isAfter(monthEnd) })
        assertEquals(LocalDate.of(2099, 3, 2), distant.single().nominalDate)
        assertEquals(3809, distant.single().periodIndex)
    }

    @Test
    fun orderingDoesNotDependOnInputOrder() {
        val forward = project(monday, monday, stored = listOf(manual(id = 9, date = monday, templateName = "Extra")))
        val reversed = project(
            monday,
            monday,
            schedules = listOf(ScheduleDefinition(1, "Strength")).asReversed(),
            revisions = listOf(revision(place(slotId = 11, position = 0))).asReversed(),
            stored = listOf(manual(id = 9, date = monday, templateName = "Extra")).asReversed()
        )

        assertEquals(forward, reversed)
        assertEquals(listOf(ProjectedSource.RECURRING, ProjectedSource.MANUAL), forward.map { it.source })
    }

    @Test
    fun startRecognitionKeepsOnlyEligibleOccurrencesOnTheEffectiveDate() {
        val moved = project(
            friday,
            friday,
            revisions = listOf(revision(place(dayIndex = 2))),
            stored = listOf(recurring(scheduledDate = friday, nominalDate = wednesday))
        )
        val movedChoice = projectedStartChoices(moved, 80).single()
        assertEquals(wednesday, movedChoice.nominalDate)
        assertEquals(friday, moved.single().scheduledDate)
        assertNull(projectedStartChoices(
            project(wednesday, wednesday, revisions = listOf(revision(place(dayIndex = 2))), stored = listOf(recurring(scheduledDate = friday, nominalDate = wednesday))),
            80
        ).singleOrNull())

        val skipped = project(
            wednesday,
            wednesday,
            revisions = listOf(revision(place(dayIndex = 2))),
            stored = listOf(recurring(day = wednesday, cancelledAt = 50L))
        )
        assertTrue(projectedStartChoices(skipped, 80).isEmpty())

        val completed = project(
            monday,
            monday,
            stored = listOf(recurring(sessionId = 9, sessionStatus = SessionStatus.COMPLETED))
        )
        assertTrue(projectedStartChoices(completed, 80).isEmpty())

        val running = project(
            monday,
            monday,
            stored = listOf(recurring(sessionId = 9, sessionStatus = SessionStatus.IN_PROGRESS))
        )
        assertTrue(running.single().toQuickStartOrNull()?.inProgress == true)
        assertTrue(projectedStartChoices(running, 80).isEmpty())

        val suspended = project(
            monday,
            monday,
            stored = listOf(manual(id = 9, date = monday, suspendedOn = monday))
        )
        assertTrue(projectedStartChoices(suspended, 80).none { it.manual })

        val stopped = project(
            monday,
            sunday,
            activations = listOf(activation(stoppedOn = thursday)),
            revisions = listOf(revision(place(dayIndex = 0), place(dayIndex = 3, slotId = 12)))
        )
        assertEquals(listOf(monday), projectedStartChoices(stopped, 80).map { it.nominalDate })

        val blocked = SchedulingAccess(canActivelySchedule = false)
        assertTrue(projectedStartChoices(project(monday, monday, access = blocked), 80).isEmpty())
    }

    @Test
    fun freeAccountsSeeHistoryButNotTheActivePlan() {
        val blocked = SchedulingAccess(canActivelySchedule = false)
        assertTrue(project(monday, monday, access = blocked).isEmpty())
        assertEquals(1, project(monday, monday, purpose = ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS, access = blocked).size)
    }

    private fun project(
        start: LocalDate,
        end: LocalDate,
        purpose: ScheduleQueryPurpose = ScheduleQueryPurpose.ACTIVE_PLANNING,
        access: SchedulingAccess = allowed,
        schedules: List<ScheduleDefinition> = listOf(ScheduleDefinition(1, "Strength")),
        activations: List<RecurrenceActivation> = listOf(activation()),
        revisions: List<RecurrenceRevision> = listOf(revision(place())),
        stored: List<StoredScheduledWorkout> = emptyList()
    ): List<ProjectedOccurrence> {
        return SchedulingProjection.project(
            ProjectionRequest(
                start = start,
                endInclusive = end,
                purpose = purpose,
                access = access,
                schedules = schedules,
                activations = activations,
                revisions = revisions,
                stored = stored
            )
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
        templateId: Long? = 80,
        templateName: String = "Pull"
    ): RecurrencePlacement {
        return RecurrencePlacement(slotId, dayIndex, position, templateId, templateName)
    }

    private fun recurring(
        id: Long = 20,
        scheduledDate: LocalDate? = null,
        nominalDate: LocalDate? = null,
        day: LocalDate = monday,
        templateId: Long? = 80,
        templateName: String = "Pull",
        activationId: Long = 5,
        slotId: Long = 11,
        periodIndex: Int = 0,
        cancelledAt: Long? = null,
        sessionId: Long? = null,
        sessionStatus: SessionStatus? = null
    ): StoredScheduledWorkout {
        val nominal = nominalDate ?: day
        return StoredScheduledWorkout(
            id = id,
            scheduledDate = scheduledDate ?: nominal,
            originalScheduledDate = nominal,
            nominalDate = nominal,
            templateId = templateId,
            templateName = templateName,
            activationId = activationId,
            slotId = slotId,
            periodIndex = periodIndex,
            cancelledAt = cancelledAt,
            entitlementSuspendedOn = null,
            sessionId = sessionId,
            sessionStatus = sessionStatus,
            createdAt = 40
        )
    }

    private fun manual(
        id: Long,
        date: LocalDate,
        templateName: String = "Pull",
        suspendedOn: LocalDate? = null
    ): StoredScheduledWorkout {
        return StoredScheduledWorkout(
            id = id,
            scheduledDate = date,
            originalScheduledDate = date,
            nominalDate = null,
            templateId = 80,
            templateName = templateName,
            activationId = null,
            slotId = null,
            periodIndex = null,
            cancelledAt = null,
            entitlementSuspendedOn = suspendedOn,
            sessionId = null,
            sessionStatus = null,
            createdAt = 41
        )
    }
}
