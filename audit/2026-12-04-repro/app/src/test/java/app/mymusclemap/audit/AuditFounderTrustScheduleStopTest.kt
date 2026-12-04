package app.mymusclemap.audit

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
import app.mymusclemap.data.repository.SchedulingEntitlementReconciler
import app.mymusclemap.domain.AdjustableClock
import app.mymusclemap.domain.entitlement.BackendFounderEntitlement
import app.mymusclemap.domain.entitlement.EntitlementResolver
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.schedule.OpenEndedCoverage
import app.mymusclemap.domain.schedule.ProContinuityHistory
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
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
 * AUDIT REPRO (BUG-01). Founder Lifetime Pro exists only as a backend cache trusted for 24 h.
 * When the cache trust lapses offline, the scheduling reconciler records a permanent
 * ENTITLEMENT stop and suspends future occurrences. Nothing reopens them once the cache
 * is trusted again. Mirrors AppContainer.currentContinuityHistory() for a Founder with
 * no Play subscription, no trial and no Welcome Back grant.
 */
@RunWith(RobolectricTestRunner::class)
class AuditFounderTrustScheduleStopTest {
    private val zone = ZoneOffset.UTC
    private val grantedAt = Instant.parse("2026-01-01T00:00:00Z")
    private val day1 = Instant.parse("2026-04-05T12:00:00Z")
    private val clock = AdjustableClock(day1, zone)
    private lateinit var database: WeightDatabase
    private var founderCache = BackendFounderEntitlement()

    private val noPlaySubscription = SubscriptionReconciliationEvidence(
        hasSnapshot = false,
        paidUntil = null,
        entitled = false,
        refreshFinished = true,
        acceptedThisProcess = false
    )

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

    private fun refreshedFounderCache(at: Instant) = BackendFounderEntitlement(
        founderLifetime = true,
        founderRecognized = true,
        founderGrantedAt = grantedAt,
        userId = "founder-user",
        validUntil = at.plus(Duration.ofHours(24))
    )

    private fun continuity(): ProContinuityHistory {
        val founder = founderCache.trusted(clock.instant())
        val openEnded = if (founder.founderLifetime && founder.founderGrantedAt != null) {
            listOf(OpenEndedCoverage(founder.founderGrantedAt!!))
        } else {
            emptyList()
        }
        return ProContinuityHistory(openEnded = openEnded)
    }

    private fun reconciler() = SchedulingEntitlementReconciler(
        database = database,
        clock = clock,
        sources = { EntitlementSources(backendFounder = founderCache) },
        subscriptionEvidence = { noPlaySubscription },
        continuity = { continuity() }
    )

    @Test
    fun founderLifetimeCacheTrustLapseOfflinePermanentlyStopsSchedules() = runTest {
        seedActiveSchedule()
        founderCache = refreshedFounderCache(day1)
        reconciler().reconcile()
        assertNull("online Founder: schedule stays open", activation().stoppedOn)

        // 2 days offline. The backend still says Founder Lifetime; only the local trust window lapsed.
        clock.setInstant(day1.plus(Duration.ofDays(2)))
        assertFalse(EntitlementResolver.resolve(EntitlementSources(backendFounder = founderCache), clock.instant()).grantsPro)
        reconciler().reconcile()
        val stopped = activation()
        assertEquals("2026-04-07", stopped.stoppedOn)
        assertEquals("ENTITLEMENT", stopped.stopReason)
        assertEquals("2026-04-07", database.scheduledWorkoutDao().getEntity(30)!!.entitlementSuspendedOn)

        // Network returns, the backend re-confirms Founder Lifetime.
        clock.setInstant(day1.plus(Duration.ofDays(2)).plusSeconds(60))
        founderCache = refreshedFounderCache(clock.instant())
        assertTrue(EntitlementResolver.resolve(EntitlementSources(backendFounder = founderCache), clock.instant()).grantsPro)
        reconciler().reconcile()
        assertEquals("still stopped after Pro is re-confirmed", "2026-04-07", activation().stoppedOn)
        assertNull("open period slot is released", activation().openScheduleId)
        assertEquals(
            "manual occurrence remains suspended",
            "2026-04-07",
            database.scheduledWorkoutDao().getEntity(30)!!.entitlementSuspendedOn
        )
    }

    private suspend fun activation() = database.schedulingDao().getActivations().single { it.id == 5L }

    private suspend fun seedActiveSchedule() {
        database.workoutTemplateDao().insertTemplate(
            WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1)
        )
        val backup = database.appBackupDao()
        backup.insertWorkoutSchedules(listOf(WorkoutScheduleEntity(id = 1, name = "Strength", createdAt = 1, updatedAt = 1)))
        backup.insertWorkoutScheduleSlots(listOf(WorkoutScheduleSlotEntity(id = 11, scheduleId = 1, createdAt = 1)))
        backup.insertWorkoutScheduleRevisions(
            listOf(WorkoutScheduleRevisionEntity(id = 3, scheduleId = 1, effectiveFrom = "2026-01-05", cycleMode = "WEEKLY", cycleLengthDays = 7))
        )
        backup.insertWorkoutSchedulePlacements(
            listOf(WorkoutSchedulePlacementEntity(id = 4, revisionId = 3, slotId = 11, dayIndex = 0, position = 0, templateId = 80, templateName = "Pull"))
        )
        backup.insertWorkoutScheduleActivations(
            listOf(
                WorkoutScheduleActivationEntity(
                    id = 5,
                    scheduleId = 1,
                    startsOn = "2026-03-02",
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
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = 30,
                scheduledDate = "2026-04-20",
                originalScheduledDate = "2026-04-20",
                templateId = 80,
                templateName = "Pull",
                createdAt = 30
            )
        )
    }
}
