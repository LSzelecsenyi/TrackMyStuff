package app.mymusclemap.ui.workout

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.mymusclemap.MainDispatcherRule
import app.mymusclemap.data.local.WeightDatabase
import app.mymusclemap.data.repository.ExerciseRepository
import app.mymusclemap.data.repository.ScheduledWorkoutRepository
import app.mymusclemap.data.repository.WeightRepository
import app.mymusclemap.data.repository.WorkoutSessionRepository
import app.mymusclemap.data.repository.WorkoutTemplateRepository
import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.entitlement.FreeAccessDecision
import app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
import app.mymusclemap.domain.entitlement.SelectiveFeatureEntitlements
import app.mymusclemap.domain.entitlement.FreeAccessLogic
import app.mymusclemap.domain.entitlement.FreeAccessPhase
import app.mymusclemap.domain.entitlement.FreeAccessState
import app.mymusclemap.domain.entitlement.FreeAccessSubject
import app.mymusclemap.domain.FixedDateProvider
import app.mymusclemap.domain.MutableDateProvider
import app.mymusclemap.domain.exercise.ExerciseCategory
import app.mymusclemap.domain.exercise.ExerciseDraft
import app.mymusclemap.domain.exercise.ExerciseSaveResult
import app.mymusclemap.domain.exercise.MeasurementType
import app.mymusclemap.domain.exercise.MovementPattern
import app.mymusclemap.domain.exercise.MuscleGroup
import app.mymusclemap.domain.exercise.ResistanceBasis
import app.mymusclemap.domain.exercise.WeightInterpretation
import app.mymusclemap.domain.workout.BodyWeightSource
import app.mymusclemap.domain.workout.FinishWorkoutResult
import app.mymusclemap.domain.workout.scheduledStartChoices
import app.mymusclemap.domain.workout.PlannedLoadKind
import app.mymusclemap.domain.workout.PlannedSetDraft
import app.mymusclemap.domain.workout.QuickStartOccurrence
import app.mymusclemap.domain.workout.ScheduledWorkout
import app.mymusclemap.domain.workout.ScheduleWorkoutResult
import app.mymusclemap.domain.workout.StartWorkoutResult
import app.mymusclemap.domain.workout.TemplateDraft
import app.mymusclemap.domain.workout.TemplateExerciseDraft
import app.mymusclemap.domain.workout.TemplateSaveResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import androidx.lifecycle.viewModelScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class WorkoutHubViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var database: WeightDatabase
    private lateinit var repository: ExerciseRepository
    private val viewModelStore = ViewModelStore()
    private val viewModels = mutableListOf<WorkoutHubViewModel>()
    private lateinit var templates: WorkoutTemplateRepository
    private lateinit var weights: WeightRepository
    private val today = LocalDate.parse("2026-09-15")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, WeightDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val clock = Clock.fixed(Instant.ofEpochMilli(1_000L), ZoneOffset.UTC)
        repository = ExerciseRepository(
            dao = database.exerciseDao(),
            clock = clock
        )
        templates = WorkoutTemplateRepository(
            templateDao = database.workoutTemplateDao(),
            exerciseDao = database.exerciseDao(),
            clock = clock
        )
        weights = WeightRepository(database.weightMeasurementDao(), clock)
    }

    @After
    fun tearDown() {
        val jobs = viewModels.map { it.viewModelScope.coroutineContext[Job]!! }
        viewModelStore.clear()
        runBlocking { jobs.forEach { it.join() } }
        mainDispatcherRule.dispatcher.scheduler.advanceUntilIdle()
        database.close()
        viewModels.clear()
    }

    @Test
    fun emptyCatalogProducesEmptyHubState() = runTest {
        val viewModel = hubViewModel()
        val state = viewModel.uiState.first { !it.loading }
        assertTrue(state.isEmpty)
        assertEquals(0, state.activeCount)
        assertEquals(0, state.archivedCount)
    }

    @Test
    fun hubShowsActiveAndArchivedCountsWithoutListingExercises() = runTest {
        repository.save(draft("Plank"))
        repository.save(draft("Kerékpározás"))
        val id = repository.observeAll().first().first { it.name == "Kerékpározás" }.id
        repository.archive(id)
        val viewModel = hubViewModel()
        val state = viewModel.uiState.first { !it.loading && it.activeCount == 1 }
        assertFalse(state.isEmpty)
        assertEquals(1, state.activeCount)
        assertEquals(1, state.archivedCount)
        assertEquals(0, state.activeTemplateCount)
    }

    @Test
    fun hubReportsRealTemplateAndExerciseCounts() = runTest {
        repository.save(draft("Plank"))
        val viewModel = hubViewModel()
        val emptyTemplates = viewModel.uiState.first { !it.loading && it.activeCount == 1 }
        assertEquals(0, emptyTemplates.activeTemplateCount)
        assertEquals(1, emptyTemplates.activeCount)
    }

    @Test
    fun givenNoActiveSessionWhenHubOpensThenActiveTemplatesAreListed() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        saveTemplate("Push – Kondipark", exerciseId)
        saveTemplate("Záró", exerciseId)
        val viewModel = hubViewModel()
        val state = viewModel.uiState.first { !it.loading && it.templates.size == 2 }
        assertNull(state.activeSession)
        assertEquals(listOf("Push – Kondipark", "Záró"), state.templates.map { it.template.name })
        assertTrue(state.templates.all { it.exerciseCount == 1 && it.setCount == 2 })
    }

    @Test
    fun givenActiveSessionWhenHubOpensThenInProgressSummaryIsPresent() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push – Kondipark", exerciseId)
        val sessionRepository = sessions()
        val started = sessionRepository.start(templateId)
        assertTrue(started is StartWorkoutResult.Started)
        val viewModel = hubViewModel(sessionRepository)
        val state = viewModel.uiState.first { it.activeSession != null }
        assertEquals("Push – Kondipark", state.activeSession!!.session.templateName)
        assertEquals(0, state.activeSession!!.completedSets)
        assertEquals(2, state.activeSession!!.totalSets)
    }

    @Test
    fun givenSameDayWeightWhenTemplateChosenThenSessionUsesMeasuredSameDayWithoutWeightPrompt() = runTest {
        weights.save(today, 82.4)
        val exerciseId = saveExercise("Húzódzkodás")
        saveTemplate("Push – Kondipark", exerciseId)
        val viewModel = hubViewModel()
        val item = viewModel.uiState.first { it.templates.size == 1 }.templates.single()
        viewModel.onPrimaryWorkoutAction()
        viewModel.uiState.first { it.pickerVisible }
        viewModel.chooseTemplate(item)
        val started = viewModel.uiState.first { it.startedSessionId != null }
        assertNotNull(started.startedSessionId)
        assertFalse(started.pickerVisible)
        assertFalse(started.isStarting)
        val stored = sessions().getAggregate(started.startedSessionId!!)!!
        assertEquals(82.4, stored.session.bodyWeightKg!!, 0.0)
        assertEquals(BodyWeightSource.MEASURED_SAME_DAY, stored.session.bodyWeightSource)
    }

    @Test
    fun givenStartAlreadyInProgressWhenChosenAgainThenOnlyOneSessionIsCreated() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        saveTemplate("Push – Kondipark", exerciseId)
        val viewModel = hubViewModel()
        val item = viewModel.uiState.first { it.templates.size == 1 }.templates.single()
        viewModel.onPrimaryWorkoutAction()
        viewModel.uiState.first { it.pickerVisible }
        viewModel.chooseTemplate(item)
        viewModel.chooseTemplate(item)
        val started = viewModel.uiState.first { it.startedSessionId != null }
        assertNotNull(started.startedSessionId)
        assertFalse(started.isStarting)
        val inProgress = sessions().observeInProgress().first()
        assertEquals(started.startedSessionId, inProgress?.session?.id)
    }

    @Test
    fun givenUserDismissesPickerWhenNoTemplateChosenThenNothingIsWritten() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        saveTemplate("Push – Kondipark", exerciseId)
        val viewModel = hubViewModel()
        viewModel.uiState.first { it.templates.size == 1 }
        viewModel.onPrimaryWorkoutAction()
        viewModel.uiState.first { it.pickerVisible }
        viewModel.dismissPicker()
        val state = viewModel.uiState.first { !it.pickerVisible && !it.loading }
        assertFalse(state.pickerVisible)
        assertNull(state.startedSessionId)
        assertNull(sessions().observeInProgress().first())
    }

    @Test
    fun givenTwoStartRequestsWhenFirstStartIsRunningThenSecondIsIgnored() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        saveTemplate("Push – Kondipark", exerciseId)
        saveTemplate("Pull", exerciseId)
        val viewModel = hubViewModel()
        val items = viewModel.uiState.first { it.templates.size == 2 }.templates
        viewModel.onPrimaryWorkoutAction()
        viewModel.uiState.first { it.pickerVisible }
        viewModel.chooseTemplate(items[0])
        viewModel.chooseTemplate(items[1])
        val started = viewModel.uiState.first { it.startedSessionId != null }
        val stored = sessions().getAggregate(started.startedSessionId!!)!!
        assertEquals(items[0].template.id, stored.session.templateId)
        assertEquals(1, listOfNotNull(sessions().observeInProgress().first()).size)
    }

    @Test
    fun givenNoActiveSessionWhenPrimaryActionThenPickerOpensWithHungarianAbc() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        saveTemplate("Záró", exerciseId)
        saveTemplate("Álló evezés", exerciseId)
        saveTemplate("Alma", exerciseId)
        val viewModel = hubViewModel()
        viewModel.uiState.first { !it.loading && it.templates.size == 3 }
        val first = viewModel.onPrimaryWorkoutAction()
        val second = viewModel.onPrimaryWorkoutAction()
        assertEquals(WorkoutPrimaryAction.ShowPicker, first)
        assertEquals(WorkoutPrimaryAction.Ignored, second)
        val state = viewModel.uiState.first { it.pickerVisible }
        assertEquals(listOf("Álló evezés", "Alma", "Záró"), state.templates.map { it.template.name })
        assertNull(state.activeSession)
        assertNull(state.startedSessionId)
    }

    @Test
    fun givenPickerWhenTemplateChosenThenStartRunsOnceWithoutWeightDialog() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        saveTemplate("Push – Kondipark", exerciseId)
        val viewModel = hubViewModel()
        val item = viewModel.uiState.first { it.templates.size == 1 }.templates.single()
        viewModel.onPrimaryWorkoutAction()
        viewModel.uiState.first { it.pickerVisible }
        viewModel.chooseTemplate(item)
        viewModel.chooseTemplate(item)
        val started = viewModel.uiState.first { it.startedSessionId != null }
        assertFalse(started.pickerVisible)
        assertEquals(item.template.id, sessions().getAggregate(started.startedSessionId!!)!!.session.templateId)
        assertEquals(started.startedSessionId, sessions().observeInProgress().first()?.session?.id)
    }

    @Test
    fun givenEmptyTemplateWhenChosenThenExistingErrorIsShownAndPickerStaysRecoverable() = runTest {
        templates.save(TemplateDraft(name = "Üres"))
        val viewModel = hubViewModel()
        val item = viewModel.uiState.first { it.templates.size == 1 }.templates.single()
        viewModel.onPrimaryWorkoutAction()
        viewModel.uiState.first { it.pickerVisible }
        viewModel.chooseTemplate(item)
        val failed = viewModel.uiState.first { it.message == WorkoutHubMessage.TemplateEmpty }
        assertEquals(WorkoutHubMessage.TemplateEmpty, failed.message)
        assertTrue(failed.pickerVisible)
        assertNull(failed.startedSessionId)
        assertNull(sessions().observeInProgress().first())
        assertEquals(WorkoutPrimaryAction.Ignored, viewModel.onPrimaryWorkoutAction())
        viewModel.dismissPicker()
        viewModel.uiState.first { !it.pickerVisible }
        assertEquals(WorkoutPrimaryAction.ShowPicker, viewModel.onPrimaryWorkoutAction())
    }

    @Test
    fun givenActiveSessionWhenPrimaryActionThenResumeWithoutPicker() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push – Kondipark", exerciseId)
        val sessionRepository = sessions()
        val started = sessionRepository.start(templateId)
        assertTrue(started is StartWorkoutResult.Started)
        val viewModel = hubViewModel(sessionRepository)
        val state = viewModel.uiState.first { it.activeSession != null }
        assertEquals(WorkoutPrimaryAction.ShowPicker, viewModel.onPrimaryWorkoutAction())
        assertTrue(viewModel.uiState.first { it.pickerVisible }.pickerVisible)
        viewModel.resumeActive()
        assertEquals(state.activeSession!!.session.id, viewModel.uiState.first { it.startedSessionId != null }.startedSessionId)
        assertFalse(viewModel.uiState.first { !it.pickerVisible }.pickerVisible)
        assertEquals(WorkoutPrimaryAction.ShowPicker, viewModel.onPrimaryWorkoutAction())
    }

    @Test
    fun givenNoTemplatesWhenPickerOpensThenEmptyListIsEmitted() = runTest {
        val viewModel = hubViewModel()
        viewModel.uiState.first { !it.loading }
        viewModel.onPrimaryWorkoutAction()
        val state = viewModel.uiState.first { it.pickerVisible }
        assertTrue(state.templates.isEmpty())
        assertTrue(state.quickStarts.isEmpty())
        assertEquals(0, state.activeTemplateCount)
    }

    @Test
    fun givenNewRepositoryEmissionWhenSessionAppearsThenPickerCloses() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push – Kondipark", exerciseId)
        val viewModel = hubViewModel()
        viewModel.uiState.first { it.templates.size == 1 }
        viewModel.onPrimaryWorkoutAction()
        viewModel.uiState.first { it.pickerVisible }
        val started = sessions().start(templateId)
        assertTrue(started is StartWorkoutResult.Started)
        val state = viewModel.uiState.first { it.activeSession != null && !it.pickerVisible }
        assertFalse(state.pickerVisible)
        assertEquals(WorkoutPrimaryAction.ShowPicker, viewModel.onPrimaryWorkoutAction())
        viewModel.resumeActive()
        assertEquals(state.activeSession!!.session.id, viewModel.uiState.first { it.startedSessionId != null }.startedSessionId)
    }

    @Test
    fun givenTodaySchedulesWhenPickerOpensThenTheScheduledPlanStaysInTheOrdinaryList() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        saveTemplate("Záró", exerciseId)
        val scheduleId = (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled).id
        val viewModel = hubViewModel()
        viewModel.onPrimaryWorkoutAction()
        val state = viewModel.uiState.first { it.pickerVisible && it.todayPlanned.size == 1 }
        assertEquals(listOf(scheduleId), state.todayPlanned.map { it.id })
        assertEquals(listOf("Push A"), state.todayPlanned.map { it.templateName })
        assertEquals(listOf("Push A", "Záró"), state.templates.map { it.template.name })
        assertTrue(state.todayInProgress.isEmpty())
    }

    @Test
    fun givenTodayPlannedWhenStartedFromHubThenScheduledWorkoutIdIsPassed() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        val scheduleId = (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled).id
        val viewModel = hubViewModel()
        val planned = viewModel.uiState.first { it.todayPlanned.size == 1 }.todayPlanned.single()
        viewModel.onPrimaryWorkoutAction()
        viewModel.startScheduled(planned)
        viewModel.startScheduled(planned)
        val started = viewModel.uiState.first { it.startedSessionId != null }
        val stored = sessions().getAggregate(started.startedSessionId!!)!!
        assertEquals(scheduleId, stored.session.scheduledWorkoutId)
        assertEquals(started.startedSessionId, sessions().observeInProgress().first()?.session?.id)
    }

    @Test
    fun givenNoTodaySchedulesWhenPickerOpensThenTodaySectionStaysEmpty() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        saveTemplate("Push A", exerciseId)
        val viewModel = hubViewModel()
        viewModel.onPrimaryWorkoutAction()
        val state = viewModel.uiState.first { it.pickerVisible }
        assertTrue(state.todayPlanned.isEmpty())
        assertTrue(state.todayInProgress.isEmpty())
        assertEquals(listOf("Push A"), state.templates.map { it.template.name })
    }

    @Test
    fun givenTodayInProgressWhenContinuedThenActiveRouteIdIsEmitted() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        val scheduleId = (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled).id
        val started = sessions().start(push, scheduleId) as StartWorkoutResult.Started
        val viewModel = hubViewModel()
        val inProgress = viewModel.uiState.first { it.todayInProgress.size == 1 }.todayInProgress.single()
        viewModel.continueScheduled(inProgress)
        assertEquals(started.sessionId, viewModel.uiState.first { it.startedSessionId != null }.startedSessionId)
    }

    @Test
    fun givenTodayScheduleWhenLocalDatePassesMidnightThenHubDropsItFromTodaySection() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        val dates = MutableDateProvider(today, java.time.LocalTime.of(23, 50))
        (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled)
        val viewModel = hubViewModel(dateProvider = dates)
        viewModel.onPrimaryWorkoutAction()
        viewModel.uiState.first { it.pickerVisible && it.todayPlanned.size == 1 }
        dates.setNow(today.plusDays(1), java.time.LocalTime.of(0, 5))
        val afterMidnight = viewModel.uiState.first { it.todayPlanned.isEmpty() && !it.loading }
        assertTrue(afterMidnight.todayPlanned.isEmpty())
        assertTrue(afterMidnight.todayInProgress.isEmpty())
        assertEquals(listOf("Push A"), afterMidnight.templates.map { it.template.name })
    }

    @Test
    fun givenActiveScheduledSessionWhenDayChangesThenResumeStillWorks() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        val dates = MutableDateProvider(today)
        val scheduleId = (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled).id
        val sessionRepository = sessions(dates)
        val started = sessionRepository.start(push, scheduleId) as StartWorkoutResult.Started
        val viewModel = hubViewModel(sessionRepository, dates)
        viewModel.uiState.first { it.activeSession != null && it.todayInProgress.size == 1 }
        dates.setDate(today.plusDays(1))
        val afterMidnight = viewModel.uiState.first {
            it.activeSession != null && it.todayInProgress.isEmpty()
        }
        assertEquals(started.sessionId, afterMidnight.activeSession!!.session.id)
        assertEquals(WorkoutPrimaryAction.ShowPicker, viewModel.onPrimaryWorkoutAction())
        viewModel.resumeActive()
        assertEquals(started.sessionId, viewModel.uiState.first { it.startedSessionId != null }.startedSessionId)
    }

    @Test
    fun givenExistingScheduleWhenNewHubViewModelIsCreatedThenTodayPlannedIsRestored() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        val scheduleId = (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled).id
        val first = hubViewModel()
        assertEquals(listOf(scheduleId), first.uiState.first { it.todayPlanned.size == 1 }.todayPlanned.map { it.id })
        val second = hubViewModel()
        assertEquals(listOf(scheduleId), second.uiState.first { it.todayPlanned.size == 1 }.todayPlanned.map { it.id })
        assertNull(second.uiState.value.startedSessionId)
        assertFalse(second.uiState.value.pickerVisible)
    }

    @Test
    fun givenStalePlannedItemWhenDayChangedThenStartIsIgnored() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        val dates = MutableDateProvider(today)
        (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled)
        val sessionRepository = sessions(dates)
        val viewModel = hubViewModel(sessionRepository, dates)
        viewModel.onPrimaryWorkoutAction()
        val planned = viewModel.uiState.first { it.pickerVisible && it.todayPlanned.size == 1 }.todayPlanned.single()
        dates.setDate(today.plusDays(1))
        viewModel.uiState.first { it.todayPlanned.isEmpty() }
        viewModel.startScheduled(planned)
        assertNull(viewModel.uiState.value.startedSessionId)
        assertNull(sessionRepository.observeInProgress().first())
    }

    @Test
    fun freeAccessMovesPlansBetweenAvailableAndLockedWithoutRewritingThem() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val ids = listOf("Plan A", "Plan B", "Plan C", "Plan D", "Plan E").map { name ->
            saveTemplate(name, exerciseId)
        }
        val subjects = ids.map { FreeAccessSubject(it, it) }
        val decisions = MutableStateFlow(FreeAccessLogic.unknown())
        val viewModel = hubViewModel(accessDecisions = decisions)
        val open = viewModel.uiState.first { it.templates.size == 5 }
        assertTrue(open.lockedTemplates.isEmpty())
        assertEquals(ids.sorted(), open.templates.map { it.template.id })
        val confirmed = FreeAccessLogic.decide(
            state = FreeAccessState(
                periodId = 2L,
                lastKnownPro = false,
                phase = FreeAccessPhase.Confirmed,
                selectedPlanIds = ids.take(3).toSet()
            ),
            grantsPro = false,
            plans = subjects,
            customExercises = emptyList()
        )
        decisions.value = confirmed
        val limited = viewModel.uiState.first { it.lockedTemplates.size == 2 }
        assertEquals(ids.take(3), limited.templates.map { it.template.id })
        assertEquals(ids.drop(3), limited.lockedTemplates.map { it.template.id })
        assertTrue(limited.templates.all { confirmed.planAccessible(it.template.id) })
        assertTrue(limited.lockedTemplates.none { confirmed.planAccessible(it.template.id) })
        decisions.value = FreeAccessLogic.decide(
            state = confirmed.state,
            grantsPro = true,
            plans = subjects,
            customExercises = emptyList()
        )
        val restored = viewModel.uiState.first { it.lockedTemplates.isEmpty() && it.templates.size == 5 }
        assertEquals(ids, restored.templates.map { it.template.id })
    }

    @Test
    fun requiredSelectionDoesNotTreatDraftPlanIdsAsStartable() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val ids = listOf("Plan A", "Plan B", "Plan C", "Plan D").map { saveTemplate(it, exerciseId) }
        val required = FreeAccessLogic.decide(
            state = FreeAccessState(
                periodId = 2L,
                lastKnownPro = false,
                phase = FreeAccessPhase.Required,
                selectedPlanIds = ids.take(3).toSet()
            ),
            grantsPro = false,
            plans = ids.map { FreeAccessSubject(it, it) },
            customExercises = emptyList()
        )
        val viewModel = hubViewModel(accessDecisions = flowOf(required))
        val state = viewModel.uiState.first { it.lockedTemplates.size == ids.size }
        assertTrue(state.templates.isEmpty())
        assertTrue(ids.all { !required.planAccessible(it) })
    }

    @Test
    fun anArchivedPlanStaysOutOfTheStartLists() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val keep = saveTemplate("Keep", exerciseId)
        val archived = saveTemplate("Archived", exerciseId)
        assertTrue(templates.archive(archived))
        val decision = FreeAccessLogic.decide(
            state = FreeAccessState(1L, false, FreeAccessPhase.NotRequired),
            grantsPro = false,
            plans = listOf(FreeAccessSubject(keep, 1L), FreeAccessSubject(archived, 2L)),
            customExercises = emptyList()
        )
        val viewModel = hubViewModel(accessDecisions = flowOf(decision))
        val state = viewModel.uiState.first { it.templates.any { item -> item.template.id == keep } }
        assertTrue(state.templates.none { it.template.id == archived })
        assertTrue(state.lockedTemplates.none { it.template.id == archived })
        assertTrue(decision.planAccessible(keep))
    }

    @Test
    fun aLockedPlanScheduledForTodayIsNotOfferedAsStartable() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled)
        val decision = FreeAccessLogic.decide(
            state = FreeAccessState(
                periodId = 2L,
                lastKnownPro = false,
                phase = FreeAccessPhase.Confirmed,
                selectedPlanIds = emptySet()
            ),
            grantsPro = false,
            plans = listOf(FreeAccessSubject(push, push)),
            customExercises = emptyList()
        )
        val viewModel = hubViewModel(accessDecisions = flowOf(decision))
        val state = viewModel.uiState.first { it.lockedTemplates.any { item -> item.template.id == push } }
        assertTrue(state.todayPlanned.isEmpty())
        assertTrue(state.templates.isEmpty())
        assertFalse(decision.planAccessible(push))
    }

    @Test
    fun quickStartMaterializesNothingForAnUnscheduledTemplateAndLinksAManualRow() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        val scheduleId = (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled).id
        val viewModel = hubViewModel(
            scheduling = app.mymusclemap.data.repository.SchedulingRepository(database.schedulingDao()),
            occurrenceEdits = app.mymusclemap.data.repository.ScheduleOccurrenceRepository(
                database,
                Clock.fixed(today.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC),
                FixedDateProvider(today),
                app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
            )
        )
        viewModel.onPrimaryWorkoutAction()
        val planned = viewModel.uiState.first { it.quickStarts.size == 1 }.quickStarts.single()
        assertEquals(scheduleId, planned.materializedId)
        assertTrue(planned.manual)
        viewModel.startQuick(planned)
        val started = viewModel.uiState.first { it.startedSessionId != null }
        viewModel.startQuick(planned)
        val stored = sessions().getAggregate(started.startedSessionId!!)!!.session
        assertEquals(scheduleId, stored.scheduledWorkoutId)
        assertEquals(scheduleId, sessions().observeInProgress().first()!!.session.scheduledWorkoutId)
        assertTrue(sessions().abandon(started.startedSessionId!!) is app.mymusclemap.domain.workout.AbandonWorkoutResult.Abandoned)
        val otherId = saveTemplate("Other", exerciseId)
        val fresh = hubViewModel()
        fresh.onPrimaryWorkoutAction()
        val other = fresh.uiState.first { state ->
            state.templates.any { it.template.id == otherId }
        }.templates.first { it.template.id == otherId }
        fresh.chooseTemplate(other)
        val unscheduled = fresh.uiState.first { it.startedSessionId != null }.startedSessionId!!
        assertNull(sessions().getAggregate(unscheduled)!!.session.scheduledWorkoutId)
    }

    @Test
    fun todayQuickStartKeepsEachScheduledWorkoutOnItsOwnRow() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val push = saveTemplate("Push A", exerciseId)
        val pull = saveTemplate("Pull A", exerciseId)
        val pushId = (scheduled().schedule(push, today) as ScheduleWorkoutResult.Scheduled).id
        val pullId = (scheduled().schedule(pull, today) as ScheduleWorkoutResult.Scheduled).id
        val viewModel = hubViewModel(scheduling = app.mymusclemap.data.repository.SchedulingRepository(database.schedulingDao()))
        viewModel.onPrimaryWorkoutAction()
        val rows = viewModel.uiState.first { it.quickStarts.size == 2 }.quickStarts
        assertEquals(setOf(pushId, pullId), rows.map { it.materializedId }.toSet())
        assertEquals(2, rows.map { it.key }.distinct().size)
        assertTrue(rows.all { it.manual && !it.inProgress })
    }

    @Test
    fun startingAVirtualOccurrenceMaterializesOneLinkedSession() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Pull", exerciseId)
        val clock = Clock.fixed(today.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        val scheduleId = (
            app.mymusclemap.data.repository.ScheduleCatalogRepository(database, clock).create("Strength")
                as app.mymusclemap.domain.schedule.ScheduleMutation.Saved
            ).id
        val revision = database.schedulingDao().insertRevision(
            app.mymusclemap.data.local.WorkoutScheduleRevisionEntity(
                scheduleId = scheduleId,
                effectiveFrom = today.toString(),
                cycleMode = "WEEKLY",
                cycleLengthDays = 7
            )
        )
        val slot = database.schedulingDao().insertSlot(
            app.mymusclemap.data.local.WorkoutScheduleSlotEntity(scheduleId = scheduleId, createdAt = 1)
        )
        database.schedulingDao().insertPlacement(
            app.mymusclemap.data.local.WorkoutSchedulePlacementEntity(
                revisionId = revision,
                slotId = slot,
                dayIndex = today.dayOfWeek.value - 1,
                position = 0,
                templateId = templateId,
                templateName = "Pull"
            )
        )
        val activation = (
            app.mymusclemap.data.repository.ScheduleActivationRepository(
                database,
                clock,
                FixedDateProvider(today),
                app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
            ).activate(scheduleId, today, null) as app.mymusclemap.data.repository.ActivationResult.Activated
            ).id
        val edits = app.mymusclemap.data.repository.ScheduleOccurrenceRepository(
            database,
            clock,
            FixedDateProvider(today),
            app.mymusclemap.domain.entitlement.OpenFeatureEntitlements
        )
        val viewModel = hubViewModel(
            scheduling = app.mymusclemap.data.repository.SchedulingRepository(database.schedulingDao()),
            occurrenceEdits = edits
        )
        viewModel.onPrimaryWorkoutAction()
        val planned = viewModel.uiState.first { it.quickStarts.size == 1 }.quickStarts.single()
        assertFalse(planned.manual)
        assertNull(planned.materializedId)
        assertEquals(activation, planned.activationId)
        viewModel.startQuick(planned)
        val started = viewModel.uiState.first { it.startedSessionId != null }.startedSessionId!!
        val linked = sessions().getAggregate(started)!!.session.scheduledWorkoutId
        val stored = database.scheduledWorkoutDao().findRecurring(activation, slot, today.toString())!!
        assertEquals(stored.id, linked)
        assertEquals(1, database.schedulingDao().observeTouching("2000-01-01", "2099-12-31").first().size)
        viewModel.startQuick(planned)
        assertEquals(stored.id, sessions().observeInProgress().first()!!.session.scheduledWorkoutId)
        assertEquals(StartWorkoutResult.AlreadyActive, sessions().start(templateId, stored.id))
    }

    @Test
    fun freeHubStartsAndResumesAnUnscheduledWorkout() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push – Kondipark", exerciseId)
        val viewModel = hubViewModel(entitlements = SelectiveFeatureEntitlements(emptySet()))
        viewModel.uiState.first { it.templates.size == 1 }
        viewModel.onPrimaryWorkoutAction()
        viewModel.chooseTemplate(viewModel.uiState.value.templates.single())
        val started = viewModel.uiState.first { it.startedSessionId != null }
        assertEquals(templateId, sessions().getAggregate(started.startedSessionId!!)!!.session.templateId)
        assertNull(started.lockedFeature)
        viewModel.consumeStartedSession()
        viewModel.resumeActive()
        assertEquals(started.startedSessionId, viewModel.uiState.first { it.startedSessionId != null }.startedSessionId)
    }

    @Test
    fun freeHubStillOffersATemplateThatIsAlsoScheduledToday() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Pull Day", exerciseId)
        (scheduled().schedule(templateId, today) as ScheduleWorkoutResult.Scheduled)
        val viewModel = hubViewModel(
            entitlements = SelectiveFeatureEntitlements(emptySet()),
            scheduling = app.mymusclemap.data.repository.SchedulingRepository(database.schedulingDao())
        )
        viewModel.onPrimaryWorkoutAction()
        val state = viewModel.uiState.first { it.pickerVisible && it.templates.any { item -> item.template.id == templateId } }
        assertTrue(state.quickStarts.isEmpty())
        viewModel.chooseTemplate(state.templates.single { it.template.id == templateId })
        val started = viewModel.uiState.first { it.startedSessionId != null }.startedSessionId!!
        val session = sessions().getAggregate(started)!!.session
        assertEquals(templateId, session.templateId)
        assertNull(session.scheduledWorkoutId)
        assertNull(viewModel.uiState.value.lockedFeature)
    }

    @Test
    fun freeHubLocksAScheduledStartAndStillResumesOneInProgress() = runTest {
        val viewModel = hubViewModel(entitlements = SelectiveFeatureEntitlements(emptySet()))
        viewModel.uiState.first { !it.loading }
        viewModel.onPrimaryWorkoutAction()
        viewModel.startScheduled(
            ScheduledWorkout(
                id = 4,
                scheduledDate = today,
                templateId = 1,
                templateName = "Push",
                exerciseCount = 1,
                plannedSetCount = 1,
                templateArchived = false,
                sessionId = null,
                sessionStatus = null,
                createdAt = 1
            )
        )
        assertEquals(AppFeature.AdvancedPlanning, viewModel.uiState.value.lockedFeature)
        assertNull(viewModel.uiState.value.startedSessionId)
        viewModel.consumeLockedFeature()
        viewModel.onPrimaryWorkoutAction()
        viewModel.startQuick(
            QuickStartOccurrence(
                key = "resume",
                templateId = 1,
                templateName = "Push",
                scheduleName = "Strength",
                manual = false,
                materializedId = 4,
                activationId = 2,
                slotId = 3,
                nominalDate = today,
                sessionId = 8,
                inProgress = true
            )
        )
        assertEquals(8L, viewModel.uiState.first { it.startedSessionId != null }.startedSessionId)
        assertNull(viewModel.uiState.value.lockedFeature)
    }

    @Test
    fun anUnmatchedTemplateStartsWithoutAChooser() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val other = saveTemplate("Other", exerciseId)
        saveTemplate("Push Day", exerciseId)
        weekly("Morning", other, "Other")
        val viewModel = planningHub()
        viewModel.onPrimaryWorkoutAction()
        val item = viewModel.uiState.first { it.pickerVisible }.templates.single { it.template.id != other }
        viewModel.chooseTemplate(item)
        val started = viewModel.uiState.first { it.startedSessionId != null }
        assertNull(started.scheduledPrompt)
        assertNull(sessions().getAggregate(started.startedSessionId!!)!!.session.scheduledWorkoutId)
    }

    @Test
    fun oneVirtualMatchWaitsForAnExplicitChoiceAndThenLinksThatOccurrence() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Pull", exerciseId)
        val (activation, slot) = weekly("Strength", templateId, "Pull")
        val viewModel = planningHub()
        val item = viewModel.uiState.first { it.quickStarts.size == 1 }.templates.single()
        viewModel.requestStart(item)
        val prompt = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!
        assertEquals(templateId, prompt.templateId)
        assertNull(prompt.matches.single().materializedId)
        assertEquals(0, storedRows())
        assertNull(viewModel.uiState.value.startedSessionId)
        viewModel.confirmScheduledStart(prompt.matches.single())
        val started = viewModel.uiState.first { it.startedSessionId != null }.startedSessionId!!
        val stored = database.scheduledWorkoutDao().findRecurring(activation, slot, today.toString())!!
        assertEquals(stored.id, sessions().getAggregate(started)!!.session.scheduledWorkoutId)
        assertEquals(1, storedRows())
        assertNull(viewModel.uiState.value.scheduledPrompt)
    }

    @Test
    fun oneMaterializedRecurringMatchLinksTheExistingRow() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Pull", exerciseId)
        val (activation, slot) = weekly("Strength", templateId, "Pull")
        val prepared = edits().prepareRecurringStart(
            app.mymusclemap.domain.schedule.RecurringOccurrenceTarget(activation, slot, today)
        ) as app.mymusclemap.domain.schedule.OccurrenceEditResult.Saved
        val viewModel = planningHub()
        viewModel.uiState.first { state ->
            state.quickStarts.any { it.materializedId == prepared.id }
        }
        val item = templates.observeActive().first().single()
        viewModel.requestStart(item)
        val prompt = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!
        viewModel.confirmScheduledStart(prompt.matches.single())
        val started = viewModel.uiState.first { it.startedSessionId != null }.startedSessionId!!
        assertEquals(prepared.id, sessions().getAggregate(started)!!.session.scheduledWorkoutId)
        assertEquals(1, storedRows())
    }

    @Test
    fun oneManualMatchLinksThatScheduledWorkout() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push Day", exerciseId)
        val scheduledId = (scheduled().schedule(templateId, today) as ScheduleWorkoutResult.Scheduled).id
        val viewModel = planningHub()
        viewModel.uiState.first { it.quickStarts.size == 1 }
        val item = templates.observeActive().first().single()
        viewModel.onPrimaryWorkoutAction()
        viewModel.chooseTemplate(item)
        val prompt = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!
        assertTrue(prompt.matches.single().manual)
        viewModel.confirmScheduledStart(prompt.matches.single())
        val started = viewModel.uiState.first { it.startedSessionId != null }.startedSessionId!!
        assertEquals(scheduledId, sessions().getAggregate(started)!!.session.scheduledWorkoutId)
    }

    @Test
    fun twoMatchesStayIndependentAndAnExtraStartFulfillsNeither() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push Day", exerciseId)
        weekly("Morning", templateId, "Push Day")
        weekly("Evening", templateId, "Push Day")
        val viewModel = planningHub()
        val item = viewModel.uiState.first { it.quickStarts.size == 2 }.templates.single()
        viewModel.requestStart(item)
        val prompt = viewModel.uiState.first { it.scheduledPrompt!!.matches.size == 2 }.scheduledPrompt!!
        assertEquals(2, prompt.matches.map { it.key }.distinct().size)
        viewModel.confirmExtraWorkout()
        val extra = viewModel.uiState.first { it.startedSessionId != null }.startedSessionId!!
        assertNull(sessions().getAggregate(extra)!!.session.scheduledWorkoutId)
        assertEquals(0, storedRows())
        assertEquals(2, viewModel.uiState.first { it.scheduledPrompt == null }.quickStarts.size)
        assertTrue(sessions().abandon(extra) is app.mymusclemap.domain.workout.AbandonWorkoutResult.Abandoned)
        viewModel.consumeStartedSession()
        viewModel.uiState.first { it.activeSession == null }
        viewModel.requestStart(item)
        val again = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!
        val chosen = again.matches.first()
        val other = again.matches.last()
        viewModel.confirmScheduledStart(chosen)
        viewModel.confirmScheduledStart(chosen)
        val started = viewModel.uiState.first { it.startedSessionId != null }.startedSessionId!!
        assertEquals(1, sessions().observeInProgress().first()?.let { 1 } ?: 0)
        val linked = sessions().getAggregate(started)!!.session.scheduledWorkoutId
        assertNotNull(linked)
        assertEquals(FinishWorkoutResult.Finished, sessions().finish(started, skipRemaining = true))
        val remaining = viewModel.uiState.first { state ->
            scheduledStartChoices(state.quickStarts, templateId).size == 1
        }
        assertEquals(other.key, scheduledStartChoices(remaining.quickStarts, templateId).single().key)
        assertTrue(scheduledStartChoices(remaining.quickStarts, templateId).none { it.key == chosen.key })
    }

    @Test
    fun dismissingTheChooserWritesNothing() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Pull", exerciseId)
        weekly("Strength", templateId, "Pull")
        val viewModel = planningHub()
        val item = viewModel.uiState.first { it.quickStarts.size == 1 }.templates.single()
        viewModel.requestStart(item)
        viewModel.uiState.first { it.scheduledPrompt != null }
        viewModel.dismissScheduledStart()
        val state = viewModel.uiState.first { it.scheduledPrompt == null }
        assertNull(state.startedSessionId)
        assertEquals(0, storedRows())
        assertNull(sessions().observeInProgress().first())
    }

    @Test
    fun anActiveSessionIsNotReplacedByTheChooser() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val scheduledTemplate = saveTemplate("Push Day", exerciseId)
        val other = saveTemplate("Other", exerciseId)
        weekly("Morning", scheduledTemplate, "Push Day")
        val viewModel = planningHub()
        val plans = templates.observeActive().first()
        viewModel.uiState.first { it.quickStarts.size == 1 }
        viewModel.requestStart(plans.single { it.template.id == other })
        val started = viewModel.uiState.first { it.startedSessionId != null }.startedSessionId!!
        viewModel.uiState.first { it.activeSession?.session?.id == started }
        viewModel.consumeStartedSession()
        viewModel.requestStart(plans.single { it.template.id == scheduledTemplate })
        val blocked = viewModel.uiState.first { it.message == WorkoutHubMessage.AlreadyActive }
        assertNull(blocked.scheduledPrompt)
        assertEquals(started, sessions().observeInProgress().first()!!.session.id)
    }

    @Test
    fun aStaleScheduledChoiceFailsWithoutStartingAnExtraWorkout() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push Day", exerciseId)
        val scheduledId = (scheduled().schedule(templateId, today) as ScheduleWorkoutResult.Scheduled).id
        val failing = object : app.mymusclemap.data.repository.ScheduleOccurrenceEdits by
            app.mymusclemap.data.repository.IdleScheduleOccurrenceEdits {
            override suspend fun prepareManualStart(id: Long) =
                app.mymusclemap.domain.schedule.OccurrenceEditResult.NotFound
        }
        val viewModel = planningHub(occurrenceEdits = failing)
        viewModel.uiState.first { state ->
            state.quickStarts.any { it.materializedId == scheduledId }
        }
        val item = templates.observeActive().first().single()
        viewModel.requestStart(item)
        val match = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!.matches.single()
        viewModel.confirmScheduledStart(match)
        val failed = viewModel.uiState.first { it.message == WorkoutHubMessage.Stale }
        assertNull(failed.startedSessionId)
        assertNull(failed.scheduledPrompt)
        assertEquals(false, failed.pickerVisible)
        assertNull(sessions().observeInProgress().first())
        assertEquals(scheduledId, viewModel.uiState.value.quickStarts.single().materializedId)
    }

    @Test
    fun missingEntitlementExplainsTheFailureAndDoesNotStartAnExtraWorkout() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push Day", exerciseId)
        val scheduledId = (scheduled().schedule(templateId, today) as ScheduleWorkoutResult.Scheduled).id
        val failing = object : app.mymusclemap.data.repository.ScheduleOccurrenceEdits by
            app.mymusclemap.data.repository.IdleScheduleOccurrenceEdits {
            override suspend fun prepareManualStart(id: Long) =
                app.mymusclemap.domain.schedule.OccurrenceEditResult.ReadOnly
        }
        val viewModel = planningHub(occurrenceEdits = failing)
        viewModel.uiState.first { state ->
            state.quickStarts.any { it.materializedId == scheduledId }
        }
        viewModel.requestStart(templates.observeActive().first().single())
        val match = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!.matches.single()
        viewModel.confirmScheduledStart(match)
        val failed = viewModel.uiState.first { it.message == WorkoutHubMessage.Entitlement }
        assertNull(failed.startedSessionId)
        assertEquals(false, failed.pickerVisible)
        assertNull(sessions().observeInProgress().first())
    }

    @Test
    fun aClosedActivationExplainsTheFailure() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push Day", exerciseId)
        weekly("Strength", templateId, "Push Day")
        val failing = object : app.mymusclemap.data.repository.ScheduleOccurrenceEdits by
            app.mymusclemap.data.repository.IdleScheduleOccurrenceEdits {
            override suspend fun prepareRecurringStart(
                target: app.mymusclemap.domain.schedule.RecurringOccurrenceTarget
            ) = app.mymusclemap.domain.schedule.OccurrenceEditResult.ClosedActivation
        }
        val viewModel = planningHub(occurrenceEdits = failing)
        val item = viewModel.uiState.first { it.quickStarts.size == 1 }.templates.single()
        viewModel.requestStart(item)
        val match = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!.matches.single()
        viewModel.confirmScheduledStart(match)
        val failed = viewModel.uiState.first { it.message == WorkoutHubMessage.Closed }
        assertNull(failed.startedSessionId)
        assertEquals(false, failed.pickerVisible)
        assertNull(sessions().observeInProgress().first())
    }

    @Test
    fun directScheduledStartDoesNotOpenTheChooser() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push Day", exerciseId)
        val scheduledId = (scheduled().schedule(templateId, today) as ScheduleWorkoutResult.Scheduled).id
        val viewModel = planningHub()
        viewModel.onPrimaryWorkoutAction()
        val planned = viewModel.uiState.first { it.quickStarts.size == 1 }.quickStarts.single()
        assertNull(viewModel.uiState.value.scheduledPrompt)
        viewModel.startQuick(planned)
        val started = viewModel.uiState.first { it.startedSessionId != null }
        assertNull(started.scheduledPrompt)
        assertEquals(scheduledId, sessions().getAggregate(started.startedSessionId!!)!!.session.scheduledWorkoutId)
    }

    @Test
    fun libraryAndCentralStartShareTheSameMatch() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Push Day", exerciseId)
        weekly("Morning", templateId, "Push Day")
        val viewModel = planningHub()
        val item = viewModel.uiState.first { it.quickStarts.size == 1 }.templates.single()
        viewModel.requestStart(item)
        val fromLibrary = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!.matches.single().key
        viewModel.dismissScheduledStart()
        viewModel.onPrimaryWorkoutAction()
        viewModel.chooseTemplate(item)
        val fromWorkout = viewModel.uiState.first { it.scheduledPrompt != null }.scheduledPrompt!!.matches.single().key
        assertEquals(fromLibrary, fromWorkout)
        assertNull(viewModel.uiState.value.startedSessionId)
    }

    @Test
    fun expiredProDoesNotOfferTheScheduledChoice() = runTest {
        val exerciseId = saveExercise("Húzódzkodás")
        val templateId = saveTemplate("Pull Day", exerciseId)
        (scheduled().schedule(templateId, today) as ScheduleWorkoutResult.Scheduled)
        val viewModel = planningHub(entitlements = SelectiveFeatureEntitlements(emptySet()))
        viewModel.onPrimaryWorkoutAction()
        val state = viewModel.uiState.first { it.pickerVisible && it.templates.any { item -> item.template.id == templateId } }
        assertTrue(state.quickStarts.isEmpty())
        viewModel.chooseTemplate(state.templates.single())
        val started = viewModel.uiState.first { it.startedSessionId != null }
        assertNull(started.scheduledPrompt)
        assertNull(started.lockedFeature)
        assertNull(sessions().getAggregate(started.startedSessionId!!)!!.session.scheduledWorkoutId)
    }

    private fun planningHub(
        entitlements: FeatureEntitlements = OpenFeatureEntitlements,
        occurrenceEdits: app.mymusclemap.data.repository.ScheduleOccurrenceEdits = edits()
    ): WorkoutHubViewModel {
        return hubViewModel(
            entitlements = entitlements,
            scheduling = app.mymusclemap.data.repository.SchedulingRepository(database.schedulingDao()),
            occurrenceEdits = occurrenceEdits
        )
    }

    private fun edits(): app.mymusclemap.data.repository.ScheduleOccurrenceRepository {
        val clock = Clock.fixed(today.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        return app.mymusclemap.data.repository.ScheduleOccurrenceRepository(
            database,
            clock,
            FixedDateProvider(today),
            OpenFeatureEntitlements
        )
    }

    private suspend fun weekly(name: String, templateId: Long, templateName: String): Pair<Long, Long> {
        val clock = Clock.fixed(today.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        val scheduleId = (
            app.mymusclemap.data.repository.ScheduleCatalogRepository(database, clock).create(name)
                as app.mymusclemap.domain.schedule.ScheduleMutation.Saved
            ).id
        val revision = database.schedulingDao().insertRevision(
            app.mymusclemap.data.local.WorkoutScheduleRevisionEntity(
                scheduleId = scheduleId,
                effectiveFrom = today.toString(),
                cycleMode = "WEEKLY",
                cycleLengthDays = 7
            )
        )
        val slot = database.schedulingDao().insertSlot(
            app.mymusclemap.data.local.WorkoutScheduleSlotEntity(scheduleId = scheduleId, createdAt = 1)
        )
        database.schedulingDao().insertPlacement(
            app.mymusclemap.data.local.WorkoutSchedulePlacementEntity(
                revisionId = revision,
                slotId = slot,
                dayIndex = today.dayOfWeek.value - 1,
                position = 0,
                templateId = templateId,
                templateName = templateName
            )
        )
        val activation = (
            app.mymusclemap.data.repository.ScheduleActivationRepository(
                database,
                clock,
                FixedDateProvider(today),
                OpenFeatureEntitlements
            ).activate(scheduleId, today, null) as app.mymusclemap.data.repository.ActivationResult.Activated
            ).id
        return activation to slot
    }

    private suspend fun storedRows(): Int {
        return database.schedulingDao().observeTouching("2000-01-01", "2099-12-31").first().size
    }

    private fun hubViewModel(
        sessionRepository: WorkoutSessionRepository = sessions(),
        dateProvider: app.mymusclemap.domain.DateProvider = FixedDateProvider(today),
        entitlements: FeatureEntitlements = OpenFeatureEntitlements,
        accessDecisions: Flow<FreeAccessDecision> = flowOf(FreeAccessLogic.unknown()),
        scheduling: app.mymusclemap.data.repository.SchedulingRepository? = null,
        occurrenceEdits: app.mymusclemap.data.repository.ScheduleOccurrenceEdits =
            app.mymusclemap.data.repository.IdleScheduleOccurrenceEdits
    ): WorkoutHubViewModel {
        val viewModel = WorkoutHubViewModel(
            repository,
            templates,
            sessionRepository,
            ScheduledWorkoutRepository(
                database.scheduledWorkoutDao(),
                database.workoutTemplateDao(),
                database.workoutSessionDao(),
                Clock.fixed(today.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
            ),
            dateProvider,
            entitlements = entitlements,
            accessDecisions = accessDecisions,
            scheduling = scheduling,
            occurrenceEdits = occurrenceEdits
        )
        viewModelStore.put("hub-${viewModels.size}", viewModel)
        viewModels += viewModel
        return viewModel
    }

    private fun scheduled(): ScheduledWorkoutRepository {
        return ScheduledWorkoutRepository(
            database.scheduledWorkoutDao(),
            database.workoutTemplateDao(),
            database.workoutSessionDao(),
            Clock.fixed(today.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        )
    }

    private fun sessions(
        dateProvider: app.mymusclemap.domain.DateProvider = FixedDateProvider(today)
    ): WorkoutSessionRepository {
        val clock = Clock.fixed(today.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
        return WorkoutSessionRepository(
            sessionDao = database.workoutSessionDao(),
            templateDao = database.workoutTemplateDao(),
            exerciseDao = database.exerciseDao(),
            weightRepository = weights,
            clock = clock,
            dateProvider = dateProvider
        )
    }

    private suspend fun saveExercise(name: String): Long {
        return (repository.save(
            ExerciseDraft(
                name = name,
                category = ExerciseCategory.STRENGTH,
                movementPattern = MovementPattern.VERTICAL_PULL,
                measurementType = MeasurementType.REPETITIONS,
                resistanceBasis = ResistanceBasis.BODYWEIGHT,
                weightInterpretation = WeightInterpretation.NOT_APPLICABLE,
                primaryMuscle = MuscleGroup.LATS
            )
        ) as ExerciseSaveResult.Created).id
    }

    private suspend fun saveTemplate(name: String, exerciseId: Long): Long {
        val draft = TemplateDraft(
            name = name,
            exercises = listOf(
                TemplateExerciseDraft(
                    localId = -1L,
                    exerciseId = exerciseId,
                    sets = List(2) { index ->
                        PlannedSetDraft(
                            localId = -(index + 1L),
                            minRepsText = "8",
                            loadKind = PlannedLoadKind.BODYWEIGHT_ONLY
                        )
                    }
                )
            )
        )
        return (templates.save(draft) as TemplateSaveResult.Created).id
    }

    private fun draft(name: String): ExerciseDraft {
        return ExerciseDraft(
            name = name,
            category = ExerciseCategory.STRENGTH,
            movementPattern = MovementPattern.CORE,
            measurementType = MeasurementType.DURATION,
            resistanceBasis = ResistanceBasis.BODYWEIGHT,
            weightInterpretation = WeightInterpretation.NOT_APPLICABLE,
            primaryMuscle = MuscleGroup.ABS
        )
    }
}
