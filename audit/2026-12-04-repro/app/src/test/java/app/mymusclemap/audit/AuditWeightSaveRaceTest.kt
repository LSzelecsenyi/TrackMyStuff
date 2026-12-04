package app.mymusclemap.audit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.repository.WeightRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * AUDIT REPRO. WeightRepository.save reads by date and then inserts; the date column
 * is UNIQUE and nothing serializes two saves. Editor ViewModels launch save without
 * an in-flight guard, so an exception here is uncaught in viewModelScope.
 */
@RunWith(RobolectricTestRunner::class)
class AuditWeightSaveRaceTest {
    private lateinit var database: WeightDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            WeightDatabase::class.java
        ).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun overlappingSavesForANewDateCanFailWithUniqueConstraint() = runBlocking {
        val date = LocalDate.of(2026, 4, 9)
        val clock = Clock.fixed(Instant.parse("2026-04-09T12:00:00Z"), ZoneOffset.UTC)
        var failures = 0
        repeat(40) { attempt ->
            val day = date.minusDays(attempt.toLong())
            val gate = CompletableDeferred<Unit>()
            val repository = WeightRepository(database.weightMeasurementDao(), clock, onWeightChanged = {})
            val results = (1..2).map { index ->
                async(Dispatchers.IO) {
                    gate.await()
                    runCatching { repository.save(day, 80.0 + index) }
                }
            }
            gate.complete(Unit)
            failures += results.awaitAll().count { result ->
                result.exceptionOrNull()?.let { error ->
                    generateSequence(error) { it.cause }.any { it.message.orEmpty().contains("UNIQUE", ignoreCase = true) }
                } == true
            }
        }
        println("AUDIT weight save UNIQUE failures in 40 attempts: $failures")
        assertTrue("expected at least one UNIQUE failure from overlapping saves", failures > 0)
    }
}
