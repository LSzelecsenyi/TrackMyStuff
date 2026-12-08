package app.mymusclemap

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import app.mymusclemap.data.account.AccountDeletionOutcome
import app.mymusclemap.data.account.VerifiedAccountProfile
import app.mymusclemap.data.auth.StrictSignInResult
import app.mymusclemap.ui.auth.WelcomeSignInScreen
import app.mymusclemap.ui.settings.DeleteAccountResult
import app.mymusclemap.ui.settings.DeveloperEntitlementHost
import app.mymusclemap.ui.settings.LocalDeveloperEntitlement
import app.mymusclemap.ui.settings.PrivacyPolicyScreen
import app.mymusclemap.ui.theme.StrictBrand
import app.mymusclemap.ui.workout.AppForeground
import app.mymusclemap.domain.billing.manageSubscriptionUrl
import app.mymusclemap.domain.locale.AppLanguageApplicator
import app.mymusclemap.domain.locale.AppLanguagePolicy
import app.mymusclemap.domain.locale.SystemLanguage
import app.mymusclemap.ui.widget.refreshHeatmapWidgets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.mymusclemap.data.founder.FounderWorkoutSyncScheduler
import app.mymusclemap.data.health.HealthConnectGateway
import app.mymusclemap.data.local.DatabaseOpenProblem
import app.mymusclemap.data.repository.FirstRunDecision
import app.mymusclemap.domain.theme.AppearanceSettings
import app.mymusclemap.domain.workout.SessionStatus
import app.mymusclemap.ui.founder.AppLaunchStage
import app.mymusclemap.ui.founder.FounderProgramViewModel
import app.mymusclemap.ui.navigation.WeightTrackerNavHost
import app.mymusclemap.ui.components.musclemap.LocalMuscleMapBodyModel
import app.mymusclemap.ui.units.LocalUnitSystem
import app.mymusclemap.ui.units.LocalWeightAdjustment
import app.mymusclemap.ui.widget.HeatmapWidgetUpdater
import app.mymusclemap.ui.onboarding.OnboardingExit
import app.mymusclemap.ui.onboarding.OnboardingScreen
import app.mymusclemap.ui.onboarding.OnboardingViewModel
import app.mymusclemap.ui.pro.LocalFeatureEntitlements
import app.mymusclemap.ui.theme.WeightTrackerTheme

class MainActivity : AppCompatActivity() {
    @Volatile
    private var splashReady = false
    private val openPrivacyPolicy = mutableStateOf(false)
    private val overviewRequest = mutableIntStateOf(0)
    private val activeWorkoutSessionId = mutableStateOf<Long?>(null)
    private val activeWorkoutGeneration = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { !splashReady }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestedOrientation = requestedOrientationForSmallestWidth(
            resources.configuration.smallestScreenWidthDp
        )
        openPrivacyPolicy.value = HealthConnectGateway.isPermissionUsage(intent)
        acceptOverviewRequest(intent)
        if (savedInstanceState == null) {
            acceptActiveWorkoutRequest(intent)
        }
        val app = application as WeightTrackerApplication
        val container = app.container
        // AppCompat 1.7 replaces ComponentActivity.setContentView and only installs the
        // older view-tree owners. navigation-compose reads NavigationEventDispatcherOwner
        // the first time NavHost is composed, which is the onboarding handoff to the
        // first workout plan. Re-install on each composition in case setContentView
        // replaced the decor view after the earlier call.
        initializeViewTreeOwners()
        setContent {
            ProvideTestTags {
            initializeViewTreeOwners()
            val openProblem by app.databaseOpenProblem.collectAsStateWithLifecycle()
            if (container == null) {
                SideEffect { splashReady = true }
                if (openProblem != null) {
                    WeightTrackerTheme {
                        DatabaseOpenRecovery(
                            problem = openProblem ?: DatabaseOpenProblem.Unreadable,
                            onRetry = { app.retryDatabaseOpen() },
                            onSignOut = {
                                lifecycleScope.launch {
                                    app.signIn.auth.logout()
                                    app.accounts.clearActive()
                                    FounderWorkoutSyncScheduler.cancel(app)
                                    app.restartProcess()
                                }
                            }
                        )
                    }
                } else {
                    WelcomeGate(app)
                }
                return@ProvideTestTags
            }
            val appearance by container.themePreferences.appearance.collectAsStateWithLifecycle(
                initialValue = AppearanceSettings.Default
            )
            val units by app.unitSystems.system.collectAsStateWithLifecycle()
            val bodyModel by app.bodyModels.model.collectAsStateWithLifecycle()
            val weightAdjustment by app.weightAdjustment.configuration.collectAsStateWithLifecycle()
            LaunchedEffect(units) {
                container.activeWorkoutNotifications.refresh()
            }
            val openPrivacy by openPrivacyPolicy
            val openOverviewRequest by overviewRequest
            val openActiveSessionId by activeWorkoutSessionId
            val openActiveGeneration by activeWorkoutGeneration
            var stage by remember { mutableStateOf<AppLaunchStage?>(null) }
            var openNewTemplate by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                try {
                    container.themePreferences.persistResolvedAppearance()
                    val firstRun = container.firstRunCoordinator.prepare()
                    stage = if (firstRun == FirstRunDecision.ShowOnboarding) {
                        AppLaunchStage.Onboarding
                    } else {
                        AppLaunchStage.App
                    }
                } catch (error: Throwable) {
                    stage = AppLaunchStage.App
                    throw error
                }
            }
            if (stage != null) {
                SideEffect { splashReady = true }
            }
            CompositionLocalProvider(
                LocalFeatureEntitlements provides container.featureEntitlements,
                LocalUnitSystem provides units,
                LocalWeightAdjustment provides weightAdjustment,
                LocalMuscleMapBodyModel provides bodyModel
            ) {
                WeightTrackerTheme(appearance = appearance) {
                    val otherAccounts by app.inactiveMigrationFailures.collectAsStateWithLifecycle()
                    var dismissedMigration by rememberSaveable { mutableStateOf(false) }
                    if (!dismissedMigration && otherAccounts.isNotEmpty()) {
                        AlertDialog(
                            onDismissRequest = { dismissedMigration = true },
                            title = { Text(stringResource(R.string.database_migration_other_title)) },
                            text = { Text(stringResource(R.string.database_migration_other_body)) },
                            confirmButton = {
                                TextButton(onClick = { app.retryDatabaseOpen() }) {
                                    Text(stringResource(R.string.database_migration_retry))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { dismissedMigration = true }) {
                                    Text(stringResource(R.string.database_migration_dismiss))
                                }
                            }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                    when (stage) {
                        null -> Box(
                            modifier = Modifier.fillMaxSize(),
                            content = {}
                        )
                        AppLaunchStage.Onboarding -> {
                            val viewModel: OnboardingViewModel = viewModel(factory = container.viewModelFactory)
                            val step by viewModel.step.collectAsStateWithLifecycle()
                            val exit by viewModel.exit.collectAsStateWithLifecycle()
                            val founderJoining by viewModel.founderJoining.collectAsStateWithLifecycle()
                            val founderJoinNotice by viewModel.founderJoinNotice.collectAsStateWithLifecycle()
                            val selectedUnit by viewModel.selectedUnit.collectAsStateWithLifecycle()
                            val selectedBodyModel by viewModel.selectedBodyModel.collectAsStateWithLifecycle()
                            val enrollmentRevision by container.entitlementRevisions.collectAsStateWithLifecycle()
                            val founderEnrollmentOpen = remember(enrollmentRevision) {
                                container.founderEnrollmentOpen()
                            }
                            LaunchedEffect(exit) {
                                val chosen = exit ?: return@LaunchedEffect
                                openNewTemplate = chosen == OnboardingExit.OpenTemplateEditor
                                stage = AppLaunchStage.App
                            }
                            OnboardingScreen(
                                step = step,
                                onContinue = viewModel::onContinue,
                                onCreatePlan = viewModel::onCreatePlan,
                                onSkip = viewModel::onSkip,
                                onSetWeeklyGoal = viewModel::onWeeklyGoalSet,
                                onSkipWeeklyGoal = viewModel::onWeeklyGoalSkipped,
                                founderRules = container.founderProgramRules,
                                onJoinFounder = viewModel::onJoinFounder,
                                onDeclineFounder = viewModel::onDeclineFounder,
                                founderJoining = founderJoining,
                                founderJoinNotice = founderJoinNotice,
                                founderEnrollmentOpen = founderEnrollmentOpen,
                                selectedUnitSystem = selectedUnit,
                                onUnitSystemSelected = viewModel::onUnitSystemSelected,
                                selectedBodyModel = selectedBodyModel,
                                onBodyModelSelected = viewModel::onBodyModelSelected
                            )
                        }
                        AppLaunchStage.App -> {
                            val founderViewModel: FounderProgramViewModel =
                                viewModel(factory = container.viewModelFactory)
                            val billingState by container.billing.screen.collectAsStateWithLifecycle()
                            val freeAccessDecisions = remember(container) {
                                container.freeAccessRepository.decisions()
                            }
                            val developerEntitlement = remember(container, freeAccessDecisions) {
                                DeveloperEntitlementHost(
                                    control = container.debugEntitlementGate.control,
                                    revisions = container.entitlementRevisions,
                                    decisions = freeAccessDecisions,
                                    panel = container::developerEntitlementPanel,
                                    onSelect = container.debugEntitlementGate::select,
                                    onArmNextLaunch = {
                                        val effective = container.entitlementComposer.resolve()
                                        container.debugEntitlementGate.armFreeOnNextLaunch(
                                            effective.grantsPro
                                        )
                                    }
                                )
                            }
                            CompositionLocalProvider(
                                LocalDeveloperEntitlement provides developerEntitlement
                            ) {
                            WeightTrackerNavHost(
                                factory = container.viewModelFactory,
                                dateProvider = container.dateProvider,
                                openNewTemplate = openNewTemplate,
                                onOpenedNewTemplate = { openNewTemplate = false },
                                openPrivacyPolicy = openPrivacy,
                                onOpenedPrivacyPolicy = { openPrivacyPolicy.value = false },
                                openOverviewRequest = openOverviewRequest,
                                openActiveWorkoutSessionId = openActiveSessionId,
                                openActiveWorkoutGeneration = openActiveGeneration,
                                founderAvailability = container.founderProgramAvailability,
                                founderEnrollmentAvailability = container::founderEnrollmentAvailability,
                                founderMemberAccess = container::founderMemberAccess,
                                founderProgram = founderViewModel,
                                currentEntitlement = container.entitlementComposer::resolve,
                                entitlementChanges = container.featureEntitlements.changes(),
                                freeAccessDecisions = freeAccessDecisions,
                                founderApprovalCelebration = container::pendingFounderApprovalCelebration,
                                onAcknowledgeFounderApproval = container::acknowledgeFounderApprovalCelebration,
                                proBenefitsStatus = container::proBenefitsStatus,
                                proBenefitsAccess = container::proBenefitsAccess,
                                proDiscovery = container::proDiscoverySnapshot,
                                promotionNow = container::promotionNow,
                                onActivateProDiscovery = container::activateProDiscovery,
                                onDismissProDiscoveryOffer = container::dismissProDiscoveryOffer,
                                onDismissProDiscoveryWarning = container::dismissProDiscoveryWarning,
                                privacyRevision = container.entitlementRevisions.collectAsStateWithLifecycle().value,
                                privacyNoticeDue = container::privacyNoticeDue,
                                onAcknowledgePrivacyNotice = container::acknowledgePrivacyNotice,
                                onProDiscoveryOfferDisplayed = container::noteProDiscoveryOfferDisplayed,
                                welcomeBack = container::welcomeBackSnapshot,
                                onActivateWelcomeBack = container::activateWelcomeBack,
                                onDismissWelcomeBackOffer = container::dismissWelcomeBackOffer,
                                onDismissWelcomeBackWarning = container::dismissWelcomeBackWarning,
                                billingScreen = billingState,
                                paidSubscription = container::paidSubscriptionSnapshot,
                                onSelectBillingOffer = container::selectBillingOffer,
                                onSubscribe = {
                                    lifecycleScope.launch { container.launchBilling(this@MainActivity) }
                                },
                                onManageSubscription = { productId ->
                                    val url = if (productId.isBlank()) {
                                        "https://play.google.com/store/account/subscriptions"
                                    } else {
                                        manageSubscriptionUrl(packageName, productId)
                                    }
                                    startActivity(
                                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                    )
                                },
                                accountName = app.accounts.profile()?.displayName,
                                accountEmail = app.accounts.profile()?.email,
                                showLanguageSetting = AppLanguagePolicy.systemAllowsChoice(
                                    SystemLanguage.primary(this@MainActivity)
                                ),
                                selectedLanguage = app.resolvedLanguage,
                                onLanguageSelected = { language ->
                                    lifecycleScope.launch {
                                        app.languages.write(language)
                                        app.rememberLanguage(language)
                                        AppLanguageApplicator.apply(language)
                                        refreshHeatmapWidgets(this@MainActivity)
                                    }
                                },
                                selectedUnitSystem = units,
                                onUnitSystemSelected = { system ->
                                    lifecycleScope.launch {
                                        app.unitSystems.write(system)
                                        container.activeWorkoutNotifications.refresh()
                                    }
                                },
                                selectedBodyModel = bodyModel,
                                onBodyModelSelected = { model ->
                                    lifecycleScope.launch {
                                        app.bodyModels.write(model)
                                        HeatmapWidgetUpdater.update(this@MainActivity)
                                    }
                                },
                                weightAdjustment = weightAdjustment,
                                onWeightAdjustmentStep = { raw ->
                                    lifecycleScope.launch {
                                        app.weightAdjustment.write(units, raw)
                                    }
                                },
                                onSignOut = {
                                    lifecycleScope.launch {
                                        app.signIn.auth.logout()
                                        app.accounts.clearActive()
                                        FounderWorkoutSyncScheduler.cancel(app)
                                        app.restartProcess()
                                    }
                                },
                                onDeleteAccount = {
                                    when (app.deleteCurrentAccount()) {
                                        AccountDeletionOutcome.Deleted -> DeleteAccountResult.Deleted
                                        AccountDeletionOutcome.NeedsNetwork -> DeleteAccountResult.NeedsNetwork
                                        AccountDeletionOutcome.Cancelled -> DeleteAccountResult.Cancelled
                                        AccountDeletionOutcome.ReauthenticationRequired ->
                                            DeleteAccountResult.ReauthenticationRequired
                                        AccountDeletionOutcome.WrongAccount -> DeleteAccountResult.WrongAccount
                                        AccountDeletionOutcome.NotFound -> DeleteAccountResult.NotFound
                                        AccountDeletionOutcome.GoogleUnavailable ->
                                            DeleteAccountResult.GoogleFailed
                                        is AccountDeletionOutcome.LocalCleanupFailed ->
                                            DeleteAccountResult.LocalCleanupIncomplete
                                        AccountDeletionOutcome.Failed,
                                        AccountDeletionOutcome.NoAccount -> DeleteAccountResult.Failed
                                    }
                                },
                                onAccountDeletionFinished = { app.restartProcess() }
                            )
                            }
                        }
                    }
                    }
                }
            }
        }
            }
    }

    override fun onStart() {
        super.onStart()
        AppForeground.enter()
        val app = application as WeightTrackerApplication
        app.signIn.bind(this)
        val container = app.container ?: return
        container.onAppForeground()
        container.bindStrictSignIn(this)
        container.bindBilling(this)
        container.activeWorkoutNotifications.refresh()
        lifecycleScope.launch {
            container.refreshFounderProgramFromStore()
            // Authority before billing so the billing reconcile sees the refreshed Founder cache.
            container.refreshAccountAuthorityFromBackend()
            container.refreshPromotionAvailability()
            container.refreshBilling()
        }
    }

    override fun onStop() {
        AppForeground.exit()
        val app = application as WeightTrackerApplication
        app.signIn.unbind(this)
        app.container?.onAppBackground()
        app.container?.unbindStrictSignIn(this)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (HealthConnectGateway.isPermissionUsage(intent)) {
            openPrivacyPolicy.value = true
        }
        acceptOverviewRequest(intent)
        acceptActiveWorkoutRequest(intent)
    }

    private fun acceptActiveWorkoutRequest(intent: Intent?) {
        if (intent == null || !intent.hasExtra(EXTRA_OPEN_ACTIVE_WORKOUT)) return
        val sessionId = intent.getLongExtra(EXTRA_OPEN_ACTIVE_WORKOUT, -1L)
        intent.removeExtra(EXTRA_OPEN_ACTIVE_WORKOUT)
        if (sessionId <= 0L) return
        val container = (application as WeightTrackerApplication).container ?: return
        lifecycleScope.launch {
            val status = container.workoutSessionRepository.getAggregate(sessionId)?.session?.status
            activeWorkoutSessionId.value = if (status == SessionStatus.IN_PROGRESS) sessionId else null
            activeWorkoutGeneration.intValue += 1
        }
    }

    private fun acceptOverviewRequest(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_OVERVIEW, false) == true) {
            overviewRequest.intValue += 1
        }
    }

    companion object {
        const val EXTRA_OPEN_OVERVIEW = "app.mymusclemap.OPEN_OVERVIEW"
        const val EXTRA_OPEN_ACTIVE_WORKOUT = "app.mymusclemap.OPEN_ACTIVE_WORKOUT"
    }
}

@Composable
private fun WelcomeGate(app: WeightTrackerApplication) {
    var busy by remember { androidx.compose.runtime.mutableStateOf(false) }
    val offline = app.startupDecision().offline
    var message by remember { mutableStateOf<String?>(null) }
    var claim by remember { androidx.compose.runtime.mutableStateOf<VerifiedAccountProfile?>(null) }
    var localCleanup by remember { mutableStateOf(app.pendingLocalDeletion()) }
    var showPrivacy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val offlineFirstMessage = stringResource(R.string.welcome_offline_first)
    val canceledMessage = stringResource(R.string.welcome_canceled)
    val unavailableMessage = stringResource(R.string.welcome_unavailable)
    val invalidMessage = stringResource(R.string.welcome_invalid)
    val notConfiguredMessage = stringResource(R.string.welcome_not_configured)
    val failedMessage = stringResource(R.string.welcome_failed)
    if (showPrivacy) {
        WeightTrackerTheme {
            PrivacyPolicyScreen(onBack = { showPrivacy = false })
        }
        return
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StrictBrand.dark)
    ) {
        WelcomeSignInScreen(
            busy = busy,
            message = message ?: if (offline) stringResource(R.string.welcome_offline_first) else null,
            claimOpen = claim != null,
            localCleanupMessage = if (localCleanup) stringResource(R.string.welcome_local_cleanup) else null,
            onContinue = {
                if (busy) return@WelcomeSignInScreen
                if (app.startupDecision().offline) {
                    message = offlineFirstMessage
                    return@WelcomeSignInScreen
                }
                busy = true
                message = null
                scope.launch {
                    when (val result = app.signIn.continueWithGoogle()) {
                        is StrictSignInResult.SignedIn -> {
                            val profile = VerifiedAccountProfile(
                                userId = result.userId,
                                email = result.email,
                                displayName = result.displayName
                            )
                            if (app.accounts.legacyUnclaimed()) {
                                claim = profile
                            } else {
                                app.accounts.activate(profile)
                                app.restartProcess()
                            }
                        }
                        StrictSignInResult.Cancelled -> message = canceledMessage
                        StrictSignInResult.Unavailable -> message = unavailableMessage
                        StrictSignInResult.InvalidGoogleToken -> message = invalidMessage
                        StrictSignInResult.GoogleNotConfigured -> message = notConfiguredMessage
                        StrictSignInResult.GoogleFailed,
                        StrictSignInResult.BackendRejected -> message = failedMessage
                    }
                    busy = false
                }
            },
            onConfirmClaim = {
                val profile = claim ?: return@WelcomeSignInScreen
                app.accounts.claimLegacy(profile.userId)
                app.accounts.activate(profile)
                app.restartProcess()
            },
            onCancelClaim = {
                claim = null
                scope.launch { app.signIn.auth.logout() }
            },
            onRetryLocalCleanup = {
                localCleanup = !app.retryPendingLocalDeletion()
            },
            onOpenPrivacy = { showPrivacy = true }
        )
    }
}

@Composable
private fun DatabaseOpenRecovery(
    problem: DatabaseOpenProblem,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    val body = when (problem) {
        DatabaseOpenProblem.MigrationFailed -> R.string.database_open_migration_failed
        DatabaseOpenProblem.NewerSchema -> R.string.database_open_newer_schema
        DatabaseOpenProblem.Unreadable -> R.string.database_open_unreadable
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = stringResource(R.string.database_open_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = stringResource(body),
            modifier = Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Button(onClick = onRetry, modifier = Modifier.padding(top = 24.dp)) {
            Text(stringResource(R.string.database_migration_retry))
        }
        TextButton(onClick = onSignOut, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.settings_sign_out))
        }
    }
}

