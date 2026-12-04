package app.mymusclemap.ui.progress

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.mymusclemap.ui.navigation.AppRoutes
import app.mymusclemap.ui.navigation.navigateRoot
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class ProgressScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun journalIsSelectedUntilStatisticsIsOpened() {
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                ProgressScreen(
                    journal = { Text("journal-pane", modifier = Modifier.testTag(JOURNAL)) },
                    statistics = { Text("statistics-pane", modifier = Modifier.testTag(STATISTICS)) }
                )
            }
        }
        composeRule.onNodeWithTag(PROGRESS_TAB_JOURNAL).assertIsDisplayed()
        composeRule.onNodeWithTag(PROGRESS_TAB_STATISTICS).assertIsDisplayed()
        composeRule.onNodeWithTag(JOURNAL).assertIsDisplayed()
        composeRule.onNodeWithTag(STATISTICS).assertDoesNotExist()
        composeRule.onNodeWithTag(PROGRESS_TAB_STATISTICS).performClick()
        composeRule.onNodeWithTag(STATISTICS).assertIsDisplayed()
        composeRule.onNodeWithTag(JOURNAL).assertDoesNotExist()
    }

    @Test
    fun selectedTabSurvivesConfigurationChange() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            WeightTrackerThemeForPreview {
                ProgressScreen(
                    journal = { Text("journal-pane", modifier = Modifier.testTag(JOURNAL)) },
                    statistics = { Text("statistics-pane", modifier = Modifier.testTag(STATISTICS)) }
                )
            }
        }
        composeRule.onNodeWithTag(PROGRESS_TAB_STATISTICS).performClick()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag(STATISTICS).assertIsDisplayed()
        composeRule.onNodeWithTag(JOURNAL).assertDoesNotExist()
    }

    @Test
    fun selectedTabSurvivesLeavingAndReturning() {
        lateinit var nav: NavHostController
        composeRule.setContent {
            nav = rememberNavController()
            WeightTrackerThemeForPreview {
                NavHost(navController = nav, startDestination = AppRoutes.OVERVIEW) {
                    composable(AppRoutes.OVERVIEW) {
                        Text("overview", modifier = Modifier.testTag("overview"))
                    }
                    composable(AppRoutes.PROGRESS) {
                        ProgressScreen(
                            journal = { Text("journal-pane", modifier = Modifier.testTag(JOURNAL)) },
                            statistics = { Text("statistics-pane", modifier = Modifier.testTag(STATISTICS)) }
                        )
                    }
                }
            }
        }
        composeRule.runOnIdle { nav.navigateRoot(AppRoutes.PROGRESS) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(PROGRESS_TAB_STATISTICS).performClick()
        composeRule.onNodeWithTag(STATISTICS).assertIsDisplayed()
        composeRule.runOnIdle { nav.navigateRoot(AppRoutes.OVERVIEW) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("overview").assertIsDisplayed()
        composeRule.runOnIdle { nav.navigateRoot(AppRoutes.PROGRESS) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(STATISTICS).assertIsDisplayed()
        composeRule.onNodeWithTag(JOURNAL).assertDoesNotExist()
    }

    private companion object {
        const val JOURNAL = "hosted-journal"
        const val STATISTICS = "hosted-statistics"
    }
}
