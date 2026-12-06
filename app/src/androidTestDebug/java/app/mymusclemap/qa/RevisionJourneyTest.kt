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

/**
 * A materialized occurrence keeps its id and template after the parent revision
 * stops generating the original nominal day.
 */
@RunWith(AndroidJUnit4::class)
class RevisionJourneyTest {
    private lateinit var qa: QaDevice

    @Before
    fun setUp() {
        qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    @Test
    fun persistedOccurrenceSurvivesAParentRevisionAndStartsOnce() {
        val today = LocalDate.now()
        val friday = today.dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.click("schedule-list-add")
        qa.waitText(qa.string(R.string.schedules_create_title))
        qa.device.wait(Until.findObject(By.clazz("android.widget.EditText")), QaDevice.TIMEOUT).text = "Anchor"
        qa.clickText(qa.string(R.string.action_save))
        qa.waitTag("schedule-editor-root")
        qa.addWorkout(friday, "Push Day")
        qa.clickSave()
        qa.activateAll()
        qa.openPlanCalendar()
        qa.waitText("Push Day")
        qa.clickText(qa.string(R.string.plan_calendar_replace))
        qa.waitText(qa.string(R.string.schedule_editor_pick_title))
        qa.clickText("Pull Day")
        qa.waitText("Pull Day")
        val materialized = qa.query(
            "SELECT id, templateId, templateName, scheduledDate, nominalDate FROM scheduled_workouts"
        ).single()
        assertEquals("Pull Day", materialized[2])
        assertEquals(today.toString(), materialized[3])
        assertEquals(today.toString(), materialized[4])

        qa.openPlanSchedules()
        qa.clickText("Anchor")
        qa.waitTag("schedule-editor-root")
        qa.scrollToTag("schedule-editor-add-$friday")
        qa.clickText(qa.string(R.string.schedule_editor_delete))
        qa.clickSave()
        val revisions = qa.query("SELECT effectiveFrom FROM workout_schedule_revisions ORDER BY id")
        qa.openPlanCalendar()
        qa.waitText("Pull Day")
        qa.waitText(qa.string(R.string.plan_calendar_planned))
        qa.shot("s152-revision-kept.png")
        val kept = qa.query(
            "SELECT id, templateId, templateName, scheduledDate FROM scheduled_workouts"
        ).single()
        assertEquals(materialized[0], kept[0])
        assertEquals(materialized[1], kept[1])
        assertEquals("Pull Day", kept[2])
        assertEquals(today.toString(), kept[3])

        qa.clickText(qa.string(R.string.action_start_workout))
        qa.waitTag("workout-finish-cta")
        val sessions = qa.query("SELECT id, scheduledWorkoutId, status FROM workout_sessions")
        assertEquals(1, sessions.size)
        assertEquals(materialized[0], sessions[0][1])
        assertEquals(revisions.size, qa.query("SELECT id FROM workout_schedule_revisions").size)
    }
}
