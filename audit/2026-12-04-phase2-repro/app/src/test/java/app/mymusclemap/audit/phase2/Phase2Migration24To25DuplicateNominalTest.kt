package app.mymusclemap.audit.phase2

import android.content.Context
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.local.MIGRATION_24_25
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * PHASE-2 REPRO. Migration 24→25 replaces the unique index on
 * (activationId, slotId, periodIndex) with (activationId, slotId, nominalDate).
 * Two rows that share a nominal identity under different periodIndex values make
 * CREATE UNIQUE INDEX fail and abort the upgrade.
 */
@RunWith(RobolectricTestRunner::class)
class Phase2Migration24To25DuplicateNominalTest {
    @Test
    fun duplicateNominalIdentityFailsMigration24To25() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "phase2-migration-24-25.db"
        context.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(24) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE scheduled_workouts (
                                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                scheduledDate TEXT NOT NULL,
                                originalScheduledDate TEXT NOT NULL,
                                templateId INTEGER,
                                templateName TEXT NOT NULL,
                                createdAt INTEGER NOT NULL,
                                cancelledAt INTEGER,
                                activationId INTEGER,
                                slotId INTEGER,
                                periodIndex INTEGER,
                                nominalDate TEXT,
                                entitlementSuspendedOn TEXT
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE UNIQUE INDEX index_scheduled_workouts_activationId_slotId_periodIndex
                            ON scheduled_workouts (activationId, slotId, periodIndex)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) = Unit
                })
                .build()
        )
        helper.writableDatabase.use { db ->
            db.execSQL(
                """
                INSERT INTO scheduled_workouts
                (id, scheduledDate, originalScheduledDate, templateId, templateName, createdAt,
                 activationId, slotId, periodIndex, nominalDate, cancelledAt, entitlementSuspendedOn)
                VALUES
                (1, '2026-03-05', '2026-03-05', 1, 'Pull', 1, 5, 11, 0, '2026-03-05', NULL, NULL),
                (2, '2026-03-12', '2026-03-05', 1, 'Pull', 2, 5, 11, 1, '2026-03-05', NULL, NULL)
                """.trimIndent()
            )
            var failed = false
            try {
                MIGRATION_24_25.migrate(db)
            } catch (_: Exception) {
                failed = true
            }
            assertTrue(
                "duplicate (activationId, slotId, nominalDate) must fail CREATE UNIQUE INDEX in 24→25",
                failed
            )
        }
    }
}
