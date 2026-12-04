package app.mymusclemap.ui.navigation

import app.mymusclemap.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigationTest {
    @Test
    fun bottomNavigationContainsOverviewLibraryPlanAndProgress() {
        assertEquals(4, AppNavigation.rootTabs.size)
        assertEquals(
            listOf(
                R.string.nav_dashboard,
                R.string.nav_library,
                R.string.nav_plan,
                R.string.nav_progress
            ),
            AppNavigation.rootTabs.map { it.labelRes }
        )
        assertEquals(
            listOf(
                AppRoutes.OVERVIEW,
                AppRoutes.LIBRARY,
                AppRoutes.PLAN,
                AppRoutes.PROGRESS
            ),
            AppNavigation.rootTabs.map { it.route }
        )
        assertFalse(AppNavigation.rootTabs.any { it.route == AppRoutes.JOURNAL })
        assertFalse(AppNavigation.rootTabs.any { it.route == AppRoutes.STATISTICS_GRAPH })
        assertFalse(AppNavigation.rootTabs.any { it.route == AppRoutes.TEMPLATES })
        assertFalse(AppNavigation.rootTabs.any { it.route == AppRoutes.EXERCISES })
        assertFalse(AppNavigation.rootTabs.any { it.route == AppRoutes.SETTINGS })
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.LIBRARY))
        assertEquals(AppRoutes.LIBRARY, AppNavigation.bottomTabRoute(AppRoutes.LIBRARY))
        assertEquals(AppRoutes.LIBRARY, AppNavigation.bottomTabRoute(AppRoutes.TEMPLATES))
        assertEquals(AppRoutes.LIBRARY, AppNavigation.bottomTabRoute(AppRoutes.EXERCISES))
    }

    @Test
    fun settingsIsNotABottomNavigationDestination() {
        assertFalse(AppNavigation.isSettingsBottomDestination())
        assertFalse(AppNavigation.rootTabs.any { it.route == AppRoutes.SETTINGS })
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.SETTINGS))
    }

    @Test
    fun settingsIsReachableFromEachRootScreen() {
        AppNavigation.rootTabs.forEach { tab ->
            val navigation = AppNavigation.openSettings(fromRoute = tab.route)
            assertEquals(AppRoutes.SETTINGS, navigation.targetRoute)
            assertEquals(tab.route, navigation.backTarget)
            assertTrue(navigation.shouldPush)
        }
    }

    @Test
    fun backFromSettingsReturnsToOriginatingRoot() {
        val fromJournal = AppNavigation.openSettings(AppRoutes.JOURNAL)
        assertEquals(AppRoutes.JOURNAL, fromJournal.backTarget)
        val fromOverview = AppNavigation.openSettings(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.OVERVIEW, fromOverview.backTarget)
    }

    @Test
    fun helpOpensFromSettingsWithoutDuplicatingAndHidesBottomBar() {
        val navigation = AppNavigation.openHelp(AppRoutes.SETTINGS)
        assertEquals(AppRoutes.HELP, navigation.targetRoute)
        assertEquals(AppRoutes.SETTINGS, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.openHelp(AppRoutes.HELP).shouldPush)
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.HELP))
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.HELP, AppRoutes.HELP))
        assertTrue(AppNavigation.shouldNavigate(AppRoutes.SETTINGS, AppRoutes.HELP))
    }

    @Test
    fun privacyOpensFromSettingsWithoutDuplicatingAndHidesBottomBar() {
        val navigation = AppNavigation.openPrivacy(AppRoutes.SETTINGS)
        assertEquals(AppRoutes.PRIVACY, navigation.targetRoute)
        assertEquals(AppRoutes.SETTINGS, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.openPrivacy(AppRoutes.PRIVACY).shouldPush)
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.PRIVACY))
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.PRIVACY, AppRoutes.PRIVACY))
        assertTrue(AppNavigation.shouldNavigate(AppRoutes.SETTINGS, AppRoutes.PRIVACY))
    }

    @Test
    fun progressHostsStatisticsAndKeepsDetailRoutesOffTheBar() {
        val navigation = AppNavigation.openStatistics(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.PROGRESS, navigation.targetRoute)
        assertEquals(AppRoutes.OVERVIEW, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.openStatistics(AppRoutes.PROGRESS).shouldPush)
        assertFalse(AppNavigation.openStatistics(AppRoutes.PROGRESS_HOME).shouldPush)
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.PROGRESS_HOME))
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.PLAN))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.STATISTICS_MUSCLES))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.STATISTICS_EXERCISES))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.REPORTS))
        assertEquals(AppRoutes.PROGRESS, AppNavigation.bottomTabRoute(AppRoutes.PROGRESS_HOME))
        assertEquals(AppRoutes.PROGRESS, AppNavigation.bottomTabRoute(AppRoutes.STATISTICS))
        assertEquals(AppRoutes.PROGRESS, AppNavigation.bottomTabRoute(AppRoutes.JOURNAL))
        assertEquals(AppRoutes.OVERVIEW, AppNavigation.backFromRootTab(AppRoutes.PROGRESS_HOME))
        assertEquals(AppRoutes.OVERVIEW, AppNavigation.backFromRootTab(AppRoutes.PLAN))
        assertTrue(AppNavigation.rootTabs.any { it.route == AppRoutes.PROGRESS })
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.PROGRESS, AppRoutes.PROGRESS))
        assertTrue(AppNavigation.shouldNavigate(AppRoutes.OVERVIEW, AppRoutes.PROGRESS))
    }

    @Test
    fun proBenefitsFromThePlanEditorPushesAndReturnsToThatEditor() {
        val editor = "${AppRoutes.TEMPLATE_EDITOR}?templateId=4"
        val navigation = AppNavigation.openProBenefits(editor)
        assertEquals(AppRoutes.PRO_BENEFITS, navigation.targetRoute)
        assertEquals(AppRoutes.TEMPLATE_EDITOR, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.PRO_BENEFITS))
        assertFalse(AppNavigation.showsBottomBar(editor))
        assertTrue(AppNavigation.shouldNavigate(editor, AppRoutes.PRO_BENEFITS))
    }

    @Test
    fun proBenefitsFromAnActiveWorkoutPushesAndReturnsToThatWorkout() {
        val navigation = AppNavigation.openProBenefits(AppRoutes.ACTIVE_WORKOUT)
        assertEquals(AppRoutes.PRO_BENEFITS, navigation.targetRoute)
        assertEquals(AppRoutes.ACTIVE_WORKOUT, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.PRO_BENEFITS))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.ACTIVE_WORKOUT))
        assertTrue(AppNavigation.shouldNavigate(AppRoutes.ACTIVE_WORKOUT, AppRoutes.PRO_BENEFITS))
    }

    @Test
    fun proBenefitsFromPlanReturnsToPlan() {
        val navigation = AppNavigation.openProBenefits(AppRoutes.PLAN)
        assertEquals(AppRoutes.PRO_BENEFITS, navigation.targetRoute)
        assertEquals(AppRoutes.PLAN, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.openProBenefits(AppRoutes.PRO_BENEFITS, AppRoutes.PRO_BENEFITS).shouldPush)
    }

    @Test
    fun proBenefitsOpensWithoutDuplicatingAndHidesBottomBar() {
        val fromOverview = AppNavigation.openProBenefits(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.PRO_BENEFITS, fromOverview.targetRoute)
        assertEquals(AppRoutes.OVERVIEW, fromOverview.backTarget)
        assertTrue(fromOverview.shouldPush)
        assertFalse(AppNavigation.openProBenefits(AppRoutes.PRO_BENEFITS).shouldPush)
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.PRO_BENEFITS))
    }

    @Test
    fun proInfoOpensWithoutDuplicatingAndHidesBottomBar() {
        val fromSettings = AppNavigation.openProInfo(AppRoutes.SETTINGS)
        assertEquals(AppRoutes.PRO_INFO, fromSettings.targetRoute)
        assertEquals(AppRoutes.SETTINGS, fromSettings.backTarget)
        assertTrue(fromSettings.shouldPush)
        val fromOverview = AppNavigation.openProInfo(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.OVERVIEW, fromOverview.backTarget)
        assertFalse(AppNavigation.openProInfo(AppRoutes.PRO_INFO).shouldPush)
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.PRO_INFO))
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.PRO_INFO, AppRoutes.PRO_INFO))
        assertTrue(AppNavigation.shouldNavigate(AppRoutes.SETTINGS, AppRoutes.PRO_INFO))
    }

    @Test
    fun exerciseCatalogAndTemplatesOpenFromOverviewWithoutDuplicating() {
        val catalog = AppNavigation.openCatalog(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.EXERCISES, catalog.targetRoute)
        assertEquals(AppRoutes.OVERVIEW, catalog.backTarget)
        assertEquals(AppRoutes.LIBRARY, AppNavigation.catalogEntryPoint())
        assertFalse(AppNavigation.openCatalog(AppRoutes.EXERCISES).shouldPush)
        val templates = AppNavigation.openTemplates(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.TEMPLATES, templates.targetRoute)
        assertEquals(AppRoutes.OVERVIEW, templates.backTarget)
        assertFalse(AppNavigation.openTemplates(AppRoutes.TEMPLATES).shouldPush)
    }

    @Test
    fun exerciseCatalogIsNotPresentedInsideSettings() {
        assertFalse(AppNavigation.settingsContainsCatalog())
        assertTrue(AppNavigation.catalogEntryPoint() != AppRoutes.SETTINGS)
    }

    @Test
    fun rootNavigationDoesNotCreateDuplicateDestinations() {
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.OVERVIEW, AppRoutes.OVERVIEW))
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.JOURNAL, AppRoutes.JOURNAL))
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.SETTINGS, AppRoutes.SETTINGS))
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.EXERCISES, AppRoutes.EXERCISES))
        assertFalse(AppNavigation.shouldNavigate(AppRoutes.TEMPLATES, AppRoutes.TEMPLATES))
        assertTrue(AppNavigation.shouldNavigate(AppRoutes.OVERVIEW, AppRoutes.SETTINGS))
        assertFalse(
            AppNavigation.openSettings(
                fromRoute = AppRoutes.JOURNAL,
                currentRoute = AppRoutes.SETTINGS
            ).shouldPush
        )
    }

    @Test
    fun bottomBarIsVisibleOnOverviewJournalAndRootLists() {
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.OVERVIEW))
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.LIBRARY))
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.PLAN))
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.PROGRESS_HOME))
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.STATISTICS))
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.JOURNAL))
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.EXERCISES))
        assertTrue(AppNavigation.showsBottomBar(AppRoutes.TEMPLATES))
        assertFalse(AppNavigation.showsBottomBar("unknown"))
        assertFalse(AppNavigation.showsBottomBar(null))
    }

    @Test
    fun bottomBarIsHiddenOnActiveEditorsDetailsAndImport() {
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.SETTINGS))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.HEALTH_CONNECT))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.EXERCISE_HISTORY))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.HELP))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.PRIVACY))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.PRO_INFO))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.STATISTICS_GRAPH))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.STATISTICS_MUSCLES))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.STATISTICS_REST))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.MUSCLE_INSIGHTS_PATTERN))
        assertFalse(AppNavigation.showsBottomBar("muscle_insights?muscle=CHEST&period=Weeks4"))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.STATISTICS_EXERCISES))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.STATISTICS_EXERCISE_PATTERN))
        assertFalse(AppNavigation.showsBottomBar("statistics_exercise?exerciseId=4"))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.REPORTS_GRAPH))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.REPORTS))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.REPORT_DETAIL_PATTERN))
        assertFalse(AppNavigation.showsBottomBar("report_detail?kind=Monthly&start=2026-08-01"))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.EXERCISE_EDITOR_PATTERN))
        assertFalse(AppNavigation.showsBottomBar("exercise_editor?exerciseId=12"))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.TEMPLATE_EDITOR_PATTERN))
        assertFalse(AppNavigation.showsBottomBar("template_editor?templateId=4"))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.ACTIVE_WORKOUT_PATTERN))
        assertFalse(AppNavigation.showsBottomBar("active_workout?sessionId=9"))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.WORKOUT_DETAIL_PATTERN))
        assertFalse(AppNavigation.showsBottomBar("workout_detail?sessionId=3"))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.WEIGHT_DETAILS))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.BODY_PROGRESS_GRAPH))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.BODY_MEASUREMENT))
        assertFalse(AppNavigation.showsBottomBar(AppNavigation.bodyMeasurementRoute("THIGH")))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.PROGRESS_PHOTOS))
        assertFalse(AppNavigation.showsBottomBar(AppNavigation.progressPhotoRoute(4)))
        assertFalse(AppNavigation.showsBottomBar(AppNavigation.progressPhotoCompareRoute(2, 7)))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.WORKOUT_IMPORT))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.WORKOUT_COMPLETE))
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.WORKOUT_COMPLETE_PATTERN))
        assertFalse(AppNavigation.showsBottomBar("workout_complete?exercises=4&completedSets=14&durationMillis=3020000"))
    }

    @Test
    fun bodyMeasurementDetailPushesOverBodyProgress() {
        val route = AppNavigation.bodyMeasurementRoute("THIGH")
        assertEquals("body_measurement?type=THIGH", route)
        assertEquals(AppRoutes.BODY_MEASUREMENT, AppNavigation.canonicalRoute(route))
        assertTrue(AppNavigation.shouldNavigate(AppRoutes.WEIGHT_DETAILS, route))
        assertFalse(AppNavigation.shouldNavigate(route, route))
        val backToOverview = AppNavigation.openWeightDetails(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.WEIGHT_DETAILS, backToOverview.targetRoute)
        assertEquals(AppRoutes.OVERVIEW, backToOverview.backTarget)
    }

    @Test
    fun weightDetailsOpensFromOverviewAndHidesBottomBar() {
        val navigation = AppNavigation.openWeightDetails(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.WEIGHT_DETAILS, navigation.targetRoute)
        assertEquals(AppRoutes.OVERVIEW, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.openWeightDetails(AppRoutes.WEIGHT_DETAILS).shouldPush)
    }

    @Test
    fun workoutDetailReturnsToSourceAndDoesNotDuplicate() {
        val fromJournal = AppNavigation.openWorkoutDetail(AppRoutes.PROGRESS_HOME)
        assertEquals(AppRoutes.WORKOUT_DETAIL, fromJournal.targetRoute)
        assertEquals(AppRoutes.PROGRESS_HOME, fromJournal.backTarget)
        assertTrue(fromJournal.shouldPush)
        val fromOverview = AppNavigation.openWorkoutDetail(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.OVERVIEW, fromOverview.backTarget)
        assertEquals(AppRoutes.PROGRESS_HOME, AppNavigation.openWorkoutDetail(AppRoutes.TEMPLATES).backTarget)
        assertFalse(AppNavigation.openWorkoutDetail(AppRoutes.WORKOUT_DETAIL).shouldPush)
        assertFalse(AppNavigation.openWorkoutDetail("workout_detail?sessionId=3").shouldPush)
    }

    @Test
    fun workoutImportOpensFromJournalHidesBottomBarAndDoesNotDuplicate() {
        val navigation = AppNavigation.openWorkoutImport(AppRoutes.PROGRESS_HOME)
        assertEquals(AppRoutes.WORKOUT_IMPORT, navigation.targetRoute)
        assertEquals(AppRoutes.PROGRESS_HOME, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.WORKOUT_IMPORT))
        assertFalse(AppNavigation.openWorkoutImport(AppRoutes.WORKOUT_IMPORT).shouldPush)
        assertEquals(AppRoutes.PROGRESS_HOME, AppNavigation.openWorkoutImport(AppRoutes.WORKOUT_IMPORT).backTarget)
        assertEquals(AppRoutes.LIBRARY, AppNavigation.catalogEntryPoint())
        assertTrue(AppNavigation.catalogEntryPoint() != AppRoutes.WORKOUT_IMPORT)
    }

    @Test
    fun activeWorkoutOpensFromOverviewWithoutDuplicating() {
        val navigation = AppNavigation.openActiveWorkout(AppRoutes.OVERVIEW)
        assertEquals(AppRoutes.ACTIVE_WORKOUT, navigation.targetRoute)
        assertEquals(AppRoutes.OVERVIEW, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertFalse(AppNavigation.openActiveWorkout(AppRoutes.ACTIVE_WORKOUT_PATTERN).shouldPush)
        assertFalse(AppNavigation.openActiveWorkout("active_workout?sessionId=9").shouldPush)
    }

    @Test
    fun workoutCompleteOpensFromActiveWorkoutHidesBottomBarAndReturnsToOverview() {
        val navigation = AppNavigation.openWorkoutComplete(AppRoutes.ACTIVE_WORKOUT)
        assertEquals(AppRoutes.WORKOUT_COMPLETE, navigation.targetRoute)
        assertEquals(AppRoutes.OVERVIEW, navigation.backTarget)
        assertTrue(navigation.shouldPush)
        assertEquals(AppRoutes.OVERVIEW, AppNavigation.leaveWorkoutComplete())
        assertFalse(AppNavigation.openWorkoutComplete(AppRoutes.WORKOUT_COMPLETE).shouldPush)
        assertFalse(AppNavigation.openWorkoutComplete(AppRoutes.WORKOUT_COMPLETE_PATTERN).shouldPush)
        assertFalse(AppNavigation.showsBottomBar(AppRoutes.WORKOUT_COMPLETE))
    }

    @Test
    fun backFromNonDefaultRootReturnsToOverview() {
        assertEquals(AppRoutes.OVERVIEW, AppNavigation.backFromRootTab(AppRoutes.LIBRARY))
        assertEquals(AppRoutes.OVERVIEW, AppNavigation.backFromRootTab(AppRoutes.PLAN))
        assertEquals(AppRoutes.OVERVIEW, AppNavigation.backFromRootTab(AppRoutes.PROGRESS))
        assertEquals(AppRoutes.OVERVIEW, AppNavigation.backFromRootTab(AppRoutes.JOURNAL))
        assertEquals(AppRoutes.OVERVIEW, AppNavigation.backFromRootTab(AppRoutes.STATISTICS))
        assertNull(AppNavigation.backFromRootTab(AppRoutes.OVERVIEW))
        assertNull(AppNavigation.backFromRootTab(AppRoutes.SETTINGS))
        assertNull(AppNavigation.backFromRootTab(AppRoutes.TEMPLATES))
        assertNull(AppNavigation.backFromRootTab(AppRoutes.EXERCISES))
    }
}
