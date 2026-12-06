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
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.domain.AdjustableClock
import app.mymusclemap.domain.entitlement.BackendFounderEntitlement
import app.mymusclemap.domain.entitlement.EntitlementResolver
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.FounderAuthorityLookup
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.domain.entitlement.founderAbsenceUnverified
import app.mymusclemap.domain.schedule.OpenEndedCoverage
import app.mymusclemap.domain.schedule.ProContinuityHistory
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import app.mymusclemap.domain.schedule.VerifiedCoverageInterval
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

/**
 * Database regressions converted from the entitlement-reconciliation reproductions.
 * Unknown Founder authority does not write a stop, and an already-applied Pro gap
 * does not suspend scheduling created after Pro returned.
 */
@RunWith(RobolectricTestRunner::class)
class SchedulingEntitlementAuthorityRegressionTest {
    private val zone = ZoneOffset.UTC
    private val grantedAt = Instant.parse("2026-01-01T00:00:00Z")
    private val day1 = Instant.parse("2026-04-05T12:00:00Z")
    private val clock = AdjustableClock(day1, zone)
    private lateinit var database: WeightDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeightDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun founderLifetimeCacheTrustLapseOfflineLeavesSchedulesOpen() = runTest {
        seedSchedule(activationId = 5, scheduleId = 1, startsOn = "2026-03-02", stoppedOn = null, stopReason = null)
        database.scheduledWorkoutDao().insert(manual(30, "2026-04-20"))
        var founderCache = refreshedFounderCache(day1)
        val noPlay = SubscriptionReconciliationEvidence(
            hasSnapshot = false,
            paidUntil = null,
            entitled = false,
            refreshFinished = true,
            acceptedThisProcess = false
        )
        fun continuity(): ProContinuityHistory {
            val founder = founderCache.trusted(clock.instant())
            val openEnded = if (founder.founderLifetime && founder.founderGrantedAt != null) {
                listOf(OpenEndedCoverage(founder.founderGrantedAt))
            } else {
                emptyList()
            }
            return ProContinuityHistory(openEnded = openEnded)
        }
        fun reconciler() = SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { EntitlementSources(backendFounder = founderCache) },
            subscriptionEvidence = { noPlay },
            continuity = { continuity() }
        )

        reconciler().reconcile()
        assertNull(activation(5).stoppedOn)

        clock.setInstant(day1.plus(Duration.ofDays(2)))
        assertFalse(
            EntitlementResolver.resolve(
                EntitlementSources(backendFounder = founderCache),
                clock.instant()
            ).grantsPro
        )
        reconciler().reconcile()
        assertNull(activation(5).stoppedOn)
        assertEquals(1L, activation(5).openScheduleId)
        assertNull(database.scheduledWorkoutDao().getEntity(30)!!.entitlementSuspendedOn)

        clock.setInstant(day1.plus(Duration.ofDays(2)).plusSeconds(60))
        founderCache = refreshedFounderCache(clock.instant())
        assertTrue(
            EntitlementResolver.resolve(
                EntitlementSources(backendFounder = founderCache),
                clock.instant()
            ).grantsPro
        )
        reconciler().reconcile()
        assertNull(activation(5).stoppedOn)
        assertEquals(1L, activation(5).openScheduleId)
        assertNull(database.scheduledWorkoutDao().getEntity(30)!!.entitlementSuspendedOn)
    }

    @Test
    fun historicalGapDoesNotSuspendAManualWorkoutCreatedWhileProIsActive() = runTest {
        val now = Instant.parse("2026-04-06T12:00:00Z")
        clock.setInstant(now)
        val paidUntil = Instant.parse("2026-05-05T00:00:00Z")
        seedSchedule(
            activationId = 5,
            scheduleId = 1,
            startsOn = "2026-03-01",
            stoppedOn = "2026-03-15",
            stopReason = "ENTITLEMENT",
            openScheduleId = null
        )
        database.scheduledWorkoutDao().insert(manual(31, "2026-04-08", createdAt = now.toEpochMilli()))
        database.scheduledWorkoutDao().insert(
            manual(32, "2026-03-18", createdAt = 32).copy(entitlementSuspendedOn = "2026-03-15")
        )
        val sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = paidUntil))
        assertTrue(EntitlementResolver.resolve(sources, now).grantsPro)
        val history = ProContinuityHistory(
            subscriptionIntervals = listOf(VerifiedCoverageInterval(Instant.parse("2026-04-05T10:00:00Z"), paidUntil)),
            subscriptionHistoryKnown = true,
            otherIntervals = listOf(
                VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), Instant.parse("2026-03-15T00:00:00Z"))
            )
        )
        val reconciler = SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { sources },
            subscriptionEvidence = {
                SubscriptionReconciliationEvidence(
                    hasSnapshot = true,
                    paidUntil = paidUntil,
                    entitled = true,
                    refreshFinished = true,
                    acceptedThisProcess = true
                )
            },
            continuity = { history }
        )

        reconciler.reconcile()
        reconciler.reconcile()

        assertEquals("2026-03-15", activation(5).stoppedOn)
        assertEquals("ENTITLEMENT", activation(5).stopReason)
        assertNull(database.scheduledWorkoutDao().getEntity(31)!!.entitlementSuspendedOn)
        assertEquals("2026-03-15", database.scheduledWorkoutDao().getEntity(32)!!.entitlementSuspendedOn)
    }

    @Test
    fun failedLookupWithAnEmptyCacheDoesNotStopAndAStoredNegativeStillDoes() = runTest {
        seedSchedule(activationId = 5, scheduleId = 1, startsOn = "2026-03-02", stoppedOn = null, stopReason = null)
        database.scheduledWorkoutDao().insert(manual(30, "2026-04-20"))
        val empty = BackendFounderEntitlement()
        val noPlay = SubscriptionReconciliationEvidence(
            hasSnapshot = false,
            paidUntil = null,
            entitled = false,
            refreshFinished = true,
            acceptedThisProcess = false
        )
        SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { EntitlementSources() },
            subscriptionEvidence = { noPlay },
            founderAuthorityPending = {
                founderAbsenceUnverified(FounderAuthorityLookup.Failed, empty, clock.instant())
            }
        ).reconcile()
        assertNull(activation(5).stoppedOn)
        assertNull(database.scheduledWorkoutDao().getEntity(30)!!.entitlementSuspendedOn)
        assertFalse(
            EntitlementResolver.resolve(EntitlementSources(), clock.instant()).grantsPro
        )

        val negative = BackendFounderEntitlement(
            founderLifetime = false,
            validUntil = day1.plusSeconds(3_600),
            userId = "free-user"
        )
        assertFalse(founderAbsenceUnverified(FounderAuthorityLookup.Failed, negative, day1))
        SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { EntitlementSources(backendFounder = negative) },
            subscriptionEvidence = { noPlay }
        ).reconcile()

        assertEquals("2026-04-05", activation(5).stoppedOn)
        assertEquals("ENTITLEMENT", activation(5).stopReason)
        assertEquals("2026-04-05", database.scheduledWorkoutDao().getEntity(30)!!.entitlementSuspendedOn)
    }

    @Test
    fun unresolvedFounderAuthorityWithNoPlaySnapshotDoesNotStop() = runTest {
        seedSchedule(activationId = 5, scheduleId = 1, startsOn = "2026-03-02", stoppedOn = null, stopReason = null)
        database.scheduledWorkoutDao().insert(manual(30, "2026-04-20"))
        SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { EntitlementSources() },
            subscriptionEvidence = {
                SubscriptionReconciliationEvidence(
                    hasSnapshot = false,
                    paidUntil = null,
                    entitled = false,
                    refreshFinished = true,
                    acceptedThisProcess = false
                )
            },
            founderAuthorityPending = { true }
        ).reconcile()

        assertNull(activation(5).stoppedOn)
        assertEquals(1L, activation(5).openScheduleId)
        assertNull(database.scheduledWorkoutDao().getEntity(30)!!.entitlementSuspendedOn)
    }

    @Test
    fun sameDayActivationAfterCoverageReturnsStaysOpen() = runTest {
        val createdAt = Instant.parse("2026-04-06T14:30:00Z")
        val now = Instant.parse("2026-04-06T15:00:00Z")
        clock.setInstant(now)
        val paidUntil = Instant.parse("2026-05-06T00:00:00Z")
        seedSchedule(
            activationId = 7,
            scheduleId = 1,
            startsOn = "2026-04-06",
            stoppedOn = null,
            stopReason = null,
            createdAt = createdAt.toEpochMilli()
        )
        val history = ProContinuityHistory(
            subscriptionIntervals = listOf(
                VerifiedCoverageInterval(Instant.parse("2026-04-06T14:00:00Z"), paidUntil)
            ),
            subscriptionHistoryKnown = true,
            otherIntervals = listOf(
                VerifiedCoverageInterval(
                    Instant.parse("2026-04-01T00:00:00Z"),
                    Instant.parse("2026-04-06T09:00:00Z")
                )
            )
        )
        SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = paidUntil)) },
            subscriptionEvidence = {
                SubscriptionReconciliationEvidence(
                    hasSnapshot = true,
                    paidUntil = paidUntil,
                    entitled = true,
                    refreshFinished = true,
                    acceptedThisProcess = true
                )
            },
            continuity = { history }
        ).reconcile()

        assertNull(activation(7).stoppedOn)
        assertEquals(1L, activation(7).openScheduleId)
    }

    @Test
    fun newScheduleAndMovedRowAreNotSuspendedByAnOlderOpenGap() = runTest {
        val now = Instant.parse("2026-04-06T12:00:00Z")
        clock.setInstant(now)
        val paidUntil = Instant.parse("2026-05-05T00:00:00Z")
        seedSchedule(
            activationId = 5,
            scheduleId = 1,
            startsOn = "2026-03-01",
            stoppedOn = null,
            stopReason = null
        )
        seedSchedule(
            activationId = 6,
            scheduleId = 2,
            startsOn = "2026-04-06",
            stoppedOn = null,
            stopReason = null,
            name = "New",
            createdAt = Instant.parse("2026-04-06T09:00:00Z").toEpochMilli()
        )
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = 21,
                scheduledDate = "2026-03-20",
                originalScheduledDate = "2026-03-20",
                templateId = 80,
                templateName = "Pull",
                createdAt = 21,
                activationId = 5,
                slotId = 11,
                nominalDate = "2026-03-20"
            )
        )
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = 22,
                scheduledDate = "2026-03-20",
                originalScheduledDate = "2026-04-08",
                templateId = 80,
                templateName = "Pull",
                createdAt = now.toEpochMilli(),
                activationId = 6,
                slotId = 21,
                nominalDate = "2026-04-08"
            )
        )
        database.scheduledWorkoutDao().insert(manual(31, "2026-04-08", createdAt = now.toEpochMilli()))
        val history = ProContinuityHistory(
            subscriptionIntervals = listOf(VerifiedCoverageInterval(Instant.parse("2026-04-05T00:00:00Z"), paidUntil)),
            subscriptionHistoryKnown = true,
            otherIntervals = listOf(
                VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), Instant.parse("2026-03-15T00:00:00Z"))
            )
        )
        val reconciler = SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = paidUntil)) },
            subscriptionEvidence = {
                SubscriptionReconciliationEvidence(
                    hasSnapshot = true,
                    paidUntil = paidUntil,
                    entitled = true,
                    refreshFinished = true,
                    acceptedThisProcess = true
                )
            },
            continuity = { history }
        )
        reconciler.reconcile()
        reconciler.reconcile()

        assertEquals("2026-03-15", activation(5).stoppedOn)
        assertEquals("ENTITLEMENT", activation(5).stopReason)
        assertNull(activation(6).stoppedOn)
        assertEquals(2L, activation(6).openScheduleId)
        assertEquals("2026-03-15", database.scheduledWorkoutDao().getEntity(21)!!.entitlementSuspendedOn)
        assertNull(database.scheduledWorkoutDao().getEntity(22)!!.entitlementSuspendedOn)
        assertNull(database.scheduledWorkoutDao().getEntity(31)!!.entitlementSuspendedOn)
    }

    private fun refreshedFounderCache(at: Instant) = BackendFounderEntitlement(
        founderLifetime = true,
        founderRecognized = true,
        founderGrantedAt = grantedAt,
        userId = "founder-user",
        validUntil = at.plus(Duration.ofHours(24))
    )

    private suspend fun activation(id: Long) = database.schedulingDao().getActivations().single { it.id == id }

    private fun manual(id: Long, date: String, createdAt: Long = id): ScheduledWorkoutEntity {
        return ScheduledWorkoutEntity(
            id = id,
            scheduledDate = date,
            originalScheduledDate = date,
            templateId = 80,
            templateName = "Pull",
            createdAt = createdAt
        )
    }

    private suspend fun seedSchedule(
        activationId: Long,
        scheduleId: Long,
        startsOn: String,
        stoppedOn: String?,
        stopReason: String?,
        openScheduleId: Long? = scheduleId,
        name: String = "Strength",
        createdAt: Long = 9
    ) {
        if (database.workoutTemplateDao().getById(80) == null) {
            database.workoutTemplateDao().insertTemplate(
                WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1)
            )
        }
        val backup = database.appBackupDao()
        val slotId = scheduleId * 10 + 1
        val revisionId = scheduleId * 10 + 3
        backup.insertWorkoutSchedules(
            listOf(WorkoutScheduleEntity(id = scheduleId, name = name, createdAt = 1, updatedAt = 1))
        )
        backup.insertWorkoutScheduleSlots(
            listOf(WorkoutScheduleSlotEntity(id = slotId, scheduleId = scheduleId, createdAt = 1))
        )
        backup.insertWorkoutScheduleRevisions(
            listOf(
                WorkoutScheduleRevisionEntity(
                    id = revisionId,
                    scheduleId = scheduleId,
                    effectiveFrom = "2026-01-05",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7
                )
            )
        )
        backup.insertWorkoutSchedulePlacements(
            listOf(
                WorkoutSchedulePlacementEntity(
                    id = scheduleId * 10 + 4,
                    revisionId = revisionId,
                    slotId = slotId,
                    dayIndex = 0,
                    position = 0,
                    templateId = 80,
                    templateName = "Pull"
                )
            )
        )
        backup.insertWorkoutScheduleActivations(
            listOf(
                WorkoutScheduleActivationEntity(
                    id = activationId,
                    scheduleId = scheduleId,
                    startsOn = startsOn,
                    plannedEndsOn = null,
                    stoppedOn = stoppedOn,
                    stopReason = stopReason,
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = createdAt,
                    openScheduleId = if (stoppedOn == null) openScheduleId else null
                )
            )
        )
    }
}
