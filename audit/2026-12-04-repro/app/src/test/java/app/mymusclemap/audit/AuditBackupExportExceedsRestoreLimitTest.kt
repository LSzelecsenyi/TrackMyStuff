package app.mymusclemap.audit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.appbackup.AppBackupErrorCode
import app.mymusclemap.data.appbackup.AppBackupFormat
import app.mymusclemap.data.appbackup.AppBackupJson
import app.mymusclemap.data.appbackup.AppBackupRestoreResult
import app.mymusclemap.data.appbackup.AppBackupSource
import app.mymusclemap.data.appbackup.AppBackupWriteResult
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.progress.ProgressPhotoStore
import app.mymusclemap.data.repository.AppBackupRepository
import app.mymusclemap.dev.DemoTrainingHistoryGenerator
import app.mymusclemap.data.preferences.ThemePreferences
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * AUDIT REPRO. exportArchive writes data.json of any size and reports Written, while restore
 * rejects data.json above MAX_UTF8_BYTES. A long history therefore exports an unrestorable file.
 */
@RunWith(RobolectricTestRunner::class)
class AuditBackupExportExceedsRestoreLimitTest {
    private lateinit var source: WeightDatabase
    private lateinit var target: WeightDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        source = Room.inMemoryDatabaseBuilder(context, WeightDatabase::class.java).allowMainThreadQueries().build()
        target = Room.inMemoryDatabaseBuilder(context, WeightDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        source.close()
        target.close()
    }

    @Test
    fun longHistoryExportsSuccessfullyButCannotBeRestored() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = ThemePreferences(context)
        val demo = DemoTrainingHistoryGenerator.generate().tables
        val perCopy = 1_000_000L
        val copies = 4
        val sessions = (0 until copies).flatMap { k ->
            demo.workoutSessions.map {
                it.copy(
                    id = it.id + k * perCopy,
                    clientWorkoutId = "${it.clientWorkoutId}-$k",
                    importFingerprint = it.importFingerprint?.let { f -> "$f-$k" },
                    scheduledWorkoutId = if (k == 0) it.scheduledWorkoutId else null
                )
            }
        }
        val exercises = (0 until copies).flatMap { k ->
            demo.workoutSessionExercises.map { it.copy(id = it.id + k * perCopy, sessionId = it.sessionId + k * perCopy) }
        }
        val muscles = (0 until copies).flatMap { k ->
            demo.workoutSessionExerciseMuscles.map { it.copy(sessionExerciseId = it.sessionExerciseId + k * perCopy) }
        }
        val sets = (0 until copies).flatMap { k ->
            demo.workoutSessionSets.map {
                it.copy(id = it.id + k * perCopy, sessionExerciseId = it.sessionExerciseId + k * perCopy)
            }
        }
        source.appBackupDao().replaceAll(
            demo.copy(
                workoutSessions = sessions,
                workoutSessionExercises = exercises,
                workoutSessionExerciseMuscles = muscles,
                workoutSessionSets = sets
            )
        )

        val sourcePhotos = ProgressPhotoStore(File(context.filesDir, "audit_photos_source"))
        val exported = ByteArrayOutputStream()
        val write = AppBackupRepository(source, preferences, progressPhotoStore = sourcePhotos)
            .exportArchive(AppBackupSource("app.mymusclemap", "audit"), exported)
        assertEquals(AppBackupWriteResult.Written(0), write)

        val dataBytes = AppBackupJson.encode(
            app.mymusclemap.data.appbackup.AppBackupSnapshot(
                formatVersion = AppBackupFormat.FORMAT_VERSION,
                schemaVersion = AppBackupFormat.ARCHIVE_SCHEDULE_SCHEMA_VERSION,
                exportedAt = java.time.Instant.EPOCH,
                source = null,
                tables = source.appBackupDao().loadTables(),
                settings = emptyMap()
            )
        ).toByteArray(Charsets.UTF_8).size
        println("AUDIT sessions=${sessions.size} data.json~=$dataBytes bytes, per session ~= ${dataBytes / sessions.size}")
        assertTrue(dataBytes > AppBackupFormat.MAX_UTF8_BYTES)

        val targetPhotos = ProgressPhotoStore(File(context.filesDir, "audit_photos_target"))
        val restored = AppBackupRepository(target, preferences, progressPhotoStore = targetPhotos)
            .restore(ByteArrayInputStream(exported.toByteArray()))
        assertTrue("restore result: $restored", restored is AppBackupRestoreResult.Invalid)
        assertEquals(
            AppBackupErrorCode.FileTooLarge,
            (restored as AppBackupRestoreResult.Invalid).errors.single().code
        )
    }
}
