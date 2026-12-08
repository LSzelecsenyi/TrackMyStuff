package app.mymusclemap.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mymusclemap.R
import app.mymusclemap.domain.locale.AppLocale
import app.mymusclemap.domain.entitlement.FounderProgramRules
import app.mymusclemap.domain.musclemap.MuscleMapBodyModel
import app.mymusclemap.domain.units.UnitSystem
import app.mymusclemap.domain.workout.WeeklyGoalLogic
import app.mymusclemap.ui.founder.FounderInvitationScreen
import app.mymusclemap.ui.founder.FounderJoinNotice
import app.mymusclemap.ui.components.ExclusiveChoice
import app.mymusclemap.ui.components.ReadableContent
import app.mymusclemap.ui.components.StrictBrandArtwork
import app.mymusclemap.ui.components.StrictBrandLockup
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.AppShapeTokens
import app.mymusclemap.ui.theme.AppTypeTokens
import app.mymusclemap.ui.theme.StrictBrand

internal const val ONBOARDING_SCREEN = "onboarding-screen"
internal const val ONBOARDING_TITLE = "onboarding-title"
internal const val ONBOARDING_BODY = "onboarding-body"
internal const val ONBOARDING_PRIMARY = "onboarding-primary"
internal const val ONBOARDING_SKIP = "onboarding-skip"
internal const val ONBOARDING_GOAL_CHIP = "onboarding-goal-chip"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    step: OnboardingStep,
    onContinue: () -> Unit,
    onCreatePlan: () -> Unit,
    onSkip: () -> Unit,
    onSetWeeklyGoal: (Int) -> Unit = {},
    onSkipWeeklyGoal: () -> Unit = {},
    founderRules: FounderProgramRules = FounderProgramRules.Production,
    onJoinFounder: () -> Unit = {},
    onDeclineFounder: () -> Unit = {},
    founderJoining: Boolean = false,
    founderJoinNotice: FounderJoinNotice = FounderJoinNotice.None,
    founderEnrollmentOpen: Boolean = true,
    selectedUnitSystem: UnitSystem = UnitSystem.METRIC,
    onUnitSystemSelected: (UnitSystem) -> Unit = {},
    selectedBodyModel: MuscleMapBodyModel = MuscleMapBodyModel.MALE,
    onBodyModelSelected: (MuscleMapBodyModel) -> Unit = {}
) {
    if (step == OnboardingStep.FounderInvitation) {
        FounderInvitationScreen(
            rules = founderRules,
            onJoin = onJoinFounder,
            onNotNow = onDeclineFounder,
            joining = founderJoining,
            joinNotice = founderJoinNotice,
            enrollmentOpen = founderEnrollmentOpen
        )
        return
    }
    var selectedGoal by rememberSaveable { mutableIntStateOf(0) }
    val title = when (step) {
        OnboardingStep.Welcome -> null
        OnboardingStep.MeasurementUnits -> stringResource(R.string.onboarding_units_title)
        OnboardingStep.BodyModel -> stringResource(R.string.onboarding_body_model_title)
        OnboardingStep.WeeklyGoal -> stringResource(R.string.weekly_goal_onboarding_title)
        OnboardingStep.CreatePlan -> stringResource(R.string.onboarding_setup_title)
    }
    val body = when (step) {
        OnboardingStep.Welcome -> stringResource(R.string.onboarding_welcome_body)
        OnboardingStep.MeasurementUnits -> stringResource(R.string.onboarding_units_body)
        OnboardingStep.BodyModel -> stringResource(R.string.onboarding_body_model_body)
        OnboardingStep.WeeklyGoal -> stringResource(R.string.weekly_goal_onboarding_body)
        OnboardingStep.CreatePlan -> stringResource(R.string.onboarding_setup_body)
    }
    val primary = when (step) {
        OnboardingStep.Welcome -> stringResource(R.string.onboarding_continue)
        OnboardingStep.MeasurementUnits -> stringResource(R.string.onboarding_continue)
        OnboardingStep.BodyModel -> stringResource(R.string.onboarding_continue)
        OnboardingStep.WeeklyGoal -> stringResource(R.string.weekly_goal_set)
        OnboardingStep.CreatePlan -> stringResource(R.string.onboarding_create_plan)
    }
    val bodyScroll = rememberScrollState()
    LaunchedEffect(step) {
        bodyScroll.scrollTo(0)
    }
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag(ONBOARDING_SCREEN),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .fillMaxSize()
                .padding(vertical = AppDimens.sectionGap)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(bodyScroll)
                    .heightIn(min = maxHeight),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ReadableContent {
                if (step == OnboardingStep.Welcome) {
                    BoxWithConstraints(
                        Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        StrictBrandLockup(
                            artwork = StrictBrandArtwork.Lockup,
                            centered = true,
                            markWidth = (maxWidth * 0.86f).coerceIn(200.dp, 360.dp),
                            taglineIsHeading = true,
                            modifier = Modifier.testTag(ONBOARDING_TITLE)
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.onboarding_kicker).uppercase(AppLocale.UI),
                        style = AppTypeTokens.sectionKicker,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(AppDimens.itemGap))
                    Text(
                        text = title.orEmpty(),
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .testTag(ONBOARDING_TITLE)
                            .semantics { heading() }
                    )
                }
                Spacer(Modifier.height(AppDimens.itemGap))
                Text(
                    text = body,
                    style = AppTypeTokens.statSecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ONBOARDING_BODY)
                )
                if (step == OnboardingStep.MeasurementUnits) {
                    Spacer(Modifier.height(AppDimens.sectionGap))
                    ExclusiveChoice(
                        label = stringResource(R.string.units_metric),
                        supporting = stringResource(R.string.units_metric_detail),
                        selected = selectedUnitSystem == UnitSystem.METRIC,
                        testTag = "onboarding-units-metric",
                        onClick = { onUnitSystemSelected(UnitSystem.METRIC) }
                    )
                    Spacer(Modifier.height(AppDimens.itemGap))
                    ExclusiveChoice(
                        label = stringResource(R.string.units_imperial),
                        supporting = stringResource(R.string.units_imperial_detail),
                        selected = selectedUnitSystem == UnitSystem.IMPERIAL,
                        testTag = "onboarding-units-imperial",
                        onClick = { onUnitSystemSelected(UnitSystem.IMPERIAL) }
                    )
                }
                if (step == OnboardingStep.BodyModel) {
                    Spacer(Modifier.height(AppDimens.sectionGap))
                    ExclusiveChoice(
                        label = stringResource(R.string.body_model_male),
                        selected = selectedBodyModel == MuscleMapBodyModel.MALE,
                        testTag = "onboarding-body-model-male",
                        onClick = { onBodyModelSelected(MuscleMapBodyModel.MALE) }
                    )
                    Spacer(Modifier.height(AppDimens.itemGap))
                    ExclusiveChoice(
                        label = stringResource(R.string.body_model_female),
                        selected = selectedBodyModel == MuscleMapBodyModel.FEMALE,
                        testTag = "onboarding-body-model-female",
                        onClick = { onBodyModelSelected(MuscleMapBodyModel.FEMALE) }
                    )
                }
                if (step == OnboardingStep.WeeklyGoal) {
                    Spacer(Modifier.height(AppDimens.sectionGap))
                    Icon(
                        imageVector = Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.height(AppDimens.itemGap))
                    Text(
                        text = stringResource(R.string.weekly_goal_onboarding_hint),
                        style = AppTypeTokens.statCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(AppDimens.itemGap))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        (WeeklyGoalLogic.MIN_GOAL..WeeklyGoalLogic.MAX_GOAL).forEach { count ->
                            FilterChip(
                                selected = selectedGoal == count,
                                onClick = { selectedGoal = count },
                                label = { Text(count.toString()) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StrictBrand.actionContainer(),
                                    selectedLabelColor = StrictBrand.onAction()
                                ),
                                modifier = Modifier.testTag("$ONBOARDING_GOAL_CHIP-$count")
                            )
                        }
                    }
                }
            }
            }
            }
            ReadableContent {
            Button(
                onClick = {
                    when (step) {
                        OnboardingStep.Welcome -> onContinue()
                        OnboardingStep.MeasurementUnits -> onContinue()
                        OnboardingStep.BodyModel -> onContinue()
                        OnboardingStep.WeeklyGoal -> onSetWeeklyGoal(selectedGoal)
                        OnboardingStep.CreatePlan -> onCreatePlan()
                    }
                },
                enabled = step != OnboardingStep.WeeklyGoal || selectedGoal in WeeklyGoalLogic.MIN_GOAL..WeeklyGoalLogic.MAX_GOAL,
                shape = AppShapeTokens.button,
                colors = StrictBrand.actionButtonColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AppDimens.minTouch)
                    .testTag(ONBOARDING_PRIMARY)
            ) {
                Text(primary)
            }
            if (
                step != OnboardingStep.Welcome &&
                step != OnboardingStep.MeasurementUnits &&
                step != OnboardingStep.BodyModel
            ) {
                TextButton(
                    onClick = {
                        if (step == OnboardingStep.WeeklyGoal) onSkipWeeklyGoal() else onSkip()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AppDimens.minTouch)
                        .testTag(ONBOARDING_SKIP)
                ) {
                    Text(
                        stringResource(
                            if (step == OnboardingStep.WeeklyGoal) {
                                R.string.weekly_goal_not_now
                            } else {
                                R.string.onboarding_skip
                            }
                        )
                    )
                }
            }
            }
        }
    }
}
