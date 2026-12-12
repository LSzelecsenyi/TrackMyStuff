package app.mymusclemap.qa

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.domain.account.accountDatabaseName
import org.junit.Assert.assertTrue
import java.time.LocalDate

/**
 * UiAutomator helpers already proven on the isolated QA user.
 * Dialog windows do not expose Compose test tags, so those controls are driven by visible text.
 */
internal class QaDevice(
    val device: UiDevice,
    private val resetExistingSchedules: Boolean = true
) {
    val fixture: QaIsolation.Fixture
    private val packageName = "com.strictworkout.app.debug"

    init {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fixture = QaIsolation.install(instrumentation.targetContext)
        if (resetExistingSchedules) {
            resetSchedules()
        }
        device.executeShellCommand("svc power stayon true")
        device.executeShellCommand("settings put system screen_off_timeout 1800000")
        device.executeShellCommand("settings put global animator_duration_scale 1")
        reveal()
        val user = device.executeShellCommand("am get-current-user").trim()
        device.executeShellCommand(
            "am start --user $user -n $packageName/app.mymusclemap.MainActivity"
        )
        val start = System.currentTimeMillis()
        var ready = false
        while (System.currentTimeMillis() - start < TIMEOUT) {
            if (device.executeShellCommand("dumpsys activity top").contains("app.mymusclemap.MainActivity")) {
                ready = true
                break
            }
            Thread.sleep(400)
        }
        assertTrue(ready)
        dismissOverlays()
    }

    fun today(): LocalDate = LocalDate.now()

    fun openPlanSchedules() {
        dismissOverlays()
        click("app-bottom-plan")
        click("plan-tab-schedules")
    }

    fun openPlanCalendar() {
        click("app-bottom-plan")
        click("plan-tab-calendar")
    }

    fun createWeekly(name: String, dayIndex: Int, templateName: String) {
        click("schedule-list-add")
        waitText(string(R.string.schedules_create_title))
        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), TIMEOUT)
        check(field != null) { "Missing schedule name field\n${hierarchy()}" }
        field.text = name
        clickText(string(R.string.action_save))
        waitTag("schedule-editor-root")
        addWorkout(dayIndex, templateName)
        clickSave()
        waitText(name)
    }

    fun addWorkout(dayIndex: Int, templateName: String) {
        val tag = "schedule-editor-add-$dayIndex"
        val title = string(R.string.schedule_editor_pick_title)
        scrollToTag(tag)
        for (attempt in 0 until 4) {
            click(tag)
            if (device.wait(Until.hasObject(By.text(title)), 3_000)) break
            nudgeUp()
        }
        waitText(title)
        val template = device.wait(
            Until.findObject(By.clazz("android.widget.Button").text(templateName)),
            2_000
        ) ?: device.findObject(By.text(templateName))
        check(template != null) { "Missing $templateName\n${hierarchy()}" }
        template.click()
        device.waitForIdle()
        assertTrue(device.wait(Until.gone(By.text(string(R.string.schedule_editor_pick_title))), 8_000))
    }

    fun clickEditorSave() {
        val label = string(R.string.schedule_editor_save)
        revealText(label)
        val node = findTag("schedule-editor-save") ?: device.findObject(By.text(label))
        check(node != null) { "Missing save\n${hierarchy()}" }
        val bounds = node.visibleBounds
        device.click(bounds.centerX(), bounds.centerY())
        device.waitForIdle()
    }

    fun clickSave() {
        val label = string(R.string.schedule_editor_save)
        val updateTitle = string(R.string.schedule_editor_active_update_title)
        val updateConfirm = string(R.string.schedule_editor_active_update_confirm)
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline && findTag("schedule-editor-root") != null) {
            val confirm = device.findObject(By.text(updateConfirm))
            if (device.findObject(By.text(updateTitle)) != null && confirm != null) {
                val confirmBounds = runCatching { confirm.visibleBounds }.getOrNull()
                if (confirmBounds != null && confirmBounds.width() > 0) {
                    device.click(confirmBounds.centerX(), confirmBounds.centerY())
                    device.waitForIdle()
                }
                if (device.wait(Until.gone(By.res("schedule-editor-root")), 4_000)) return
                continue
            }
            revealText(label)
            val node = findTag("schedule-editor-save") ?: device.findObject(By.text(label))
            if (node != null) {
                val bounds = runCatching { node.visibleBounds }.getOrNull()
                if (bounds != null && bounds.width() > 0) {
                    device.click(bounds.centerX(), bounds.centerY())
                    device.waitForIdle()
                }
            }
            if (device.wait(Until.gone(By.res("schedule-editor-root")), 2_500)) return
        }
        check(findTag("schedule-editor-root") == null) { "Save did not close the editor\n${hierarchy()}" }
    }

    fun scrollUntilVisible(value: String) {
        if (device.findObject(By.text(value)) != null) return
        val scrollable = UiScrollable(UiSelector().packageName(packageName).scrollable(true))
        if (scrollable.exists()) {
            scrollable.setAsVerticalList()
            runCatching { scrollable.scrollIntoView(UiSelector().text(value)) }
        }
        if (device.findObject(By.text(value)) != null) return
        val width = device.displayWidth
        val height = device.displayHeight
        repeat(6) {
            if (device.findObject(By.text(value)) != null) return
            device.swipe(width / 2, (height * 0.72f).toInt(), width / 2, (height * 0.40f).toInt(), 30)
            device.waitForIdle()
        }
    }

    fun revealText(value: String) {
        val width = device.displayWidth
        val height = device.displayHeight
        repeat(8) {
            val node = device.findObject(By.text(value))
            val bounds = node?.let { runCatching { it.visibleBounds }.getOrNull() }
            if (bounds != null && bounds.top >= 120 && bounds.bottom <= height - 80) return
            device.swipe(width / 2, (height * 0.40f).toInt(), width / 2, (height * 0.75f).toInt(), 30)
            device.executeShellCommand("cmd statusbar collapse")
            device.waitForIdle()
        }
    }

    fun scrollToTop(tag: String) {
        val width = device.displayWidth
        val height = device.displayHeight
        repeat(6) {
            if (findTag(tag) != null) return
            device.swipe(width / 2, (height * 0.38f).toInt(), width / 2, (height * 0.78f).toInt(), 30)
            device.executeShellCommand("cmd statusbar collapse")
            device.waitForIdle()
        }
    }

    fun activateAll() {
        openPlanSchedules()
        val ids = scheduleIds()
        check(ids.isNotEmpty())
        for (id in ids) {
            click("schedule-overflow-$id")
            clickText(string(R.string.schedules_action_activate))
            waitText(string(R.string.schedules_activate_title))
            clickAction(string(R.string.schedules_activate_confirm))
            assertTrue(device.wait(Until.gone(By.text(string(R.string.schedules_activate_title))), 8_000))
        }
    }

    fun clickAction(label: String) {
        val nodes = device.findObjects(By.text(label))
        val node = nodes.getOrNull(1) ?: nodes.firstOrNull()
        check(node != null) { "Missing action $label\n${hierarchy()}" }
        val bounds = node.visibleBounds
        device.click(bounds.centerX(), bounds.centerY())
        device.waitForIdle()
    }

    fun clickText(value: String) {
        val node = device.wait(Until.findObject(By.text(value)), TIMEOUT)
        check(node != null) { "$value\n${hierarchy()}" }
        val bounds = node.visibleBounds
        device.click(bounds.centerX(), bounds.centerY())
        device.waitForIdle()
    }

    fun clickDesc(value: String) {
        val node = device.wait(Until.findObject(By.desc(value)), TIMEOUT)
        check(node != null) { "$value\n${hierarchy()}" }
        val bounds = node.visibleBounds
        device.click(bounds.centerX(), bounds.centerY())
        device.waitForIdle()
    }

    fun format(id: Int, vararg args: Any): String {
        return InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    }

    fun click(tag: String) {
        if (!inSafeArea(findTag(tag))) {
            scrollToTag(tag)
        }
        val deadline = System.currentTimeMillis() + 8_000
        var last: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            val node = findTag(tag)
            val bounds = node?.let { runCatching { it.visibleBounds }.getOrNull() }
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0 &&
                bounds.centerY() in 140 until device.displayHeight - 120
            ) {
                val clicked = runCatching { device.click(bounds.centerX(), bounds.centerY()) }
                if (clicked.isSuccess) {
                    device.waitForIdle()
                    return
                }
                last = clicked.exceptionOrNull()
            } else {
                nudgeUp()
            }
            Thread.sleep(250)
        }
        check(false) { "Could not click $tag ${last?.message.orEmpty()}\n${hierarchy()}" }
    }

    fun waitText(value: String) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (System.currentTimeMillis() < deadline) {
            dismissForeignIfNeeded()
            if (device.findObject(By.text(value)) != null) return
            Thread.sleep(250)
        }
        device.executeShellCommand("screencap -p /sdcard/s152-missing.png")
        assertTrue("Missing text $value\n${hierarchy()}", false)
    }

    fun waitTag(tag: String): UiObject2 {
        val deadline = System.currentTimeMillis() + TIMEOUT
        var found = findTag(tag)
        while (found == null && System.currentTimeMillis() < deadline) {
            reveal()
            dismissForeignIfNeeded()
            if (clickTextIfPresent(string(R.string.celebration_awesome))) {
                Thread.sleep(300)
                continue
            }
            Thread.sleep(250)
            found = findTag(tag)
        }
        check(found != null) { "Missing $tag\n${hierarchy()}" }
        return found
    }

    fun findTag(tag: String): UiObject2? {
        return device.findObject(By.res(tag)) ?: device.findObject(By.res(packageName, tag))
    }

    fun scrollToTag(tag: String) {
        if (findTag(tag) != null) return
        val scrollable = UiScrollable(UiSelector().packageName(packageName).scrollable(true))
        if (scrollable.exists()) {
            scrollable.setAsVerticalList()
            runCatching { scrollable.scrollIntoView(UiSelector().resourceId(tag)) }
            runCatching { scrollable.scrollIntoView(UiSelector().resourceId("$packageName:id/$tag")) }
        }
        if (findTag(tag) != null) return
        val width = device.displayWidth
        val height = device.displayHeight
        repeat(8) {
            if (findTag(tag) != null) return
            device.swipe(width / 2, (height * 0.62f).toInt(), width / 2, (height * 0.32f).toInt(), 40)
            device.waitForIdle()
        }
    }

    private fun inSafeArea(node: UiObject2?): Boolean {
        val bounds = node?.let { runCatching { it.visibleBounds }.getOrNull() } ?: return false
        return bounds.width() > 0 && bounds.height() > 0 &&
            bounds.centerY() in 140 until device.displayHeight - 120
    }

    private fun nudgeUp() {
        val width = device.displayWidth
        val height = device.displayHeight
        device.swipe(width / 2, (height * 0.62f).toInt(), width / 2, (height * 0.42f).toInt(), 30)
        device.waitForIdle()
    }

    fun shot(name: String) {
        device.executeShellCommand("screencap -p /sdcard/$name")
    }

    fun string(id: Int): String {
        return InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    }

    fun database(): WeightDatabase {
        return WeightDatabase.create(
            InstrumentationRegistry.getInstrumentation().targetContext,
            accountDatabaseName(QaIsolation.USER_ID),
            allowMainThreadQueries = true
        )
    }

    fun query(sql: String): List<List<String>> {
        val database = database()
        val rows = mutableListOf<List<String>>()
        database.openHelper.readableDatabase.query(sql).use { cursor ->
            while (cursor.moveToNext()) {
                rows += (0 until cursor.columnCount).map { index ->
                    if (cursor.isNull(index)) "null" else cursor.getString(index)
                }
            }
        }
        database.close()
        return rows
    }

    fun scheduleIds(): List<Long> = query(
        "SELECT id FROM workout_schedules WHERE deletedAt IS NULL ORDER BY id"
    ).map { it[0].toLong() }

    fun resetSchedules() {
        val database = database()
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

    private fun dismissOverlays() {
        val deadline = System.currentTimeMillis() + 25_000
        while (System.currentTimeMillis() < deadline) {
            reveal()
            if (dismissForeignIfNeeded()) continue
            if (device.findObject(By.text(string(R.string.privacy_notice_title))) != null &&
                clickVisibleText(string(R.string.privacy_notice_continue))
            ) {
                continue
            }
            if (clickTextIfPresent(string(R.string.celebration_awesome))) continue
            if (clickTextIfPresent(string(R.string.onboarding_skip))) continue
            if (findTag("app-bottom-plan") != null) return
            Thread.sleep(300)
        }
    }

    private fun dismissForeignIfNeeded(): Boolean {
        if (!foreignOverlay()) return false
        device.pressBack()
        Thread.sleep(300)
        if (foreignOverlay()) {
            device.executeShellCommand("am force-stop com.google.android.gms")
            Thread.sleep(300)
        }
        val user = device.executeShellCommand("am get-current-user").trim()
        device.executeShellCommand(
            "am start --user $user -n $packageName/app.mymusclemap.MainActivity"
        )
        return true
    }

    private fun foreignOverlay(): Boolean {
        return device.findObject(By.pkg("com.google.android.gms")) != null ||
            device.findObject(By.text("Something went wrong")) != null
    }

    private fun clickVisibleText(value: String): Boolean {
        val node = device.findObject(By.text(value)) ?: return false
        val bounds = node.visibleBounds
        if (bounds.width() <= 0 || bounds.height() <= 0) return false
        device.click(bounds.centerX(), bounds.centerY())
        return true
    }

    private fun clickTextIfPresent(value: String): Boolean {
        val node = device.findObject(By.text(value)) ?: return false
        if (node.applicationPackage != packageName) return false
        val bounds = node.visibleBounds
        if (bounds.top < 120) return false
        device.click(bounds.centerX(), bounds.centerY())
        return true
    }

    private fun reveal() {
        device.executeShellCommand("input keyevent KEYCODE_WAKEUP")
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand("cmd statusbar collapse")
    }

    private fun hierarchy(): String {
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

    companion object {
        const val TIMEOUT = 60_000L
    }
}
