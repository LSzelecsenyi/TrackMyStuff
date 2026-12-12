package app.mymusclemap.qa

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
 * Isolated calendar check. Linked completions fill the day. Unlinked completions do not.
 */
@RunWith(AndroidJUnit4::class)
class CalendarCompletionJourneyTest {
    @Test
    fun linkedCompletionsFillTheDayAndDropTheFraction() {
        val qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
        val day = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.click("schedule-list-add")
        qa.waitText(qa.string(R.string.schedules_create_title))
        val field = qa.device.wait(Until.findObject(By.clazz("android.widget.EditText")), QaDevice.TIMEOUT)
        check(field != null) { "Missing schedule name field" }
        field.text = "CalendarCheck"
        qa.clickText(qa.string(R.string.action_save))
        qa.waitTag("schedule-editor-root")
        qa.addWorkout(day, "Push Day")
        qa.addWorkout(day, "Pull Day")
        qa.clickSave()
        qa.activateAll()

        qa.openPlanCalendar()
        qa.shot("cal-two-planned.png")
        assertNull(qa.findTag("plan-calendar-count"))
        assertNotNull(qa.findTag("calendar-planned-outline"))
        assertNull(qa.findTag("calendar-completed-fill"))

        finishFromPlan(qa)
        finishFromPlan(qa)
        qa.shot("cal-two-filled.png")
        assertNull(qa.findTag("plan-calendar-count"))
        assertNotNull(qa.findTag("calendar-completed-fill"))
        assertNull(qa.findTag("calendar-planned-outline"))

        val sessions = qa.query(
            "SELECT templateName, status, scheduledWorkoutId FROM workout_sessions ORDER BY id"
        )
        assertEquals(2, sessions.size)
        assertTrue(sessions.all { it[1] == "COMPLETED" && it[2] != "null" })
        assertEquals(setOf("Push Day", "Pull Day"), sessions.map { it[0] }.toSet())

        qa.click("app-bottom-overview")
        qa.waitTag("overview-calendar-pager")
        qa.shot("cal-overview-filled.png")
    }

    @Test
    fun unlinkedCompletionLeavesTheObligationOutlined() {
        val qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
        val day = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("CalendarOpen", day, "Push Day")
        qa.activateAll()
        qa.click("app-bottom-workout-action")
        qa.clickText("Pull Day")
        qa.waitTag("workout-finish-cta")
        qa.click("workout-finish-cta")
        qa.waitText(qa.string(R.string.action_finish_skip_remaining))
        qa.clickText(qa.string(R.string.action_finish_skip_remaining))
        qa.waitTag("workout-complete-screen")
        qa.click("workout-complete-back")
        qa.openPlanCalendar()
        qa.shot("cal-unlinked.png")
        assertNull(qa.findTag("plan-calendar-count"))
        assertNotNull(qa.findTag("calendar-planned-outline"))
        assertNotNull(qa.device.findObject(By.text(qa.string(R.string.plan_calendar_planned))))
        assertNotNull(qa.device.findObject(By.text(qa.string(R.string.workout_status_completed))))
        val sessions = qa.query(
            "SELECT templateName, scheduledWorkoutId FROM workout_sessions ORDER BY id"
        )
        assertEquals("null", sessions.single { it[0] == "Pull Day" }[1])
    }

    private fun finishFromPlan(qa: QaDevice) {
        qa.clickText(qa.string(R.string.action_start_workout))
        qa.waitTag("workout-finish-cta")
        qa.click("workout-finish-cta")
        qa.waitText(qa.string(R.string.action_finish_skip_remaining))
        qa.clickText(qa.string(R.string.action_finish_skip_remaining))
        qa.waitTag("workout-complete-screen")
        qa.click("workout-complete-back")
        qa.openPlanCalendar()
    }
}
