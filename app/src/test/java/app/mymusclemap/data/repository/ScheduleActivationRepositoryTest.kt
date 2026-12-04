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
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.domain.schedule.ProContinuityHistory
import app.mymusclemap.domain.schedule.SchedulePhase
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.domain.workout.ScheduleStopReason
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
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
class ScheduleActivationRepositoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-04-09T12:00:00Z"), ZoneOffset.UTC)
    private var today = LocalDate.of(2026, 4, 9)
    private val thursday = LocalDate.of(2026, 4, 9)
    private val monday = LocalDate.of(2026, 4, 6)

    @Test
    fun weeklyOpenActivationProjectsFromThursdayAndWritesNoRows() = runTest {
        val database = open()
        try {
            val id = weekly(database, "Push")
            val result = repo(database).activate(id, thursday, null) as ActivationResult.Activated
            val row = database.schedulingDao().activationsForSchedule(id).single()
            assertEquals(result.id, row.id)
            assertEquals("2026-04-09", row.startsOn)
            assertNull(row.plannedEndsOn)
            assertNull(row.stoppedOn)
            assertNull(row.stopReason)
            assertEquals(id, row.openScheduleId)
            assertEquals("WEEKLY", row.cycleMode)
            assertEquals(7, row.cycleLengthDays)
            assertEquals(0, database.scheduledWorkoutDao().observeAll().first().size)
            val projected = project(database, monday, monday.plusDays(6))
            assertEquals(listOf(thursday), projected.map { it.nominalDate })
            assertEquals(listOf(result.id), projected.map { it.activationId })
        } finally {
            database.close()
        }
    }

    @Test
    fun midweekAbAndCustomUseTheExistingAnchor() = runTest {
        val database = open()
        try {
            val ab = cycle(database, "AB", "AB", 14, listOf(3 to "Push", 7 to "Pull"))
            val custom = cycle(database, "Custom", "CUSTOM", 3, listOf(0 to "Push"))
            repo(database).activate(ab, thursday, null)
            repo(database).activate(custom, thursday, null)
            val abDates = project(database, monday, LocalDate.of(2026, 4, 13))
                .filter { it.scheduleId == ab }
                .map { it.nominalDate }
            assertEquals(listOf(thursday, LocalDate.of(2026, 4, 13)), abDates)
            val customDates = project(database, thursday, LocalDate.of(2026, 4, 12))
                .filter { it.scheduleId == custom }
                .map { it.nominalDate }
            assertEquals(listOf(thursday, LocalDate.of(2026, 4, 12)), customDates)
            assertEquals(
                listOf(0, 1),
                project(database, thursday, LocalDate.of(2026, 4, 12))
                    .filter { it.scheduleId == custom }
                    .map { it.periodIndex }
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun twoSchedulesCanShareATemplateOnOneDate() = runTest {
        val database = open()
        try {
            val first = weekly(database, "Push")
            val second = weekly(database, "Also")
            repo(database).activate(first, thursday, null)
            repo(database).activate(second, thursday, null)
            val projected = project(database, thursday, thursday)
            assertEquals(setOf(first, second), projected.map { it.scheduleId }.toSet())
            assertEquals(listOf("Push", "Push"), projected.map { it.templateName }.sorted())
            assertEquals(2, database.schedulingDao().getActivations().count { it.openScheduleId != null })
        } finally {
            database.close()
        }
    }

    @Test
    fun endDateIsInclusiveAndAMissingOrEmptyCycleIsRejected() = runTest {
        val database = open()
        try {
            val cycles = repo(database)
            val id = weekly(database, "Push")
            assertTrue(cycles.activate(id, thursday, wednesday()) is ActivationResult.InvalidDates)
            assertEquals(0, database.schedulingDao().activationsForSchedule(id).size)
            cycles.activate(id, thursday, thursday)
            val dates = project(database, thursday, friday()).map { it.nominalDate }
            assertEquals(listOf(thursday), dates)
            val bare = (ScheduleCatalogRepository(database, clock).create("Bare") as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
            assertEquals(ActivationResult.NoRevision, cycles.activate(bare, thursday, null))
            val empty = cycle(database, "Empty", "WEEKLY", 7, emptyList())
            assertEquals(ActivationResult.NoPlacements, cycles.activate(empty, thursday, null))
        } finally {
            database.close()
        }
    }

    @Test
    fun aSecondOpenActivationIsRejectedEvenFromTwoCallers() = runTest {
        val database = open()
        try {
            val id = weekly(database, "Push")
            val cycles = repo(database)
            assertTrue(cycles.activate(id, thursday, null) is ActivationResult.Activated)
            assertEquals(ActivationResult.Overlaps, cycles.activate(id, friday(), null))
            val start = CountDownLatch(1)
            val ready = CountDownLatch(2)
            val other = weekly(database, "Other")
            val results = ConcurrentLinkedQueue<ActivationResult>()
            val threads = List(2) {
                Thread {
                    ready.countDown()
                    start.await()
                    runBlocking { results += cycles.activate(other, thursday, null) }
                }
            }
            threads.forEach { it.start() }
            ready.await()
            start.countDown()
            threads.forEach { it.join() }
            assertEquals(1, results.count { it is ActivationResult.Activated })
            assertEquals(1, results.count { it == ActivationResult.Overlaps })
            assertEquals(1, database.schedulingDao().activationsForSchedule(other).size)
        } finally {
            database.close()
        }
    }

    @Test
    fun deactivationStopsFuturePlanningAndKeepsSessions() = runTest {
        val database = open()
        try {
            val id = weekly(database, "Push")
            val activation = (repo(database).activate(id, monday, null) as ActivationResult.Activated).id
            val slot = database.schedulingDao().slotsForSchedule(id).first().id
            database.scheduledWorkoutDao().insert(workout(30, "2026-04-08", activation, slot))
            database.scheduledWorkoutDao().insert(workout(31, "2026-04-09", activation, slot))
            database.scheduledWorkoutDao().insert(workout(32, "2026-04-10", activation, slot))
            database.workoutSessionDao().insertSession(session(1, 30, "COMPLETED"))
            database.workoutSessionDao().insertSession(session(2, 31, "IN_PROGRESS"))
            assertEquals(DeactivationResult.Deactivated, repo(database).deactivate(id))
            assertEquals(DeactivationResult.Deactivated, repo(database).deactivate(id))
            val row = database.schedulingDao().activationsForSchedule(id).single()
            assertEquals("2026-04-09", row.stoppedOn)
            assertEquals(ScheduleStopReason.USER.name, row.stopReason)
            assertNull(row.openScheduleId)
            assertEquals("Push", database.schedulingDao().getSchedule(id)!!.name)
            assertNull(database.scheduledWorkoutDao().getEntity(30)!!.cancelledAt)
            assertNull(database.scheduledWorkoutDao().getEntity(31)!!.cancelledAt)
            assertTrue(database.scheduledWorkoutDao().getEntity(32)!!.cancelledAt != null)
            assertEquals("COMPLETED", database.workoutSessionDao().getById(1)!!.status)
            assertEquals("IN_PROGRESS", database.workoutSessionDao().getById(2)!!.status)
            assertEquals(slot, database.scheduledWorkoutDao().getEntity(30)!!.slotId)
            assertEquals(activation, database.scheduledWorkoutDao().getEntity(30)!!.activationId)
            assertEquals("2026-04-08", database.scheduledWorkoutDao().getEntity(30)!!.nominalDate)
            val visible = project(database, thursday, friday()).map { it.materializedId }
            assertTrue(32L !in visible)
            assertTrue(31L in visible)
        } finally {
            database.close()
        }
    }

    @Test
    fun reactivationStartsANewAnchorAndKeepsTheOldPeriod() = runTest {
        val database = open()
        try {
            val id = cycle(database, "Push", "CUSTOM", 1, listOf(0 to "Push"))
            val cycles = repo(database)
            val first = (cycles.activate(id, monday, null) as ActivationResult.Activated).id
            cycles.deactivate(id)
            val second = (cycles.activate(id, friday(), null) as ActivationResult.Activated).id
            assertTrue(first != second)
            val rows = database.schedulingDao().activationsForSchedule(id)
            assertEquals("2026-04-06", rows.first().startsOn)
            assertEquals("2026-04-09", rows.first().stoppedOn)
            assertEquals("2026-04-10", rows.last().startsOn)
            assertNull(rows.last().stoppedOn)
            val restarted = project(database, friday(), friday()).single()
            assertEquals(second, restarted.activationId)
            assertEquals(0, restarted.periodIndex)
            val history = project(database, monday, monday).single()
            assertEquals(first, history.activationId)
            assertEquals(0, history.periodIndex)
        } finally {
            database.close()
        }
    }

    @Test
    fun aFinishedPlanCanBeActivatedAgainWithoutChangingItsEnd() = runTest {
        val database = open()
        try {
            val id = weekly(database, "Push")
            val cycles = repo(database)
            val first = (cycles.activate(id, monday, thursday) as ActivationResult.Activated).id
            today = friday()
            val listed = ScheduleCatalogRepository(database, clockFor(friday())).observe().first().single()
            assertEquals(SchedulePhase.ENDED, listed.phase)
            assertEquals(false, listed.active)
            val second = (cycles.activate(id, friday(), null) as ActivationResult.Activated).id
            val rows = database.schedulingDao().activationsForSchedule(id)
            assertEquals(first, rows.first().id)
            assertEquals("2026-04-09", rows.first().plannedEndsOn)
            assertEquals("2026-04-10", rows.first().stoppedOn)
            assertEquals(ScheduleStopReason.COMPLETED.name, rows.first().stopReason)
            assertNull(rows.first().openScheduleId)
            assertEquals(second, rows.last().id)
            assertTrue(first != second)
        } finally {
            database.close()
        }
    }

    @Test
    fun deletedAndFreeCallsDoNotOpenAPeriod() = runTest {
        val database = open()
        val other = open()
        try {
            val catalog = ScheduleCatalogRepository(database, clock)
            val id = (catalog.create("Push") as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
            catalog.delete(id)
            assertEquals(ActivationResult.NotFound, repo(database).activate(id, thursday, null))
            val live = weekly(database, "Live")
            val free = repo(database, SelectiveFeatureEntitlements(emptySet()))
            assertEquals(ActivationResult.ReadOnly, free.activate(live, thursday, null))
            assertEquals(0, database.schedulingDao().activationsForSchedule(live).size)
            assertTrue(repo(other).preview(live, thursday) is ActivationPreview.NotFound)
        } finally {
            database.close()
            other.close()
        }
    }

    @Test
    fun proLossStopsThePeriodAndRenewalDoesNotReopenIt() = runTest {
        val database = open()
        try {
            val id = weekly(database, "Push")
            val activation = (repo(database).activate(id, monday, null) as ActivationResult.Activated).id
            var sources = EntitlementSources()
            val reconciler = SchedulingEntitlementReconciler(
                database = database,
                clock = clock,
                sources = { sources },
                subscriptionEvidence = {
                    SubscriptionReconciliationEvidence(false, null, false, true, false)
                },
                continuity = { ProContinuityHistory.Unknown }
            )
            reconciler.reconcile()
            val stopped = database.schedulingDao().getActivations().single()
            assertEquals(activation, stopped.id)
            assertEquals(ScheduleStopReason.ENTITLEMENT.name, stopped.stopReason)
            assertNull(stopped.openScheduleId)
            sources = EntitlementSources(
                subscription = SubscriptionEntitlement(paidUntilInclusive = Instant.parse("2026-05-01T00:00:00Z"))
            )
            reconciler.reconcile()
            val after = database.schedulingDao().getActivations()
            assertEquals(1, after.size)
            assertEquals(ScheduleStopReason.ENTITLEMENT.name, after.single().stopReason)
            assertNull(after.single().openScheduleId)
            val free = repo(database, SelectiveFeatureEntitlements(emptySet()))
            assertEquals(DeactivationResult.Deactivated, free.deactivate(id))
            assertEquals(ScheduleStopReason.ENTITLEMENT.name, database.schedulingDao().getActivations().single().stopReason)
        } finally {
            database.close()
        }
    }

    private fun repo(
        database: WeightDatabase,
        entitlements: app.mymusclemap.domain.entitlement.FeatureEntitlements =
            app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
    ): ScheduleActivationRepository {
        return ScheduleActivationRepository(database, clock, dates(), entitlements)
    }

    private suspend fun project(database: WeightDatabase, start: LocalDate, end: LocalDate) =
        SchedulingRepository(database.schedulingDao()).project(
            start,
            end,
            ScheduleQueryPurpose.ACTIVE_PLANNING,
            SchedulingAccess(canActivelySchedule = true)
        )

    private suspend fun weekly(database: WeightDatabase, name: String): Long {
        return cycle(database, name, "WEEKLY", 7, listOf(0 to "Push", 3 to "Push"))
    }

    private suspend fun cycle(
        database: WeightDatabase,
        name: String,
        mode: String,
        length: Int,
        days: List<Pair<Int, String>>
    ): Long {
        val id = (ScheduleCatalogRepository(database, clock).create(name) as app.mymusclemap.domain.schedule.ScheduleMutation.Saved).id
        if (database.workoutTemplateDao().getById(1) == null) {
            database.workoutTemplateDao().insertTemplate(template(1, "Push"))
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
            val slot = database.schedulingDao().insertSlot(
                WorkoutScheduleSlotEntity(scheduleId = id, createdAt = 1)
            )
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

    private fun clockFor(date: LocalDate): Clock {
        return Clock.fixed(date.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    }

    private fun wednesday(): LocalDate = LocalDate.of(2026, 4, 8)
    private fun friday(): LocalDate = LocalDate.of(2026, 4, 10)

    private fun template(id: Long, name: String): WorkoutTemplateEntity {
        return WorkoutTemplateEntity(id, name, name.lowercase(), null, false, 1, 1)
    }

    private fun workout(id: Long, date: String, activationId: Long, slotId: Long): ScheduledWorkoutEntity {
        return ScheduledWorkoutEntity(
            id = id,
            scheduledDate = date,
            originalScheduledDate = date,
            templateId = 1,
            templateName = "Push",
            createdAt = id,
            activationId = activationId,
            slotId = slotId,
            periodIndex = 0,
            nominalDate = date
        )
    }

    private fun session(id: Long, scheduledWorkoutId: Long, status: String): WorkoutSessionEntity {
        return WorkoutSessionEntity(
            id = id,
            templateId = 1,
            templateName = "Push",
            status = status,
            workoutDate = "2026-04-09",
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

    private fun open(): WeightDatabase {
        return Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
    }
}
