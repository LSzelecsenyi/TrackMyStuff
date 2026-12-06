package app.mymusclemap.audit.phase2

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.repository.ExerciseRepository
import app.mymusclemap.data.repository.WeightRepository
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.data.repository.WorkoutTemplateRepository
import app.mymusclemap.domain.FixedDateProvider
import app.mymusclemap.domain.exercise.ExerciseCategory
import app.mymusclemap.domain.exercise.ExerciseDraft
import app.mymusclemap.domain.exercise.ExerciseSaveResult
import app.mymusclemap.domain.exercise.MeasurementType
import app.mymusclemap.domain.exercise.MovementPattern
import app.mymusclemap.domain.exercise.MuscleGroup
import app.mymusclemap.domain.exercise.ResistanceBasis
import app.mymusclemap.domain.exercise.WeightInterpretation
import app.mymusclemap.domain.workout.PlannedLoadKind
import app.mymusclemap.domain.workout.PlannedSetDraft
import app.mymusclemap.domain.workout.SessionMutationResult
import app.mymusclemap.domain.workout.StartWorkoutResult
import app.mymusclemap.domain.workout.TemplateDraft
import app.mymusclemap.domain.workout.TemplateExerciseDraft
import app.mymusclemap.domain.workout.TemplateSaveResult
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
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
 * PHASE-2 REPRO (U-01). addExtraSet uses position = existing.size.
 * After a gap in positions, the next add collides with the unique index.
 */
@RunWith(RobolectricTestRunner::class)
class Phase2AddExtraSetPositionCollisionTest {
    private lateinit var database: WeightDatabase
    private lateinit var sessions: WorkoutSessionRepository
    private val clock = Clock.fixed(Instant.ofEpochMilli(1_000L), ZoneOffset.UTC)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            WeightDatabase::class.java
        ).allowMainThreadQueries().build()
        sessions = WorkoutSessionRepository(
            database.workoutSessionDao(),
            database.workoutTemplateDao(),
            database.exerciseDao(),
            WeightRepository(database.weightMeasurementDao(), clock),
            clock,
            FixedDateProvider(LocalDate.parse("2026-09-16"))
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun addExtraSetCollidesWhenPositionsHaveAGap() = runTest {
        val exerciseId = (
            ExerciseRepository(
                database.exerciseDao(),
                clock,
                database.workoutTemplateDao(),
                database.workoutSessionDao()
            ).save(
                ExerciseDraft(
                    name = "Squat",
                    category = ExerciseCategory.STRENGTH,
                    movementPattern = MovementPattern.SQUAT,
                    measurementType = MeasurementType.REPETITIONS_AND_WEIGHT,
                    resistanceBasis = ResistanceBasis.EXTERNAL,
                    weightInterpretation = WeightInterpretation.TOTAL,
                    primaryMuscle = MuscleGroup.QUADRICEPS,
                    secondaryMuscles = emptyList()
                )
            ) as ExerciseSaveResult.Created
            ).id
        val planned = List(2) { index ->
            PlannedSetDraft(
                localId = -(index + 1L),
                minRepsText = "8",
                loadKind = PlannedLoadKind.EXTERNAL_WEIGHT,
                weightText = "100"
            )
        }
        val templateId = (
            WorkoutTemplateRepository(
                database.workoutTemplateDao(),
                database.exerciseDao(),
                clock,
                database.workoutSessionDao()
            ).save(
                TemplateDraft(
                    name = "Legs",
                    exercises = listOf(TemplateExerciseDraft(localId = -1, exerciseId = exerciseId, sets = planned))
                )
            ) as TemplateSaveResult.Created
            ).id
        val sessionId = (sessions.start(templateId) as StartWorkoutResult.Started).sessionId
        val sessionExerciseId = sessions.getAggregate(sessionId)!!.exercises.single().exercise.id
        assertEquals(SessionMutationResult.Updated, sessions.addExtraSet(sessionExerciseId))

        val sets = database.workoutSessionDao().getSets(sessionExerciseId).sortedBy { it.position }
        assertEquals(listOf(0, 1, 2), sets.map { it.position })
        database.workoutSessionDao().deleteSet(sets[1].id)
        database.workoutSessionDao().updateSetPosition(sets[2].id, 2)
        assertEquals(listOf(0, 2), database.workoutSessionDao().getSets(sessionExerciseId).map { it.position }.sorted())

        var threw: Throwable? = null
        try {
            sessions.addExtraSet(sessionExerciseId)
        } catch (error: Throwable) {
            threw = error
        }
        assertTrue(
            "gap leaves position=existing.size colliding with unique index: $threw",
            threw != null && threw.toString().contains("UNIQUE", ignoreCase = true)
        )
    }
}
