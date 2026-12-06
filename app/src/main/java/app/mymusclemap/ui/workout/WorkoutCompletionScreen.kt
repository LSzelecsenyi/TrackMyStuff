package app.mymusclemap.ui.workout

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mymusclemap.R
import app.mymusclemap.domain.achievements.AchievementId
import app.mymusclemap.domain.achievements.CelebrationAcknowledgement
import app.mymusclemap.domain.achievements.HighlightMeasure
import app.mymusclemap.domain.achievements.PendingCelebration
import app.mymusclemap.domain.achievements.PerformanceHighlight
import app.mymusclemap.domain.achievements.PerformanceRecordKind
import app.mymusclemap.domain.exercise.WeightInterpretation
import app.mymusclemap.domain.journal.WorkoutSetCopy
import app.mymusclemap.domain.locale.AppLocale
import app.mymusclemap.domain.theme.ThemeSeeds
import app.mymusclemap.domain.workout.PlanProgressionProposal
import app.mymusclemap.domain.workout.PlanSetProgression
import app.mymusclemap.domain.workout.PlannedLoadKind
import app.mymusclemap.domain.workout.QuantityParser
import app.mymusclemap.domain.workout.SessionSet
import app.mymusclemap.domain.workout.SessionSetStatus
import app.mymusclemap.domain.workout.WorkoutSummary
import app.mymusclemap.domain.workout.WorkoutSummaryExercise
import app.mymusclemap.ui.achievements.BadgeArtworkResolver
import app.mymusclemap.ui.achievements.artworkAchievementId
import app.mymusclemap.ui.achievements.celebrationDetail
import app.mymusclemap.ui.achievements.celebrationName
import app.mymusclemap.ui.exercises.starterExerciseLabel
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.AppShapeTokens
import app.mymusclemap.ui.theme.AppTypeTokens
import app.mymusclemap.ui.theme.StrictBrand
import app.mymusclemap.ui.theme.WeightTrackerThemeForPreview
import app.mymusclemap.ui.theme.WorkoutColors

internal const val WORKOUT_COMPLETE_SCREEN = "workout-complete-screen"
internal const val WORKOUT_COMPLETE_TITLE = "workout-complete-title"
internal const val WORKOUT_COMPLETE_SUMMARY = "workout-complete-summary"
internal const val WORKOUT_COMPLETE_BACK = "workout-complete-back"
internal const val WORKOUT_COMPLETE_HEATMAP = "workout-complete-heatmap"
internal const val WORKOUT_COMPLETE_CELEBRATIONS = "workout-complete-celebrations"
internal const val WORKOUT_COMPLETE_LOADING = "workout-complete-loading"
internal const val WORKOUT_COMPLETE_HIGHLIGHTS = "workout-complete-highlights"
internal const val WORKOUT_COMPLETE_PROGRESS = "workout-complete-progress"
internal const val WORKOUT_COMPLETE_PLAN_CHECKBOX = "workout-complete-plan-checkbox"
internal const val WORKOUT_COMPLETE_PLAN_TOGGLE = "workout-complete-plan-toggle"
internal const val WORKOUT_COMPLETE_PLAN_SELECTED = "workout-complete-plan-selected"

private val SingleBadgeSize = 120.dp
private val MultipleBadgeSize = 64.dp

@Composable
fun WorkoutCompletionScreen(
    state: WorkoutSummaryUiState,
    onLeave: (applyPlanUpdates: Boolean) -> Unit,
    playAnimation: Boolean = true,
    celebrations: List<PendingCelebration> = emptyList(),
    notice: PlanProgressionNotice? = null,
    applying: Boolean = false,
    approvalEpoch: Int = 0,
    planStartsExpanded: Boolean = false
) {
    var acceptLeave by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var leaveInFlight by remember { mutableStateOf(false) }
    var sawApplying by remember { mutableStateOf(false) }
    var approved by rememberSaveable(approvalEpoch) { mutableStateOf(false) }
    var planExpanded by rememberSaveable(approvalEpoch) { mutableStateOf(planStartsExpanded) }
    val leave: (Boolean) -> Unit = { apply ->
        if (acceptLeave && !leaving && !applying && !leaveInFlight) {
            leaveInFlight = true
            if (!apply) {
                leaving = true
            }
            onLeave(apply)
        }
    }
    LaunchedEffect(applying) {
        if (applying) {
            sawApplying = true
        } else if (sawApplying && !leaving) {
            sawApplying = false
            leaveInFlight = false
        }
    }
    LaunchedEffect(Unit) {
        // A finish-dialog dismissal can arrive as Back on the first frames of this screen.
        withFrameNanos { }
        withFrameNanos { }
        acceptLeave = true
    }
    BackHandler {
        leave(false)
    }
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag(WORKOUT_COMPLETE_SCREEN),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .fillMaxSize()
                .padding(horizontal = AppDimens.screenPadding)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = AppDimens.itemGap, bottom = AppDimens.sectionGap),
                verticalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
            ) {
                CompletionHeader(
                    workoutName = (state as? WorkoutSummaryUiState.Ready)?.summary?.workoutName,
                    playAnimation = playAnimation
                )
                if (celebrations.isNotEmpty()) {
                    AchievementSection(
                        celebrations = celebrations,
                        playAnimation = playAnimation
                    )
                }
                when (state) {
                    WorkoutSummaryUiState.Loading -> {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .testTag(WORKOUT_COMPLETE_LOADING),
                            color = successEmphasis()
                        )
                    }
                    WorkoutSummaryUiState.Unavailable -> {
                        Text(
                            text = stringResource(R.string.workout_summary_unavailable),
                            style = AppTypeTokens.statSecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(WORKOUT_COMPLETE_SUMMARY)
                        )
                    }
                    is WorkoutSummaryUiState.Ready -> {
                        SummaryGrid(state.summary)
                        if (state.summary.highlights.isNotEmpty()) {
                            HighlightsCard(state.summary.highlights)
                        }
                        if (state.progression.updates.isNotEmpty()) {
                            PlanUpdateCard(
                                updates = state.progression.updates,
                                approved = approved,
                                onApprovedChange = { approved = it },
                                expanded = planExpanded,
                                onExpandedChange = { planExpanded = it }
                            )
                        }
                        notice?.let { current ->
                            Text(
                                text = progressionNotice(current),
                                style = AppTypeTokens.statSecondary,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("workout-complete-plan-notice")
                            )
                        }
                    }
                }
            }
            Button(
                onClick = { leave(approved) },
                enabled = !leaving && !applying && !leaveInFlight,
                shape = AppShapeTokens.button,
                colors = StrictBrand.actionButtonColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = AppDimens.itemGap)
                    .defaultMinSize(minHeight = AppDimens.minTouch)
                    .testTag(WORKOUT_COMPLETE_BACK)
            ) {
                Text(stringResource(R.string.workout_complete_back))
            }
        }
    }
}

@Composable
private fun CompletionHeader(workoutName: String?, playAnimation: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WorkoutCompletionMark(
            contentDescription = stringResource(R.string.workout_complete_mark_a11y),
            playAnimation = playAnimation
        )
        Spacer(Modifier.height(AppDimens.headerStackGap))
        Text(
            text = stringResource(R.string.workout_complete_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(WORKOUT_COMPLETE_TITLE)
                .semantics { heading() }
        )
        if (!workoutName.isNullOrBlank()) {
            Spacer(Modifier.height(AppDimens.statSecondaryGap))
            Text(
                text = workoutName,
                style = AppTypeTokens.statSecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("workout-complete-name")
            )
        }
    }
}

@Composable
private fun AchievementSection(
    celebrations: List<PendingCelebration>,
    playAnimation: Boolean
) {
    val single = celebrations.size == 1
    AchievementEntrance(playAnimation = playAnimation) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(WORKOUT_COMPLETE_CELEBRATIONS),
            shape = AppShapeTokens.surface,
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppDimens.itemGap),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(
                        if (single) {
                            R.string.workout_complete_achievement_one
                        } else {
                            R.string.workout_complete_achievement_many
                        }
                    ).uppercase(AppLocale.UI),
                    style = AppTypeTokens.sectionKicker,
                    color = successEmphasis(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { heading() }
                )
                if (single) {
                    SingleAchievement(celebrations.first())
                } else {
                    celebrations.forEachIndexed { index, celebration ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = AppDimens.headerStackGap),
                                color = dividerColor()
                            )
                        } else {
                            Spacer(Modifier.height(AppDimens.headerStackGap))
                        }
                        MultipleAchievementRow(celebration)
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleAchievement(celebration: PendingCelebration) {
    val artworkId = celebration.artworkAchievementId()
    if (artworkId != null) {
        Spacer(Modifier.height(AppDimens.itemGap))
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(SingleBadgeSize + 28.dp)
                    .background(successEmphasis().copy(alpha = 0.16f), CircleShape)
            )
            Image(
                painter = painterResource(BadgeArtworkResolver.drawableFor(artworkId.name)),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(SingleBadgeSize)
                    .testTag("workout-complete-badge-${artworkId.name}")
            )
        }
    }
    Spacer(Modifier.height(AppDimens.itemGap))
    Text(
        text = celebrationName(celebration),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(AppDimens.statSecondaryGap))
    Text(
        text = celebrationDetail(celebration),
        style = AppTypeTokens.statSecondary,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun MultipleAchievementRow(celebration: PendingCelebration) {
    val artworkId = celebration.artworkAchievementId()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (artworkId != null) {
            Image(
                painter = painterResource(BadgeArtworkResolver.drawableFor(artworkId.name)),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(MultipleBadgeSize)
                    .testTag("workout-complete-badge-${artworkId.name}")
            )
            Spacer(Modifier.width(AppDimens.itemGap))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = celebrationName(celebration),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = celebrationDetail(celebration),
                style = AppTypeTokens.statSecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AchievementEntrance(
    playAnimation: Boolean,
    content: @Composable () -> Unit
) {
    val reduced = !playAnimation || systemReducedMotion(LocalContext.current)
    var played by rememberSaveable { mutableStateOf(reduced) }
    val progress = remember { Animatable(if (reduced || played) 1f else 0f) }
    LaunchedEffect(playAnimation, reduced) {
        if (reduced || played) {
            progress.snapTo(1f)
            played = true
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(
            1f,
            tween(durationMillis = 420, easing = FastOutSlowInEasing)
        )
        played = true
    }
    Box(
        modifier = Modifier.graphicsLayer {
            val fraction = progress.value
            alpha = fraction
            val scale = 0.94f + 0.06f * fraction
            scaleX = scale
            scaleY = scale
        }
    ) {
        content()
    }
}

@Composable
private fun SummaryGrid(summary: WorkoutSummary) {
    val volume = summary.volumeKg?.let { kilograms ->
        stringResource(R.string.set_copy_weight, QuantityParser.formatDisplay(kilograms))
    }
    val stats = buildList {
        add(
            SummaryStat(
                label = stringResource(R.string.workout_summary_duration),
                value = summary.durationLabel,
                tag = "workout-complete-duration"
            )
        )
        if (volume != null) {
            add(
                SummaryStat(
                    label = stringResource(R.string.workout_summary_volume),
                    value = volume,
                    tag = "workout-complete-volume"
                )
            )
        }
        add(
            SummaryStat(
                label = stringResource(R.string.workout_summary_exercises),
                value = summary.exerciseCount.toString(),
                tag = "workout-complete-exercise-count"
            )
        )
        add(
            SummaryStat(
                label = stringResource(R.string.workout_summary_sets),
                value = summary.completedSetCount.toString(),
                tag = "workout-complete-set-count"
            )
        )
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(WORKOUT_COMPLETE_SUMMARY),
        shape = AppShapeTokens.surface,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            stats.chunked(2).forEachIndexed { rowIndex, row ->
                if (rowIndex > 0) {
                    HorizontalDivider(color = dividerColor())
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEachIndexed { index, stat ->
                        if (index > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(AppDimens.strokeThin)
                                    .background(dividerColor())
                            )
                        }
                        SummaryStatCell(stat, Modifier.weight(1f))
                    }
                    if (row.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class SummaryStat(
    val label: String,
    val value: String,
    val tag: String
)

@Composable
private fun SummaryStatCell(stat: SummaryStat, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .testTag(stat.tag)
            .padding(horizontal = AppDimens.headerStackGap, vertical = AppDimens.itemGap),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BasicText(
            text = stat.value,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 64.dp),
            style = AppTypeTokens.statBand.copy(
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 11.sp,
                maxFontSize = 22.sp,
                stepSize = 1.sp
            )
        )
        Spacer(Modifier.height(AppDimens.statSecondaryGap))
        Text(
            text = stat.label,
            style = AppTypeTokens.statCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun HighlightsCard(highlights: List<PerformanceHighlight>) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(WORKOUT_COMPLETE_HIGHLIGHTS),
        shape = AppShapeTokens.surface,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppDimens.itemGap)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.EmojiEvents,
                    contentDescription = null,
                    tint = successEmphasis(),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(AppDimens.headerStackGap))
                Text(
                    text = stringResource(R.string.workout_summary_highlights),
                    style = AppTypeTokens.sectionTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() }
                )
            }
            highlights.forEachIndexed { index, highlight ->
                if (index == 0) {
                    Spacer(Modifier.height(AppDimens.headerStackGap))
                    HorizontalDivider(color = dividerColor())
                    Spacer(Modifier.height(AppDimens.headerStackGap))
                } else {
                    Spacer(Modifier.height(AppDimens.headerStackGap))
                    HorizontalDivider(color = dividerColor())
                    Spacer(Modifier.height(AppDimens.headerStackGap))
                }
                HighlightRow(highlight)
            }
        }
    }
}

@Composable
private fun HighlightRow(highlight: PerformanceHighlight) {
    val name = highlight.exerciseName?.let { starterExerciseLabel(it) }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (name != null) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = highlightLabel(highlight.kind),
                style = AppTypeTokens.statCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                text = highlightLabel(highlight.kind),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(AppDimens.statSecondaryGap))
        EmphasisTransition(
            before = formatMeasure(highlight.previous, highlight.measure),
            after = formatMeasure(highlight.current, highlight.measure),
            line = stringResource(
                R.string.workout_summary_record_change,
                formatMeasure(highlight.previous, highlight.measure),
                formatMeasure(highlight.current, highlight.measure)
            )
        )
    }
}

@Composable
private fun PlanUpdateCard(
    updates: List<PlanSetProgression>,
    approved: Boolean,
    onApprovedChange: (Boolean) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit
) {
    val toggleState = stringResource(
        if (expanded) R.string.plan_progress_collapse else R.string.plan_progress_expand
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(WORKOUT_COMPLETE_PROGRESS),
        shape = AppShapeTokens.surface,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppDimens.itemGap)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AppDimens.minTouch)
                    .clickable(role = Role.Button) { onExpandedChange(!expanded) }
                    .semantics { stateDescription = toggleState }
                    .testTag(WORKOUT_COMPLETE_PLAN_TOGGLE),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.plan_progress_card_title),
                        style = AppTypeTokens.sectionTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = improvedCount(updates.size),
                        style = AppTypeTokens.statSecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!expanded && approved) {
                        Text(
                            text = stringResource(R.string.plan_progress_selected),
                            style = AppTypeTokens.statCaption,
                            color = successEmphasis(),
                            modifier = Modifier.testTag(WORKOUT_COMPLETE_PLAN_SELECTED)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (expanded) {
                HorizontalDivider(color = dividerColor())
                updates.forEach { update ->
                    PlanChangeRow(update)
                }
                HorizontalDivider(color = dividerColor())
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AppDimens.minTouch)
                        .toggleable(
                            value = approved,
                            role = Role.Checkbox,
                            onValueChange = onApprovedChange
                        )
                        .testTag(WORKOUT_COMPLETE_PLAN_CHECKBOX),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = approved,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = StrictBrand.lime,
                            checkmarkColor = StrictBrand.dark
                        )
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.plan_progress_apply_label),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.plan_progress_apply_support),
                            style = AppTypeTokens.statSecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.plan_progress_update_detail),
                    style = AppTypeTokens.statCaption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = AppDimens.itemGap)
                )
            }
        }
    }
}

@Composable
private fun improvedCount(count: Int): String {
    return if (count == 1) {
        stringResource(R.string.plan_progress_improved_count_one)
    } else {
        stringResource(R.string.plan_progress_improved_count_many, count)
    }
}

@Composable
private fun PlanChangeRow(update: PlanSetProgression) {
    val before = progressionValue(update, before = true)
    val after = progressionValue(update, before = false)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = AppDimens.headerStackGap)
            .testTag("workout-complete-plan-set-${update.sourceTemplateSetId}")
    ) {
        Text(
            text = starterExerciseLabel(update.displayName),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        EmphasisTransition(
            before = before,
            after = after,
            line = stringResource(R.string.plan_progress_set_line, update.setNumber, before, after)
        )
    }
}

@Composable
private fun EmphasisTransition(before: String, after: String, line: String) {
    val emphasis = successEmphasis()
    val styled = remember(line, before, after, emphasis) {
        val start = line.lastIndexOf(after).takeIf { it >= 0 } ?: line.length
        buildAnnotatedString {
            append(line.substring(0, start))
            withStyle(SpanStyle(color = emphasis, fontWeight = FontWeight.SemiBold)) {
                append(line.substring(start))
            }
        }
    }
    Text(
        text = styled,
        style = AppTypeTokens.statSecondary,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun dividerColor(): Color {
    return MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
}

/**
 * Strict lime reads as success on dark surfaces. On light surfaces that same lime
 * fails text contrast, so emphasis text uses the existing readable workout green.
 * The completion icon stays a lime disc in both themes.
 */
@Composable
private fun successEmphasis(): Color {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (dark) StrictBrand.lime else WorkoutColors.lightAccent
}

@Composable
private fun highlightLabel(kind: PerformanceRecordKind): String {
    return when (kind) {
        PerformanceRecordKind.WEIGHT -> stringResource(R.string.workout_summary_weight_pr)
        PerformanceRecordKind.REPS -> stringResource(R.string.workout_summary_rep_record)
        PerformanceRecordKind.VOLUME -> stringResource(R.string.workout_summary_volume_record)
    }
}

@Composable
private fun formatMeasure(value: Double, measure: HighlightMeasure): String {
    val imperial = measure != HighlightMeasure.REPS &&
        app.mymusclemap.ui.units.LocalUnitSystem.current == app.mymusclemap.domain.units.UnitSystem.IMPERIAL
    val number = when {
        measure == HighlightMeasure.REPS -> value.toInt().toString()
        imperial -> app.mymusclemap.domain.units.MeasurementText.workoutWeightNumber(
            value,
            app.mymusclemap.domain.units.UnitSystem.IMPERIAL
        )
        else -> QuantityParser.formatDisplay(value)
    }
    return when (measure) {
        HighlightMeasure.ADDED_KG -> stringResource(
            if (imperial) R.string.set_copy_added_weight_lb else R.string.set_copy_added_weight,
            number
        )
        HighlightMeasure.EXTERNAL_KG -> stringResource(
            if (imperial) R.string.set_copy_weight_lb else R.string.set_copy_weight,
            number
        )
        HighlightMeasure.PER_SIDE_TOTAL_KG -> stringResource(
            if (imperial) R.string.set_copy_weight_total_lb else R.string.set_copy_weight_total,
            number
        )
        HighlightMeasure.REPS -> stringResource(R.string.set_copy_reps, number)
        HighlightMeasure.VOLUME_KG -> stringResource(
            if (imperial) R.string.set_copy_weight_lb else R.string.set_copy_weight,
            number
        )
    }
}

@Composable
private fun progressionValue(update: PlanSetProgression, before: Boolean): String {
    val resources = LocalResources.current
    val reps = if (before) update.beforeReps else update.afterReps
    val weight = if (before) update.beforeWeightKg else update.afterWeightKg
    val showReps = update.repsChanged || !update.weightChanged
    if (update.repsChanged && update.weightChanged) {
        return WorkoutSetCopy.formatValue(
            resources = resources,
            repsText = reps.toString(),
            loadKind = update.loadKind,
            weightKg = weight,
            durationSeconds = null,
            distanceMeters = null,
            interpretation = update.weightInterpretation
        )
    }
    if (showReps && update.repsChanged) {
        return stringResource(R.string.set_copy_reps, reps.toString())
    }
    return weightLabel(update.loadKind, weight, update.weightInterpretation)
}

@Composable
private fun weightLabel(
    kind: PlannedLoadKind,
    weightKg: Double?,
    interpretation: WeightInterpretation
): String {
    val resources = LocalResources.current
    return WorkoutSetCopy.formatValue(
        resources = resources,
        repsText = null,
        loadKind = kind,
        weightKg = weightKg,
        durationSeconds = null,
        distanceMeters = null,
        interpretation = interpretation
    )
}

@Composable
private fun progressionNotice(notice: PlanProgressionNotice): String {
    return when (notice) {
        is PlanProgressionNotice.Partial -> stringResource(
            R.string.plan_progress_partial,
            notice.updated,
            notice.skipped
        )
        PlanProgressionNotice.Unavailable -> stringResource(R.string.plan_progress_unavailable)
        PlanProgressionNotice.Failed -> stringResource(R.string.plan_progress_failed)
    }
}

@Preview(name = "Quiet light", showBackground = true, widthDp = 360, heightDp = 640)
@Preview(name = "Quiet dark", showBackground = true, widthDp = 360, heightDp = 640, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WorkoutCompleteQuietPreview() {
    CompletionPreviewTheme {
        WorkoutCompletionScreen(
            state = WorkoutSummaryUiState.Ready(previewSummary(name = "Push + Delts")),
            onLeave = {},
            playAnimation = false
        )
    }
}

@Preview(name = "One achievement", showBackground = true, widthDp = 360, heightDp = 800)
@Preview(name = "One achievement dark", showBackground = true, widthDp = 360, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WorkoutCompleteAchievementPreview() {
    CompletionPreviewTheme {
        WorkoutCompletionScreen(
            state = WorkoutSummaryUiState.Ready(previewSummary(name = "Push + Delts", volumeKg = 5122.5)),
            onLeave = {},
            playAnimation = false,
            celebrations = listOf(previewJourney(AchievementId.FIRST_WORKOUT))
        )
    }
}

@Preview(name = "Full completion", showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun WorkoutCompleteFullPreview() {
    CompletionPreviewTheme {
        WorkoutCompletionScreen(
            state = WorkoutSummaryUiState.Ready(
                summary = previewSummary(
                    name = "Push + Delts",
                    volumeKg = 5122.5,
                    highlights = previewHighlights()
                ),
                progression = PlanProgressionProposal(previewPlanUpdates())
            ),
            onLeave = {},
            playAnimation = false,
            celebrations = listOf(
                previewJourney(AchievementId.FIRST_WORKOUT),
                previewJourney(AchievementId.WORKOUTS_30)
            )
        )
    }
}

@Preview(name = "Plan expanded", showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun WorkoutCompletePlanExpandedPreview() {
    CompletionPreviewTheme {
        WorkoutCompletionScreen(
            state = WorkoutSummaryUiState.Ready(
                summary = previewSummary(name = "Push"),
                progression = PlanProgressionProposal(previewPlanUpdates())
            ),
            onLeave = {},
            playAnimation = false,
            planStartsExpanded = true
        )
    }
}

@Composable
private fun CompletionPreviewTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    WeightTrackerThemeForPreview(
        seeds = if (dark) ThemeSeeds.DefaultDark else ThemeSeeds.DefaultLight,
        darkTheme = dark,
        content = content
    )
}

private fun previewSummary(
    name: String?,
    volumeKg: Double? = null,
    highlights: List<PerformanceHighlight> = emptyList()
): WorkoutSummary {
    return WorkoutSummary(
        workoutName = name,
        durationMillis = 20_622_000L,
        exercises = List(5) { index ->
            WorkoutSummaryExercise(
                name = "Exercise ${index + 1}",
                completedSets = List(3) { position ->
                    previewSet(id = index * 10L + position, position = position)
                },
                interpretation = WeightInterpretation.NOT_APPLICABLE
            )
        },
        volumeKg = volumeKg,
        highlights = highlights
    )
}

private fun previewHighlights(): List<PerformanceHighlight> {
    return listOf(
        PerformanceHighlight(
            kind = PerformanceRecordKind.REPS,
            exerciseName = "Decline Pushup",
            previous = 32.0,
            current = 33.0,
            measure = HighlightMeasure.REPS
        ),
        PerformanceHighlight(
            kind = PerformanceRecordKind.VOLUME,
            exerciseName = null,
            previous = 4800.0,
            current = 5122.5,
            measure = HighlightMeasure.VOLUME_KG
        )
    )
}

private fun previewPlanUpdates(): List<PlanSetProgression> {
    return listOf(
        previewPlanUpdate(id = 1, name = "Tolódzkodás", setNumber = 2, before = 13, after = 14),
        previewPlanUpdate(id = 2, name = "Decline Pushup", setNumber = 3, before = 32, after = 33)
    )
}

private fun previewPlanUpdate(
    id: Long,
    name: String,
    setNumber: Int,
    before: Int,
    after: Int
): PlanSetProgression {
    return PlanSetProgression(
        sourceTemplateExerciseId = id,
        sourceTemplateSetId = id,
        sessionSetId = id,
        displayName = name,
        planExercisePosition = 0,
        setNumber = setNumber,
        beforeReps = before,
        afterReps = after,
        beforeWeightKg = null,
        afterWeightKg = null,
        loadKind = PlannedLoadKind.BODYWEIGHT_ONLY,
        weightInterpretation = WeightInterpretation.NOT_APPLICABLE,
        repsChanged = true,
        weightChanged = false,
        newMinReps = after,
        newMaxReps = after,
        newWeightKg = null
    )
}

private fun previewJourney(id: AchievementId): PendingCelebration.JourneyUnlocked {
    return PendingCelebration.JourneyUnlocked(
        achievementId = id,
        triggerClientWorkoutId = "preview",
        acknowledgement = CelebrationAcknowledgement(achievementId = id.name)
    )
}

private fun previewSet(id: Long, position: Int): SessionSet {
    return SessionSet(
        id = id,
        sessionExerciseId = 1,
        position = position,
        plannedMinReps = null,
        plannedMaxReps = null,
        plannedLoadKind = PlannedLoadKind.NONE,
        plannedWeightKg = null,
        plannedDurationSeconds = null,
        plannedDistanceMeters = null,
        actualReps = null,
        actualLoadKind = PlannedLoadKind.NONE,
        actualWeightKg = null,
        actualDurationSeconds = null,
        actualDistanceMeters = null,
        status = SessionSetStatus.COMPLETED,
        completedAt = 1L,
        addedDuringWorkout = false
    )
}
