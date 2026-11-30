package app.mymusclemap.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.domain.schedule.ProjectedIdentity
import app.mymusclemap.domain.schedule.ProjectedSource
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class SchedulingRepositoryTest {
    private val monday = LocalDate.of(2026, 3, 2)
    private lateinit var database: WeightDatabase
    private lateinit var repository: SchedulingRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeightDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = SchedulingRepository(database.schedulingDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun projectionReadsAVirtualOccurrenceWithoutWriting() = runTest {
        insertPlan()
        val before = counts()

        val projected = repository.project(
            monday,
            monday,
            ScheduleQueryPurpose.ACTIVE_PLANNING,
            SchedulingAccess(canActivelySchedule = true)
        )
        val observed = repository.observe(
            monday,
            monday,
            ScheduleQueryPurpose.ACTIVE_PLANNING,
            SchedulingAccess(canActivelySchedule = true)
        ).first()

        assertEquals(projected, observed)
        assertEquals(ProjectedIdentity.Recurring(5, 11, monday), projected.single().identity)
        assertEquals("Strength", projected.single().scheduleName)
        assertNull(projected.single().materializedId)
        assertEquals(before, counts())
    }

    @Test
    fun completionFollowsTheScheduledWorkoutLinkOnly() = runTest {
        insertPlan()
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = 20,
                scheduledDate = monday.toString(),
                originalScheduledDate = monday.toString(),
                templateId = 80,
                templateName = "Pull",
                createdAt = 40,
                activationId = 5,
                slotId = 11,
                periodIndex = 0,
                nominalDate = monday.toString()
            )
        )
        database.workoutSessionDao().insertSession(session(id = 8, scheduledWorkoutId = 20, status = "COMPLETED"))
        database.workoutSessionDao().insertSession(session(id = 9, scheduledWorkoutId = null, status = "COMPLETED"))

        val result = repository.project(
            monday,
            monday,
            ScheduleQueryPurpose.ACTIVE_PLANNING,
            SchedulingAccess(canActivelySchedule = true)
        )

        assertEquals(1, result.size)
        assertEquals(8L, result.single().sessionId)
        assertEquals(ScheduledWorkoutStatus.COMPLETED, result.single().status)
        assertEquals(20L, result.single().materializedId)
    }

    @Test
    fun twoSchedulesWithTheSameTemplateStayIndependent() = runTest {
        insertPlan()
        database.appBackupDao().insertWorkoutSchedules(
            listOf(WorkoutScheduleEntity(id = 2, name = "Conditioning", createdAt = 3, updatedAt = 3))
        )
        database.appBackupDao().insertWorkoutScheduleSlots(
            listOf(WorkoutScheduleSlotEntity(id = 12, scheduleId = 2, createdAt = 4))
        )
        database.appBackupDao().insertWorkoutScheduleRevisions(
            listOf(
                WorkoutScheduleRevisionEntity(
                    id = 4,
                    scheduleId = 2,
                    effectiveFrom = "2026-01-05",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7
                )
            )
        )
        database.appBackupDao().insertWorkoutSchedulePlacements(
            listOf(
                WorkoutSchedulePlacementEntity(
                    id = 6,
                    revisionId = 4,
                    slotId = 12,
                    dayIndex = 0,
                    position = 0,
                    templateId = 80,
                    templateName = "Pull"
                )
            )
        )
        database.appBackupDao().insertWorkoutScheduleActivations(
            listOf(
                WorkoutScheduleActivationEntity(
                    id = 6,
                    scheduleId = 2,
                    startsOn = monday.toString(),
                    plannedEndsOn = null,
                    stoppedOn = null,
                    stopReason = null,
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 10,
                    openScheduleId = 2
                )
            )
        )

        val result = repository.project(
            monday,
            monday,
            ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS,
            SchedulingAccess(canActivelySchedule = false)
        )

        assertEquals(listOf(ProjectedSource.RECURRING, ProjectedSource.RECURRING), result.map { it.source })
        assertEquals(setOf(1L, 2L), result.map { it.scheduleId }.toSet())
        assertEquals(setOf(5L, 6L), result.map { it.activationId }.toSet())
        assertTrue(result.all { it.templateId == 80L && it.status == ScheduledWorkoutStatus.PLANNED })
    }

    private suspend fun insertPlan() {
        database.workoutTemplateDao().insertTemplate(
            WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1)
        )
        database.appBackupDao().insertWorkoutSchedules(
            listOf(WorkoutScheduleEntity(id = 1, name = "Strength", createdAt = 1, updatedAt = 2))
        )
        database.appBackupDao().insertWorkoutScheduleSlots(
            listOf(WorkoutScheduleSlotEntity(id = 11, scheduleId = 1, createdAt = 3))
        )
        database.appBackupDao().insertWorkoutScheduleRevisions(
            listOf(
                WorkoutScheduleRevisionEntity(
                    id = 3,
                    scheduleId = 1,
                    effectiveFrom = "2026-01-05",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7
                )
            )
        )
        database.appBackupDao().insertWorkoutSchedulePlacements(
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
        database.appBackupDao().insertWorkoutScheduleActivations(
            listOf(
                WorkoutScheduleActivationEntity(
                    id = 5,
                    scheduleId = 1,
                    startsOn = monday.toString(),
                    plannedEndsOn = null,
                    stoppedOn = null,
                    stopReason = null,
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 9,
                    openScheduleId = 1
                )
            )
        )
    }

    private suspend fun session(id: Long, scheduledWorkoutId: Long?, status: String): WorkoutSessionEntity {
        return WorkoutSessionEntity(
            id = id,
            templateId = 80,
            templateName = "Pull",
            status = status,
            workoutDate = monday.toString(),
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
            scheduledWorkoutId = scheduledWorkoutId,
            clientWorkoutId = "session-$id"
        )
    }

    private fun counts(): Pair<Int, Int> {
        val scheduled = count("scheduled_workouts")
        val sessions = count("workout_sessions")
        return scheduled to sessions
    }

    private fun count(table: String): Int {
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            assertTrue(cursor.moveToFirst())
            return cursor.getInt(0)
        }
    }
}
