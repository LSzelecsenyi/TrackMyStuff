package app.mymusclemap.ui.plan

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
class PlanScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun calendarIsTheHostedScreenAndSchedulesReusesTheSuppliedScreen() {
        composeRule.setContent {
            WeightTrackerThemeForPreview {
                PlanScreen(
                    calendar = {
                        Text("plan-calendar-body", modifier = Modifier.testTag(PLAN_CALENDAR))
                    },
                    schedules = {
                        Text("schedule-manager", modifier = Modifier.testTag(SCHEDULES))
                    }
                )
            }
        }
        composeRule.onNodeWithTag(PLAN_TAB_CALENDAR).assertIsDisplayed()
        composeRule.onNodeWithTag(PLAN_TAB_SCHEDULES).assertIsDisplayed()
        composeRule.onNodeWithTag(PLAN_CALENDAR).assertIsDisplayed()
        composeRule.onNodeWithTag(SCHEDULES).assertDoesNotExist()
        composeRule.onNodeWithTag(PLAN_TAB_SCHEDULES).performClick()
        composeRule.onNodeWithTag(SCHEDULES).assertIsDisplayed()
        composeRule.onNodeWithTag(PLAN_CALENDAR).assertDoesNotExist()
    }

    @Test
    fun selectedScheduleTabSurvivesLeavingAndReturning() {
        lateinit var nav: NavHostController
        composeRule.setContent {
            nav = rememberNavController()
            WeightTrackerThemeForPreview {
                NavHost(navController = nav, startDestination = AppRoutes.OVERVIEW) {
                    composable(AppRoutes.OVERVIEW) {
                        Text("overview", modifier = Modifier.testTag("overview"))
                    }
                    composable(AppRoutes.PLAN) {
                        PlanScreen(
                            calendar = {
                                Text("plan-calendar-body", modifier = Modifier.testTag(PLAN_CALENDAR))
                            },
                            schedules = {
                                Text("schedule-manager", modifier = Modifier.testTag(SCHEDULES))
                            }
                        )
                    }
                }
            }
        }
        composeRule.runOnIdle { nav.navigateRoot(AppRoutes.PLAN) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(PLAN_TAB_SCHEDULES).performClick()
        composeRule.onNodeWithTag(SCHEDULES).assertIsDisplayed()
        composeRule.runOnIdle { nav.navigateRoot(AppRoutes.OVERVIEW) }
        composeRule.waitForIdle()
        composeRule.runOnIdle { nav.navigateRoot(AppRoutes.PLAN) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SCHEDULES).assertIsDisplayed()
        composeRule.onNodeWithTag(PLAN_CALENDAR).assertDoesNotExist()
    }

    @Test
    fun selectedTabSurvivesConfigurationChange() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            WeightTrackerThemeForPreview {
                PlanScreen(
                    calendar = {
                        Text("plan-calendar-body", modifier = Modifier.testTag(PLAN_CALENDAR))
                    },
                    schedules = {
                        Text("schedule-manager", modifier = Modifier.testTag(SCHEDULES))
                    }
                )
            }
        }
        composeRule.onNodeWithTag(PLAN_TAB_SCHEDULES).performClick()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag(SCHEDULES).assertIsDisplayed()
        composeRule.onNodeWithTag(PLAN_CALENDAR).assertDoesNotExist()
    }

    private companion object {
        const val SCHEDULES = "hosted-schedules"
    }
}
