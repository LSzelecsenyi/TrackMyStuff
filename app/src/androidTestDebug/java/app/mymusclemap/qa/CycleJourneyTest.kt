package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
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
import java.util.Locale

/** A/B alternation, copy, independent Week B, and a custom cycle across a calendar week. */
@RunWith(AndroidJUnit4::class)
class CycleJourneyTest {
    private lateinit var qa: QaDevice

    @Before
    fun setUp() {
        qa = QaDevice(UiDevice.getInstance(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()))
    }

    @Test
    fun abCycleAlternatesCopiesAndKeepsSlotIdentity() {
        val friday = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.click("schedule-list-add")
        qa.waitText(qa.string(R.string.schedules_create_title))
        qa.device.wait(Until.findObject(By.clazz("android.widget.EditText")), QaDevice.TIMEOUT).text = "Split"
        qa.clickText(qa.string(R.string.action_save))
        qa.waitTag("schedule-editor-root")
        qa.click("schedule-editor-mode-AB")
        qa.addWorkout(friday, "Push Day")
        qa.revealText(qa.string(R.string.schedule_editor_week_b))
        qa.clickText(qa.string(R.string.schedule_editor_week_b))
        qa.addWorkout(friday + 7, "Pull Day")
        qa.clickSave()
        qa.activateAll()
        qa.openPlanCalendar()
        qa.waitText("Push Day")
        qa.shot("s152-ab-week-a.png")
        val before = qa.query(
            "SELECT dayIndex, slotId, templateId FROM workout_schedule_placements ORDER BY dayIndex"
        )
        val weekA = before.first { it[0] == friday.toString() }
        val weekB = before.first { it[0] == (friday + 7).toString() }
        assertNotEquals(weekA[1], weekB[1])

        showDate(LocalDate.now().plusDays(7))
        qa.scrollUntilVisible("Pull Day")
        qa.waitText("Pull Day")
        qa.shot("s152-ab-week-b.png")

        qa.openPlanSchedules()
        qa.clickText("Split")
        qa.waitTag("schedule-editor-root")
        qa.revealText(qa.string(R.string.schedule_editor_week_b))
        qa.clickText(qa.string(R.string.schedule_editor_week_b))
        qa.revealText(qa.string(R.string.schedule_editor_copy_week))
        qa.click("schedule-editor-copy")
        if (qa.device.wait(Until.hasObject(By.text(qa.string(R.string.schedule_editor_copy_title))), 4_000)) {
            qa.clickText(qa.string(R.string.action_continue))
        }
        qa.scrollUntilVisible(qa.string(R.string.schedule_editor_replace))
        qa.clickText(qa.string(R.string.schedule_editor_replace))
        qa.waitText(qa.string(R.string.schedule_editor_pick_title))
        val pull = qa.device.wait(
            Until.findObject(By.clazz("android.widget.Button").text("Pull Day")),
            QaDevice.TIMEOUT
        ) ?: qa.device.findObject(By.text("Pull Day"))
        check(pull != null)
        pull.click()
        qa.clickSave()
        val after = qa.query(
            "SELECT dayIndex, slotId, templateName FROM workout_schedule_placements ORDER BY dayIndex"
        )
        val keptA = after.first { it[0] == friday.toString() }
        val editedB = after.first { it[0] == (friday + 7).toString() }
        assertEquals(weekA[1], keptA[1])
        assertEquals("Push Day", keptA[2])
        assertEquals("Pull Day", editedB[2])
        assertNotEquals(keptA[1], editedB[1])
        qa.openPlanCalendar()
        qa.waitText("Push Day")
        val nextFriday = LocalDate.now().plusDays(7)
        showDate(nextFriday)
        assertSelectedDay(nextFriday, "Pull Day", qa.string(R.string.schedule_editor_week_b))
        showDate(LocalDate.now())
        assertSelectedDay(LocalDate.now(), "Push Day", qa.string(R.string.schedule_editor_week_a))
        showDate(nextFriday)
        assertSelectedDay(nextFriday, "Pull Day", qa.string(R.string.schedule_editor_week_b))
        qa.shot("s153-ab-after-edit.png")
    }

    @Test
    fun customCycleRepeatsAcrossACalendarWeek() {
        qa.openPlanSchedules()
        qa.click("schedule-list-add")
        qa.waitText(qa.string(R.string.schedules_create_title))
        qa.device.wait(Until.findObject(By.clazz("android.widget.EditText")), QaDevice.TIMEOUT).text = "Block"
        qa.clickText(qa.string(R.string.action_save))
        qa.waitTag("schedule-editor-root")
        qa.click("schedule-editor-mode-CUSTOM")
        qa.clickText("+")
        qa.addWorkout(0, "Push Day")
        qa.addWorkout(7, "Pull Day")
        qa.clickSave()
        qa.activateAll()
        qa.openPlanCalendar()
        val today = LocalDate.now()
        qa.waitText(today.format(LONG_DATE))
        qa.waitText("Push Day")
        qa.shot("s152-custom-start.png")
        val daySeven = today.plusDays(7)
        showDate(daySeven)
        qa.scrollUntilVisible("Pull Day")
        qa.waitText("Pull Day")
        qa.shot("s152-custom-next-week.png")
        val rows = qa.query("SELECT dayIndex, templateName FROM workout_schedule_placements ORDER BY dayIndex")
        assertEquals(listOf("0", "Push Day"), listOf(rows[0][0], rows[0][1]))
        assertEquals(listOf("7", "Pull Day"), listOf(rows[1][0], rows[1][1]))
        assertTrue(rows.size == 2)
    }

    private fun assertSelectedDay(date: LocalDate, workout: String, week: String) {
        qa.waitTag("plan-selected-$date")
        qa.scrollUntilVisible(workout)
        qa.waitText(workout)
        check(qa.device.findObject(By.textContains(week)) != null) {
            "Missing $week under $date"
        }
        val other = if (workout == "Pull Day") "Push Day" else "Pull Day"
        check(qa.device.findObject(By.text(other)) == null) {
            "$date still shows $other"
        }
    }

    private fun showDate(date: LocalDate) {
        if (qa.findTag("plan-calendar") == null) {
            qa.openPlanCalendar()
        }
        val described = date.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US))
        if (qa.device.findObject(By.descContains(described)) == null) {
            val expand = qa.device.findObject(By.desc(qa.string(R.string.calendar_show_month)))
                ?: qa.findTag("plan-calendar-expand")
            check(expand != null) { "Missing month expand\n" }
            val bounds = expand.visibleBounds
            qa.device.click(bounds.centerX(), bounds.centerY())
            qa.device.waitForIdle()
            qa.waitTag("calendar-month-grid")
        }
        val day = qa.device.wait(Until.findObject(By.descContains(described)), QaDevice.TIMEOUT)
        check(day != null) { "Missing $described" }
        val bounds = day.visibleBounds
        qa.device.click(bounds.centerX(), bounds.centerY())
        qa.device.waitForIdle()
        qa.waitText(date.format(LONG_DATE))
        val collapse = qa.device.findObject(By.desc(qa.string(R.string.calendar_show_week)))
        if (collapse != null) {
            val collapseBounds = collapse.visibleBounds
            qa.device.click(collapseBounds.centerX(), collapseBounds.centerY())
            qa.device.waitForIdle()
        }
    }

    private companion object {
        val LONG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.US)
    }
}
