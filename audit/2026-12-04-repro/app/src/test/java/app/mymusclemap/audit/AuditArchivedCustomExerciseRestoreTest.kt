package app.mymusclemap.audit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.repository.ExerciseRepository
import app.mymusclemap.data.repository.FreeAccessRepository
import app.mymusclemap.domain.exercise.ExerciseCategory
import app.mymusclemap.domain.exercise.ExerciseDraft
import app.mymusclemap.domain.exercise.ExerciseSaveResult
import app.mymusclemap.domain.exercise.MeasurementType
import app.mymusclemap.domain.exercise.MovementPattern
import app.mymusclemap.domain.exercise.MuscleGroup
import app.mymusclemap.domain.exercise.ResistanceBasis
import app.mymusclemap.domain.exercise.WeightInterpretation
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * AUDIT REPRO. Mirrors AppContainer's exerciseMayUpdate wiring. FreeAccessRepository
 * only lists non-archived custom exercises, so an archived one is never "accessible",
 * and ExerciseRepository.restore refuses it even with Pro.
 */
@RunWith(RobolectricTestRunner::class)
class AuditArchivedCustomExerciseRestoreTest {
    private lateinit var database: WeightDatabase
    private val clock = Clock.fixed(Instant.parse("2026-04-09T12:00:00Z"), ZoneOffset.UTC)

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
    fun proUserCannotRestoreAnArchivedCustomExercise() = runTest {
        val freeAccess = FreeAccessRepository(
            dao = database.freeAccessDao(),
            templateDao = database.workoutTemplateDao(),
            exerciseDao = database.exerciseDao(),
            grantsPro = { true },
            entitlementReady = { true },
            sessionDao = database.workoutSessionDao()
        )
        val exercises = ExerciseRepository(
            dao = database.exerciseDao(),
            clock = clock,
            templateDao = database.workoutTemplateDao(),
            sessionDao = database.workoutSessionDao(),
            mayUpdate = { id ->
                val exercise = database.exerciseDao().getById(id)
                if (exercise == null || !exercise.custom) {
                    true
                } else {
                    freeAccess.refresh()
                    freeAccess.current().customExerciseAccessible(id)
                }
            }
        )
        val id = (exercises.save(
            ExerciseDraft(
                name = "Cable Y Raise",
                category = ExerciseCategory.STRENGTH,
                movementPattern = MovementPattern.VERTICAL_PULL,
                measurementType = MeasurementType.REPETITIONS,
                resistanceBasis = ResistanceBasis.BODYWEIGHT,
                weightInterpretation = WeightInterpretation.NOT_APPLICABLE,
                primaryMuscle = MuscleGroup.LATS,
                secondaryMuscles = emptyList()
            )
        ) as ExerciseSaveResult.Created).id
        assertTrue(database.exerciseDao().getById(id)!!.custom)

        assertTrue("archive works", exercises.archive(id))
        assertTrue(database.exerciseDao().getById(id)!!.archived)

        assertFalse("restore is refused although the user has Pro", exercises.restore(id))
        assertTrue("exercise stays archived", database.exerciseDao().getById(id)!!.archived)
    }
}
