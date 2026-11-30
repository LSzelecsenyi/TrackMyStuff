package app.mymusclemap.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.mymusclemap.domain.exercise.StarterCatalog

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `exercises` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `normalizedName` TEXT NOT NULL,
                `category` TEXT NOT NULL,
                `movementPattern` TEXT NOT NULL,
                `measurementType` TEXT NOT NULL,
                `resistanceBasis` TEXT NOT NULL,
                `weightInterpretation` TEXT NOT NULL,
                `notes` TEXT,
                `archived` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_exercises_normalizedName` ON `exercises` (`normalizedName`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_exercises_archived` ON `exercises` (`archived`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_exercises_category` ON `exercises` (`category`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_exercises_movementPattern` ON `exercises` (`movementPattern`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `exercise_muscles` (
                `exerciseId` INTEGER NOT NULL,
                `muscleGroup` TEXT NOT NULL,
                `role` TEXT NOT NULL,
                PRIMARY KEY(`exerciseId`, `muscleGroup`),
                FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_exercise_muscles_exerciseId` ON `exercise_muscles` (`exerciseId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_exercise_muscles_muscleGroup` ON `exercise_muscles` (`muscleGroup`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_exercise_muscles_role` ON `exercise_muscles` (`role`)"
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_templates` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `normalizedName` TEXT NOT NULL,
                `notes` TEXT,
                `archived` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_templates_normalizedName` ON `workout_templates` (`normalizedName`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_templates_archived` ON `workout_templates` (`archived`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_template_exercises` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `templateId` INTEGER NOT NULL,
                `exerciseId` INTEGER NOT NULL,
                `position` INTEGER NOT NULL,
                `notes` TEXT,
                `createdAt` INTEGER NOT NULL,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_template_exercises_templateId_position` ON `workout_template_exercises` (`templateId`, `position`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_template_exercises_templateId` ON `workout_template_exercises` (`templateId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_template_exercises_exerciseId` ON `workout_template_exercises` (`exerciseId`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_template_sets` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `templateExerciseId` INTEGER NOT NULL,
                `position` INTEGER NOT NULL,
                `minReps` INTEGER,
                `maxReps` INTEGER,
                `loadKind` TEXT NOT NULL,
                `weightKg` REAL,
                `durationSeconds` INTEGER,
                `distanceMeters` REAL,
                FOREIGN KEY(`templateExerciseId`) REFERENCES `workout_template_exercises`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_template_sets_templateExerciseId_position` ON `workout_template_sets` (`templateExerciseId`, `position`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_template_sets_templateExerciseId` ON `workout_template_sets` (`templateExerciseId`)"
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `templateId` INTEGER NOT NULL,
                `templateName` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `workoutDate` TEXT NOT NULL,
                `startedAt` INTEGER NOT NULL,
                `finishedAt` INTEGER,
                `abandonedAt` INTEGER,
                `notes` TEXT,
                `bodyWeightKg` REAL,
                `bodyWeightSource` TEXT NOT NULL,
                `bodyWeightSourceDate` TEXT,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `activeLock` INTEGER,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_activeLock` ON `workout_sessions` (`activeLock`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_status` ON `workout_sessions` (`status`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_templateId` ON `workout_sessions` (`templateId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_workoutDate` ON `workout_sessions` (`workoutDate`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_session_exercises` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionId` INTEGER NOT NULL,
                `exerciseId` INTEGER NOT NULL,
                `position` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                `category` TEXT NOT NULL,
                `movementPattern` TEXT NOT NULL,
                `measurementType` TEXT NOT NULL,
                `resistanceBasis` TEXT NOT NULL,
                `weightInterpretation` TEXT NOT NULL,
                `primaryMuscle` TEXT NOT NULL,
                `notes` TEXT,
                FOREIGN KEY(`sessionId`) REFERENCES `workout_sessions`(`id`) ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(`exerciseId`) REFERENCES `exercises`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_session_exercises_sessionId_position` ON `workout_session_exercises` (`sessionId`, `position`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_session_exercises_sessionId` ON `workout_session_exercises` (`sessionId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_session_exercises_exerciseId` ON `workout_session_exercises` (`exerciseId`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_session_exercise_muscles` (
                `sessionExerciseId` INTEGER NOT NULL,
                `muscleGroup` TEXT NOT NULL,
                `role` TEXT NOT NULL,
                PRIMARY KEY(`sessionExerciseId`, `muscleGroup`),
                FOREIGN KEY(`sessionExerciseId`) REFERENCES `workout_session_exercises`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_session_exercise_muscles_sessionExerciseId` ON `workout_session_exercise_muscles` (`sessionExerciseId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_session_exercise_muscles_muscleGroup` ON `workout_session_exercise_muscles` (`muscleGroup`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_session_sets` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionExerciseId` INTEGER NOT NULL,
                `position` INTEGER NOT NULL,
                `plannedMinReps` INTEGER,
                `plannedMaxReps` INTEGER,
                `plannedLoadKind` TEXT NOT NULL,
                `plannedWeightKg` REAL,
                `plannedDurationSeconds` INTEGER,
                `plannedDistanceMeters` REAL,
                `actualReps` INTEGER,
                `actualLoadKind` TEXT,
                `actualWeightKg` REAL,
                `actualDurationSeconds` INTEGER,
                `actualDistanceMeters` REAL,
                `status` TEXT NOT NULL,
                `completedAt` INTEGER,
                `addedDuringWorkout` INTEGER NOT NULL,
                FOREIGN KEY(`sessionExerciseId`) REFERENCES `workout_session_exercises`(`id`) ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_session_sets_sessionExerciseId_position` ON `workout_session_sets` (`sessionExerciseId`, `position`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_session_sets_sessionExerciseId` ON `workout_session_sets` (`sessionExerciseId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_session_sets_status` ON `workout_session_sets` (`status`)"
        )
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_sessions_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `templateId` INTEGER,
                `templateName` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `workoutDate` TEXT NOT NULL,
                `startedAt` INTEGER NOT NULL,
                `finishedAt` INTEGER,
                `abandonedAt` INTEGER,
                `notes` TEXT,
                `bodyWeightKg` REAL,
                `bodyWeightSource` TEXT NOT NULL,
                `bodyWeightSourceDate` TEXT,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `activeLock` INTEGER,
                `importFingerprint` TEXT,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `workout_sessions_new` (
                `id`, `templateId`, `templateName`, `status`, `workoutDate`, `startedAt`, `finishedAt`,
                `abandonedAt`, `notes`, `bodyWeightKg`, `bodyWeightSource`, `bodyWeightSourceDate`,
                `createdAt`, `updatedAt`, `activeLock`, `importFingerprint`
            )
            SELECT
                `id`, `templateId`, `templateName`, `status`, `workoutDate`, `startedAt`, `finishedAt`,
                `abandonedAt`, `notes`, `bodyWeightKg`, `bodyWeightSource`, `bodyWeightSourceDate`,
                `createdAt`, `updatedAt`, `activeLock`, NULL
            FROM `workout_sessions`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `workout_sessions`")
        db.execSQL("ALTER TABLE `workout_sessions_new` RENAME TO `workout_sessions`")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_activeLock` ON `workout_sessions` (`activeLock`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_status` ON `workout_sessions` (`status`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_templateId` ON `workout_sessions` (`templateId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_workoutDate` ON `workout_sessions` (`workoutDate`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_importFingerprint` ON `workout_sessions` (`importFingerprint`)"
        )
        db.execSQL(
            """
            UPDATE sqlite_sequence
            SET seq = (SELECT IFNULL(MAX(id), 0) FROM `workout_sessions`)
            WHERE name = 'workout_sessions'
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO sqlite_sequence(name, seq)
            SELECT 'workout_sessions', IFNULL(MAX(id), 0) FROM `workout_sessions`
            WHERE NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'workout_sessions')
              AND EXISTS (SELECT 1 FROM `workout_sessions`)
            """.trimIndent()
        )
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `scheduled_workouts` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `scheduledDate` TEXT NOT NULL,
                `templateId` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_scheduled_workouts_scheduledDate_templateId` ON `scheduled_workouts` (`scheduledDate`, `templateId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_scheduledDate` ON `scheduled_workouts` (`scheduledDate`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_templateId` ON `scheduled_workouts` (`templateId`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_sessions_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `templateId` INTEGER,
                `templateName` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `workoutDate` TEXT NOT NULL,
                `startedAt` INTEGER NOT NULL,
                `finishedAt` INTEGER,
                `abandonedAt` INTEGER,
                `notes` TEXT,
                `bodyWeightKg` REAL,
                `bodyWeightSource` TEXT NOT NULL,
                `bodyWeightSourceDate` TEXT,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `activeLock` INTEGER,
                `importFingerprint` TEXT,
                `scheduledWorkoutId` INTEGER,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT,
                FOREIGN KEY(`scheduledWorkoutId`) REFERENCES `scheduled_workouts`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `workout_sessions_new` (
                `id`, `templateId`, `templateName`, `status`, `workoutDate`, `startedAt`, `finishedAt`,
                `abandonedAt`, `notes`, `bodyWeightKg`, `bodyWeightSource`, `bodyWeightSourceDate`,
                `createdAt`, `updatedAt`, `activeLock`, `importFingerprint`, `scheduledWorkoutId`
            )
            SELECT
                `id`, `templateId`, `templateName`, `status`, `workoutDate`, `startedAt`, `finishedAt`,
                `abandonedAt`, `notes`, `bodyWeightKg`, `bodyWeightSource`, `bodyWeightSourceDate`,
                `createdAt`, `updatedAt`, `activeLock`, `importFingerprint`, NULL
            FROM `workout_sessions`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `workout_sessions`")
        db.execSQL("ALTER TABLE `workout_sessions_new` RENAME TO `workout_sessions`")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_activeLock` ON `workout_sessions` (`activeLock`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_status` ON `workout_sessions` (`status`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_templateId` ON `workout_sessions` (`templateId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_workoutDate` ON `workout_sessions` (`workoutDate`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_importFingerprint` ON `workout_sessions` (`importFingerprint`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_scheduledWorkoutId` ON `workout_sessions` (`scheduledWorkoutId`)"
        )
        db.execSQL(
            """
            UPDATE sqlite_sequence
            SET seq = (SELECT IFNULL(MAX(id), 0) FROM `workout_sessions`)
            WHERE name = 'workout_sessions'
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO sqlite_sequence(name, seq)
            SELECT 'workout_sessions', IFNULL(MAX(id), 0) FROM `workout_sessions`
            WHERE NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'workout_sessions')
              AND EXISTS (SELECT 1 FROM `workout_sessions`)
            """.trimIndent()
        )
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `scheduled_workouts_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `scheduledDate` TEXT NOT NULL,
                `originalScheduledDate` TEXT NOT NULL,
                `templateId` INTEGER,
                `templateName` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `cancelledAt` INTEGER,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE SET NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `scheduled_workouts_new` (
                `id`, `scheduledDate`, `originalScheduledDate`, `templateId`, `templateName`, `createdAt`, `cancelledAt`
            )
            SELECT
                sw.`id`,
                sw.`scheduledDate`,
                sw.`scheduledDate`,
                sw.`templateId`,
                t.`name`,
                sw.`createdAt`,
                NULL
            FROM `scheduled_workouts` sw
            INNER JOIN `workout_templates` t ON t.`id` = sw.`templateId`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `scheduled_workouts`")
        db.execSQL("ALTER TABLE `scheduled_workouts_new` RENAME TO `scheduled_workouts`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_scheduledDate` ON `scheduled_workouts` (`scheduledDate`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_templateId` ON `scheduled_workouts` (`templateId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_cancelledAt` ON `scheduled_workouts` (`cancelledAt`)"
        )
        db.execSQL(
            """
            UPDATE sqlite_sequence
            SET seq = (SELECT IFNULL(MAX(id), 0) FROM `scheduled_workouts`)
            WHERE name = 'scheduled_workouts'
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO sqlite_sequence(name, seq)
            SELECT 'scheduled_workouts', IFNULL(MAX(id), 0) FROM `scheduled_workouts`
            WHERE NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'scheduled_workouts')
              AND EXISTS (SELECT 1 FROM `scheduled_workouts`)
            """.trimIndent()
        )
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `body_measurements` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `type` TEXT NOT NULL,
                `date` TEXT NOT NULL,
                `value` REAL NOT NULL,
                `source` TEXT NOT NULL DEFAULT 'MANUAL',
                `externalId` TEXT,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_body_measurements_type_date` ON `body_measurements` (`type`, `date`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_body_measurements_source_externalId` ON `body_measurements` (`source`, `externalId`)"
        )
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `progress_photos` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `date` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_progress_photos_fileName` ON `progress_photos` (`fileName`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_progress_photos_date_id` ON `progress_photos` (`date`, `id`)"
        )
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `weekly_workout_goals` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `effectiveWeekStart` TEXT NOT NULL,
                `workoutsPerWeek` INTEGER,
                `graceWeek` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_weekly_workout_goals_effectiveWeekStart` ON `weekly_workout_goals` (`effectiveWeekStart`)"
        )
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workout_session_sets ADD COLUMN draftPayload TEXT")
    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE exercises ADD COLUMN custom INTEGER NOT NULL DEFAULT 1")
        val starterNames = StarterCatalog.normalizedNames.toTypedArray()
        if (starterNames.isEmpty()) {
            return
        }
        val placeholders = starterNames.joinToString(",") { "?" }
        db.execSQL(
            "UPDATE exercises SET custom = 0 WHERE normalizedName IN ($placeholders)",
            starterNames
        )
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("PRAGMA foreign_keys=OFF")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_sessions_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `templateId` INTEGER,
                `templateName` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `workoutDate` TEXT NOT NULL,
                `startedAt` INTEGER NOT NULL,
                `finishedAt` INTEGER,
                `abandonedAt` INTEGER,
                `notes` TEXT,
                `bodyWeightKg` REAL,
                `bodyWeightSource` TEXT NOT NULL,
                `bodyWeightSourceDate` TEXT,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `activeLock` INTEGER,
                `importFingerprint` TEXT,
                `scheduledWorkoutId` INTEGER,
                `clientWorkoutId` TEXT NOT NULL,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT,
                FOREIGN KEY(`scheduledWorkoutId`) REFERENCES `scheduled_workouts`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        data class ExistingSession(
            val id: Long,
            val templateId: Long?,
            val templateName: String,
            val status: String,
            val workoutDate: String,
            val startedAt: Long,
            val finishedAt: Long?,
            val abandonedAt: Long?,
            val notes: String?,
            val bodyWeightKg: Double?,
            val bodyWeightSource: String,
            val bodyWeightSourceDate: String?,
            val createdAt: Long,
            val updatedAt: Long,
            val activeLock: Long?,
            val importFingerprint: String?,
            val scheduledWorkoutId: Long?
        )
        val existing = mutableListOf<ExistingSession>()
        val cursor = db.query(
            """
            SELECT `id`, `templateId`, `templateName`, `status`, `workoutDate`, `startedAt`, `finishedAt`,
                `abandonedAt`, `notes`, `bodyWeightKg`, `bodyWeightSource`, `bodyWeightSourceDate`,
                `createdAt`, `updatedAt`, `activeLock`, `importFingerprint`, `scheduledWorkoutId`
            FROM `workout_sessions`
            """.trimIndent()
        )
        while (cursor.moveToNext()) {
            existing += ExistingSession(
                id = cursor.getLong(0),
                templateId = cursor.nullableLong(1),
                templateName = cursor.getString(2),
                status = cursor.getString(3),
                workoutDate = cursor.getString(4),
                startedAt = cursor.getLong(5),
                finishedAt = cursor.nullableLong(6),
                abandonedAt = cursor.nullableLong(7),
                notes = cursor.nullableString(8),
                bodyWeightKg = cursor.nullableDouble(9),
                bodyWeightSource = cursor.getString(10),
                bodyWeightSourceDate = cursor.nullableString(11),
                createdAt = cursor.getLong(12),
                updatedAt = cursor.getLong(13),
                activeLock = cursor.nullableLong(14),
                importFingerprint = cursor.nullableString(15),
                scheduledWorkoutId = cursor.nullableLong(16)
            )
        }
        cursor.close()
        existing.forEach { row ->
            db.execSQL(
                """
                INSERT INTO `workout_sessions_new` (
                    `id`, `templateId`, `templateName`, `status`, `workoutDate`, `startedAt`, `finishedAt`,
                    `abandonedAt`, `notes`, `bodyWeightKg`, `bodyWeightSource`, `bodyWeightSourceDate`,
                    `createdAt`, `updatedAt`, `activeLock`, `importFingerprint`, `scheduledWorkoutId`,
                    `clientWorkoutId`
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    row.id,
                    row.templateId,
                    row.templateName,
                    row.status,
                    row.workoutDate,
                    row.startedAt,
                    row.finishedAt,
                    row.abandonedAt,
                    row.notes,
                    row.bodyWeightKg,
                    row.bodyWeightSource,
                    row.bodyWeightSourceDate,
                    row.createdAt,
                    row.updatedAt,
                    row.activeLock,
                    row.importFingerprint,
                    row.scheduledWorkoutId,
                    java.util.UUID.randomUUID().toString()
                )
            )
        }
        db.execSQL("DROP TABLE `workout_sessions`")
        db.execSQL("ALTER TABLE `workout_sessions_new` RENAME TO `workout_sessions`")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_activeLock` ON `workout_sessions` (`activeLock`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_status` ON `workout_sessions` (`status`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_templateId` ON `workout_sessions` (`templateId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_workoutDate` ON `workout_sessions` (`workoutDate`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_importFingerprint` ON `workout_sessions` (`importFingerprint`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_scheduledWorkoutId` ON `workout_sessions` (`scheduledWorkoutId`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_sessions_clientWorkoutId` ON `workout_sessions` (`clientWorkoutId`)"
        )
        db.execSQL(
            """
            UPDATE sqlite_sequence
            SET seq = (SELECT IFNULL(MAX(id), 0) FROM `workout_sessions`)
            WHERE name = 'workout_sessions'
            """.trimIndent()
        )
        db.execSQL("PRAGMA foreign_keys=ON")
    }

    private fun android.database.Cursor.nullableLong(index: Int): Long? {
        return if (isNull(index)) null else getLong(index)
    }

    private fun android.database.Cursor.nullableString(index: Int): String? {
        return if (isNull(index)) null else getString(index)
    }

    private fun android.database.Cursor.nullableDouble(index: Int): Double? {
        return if (isNull(index)) null else getDouble(index)
    }
}

val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `target_weight_goals` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `targetKg` REAL NOT NULL,
                `baselineKg` REAL,
                `direction` TEXT,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `retiredAt` INTEGER
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `progress_photos` ADD COLUMN `sourceUri` TEXT")
        db.execSQL("ALTER TABLE `progress_photos` ADD COLUMN `sourceFingerprint` TEXT")
    }
}

val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `workout_session_exercises` ADD COLUMN `addedDuringWorkout` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

/**
 * Stores the plan exercise and set ids copied at session start, plus a guard that
 * a completed workout's approved plan update runs once. Existing rows stay null / 0.
 * Null source ids are not backfilled.
 */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `workout_session_exercises` ADD COLUMN `sourceTemplateExerciseId` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_session_sets` ADD COLUMN `sourceTemplateSetId` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `planProgressionApplied` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `workout_templates` ADD COLUMN `restProgressionMode` TEXT NOT NULL DEFAULT 'STRICT'"
        )
        db.execSQL(
            "ALTER TABLE `workout_template_exercises` ADD COLUMN `restSeconds` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_template_sets` ADD COLUMN `restSeconds` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restProgressionMode` TEXT NOT NULL DEFAULT 'STRICT'"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restPhase` TEXT"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restOriginSetId` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restNextSetId` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restAnchorElapsedRealtimeMillis` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restDeadlineElapsedRealtimeMillis` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restDeadlineWallClockMillis` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restDurationMillis` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `restGeneration` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `workout_session_exercises` ADD COLUMN `restSeconds` INTEGER"
        )
        db.execSQL(
            "ALTER TABLE `workout_session_sets` ADD COLUMN `restSeconds` INTEGER"
        )
    }
}

val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_schedules` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `deletedAt` INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_schedule_slots` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `scheduleId` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                FOREIGN KEY(`scheduleId`) REFERENCES `workout_schedules`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_schedule_slots_scheduleId` ON `workout_schedule_slots` (`scheduleId`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_schedule_revisions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `scheduleId` INTEGER NOT NULL,
                `effectiveFrom` TEXT NOT NULL,
                `cycleMode` TEXT NOT NULL,
                `cycleLengthDays` INTEGER NOT NULL,
                FOREIGN KEY(`scheduleId`) REFERENCES `workout_schedules`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_schedule_revisions_scheduleId_effectiveFrom`
            ON `workout_schedule_revisions` (`scheduleId`, `effectiveFrom`)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_schedule_placements` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `revisionId` INTEGER NOT NULL,
                `slotId` INTEGER NOT NULL,
                `dayIndex` INTEGER NOT NULL,
                `position` INTEGER NOT NULL,
                `templateId` INTEGER,
                `templateName` TEXT NOT NULL,
                FOREIGN KEY(`revisionId`) REFERENCES `workout_schedule_revisions`(`id`) ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(`slotId`) REFERENCES `workout_schedule_slots`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE SET NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_schedule_placements_revisionId_slotId`
            ON `workout_schedule_placements` (`revisionId`, `slotId`)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_schedule_placements_revisionId_dayIndex_position`
            ON `workout_schedule_placements` (`revisionId`, `dayIndex`, `position`)
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_schedule_placements_slotId` ON `workout_schedule_placements` (`slotId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_schedule_placements_templateId` ON `workout_schedule_placements` (`templateId`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `workout_schedule_activations` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `scheduleId` INTEGER NOT NULL,
                `startsOn` TEXT NOT NULL,
                `plannedEndsOn` TEXT,
                `stoppedOn` TEXT,
                `stopReason` TEXT,
                `cycleMode` TEXT NOT NULL,
                `cycleLengthDays` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `openScheduleId` INTEGER,
                FOREIGN KEY(`scheduleId`) REFERENCES `workout_schedules`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT,
                FOREIGN KEY(`openScheduleId`) REFERENCES `workout_schedules`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_workout_schedule_activations_scheduleId_startsOn`
            ON `workout_schedule_activations` (`scheduleId`, `startsOn`)
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_schedule_activations_stoppedOn` ON `workout_schedule_activations` (`stoppedOn`)"
        )
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS `index_workout_schedule_activations_openScheduleId`
            ON `workout_schedule_activations` (`openScheduleId`)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `scheduling_entitlement_ledger` (
                `id` INTEGER NOT NULL,
                `openEnded` INTEGER NOT NULL,
                `horizonUntilEpochMillis` INTEGER,
                `lastReconciledAtEpochMillis` INTEGER,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `scheduled_workouts_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `scheduledDate` TEXT NOT NULL,
                `originalScheduledDate` TEXT NOT NULL,
                `templateId` INTEGER,
                `templateName` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `cancelledAt` INTEGER,
                `activationId` INTEGER,
                `slotId` INTEGER,
                `periodIndex` INTEGER,
                `nominalDate` TEXT,
                `entitlementSuspendedOn` TEXT,
                FOREIGN KEY(`templateId`) REFERENCES `workout_templates`(`id`) ON UPDATE CASCADE ON DELETE SET NULL,
                FOREIGN KEY(`activationId`) REFERENCES `workout_schedule_activations`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT,
                FOREIGN KEY(`slotId`) REFERENCES `workout_schedule_slots`(`id`) ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `scheduled_workouts_new` (
                `id`, `scheduledDate`, `originalScheduledDate`, `templateId`, `templateName`,
                `createdAt`, `cancelledAt`, `activationId`, `slotId`, `periodIndex`,
                `nominalDate`, `entitlementSuspendedOn`
            )
            SELECT
                `id`, `scheduledDate`, `originalScheduledDate`, `templateId`, `templateName`,
                `createdAt`, `cancelledAt`, NULL, NULL, NULL, NULL, NULL
            FROM `scheduled_workouts`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `scheduled_workouts`")
        db.execSQL("ALTER TABLE `scheduled_workouts_new` RENAME TO `scheduled_workouts`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_scheduledDate` ON `scheduled_workouts` (`scheduledDate`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_templateId` ON `scheduled_workouts` (`templateId`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_cancelledAt` ON `scheduled_workouts` (`cancelledAt`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_scheduled_workouts_slotId` ON `scheduled_workouts` (`slotId`)"
        )
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS `index_scheduled_workouts_activationId_slotId_periodIndex`
            ON `scheduled_workouts` (`activationId`, `slotId`, `periodIndex`)
            """.trimIndent()
        )
        db.execSQL(
            """
            UPDATE sqlite_sequence
            SET seq = (SELECT IFNULL(MAX(id), 0) FROM `scheduled_workouts`)
            WHERE name = 'scheduled_workouts'
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO sqlite_sequence(name, seq)
            SELECT 'scheduled_workouts', IFNULL(MAX(id), 0) FROM `scheduled_workouts`
            WHERE NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'scheduled_workouts')
              AND EXISTS (SELECT 1 FROM `scheduled_workouts`)
            """.trimIndent()
        )
    }
}

val MIGRATION_24_25 = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX IF EXISTS `index_scheduled_workouts_activationId_slotId_periodIndex`")
        db.execSQL(
            """
            CREATE UNIQUE INDEX IF NOT EXISTS `index_scheduled_workouts_activationId_slotId_nominalDate`
            ON `scheduled_workouts` (`activationId`, `slotId`, `nominalDate`)
            """.trimIndent()
        )
    }
}

val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `exercises` ADD COLUMN `catalogKey` TEXT")
        db.execSQL("ALTER TABLE `exercises` ADD COLUMN `customNormalizedName` TEXT")
        db.execSQL(
            "UPDATE `exercises` SET `customNormalizedName` = `normalizedName`"
        )
        LegacyStarterAdoption.adopt(db)
        db.execSQL("DROP INDEX IF EXISTS `index_exercises_normalizedName`")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_exercises_catalogKey` ON `exercises` (`catalogKey`)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_exercises_customNormalizedName` ON `exercises` (`customNormalizedName`)"
        )
    }
}

val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `free_access_state` ADD COLUMN `catalogCaptured` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `free_access_released_exercises` (
                `periodId` INTEGER NOT NULL,
                `exerciseId` INTEGER NOT NULL,
                PRIMARY KEY(`periodId`, `exerciseId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `free_access_known_exercises` (
                `periodId` INTEGER NOT NULL,
                `exerciseId` INTEGER NOT NULL,
                PRIMARY KEY(`periodId`, `exerciseId`)
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `free_access_state` (
                `id` INTEGER NOT NULL,
                `periodId` INTEGER NOT NULL,
                `lastKnownPro` INTEGER,
                `phase` TEXT NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `free_access_plans` (
                `periodId` INTEGER NOT NULL,
                `planId` INTEGER NOT NULL,
                PRIMARY KEY(`periodId`, `planId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `free_access_exercises` (
                `periodId` INTEGER NOT NULL,
                `exerciseId` INTEGER NOT NULL,
                PRIMARY KEY(`periodId`, `exerciseId`)
            )
            """.trimIndent()
        )
    }
}

val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `workout_template_sets` ADD COLUMN `timedWork` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
            "ALTER TABLE `workout_session_sets` ADD COLUMN `timedWork` INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `workPhase` TEXT")
        db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `workSetId` INTEGER")
        db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `workTargetMillis` INTEGER")
        db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `workElapsedActiveMillis` INTEGER")
        db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `workAnchorElapsedRealtimeMillis` INTEGER")
        db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `workDeadlineElapsedRealtimeMillis` INTEGER")
        db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `workDeadlineWallClockMillis` INTEGER")
        db.execSQL(
            "ALTER TABLE `workout_sessions` ADD COLUMN `workGeneration` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `unlocked_achievements` (
                `achievementId` TEXT NOT NULL,
                `unlockedAt` INTEGER NOT NULL,
                `celebratedAt` INTEGER,
                `triggerClientWorkoutId` TEXT,
                PRIMARY KEY(`achievementId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `progress_events` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `dedupeKey` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `payload` TEXT NOT NULL,
                `occurredAt` INTEGER NOT NULL,
                `celebratedAt` INTEGER,
                `triggerClientWorkoutId` TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_progress_events_dedupeKey` ON `progress_events` (`dedupeKey`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `achievement_state` (
                `id` INTEGER NOT NULL,
                `initialized` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
    }
}

