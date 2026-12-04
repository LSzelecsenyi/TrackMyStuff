package app.mymusclemap.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.schedule.ScheduleDeleteResult
import app.mymusclemap.domain.schedule.ScheduleMutation
import app.mymusclemap.domain.schedule.ScheduleNameError
import app.mymusclemap.domain.workout.ScheduleCycleMode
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
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class ScheduleCatalogRepositoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-04-05T12:00:00Z"), ZoneOffset.UTC)

    @Test
    fun createRenameAndListStayInactive() = runTest {
        val database = open()
        try {
            val repository = ScheduleCatalogRepository(database, clock)
            assertTrue(repository.create(" ") is ScheduleMutation.Invalid)
            assertTrue(repository.create("a".repeat(81)) is ScheduleMutation.Invalid)
            val first = saved(repository.create("  Bravo  "))
            val second = saved(repository.create("Alpha"))
            val renamed = repository.rename(first, "  Pull  ")
            assertEquals(first, (renamed as ScheduleMutation.Saved).id)
            val visible = repository.observe().first()
            assertEquals(listOf("Alpha", "Pull"), visible.map { it.name })
            assertTrue(visible.none { it.active || it.cycle != null })
            val stored = database.schedulingDao().getSchedule(first)!!
            assertEquals("Pull", stored.name)
            assertEquals(0L, database.schedulingDao().openActivationCount(first).toLong())
            assertTrue(database.schedulingDao().getActivations().isEmpty())
            assertTrue(repository.rename(404, "Other") is ScheduleMutation.NotFound)
        } finally {
            database.close()
        }
    }

    @Test
    fun duplicateCopiesDefinitionOnly() = runTest {
        val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(
                WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1)
            )
            val repository = ScheduleCatalogRepository(database, clock)
            val source = saved(repository.create("Strength"))
            val backup = database.appBackupDao()
            backup.insertWorkoutScheduleSlots(
                listOf(WorkoutScheduleSlotEntity(id = 11, scheduleId = source, createdAt = 1))
            )
            backup.insertWorkoutScheduleRevisions(
                listOf(
                    WorkoutScheduleRevisionEntity(
                        id = 3,
                        scheduleId = source,
                        effectiveFrom = "2026-03-02",
                        cycleMode = "WEEKLY",
                        cycleLengthDays = 7
                    )
                )
            )
            backup.insertWorkoutSchedulePlacements(
                listOf(
                    WorkoutSchedulePlacementEntity(
                        id = 4,
                        revisionId = 3,
                        slotId = 11,
                        dayIndex = 0,
                        position = 0,
                        templateId = 80,
                        templateName = "Pull"
                    )
                )
            )
            backup.insertWorkoutScheduleActivations(
                listOf(openActivation(id = 5, scheduleId = source))
            )
            val copy = saved(repository.duplicate(source))
            assertTrue(copy != source)
            val copySlots = database.schedulingDao().slotsForSchedule(copy)
            val copyRevisions = database.schedulingDao().revisionsForSchedule(copy)
            val copyPlacements = database.schedulingDao().placementsForRevision(copyRevisions.single().id)
            assertEquals(1, copySlots.size)
            assertTrue(copySlots.single().id != 11L)
            assertTrue(copyRevisions.single().id != 3L)
            assertEquals("WEEKLY", copyRevisions.single().cycleMode)
            assertEquals(copySlots.single().id, copyPlacements.single().slotId)
            assertTrue(copyPlacements.single().id != 4L)
            assertEquals(0, database.schedulingDao().openActivationCount(copy))
            assertEquals(listOf(5L), database.schedulingDao().getActivations().map { it.id })
            val listed = repository.observe().first().associateBy { it.id }
            assertEquals(true, listed.getValue(source).active)
            assertEquals(false, listed.getValue(copy).active)
            assertEquals(ScheduleCycleMode.WEEKLY, listed.getValue(copy).cycle!!.mode)
            assertEquals(7, listed.getValue(copy).cycle!!.lengthDays)
        } finally {
            database.close()
        }
    }

    @Test
    fun softDeleteKeepsHistoryAndBlocksAnOpenSchedule() = runTest {
        val database = open()
        try {
            database.workoutTemplateDao().insertTemplate(
                WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1)
            )
            val repository = ScheduleCatalogRepository(database, clock)
            val inactive = saved(repository.create("Old"))
            val active = saved(repository.create("Current"))
            val backup = database.appBackupDao()
            backup.insertWorkoutScheduleSlots(
                listOf(WorkoutScheduleSlotEntity(id = 11, scheduleId = inactive, createdAt = 1))
            )
            backup.insertWorkoutScheduleRevisions(
                listOf(
                    WorkoutScheduleRevisionEntity(
                        id = 3,
                        scheduleId = inactive,
                        effectiveFrom = "2026-03-02",
                        cycleMode = "WEEKLY",
                        cycleLengthDays = 7
                    )
                )
            )
            backup.insertWorkoutScheduleActivations(
                listOf(
                    WorkoutScheduleActivationEntity(
                        id = 5,
                        scheduleId = inactive,
                        startsOn = "2026-03-02",
                        plannedEndsOn = "2026-06-01",
                        stoppedOn = "2026-03-15",
                        stopReason = "ENTITLEMENT",
                        cycleMode = "WEEKLY",
                        cycleLengthDays = 7,
                        createdAt = 9,
                        openScheduleId = null
                    ),
                    openActivation(id = 6, scheduleId = active)
                )
            )
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    id = 20,
                    scheduledDate = "2026-03-02",
                    originalScheduledDate = "2026-03-02",
                    templateId = 80,
                    templateName = "Pull",
                    createdAt = 20,
                    activationId = 5,
                    slotId = 11,
                    periodIndex = 0,
                    nominalDate = "2026-03-02"
                )
            )
            database.workoutSessionDao().insertSession(
                WorkoutSessionEntity(
                    id = 8,
                    templateId = 80,
                    templateName = "Pull",
                    status = "COMPLETED",
                    workoutDate = "2026-03-02",
                    startedAt = 10,
                    finishedAt = 20,
                    abandonedAt = null,
                    notes = null,
                    bodyWeightKg = null,
                    bodyWeightSource = "UNKNOWN",
                    bodyWeightSourceDate = null,
                    createdAt = 10,
                    updatedAt = 20,
                    activeLock = null,
                    scheduledWorkoutId = 20,
                    clientWorkoutId = "session-8"
                )
            )
            assertEquals(ScheduleDeleteResult.Active, repository.delete(active))
            assertNull(database.schedulingDao().getSchedule(active)!!.deletedAt)
            assertEquals(ScheduleDeleteResult.Deleted, repository.delete(inactive))
            val removed = database.schedulingDao().getSchedule(inactive)!!
            assertEquals(clock.instant().toEpochMilli(), removed.deletedAt)
            assertEquals(listOf("Current"), repository.observe().first().map { it.name })
            assertEquals(3L, database.schedulingDao().revisionsForSchedule(inactive).single().id)
            assertEquals(5L, database.schedulingDao().getActivations().single { it.scheduleId == inactive }.id)
            assertEquals("COMPLETED", database.workoutSessionDao().getById(8)!!.status)
            assertEquals(ScheduleNameError.Blank, (repository.create(" ") as ScheduleMutation.Invalid).error)
        } finally {
            database.close()
        }
    }

    @Test
    fun accountsStaySeparateAndAReopenKeepsTheRow() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = open()
        val second = open()
        try {
            val savedId = saved(ScheduleCatalogRepository(first, clock).create("Push"))
            assertTrue(second.schedulingDao().getSchedules().isEmpty())
            assertEquals("Push", first.schedulingDao().getSchedule(savedId)!!.name)
        } finally {
            first.close()
            second.close()
        }
        val name = "s06-reopen.db"
        context.deleteDatabase(name)
        val created = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .allowMainThreadQueries()
            .build()
        val id = saved(ScheduleCatalogRepository(created, clock).create("Legs"))
        created.close()
        val reopened = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .allowMainThreadQueries()
            .build()
        try {
            val row = reopened.schedulingDao().getSchedule(id)!!
            assertEquals("Legs", row.name)
            assertNull(row.deletedAt)
        } finally {
            reopened.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun aFreeAccountCannotCreateRenameOrDuplicateButCanDeleteThroughTheRepository() = runTest {
        val database = open()
        val other = open()
        try {
            val id = saved(ScheduleCatalogRepository(database, clock).create("Push"))
            val kept = saved(ScheduleCatalogRepository(other, clock).create("Pull"))
            val free = ScheduleCatalogRepository(
                database,
                clock,
                SelectiveFeatureEntitlements(emptySet())
            )
            assertEquals(ScheduleMutation.ReadOnly, free.create("Legs"))
            assertEquals(ScheduleMutation.ReadOnly, free.rename(id, "Other"))
            assertEquals(ScheduleMutation.ReadOnly, free.duplicate(id))
            assertEquals(ScheduleDeleteResult.Deleted, free.delete(id))
            assertTrue(database.schedulingDao().getSchedule(id)!!.deletedAt != null)
            assertEquals("Pull", other.schedulingDao().getSchedule(kept)!!.name)
            assertEquals(null, other.schedulingDao().getSchedule(kept)!!.deletedAt)
        } finally {
            database.close()
            other.close()
        }
    }

    private fun open(): WeightDatabase {
        return Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    private fun saved(result: ScheduleMutation): Long {
        return (result as ScheduleMutation.Saved).id
    }

    private fun openActivation(id: Long, scheduleId: Long): WorkoutScheduleActivationEntity {
        return WorkoutScheduleActivationEntity(
            id = id,
            scheduleId = scheduleId,
            startsOn = "2026-03-02",
            plannedEndsOn = null,
            stoppedOn = null,
            stopReason = null,
            cycleMode = "WEEKLY",
            cycleLengthDays = 7,
            createdAt = 9,
            openScheduleId = scheduleId
        )
    }
}
