package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import app.mymusclemap.WeightTrackerApplication
import app.mymusclemap.data.repository.SchedulingEntitlementReconciler
import app.mymusclemap.data.repository.SchedulingReconciliationPolicy
import app.mymusclemap.domain.entitlement.EntitlementSources
import app.mymusclemap.domain.entitlement.SubscriptionEntitlement
import app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Real reconciler with synthetic verified evidence. Debug PRO is not the authority.
 * The following process reads Force Free.
 */
@RunWith(AndroidJUnit4::class)
class EntitlementJourneyTest {
    private lateinit var qa: QaDevice

    @Before
    fun setUp() {
        qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    @Test
    fun verifiedLossStopsSchedulesSuspendsManualsAndDoesNotReactivateOnRenewal() {
        val today = LocalDate.now()
        val friday = today.dayOfWeek.value - 1
        qa.openPlanSchedules()
        qa.createWeekly("Keep", friday, "Push Day")
        qa.createWeekly("Drop", friday, "Pull Day")
        qa.activateAll()
        qa.openPlanCalendar()
        qa.click("plan-add-workout")
        qa.waitText(qa.string(R.string.schedule_editor_pick_title))
        qa.clickText("Pull Day")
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

        val zone = ZoneId.systemDefault()
        val expiry = today.atStartOfDay(zone).toInstant()
        reconcile(expiry, entitled = true)
        qa.openPlanSchedules()
        qa.waitText(qa.string(R.string.schedules_status_entitlement))
        qa.shot("s152-entitlement-stopped.png")
        val stopped = qa.query("SELECT id, stoppedOn, stopReason, openScheduleId FROM workout_schedule_activations")
        assertEquals(2, stopped.size)
        assertTrue(stopped.all { it[1] == today.toString() && it[2] == "ENTITLEMENT" && it[3] == "null" })
        val manual = qa.query(
            "SELECT entitlementSuspendedOn, cancelledAt FROM scheduled_workouts WHERE activationId IS NULL"
        ).single()
        assertEquals(today.toString(), manual[0])
        assertEquals("null", manual[1])
        val keptSession = qa.query("SELECT id, status, scheduledWorkoutId FROM workout_sessions").single()
        assertEquals(completed[0], keptSession[0])
        assertEquals("COMPLETED", keptSession[1])
        val completedRow = qa.query(
            "SELECT entitlementSuspendedOn FROM scheduled_workouts WHERE id = ${completed[1]}"
        ).single()
        assertEquals("null", completedRow[0])

        reconcile(expiry.plus(30, ChronoUnit.DAYS), entitled = true)
        val afterRenewal = qa.query("SELECT stoppedOn, openScheduleId FROM workout_schedule_activations")
        assertEquals(stopped.map { it[1] }, afterRenewal.map { it[0] })
        assertTrue(afterRenewal.all { it[1] == "null" })
        qa.openPlanSchedules()
        qa.waitText(qa.string(R.string.schedules_status_entitlement))

        val keepId = qa.query("SELECT id FROM workout_schedules WHERE name = 'Keep'").single()[0]
        qa.click("schedule-overflow-$keepId")
        qa.clickText(qa.string(R.string.schedules_action_reactivate))
        qa.waitText(qa.string(R.string.schedules_activate_title))
        qa.clickAction(qa.string(R.string.schedules_activate_confirm))
        val activations = qa.query(
            "SELECT scheduleId, id, stoppedOn FROM workout_schedule_activations ORDER BY id"
        )
        assertEquals(3, activations.size)
        assertNotEquals(activations[0][1], activations[2][1])
        assertEquals("null", activations.last()[2])
        assertEquals(completed, qa.query("SELECT id, scheduledWorkoutId, status FROM workout_sessions").single())
        qa.shot("s152-explicit-reactivation.png")
        QaIsolation.armFree(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    private fun reconcile(paidUntil: java.time.Instant, entitled: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = (context.applicationContext as WeightTrackerApplication).container!!.database
        val sources = EntitlementSources(subscription = SubscriptionEntitlement(paidUntilInclusive = paidUntil))
        val evidence = SubscriptionReconciliationEvidence(
            hasSnapshot = true,
            paidUntil = paidUntil,
            entitled = entitled,
            refreshFinished = true,
            acceptedThisProcess = true
        )
        runBlocking {
            SchedulingReconciliationPolicy.forcing {
                SchedulingEntitlementReconciler(
                    database,
                    Clock.systemDefaultZone(),
                    { sources },
                    { evidence }
                ).reconcile()
            }
        }
    }
}

/** New process after [EntitlementJourneyTest] armed Force Free. Does not reseed or grant PRO. */
@RunWith(AndroidJUnit4::class)
class EntitlementFreeJourneyTest {
    private lateinit var device: UiDevice

    @Test
    fun freeCanInspectAndDeleteAStoppedScheduleAndStartAnUnscheduledWorkout() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val user = device.executeShellCommand("am get-current-user").trim()
        device.executeShellCommand("input keyevent KEYCODE_WAKEUP")
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand(
            "am start --user $user -n com.strictworkout.app.debug/app.mymusclemap.MainActivity"
        )
        waitTag("app-bottom-plan")
        click("app-bottom-plan")
        click("plan-tab-schedules")
        if (device.wait(Until.hasObject(By.text("Drop")), 8_000)) {
            waitText(string(R.string.schedules_status_entitlement))
            device.executeShellCommand("screencap -p /sdcard/s152-free-retained.png")
            val dropId = query("SELECT id FROM workout_schedules WHERE name = 'Drop'").single()[0]
            click("schedule-overflow-$dropId")
            clickText(string(R.string.action_delete))
            clickText(string(R.string.action_delete))
            assertTrue(device.wait(Until.gone(By.text("Drop")), 8_000))
        }
        val sessions = query("SELECT status FROM workout_sessions")
        assertTrue(sessions.any { it[0] == "COMPLETED" })
        click("app-bottom-workout-action")
        waitText(string(R.string.start_workout_title))
        if (device.findObject(By.text("Pull Day")) == null) {
            val width = device.displayWidth
            val height = device.displayHeight
            device.swipe(width / 2, (height * 0.82f).toInt(), width / 2, (height * 0.45f).toInt(), 30)
            device.waitForIdle()
        }
        clickText("Pull Day")
        waitTag("workout-finish-cta")
        val started = query("SELECT id, status, scheduledWorkoutId FROM workout_sessions ORDER BY id").last()
        assertEquals("IN_PROGRESS", started[1])
        assertEquals("null", started[2])
        device.executeShellCommand("screencap -p /sdcard/s153-free-unscheduled.png")
        val back = device.wait(Until.findObject(By.desc(string(R.string.action_back))), 20_000)
        check(back != null)
        val backBounds = back.visibleBounds
        device.click(backBounds.centerX(), backBounds.centerY())
        device.waitForIdle()
        click("app-bottom-workout-action")
        waitText(string(R.string.action_continue))
        clickText(string(R.string.action_continue))
        waitTag("workout-finish-cta")
        val resumed = query("SELECT id, status, scheduledWorkoutId FROM workout_sessions ORDER BY id").last()
        assertEquals(started[0], resumed[0])
        assertEquals("IN_PROGRESS", resumed[1])
        assertEquals("null", resumed[2])
    }

    private fun click(tag: String) {
        val node = waitTag(tag)
        node.click()
        device.waitForIdle()
    }

    private fun clickText(value: String) {
        val node = device.wait(Until.findObject(By.text(value)), 20_000)
        check(node != null) { value }
        val bounds = node.visibleBounds
        device.click(bounds.centerX(), bounds.centerY())
        device.waitForIdle()
    }

    private fun waitText(value: String) {
        assertTrue(device.wait(Until.hasObject(By.text(value)), 30_000))
    }

    private fun waitTag(tag: String): androidx.test.uiautomator.UiObject2 {
        val node = device.wait(Until.findObject(By.res(tag)), 30_000)
        check(node != null) { tag }
        return node
    }

    private fun string(id: Int): String {
        return InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
    }

    private fun query(sql: String): List<List<String>> {
        val database = app.mymusclemap.data.local.WeightDatabase.create(
            InstrumentationRegistry.getInstrumentation().targetContext,
            app.mymusclemap.domain.account.accountDatabaseName(QaIsolation.USER_ID),
            allowMainThreadQueries = true
        )
        val rows = mutableListOf<List<String>>()
        database.openHelper.readableDatabase.query(sql).use { cursor ->
            while (cursor.moveToNext()) {
                rows += (0 until cursor.columnCount).map { index ->
                    if (cursor.isNull(index)) "null" else cursor.getString(index)
                }
            }
        }
        database.close()
        return rows
    }
}
