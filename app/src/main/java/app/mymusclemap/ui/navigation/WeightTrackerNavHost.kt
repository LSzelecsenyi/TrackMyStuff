package app.mymusclemap.ui.navigation

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.mymusclemap.R
import app.mymusclemap.WeightViewModelFactory
import app.mymusclemap.data.appbackup.AppBackupSource
import app.mymusclemap.data.appbackup.AppBackupWriteResult
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.entitlement.EffectiveEntitlement
import app.mymusclemap.domain.entitlement.FreeAccessDecision
import app.mymusclemap.domain.entitlement.FreeAccessLogic
import app.mymusclemap.domain.entitlement.ProDiscoveryOfferKind
import app.mymusclemap.domain.entitlement.ProDiscoverySnapshot
import app.mymusclemap.domain.entitlement.StrictOneTimePrompt
import app.mymusclemap.domain.entitlement.selectStrictOneTimePrompt
import app.mymusclemap.domain.entitlement.EntitlementTier
import app.mymusclemap.data.preferences.FounderMilestoneAcknowledgements
import app.mymusclemap.domain.entitlement.FounderProgramRules
import app.mymusclemap.domain.entitlement.FounderProgramStatus
import app.mymusclemap.ui.library.LibraryScreen
import app.mymusclemap.ui.plan.PlanCalendarDestination
import app.mymusclemap.ui.plan.PlanScreen
import app.mymusclemap.ui.plan.ScheduleCycleEditorScreen
import app.mymusclemap.ui.plan.ScheduleCycleEditorViewModel
import app.mymusclemap.ui.plan.ScheduleListScreen
import app.mymusclemap.ui.plan.ScheduleListViewModel
import app.mymusclemap.ui.plan.ScheduleMessage
import app.mymusclemap.ui.progress.ProgressScreen
import app.mymusclemap.ui.founder.FounderMilestone
import app.mymusclemap.ui.founder.overviewFounderMilestone
import app.mymusclemap.ui.founder.FounderProgramUiState
import app.mymusclemap.ui.founder.FounderProgramViewModel
import app.mymusclemap.ui.founder.founderJourney
import app.mymusclemap.ui.founder.presentedChecklist
import app.mymusclemap.ui.membership.membershipPresentation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import app.mymusclemap.domain.reports.ReportPeriod
import app.mymusclemap.domain.onboarding.OnboardingResumeTarget
import app.mymusclemap.domain.workout.ApplyPlanProgressionResult
import app.mymusclemap.domain.workout.LockScreenEnableDecision
import app.mymusclemap.domain.workout.LockScreenEnablePolicy
import app.mymusclemap.domain.workout.WorkoutCompletionSummary
import app.mymusclemap.ui.achievements.AchievementsScreen
import app.mymusclemap.ui.achievements.AchievementsViewModel
import app.mymusclemap.ui.achievements.CelebrationDialog
import app.mymusclemap.ui.achievements.acknowledgeThenNavigate
import app.mymusclemap.ui.achievements.globalCelebrationCandidates
import app.mymusclemap.ui.dashboard.DashboardScreen
import app.mymusclemap.ui.dashboard.DashboardViewModel
import app.mymusclemap.ui.dashboard.BodyMeasurementDetailScreen
import app.mymusclemap.ui.dashboard.WeightDetailsScreen
import app.mymusclemap.ui.dashboard.WeightDetailsViewModel
import app.mymusclemap.ui.progress.ProgressPhotoCompareScreen
import app.mymusclemap.ui.progress.ProgressPhotoViewerScreen
import app.mymusclemap.ui.progress.ProgressPhotosScreen
import app.mymusclemap.ui.entitlement.FreeAccessSelectionScreen
import app.mymusclemap.ui.entitlement.FreeAccessSelectionViewModel
import app.mymusclemap.ui.exercises.ExerciseEditorScreen
import app.mymusclemap.ui.exercises.ExerciseEditorViewModel
import app.mymusclemap.ui.exercises.ExerciseListScreen
import app.mymusclemap.ui.exercises.ExerciseListViewModel
import app.mymusclemap.ui.history.HistoryScreen
import app.mymusclemap.ui.history.HistoryViewModel
import app.mymusclemap.ui.history.WorkoutDetailScreen
import app.mymusclemap.ui.history.WorkoutDetailViewModel
import app.mymusclemap.ui.settings.FeedbackComposer
import app.mymusclemap.ui.onboarding.OnboardingCalendarHistorySpotlight
import app.mymusclemap.ui.onboarding.OnboardingCalendarWeightSpotlight
import app.mymusclemap.ui.onboarding.OnboardingChartSpotlight
import app.mymusclemap.ui.onboarding.OnboardingGuideViewModel
import app.mymusclemap.ui.onboarding.OnboardingHeatmapSpotlight
import app.mymusclemap.ui.onboarding.OnboardingWorkoutSpotlight
import app.mymusclemap.ui.settings.HelpTipsScreen
import app.mymusclemap.ui.settings.PrivacyPolicyScreen
import app.mymusclemap.ui.pro.ProBenefitsScreen
import app.mymusclemap.ui.pro.ProDiscoveryOfferDialog
import app.mymusclemap.ui.pro.ProDiscoveryWarningDialog
import app.mymusclemap.ui.pro.ProInfoScreen
import app.mymusclemap.ui.pro.ProInfoSheet
import app.mymusclemap.data.health.HealthConnectGateway
import app.mymusclemap.domain.health.HealthHistoryAccess
import app.mymusclemap.domain.health.HealthSettingsAction
import app.mymusclemap.ui.health.ExerciseHistoryScreen
import app.mymusclemap.ui.health.HealthConnectDetailScreen
import app.mymusclemap.ui.health.HealthConnectViewModel
import app.mymusclemap.ui.health.RefreshHealthConnectOnResume
import app.mymusclemap.ui.health.openHealthConnectManageAccess
import app.mymusclemap.ui.health.openHealthConnectProviderInstall
import app.mymusclemap.ui.health.rememberHealthConnectPermissionLaunch
import app.mymusclemap.ui.settings.AboutStrictScreen
import app.mymusclemap.ui.settings.AccountMembershipScreen
import app.mymusclemap.ui.settings.AppearancePreferencesScreen
import app.mymusclemap.ui.settings.DataBackupScreen
import app.mymusclemap.ui.settings.HealthConnectSettingsPage
import app.mymusclemap.ui.settings.SettingsScreen
import app.mymusclemap.ui.settings.SettingsViewModel
import app.mymusclemap.ui.settings.TrainingSettingsScreen
import app.mymusclemap.ui.reports.ReportDetailScreen
import app.mymusclemap.ui.reports.ReportsScreen
import app.mymusclemap.ui.reports.ReportsViewModel
import app.mymusclemap.ui.statistics.StatisticsExerciseDetailScreen
import app.mymusclemap.ui.statistics.StatisticsExerciseListScreen
import app.mymusclemap.ui.statistics.StatisticsScreen
import app.mymusclemap.ui.statistics.StatisticsViewModel
import app.mymusclemap.ui.templates.TemplateEditorScreen
import app.mymusclemap.ui.templates.TemplateEditorViewModel
import app.mymusclemap.ui.templates.TemplateListScreen
import app.mymusclemap.ui.templates.TemplateListViewModel
import app.mymusclemap.ui.settings.LockScreenAccessNote
import app.mymusclemap.ui.settings.LockScreenEnablePrompt
import app.mymusclemap.ui.workout.ActiveWorkoutNotifications
import app.mymusclemap.ui.workout.LockScreenDeliveryBlock
import app.mymusclemap.ui.workout.ActiveWorkoutScreen
import app.mymusclemap.ui.workout.ActiveWorkoutViewModel
import app.mymusclemap.ui.workout.WorkoutCompletionScreen
import app.mymusclemap.ui.workout.WorkoutCompletionViewModel
import app.mymusclemap.ui.workout.WorkoutHubViewModel
import app.mymusclemap.ui.workout.WorkoutPrimaryAction
import app.mymusclemap.ui.workout.ScheduledStartDialog
import app.mymusclemap.ui.workout.WorkoutStartPickerSheet
import app.mymusclemap.ui.workout.labelRes
import app.mymusclemap.ui.workoutimport.WorkoutImportScreen
import app.mymusclemap.ui.workoutimport.WorkoutImportViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

private const val ARG_EXERCISE_ID = "exerciseId"
private const val ARG_TEMPLATE_ID = "templateId"
private const val ARG_SCHEDULE_ID = "scheduleId"
private const val ARG_SESSION_ID = "sessionId"
private const val ARG_EXERCISES = "exercises"
private const val ARG_COMPLETED_SETS = "completedSets"
private const val ARG_DURATION_MILLIS = "durationMillis"
private const val ARG_CLIENT_WORKOUT_ID = "clientWorkoutId"
private const val ARG_STATISTICS_EXERCISE_ID = "exerciseId"
private const val ARG_MUSCLE_INSIGHTS_MUSCLE = "muscle"
private const val ARG_MUSCLE_INSIGHTS_PERIOD = "period"
private const val ARG_REPORT_KIND = "kind"
private const val ARG_REPORT_START = "start"
private const val ARG_BODY_TYPE = "type"
private const val ARG_PHOTO_ID = "photoId"
private const val ARG_PHOTO_FIRST = "first"
private const val ARG_PHOTO_SECOND = "second"
private const val KEY_CATALOG_SAVED = "catalog_saved"
private const val KEY_TEMPLATE_SAVED = "template_saved"
private const val KEY_WORKOUT_DELETED = "workout_deleted"

private fun editorRoute(exerciseId: Long?): String {
    return "${AppRoutes.EXERCISE_EDITOR}?$ARG_EXERCISE_ID=${exerciseId ?: -1L}"
}

private fun templateEditorRoute(templateId: Long?): String {
    return "${AppRoutes.TEMPLATE_EDITOR}?$ARG_TEMPLATE_ID=${templateId ?: -1L}"
}

private fun scheduleEditorRoute(scheduleId: Long): String {
    return "${AppRoutes.SCHEDULE_EDITOR}?$ARG_SCHEDULE_ID=$scheduleId"
}

private fun statisticsExerciseRoute(exerciseId: Long): String {
    return "${AppRoutes.STATISTICS_EXERCISE}?$ARG_STATISTICS_EXERCISE_ID=$exerciseId"
}

private fun muscleInsightsRoute(
    muscle: app.mymusclemap.domain.exercise.MuscleGroup,
    period: app.mymusclemap.domain.muscleinsights.MuscleInsightsPeriod
): String {
    return "${AppRoutes.MUSCLE_INSIGHTS}?$ARG_MUSCLE_INSIGHTS_MUSCLE=${muscle.name}&$ARG_MUSCLE_INSIGHTS_PERIOD=${period.name}"
}

private fun reportDetailRoute(period: ReportPeriod): String {
    return "${AppRoutes.REPORT_DETAIL}?$ARG_REPORT_KIND=${period.kind.name}&$ARG_REPORT_START=${period.startInclusive}"
}

@Composable
private fun ProgressDestination(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    dateProvider: DateProvider,
    entry: NavBackStackEntry
) {
    ProgressScreen(
        journal = {
            val viewModel: HistoryViewModel = viewModel(factory = factory)
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val deleted by entry.savedStateHandle
                .getStateFlow(KEY_WORKOUT_DELETED, false)
                .collectAsStateWithLifecycle()
            LaunchedEffect(deleted) {
                if (deleted) {
                    viewModel.showWorkoutDeleted()
                    entry.savedStateHandle[KEY_WORKOUT_DELETED] = false
                }
            }
            HistoryScreen(
                state = state,
                today = dateProvider.today(),
                onAdd = viewModel::openNew,
                onEdit = viewModel::openEditor,
                onDelete = viewModel::openDelete,
                onEditorDateChange = viewModel::onEditorDateChange,
                onEditorWeightChange = viewModel::onEditorWeightChange,
                onSave = viewModel::saveEditor,
                onDismissEditor = viewModel::dismissEditor,
                onDeleteRequest = viewModel::requestDelete,
                onDeleteDismiss = viewModel::dismissDelete,
                onDeleteConfirm = viewModel::confirmDelete,
                onMessageConsumed = viewModel::consumeMessage,
                onOpenImport = {
                    val navigation = AppNavigation.openWorkoutImport(navController.currentDestination?.route)
                    if (navigation.shouldPush) {
                        navController.navigateInternal(AppRoutes.WORKOUT_IMPORT)
                    }
                },
                onFilterSelected = viewModel::onFilterSelected,
                onIncludeAbandoned = viewModel::onIncludeAbandoned,
                onOpenWorkout = { id ->
                    navController.navigate(workoutDetailRoute(id)) {
                        launchSingleTop = true
                    }
                },
                onRequestDeleteWorkout = viewModel::requestDeleteWorkout,
                onDismissDeleteWorkout = viewModel::dismissDeleteWorkout,
                onConfirmDeleteWorkout = viewModel::confirmDeleteWorkout,
                embedded = true
            )
        },
        statistics = {
            val viewModel = statisticsViewModel(navController, factory, entry)
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            StatisticsScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRangeSelected = viewModel::onRangeSelected,
                onDismissLocked = viewModel::consumeLockedFeature,
                onOpenMuscleInsights = {
                    val muscle = state.muscleInsights.featuredMuscle
                        ?: app.mymusclemap.domain.exercise.MuscleGroup.CHEST
                    navController.navigate(
                        muscleInsightsRoute(
                            muscle,
                            app.mymusclemap.domain.muscleinsights.MuscleInsightsPeriod.fromStatistics(state.range)
                        )
                    ) {
                        launchSingleTop = true
                    }
                },
                onOpenExercises = {
                    navController.navigateInternal(AppRoutes.STATISTICS_EXERCISES)
                },
                onOpenExercise = { id ->
                    navController.navigateInternal(statisticsExerciseRoute(id))
                },
                onOpenReports = { navController.navigateInternal(AppRoutes.REPORTS_GRAPH) },
                embedded = true
            )
        }
    )
}

@Composable
private fun statisticsViewModel(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    entry: NavBackStackEntry
): StatisticsViewModel {
    val parent = remember(entry) {
        navController.getBackStackEntry(AppRoutes.PROGRESS)
    }
    return viewModel(parent, factory = factory)
}

@Composable
private fun progressPhotosViewModel(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    entry: NavBackStackEntry
): app.mymusclemap.ui.progress.ProgressPhotosViewModel {
    val parent = remember(entry) {
        navController.getBackStackEntry(AppRoutes.BODY_PROGRESS_GRAPH)
    }
    return viewModel(parent, factory = factory)
}

@Composable
private fun bodyProgressViewModel(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    entry: NavBackStackEntry
): WeightDetailsViewModel {
    val parent = remember(entry) {
        navController.getBackStackEntry(AppRoutes.BODY_PROGRESS_GRAPH)
    }
    return viewModel(parent, factory = factory)
}

@Composable
private fun reportsViewModel(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    entry: NavBackStackEntry
): ReportsViewModel {
    val parent = remember(entry) {
        navController.getBackStackEntry(AppRoutes.REPORTS_GRAPH)
    }
    return viewModel(parent, factory = factory)
}

internal fun activeWorkoutRoute(sessionId: Long): String {
    return "${AppRoutes.ACTIVE_WORKOUT}?$ARG_SESSION_ID=$sessionId"
}

internal fun workoutCompleteRoute(summary: WorkoutCompletionSummary): String {
    val clientWorkoutId = android.net.Uri.encode(summary.clientWorkoutId.orEmpty())
    return "${AppRoutes.WORKOUT_COMPLETE}?" +
        "$ARG_EXERCISES=${summary.exerciseCount}&" +
        "$ARG_COMPLETED_SETS=${summary.completedSetCount}&" +
        "$ARG_DURATION_MILLIS=${summary.durationMillis}&" +
        "$ARG_CLIENT_WORKOUT_ID=$clientWorkoutId"
}

private fun workoutDetailRoute(sessionId: Long): String {
    return "${AppRoutes.WORKOUT_DETAIL}?$ARG_SESSION_ID=$sessionId"
}

@Composable
private fun rememberFounderUiState(viewModel: FounderProgramViewModel?): FounderProgramUiState {
    if (viewModel == null) {
        val rules = FounderProgramRules.Production
        val journey = founderJourney(
            status = FounderProgramStatus.NotEnrolled,
            qualification = rules.qualify(
                workouts = emptyList(),
                feedbackRecorded = false,
                testerAnalyticsReportSubmitted = false
            ),
            acknowledgements = FounderMilestoneAcknowledgements()
        ).copy(milestone = null)
        return FounderProgramUiState(loading = true, rules = rules, journey = journey)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    return state
}

@Composable
private fun freshPromotionInstant(
    dateProvider: DateProvider,
    promotionNow: () -> Instant
): Instant {
    val tick by dateProvider.observeNow().collectAsStateWithLifecycle(initialValue = dateProvider.now())
    return remember(tick) { promotionNow() }
}

@Composable
fun WeightTrackerNavHost(
    factory: WeightViewModelFactory,
    dateProvider: DateProvider,
    openNewTemplate: Boolean = false,
    onOpenedNewTemplate: () -> Unit = {},
    openFounderProgram: Boolean = false,
    onOpenedFounderProgram: () -> Unit = {},
    openPrivacyPolicy: Boolean = false,
    onOpenedPrivacyPolicy: () -> Unit = {},
    openOverviewRequest: Int = 0,
    openActiveWorkoutSessionId: Long? = null,
    openActiveWorkoutGeneration: Int = 0,
    founderAvailability: app.mymusclemap.domain.entitlement.FounderProgramAvailability =
        app.mymusclemap.domain.entitlement.FounderProgramAvailability.Open,
    founderEnrollmentAvailability: () -> app.mymusclemap.domain.entitlement.FounderProgramAvailability = {
        founderAvailability
    },
    founderMemberAccess: () -> app.mymusclemap.ui.founder.FounderMemberAccess = {
        app.mymusclemap.ui.founder.FounderMemberAccess()
    },
    founderProgram: FounderProgramViewModel? = null,
    currentEntitlement: () -> EffectiveEntitlement = {
        EffectiveEntitlement(
            tier = EntitlementTier.Free,
            subscriptionValid = false,
            founderLifetime = false,
            temporaryTesterPro = false
        )
    },
    entitlementChanges: Flow<Int> = flowOf(0),
    freeAccessDecisions: Flow<FreeAccessDecision> = flowOf(FreeAccessLogic.unknown()),
    founderApprovalCelebration: () -> app.mymusclemap.domain.entitlement.FounderApprovalCelebration? = { null },
    onAcknowledgeFounderApproval: () -> Unit = {},
    proBenefitsStatus: () -> app.mymusclemap.domain.entitlement.ProBenefitsStatus = {
        app.mymusclemap.domain.entitlement.ProBenefitsStatus()
    },
    proBenefitsAccess: () -> app.mymusclemap.domain.entitlement.ProBenefitsAccess = {
        app.mymusclemap.domain.entitlement.ProBenefitsAccess(
            level = app.mymusclemap.domain.entitlement.ProAccessLevel.Free
        )
    },
    proDiscovery: () -> ProDiscoverySnapshot = { ProDiscoverySnapshot() },
    promotionNow: () -> Instant = { Instant.now() },
    onActivateProDiscovery: () -> Unit = {},
    onDismissProDiscoveryOffer: () -> Unit = {},
    onDismissProDiscoveryWarning: () -> Unit = {},
    onProDiscoveryOfferDisplayed: () -> Unit = {},
    privacyRevision: Int = 0,
    privacyNoticeDue: () -> Boolean = { false },
    onAcknowledgePrivacyNotice: () -> Unit = {},
    welcomeBack: () -> app.mymusclemap.domain.entitlement.WelcomeBackSnapshot = {
        app.mymusclemap.domain.entitlement.WelcomeBackSnapshot()
    },
    onActivateWelcomeBack: () -> Unit = {},
    onDismissWelcomeBackOffer: () -> Unit = {},
    onDismissWelcomeBackWarning: () -> Unit = {},
    billingScreen: app.mymusclemap.domain.billing.BillingScreenState =
        app.mymusclemap.domain.billing.BillingScreenState(),
    paidSubscription: () -> app.mymusclemap.domain.billing.VerifiedPaidSubscription? = { null },
    onSelectBillingOffer: (String) -> Unit = {},
    onSubscribe: () -> Unit = {},
    onManageSubscription: (String) -> Unit = {},
    accountName: String? = null,
    accountEmail: String? = null,
    onSignOut: () -> Unit = {},
    onDeleteAccount: suspend () -> app.mymusclemap.ui.settings.DeleteAccountResult = {
        app.mymusclemap.ui.settings.DeleteAccountResult.Failed
    },
    onAccountDeletionFinished: () -> Unit = {},
    showLanguageSetting: Boolean = false,
    selectedLanguage: app.mymusclemap.domain.locale.AppLanguage =
        app.mymusclemap.domain.locale.AppLanguage.EN,
    onLanguageSelected: (app.mymusclemap.domain.locale.AppLanguage) -> Unit = {},
    selectedUnitSystem: app.mymusclemap.domain.units.UnitSystem =
        app.mymusclemap.domain.units.UnitSystem.METRIC,
    onUnitSystemSelected: (app.mymusclemap.domain.units.UnitSystem) -> Unit = {},
    selectedBodyModel: app.mymusclemap.domain.musclemap.MuscleMapBodyModel =
        app.mymusclemap.domain.musclemap.MuscleMapBodyModel.MALE,
    onBodyModelSelected: (app.mymusclemap.domain.musclemap.MuscleMapBodyModel) -> Unit = {},
    weightAdjustment: app.mymusclemap.domain.units.WeightAdjustmentConfiguration =
        app.mymusclemap.domain.units.WeightAdjustmentConfiguration(),
    onWeightAdjustmentStep: (String) -> Unit = {}
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val achievementsViewModel: AchievementsViewModel = viewModel(factory = factory)
    val achievementBoard by achievementsViewModel.board.collectAsStateWithLifecycle()
    val overviewAchievements by achievementsViewModel.overview.collectAsStateWithLifecycle()
    val heldCelebrationKeys by achievementsViewModel.heldCelebrationKeys.collectAsStateWithLifecycle()
    val showBottomBar = AppNavigation.showsBottomBar(currentRoute)
    val workoutHubViewModel: WorkoutHubViewModel = viewModel(factory = factory)
    val hubState by workoutHubViewModel.uiState.collectAsStateWithLifecycle()
    val freeAccess by freeAccessDecisions.collectAsStateWithLifecycle(
        initialValue = FreeAccessLogic.unknown()
    )
    var heldDiscoveryOffer by remember { mutableStateOf(ProDiscoveryOfferKind.NONE) }
    var discoveryOfferClosed by remember { mutableStateOf(false) }
    var offeredFreeAccessPeriod by rememberSaveable {
        mutableLongStateOf(FreeAccessStartupNavigation.NONE)
    }
    val founderViewModel = founderProgram
    val founderBase = rememberFounderUiState(founderViewModel)
    val entitlementRevision by entitlementChanges.collectAsStateWithLifecycle(initialValue = 0)
    val memberAccess = remember(entitlementRevision) { founderMemberAccess() }
    val enrollmentAvailability = remember(entitlementRevision) { founderEnrollmentAvailability() }
    val founder = founderBase.copy(
        founderRecognized = memberAccess.recognized,
        founderLifetime = memberAccess.lifetime,
        founderProActive = memberAccess.proActive,
        founderProExpiresAt = memberAccess.proExpiresAt
    )
    val membership = remember(entitlementRevision, founder.status, founder.founderRecognized) {
        membershipPresentation(
            entitlement = currentEntitlement(),
            founderStatus = founder.status,
            enrollmentOpen = enrollmentAvailability ==
                app.mymusclemap.domain.entitlement.FounderProgramAvailability.Open
        )
    }
    val overviewMilestone = overviewFounderMilestone(founder.journey.milestone)
    val deliverTemporaryPro = overviewMilestone == FounderMilestone.TemporaryProUnlocked
    val deliverTrainingComplete = overviewMilestone == FounderMilestone.TrainingComplete
    val onboardingGuideViewModel: OnboardingGuideViewModel = viewModel(factory = factory)
    val onboardingGuide by onboardingGuideViewModel.guide.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var workoutActionBounds by remember { mutableStateOf(Rect.Zero) }
    var heatmapBounds by remember { mutableStateOf(Rect.Zero) }
    var calendarBounds by remember { mutableStateOf(Rect.Zero) }
    var todayBounds by remember { mutableStateOf(Rect.Zero) }
    var chartBounds by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(openOverviewRequest) {
        if (openOverviewRequest > 0) {
            navController.navigateRoot(AppRoutes.OVERVIEW)
        }
    }
    LaunchedEffect(openActiveWorkoutGeneration) {
        if (openActiveWorkoutGeneration <= 0) return@LaunchedEffect
        val sessionId = openActiveWorkoutSessionId
        if (sessionId != null) {
            navController.openActiveWorkout(sessionId)
        } else {
            navController.navigateRoot(AppRoutes.OVERVIEW)
        }
    }
    LaunchedEffect(openPrivacyPolicy) {
        if (openPrivacyPolicy) {
            navController.navigate(AppRoutes.PRIVACY) {
                launchSingleTop = true
            }
            onOpenedPrivacyPolicy()
        }
    }
    val onPrimaryWorkoutClick = {
        onboardingGuideViewModel.dismissStartWorkoutCoach()
        when (val action = workoutHubViewModel.onPrimaryWorkoutAction()) {
            is WorkoutPrimaryAction.Resume -> {
                navController.openActiveWorkout(action.sessionId)
            }
            WorkoutPrimaryAction.ShowPicker,
            WorkoutPrimaryAction.Ignored -> Unit
        }
    }

    LaunchedEffect(hubState.message) {
        val message = hubState.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(resources.getString(message.labelRes()))
        workoutHubViewModel.consumeMessage()
    }
    LaunchedEffect(hubState.startedSessionId) {
        val sessionId = hubState.startedSessionId ?: return@LaunchedEffect
        workoutHubViewModel.consumeStartedSession()
        navController.openActiveWorkout(sessionId)
    }
    LaunchedEffect(onboardingGuide.resumeTarget) {
        if (onboardingGuide.resumeTarget == OnboardingResumeTarget.WeightChart) {
            onboardingGuideViewModel.requestChartCoach()
        }
    }
    LaunchedEffect(openNewTemplate) {
        if (!openNewTemplate) return@LaunchedEffect
        workoutHubViewModel.requestCreatePlan {
            navController.navigateInternal(templateEditorRoute(null))
        }
        onOpenedNewTemplate()
    }
    LaunchedEffect(openFounderProgram) {
        if (!openFounderProgram) return@LaunchedEffect
        navController.navigateInternal(AppRoutes.FOUNDER_PROGRAM)
        onOpenedFounderProgram()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                AppBottomBar(
                    selectedRoute = AppNavigation.bottomTabRoute(currentRoute),
                    hasActiveSession = hubState.activeSession != null,
                    onOverview = { navController.navigateRoot(AppRoutes.OVERVIEW) },
                    onLibrary = { navController.navigateRoot(AppRoutes.LIBRARY) },
                    onPlan = { navController.navigateRoot(AppRoutes.PLAN) },
                    onProgress = { navController.navigateRoot(AppRoutes.PROGRESS) },
                    onWorkoutAction = onPrimaryWorkoutClick,
                    onWorkoutActionBounds = { bounds ->
                        if (bounds != workoutActionBounds) {
                            workoutActionBounds = bounds
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppRoutes.OVERVIEW,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .fillMaxSize()
        ) {
            composable(AppRoutes.OVERVIEW) {
                val viewModel: DashboardViewModel = viewModel(factory = factory)
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val healthViewModel: HealthConnectViewModel = viewModel(factory = factory)
                val health by healthViewModel.card.collectAsStateWithLifecycle()
                RefreshHealthConnectOnResume(healthViewModel::refresh)
                DashboardScreen(
                    state = state,
                    onPreviousMonth = viewModel::onPreviousMonth,
                    onNextMonth = viewModel::onNextMonth,
                    onDaySelected = viewModel::selectDay,
                    onDismissDaySheet = viewModel::dismissDaySheet,
                    onRecordSelectedDay = viewModel::recordSelectedDay,
                    onDayWeightChange = viewModel::onDayWeightChange,
                    onSaveDayWeight = viewModel::saveDayWeight,
                    onBeginDayWeightEdit = viewModel::beginDayWeightEdit,
                    onRequestDayDelete = viewModel::requestDayDelete,
                    onDismissDayDelete = viewModel::dismissDayDelete,
                    onConfirmDayDelete = viewModel::confirmDayDelete,
                    onEditorDateChange = viewModel::onEditorDateChange,
                    onEditorWeightChange = viewModel::onEditorWeightChange,
                    onSave = viewModel::saveEditor,
                    onDismissEditor = viewModel::dismissEditor,
                    onDeleteRequest = viewModel::requestDelete,
                    onDeleteDismiss = viewModel::dismissDelete,
                    onDeleteConfirm = viewModel::confirmDelete,
                    onMessageConsumed = viewModel::consumeMessage,
                    onOpenSettings = { navController.navigateInternal(AppRoutes.SETTINGS) },
                    onOpenAchievements = {
                        achievementsViewModel.closeBadge()
                        navController.navigateInternal(AppRoutes.ACHIEVEMENTS)
                    },
                    onOpenPlan = { navController.navigateRoot(AppRoutes.PLAN) },
                    overviewAchievements = overviewAchievements,
                    onDisplayedMonthChange = viewModel::showMonth,
                    onSetWeeklyGoal = viewModel::setWeeklyGoal,
                    onDisableWeeklyGoal = viewModel::disableWeeklyGoal,
                    health = health,
                    onOpenHealthSettings = {
                        navController.openSettingsCategory(AppRoutes.SETTINGS_HEALTH)
                    },
                    onOpenHealthDetails = { navController.navigateInternal(AppRoutes.HEALTH_CONNECT) },
                    onOpenWorkout = { id ->
                        viewModel.dismissDaySheet()
                        navController.navigate(workoutDetailRoute(id)) {
                            launchSingleTop = true
                        }
                    },
                    onOpenWeightDetails = { navController.navigateInternal(AppRoutes.WEIGHT_DETAILS) },
                    onOpenMuscleInsights = { muscle ->
                        navController.navigate(
                            muscleInsightsRoute(
                                muscle,
                                app.mymusclemap.domain.muscleinsights.MuscleInsightsPeriod.Weeks4
                            )
                        ) {
                            launchSingleTop = true
                        }
                    },
                    onOpenSchedulePicker = viewModel::openSchedulePicker,
                    onDismissSchedulePicker = viewModel::dismissSchedulePicker,
                    onScheduleTemplate = viewModel::scheduleTemplate,
                    onOpenReschedule = viewModel::openReschedule,
                    onDismissReschedule = viewModel::dismissReschedule,
                    onConfirmReschedule = viewModel::confirmReschedule,
                    onOpenRemove = viewModel::openRemove,
                    onDismissRemove = viewModel::dismissRemove,
                    onConfirmRemove = viewModel::confirmRemove,
                    onStartScheduled = viewModel::startScheduled,
                    onContinueScheduled = viewModel::continueScheduled,
                    onOpenScheduledJournal = viewModel::openScheduledJournal,
                    onCreateTemplateFromSchedule = {
                        viewModel.requestCreatePlan {
                            viewModel.dismissSchedulePicker()
                            navController.navigateInternal(templateEditorRoute(null))
                        }
                    },
                    onDismissLocked = viewModel::consumeLockedFeature,
                    onContinueOnboarding = {
                        when (state.onboarding.resumeTarget) {
                            OnboardingResumeTarget.CreatePlan -> {
                                viewModel.requestCreatePlan {
                                    navController.navigateInternal(templateEditorRoute(null))
                                }
                            }
                            OnboardingResumeTarget.StartWorkout -> {
                                onboardingGuideViewModel.requestStartWorkoutCoach()
                            }
                            OnboardingResumeTarget.Heatmap -> {
                                onboardingGuideViewModel.requestHeatmapCoach()
                            }
                            OnboardingResumeTarget.WeightPrompt -> {
                                onboardingGuideViewModel.requestCalendarWeightCoach()
                            }
                            OnboardingResumeTarget.WeightChart -> {
                                onboardingGuideViewModel.requestChartCoach()
                            }
                            OnboardingResumeTarget.Calendar -> {
                                onboardingGuideViewModel.requestCalendarHistoryCoach()
                            }
                            OnboardingResumeTarget.None -> Unit
                        }
                    },
                    onDismissOnboardingReminder = viewModel::dismissOnboardingReminder,
                    heatmapRevealRequested = onboardingGuide.heatmapRevealRequested,
                    calendarRevealRequested = onboardingGuide.calendarRevealRequested,
                    chartRevealRequested = onboardingGuide.chartRevealRequested,
                    onHeatmapBounds = { bounds ->
                        if (bounds != heatmapBounds) {
                            heatmapBounds = bounds
                        }
                    },
                    onCalendarBounds = { bounds ->
                        if (bounds != calendarBounds) {
                            calendarBounds = bounds
                        }
                    },
                    onTodayBounds = { bounds ->
                        if (bounds != todayBounds) {
                            todayBounds = bounds
                        }
                    },
                    onChartBounds = { bounds ->
                        if (bounds != chartBounds) {
                            chartBounds = bounds
                        }
                    },
                    onDashboardTargetRevealed = onboardingGuideViewModel::markDashboardTargetReady,
                    membership = membership,
                    onOpenFounderProgram = {
                        navController.navigateInternal(AppRoutes.FOUNDER_PROGRAM)
                    },
                    showTemporaryProMilestone = deliverTemporaryPro,
                    temporaryProChecklist = founder.journey.presentedChecklist(),
                    onAcknowledgeTemporaryPro = { founderViewModel?.acknowledgeMilestone() },
                    showTrainingCompleteMilestone = deliverTrainingComplete,
                    onAcknowledgeTrainingComplete = { founderViewModel?.acknowledgeMilestone() }
                )
                LaunchedEffect(state.startedSessionId) {
                    val sessionId = state.startedSessionId ?: return@LaunchedEffect
                    viewModel.consumeStartedSession()
                    viewModel.dismissDaySheet()
                    navController.openActiveWorkout(sessionId)
                }
                LaunchedEffect(state.journalSessionId) {
                    val sessionId = state.journalSessionId ?: return@LaunchedEffect
                    viewModel.consumeJournalSession()
                    viewModel.dismissDaySheet()
                    navController.navigate(workoutDetailRoute(sessionId)) {
                        launchSingleTop = true
                    }
                }
                LaunchedEffect(state.openWeightDetailsForOnboarding) {
                    if (!state.openWeightDetailsForOnboarding) return@LaunchedEffect
                    viewModel.consumeOpenWeightDetailsForOnboarding()
                    navController.navigateInternal(AppRoutes.WEIGHT_DETAILS)
                }
            }
            composable(AppRoutes.WORKOUT_IMPORT) {
                val viewModel: WorkoutImportViewModel = viewModel(factory = factory)
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                WorkoutImportScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onPickFile = viewModel::onPickFileRequested,
                    onFilePicked = { uri ->
                        if (uri == null) {
                            viewModel.onFileSelectionCancelled()
                        } else {
                            viewModel.onFileSelected(uri.toString())
                        }
                    },
                    onOpenMappingPicker = viewModel::onOpenMappingPicker,
                    onDismissMappingPicker = viewModel::onDismissMappingPicker,
                    onMappingQueryChange = viewModel::onMappingQueryChange,
                    onMapExercise = viewModel::onMapExercise,
                    onToggleWorkout = viewModel::onToggleWorkoutExpanded,
                    onRequestConfirm = viewModel::onRequestConfirm,
                    onDismissConfirm = viewModel::onDismissConfirm,
                    onConfirmImport = viewModel::onConfirmImport,
                    onViewJournal = {
                        if (!navController.popBackStack(AppRoutes.PROGRESS_HOME, false)) {
                            navController.navigateRoot(AppRoutes.PROGRESS)
                        }
                    }
                )
            }
            composable(AppRoutes.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAppearance = { navController.navigateInternal(AppRoutes.SETTINGS_APPEARANCE) },
                    onOpenTraining = { navController.navigateInternal(AppRoutes.SETTINGS_TRAINING) },
                    onOpenHealth = { navController.navigateInternal(AppRoutes.SETTINGS_HEALTH) },
                    onOpenBackup = { navController.navigateInternal(AppRoutes.SETTINGS_BACKUP) },
                    onOpenAccount = { navController.navigateInternal(AppRoutes.SETTINGS_ACCOUNT) },
                    onOpenAbout = { navController.navigateInternal(AppRoutes.SETTINGS_ABOUT) }
                )
            }
            composable(AppRoutes.SETTINGS_APPEARANCE) {
                AppearanceSettingsDestination(
                    navController = navController,
                    factory = factory,
                    showLanguageSetting = showLanguageSetting,
                    selectedLanguage = selectedLanguage,
                    onLanguageSelected = onLanguageSelected,
                    selectedUnitSystem = selectedUnitSystem,
                    onUnitSystemSelected = onUnitSystemSelected,
                    selectedBodyModel = selectedBodyModel,
                    onBodyModelSelected = onBodyModelSelected,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(AppRoutes.SETTINGS_TRAINING) {
                TrainingSettingsDestination(
                    navController = navController,
                    factory = factory,
                    unitSystem = selectedUnitSystem,
                    weightAdjustment = weightAdjustment,
                    onWeightAdjustmentStep = onWeightAdjustmentStep,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(AppRoutes.SETTINGS_HEALTH) {
                HealthSettingsDestination(
                    navController = navController,
                    factory = factory,
                    onOpenHealthDetails = { navController.navigateInternal(AppRoutes.HEALTH_CONNECT) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(AppRoutes.SETTINGS_BACKUP) {
                BackupSettingsDestination(
                    navController = navController,
                    factory = factory,
                    today = dateProvider.today(),
                    onBack = { navController.popBackStack() }
                )
            }
            composable(AppRoutes.SETTINGS_ACCOUNT) {
                AccountMembershipScreen(
                    onBack = { navController.popBackStack() },
                    onOpenProPlan = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) },
                    accountName = accountName,
                    accountEmail = accountEmail,
                    onSignOut = onSignOut,
                    onOpenDeleteAccount = { navController.navigateInternal(AppRoutes.DELETE_ACCOUNT) },
                    showFounderProgram = app.mymusclemap.ui.founder.founderSettingsEntryVisible(
                        availability = enrollmentAvailability,
                        status = founder.status,
                        programReady = !founder.loading
                    ),
                    showFounderBadge = founder.founderBadge,
                    offerFounderJoin = app.mymusclemap.ui.founder.founderSettingsOffersJoin(
                        availability = enrollmentAvailability,
                        status = founder.status,
                        programReady = !founder.loading
                    ),
                    onOpenFounderProgram = {
                        navController.navigateInternal(AppRoutes.FOUNDER_PROGRAM)
                    }
                )
            }
            composable(AppRoutes.SETTINGS_ABOUT) {
                AboutSettingsDestination(
                    navController = navController,
                    factory = factory,
                    showFounderBadge = founder.founderBadge,
                    onOpenHelp = { navController.navigateInternal(AppRoutes.HELP) },
                    onOpenPrivacy = { navController.navigateInternal(AppRoutes.PRIVACY) },
                    onBack = { navController.popBackStack() }
                )
            }
            composable(AppRoutes.DELETE_ACCOUNT) {
                app.mymusclemap.ui.settings.DeleteAccountScreen(
                    onDelete = onDeleteAccount,
                    onFinished = onAccountDeletionFinished,
                    onBack = { navController.popBackStack() },
                    onOpenPrivacy = { navController.navigateInternal(AppRoutes.PRIVACY) },
                    accountEmail = accountEmail
                )
            }
            composable(AppRoutes.FOUNDER_PROGRAM) { entry ->
                val program = founderViewModel
                DisposableEffect(entry.id) {
                    onDispose {
                        val stillPresent = navController.currentBackStack.value.any { it.id == entry.id }
                        if (!stillPresent) {
                            program?.dismissEnrollmentWelcome()
                        }
                    }
                }
                LaunchedEffect(program) {
                    program?.refreshFromBackend()
                }
                app.mymusclemap.ui.founder.FounderProgramRoute(
                    state = founder,
                    onBack = {
                        program?.dismissEnrollmentWelcome()
                        navController.popBackStack()
                    },
                    onEnroll = { founderViewModel?.enroll() },
                    onGetStarted = {
                        program?.dismissEnrollmentWelcome()
                        navController.navigateRoot(AppRoutes.OVERVIEW)
                    },
                    onResumeSession = { founderViewModel?.resumeSession() },
                    onFeedbackChange = { founderViewModel?.onFeedbackChange(it) },
                    onSubmitReport = { founderViewModel?.submitTesterReport() },
                    onAcknowledgeMilestone = { founderViewModel?.acknowledgeMilestone() }
                )
            }
            composable(AppRoutes.HEALTH_CONNECT) {
                val healthViewModel: HealthConnectViewModel = viewModel(factory = factory)
                val detail by healthViewModel.detail.collectAsStateWithLifecycle()
                val healthSettings by healthViewModel.settings.collectAsStateWithLifecycle()
                val exerciseHistory by healthViewModel.exerciseHistory.collectAsStateWithLifecycle()
                val historyPermissions = HealthConnectGateway.readPermissions(
                    includeHistory = healthSettings.historyAccess != HealthHistoryAccess.Unsupported
                )
                val launchHistoryPermissions = rememberHealthConnectPermissionLaunch(
                    historyPermissions,
                    healthViewModel::refreshAndReloadHistory
                )
                LaunchedEffect(Unit) {
                    healthViewModel.refreshAndReloadHistory()
                }
                RefreshHealthConnectOnResume(healthViewModel::refreshAndReloadHistory)
                HealthConnectDetailScreen(
                    state = detail,
                    exerciseHistory = exerciseHistory,
                    onBack = { navController.popBackStack() },
                    onOpenHistory = { navController.navigateInternal(AppRoutes.EXERCISE_HISTORY) },
                    onRetryHistory = healthViewModel::reloadExerciseHistory,
                    onRequestHistory = launchHistoryPermissions
                )
            }
            composable(AppRoutes.EXERCISE_HISTORY) {
                val healthViewModel: HealthConnectViewModel = viewModel(factory = factory)
                val exerciseHistory by healthViewModel.exerciseHistory.collectAsStateWithLifecycle()
                val healthSettings by healthViewModel.settings.collectAsStateWithLifecycle()
                val historyPermissions = HealthConnectGateway.readPermissions(
                    includeHistory = healthSettings.historyAccess != HealthHistoryAccess.Unsupported
                )
                val launchHistoryPermissions = rememberHealthConnectPermissionLaunch(
                    historyPermissions,
                    healthViewModel::refreshAndReloadHistory
                )
                LaunchedEffect(Unit) {
                    val current = healthViewModel.exerciseHistory.value
                    if (current.entries.isEmpty() && !current.loading && !current.failed) {
                        healthViewModel.reloadExerciseHistory()
                    }
                }
                ExerciseHistoryScreen(
                    history = exerciseHistory,
                    onBack = { navController.popBackStack() },
                    onLoadMore = healthViewModel::loadMoreExerciseHistory,
                    onRetryInitial = healthViewModel::reloadExerciseHistory,
                    onRetryPage = healthViewModel::loadMoreExerciseHistory,
                    onRequestHistory = launchHistoryPermissions
                )
            }
            composable(AppRoutes.HELP) {
                HelpTipsScreen(onBack = { navController.popBackStack() })
            }
            composable(AppRoutes.PRIVACY) {
                PrivacyPolicyScreen(onBack = { navController.popBackStack() })
            }
            composable(AppRoutes.PRO_INFO) {
                ProInfoScreen(onBack = { navController.popBackStack() })
            }
            composable(AppRoutes.FREE_ACCESS) {
                val viewModel: FreeAccessSelectionViewModel = viewModel(factory = factory)
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(state.finished) {
                    if (state.finished) navController.popBackStack()
                }
                FreeAccessSelectionScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onTogglePlan = viewModel::togglePlan,
                    onToggleExercise = viewModel::toggleExercise,
                    onRequestConfirm = viewModel::requestConfirm,
                    onDismissConfirm = viewModel::dismissConfirm,
                    onConfirm = viewModel::confirm,
                    onExplorePro = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) }
                )
            }
            composable(AppRoutes.PRO_BENEFITS) {
                val benefits = remember(entitlementRevision) { proBenefitsStatus() }
                val access = remember(entitlementRevision) { proBenefitsAccess() }
                val discovery = remember(entitlementRevision) { proDiscovery() }
                val welcome = remember(entitlementRevision) { welcomeBack() }
                val entitlement = remember(entitlementRevision) { currentEntitlement() }
                val paid = remember(entitlementRevision) { paidSubscription() }
                val now = freshPromotionInstant(dateProvider, promotionNow)
                val subscription = app.mymusclemap.domain.billing.subscriptionFacts(
                    paid = paid,
                    billing = billingScreen,
                    now = now
                )
                val plan = app.mymusclemap.domain.billing.proPlanPresentation(
                    founderProActive = entitlement.founderProActive,
                    founderLifetime = entitlement.founderLifetime,
                    founderExpiresAt = benefits.expiresAt,
                    trialExpiresAt = discovery.trialExpiresAt?.takeIf { discovery.trialActive },
                    paid = paid,
                    billing = billingScreen,
                    now = now
                )
                ProBenefitsScreen(
                    status = benefits,
                    access = access,
                    onBack = { navController.popBackStack() },
                    discovery = discovery,
                    onActivateTrial = onActivateProDiscovery,
                    welcomeBack = welcome,
                    onActivateWelcomeBack = onActivateWelcomeBack,
                    now = now,
                    plan = plan,
                    subscription = subscription,
                    onSelectOffer = onSelectBillingOffer,
                    onSubscribe = onSubscribe,
                    onManageSubscription = onManageSubscription,
                    onOpenPrivacy = { navController.navigateInternal(AppRoutes.PRIVACY) }
                )
            }
            navigation(
                route = AppRoutes.PROGRESS,
                startDestination = AppRoutes.PROGRESS_HOME
            ) {
                composable(AppRoutes.PROGRESS_HOME) { entry ->
                    BackHandler { navController.navigateRoot(AppRoutes.OVERVIEW) }
                    ProgressDestination(
                        navController = navController,
                        factory = factory,
                        dateProvider = dateProvider,
                        entry = entry
                    )
                }
                composable(
                    route = AppRoutes.MUSCLE_INSIGHTS_PATTERN,
                    arguments = listOf(
                        navArgument(ARG_MUSCLE_INSIGHTS_MUSCLE) {
                            type = NavType.StringType
                            defaultValue = app.mymusclemap.domain.exercise.MuscleGroup.CHEST.name
                        },
                        navArgument(ARG_MUSCLE_INSIGHTS_PERIOD) {
                            type = NavType.StringType
                            defaultValue = app.mymusclemap.domain.muscleinsights.MuscleInsightsPeriod.Weeks4.name
                        }
                    )
                ) { entry ->
                    val viewModel: app.mymusclemap.ui.muscleinsights.MuscleInsightsViewModel =
                        viewModel(factory = factory)
                    val insights by viewModel.uiState.collectAsStateWithLifecycle()
                    app.mymusclemap.ui.muscleinsights.MuscleInsightsScreen(
                        state = insights,
                        onBack = { navController.popBackStack() },
                        onMuscleSelected = viewModel::onMuscleSelected,
                        onPeriodSelected = viewModel::onPeriodSelected,
                        onExplain = viewModel::onExplain,
                        onDismissExplanation = viewModel::dismissExplanation,
                        onUpgrade = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) }
                    )
                }
                composable(AppRoutes.STATISTICS_EXERCISES) { entry ->
                    val viewModel = statisticsViewModel(navController, factory, entry)
                    val state by viewModel.uiState.collectAsStateWithLifecycle()
                    StatisticsExerciseListScreen(
                        exercises = state.dashboard.exercises,
                        onBack = { navController.popBackStack() },
                        onOpenExercise = { id ->
                            navController.navigateInternal(statisticsExerciseRoute(id))
                        }
                    )
                }
                composable(
                    route = AppRoutes.STATISTICS_EXERCISE_PATTERN,
                    arguments = listOf(
                        navArgument(ARG_STATISTICS_EXERCISE_ID) {
                            type = NavType.LongType
                            defaultValue = -1L
                        }
                    )
                ) { entry ->
                    val viewModel = statisticsViewModel(navController, factory, entry)
                    val exerciseId = entry.arguments?.getLong(ARG_STATISTICS_EXERCISE_ID) ?: -1L
                    StatisticsExerciseDetailScreen(
                        summary = viewModel.exercise(exerciseId),
                        onBack = { navController.popBackStack() }
                    )
                }
                navigation(
                    route = AppRoutes.REPORTS_GRAPH,
                    startDestination = AppRoutes.REPORTS
                ) {
                    composable(AppRoutes.REPORTS) { entry ->
                        val viewModel = reportsViewModel(navController, factory, entry)
                        val state by viewModel.uiState.collectAsStateWithLifecycle()
                        ReportsScreen(
                            state = state,
                            onBack = { navController.popBackStack() },
                            onKindSelected = viewModel::onKindSelected,
                            onOpenReport = { period ->
                                viewModel.openReport(period) {
                                    navController.navigateInternal(reportDetailRoute(period))
                                }
                            },
                            onLockedReport = viewModel::showLockedReports,
                            onDismissLocked = viewModel::consumeLockedFeature
                        )
                    }
                    composable(
                        route = AppRoutes.REPORT_DETAIL_PATTERN,
                        arguments = listOf(
                            navArgument(ARG_REPORT_KIND) {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument(ARG_REPORT_START) {
                                type = NavType.StringType
                                defaultValue = ""
                            }
                        )
                    ) { entry ->
                        val viewModel = reportsViewModel(navController, factory, entry)
                        val state by viewModel.uiState.collectAsStateWithLifecycle()
                        val kindName = entry.arguments?.getString(ARG_REPORT_KIND)
                        val denial = viewModel.denial(kindName)
                        ReportDetailScreen(
                            loading = state.loading,
                            summary = if (denial != null) {
                                null
                            } else {
                                viewModel.summary(kindName, entry.arguments?.getString(ARG_REPORT_START))
                            },
                            lockedFeature = denial,
                            onDismissLocked = { navController.popBackStack() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
            navigation(
                route = AppRoutes.BODY_PROGRESS_GRAPH,
                startDestination = AppRoutes.WEIGHT_DETAILS
            ) {
                composable(AppRoutes.WEIGHT_DETAILS) { entry ->
                    val viewModel = bodyProgressViewModel(navController, factory, entry)
                    val photosViewModel = progressPhotosViewModel(navController, factory, entry)
                    val state by viewModel.uiState.collectAsStateWithLifecycle()
                    val photos by photosViewModel.uiState.collectAsStateWithLifecycle()
                    WeightDetailsScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onAddToday = { viewModel.openEditor() },
                        onChartRangeSelected = viewModel::onChartRangeSelected,
                        onEditorDateChange = viewModel::onEditorDateChange,
                        onEditorWeightChange = viewModel::onEditorWeightChange,
                        onSave = viewModel::saveEditor,
                        onDismissEditor = viewModel::dismissEditor,
                        onDeleteRequest = viewModel::requestDelete,
                        onDeleteDismiss = viewModel::dismissDelete,
                        onDeleteConfirm = viewModel::confirmDelete,
                        onMessageConsumed = viewModel::consumeMessage,
                        onOpenMeasurement = { typeCode ->
                            navController.navigateInternal(AppNavigation.bodyMeasurementRoute(typeCode))
                        },
                        onLockedMeasurement = viewModel::showBodyMeasurementLocked,
                        onDismissLocked = viewModel::dismissLockedFeature,
                        onOpenTarget = viewModel::openTargetEditor,
                        onTargetInput = viewModel::onTargetInput,
                        onSaveTarget = viewModel::saveTarget,
                        onDismissTarget = viewModel::dismissTargetEditor,
                        onClearTarget = viewModel::clearTarget,
                        progressPhotoCount = photos.photos.size,
                        progressPhotoLatestDate = photos.latest?.date,
                        progressPhotoProBadge = photos.showProBadge,
                        progressPhotoThumbnails = photos.recentThumbnails,
                        progressPhotoMissing = photos.latest?.missing == true,
                        onOpenProgressPhotos = {
                            navController.navigateInternal(AppRoutes.PROGRESS_PHOTOS)
                        }
                    )
                }
                composable(AppRoutes.PROGRESS_PHOTOS) { entry ->
                    val photosViewModel = progressPhotosViewModel(navController, factory, entry)
                    val photos by photosViewModel.uiState.collectAsStateWithLifecycle()
                    val context = LocalContext.current
                    ProgressPhotosScreen(
                        state = photos,
                        onBack = { navController.popBackStack() },
                        onAdd = photosViewModel::requestAdd,
                        onRelink = photosViewModel::requestRelink,
                        onConsumeLaunchPicker = photosViewModel::consumeLaunchPicker,
                        onPicked = { uri ->
                            if (uri == null) {
                                photosViewModel.onPickerCancelled()
                            } else {
                                app.mymusclemap.data.progress.GalleryUriAccess.retain(context, uri)
                                val stream = context.contentResolver.openInputStream(uri)
                                if (stream == null) {
                                    photosViewModel.import(java.io.ByteArrayInputStream(byteArrayOf()), uri.toString())
                                } else {
                                    photosViewModel.import(stream, uri.toString())
                                }
                            }
                        },
                        onOpenPhoto = { id ->
                            navController.navigateInternal(AppNavigation.progressPhotoRoute(id))
                        },
                        onBeginCompare = photosViewModel::beginCompare,
                        onToggleCompare = photosViewModel::toggleCompareSelection,
                        onCancelCompare = photosViewModel::cancelCompare,
                        onShowCompare = { first, second ->
                            photosViewModel.cancelCompare()
                            navController.navigateInternal(
                                AppNavigation.progressPhotoCompareRoute(first, second)
                            )
                        },
                        onDismissLocked = photosViewModel::dismissLockedFeature,
                        decode = photosViewModel::decode
                    )
                }
                composable(
                    route = AppRoutes.PROGRESS_PHOTO_PATTERN,
                    arguments = listOf(navArgument(ARG_PHOTO_ID) { type = NavType.LongType })
                ) { entry ->
                    val photosViewModel = progressPhotosViewModel(navController, factory, entry)
                    val photos by photosViewModel.uiState.collectAsStateWithLifecycle()
                    val photoId = entry.arguments?.getLong(ARG_PHOTO_ID) ?: -1L
                    val photo = photos.photos.find { it.id == photoId }
                    if (photos.loaded && photo == null) {
                        LaunchedEffect(photoId) { navController.popBackStack() }
                    } else if (photo != null) {
                        var bitmap by remember(photo.fileName) { mutableStateOf<android.graphics.Bitmap?>(null) }
                        LaunchedEffect(photo.fileName, photo.missing) {
                            bitmap = if (photo.missing) {
                                null
                            } else {
                                photosViewModel.decode(photo.fileName, 1600)
                            }
                        }
                        ProgressPhotoViewerScreen(
                            date = photo.date,
                            bitmap = bitmap,
                            missing = photo.missing,
                            onBack = { navController.popBackStack() },
                            onDelete = { photosViewModel.delete(photo.id) }
                        )
                    }
                }
                composable(
                    route = AppRoutes.PROGRESS_PHOTO_COMPARE_PATTERN,
                    arguments = listOf(
                        navArgument(ARG_PHOTO_FIRST) { type = NavType.LongType },
                        navArgument(ARG_PHOTO_SECOND) { type = NavType.LongType }
                    )
                ) { entry ->
                    val photosViewModel = progressPhotosViewModel(navController, factory, entry)
                    val photos by photosViewModel.uiState.collectAsStateWithLifecycle()
                    val firstId = entry.arguments?.getLong(ARG_PHOTO_FIRST) ?: -1L
                    val secondId = entry.arguments?.getLong(ARG_PHOTO_SECOND) ?: -1L
                    val first = photos.photos.find { it.id == firstId }
                    val second = photos.photos.find { it.id == secondId }
                    if (photos.loaded && (first == null || second == null)) {
                        LaunchedEffect(firstId, secondId) { navController.popBackStack() }
                    } else if (first != null && second != null) {
                        var before by remember(first.fileName) { mutableStateOf<android.graphics.Bitmap?>(null) }
                        var after by remember(second.fileName) { mutableStateOf<android.graphics.Bitmap?>(null) }
                        LaunchedEffect(first.fileName, first.missing, second.fileName, second.missing) {
                            before = if (first.missing) null else photosViewModel.decode(first.fileName, 1600)
                            after = if (second.missing) null else photosViewModel.decode(second.fileName, 1600)
                        }
                        ProgressPhotoCompareScreen(
                            beforeDate = first.date,
                            before = before,
                            beforeMissing = first.missing,
                            afterDate = second.date,
                            after = after,
                            afterMissing = second.missing,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
                composable(
                    route = AppRoutes.BODY_MEASUREMENT_PATTERN,
                    arguments = listOf(navArgument(ARG_BODY_TYPE) { type = NavType.StringType })
                ) { entry ->
                    val viewModel = bodyProgressViewModel(navController, factory, entry)
                    val state by viewModel.uiState.collectAsStateWithLifecycle()
                    val typeCode = entry.arguments?.getString(ARG_BODY_TYPE).orEmpty()
                    val detail = state.details[typeCode]
                    if (detail == null) {
                        LaunchedEffect(typeCode) { navController.popBackStack() }
                    } else {
                        BodyMeasurementDetailScreen(
                            detail = detail,
                            today = state.today,
                            editor = state.bodyEditor,
                            lockedFeature = state.lockedFeature,
                            userMessage = state.userMessage,
                            onBack = { navController.popBackStack() },
                            onRangeSelected = viewModel::onBodyChartRangeSelected,
                            onAdd = {
                                val type = detail.type
                                if (type != null) viewModel.openBodyEditor(type)
                            },
                            onOpenHistory = { measurement ->
                                val type = detail.type
                                if (type != null) viewModel.openBodyEditor(type, measurement)
                            },
                            onBodyDateChange = viewModel::onBodyEditorDateChange,
                            onBodyValueChange = viewModel::onBodyEditorValueChange,
                            onSaveBody = viewModel::saveBodyEditor,
                            onDismissBodyEditor = viewModel::dismissBodyEditor,
                            onBodyDeleteRequest = viewModel::requestBodyDelete,
                            onBodyDeleteDismiss = viewModel::dismissBodyDelete,
                            onBodyDeleteConfirm = viewModel::confirmBodyDelete,
                            onDismissLocked = viewModel::dismissLockedFeature,
                            onMessageConsumed = viewModel::consumeMessage,
                            onOpened = { viewModel.setMeasurementDetailVisible(true) },
                            onClosed = viewModel::leaveMeasurementDetail
                        )
                    }
                }
            }
            composable(AppRoutes.LIBRARY) { entry ->
                LibraryScreen(
                    plans = {
                        TemplateListDestination(
                            navController = navController,
                            factory = factory,
                            savedStateHandle = entry.savedStateHandle,
                            embedded = true,
                            onStartTemplate = workoutHubViewModel::requestStart
                        )
                    },
                    exercises = {
                        ExerciseCatalogDestination(
                            navController = navController,
                            factory = factory,
                            savedStateHandle = entry.savedStateHandle,
                            embedded = true
                        )
                    },
                )
            }
            composable(AppRoutes.PLAN) {
                BackHandler { navController.navigateRoot(AppRoutes.OVERVIEW) }
                PlanScreen(
                    calendar = {
                        PlanCalendarDestination(
                            factory = factory,
                            onOpenSession = { sessionId ->
                                navController.navigate(workoutDetailRoute(sessionId))
                            },
                            onSessionStarted = { sessionId ->
                                navController.openActiveWorkout(sessionId)
                            },
                            onExplorePro = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) }
                        )
                    },
                    schedules = {
                        val scheduleViewModel: ScheduleListViewModel = viewModel(factory = factory)
                        val scheduleState by scheduleViewModel.uiState.collectAsStateWithLifecycle()
                        LaunchedEffect(scheduleState.message) {
                            val created = scheduleState.message as? ScheduleMessage.Created
                                ?: return@LaunchedEffect
                            scheduleViewModel.consumeMessage()
                            navController.navigate(scheduleEditorRoute(created.id)) {
                                launchSingleTop = true
                            }
                        }
                        ScheduleListScreen(
                            state = scheduleState,
                            onCreate = scheduleViewModel::startCreate,
                            onRename = scheduleViewModel::startRename,
                            onDuplicate = scheduleViewModel::duplicate,
                            onRequestDelete = scheduleViewModel::requestDelete,
                            onDismissEditor = scheduleViewModel::dismissEditor,
                            onSubmitName = scheduleViewModel::submitName,
                            onDismissDelete = scheduleViewModel::dismissDelete,
                            onConfirmDelete = scheduleViewModel::confirmDelete,
                            onMessageConsumed = scheduleViewModel::consumeMessage,
                            onOpen = { item ->
                                navController.navigate(scheduleEditorRoute(item.id)) {
                                    launchSingleTop = true
                                }
                            },
                            onActivate = scheduleViewModel::startActivation,
                            onActivationStart = scheduleViewModel::onActivationStart,
                            onActivationEnd = scheduleViewModel::onActivationEnd,
                            onActivationNoEnd = scheduleViewModel::onActivationNoEnd,
                            onConfirmActivation = scheduleViewModel::confirmActivation,
                            onDismissActivation = scheduleViewModel::dismissActivation,
                            onRequestDeactivate = scheduleViewModel::requestDeactivate,
                            onConfirmDeactivate = scheduleViewModel::confirmDeactivate,
                            onDismissDeactivate = scheduleViewModel::dismissDeactivate,
                            onExplorePro = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) },
                            embedded = true
                        )
                    }
                )
            }
            composable(
                route = AppRoutes.SCHEDULE_EDITOR_PATTERN,
                arguments = listOf(
                    navArgument(ARG_SCHEDULE_ID) {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) {
                val editorViewModel: ScheduleCycleEditorViewModel = viewModel(factory = factory)
                val editorState by editorViewModel.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(editorState.close) {
                    if (editorState.close) {
                        navController.popBackStack()
                    }
                }
                ScheduleCycleEditorScreen(
                    state = editorState,
                    onNameChange = editorViewModel::onNameChange,
                    onMode = editorViewModel::selectMode,
                    onStepLength = editorViewModel::stepLength,
                    onShowWeekB = editorViewModel::showWeekB,
                    onCopyWeek = editorViewModel::copyWeekAToB,
                    onAdd = editorViewModel::startAdd,
                    onRemove = editorViewModel::remove,
                    onReplace = editorViewModel::startReplace,
                    onMove = editorViewModel::move,
                    onMoveDay = editorViewModel::moveDay,
                    onPickTemplate = editorViewModel::pickTemplate,
                    onDismissPicker = editorViewModel::dismissPicker,
                    onSave = editorViewModel::save,
                    onBack = editorViewModel::requestClose,
                    onConfirmLeave = editorViewModel::confirmLeave,
                    onDismissLeave = editorViewModel::dismissLeave,
                    onConfirmTruncate = editorViewModel::confirmTruncate,
                    onDismissTruncate = editorViewModel::dismissTruncate,
                    onConfirmWeekReplace = editorViewModel::confirmWeekReplace,
                    onDismissWeekReplace = editorViewModel::dismissWeekReplace,
                    onConfirmActiveUpdate = editorViewModel::confirmActiveUpdate,
                    onDismissActiveUpdate = editorViewModel::dismissActiveUpdate,
                    onDismissGeometry = editorViewModel::dismissGeometry,
                    onMessageConsumed = editorViewModel::consumeMessage,
                    onExplorePro = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) }
                )
            }
            composable(AppRoutes.EXERCISES) { entry ->
                ExerciseCatalogDestination(
                    navController = navController,
                    factory = factory,
                    savedStateHandle = entry.savedStateHandle,
                    embedded = false
                )
            }
            composable(
                route = AppRoutes.EXERCISE_EDITOR_PATTERN,
                arguments = listOf(
                    navArgument(ARG_EXERCISE_ID) {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) {
                val viewModel: ExerciseEditorViewModel = viewModel(factory = factory)
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                ExerciseEditorScreen(
                    state = state,
                    onBack = viewModel::requestLeave,
                    onNameChange = viewModel::onNameChange,
                    onCategoryChange = viewModel::onCategoryChange,
                    onMovementChange = viewModel::onMovementChange,
                    onMeasurementChange = viewModel::onMeasurementChange,
                    onResistanceChange = viewModel::onResistanceChange,
                    onWeightInterpretationChange = viewModel::onWeightInterpretationChange,
                    onPrimaryMuscleChange = viewModel::onPrimaryMuscleChange,
                    onToggleSecondary = viewModel::onToggleSecondary,
                    onNotesChange = viewModel::onNotesChange,
                    onSave = viewModel::save,
                    onDismissDiscard = viewModel::dismissDiscard,
                    onConfirmDiscard = viewModel::confirmDiscard,
                    onFinished = { saved, created ->
                        if (saved) {
                            navController.previousBackStackEntry
                                ?.savedStateHandle
                                ?.set(KEY_CATALOG_SAVED, if (created) "created" else "updated")
                        }
                        navController.popBackStack()
                    },
                    onDismissLocked = viewModel::consumeLockedFeature,
                    onExploreProBenefits = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) }
                )
            }
            composable(AppRoutes.TEMPLATES) { entry ->
                TemplateListDestination(
                    navController = navController,
                    factory = factory,
                    savedStateHandle = entry.savedStateHandle,
                    embedded = false,
                    onStartTemplate = workoutHubViewModel::requestStart
                )
            }
            composable(
                route = AppRoutes.TEMPLATE_EDITOR_PATTERN,
                arguments = listOf(
                    navArgument(ARG_TEMPLATE_ID) {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) {
                val viewModel: TemplateEditorViewModel = viewModel(factory = factory)
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                TemplateEditorScreen(
                    state = state,
                    onBack = viewModel::requestLeave,
                    onNameChange = viewModel::onNameChange,
                    onNotesChange = viewModel::onNotesChange,
                    onOpenPicker = viewModel::openPicker,
                    onClosePicker = viewModel::closePicker,
                    onPickerQuery = viewModel::onPickerQuery,
                    onPickerCategory = viewModel::onPickerCategory,
                    onPickerMuscle = viewModel::onPickerMuscle,
                    onSelectExercise = viewModel::selectExercise,
                    onConfirmDuplicate = viewModel::confirmDuplicate,
                    onDismissDuplicate = viewModel::dismissDuplicate,
                    onRemoveExercise = viewModel::removeExercise,
                    onMoveExercise = viewModel::moveExercise,
                    onToggleExpanded = viewModel::toggleExpanded,
                    onSetCount = viewModel::setSetCount,
                    onAddSet = viewModel::addSet,
                    onRemoveSet = viewModel::removeSet,
                    onMoveSet = viewModel::moveSet,
                    onApplyRemaining = viewModel::applyToRemaining,
                    onApplyAll = viewModel::applyToAll,
                    onMinReps = viewModel::onMinReps,
                    onMaxReps = viewModel::onMaxReps,
                    onLoadKind = viewModel::onLoadKind,
                    onWeight = viewModel::onWeight,
                    onMinutes = viewModel::onMinutes,
                    onSeconds = viewModel::onSeconds,
                    onDistance = viewModel::onDistance,
                    onDistanceUnit = viewModel::onDistanceUnit,
                    onRestMode = viewModel::onRestMode,
                    onExerciseRest = viewModel::onExerciseRest,
                    onSetRest = viewModel::onSetRest,
                    onTimedMode = viewModel::onTimedMode,
                    onWorkDuration = viewModel::onWorkDuration,
                    onSave = viewModel::save,
                    onReload = viewModel::reload,
                    onDismissDiscard = viewModel::dismissDiscard,
                    onConfirmDiscard = viewModel::confirmDiscard,
                    onScrollConsumed = viewModel::consumeScrollEvent,
                    onDismissLocked = viewModel::consumeLockedFeature,
                    onExploreProBenefits = {
                        navController.navigateInternal(AppRoutes.PRO_BENEFITS)
                    },
                    onFinished = { saved, created ->
                        if (saved) {
                            navController.previousBackStackEntry
                                ?.savedStateHandle
                                ?.set(KEY_TEMPLATE_SAVED, if (created) "created" else "updated")
                        }
                        navController.popBackStack()
                    }
                )
            }
            composable(
                route = AppRoutes.ACTIVE_WORKOUT_PATTERN,
                arguments = listOf(
                    navArgument(ARG_SESSION_ID) {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) {
                val viewModel: ActiveWorkoutViewModel = viewModel(factory = factory)
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, viewModel) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP) {
                            viewModel.flushDirtyDrafts()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                ActiveWorkoutScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onReps = viewModel::onReps,
                    onStepReps = viewModel::stepReps,
                    onLoadKind = viewModel::onLoadKind,
                    onWeight = viewModel::onWeight,
                    onMinutes = viewModel::onMinutes,
                    onSeconds = viewModel::onSeconds,
                    onDistance = viewModel::onDistance,
                    onDistanceUnit = viewModel::onDistanceUnit,
                    onComplete = viewModel::completeSet,
                    onEditSet = viewModel::editCompletedSet,
                    onSkip = viewModel::skipSet,
                    onUndoSkip = viewModel::undoSkip,
                    onAddExtra = viewModel::addExtraSet,
                    onAddExtraExercise = viewModel::addExtraExercise,
                    onFocusConsumed = viewModel::consumeFocusEvent,
                    onToggleExercise = viewModel::toggleExercise,
                    onRemoveExtra = viewModel::removeExtraSet,
                    onRemoveExtraExercise = viewModel::removeExtraExercise,
                    onRequestFinish = viewModel::requestFinish,
                    onDismissFinish = viewModel::dismissFinish,
                    onConfirmFinish = viewModel::confirmFinish,
                    onRequestAbandon = viewModel::requestAbandon,
                    onDismissAbandon = viewModel::dismissAbandon,
                    onConfirmAbandon = viewModel::confirmAbandon,
                    onFinished = { summary ->
                        navController.openWorkoutComplete(summary)
                    },
                    onAbandoned = {
                        workoutHubViewModel.showAbandoned()
                        navController.popBackStack()
                    },
                    onMessageConsumed = viewModel::consumeMessage,
                    onAddRest = viewModel::addRestTenSeconds,
                    onSkipRest = viewModel::skipRest,
                    onContinueAfterRest = viewModel::continueAfterRest,
                    onStartWork = viewModel::startWork,
                    onPauseWork = viewModel::pauseWork,
                    onResumeWork = viewModel::resumeWork,
                    onFinishWorkEarly = viewModel::finishWorkEarly,
                    onConfirmTimedSet = viewModel::confirmTimedSet,
                    onConfirmCancelWork = viewModel::confirmCancelWorkNavigation,
                    onDismissCancelWork = viewModel::dismissCancelWorkNavigation,
                    onExploreProBenefits = {
                        navController.navigateInternal(AppRoutes.PRO_BENEFITS)
                    }
                )
            }
            composable(AppRoutes.ACHIEVEMENTS) {
                val wall by achievementsViewModel.presentation.collectAsStateWithLifecycle()
                val openedBadge by achievementsViewModel.openedBadgeId.collectAsStateWithLifecycle()
                AchievementsScreen(
                    presentation = wall,
                    onBack = { navController.popBackStack() },
                    onFilterSelected = achievementsViewModel::selectFilter,
                    onOpenPro = { navController.navigateInternal(AppRoutes.PRO_INFO) },
                    selectedBadgeId = openedBadge,
                    onBadgeSelected = achievementsViewModel::openBadge,
                    onDismissBadge = achievementsViewModel::closeBadge
                )
            }
            composable(
                route = AppRoutes.WORKOUT_COMPLETE_PATTERN,
                arguments = listOf(
                    navArgument(ARG_EXERCISES) {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    navArgument(ARG_COMPLETED_SETS) {
                        type = NavType.IntType
                        defaultValue = 0
                    },
                    navArgument(ARG_DURATION_MILLIS) {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                    navArgument(ARG_CLIENT_WORKOUT_ID) {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                val clientWorkoutId = entry.arguments?.getString(ARG_CLIENT_WORKOUT_ID).orEmpty()
                val completionViewModel: WorkoutCompletionViewModel = viewModel(factory = factory)
                val summaryState by completionViewModel.state.collectAsStateWithLifecycle()
                val progressionNotice by completionViewModel.notice.collectAsStateWithLifecycle()
                val applyingProgression by completionViewModel.applying.collectAsStateWithLifecycle()
                val approvalEpoch by completionViewModel.approvalEpoch.collectAsStateWithLifecycle()
                LaunchedEffect(clientWorkoutId) {
                    completionViewModel.load(clientWorkoutId)
                }
                val workoutCelebrations = if (clientWorkoutId.isBlank()) {
                    emptyList()
                } else {
                    achievementBoard.pending.filter { it.triggerClientWorkoutId == clientWorkoutId }
                }
                LaunchedEffect(workoutCelebrations) {
                    achievementsViewModel.holdWorkoutCelebrations(workoutCelebrations)
                }
                var leavingCompletion by remember { mutableStateOf(false) }
                var handlingCompletion by remember { mutableStateOf(false) }
                val completionScope = rememberCoroutineScope()
                val leaveCompletion: (Boolean) -> Unit = { apply ->
                    if (!leavingCompletion && !handlingCompletion) {
                        handlingCompletion = true
                        completionScope.launch {
                            val shouldLeave = if (!apply) {
                                true
                            } else {
                                when (val result = completionViewModel.applyApprovedPlanUpdates()) {
                                    is ApplyPlanProgressionResult.Applied -> result.updated > 0 && result.skipped == 0
                                    ApplyPlanProgressionResult.AlreadyApplied -> true
                                    else -> false
                                }
                            }
                            if (!shouldLeave) {
                                handlingCompletion = false
                            } else if (!leavingCompletion) {
                                leavingCompletion = true
                                acknowledgeThenNavigate(
                                    celebrations = workoutCelebrations,
                                    acknowledge = { pending ->
                                        achievementsViewModel.acknowledgeCelebrationsAndWait(pending)
                                    },
                                    navigate = { navController.leaveWorkoutComplete() }
                                )
                            }
                        }
                    }
                }
                WorkoutCompletionScreen(
                    state = summaryState,
                    onLeave = leaveCompletion,
                    celebrations = workoutCelebrations,
                    notice = progressionNotice,
                    applying = applyingProgression,
                    approvalEpoch = approvalEpoch
                )
            }
            composable(
                route = AppRoutes.WORKOUT_DETAIL_PATTERN,
                arguments = listOf(
                    navArgument(ARG_SESSION_ID) {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) {
                val viewModel: WorkoutDetailViewModel = viewModel(factory = factory)
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                WorkoutDetailScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onOpenActive = { id ->
                        navController.popBackStack()
                        navController.navigate(activeWorkoutRoute(id)) {
                            launchSingleTop = true
                        }
                    },
                    onRequestDeleteWorkout = viewModel::requestDeleteWorkout,
                    onDismissDeleteWorkout = viewModel::dismissDeleteWorkout,
                    onConfirmDeleteWorkout = viewModel::confirmDeleteWorkout,
                    onDeleted = {
                        runCatching {
                            navController.getBackStackEntry(AppRoutes.PROGRESS_HOME)
                                .savedStateHandle[KEY_WORKOUT_DELETED] = true
                        }
                        if (!navController.popBackStack(AppRoutes.PROGRESS_HOME, false)) {
                            navController.popBackStack()
                        }
                    },
                    onMessageConsumed = viewModel::consumeMessage
                )
            }
        }
    }
    if (onboardingGuide.showWorkoutActionCoach && showBottomBar) {
        OnboardingWorkoutSpotlight(
            targetInRoot = workoutActionBounds,
            onDismiss = onboardingGuideViewModel::dismissStartWorkoutCoach,
            onTargetClick = onPrimaryWorkoutClick
        )
    }
    if (onboardingGuide.showHeatmapSpotlight &&
        AppNavigation.canonicalRoute(currentRoute) == AppRoutes.OVERVIEW
    ) {
        OnboardingHeatmapSpotlight(
            targetInRoot = heatmapBounds,
            onDismiss = onboardingGuideViewModel::dismissHeatmapCoach,
            onConfirm = onboardingGuideViewModel::confirmHeatmapCoach
        )
    }
    if (onboardingGuide.showCalendarWeightSpotlight &&
        AppNavigation.canonicalRoute(currentRoute) == AppRoutes.OVERVIEW
    ) {
        OnboardingCalendarWeightSpotlight(
            dayInRoot = todayBounds,
            calendarInRoot = calendarBounds,
            onDismiss = onboardingGuideViewModel::dismissCalendarWeightCoach,
            onConfirm = onboardingGuideViewModel::confirmCalendarWeightCoach
        )
    }
    if (onboardingGuide.showChartSpotlight &&
        AppNavigation.canonicalRoute(currentRoute) == AppRoutes.OVERVIEW
    ) {
        OnboardingChartSpotlight(
            targetInRoot = chartBounds,
            onDismiss = onboardingGuideViewModel::dismissChartCoach,
            onConfirm = onboardingGuideViewModel::confirmChartCoach
        )
    }
    if (onboardingGuide.showCalendarHistorySpotlight &&
        AppNavigation.canonicalRoute(currentRoute) == AppRoutes.OVERVIEW
    ) {
        OnboardingCalendarHistorySpotlight(
            targetInRoot = calendarBounds,
            onDismiss = onboardingGuideViewModel::dismissCalendarHistoryCoach,
            onConfirm = onboardingGuideViewModel::confirmCalendarHistoryCoach
        )
    }
    }
    if (hubState.pickerVisible) {
        WorkoutStartPickerSheet(
            templates = hubState.templates,
            starting = hubState.isStarting,
            onDismiss = workoutHubViewModel::dismissPicker,
            onSelectTemplate = workoutHubViewModel::chooseTemplate,
            onManageTemplates = {
                workoutHubViewModel.dismissPicker()
                navController.navigateInternal(AppRoutes.TEMPLATES)
            },
            onCreateTemplate = {
                workoutHubViewModel.requestCreatePlan {
                    workoutHubViewModel.dismissPicker()
                    navController.navigateInternal(templateEditorRoute(null))
                }
            },
            todayPlanned = emptyList(),
            todayInProgress = emptyList(),
            onStartScheduled = workoutHubViewModel::startScheduled,
            onContinueScheduled = workoutHubViewModel::continueScheduled,
            resumeAvailable = hubState.activeSession != null,
            onResume = workoutHubViewModel::resumeActive,
            occurrences = hubState.quickStarts,
            onStartOccurrence = workoutHubViewModel::startQuick,
            holdingChoice = hubState.scheduledPrompt != null,
            onOpenPlan = {
                workoutHubViewModel.dismissPicker()
                navController.navigateRoot(AppRoutes.PLAN)
            },
            lockedTemplates = hubState.lockedTemplates,
            onExplorePro = {
                workoutHubViewModel.dismissPicker()
                navController.navigateInternal(AppRoutes.PRO_BENEFITS)
            }
        )
    }
    hubState.scheduledPrompt?.let { prompt ->
        ScheduledStartDialog(
            prompt = prompt,
            starting = hubState.isStarting,
            onScheduled = workoutHubViewModel::confirmScheduledStart,
            onExtra = workoutHubViewModel::confirmExtraWorkout,
            onDismiss = workoutHubViewModel::dismissScheduledStart
        )
    }
    hubState.lockedFeature?.let { feature ->
        ProInfoSheet(
            feature = feature,
            onDismiss = workoutHubViewModel::consumeLockedFeature,
            onExplore = {
                workoutHubViewModel.consumeLockedFeature()
                navController.navigateInternal(AppRoutes.PRO_BENEFITS)
            }
        )
    }
    val canonicalRoute = AppNavigation.canonicalRoute(currentRoute)
    val suppressGlobalCelebration = canonicalRoute == AppRoutes.ACTIVE_WORKOUT ||
        canonicalRoute == AppRoutes.WORKOUT_COMPLETE
    val globalCelebrations = globalCelebrationCandidates(
        pending = achievementBoard.pending,
        heldKeys = heldCelebrationKeys,
        suppressForRoute = suppressGlobalCelebration
    )
    val founderApproval = remember(entitlementRevision, founder.status) {
        founderApprovalCelebration()
    }
    val discovery = remember(entitlementRevision) { proDiscovery() }
    if (!discovery.showAutomaticOffer &&
        heldDiscoveryOffer == ProDiscoveryOfferKind.NONE &&
        discoveryOfferClosed
    ) {
        discoveryOfferClosed = false
    }
    if (discovery.showAutomaticOffer &&
        !discoveryOfferClosed &&
        heldDiscoveryOffer == ProDiscoveryOfferKind.NONE &&
        discovery.offerKind != ProDiscoveryOfferKind.NONE
    ) {
        heldDiscoveryOffer = discovery.offerKind
    }
    val welcome = remember(entitlementRevision) { welcomeBack() }
    val prompt = selectStrictOneTimePrompt(
        founderApproval = founderApproval != null,
        workoutCelebration = globalCelebrations.isNotEmpty(),
        suppressForRoute = suppressGlobalCelebration,
        discoveryOffer = heldDiscoveryOffer != ProDiscoveryOfferKind.NONE,
        discoveryWarning = discovery.showAutomaticWarning,
        welcomeOffer = welcome.showAutomaticOffer,
        welcomeWarning = welcome.showAutomaticWarning
    )
    val freeAccessBlocked = hubState.activeSession != null ||
        hubState.pickerVisible ||
        hubState.scheduledPrompt != null ||
        hubState.lockedFeature != null ||
        openNewTemplate ||
        openFounderProgram ||
        openPrivacyPolicy ||
        prompt != null ||
        FreeAccessStartupNavigation.onboardingBlocks(onboardingGuide)
    LaunchedEffect(
        freeAccess.loaded,
        freeAccess.selectionRequired,
        freeAccess.state.periodId,
        currentRoute,
        freeAccessBlocked
    ) {
        when (
            val action = FreeAccessStartupNavigation.choose(
                loaded = freeAccess.loaded,
                selectionRequired = freeAccess.selectionRequired,
                periodId = freeAccess.state.periodId,
                offeredPeriodId = offeredFreeAccessPeriod.takeIf {
                    it != FreeAccessStartupNavigation.NONE
                },
                route = currentRoute,
                blocked = freeAccessBlocked
            )
        ) {
            FreeAccessEntry.None,
            FreeAccessEntry.Defer -> Unit
            is FreeAccessEntry.Remember -> offeredFreeAccessPeriod = action.periodId
            is FreeAccessEntry.Open -> {
                offeredFreeAccessPeriod = action.periodId
                navController.navigate(AppRoutes.FREE_ACCESS) {
                    launchSingleTop = true
                }
            }
        }
    }
    val showPrivacyNotice = !suppressGlobalCelebration &&
        canonicalRoute != AppRoutes.PRIVACY &&
        privacyRevision >= 0 &&
        privacyNoticeDue()
    if (showPrivacyNotice) {
        app.mymusclemap.ui.pro.PrivacyPolicyNoticeDialog(
            onContinue = onAcknowledgePrivacyNotice,
            onViewPolicy = { navController.navigateInternal(AppRoutes.PRIVACY) }
        )
    }
    when (prompt) {
        StrictOneTimePrompt.FounderApproval -> {
            app.mymusclemap.ui.founder.FounderApprovalCelebrationDialog(
                celebration = founderApproval!!,
                onGetStarted = {
                    onAcknowledgeFounderApproval()
                    navController.navigateInternal(AppRoutes.PRO_BENEFITS)
                },
                onDismiss = onAcknowledgeFounderApproval
            )
        }
        StrictOneTimePrompt.WorkoutCelebration -> {
            CelebrationDialog(
                celebrations = globalCelebrations,
                onDismiss = { achievementsViewModel.acknowledgeCelebrations(globalCelebrations) }
            )
        }
        StrictOneTimePrompt.ProDiscoveryOffer -> {
            LaunchedEffect(heldDiscoveryOffer) {
                onProDiscoveryOfferDisplayed()
            }
            ProDiscoveryOfferDialog(
                kind = heldDiscoveryOffer,
                onActivate = {
                    val kind = heldDiscoveryOffer
                    discoveryOfferClosed = true
                    heldDiscoveryOffer = ProDiscoveryOfferKind.NONE
                    if (kind == ProDiscoveryOfferKind.SUBSCRIPTION) {
                        onSubscribe()
                    } else {
                        onActivateProDiscovery()
                    }
                },
                onNotNow = {
                    discoveryOfferClosed = true
                    heldDiscoveryOffer = ProDiscoveryOfferKind.NONE
                    onDismissProDiscoveryOffer()
                },
                onViewPro = {
                    discoveryOfferClosed = true
                    heldDiscoveryOffer = ProDiscoveryOfferKind.NONE
                    onDismissProDiscoveryOffer()
                    navController.navigateInternal(AppRoutes.PRO_BENEFITS)
                }
            )
        }
        StrictOneTimePrompt.ProDiscoveryWarning -> {
            val expiresAt = discovery.trialExpiresAt
            if (expiresAt != null) {
                ProDiscoveryWarningDialog(
                    expiresAt = expiresAt,
                    now = freshPromotionInstant(dateProvider, promotionNow),
                    onViewPlans = {
                        onDismissProDiscoveryWarning()
                        navController.navigateInternal(AppRoutes.PRO_BENEFITS)
                    },
                    onMaybeLater = onDismissProDiscoveryWarning
                )
            }
        }
        StrictOneTimePrompt.WelcomeBackOffer -> {
            app.mymusclemap.ui.pro.WelcomeBackOfferDialog(
                onActivate = onActivateWelcomeBack,
                onNotNow = onDismissWelcomeBackOffer
            )
        }
        StrictOneTimePrompt.WelcomeBackWarning -> {
            val expiresAt = welcome.trialExpiresAt
            if (expiresAt != null) {
                app.mymusclemap.ui.pro.WelcomeBackWarningDialog(
                    expiresAt = expiresAt,
                    now = freshPromotionInstant(dateProvider, promotionNow),
                    onViewPlans = {
                        onDismissWelcomeBackWarning()
                        navController.navigateInternal(AppRoutes.PRO_BENEFITS)
                    },
                    onMaybeLater = onDismissWelcomeBackWarning
                )
            }
        }
        null -> Unit
    }
}

@Composable
private fun settingsGraphViewModel(
    navController: NavHostController,
    factory: WeightViewModelFactory
): SettingsViewModel {
    val owner = remember(navController) { navController.getBackStackEntry(AppRoutes.SETTINGS) }
    return viewModel<SettingsViewModel>(viewModelStoreOwner = owner, factory = factory)
}

@Composable
private fun settingsHealthViewModel(
    navController: NavHostController,
    factory: WeightViewModelFactory
): HealthConnectViewModel {
    val owner = remember(navController) { navController.getBackStackEntry(AppRoutes.SETTINGS) }
    return viewModel<HealthConnectViewModel>(viewModelStoreOwner = owner, factory = factory)
}

@Composable
private fun AppearanceSettingsDestination(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    showLanguageSetting: Boolean,
    selectedLanguage: app.mymusclemap.domain.locale.AppLanguage,
    onLanguageSelected: (app.mymusclemap.domain.locale.AppLanguage) -> Unit,
    selectedUnitSystem: app.mymusclemap.domain.units.UnitSystem,
    onUnitSystemSelected: (app.mymusclemap.domain.units.UnitSystem) -> Unit,
    selectedBodyModel: app.mymusclemap.domain.musclemap.MuscleMapBodyModel,
    onBodyModelSelected: (app.mymusclemap.domain.musclemap.MuscleMapBodyModel) -> Unit,
    onBack: () -> Unit
) {
    val viewModel = settingsGraphViewModel(navController, factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AppearancePreferencesScreen(
        state = state,
        onSelectDefaultPalette = viewModel::selectDefaultPalette,
        onSelectCustomPalette = viewModel::selectCustomPalette,
        onEditingDarkChange = viewModel::setEditingDark,
        onDraftFieldChange = viewModel::onDraftFieldChange,
        onDraftColorPicked = viewModel::onDraftColorPicked,
        onGenerateDark = viewModel::generateDarkFromLight,
        onSaveDraft = viewModel::saveDraft,
        onCancelDraft = viewModel::cancelDraft,
        onResetCustomDraft = viewModel::resetCustomDraft,
        onMessageConsumed = viewModel::consumeMessage,
        onBack = onBack,
        showLanguageSetting = showLanguageSetting,
        selectedLanguage = selectedLanguage,
        onLanguageSelected = onLanguageSelected,
        selectedUnitSystem = selectedUnitSystem,
        onUnitSystemSelected = onUnitSystemSelected,
        selectedBodyModel = selectedBodyModel,
        onBodyModelSelected = onBodyModelSelected
    )
}

@Composable
private fun TrainingSettingsDestination(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    unitSystem: app.mymusclemap.domain.units.UnitSystem,
    weightAdjustment: app.mymusclemap.domain.units.WeightAdjustmentConfiguration,
    onWeightAdjustmentStep: (String) -> Unit,
    onBack: () -> Unit
) {
    val viewModel = settingsGraphViewModel(navController, factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var lockScreenPrompt by remember { mutableStateOf<LockScreenEnablePrompt?>(null) }
    var requestedPermissionLocally by remember { mutableStateOf(false) }
    var awaitingSettingsGrant by remember { mutableStateOf(false) }
    var settingsResume by remember { mutableIntStateOf(0) }
    val settingsLifecycle = LocalLifecycleOwner.current
    DisposableEffect(settingsLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                settingsResume += 1
            }
        }
        settingsLifecycle.lifecycle.addObserver(observer)
        onDispose { settingsLifecycle.lifecycle.removeObserver(observer) }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setLockScreenSetCompletion(true)
        }
    }
    LaunchedEffect(settingsResume) {
        if (!awaitingSettingsGrant || settingsResume == 0) return@LaunchedEffect
        awaitingSettingsGrant = false
        if (ActiveWorkoutNotifications.runtimePermissionGranted(context)) {
            viewModel.setLockScreenSetCompletion(true)
        }
    }
    val lockScreenAccessNote = remember(settingsResume, state.lockScreenSetCompletionEnabled) {
        if (!state.lockScreenSetCompletionEnabled) {
            null
        } else {
            when (ActiveWorkoutNotifications.deliveryBlock(context)) {
                LockScreenDeliveryBlock.Permission -> LockScreenAccessNote.Permission
                LockScreenDeliveryBlock.Channel -> LockScreenAccessNote.Channel
                LockScreenDeliveryBlock.None -> null
            }
        }
    }
    TrainingSettingsScreen(
        state = state,
        onSetWeeklyGoal = viewModel::setWeeklyGoal,
        onDisableWeeklyGoal = viewModel::disableWeeklyGoal,
        onBack = onBack,
        lockScreenSetCompletion = state.lockScreenSetCompletionEnabled,
        onTimerAudioChange = viewModel::setTimerAudio,
        unitSystem = unitSystem,
        weightAdjustment = weightAdjustment,
        onWeightAdjustmentStep = onWeightAdjustmentStep,
        lockScreenAccessNote = lockScreenAccessNote,
        onLockScreenSetCompletionChange = { enabled ->
            if (!enabled) {
                lockScreenPrompt = null
                viewModel.setLockScreenSetCompletion(false)
            } else {
                val activity = context as? Activity
                val decision = LockScreenEnablePolicy.decide(
                    requiresRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                    permissionGranted = ActiveWorkoutNotifications.runtimePermissionGranted(context),
                    runtimeDialogAvailable = LockScreenEnablePolicy.runtimeDialogAvailable(
                        hasRequestedBefore = state.lockScreenPermissionRequested || requestedPermissionLocally,
                        shouldShowRationale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            activity?.shouldShowRequestPermissionRationale(
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == true
                    )
                )
                when (decision) {
                    LockScreenEnableDecision.EnableNow -> viewModel.setLockScreenSetCompletion(true)
                    LockScreenEnableDecision.ExplainThenRequestPermission -> {
                        lockScreenPrompt = LockScreenEnablePrompt.RequestPermission
                    }
                    LockScreenEnableDecision.ExplainThenOpenSettings -> {
                        lockScreenPrompt = LockScreenEnablePrompt.OpenSettings
                    }
                }
            }
        },
        onOpenLockScreenAccessSettings = {
            openLockScreenSettings(
                context,
                lockScreenAccessNote ?: LockScreenAccessNote.Permission
            )
        },
        lockScreenEnablePrompt = lockScreenPrompt,
        onConfirmLockScreenEnable = {
            val prompt = lockScreenPrompt
            lockScreenPrompt = null
            when (prompt) {
                LockScreenEnablePrompt.RequestPermission -> {
                    requestedPermissionLocally = true
                    viewModel.markLockScreenPermissionRequested()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                LockScreenEnablePrompt.OpenSettings -> {
                    awaitingSettingsGrant = true
                    openLockScreenSettings(context, LockScreenAccessNote.Permission)
                }
                null -> Unit
            }
        },
        onDismissLockScreenEnable = { lockScreenPrompt = null },
        onMessageConsumed = viewModel::consumeMessage
    )
}

@Composable
private fun HealthSettingsDestination(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    onOpenHealthDetails: () -> Unit,
    onBack: () -> Unit
) {
    val viewModel = settingsGraphViewModel(navController, factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val healthViewModel = settingsHealthViewModel(navController, factory)
    val health by healthViewModel.settings.collectAsStateWithLifecycle()
    val healthPermissions = HealthConnectGateway.readPermissions(
        includeHistory = health.historyAccess != HealthHistoryAccess.Unsupported
    )
    val launchHealthPermissions = rememberHealthConnectPermissionLaunch(
        healthPermissions,
        healthViewModel::refresh
    )
    RefreshHealthConnectOnResume(healthViewModel::refresh)
    val context = LocalContext.current
    HealthConnectSettingsPage(
        health = health,
        onBack = onBack,
        onOpenHealthDetails = onOpenHealthDetails,
        userMessage = state.userMessage,
        onMessageConsumed = viewModel::consumeMessage,
        onHealthAction = {
            val opened = when (health.action) {
                HealthSettingsAction.InstallOrUpdate -> openHealthConnectProviderInstall(context)
                HealthSettingsAction.RequestPermissions -> {
                    launchHealthPermissions()
                    true
                }
                HealthSettingsAction.ManageAccess -> openHealthConnectManageAccess(context)
                HealthSettingsAction.None -> true
            }
            if (!opened) {
                viewModel.onHealthConnectOpenFailed()
            }
        },
        onRequestExerciseHistory = { launchHealthPermissions() }
    )
}

@Composable
private fun BackupSettingsDestination(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    today: LocalDate,
    onBack: () -> Unit
) {
    val viewModel = settingsGraphViewModel(navController, factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appBackupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val source = AppBackupSource(
                applicationId = context.packageName,
                versionName = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            )
            val result = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        viewModel.writeAppBackup(source, stream)
                    } ?: AppBackupWriteResult.Failed
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    AppBackupWriteResult.Failed
                }
            }
            viewModel.onAppBackupExportFinished(result)
        }
    }
    val appBackupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.restoreAppBackup {
            context.contentResolver.openInputStream(uri) ?: error("missing stream")
        }
    }
    DataBackupScreen(
        state = state,
        onBack = onBack,
        onExportClick = { appBackupExportLauncher.launch("strict-backup-$today.zip") },
        onRestoreClick = viewModel::onRestoreClicked,
        onConfirmRestoreExplanation = {
            viewModel.confirmRestoreExplanation()
            appBackupImportLauncher.launch(
                arrayOf(
                    "application/zip",
                    "application/json",
                    "application/octet-stream",
                    "text/*",
                    "*/*"
                )
            )
        },
        onDismissRestoreExplanation = viewModel::dismissRestoreExplanation,
        onDismissRestoreErrors = viewModel::dismissRestoreErrors,
        onMessageConsumed = viewModel::consumeMessage
    )
}

@Composable
private fun AboutSettingsDestination(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    showFounderBadge: Boolean,
    onOpenHelp: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onBack: () -> Unit
) {
    val viewModel = settingsGraphViewModel(navController, factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    AboutStrictScreen(
        state = state,
        onBack = onBack,
        showFounderBadge = showFounderBadge,
        onSendFeedback = {
            val subject = resources.getString(R.string.feedback_email_subject, state.appVersionName)
            val body = resources.getString(
                R.string.feedback_email_body,
                state.appVersionName,
                Build.VERSION.RELEASE,
                "${Build.MANUFACTURER}/${Build.MODEL}"
            )
            val intent = FeedbackComposer.createIntent(subject = subject, body = body)
            if (!FeedbackComposer.launch(context, intent)) {
                viewModel.onFeedbackEmailUnavailable()
            }
        },
        onOpenPrivacyPolicy = {
            val url = state.privacyPolicyUrl
            if (!url.isNullOrBlank()) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: ActivityNotFoundException) {
                }
            } else {
                onOpenPrivacy()
            }
        },
        onOpenHelp = onOpenHelp,
        onMessageConsumed = viewModel::consumeMessage
    )
}


private fun openLockScreenSettings(context: Context, note: LockScreenAccessNote) {
    val intent = when (note) {
        LockScreenAccessNote.Channel -> ActiveWorkoutNotifications.channelSettingsIntent(context)
        LockScreenAccessNote.Permission -> ActiveWorkoutNotifications.appNotificationSettingsIntent(context)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
    }
}

@Composable
private fun ExerciseCatalogDestination(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    savedStateHandle: SavedStateHandle,
    embedded: Boolean
) {
    val viewModel: ExerciseListViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saved by savedStateHandle
        .getStateFlow(KEY_CATALOG_SAVED, "")
        .collectAsStateWithLifecycle()
    LaunchedEffect(saved) {
        when (saved) {
            "created" -> viewModel.showSaved(true)
            "updated" -> viewModel.showSaved(false)
        }
        if (saved.isNotEmpty()) {
            savedStateHandle[KEY_CATALOG_SAVED] = ""
        }
    }
    ExerciseListScreen(
        state = state,
        onBack = { navController.popBackStack() },
        onAdd = {
            viewModel.requestCreate {
                navController.navigate(editorRoute(null))
            }
        },
        onEdit = { id -> navController.navigate(editorRoute(id)) },
        onQueryChange = viewModel::onQueryChange,
        onCategoryFilter = viewModel::onCategoryFilter,
        onMuscleFilter = viewModel::onMuscleFilter,
        onArchiveFilter = viewModel::onArchiveFilter,
        onClearFilters = viewModel::clearFilters,
        onArchive = viewModel::archive,
        onRestore = viewModel::restore,
        onRequestDelete = viewModel::requestDelete,
        onDismissDelete = viewModel::dismissDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onMessageConsumed = viewModel::consumeMessage,
        onDismissLocked = viewModel::consumeLockedFeature,
        onChooseFreeAccess = { navController.navigateInternal(AppRoutes.FREE_ACCESS) },
        onExplorePro = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) },
        onRequestRelease = viewModel::requestRelease,
        onDismissRelease = viewModel::dismissRelease,
        onConfirmRelease = viewModel::confirmRelease,
        embedded = embedded
    )
}

@Composable
private fun TemplateListDestination(
    navController: NavHostController,
    factory: WeightViewModelFactory,
    savedStateHandle: SavedStateHandle,
    embedded: Boolean,
    onStartTemplate: (app.mymusclemap.domain.workout.TemplateListItem) -> Unit = {}
) {
    val viewModel: TemplateListViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saved by savedStateHandle
        .getStateFlow(KEY_TEMPLATE_SAVED, "")
        .collectAsStateWithLifecycle()
    LaunchedEffect(saved) {
        when (saved) {
            "created" -> viewModel.showSaved(true)
            "updated" -> viewModel.showSaved(false)
        }
        if (saved.isNotEmpty()) {
            savedStateHandle[KEY_TEMPLATE_SAVED] = ""
        }
    }
    TemplateListScreen(
        state = state,
        onBack = { navController.popBackStack() },
        onAdd = {
            viewModel.requestCreate {
                navController.navigate(templateEditorRoute(null)) {
                    launchSingleTop = true
                }
            }
        },
        onDismissLocked = viewModel::consumeLockedFeature,
        onEdit = { id ->
            navController.navigate(templateEditorRoute(id)) {
                launchSingleTop = true
            }
        },
        onQueryChange = viewModel::onQueryChange,
        onArchiveFilter = viewModel::onArchiveFilter,
        onArchive = viewModel::archive,
        onRestore = viewModel::restore,
        onRequestDelete = viewModel::requestDelete,
        onDismissDelete = viewModel::dismissDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onMessageConsumed = viewModel::consumeMessage,
        onChooseFreeAccess = { navController.navigateInternal(AppRoutes.FREE_ACCESS) },
        onExplorePro = { navController.navigateInternal(AppRoutes.PRO_BENEFITS) },
        onStart = onStartTemplate,
        embedded = embedded
    )
}

internal fun NavHostController.navigateRoot(route: String) {
    if (route == AppRoutes.OVERVIEW) {
        if (AppNavigation.canonicalRoute(currentDestination?.route) != AppRoutes.OVERVIEW) {
            if (!popBackStack(AppRoutes.OVERVIEW, inclusive = false, saveState = true)) {
                navigate(AppRoutes.OVERVIEW) {
                    launchSingleTop = true
                }
            }
        }
        return
    }
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

internal fun NavHostController.navigateInternal(route: String) {
    if (!AppNavigation.shouldNavigate(currentDestination?.route, route)) {
        return
    }
    navigate(route) {
        launchSingleTop = true
    }
}

internal fun NavHostController.openSettingsCategory(route: String) {
    if (currentDestination?.route != AppRoutes.SETTINGS) {
        navigate(AppRoutes.SETTINGS) { launchSingleTop = true }
    }
    navigate(route) { launchSingleTop = true }
}

internal fun NavHostController.openWorkoutComplete(summary: WorkoutCompletionSummary) {
    if (!AppNavigation.shouldNavigate(currentDestination?.route, AppRoutes.WORKOUT_COMPLETE)) {
        return
    }
    navigate(workoutCompleteRoute(summary)) {
        popUpTo(AppRoutes.OVERVIEW) { inclusive = false }
        launchSingleTop = true
    }
}

internal fun NavHostController.leaveWorkoutComplete() {
    navigateRoot(AppRoutes.OVERVIEW)
}

internal fun NavHostController.openActiveWorkout(sessionId: Long) {
    if (!AppNavigation.shouldNavigate(currentDestination?.route, AppRoutes.ACTIVE_WORKOUT)) {
        return
    }
    navigate(activeWorkoutRoute(sessionId)) {
        launchSingleTop = true
    }
}
