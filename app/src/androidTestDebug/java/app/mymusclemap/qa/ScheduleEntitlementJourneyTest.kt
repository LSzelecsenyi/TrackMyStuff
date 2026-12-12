package app.mymusclemap.qa

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Isolated QA account. Reconciliation is skipped while the QA marker exists,
 * so a missing Play purchase is not stored as an entitlement stop.
 */
@RunWith(AndroidJUnit4::class)
class ScheduleEntitlementJourneyTest {
    @Test
    fun editFromOverflowThenStartTheScheduledWorkoutFromTheCentralMenu() {
        val qa = device()
        ensureForcePro(qa)
        val day = LocalDate.now().dayOfWeek.value - 1
        val other = (day + 1) % 7
        qa.openPlanSchedules()
        qa.createWeekly("Morning", day, "Push Day")
        qa.activateAll()
        val scheduleId = qa.scheduleIds().single()
        qa.click("schedule-overflow-$scheduleId")
        qa.clickText(qa.string(R.string.schedules_action_edit))
        qa.waitTag("schedule-editor-root")
        qa.addWorkout(other, "Push Day")
        qa.clickSave()
        val revisions = qa.query(
            "SELECT effectiveFrom FROM workout_schedule_revisions WHERE scheduleId = $scheduleId ORDER BY effectiveFrom"
        )
        assertTrue(revisions.size >= 2)
        assertEquals(LocalDate.now().plusDays(1).toString(), revisions.last()[0])
        assertEquals(emptyList<List<String>>(), qa.query("SELECT id FROM workout_sessions"))

        openTemplateChooser(qa)
        qa.waitText(qa.string(R.string.scheduled_start_body))
        val scheduled = controlBounds(qa, qa.string(R.string.scheduled_start_scheduled))
        val extra = controlBounds(qa, qa.string(R.string.scheduled_start_extra))
        assertEquals(scheduled.width(), extra.width())
        assertEquals(scheduled.centerX(), extra.centerX())
        assertTrue(scheduled.height() >= extra.height() - 4)
        qa.shot("entitlement-start-dialog.png")
        qa.clickText(qa.string(R.string.scheduled_start_extra))
        qa.waitTag("workout-finish-cta")
        finishWorkout(qa)
        val extraSession = qa.query(
            "SELECT templateName, scheduledWorkoutId, status FROM workout_sessions"
        ).single()
        assertEquals("Push Day", extraSession[0])
        assertEquals("COMPLETED", extraSession[2])
        assertEquals("null", extraSession[1])
        assertNotNull(qa.findTag("calendar-planned-outline"))

        openTemplateChooser(qa)
        qa.waitText(qa.string(R.string.scheduled_start_body))
        qa.clickText(qa.string(R.string.scheduled_start_scheduled))
        qa.waitTag("workout-finish-cta")
        qa.shot("entitlement-workout.png")
        val sessions = qa.query(
            "SELECT scheduledWorkoutId, status FROM workout_sessions ORDER BY id"
        )
        assertEquals(2, sessions.size)
        assertEquals("null", sessions[0][0])
        assertEquals("COMPLETED", sessions[0][1])
        assertTrue(sessions[1][0] != "null")
        assertEquals("IN_PROGRESS", sessions[1][1])
    }

    @Test
    fun forceProStaysUntilClearedAndFreeCannotActivate() {
        val qa = device()
        ensureForcePro(qa)
        qa.click("app-bottom-overview")
        qa.waitTag("overview-membership-pro")
        assertNotNull(qa.findTag("overview-membership-badge"))
        qa.click("overview-settings")
        qa.click("settings-category-account")
        qa.waitText(qa.string(R.string.debug_entitlement_lifetime))
        qa.device.pressBack()
        qa.device.pressBack()
        qa.click("app-bottom-plan")
        qa.click("app-bottom-overview")
        qa.waitTag("overview-membership-pro")

        val day = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Morning", day, "Push Day")
        qa.activateAll()
        val scheduleId = qa.scheduleIds().single()

        openAccount(qa)
        qa.click("debug-entitlement-free")
        qa.device.pressBack()
        qa.device.pressBack()
        qa.waitTag("app-bottom-overview")
        qa.click("app-bottom-overview")
        assertNull(qa.findTag("overview-membership-pro"))
        assertNotNull(qa.findTag("overview-membership-badge"))

        qa.openPlanSchedules()
        qa.click("schedule-overflow-$scheduleId")
        qa.waitText(qa.string(R.string.schedules_action_deactivate))
        assertNull(qa.device.findObject(By.text(qa.string(R.string.schedules_action_edit))))
        assertNull(qa.device.findObject(By.text(qa.string(R.string.schedules_action_activate))))
        qa.clickText(qa.string(R.string.schedules_action_deactivate))
        qa.waitText(qa.string(R.string.schedules_deactivate_title))
        qa.clickText(qa.string(R.string.schedules_action_deactivate))
        qa.device.wait(Until.gone(By.text(qa.string(R.string.schedules_deactivate_title))), 8_000)
        val openAfterStop = qa.query(
            "SELECT id FROM workout_schedule_activations WHERE stoppedOn IS NULL"
        )
        assertEquals(emptyList<List<String>>(), openAfterStop)

        qa.click("schedule-overflow-$scheduleId")
        assertNull(qa.device.findObject(By.text(qa.string(R.string.schedules_action_activate))))
        assertNull(qa.device.findObject(By.text(qa.string(R.string.schedules_action_reactivate))))
        qa.device.pressBack()

        qa.click("app-bottom-workout-action")
        qa.clickText("Push Day")
        val offered = qa.device.wait(
            Until.hasObject(By.text(qa.string(R.string.scheduled_start_scheduled))),
            1_500
        )
        assertTrue(offered == false)
        qa.waitTag("workout-finish-cta")
        val ordinary = qa.query(
            "SELECT templateName, scheduledWorkoutId FROM workout_sessions"
        ).single()
        assertEquals("Push Day", ordinary[0])
        assertEquals("null", ordinary[1])
    }

    private fun openAccount(qa: QaDevice) {
        qa.click("app-bottom-overview")
        val width = qa.device.displayWidth
        val height = qa.device.displayHeight
        repeat(5) {
            qa.device.swipe(width / 2, (height * 0.25f).toInt(), width / 2, (height * 0.82f).toInt(), 10)
            qa.device.waitForIdle()
        }
        qa.click("overview-settings")
        qa.waitTag("settings-category-account")
        qa.click("settings-category-account")
    }

    private fun ensureForcePro(qa: QaDevice) {
        qa.click("app-bottom-overview")
        qa.scrollToTop("overview-membership-pro")
        if (qa.findTag("overview-membership-pro") != null) {
            return
        }
        qa.scrollToTop("overview-settings")
        qa.click("overview-settings")
        qa.click("settings-category-account")
        qa.click("debug-entitlement-pro")
        qa.device.pressBack()
        qa.device.pressBack()
        qa.click("app-bottom-overview")
        qa.scrollToTop("overview-membership-pro")
        qa.waitTag("overview-membership-pro")
    }

    private fun openTemplateChooser(qa: QaDevice) {
        qa.click("app-bottom-workout-action")
        qa.waitText(qa.string(R.string.quick_start_today_section))
        val deadline = System.currentTimeMillis() + 8_000
        var matches = qa.device.findObjects(By.text("Push Day"))
        while (matches.size < 2 && System.currentTimeMillis() < deadline) {
            val width = qa.device.displayWidth
            val height = qa.device.displayHeight
            qa.device.swipe(width / 2, (height * 0.72f).toInt(), width / 2, (height * 0.42f).toInt(), 30)
            qa.device.waitForIdle()
            matches = qa.device.findObjects(By.text("Push Day"))
        }
        check(matches.size >= 2) { "The template row was not listed beside today's plan" }
        val bounds = matches.last().visibleBounds
        qa.device.click(bounds.centerX(), bounds.centerY())
        qa.device.waitForIdle()
    }

    private fun finishWorkout(qa: QaDevice) {
        qa.waitTag("workout-finish-cta")
        qa.click("workout-finish-cta")
        qa.waitText(qa.string(R.string.action_finish_skip_remaining))
        qa.clickText(qa.string(R.string.action_finish_skip_remaining))
        qa.waitTag("workout-complete-screen")
        qa.click("workout-complete-back")
        qa.openPlanCalendar()
    }

    private fun device(): QaDevice {
        return QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    private fun controlBounds(qa: QaDevice, label: String): Rect {
        var node = qa.device.findObject(By.text(label))
        check(node != null) { "Missing $label\n" }
        var bounds = node.visibleBounds
        var parent = node.parent
        while (parent != null) {
            val next = runCatching { parent.visibleBounds }.getOrNull() ?: break
            if (next.width() > bounds.width() && next.width() < qa.device.displayWidth) {
                bounds = next
                parent = parent.parent
            } else {
                break
            }
        }
        return bounds
    }
}
