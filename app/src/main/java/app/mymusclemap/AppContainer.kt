package app.mymusclemap

import android.content.Context
import app.mymusclemap.BuildConfig
import app.mymusclemap.data.auth.ActivityBoundGoogleIdentityProvider
import app.mymusclemap.data.auth.OkHttpStrictBackendApi
import app.mymusclemap.data.auth.StrictAuthRepository
import app.mymusclemap.data.auth.StrictSessionStore
import app.mymusclemap.data.auth.EncryptedFileStrictSessionStore
import app.mymusclemap.data.auth.strictOkHttpClient
import app.mymusclemap.data.health.HealthConnectGateway
import app.mymusclemap.data.health.HealthRepository
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.auth.FounderEntitlementCall
import app.mymusclemap.data.auth.FounderReportSubmission
import app.mymusclemap.data.founder.AccountAuthorityRefresh
import app.mymusclemap.data.founder.BackendFounderSnapshot
import app.mymusclemap.data.founder.FounderJoinCoordinator
import app.mymusclemap.data.founder.FounderProgramCoordinator
import app.mymusclemap.data.founder.FounderWorkoutFlush
import app.mymusclemap.data.founder.FounderWorkoutOutbox
import app.mymusclemap.data.founder.FounderWorkoutSubmission
import app.mymusclemap.data.founder.FounderWorkoutSync
import app.mymusclemap.data.founder.FounderWorkoutSyncScheduler
import app.mymusclemap.data.founder.FounderSetObservation
import app.mymusclemap.data.founder.FounderWorkoutObservations
import app.mymusclemap.data.founder.NativeFounderWorkout
import app.mymusclemap.data.preferences.FounderApprovalCelebrationStore
import app.mymusclemap.data.preferences.ProDiscoveryStore
import app.mymusclemap.data.preferences.ProDiscoveryStoreKind
import app.mymusclemap.data.preferences.PromotionAvailabilityStore
import app.mymusclemap.data.preferences.WelcomeBackStore
import app.mymusclemap.data.preferences.WelcomeBackStoreKind
import app.mymusclemap.data.promotion.ProDiscoveryCoordinator
import app.mymusclemap.data.promotion.PromotionAvailabilityClient
import app.mymusclemap.data.promotion.WelcomeBackClient
import app.mymusclemap.data.promotion.WelcomeBackCoordinator
import app.mymusclemap.data.promotion.WelcomeBackCoverage
import app.mymusclemap.domain.entitlement.EntitlementResolver
import app.mymusclemap.domain.entitlement.FounderAuthorityLookup
import app.mymusclemap.domain.entitlement.FounderLookupEvent
import app.mymusclemap.domain.entitlement.founderAbsenceUnverified
import app.mymusclemap.domain.entitlement.nextFounderLookup
import app.mymusclemap.domain.entitlement.ProDiscoveryCoverage
import app.mymusclemap.domain.entitlement.ProDiscoveryPolicy
import app.mymusclemap.domain.entitlement.ProDiscoverySnapshot
import app.mymusclemap.domain.entitlement.PromotionalProEntitlement
import app.mymusclemap.domain.entitlement.WelcomeBackCompletion
import app.mymusclemap.domain.entitlement.WelcomeBackPolicy
import app.mymusclemap.domain.entitlement.WelcomeBackSnapshot
import app.mymusclemap.data.preferences.FounderEntitlementCache
import app.mymusclemap.data.preferences.FounderMilestoneAcknowledgementStore
import app.mymusclemap.data.preferences.FounderRecognitionStore
import app.mymusclemap.data.preferences.FounderProgramStore
import app.mymusclemap.data.preferences.LockScreenSetCompletionPreferences
import app.mymusclemap.data.preferences.TimerSoundPreferences
import app.mymusclemap.data.preferences.WeightAdjustmentPreferences
import app.mymusclemap.data.preferences.ThemePreferences
import app.mymusclemap.data.preferences.MuscleMapBodyModelPreferences
import app.mymusclemap.data.preferences.UnitSystemPreferences
import app.mymusclemap.domain.achievements.AccountAchievementAuthority
import app.mymusclemap.data.repository.AchievementRepository
import app.mymusclemap.data.repository.AppBackupRepository
import app.mymusclemap.data.repository.BodyMeasurementRepository
import app.mymusclemap.data.repository.ExerciseRepository
import app.mymusclemap.data.repository.FirstRunCoordinator
import app.mymusclemap.data.progress.ProgressPhotoStore
import app.mymusclemap.data.repository.OnboardingRepository
import app.mymusclemap.data.repository.ProgressPhotoRepository
import java.io.File
import app.mymusclemap.data.repository.ScheduledWorkoutRepository
import app.mymusclemap.data.repository.SchedulingEntitlementReconciler
import app.mymusclemap.data.repository.PlanCalendarRepository
import app.mymusclemap.data.repository.SchedulingRepository
import app.mymusclemap.data.repository.TargetWeightGoalRepository
import app.mymusclemap.data.repository.WeightRepository
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.data.repository.WeeklyGoalRepository
import app.mymusclemap.data.repository.FreeAccessRepository
import app.mymusclemap.data.repository.WorkoutTemplateRepository
import app.mymusclemap.data.workoutimport.ContentWorkoutImportFileReader
import app.mymusclemap.ui.widget.HeatmapWidgetUpdater
import app.mymusclemap.domain.DateProvider
import app.mymusclemap.domain.SystemDateProvider
import app.mymusclemap.domain.SystemWallClock
import app.mymusclemap.domain.applyEntitlementClock
import app.mymusclemap.domain.billing.PlaySubscriptionClock
import app.mymusclemap.domain.WallClockMonitor
import app.mymusclemap.ui.workout.AppForeground
import app.mymusclemap.domain.entitlement.EntitlementComposer
import app.mymusclemap.domain.entitlement.FreeAccessLogic
import app.mymusclemap.domain.entitlement.FounderApprovalCelebration
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.FounderProgramAvailability
import app.mymusclemap.domain.entitlement.FounderProgramRules
import app.mymusclemap.domain.entitlement.effectiveFounderEnrollment
import app.mymusclemap.domain.entitlement.InactiveFounderLifetimeProvider
import app.mymusclemap.data.billing.BillingCoordinator
import app.mymusclemap.data.billing.BillingVerificationClient
import app.mymusclemap.data.billing.VerifiedSubscriptionStore
import app.mymusclemap.domain.billing.VerifiedPaidSubscription
import app.mymusclemap.domain.entitlement.PolicyBackedEntitlements
import app.mymusclemap.domain.entitlement.ProBenefitsStatus
import app.mymusclemap.ui.workout.ActiveWorkoutNotificationCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class AppContainer(
    context: Context,
    val accountUserId: String,
    val unitSystems: UnitSystemPreferences,
    val bodyModels: MuscleMapBodyModelPreferences,
    val weightAdjustment: WeightAdjustmentPreferences
) {
    private val appContext = context.applicationContext
    private val clock: Clock = SystemWallClock()
    private val systemDates = SystemDateProvider(clock)
    val dateProvider: DateProvider = systemDates
    internal val database = WeightDatabase.create(
        appContext,
        app.mymusclemap.domain.account.accountDatabaseName(accountUserId)
    )
    val weightRepository = WeightRepository(
        dao = database.weightMeasurementDao(),
        clock = clock,
        onWeightChanged = { weightChanged.get().invoke() }
    )
    val bodyMeasurementRepository = BodyMeasurementRepository(
        dao = database.bodyMeasurementDao(),
        clock = clock
    )
    private val customExerciseCreate = AtomicReference<suspend (Int) -> Boolean> { true }
    private val nativeWorkoutCompleted = AtomicReference<suspend (String) -> Unit> { _ -> }
    private val weightChanged = AtomicReference<suspend () -> Unit> { }
    private val plansChanged = AtomicReference<suspend () -> Unit> { }
    private val grantsPro = AtomicReference<() -> Boolean> { false }
    private val afterBackupRestore = AtomicReference<suspend () -> Unit> { }
    private val billingEntitlementReady = AtomicReference(false)
    private val onPlanCreated = AtomicReference<suspend (Long) -> Unit> { }
    private val onExerciseCreated = AtomicReference<suspend (Long) -> Boolean> { true }
    private val planMayStart = AtomicReference<suspend (Long) -> Boolean> { true }
    private val exerciseMayExecute = AtomicReference<suspend (Long) -> Boolean> { true }
    private val planMayUpdate = AtomicReference<suspend (Long) -> Boolean> { true }
    private val exerciseMayUpdate = AtomicReference<suspend (Long) -> Boolean> { true }
    private val founderLifetime = AtomicReference<() -> Boolean> { false }
    private val accountAuthorityState = AtomicReference(AccountAchievementAuthority())
    private val authenticatedUserId = AtomicReference<String?>(null)
    val exerciseRepository = ExerciseRepository(
        dao = database.exerciseDao(),
        clock = clock,
        templateDao = database.workoutTemplateDao(),
        sessionDao = database.workoutSessionDao(),
        allowCustomCreate = { count -> customExerciseCreate.get().invoke(count) },
        mayUpdate = { id -> exerciseMayUpdate.get().invoke(id) },
        onCustomCreated = { id -> onExerciseCreated.get().invoke(id) }
    )
    val workoutTemplateRepository = WorkoutTemplateRepository(
        templateDao = database.workoutTemplateDao(),
        exerciseDao = database.exerciseDao(),
        clock = clock,
        sessionDao = database.workoutSessionDao(),
        scheduledWorkoutDao = database.scheduledWorkoutDao(),
        onPlansChanged = { plansChanged.get().invoke() },
        mayUpdate = { id -> planMayUpdate.get().invoke(id) },
        onPlanCreated = { id -> onPlanCreated.get().invoke(id) }
    )
    val scheduledWorkoutRepository = ScheduledWorkoutRepository(
        scheduledWorkoutDao = database.scheduledWorkoutDao(),
        templateDao = database.workoutTemplateDao(),
        sessionDao = database.workoutSessionDao(),
        clock = clock
    )
    val schedulingRepository = SchedulingRepository(database.schedulingDao())
    val planCalendarRepository = PlanCalendarRepository(
        schedulingRepository,
        database.workoutSessionDao()
    )
    val targetWeightGoalRepository = TargetWeightGoalRepository(
        dao = database.targetWeightGoalDao(),
        clock = clock,
        onChanged = { achievementRepository.reconcile() }
    )
    val achievementRepository = AchievementRepository(
        database = database,
        clock = clock,
        dateProvider = dateProvider,
        grantsPro = { grantsPro.get().invoke() },
        founderLifetime = { founderLifetime.get().invoke() },
        accountAuthority = { accountAuthorityState.get() }
    )
    val workoutSessionRepository = WorkoutSessionRepository(
        sessionDao = database.workoutSessionDao(),
        templateDao = database.workoutTemplateDao(),
        exerciseDao = database.exerciseDao(),
        weightRepository = weightRepository,
        clock = clock,
        dateProvider = dateProvider,
        onHeatmapDataChanged = { HeatmapWidgetUpdater.update(appContext) },
        onNativeWorkoutCompleted = { clientWorkoutId -> nativeWorkoutCompleted.get().invoke(clientWorkoutId) },
        onTrainingHistoryChanged = { clientWorkoutId -> achievementRepository.reconcile(clientWorkoutId) },
        timersAllowed = { featureEntitlements.hasAccess(app.mymusclemap.domain.entitlement.AppFeature.WorkoutTimers) },
        planMayStart = { id -> planMayStart.get().invoke(id) },
        exerciseMayExecute = { id -> exerciseMayExecute.get().invoke(id) },
        onQualifyingActivityChanged = { founderCacheScope.launch { refreshProDiscoveryAuthority() } }
    )
    val lockScreenSetCompletion = LockScreenSetCompletionPreferences(appContext)
    val timerSounds = TimerSoundPreferences(appContext)
    val activeWorkoutNotifications = ActiveWorkoutNotificationCoordinator(
        context = appContext,
        repository = workoutSessionRepository,
        preferences = lockScreenSetCompletion,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    )
    val weeklyGoalRepository = WeeklyGoalRepository(
        dao = database.weeklyWorkoutGoalDao(),
        clock = clock,
        onGoalChanged = { achievementRepository.reconcile() },
        earliestCompletedDate = {
            database.workoutSessionDao().earliestCompletedWorkoutDate()?.let(LocalDate::parse)
        }
    )
    val themePreferences = ThemePreferences(appContext)
    val accountOnboarding = app.mymusclemap.data.preferences.AccountOnboardingStore(appContext, accountUserId)
    val systemCatalogReconciler = app.mymusclemap.data.repository.SystemCatalogReconciler(
        database,
        exerciseRepository
    )
    val progressPhotoStore = ProgressPhotoStore(
        File(appContext.filesDir, app.mymusclemap.domain.account.accountPhotoDirectory(accountUserId))
    )
    val appBackupRepository = AppBackupRepository(
        database,
        themePreferences,
        unitSystems = unitSystems,
        bodyModels = bodyModels,
        weightAdjustment = weightAdjustment,
        progressPhotoStore = progressPhotoStore,
        onHeatmapDataChanged = { HeatmapWidgetUpdater.update(appContext) },
        onAfterRestore = {
            afterBackupRestore.get().invoke()
            achievementRepository.reconcile()
        }
    )
    val legacyFounderMilestones = FounderMilestoneAcknowledgementStore(appContext)
    val founderMilestoneAcknowledgements = FounderMilestoneAcknowledgementStore(appContext, accountUserId)
    val firstRunCoordinator = FirstRunCoordinator(
        database,
        exerciseRepository,
        accountOnboarding,
        systemCatalogReconciler,
        beforePrepare = { preexisting ->
            app.mymusclemap.data.account.AccountScopedStateMigration(
                appContext,
                accountUserId,
                accountOnboarding,
                themePreferences,
                founderMilestoneAcknowledgements,
                legacyFounderMilestones
            ).run(preexisting)
        }
    )
    val founderProgramRules: FounderProgramRules = FounderProgramRuleSelection.rules
    val founderProgramAvailability = FounderProgramAvailabilitySelection.availability
    val founderProgramStore = FounderProgramStore(appContext, accountUserId)
    private val entitlementRevision = MutableStateFlow(0)
    private val subscriptionRefreshFinished = AtomicBoolean(false)
    private val founderCacheLoaded = AtomicBoolean(false)
    private val founderAuthoritySettled = AtomicBoolean(false)
    private val founderAuthorityRefreshInProgress = AtomicBoolean(false)
    // Process-local. HTTP 401 also clears the session, and startup then leaves this
    // account database closed, so losing this flag on restart is not a Free downgrade.
    private val founderLookup = AtomicReference(FounderAuthorityLookup.Unread)
    val entitlementRevisions: kotlinx.coroutines.flow.StateFlow<Int> get() = entitlementRevision
    private val founderAuthorityRefresh = Mutex()
    private val founderCacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val strictSessionRevision = MutableStateFlow(0)
    val founderEntitlementCache = FounderEntitlementCache(
        context = appContext,
        scope = founderCacheScope,
        sessionUserId = { authenticatedUserId.get() },
        onChanged = {
            refreshAccountAuthority()
            entitlementRevision.value = entitlementRevision.value + 1
        }
    )
    val founderRecognition = FounderRecognitionStore(
        context = appContext,
        sessionUserId = { authenticatedUserId.get() },
        onChanged = {
            refreshAccountAuthority()
            entitlementRevision.value = entitlementRevision.value + 1
        }
    )
    val founderApprovalCelebrations = FounderApprovalCelebrationStore(
        context = appContext,
        onChanged = {
            entitlementRevision.value = entitlementRevision.value + 1
        }
    )
    val privacyNotice = app.mymusclemap.data.preferences.PrivacyNoticeStore(
        java.io.File(appContext.filesDir, "privacy_policy_notice.txt")
    )
    private val proDiscoveryReal = ProDiscoveryStore(
        context = appContext,
        kind = ProDiscoveryStoreKind.REAL,
        onChanged = { entitlementRevision.value = entitlementRevision.value + 1 },
        userId = accountUserId
    )
    private val proDiscoverySimulation = ProDiscoveryStore(
        context = appContext,
        kind = ProDiscoveryStoreKind.SIMULATION,
        onChanged = { entitlementRevision.value = entitlementRevision.value + 1 }
    )
    private val promotionAvailability = PromotionAvailabilityStore(
        context = appContext,
        onChanged = { entitlementRevision.value = entitlementRevision.value + 1 }
    )
    private val promotionAvailabilityClient = PromotionAvailabilityClient(
        baseUrl = BuildConfig.STRICT_API_BASE_URL,
        http = strictOkHttpClient()
    )
    val proDiscovery = ProDiscoveryCoordinator(
        real = proDiscoveryReal,
        simulation = proDiscoverySimulation,
        now = { clock.instant() },
        zone = clock.zone,
        zoneSource = { clock.zone },
        completions = {
            database.workoutSessionDao().nativeCompletionEpochMillis().map { Instant.ofEpochMilli(it) }
        },
        debugConfig = { ProDiscoveryDebugSelection.current() },
        promotionsEnabled = { promotionAvailability.proDiscoveryEnabled() },
        onAvailability = { enabled ->
            founderCacheScope.launch { promotionAvailability.apply(enabled, promotionAvailability.welcomeBackEnabled()) }
        },
        onChanged = { entitlementRevision.value = entitlementRevision.value + 1 },
        authorizeActivation = {
            app.mymusclemap.data.promotion.ProDiscoveryTrialClient(
                baseUrl = BuildConfig.STRICT_API_BASE_URL,
                http = strictOkHttpClient(),
                sessionToken = { strictAccount.sessions.read()?.accessToken?.value }
            ).activate()
        }
    )
    private val welcomeBackReal = WelcomeBackStore(
        context = appContext,
        kind = WelcomeBackStoreKind.REAL,
        onChanged = { entitlementRevision.value = entitlementRevision.value + 1 },
        userId = accountUserId
    )
    private val welcomeBackSimulation = WelcomeBackStore(
        context = appContext,
        kind = WelcomeBackStoreKind.SIMULATION,
        onChanged = { entitlementRevision.value = entitlementRevision.value + 1 }
    )
    val welcomeBack = WelcomeBackCoordinator(
        real = welcomeBackReal,
        simulation = welcomeBackSimulation,
        now = { clock.instant() },
        zone = clock.zone,
        zoneSource = { clock.zone },
        completions = {
            database.workoutSessionDao().nativeCompletionRows().map { row ->
                WelcomeBackCompletion(row.clientWorkoutId, java.time.Instant.ofEpochMilli(row.completedAt))
            }
        },
        debugConfig = { WelcomeBackDebugSelection.current() },
        promotionsEnabled = { promotionAvailability.welcomeBackEnabled() },
        onChanged = { entitlementRevision.value = entitlementRevision.value + 1 },
        authorizeActivation = { workoutId ->
            WelcomeBackClient(
                baseUrl = BuildConfig.STRICT_API_BASE_URL,
                http = strictOkHttpClient(),
                sessionToken = { strictAccount.sessions.read()?.accessToken?.value }
            ).activate(workoutId)
        },
        fetchGrant = {
            WelcomeBackClient(
                baseUrl = BuildConfig.STRICT_API_BASE_URL,
                http = strictOkHttpClient(),
                sessionToken = { strictAccount.sessions.read()?.accessToken?.value }
            ).current()
        }
    )
    val verifiedSubscriptions = VerifiedSubscriptionStore(
        context = appContext,
        onChanged = { entitlementRevision.value = entitlementRevision.value + 1 },
        userId = accountUserId
    )
    val subscriptionProvider = verifiedSubscriptions
    val founderLifetimeProvider = InactiveFounderLifetimeProvider
    val founderProgram = FounderProgramCoordinator(
        store = founderProgramStore,
        sessions = database.workoutSessionDao(),
        dateProvider = dateProvider,
        rules = founderProgramRules,
        onEntitlementChanged = {
            refreshAccountAuthority()
            entitlementRevision.value = entitlementRevision.value + 1
        }
    )
    val debugEntitlementGate: app.mymusclemap.domain.entitlement.DebugEntitlementGate =
        DebugEntitlementGateSelection.open(appContext) {
            entitlementRevision.value = entitlementRevision.value + 1
        }
    val entitlementComposer = EntitlementComposer(
        subscriptionProvider = subscriptionProvider,
        founderLifetimeProvider = founderLifetimeProvider,
        clock = clock,
        founderProgram = founderProgram::currentState,
        backendFounder = founderEntitlementCache::current,
        promotionalPro = { proDiscovery.currentGrant() },
        welcomeBack = { welcomeBack.currentGrant() },
        adjustSources = EntitlementOverrideSelection::adjust,
        applyEffective = debugEntitlementGate::apply
    )
    private val schedulingEntitlementReconciler = SchedulingEntitlementReconciler(
        database = database,
        clock = clock,
        sources = { entitlementComposer.sources() },
        subscriptionEvidence = { currentSubscriptionEvidence() },
        continuity = { currentContinuityHistory() },
        founderAuthorityPending = { founderAuthorityUnresolved() },
        debugMaintainsScheduling = {
            debugEntitlementGate.control.value.mode ==
                app.mymusclemap.domain.entitlement.DebugEntitlementMode.ForcePro
        }
    )
    init {
        proDiscovery.coverage = {
            val withoutTrial = EntitlementOverrideSelection.adjust(
                entitlementComposer.sources().copy(promotionalPro = PromotionalProEntitlement())
            )
            ProDiscoveryCoverage(
                currentlyFree = !EntitlementResolver.resolve(withoutTrial, clock.instant()).grantsPro,
                continuedBeyond = { expiresAt ->
                    ProDiscoveryPolicy.continuedProBeyond(withoutTrial, expiresAt)
                }
            )
        }
        welcomeBack.coverage = {
            val withoutGrant = EntitlementOverrideSelection.adjust(
                entitlementComposer.sources().copy(welcomeBack = PromotionalProEntitlement())
            )
            WelcomeBackCoverage(
                currentlyFree = !EntitlementResolver.resolve(withoutGrant, clock.instant()).grantsPro,
                continuedBeyond = { expiresAt ->
                    WelcomeBackPolicy.continuedProBeyond(withoutGrant, expiresAt)
                }
            )
        }
    }
    val featureEntitlements: FeatureEntitlements = PolicyBackedEntitlements(
        policySource = { entitlementComposer.policy() },
        revisions = entitlementRevision
    )
    val scheduleCycleRepository = app.mymusclemap.data.repository.ScheduleCycleRepository(
        database = database,
        clock = clock,
        dates = dateProvider,
        entitlements = featureEntitlements
    )
    val scheduleActivationRepository = app.mymusclemap.data.repository.ScheduleActivationRepository(
        database = database,
        clock = clock,
        dates = dateProvider,
        entitlements = featureEntitlements
    )
    val scheduleCatalogRepository = app.mymusclemap.data.repository.ScheduleCatalogRepository(
        database = database,
        clock = clock,
        entitlements = featureEntitlements
    )
    val scheduleOccurrenceRepository = app.mymusclemap.data.repository.ScheduleOccurrenceRepository(
        database = database,
        clock = clock,
        dates = dateProvider,
        entitlements = featureEntitlements
    )
    val freeAccessRepository = FreeAccessRepository(
        dao = database.freeAccessDao(),
        templateDao = database.workoutTemplateDao(),
        exerciseDao = database.exerciseDao(),
        grantsPro = { grantsPro.get().invoke() },
        entitlementReady = { freeAccessEntitlementKnown() },
        sessionDao = database.workoutSessionDao()
    )

    init {
        customExerciseCreate.set { _ ->
            freeAccessRepository.refresh()
            FreeAccessLogic.creationAllowed(
                freeAccessRepository.current(),
                entitlementComposer.resolve().grantsPro,
                database.exerciseDao().countActiveCustom()
            )
        }
        grantsPro.set { entitlementComposer.resolve().grantsPro }
        founderLifetime.set { entitlementComposer.resolve().founderRecognized }
        planMayStart.set { id ->
            freeAccessRepository.refresh()
            freeAccessRepository.current().planAccessible(id)
        }
        planMayUpdate.set { id ->
            freeAccessRepository.refresh()
            freeAccessRepository.current().planAccessible(id)
        }
        exerciseMayUpdate.set { id ->
            val exercise = database.exerciseDao().getById(id)
            if (exercise == null || !exercise.custom) {
                true
            } else {
                freeAccessRepository.refresh()
                freeAccessRepository.current().customExerciseAccessible(id)
            }
        }
        exerciseMayExecute.set { id ->
            val exercise = database.exerciseDao().getById(id)
            if (exercise == null || !exercise.custom) {
                true
            } else {
                freeAccessRepository.refresh()
                freeAccessRepository.current().customExerciseAccessible(id)
            }
        }
        onPlanCreated.set { id -> freeAccessRepository.notePlanCreated(id) }
        onExerciseCreated.set { id -> freeAccessRepository.allocateCreatedCustomExercise(id) }
        afterBackupRestore.set {
            freeAccessRepository.refresh(legacyRestoreWithoutSelection = true)
            systemCatalogReconciler.reconcile()
            schedulingEntitlementReconciler.reconcile()
        }
        founderCacheScope.launch {
            entitlementRevision.collect {
                freeAccessRepository.refresh()
                schedulingEntitlementReconciler.reconcile()
            }
        }
        founderCacheScope.launch {
            kotlinx.coroutines.flow.combine(
                database.workoutTemplateDao().observeAll(),
                database.exerciseDao().observeAll()
            ) { _, _ -> Unit }.collect { freeAccessRepository.refresh() }
        }
        refreshAccountAuthority()
        weightChanged.set { achievementRepository.reconcile() }
        plansChanged.set { achievementRepository.reconcile() }
        nativeWorkoutCompleted.set { clientWorkoutId ->
            val state = founderProgram.currentState()
            if (FounderWorkoutSync.accepts(state.status, state.backendOwned)) {
                founderWorkoutSync.onNativeWorkoutCompleted(clientWorkoutId)
            } else {
                founderProgram.onNativeWorkoutCompleted(clientWorkoutId)
            }
            founderCacheScope.launch {
                proDiscovery.refreshHistory()
                welcomeBack.noteCompletion(clientWorkoutId)
                refreshProDiscoveryAuthority()
            }
        }
        systemDates.bind(founderCacheScope)
        if (AppForeground.inForeground()) {
            systemDates.onForeground()
        }
        founderCacheScope.launch {
            val monitor = WallClockMonitor { now ->
                PlaySubscriptionClock.nextBoundary(
                    now,
                    PlaySubscriptionClock.expiryBoundary(verifiedSubscriptions.snapshot()),
                    listOfNotNull(
                        proDiscovery.snapshot().nextBoundary,
                        welcomeBack.snapshot().nextBoundary
                    )
                )
            }
            var clockArmed = false
            systemDates.observeSamples().collect { sample ->
                applyEntitlementClock(
                    effect = monitor.onSample(sample.instant, sample.today),
                    now = sample.instant,
                    playExpiresAt = PlaySubscriptionClock.expiryBoundary(verifiedSubscriptions.snapshot()),
                    refreshFounderProgram = { refreshFounderProgramFromStore() },
                    reevaluateEntitlement = { notePromotionClock() },
                    refreshBilling = { refreshBilling() },
                    rearm = { monitor.rearm(clock.instant()) }
                )
                if (clockArmed) {
                    billing.onForegroundSample(sample.instant)
                }
                clockArmed = true
                schedulingEntitlementReconciler.reconcile()
            }
        }
    }

    suspend fun refreshFounderProgramFromStore() {
        founderProgram.refresh()
    }

    fun privacyNoticeDue(): Boolean {
        return app.mymusclemap.domain.entitlement.PrivacyPolicyNotice.due(privacyNotice.acknowledgedVersion())
    }

    fun acknowledgePrivacyNotice() {
        privacyNotice.acknowledge()
        entitlementRevision.value = entitlementRevision.value + 1
    }

    suspend fun refreshProDiscoveryAuthority() {
        val status = proDiscoveryClient().current()
        if (status != null) {
            proDiscovery.applyServer(status)
        }
    }

    fun noteProDiscoveryOfferDisplayed() {
        founderCacheScope.launch {
            val client = proDiscoveryClient()
            client.acknowledgePresented()
            val status = client.current()
            if (status != null) {
                proDiscovery.applyServer(status)
            }
        }
    }

    private fun proDiscoveryClient(): app.mymusclemap.data.promotion.ProDiscoveryTrialClient {
        return app.mymusclemap.data.promotion.ProDiscoveryTrialClient(
            baseUrl = BuildConfig.STRICT_API_BASE_URL,
            http = strictOkHttpClient(),
            sessionToken = { strictAccount.sessions.read()?.accessToken?.value }
        )
    }

    suspend fun migrateLegacyTrial() {
        val record = proDiscovery.persistedTrial()
        val activatedAt = record.activatedAt ?: return
        val expiresAt = record.expiresAt ?: return
        val marker = java.io.File(appContext.noBackupFilesDir, "trial_migrated_$accountUserId")
        if (marker.isFile) {
            return
        }
        val result = app.mymusclemap.data.promotion.ProDiscoveryTrialClient(
            baseUrl = BuildConfig.STRICT_API_BASE_URL,
            http = strictOkHttpClient(),
            sessionToken = { strictAccount.sessions.read()?.accessToken?.value }
        ).migrate(activatedAt, expiresAt)
        if (result is app.mymusclemap.data.promotion.TrialAuthorization.Granted ||
            result is app.mymusclemap.data.promotion.TrialAuthorization.AlreadyUsed
        ) {
            marker.writeText("migrated")
        }
    }

    suspend fun restoreFounderEntitlementCache() {
        authenticatedUserId.set(strictAccount.sessions.read()?.userId)
        founderEntitlementCache.load()
        founderCacheLoaded.set(true)
        founderRecognition.load()
        founderApprovalCelebrations.load()
        proDiscoveryReal.load()
        proDiscoverySimulation.load()
        promotionAvailability.load()
        welcomeBackReal.load()
        welcomeBackSimulation.load()
        proDiscovery.prepare()
        proDiscovery.refreshHistory()
        welcomeBack.prepare()
        welcomeBack.refreshHistory()
        welcomeBack.refreshRemote()
    }

    fun promotionNow(): Instant = clock.instant()

    fun proDiscoverySnapshot(): ProDiscoverySnapshot = proDiscovery.snapshot()

    fun activateProDiscovery() {
        founderCacheScope.launch { proDiscovery.activate() }
    }

    fun dismissProDiscoveryOffer() {
        founderCacheScope.launch { proDiscovery.dismissOffer() }
    }

    fun dismissProDiscoveryWarning() {
        founderCacheScope.launch { proDiscovery.dismissWarning() }
    }

    fun welcomeBackSnapshot(): WelcomeBackSnapshot = welcomeBack.snapshot()

    fun activateWelcomeBack() {
        founderCacheScope.launch { welcomeBack.activate() }
    }

    fun dismissWelcomeBackOffer() {
        founderCacheScope.launch { welcomeBack.dismissOffer() }
    }

    fun dismissWelcomeBackWarning() {
        founderCacheScope.launch { welcomeBack.dismissWarning() }
    }

    fun notePromotionClock() {
        entitlementRevision.value = entitlementRevision.value + 1
    }

    fun onAppForeground() {
        systemDates.onForeground()
    }

    fun onAppBackground() {
        systemDates.onBackground()
    }

    fun onWallClockChanged() {
        systemDates.onWallClockChanged()
    }

    suspend fun refreshPromotionAvailability() {
        val availability = promotionAvailabilityClient.read() ?: return
        promotionAvailability.apply(
            availability.proDiscoveryEnabled,
            availability.welcomeBackEnabled,
            availability.founderProgramActive
        )
    }

    /**
     * New enrollment is open only when the client build allows it and the last
     * successful backend read did not say the program is inactive. An unknown
     * read is not closure. The enrollment request remains the final authority.
     */
    fun founderEnrollmentOpen(): Boolean {
        return effectiveFounderEnrollment(
            founderProgramAvailability,
            promotionAvailability.founderProgramActive()
        ) == FounderProgramAvailability.Open
    }

    fun founderEnrollmentAvailability(): FounderProgramAvailability {
        return if (founderEnrollmentOpen()) {
            app.mymusclemap.domain.entitlement.FounderProgramAvailability.Open
        } else {
            app.mymusclemap.domain.entitlement.FounderProgramAvailability.Closed
        }
    }

    /** Trusted Founder recognition facts for program copy. This does not grant Pro. */
    fun founderMemberAccess(): app.mymusclemap.ui.founder.FounderMemberAccess {
        val now = clock.instant()
        val trusted = founderEntitlementCache.current().trusted(now)
        return app.mymusclemap.ui.founder.FounderMemberAccess(
            recognized = trusted.founderRecognized || trusted.founderLifetime,
            lifetime = trusted.founderLifetime,
            proActive = trusted.founderLifetime || trusted.founderProActive(now),
            proExpiresAt = if (trusted.founderLifetime) null else trusted.founderProExpiresAt
        )
    }

    /**
     * The celebration for the signed-in account, or null. Reads the backend program
     * snapshot and the unadjusted entitlement cache. A debug Founder override is ignored.
     */
    fun pendingFounderApprovalCelebration(): FounderApprovalCelebration? {
        if (!founderApprovalCelebrations.isLoaded()) {
            return null
        }
        val userId = authenticatedUserId.get()
        val program = founderProgram.currentState()
        val trusted = founderEntitlementCache.current().trusted(clock.instant())
        return app.mymusclemap.domain.entitlement.pendingFounderApprovalCelebration(
            userId = userId,
            backendOwned = program.backendOwned,
            status = program.status,
            founderLifetime = trusted.founderLifetime,
            founderProExpiresAt = trusted.founderProExpiresAt,
            now = clock.instant(),
            acknowledged = userId != null && founderApprovalCelebrations.isAcknowledged(userId)
        )
    }

    /**
     * Founder-grant instant for the benefits screen. It is not a Play subscription
     * expiry. The screen must not present it as billing renewal.
     */
    fun proBenefitsStatus(): ProBenefitsStatus {
        val now = clock.instant()
        val resolved = entitlementComposer.resolve()
        val trusted = founderEntitlementCache.current().trusted(now)
        return app.mymusclemap.domain.entitlement.proBenefitsStatus(
            grantsPro = resolved.grantsPro,
            founderProActive = resolved.founderProActive && trusted.founderProActive(now),
            founderLifetime = trusted.founderLifetime,
            founderProExpiresAt = trusted.founderProExpiresAt
        )
    }

    /**
     * Effective access for the benefits screen. Debug labels are omitted in release.
     * This does not read or change the verified Play subscription.
     */
    fun proBenefitsAccess(): app.mymusclemap.domain.entitlement.ProBenefitsAccess {
        return app.mymusclemap.domain.entitlement.proBenefitsAccess(
            effective = entitlementComposer.resolve(),
            actual = entitlementComposer.resolveActual(),
            revealDebugOverride = BuildConfig.DEBUG
        )
    }

    /** Records that this account has seen the celebration. Does not change Pro or recognition. */
    fun acknowledgeFounderApprovalCelebration() {
        val userId = authenticatedUserId.get() ?: return
        founderCacheScope.launch {
            founderApprovalCelebrations.acknowledge(userId)
        }
    }

    /**
     * Reads `GET /api/v1/entitlements` for the signed-in account.
     * The Founder snapshot and workout outbox are included only when the program
     * is already backend-owned. One refresh runs at a time.
     */
    suspend fun refreshAccountAuthorityFromBackend() {
        try {
            founderAuthorityRefresh.withLock {
                founderAuthorityRefreshInProgress.set(true)
                try {
                    val call = try {
                        accountAuthorityRefresh.refresh()
                    } catch (error: Throwable) {
                        noteFounderLookup(FounderEntitlementCall.Unavailable)
                        throw error
                    }
                    noteFounderLookup(call)
                } finally {
                    founderAuthorityRefreshInProgress.set(false)
                    founderAuthoritySettled.set(true)
                }
            }
        } finally {
            // Billing has already produced this process's subscription evidence.
            // A cold start reconciles from refreshBilling after this returns, so a
            // stale snapshot is not applied before that refresh.
            if (subscriptionRefreshFinished.get()) {
                schedulingEntitlementReconciler.reconcile()
            }
        }
    }

    /**
     * Founder authority is not a verified absence until the cache has been read and a
     * successful entitlement payload has been applied. A failed or rejected lookup is not
     * that payload. Scheduling still maintains another verified Pro source.
     */
    private fun founderAuthorityUnresolved(): Boolean {
        return !founderCacheLoaded.get() ||
            founderAuthorityRefreshInProgress.get() ||
            !founderAuthoritySettled.get() ||
            founderAbsenceUnverified(founderLookup.get(), founderEntitlementCache.current(), clock.instant())
    }

    private fun noteFounderLookup(call: FounderEntitlementCall) {
        val event = when (call) {
            is FounderEntitlementCall.Loaded -> FounderLookupEvent.Loaded
            FounderEntitlementCall.NoSession -> FounderLookupEvent.NoSession
            FounderEntitlementCall.Unauthenticated -> FounderLookupEvent.Unauthenticated
            FounderEntitlementCall.Unavailable -> FounderLookupEvent.Unavailable
        }
        founderLookup.set(nextFounderLookup(founderLookup.get(), event))
    }

    suspend fun flushFounderWorkoutOutbox(): FounderWorkoutFlush {
        return founderWorkoutSync.flush()
    }
    val progressPhotoRepository = ProgressPhotoRepository(
        dao = database.progressPhotoDao(),
        store = progressPhotoStore,
        clock = clock,
        dateProvider = dateProvider,
        openOriginal = { raw ->
            try {
                appContext.contentResolver.openInputStream(android.net.Uri.parse(raw))
            } catch (_: SecurityException) {
                null
            } catch (_: java.io.FileNotFoundException) {
                null
            }
        }
    )
    val healthRepository = HealthRepository(
        source = HealthConnectGateway(appContext),
        dateProvider = dateProvider,
        canImportExternalWorkouts = {
            entitlementComposer.policy().healthConnect().canImportExternalWorkouts
        }
    )
    private val strictAccount by lazy {
        val sessions = EncryptedFileStrictSessionStore.create(appContext)
        sessions.onCleared = {
            authenticatedUserId.set(null)
            founderEntitlementCache.drop()
            strictSessionRevision.value = strictSessionRevision.value + 1
        }
        sessions.onWritten = {
            val userId = sessions.read()?.userId
            authenticatedUserId.set(userId)
            founderEntitlementCache.retainAccount(userId)
            strictSessionRevision.value = strictSessionRevision.value + 1
        }
        val google = ActivityBoundGoogleIdentityProvider(
            serverClientId = BuildConfig.STRICT_GOOGLE_SERVER_CLIENT_ID
        )
        val api = OkHttpStrictBackendApi(
            baseUrl = BuildConfig.STRICT_API_BASE_URL,
            http = strictOkHttpClient(),
            sessions = sessions
        )
        StrictAccount(
            sessions = sessions,
            google = google,
            api = api,
            repository = StrictAuthRepository(
                google = google,
                api = api,
                sessions = sessions
            )
        )
    }
    private val billingVerifier = BillingVerificationClient(
        baseUrl = BuildConfig.STRICT_API_BASE_URL,
        http = strictOkHttpClient(),
        sessionToken = { strictAccount.sessions.read()?.accessToken?.value }
    )
    private val billingGateway = BillingGatewaySelection.create(appContext)
    val billing = BillingCoordinator(
        gateway = billingGateway,
        verifier = billingVerifier::verify,
        store = verifiedSubscriptions,
        current = billingVerifier::current,
        purchaseAccountId = billingVerifier::purchaseAccountId,
        clock = clock
    )

    init {
        billingGateway.setPurchaseListener { purchases, outcome ->
            founderCacheScope.launch { billing.onUpdate(purchases, outcome) }
        }
    }

    private val founderZone = ZoneId.systemDefault()
    private val founderWorkoutOutbox = FounderWorkoutOutbox(appContext)
    private val accountAuthorityRefresh by lazy {
        AccountAuthorityRefresh(
            api = strictAccount.api,
            zone = founderZone,
            founderBackendOwned = { founderProgram.currentState().backendOwned },
            applyFounderSnapshot = { snapshot -> founderProgram.applyBackendEnrollment(snapshot) },
            saveEntitlements = { loaded -> saveLoadedEntitlements(loaded) },
            dropEntitlementCache = { founderEntitlementCache.drop() },
            founderWorkoutsPending = { founderWorkoutOutbox.pendingFor(accountUserId).isNotEmpty() },
            scheduleFounderWorkoutSync = { FounderWorkoutSyncScheduler.enqueue(appContext) }
        )
    }
    private val founderWorkoutSync by lazy {
        FounderWorkoutSync(
            outbox = founderWorkoutOutbox,
            accepting = {
                val state = founderProgram.currentState()
                FounderWorkoutSync.accepts(state.status, state.backendOwned)
            },
            lookup = { clientWorkoutId ->
                val session = database.workoutSessionDao().getByClientWorkoutId(clientWorkoutId)
                val finishedAt = session?.finishedAt
                if (session == null || finishedAt == null) {
                    null
                } else {
                    val exercises = database.workoutSessionDao().getExercises(session.id)
                    val sets = database.workoutSessionDao().getSetsForSession(session.id)
                        .map { set -> FounderSetObservation(set.status, set.actualLoadKind) }
                    NativeFounderWorkout(
                        clientWorkoutId = session.clientWorkoutId,
                        completedAtEpochMilli = finishedAt,
                        localDate = session.workoutDate,
                        imported = !session.importFingerprint.isNullOrBlank(),
                        observation = FounderWorkoutObservations.derive(
                            templateName = session.templateName,
                            templateId = session.templateId,
                            startedAt = session.startedAt,
                            finishedAt = finishedAt,
                            exerciseCount = exercises.size,
                            sets = sets
                        )
                    )
                }
            },
            submit = { event ->
                val sessionUser = strictAccount.sessions.read()?.userId
                if (sessionUser == null || sessionUser != accountUserId || event.ownerUserId != accountUserId) {
                    FounderWorkoutSubmission.NoSession
                } else strictAccount.api.submitFounderWorkout(
                    clientWorkoutId = event.clientWorkoutId,
                    completedAt = Instant.ofEpochMilli(event.completedAtEpochMilli),
                    localDate = LocalDate.parse(event.localDate),
                    zone = founderZone,
                    observation = event.observation
                )
            },
            onAccepted = { snapshot -> publishFounderSnapshot(snapshot) },
            onUnauthenticated = { founderEntitlementCache.drop() },
            ownerUserId = { accountUserId },
            sessionUserId = { strictAccount.sessions.read()?.userId },
            schedule = { FounderWorkoutSyncScheduler.enqueue(appContext) }
        )
    }

    private suspend fun submitFounderTesterReport(
        submissionId: String,
        feedback: String,
        appVersion: String
    ): FounderReportSubmission {
        val result = strictAccount.api.submitFounderReport(
            submissionId = submissionId,
            feedback = feedback,
            appVersion = appVersion,
            zone = founderZone
        )
        if (result is FounderReportSubmission.Accepted) {
            publishFounderSnapshot(result.snapshot)
        }
        return result
    }

    private suspend fun publishFounderSnapshot(snapshot: BackendFounderSnapshot) {
        founderProgram.applyBackendEnrollment(snapshot)
        when (val entitlements = strictAccount.api.currentEntitlements()) {
            is FounderEntitlementCall.Loaded -> saveLoadedEntitlements(entitlements)
            FounderEntitlementCall.Unauthenticated -> founderEntitlementCache.drop()
            else -> {
                val trusted = founderEntitlementCache.current().trusted(clock.instant())
                val userId = authenticatedUserId.get() ?: return
                founderEntitlementCache.save(
                    temporaryFounderPro = snapshot.temporaryProActive,
                    founderLifetime = trusted.founderLifetime,
                    validUntil = clock.instant().plus(FounderEntitlementCache.TRUST),
                    userId = userId,
                    founderGrantedAt = trusted.founderGrantedAt,
                    specialGrants = trusted.specialGrants,
                    founderRecognized = trusted.founderRecognized,
                    founderProExpiresAt = trusted.founderProExpiresAt
                )
            }
        }
    }

    private suspend fun saveLoadedEntitlements(entitlements: FounderEntitlementCall.Loaded) {
        val userId = authenticatedUserId.get() ?: strictAccount.sessions.read()?.userId ?: return
        authenticatedUserId.set(userId)
        if (entitlements.founderRecognized || entitlements.founderLifetime) {
            founderRecognition.confirm(userId, entitlements.founderGrantedAt)
        }
        founderEntitlementCache.save(
            temporaryFounderPro = entitlements.temporaryFounderPro,
            founderLifetime = entitlements.founderLifetime,
            validUntil = clock.instant().plus(FounderEntitlementCache.TRUST),
            userId = userId,
            founderGrantedAt = entitlements.founderGrantedAt,
            specialGrants = entitlements.specialAchievements,
            founderRecognized = entitlements.founderRecognized,
            founderProExpiresAt = entitlements.founderProExpiresAt
        )
    }

    private fun refreshAccountAuthority() {
        val resolved = entitlementComposer.resolve()
        val trusted = founderEntitlementCache.current().trusted(clock.instant())
        val recognition = founderRecognition.current()
        val founderRecognized = recognition.recognized || resolved.founderRecognized
        accountAuthorityState.set(
            AccountAchievementAuthority(
                founderRecognized = founderRecognized,
                founderGrantedAtMillis = when {
                    recognition.recognized -> recognition.grantedAt?.toEpochMilli()
                        ?: trusted.founderGrantedAt?.toEpochMilli()
                    resolved.founderRecognized -> trusted.founderGrantedAt?.toEpochMilli()
                    else -> null
                },
                earlyAdopterGrantedAtMillis = trusted.specialGrantedAtMillis("EARLY_ADOPTER"),
                developerGrantedAtMillis = trusted.specialGrantedAtMillis("DEVELOPER")
            )
        )
        achievementRepository.notifyEntitlementChanged()
    }

    val strictSessionStore: StrictSessionStore
        get() = strictAccount.sessions
    val strictAuthRepository: StrictAuthRepository
        get() = strictAccount.repository

    fun bindBilling(activity: android.app.Activity) {
        billingGateway.bind(activity)
    }

    suspend fun refreshBilling() {
        verifiedSubscriptions.load()
        billingEntitlementReady.set(true)
        freeAccessRepository.refresh()
        billing.refresh()
        subscriptionRefreshFinished.set(true)
        schedulingEntitlementReconciler.reconcile()
    }

    private fun currentSubscriptionEvidence(): app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence {
        val snapshot = verifiedSubscriptions.snapshot()
        return app.mymusclemap.domain.schedule.SubscriptionReconciliationEvidence(
            hasSnapshot = snapshot != null,
            paidUntil = snapshot?.expiresAt,
            entitled = snapshot?.entitled == true,
            refreshFinished = subscriptionRefreshFinished.get(),
            acceptedThisProcess = verifiedSubscriptions.acceptedVerificationThisProcess()
        )
    }

    private fun currentContinuityHistory(): app.mymusclemap.domain.schedule.ProContinuityHistory {
        val snapshot = verifiedSubscriptions.snapshot()
        val other = mutableListOf<app.mymusclemap.domain.schedule.VerifiedCoverageInterval>()
        val openEnded = mutableListOf<app.mymusclemap.domain.schedule.OpenEndedCoverage>()
        val founder = founderEntitlementCache.current().trusted(clock.instant())
        val grantedAt = founder.founderGrantedAt
        if (founder.founderLifetime && grantedAt != null) {
            openEnded += app.mymusclemap.domain.schedule.OpenEndedCoverage(grantedAt)
        } else if (founder.temporaryFounderPro && grantedAt != null && founder.founderProExpiresAt == null) {
            openEnded += app.mymusclemap.domain.schedule.OpenEndedCoverage(grantedAt)
        } else if (grantedAt != null && founder.founderProExpiresAt != null &&
            founder.founderProExpiresAt.isAfter(grantedAt)
        ) {
            other += app.mymusclemap.domain.schedule.VerifiedCoverageInterval(
                grantedAt,
                founder.founderProExpiresAt
            )
        }
        val trial = proDiscovery.persistedTrial()
        val trialStart = trial.activatedAt
        val trialEnd = trial.expiresAt
        if (trialStart != null && trialEnd != null && trialEnd.isAfter(trialStart)) {
            other += app.mymusclemap.domain.schedule.VerifiedCoverageInterval(trialStart, trialEnd)
        }
        val welcome = welcomeBack.storedGrant()
        val welcomeStart = welcome.activatedAt
        val welcomeEnd = welcome.expiresAt
        if (welcomeStart != null && welcomeEnd != null && welcomeEnd.isAfter(welcomeStart)) {
            other += app.mymusclemap.domain.schedule.VerifiedCoverageInterval(welcomeStart, welcomeEnd)
        }
        val now = clock.instant()
        val sources = entitlementComposer.sources()
        val founderProStillActive = founder.founderProExpiresAt?.let(now::isBefore) == true
        val unproven = (founder.founderLifetime || sources.founderLifetime.active) && grantedAt == null ||
            founder.temporaryFounderPro && founder.founderProExpiresAt == null && grantedAt == null ||
            founderProStillActive && grantedAt == null && !founder.founderLifetime ||
            trialEnd != null && now.isBefore(trialEnd) && trialStart == null ||
            welcomeEnd != null && now.isBefore(welcomeEnd) && welcomeStart == null
        return app.mymusclemap.domain.schedule.ProContinuityHistory(
            subscriptionIntervals = if (snapshot?.coverageKnown == true) snapshot.coverage else emptyList(),
            subscriptionHistoryKnown = snapshot?.coverageKnown == true,
            otherIntervals = other,
            openEnded = openEnded,
            unprovenActiveCoverage = unproven
        )
    }

    /**
     * Forced debug modes are known before Play billing loads. REAL stays unknown
     * until the subscription cache has been read, so an empty cache is not a downgrade.
     */
    private fun freeAccessEntitlementKnown(): Boolean {
        return billingEntitlementReady.get() ||
            debugEntitlementGate.control.value.mode != app.mymusclemap.domain.entitlement.DebugEntitlementMode.Real
    }

    fun developerEntitlementPanel(): app.mymusclemap.domain.entitlement.DeveloperEntitlementPanel {
        val actualKnown = billingEntitlementReady.get()
        val effectiveKnown = freeAccessEntitlementKnown()
        return app.mymusclemap.domain.entitlement.buildDeveloperEntitlementPanel(
            control = debugEntitlementGate.control.value,
            actualKnown = actualKnown,
            effectiveKnown = effectiveKnown,
            actual = if (actualKnown) entitlementComposer.resolveActual() else null,
            effective = if (effectiveKnown) entitlementComposer.resolve() else null,
            decision = freeAccessRepository.current()
        )
    }

    suspend fun launchBilling(activity: android.app.Activity) {
        billing.launch(activity)
    }

    fun selectBillingOffer(offerToken: String) {
        billing.selectOffer(offerToken)
    }

    fun paidSubscriptionSnapshot(): VerifiedPaidSubscription? = verifiedSubscriptions.snapshot()

    fun bindStrictSignIn(uiContext: Context) {
        strictAccount.google.bind(uiContext)
    }

    fun unbindStrictSignIn(uiContext: Context) {
        strictAccount.google.unbind(uiContext)
    }

    private val founderJoin by lazy {
        FounderJoinCoordinator(
            auth = strictAuthRepository,
            api = strictAccount.api,
            applyEnrollment = { snapshot ->
                publishFounderSnapshot(snapshot)
                if (founderWorkoutOutbox.pending().isNotEmpty()) {
                    if (founderWorkoutSync.flush() == FounderWorkoutFlush.Retry) {
                        FounderWorkoutSyncScheduler.enqueue(appContext)
                    }
                }
            },
            zone = founderZone
        )
    }

    val onboardingRepository = OnboardingRepository(
        themePreferences = accountOnboarding,
        sessionRepository = workoutSessionRepository,
        weightRepository = weightRepository,
        templateRepository = workoutTemplateRepository
    )
    val viewModelFactory = WeightViewModelFactory(
        weightRepository = weightRepository,
        bodyMeasurementRepository = bodyMeasurementRepository,
        exerciseRepository = exerciseRepository,
        workoutTemplateRepository = workoutTemplateRepository,
        workoutSessionRepository = workoutSessionRepository,
        scheduledWorkoutRepository = scheduledWorkoutRepository,
        dateProvider = dateProvider,
        themePreferences = themePreferences,
        workoutImportFileReader = ContentWorkoutImportFileReader(appContext),
        appBackupRepository = appBackupRepository,
        firstRunCoordinator = firstRunCoordinator,
        onboardingRepository = onboardingRepository,
        progressPhotoRepository = progressPhotoRepository,
        healthRepository = healthRepository,
        featureEntitlements = featureEntitlements,
        weeklyGoalRepository = weeklyGoalRepository,
        founderProgram = founderProgram,
        founderRules = founderProgramRules,
        founderMilestoneAcknowledgements = founderMilestoneAcknowledgements,
        founderAvailability = founderProgramAvailability,
        founderEnrollmentOpen = { founderEnrollmentOpen() },
        lockScreenSetCompletion = lockScreenSetCompletion,
        timerSounds = timerSounds,
        founderJoin = { founderJoin.join() },
        founderSessionRevision = strictSessionRevision,
        founderSessionPresent = { strictSessionStore.read() != null },
        founderSubmitReport = { submissionId, feedback, appVersion ->
            submitFounderTesterReport(submissionId, feedback, appVersion)
        },
        founderRefreshAuthority = { refreshAccountAuthorityFromBackend() },
        freeAccessRepository = freeAccessRepository,
        priorProGrantEnded = {
            app.mymusclemap.domain.entitlement.priorProGrantEnded(
                sources = entitlementComposer.sources(),
                now = clock.instant(),
                actualGrantsPro = entitlementComposer.resolveActual().grantsPro,
                effectiveGrantsPro = entitlementComposer.resolve().grantsPro
            )
        },
        entitlementChanges = entitlementRevision,
        achievementRepository = achievementRepository,
        targetWeightGoalRepository = targetWeightGoalRepository,
        unitSystem = unitSystems.system,
        initialUnitSystem = unitSystems.storedOrNull()
            ?: app.mymusclemap.domain.units.UnitSystemSuggestion.fromRegion(
                java.util.Locale.getDefault().country
            ),
        persistUnitSystem = { unitSystems.write(it) },
        initialBodyModel = bodyModels.storedOrNull() ?: app.mymusclemap.domain.musclemap.MuscleMapBodyModel.MALE,
        persistBodyModel = { bodyModels.write(it) },
        scheduleCatalog = scheduleCatalogRepository,
        scheduleCycles = scheduleCycleRepository,
        scheduleActivations = scheduleActivationRepository,
        planCalendar = planCalendarRepository,
        planEdits = scheduleOccurrenceRepository,
        scheduling = schedulingRepository,
        planTemplates = database.workoutTemplateDao().observeActive().map { rows ->
            rows.map { app.mymusclemap.ui.plan.PlanTemplateChoice(it.id, it.name) }
        }
    )
}

private class StrictAccount(
    val sessions: StrictSessionStore,
    val google: ActivityBoundGoogleIdentityProvider,
    val api: OkHttpStrictBackendApi,
    val repository: StrictAuthRepository
)
