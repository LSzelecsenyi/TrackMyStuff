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
import app.mymusclemap.domain.entitlement.EntitlementResolver
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.domain.schedule.ProContinuityHistory
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import app.mymusclemap.domain.schedule.VerifiedCoverageInterval
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

/**
 * AUDIT REPRO. An activation stopped for ENTITLEMENT keeps being judged from startsOn to now,
 * so an old verified gap is found again on every reconcile, and stopForVerifiedGaps suspends
 * every outstanding row dated after that old gap, including rows created while Pro is active.
 */
@RunWith(RobolectricTestRunner::class)
class AuditVerifiedGapResuspendsNewRowsTest {
    private val now = Instant.parse("2026-04-06T12:00:00Z")
    private val clock = AdjustableClock(now, ZoneOffset.UTC)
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
    fun manualWorkoutCreatedWhileProIsSuspendedBecauseOfAnOldGap() = runTest {
        // Pro Discovery trial 02-15..03-15, then a verified Play subscription from 04-05.
        val paidUntil = Instant.parse("2026-05-05T00:00:00Z")
        val sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = paidUntil))
        assertTrue(EntitlementResolver.resolve(sources, now).grantsPro)
        val history = ProContinuityHistory(
            subscriptionIntervals = listOf(VerifiedCoverageInterval(Instant.parse("2026-04-05T10:00:00Z"), paidUntil)),
            subscriptionHistoryKnown = true,
            otherIntervals = listOf(
                VerifiedCoverageInterval(Instant.parse("2026-02-15T00:00:00Z"), Instant.parse("2026-03-15T00:00:00Z"))
            )
        )

        database.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1))
        val backup = database.appBackupDao()
        backup.insertWorkoutSchedules(listOf(WorkoutScheduleEntity(id = 1, name = "Old", createdAt = 1, updatedAt = 1)))
        backup.insertWorkoutScheduleSlots(listOf(WorkoutScheduleSlotEntity(id = 11, scheduleId = 1, createdAt = 1)))
        backup.insertWorkoutScheduleRevisions(
            listOf(WorkoutScheduleRevisionEntity(id = 3, scheduleId = 1, effectiveFrom = "2026-02-23", cycleMode = "WEEKLY", cycleLengthDays = 7))
        )
        backup.insertWorkoutSchedulePlacements(
            listOf(WorkoutSchedulePlacementEntity(id = 4, revisionId = 3, slotId = 11, dayIndex = 0, position = 0, templateId = 80, templateName = "Pull"))
        )
        backup.insertWorkoutScheduleActivations(
            listOf(
                WorkoutScheduleActivationEntity(
                    id = 5,
                    scheduleId = 1,
                    startsOn = "2026-03-01",
                    plannedEndsOn = null,
                    stoppedOn = "2026-03-15",
                    stopReason = "ENTITLEMENT",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 9,
                    openScheduleId = null
                )
            )
        )
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = 31,
                scheduledDate = "2026-04-08",
                originalScheduledDate = "2026-04-08",
                templateId = 80,
                templateName = "Pull",
                createdAt = now.toEpochMilli()
            )
        )

        SchedulingEntitlementReconciler(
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
        ).reconcile()

        assertEquals(
            "row created while Pro is active is suspended back to the old gap",
            "2026-03-15",
            database.scheduledWorkoutDao().getEntity(31)!!.entitlementSuspendedOn
        )
    }
}
