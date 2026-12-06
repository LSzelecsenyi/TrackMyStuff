package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the cycle editor on an isolated QA account and records the redesigned layout.
 */
@RunWith(AndroidJUnit4::class)
class EditorUxJourneyTest {
    private lateinit var qa: QaDevice

    @Before
    fun setUp() {
        qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    @Test
    fun cardsMoveSheetOverflowAndAbWeek() {
        qa.openPlanSchedules()
        qa.click("schedule-list-add")
        qa.waitText(qa.string(R.string.schedules_create_title))
        val field = qa.device.wait(Until.findObject(By.clazz("android.widget.EditText")), QaDevice.TIMEOUT)
        check(field != null) { "Missing schedule name field" }
        field.text = "Visual"
        qa.clickText(qa.string(R.string.action_save))
        qa.waitTag("schedule-editor-root")
        qa.shot("editor-ux-empty.png")
        assertNotNull(qa.findTag("schedule-editor-add-0"))
        assertNull(qa.findTag("schedule-editor-slot--1"))

        qa.addWorkout(0, "Push Day")
        qa.shot("editor-ux-one.png")
        assertNull(qa.findTag("schedule-editor-move--1"))
        assertNull(qa.device.findObject(By.text(qa.string(R.string.schedule_editor_move_up))))
        assertNull(qa.device.findObject(By.text(qa.string(R.string.schedule_editor_previous_day))))
        assertNotNull(qa.device.findObject(By.text(qa.string(R.string.schedule_editor_next_day))))
        assertNotNull(qa.device.findObject(By.text(qa.string(R.string.schedule_editor_delete))))
        qa.shot("editor-ux-direct.png")

        qa.addWorkout(0, "Pull Day")
        qa.addWorkout(0, "Push Day")
        qa.scrollToTag("schedule-editor-slot--1")
        assertTrue(topOf("schedule-editor-slot--1") < topOf("schedule-editor-slot--2"))
        qa.shot("editor-ux-three.png")
        openMove(-1)
        assertNull(qa.device.findObject(By.text(qa.string(R.string.schedule_editor_move_up))))
        assertNotNull(qa.device.findObject(By.text(qa.string(R.string.schedule_editor_move_down))))
        qa.shot("editor-ux-move-first.png")
        qa.device.pressBack()
        assertTrue(qa.device.wait(Until.gone(By.text(qa.string(R.string.schedule_editor_move_down))), 8_000))
        assertTrue(topOf("schedule-editor-slot--1") < topOf("schedule-editor-slot--2"))
        openMove(-1)
        qa.clickText(qa.string(R.string.schedule_editor_move_down))
        assertTrue(qa.device.wait(Until.gone(By.text(qa.string(R.string.schedule_editor_move_down))), 8_000))
        qa.scrollToTag("schedule-editor-slot--2")
        assertTrue(topOf("schedule-editor-slot--2") < topOf("schedule-editor-slot--1"))
        qa.shot("editor-ux-reordered.png")

        qa.shot("editor-ux-delete.png")
        qa.click("schedule-editor-remove--3")
        assertTrue(qa.device.wait(Until.gone(By.res("schedule-editor-slot--3")), 8_000))
        assertNotNull(qa.findTag("schedule-editor-slot--1"))
        assertNotNull(qa.findTag("schedule-editor-slot--2"))
        qa.shot("editor-ux-removed.png")

        qa.click("schedule-editor-replace--2")
        qa.waitText(qa.string(R.string.schedule_editor_pick_title))
        qa.shot("editor-ux-replace.png")
        qa.clickText("Push Day")
        assertTrue(qa.device.wait(Until.gone(By.text(qa.string(R.string.schedule_editor_pick_title))), 8_000))
        assertNotNull(qa.findTag("schedule-editor-slot--2"))

        qa.click("schedule-editor-mode-AB")
        qa.waitText(qa.string(R.string.schedule_editor_week_b))
        qa.shot("editor-ux-ab.png")
        qa.clickText(qa.string(R.string.schedule_editor_week_b))
        qa.waitTag("schedule-editor-add-7")
        assertNull(qa.findTag("schedule-editor-slot--1"))
        qa.shot("editor-ux-ab-empty.png")

        qa.clickSave()
        qa.waitText("Visual")
        qa.shot("editor-ux-saved.png")
        qa.device.pressBack()
        qa.shot("editor-ux-back.png")
    }

    private fun openMove(key: Long) {
        qa.click("schedule-editor-move-$key")
        qa.waitText(qa.string(R.string.schedule_editor_next_day))
    }

    private fun topOf(tag: String): Int {
        return checkNotNull(qa.findTag(tag)) { "Missing $tag" }.visibleBounds.top
    }
}
