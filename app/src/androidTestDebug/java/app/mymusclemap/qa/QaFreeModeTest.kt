package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Writes Force Free for the next process. The live process keeps the mode it already read. */
@RunWith(AndroidJUnit4::class)
class QaArmFreeTest {
    @Test
    fun armFreeForNextProcess() {
        QaIsolation.armFree(InstrumentationRegistry.getInstrumentation().targetContext)
    }
}

/** Runs in a new process after [QaArmFreeTest]. Does not seed and does not delete rows. */
@RunWith(AndroidJUnit4::class)
class QaFreeModeTest {
    @Test
    fun freeModeKeepsSchedulesAndOpensUpgrade() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("input keyevent KEYCODE_WAKEUP")
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand(
            "am start --user 11 -n com.strictworkout.app.debug/app.mymusclemap.MainActivity"
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(device.wait(Until.hasObject(By.res("app-bottom-plan")), 60_000))
        device.findObject(By.res("app-bottom-plan")).click()
        device.waitForIdle()
        device.findObject(By.res("plan-tab-calendar"))?.click()
        val locked = context.getString(R.string.plan_calendar_locked)
        assertTrue(device.wait(Until.hasObject(By.text(locked)), 30_000))
        assertTrue(device.wait(Until.hasObject(By.text("Completed")), 15_000))
        device.executeShellCommand("screencap -p /sdcard/s151-free-calendar.png")
        device.findObject(By.res("plan-tab-schedules")).click()
        device.waitForIdle()
        assertTrue(device.wait(Until.hasObject(By.text("Morning")), 20_000))
        assertTrue(device.wait(Until.hasObject(By.text("Evening")), 10_000))
        device.executeShellCommand("screencap -p /sdcard/s151-free-schedules.png")
        device.findObject(By.res("plan-tab-calendar")).click()
        device.waitForIdle()
        val upgrade = device.wait(Until.findObject(By.res("plan-calendar-upgrade")), 15_000)
            ?: device.wait(Until.findObject(By.text(context.getString(R.string.timed_set_explore_pro))), 5_000)
        check(upgrade != null)
        val bounds = upgrade.visibleBounds
        device.click(bounds.centerX(), bounds.centerY())
        val opened = device.wait(Until.hasObject(By.text(context.getString(R.string.pro_info_title))), 15_000) ||
            device.wait(Until.hasObject(By.text(context.getString(R.string.pro_benefits_title))), 5_000)
        assertTrue(opened)
        device.executeShellCommand("screencap -p /sdcard/s151-free-upgrade.png")
        device.pressBack()
        assertTrue(device.wait(Until.hasObject(By.res("app-bottom-plan")), 15_000))
    }
}
