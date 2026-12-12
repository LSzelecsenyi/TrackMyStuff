package app.mymusclemap.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.appbackup.AppBackupRestoreResult
import app.mymusclemap.data.appbackup.AppBackupSource
import app.mymusclemap.data.appbackup.AppBackupWriteResult
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.preferences.ThemePreferences
import app.mymusclemap.data.progress.ProgressPhotoStore
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.schedule.CycleDraft
import app.mymusclemap.domain.schedule.CycleDrafts
import app.mymusclemap.domain.schedule.CycleEdit
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class ScheduleReactivationTest {
    private val clock = Clock.fixed(Instant.parse("2026-04-11T12:00:00Z"), ZoneOffset.UTC)
    private var today = LocalDate.of(2026, 4, 6)
    private val monday = LocalDate.of(2026, 4, 6)
    private val saturday = LocalDate.of(2026, 4, 11)
    private val nextSaturday = LocalDate.of(2026, 4, 18)

    @Test
    fun inactiveSaturdayEditIsUsedByTheNextActivation() = runTest {
        val database = open()
        try {
            val push = database.workoutTemplateDao().insertTemplate(template("Push Day"))
            val pull = database.workoutTemplateDao().insertTemplate(template("Pull Day"))
            val id = schedule(database, "Week")
            val cycles = cycles(database)
            var draft = add(ready(cycles.load(id)).draft, SATURDAY, push, "Push Day", -1)
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Week", draft))
            val firstActivation = (activations(database).activate(id, monday, null) as ActivationResult.Activated).id
            today = saturday
            val before = project(database, saturday, saturday).filter { it.activationId == firstActivation }
            assertEquals(listOf("Push Day"), before.map { it.templateName })
            val firstSlot = before.single().slotId!!
            database.scheduledWorkoutDao().insert(stored(40, saturday, firstActivation, firstSlot, "Push Day", push))
            database.workoutSessionDao().insertSession(session(7, 40))
            assertEquals(DeactivationResult.Deactivated, activations(database).deactivate(id))

            val reloaded = ready(ScheduleCycleRepository(database, clock, dates()).load(id)).draft
            draft = add(reloaded, SATURDAY, pull, "Pull Day", -2)
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Week", draft))
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Week", draft))
            val revisions = database.schedulingDao().revisionsForSchedule(id)
            assertEquals(listOf("2026-04-06", "2026-04-11"), revisions.map { it.effectiveFrom })
            val original = database.schedulingDao().placementsForRevision(revisions.first().id)
            assertEquals(listOf("Push Day"), original.map { it.templateName })
            val current = database.schedulingDao().placementsForRevision(revisions.last().id)
            assertEquals(listOf("Push Day", "Pull Day"), current.map { it.templateName })
            assertEquals(2, current.map { it.slotId }.distinct().size)
            assertTrue(firstSlot in current.map { it.slotId })

            val secondActivation = (activations(database).activate(id, saturday, null) as ActivationResult.Activated).id
            assertNotEquals(firstActivation, secondActivation)
            val live = project(database, saturday, saturday).filter { it.activationId == secondActivation }
            assertEquals(listOf("Pull Day", "Push Day"), live.map { it.templateName }.sorted())
            assertEquals(setOf(secondActivation), live.map { it.activationId }.toSet())
            assertEquals(2, live.map { it.slotId }.distinct().size)
            assertTrue(live.all { it.status == ScheduledWorkoutStatus.PLANNED })
            val observed = SchedulingRepository(database.schedulingDao()).observe(
                saturday,
                saturday,
                ScheduleQueryPurpose.ACTIVE_PLANNING,
                SchedulingAccess(canActivelySchedule = true)
            ).first().filter { it.activationId == secondActivation }
            assertEquals(live.map { it.slotId }.toSet(), observed.map { it.slotId }.toSet())
            val kept = database.workoutSessionDao().getById(7)!!
            assertEquals("COMPLETED", kept.status)
            assertEquals(40L, kept.scheduledWorkoutId)
            assertNull(database.scheduledWorkoutDao().getEntity(40)!!.cancelledAt)
            assertEquals(1, database.scheduledWorkoutDao().observeAll().first().size)
            val exported = ByteArrayOutputStream()
            val photos = File(
                ApplicationProvider.getApplicationContext<Context>().cacheDir,
                "reactivation-backup"
            ).apply { mkdirs() }
            val backup = AppBackupRepository(
                database,
                ThemePreferences(ApplicationProvider.getApplicationContext()),
                progressPhotoStore = ProgressPhotoStore(photos),
                instantSource = { Instant.parse("2026-04-11T12:00:00Z") }
            )
            assertEquals(
                AppBackupWriteResult.Written(0),
                backup.exportArchive(AppBackupSource("app.mymusclemap", "0.1.0"), exported)
            )
            assertEquals(
                AppBackupRestoreResult.Success,
                backup.restore(ByteArrayInputStream(exported.toByteArray()))
            )
            val restoredRevisions = database.schedulingDao().revisionsForSchedule(id)
            assertEquals(listOf("2026-04-06", "2026-04-11"), restoredRevisions.map { it.effectiveFrom })
            assertEquals(2, database.schedulingDao().activationsForSchedule(id).size)
            assertEquals(
                listOf("Push Day", "Pull Day"),
                database.schedulingDao().placementsForRevision(restoredRevisions.last().id).map { it.templateName }
            )
            assertEquals("COMPLETED", database.workoutSessionDao().getById(7)!!.status)
            assertEquals(40L, database.workoutSessionDao().getById(7)!!.scheduledWorkoutId)
        } finally {
            database.close()
        }
    }

    @Test
    fun activeSaturdayEditWaitsUntilTomorrowAndKeepsToday() = runTest {
        val database = open()
        try {
            val push = database.workoutTemplateDao().insertTemplate(template("Push Day"))
            val pull = database.workoutTemplateDao().insertTemplate(template("Pull Day"))
            val id = schedule(database, "Week")
            val cycles = cycles(database)
            var draft = add(ready(cycles.load(id)).draft, SATURDAY, push, "Push Day", -1)
            cycles.save(id, "Week", draft)
            val activation = (activations(database).activate(id, monday, null) as ActivationResult.Activated).id
            today = saturday
            draft = add(ready(cycles.load(id)).draft, SATURDAY, pull, "Pull Day", -2)
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Week", draft))
            assertEquals(CycleEditorSave.Saved, cycles.save(id, "Week", draft))
            val revisions = database.schedulingDao().revisionsForSchedule(id)
            assertEquals(listOf("2026-04-06", "2026-04-12"), revisions.map { it.effectiveFrom })
            assertEquals(2, revisions.map { it.id }.distinct().size)
            val open = database.schedulingDao().activationsForSchedule(id).single()
            assertEquals(activation, open.id)
            assertNull(open.stoppedOn)
            val todayPlan = project(database, saturday, saturday).filter { it.activationId == activation }
            assertEquals(listOf("Push Day"), todayPlan.map { it.templateName })
            val next = project(database, nextSaturday, nextSaturday).filter { it.activationId == activation }
            assertEquals(listOf("Pull Day", "Push Day"), next.map { it.templateName }.sorted())
            assertEquals(2, next.map { it.slotId }.distinct().size)
        } finally {
            database.close()
        }
    }

    @Test
    fun removingASlotStopsFutureOccurrencesAndLeavesToday() = runTest {
        val database = open()
        try {
            val push = database.workoutTemplateDao().insertTemplate(template("Push Day"))
            val pull = database.workoutTemplateDao().insertTemplate(template("Pull Day"))
            val id = schedule(database, "Week")
            val cycles = cycles(database)
            var draft = add(ready(cycles.load(id)).draft, SATURDAY, push, "Push Day", -1)
            draft = add(draft, SATURDAY, pull, "Pull Day", -2)
            cycles.save(id, "Week", draft)
            val activation = (activations(database).activate(id, monday, null) as ActivationResult.Activated).id
            today = saturday
            val loaded = ready(cycles.load(id)).draft
            val pullSlot = loaded.onDay(SATURDAY).single { it.templateName == "Pull Day" }
            draft = (CycleDrafts.remove(loaded, pullSlot.key, -3) as CycleEdit.Updated).draft
            cycles.save(id, "Week", draft)
            val todayPlan = project(database, saturday, saturday).map { it.templateName }.sorted()
            assertEquals(listOf("Pull Day", "Push Day"), todayPlan)
            val next = project(database, nextSaturday, nextSaturday).filter { it.activationId == activation }
            assertEquals(listOf("Push Day"), next.map { it.templateName })
            assertTrue(next.none { it.slotId == pullSlot.slotId })
        } finally {
            database.close()
        }
    }

    @Test
    fun twoIdenticalTemplatesStayIndependentAfterReactivation() = runTest {
        today = saturday
        val database = open()
        try {
            val push = database.workoutTemplateDao().insertTemplate(template("Push Day"))
            val id = schedule(database, "Week")
            val cycles = cycles(database)
            var draft = add(ready(cycles.load(id)).draft, SATURDAY, push, "Push Day", -1)
            cycles.save(id, "Week", draft)
            val first = (activations(database).activate(id, saturday, null) as ActivationResult.Activated).id
            activations(database).deactivate(id)
            draft = add(ready(cycles.load(id)).draft, SATURDAY, push, "Push Day", -2)
            cycles.save(id, "Week", draft)
            val second = (activations(database).activate(id, saturday, null) as ActivationResult.Activated).id
            assertNotEquals(first, second)
            val live = project(database, saturday, saturday).filter { it.activationId == second }
            assertEquals(listOf("Push Day", "Push Day"), live.map { it.templateName })
            assertEquals(2, live.map { it.slotId }.filterNotNull().distinct().size)
        } finally {
            database.close()
        }
    }

    @Test
    fun abAndCustomReactivationUseTheInactiveDefinition() = runTest {
        today = saturday
        val database = open()
        try {
            val push = database.workoutTemplateDao().insertTemplate(template("Push Day"))
            val pull = database.workoutTemplateDao().insertTemplate(template("Pull Day"))
            reactivate(database, push, pull, ScheduleCycleMode.AB, ScheduleCycleMode.AB_LENGTH_DAYS)
            reactivate(database, push, pull, ScheduleCycleMode.CUSTOM, 10)
        } finally {
            database.close()
        }
    }

    @Test
    fun freeCannotSaveOrActivateTheEditedCycle() = runTest {
        today = saturday
        val database = open()
        try {
            val push = database.workoutTemplateDao().insertTemplate(template("Push Day"))
            val id = schedule(database, "Week")
            val cycles = cycles(database)
            val draft = add(ready(cycles.load(id)).draft, SATURDAY, push, "Push Day", -1)
            cycles.save(id, "Week", draft)
            activations(database).activate(id, saturday, null)
            activations(database).deactivate(id)
            val freeCycles = ScheduleCycleRepository(
                database,
                clock,
                dates(),
                SelectiveFeatureEntitlements(emptySet())
            )
            val edited = add(ready(cycles.load(id)).draft, SATURDAY, push, "Push Day", -2)
            assertEquals(CycleEditorSave.ReadOnly, freeCycles.save(id, "Week", edited))
            val freeActivation = ScheduleActivationRepository(
                database,
                clock,
                dates(),
                SelectiveFeatureEntitlements(emptySet())
            )
            assertEquals(ActivationResult.ReadOnly, freeActivation.activate(id, saturday, null))
            assertEquals(1, database.schedulingDao().revisionsForSchedule(id).size)
            assertEquals(1, database.schedulingDao().activationsForSchedule(id).size)
            assertTrue(SelectiveFeatureEntitlements(emptySet()).hasAccess(AppFeature.AdvancedPlanning).not())
        } finally {
            database.close()
        }
    }

    private suspend fun reactivate(
        database: WeightDatabase,
        push: Long,
        pull: Long,
        mode: ScheduleCycleMode,
        length: Int
    ) {
        val id = schedule(database, mode.name)
        val cycles = cycles(database)
        var draft = ready(cycles.load(id)).draft
        draft = (CycleDrafts.changeMode(draft, mode, -1, true) as CycleEdit.Updated).draft
        if (mode == ScheduleCycleMode.CUSTOM) {
            draft = (CycleDrafts.resize(draft, length, -1, true) as CycleEdit.Updated).draft
        }
        val day = if (mode == ScheduleCycleMode.CUSTOM) 0 else SATURDAY
        draft = add(draft, day, push, "Push Day", -2)
        assertEquals(CycleEditorSave.Saved, cycles.save(id, mode.name, draft))
        val first = (activations(database).activate(id, saturday, null) as ActivationResult.Activated).id
        activations(database).deactivate(id)
        draft = add(ready(cycles.load(id)).draft, day, pull, "Pull Day", -3)
        assertEquals(CycleEditorSave.Saved, cycles.save(id, mode.name, draft))
        val second = (activations(database).activate(id, saturday, null) as ActivationResult.Activated).id
        assertNotEquals(first, second)
        val live = project(database, saturday, saturday).filter { it.activationId == second }
        assertEquals(listOf("Pull Day", "Push Day"), live.map { it.templateName }.sorted())
        val activation = database.schedulingDao().activationsForSchedule(id).last()
        assertEquals(mode.name, activation.cycleMode)
        assertEquals(length, activation.cycleLengthDays)
    }

    private fun add(draft: CycleDraft, day: Int, templateId: Long, name: String, key: Long): CycleDraft {
        return (CycleDrafts.addWorkout(draft, day, templateId, name, key) as CycleEdit.Updated).draft
    }

    private fun cycles(database: WeightDatabase) = ScheduleCycleRepository(database, clock, dates())

    private fun activations(database: WeightDatabase) = ScheduleActivationRepository(database, clock, dates())

    private suspend fun project(database: WeightDatabase, start: LocalDate, end: LocalDate) =
        SchedulingRepository(database.schedulingDao()).project(
            start,
            end,
            ScheduleQueryPurpose.ACTIVE_PLANNING,
            SchedulingAccess(canActivelySchedule = true)
        )

    private suspend fun schedule(database: WeightDatabase, name: String): Long {
        return (ScheduleCatalogRepository(database, clock).create(name) as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
    }

    private fun ready(result: CycleEditorLoad) = (result as CycleEditorLoad.Ready).document

    private fun template(name: String) = WorkoutTemplateEntity(0, name, name.lowercase(), null, false, 1, 1)

    private fun stored(
        id: Long,
        date: LocalDate,
        activationId: Long,
        slotId: Long,
        name: String,
        templateId: Long
    ) = ScheduledWorkoutEntity(
        id = id,
        scheduledDate = date.toString(),
        originalScheduledDate = date.toString(),
        templateId = templateId,
        templateName = name,
        createdAt = id,
        activationId = activationId,
        slotId = slotId,
        periodIndex = 0,
        nominalDate = date.toString()
    )

    private fun session(id: Long, scheduledWorkoutId: Long) = WorkoutSessionEntity(
        id = id,
        templateId = 1,
        templateName = "Push Day",
        status = "COMPLETED",
        workoutDate = saturday.toString(),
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
        clientWorkoutId = "11111111-1111-4111-8111-111111111107"
    )

    private fun dates(): DateProvider = object : DateProvider {
        override fun today(): LocalDate = today
        override fun now(): LocalDateTime = today.atStartOfDay()
        override fun observeToday() = flowOf(today)
    }

    private fun open(): WeightDatabase {
        return Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    private companion object {
        const val SATURDAY = 5
    }
}
