package app.mymusclemap.audit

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
import app.mymusclemap.data.repository.ActivationPreview
import app.mymusclemap.data.repository.ActivationResult
import app.mymusclemap.data.repository.CycleEditorLoad
import app.mymusclemap.data.repository.CycleEditorSave
import app.mymusclemap.data.repository.ScheduleActivationRepository
import app.mymusclemap.data.repository.ScheduleCycleRepository
import app.mymusclemap.domain.AdjustableClock
import app.mymusclemap.domain.FixedDateProvider
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.schedule.CycleSlot
import app.mymusclemap.domain.schedule.RecurrenceActivation
import app.mymusclemap.domain.schedule.RecurrenceEngine
import app.mymusclemap.domain.schedule.RecurrencePlacement
import app.mymusclemap.domain.schedule.RecurrenceRevision
import app.mymusclemap.domain.workout.ScheduleCycleMode
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * AUDIT REPRO. A previously activated (now stopped) schedule is changed from Weekly to A/B.
 * The editor writes that revision effective tomorrow, but activation from today snapshots the
 * Weekly revision's geometry, so the A/B week never runs and the editor reverts to Weekly.
 */
@RunWith(RobolectricTestRunner::class)
class AuditReactivationGeometryTest {
    private val today = LocalDate.parse("2026-04-06")
    private val clock = AdjustableClock(Instant.parse("2026-04-06T12:00:00Z"), ZoneOffset.UTC)
    private val dates = FixedDateProvider(today)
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
    fun abEditOfAStoppedWeeklyScheduleIsLostWhenReactivatedToday() = runTest {
        database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(80, "Push", "push", null, false, 1, 1))
        database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(81, "Pull", "pull", null, false, 1, 1))
        val backup = database.appBackupDao()
        backup.insertWorkoutSchedules(listOf(WorkoutScheduleEntity(id = 1, name = "Split", createdAt = 1, updatedAt = 1)))
        backup.insertWorkoutScheduleSlots(listOf(WorkoutScheduleSlotEntity(id = 11, scheduleId = 1, createdAt = 1)))
        backup.insertWorkoutScheduleRevisions(
            listOf(WorkoutScheduleRevisionEntity(id = 3, scheduleId = 1, effectiveFrom = "2026-03-02", cycleMode = "WEEKLY", cycleLengthDays = 7))
        )
        backup.insertWorkoutSchedulePlacements(
            listOf(WorkoutSchedulePlacementEntity(id = 4, revisionId = 3, slotId = 11, dayIndex = 0, position = 0, templateId = 80, templateName = "Push"))
        )
        backup.insertWorkoutScheduleActivations(
            listOf(
                WorkoutScheduleActivationEntity(
                    id = 5, scheduleId = 1, startsOn = "2026-03-02", plannedEndsOn = null,
                    stoppedOn = "2026-03-20", stopReason = "USER", cycleMode = "WEEKLY",
                    cycleLengthDays = 7, createdAt = 2, openScheduleId = null
                )
            )
        )
        val cycles = ScheduleCycleRepository(database, clock, dates)
        val activations = ScheduleActivationRepository(database, clock, dates)

        val abDraft = CycleDraft(
            ScheduleCycleMode.AB,
            ScheduleCycleMode.AB_LENGTH_DAYS,
            listOf(
                CycleSlot(slotId = 11, key = 11, dayIndex = 0, position = 0, templateId = 80, templateName = "Push"),
                CycleSlot(slotId = null, key = -1, dayIndex = 7, position = 0, templateId = 81, templateName = "Pull")
            )
        )
        assertEquals(CycleEditorSave.Saved, cycles.save(1, "Split", abDraft))
        val written = database.schedulingDao().revisionsForSchedule(1).single { it.id != 3L }
        assertEquals("2026-04-07", written.effectiveFrom)
        assertEquals("AB", written.cycleMode)

        val preview = activations.preview(1, today) as ActivationPreview.Ready
        assertEquals("activation review shows the old mode", ScheduleCycleMode.WEEKLY, preview.review.mode)

        val activated = activations.activate(1, today, null) as ActivationResult.Activated
        val row = database.schedulingDao().activationsForSchedule(1).single { it.id == activated.id }
        assertEquals("WEEKLY", row.cycleMode)
        assertEquals(7, row.cycleLengthDays)

        val revisions = database.schedulingDao().revisionsForSchedule(1).map { revision ->
            RecurrenceRevision(
                id = revision.id,
                scheduleId = 1,
                effectiveFrom = LocalDate.parse(revision.effectiveFrom),
                placements = database.schedulingDao().placementsForRevision(revision.id).map {
                    RecurrencePlacement(it.slotId, it.dayIndex, it.position, it.templateId, it.templateName)
                }
            )
        }
        val occurrences = RecurrenceEngine.occurrences(
            start = today,
            endInclusive = today.plusDays(27),
            activations = listOf(
                RecurrenceActivation(
                    id = activated.id, scheduleId = 1, startsOn = today,
                    cycleMode = ScheduleCycleMode.WEEKLY, cycleLengthDays = 7
                )
            ),
            revisions = revisions
        )
        assertTrue("week-B workout never occurs", occurrences.none { it.templateName == "Pull" })
        assertEquals(
            "week-A workout runs every week instead of every other week",
            listOf("2026-04-06", "2026-04-13", "2026-04-20", "2026-04-27"),
            occurrences.filter { it.templateName == "Push" }.map { it.nominalDate.toString() }
        )

        val reloaded = (cycles.load(1) as CycleEditorLoad.Ready).document.draft
        assertEquals("editor reverts to Weekly", ScheduleCycleMode.WEEKLY, reloaded.mode)
        assertTrue("week-B slot disappears from the editor", reloaded.slots.none { it.templateName == "Pull" })
    }
}
