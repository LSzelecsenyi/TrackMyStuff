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
 * Start-time recognition on the isolated QA user.
 * Library and the central workout action share the chooser. Plan start does not.
 */
@RunWith(AndroidJUnit4::class)
class ScheduledStartJourneyTest {
    @Test
    fun libraryScheduledStartFulfillsTheObligation() {
        val qa = device()
        val day = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Morning", day, "Push Day")
        qa.activateAll()
        startFromLibrary(qa, "Push Day")
        qa.waitText(qa.string(R.string.scheduled_start_body))
        qa.shot("start-scheduled-choice.png")
        qa.clickText(qa.string(R.string.scheduled_start_scheduled))
        finishWorkout(qa)
        qa.shot("start-scheduled-filled.png")
        assertNotNull(qa.findTag("calendar-completed-fill"))
        assertNull(qa.findTag("calendar-planned-outline"))
        val session = qa.query(
            "SELECT templateName, scheduledWorkoutId, status FROM workout_sessions"
        ).single()
        assertEquals("Push Day", session[0])
        assertEquals("COMPLETED", session[2])
        assertTrue(session[1] != "null")
    }

    @Test
    fun libraryExtraStartLeavesTheObligationOutstanding() {
        val qa = device()
        val day = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Morning", day, "Pull Day")
        qa.activateAll()
        startFromLibrary(qa, "Pull Day")
        qa.waitText(qa.string(R.string.scheduled_start_body))
        qa.clickText(qa.string(R.string.scheduled_start_extra))
        finishWorkout(qa)
        qa.shot("start-extra-outlined.png")
        assertNotNull(qa.findTag("calendar-planned-outline"))
        assertNull(qa.findTag("calendar-completed-fill"))
        val session = qa.query(
            "SELECT templateName, scheduledWorkoutId FROM workout_sessions"
        ).single()
        assertEquals("Pull Day", session[0])
        assertEquals("null", session[1])
    }

    @Test
    fun oneOfTwoMatchesLeavesTheOtherOutstanding() {
        val qa = device()
        val day = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Morning", day, "Push Day")
        qa.createWeekly("Evening", day, "Push Day")
        qa.activateAll()
        startFromLibrary(qa, "Push Day")
        qa.waitText(qa.string(R.string.scheduled_start_which))
        qa.shot("start-two-choices.png")
        val morning = qa.device.wait(Until.findObject(By.textContains("Morning")), QaDevice.TIMEOUT)
        check(morning != null) { "Missing Morning choice" }
        morning.click()
        finishWorkout(qa)
        qa.shot("start-one-of-two.png")
        assertNotNull(qa.findTag("calendar-planned-outline"))
        assertNotNull(qa.device.findObject(By.text(qa.string(R.string.plan_calendar_planned))))
        assertNotNull(qa.device.findObject(By.text(qa.string(R.string.workout_status_completed))))
        val sessions = qa.query("SELECT scheduledWorkoutId, status FROM workout_sessions")
        assertEquals(1, sessions.size)
        assertEquals("COMPLETED", sessions.single()[1])
        assertTrue(sessions.single()[0] != "null")
    }

    @Test
    fun freeModeStartsAnOrdinaryWorkoutWithoutAPaywall() {
        val qa = device()
        qa.click("overview-settings")
        qa.click("settings-category-account")
        qa.click("debug-entitlement-free")
        qa.device.pressBack()
        qa.device.pressBack()
        qa.waitTag("app-bottom-workout-action")
        qa.click("app-bottom-workout-action")
        qa.clickText("Push Day")
        val offered = qa.device.wait(
            Until.hasObject(By.text(qa.string(R.string.scheduled_start_scheduled))),
            1_500
        )
        assertTrue(offered == false)
        qa.waitTag("workout-finish-cta")
        assertTrue(
            qa.device.findObject(By.text(qa.string(R.string.pro_info_title))) == null
        )
        qa.shot("start-free-ordinary.png")
        val session = qa.query("SELECT templateName, scheduledWorkoutId FROM workout_sessions").single()
        assertEquals("Push Day", session[0])
        assertEquals("null", session[1])
    }

    private fun device(): QaDevice {
        return QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    private fun startFromLibrary(qa: QaDevice, templateName: String) {
        qa.click("app-bottom-library")
        qa.waitTag("library-root")
        val id = qa.query(
            "SELECT id FROM workout_templates WHERE name = '$templateName'"
        ).single()[0]
        qa.click("template-list-overflow-button-$id")
        qa.clickText(qa.string(R.string.action_start_workout))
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
}
