package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Repeated Start on one occurrence keeps a single session and resumes it. */
@RunWith(AndroidJUnit4::class)
class DuplicateStartJourneyTest {
    private lateinit var qa: QaDevice

    @Before
    fun setUp() {
        qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    @Test
    fun repeatedStartKeepsOneSessionAndResumeReopensIt() {
        val friday = LocalDate.now().dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Once", friday, "Push Day")
        qa.activateAll()
        qa.click("app-bottom-workout-action")
        val starts = qa.device.wait(
            Until.findObjects(By.text(qa.string(R.string.action_start_workout))),
            QaDevice.TIMEOUT
        )
        check(starts != null && starts.size > 1)
        val bounds = starts[1].visibleBounds
        qa.device.click(bounds.centerX(), bounds.centerY())
        qa.device.click(bounds.centerX(), bounds.centerY())
        qa.waitTag("workout-finish-cta")
        val first = qa.query("SELECT id, scheduledWorkoutId, status FROM workout_sessions")
        assertEquals(1, first.size)
        assertEquals("IN_PROGRESS", first[0][2])
        assertEquals(1, qa.query("SELECT id FROM scheduled_workouts").size)

        val back = qa.device.findObject(By.desc(qa.string(R.string.action_back)))
        check(back != null) { "Missing back\n" }
        val backBounds = back.visibleBounds
        qa.device.click(backBounds.centerX(), backBounds.centerY())
        qa.device.waitForIdle()
        qa.click("app-bottom-workout-action")
        val resume = qa.device.wait(Until.findObject(By.text(qa.string(R.string.action_continue))), 8_000)
            ?: qa.device.wait(Until.findObject(By.text(qa.string(R.string.plan_calendar_in_progress))), 8_000)
        check(resume != null) { "Missing resume" }
        val resumeBounds = resume.visibleBounds
        qa.device.click(resumeBounds.centerX(), resumeBounds.centerY())
        qa.waitTag("workout-finish-cta")
        val again = qa.query("SELECT id, scheduledWorkoutId, status FROM workout_sessions")
        assertEquals(first, again)
        qa.shot("s152-resumed.png")
    }
}
