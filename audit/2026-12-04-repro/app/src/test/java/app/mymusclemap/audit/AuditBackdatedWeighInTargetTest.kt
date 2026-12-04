package app.mymusclemap.audit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.repository.AchievementRepository
import app.mymusclemap.data.repository.TargetWeightGoalRepository
import app.mymusclemap.data.repository.WeightRepository
import app.mymusclemap.domain.FixedDateProvider
import app.mymusclemap.domain.achievements.AchievementId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicReference

/**
 * AUDIT REPRO. Journey membership uses createdAt while "current" uses the measurement date,
 * so a back-dated weigh-in entered after the goal becomes the current weight.
 */
@RunWith(RobolectricTestRunner::class)
class AuditBackdatedWeighInTargetTest {
    private val day = LocalDate.of(2026, 10, 6)
    private val instant = AtomicReference(Instant.parse("2026-10-06T12:00:00Z"))
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
        override fun instant(): Instant = instant.get()
    }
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
    fun backdatedWeighInUnlocksOnTargetWhileTheUserIsStillFarAway() = runTest {
        val achievements = AchievementRepository(database, clock, FixedDateProvider(day))
        val weights = WeightRepository(database.weightMeasurementDao(), clock) { achievements.reconcile() }
        val goals = TargetWeightGoalRepository(database.targetWeightGoalDao(), clock) { achievements.reconcile() }

        weights.save(day, 90.0)
        instant.set(Instant.parse("2026-10-06T12:01:00Z"))
        goals.setTarget(80.0, latestWeightKg = 90.0)

        instant.set(Instant.parse("2026-10-07T09:00:00Z"))
        weights.save(LocalDate.of(2026, 8, 1), 79.8)

        val unlocked = database.achievementDao().unlocks().map { it.achievementId }
        assertTrue(
            "On Target is unlocked although the latest weigh-in is 90.0 kg; unlocks=$unlocked",
            AchievementId.TARGET_WEIGHT_REACHED.name in unlocked
        )
    }
}
