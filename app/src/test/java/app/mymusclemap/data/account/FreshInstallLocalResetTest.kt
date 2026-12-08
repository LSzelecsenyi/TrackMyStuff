package app.mymusclemap.data.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.auth.EncryptedFileStrictSessionStore
import app.mymusclemap.data.local.AccountDatabaseLocation
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.data.preferences.ThemePreferences
import app.mymusclemap.data.repository.ExerciseRepository
import app.mymusclemap.data.repository.FirstRunCoordinator
import app.mymusclemap.data.repository.FirstRunDecision
import app.mymusclemap.domain.exercise.StarterCatalog
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class FreshInstallLocalResetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun fullResetRemovesPlans() = runTest {
        val userId = UUID.randomUUID().toString()
        val database = openAccount(userId)
        database.workoutTemplateDao().insertTemplate(
            WorkoutTemplateEntity(
                name = "Push",
                normalizedName = "push",
                notes = null,
                archived = false,
                createdAt = 1L,
                updatedAt = 1L
            )
        )
        database.schedulingDao().insertSchedule(
            WorkoutScheduleEntity(name = "Week", createdAt = 1L, updatedAt = 1L)
        )
        database.scheduledWorkoutDao().insert(
            ScheduledWorkoutEntity(
                scheduledDate = "2026-12-08",
                originalScheduledDate = "2026-12-08",
                templateId = null,
                templateName = "Push",
                createdAt = 1L
            )
        )
        assertEquals(1, database.workoutTemplateDao().countAll())
        assertEquals(1, tableCount(database, "workout_schedules"))
        assertEquals(1, tableCount(database, "scheduled_workouts"))
        database.close()

        val reset = FounderTestAccountReset(context)
        assertTrue(reset.apply(FounderTestResetMode.FounderOnly, userId))
        assertTrue(accountFile(userId).exists())
        val kept = openAccount(userId)
        try {
            assertEquals(1, kept.workoutTemplateDao().countAll())
            assertEquals(1, tableCount(kept, "workout_schedules"))
            assertEquals(1, tableCount(kept, "scheduled_workouts"))
        } finally {
            kept.close()
        }

        writeIdentity(userId)
        writeUserState(userId)
        assertTrue(reset.apply(FounderTestResetMode.FullReset, userId))

        assertTrue(File(context.noBackupFilesDir, EncryptedFileStrictSessionStore.FILE_NAME).exists())
        assertEquals(userId, File(context.noBackupFilesDir, "active_account.txt").readText())
        assertTrue(File(context.noBackupFilesDir, "verified_account.json").exists())
        assertFalse(File(context.noBackupFilesDir, "legacy_claim.txt").exists())
        assertFalse(accountFile(userId).exists())
        assertFalse(context.getDatabasePath("account_$userId.db").exists())
        assertFalse(context.getDatabasePath(AccountDatabaseLocation.LEGACY_UNCLAIMED_NAME).exists())
        assertFalse(File(context.filesDir, "datastore/onboarding_$userId.preferences_pb").exists())
        assertFalse(File(context.filesDir, "datastore/weight_tracker_settings.preferences_pb").exists())
        assertFalse(File(context.filesDir, "datastore/founder_workout_outbox.preferences_pb").exists())
        assertFalse(File(context.filesDir, "progress_photos_$userId").exists())
        assertFalse(File(context.applicationInfo.dataDir, "shared_prefs/debug.xml").exists())
        assertFalse(File(context.cacheDir, "exported-backup.zip").exists())

        val reopened = openAccount(userId)
        assertEquals(0, reopened.workoutTemplateDao().countAll())
        assertEquals(0, tableCount(reopened, "workout_schedules"))
        assertEquals(0, tableCount(reopened, "scheduled_workouts"))
        val preferences = ThemePreferences(context)
        preferences.clearOnboardingProgress()
        val coordinator = FirstRunCoordinator(
            reopened,
            ExerciseRepository(
                dao = reopened.exerciseDao(),
                clock = Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC)
            ),
            preferences
        )
        assertEquals(FirstRunDecision.ShowOnboarding, coordinator.prepare())
        assertEquals(StarterCatalog.drafts.size, reopened.exerciseDao().countAll())
        assertEquals(0, reopened.workoutTemplateDao().countAll())
        assertEquals(0, tableCount(reopened, "workout_schedules"))
        assertEquals(0, tableCount(reopened, "scheduled_workouts"))
        reopened.close()
    }

    @Test
    fun fullResetRejectsAnInvalidUserWithoutDeletingTheIdentity() {
        writeIdentity(UUID.randomUUID().toString())
        val reset = FounderTestAccountReset(context)
        assertFalse(reset.apply(FounderTestResetMode.FullReset, "not-a-user"))
        assertFalse(reset.apply(FounderTestResetMode.FounderOnly, "../other"))
        assertTrue(File(context.noBackupFilesDir, EncryptedFileStrictSessionStore.FILE_NAME).exists())
    }

    @Test
    fun founderOnlyRequiresAnApplicationAndFullResetAllowsAFreshAccount() {
        assertTrue(founderResetAcceptsApplicationCount(FounderTestResetMode.FounderOnly, 1))
        assertFalse(founderResetAcceptsApplicationCount(FounderTestResetMode.FounderOnly, 0))
        assertFalse(founderResetAcceptsApplicationCount(FounderTestResetMode.FounderOnly, 2))
        assertTrue(founderResetAcceptsApplicationCount(FounderTestResetMode.FullReset, 0))
        assertTrue(founderResetAcceptsApplicationCount(FounderTestResetMode.FullReset, 1))
        assertFalse(founderResetAcceptsApplicationCount(FounderTestResetMode.FullReset, 2))
    }

    private fun openAccount(userId: String): WeightDatabase {
        return WeightDatabase.create(
            context,
            "account_$userId.db",
            allowMainThreadQueries = true
        )
    }

    private fun accountFile(userId: String): File {
        return AccountDatabaseLocation.accountFile(context, "account_$userId.db")
    }

    private fun writeIdentity(userId: String) {
        val root = context.noBackupFilesDir
        root.mkdirs()
        File(root, EncryptedFileStrictSessionStore.FILE_NAME).writeBytes(byteArrayOf(1, 2, 3))
        File(root, "active_account.txt").writeText(userId)
        File(root, "verified_account.json").writeText("""{"userId":"$userId"}""")
        File(root, "legacy_claim.txt").writeText("claim")
    }

    private fun writeUserState(userId: String) {
        val datastore = File(context.filesDir, "datastore")
        datastore.mkdirs()
        File(datastore, "onboarding_$userId.preferences_pb").writeText("onboarding")
        File(datastore, "weight_tracker_settings.preferences_pb").writeText("theme")
        File(datastore, "founder_workout_outbox.preferences_pb").writeText("outbox")
        File(context.filesDir, "progress_photos_$userId").apply {
            mkdirs()
            File(this, "photo.jpg").writeText("photo")
        }
        context.getDatabasePath(AccountDatabaseLocation.LEGACY_UNCLAIMED_NAME).apply {
            parentFile?.mkdirs()
            writeText("legacy")
        }
        File(context.applicationInfo.dataDir, "shared_prefs").mkdirs()
        File(context.applicationInfo.dataDir, "shared_prefs/debug.xml").writeText("prefs")
        File(context.cacheDir, "exported-backup.zip").writeText("zip")
    }

    private fun tableCount(database: WeightDatabase, table: String): Int {
        database.query("SELECT COUNT(*) FROM $table", null).use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0)
        }
    }
}
