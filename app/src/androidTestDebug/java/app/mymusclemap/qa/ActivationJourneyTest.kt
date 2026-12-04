package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Activate, deactivate, reactivate, and an inclusive final day. */
@RunWith(AndroidJUnit4::class)
class ActivationJourneyTest {
    private lateinit var qa: QaDevice

    @Before
    fun setUp() {
        qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    @Test
    fun deactivateAndReactivateKeepCompletedSessions() {
        val today = LocalDate.now()
        val friday = today.dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Cycle", friday, "Push Day")
        qa.activateAll()
        qa.click("app-bottom-workout-action")
        val starts = qa.device.wait(
            Until.findObjects(By.text(qa.string(R.string.action_start_workout))),
            QaDevice.TIMEOUT
        )
        check(starts != null && starts.size > 1)
        val bounds = starts[1].visibleBounds
        qa.device.click(bounds.centerX(), bounds.centerY())
        qa.waitTag("workout-finish-cta")
        qa.click("workout-finish-cta")
        if (qa.device.wait(Until.hasObject(By.text(qa.string(R.string.action_finish_skip_remaining))), 4_000)) {
            qa.clickText(qa.string(R.string.action_finish_skip_remaining))
        }
        qa.click("workout-complete-back")
        val completed = qa.query("SELECT id, scheduledWorkoutId, status FROM workout_sessions").single()
        assertEquals("COMPLETED", completed[2])
        val firstActivation = qa.query("SELECT id, stoppedOn, stopReason FROM workout_schedule_activations").single()

        qa.openPlanSchedules()
        val scheduleId = qa.scheduleIds().single()
        qa.click("schedule-overflow-$scheduleId")
        qa.clickText(qa.string(R.string.schedules_action_deactivate))
        qa.waitText(qa.string(R.string.schedules_deactivate_title))
        qa.clickAction(qa.string(R.string.schedules_action_deactivate))
        qa.waitText(qa.string(R.string.schedules_status_ended))
        val stopped = qa.query("SELECT id, stoppedOn, stopReason, openScheduleId FROM workout_schedule_activations").single()
        assertEquals(firstActivation[0], stopped[0])
        assertEquals(today.toString(), stopped[1])
        assertEquals("USER", stopped[2])
        assertEquals("null", stopped[3])
        qa.openPlanCalendar()
        assertTrue(qa.device.wait(Until.gone(By.text(qa.string(R.string.plan_calendar_planned))), 8_000))

        qa.openPlanSchedules()
        qa.click("schedule-overflow-$scheduleId")
        qa.clickText(qa.string(R.string.schedules_action_reactivate))
        qa.waitText(qa.string(R.string.schedules_activate_title))
        qa.clickAction(qa.string(R.string.schedules_activate_confirm))
        qa.waitText(qa.string(R.string.schedules_status_active))
        val activations = qa.query("SELECT id, stoppedOn FROM workout_schedule_activations ORDER BY id")
        assertEquals(2, activations.size)
        assertNotEquals(activations[0][0], activations[1][0])
        assertEquals("null", activations[1][1])
        val session = qa.query("SELECT id, scheduledWorkoutId, status FROM workout_sessions").single()
        assertEquals(completed, session)
        qa.shot("s152-reactivated.png")
    }

    private fun shellDate(date: LocalDate): String {
        return date.atTime(10, 0).format(DateTimeFormatter.ofPattern("MMddHHmmyyyy")) + ".00"
    }

    @Test
    fun inclusiveFinalDayStaysVisibleUntilTheNextDay() {
        val today = LocalDate.now()
        val friday = today.dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Finale", friday, "Push Day")
        val scheduleId = qa.scheduleIds().single()
        qa.click("schedule-overflow-$scheduleId")
        qa.clickText(qa.string(R.string.schedules_action_activate))
        qa.waitText(qa.string(R.string.schedules_activate_title))
        val noEnd = qa.device.wait(
            Until.findObject(By.text(qa.string(R.string.schedules_activate_no_end))),
            QaDevice.TIMEOUT
        )
        check(noEnd != null) { "Missing no end date" }
        val noEndBounds = noEnd.visibleBounds
        qa.device.click((noEndBounds.left - 48).coerceAtLeast(8), noEndBounds.centerY())
        qa.device.waitForIdle()
        qa.clickAction(qa.string(R.string.schedules_activate_confirm))
        qa.openPlanCalendar()
        qa.waitText("Push Day")
        qa.waitText(qa.string(R.string.plan_calendar_planned))
        val open = qa.query("SELECT plannedEndsOn, stoppedOn FROM workout_schedule_activations").single()
        assertEquals(today.toString(), open[0])
        assertEquals("null", open[1])
        qa.shot("s152-inclusive-final-day.png")

        val changed = qa.device.executeShellCommand("date ${shellDate(today.plusDays(1))}")
        if (LocalDate.now().isAfter(today)) {
            qa.openPlanSchedules()
            qa.waitText(qa.string(R.string.schedules_status_ended))
            val closed = qa.query("SELECT stoppedOn, stopReason FROM workout_schedule_activations").single()
            assertEquals(today.plusDays(1).toString(), closed[0])
            assertEquals("COMPLETED", closed[1])
            qa.openPlanCalendar()
            assertTrue(qa.device.wait(Until.gone(By.text(qa.string(R.string.plan_calendar_planned))), 8_000))
            qa.shot("s152-natural-completion.png")
            qa.device.executeShellCommand("date ${shellDate(today)}")
        } else {
            println("NATURAL_EXPIRATION_BLOCKED $changed")
        }
    }
}
