package app.mymusclemap.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.calendar.CalendarWorkoutMark
import app.mymusclemap.domain.calendar.WeekCalendar
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.schedule.CycleDrafts
import app.mymusclemap.domain.schedule.CycleEdit
import app.mymusclemap.domain.schedule.PlanCalendarWindow
import app.mymusclemap.domain.schedule.PlanWorkoutSource
import app.mymusclemap.domain.schedule.ProContinuityHistory
import app.mymusclemap.domain.schedule.ScheduleMutation
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduleStopReason
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlanCalendarRepositoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-04-09T12:00:00Z"), ZoneOffset.UTC)
    private val monday = LocalDate.of(2026, 4, 6)
    private val thursday = LocalDate.of(2026, 4, 9)
    private val friday = LocalDate.of(2026, 4, 10)
    private val nextMonday = LocalDate.of(2026, 4, 13)
    private var today = thursday

    @Test
    fun onePlannedWorkoutComesFromTheSchedulingRepository() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Push"))
            activate(database, schedule, monday, null)
            val window = load(database, monday, monday.plusDays(6))
            val row = window.rows.getValue(thursday).single()
            assertEquals("Push", row.templateName)
            assertEquals(ScheduledWorkoutStatus.PLANNED, row.status)
            val source = row.source as PlanWorkoutSource.Schedule
            assertEquals("Strength", source.name)
            assertEquals(ScheduleCycleMode.WEEKLY, source.mode)
            assertEquals(3, source.dayIndex)
            assertEquals(7, source.lengthDays)
            assertEquals(CalendarWorkoutMark.Planned, window.days.getValue(thursday).mark)
            assertNull(window.days.getValue(thursday).counter)
            assertTrue(window.rows.getValue(monday).isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun multipleSchedulesAndSlotsStaySeparate() = runTest {
        val database = open()
        try {
            val strength = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Push", 3 to "Pull"))
            val cycling = cycle(database, "Cycling", "CUSTOM", 10, listOf(3 to "Zone 2"))
            activate(database, strength, monday, null)
            activate(database, cycling, monday, null)
            val window = load(database, thursday, thursday)
            val rows = window.rows.getValue(thursday)
            assertEquals(3, rows.size)
            assertEquals(setOf("Push", "Pull", "Zone 2"), rows.map { it.templateName }.toSet())
            assertEquals(setOf("Strength", "Cycling"), rows.map { (it.source as PlanWorkoutSource.Schedule).name }.toSet())
            val zone = rows.single { it.templateName == "Zone 2" }.source as PlanWorkoutSource.Schedule
            assertEquals(ScheduleCycleMode.CUSTOM, zone.mode)
            assertEquals(3, zone.dayIndex)
            assertEquals(10, zone.lengthDays)
            assertEquals("0/3", window.days.getValue(thursday).counter)
        } finally {
            database.close()
        }
    }

    @Test
    fun identicalTemplatesFromIndependentSchedulesBothCount() = runTest {
        val database = open()
        try {
            val first = cycle(database, "Strength A", "AB", 14, listOf(3 to "Push"))
            val second = cycle(database, "Strength B", "AB", 14, listOf(3 to "Push"))
            activate(database, first, monday, null)
            activate(database, second, monday, null)
            val window = load(database, thursday, thursday)
            val rows = window.rows.getValue(thursday)
            assertEquals(listOf("Push", "Push"), rows.map { it.templateName })
            assertEquals(
                setOf("Strength A", "Strength B"),
                rows.map { (it.source as PlanWorkoutSource.Schedule).name }.toSet()
            )
            assertTrue(rows.map { it.key }.distinct().size == 2)
            assertEquals("0/2", window.days.getValue(thursday).counter)
            assertTrue(rows.all { (it.source as PlanWorkoutSource.Schedule).dayIndex == 3 })
        } finally {
            database.close()
        }
    }

    @Test
    fun manualAndRecurringWorkoutsShareTheDay() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Push"))
            activate(database, schedule, monday, null)
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    scheduledDate = thursday.toString(),
                    originalScheduledDate = thursday.toString(),
                    templateId = null,
                    templateName = "Easy Run",
                    createdAt = 5
                )
            )
            val rows = load(database, thursday, thursday).rows.getValue(thursday)
            assertEquals(setOf("Push", "Easy Run"), rows.map { it.templateName }.toSet())
            assertEquals(PlanWorkoutSource.None, rows.single { it.templateName == "Easy Run" }.source)
        } finally {
            database.close()
        }
    }

    @Test
    fun completedAndInProgressScheduledWorkoutsKeepTheirOwnState() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Push", 3 to "Pull"))
            val activation = activate(database, schedule, monday, null)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            finish(database, activation, slots[0].id, thursday, 11, "COMPLETED")
            finish(database, activation, slots[1].id, thursday, 12, "IN_PROGRESS")
            val window = load(database, thursday, thursday)
            val rows = window.rows.getValue(thursday)
            assertEquals(ScheduledWorkoutStatus.COMPLETED, rows.single { it.sessionId == 11L }.status)
            assertEquals(ScheduledWorkoutStatus.IN_PROGRESS, rows.single { it.sessionId == 12L }.status)
            assertEquals(CalendarWorkoutMark.Planned, window.days.getValue(thursday).mark)
            assertEquals("1/2", window.days.getValue(thursday).counter)
        } finally {
            database.close()
        }
    }

    @Test
    fun completionRatiosIgnoreCancelledWorkouts() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Push", 3 to "Pull", 3 to "Legs"))
            val activation = activate(database, schedule, monday, null)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            finish(database, activation, slots[0].id, thursday, 21, "COMPLETED")
            finish(database, activation, slots[1].id, thursday, 22, null)
            finish(database, activation, slots[2].id, thursday, 23, null, cancelled = true)
            val one = load(database, thursday, thursday).days.getValue(thursday)
            assertEquals("1/2", one.counter)
            assertEquals(CalendarWorkoutMark.Planned, one.mark)
            database.workoutSessionDao().insertSession(session(22, 22, "COMPLETED", thursday.toString(), "Push"))
            val full = load(database, thursday, thursday).days.getValue(thursday)
            assertEquals("2/2", full.counter)
            assertEquals(CalendarWorkoutMark.Completed, full.mark)
        } finally {
            database.close()
        }
    }

    @Test
    fun anUnscheduledCompletionDoesNotFinishThePlannedOccurrence() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Push"))
            activate(database, schedule, monday, null)
            database.workoutSessionDao().insertSession(session(40, null, "COMPLETED", thursday.toString(), "Easy Run"))
            val window = load(database, thursday, thursday)
            val rows = window.rows.getValue(thursday)
            assertEquals(ScheduledWorkoutStatus.PLANNED, rows.single { it.templateName == "Push" }.status)
            assertEquals(ScheduledWorkoutStatus.COMPLETED, rows.single { it.templateName == "Easy Run" }.status)
            assertEquals(CalendarWorkoutMark.Planned, window.days.getValue(thursday).mark)
            assertNull(window.days.getValue(thursday).counter)
        } finally {
            database.close()
        }
    }

    @Test
    fun threeCompletedScheduledWorkoutsFillTheDay() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Push", 3 to "Pull", 3 to "Legs"))
            val activation = activate(database, schedule, monday, null)
            database.schedulingDao().slotsForSchedule(schedule).forEachIndexed { index, slot ->
                finish(database, activation, slot.id, thursday, 30L + index, "COMPLETED")
            }
            val day = load(database, thursday, thursday).days.getValue(thursday)
            assertEquals("3/3", day.counter)
            assertEquals(CalendarWorkoutMark.Completed, day.mark)
        } finally {
            database.close()
        }
    }

    @Test
    fun deactivationKeepsTheMissedPastDayAndDropsTheFuture() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(0 to "Push"))
            activate(database, schedule, monday, null)
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).deactivate(schedule)
            val window = load(database, monday, nextMonday, today = friday)
            assertEquals(ScheduledWorkoutStatus.PLANNED, window.rows.getValue(monday).single().status)
            assertEquals("Strength", (window.rows.getValue(monday).single().source as PlanWorkoutSource.Schedule).name)
            assertTrue(window.rows.getValue(nextMonday).isEmpty())
            assertTrue(window.rows.getValue(friday).isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun aCompletedPastWorkoutRemainsAfterDeactivation() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(0 to "Push"))
            val activation = activate(database, schedule, monday, null)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single()
            finish(database, activation, slot.id, monday, 31, "COMPLETED")
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).deactivate(schedule)
            val row = load(database, monday, nextMonday, today = friday).rows.getValue(monday).single()
            assertEquals(ScheduledWorkoutStatus.COMPLETED, row.status)
            assertEquals(31L, row.sessionId)
            assertEquals("Strength", (row.source as PlanWorkoutSource.Schedule).name)
        } finally {
            database.close()
        }
    }

    @Test
    fun naturalExpirationStopsFuturePlanning() = runTest {
        val database = open()
        try {
            val lastDay = LocalDate.of(2026, 4, 8)
            val dayAfter = lastDay.plusDays(1)
            today = lastDay
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(0 to "Push", 2 to "Pull"))
            val activation = activate(database, schedule, monday, lastDay)
            val slot = database.schedulingDao().slotsForSchedule(schedule).first()
            finish(database, activation, slot.id, monday, 31, "COMPLETED")
            val included = load(database, monday, nextMonday, today = lastDay)
            assertEquals("Pull", included.rows.getValue(lastDay).single().templateName)
            assertNull(database.schedulingDao().getActivations().single().stoppedOn)
            today = dayAfter
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).releaseExpired()
            val stopped = database.schedulingDao().getActivations().single()
            assertEquals(ScheduleStopReason.COMPLETED.name, stopped.stopReason)
            assertEquals(dayAfter.toString(), stopped.stoppedOn)
            assertNull(stopped.openScheduleId)
            val window = load(database, monday, nextMonday, today = dayAfter)
            val completed = window.rows.getValue(monday).single()
            assertEquals(ScheduledWorkoutStatus.COMPLETED, completed.status)
            assertEquals(31L, completed.sessionId)
            assertEquals("Pull", window.rows.getValue(lastDay).single().templateName)
            assertTrue(window.rows.getValue(dayAfter).isEmpty())
            assertTrue(window.rows.getValue(nextMonday).isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun entitlementExpirationRemovesActivePlanningAndKeepsThePast() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(0 to "Push"))
            activate(database, schedule, monday, null)
            SchedulingEntitlementReconciler(
                database = database,
                clock = clock,
                sources = { EntitlementSources() },
                subscriptionEvidence = {
                    SubscriptionReconciliationEvidence(false, null, false, true, false)
                },
                continuity = { ProContinuityHistory.Unknown }
            ).reconcile()
            assertEquals(
                ScheduleStopReason.ENTITLEMENT.name,
                database.schedulingDao().getActivations().single().stopReason
            )
            val window = load(database, monday, nextMonday, planning = false)
            assertEquals(1, window.rows.getValue(monday).size)
            assertTrue(window.rows.getValue(thursday).isEmpty())
            assertTrue(window.rows.getValue(nextMonday).isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun aFreeAccountSeesCompletedHistoryAndNotTheLivePlan() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(0 to "Push", 3 to "Pull"))
            val activation = activate(database, schedule, monday, null)
            val mondaySlot = database.schedulingDao().slotsForSchedule(schedule).first()
            finish(database, activation, mondaySlot.id, monday, 33, "COMPLETED")
            val window = load(database, monday, nextMonday, planning = false)
            assertEquals(ScheduledWorkoutStatus.COMPLETED, window.rows.getValue(monday).single().status)
            assertTrue(window.rows.getValue(thursday).isEmpty())
            assertTrue(window.rows.getValue(nextMonday).isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun theVisibleRangeDoesNotIncludeDaysOutsideIt() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(0 to "Push"))
            activate(database, schedule, monday, null)
            val window = load(database, nextMonday, nextMonday.plusDays(6))
            assertEquals(setOf<LocalDate>(), window.days.keys.filter { it.isBefore(nextMonday) }.toSet())
            assertTrue(window.days.keys.all { !it.isBefore(nextMonday) && !it.isAfter(nextMonday.plusDays(6)) })
            assertEquals(1, window.rows.getValue(nextMonday).size)
        } finally {
            database.close()
        }
    }

    @Test
    fun browsingADistantWeekWritesNothing() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(0 to "Push"))
            activate(database, schedule, monday, null)
            val workouts = stored(database)
            val activations = database.schedulingDao().getActivations().size
            val distant = WeekCalendar.start(LocalDate.of(2034, 6, 7))
            val window = load(database, distant, WeekCalendar.end(distant))
            assertEquals(workouts, stored(database))
            assertEquals(0, workouts)
            assertEquals(activations, database.schedulingDao().getActivations().size)
            assertEquals(1, window.rows.getValue(distant).size)
            assertEquals(ScheduledWorkoutStatus.PLANNED, window.rows.getValue(distant).single().status)
        } finally {
            database.close()
        }
    }

    @Test
    fun twoLinkedCompletionsFillTheDayAndANewReaderSeesThem() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Láb", 3 to "Neck"))
            val activation = activate(database, schedule, monday, null)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            val before = load(database, thursday, thursday)
            assertEquals(CalendarWorkoutMark.Planned, before.days.getValue(thursday).mark)
            assertEquals("0/2", before.days.getValue(thursday).counter)
            assertEquals(2, before.rows.getValue(thursday).size)
            finish(database, activation, slots[0].id, thursday, 41, "COMPLETED", name = "Láb")
            val partial = load(database, thursday, thursday)
            assertEquals(CalendarWorkoutMark.Planned, partial.days.getValue(thursday).mark)
            assertEquals("1/2", partial.days.getValue(thursday).counter)
            assertEquals(2, partial.rows.getValue(thursday).size)
            finish(database, activation, slots[1].id, thursday, 42, "COMPLETED", name = "Neck")
            val filled = load(database, thursday, thursday)
            assertEquals(CalendarWorkoutMark.Completed, filled.days.getValue(thursday).mark)
            assertEquals("2/2", filled.days.getValue(thursday).counter)
            assertEquals(setOf(ScheduledWorkoutStatus.COMPLETED), filled.rows.getValue(thursday).map { it.status }.toSet())
            assertEquals(2, filled.rows.getValue(thursday).size)
            val reread = PlanCalendarRepository(
                SchedulingRepository(database.schedulingDao()),
                database.workoutSessionDao()
            ).observe(thursday, thursday, thursday, SchedulingAccess(true)).first()
            assertEquals(CalendarWorkoutMark.Completed, reread.days.getValue(thursday).mark)
            assertEquals(2, reread.rows.getValue(thursday).size)
        } finally {
            database.close()
        }
    }

    @Test
    fun unlinkedSessionsDoNotFulfillSameTemplateObligations() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Láb", 3 to "Láb"))
            activate(database, schedule, monday, null)
            database.workoutSessionDao().insertSession(session(71, null, "COMPLETED", thursday.toString(), "Láb"))
            database.workoutSessionDao().insertSession(session(72, null, "COMPLETED", thursday.toString(), "Láb"))
            val window = load(database, thursday, thursday)
            val rows = window.rows.getValue(thursday)
            assertEquals(4, rows.size)
            assertEquals(2, rows.count { it.status == ScheduledWorkoutStatus.PLANNED })
            assertEquals(2, rows.count { it.status == ScheduledWorkoutStatus.COMPLETED && it.materializedId == null })
            assertEquals(CalendarWorkoutMark.Planned, window.days.getValue(thursday).mark)
            assertEquals("0/2", window.days.getValue(thursday).counter)
            val outstanding = rows.filter { it.status == ScheduledWorkoutStatus.PLANNED }
            val shown = app.mymusclemap.domain.DaySheetFactory.unexplainedPlanNames(outstanding, emptyList())
            assertEquals(outstanding.map { it.templateName }, shown)
        } finally {
            database.close()
        }
    }

    @Test
    fun aLinkedManualCompletionFillsOnlyThatOccurrence() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Neck"))
            activate(database, schedule, monday, null)
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    id = 80,
                    scheduledDate = thursday.toString(),
                    originalScheduledDate = thursday.toString(),
                    templateId = 1,
                    templateName = "Láb",
                    createdAt = 5
                )
            )
            database.workoutSessionDao().insertSession(session(80, 80, "COMPLETED", thursday.toString(), "Láb"))
            val rows = load(database, thursday, thursday).rows.getValue(thursday)
            assertEquals(ScheduledWorkoutStatus.COMPLETED, rows.single { it.templateName == "Láb" }.status)
            assertEquals(ScheduledWorkoutStatus.PLANNED, rows.single { it.templateName == "Neck" }.status)
            assertEquals(2, rows.size)
        } finally {
            database.close()
        }
    }

    @Test
    fun anotherAccountDoesNotSeeThisCalendar() = runTest {
        val database = open()
        val other = open()
        try {
            val schedule = cycle(database, "Strength", "WEEKLY", 7, listOf(3 to "Push"))
            activate(database, schedule, monday, null)
            val here = load(database, thursday, thursday)
            val there = load(other, thursday, thursday)
            assertEquals("Push", here.rows.getValue(thursday).single().templateName)
            assertTrue(there.rows.getValue(thursday).isEmpty())
        } finally {
            database.close()
            other.close()
        }
    }

    @Test
    fun activeAbEditKeepsWeekAOnThisFridayAndWeekBOnTheNextFriday() = runTest {
        val database = open()
        try {
            today = LocalDate.of(2026, 12, 4)
            val friday = today
            val nextFriday = friday.plusDays(7)
            val cycles = ScheduleCycleRepository(database, clock, dates())
            val id = (ScheduleCatalogRepository(database, clock).create("Split") as ScheduleMutation.Saved).id
            val pushId = database.workoutTemplateDao().insertTemplate(template("Push Day"))
            val legsId = database.workoutTemplateDao().insertTemplate(template("Legs"))
            val pullId = database.workoutTemplateDao().insertTemplate(template("Pull Day"))
            var key = -1L
            var draft = (cycles.load(id) as CycleEditorLoad.Ready).document.draft
            draft = updated(CycleDrafts.changeMode(draft, ScheduleCycleMode.AB, key, confirmTruncate = false)) { key = it }
            draft = updated(CycleDrafts.addWorkout(draft, 4, pushId, "Push Day", key)) { key = it }
            draft = updated(CycleDrafts.addWorkout(draft, 11, legsId, "Legs", key)) { key = it }
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Split", draft))
            activate(database, id, friday, null)

            val before = load(database, friday, nextFriday, today = friday)
            val originalA = before.rows.getValue(friday).single()
            val originalB = before.rows.getValue(nextFriday).single()
            assertEquals("Push Day", originalA.templateName)
            assertEquals(4, (originalA.source as PlanWorkoutSource.Schedule).dayIndex)
            assertEquals("Legs", originalB.templateName)
            assertEquals(11, (originalB.source as PlanWorkoutSource.Schedule).dayIndex)
            assertTrue(originalA.key.endsWith(friday.toString()))
            assertTrue(originalB.key.endsWith(nextFriday.toString()))

            val loaded = (cycles.load(id) as CycleEditorLoad.Ready).document.draft
            val copied = CycleDrafts.copyWeekAToB(loaded, -1, confirmReplace = true) as CycleEdit.Updated
            val weekBSlot = copied.draft.onDay(11).single()
            val replaced = CycleDrafts.replaceTemplate(
                copied.draft,
                weekBSlot.key,
                pullId,
                "Pull Day",
                copied.nextKey
            ) as CycleEdit.Updated
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Split", replaced.draft))

            val revisions = database.schedulingDao().revisionsForSchedule(id)
            assertEquals(listOf(friday.toString(), friday.plusDays(1).toString()), revisions.map { it.effectiveFrom })
            val originalPlacements = database.schedulingDao().placementsForRevision(revisions.first().id)
            val pendingPlacements = database.schedulingDao().placementsForRevision(revisions.last().id)
            assertEquals("Push Day", originalPlacements.single { it.dayIndex == 4 }.templateName)
            assertEquals("Legs", originalPlacements.single { it.dayIndex == 11 }.templateName)
            assertEquals("Push Day", pendingPlacements.single { it.dayIndex == 4 }.templateName)
            assertEquals("Pull Day", pendingPlacements.single { it.dayIndex == 11 }.templateName)
            assertEquals(
                originalPlacements.single { it.dayIndex == 4 }.slotId,
                pendingPlacements.single { it.dayIndex == 4 }.slotId
            )
            assertTrue(
                pendingPlacements.single { it.dayIndex == 11 }.slotId !=
                    pendingPlacements.single { it.dayIndex == 4 }.slotId
            )

            val after = load(database, friday.minusDays(4), nextFriday, today = friday)
            val kept = after.rows.getValue(friday).single()
            val edited = after.rows.getValue(nextFriday).single()
            assertEquals("Push Day", kept.templateName)
            assertEquals(4, (kept.source as PlanWorkoutSource.Schedule).dayIndex)
            assertEquals(originalA.key, kept.key)
            assertEquals("Pull Day", edited.templateName)
            assertEquals(11, (edited.source as PlanWorkoutSource.Schedule).dayIndex)
            assertTrue(edited.key.endsWith(nextFriday.toString()))
            assertTrue(edited.key != kept.key)
            assertEquals(0, stored(database))
            assertEquals(CalendarWorkoutMark.Planned, after.days.getValue(friday).mark)
            assertEquals(CalendarWorkoutMark.Planned, after.days.getValue(nextFriday).mark)
        } finally {
            database.close()
        }
    }

    @Test
    fun aMovedOccurrenceIsListedOnItsEffectiveDate() = runTest {
        val database = open()
        try {
            val schedule = cycle(database, "Split", "AB", 14, listOf(3 to "Push Day"))
            val activation = activate(database, schedule, monday, null)
            val placement = database.schedulingDao().placementsForRevision(
                database.schedulingDao().revisionsForSchedule(schedule).single().id
            ).single()
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    scheduledDate = friday.toString(),
                    originalScheduledDate = thursday.toString(),
                    templateId = 1,
                    templateName = "Push Day",
                    createdAt = 1,
                    activationId = activation,
                    slotId = placement.slotId,
                    periodIndex = 0,
                    nominalDate = thursday.toString()
                )
            )
            val window = load(database, monday, friday, today = thursday)
            assertTrue(window.rows.getValue(thursday).isEmpty())
            val moved = window.rows.getValue(friday).single()
            assertEquals("Push Day", moved.templateName)
            assertTrue(moved.key.endsWith(thursday.toString()))
            assertEquals(3, (moved.source as PlanWorkoutSource.Schedule).dayIndex)
        } finally {
            database.close()
        }
    }

    @Test
    fun aMaterializedOverrideSurvivesTheNextRevision() = runTest {
        val database = open()
        try {
            today = thursday
            val schedule = cycle(database, "Split", "WEEKLY", 7, listOf(3 to "Push Day"))
            val activation = activate(database, schedule, monday, null)
            val placement = database.schedulingDao().placementsForRevision(
                database.schedulingDao().revisionsForSchedule(schedule).single().id
            ).single()
            val workoutId = database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    scheduledDate = thursday.toString(),
                    originalScheduledDate = thursday.toString(),
                    templateId = 1,
                    templateName = "Pull Day",
                    createdAt = 1,
                    activationId = activation,
                    slotId = placement.slotId,
                    periodIndex = 0,
                    nominalDate = thursday.toString()
                )
            )
            val cycles = ScheduleCycleRepository(database, clock, dates())
            val loaded = (cycles.load(schedule) as CycleEditorLoad.Ready).document.draft
            val slot = loaded.slots.single()
            val replaced = CycleDrafts.replaceTemplate(loaded, slot.key, 1, "Legs", -1) as CycleEdit.Updated
            assertEquals(CycleEditorSave.Saved, cycles.save(schedule, "Split", replaced.draft))
            val window = load(database, thursday, thursday.plusDays(7), today = thursday)
            val kept = window.rows.getValue(thursday).single()
            val keptAction = kept.action as app.mymusclemap.domain.schedule.PlanWorkoutAction.Recurring
            assertEquals("Pull Day", kept.templateName)
            assertEquals(placement.slotId, keptAction.slotId)
            assertEquals(thursday, keptAction.nominalDate)
            assertTrue(kept.key.endsWith(thursday.toString()))
            assertTrue(workoutId > 0L)
            val next = window.rows.getValue(thursday.plusDays(7)).single()
            assertEquals("Legs", next.templateName)
            assertTrue(next.key.endsWith(thursday.plusDays(7).toString()))
        } finally {
            database.close()
        }
    }

    private fun updated(edit: CycleEdit, keepKey: (Long) -> Unit): app.mymusclemap.domain.schedule.CycleDraft {
        val updated = edit as CycleEdit.Updated
        keepKey(updated.nextKey)
        return updated.draft
    }

    private fun template(name: String): WorkoutTemplateEntity {
        return WorkoutTemplateEntity(0, name, name.lowercase().replace(' ', '-'), null, false, 1, 1)
    }

    private suspend fun load(
        database: WeightDatabase,
        start: LocalDate,
        end: LocalDate,
        today: LocalDate = thursday,
        planning: Boolean = true
    ): PlanCalendarWindow {
        return PlanCalendarRepository(
            SchedulingRepository(database.schedulingDao()),
            database.workoutSessionDao()
        ).observe(start, end, today, SchedulingAccess(planning)).first()
    }

    private suspend fun stored(database: WeightDatabase): Int {
        return database.schedulingDao().observeTouching("2000-01-01", "2099-12-31").first().size
    }

    private suspend fun activate(
        database: WeightDatabase,
        scheduleId: Long,
        startsOn: LocalDate,
        endsOn: LocalDate?
    ): Long {
        val result = ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements)
            .activate(scheduleId, startsOn, endsOn)
        return (result as ActivationResult.Activated).id
    }

    private suspend fun finish(
        database: WeightDatabase,
        activationId: Long,
        slotId: Long,
        date: LocalDate,
        workoutId: Long,
        status: String?,
        cancelled: Boolean = false,
        name: String = "Push"
    ) {
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = workoutId,
                scheduledDate = date.toString(),
                originalScheduledDate = date.toString(),
                templateId = 1,
                templateName = name,
                createdAt = workoutId,
                cancelledAt = if (cancelled) 1L else null,
                activationId = activationId,
                slotId = slotId,
                periodIndex = 0,
                nominalDate = date.toString()
            )
        )
        if (status != null) {
            database.workoutSessionDao().insertSession(
                session(workoutId, workoutId, status, date.toString(), name)
            )
        }
    }

    private fun session(
        id: Long,
        scheduledWorkoutId: Long?,
        status: String,
        date: String,
        name: String
    ): WorkoutSessionEntity {
        return WorkoutSessionEntity(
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
            clientWorkoutId = "session-$id"
        )
    }

    private suspend fun cycle(
        database: WeightDatabase,
        name: String,
        mode: String,
        length: Int,
        days: List<Pair<Int, String>>
    ): Long {
        val id = (ScheduleCatalogRepository(database, clock).create(name) as ScheduleMutation.Saved).id
        if (database.workoutTemplateDao().getById(1) == null) {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
        }
        val revision = database.schedulingDao().insertRevision(
            WorkoutScheduleRevisionEntity(
                scheduleId = id,
                effectiveFrom = "2026-04-06",
                cycleMode = mode,
                cycleLengthDays = length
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
