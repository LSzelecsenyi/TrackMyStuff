package app.mymusclemap.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.schedule.CycleDrafts
import app.mymusclemap.domain.schedule.CycleSlot
import app.mymusclemap.domain.workout.ScheduleCycleMode
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class ScheduleCycleRepositoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-04-09T12:00:00Z"), ZoneOffset.UTC)
    private var today = LocalDate.of(2026, 4, 6)

    @Test
    fun inactiveSavesStayOnOneRevisionAndTheListShowsTheCycle() = runTest {
        val database = open()
        try {
            val catalog = ScheduleCatalogRepository(database, clock)
            val cycles = cycles(database)
            val id = (catalog.create("Push") as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
            database.workoutTemplateDao().insertTemplate(template(1, "Push"))
            val loaded = ready(cycles.load(id))
            var draft = CycleDrafts.addWorkout(loaded.draft, 0, 1, "Push", -1).let { (it as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft }
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Push", draft))
            today = LocalDate.of(2026, 4, 9)
            draft = CycleDrafts.addWorkout(ready(cycles.load(id)).draft, 2, 1, "Push", -1)
                .let { (it as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft }
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Push", draft))
            val revisions = database.schedulingDao().revisionsForSchedule(id)
            assertEquals(1, revisions.size)
            assertEquals("2026-04-06", revisions.single().effectiveFrom)
            assertEquals(2, database.schedulingDao().placementsForRevision(revisions.single().id).size)
            val visible = catalog.observe().first().single()
            val cycle = checkNotNull(visible.cycle)
            assertEquals(ScheduleCycleMode.WEEKLY, cycle.mode)
            assertEquals(7, cycle.lengthDays)
            assertEquals(false, visible.active)
        } finally {
            database.close()
        }
    }

    @Test
    fun activeSavesWriteTomorrowAndLeaveTheEarlierRevisionAndMaterializedRow() = runTest {
        val database = open()
        try {
            val cycles = cycles(database)
            val id = schedule(database, "Push")
            database.workoutTemplateDao().insertTemplate(template(1, "Pull"))
            val slot = database.schedulingDao().insertSlot(
                app.mymusclemap.data.local.WorkoutScheduleSlotEntity(scheduleId = id, createdAt = 1)
            )
            val revision = database.schedulingDao().insertRevision(
                app.mymusclemap.data.local.WorkoutScheduleRevisionEntity(
                    scheduleId = id,
                    effectiveFrom = "2026-04-06",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7
                )
            )
            database.schedulingDao().insertPlacement(
                app.mymusclemap.data.local.WorkoutSchedulePlacementEntity(
                    revisionId = revision,
                    slotId = slot,
                    dayIndex = 2,
                    position = 0,
                    templateId = 1,
                    templateName = "Pull"
                )
            )
            database.appBackupDao().insertWorkoutScheduleActivations(
                listOf(openActivation(id))
            )
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    scheduledDate = "2026-04-08",
                    originalScheduledDate = "2026-04-08",
                    templateId = 1,
                    templateName = "Pull",
                    createdAt = 1,
                    activationId = 5,
                    slotId = slot,
                    periodIndex = 0,
                    nominalDate = "2026-04-08"
                )
            )
            today = LocalDate.of(2026, 4, 9)
            val loaded = ready(cycles.load(id))
            val moved = (CycleDrafts.moveToDay(loaded.draft, slot, 4, -1) as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Push", moved))
            val pendingId = database.schedulingDao().revisionsForSchedule(id).last().id
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Push", moved))
            val revisions = database.schedulingDao().revisionsForSchedule(id)
            assertEquals(listOf("2026-04-06", "2026-04-10"), revisions.map { it.effectiveFrom })
            assertEquals(pendingId, revisions.last().id)
            val original = database.schedulingDao().placementsForRevision(revisions.first().id).single()
            assertEquals(2, original.dayIndex)
            assertEquals(slot, original.slotId)
            val pending = database.schedulingDao().placementsForRevision(revisions.last().id).single()
            assertEquals(4, pending.dayIndex)
            assertEquals(slot, pending.slotId)
            val stored = database.schedulingDao().getTouching("2026-04-08", "2026-04-08").single()
            assertEquals(slot, stored.slotId)
            assertEquals("2026-04-08", stored.nominalDate)
            val activation = database.schedulingDao().activationsForSchedule(id).single()
            assertEquals("WEEKLY", activation.cycleMode)
            assertNull(activation.stoppedOn)
            val blocked = cycles.save(id, "Push", CycleDraft(ScheduleCycleMode.AB, 14, emptyList()))
            assertEquals(CycleEditorSave.GeometryBlocked, blocked)
            assertEquals("WEEKLY", database.schedulingDao().activationsForSchedule(id).single().cycleMode)
        } finally {
            database.close()
        }
    }

    @Test
    fun removedSlotIdsStayStoredAndNewSlotsDoNotReuseThem() = runTest {
        val database = open()
        try {
            val cycles = cycles(database)
            val id = schedule(database, "Push")
            database.workoutTemplateDao().insertTemplate(template(1, "Push"))
            database.workoutTemplateDao().insertTemplate(template(2, "Pull"))
            var draft = ready(cycles.load(id)).draft
            draft = (CycleDrafts.addWorkout(draft, 0, 1, "Push", -1) as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft
            cycles.save(id, "Push", draft)
            val kept = database.schedulingDao().slotsForSchedule(id).single().id
            val loaded = ready(cycles.load(id)).draft
            val without = (CycleDrafts.remove(loaded, kept, -1) as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft
            val replaced = (CycleDrafts.addWorkout(without, 1, 2, "Pull", -1) as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft
            cycles.save(id, "Push", replaced)
            val slots = database.schedulingDao().slotsForSchedule(id).map { it.id }
            assertEquals(2, slots.size)
            assertTrue(kept in slots)
            assertTrue(slots.any { it != kept })
            val placement = database.schedulingDao().placementsForRevision(
                database.schedulingDao().revisionsForSchedule(id).single().id
            ).single()
            assertTrue(placement.slotId != kept)
        } finally {
            database.close()
        }
    }

    @Test
    fun missingTemplatesStayReadableAndAccountsStaySeparate() = runTest {
        val first = open()
        val second = open()
        try {
            val cycles = cycles(first)
            val id = schedule(first, "Push")
            val templateId = first.workoutTemplateDao().insertTemplate(template(0, "Push"))
            var draft = ready(cycles.load(id)).draft
            draft = (CycleDrafts.addWorkout(draft, 0, templateId, "Push", -1) as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft
            cycles.save(id, "Push", draft)
            first.workoutTemplateDao().deleteTemplate(templateId)
            val missing = ready(cycles.load(id)).draft.slots.single()
            assertTrue(missing.templateMissing)
            assertNull(missing.templateId)
            assertEquals("Push", missing.templateName)
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Push", ready(cycles.load(id)).draft))
            val stored = first.schedulingDao().placementsForRevision(
                first.schedulingDao().revisionsForSchedule(id).single().id
            ).single()
            assertNull(stored.templateId)
            assertEquals("Push", stored.templateName)
            assertTrue(cycles(second).load(id) is CycleEditorLoad.NotFound)
        } finally {
            first.close()
            second.close()
        }
    }

    @Test
    fun aDuplicateCanBeEditedWithoutChangingTheSource() = runTest {
        val database = open()
        try {
            val catalog = ScheduleCatalogRepository(database, clock)
            val cycles = cycles(database)
            val id = (catalog.create("Push") as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
            database.workoutTemplateDao().insertTemplate(template(1, "Push"))
            val draft = (CycleDrafts.addWorkout(ready(cycles.load(id)).draft, 0, 1, "Push", -1) as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft
            cycles.save(id, "Push", draft)
            val copy = (catalog.duplicate(id) as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
            val copied = ready(cycles.load(copy))
            val extra = (CycleDrafts.addWorkout(copied.draft, 1, 1, "Push", -1) as app.mymusclemap.domain.schedule.CycleEdit.Updated).draft
            cycles.save(copy, "Push", extra)
            val sourcePlacements = database.schedulingDao().placementsForRevision(
                database.schedulingDao().revisionsForSchedule(id).single().id
            )
            val copyPlacements = database.schedulingDao().placementsForRevision(
                database.schedulingDao().revisionsForSchedule(copy).single().id
            )
            assertEquals(1, sourcePlacements.size)
            assertEquals(2, copyPlacements.size)
            assertTrue(sourcePlacements.map { it.slotId }.none { it in copyPlacements.map { placement -> placement.slotId } })
        } finally {
            database.close()
        }
    }

    @Test
    fun aDeletedScheduleCannotBeLoaded() = runTest {
        val database = open()
        try {
            val catalog = ScheduleCatalogRepository(database, clock)
            val id = (catalog.create("Push") as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
            catalog.delete(id)
            assertTrue(cycles(database).load(id) is CycleEditorLoad.NotFound)
        } finally {
            database.close()
        }
    }

    @Test
    fun aFreeSaveIsRejectedByTheRepository() = runTest {
        val database = open()
        try {
            val id = (ScheduleCatalogRepository(database, clock).create("Push") as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
            val cycles = ScheduleCycleRepository(
                database,
                clock,
                dates(),
                SelectiveFeatureEntitlements(emptySet())
            )
            val result = cycles.save(id, "Push", ready(cycles.load(id)).draft)
            assertEquals(CycleEditorSave.ReadOnly, result)
            assertEquals(0, database.schedulingDao().revisionsForSchedule(id).size)
        } finally {
            database.close()
        }
    }

    private fun cycles(database: WeightDatabase): ScheduleCycleRepository {
        return ScheduleCycleRepository(database, clock, dates())
    }

    private fun dates(): DateProvider {
        return object : DateProvider {
            override fun today(): LocalDate = today
            override fun now(): LocalDateTime = today.atStartOfDay()
            override fun observeToday() = flowOf(today)
        }
    }

    private fun ready(result: CycleEditorLoad): CycleEditorDocument {
        return (result as CycleEditorLoad.Ready).document
    }

    private suspend fun schedule(database: WeightDatabase, name: String): Long {
        return (ScheduleCatalogRepository(database, clock).create(name) as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
    }

    private fun template(id: Long, name: String): WorkoutTemplateEntity {
        return WorkoutTemplateEntity(id, name, name.lowercase(), null, false, 1, 1)
    }

    private fun openActivation(scheduleId: Long): WorkoutScheduleActivationEntity {
        return WorkoutScheduleActivationEntity(
            id = 5,
            scheduleId = scheduleId,
            startsOn = "2026-04-06",
            plannedEndsOn = null,
            stoppedOn = null,
            stopReason = null,
            cycleMode = "WEEKLY",
            cycleLengthDays = 7,
            createdAt = 1,
            openScheduleId = scheduleId
        )
    }

    private fun open(): WeightDatabase {
        return Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
    }
}
