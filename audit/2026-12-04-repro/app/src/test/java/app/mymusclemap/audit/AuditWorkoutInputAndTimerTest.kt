package app.mymusclemap.audit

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
import app.mymusclemap.domain.units.DistanceDisplay
import app.mymusclemap.domain.units.WorkoutDistanceInput
import app.mymusclemap.domain.workout.ActualSetDraft
import app.mymusclemap.domain.workout.DistanceUnit
import app.mymusclemap.domain.workout.PlannedLoadKind
import app.mymusclemap.domain.workout.PlannedSetDraft
import app.mymusclemap.domain.workout.RestClockSample
import app.mymusclemap.domain.workout.SessionMutationResult
import app.mymusclemap.domain.workout.StartWorkoutResult
import app.mymusclemap.domain.workout.TemplateDraft
import app.mymusclemap.domain.workout.TemplateExerciseDraft
import app.mymusclemap.domain.workout.TemplateSaveResult
import app.mymusclemap.domain.workout.WorkPhase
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
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
class AuditWorkoutInputAndTimerTest {
    private lateinit var database: WeightDatabase
    private lateinit var sessions: WorkoutSessionRepository
    private val clock = Clock.fixed(Instant.ofEpochMilli(1_000L), ZoneOffset.UTC)
    private val elapsed = AtomicLong(60_000L)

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
            FixedDateProvider(LocalDate.parse("2026-09-16")),
            restClock = { RestClockSample(elapsed.get(), 1_700_000_000_000L + elapsed.get()) }
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    /** AUDIT REPRO: imperial distance text that cannot be converted is stored as meters. */
    @Test
    fun imperialDistanceThatCannotBeConvertedIsCommittedAsRawMeters() {
        assertEquals("3.261", WorkoutDistanceInput.commitMeters(null, "10.7", DistanceDisplay.FEET))
        assertEquals("10.75", WorkoutDistanceInput.commitMeters(null, "10.75", DistanceDisplay.FEET))
        assertEquals(10.75, WorkoutDistanceInput.meters("10.75", DistanceUnit.METERS)!!, 0.0)
        assertEquals("1.125", WorkoutDistanceInput.commitMeters(null, "1.125", DistanceDisplay.MILES))
        assertEquals("63", WorkoutDistanceInput.commitMeters(null, "63", DistanceDisplay.MILES))
        assertEquals(63.0, WorkoutDistanceInput.meters("63", DistanceUnit.METERS)!!, 0.0)
    }

    /** AUDIT REPRO: undoSkip on a timed set restores planned reps that start() leaves empty. */
    @Test
    fun undoSkipOnATimedSetPrefillsPlannedRepsAsAchieved() = runTest {
        val (sessionId, _) = startTimedWorkout()
        val sets = sessions.getAggregate(sessionId)!!.exercises.single().sets
        assertNull("fresh timed set has no achieved reps", sets[1].actualReps)
        assertEquals(SessionMutationResult.Updated, sessions.skipSet(sets[1].id))
        assertEquals(SessionMutationResult.Updated, sessions.undoSkip(sets[1].id))
        val restored = sessions.getAggregate(sessionId)!!.exercises.single().sets[1]
        assertEquals(true, restored.timedWork)
        assertEquals("undo fills planned reps into actual reps", 8, restored.actualReps)
    }

    private suspend fun startTimedWorkout(): Pair<Long, Long> {
        val exerciseId = (ExerciseRepository(database.exerciseDao(), clock, database.workoutTemplateDao(), database.workoutSessionDao())
            .save(
                ExerciseDraft(
                    name = "Burpee",
                    category = ExerciseCategory.STRENGTH,
                    movementPattern = MovementPattern.VERTICAL_PULL,
                    measurementType = MeasurementType.REPETITIONS,
                    resistanceBasis = ResistanceBasis.BODYWEIGHT,
                    weightInterpretation = WeightInterpretation.NOT_APPLICABLE,
                    primaryMuscle = MuscleGroup.LATS,
                    secondaryMuscles = emptyList()
                )
            ) as ExerciseSaveResult.Created).id
        val planned = List(2) { index ->
            PlannedSetDraft(
                localId = -(index + 1L),
                minRepsText = "8",
                loadKind = PlannedLoadKind.BODYWEIGHT_ONLY,
                minutesText = "0",
                secondsText = "30",
                timedWork = true
            )
        }
        val templateId = (WorkoutTemplateRepository(database.workoutTemplateDao(), database.exerciseDao(), clock, database.workoutSessionDao())
            .save(TemplateDraft(name = "Burpees", exercises = listOf(TemplateExerciseDraft(localId = -1, exerciseId = exerciseId, sets = planned))))
            as TemplateSaveResult.Created).id
        return (sessions.start(templateId) as StartWorkoutResult.Started).sessionId to templateId
    }

    /** AUDIT REPRO: a structural edit wipes a measured, unconfirmed timed set result. */
    @Test
    fun addingAnExtraSetDiscardsAnAwaitingTimedResult() = runTest {
        val exerciseId = (ExerciseRepository(database.exerciseDao(), clock, database.workoutTemplateDao(), database.workoutSessionDao())
            .save(
                ExerciseDraft(
                    name = "Burpee",
                    category = ExerciseCategory.STRENGTH,
                    movementPattern = MovementPattern.VERTICAL_PULL,
                    measurementType = MeasurementType.REPETITIONS,
                    resistanceBasis = ResistanceBasis.BODYWEIGHT,
                    weightInterpretation = WeightInterpretation.NOT_APPLICABLE,
                    primaryMuscle = MuscleGroup.LATS,
                    secondaryMuscles = emptyList()
                )
            ) as ExerciseSaveResult.Created).id
        val planned = List(2) { index ->
            PlannedSetDraft(
                localId = -(index + 1L),
                minRepsText = "8",
                loadKind = PlannedLoadKind.BODYWEIGHT_ONLY,
                minutesText = "0",
                secondsText = "30",
                timedWork = true
            )
        }
        val templateId = (WorkoutTemplateRepository(database.workoutTemplateDao(), database.exerciseDao(), clock, database.workoutSessionDao())
            .save(TemplateDraft(name = "Burpees", exercises = listOf(TemplateExerciseDraft(localId = -1, exerciseId = exerciseId, sets = planned))))
            as TemplateSaveResult.Created).id
        val sessionId = (sessions.start(templateId) as StartWorkoutResult.Started).sessionId
        val exercise = sessions.getAggregate(sessionId)!!.exercises.single()
        val setId = exercise.sets.first().id

        assertTrue(sessions.startWork(sessionId, setId))
        elapsed.addAndGet(20_000L)
        val running = database.workoutSessionDao().getById(sessionId)!!
        assertTrue(sessions.finishWorkEarly(sessionId, running.workGeneration))
        val awaiting = database.workoutSessionDao().getById(sessionId)!!
        assertEquals(WorkPhase.AWAITING.name, awaiting.workPhase)
        assertEquals(20_000L, awaiting.workElapsedActiveMillis)

        assertEquals(SessionMutationResult.Updated, sessions.addExtraSet(exercise.exercise.id))

        val after = database.workoutSessionDao().getById(sessionId)!!
        assertNull("measured 20 s result is gone", after.workElapsedActiveMillis)
        assertNull(after.workPhase)
        assertEquals(
            SessionMutationResult.NotActive,
            sessions.completeSet(setId, ActualSetDraft(loadKind = PlannedLoadKind.BODYWEIGHT_ONLY, secondsText = "20"))
        )
    }
}
