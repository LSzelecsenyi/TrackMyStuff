package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.domain.account.accountDatabaseName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A new process on the same QA user. Does not sign in, does not seed, and does not delete rows.
 */
@RunWith(AndroidJUnit4::class)
class QaRestartTest {
    private lateinit var device: UiDevice

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)
        device.executeShellCommand("input keyevent KEYCODE_WAKEUP")
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand(
            "am start --user 11 -n com.strictworkout.app.debug/app.mymusclemap.MainActivity"
        )
        val start = System.currentTimeMillis()
        var ready = false
        while (System.currentTimeMillis() - start < 60_000) {
            if (device.executeShellCommand("dumpsys activity top").contains("app.mymusclemap.MainActivity")) {
                ready = true
                break
            }
            Thread.sleep(400)
        }
        assertTrue(ready)
    }

    @Test
    fun processRestartKeepsCompletedScheduleLinks() {
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline && find("app-bottom-plan") == null) {
            device.executeShellCommand("input keyevent KEYCODE_WAKEUP")
            clickTextIfPresent(string(R.string.celebration_awesome))
            Thread.sleep(300)
        }
        click("app-bottom-plan")
        click("plan-tab-calendar")
        assertTrue(device.wait(Until.hasObject(By.text("3/3")), 60_000))
        assertTrue(device.wait(Until.hasObject(By.text("Completed")), 15_000))
        device.executeShellCommand("screencap -p /sdcard/s151-restart.png")

        val database = WeightDatabase.create(
            InstrumentationRegistry.getInstrumentation().targetContext,
            accountDatabaseName(QaIsolation.USER_ID),
            allowMainThreadQueries = true
        )
        val sessions = mutableListOf<Pair<Long, String>>()
        database.openHelper.readableDatabase.query(
            "SELECT scheduledWorkoutId, status FROM workout_sessions"
        ).use { cursor ->
            while (cursor.moveToNext()) sessions += cursor.getLong(0) to cursor.getString(1)
        }
        val recurring = database.openHelper.readableDatabase.query(
            "SELECT COUNT(*) FROM scheduled_workouts WHERE activationId IS NOT NULL AND cancelledAt IS NULL"
        ).use { it.moveToFirst(); it.getInt(0) }
        val manual = database.openHelper.readableDatabase.query(
            "SELECT COUNT(*) FROM scheduled_workouts WHERE activationId IS NULL AND cancelledAt IS NULL"
        ).use { it.moveToFirst(); it.getInt(0) }
        database.close()
        assertEquals(3, sessions.size)
        assertEquals(3, sessions.map { it.first }.toSet().size)
        assertTrue(sessions.all { it.second == "COMPLETED" })
        assertEquals(2, recurring)
        assertEquals(1, manual)
    }

    private fun find(tag: String): UiObject2? = device.findObject(By.res(tag))

    private fun click(tag: String) {
        val node = device.wait(Until.findObject(By.res(tag)), 60_000)
        check(node != null) { "Missing $tag" }
        node.click()
        device.waitForIdle()
    }

    private fun clickTextIfPresent(value: String): Boolean {
        val node = device.findObject(By.text(value)) ?: return false
        if (node.applicationPackage != "com.strictworkout.app.debug") return false
        val bounds = node.visibleBounds
        if (bounds.top < 120) return false
        device.click(bounds.centerX(), bounds.centerY())
        return true
    }

    private fun string(id: Int): String {
        return InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    }
}
