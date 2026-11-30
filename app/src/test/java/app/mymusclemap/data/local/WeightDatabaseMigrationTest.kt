package app.mymusclemap.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.repository.ExerciseRepository
import app.mymusclemap.data.repository.SystemCatalogReconciler
import app.mymusclemap.domain.exercise.ExerciseDeleteResult
import app.mymusclemap.domain.exercise.ExerciseDraft
import app.mymusclemap.domain.exercise.ExerciseNaming
import app.mymusclemap.domain.exercise.ExerciseSaveResult
import app.mymusclemap.domain.exercise.StarterCatalog
import app.mymusclemap.domain.exercise.MuscleGroup
import app.mymusclemap.domain.account.accountDatabaseName
import kotlinx.coroutines.flow.first
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WeightDatabaseMigrationTest {
    @Test
    fun chainedMigrationFromVersion1PreservesWeightMeasurements() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(TEST_DB)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(TEST_DB)
                .callback(Version1Callback())
                .build()
        )
        helper.writableDatabase.apply {
            execSQL(
                """
                INSERT INTO weight_measurements (date, weightKg, createdAt, updatedAt)
                VALUES ('2026-03-11', 82.4, 100, 200)
                """.trimIndent()
            )
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, TEST_DB)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            val stored = database.weightMeasurementDao().getByDate("2026-03-11")
            assertEquals("2026-03-11", stored?.date)
            assertEquals(82.4, stored!!.weightKg, 0.0)
            assertEquals(100L, stored.createdAt)
            assertEquals(200L, stored.updatedAt)
            assertTrue(database.exerciseDao().observeAll().first().isEmpty())
            assertTrue(database.workoutTemplateDao().observeAll().first().isEmpty())
            assertTrue(database.workoutSessionDao().observeAll().first().isEmpty())
            assertTrue(database.weeklyWorkoutGoalDao().getAll().isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion12AssignsOneStableClientWorkoutId() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "weight-migration-12.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(Version1Callback())
                .build()
        )
        helper.writableDatabase.apply {
            listOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12
            ).forEach { it.migrate(this) }
            execSQL(
                """
                INSERT INTO workout_sessions (
                    templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt,
                    activeLock, importFingerprint, scheduledWorkoutId
                ) VALUES (NULL, 'Push', 'COMPLETED', '2026-06-01', 10, 20, NULL, 'keep-me', NULL, 'UNKNOWN', NULL, 10, 20, NULL, NULL, NULL)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (
                    templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt,
                    activeLock, importFingerprint, scheduledWorkoutId
                ) VALUES (NULL, 'Pull', 'IN_PROGRESS', '2026-06-02', 30, NULL, NULL, NULL, NULL, 'UNKNOWN', NULL, 30, 30, 1, NULL, NULL)
                """.trimIndent()
            )
            version = 12
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .addMigrations(
                MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
                MIGRATION_16_17,
                MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25
            )
            .allowMainThreadQueries()
            .build()
        try {
            val completed = database.workoutSessionDao().getById(1)!!
            val active = database.workoutSessionDao().getById(2)!!
            assertEquals("COMPLETED", completed.status)
            assertEquals("keep-me", completed.notes)
            assertEquals("IN_PROGRESS", active.status)
            assertEquals(1, active.activeLock)
            assertNotEquals(completed.clientWorkoutId, active.clientWorkoutId)
            assertEquals(completed.clientWorkoutId, java.util.UUID.fromString(completed.clientWorkoutId).toString())
            assertEquals(active.clientWorkoutId, java.util.UUID.fromString(active.clientWorkoutId).toString())
            val first = completed.clientWorkoutId
            database.close()
            val reopened = Room.databaseBuilder(context, WeightDatabase::class.java, name)
                .addMigrations(MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
                .allowMainThreadQueries()
                .build()
            try {
                assertEquals(first, reopened.workoutSessionDao().getById(1)!!.clientWorkoutId)
                var duplicateRejected = false
                try {
                    reopened.openHelper.writableDatabase.execSQL(
                        "INSERT INTO workout_sessions (templateName, status, workoutDate, startedAt, bodyWeightSource, createdAt, updatedAt, clientWorkoutId) VALUES ('X', 'ABANDONED', '2026-06-03', 1, 'UNKNOWN', 1, 1, ?)",
                        arrayOf(first)
                    )
                } catch (_: Exception) {
                    duplicateRejected = true
                }
                assertTrue(duplicateRejected)
            } finally {
                reopened.close()
            }
        } finally {
            if (database.isOpen) {
                database.close()
            }
        }
    }

    @Test
    fun migrationFromVersion2PreservesWeightsExercisesAndMuscles() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(V2_DB)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(V2_DB)
                .callback(Version2Callback())
                .build()
        )
        helper.writableDatabase.apply {
            execSQL(
                """
                INSERT INTO weight_measurements (date, weightKg, createdAt, updatedAt)
                VALUES ('2026-09-15', 88.3, 10, 20)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO exercises (name, normalizedName, category, movementPattern, measurementType,
                    resistanceBasis, weightInterpretation, notes, archived, createdAt, updatedAt)
                VALUES ('Húzódzkodás', 'húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS',
                    'BODYWEIGHT', 'NOT_APPLICABLE', NULL, 0, 10, 20)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO exercise_muscles (exerciseId, muscleGroup, role)
                VALUES (1, 'LATS', 'PRIMARY'), (1, 'BICEPS', 'SECONDARY')
                """.trimIndent()
            )
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, V2_DB)
            .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            val weight = database.weightMeasurementDao().getByDate("2026-09-15")
            assertEquals(88.3, weight!!.weightKg, 0.0)
            val exercise = database.exerciseDao().getById(1)!!
            assertEquals("Húzódzkodás", exercise.name)
            val muscles = database.exerciseDao().getMuscles(1)
            assertEquals(2, muscles.size)
            assertTrue(database.workoutTemplateDao().observeAll().first().isEmpty())
            assertTrue(database.workoutSessionDao().observeAll().first().isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion3PreservesTemplates() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(V3_DB)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(V3_DB)
                .callback(Version3Callback())
                .build()
        )
        helper.writableDatabase.apply {
            execSQL(
                """
                INSERT INTO weight_measurements (date, weightKg, createdAt, updatedAt)
                VALUES ('2026-09-15', 88.3, 10, 20)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO exercises (name, normalizedName, category, movementPattern, measurementType,
                    resistanceBasis, weightInterpretation, notes, archived, createdAt, updatedAt)
                VALUES ('Húzódzkodás', 'húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS',
                    'BODYWEIGHT', 'NOT_APPLICABLE', NULL, 0, 10, 20)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO exercise_muscles (exerciseId, muscleGroup, role) VALUES (1, 'LATS', 'PRIMARY')"
            )
            execSQL(
                """
                INSERT INTO workout_templates (name, normalizedName, notes, archived, createdAt, updatedAt)
                VALUES ('Push A', 'push a', NULL, 0, 10, 20)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_template_exercises (templateId, exerciseId, position, notes, createdAt)
                VALUES (1, 1, 0, NULL, 10)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_template_sets (templateExerciseId, position, minReps, maxReps, loadKind, weightKg, durationSeconds, distanceMeters)
                VALUES (1, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL)
                """.trimIndent()
            )
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, V3_DB)
            .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(88.3, database.weightMeasurementDao().getByDate("2026-09-15")!!.weightKg, 0.0)
            assertEquals("Húzódzkodás", database.exerciseDao().getById(1)!!.name)
            assertEquals("Push A", database.workoutTemplateDao().getById(1)!!.name)
            assertEquals(1, database.workoutTemplateDao().getExercises(1).size)
            assertTrue(database.workoutSessionDao().observeAll().first().isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion4PreservesSessionsAndAddsNullableImportFingerprint() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(V4_DB)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(V4_DB)
                .callback(Version4Callback())
                .build()
        )
        helper.writableDatabase.apply {
            execSQL("INSERT INTO weight_measurements (date, weightKg, createdAt, updatedAt) VALUES ('2026-09-15', 88.3, 10, 20)")
            execSQL(
                """
                INSERT INTO exercises (name, normalizedName, category, movementPattern, measurementType,
                    resistanceBasis, weightInterpretation, notes, archived, createdAt, updatedAt)
                VALUES ('Húzódzkodás', 'húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS',
                    'BODYWEIGHT', 'NOT_APPLICABLE', NULL, 0, 10, 20)
                """.trimIndent()
            )
            execSQL("INSERT INTO exercise_muscles (exerciseId, muscleGroup, role) VALUES (1, 'LATS', 'PRIMARY'), (1, 'BICEPS', 'SECONDARY')")
            execSQL(
                "INSERT INTO workout_templates (name, normalizedName, notes, archived, createdAt, updatedAt) VALUES ('Push A', 'push a', NULL, 0, 10, 20)"
            )
            execSQL(
                "INSERT INTO workout_template_exercises (templateId, exerciseId, position, notes, createdAt) VALUES (1, 1, 0, NULL, 10)"
            )
            execSQL(
                """
                INSERT INTO workout_template_sets (templateExerciseId, position, minReps, maxReps, loadKind, weightKg, durationSeconds, distanceMeters)
                VALUES (1, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt, activeLock)
                VALUES (1, 'Push A', 'COMPLETED', '2026-09-14', 1000, 2000, NULL, 'done', 88.3, 'MEASURED_SAME_DAY', '2026-09-14', 1000, 2000, NULL)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, category, movementPattern,
                    measurementType, resistanceBasis, weightInterpretation, primaryMuscle, notes)
                VALUES (1, 1, 0, 'Húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS', 'BODYWEIGHT', 'NOT_APPLICABLE', 'LATS', NULL)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO workout_session_exercise_muscles (sessionExerciseId, muscleGroup, role) VALUES (1, 'LATS', 'PRIMARY'), (1, 'BICEPS', 'SECONDARY')"
            )
            execSQL(
                """
                INSERT INTO workout_session_sets (sessionExerciseId, position, plannedMinReps, plannedMaxReps, plannedLoadKind,
                    plannedWeightKg, plannedDurationSeconds, plannedDistanceMeters, actualReps, actualLoadKind, actualWeightKg,
                    actualDurationSeconds, actualDistanceMeters, status, completedAt, addedDuringWorkout)
                VALUES (1, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 'COMPLETED', 2000, 0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt, activeLock)
                VALUES (1, 'Push A', 'IN_PROGRESS', '2026-09-15', 3000, NULL, NULL, NULL, NULL, 'UNKNOWN', NULL, 3000, 3000, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, category, movementPattern,
                    measurementType, resistanceBasis, weightInterpretation, primaryMuscle, notes)
                VALUES (2, 1, 0, 'Húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS', 'BODYWEIGHT', 'NOT_APPLICABLE', 'LATS', NULL)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO workout_session_exercise_muscles (sessionExerciseId, muscleGroup, role) VALUES (2, 'LATS', 'PRIMARY')"
            )
            execSQL(
                """
                INSERT INTO workout_session_sets (sessionExerciseId, position, plannedMinReps, plannedMaxReps, plannedLoadKind,
                    plannedWeightKg, plannedDurationSeconds, plannedDistanceMeters, actualReps, actualLoadKind, actualWeightKg,
                    actualDurationSeconds, actualDistanceMeters, status, completedAt, addedDuringWorkout)
                VALUES (2, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 'PENDING', NULL, 0)
                """.trimIndent()
            )
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, V4_DB)
            .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(88.3, database.weightMeasurementDao().getByDate("2026-09-15")!!.weightKg, 0.0)
            val sessions = database.workoutSessionDao().observeAll().first()
            assertEquals(2, sessions.size)
            val completed = sessions.single { it.status == "COMPLETED" }
            val active = sessions.single { it.status == "IN_PROGRESS" }
            assertEquals(1L, completed.id)
            assertEquals(2L, active.id)
            assertEquals(1L, completed.templateId)
            assertEquals(1L, active.templateId)
            assertNull(completed.importFingerprint)
            assertNull(active.importFingerprint)
            assertNull(completed.scheduledWorkoutId)
            assertNull(active.scheduledWorkoutId)
            assertEquals("done", completed.notes)
            assertEquals(88.3, completed.bodyWeightKg)
            assertEquals(1, database.workoutSessionDao().getExercises(1).size)
            assertEquals(2, database.workoutSessionDao().getMuscles(1).size)
            assertEquals("COMPLETED", database.workoutSessionDao().getSets(1).single().status)
            assertEquals("PENDING", database.workoutSessionDao().getSets(2).single().status)
            val fk = database.openHelper.readableDatabase.query("PRAGMA foreign_key_check")
            assertFalse(fk.moveToFirst())
            fk.close()
            val indexes = mutableListOf<String>()
            val indexCursor = database.openHelper.readableDatabase.query("PRAGMA index_list('workout_sessions')")
            while (indexCursor.moveToNext()) {
                indexes += indexCursor.getString(indexCursor.getColumnIndexOrThrow("name"))
            }
            indexCursor.close()
            assertTrue(indexes.contains("index_workout_sessions_importFingerprint"))
            assertTrue(indexes.contains("index_workout_sessions_activeLock"))
            assertTrue(indexes.contains("index_workout_sessions_scheduledWorkoutId"))
            val uniqueCursor = database.openHelper.readableDatabase.query("PRAGMA index_list('workout_sessions')")
            var fingerprintUnique = false
            while (uniqueCursor.moveToNext()) {
                if (uniqueCursor.getString(uniqueCursor.getColumnIndexOrThrow("name")) == "index_workout_sessions_importFingerprint") {
                    fingerprintUnique = uniqueCursor.getInt(uniqueCursor.getColumnIndexOrThrow("unique")) == 1
                }
            }
            uniqueCursor.close()
            assertTrue(fingerprintUnique)
            val info = database.openHelper.readableDatabase.query("PRAGMA table_info('workout_sessions')")
            var templateNotNull = true
            while (info.moveToNext()) {
                if (info.getString(1) == "templateId") {
                    templateNotNull = info.getInt(3) == 1
                }
            }
            info.close()
            assertFalse(templateNotNull)
        } finally {
            database.close()
        }
    }

    @Test
    fun migratedSchemaMatchesFreshVersion7Install() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(FRESH_DB)
        context.deleteDatabase(MIGRATED_DB)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(MIGRATED_DB)
                .callback(Version4Callback())
                .build()
        )
        helper.writableDatabase.close()
        val migrated = Room.databaseBuilder(context, WeightDatabase::class.java, MIGRATED_DB)
            .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        val fresh = Room.databaseBuilder(context, WeightDatabase::class.java, FRESH_DB)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(sessionColumns(fresh), sessionColumns(migrated))
            assertEquals(sessionIndexes(fresh), sessionIndexes(migrated))
            assertEquals(scheduledColumns(fresh), scheduledColumns(migrated))
            assertEquals(scheduledIndexes(fresh), scheduledIndexes(migrated))
        } finally {
            migrated.close()
            fresh.close()
        }
    }

    @Test
    fun migrationFromVersion5PreservesSessionsAndAddsScheduledWorkouts() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(V5_DB)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(V5_DB)
                .callback(Version5Callback())
                .build()
        )
        helper.writableDatabase.apply {
            execSQL("INSERT INTO weight_measurements (date, weightKg, createdAt, updatedAt) VALUES ('2026-09-15', 88.3, 10, 20)")
            execSQL(
                """
                INSERT INTO exercises (name, normalizedName, category, movementPattern, measurementType,
                    resistanceBasis, weightInterpretation, notes, archived, createdAt, updatedAt)
                VALUES ('Húzódzkodás', 'húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS',
                    'BODYWEIGHT', 'NOT_APPLICABLE', NULL, 0, 10, 20)
                """.trimIndent()
            )
            execSQL("INSERT INTO exercise_muscles (exerciseId, muscleGroup, role) VALUES (1, 'LATS', 'PRIMARY')")
            execSQL(
                "INSERT INTO workout_templates (name, normalizedName, notes, archived, createdAt, updatedAt) VALUES ('Push A', 'push a', NULL, 0, 10, 20)"
            )
            execSQL(
                "INSERT INTO workout_templates (name, normalizedName, notes, archived, createdAt, updatedAt) VALUES ('Pull A', 'pull a', NULL, 0, 11, 21)"
            )
            execSQL(
                "INSERT INTO workout_template_exercises (templateId, exerciseId, position, notes, createdAt) VALUES (1, 1, 0, NULL, 10)"
            )
            execSQL(
                """
                INSERT INTO workout_template_sets (templateExerciseId, position, minReps, maxReps, loadKind, weightKg, durationSeconds, distanceMeters)
                VALUES (1, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt, activeLock, importFingerprint)
                VALUES (1, 'Push A', 'COMPLETED', '2026-09-14', 1000, 2000, NULL, 'done', 88.3, 'MEASURED_SAME_DAY', '2026-09-14', 1000, 2000, NULL, 'fp-1')
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, category, movementPattern,
                    measurementType, resistanceBasis, weightInterpretation, primaryMuscle, notes)
                VALUES (1, 1, 0, 'Húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS', 'BODYWEIGHT', 'NOT_APPLICABLE', 'LATS', NULL)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO workout_session_exercise_muscles (sessionExerciseId, muscleGroup, role) VALUES (1, 'LATS', 'PRIMARY')"
            )
            execSQL(
                """
                INSERT INTO workout_session_sets (sessionExerciseId, position, plannedMinReps, plannedMaxReps, plannedLoadKind,
                    plannedWeightKg, plannedDurationSeconds, plannedDistanceMeters, actualReps, actualLoadKind, actualWeightKg,
                    actualDurationSeconds, actualDistanceMeters, status, completedAt, addedDuringWorkout)
                VALUES (1, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 'COMPLETED', 2000, 0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt, activeLock, importFingerprint)
                VALUES (1, 'Push A', 'IN_PROGRESS', '2026-09-15', 3000, NULL, NULL, NULL, NULL, 'UNKNOWN', NULL, 3000, 3000, 1, NULL)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, category, movementPattern,
                    measurementType, resistanceBasis, weightInterpretation, primaryMuscle, notes)
                VALUES (2, 1, 0, 'Húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS', 'BODYWEIGHT', 'NOT_APPLICABLE', 'LATS', NULL)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO workout_session_exercise_muscles (sessionExerciseId, muscleGroup, role) VALUES (2, 'LATS', 'PRIMARY')"
            )
            execSQL(
                """
                INSERT INTO workout_session_sets (sessionExerciseId, position, plannedMinReps, plannedMaxReps, plannedLoadKind,
                    plannedWeightKg, plannedDurationSeconds, plannedDistanceMeters, actualReps, actualLoadKind, actualWeightKg,
                    actualDurationSeconds, actualDistanceMeters, status, completedAt, addedDuringWorkout)
                VALUES (2, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 'PENDING', NULL, 0)
                """.trimIndent()
            )
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, V5_DB)
            .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(25, database.openHelper.readableDatabase.version)
            assertEquals(88.3, database.weightMeasurementDao().getByDate("2026-09-15")!!.weightKg, 0.0)
            assertEquals("Húzódzkodás", database.exerciseDao().getById(1)!!.name)
            assertEquals("Push A", database.workoutTemplateDao().getById(1)!!.name)
            val session = database.workoutSessionDao().getById(1)!!
            assertEquals("fp-1", session.importFingerprint)
            assertNull(session.scheduledWorkoutId)
            assertEquals("done", session.notes)
            assertEquals(1, database.workoutSessionDao().getExercises(1).size)
            val active = database.workoutSessionDao().getById(2)!!
            assertEquals("IN_PROGRESS", active.status)
            assertNull(active.scheduledWorkoutId)
            assertEquals(1, database.workoutSessionDao().getExercises(2).size)
            assertEquals(1, database.workoutSessionDao().getMuscles(1).size)
            assertTrue(database.scheduledWorkoutDao().observeOnDate("2026-09-15").first().isEmpty())
            val sessionIdx = sessionIndexes(database)
            assertTrue(sessionIdx.contains("index_workout_sessions_scheduledWorkoutId:1"))
            val scheduledIdx = scheduledIndexes(database)
            assertFalse(scheduledIdx.any { it.startsWith("index_scheduled_workouts_scheduledDate_templateId:") })
            assertTrue(scheduledIdx.contains("index_scheduled_workouts_cancelledAt:0"))
            val sessionColumn = tableColumns(database, "workout_sessions").first { it.startsWith("scheduledWorkoutId:") }
            assertTrue(sessionColumn.startsWith("scheduledWorkoutId:INTEGER:0"))

            val firstId = database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    scheduledDate = "2026-09-15",
                    originalScheduledDate = "2026-09-15",
                    templateId = 1L,
                    templateName = "Push A",
                    createdAt = 50L
                )
            )
            database.scheduledWorkoutDao().insert(
                ScheduledWorkoutEntity(
                    scheduledDate = "2026-09-15",
                    originalScheduledDate = "2026-09-15",
                    templateId = 2L,
                    templateName = "Pull A",
                    createdAt = 51L
                )
            )
            var duplicateFailed = false
            try {
                database.scheduledWorkoutDao().insert(
                    ScheduledWorkoutEntity(
                        scheduledDate = "2026-09-15",
                        originalScheduledDate = "2026-09-15",
                        templateId = 1L,
                        templateName = "Push A",
                        createdAt = 52L
                    )
                )
            } catch (_: Exception) {
                duplicateFailed = true
            }
            assertFalse(duplicateFailed)

            var missingTemplateFailed = false
            try {
                database.scheduledWorkoutDao().insert(
                    ScheduledWorkoutEntity(
                        scheduledDate = "2026-09-16",
                        originalScheduledDate = "2026-09-16",
                        templateId = 999L,
                        templateName = "Missing",
                        createdAt = 53L
                    )
                )
            } catch (_: Exception) {
                missingTemplateFailed = true
            }
            assertTrue(missingTemplateFailed)

            val clock = java.time.Clock.fixed(java.time.Instant.ofEpochMilli(5_000L), java.time.ZoneOffset.UTC)
            val dateProvider = app.mymusclemap.domain.FixedDateProvider(java.time.LocalDate.parse("2026-09-15"))
            val sessionRepository = app.mymusclemap.data.repository.WorkoutSessionRepository(
                sessionDao = database.workoutSessionDao(),
                templateDao = database.workoutTemplateDao(),
                exerciseDao = database.exerciseDao(),
                weightRepository = app.mymusclemap.data.repository.WeightRepository(
                    database.weightMeasurementDao(),
                    clock
                ),
                clock = clock,
                dateProvider = dateProvider
            )
            assertEquals(
                app.mymusclemap.domain.workout.AbandonWorkoutResult.Abandoned,
                sessionRepository.abandon(2L)
            )
            assertNull(database.workoutSessionDao().getById(2))
            val started = sessionRepository.start(1L, firstId)
            assertTrue(started is app.mymusclemap.domain.workout.StartWorkoutResult.Started)
            val startedId = (started as app.mymusclemap.domain.workout.StartWorkoutResult.Started).sessionId
            assertEquals(firstId, database.workoutSessionDao().getById(startedId)!!.scheduledWorkoutId)
            assertNull(database.workoutSessionDao().getById(1)!!.scheduledWorkoutId)

            var deleteLinkedFailed = false
            try {
                database.scheduledWorkoutDao().deleteById(firstId)
            } catch (_: Exception) {
                deleteLinkedFailed = true
            }
            assertTrue(deleteLinkedFailed)
            assertEquals(firstId, database.workoutSessionDao().getById(startedId)!!.scheduledWorkoutId)

            var secondLinkFailed = false
            try {
                database.workoutSessionDao().insertSession(
                    WorkoutSessionEntity(
                        templateId = 1L,
                        templateName = "Push A",
                        status = "COMPLETED",
                        workoutDate = "2026-09-16",
                        startedAt = 3L,
                        finishedAt = 4L,
                        abandonedAt = null,
                        notes = null,
                        bodyWeightKg = null,
                        bodyWeightSource = "UNKNOWN",
                        bodyWeightSourceDate = null,
                        createdAt = 3L,
                        updatedAt = 4L,
                        activeLock = null,
                        scheduledWorkoutId = firstId
                    )
                )
            } catch (_: Exception) {
                secondLinkFailed = true
            }
            assertTrue(secondLinkFailed)

            val fk = database.openHelper.readableDatabase.query("PRAGMA foreign_key_check")
            assertFalse(fk.moveToFirst())
            fk.close()
        } finally {
            database.close()
        }
    }

    @Test
    fun existingVersion7DatabaseOpensWithoutMigration() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(CURRENT_V7_REOPEN_DB)
        val created = Room.databaseBuilder(context, WeightDatabase::class.java, CURRENT_V7_REOPEN_DB)
            .allowMainThreadQueries()
            .build()
        val exerciseId = created.exerciseDao().insert(
            ExerciseEntity(
                name = "Nyomás",
                normalizedName = "nyomás",
                category = "STRENGTH",
                movementPattern = "HORIZONTAL_PUSH",
                measurementType = "REPETITIONS",
                resistanceBasis = "BODYWEIGHT",
                weightInterpretation = "NOT_APPLICABLE",
                notes = null,
                archived = false,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        created.exerciseDao().insertMuscles(
            listOf(ExerciseMuscleEntity(exerciseId, "CHEST", "PRIMARY"))
        )
        created.close()

        val reopened = Room.databaseBuilder(context, WeightDatabase::class.java, CURRENT_V7_REOPEN_DB)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(25, reopened.openHelper.readableDatabase.version)
            val stored = reopened.exerciseDao().getById(exerciseId)!!
                .toModel(reopened.exerciseDao().getMuscles(exerciseId))
            assertEquals(MuscleGroup.CHEST, stored.primaryMuscle)
            val neckId = reopened.exerciseDao().insert(
                ExerciseEntity(
                    name = "Nyakhajlítás",
                    normalizedName = "nyakhajlítás",
                    category = "STRENGTH",
                    movementPattern = "OTHER",
                    measurementType = "REPETITIONS",
                    resistanceBasis = "BODYWEIGHT",
                    weightInterpretation = "NOT_APPLICABLE",
                    notes = null,
                    archived = false,
                    createdAt = 2L,
                    updatedAt = 2L
                )
            )
            reopened.exerciseDao().insertMuscles(
                listOf(ExerciseMuscleEntity(neckId, "NECK", "PRIMARY"))
            )
            assertEquals(25, reopened.openHelper.readableDatabase.version)
            val neck = reopened.exerciseDao().getById(neckId)!!
                .toModel(reopened.exerciseDao().getMuscles(neckId))
            assertEquals(MuscleGroup.NECK, neck.primaryMuscle)
            assertEquals("NECK", reopened.exerciseDao().getMuscles(neckId).single().muscleGroup)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun migrationFromVersion6PreservesSchedulesAndSessionLinks() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(V6_DB)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(V6_DB)
                .callback(Version6Callback())
                .build()
        )
        helper.writableDatabase.apply {
            execSQL("PRAGMA foreign_keys=ON")
            execSQL("INSERT INTO weight_measurements (date, weightKg, createdAt, updatedAt) VALUES ('2026-09-15', 88.3, 10, 20)")
            execSQL(
                """
                INSERT INTO exercises (name, normalizedName, category, movementPattern, measurementType,
                    resistanceBasis, weightInterpretation, notes, archived, createdAt, updatedAt)
                VALUES ('Húzódzkodás', 'húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS',
                    'BODYWEIGHT', 'NOT_APPLICABLE', NULL, 0, 10, 20)
                """.trimIndent()
            )
            execSQL("INSERT INTO exercise_muscles (exerciseId, muscleGroup, role) VALUES (1, 'LATS', 'PRIMARY')")
            execSQL(
                "INSERT INTO workout_templates (name, normalizedName, notes, archived, createdAt, updatedAt) VALUES ('Push A', 'push a', NULL, 0, 10, 20)"
            )
            execSQL(
                "INSERT INTO workout_template_exercises (templateId, exerciseId, position, notes, createdAt) VALUES (1, 1, 0, NULL, 10)"
            )
            execSQL(
                """
                INSERT INTO workout_template_sets (templateExerciseId, position, minReps, maxReps, loadKind, weightKg, durationSeconds, distanceMeters)
                VALUES (1, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO scheduled_workouts (scheduledDate, templateId, createdAt) VALUES ('2026-09-10', 1, 40)"
            )
            execSQL(
                "INSERT INTO scheduled_workouts (scheduledDate, templateId, createdAt) VALUES ('2026-09-15', 1, 41)"
            )
            execSQL(
                """
                INSERT INTO workout_sessions (templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt, activeLock, importFingerprint, scheduledWorkoutId)
                VALUES (1, 'Push A', 'COMPLETED', '2026-09-15', 1000, 2000, NULL, 'done', 88.3, 'MEASURED_SAME_DAY', '2026-09-15', 1000, 2000, NULL, NULL, 2)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_session_exercises (sessionId, exerciseId, position, name, category, movementPattern,
                    measurementType, resistanceBasis, weightInterpretation, primaryMuscle, notes)
                VALUES (1, 1, 0, 'Húzódzkodás', 'STRENGTH', 'VERTICAL_PULL', 'REPETITIONS', 'BODYWEIGHT', 'NOT_APPLICABLE', 'LATS', NULL)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO workout_session_exercise_muscles (sessionExerciseId, muscleGroup, role) VALUES (1, 'LATS', 'PRIMARY')"
            )
            execSQL(
                """
                INSERT INTO workout_session_sets (sessionExerciseId, position, plannedMinReps, plannedMaxReps, plannedLoadKind,
                    plannedWeightKg, plannedDurationSeconds, plannedDistanceMeters, actualReps, actualLoadKind, actualWeightKg,
                    actualDurationSeconds, actualDistanceMeters, status, completedAt, addedDuringWorkout)
                VALUES (1, 0, 8, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 8, 'BODYWEIGHT_ONLY', NULL, NULL, NULL, 'COMPLETED', 2000, 0)
                """.trimIndent()
            )
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, V6_DB)
            .addMigrations(MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(25, database.openHelper.readableDatabase.version)
            val pending = database.scheduledWorkoutDao().getEntity(1)!!
            assertEquals("2026-09-10", pending.scheduledDate)
            assertEquals("2026-09-10", pending.originalScheduledDate)
            assertEquals(1L, pending.templateId)
            assertEquals("Push A", pending.templateName)
            assertNull(pending.cancelledAt)
            val completedOccurrence = database.scheduledWorkoutDao().getEntity(2)!!
            assertEquals("2026-09-15", completedOccurrence.scheduledDate)
            assertEquals("2026-09-15", completedOccurrence.originalScheduledDate)
            assertEquals("Push A", completedOccurrence.templateName)
            val session = database.workoutSessionDao().getById(1)!!
            assertEquals(2L, session.scheduledWorkoutId)
            val weight = database.weightMeasurementDao().getByDate("2026-09-15")
            assertEquals(88.3, weight!!.weightKg, 0.0)
            assertEquals("2026-09-15", weight.date)
            assertEquals(10L, weight.createdAt)
            assertEquals(20L, weight.updatedAt)
            assertTrue(database.bodyMeasurementDao().getAll().isEmpty())
            assertTrue(database.progressPhotoDao().getAll().isEmpty())
            database.bodyMeasurementDao().insert(
                BodyMeasurementEntity(
                    type = "WAIST",
                    date = "2026-09-15",
                    value = 80.0,
                    source = "MANUAL",
                    externalId = null,
                    createdAt = 1,
                    updatedAt = 1
                )
            )
            database.progressPhotoDao().insert(
                ProgressPhotoEntity(
                    date = "2026-09-15",
                    fileName = "11111111-1111-1111-1111-111111111111.jpg",
                    createdAt = 5,
                    updatedAt = 6
                )
            )
            assertEquals(80.0, database.bodyMeasurementDao().getAll().single().value, 0.0)
            assertEquals(
                "11111111-1111-1111-1111-111111111111.jpg",
                database.progressPhotoDao().getAll().single().fileName
            )
            assertEquals(88.3, database.weightMeasurementDao().getByDate("2026-09-15")!!.weightKg, 0.0)
            assertTrue(tableIndexes(database, "weight_measurements").contains("index_weight_measurements_date:1"))
            val scheduledIdx = scheduledIndexes(database)
            assertFalse(scheduledIdx.any { it.startsWith("index_scheduled_workouts_scheduledDate_templateId:") })
            assertTrue(scheduledIdx.contains("index_scheduled_workouts_cancelledAt:0"))
            val fk = database.openHelper.readableDatabase.query("PRAGMA foreign_key_check")
            assertFalse(fk.moveToFirst())
            fk.close()
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion10KeepsCompletedSetHistoryAndAddsAnEmptyDraftColumn() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = "migration-10-11"
        context.deleteDatabase(databaseName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(databaseName)
                .callback(Version1Callback())
                .build()
        )
        val created = helper.writableDatabase
        listOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10
        ).forEach { it.migrate(created) }
        created.execSQL("PRAGMA user_version = 10")
        created.execSQL(
            """
            INSERT INTO exercises (name, normalizedName, category, movementPattern, measurementType,
                resistanceBasis, weightInterpretation, notes, archived, createdAt, updatedAt)
            VALUES ('Bench Press', 'bench press', 'STRENGTH', 'HORIZONTAL_PUSH', 'REPETITIONS_AND_WEIGHT',
                'EXTERNAL', 'TOTAL', NULL, 0, 1, 1)
            """.trimIndent()
        )
        created.execSQL(
            """
            INSERT INTO workout_sessions (
                templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt, notes,
                bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt, activeLock,
                importFingerprint, scheduledWorkoutId
            ) VALUES (
                NULL, 'Push', 'COMPLETED', '2026-09-01', 10, 20, NULL, NULL,
                80.0, 'MANUAL', NULL, 10, 20, NULL, NULL, NULL
            )
            """.trimIndent()
        )
        created.execSQL(
            """
            INSERT INTO workout_session_exercises (
                sessionId, exerciseId, position, name, category, movementPattern, measurementType,
                resistanceBasis, weightInterpretation, primaryMuscle, notes
            ) VALUES (
                1, 1, 0, 'Bench Press', 'STRENGTH', 'HORIZONTAL_PUSH', 'REPETITIONS_AND_WEIGHT',
                'EXTERNAL', 'TOTAL', 'CHEST', NULL
            )
            """.trimIndent()
        )
        created.execSQL(
            """
            INSERT INTO workout_session_sets (
                sessionExerciseId, position, plannedMinReps, plannedMaxReps, plannedLoadKind, plannedWeightKg,
                plannedDurationSeconds, plannedDistanceMeters, actualReps, actualLoadKind, actualWeightKg,
                actualDurationSeconds, actualDistanceMeters, status, completedAt, addedDuringWorkout
            ) VALUES (
                1, 0, 5, NULL, 'EXTERNAL_WEIGHT', 60.0,
                NULL, NULL, 5, 'EXTERNAL_WEIGHT', 62.5,
                NULL, NULL, 'COMPLETED', 20, 0
            )
            """.trimIndent()
        )
        created.close()

        val migrated = Room.databaseBuilder(context, WeightDatabase::class.java, databaseName)
            .addMigrations(MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            val cursor = migrated.openHelper.readableDatabase.query(
                "SELECT status, actualWeightKg, draftPayload FROM workout_session_sets"
            )
            assertTrue(cursor.moveToFirst())
            assertEquals("COMPLETED", cursor.getString(0))
            assertEquals(62.5, cursor.getDouble(1), 0.0)
            assertTrue(cursor.isNull(2))
            cursor.close()
            val custom = migrated.openHelper.readableDatabase.query("SELECT custom FROM exercises")
            assertTrue(custom.moveToFirst())
            assertEquals(0, custom.getInt(0))
            custom.close()
            assertEquals(25, migrated.openHelper.readableDatabase.version)
        } finally {
            migrated.close()
        }
    }

    @Test
    fun migrationFromVersion13CreatesEmptyAchievementTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "weight-migration-13.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(Version1Callback())
                .build()
        )
        helper.writableDatabase.apply {
            listOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13
            ).forEach { it.migrate(this) }
            execSQL(
                """
                INSERT INTO workout_sessions (
                    templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt,
                    activeLock, importFingerprint, scheduledWorkoutId, clientWorkoutId
                ) VALUES (
                    NULL, 'Push', 'COMPLETED', '2026-06-01', 10, 20, NULL, 'keep-me', NULL, 'UNKNOWN',
                    NULL, 10, 20, NULL, NULL, NULL, '11111111-1111-1111-1111-111111111111'
                )
                """.trimIndent()
            )
            version = 13
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .addMigrations(MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(25, database.openHelper.readableDatabase.version)
            assertEquals("keep-me", database.workoutSessionDao().getById(1)!!.notes)
            assertTrue(database.achievementDao().unlocks().isEmpty())
            assertTrue(database.achievementDao().events().isEmpty())
            assertNull(database.achievementDao().state())
            assertNull(database.targetWeightGoalDao().active())
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion14PreservesHistoryAndAddsAnEmptyTargetWeightTable() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "weight-migration-14.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(Version1Callback())
                .build()
        )
        helper.writableDatabase.apply {
            listOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14
            ).forEach { it.migrate(this) }
            execSQL(
                """
                INSERT INTO weight_measurements (date, weightKg, createdAt, updatedAt)
                VALUES ('2026-06-01', 87.0, 1, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (
                    templateId, templateName, status, workoutDate, startedAt, finishedAt, abandonedAt,
                    notes, bodyWeightKg, bodyWeightSource, bodyWeightSourceDate, createdAt, updatedAt,
                    activeLock, importFingerprint, scheduledWorkoutId, clientWorkoutId
                ) VALUES (
                    NULL, 'Push', 'COMPLETED', '2026-06-01', 10, 20, NULL, 'keep-session', NULL, 'UNKNOWN',
                    NULL, 10, 20, NULL, NULL, NULL, '11111111-1111-1111-1111-111111111111'
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO weekly_workout_goals (
                    effectiveWeekStart, workoutsPerWeek, graceWeek, createdAt, updatedAt
                ) VALUES ('2026-06-01', 3, 0, 10, 20)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO unlocked_achievements (
                    achievementId, unlockedAt, celebratedAt, triggerClientWorkoutId
                ) VALUES ('WORKOUTS_5', 30, 40, NULL)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO progress_events (
                    dedupeKey, kind, payload, occurredAt, celebratedAt, triggerClientWorkoutId
                ) VALUES ('weekly-workout-achieved:2026-06-01', 'WEEKLY_GOAL_COMPLETED', '3/3', 50, 60, NULL)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO achievement_state (id, initialized, updatedAt) VALUES (1, 1, 70)
                """.trimIndent()
            )
            version = 14
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .addMigrations(MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(25, database.openHelper.readableDatabase.version)
            assertEquals(87.0, database.weightMeasurementDao().getByDate("2026-06-01")!!.weightKg, 0.0)
            assertEquals("keep-session", database.workoutSessionDao().getById(1)!!.notes)
            assertEquals(3, database.weeklyWorkoutGoalDao().getAll().single().workoutsPerWeek)
            assertEquals("WORKOUTS_5", database.achievementDao().unlocks().single().achievementId)
            assertEquals(30L, database.achievementDao().unlocks().single().unlockedAt)
            assertEquals(
                "weekly-workout-achieved:2026-06-01",
                database.achievementDao().events().single().dedupeKey
            )
            assertEquals(true, database.achievementDao().state()!!.initialized)
            assertNull(database.targetWeightGoalDao().active())
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion22AdoptsTheOriginalStarterCatalog() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "weight-migration-22-starters.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(Version1Callback())
                .build()
        )
        helper.writableDatabase.apply {
            listOf(
                MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
                MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
                MIGRATION_21_22
            ).forEach { it.migrate(this) }
            version = 22
            StarterCatalog.entries.forEachIndexed { index, entry ->
                val draft = entry.draft
                execSQL(
                    """
                    INSERT INTO exercises (
                        id, name, normalizedName, category, movementPattern, measurementType,
                        resistanceBasis, weightInterpretation, notes, archived, createdAt, updatedAt, custom
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'keep', 0, 10, 11, 0)
                    """.trimIndent(),
                    arrayOf<Any>(
                        index + 1,
                        draft.name,
                        ExerciseNaming.normalize(draft.name),
                        draft.category.name,
                        draft.movementPattern.name,
                        draft.measurementType.name,
                        draft.resistanceBasis.name,
                        draft.weightInterpretation.name
                    )
                )
            }
            execSQL(
                """
                INSERT INTO workout_templates (id, name, normalizedName, notes, archived, createdAt, updatedAt)
                VALUES (1, 'Push', 'push', NULL, 0, 1, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_template_exercises (id, templateId, exerciseId, position, notes, createdAt)
                VALUES (9, 1, 1, 0, NULL, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (
                    id, templateId, templateName, status, workoutDate, startedAt, bodyWeightSource,
                    createdAt, updatedAt, clientWorkoutId
                ) VALUES (
                    3, 1, 'Push', 'COMPLETED', '2026-06-01', 10, 'UNKNOWN', 10, 20,
                    '22222222-2222-2222-2222-222222222222'
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_session_exercises (
                    id, sessionId, exerciseId, position, name, category, movementPattern,
                    measurementType, resistanceBasis, weightInterpretation, primaryMuscle
                ) VALUES (
                    8, 3, 1, 0, 'Squat', 'STRENGTH', 'SQUAT', 'REPETITIONS_AND_WEIGHT',
                    'EXTERNAL', 'TOTAL', 'QUADRICEPS'
                )
                """.trimIndent()
            )
            query("SELECT COUNT(*) FROM exercises").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(StarterCatalog.entries.size, cursor.getInt(0))
            }
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .addMigrations(MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(StarterCatalog.entries.size, database.exerciseDao().countAll())
            StarterCatalog.entries.forEachIndexed { index, entry ->
                val row = database.exerciseDao().getById((index + 1).toLong())!!
                assertEquals(entry.catalogKey, row.catalogKey)
                assertEquals(entry.draft.name, row.name)
                assertEquals(entry.draft.measurementType.name, row.measurementType)
                assertEquals(entry.draft.resistanceBasis.name, row.resistanceBasis)
                assertEquals(entry.draft.weightInterpretation.name, row.weightInterpretation)
                assertEquals("keep", row.notes)
                assertNull(row.customNormalizedName)
            }
            assertEquals(
                StarterCatalog.entries.map { it.draft.name }.distinct().size,
                database.exerciseDao().getAll().map { it.name }.distinct().size
            )
            val planReference = database.openHelper.readableDatabase.query(
                "SELECT exerciseId FROM workout_template_exercises WHERE id = 9"
            )
            planReference.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1L, cursor.getLong(0))
            }
            val historyReference = database.openHelper.readableDatabase.query(
                "SELECT exerciseId, name FROM workout_session_exercises WHERE id = 8"
            )
            historyReference.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1L, cursor.getLong(0))
                assertEquals("Squat", cursor.getString(1))
            }
            val repository = ExerciseRepository(
                dao = database.exerciseDao(),
                clock = Clock.fixed(Instant.ofEpochMilli(1_000L), ZoneOffset.UTC),
                templateDao = database.workoutTemplateDao(),
                sessionDao = database.workoutSessionDao()
            )
            SystemCatalogReconciler(database, repository).reconcile()
            assertEquals(StarterCatalog.entries.size, database.exerciseDao().countAll())
            assertEquals(StarterCatalog.keys, database.exerciseDao().existingCatalogKeys().toSet())
            val adopted = repository.getById(1)!!
            assertTrue(
                repository.save(
                    ExerciseDraft(
                        id = adopted.id,
                        name = "Renamed Squat",
                        category = adopted.category,
                        movementPattern = adopted.movementPattern,
                        measurementType = adopted.measurementType,
                        resistanceBasis = adopted.resistanceBasis,
                        weightInterpretation = adopted.weightInterpretation,
                        primaryMuscle = adopted.primaryMuscle
                    )
                ) is ExerciseSaveResult.SystemProtected
            )
            assertEquals(ExerciseDeleteResult.SystemProtected, repository.deletePermanently(adopted.id))
            assertEquals("Squat", repository.getById(1)!!.name)
            val foreignKeys = database.openHelper.readableDatabase.query("PRAGMA foreign_key_check")
            assertFalse(foreignKeys.moveToFirst())
            foreignKeys.close()
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion22KeepsExerciseIdsAndDoesNotAssignCatalogKeys() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "weight-migration-22.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(Version1Callback())
                .build()
        )
        helper.writableDatabase.apply {
            listOf(
                MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
                MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
                MIGRATION_21_22
            ).forEach { it.migrate(this) }
            version = 22
            execSQL(
                """
                INSERT INTO exercises (
                    id, name, normalizedName, category, movementPattern, measurementType,
                    resistanceBasis, weightInterpretation, notes, archived, createdAt, updatedAt, custom
                ) VALUES
                    (4, 'Front Squat', 'front squat', 'STRENGTH', 'SQUAT', 'REPETITIONS_AND_WEIGHT', 'EXTERNAL', 'TOTAL', 'renamed', 1, 1, 1, 0),
                    (5, 'Squat', 'squat', 'STRENGTH', 'SQUAT', 'REPETITIONS_AND_WEIGHT', 'EXTERNAL', 'TOTAL', 'mine', 0, 2, 2, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_templates (id, name, normalizedName, notes, archived, createdAt, updatedAt)
                VALUES (1, 'Push', 'push', NULL, 0, 1, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_template_exercises (id, templateId, exerciseId, position, notes, createdAt)
                VALUES (9, 1, 4, 0, NULL, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (
                    id, templateId, templateName, status, workoutDate, startedAt, bodyWeightSource,
                    createdAt, updatedAt, clientWorkoutId
                ) VALUES (
                    3, 1, 'Push', 'COMPLETED', '2026-06-01', 10, 'UNKNOWN', 10, 20,
                    '11111111-1111-1111-1111-111111111111'
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_session_exercises (
                    id, sessionId, exerciseId, position, name, category, movementPattern,
                    measurementType, resistanceBasis, weightInterpretation, primaryMuscle
                ) VALUES (
                    8, 3, 4, 0, 'Front Squat', 'STRENGTH', 'SQUAT', 'REPETITIONS_AND_WEIGHT',
                    'EXTERNAL', 'TOTAL', 'QUADRICEPS'
                )
                """.trimIndent()
            )
            close()
        }

        val database = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .addMigrations(MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(25, database.openHelper.readableDatabase.version)
            val renamed = database.exerciseDao().getById(4)!!
            val custom = database.exerciseDao().getById(5)!!
            assertEquals("Front Squat", renamed.name)
            assertEquals("renamed", renamed.notes)
            assertEquals(false, renamed.custom)
            assertNull(renamed.catalogKey)
            assertEquals("front squat", renamed.customNormalizedName)
            assertEquals("Squat", custom.name)
            assertEquals("mine", custom.notes)
            assertEquals(true, custom.custom)
            assertNull(custom.catalogKey)
            assertEquals("squat", custom.customNormalizedName)
            assertEquals(4L, database.workoutTemplateDao().getById(1)!!.let { template ->
                database.openHelper.readableDatabase.query(
                    "SELECT exerciseId FROM workout_template_exercises WHERE templateId = ?",
                    arrayOf("1")
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    cursor.getLong(0)
                }
            })
            val sessionExercise = database.openHelper.readableDatabase.query(
                "SELECT exerciseId, name FROM workout_session_exercises WHERE id = 8"
            )
            sessionExercise.use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(4L, cursor.getLong(0))
                assertEquals("Front Squat", cursor.getString(1))
            }
            assertEquals("Push", database.workoutSessionDao().getById(3)!!.templateName)
            database.exerciseDao().insert(
                app.mymusclemap.data.local.ExerciseEntity(
                    name = "Squat",
                    normalizedName = "squat",
                    category = "STRENGTH",
                    movementPattern = "SQUAT",
                    measurementType = "REPETITIONS_AND_WEIGHT",
                    resistanceBasis = "EXTERNAL",
                    weightInterpretation = "TOTAL",
                    notes = null,
                    archived = false,
                    createdAt = 3L,
                    updatedAt = 3L,
                    custom = false,
                    catalogKey = "SQUAT",
                    customNormalizedName = null
                )
            )
            assertEquals(3, database.exerciseDao().countAll())
            val foreignKeys = database.openHelper.readableDatabase.query("PRAGMA foreign_key_check")
            assertFalse(foreignKeys.moveToFirst())
            foreignKeys.close()
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion23KeepsManualSchedulesAndAddsEmptyScheduleTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "weight-migration-23-schedules.db"
        context.deleteDatabase(name)
        buildVersion23Database(context, name)
        val helper = openVersion(context, name, 23)
        try {
            val db = helper.writableDatabase
            MIGRATION_23_24.migrate(db)
            db.version = 24
            db.execSQL("PRAGMA foreign_keys = ON")
            assertEquals(24, db.version)
            db.query(
                """
                SELECT scheduledDate, originalScheduledDate, templateName, createdAt, cancelledAt, activationId
                FROM scheduled_workouts WHERE id = 4
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("2026-09-12", cursor.getString(0))
                assertEquals("2026-09-08", cursor.getString(1))
                assertEquals("Push", cursor.getString(2))
                assertEquals(40L, cursor.getLong(3))
                assertEquals(77L, cursor.getLong(4))
                assertTrue(cursor.isNull(5))
            }
            db.query("SELECT scheduledWorkoutId, notes FROM workout_sessions WHERE id = 8").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(4L, cursor.getLong(0))
                assertEquals("kept-note", cursor.getString(1))
            }
            listOf(
                "workout_schedules",
                "workout_schedule_slots",
                "workout_schedule_revisions",
                "workout_schedule_placements",
                "workout_schedule_activations",
                "scheduling_entitlement_ledger"
            ).forEach { table ->
                assertEquals(0, countRows(db, table))
            }
            val indexes = indexNames(db, "scheduled_workouts")
            assertTrue(indexes.contains("index_scheduled_workouts_activationId_slotId_periodIndex:1"))
            assertTrue(indexes.contains("index_scheduled_workouts_slotId:0"))
            assertTrue(indexes.contains("index_scheduled_workouts_cancelledAt:0"))
            assertTrue(foreignKeyTables(db, "scheduled_workouts").contains("workout_schedule_activations"))
            assertTrue(foreignKeyTables(db, "workout_sessions").contains("scheduled_workouts"))
            assertScheduleConstraints(db)
            db.execSQL(
                """
                INSERT INTO scheduled_workouts (
                    scheduledDate, originalScheduledDate, templateId, templateName, createdAt
                ) VALUES ('2026-10-01', '2026-10-01', NULL, 'Later', 90)
                """.trimIndent()
            )
            db.query("SELECT MAX(id) FROM scheduled_workouts").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.getLong(0) > 4L)
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun accountDbMigratesFromV23() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val accountName = accountDatabaseName("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
        context.deleteDatabase(accountName)
        val destination = AccountDatabaseLocation.accountFile(context, accountName)
        destination.delete()
        File(destination.path + "-wal").delete()
        File(destination.path + "-shm").delete()
        File(context.noBackupFilesDir, "migrated_$accountName").delete()
        buildVersion23Database(context, accountName)

        val database = WeightDatabase.create(context, accountName, allowMainThreadQueries = true)
        try {
            assertEquals(25, database.openHelper.readableDatabase.version)
            val path = database.openHelper.readableDatabase.path.orEmpty()
            assertTrue(path, path.contains("strict_user_data") && path.endsWith(accountName))
            assertFalse(AccountDatabaseLocation.legacyAccountFile(context, accountName).exists())
            assertPreservedManualSchedule(database)
            assertEquals(0, countRows(database, "workout_schedules"))
            assertEquals(0, countRows(database, "scheduling_entitlement_ledger"))
        } finally {
            database.close()
            destination.delete()
            context.deleteDatabase(accountName)
        }
    }

    @Test
    fun migrationFromVersion24KeepsMaterializedOccurrencesAndUsesNominalIdentity() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "weight-migration-24-nominal.db"
        context.deleteDatabase(name)
        buildVersion24Database(context, name)
        val database = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .addMigrations(MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(25, database.openHelper.readableDatabase.version)
            assertPreservedManualSchedule(database)
            val wednesday = database.scheduledWorkoutDao().getEntity(20)!!
            assertEquals(20L, wednesday.id)
            assertEquals(5L, wednesday.activationId)
            assertEquals(11L, wednesday.slotId)
            assertEquals(2, wednesday.periodIndex)
            assertEquals("2026-03-04", wednesday.nominalDate)
            assertEquals("2026-03-04", wednesday.scheduledDate)
            assertEquals("Pull", wednesday.templateName)
            val linked = database.workoutSessionDao().getById(30)!!
            assertEquals(20L, linked.scheduledWorkoutId)
            assertEquals("COMPLETED", linked.status)
            assertEquals("wednesday-note", linked.notes)
            assertNominalIdentity(database)
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFromVersion23Through25KeepsManualSchedules() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "weight-migration-23-to-25.db"
        context.deleteDatabase(name)
        buildVersion23Database(context, name)
        val database = Room.databaseBuilder(context, WeightDatabase::class.java, name)
            .addMigrations(MIGRATION_23_24, MIGRATION_24_25)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(25, database.openHelper.readableDatabase.version)
            assertPreservedManualSchedule(database)
            insertOccurrenceFixture(database)
            database.openHelper.writableDatabase.execSQL(
                """
                INSERT INTO scheduled_workouts (
                    id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                    activationId, slotId, periodIndex, nominalDate
                ) VALUES (20, '2026-03-04', '2026-03-04', 1, 'Pull', 51, 5, 11, 2, '2026-03-04')
                """.trimIndent()
            )
            assertNominalIdentity(database)
        } finally {
            database.close()
        }
    }

    private fun buildVersion24Database(context: Context, name: String) {
        buildVersion23Database(context, name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(23) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) = Unit
                })
                .build()
        )
        helper.writableDatabase.apply {
            MIGRATION_23_24.migrate(this)
            execSQL(
                """
                INSERT INTO workout_templates (id, name, normalizedName, notes, archived, createdAt, updatedAt)
                VALUES (1, 'Pull', 'pull', NULL, 0, 1, 1)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO workout_schedules (id, name, createdAt, updatedAt, deletedAt) VALUES (1, 'Strength', 1, 2, NULL)"
            )
            execSQL("INSERT INTO workout_schedule_slots (id, scheduleId, createdAt) VALUES (11, 1, 3)")
            execSQL(
                """
                INSERT INTO workout_schedule_activations (
                    id, scheduleId, startsOn, plannedEndsOn, stoppedOn, stopReason, cycleMode,
                    cycleLengthDays, createdAt, openScheduleId
                ) VALUES (5, 1, '2026-01-05', NULL, NULL, NULL, 'WEEKLY', 7, 9, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO scheduled_workouts (
                    id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                    activationId, slotId, periodIndex, nominalDate
                ) VALUES (20, '2026-03-04', '2026-03-04', 1, 'Pull', 51, 5, 11, 2, '2026-03-04')
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (
                    id, templateId, templateName, status, workoutDate, startedAt, finishedAt,
                    notes, bodyWeightSource, createdAt, updatedAt, scheduledWorkoutId, clientWorkoutId
                ) VALUES (
                    30, 1, 'Pull', 'COMPLETED', '2026-03-04', 11, 21,
                    'wednesday-note', 'UNKNOWN', 11, 21, 20, '22222222-2222-2222-2222-222222222222'
                )
                """.trimIndent()
            )
            query("PRAGMA wal_checkpoint(FULL)").use { cursor -> cursor.moveToFirst() }
            version = 24
            close()
        }
        helper.close()
    }

    private fun insertOccurrenceFixture(database: WeightDatabase) {
        val db = database.openHelper.writableDatabase
        db.execSQL(
            """
            INSERT INTO workout_templates (id, name, normalizedName, notes, archived, createdAt, updatedAt)
            VALUES (1, 'Pull', 'pull', NULL, 0, 1, 1)
            """.trimIndent()
        )
        db.execSQL(
            "INSERT INTO workout_schedules (id, name, createdAt, updatedAt, deletedAt) VALUES (1, 'Strength', 1, 2, NULL)"
        )
        db.execSQL("INSERT INTO workout_schedule_slots (id, scheduleId, createdAt) VALUES (11, 1, 3)")
        db.execSQL(
            """
            INSERT INTO workout_schedule_activations (
                id, scheduleId, startsOn, plannedEndsOn, stoppedOn, stopReason, cycleMode,
                cycleLengthDays, createdAt, openScheduleId
            ) VALUES (5, 1, '2026-01-05', NULL, NULL, NULL, 'WEEKLY', 7, 9, 1)
            """.trimIndent()
        )
    }

    private suspend fun assertNominalIdentity(database: WeightDatabase) {
        val indexes = scheduledIndexes(database)
        assertTrue(indexes.contains("index_scheduled_workouts_activationId_slotId_nominalDate:1"))
        assertFalse(indexes.any { it.startsWith("index_scheduled_workouts_activationId_slotId_periodIndex:") })
        val activationIndexes = tableIndexes(database, "workout_schedule_activations")
        assertTrue(activationIndexes.contains("index_workout_schedule_activations_openScheduleId:1"))
        database.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO scheduled_workouts (
                id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                activationId, slotId, periodIndex, nominalDate
            ) VALUES (21, '2026-03-06', '2026-03-06', 1, 'Pull', 52, 5, 11, 2, '2026-03-06')
            """.trimIndent()
        )
        val friday = database.scheduledWorkoutDao().getEntity(21)!!
        assertEquals(20L, database.scheduledWorkoutDao().getEntity(20)!!.id)
        assertEquals(2, friday.periodIndex)
        assertEquals("2026-03-06", friday.nominalDate)
        assertEquals(5L, friday.activationId)
        assertEquals(11L, friday.slotId)
        assertConstraint(
            database.openHelper.writableDatabase,
            """
            INSERT INTO scheduled_workouts (
                id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                activationId, slotId, periodIndex, nominalDate
            ) VALUES (22, '2026-03-11', '2026-03-11', 1, 'Pull', 53, 5, 11, 9, '2026-03-04')
            """.trimIndent(),
            "UNIQUE"
        )
        database.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO scheduled_workouts (
                scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                activationId, slotId, periodIndex, nominalDate
            ) VALUES ('2026-04-01', '2026-04-01', NULL, 'Manual A', 60, NULL, NULL, NULL, NULL)
            """.trimIndent()
        )
        database.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO scheduled_workouts (
                scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                activationId, slotId, periodIndex, nominalDate
            ) VALUES ('2026-04-02', '2026-04-02', NULL, 'Manual B', 61, NULL, NULL, NULL, NULL)
            """.trimIndent()
        )
        val manualIds = database.openHelper.readableDatabase.query(
            "SELECT id FROM scheduled_workouts WHERE activationId IS NULL AND slotId IS NULL AND nominalDate IS NULL ORDER BY id"
        ).use { cursor ->
            val ids = mutableListOf<Long>()
            while (cursor.moveToNext()) {
                ids += cursor.getLong(0)
            }
            ids
        }
        assertTrue(manualIds.contains(4L))
        assertTrue(manualIds.size >= 3)
    }

    private fun buildVersion23Database(context: Context, name: String) {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(Version1Callback())
                .build()
        )
        helper.writableDatabase.apply {
            migrationsThrough23().forEach { it.migrate(this) }
            execSQL(
                """
                INSERT INTO scheduled_workouts (
                    id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt, cancelledAt
                ) VALUES (4, '2026-09-12', '2026-09-08', NULL, 'Push', 40, 77)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO workout_sessions (
                    id, templateId, templateName, status, workoutDate, startedAt, finishedAt,
                    notes, bodyWeightSource, createdAt, updatedAt, scheduledWorkoutId, clientWorkoutId
                ) VALUES (
                    8, NULL, 'Push', 'COMPLETED', '2026-09-10', 10, 20,
                    'kept-note', 'UNKNOWN', 10, 20, 4, '11111111-1111-1111-1111-111111111111'
                )
                """.trimIndent()
            )
            query("PRAGMA wal_checkpoint(FULL)").use { cursor -> cursor.moveToFirst() }
            version = 23
            close()
        }
        helper.close()
    }

    private fun migrationsThrough23() = listOf(
        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
        MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
        MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
        MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
        MIGRATION_21_22, MIGRATION_22_23
    )

    private suspend fun assertPreservedManualSchedule(database: WeightDatabase) {
        val scheduled = database.scheduledWorkoutDao().getEntity(4)!!
        assertEquals(4L, scheduled.id)
        assertEquals("2026-09-12", scheduled.scheduledDate)
        assertEquals("2026-09-08", scheduled.originalScheduledDate)
        assertEquals("Push", scheduled.templateName)
        assertNull(scheduled.templateId)
        assertEquals(40L, scheduled.createdAt)
        assertEquals(77L, scheduled.cancelledAt)
        assertNull(scheduled.activationId)
        assertNull(scheduled.slotId)
        assertNull(scheduled.periodIndex)
        assertNull(scheduled.nominalDate)
        assertNull(scheduled.entitlementSuspendedOn)
        val session = database.workoutSessionDao().getById(8)!!
        assertEquals(8L, session.id)
        assertEquals(4L, session.scheduledWorkoutId)
        assertEquals("COMPLETED", session.status)
        assertEquals("kept-note", session.notes)
        assertEquals("11111111-1111-1111-1111-111111111111", session.clientWorkoutId)
    }

    private fun assertScheduleConstraints(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            INSERT INTO workout_templates (id, name, normalizedName, notes, archived, createdAt, updatedAt)
            VALUES (1, 'Push', 'push', NULL, 0, 1, 1)
            """.trimIndent()
        )
        db.execSQL(
            "INSERT INTO workout_schedules (id, name, createdAt, updatedAt, deletedAt) VALUES (1, 'Strength', 1, 2, NULL)"
        )
        db.execSQL(
            "INSERT INTO workout_schedules (id, name, createdAt, updatedAt, deletedAt) VALUES (2, 'Conditioning', 1, 2, NULL)"
        )
        db.execSQL("INSERT INTO workout_schedule_slots (id, scheduleId, createdAt) VALUES (11, 1, 3)")
        assertConstraint(db, "DELETE FROM workout_schedules WHERE id = 1", "FOREIGN KEY")
        db.execSQL("DELETE FROM workout_schedule_slots WHERE id = 11")
        db.execSQL("INSERT INTO workout_schedule_slots (scheduleId, createdAt) VALUES (1, 4)")
        val reused = db.query("SELECT id FROM workout_schedule_slots").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }
        assertEquals(12L, reused)
        assertConstraint(
            db,
            "INSERT INTO workout_schedule_slots (id, scheduleId, createdAt) VALUES (13, 99, 1)",
            "FOREIGN KEY"
        )
        db.execSQL(
            """
            INSERT INTO workout_schedule_revisions (id, scheduleId, effectiveFrom, cycleMode, cycleLengthDays)
            VALUES (3, 1, '2026-01-01', 'WEEKLY', 7)
            """.trimIndent()
        )
        assertConstraint(
            db,
            """
            INSERT INTO workout_schedule_revisions (id, scheduleId, effectiveFrom, cycleMode, cycleLengthDays)
            VALUES (4, 1, '2026-01-01', 'AB', 14)
            """.trimIndent(),
            "UNIQUE"
        )
        db.execSQL("INSERT INTO workout_schedule_slots (id, scheduleId, createdAt) VALUES (11, 1, 5)")
        db.execSQL("INSERT INTO workout_schedule_slots (id, scheduleId, createdAt) VALUES (13, 1, 6)")
        db.execSQL("INSERT INTO workout_schedule_slots (id, scheduleId, createdAt) VALUES (14, 1, 7)")
        db.execSQL(
            """
            INSERT INTO workout_schedule_placements (
                id, revisionId, slotId, dayIndex, position, templateId, templateName
            ) VALUES (4, 3, 11, 2, 0, 1, 'Push')
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO workout_schedule_placements (
                id, revisionId, slotId, dayIndex, position, templateId, templateName
            ) VALUES (5, 3, 13, 2, 1, 1, 'Push')
            """.trimIndent()
        )
        assertConstraint(
            db,
            """
            INSERT INTO workout_schedule_placements (
                id, revisionId, slotId, dayIndex, position, templateId, templateName
            ) VALUES (6, 3, 11, 4, 0, 1, 'Push')
            """.trimIndent(),
            "UNIQUE"
        )
        assertConstraint(
            db,
            """
            INSERT INTO workout_schedule_placements (
                id, revisionId, slotId, dayIndex, position, templateId, templateName
            ) VALUES (7, 3, 13, 2, 1, 1, 'Push')
            """.trimIndent(),
            "UNIQUE"
        )
        assertConstraint(
            db,
            """
            INSERT INTO workout_schedule_placements (
                id, revisionId, slotId, dayIndex, position, templateId, templateName
            ) VALUES (8, 3, 14, 0, 2, 999, 'Missing')
            """.trimIndent(),
            "FOREIGN KEY"
        )
        db.execSQL(
            """
            INSERT INTO workout_schedule_activations (
                id, scheduleId, startsOn, plannedEndsOn, stoppedOn, stopReason, cycleMode,
                cycleLengthDays, createdAt, openScheduleId
            ) VALUES (5, 1, '2026-01-05', NULL, NULL, NULL, 'WEEKLY', 7, 9, 1)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO workout_schedule_activations (
                id, scheduleId, startsOn, plannedEndsOn, stoppedOn, stopReason, cycleMode,
                cycleLengthDays, createdAt, openScheduleId
            ) VALUES (6, 2, '2026-02-01', NULL, NULL, NULL, 'AB', 14, 10, 2)
            """.trimIndent()
        )
        assertConstraint(
            db,
            """
            INSERT INTO workout_schedule_activations (
                id, scheduleId, startsOn, plannedEndsOn, stoppedOn, stopReason, cycleMode,
                cycleLengthDays, createdAt, openScheduleId
            ) VALUES (7, 1, '2026-03-01', NULL, NULL, NULL, 'WEEKLY', 7, 11, 1)
            """.trimIndent(),
            "UNIQUE"
        )
        db.execSQL(
            """
            INSERT INTO workout_schedule_activations (
                id, scheduleId, startsOn, plannedEndsOn, stoppedOn, stopReason, cycleMode,
                cycleLengthDays, createdAt, openScheduleId
            ) VALUES (8, 1, '2025-01-01', NULL, '2025-02-01', 'USER', 'WEEKLY', 7, 12, NULL)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO scheduled_workouts (
                scheduledDate, originalScheduledDate, templateId, templateName, createdAt, cancelledAt,
                activationId, slotId, periodIndex, nominalDate, entitlementSuspendedOn
            ) VALUES (
                '2026-03-04', '2026-03-04', 1, 'Push', 50, NULL,
                NULL, NULL, NULL, NULL, NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO scheduled_workouts (
                id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                activationId, slotId, periodIndex, nominalDate
            ) VALUES (20, '2026-03-04', '2026-03-04', 1, 'Push', 51, 5, 11, 2, '2026-03-04')
            """.trimIndent()
        )
        assertConstraint(
            db,
            """
            INSERT INTO scheduled_workouts (
                id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                activationId, slotId, periodIndex, nominalDate
            ) VALUES (21, '2026-03-11', '2026-03-11', 1, 'Push', 52, 5, 11, 2, '2026-03-11')
            """.trimIndent(),
            "UNIQUE"
        )
        assertConstraint(
            db,
            """
            INSERT INTO scheduled_workouts (
                id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                activationId, slotId, periodIndex, nominalDate
            ) VALUES (22, '2026-03-11', '2026-03-11', 1, 'Push', 53, 99, 11, 0, '2026-03-11')
            """.trimIndent(),
            "FOREIGN KEY"
        )
    }

    private fun assertConstraint(db: SupportSQLiteDatabase, sql: String, expected: String) {
        val message = try {
            db.execSQL(sql)
            null
        } catch (error: Exception) {
            val messages = ArrayList<String>()
            var current: Throwable? = error
            while (current != null && messages.size < 8) {
                current.message?.let { messages += it }
                current = current.cause
            }
            messages.joinToString(" ")
        }
        assertTrue(message, message != null && message.contains(expected, ignoreCase = true))
    }

    private fun openVersion(context: Context, name: String, version: Int): SupportSQLiteOpenHelper {
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
    }

    private fun countRows(db: SupportSQLiteDatabase, table: String): Int {
        db.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            assertTrue(cursor.moveToFirst())
            return cursor.getInt(0)
        }
    }

    private fun indexNames(db: SupportSQLiteDatabase, table: String): List<String> {
        val indexes = mutableListOf<String>()
        db.query("PRAGMA index_list('$table')").use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                if (name.startsWith("sqlite_autoindex")) continue
                indexes += "$name:${cursor.getInt(cursor.getColumnIndexOrThrow("unique"))}"
            }
        }
        return indexes
    }

    private fun foreignKeyTables(db: SupportSQLiteDatabase, table: String): Set<String> {
        val tables = mutableSetOf<String>()
        db.query("PRAGMA foreign_key_list(`$table`)").use { cursor ->
            while (cursor.moveToNext()) {
                tables += cursor.getString(cursor.getColumnIndexOrThrow("table"))
            }
        }
        return tables
    }

    private fun countRows(database: WeightDatabase, table: String): Int {
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            assertTrue(cursor.moveToFirst())
            return cursor.getInt(0)
        }
    }

    private fun foreignKeyTables(database: WeightDatabase, table: String): Set<String> {
        val tables = mutableSetOf<String>()
        database.openHelper.readableDatabase.query("PRAGMA foreign_key_list(`$table`)").use { cursor ->
            while (cursor.moveToNext()) {
                tables += cursor.getString(cursor.getColumnIndexOrThrow("table"))
            }
        }
        return tables
    }

    private class Version1Callback : SupportSQLiteOpenHelper.Callback(1) {
        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `weight_measurements` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `date` TEXT NOT NULL,
                    `weightKg` REAL NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_weight_measurements_date` ON `weight_measurements` (`date`)"
            )
        }

        override fun onUpgrade(
            db: androidx.sqlite.db.SupportSQLiteDatabase,
            oldVersion: Int,
            newVersion: Int
        ) = Unit
    }

    private class Version2Callback : SupportSQLiteOpenHelper.Callback(2) {
        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            Version1Callback().onCreate(db)
            MIGRATION_1_2.migrate(db)
        }

        override fun onUpgrade(
            db: androidx.sqlite.db.SupportSQLiteDatabase,
            oldVersion: Int,
            newVersion: Int
        ) = Unit
    }

    private class Version3Callback : SupportSQLiteOpenHelper.Callback(3) {
        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            Version2Callback().onCreate(db)
            MIGRATION_2_3.migrate(db)
        }

        override fun onUpgrade(
            db: androidx.sqlite.db.SupportSQLiteDatabase,
            oldVersion: Int,
            newVersion: Int
        ) = Unit
    }

    private class Version4Callback : SupportSQLiteOpenHelper.Callback(4) {
        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            Version3Callback().onCreate(db)
            MIGRATION_3_4.migrate(db)
        }

        override fun onUpgrade(
            db: androidx.sqlite.db.SupportSQLiteDatabase,
            oldVersion: Int,
            newVersion: Int
        ) = Unit
    }

    private class Version5Callback : SupportSQLiteOpenHelper.Callback(5) {
        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            Version4Callback().onCreate(db)
            MIGRATION_4_5.migrate(db)
        }

        override fun onUpgrade(
            db: androidx.sqlite.db.SupportSQLiteDatabase,
            oldVersion: Int,
            newVersion: Int
        ) = Unit
    }

    private class Version6Callback : SupportSQLiteOpenHelper.Callback(6) {
        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            Version5Callback().onCreate(db)
            MIGRATION_5_6.migrate(db)
        }

        override fun onUpgrade(
            db: androidx.sqlite.db.SupportSQLiteDatabase,
            oldVersion: Int,
            newVersion: Int
        ) = Unit
    }

    private companion object {
        const val TEST_DB = "weight-migration-test.db"
        const val V2_DB = "weight-migration-v2.db"
        const val V3_DB = "weight-migration-v3.db"
        const val V4_DB = "weight-migration-v4.db"
        const val V5_DB = "weight-migration-v5.db"
        const val V6_DB = "weight-migration-v6.db"
        const val FRESH_DB = "weight-fresh-v7.db"
        const val MIGRATED_DB = "weight-migrated-v7.db"
        const val CURRENT_V7_REOPEN_DB = "weight-current-v7-reopen.db"

        fun sessionColumns(database: WeightDatabase): List<String> {
            return tableColumns(database, "workout_sessions")
        }

        fun scheduledColumns(database: WeightDatabase): List<String> {
            return tableColumns(database, "scheduled_workouts")
        }

        fun tableColumns(database: WeightDatabase, table: String): List<String> {
            val cursor = database.openHelper.readableDatabase.query("PRAGMA table_info('$table')")
            val columns = mutableListOf<String>()
            while (cursor.moveToNext()) {
                columns += listOf(
                    cursor.getString(cursor.getColumnIndexOrThrow("name")),
                    cursor.getString(cursor.getColumnIndexOrThrow("type")),
                    cursor.getInt(cursor.getColumnIndexOrThrow("notnull")).toString(),
                    cursor.getInt(cursor.getColumnIndexOrThrow("pk")).toString()
                ).joinToString(":")
            }
            cursor.close()
            return columns
        }

        fun sessionIndexes(database: WeightDatabase): List<String> {
            return tableIndexes(database, "workout_sessions")
        }

        fun scheduledIndexes(database: WeightDatabase): List<String> {
            return tableIndexes(database, "scheduled_workouts")
        }

        fun tableIndexes(database: WeightDatabase, table: String): List<String> {
            val cursor = database.openHelper.readableDatabase.query("PRAGMA index_list('$table')")
            val indexes = mutableListOf<String>()
            while (cursor.moveToNext()) {
                val name = cursor.getString(cursor.getColumnIndexOrThrow("name"))
                if (name.startsWith("sqlite_autoindex")) {
                    continue
                }
                indexes += "$name:${cursor.getInt(cursor.getColumnIndexOrThrow("unique"))}"
            }
            cursor.close()
            return indexes.sorted()
        }
    }
}
