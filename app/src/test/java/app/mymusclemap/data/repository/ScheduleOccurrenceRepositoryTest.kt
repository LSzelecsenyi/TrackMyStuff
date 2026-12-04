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
import app.mymusclemap.data.repository.WeightRepository
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.schedule.OccurrenceEditResult
import app.mymusclemap.domain.schedule.PlanWorkoutAction
import app.mymusclemap.domain.schedule.PlanCalendarDay
import app.mymusclemap.domain.schedule.PlanCalendarMerge
import app.mymusclemap.domain.schedule.PlanItem
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.domain.workout.StartWorkoutResult
import app.mymusclemap.domain.workout.toQuickStartOrNull
import app.mymusclemap.domain.schedule.RecurringOccurrenceTarget
import app.mymusclemap.domain.schedule.ScheduleMutation
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class ScheduleOccurrenceRepositoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-04-09T12:00:00Z"), ZoneOffset.UTC)
    private val monday = LocalDate.of(2026, 4, 6)
    private val wednesday = LocalDate.of(2026, 4, 8)
    private val thursday = LocalDate.of(2026, 4, 9)
    private val friday = LocalDate.of(2026, 4, 10)
    private val nextMonday = LocalDate.of(2026, 4, 13)
    private var today = thursday

    @Test
    fun movingMaterializesOnceAndKeepsTheNominalIdentity() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val first = edits(database).moveRecurring(target, friday)
            val saved = first as OccurrenceEditResult.Saved
            assertEquals(OccurrenceEditResult.Unchanged, edits(database).moveRecurring(target, friday))
            val row = database.scheduledWorkoutDao().findRecurring(activation, slot, thursday.toString())!!
            assertEquals(saved.id, row.id)
            assertEquals(friday.toString(), row.scheduledDate)
            assertEquals(thursday.toString(), row.nominalDate)
            assertEquals(activation, row.activationId)
            assertEquals(slot, row.slotId)
            val origin = project(database, monday, friday)
            assertTrue(origin.none { it.scheduledDate == thursday && it.templateName == "Pull" })
            assertEquals(1, origin.count { it.scheduledDate == friday && it.nominalDate == thursday })
            val away = project(database, nextMonday, nextMonday.plusDays(6))
            assertTrue(away.none { it.nominalDate == thursday })
        } finally {
            database.close()
        }
    }

    @Test
    fun movesAcrossWeeksMonthsAndYearsKeepOneRow() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            assertTrue(editor.moveRecurring(target, nextMonday) is OccurrenceEditResult.Saved)
            assertTrue(editor.moveRecurring(target, LocalDate.of(2026, 5, 4)) is OccurrenceEditResult.Saved)
            val year = editor.moveRecurring(target, LocalDate.of(2027, 1, 4)) as OccurrenceEditResult.Saved
            val row = database.scheduledWorkoutDao().findRecurring(activation, slot, thursday.toString())!!
            assertEquals(year.id, row.id)
            assertEquals("2027-01-04", row.scheduledDate)
            assertEquals(thursday.toString(), row.nominalDate)
            assertEquals(1, stored(database))
            val distant = project(database, LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 4))
            assertEquals(thursday, distant.single().nominalDate)
            val originalWeek = project(database, monday, friday)
            assertTrue(originalWeek.none { it.nominalDate == thursday })
        } finally {
            database.close()
        }
    }

    @Test
    fun replacingATemplateLeavesTheScheduleAndTheFollowingWeek() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(2, "Push", "push", null, false, 1, 1))
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val saved = edits(database).replaceRecurring(target, 2) as OccurrenceEditResult.Saved
            val row = database.scheduledWorkoutDao().getEntity(saved.id)!!
            assertEquals(2L, row.templateId)
            assertEquals("Push", row.templateName)
            assertEquals(thursday.toString(), row.nominalDate)
            val placement = database.schedulingDao().placementsForRevision(
                database.schedulingDao().revisionsForSchedule(schedule).single().id
            ).single()
            assertEquals("Pull", placement.templateName)
            val next = project(database, LocalDate.of(2026, 4, 16), LocalDate.of(2026, 4, 16)).single { it.slotId == slot }
            assertEquals("Pull", next.templateName)
            assertNull(next.materializedId)
            assertEquals(OccurrenceEditResult.Unchanged, edits(database).replaceRecurring(target, 2))
            assertEquals(saved.id, database.scheduledWorkoutDao().getEntity(saved.id)!!.id)
        } finally {
            database.close()
        }
    }

    @Test
    fun skipAndRestoreChangeTheObligationWithoutTouchingTheSchedule() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull", 3 to "Push", 3 to "Legs"))
            val activation = activate(database, schedule)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            val editor = edits(database)
            val skipped = RecurringOccurrenceTarget(activation, slots[2].id, thursday)
            assertTrue(editor.skipRecurring(skipped) is OccurrenceEditResult.Saved)
            assertEquals(OccurrenceEditResult.Unchanged, editor.skipRecurring(skipped))
            val day = project(database, thursday, thursday)
            assertEquals(2, day.count { !it.skipped })
            assertEquals(1, day.count { it.skipped })
            val counter = PlanCalendarDay.state(
                day.map { if (it.skipped) PlanItem.SKIPPED else PlanItem.PLANNED }
            )
            assertEquals(2, counter.scheduled)
            assertEquals(0, counter.completed)
            assertTrue(editor.restoreRecurring(skipped) is OccurrenceEditResult.Saved)
            assertEquals(3, project(database, thursday, thursday).count { !it.skipped })
            assertEquals(3, database.schedulingDao().placementsForRevision(
                database.schedulingDao().revisionsForSchedule(schedule).single().id
            ).size)
        } finally {
            database.close()
        }
    }

    @Test
    fun distinctIdentitiesMayShareADateAndTemplate() = runTest {
            val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
            val first = weekly(database, "Strength", listOf(3 to "Push", 3 to "Push"))
            val second = weekly(database, "Conditioning", listOf(3 to "Push"))
            val firstActivation = activate(database, first)
            val secondActivation = activate(database, second)
            val firstSlots = database.schedulingDao().slotsForSchedule(first)
            val secondSlot = database.schedulingDao().slotsForSchedule(second).single().id
            val editor = edits(database)
            listOf(
                RecurringOccurrenceTarget(firstActivation, firstSlots[0].id, thursday),
                RecurringOccurrenceTarget(firstActivation, firstSlots[1].id, thursday),
                RecurringOccurrenceTarget(secondActivation, secondSlot, thursday)
            ).forEach { target ->
                assertTrue(editor.skipRecurring(target) is OccurrenceEditResult.Saved)
                assertTrue(editor.restoreRecurring(target) is OccurrenceEditResult.Saved)
            }
            val manual = editor.scheduleManual(1, thursday) as OccurrenceEditResult.Saved
            assertEquals(OccurrenceEditResult.Duplicate, editor.scheduleManual(1, thursday))
            val rows = project(database, thursday, thursday)
            assertEquals(4, rows.size)
            assertEquals(4, rows.map { it.templateName }.count { it == "Push" })
            assertEquals(1, rows.count { it.materializedId == manual.id })
            assertEquals(4, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun manualSchedulingCanMoveReplaceAndCancel() = runTest {
        val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(2, "Pull", "pull", null, false, 1, 1))
            val editor = edits(database)
            val created = editor.scheduleManual(1, thursday) as OccurrenceEditResult.Saved
            val moved = editor.rescheduleManual(created.id, friday) as OccurrenceEditResult.Saved
            assertEquals(created.id, moved.id)
            val replaced = editor.replaceManual(created.id, 2) as OccurrenceEditResult.Saved
            assertEquals(created.id, replaced.id)
            val row = database.scheduledWorkoutDao().getEntity(created.id)!!
            assertEquals(friday.toString(), row.scheduledDate)
            assertEquals(2L, row.templateId)
            assertNull(row.activationId)
            assertNull(row.nominalDate)
            assertTrue(editor.cancelManual(created.id) is OccurrenceEditResult.Saved)
            assertEquals(OccurrenceEditResult.Unchanged, editor.cancelManual(created.id))
            assertTrue(project(database, friday, friday).none { it.materializedId == created.id })
        } finally {
            database.close()
        }
    }

    @Test
    fun aSuspendedOrCancelledManualLeavesTheDateOpenForANewEntry() = runTest {
        val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
            val editor = edits(database)
            val suspended = editor.scheduleManual(1, thursday) as OccurrenceEditResult.Saved
            val row = database.scheduledWorkoutDao().getEntity(suspended.id)!!
            database.scheduledWorkoutDao().update(row.copy(entitlementSuspendedOn = thursday.toString()))
            val cancelled = editor.scheduleManual(1, friday) as OccurrenceEditResult.Saved
            assertTrue(editor.cancelManual(cancelled.id) is OccurrenceEditResult.Saved)

            val replacement = editor.scheduleManual(1, thursday) as OccurrenceEditResult.Saved
            val afterCancel = editor.scheduleManual(1, friday) as OccurrenceEditResult.Saved
            assertTrue(replacement.id != suspended.id)
            assertTrue(afterCancel.id != cancelled.id)
            assertEquals(OccurrenceEditResult.Duplicate, editor.scheduleManual(1, thursday))
            assertEquals(OccurrenceEditResult.Suspended, editor.rescheduleManual(suspended.id, nextMonday))

            val kept = database.scheduledWorkoutDao().getEntity(suspended.id)!!
            val created = database.scheduledWorkoutDao().getEntity(replacement.id)!!
            assertEquals(thursday.toString(), kept.entitlementSuspendedOn)
            assertEquals(thursday.toString(), kept.scheduledDate)
            assertNull(kept.cancelledAt)
            assertNull(created.entitlementSuspendedOn)
            assertNull(created.cancelledAt)
            assertEquals(
                OccurrenceEditResult.Saved(replacement.id),
                editor.rescheduleManual(replacement.id, nextMonday)
            )
            val moved = database.scheduledWorkoutDao().getEntity(replacement.id)!!
            assertEquals(nextMonday.toString(), moved.scheduledDate)
            assertNull(moved.entitlementSuspendedOn)
            assertEquals(thursday.toString(), database.scheduledWorkoutDao().getEntity(suspended.id)!!.scheduledDate)
        } finally {
            database.close()
        }
    }

    @Test
    fun linkedSessionsAndClosedPlansRejectEdits() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val saved = edits(database).moveRecurring(target, friday) as OccurrenceEditResult.Saved
            database.workoutSessionDao().insertSession(session(saved.id, "COMPLETED"))
            assertEquals(OccurrenceEditResult.LinkedToSession, edits(database).moveRecurring(target, nextMonday))
            assertEquals(friday.toString(), database.scheduledWorkoutDao().getEntity(saved.id)!!.scheduledDate)
        } finally {
            database.close()
        }
    }

    @Test
    fun anInProgressSessionRejectsTheOverride() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val saved = edits(database).moveRecurring(target, friday) as OccurrenceEditResult.Saved
            database.workoutSessionDao().insertSession(session(saved.id, "IN_PROGRESS"))
            assertEquals(OccurrenceEditResult.LinkedToSession, edits(database).skipRecurring(target))
        } finally {
            database.close()
        }
    }

    @Test
    fun stoppedAndNaturallyEndedActivationsRejectOverrides() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule, plannedEnd = wednesday)
            today = friday
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).releaseExpired()
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            assertEquals(OccurrenceEditResult.ClosedActivation, edits(database).moveRecurring(target, friday))
            assertEquals(0, stored(database))
            val live = weekly(database, "Live", listOf(3 to "Pull"))
            val liveActivation = activate(database, live)
            val liveSlot = database.schedulingDao().slotsForSchedule(live).single().id
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).deactivate(live)
            assertEquals(
                OccurrenceEditResult.ClosedActivation,
                edits(database).skipRecurring(RecurringOccurrenceTarget(liveActivation, liveSlot, thursday))
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun aMoveCannotLeaveTheActivation() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule, plannedEnd = thursday)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            assertEquals(
                OccurrenceEditResult.OutsideActivation,
                edits(database).moveRecurring(RecurringOccurrenceTarget(activation, slot, thursday), friday)
            )
            assertEquals(0, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun entitlementSuspensionIsNotClearedByAnEdit() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val saved = edits(database).moveRecurring(target, friday) as OccurrenceEditResult.Saved
            val row = database.scheduledWorkoutDao().getEntity(saved.id)!!
            database.scheduledWorkoutDao().update(row.copy(entitlementSuspendedOn = thursday.toString()))
            assertEquals(OccurrenceEditResult.Suspended, edits(database).moveRecurring(target, nextMonday))
            assertEquals(OccurrenceEditResult.Suspended, edits(database).restoreRecurring(target))
            val kept = database.scheduledWorkoutDao().getEntity(saved.id)!!
            assertEquals(friday.toString(), kept.scheduledDate)
            assertEquals(thursday.toString(), kept.entitlementSuspendedOn)
        } finally {
            database.close()
        }
    }

    @Test
    fun aFreeAccountCannotWriteOccurrencesOrCatalogSchedules() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val free = edits(database, SelectiveFeatureEntitlements(emptySet()))
            assertEquals(
                OccurrenceEditResult.ReadOnly,
                free.moveRecurring(RecurringOccurrenceTarget(activation, slot, thursday), friday)
            )
            assertEquals(OccurrenceEditResult.ReadOnly, free.scheduleManual(1, thursday))
            assertEquals(0, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun aFutureRevisionKeepsEarlierNominalDatesIndependent() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(2 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val revision = database.schedulingDao().insertRevision(
                WorkoutScheduleRevisionEntity(
                    scheduleId = schedule,
                    effectiveFrom = thursday.toString(),
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7
                )
            )
            database.schedulingDao().insertPlacement(
                WorkoutSchedulePlacementEntity(
                    revisionId = revision,
                    slotId = slot,
                    dayIndex = 4,
                    position = 0,
                    templateId = 1,
                    templateName = "Pull"
                )
            )
            val editor = edits(database)
            val wednesdayTarget = RecurringOccurrenceTarget(activation, slot, wednesday)
            val fridayTarget = RecurringOccurrenceTarget(activation, slot, friday)
            val first = editor.skipRecurring(wednesdayTarget) as OccurrenceEditResult.Saved
            val second = editor.skipRecurring(fridayTarget) as OccurrenceEditResult.Saved
            val wednesdayRow = database.scheduledWorkoutDao().getEntity(first.id)!!
            val fridayRow = database.scheduledWorkoutDao().getEntity(second.id)!!
            assertEquals(slot, wednesdayRow.slotId)
            assertEquals(slot, fridayRow.slotId)
            assertEquals(wednesday.toString(), wednesdayRow.nominalDate)
            assertEquals(friday.toString(), fridayRow.nominalDate)
            assertTrue(first.id != second.id)
        } finally {
            database.close()
        }
    }

    @Test
    fun concurrentSkipsCreateOneRow() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            val start = CountDownLatch(1)
            val done = CountDownLatch(2)
            val results = ConcurrentLinkedQueue<OccurrenceEditResult>()
            repeat(2) {
                thread {
                    start.await()
                    runBlocking { results += editor.skipRecurring(target) }
                    done.countDown()
                }
            }
            start.countDown()
            assertTrue(done.await(10, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(1, stored(database))
            assertEquals(2, results.size)
        } finally {
            database.close()
        }
    }

    @Test
    fun anotherAccountCannotEditThisOccurrence() = runTest {
        val database = open()
        val other = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            assertEquals(
                OccurrenceEditResult.NotFound,
                edits(other).skipRecurring(RecurringOccurrenceTarget(activation, slot, thursday))
            )
            assertEquals(0, stored(other))
        } finally {
            database.close()
            other.close()
        }
    }

    @Test
    fun preparingAVirtualOccurrenceMaterializesOneStableRow() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull", 3 to "Push"))
            val activation = activate(database, schedule)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            val target = RecurringOccurrenceTarget(activation, slots[0].id, thursday)
            val editor = edits(database)
            val first = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            val second = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            assertEquals(first.id, second.id)
            assertEquals(1, stored(database))
            val row = database.scheduledWorkoutDao().getEntity(first.id)!!
            assertEquals(thursday.toString(), row.scheduledDate)
            assertEquals(thursday.toString(), row.nominalDate)
            assertEquals(slots[0].id, row.slotId)
            val day = project(database, thursday, thursday)
            assertEquals(2, day.count { !it.skipped })
            assertEquals(1, day.count { it.materializedId == first.id })
        } finally {
            database.close()
        }
    }

    @Test
    fun prepareKeepsAMovedDateAndAReplacedTemplate() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(2, "Push", "push", null, false, 1, 1))
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            val replaced = editor.replaceRecurring(target, 2) as OccurrenceEditResult.Saved
            assertTrue(editor.moveRecurring(target, friday) is OccurrenceEditResult.Saved)
            today = friday
            val prepared = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            assertEquals(replaced.id, prepared.id)
            val row = database.scheduledWorkoutDao().getEntity(prepared.id)!!
            assertEquals(friday.toString(), row.scheduledDate)
            assertEquals(thursday.toString(), row.nominalDate)
            assertEquals(2L, row.templateId)
            assertEquals("Pull", database.schedulingDao().placementsForRevision(
                database.schedulingDao().revisionsForSchedule(schedule).single().id
            ).single().templateName)
        } finally {
            database.close()
        }
    }

    @Test
    fun aPersistedOccurrenceStaysStartableAfterItsNominalDateLeavesTheRevision() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(2, "Push", "push", null, false, 1, 1))
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            val virtual = project(database, thursday, thursday).single()
            assertNull(virtual.materializedId)
            assertEquals(thursday, virtual.nominalDate)
            val created = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            assertEquals(created.id, (editor.replaceRecurring(target, 2) as OccurrenceEditResult.Saved).id)
            retireThursday(database, schedule, slot)
            assertTrue(project(database, thursday.plusDays(7), thursday.plusDays(7)).isEmpty())
            val shown = project(database, thursday, thursday).single()
            assertEquals(created.id, shown.materializedId)
            assertEquals(activation, shown.activationId)
            assertEquals(slot, shown.slotId)
            assertEquals(thursday, shown.nominalDate)
            assertEquals("Push", shown.templateName)
            val quick = shown.toQuickStartOrNull()!!
            assertEquals(created.id, quick.materializedId)
            assertEquals(activation, quick.activationId)
            assertEquals(slot, quick.slotId)
            assertEquals(thursday, quick.nominalDate)
            val plan = PlanCalendarMerge.window(
                today = thursday,
                start = thursday,
                endInclusive = thursday,
                active = listOf(shown),
                historical = emptyList(),
                sessions = emptyList(),
                canPlan = true
            ).rows.getValue(thursday).single()
            assertEquals("Push", plan.templateName)
            assertEquals(2L, plan.templateId)
            val action = plan.action as PlanWorkoutAction.Recurring
            assertEquals(activation, action.activationId)
            assertEquals(slot, action.slotId)
            assertEquals(thursday, action.nominalDate)
            val started = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            val again = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            assertEquals(created.id, started.id)
            assertEquals(created.id, again.id)
            assertEquals(1, stored(database))
            val kept = database.scheduledWorkoutDao().getEntity(created.id)!!
            assertEquals(thursday.toString(), kept.scheduledDate)
            assertEquals(thursday.toString(), kept.nominalDate)
            assertEquals(activation, kept.activationId)
            assertEquals(slot, kept.slotId)
            assertEquals(2L, kept.templateId)
            assertEquals("Push", kept.templateName)
            val moved = editor.moveRecurring(target, friday) as OccurrenceEditResult.Saved
            assertEquals(created.id, moved.id)
            val edited = database.scheduledWorkoutDao().getEntity(created.id)!!
            assertEquals(friday.toString(), edited.scheduledDate)
            assertEquals(thursday.toString(), edited.nominalDate)
            assertEquals(activation, edited.activationId)
            assertEquals(slot, edited.slotId)
            assertEquals(2L, edited.templateId)
            assertEquals(1, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun aRevisionCannotReviveAFabricatedOrClosedPersistedOccurrence() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            val created = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            retireThursday(database, schedule, slot)
            val missing = RecurringOccurrenceTarget(activation, slot, wednesday)
            assertEquals(OccurrenceEditResult.NotFound, editor.prepareRecurringStart(missing))
            assertEquals(OccurrenceEditResult.NotFound, editor.moveRecurring(missing, friday))
            val other = weekly(database, "Other", listOf(3 to "Pull"))
            val otherSlot = database.schedulingDao().slotsForSchedule(other).single().id
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    scheduledDate = thursday.toString(),
                    originalScheduledDate = thursday.toString(),
                    templateId = 1,
                    templateName = "Pull",
                    createdAt = 1,
                    activationId = activation,
                    slotId = otherSlot,
                    nominalDate = thursday.toString()
                )
            )
            val borrowed = RecurringOccurrenceTarget(activation, otherSlot, thursday)
            assertEquals(OccurrenceEditResult.NotFound, editor.prepareRecurringStart(borrowed))
            assertEquals(OccurrenceEditResult.NotFound, editor.replaceRecurring(borrowed, 1))
            val skipped = editor.skipRecurring(target) as OccurrenceEditResult.Saved
            assertEquals(created.id, skipped.id)
            assertEquals(OccurrenceEditResult.NotFound, editor.prepareRecurringStart(target))
            val cancelled = database.scheduledWorkoutDao().getEntity(created.id)!!
            assertTrue(cancelled.cancelledAt != null)
            val restored = editor.restoreRecurring(target) as OccurrenceEditResult.Saved
            assertEquals(created.id, restored.id)
            assertNull(database.scheduledWorkoutDao().getEntity(created.id)!!.cancelledAt)
            editor.skipRecurring(target)
            database.scheduledWorkoutDao().update(
                database.scheduledWorkoutDao().getEntity(created.id)!!.copy(entitlementSuspendedOn = thursday.toString(), cancelledAt = null)
            )
            assertEquals(OccurrenceEditResult.Suspended, editor.prepareRecurringStart(target))
            assertEquals(OccurrenceEditResult.Suspended, editor.moveRecurring(target, friday))
            assertEquals(thursday.toString(), database.scheduledWorkoutDao().getEntity(created.id)!!.entitlementSuspendedOn)
            database.scheduledWorkoutDao().update(
                database.scheduledWorkoutDao().getEntity(created.id)!!.copy(entitlementSuspendedOn = null)
            )
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).deactivate(schedule)
            assertEquals(OccurrenceEditResult.ClosedActivation, editor.prepareRecurringStart(target))
            assertEquals(OccurrenceEditResult.ClosedActivation, editor.moveRecurring(target, friday))
            val stopped = database.scheduledWorkoutDao().getEntity(created.id)!!
            assertEquals(thursday.toString(), stopped.scheduledDate)
            assertEquals(thursday.toString(), stopped.nominalDate)
            assertEquals(
                OccurrenceEditResult.ReadOnly,
                edits(database, SelectiveFeatureEntitlements(emptySet())).prepareRecurringStart(target)
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun aLinkedPersistedOccurrenceIsNotReplacedAfterTheRevisionDropsIt() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(2, "Push", "push", null, false, 1, 1))
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            val created = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            retireThursday(database, schedule, slot)
            val running = session(created.id, "IN_PROGRESS")
            database.workoutSessionDao().insertSession(running)
            assertEquals(OccurrenceEditResult.LinkedToSession, editor.prepareRecurringStart(target))
            assertEquals(OccurrenceEditResult.LinkedToSession, editor.replaceRecurring(target, 2))
            database.workoutSessionDao().updateSession(
                running.copy(status = "COMPLETED", finishedAt = 20, activeLock = null)
            )
            assertEquals(OccurrenceEditResult.LinkedToSession, editor.prepareRecurringStart(target))
            assertEquals(OccurrenceEditResult.LinkedToSession, editor.moveRecurring(target, friday))
            val kept = database.scheduledWorkoutDao().getEntity(created.id)!!
            assertEquals(1L, kept.templateId)
            assertEquals(thursday.toString(), kept.scheduledDate)
            assertEquals(thursday.toString(), kept.nominalDate)
            assertEquals(created.id, database.workoutSessionDao().getSessionIdByScheduledWorkoutId(created.id))
            assertEquals(1, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun aMidCycleRevisionKeepsTheEarlierOccurrenceAndTheNewPattern() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(2 to "Pull", 3 to "Push"))
            val activation = activate(database, schedule)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            val wednesdaySlot = slots[0].id
            val thursdaySlot = slots[1].id
            val editor = edits(database)
            val thursdayTarget = RecurringOccurrenceTarget(activation, thursdaySlot, thursday)
            val created = editor.prepareRecurringStart(thursdayTarget) as OccurrenceEditResult.Saved
            val revision = database.schedulingDao().insertRevision(
                WorkoutScheduleRevisionEntity(
                    scheduleId = schedule,
                    effectiveFrom = thursday.toString(),
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7
                )
            )
            database.schedulingDao().insertPlacement(
                WorkoutSchedulePlacementEntity(
                    revisionId = revision,
                    slotId = wednesdaySlot,
                    dayIndex = 4,
                    position = 0,
                    templateId = 1,
                    templateName = "Pull"
                )
            )
            val wednesdayTarget = RecurringOccurrenceTarget(activation, wednesdaySlot, wednesday)
            val skipped = editor.skipRecurring(wednesdayTarget) as OccurrenceEditResult.Saved
            assertTrue(skipped.id != created.id)
            val started = editor.prepareRecurringStart(thursdayTarget) as OccurrenceEditResult.Saved
            assertEquals(created.id, started.id)
            val nextFriday = friday.plusDays(7)
            val generated = project(database, nextFriday, nextFriday).single()
            assertNull(generated.materializedId)
            assertEquals(wednesdaySlot, generated.slotId)
            assertEquals(nextFriday, generated.nominalDate)
            assertTrue(project(database, thursday.plusDays(7), thursday.plusDays(7)).isEmpty())
            val shown = project(database, thursday, thursday).mapNotNull { it.toQuickStartOrNull() }.single()
            assertEquals(created.id, shown.materializedId)
            assertEquals(thursdaySlot, shown.slotId)
            assertEquals(2, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun prepareRejectsSkippedSuspendedClosedFutureAndFreeStarts() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            assertTrue(editor.skipRecurring(target) is OccurrenceEditResult.Saved)
            assertEquals(OccurrenceEditResult.NotFound, editor.prepareRecurringStart(target))
            val skipped = database.scheduledWorkoutDao().findRecurring(activation, slot, thursday.toString())!!
            assertTrue(skipped.cancelledAt != null)

            val live = weekly(database, "Live", listOf(3 to "Pull"))
            val liveActivation = activate(database, live)
            val liveSlot = database.schedulingDao().slotsForSchedule(live).single().id
            val liveTarget = RecurringOccurrenceTarget(liveActivation, liveSlot, thursday)
            val saved = editor.prepareRecurringStart(liveTarget) as OccurrenceEditResult.Saved
            val row = database.scheduledWorkoutDao().getEntity(saved.id)!!
            database.scheduledWorkoutDao().update(row.copy(entitlementSuspendedOn = thursday.toString()))
            assertEquals(OccurrenceEditResult.Suspended, editor.prepareRecurringStart(liveTarget))
            assertEquals(thursday.toString(), database.scheduledWorkoutDao().getEntity(saved.id)!!.entitlementSuspendedOn)

            today = wednesday
            val future = weekly(database, "Future", listOf(3 to "Pull"))
            val futureActivation = activate(database, future)
            val futureSlot = database.schedulingDao().slotsForSchedule(future).single().id
            assertEquals(
                OccurrenceEditResult.NotFound,
                editor.prepareRecurringStart(RecurringOccurrenceTarget(futureActivation, futureSlot, thursday))
            )
            today = friday
            ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements).deactivate(live)
            assertEquals(OccurrenceEditResult.ClosedActivation, editor.prepareRecurringStart(liveTarget))
            assertEquals(
                OccurrenceEditResult.ReadOnly,
                edits(database, SelectiveFeatureEntitlements(emptySet())).prepareManualStart(1)
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun prepareManualKeepsItsIdAndAllowsAFreshEntryBesideASuspendedOne() = runTest {
        val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Push", "push", null, false, 1, 1))
            val editor = edits(database)
            val created = editor.scheduleManual(1, thursday) as OccurrenceEditResult.Saved
            val prepared = editor.prepareManualStart(created.id) as OccurrenceEditResult.Saved
            assertEquals(created.id, prepared.id)
            val row = database.scheduledWorkoutDao().getEntity(created.id)!!
            database.scheduledWorkoutDao().update(row.copy(entitlementSuspendedOn = thursday.toString()))
            assertEquals(OccurrenceEditResult.Suspended, editor.prepareManualStart(created.id))
            val replacement = editor.scheduleManual(1, thursday) as OccurrenceEditResult.Saved
            assertTrue(replacement.id != created.id)
            val ready = editor.prepareManualStart(replacement.id) as OccurrenceEditResult.Saved
            assertEquals(replacement.id, ready.id)
            assertEquals(thursday.toString(), database.scheduledWorkoutDao().getEntity(created.id)!!.entitlementSuspendedOn)
            assertNull(database.scheduledWorkoutDao().getEntity(replacement.id)!!.entitlementSuspendedOn)
            assertNull(database.scheduledWorkoutDao().getEntity(replacement.id)!!.activationId)
        } finally {
            database.close()
        }
    }

    @Test
    fun concurrentPrepareCreatesOneRow() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            val start = java.util.concurrent.CountDownLatch(1)
            val done = java.util.concurrent.CountDownLatch(2)
            repeat(2) {
                thread {
                    start.await()
                    runBlocking { editor.prepareRecurringStart(target) }
                    done.countDown()
                }
            }
            start.countDown()
            assertTrue(done.await(10, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(1, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun quickStartKeepsSameTemplateRowsFromDifferentSources() = runTest {
        val database = open()
        try {
            activate(database, weekly(database, "Strength", listOf(3 to "Pull", 3 to "Push")))
            activate(database, weekly(database, "Hypertrophy", listOf(3 to "Pull")))
            val manual = edits(database).scheduleManual(1, thursday) as OccurrenceEditResult.Saved
            val rows = project(database, thursday, thursday).mapNotNull { it.toQuickStartOrNull() }
            assertEquals(4, rows.size)
            assertEquals(4, rows.map { it.key }.distinct().size)
            assertEquals(3, rows.count { it.templateName == "Pull" })
            assertEquals(1, rows.count { it.manual && it.materializedId == manual.id && it.activationId == null })
            assertEquals(setOf("Strength", "Hypertrophy"), rows.mapNotNull { it.scheduleName }.toSet())
            assertTrue(project(database, wednesday, wednesday).mapNotNull { it.toQuickStartOrNull() }.isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun displayedOccurrenceCannotStartAfterPlanningAccessEnds() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val shown = project(database, thursday, thursday).mapNotNull { it.toQuickStartOrNull() }
            assertEquals(1, shown.size)
            assertEquals(
                OccurrenceEditResult.ReadOnly,
                edits(database, SelectiveFeatureEntitlements(emptySet())).prepareRecurringStart(target)
            )
            assertEquals(0, stored(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun anotherAccountCannotPrepareThisOccurrence() = runTest {
        val database = open()
        val other = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            assertEquals(
                OccurrenceEditResult.NotFound,
                edits(other).prepareRecurringStart(RecurringOccurrenceTarget(activation, slot, thursday))
            )
            assertEquals(0, stored(other))
        } finally {
            database.close()
            other.close()
        }
    }

    @Test
    fun aFailedSessionStartLeavesOnePlannedOccurrenceAndNoSession() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull"))
            val activation = activate(database, schedule)
            val slot = database.schedulingDao().slotsForSchedule(schedule).single().id
            val target = RecurringOccurrenceTarget(activation, slot, thursday)
            val editor = edits(database)
            val saved = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            val sessions = WorkoutSessionRepository(
                database.workoutSessionDao(),
                database.workoutTemplateDao(),
                database.exerciseDao(),
                WeightRepository(database.weightMeasurementDao(), clock),
                clock,
                dates()
            )
            assertEquals(StartWorkoutResult.TemplateEmpty, sessions.start(1, saved.id))
            assertNull(database.workoutSessionDao().getSessionIdByScheduledWorkoutId(saved.id))
            val again = editor.prepareRecurringStart(target) as OccurrenceEditResult.Saved
            assertEquals(saved.id, again.id)
            assertEquals(StartWorkoutResult.TemplateEmpty, sessions.start(1, again.id))
            assertEquals(1, stored(database))
            assertNull(database.workoutSessionDao().getSessionIdByScheduledWorkoutId(saved.id))
        } finally {
            database.close()
        }
    }

    @Test
    fun oneLinkedSessionUpdatesOnlyThatCalendarOccurrence() = runTest {
        val database = open()
        try {
            val schedule = weekly(database, "Strength", listOf(3 to "Pull", 3 to "Push"))
            val activation = activate(database, schedule)
            val slots = database.schedulingDao().slotsForSchedule(schedule)
            val editor = edits(database)
            val pull = editor.prepareRecurringStart(
                RecurringOccurrenceTarget(activation, slots[0].id, thursday)
            ) as OccurrenceEditResult.Saved
            val push = editor.prepareRecurringStart(
                RecurringOccurrenceTarget(activation, slots[1].id, thursday)
            ) as OccurrenceEditResult.Saved
            val running = session(pull.id, "IN_PROGRESS")
            database.workoutSessionDao().insertSession(running)
            val during = calendar(database)
            assertEquals(ScheduledWorkoutStatus.IN_PROGRESS, during.named("Pull").status)
            assertEquals(pull.id, during.named("Pull").sessionId)
            assertEquals(ScheduledWorkoutStatus.PLANNED, during.named("Push").status)
            assertNull(during.named("Push").sessionId)
            assertEquals("0/2", during.days.getValue(thursday).counter)
            database.workoutSessionDao().updateSession(
                running.copy(status = "COMPLETED", finishedAt = 20, activeLock = null)
            )
            val reread = SchedulingRepository(database.schedulingDao()).project(
                thursday,
                thursday,
                ScheduleQueryPurpose.ACTIVE_PLANNING,
                SchedulingAccess(canActivelySchedule = true)
            )
            val after = PlanCalendarMerge.window(
                today = thursday,
                start = thursday,
                endInclusive = thursday,
                active = reread,
                historical = emptyList(),
                sessions = emptyList(),
                canPlan = true
            )
            assertEquals(ScheduledWorkoutStatus.COMPLETED, after.named("Pull").status)
            assertEquals(pull.id, after.named("Pull").sessionId)
            assertEquals(ScheduledWorkoutStatus.PLANNED, after.named("Push").status)
            assertNull(after.named("Push").sessionId)
            assertEquals("1/2", after.days.getValue(thursday).counter)
            val completed = reread.single { it.materializedId == pull.id }
            assertEquals(thursday, completed.nominalDate)
            assertEquals(activation, completed.activationId)
            assertEquals(slots[0].id, completed.slotId)
            assertTrue(reread.filter { it.status == ScheduledWorkoutStatus.COMPLETED }.all { it.materializedId == pull.id })
            assertEquals(push.id, reread.mapNotNull { it.toQuickStartOrNull() }.single().materializedId)
            assertTrue(push.id != pull.id)
        } finally {
            database.close()
        }
    }

    private suspend fun calendar(database: WeightDatabase) = PlanCalendarMerge.window(
        today = thursday,
        start = thursday,
        endInclusive = thursday,
        active = project(database, thursday, thursday),
        historical = emptyList(),
        sessions = emptyList(),
        canPlan = true
    )

    private fun app.mymusclemap.domain.schedule.PlanCalendarWindow.named(templateName: String) =
        rows.getValue(thursday).single { it.templateName == templateName }

    private fun edits(
        database: WeightDatabase,
        entitlements: app.mymusclemap.domain.entitlement.FeatureEntitlements = OpenFeatureEntitlements
    ) = ScheduleOccurrenceRepository(database, clock, dates(), entitlements)

    private suspend fun project(database: WeightDatabase, start: LocalDate, end: LocalDate) =
        SchedulingRepository(database.schedulingDao()).project(
            start,
            end,
            ScheduleQueryPurpose.ACTIVE_PLANNING,
            SchedulingAccess(canActivelySchedule = true)
        )

    private suspend fun stored(database: WeightDatabase) =
        database.schedulingDao().observeTouching("2000-01-01", "2099-12-31").first().size

    private suspend fun activate(
        database: WeightDatabase,
        scheduleId: Long,
        plannedEnd: LocalDate? = null
    ): Long {
        val result = ScheduleActivationRepository(database, clock, dates(), OpenFeatureEntitlements)
            .activate(scheduleId, monday, plannedEnd)
        return (result as ActivationResult.Activated).id
    }

    private suspend fun retireThursday(database: WeightDatabase, schedule: Long, slot: Long) {
        val revision = database.schedulingDao().insertRevision(
            WorkoutScheduleRevisionEntity(
                scheduleId = schedule,
                effectiveFrom = thursday.toString(),
                cycleMode = "WEEKLY",
                cycleLengthDays = 7
            )
        )
        database.schedulingDao().insertPlacement(
            WorkoutSchedulePlacementEntity(
                revisionId = revision,
                slotId = slot,
                dayIndex = 0,
                position = 0,
                templateId = 1,
                templateName = "Pull"
            )
        )
    }

    private suspend fun weekly(database: WeightDatabase, name: String, days: List<Pair<Int, String>>): Long {
        val id = (ScheduleCatalogRepository(database, clock).create(name) as ScheduleMutation.Saved).id
        if (database.workoutTemplateDao().getById(1) == null) {
            database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(1, "Pull", "pull", null, false, 1, 1))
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

    private fun session(scheduledWorkoutId: Long, status: String): WorkoutSessionEntity {
        return WorkoutSessionEntity(
            id = scheduledWorkoutId,
            templateId = 1,
            templateName = "Pull",
            status = status,
            workoutDate = friday.toString(),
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
            clientWorkoutId = "session-$scheduledWorkoutId"
        )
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
