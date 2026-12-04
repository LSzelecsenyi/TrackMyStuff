package app.mymusclemap.qa

import android.content.Context
import app.mymusclemap.WeightTrackerApplication
import app.mymusclemap.data.account.AccountDirectory
import app.mymusclemap.data.account.VerifiedAccountProfile
import app.mymusclemap.data.auth.EncryptedFileStrictSessionStore
import app.mymusclemap.data.auth.StrictBearerToken
import app.mymusclemap.data.auth.StoredStrictSession
import app.mymusclemap.data.local.ExerciseEntity
import app.mymusclemap.data.local.ExerciseMuscleEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.data.local.WorkoutTemplateExerciseEntity
import app.mymusclemap.data.local.WorkoutTemplateSetEntity
import app.mymusclemap.domain.exercise.ExerciseCategory
import app.mymusclemap.domain.exercise.MeasurementType
import app.mymusclemap.domain.exercise.MovementPattern
import app.mymusclemap.domain.exercise.MuscleGroup
import app.mymusclemap.domain.exercise.MuscleRole
import app.mymusclemap.domain.exercise.ResistanceBasis
import app.mymusclemap.domain.exercise.WeightInterpretation
import app.mymusclemap.domain.account.accountDatabaseName
import app.mymusclemap.domain.entitlement.DebugEntitlementMode
import app.mymusclemap.domain.entitlement.writeDebugEntitlementMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Local identity for an instrumentation process. It is compiled only into debug.
 * [install] refuses to replace any other account or session.
 * The bearer is not a production credential and the outbound gate never sends it.
 */
object QaIsolation {
    const val USER_ID = "00000000-0000-4000-8000-000000000151"
    const val MARKER = "qa_isolation.txt"
    const val TOKEN = "qa-isolated-local"

    data class Fixture(
        val pushTemplateId: Long,
        val pullTemplateId: Long
    )

    fun isActive(context: Context): Boolean {
        return File(context.applicationContext.noBackupFilesDir, MARKER).isFile
    }

    fun install(context: Context): Fixture {
        val app = context.applicationContext
        val accounts = AccountDirectory(app)
        val active = accounts.activeUserId()
        if (active != null && active != USER_ID) {
            error("Refusing to modify account $active")
        }
        val sessions = EncryptedFileStrictSessionStore.create(app)
        val existing = sessions.read()
        if (existing != null && existing.userId != USER_ID) {
            error("Refusing to replace session ${existing.userId}")
        }
        File(app.noBackupFilesDir, MARKER).writeText(USER_ID)
        sessions.write(
            StoredStrictSession(
                accessToken = StrictBearerToken(TOKEN),
                expiresAt = Instant.now().plus(30, ChronoUnit.DAYS).toString(),
                userId = USER_ID
            )
        )
        accounts.activate(VerifiedAccountProfile(USER_ID, null, "QA"))
        writeDebugEntitlementMode(app, DebugEntitlementMode.ForcePro)
        val database = WeightDatabase.create(
            app,
            accountDatabaseName(USER_ID),
            allowMainThreadQueries = true
        )
        val fixture = runBlocking {
            val now = System.currentTimeMillis()
            val dao = database.workoutTemplateDao()
            val active = dao.activeTemplates()
            val push = active.firstOrNull { it.name == "Push Day" }?.id ?: dao.insertTemplate(
                WorkoutTemplateEntity(0, "Push Day", "push day", null, false, now, now)
            )
            val pull = active.firstOrNull { it.name == "Pull Day" }?.id ?: dao.insertTemplate(
                WorkoutTemplateEntity(0, "Pull Day", "pull day", null, false, now, now)
            )
            val exerciseId = ensureExercise(database, now)
            ensureSet(dao, push, exerciseId, now)
            ensureSet(dao, pull, exerciseId, now)
            Fixture(push, pull)
        }
        database.close()
        (app as WeightTrackerApplication).openSignedInContainer()
        return fixture
    }

    private suspend fun ensureExercise(database: WeightDatabase, now: Long): Long {
        val dao = database.exerciseDao()
        val existing = dao.getAll().firstOrNull { !it.archived }
        if (existing != null) {
            return existing.id
        }
        val id = dao.insert(
            ExerciseEntity(
                name = "Bench Press",
                normalizedName = "bench press",
                category = ExerciseCategory.STRENGTH.name,
                movementPattern = MovementPattern.HORIZONTAL_PUSH.name,
                measurementType = MeasurementType.REPETITIONS.name,
                resistanceBasis = ResistanceBasis.NONE.name,
                weightInterpretation = WeightInterpretation.NOT_APPLICABLE.name,
                notes = null,
                archived = false,
                createdAt = now,
                updatedAt = now,
                custom = true,
                customNormalizedName = "bench press"
            )
        )
        dao.insertMuscles(
            listOf(ExerciseMuscleEntity(id, MuscleGroup.CHEST.name, MuscleRole.PRIMARY.name))
        )
        return id
    }

    private suspend fun ensureSet(
        dao: app.mymusclemap.data.local.WorkoutTemplateDao,
        templateId: Long,
        exerciseId: Long,
        now: Long
    ) {
        val linked = dao.getExercises(templateId).firstOrNull()
        val linkId = linked?.id ?: dao.insertExercise(
            WorkoutTemplateExerciseEntity(
                templateId = templateId,
                exerciseId = exerciseId,
                position = 0,
                notes = null,
                createdAt = now
            )
        )
        if (dao.getSets(linkId).isEmpty()) {
            dao.insertSet(
                WorkoutTemplateSetEntity(
                    templateExerciseId = linkId,
                    position = 0,
                    minReps = 8,
                    maxReps = 8,
                    loadKind = "NONE",
                    weightKg = null,
                    durationSeconds = null,
                    distanceMeters = null
                )
            )
        }
    }

    fun armFree(context: Context) {
        writeDebugEntitlementMode(context.applicationContext, DebugEntitlementMode.ForceFree)
    }
}
