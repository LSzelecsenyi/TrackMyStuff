package app.mymusclemap.data.repository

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
import app.mymusclemap.domain.AdjustableClock
import app.mymusclemap.domain.account.AppAuthState
import app.mymusclemap.domain.account.accountDatabaseName
import app.mymusclemap.domain.account.opensSignedInDatabase
import app.mymusclemap.domain.account.resolveAppAuth
import app.mymusclemap.domain.entitlement.BackendFounderEntitlement
import app.mymusclemap.domain.entitlement.EntitlementResolver
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.FounderAuthorityLookup
import app.mymusclemap.domain.entitlement.FounderLookupEvent
import app.mymusclemap.domain.entitlement.founderAbsenceUnverified
import app.mymusclemap.domain.entitlement.nextFounderLookup
import app.mymusclemap.domain.schedule.OpenEndedCoverage
import app.mymusclemap.domain.schedule.ProContinuityHistory
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

/**
 * HTTP 401 clears the session and the Founder cache, then the process can die.
 * Startup leaves that account database closed until a new session exists, so the
 * lost in-memory lookup is not applied as a Free downgrade.
 */
@RunWith(RobolectricTestRunner::class)
class ProcessRestartAuthorityGateTest {
    private val zone = ZoneOffset.UTC
    private val now = Instant.parse("2026-04-05T12:00:00Z")
    private val grantedAt = Instant.parse("2026-01-01T00:00:00Z")
    private val userA = "11111111-1111-1111-1111-111111111111"
    private val userB = "22222222-2222-2222-2222-222222222222"
    private val opened = mutableListOf<WeightDatabase>()

    @After
    fun tearDown() {
        opened.forEach { it.close() }
        opened.clear()
    }

    @Test
    fun authenticationFailureThenRestartWithNoSessionLeavesTheAccountDatabaseUntouched() = runTest {
        val account = openDatabase()
        seedSchedule(account)
        val restarted = resolveAppAuth(userA, sessionUserId = null, sessionExpiresAt = null, now = now, online = true)
        assertEquals(AppAuthState.AUTHENTICATION_REQUIRED, restarted.state)
        assertFalse(restarted.opensSignedInDatabase())

        val recreatedLookup = nextFounderLookup(FounderAuthorityLookup.Unread, FounderLookupEvent.NoSession)
        assertEquals(FounderAuthorityLookup.NoAccount, recreatedLookup)
        assertFalse(founderAbsenceUnverified(recreatedLookup, BackendFounderEntitlement(), now))

        reconcileIfOpened(
            database = account,
            decision = restarted,
            lookup = recreatedLookup,
            cache = BackendFounderEntitlement()
        )
        assertNull(activation(account).stoppedOn)

        val hazard = openDatabase()
        seedSchedule(hazard)
        reconcileIfOpened(
            database = hazard,
            decision = resolveAppAuth(userA, userA, now.plusSeconds(60), now, online = true),
            lookup = recreatedLookup,
            cache = BackendFounderEntitlement()
        )
        assertEquals("2026-04-05", activation(hazard).stoppedOn)
        assertEquals("ENTITLEMENT", activation(hazard).stopReason)
    }

    @Test
    fun authenticationFailureThenFounderSignInKeepsTheSchedule() = runTest {
        val account = openDatabase()
        seedSchedule(account)
        val signedIn = resolveAppAuth(userA, userA, now.plusSeconds(3_600), now, online = true)
        assertTrue(signedIn.opensSignedInDatabase())
        val lookup = nextFounderLookup(FounderAuthorityLookup.Unread, FounderLookupEvent.Loaded)
        val cache = founderLifetime()
        assertEquals(FounderAuthorityLookup.Verified, lookup)
        assertFalse(founderAbsenceUnverified(lookup, cache, now))
        assertTrue(EntitlementResolver.resolve(EntitlementSources(backendFounder = cache), now).grantsPro)

        reconcileIfOpened(
            database = account,
            decision = signedIn,
            lookup = lookup,
            cache = cache,
            continuity = ProContinuityHistory(openEnded = listOf(OpenEndedCoverage(grantedAt)))
        )
        assertNull(activation(account).stoppedOn)
        assertEquals(1L, activation(account).openScheduleId)
    }

    @Test
    fun authenticationFailureThenAuthoritativeNegativeStillStops() = runTest {
        val account = openDatabase()
        seedSchedule(account)
        val signedIn = resolveAppAuth(userA, userA, now.plusSeconds(3_600), now, online = true)
        val lookup = nextFounderLookup(FounderAuthorityLookup.Unread, FounderLookupEvent.Loaded)
        val cache = verifiedNegative(userA)
        assertTrue(cache.recordsVerifiedFounderAbsence())
        assertFalse(founderAbsenceUnverified(lookup, cache, now))
        assertFalse(EntitlementResolver.resolve(EntitlementSources(backendFounder = cache), now).grantsPro)

        reconcileIfOpened(account, signedIn, lookup, cache)
        assertEquals("2026-04-05", activation(account).stoppedOn)
        assertEquals("ENTITLEMENT", activation(account).stopReason)
    }

    @Test
    fun verifiedFreeAccountWithoutFounderHistoryStillStops() = runTest {
        val account = openDatabase()
        seedSchedule(account)
        val signedIn = resolveAppAuth(userA, userA, now.plusSeconds(3_600), now, online = true)
        val lookup = nextFounderLookup(FounderAuthorityLookup.Unread, FounderLookupEvent.Loaded)
        val cache = verifiedNegative(userA)
        assertFalse(founderAbsenceUnverified(FounderAuthorityLookup.Unread, BackendFounderEntitlement(), now))
        assertFalse(founderAbsenceUnverified(lookup, cache, now))

        reconcileIfOpened(account, signedIn, lookup, cache)
        assertEquals("2026-04-05", activation(account).stoppedOn)
        assertEquals("ENTITLEMENT", activation(account).stopReason)
    }

    @Test
    fun explicitLogoutDoesNotOpenTheDatabaseOrLeaveUnresolvedAuthority() = runTest {
        val account = openDatabase()
        seedSchedule(account)
        val loggedOut = resolveAppAuth(null, null, null, now, online = true)
        assertEquals(AppAuthState.SIGNED_OUT, loggedOut.state)
        val afterLogout = nextFounderLookup(FounderAuthorityLookup.Verified, FounderLookupEvent.NoSession)
        assertEquals(FounderAuthorityLookup.NoAccount, afterLogout)
        assertFalse(founderAbsenceUnverified(afterLogout, BackendFounderEntitlement(), now))

        reconcileIfOpened(account, loggedOut, afterLogout, BackendFounderEntitlement())
        assertNull(activation(account).stoppedOn)

        val signedInAgain = resolveAppAuth(userA, userA, now.plusSeconds(3_600), now, online = true)
        val confirmedFree = nextFounderLookup(FounderAuthorityLookup.Unread, FounderLookupEvent.Loaded)
        reconcileIfOpened(account, signedInAgain, confirmedFree, verifiedNegative(userA))
        assertEquals("2026-04-05", activation(account).stoppedOn)
        assertEquals("ENTITLEMENT", activation(account).stopReason)
    }

    @Test
    fun accountSwitchDoesNotApplyAnotherAccountsAuthority() = runTest {
        val accountA = openDatabase()
        val accountB = openDatabase()
        seedSchedule(accountA)
        seedSchedule(accountB)
        assertNotEquals(accountDatabaseName(userA), accountDatabaseName(userB))

        val closedA = resolveAppAuth(userA, null, null, now, online = true)
        val failedOnA = nextFounderLookup(FounderAuthorityLookup.Verified, FounderLookupEvent.Unauthenticated)
        assertEquals(FounderAuthorityLookup.Failed, failedOnA)
        assertTrue(founderAbsenceUnverified(failedOnA, BackendFounderEntitlement(), now))
        reconcileIfOpened(accountA, closedA, failedOnA, BackendFounderEntitlement())
        assertNull(activation(accountA).stoppedOn)

        val openedB = resolveAppAuth(userB, userB, now.plusSeconds(3_600), now, online = true)
        val freshProcess = nextFounderLookup(FounderAuthorityLookup.Unread, FounderLookupEvent.Loaded)
        assertEquals(FounderAuthorityLookup.Verified, freshProcess)
        assertFalse(founderAbsenceUnverified(freshProcess, verifiedNegative(userB), now))
        reconcileIfOpened(accountB, openedB, freshProcess, verifiedNegative(userB))

        assertNull(activation(accountA).stoppedOn)
        assertEquals("2026-04-05", activation(accountB).stoppedOn)
        assertEquals("ENTITLEMENT", activation(accountB).stopReason)
        assertFalse(
            EntitlementResolver.resolve(
                EntitlementSources(backendFounder = BackendFounderEntitlement(userId = userA)),
                now
            ).grantsPro
        )
    }

    @Test
    fun unknownFounderAuthorityDoesNotGrantPro() {
        val empty = BackendFounderEntitlement()
        assertTrue(founderAbsenceUnverified(FounderAuthorityLookup.Failed, empty, now))
        assertFalse(EntitlementResolver.resolve(EntitlementSources(backendFounder = empty), now).grantsPro)
        assertFalse(
            EntitlementResolver.resolve(
                EntitlementSources(backendFounder = verifiedNegative(userA)),
                now
            ).grantsPro
        )
    }

    private suspend fun reconcileIfOpened(
        database: WeightDatabase,
        decision: app.mymusclemap.domain.account.AppAuthDecision,
        lookup: FounderAuthorityLookup,
        cache: BackendFounderEntitlement,
        continuity: ProContinuityHistory = ProContinuityHistory.Unknown
    ) {
        if (!decision.opensSignedInDatabase()) {
            return
        }
        val clock = AdjustableClock(now, zone)
        SchedulingEntitlementReconciler(
            database = database,
            clock = clock,
            sources = { EntitlementSources(backendFounder = cache) },
            subscriptionEvidence = {
                SubscriptionReconciliationEvidence(
                    hasSnapshot = false,
                    paidUntil = null,
                    entitled = false,
                    refreshFinished = true,
                    acceptedThisProcess = false
                )
            },
            continuity = { continuity },
            founderAuthorityPending = { founderAbsenceUnverified(lookup, cache, clock.instant()) }
        ).reconcile()
    }

    private fun founderLifetime() = BackendFounderEntitlement(
        founderLifetime = true,
        founderRecognized = true,
        founderGrantedAt = grantedAt,
        userId = userA,
        validUntil = now.plus(Duration.ofHours(24))
    )

    private fun verifiedNegative(userId: String) = BackendFounderEntitlement(
        founderLifetime = false,
        validUntil = now.plus(Duration.ofHours(24)),
        userId = userId
    )

    private fun openDatabase(): WeightDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, WeightDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        opened += database
        return database
    }

    private suspend fun activation(database: WeightDatabase) =
        database.schedulingDao().getActivations().single { it.id == 5L }

    private suspend fun seedSchedule(database: WeightDatabase) {
        database.workoutTemplateDao().insertTemplate(
            WorkoutTemplateEntity(80, "Pull", "pull", null, false, 1, 1)
        )
        val backup = database.appBackupDao()
        backup.insertWorkoutSchedules(
            listOf(WorkoutScheduleEntity(id = 1, name = "Strength", createdAt = 1, updatedAt = 1))
        )
        backup.insertWorkoutScheduleSlots(
            listOf(WorkoutScheduleSlotEntity(id = 11, scheduleId = 1, createdAt = 1))
        )
        backup.insertWorkoutScheduleRevisions(
            listOf(
                WorkoutScheduleRevisionEntity(
                    id = 13,
                    scheduleId = 1,
                    effectiveFrom = "2026-01-05",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7
                )
            )
        )
        backup.insertWorkoutSchedulePlacements(
            listOf(
                WorkoutSchedulePlacementEntity(
                    id = 14,
                    revisionId = 13,
                    slotId = 11,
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
    }
}
