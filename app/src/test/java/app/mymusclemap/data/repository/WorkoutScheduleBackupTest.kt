package app.mymusclemap.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.data.appbackup.AppBackupArchive
import app.mymusclemap.data.appbackup.AppBackupErrorCode
import app.mymusclemap.data.appbackup.AppBackupFormat
import app.mymusclemap.data.appbackup.AppBackupJson
import app.mymusclemap.data.appbackup.AppBackupParseResult
import app.mymusclemap.data.appbackup.AppBackupRestoreResult
import app.mymusclemap.data.appbackup.AppBackupSnapshot
import app.mymusclemap.data.appbackup.AppBackupSource
import app.mymusclemap.data.appbackup.AppBackupTables
import app.mymusclemap.data.appbackup.emptyTables
import app.mymusclemap.data.local.SchedulingEntitlementLedgerEntity
import app.mymusclemap.data.local.ScheduledWorkoutEntity
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.local.WorkoutScheduleActivationEntity
import app.mymusclemap.data.local.WorkoutScheduleEntity
import app.mymusclemap.data.local.WorkoutSchedulePlacementEntity
import app.mymusclemap.data.local.WorkoutScheduleRevisionEntity
import app.mymusclemap.data.local.WorkoutScheduleSlotEntity
import app.mymusclemap.data.local.WorkoutSessionEntity
import app.mymusclemap.data.local.WorkoutTemplateEntity
import app.mymusclemap.data.preferences.ThemePreferences
import app.mymusclemap.data.progress.ProgressPhotoStore
import app.mymusclemap.domain.theme.AppearanceCodec
import app.mymusclemap.domain.theme.AppearanceSettings
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class WorkoutScheduleBackupTest {
    private lateinit var context: Context
    private lateinit var database: WeightDatabase
    private lateinit var preferences: ThemePreferences
    private lateinit var photoDirectory: File
    private lateinit var store: ProgressPhotoStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, WeightDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        preferences = ThemePreferences(context)
        photoDirectory = File(context.cacheDir, "schedule-backup-${System.nanoTime()}").apply { mkdirs() }
        store = ProgressPhotoStore(photoDirectory)
    }

    @After
    fun tearDown() {
        database.close()
        photoDirectory.deleteRecursively()
    }

    @Test
    fun archiveRoundTripKeepsSchedulesActivationsAndTheSessionLink() = runTest {
        database.appBackupDao().replaceAll(scheduleTables())
        val exported = ByteArrayOutputStream()
        val written = repository().exportArchive(source(), exported)
        assertEquals(app.mymusclemap.data.appbackup.AppBackupWriteResult.Written(0), written)
        val manifest = JSONObject(zipText(exported.toByteArray(), AppBackupFormat.ARCHIVE_MANIFEST))
        assertEquals(AppBackupFormat.ARCHIVE_SCHEDULE_SCHEMA_VERSION, manifest.getInt("dataSchemaVersion"))
        val data = JSONObject(zipText(exported.toByteArray(), AppBackupFormat.ARCHIVE_DATA))
        assertEquals(AppBackupFormat.ARCHIVE_SCHEDULE_SCHEMA_VERSION, data.getInt("schemaVersion"))
        assertTrue(data.getJSONObject("tables").has(AppBackupFormat.TABLE_WORKOUT_SCHEDULES))
        assertTrue(data.getJSONObject("tables").getJSONArray("scheduled_workouts").getJSONObject(0).has("activationId"))

        database.appBackupDao().replaceAll(
            emptyTables().copy(
                workoutSchedules = listOf(
                    WorkoutScheduleEntity(id = 99, name = "Phantom", createdAt = 1, updatedAt = 1)
                ),
                replacesScheduleDefinitions = true,
                scheduledWorkouts = listOf(
                    ScheduledWorkoutEntity(
                        id = 1,
                        scheduledDate = "2026-01-01",
                        originalScheduledDate = "2026-01-01",
                        templateId = null,
                        templateName = "Phantom",
                        createdAt = 1
                    )
                )
            )
        )
        val restored = repository().restore(ByteArrayInputStream(exported.toByteArray()))
        assertEquals(AppBackupRestoreResult.Success, restored)
        assertEquals(scheduleTables().workoutSchedules, database.appBackupDao().getWorkoutSchedules())
        assertEquals(scheduleTables().workoutScheduleSlots, database.appBackupDao().getWorkoutScheduleSlots())
        assertEquals(scheduleTables().workoutScheduleRevisions, database.appBackupDao().getWorkoutScheduleRevisions())
        assertEquals(scheduleTables().workoutSchedulePlacements, database.appBackupDao().getWorkoutSchedulePlacements())
        assertEquals(scheduleTables().workoutScheduleActivations, database.appBackupDao().getWorkoutScheduleActivations())
        assertEquals(scheduleTables().schedulingEntitlementLedger, database.appBackupDao().getSchedulingEntitlementLedger())
        assertEquals(scheduleTables().scheduledWorkouts, database.appBackupDao().getScheduledWorkouts())
        assertEquals(20L, database.workoutSessionDao().getById(8)!!.scheduledWorkoutId)
        assertTrue(database.appBackupDao().getWorkoutSchedules().none { it.name == "Phantom" })
    }

    @Test
    fun archiveRoundTripKeepsWednesdayAndFridayInTheSamePeriod() = runTest {
        val friday = ScheduledWorkoutEntity(
            id = 21,
            scheduledDate = "2026-03-07",
            originalScheduledDate = "2026-03-06",
            templateId = 80,
            templateName = "Pull",
            createdAt = 42,
            activationId = 5,
            slotId = 11,
            periodIndex = 2,
            nominalDate = "2026-03-06"
        )
        val secondManual = ScheduledWorkoutEntity(
            id = 10,
            scheduledDate = "2026-04-03",
            originalScheduledDate = "2026-04-03",
            templateId = null,
            templateName = "Manual",
            createdAt = 43
        )
        val tables = scheduleTables().copy(
            scheduledWorkouts = scheduleTables().scheduledWorkouts + friday + secondManual
        )
        database.appBackupDao().replaceAll(tables)
        val exported = ByteArrayOutputStream()
        assertEquals(app.mymusclemap.data.appbackup.AppBackupWriteResult.Written(0), repository().exportArchive(source(), exported))
        val manifest = JSONObject(zipText(exported.toByteArray(), AppBackupFormat.ARCHIVE_MANIFEST))
        assertEquals(AppBackupFormat.ARCHIVE_SCHEDULE_SCHEMA_VERSION, manifest.getInt("dataSchemaVersion"))

        val restored = repository().restore(ByteArrayInputStream(exported.toByteArray()))
        assertEquals(AppBackupRestoreResult.Success, restored)
        val workouts = database.appBackupDao().getScheduledWorkouts().sortedBy { it.id }
        assertEquals(listOf(9L, 10L, 20L, 21L), workouts.map { it.id })
        val wednesday = workouts.first { it.id == 20L }
        val restoredFriday = workouts.first { it.id == 21L }
        assertEquals(wednesday.activationId, restoredFriday.activationId)
        assertEquals(wednesday.slotId, restoredFriday.slotId)
        assertEquals(wednesday.periodIndex, restoredFriday.periodIndex)
        assertEquals("2026-03-04", wednesday.nominalDate)
        assertEquals("2026-03-06", restoredFriday.nominalDate)
        assertNull(workouts.first { it.id == 9L }.activationId)
        assertNull(workouts.first { it.id == 10L }.nominalDate)
        assertEquals(20L, database.workoutSessionDao().getById(8)!!.scheduledWorkoutId)
        assertEquals("kept-note", database.workoutSessionDao().getById(8)!!.notes)
    }

    @Test
    fun archiveAcceptsDistinctRecurringRowsThatShareADateAndTemplate() = runTest {
        val twin = ScheduledWorkoutEntity(
            id = 22,
            scheduledDate = "2026-03-06",
            originalScheduledDate = "2026-03-06",
            templateId = 80,
            templateName = "Push",
            createdAt = 44,
            activationId = 5,
            slotId = 13,
            periodIndex = 2,
            nominalDate = "2026-03-06"
        )
        val tables = scheduleTables().copy(scheduledWorkouts = scheduleTables().scheduledWorkouts + twin)
        database.appBackupDao().replaceAll(tables)
        val exported = ByteArrayOutputStream()
        assertEquals(
            app.mymusclemap.data.appbackup.AppBackupWriteResult.Written(0),
            repository().exportArchive(source(), exported)
        )
        database.appBackupDao().replaceAll(emptyTables())
        assertEquals(AppBackupRestoreResult.Success, repository().restore(ByteArrayInputStream(exported.toByteArray())))
        assertEquals(listOf(9L, 20L, 22L), database.appBackupDao().getScheduledWorkouts().map { it.id }.sorted())
    }

    @Test
    fun archiveStillRejectsTwoActiveManualRowsWithTheSameDateAndTemplate() = runTest {
        val first = ScheduledWorkoutEntity(
            id = 30,
            scheduledDate = "2026-04-06",
            originalScheduledDate = "2026-04-06",
            templateId = 80,
            templateName = "Push",
            createdAt = 1
        )
        val tables = scheduleTables().copy(
            scheduledWorkouts = scheduleTables().scheduledWorkouts + first + first.copy(id = 31, createdAt = 2)
        )
        database.appBackupDao().replaceAll(tables)
        val exported = ByteArrayOutputStream()
        repository().exportArchive(source(), exported)
        val restored = repository().restore(ByteArrayInputStream(exported.toByteArray()))
        val failure = restored as AppBackupRestoreResult.Invalid
        assertEquals(AppBackupErrorCode.DuplicateKey, failure.errors.first().code)
        assertEquals("scheduled_workouts.date_template", failure.errors.first().detail)
    }

    @Test
    fun archiveAcceptsASuspendedManualBesideAnActiveManualWithTheSameDateAndTemplate() = runTest {
        val suspended = ScheduledWorkoutEntity(
            id = 30,
            scheduledDate = "2026-04-06",
            originalScheduledDate = "2026-04-06",
            templateId = 80,
            templateName = "Push",
            createdAt = 1,
            entitlementSuspendedOn = "2026-04-01"
        )
        val active = suspended.copy(id = 31, createdAt = 2, entitlementSuspendedOn = null)
        val tables = scheduleTables().copy(
            scheduledWorkouts = scheduleTables().scheduledWorkouts + suspended + active
        )
        database.appBackupDao().replaceAll(tables)
        val exported = ByteArrayOutputStream()
        assertEquals(
            app.mymusclemap.data.appbackup.AppBackupWriteResult.Written(0),
            repository().exportArchive(source(), exported)
        )
        database.appBackupDao().replaceAll(emptyTables())
        assertEquals(AppBackupRestoreResult.Success, repository().restore(ByteArrayInputStream(exported.toByteArray())))
        val restored = database.appBackupDao().getScheduledWorkouts().associateBy { it.id }
        assertEquals("2026-04-01", restored.getValue(30).entitlementSuspendedOn)
        assertNull(restored.getValue(30).cancelledAt)
        assertNull(restored.getValue(31).entitlementSuspendedOn)
        assertNull(restored.getValue(31).cancelledAt)
        assertEquals("2026-04-06", restored.getValue(30).scheduledDate)
        assertEquals("2026-04-06", restored.getValue(31).scheduledDate)
        assertEquals(80L, restored.getValue(30).templateId)
        assertEquals(80L, restored.getValue(31).templateId)
    }

    @Test
    fun archiveRejectsDuplicateNominalIdentityWhenThePeriodDiffers() = runTest {
        database.appBackupDao().replaceAll(scheduleTables())
        val exported = ByteArrayOutputStream()
        repository().exportArchive(source(), exported)
        val corrupt = rewriteData(exported.toByteArray()) { root ->
            val workouts = root.getJSONObject("tables").getJSONArray("scheduled_workouts")
            val sourceRow = (0 until workouts.length())
                .map { workouts.getJSONObject(it) }
                .first { !it.isNull("activationId") }
            val copy = JSONObject(sourceRow.toString())
            copy.put("id", 77)
            copy.put("scheduledDate", "2026-05-01")
            copy.put("periodIndex", 9)
            workouts.put(copy)
        }
        val restored = repository().restore(ByteArrayInputStream(corrupt))
        val failure = restored as AppBackupRestoreResult.Invalid
        assertEquals(AppBackupErrorCode.DuplicateKey, failure.errors.first().code)
        assertEquals("scheduled_workouts.occurrence", failure.errors.first().detail)
        assertEquals(20L, database.workoutSessionDao().getById(8)!!.scheduledWorkoutId)
        assertEquals(2, database.appBackupDao().getScheduledWorkouts().size)
    }

    @Test
    fun legacyArchiveDropsScheduleDefinitionsAndOccurrenceIdentity() = runTest {
        database.appBackupDao().replaceAll(scheduleTables())
        val loaded = database.appBackupDao().loadTables()
        val legacy = AppBackupSnapshot(
            formatVersion = AppBackupFormat.FORMAT_VERSION,
            schemaVersion = AppBackupFormat.ARCHIVE_WORK_SCHEMA_VERSION,
            exportedAt = Instant.parse("2026-09-28T12:00:00Z"),
            source = source(),
            tables = loaded,
            settings = AppearanceCodec.encode(AppearanceSettings.Default)
        )
        val exported = ByteArrayOutputStream()
        AppBackupArchive.export(legacy, emptyList(), exported)
        val data = JSONObject(zipText(exported.toByteArray(), AppBackupFormat.ARCHIVE_DATA))
        assertEquals(16, data.getInt("schemaVersion"))
        assertFalse(data.getJSONObject("tables").has(AppBackupFormat.TABLE_WORKOUT_SCHEDULES))

        val restored = repository().restore(ByteArrayInputStream(exported.toByteArray()))
        assertEquals(AppBackupRestoreResult.Success, restored)
        assertTrue(database.appBackupDao().getWorkoutSchedules().isEmpty())
        assertTrue(database.appBackupDao().getWorkoutScheduleSlots().isEmpty())
        assertTrue(database.appBackupDao().getWorkoutScheduleRevisions().isEmpty())
        assertTrue(database.appBackupDao().getWorkoutSchedulePlacements().isEmpty())
        assertTrue(database.appBackupDao().getWorkoutScheduleActivations().isEmpty())
        assertTrue(database.appBackupDao().getSchedulingEntitlementLedger().isEmpty())
        val workouts = database.appBackupDao().getScheduledWorkouts().sortedBy { it.id }
        assertEquals(listOf(9L, 20L), workouts.map { it.id })
        val manual = workouts.first { it.id == 9L }
        assertEquals("2026-04-02", manual.scheduledDate)
        assertEquals("2026-03-20", manual.originalScheduledDate)
        assertEquals(99L, manual.cancelledAt)
        assertNull(manual.activationId)
        assertNull(manual.entitlementSuspendedOn)
        val occurrence = workouts.first { it.id == 20L }
        assertNull(occurrence.activationId)
        assertNull(occurrence.slotId)
        assertNull(occurrence.periodIndex)
        assertNull(occurrence.nominalDate)
        assertEquals(20L, database.workoutSessionDao().getById(8)!!.scheduledWorkoutId)
        assertEquals("kept-note", database.workoutSessionDao().getById(8)!!.notes)
    }

    @Test
    fun invalidScheduleArchiveDoesNotChangeTheDatabase() = runTest {
        database.appBackupDao().replaceAll(scheduleTables())
        val exported = ByteArrayOutputStream()
        repository().exportArchive(source(), exported)
        val corrupt = rewriteData(exported.toByteArray()) { root ->
            val workouts = root.getJSONObject("tables").getJSONArray("scheduled_workouts")
            val sourceRow = (0 until workouts.length())
                .map { workouts.getJSONObject(it) }
                .first { !it.isNull("activationId") }
            val copy = JSONObject(sourceRow.toString())
            copy.put("id", 77)
            copy.put("scheduledDate", "2026-05-01")
            workouts.put(copy)
        }
        val restored = repository().restore(ByteArrayInputStream(corrupt))
        val failure = restored as AppBackupRestoreResult.Invalid
        assertEquals(AppBackupErrorCode.DuplicateKey, failure.errors.first().code)
        assertEquals("scheduled_workouts.occurrence", failure.errors.first().detail)
        assertEquals(listOf("Conditioning", "Strength"), database.appBackupDao().getWorkoutSchedules().map { it.name }.sorted())
        assertEquals(20L, database.workoutSessionDao().getById(8)!!.scheduledWorkoutId)
    }

    @Test
    fun parsedScheduleBackupRejectsADanglingSlot() = runTest {
        database.appBackupDao().replaceAll(scheduleTables())
        val exported = ByteArrayOutputStream()
        repository().exportArchive(source(), exported)
        val root = JSONObject(zipText(exported.toByteArray(), AppBackupFormat.ARCHIVE_DATA))
        root.getJSONObject("tables")
            .getJSONArray(AppBackupFormat.TABLE_WORKOUT_SCHEDULE_PLACEMENTS)
            .getJSONObject(0)
            .put("slotId", 999)
        val parsed = AppBackupJson.parse(
            root.toString(),
            maxSchemaVersion = AppBackupFormat.ARCHIVE_SCHEDULE_SCHEMA_VERSION
        )
        val failure = parsed as AppBackupParseResult.Failure
        assertEquals(AppBackupErrorCode.MissingRelation, failure.errors.first().code)
    }

    private fun repository(): AppBackupRepository {
        return AppBackupRepository(database, preferences, progressPhotoStore = store) {
            Instant.parse("2026-09-28T12:00:00Z")
        }
    }

    private fun source() = AppBackupSource("app.mymusclemap", "0.1.0")

    private fun scheduleTables(): AppBackupTables {
        return emptyTables().copy(
            workoutTemplates = listOf(
                WorkoutTemplateEntity(80, "Push", "push", null, false, 1, 1)
            ),
            scheduledWorkouts = listOf(
                ScheduledWorkoutEntity(
                    id = 9,
                    scheduledDate = "2026-04-02",
                    originalScheduledDate = "2026-03-20",
                    templateId = 80,
                    templateName = "Push",
                    createdAt = 41,
                    cancelledAt = 99,
                    entitlementSuspendedOn = "2026-08-01"
                ),
                ScheduledWorkoutEntity(
                    id = 20,
                    scheduledDate = "2026-03-06",
                    originalScheduledDate = "2026-03-04",
                    templateId = 80,
                    templateName = "Push",
                    createdAt = 40,
                    activationId = 5,
                    slotId = 11,
                    periodIndex = 2,
                    nominalDate = "2026-03-04"
                )
            ),
            workoutSessions = listOf(
                WorkoutSessionEntity(
                    id = 8,
                    templateId = 80,
                    templateName = "Push",
                    status = "COMPLETED",
                    workoutDate = "2026-03-06",
                    startedAt = 10,
                    finishedAt = 20,
                    abandonedAt = null,
                    notes = "kept-note",
                    bodyWeightKg = null,
                    bodyWeightSource = "UNKNOWN",
                    bodyWeightSourceDate = null,
                    createdAt = 10,
                    updatedAt = 20,
                    activeLock = null,
                    scheduledWorkoutId = 20,
                    clientWorkoutId = "11111111-1111-1111-1111-111111111111"
                )
            ),
            workoutSchedules = listOf(
                WorkoutScheduleEntity(id = 1, name = "Strength", createdAt = 1, updatedAt = 2, deletedAt = null),
                WorkoutScheduleEntity(id = 2, name = "Conditioning", createdAt = 3, updatedAt = 4, deletedAt = null)
            ),
            workoutScheduleSlots = listOf(
                WorkoutScheduleSlotEntity(id = 11, scheduleId = 1, createdAt = 5),
                WorkoutScheduleSlotEntity(id = 13, scheduleId = 1, createdAt = 6)
            ),
            workoutScheduleRevisions = listOf(
                WorkoutScheduleRevisionEntity(
                    id = 3,
                    scheduleId = 1,
                    effectiveFrom = "2026-01-01",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7
                )
            ),
            workoutSchedulePlacements = listOf(
                WorkoutSchedulePlacementEntity(
                    id = 4,
                    revisionId = 3,
                    slotId = 11,
                    dayIndex = 2,
                    position = 0,
                    templateId = 80,
                    templateName = "Push"
                ),
                WorkoutSchedulePlacementEntity(
                    id = 5,
                    revisionId = 3,
                    slotId = 13,
                    dayIndex = 2,
                    position = 1,
                    templateId = 80,
                    templateName = "Push"
                )
            ),
            workoutScheduleActivations = listOf(
                WorkoutScheduleActivationEntity(
                    id = 5,
                    scheduleId = 1,
                    startsOn = "2026-01-05",
                    plannedEndsOn = null,
                    stoppedOn = null,
                    stopReason = null,
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 9,
                    openScheduleId = 1
                ),
                WorkoutScheduleActivationEntity(
                    id = 6,
                    scheduleId = 2,
                    startsOn = "2026-02-02",
                    plannedEndsOn = "2026-03-01",
                    stoppedOn = null,
                    stopReason = null,
                    cycleMode = "AB",
                    cycleLengthDays = 14,
                    createdAt = 10,
                    openScheduleId = 2
                ),
                WorkoutScheduleActivationEntity(
                    id = 8,
                    scheduleId = 1,
                    startsOn = "2025-01-06",
                    plannedEndsOn = null,
                    stoppedOn = "2025-02-03",
                    stopReason = "USER",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 8,
                    openScheduleId = null
                ),
                WorkoutScheduleActivationEntity(
                    id = 9,
                    scheduleId = 2,
                    startsOn = "2025-06-02",
                    plannedEndsOn = "2025-06-29",
                    stoppedOn = "2025-06-30",
                    stopReason = "COMPLETED",
                    cycleMode = "WEEKLY",
                    cycleLengthDays = 7,
                    createdAt = 11,
                    openScheduleId = null
                )
            ),
            schedulingEntitlementLedger = listOf(
                SchedulingEntitlementLedgerEntity(
                    id = SchedulingEntitlementLedgerEntity.SINGLETON_ID,
                    openEnded = false,
                    horizonUntilEpochMillis = 1_700_000_000_000,
                    lastReconciledAtEpochMillis = 1_700_000_100_000
                )
            ),
            replacesScheduleDefinitions = true
        )
    }

    private fun zipText(bytes: ByteArray, name: String): String {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val body = zip.readBytes()
                if (entry.name == name) return body.toString(Charsets.UTF_8)
            }
        }
        error(name)
    }

    private fun rewriteData(bytes: ByteArray, edit: (JSONObject) -> Unit): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            ZipInputStream(ByteArrayInputStream(bytes)).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val body = input.readBytes()
                    val next = if (entry.name == AppBackupFormat.ARCHIVE_DATA) {
                        val root = JSONObject(body.toString(Charsets.UTF_8))
                        edit(root)
                        root.toString().toByteArray(Charsets.UTF_8)
                    } else {
                        body
                    }
                    zip.putNextEntry(ZipEntry(entry.name))
                    zip.write(next)
                    zip.closeEntry()
                }
            }
        }
        return output.toByteArray()
    }
}
