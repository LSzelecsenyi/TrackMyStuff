package app.mymusclemap.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.domain.schedule.ScheduleQueryPurpose
import app.mymusclemap.domain.schedule.SchedulingAccess
import app.mymusclemap.domain.schedule.SchedulingAdherenceCalculator
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SchedulingAdherenceRepositoryTest {
    private val monday = LocalDate.of(2026, 4, 6)
    private val friday = LocalDate.of(2026, 4, 10)

    @Test
    fun adherenceReadsDoNotWriteScheduledRows() = runTest {
        val database = open()
        try {
            insertManual(database, 4, monday)
            val before = database.schedulingDao().getTouching(monday.toString(), friday.toString())
            val projected = SchedulingRepository(database.schedulingDao()).project(
                monday,
                friday,
                ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS,
                SchedulingAccess(canActivelySchedule = false)
            )
            SchedulingAdherenceCalculator.summarize(projected, monday, friday, friday)
            val after = database.schedulingDao().getTouching(monday.toString(), friday.toString())
            assertEquals(before.map { it.id }, after.map { it.id })
            assertEquals(monday.toString(), database.scheduledWorkoutDao().getEntity(4)!!.scheduledDate)
            assertEquals(1, projected.size)
        } finally {
            database.close()
        }
    }

    @Test
    fun accountsKeepSeparateSchedulingAdherence() = runTest {
        val first = open()
        val second = open()
        try {
            insertManual(first, 4, monday)
            val withHistory = summarize(first)
            val empty = summarize(second)
            assertEquals(1, withHistory.missedCount)
            assertEquals(0, withHistory.percent)
            assertEquals(0, empty.scheduledCount)
            assertNull(empty.percent)
        } finally {
            first.close()
            second.close()
        }
    }

    private suspend fun summarize(database: WeightDatabase) =
        SchedulingAdherenceCalculator.summarize(
            SchedulingRepository(database.schedulingDao()).project(
                monday,
                friday,
                ScheduleQueryPurpose.HISTORICAL_OBLIGATIONS,
                SchedulingAccess(canActivelySchedule = false)
            ),
            monday,
            friday,
            friday
        )

    private suspend fun insertManual(database: WeightDatabase, id: Long, date: LocalDate) {
        database.workoutTemplateDao().insertTemplate(
            WorkoutTemplateEntity(1, "Pull", "pull", null, false, 1, 1)
        )
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                id = id,
                scheduledDate = date.toString(),
                originalScheduledDate = date.toString(),
                templateId = 1,
                templateName = "Pull",
                createdAt = 1
            )
        )
    }

    private fun open(): WeightDatabase {
        return Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
    }
}
