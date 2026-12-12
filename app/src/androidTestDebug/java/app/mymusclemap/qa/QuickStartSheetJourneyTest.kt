package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Isolated QA account. The quick-start sheet is driven by visible text because
 * the bottom sheet does not expose Compose test tags to UiAutomator.
 */
@RunWith(AndroidJUnit4::class)
class QuickStartSheetJourneyTest {
    @Test
    fun plannedCardStandsApartFromOrdinaryTemplates() {
        val qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
        val planned = qa.string(R.string.quick_start_today_section)
        val other = qa.string(R.string.quick_start_other_section)
        val start = qa.string(R.string.action_start_workout)
        val openPlan = qa.string(R.string.quick_start_open_plan)

        qa.click("app-bottom-workout-action")
        qa.waitText("Pull Day")
        assertNull(qa.device.findObject(By.text(planned)))
        assertNull(qa.device.findObject(By.text(other)))
        qa.shot("qs-none.png")
        qa.device.pressBack()
        assertTrue(qa.device.wait(Until.gone(By.text(qa.string(R.string.start_workout_title))), 4_000))
        assertEquals(emptyList<List<String>>(), qa.query("SELECT id FROM workout_sessions"))

        qa.click("app-bottom-workout-action")
        qa.clickText("Pull Day")
        qa.waitTag("workout-finish-cta")
        assertNull(qa.device.findObject(By.text(qa.string(R.string.scheduled_start_body))))
        val ordinary = qa.query(
            "SELECT templateName, scheduledWorkoutId, status FROM workout_sessions"
        ).single()
        assertEquals("Pull Day", ordinary[0])
        assertEquals("null", ordinary[1])
        assertEquals("IN_PROGRESS", ordinary[2])
        finish(qa)

        val day = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Morning", day, "Push Day")
        qa.activateAll()
        qa.click("app-bottom-overview")
        qa.click("app-bottom-workout-action")
        qa.waitText(planned)
        qa.waitText(other)
        qa.waitText("Morning")
        qa.waitText("Push Day")
        qa.waitText("Pull Day")
        assertTrue(qa.device.findObjects(By.text("Push Day")).size >= 2)
        qa.shot("qs-one.png")
        qa.clickText(openPlan)
        qa.waitTag("plan-tab-schedules")
        qa.shot("qs-open-plan.png")
        qa.click("app-bottom-overview")
        qa.click("app-bottom-workout-action")
        qa.waitText(planned)
        qa.device.pressBack()
        assertTrue(qa.device.wait(Until.gone(By.text(planned)), 4_000))
        assertEquals(
            emptyList<List<String>>(),
            qa.query("SELECT id FROM workout_sessions WHERE status = 'IN_PROGRESS'")
        )

        qa.openPlanSchedules()
        qa.createWeekly("Evening", day, "Push Day")
        val eveningId = qa.scheduleIds().last()
        qa.click("schedule-overflow-$eveningId")
        qa.clickText(qa.string(R.string.schedules_action_activate))
        qa.waitText(qa.string(R.string.schedules_activate_title))
        qa.clickAction(qa.string(R.string.schedules_activate_confirm))
        assertTrue(qa.device.wait(Until.gone(By.text(qa.string(R.string.schedules_activate_title))), 8_000))
        qa.click("app-bottom-overview")
        qa.click("app-bottom-workout-action")
        qa.waitText("Morning")
        qa.waitText("Evening")
        qa.waitText(other)
        qa.waitText("Pull Day")
        assertTrue(qa.device.findObjects(By.text("Push Day")).size >= 3)
        qa.shot("qs-two.png")
        clickStartNear(qa, start, "Evening")
        qa.waitTag("workout-finish-cta")
        assertNull(qa.device.findObject(By.text(qa.string(R.string.scheduled_start_body))))
        val linked = qa.query(
            """
            SELECT ws.name, sess.scheduledWorkoutId, sess.status
            FROM workout_sessions sess
            JOIN scheduled_workouts sw ON sw.id = sess.scheduledWorkoutId
            JOIN workout_schedule_activations a ON a.id = sw.activationId
            JOIN workout_schedules ws ON ws.id = a.scheduleId
            WHERE sess.status = 'IN_PROGRESS'
            """.trimIndent()
        ).single()
        assertEquals("Evening", linked[0])
        assertTrue(linked[1] != "null")
        assertEquals("IN_PROGRESS", linked[2])
        qa.shot("qs-started.png")

        qa.device.pressBack()
        qa.click("app-bottom-workout-action")
        qa.waitText(qa.string(R.string.quick_start_resume))
        qa.shot("qs-resume.png")
        val sessionId = qa.query(
            "SELECT id FROM workout_sessions WHERE status = 'IN_PROGRESS'"
        ).single()[0]
        qa.clickText(qa.string(R.string.quick_start_resume))
        qa.waitTag("workout-finish-cta")
        assertEquals(
            sessionId,
            qa.query("SELECT id FROM workout_sessions WHERE status = 'IN_PROGRESS'").single()[0]
        )
        finish(qa)
    }

    private fun clickStartNear(qa: QaDevice, label: String, anchor: String) {
        val anchorNode = qa.device.findObject(By.text(anchor))
        check(anchorNode != null) { "Missing $anchor" }
        val target = qa.device.findObjects(By.text(label)).minByOrNull {
            abs(it.visibleBounds.centerY() - anchorNode.visibleBounds.centerY())
        }
        check(target != null) { "Missing $label near $anchor" }
        val bounds = target.visibleBounds
        qa.device.click(bounds.centerX(), bounds.centerY())
        qa.device.waitForIdle()
    }

    private fun finish(qa: QaDevice) {
        qa.waitTag("workout-finish-cta")
        qa.click("workout-finish-cta")
        qa.waitText(qa.string(R.string.action_finish_skip_remaining))
        qa.clickText(qa.string(R.string.action_finish_skip_remaining))
        qa.waitTag("workout-complete-screen")
        qa.click("workout-complete-back")
    }
}
