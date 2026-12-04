package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A new instrumentation process. It does not reset schedules, so it reads the
 * A/B edit left by [CycleJourneyTest].
 */
@RunWith(AndroidJUnit4::class)
class CalendarRestartJourneyTest {
    @Test
    fun editedAbCalendarSurvivesProcessRestart() {
        val qa = QaDevice(
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()),
            resetExistingSchedules = false
        )
        qa.openPlanCalendar()
        val today = LocalDate.now()
        val nextFriday = today.plusDays(7)
        showDate(qa, nextFriday)
        assertSelectedDay(qa, nextFriday, "Pull Day", qa.string(R.string.schedule_editor_week_b))
        showDate(qa, today)
        assertSelectedDay(qa, today, "Push Day", qa.string(R.string.schedule_editor_week_a))
        qa.shot("s153-ab-after-restart.png")
    }

    private fun assertSelectedDay(qa: QaDevice, date: LocalDate, workout: String, week: String) {
        qa.waitTag("plan-selected-$date")
        qa.scrollUntilVisible(workout)
        qa.waitText(workout)
        check(qa.device.findObject(By.textContains(week)) != null) { "Missing $week under $date" }
        val other = if (workout == "Pull Day") "Push Day" else "Pull Day"
        check(qa.device.findObject(By.text(other)) == null) { "$date still shows $other" }
    }

    private fun showDate(qa: QaDevice, date: LocalDate) {
        if (qa.findTag("plan-calendar") == null) {
            qa.openPlanCalendar()
        }
        val described = date.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US))
        if (qa.device.findObject(By.descContains(described)) == null) {
            val expand = qa.device.findObject(By.desc(qa.string(R.string.calendar_show_month)))
                ?: qa.findTag("plan-calendar-expand")
            check(expand != null) { "Missing month expand" }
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
