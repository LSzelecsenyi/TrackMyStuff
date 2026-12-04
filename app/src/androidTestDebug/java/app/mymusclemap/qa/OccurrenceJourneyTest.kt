package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Move, replace, skip and restore one occurrence without rewriting the parent schedule. */
@RunWith(AndroidJUnit4::class)
class OccurrenceJourneyTest {
    private lateinit var qa: QaDevice

    @Before
    fun setUp() {
        qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    @Test
    fun moveReplaceSkipAndRestoreStayOnTheOccurrence() {
        val today = LocalDate.now()
        val friday = today.dayOfWeek.value - 1
        val saturday = today.plusDays(1)
        qa.openPlanSchedules()
        qa.click("schedule-list-add")
        qa.waitText(qa.string(R.string.schedules_create_title))
        qa.device.wait(Until.findObject(By.clazz("android.widget.EditText")), QaDevice.TIMEOUT).text = "Lift"
        qa.clickText(qa.string(R.string.action_save))
        qa.waitTag("schedule-editor-root")
        qa.addWorkout(friday, "Push Day")
        qa.addWorkout(friday, "Pull Day")
        qa.clickSave()
        qa.activateAll()
        qa.openPlanCalendar()
        qa.waitText("0/2")
        qa.shot("s152-before-move.png")
        val parentBefore = qa.query(
            "SELECT dayIndex, templateName FROM workout_schedule_placements ORDER BY templateName"
        )

        qa.clickText(qa.string(R.string.plan_calendar_move))
        pickDate(saturday)
        selectDescribed(saturday)
        qa.waitText(saturday.format(LONG_DATE))
        qa.waitText("Push Day")
        val moved = qa.query(
            "SELECT id, templateName, scheduledDate, nominalDate FROM scheduled_workouts"
        )
        assertEquals(1, moved.size)
        assertEquals("Push Day", moved[0][1])
        assertEquals(saturday.toString(), moved[0][2])
        assertEquals(today.toString(), moved[0][3])
        qa.shot("s152-moved.png")

        qa.clickText(qa.string(R.string.plan_calendar_replace))
        qa.waitText(qa.string(R.string.schedule_editor_pick_title))
        qa.clickText("Pull Day")
        qa.waitText("Pull Day")
        val replaced = qa.query(
            "SELECT id, templateName, scheduledDate FROM scheduled_workouts"
        )
        assertEquals(moved[0][0], replaced[0][0])
        assertEquals("Pull Day", replaced[0][1])
        assertEquals(saturday.toString(), replaced[0][2])
        val parentAfter = qa.query(
            "SELECT dayIndex, templateName FROM workout_schedule_placements ORDER BY templateName"
        )
        assertEquals(parentBefore, parentAfter)

        selectDate(today)
        qa.waitText("Pull Day")
        qa.clickText(qa.string(R.string.plan_calendar_skip))
        qa.waitText(qa.string(R.string.plan_calendar_skip_title))
        qa.clickAction(qa.string(R.string.plan_calendar_skip))
        qa.waitText(qa.string(R.string.plan_calendar_skipped))
        assertTrue(qa.device.wait(Until.gone(By.text("0/2")), 8_000))
        qa.shot("s152-skipped.png")
        val skipped = qa.query("SELECT id, cancelledAt FROM scheduled_workouts WHERE nominalDate IS NULL OR scheduledDate = '$today'")
        assertTrue(skipped.any { it[1] != "null" })

        qa.clickText(qa.string(R.string.plan_calendar_restore))
        qa.waitText(qa.string(R.string.plan_calendar_restore_title))
        qa.clickAction(qa.string(R.string.plan_calendar_restore))
        qa.waitText(qa.string(R.string.plan_calendar_planned))
        val restored = qa.query(
            "SELECT cancelledAt FROM scheduled_workouts WHERE scheduledDate = '$today'"
        )
        assertEquals("null", restored.single()[0])
        qa.shot("s152-restored.png")
    }

    private fun selectDate(date: LocalDate) {
        selectDescribed(date)
        qa.waitText(date.format(LONG_DATE))
    }

    private fun selectDescribed(date: LocalDate) {
        val described = date.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US))
        val day = qa.device.findObject(By.descContains(described))
        if (day != null) {
            val bounds = day.visibleBounds
            qa.device.click(bounds.centerX(), bounds.centerY())
            qa.device.waitForIdle()
        }
    }

    private fun pickDate(date: LocalDate) {
        val described = date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.US))
        val node = qa.device.wait(Until.findObject(By.textContains(described)), 8_000)
        check(node != null) { "Missing $described" }
        val bounds = node.visibleBounds
        qa.device.click(bounds.centerX(), bounds.centerY())
        qa.device.waitForIdle()
        qa.clickAction(qa.string(R.string.action_save))
    }

    private companion object {
        val LONG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.US)
    }
}
