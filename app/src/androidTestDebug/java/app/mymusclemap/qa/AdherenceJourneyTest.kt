package app.mymusclemap.qa

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.mymusclemap.R
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Statistics and Reports for isolated historical obligations. */
@RunWith(AndroidJUnit4::class)
class AdherenceJourneyTest {
    private lateinit var qa: QaDevice

    @Before
    fun setUp() {
        qa = QaDevice(UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()))
    }

    @Test
    fun twoCompletedAndOneMissedAreSixtySevenOnStatisticsAndReports() {
        QaHistory.clearAndSeed(qa.fixture.pushTemplateId, QaHistory.Scenario.COMPARISON)
        openStatistics()
        qa.waitText("67%")
        qa.waitText(qa.string(R.string.statistics_scheduling_missed))
        qa.shot("s152-adherence-67.png")
        openNovemberReport()
        qa.waitText("67%")
        scrollUntil("−33 pp")
        qa.waitText("−33 pp")
        qa.shot("s152-report-67.png")
    }

    @Test
    fun twoCompletedAndOneSkippedAreOneHundred() {
        QaHistory.clearAndSeed(qa.fixture.pushTemplateId, QaHistory.Scenario.SKIPPED)
        openStatistics()
        qa.waitText("100%")
        qa.waitText(qa.string(R.string.statistics_scheduling_skipped))
        qa.shot("s152-adherence-100.png")
        openNovemberReport()
        qa.waitText("100%")
        qa.shot("s152-report-100.png")
    }

    @Test
    fun twoCompletedAndOneHistoricalInProgressAreSixtySeven() {
        QaHistory.clearAndSeed(qa.fixture.pushTemplateId, QaHistory.Scenario.IN_PROGRESS)
        openStatistics()
        qa.waitText("67%")
        qa.waitText(qa.string(R.string.statistics_scheduling_in_progress))
        qa.shot("s152-adherence-progress.png")
        openNovemberReport()
        qa.waitText("67%")
    }

    @Test
    fun skippedOnlyHasNoPercentage() {
        QaHistory.clearAndSeed(qa.fixture.pushTemplateId, QaHistory.Scenario.SKIPPED_ONLY)
        openStatistics()
        qa.waitText(qa.string(R.string.statistics_scheduling_skipped))
        qa.waitText(qa.string(R.string.statistics_scheduling_scope))
        assertTrue(qa.device.wait(Until.gone(By.text("100%")), 3_000))
        assertTrue(qa.device.wait(Until.gone(By.text("0%")), 1_000) || qa.device.findObject(By.text("0%")) == null)
        qa.shot("s152-adherence-empty-denominator.png")
    }

    private fun openStatistics() {
        qa.click("app-bottom-progress")
        qa.click("progress-tab-statistics")
        qa.scrollToTag("statistics-scheduling")
    }

    private fun openNovemberReport() {
        qa.scrollToTag("statistics-reports")
        if (qa.findTag("statistics-reports") != null) {
            qa.click("statistics-reports")
        } else {
            qa.clickText(qa.string(R.string.reports_entry_title))
        }
        qa.waitTag("reports-root")
        qa.clickText("November 2026")
        qa.waitTag("report-detail-root")
    }

    private fun scrollUntil(text: String) {
        val width = qa.device.displayWidth
        val height = qa.device.displayHeight
        repeat(6) {
            if (qa.device.findObject(By.text(text)) != null) return
            qa.device.swipe(width / 2, (height * 0.7f).toInt(), width / 2, (height * 0.3f).toInt(), 30)
            qa.device.waitForIdle()
        }
    }
}
