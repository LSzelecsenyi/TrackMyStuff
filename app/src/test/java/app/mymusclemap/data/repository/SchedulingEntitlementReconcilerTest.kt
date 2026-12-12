package app.mymusclemap.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.SchedulingEntitlementLedgerEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.domain.FixedDateProvider
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.domain.exercise.ExerciseCategory
import app.mymusclemap.domain.exercise.ExerciseDraft
import app.mymusclemap.domain.exercise.ExerciseSaveResult
import app.mymusclemap.domain.exercise.MeasurementType
import app.mymusclemap.domain.exercise.MovementPattern
import app.mymusclemap.domain.exercise.MuscleGroup
import app.mymusclemap.domain.exercise.ResistanceBasis
import app.mymusclemap.domain.exercise.WeightInterpretation
import app.mymusclemap.domain.schedule.ProjectedIdentity
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import app.mymusclemap.domain.workout.FinishWorkoutResult
import app.mymusclemap.domain.workout.PlannedLoadKind
import app.mymusclemap.domain.workout.PlannedSetDraft
import app.mymusclemap.domain.workout.ScheduleWorkoutResult
import app.mymusclemap.domain.workout.ScheduledWorkoutStatus
import app.mymusclemap.domain.workout.SessionStatus
import app.mymusclemap.domain.workout.StartWorkoutResult
import app.mymusclemap.domain.workout.TemplateDraft
import app.mymusclemap.domain.workout.TemplateExerciseDraft
import app.mymusclemap.domain.workout.TemplateSaveResult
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

@RunWith(RobolectricTestRunner::class)
class SchedulingEntitlementReconcilerTest {
    private val zone = ZoneOffset.UTC
    private val march15 = Instant.parse("2026-03-15T00:00:00Z")
    private val april5 = Instant.parse("2026-04-05T12:00:00Z")
    private val april15 = Instant.parse("2026-04-15T00:00:00Z")
    private val may1 = Instant.parse("2026-05-01T00:00:00Z")
    private val today = LocalDate.parse("2026-04-05")
    private val clock = Clock.fixed(april5, zone)
    private lateinit var database: WeightDatabase
    private lateinit var sources: EntitlementSources
    private lateinit var evidence: SubscriptionReconciliationEvidence
    private lateinit var history: app.mymusclemap.domain.schedule.ProContinuityHistory
    private lateinit var reconciler: SchedulingEntitlementReconciler

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeightDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        sources = EntitlementSources()
        evidence = settledNone()
        history = app.mymusclemap.domain.schedule.ProContinuityHistory.Unknown
        reconciler = SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { sources },
            subscriptionEvidence = { evidence },
            continuity = { history }
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun debugHoldPausesEntitlementStopsUntilTheHoldEnds() = runTest {
        insertPlans()
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = march15))
        evidence = verified(march15)
        var hold = true
        val holding = SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { sources },
            subscriptionEvidence = { evidence },
            continuity = { history },
            debugMaintainsScheduling = { hold }
        )
        holding.reconcile()
        assertNull(database.schedulingDao().getActivations().single { it.id == 5L }.stoppedOn)
        assertNull(database.schedulingDao().getEntitlementLedger())
        hold = false
        holding.reconcile()
        val stopped = database.schedulingDao().getActivations().single { it.id == 5L }
        assertEquals("2026-03-15", stopped.stoppedOn)
        assertEquals("ENTITLEMENT", stopped.stopReason)
    }

    @Test
    fun verifiedLossPersistsAndProjectsWithoutPhantomDays() = runTest {
        insertPlans()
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
        database.workoutSessionDao().insertSession(session(8, 20, "COMPLETED", "2026-03-02"))
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = 21,
                scheduledDate = "2026-03-20",
                originalScheduledDate = "2026-03-09",
                templateId = 80,
                templateName = "Pull",
                createdAt = 21,
                activationId = 5,
                slotId = 11,
                periodIndex = 1,
                nominalDate = "2026-03-09"
            )
        )
        database.scheduledWorkoutDao().insert(manual(22, "2026-03-10"))
        database.scheduledWorkoutDao().insert(manual(23, "2026-03-20"))
        database.scheduledWorkoutDao().insert(manual(24, "2026-03-12", cancelledAt = 9L))
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = march15))
        evidence = verified(march15)

        reconciler.reconcile()
        val afterFirst = snapshot()
        reconciler.reconcile()

        assertEquals(afterFirst, snapshot())
        val first = database.schedulingDao().getActivations().single { it.id == 5L }
        val second = database.schedulingDao().getActivations().single { it.id == 6L }
        assertEquals("2026-03-15", first.stoppedOn)
        assertEquals("ENTITLEMENT", first.stopReason)
        assertNull(first.openScheduleId)
        assertEquals("2026-06-01", first.plannedEndsOn)
        assertEquals("2026-03-15", second.stoppedOn)
        assertNull(second.openScheduleId)
        assertEquals("2026-03-15", database.scheduledWorkoutDao().getEntity(21)!!.entitlementSuspendedOn)
        assertEquals("2026-03-15", database.scheduledWorkoutDao().getEntity(23)!!.entitlementSuspendedOn)
        assertNull(database.scheduledWorkoutDao().getEntity(20)!!.entitlementSuspendedOn)
        assertNull(database.scheduledWorkoutDao().getEntity(22)!!.entitlementSuspendedOn)
        assertNull(database.scheduledWorkoutDao().getEntity(24)!!.entitlementSuspendedOn)
        assertEquals(9L, database.scheduledWorkoutDao().getEntity(24)!!.cancelledAt)
        assertEquals("COMPLETED", database.workoutSessionDao().getById(8)!!.status)
        val repository = SchedulingRepository(database.schedulingDao())
        val windowStart = LocalDate.parse("2026-03-01")
        val windowEnd = LocalDate.parse("2026-04-30")
        assertTrue(
            repository.project(windowStart, windowEnd, ScheduleQueryPurpose.ACTIVE_PLANNING, SchedulingAccess(false)).isEmpty()
        )
        val renewed = repository.project(
            LocalDate.parse("2026-03-16"),
            windowEnd,
            ScheduleQueryPurpose.ACTIVE_PLANNING,
            SchedulingAccess(true)
        )
        assertTrue(renewed.isEmpty())
        val historical = repository.project(
            windowStart,
            windowEnd,
            ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS,
            SchedulingAccess(false)
        )
        assertEquals(
            listOf(
                ProjectedIdentity.Recurring(5, 11, LocalDate.parse("2026-03-02")),
                ProjectedIdentity.Recurring(6, 13, LocalDate.parse("2026-03-02")),
                ProjectedIdentity.Recurring(5, 12, LocalDate.parse("2026-03-04")),
                ProjectedIdentity.Recurring(6, 13, LocalDate.parse("2026-03-09")),
                ProjectedIdentity.Manual(22),
                ProjectedIdentity.Recurring(5, 12, LocalDate.parse("2026-03-11"))
            ),
            historical.map { it.identity }
        )
        assertEquals(ScheduledWorkoutStatus.COMPLETED, historical.first().status)
        assertEquals(8L, historical.first().sessionId)
    }

    @Test
    fun renewalDoesNotReopenOrUnsuspend() = runTest {
        insertPlans()
        database.scheduledWorkoutDao().insert(manual(23, "2026-03-20"))
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = march15))
        evidence = verified(march15)
        reconciler.reconcile()
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = april15))
        evidence = verified(april15)
        reconciler.reconcile()

        val activation = database.schedulingDao().getActivations().single { it.id == 5L }
        assertEquals("2026-03-15", activation.stoppedOn)
        assertEquals("ENTITLEMENT", activation.stopReason)
        assertNull(activation.openScheduleId)
        assertEquals("2026-03-15", database.scheduledWorkoutDao().getEntity(23)!!.entitlementSuspendedOn)
        val repository = SchedulingRepository(database.schedulingDao())
        assertTrue(
            repository.project(
                LocalDate.parse("2026-03-16"),
                LocalDate.parse("2026-04-30"),
                ScheduleQueryPurpose.ACTIVE_PLANNING,
                SchedulingAccess(true)
            ).isEmpty()
        )
    }

    @Test
    fun renewalKeepsASuspendedManualBesideANewOneWithTheSameDateAndTemplate() = runTest {
        insertPlans()
        database.scheduledWorkoutDao().insert(manual(23, "2026-04-20"))
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = march15))
        evidence = verified(march15)
        reconciler.reconcile()
        val suspendedOn = database.scheduledWorkoutDao().getEntity(23)!!.entitlementSuspendedOn
        assertEquals("2026-03-15", suspendedOn)
        database.scheduledWorkoutDao().insert(manual(25, "2026-04-20"))
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = april15))
        evidence = verified(april15)
        reconciler.reconcile()

        val old = database.scheduledWorkoutDao().getEntity(23)!!
        val created = database.scheduledWorkoutDao().getEntity(25)!!
        assertEquals(suspendedOn, old.entitlementSuspendedOn)
        assertNull(old.cancelledAt)
        assertNull(created.entitlementSuspendedOn)
        assertNull(created.cancelledAt)
        assertEquals("2026-04-20", old.scheduledDate)
        assertEquals("2026-04-20", created.scheduledDate)
        assertEquals(80L, old.templateId)
        assertEquals(80L, created.templateId)
    }

    @Test
    fun staleSubscriptionCacheDoesNotStopScheduling() = runTest {
        insertPlans()
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = march15))
        evidence = SubscriptionReconciliationEvidence(
            hasSnapshot = true,
            paidUntil = march15,
            entitled = true,
            refreshFinished = true,
            acceptedThisProcess = false
        )
        reconciler.reconcile()

        val activation = database.schedulingDao().getActivations().single { it.id == 5L }
        assertNull(activation.stoppedOn)
        assertEquals(1L, activation.openScheduleId)
        assertNull(database.schedulingDao().getEntitlementLedger())
    }

    @Test
    fun restoredLedgerCannotKeepSchedulingActive() = runTest {
        insertPlans()
        database.schedulingDao().upsertEntitlementLedger(
            SchedulingEntitlementLedgerEntity(
                openEnded = true,
                horizonUntilEpochMillis = may1.toEpochMilli(),
                lastReconciledAtEpochMillis = march15.toEpochMilli()
            )
        )
        sources = EntitlementSources()
        evidence = settledNone()
        reconciler.reconcile()

        val activation = database.schedulingDao().getActivations().single { it.id == 5L }
        assertEquals("2026-04-05", activation.stoppedOn)
        assertEquals("ENTITLEMENT", activation.stopReason)
        assertNull(activation.openScheduleId)
        val ledger = database.schedulingDao().getEntitlementLedger()!!
        assertEquals(false, ledger.openEnded)
        val repository = SchedulingRepository(database.schedulingDao())
        assertTrue(
            repository.project(
                today,
                LocalDate.parse("2026-04-30"),
                ScheduleQueryPurpose.ACTIVE_PLANNING,
                SchedulingAccess(true)
            ).isEmpty()
        )
    }

    @Test
    fun continuousRenewalLeavesActivationsOpen() = runTest {
        insertPlans()
        database.schedulingDao().upsertEntitlementLedger(
            SchedulingEntitlementLedgerEntity(
                openEnded = false,
                horizonUntilEpochMillis = march15.toEpochMilli(),
                lastReconciledAtEpochMillis = march15.toEpochMilli()
            )
        )
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = april15))
        evidence = verified(april15)
        history = app.mymusclemap.domain.schedule.ProContinuityHistory(
            subscriptionIntervals = listOf(
                app.mymusclemap.domain.schedule.VerifiedCoverageInterval(
                    Instant.parse("2026-02-15T00:00:00Z"),
                    april15
                )
            ),
            subscriptionHistoryKnown = true
        )
        reconciler.reconcile()

        val activation = database.schedulingDao().getActivations().single { it.id == 5L }
        assertNull(activation.stoppedOn)
        assertEquals(1L, activation.openScheduleId)
        val ledger = database.schedulingDao().getEntitlementLedger()!!
        assertEquals(april15.toEpochMilli(), ledger.horizonUntilEpochMillis)
        assertEquals(false, ledger.openEnded)
    }

    @Test
    fun newerExpiryDoesNotRewriteTheLedgerOrStop() = runTest {
        insertPlans()
        database.schedulingDao().upsertEntitlementLedger(
            SchedulingEntitlementLedgerEntity(
                openEnded = false,
                horizonUntilEpochMillis = march15.toEpochMilli(),
                lastReconciledAtEpochMillis = march15.toEpochMilli()
            )
        )
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = april15))
        evidence = verified(april15)
        reconciler.reconcile()

        val activation = database.schedulingDao().getActivations().single { it.id == 5L }
        assertNull(activation.stoppedOn)
        val ledger = database.schedulingDao().getEntitlementLedger()!!
        assertEquals(march15.toEpochMilli(), ledger.horizonUntilEpochMillis)
    }

    @Test
    fun verifiedGapStopsWhileProIsCurrentAndDoesNotReactivate() = runTest {
        insertPlans()
        database.scheduledWorkoutDao().insert(manual(23, "2026-03-20"))
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = 21,
                scheduledDate = "2026-03-20",
                originalScheduledDate = "2026-03-09",
                templateId = 80,
                templateName = "Pull",
                createdAt = 21,
                activationId = 5,
                slotId = 11,
                periodIndex = 1,
                nominalDate = "2026-03-09"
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
        database.workoutSessionDao().insertSession(session(8, 20, "COMPLETED", "2026-03-02"))
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = april15))
        evidence = verified(april15)
        history = app.mymusclemap.domain.schedule.ProContinuityHistory(
            subscriptionIntervals = listOf(
                app.mymusclemap.domain.schedule.VerifiedCoverageInterval(
                    Instant.parse("2026-02-15T00:00:00Z"),
                    march15
                ),
                app.mymusclemap.domain.schedule.VerifiedCoverageInterval(
                    Instant.parse("2026-04-05T00:00:00Z"),
                    april15
                )
            ),
            subscriptionHistoryKnown = true
        )
        reconciler.reconcile()
        reconciler.reconcile()

        val activation = database.schedulingDao().getActivations().single { it.id == 5L }
        assertEquals("2026-03-15", activation.stoppedOn)
        assertEquals("ENTITLEMENT", activation.stopReason)
        assertNull(activation.openScheduleId)
        assertEquals("2026-06-01", activation.plannedEndsOn)
        val workouts = listOf(23L, 21L, 20L).associateWith { id ->
            database.workoutSessionDao().getScheduledWorkout(id)!!
        }
        assertEquals("2026-03-15", workouts.getValue(23).entitlementSuspendedOn)
        assertEquals("2026-03-15", workouts.getValue(21).entitlementSuspendedOn)
        assertNull(workouts.getValue(20).entitlementSuspendedOn)
        assertEquals("COMPLETED", database.workoutSessionDao().getById(8)!!.status)
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may1))
        evidence = verified(may1)
        history = app.mymusclemap.domain.schedule.ProContinuityHistory(
            subscriptionIntervals = listOf(
                app.mymusclemap.domain.schedule.VerifiedCoverageInterval(
                    Instant.parse("2026-02-15T00:00:00Z"),
                    march15
                ),
                app.mymusclemap.domain.schedule.VerifiedCoverageInterval(
                    Instant.parse("2026-04-05T00:00:00Z"),
                    may1
                )
            ),
            subscriptionHistoryKnown = true
        )
        reconciler.reconcile()
        val stillStopped = database.schedulingDao().getActivations().single { it.id == 5L }
        assertEquals("2026-03-15", stillStopped.stoppedOn)
        assertEquals("2026-03-15", database.workoutSessionDao().getScheduledWorkout(23)!!.entitlementSuspendedOn)
    }

    @Test
    fun restoredLedgerCannotFillAVerifiedGap() = runTest {
        insertPlans()
        database.schedulingDao().upsertEntitlementLedger(
            SchedulingEntitlementLedgerEntity(
                openEnded = true,
                horizonUntilEpochMillis = null,
                lastReconciledAtEpochMillis = march15.toEpochMilli()
            )
        )
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = april15))
        evidence = verified(april15)
        history = app.mymusclemap.domain.schedule.ProContinuityHistory(
            subscriptionIntervals = listOf(
                app.mymusclemap.domain.schedule.VerifiedCoverageInterval(
                    Instant.parse("2026-02-15T00:00:00Z"),
                    march15
                ),
                app.mymusclemap.domain.schedule.VerifiedCoverageInterval(
                    Instant.parse("2026-04-05T00:00:00Z"),
                    april15
                )
            ),
            subscriptionHistoryKnown = true
        )
        reconciler.reconcile()
        val activation = database.schedulingDao().getActivations().single { it.id == 5L }
        assertEquals("2026-03-15", activation.stoppedOn)
        assertEquals(false, database.schedulingDao().getEntitlementLedger()!!.openEnded)
    }

    @Test
    fun accountDatabasesStayIsolated() = runTest {
        insertPlans()
        val other = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            insertPlans(other)
            sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = march15))
            evidence = verified(march15)
            reconciler.reconcile()
            val untouched = other.schedulingDao().getActivations().single { it.id == 5L }
            assertNull(untouched.stoppedOn)
            assertEquals(1L, untouched.openScheduleId)
            assertNull(other.schedulingDao().getEntitlementLedger())
            assertEquals("2026-03-15", database.schedulingDao().getActivations().single { it.id == 5L }.stoppedOn)
        } finally {
            other.close()
        }
    }

    @Test
    fun manualStartAndFinishStillWorkWhenSchedulingIsReconciled() = runTest {
        val exercises = ExerciseRepository(
            database.exerciseDao(),
            clock,
            database.workoutTemplateDao(),
            database.workoutSessionDao()
        )
        val templates = WorkoutTemplateRepository(
            database.workoutTemplateDao(),
            database.exerciseDao(),
            clock,
            database.workoutSessionDao(),
            database.scheduledWorkoutDao(),
            FixedDateProvider(today)
        )
        val weights = WeightRepository(database.weightMeasurementDao(), clock)
        val sessions = WorkoutSessionRepository(
            database.workoutSessionDao(),
            database.workoutTemplateDao(),
            database.exerciseDao(),
            weights,
            clock,
            FixedDateProvider(today)
        )
        val scheduled = ScheduledWorkoutRepository(
            database.scheduledWorkoutDao(),
            database.workoutTemplateDao(),
            database.workoutSessionDao(),
            clock
        )
        val created = exercises.save(
            ExerciseDraft(
                name = "Húzódzkodás",
                category = ExerciseCategory.STRENGTH,
                movementPattern = MovementPattern.VERTICAL_PULL,
                measurementType = MeasurementType.REPETITIONS,
                resistanceBasis = ResistanceBasis.BODYWEIGHT,
                weightInterpretation = WeightInterpretation.NOT_APPLICABLE,
                primaryMuscle = MuscleGroup.LATS
            )
        ) as ExerciseSaveResult.Created
        val templateId = (templates.save(
            TemplateDraft(
                name = "Push",
                exercises = listOf(
                    TemplateExerciseDraft(
                        localId = -1L,
                        exerciseId = created.id,
                        sets = listOf(
                            PlannedSetDraft(
                                localId = -1L,
                                minRepsText = "8",
                                loadKind = PlannedLoadKind.BODYWEIGHT_ONLY
                            )
                        )
                    )
                )
            )
        ) as TemplateSaveResult.Created).id
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = may1))
        evidence = verified(may1)
        reconciler.reconcile()
        val todayId = (scheduled.schedule(templateId, today) as ScheduleWorkoutResult.Scheduled).id
        val laterId = (scheduled.schedule(templateId, LocalDate.parse("2026-04-07")) as ScheduleWorkoutResult.Scheduled).id
        val started = sessions.start(templateId, todayId) as StartWorkoutResult.Started
        sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = march15))
        evidence = verified(march15)
        reconciler.reconcile()

        assertNull(database.scheduledWorkoutDao().getEntity(todayId)!!.entitlementSuspendedOn)
        assertEquals("IN_PROGRESS", database.workoutSessionDao().getById(started.sessionId)!!.status)
        assertEquals(todayId, database.workoutSessionDao().getById(started.sessionId)!!.scheduledWorkoutId)
        assertEquals(FinishWorkoutResult.Finished, sessions.finish(started.sessionId, skipRemaining = true))
        assertEquals("COMPLETED", database.workoutSessionDao().getById(started.sessionId)!!.status)
        assertNull(database.scheduledWorkoutDao().getEntity(todayId)!!.entitlementSuspendedOn)
        assertNull(database.scheduledWorkoutDao().getEntity(todayId)!!.cancelledAt)
        assertEquals("2026-03-15", database.scheduledWorkoutDao().getEntity(laterId)!!.entitlementSuspendedOn)
        assertEquals(ScheduledWorkoutStatus.COMPLETED, scheduled.getById(todayId)!!.status)
    }

    private suspend fun insertPlans(target: WeightDatabase = database) {
        target.workoutTemplateDao().insertTemplate(
            WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1)
        )
        val backup = target.appBackupDao()
        backup.insertWorkoutSchedules(
            listOf(
                WorkoutScheduleEntity(id = 1, name = "Strength", createdAt = 1, updatedAt = 1),
                WorkoutScheduleEntity(id = 2, name = "Conditioning", createdAt = 1, updatedAt = 1)
            )
        )
        backup.insertWorkoutScheduleSlots(
            listOf(
                WorkoutScheduleSlotEntity(id = 11, scheduleId = 1, createdAt = 1),
                WorkoutScheduleSlotEntity(id = 12, scheduleId = 1, createdAt = 1),
                WorkoutScheduleSlotEntity(id = 13, scheduleId = 2, createdAt = 1)
            )
        )
        backup.insertWorkoutScheduleRevisions(
            listOf(
                WorkoutScheduleRevisionEntity(id = 3, scheduleId = 1, effectiveFrom = "2026-01-05", cycleMode = "WEEKLY", cycleLengthDays = 7),
                WorkoutScheduleRevisionEntity(id = 4, scheduleId = 2, effectiveFrom = "2026-01-05", cycleMode = "WEEKLY", cycleLengthDays = 7)
            )
        )
        backup.insertWorkoutSchedulePlacements(
            listOf(
                WorkoutSchedulePlacementEntity(id = 4, revisionId = 3, slotId = 11, dayIndex = 0, position = 0, templateId = 80, templateName = "Pull"),
                WorkoutSchedulePlacementEntity(id = 5, revisionId = 3, slotId = 12, dayIndex = 2, position = 0, templateId = 80, templateName = "Pull"),
                WorkoutSchedulePlacementEntity(id = 6, revisionId = 4, slotId = 13, dayIndex = 0, position = 0, templateId = 80, templateName = "Pull")
            )
        )
        backup.insertWorkoutScheduleActivations(
            listOf(
                WorkoutScheduleActivationEntity(
                    id = 5,
                    scheduleId = 1,
                    startsOn = "2026-03-02",
                    plannedEndsOn = "2026-06-01",
                    stoppedOn = null,
                    stopReason = null,
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 9,
                    openScheduleId = 1
                ),
                WorkoutScheduleActivationEntity(
                    id = 6,
                    scheduleId = 2,
                    startsOn = "2026-03-02",
                    plannedEndsOn = null,
                    stoppedOn = null,
                    stopReason = null,
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 9,
                    openScheduleId = 2
                )
            )
        )
    }

    private fun manual(id: Long, date: String, cancelledAt: Long? = null): ScheduledWorkoutEntity {
        return ScheduledWorkoutEntity(
            id = id,
            scheduledDate = date,
            originalScheduledDate = date,
            templateId = 80,
            templateName = "Pull",
            createdAt = id,
            cancelledAt = cancelledAt
        )
    }

    private fun session(id: Long, scheduledWorkoutId: Long, status: String, date: String): WorkoutSessionEntity {
        return WorkoutSessionEntity(
            id = id,
            templateId = 80,
            templateName = "Pull",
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

    private fun verified(until: Instant): SubscriptionReconciliationEvidence {
        return SubscriptionReconciliationEvidence(
            hasSnapshot = true,
            paidUntil = until,
            entitled = true,
            refreshFinished = true,
            acceptedThisProcess = true
        )
    }

    private fun settledNone(): SubscriptionReconciliationEvidence {
        return SubscriptionReconciliationEvidence(
            hasSnapshot = false,
            paidUntil = null,
            entitled = false,
            refreshFinished = true,
            acceptedThisProcess = false
        )
    }

    private suspend fun snapshot(): String {
        val activations = database.schedulingDao().getActivations().joinToString { activation ->
            "${activation.id}:${activation.stoppedOn}:${activation.stopReason}:${activation.openScheduleId}:${activation.plannedEndsOn}"
        }
        val workoutParts = mutableListOf<String>()
        for (id in listOf(20L, 21L, 22L, 23L, 24L)) {
            val row = database.scheduledWorkoutDao().getEntity(id)
            workoutParts += "$id:${row?.entitlementSuspendedOn}:${row?.cancelledAt}"
        }
        val workouts = workoutParts.joinToString()
        val ledger = database.schedulingDao().getEntitlementLedger()
        return "$activations|$workouts|${ledger?.openEnded}:${ledger?.horizonUntilEpochMillis}:${ledger?.lastReconciledAtEpochMillis}"
    }
}
