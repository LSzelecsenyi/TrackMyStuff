package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Reactivation uses the cycle saved while the schedule was inactive.
 * An active edit confirms, then applies from tomorrow.
 */
@RunWith(AndroidJUnit4::class)
class ScheduleReactivationJourneyTest {
    @Test
    fun deactivatedSaturdayEditAppearsWhenTheScheduleIsActivatedAgain() {
        val qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
        val today = LocalDate.now()
        val saturday = today.dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Saturday", saturday, "Push Day")
        qa.activateAll()
        qa.openPlanCalendar()
        qa.waitText("Push Day")
        assertNull(qa.device.findObject(By.text("Pull Day")))

        val scheduleId = qa.scheduleIds().single()
        qa.openPlanSchedules()
        qa.click("schedule-overflow-$scheduleId")
        qa.clickText(qa.string(R.string.schedules_action_deactivate))
        qa.waitText(qa.string(R.string.schedules_deactivate_title))
        qa.clickAction(qa.string(R.string.schedules_action_deactivate))
        qa.waitText(qa.string(R.string.schedules_status_ended))

        qa.click("schedule-overflow-$scheduleId")
        qa.clickText(qa.string(R.string.schedules_action_edit))
        qa.waitTag("schedule-editor-root")
        qa.addWorkout(saturday, "Pull Day")
        qa.clickSave()
        val beforeActivation = qa.query(
            "SELECT templateName FROM workout_schedule_placements ORDER BY position"
        ).map { it[0] }
        assertEquals(listOf("Push Day", "Pull Day"), beforeActivation)

        qa.click("schedule-overflow-$scheduleId")
        qa.clickText(qa.string(R.string.schedules_action_reactivate))
        qa.waitText(qa.string(R.string.schedules_activate_title))
        qa.clickAction(qa.string(R.string.schedules_activate_confirm))
        qa.waitText(qa.string(R.string.schedules_status_active))

        val activations = qa.query("SELECT id, stoppedOn FROM workout_schedule_activations ORDER BY id")
        assertEquals(2, activations.size)
        assertNotEquals(activations[0][0], activations[1][0])
        assertEquals(today.toString(), activations[0][1])
        assertEquals("null", activations[1][1])
        val slots = qa.query("SELECT DISTINCT slotId FROM workout_schedule_placements")
        assertEquals(2, slots.size)
        qa.openPlanCalendar()
        qa.waitText("Push Day")
        qa.waitText("Pull Day")
        qa.shot("reactivation-both-saturday.png")
        qa.click("app-bottom-workout-action")
        qa.waitText(qa.string(R.string.quick_start_today_section))
        qa.waitText("Push Day")
        qa.waitText("Pull Day")
        qa.device.pressBack()
        qa.openPlanCalendar()

        finishOne(qa)
        val sessions = qa.query("SELECT templateName, status, scheduledWorkoutId FROM workout_sessions")
        assertEquals(1, sessions.size)
        assertEquals("COMPLETED", sessions[0][1])
        assertNotEquals("null", sessions[0][2])
        qa.waitText(qa.string(R.string.plan_calendar_planned))
        assertNotNull(qa.findTag("calendar-planned-outline"))
        assertNull(qa.findTag("calendar-completed-fill"))

        finishOne(qa)
        val both = qa.query("SELECT templateName, status, scheduledWorkoutId FROM workout_sessions ORDER BY id")
        assertEquals(2, both.size)
        assertTrue(both.all { it[1] == "COMPLETED" && it[2] != "null" })
        assertEquals(setOf("Push Day", "Pull Day"), both.map { it[0] }.toSet())
        assertNotEquals(both[0][2], both[1][2])
        assertNotNull(qa.findTag("calendar-completed-fill"))
        qa.shot("reactivation-saturday-filled.png")
    }

    @Test
    fun activeEditConfirmsAndKeepsTodayWhileTomorrowGainsTheWorkout() {
        val qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val day = today.dayOfWeek.value - 1
        val nextSameDay = today.plusDays(7)
        qa.openPlanSchedules()
        qa.createWeekly("Active", day, "Push Day")
        qa.activateAll()
        val scheduleId = qa.scheduleIds().single()
        qa.clickText("Active")
        qa.waitTag("schedule-editor-root")
        qa.addWorkout(day, "Pull Day")
        qa.clickEditorSave()
        qa.waitText(qa.string(R.string.schedule_editor_active_update_title))
        qa.waitText(qa.string(R.string.schedule_editor_active_update_message))
        qa.clickText(qa.string(R.string.schedule_editor_active_update_keep))
        assertTrue(
            qa.device.wait(
                Until.gone(By.text(qa.string(R.string.schedule_editor_active_update_title))),
                8_000
            )
        )
        qa.waitTag("schedule-editor-root")
        qa.scrollUntilVisible("Pull Day")
        assertNotNull(qa.device.findObject(By.text("Pull Day")))
        assertEquals(
            listOf("Push Day"),
            qa.query("SELECT templateName FROM workout_schedule_placements ORDER BY id").map { it[0] }
        )

        qa.clickEditorSave()
        qa.waitText(qa.string(R.string.schedule_editor_active_update_title))
        qa.clickText(qa.string(R.string.schedule_editor_active_update_confirm))
        assertTrue(qa.device.wait(Until.gone(By.res("schedule-editor-root")), 8_000))
        val activation = qa.query("SELECT id, stoppedOn FROM workout_schedule_activations").single()
        assertEquals("null", activation[1])
        val revisions = qa.query("SELECT effectiveFrom FROM workout_schedule_revisions ORDER BY effectiveFrom")
        assertEquals(listOf(today.toString(), tomorrow.toString()), revisions.map { it[0] })
        val tomorrowNames = qa.query(
            """
            SELECT p.templateName
            FROM workout_schedule_placements p
            JOIN workout_schedule_revisions r ON r.id = p.revisionId
            WHERE r.effectiveFrom = '$tomorrow'
            ORDER BY p.position
            """.trimIndent()
        ).map { it[0] }
        assertEquals(listOf("Push Day", "Pull Day"), tomorrowNames)

        qa.openPlanCalendar()
        qa.waitText("Push Day")
        assertNull(qa.device.findObject(By.text("Pull Day")))
        val nextDay = "plan-day-$nextSameDay"
        val width = qa.device.displayWidth
        repeat(3) {
            if (qa.findTag(nextDay) != null) return@repeat
            val anchor = qa.findTag("plan-calendar-pager")
            val y = anchor?.visibleBounds?.centerY() ?: (qa.device.displayHeight / 3)
            qa.device.swipe((width * 0.82f).toInt(), y, (width * 0.18f).toInt(), y, 40)
            qa.device.waitForIdle()
        }
        qa.click(nextDay)
        qa.waitText("Pull Day")
        qa.waitText("Push Day")
        qa.shot("active-edit-next-week.png")
        assertEquals(scheduleId, qa.scheduleIds().single())
    }

    private fun finishOne(qa: QaDevice) {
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
