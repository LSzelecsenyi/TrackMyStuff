package app.mymusclemap.audit.phase2

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.data.repository.DeactivationResult
import app.mymusclemap.data.repository.ScheduleActivationRepository
import app.mymusclemap.data.repository.ScheduleOccurrenceRepository
import app.mymusclemap.data.repository.SchedulingRepository
import app.mymusclemap.domain.FixedDateProvider
import app.mymusclemap.domain.schedule.OccurrenceEditResult
import app.mymusclemap.domain.schedule.RecurringOccurrenceTarget
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * PHASE-2 REPRO (A-03). Deactivation cancels by nominalDate, so an occurrence
 * moved past the stop date survives and remains projected as planned.
 */
@RunWith(RobolectricTestRunner::class)
class Phase2DeactivateMovedOccurrenceTest {
    private val monday = LocalDate.parse("2026-11-30")
    private val friday = LocalDate.parse("2026-12-04")
    private val saturday = LocalDate.parse("2026-12-05")
    private val clock = Clock.fixed(Instant.parse("2026-12-04T12:00:00Z"), ZoneOffset.UTC)
    private val dates = FixedDateProvider(friday)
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
    fun movedOccurrencePastStopDateSurvivesDeactivationAndStaysProjected() = runTest {
        database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1))
        val backup = database.appBackupDao()
        backup.insertWorkoutSchedules(listOf(WorkoutScheduleEntity(id = 1, name = "Strength", createdAt = 1, updatedAt = 1)))
        backup.insertWorkoutScheduleSlots(listOf(WorkoutScheduleSlotEntity(id = 11, scheduleId = 1, createdAt = 1)))
        backup.insertWorkoutScheduleRevisions(
            listOf(WorkoutScheduleRevisionEntity(id = 3, scheduleId = 1, effectiveFrom = "2026-11-30", cycleMode = "WEEKLY", cycleLengthDays = 7))
        )
        backup.insertWorkoutSchedulePlacements(
            listOf(WorkoutSchedulePlacementEntity(id = 4, revisionId = 3, slotId = 11, dayIndex = 0, position = 0, templateId = 80, templateName = "Pull"))
        )
        backup.insertWorkoutScheduleActivations(
            listOf(
                WorkoutScheduleActivationEntity(
                    id = 5,
                    scheduleId = 1,
                    startsOn = "2026-11-30",
                    plannedEndsOn = null,
                    stoppedOn = null,
                    stopReason = null,
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 2,
                    openScheduleId = 1
                )
            )
        )
        val occurrences = ScheduleOccurrenceRepository(database, clock, dates)
        val moved = occurrences.moveRecurring(RecurringOccurrenceTarget(5, 11, monday), saturday)
        assertTrue(moved is OccurrenceEditResult.Saved)
        val rowId = (moved as OccurrenceEditResult.Saved).id
        assertEquals(saturday.toString(), database.scheduledWorkoutDao().getEntity(rowId)!!.scheduledDate)
        assertEquals(monday.toString(), database.scheduledWorkoutDao().getEntity(rowId)!!.nominalDate)

        assertEquals(DeactivationResult.Deactivated, ScheduleActivationRepository(database, clock, dates).deactivate(1))
        assertNull(
            "moved past stop is not cancelled because nominalDate is before stop",
            database.scheduledWorkoutDao().getEntity(rowId)!!.cancelledAt
        )

        val projected = SchedulingRepository(database.schedulingDao()).project(
            saturday,
            saturday,
            ScheduleQueryPurpose.ACTIVE_PLANNING,
            SchedulingAccess(canActivelySchedule = true)
        )
        assertEquals(1, projected.size)
        assertEquals(saturday, projected.single().scheduledDate)
        assertEquals(false, projected.single().skipped)
    }
}
