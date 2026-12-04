package app.mymusclemap.qa

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import app.mymusclemap.MainActivity
import app.mymusclemap.R
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.domain.account.accountDatabaseName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * UI journey on the debug QA identity. Google sign-in, Play Billing and the production API are not used.
 * Billing is the debug fake gateway. OkHttp calls are answered locally.
 * UiAutomator drives the real screens. Compose's Espresso link does not run on this API.
 */
@RunWith(AndroidJUnit4::class)
class WeeklyScheduleJourneyTest {
    private lateinit var fixture: QaIsolation.Fixture
    private lateinit var device: UiDevice
    private val packageName = "com.strictworkout.app.debug"

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)
        fixture = QaIsolation.install(instrumentation.targetContext)
        resetQaSchedules()
        device.executeShellCommand("svc power stayon true")
        device.executeShellCommand("settings put system screen_off_timeout 1800000")
        device.executeShellCommand("input keyevent KEYCODE_WAKEUP")
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand(
            "am start --user 11 -n com.strictworkout.app.debug/app.mymusclemap.MainActivity"
        )
        val start = System.currentTimeMillis()
        var ready = false
        while (System.currentTimeMillis() - start < TIMEOUT) {
            val top = device.executeShellCommand("dumpsys activity top")
            if (top.contains("app.mymusclemap.MainActivity")) {
                ready = true
                break
            }
            Thread.sleep(500)
        }
        assertTrue(ready)
        capture("s151-opened")
        dismissOverlays()
    }

    private fun dismissOverlays() {
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            revealApp()
            if (clickTextIfPresent(string(R.string.celebration_awesome))) continue
            if (clickTextIfPresent(string(R.string.onboarding_skip))) continue
            if (findTag("app-bottom-plan") != null) return
            Thread.sleep(300)
        }
    }

    private fun revealApp() {
        device.executeShellCommand("input keyevent KEYCODE_WAKEUP")
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand("cmd statusbar collapse")
    }

    @Test
    fun weeklyScheduleIsCreatedStartedAndCompletedThroughTheUi() {
        dismissOverlays()
        val today = LocalDate.now()
        val dayIndex = today.dayOfWeek.value - 1
        click("app-bottom-plan")
        click("plan-tab-schedules")
        createSchedule("Morning", fixture.pushTemplateId, dayIndex, exerciseModes = false)
        createSchedule("Evening", fixture.pushTemplateId, dayIndex, exerciseModes = false)
        activateAll()
        click("plan-tab-calendar")
        waitText("Push Day")
        click("plan-add-workout")
        waitText(string(R.string.schedule_editor_pick_title))
        clickText("Pull Day")
        assertTrue(device.wait(Until.gone(By.text(string(R.string.schedule_editor_pick_title))), 8_000))
        publishSnapshot("s151-before-start")
        waitText("0/3")
        shot("s151-plan-0-of-3.png")

        startNextPlannedWorkout()
        assertEquals(1, recurringRows())
        assertEquals(1, sessions().size)
        finishOpenWorkout()
        openPlanCalendar()
        publishSnapshot("s151-after-first")
        waitText("1/3")
        shot("s151-plan-1-of-3.png")
        val first = sessions().single()
        assertEquals("COMPLETED", first.status)
        assertTrue(first.scheduledWorkoutId > 0)

        startNextPlannedWorkout()
        finishOpenWorkout()
        openPlanCalendar()
        waitText("2/3")
        startNextPlannedWorkout()
        finishOpenWorkout()
        openPlanCalendar()
        waitText("3/3")
        waitText(string(R.string.workout_status_completed))
        shot("s151-plan-3-of-3.png")

        click("app-bottom-overview")
        assertTrue(device.wait(Until.gone(By.text("3/3")), 5_000))
        shot("s151-overview.png")

        click("app-bottom-progress")
        click("progress-tab-journal")
        waitText("Push Day")
        shot("s151-journal.png")
        click("progress-tab-statistics")
        scrollToTag("statistics-reports")
        if (findTag("statistics-reports") != null) {
            click("statistics-reports")
        } else {
            clickText("Reports")
        }
        waitTag("reports-root")
        device.pressBack()

        val linked = sessions()
        assertEquals(3, linked.size)
        assertEquals(3, linked.map { it.scheduledWorkoutId }.toSet().size)
        assertTrue(linked.all { it.status == "COMPLETED" })
        assertEquals(2, recurringRows())
        assertEquals(1, manualRows())
        device.pressBack()
    }

    private fun createSchedule(name: String, templateId: Long, dayIndex: Int, exerciseModes: Boolean) {
        click("schedule-list-add")
        waitText(string(R.string.schedules_create_title))
        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), TIMEOUT)
        check(field != null) { "Missing schedule name field\n${hierarchySnippet()}" }
        field.text = name
        clickText(string(R.string.action_save))
        waitTag("schedule-editor-root")
        if (exerciseModes) {
            click("schedule-editor-mode-AB")
            clickText(string(R.string.schedule_editor_week_b))
            click("schedule-editor-copy")
            click("schedule-editor-mode-CUSTOM")
            clickText("+")
            click("schedule-editor-mode-WEEKLY")
        }
        click("schedule-editor-add-$dayIndex")
        waitText(string(R.string.schedule_editor_pick_title))
        device.waitForIdle()
        val template = device.wait(
            Until.findObject(By.clazz("android.widget.Button").text("Push Day")),
            TIMEOUT
        ) ?: device.findObject(By.text("Push Day"))
        check(template != null) { "Missing Push Day\n${hierarchySnippet()}" }
        template.click()
        assertTrue(
            "Picker stayed open\n${hierarchySnippet()}",
            device.wait(Until.gone(By.text(string(R.string.schedule_editor_pick_title))), 8_000)
        )
        clickAfterScroll("schedule-editor-save")
        waitText(name)
    }

    private fun activateAll() {
        click("plan-tab-schedules")
        val ids = scheduleIds()
        assertEquals(2, ids.size)
        ids.forEach { id ->
            click("schedule-overflow-$id")
            clickText(string(R.string.schedules_action_activate))
            waitText(string(R.string.schedules_activate_title))
            clickText(string(R.string.schedules_activate_confirm))
            assertTrue(
                device.wait(
                    Until.gone(By.text(string(R.string.schedules_activate_title))),
                    TIMEOUT
                )
            )
        }
    }

    private fun startNextPlannedWorkout() {
        click("app-bottom-workout-action")
        val deadline = System.currentTimeMillis() + TIMEOUT
        var started = false
        val startLabel = string(R.string.action_start_workout)
        while (System.currentTimeMillis() < deadline && !started) {
            if (device.hasObject(By.text("Push Day")) || device.hasObject(By.text("Pull Day"))) {
                val actions = device.findObjects(By.text(startLabel))
                val action = actions.getOrNull(1)
                if (action != null) {
                    val bounds = action.visibleBounds
                    device.click(bounds.centerX(), bounds.centerY())
                    started = true
                    break
                }
            }
            Thread.sleep(300)
        }
        check(started) { "No planned workout in the quick start\n${hierarchySnippet()}" }
        device.waitForIdle()
        waitTag("workout-finish-cta")
    }

    private fun finishOpenWorkout() {
        click("workout-finish-cta")
        val skip = string(R.string.action_finish_skip_remaining)
        val finish = string(R.string.action_finish_workout)
        val skipButton = device.wait(Until.findObject(By.text(skip)), 8_000)
        if (skipButton != null) {
            skipButton.click()
        } else {
            val buttons = device.findObjects(By.text(finish))
            check(buttons.isNotEmpty())
            buttons.last().click()
        }
        click("workout-complete-back")
        waitTag("app-bottom-plan")
    }

    private fun openPlanCalendar() {
        click("app-bottom-plan")
        click("plan-tab-calendar")
    }

    private fun clickTextIfPresent(value: String): Boolean {
        val node = device.findObject(By.text(value)) ?: return false
        if (node.applicationPackage != packageName) return false
        val bounds = runCatching { node.visibleBounds }.getOrNull() ?: return false
        if (bounds.top < 120) return false
        device.click(bounds.centerX(), bounds.centerY())
        device.waitForIdle()
        return true
    }

    private fun findTag(tag: String): UiObject2? {
        return device.findObject(By.res(tag))
            ?: device.findObject(By.res(packageName, tag))
    }

    private fun clickAfterScroll(tag: String) {
        val label = string(R.string.schedule_editor_save)
        repeat(4) {
            findTag(tag)?.let { node ->
                node.click()
                device.waitForIdle()
                return
            }
            device.findObject(By.text(label))?.let { node ->
                val bounds = node.visibleBounds
                device.click(bounds.centerX(), bounds.centerY())
                device.waitForIdle()
                return
            }
            device.findObject(By.scrollable(true))?.scroll(Direction.UP, 0.8f)
            device.waitForIdle()
        }
        device.executeShellCommand("screencap -p /sdcard/s151-before-save.png")
        click(tag)
    }

    private fun scrollToTag(tag: String) {
        val width = device.displayWidth
        val height = device.displayHeight
        repeat(8) {
            if (findTag(tag) != null || device.findObject(By.text("Reports")) != null) return
            device.swipe(width / 2, (height * 0.62f).toInt(), width / 2, (height * 0.32f).toInt(), 40)
            device.waitForIdle()
        }
    }

    private fun click(tag: String) {
        val node = waitTag(tag)
        runCatching { node.click() }.onFailure {
            waitTag(tag).click()
        }
        device.waitForIdle()
    }

    private fun clickText(value: String) {
        val node = device.wait(Until.findObject(By.text(value)), TIMEOUT)
        check(node != null) { "$value\n${hierarchySnippet()}" }
        val bounds = node.visibleBounds
        device.click(bounds.centerX(), bounds.centerY())
        device.waitForIdle()
    }

    private fun waitTag(tag: String): UiObject2 {
        val deadline = System.currentTimeMillis() + TIMEOUT
        var found = findTag(tag)
        while (found == null && System.currentTimeMillis() < deadline) {
            revealApp()
            Thread.sleep(250)
            found = findTag(tag)
        }
        check(found != null) { "Missing $tag\n${hierarchySnippet()}" }
        return found
    }

    private fun hierarchySnippet(): String {
        val file = java.io.File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "window.xml"
        )
        return runCatching {
            device.dumpWindowHierarchy(file)
            Regex("""(package|text|resource-id|content-desc)="[^"]+"""")
                .findAll(file.readText())
                .map { it.value }
                .filterNot { it.endsWith("=\"\"") }
                .distinct()
                .take(80)
                .joinToString("\n")
        }.getOrElse { it.message ?: "no hierarchy" }
    }

    private fun waitText(value: String) {
        val found = device.wait(Until.hasObject(By.text(value)), TIMEOUT)
        if (!found) {
            device.executeShellCommand("screencap -p /sdcard/s151-missing-text.png")
        }
        assertTrue("Missing text $value\n${hierarchySnippet()}\n${runCatching { debugSnapshot() }.getOrElse { it.toString() }}", found)
    }

    private fun string(id: Int): String {
        return InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    }

    private fun scheduleIds(): List<Long> = queryLongs(
        "SELECT id FROM workout_schedules WHERE deletedAt IS NULL ORDER BY id"
    )

    private fun recurringRows(): Int = queryInt(
        "SELECT COUNT(*) FROM scheduled_workouts WHERE activationId IS NOT NULL AND cancelledAt IS NULL"
    )

    private fun manualRows(): Int = queryInt(
        "SELECT COUNT(*) FROM scheduled_workouts WHERE activationId IS NULL AND cancelledAt IS NULL"
    )

    private fun sessions(): List<SessionLink> {
        val database = open()
        val rows = mutableListOf<SessionLink>()
        database.openHelper.readableDatabase.query(
            "SELECT id, scheduledWorkoutId, status FROM workout_sessions"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows += SessionLink(cursor.getLong(0), cursor.getLong(1), cursor.getString(2))
            }
        }
        database.close()
        return rows
    }

    private fun queryInt(sql: String): Int {
        val database = open()
        val value = database.openHelper.readableDatabase.query(sql).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        database.close()
        return value
    }

    private fun queryLongs(sql: String): List<Long> {
        val database = open()
        val values = mutableListOf<Long>()
        database.openHelper.readableDatabase.query(sql).use { cursor ->
            while (cursor.moveToNext()) values += cursor.getLong(0)
        }
        database.close()
        return values
    }

    private fun resetQaSchedules() {
        val database = open()
        database.openHelper.writableDatabase.apply {
            execSQL("DELETE FROM workout_session_sets")
            execSQL("DELETE FROM workout_session_exercise_muscles")
            execSQL("DELETE FROM workout_session_exercises")
            execSQL("DELETE FROM workout_sessions")
            execSQL("DELETE FROM scheduled_workouts")
            execSQL("DELETE FROM workout_schedule_activations")
            execSQL("DELETE FROM workout_schedule_placements")
            execSQL("DELETE FROM workout_schedule_slots")
            execSQL("DELETE FROM workout_schedule_revisions")
            execSQL("DELETE FROM workout_schedules")
        }
        database.close()
    }

    private fun open(): WeightDatabase {
        return WeightDatabase.create(
            InstrumentationRegistry.getInstrumentation().targetContext,
            accountDatabaseName(QaIsolation.USER_ID),
            allowMainThreadQueries = true
        )
    }

    private fun capture(name: String) {
        val directory = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        runCatching {
            device.dumpWindowHierarchy(File(directory, "$name.xml"))
        }
        shot("$name.png")
    }

    private fun publishSnapshot(name: String) {
        val text = debugSnapshot()
        val encoded = android.util.Base64.encodeToString(text.toByteArray(), android.util.Base64.NO_WRAP)
        device.executeShellCommand("sh -c 'echo $encoded > /sdcard/$name.b64'")
    }

    private fun debugSnapshot(): String {
        val database = open()
        val queries = listOf(
            "SELECT id, name FROM workout_schedules",
            "SELECT id, scheduleId, startsOn, stoppedOn, cycleMode FROM workout_schedule_activations",
            "SELECT slotId, revisionId, dayIndex, templateId, position FROM workout_schedule_placements",
            "SELECT id, templateId, activationId, slotId, scheduledDate, cancelledAt FROM scheduled_workouts",
            "SELECT id, templateName, status, scheduledWorkoutId FROM workout_sessions"
        )
        val text = buildString {
            val db = database.openHelper.readableDatabase
            for (sql in queries) {
                appendLine(sql)
                db.query(sql).use { cursor ->
                    while (cursor.moveToNext()) {
                        appendLine(
                            (0 until cursor.columnCount).joinToString(" | ") { index ->
                                if (cursor.isNull(index)) "null" else cursor.getString(index)
                            }
                        )
                    }
                }
            }
        }
        database.close()
        return text
    }

    private fun shot(name: String) {
        device.executeShellCommand("screencap -p /sdcard/$name")
    }

    private data class SessionLink(
        val sessionId: Long,
        val scheduledWorkoutId: Long,
        val status: String
    )

    private companion object {
        const val TIMEOUT = 60_000L
    }
}
