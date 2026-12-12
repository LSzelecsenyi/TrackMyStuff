package app.mymusclemap.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.mymusclemap.R
import app.mymusclemap.domain.locale.AppLocale
import app.mymusclemap.domain.workout.QuickStartOccurrence
import app.mymusclemap.domain.workout.ScheduleCycleMode
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.AppShapeTokens
import app.mymusclemap.ui.theme.AppTypeTokens
import app.mymusclemap.ui.theme.StrictBrand
import java.time.DayOfWeek
import java.time.format.TextStyle

internal const val SCHEDULED_START_DIALOG = "scheduled-start-dialog"
internal const val SCHEDULED_START_TITLE = "scheduled-start-title"
internal const val SCHEDULED_START_BODY = "scheduled-start-body"
internal const val SCHEDULED_START_SCHEDULED = "scheduled-start-scheduled"
internal const val SCHEDULED_START_EXTRA = "scheduled-start-extra"

internal fun scheduledStartChoiceTag(key: String): String = "scheduled-start-choice-$key"

@Composable
fun ScheduledStartDialog(
    prompt: ScheduledStartPrompt,
    starting: Boolean,
    onScheduled: (QuickStartOccurrence) -> Unit,
    onExtra: () -> Unit,
    onDismiss: () -> Unit
) {
    val multiple = prompt.matches.size > 1
    Dialog(onDismissRequest = { if (!starting) onDismiss() }) {
        Surface(
            shape = AppShapeTokens.surface,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(SCHEDULED_START_DIALOG)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(AppDimens.itemGap)
            ) {
                Text(
                    text = if (multiple) {
                        stringResource(R.string.scheduled_start_which)
                    } else {
                        stringResource(R.string.scheduled_start_title, prompt.templateName)
                    },
                    style = AppTypeTokens.sectionTitle,
                    modifier = Modifier.testTag(SCHEDULED_START_TITLE)
                )
                if (multiple) {
                    prompt.matches.forEach { item ->
                        val context = choiceContext(item, prompt.matches)
                        val description = stringResource(
                            R.string.scheduled_start_choice,
                            item.templateName,
                            context
                        )
                        Button(
                            onClick = { if (!starting) onScheduled(item) },
                            enabled = !starting,
                            shape = AppShapeTokens.button,
                            colors = StrictBrand.actionButtonColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = AppDimens.minTouch)
                                .semantics { contentDescription = description }
                                .testTag(scheduledStartChoiceTag(item.key))
                        ) {
                            Column {
                                Text(text = item.templateName, style = AppTypeTokens.sectionTitle)
                                Text(text = context, style = AppTypeTokens.statCaption)
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.scheduled_start_body),
                        modifier = Modifier.testTag(SCHEDULED_START_BODY)
                    )
                    val match = prompt.matches.single()
                    Button(
                        onClick = { if (!starting) onScheduled(match) },
                        enabled = !starting,
                        shape = AppShapeTokens.button,
                        colors = StrictBrand.actionButtonColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(AppDimens.minTouch)
                            .testTag(SCHEDULED_START_SCHEDULED)
                    ) {
                        Text(stringResource(R.string.scheduled_start_scheduled))
                    }
                }
                OutlinedButton(
                    onClick = { if (!starting) onExtra() },
                    enabled = !starting,
                    shape = AppShapeTokens.button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(AppDimens.minTouch)
                        .testTag(SCHEDULED_START_EXTRA)
                ) {
                    Text(stringResource(R.string.scheduled_start_extra))
                }
            }
        }
    }
}

@Composable
private fun choiceContext(item: QuickStartOccurrence, matches: List<QuickStartOccurrence>): String {
    val base = if (item.manual) {
        stringResource(R.string.quick_start_manual)
    } else {
        val name = item.scheduleName ?: stringResource(R.string.quick_start_recurring)
        val detail = slotDetail(item)
        if (detail == null) {
            name
        } else {
            stringResource(R.string.plan_calendar_source, name, detail)
        }
    }
    val peers = matches.filter { it.sameContext(item) }
    val positions = peers.map { it.position }.distinct()
    if (peers.size > 1 && positions.size > 1) {
        return stringResource(R.string.plan_calendar_source, base, item.position + 1)
    }
    return base
}

private fun QuickStartOccurrence.sameContext(other: QuickStartOccurrence): Boolean {
    return manual == other.manual &&
        scheduleName == other.scheduleName &&
        dayIndex == other.dayIndex &&
        cycleMode == other.cycleMode
}

@Composable
private fun slotDetail(item: QuickStartOccurrence): String? {
    return when (item.cycleMode) {
        ScheduleCycleMode.WEEKLY -> item.dayIndex?.let { weekdayLabel(it) }
        ScheduleCycleMode.AB -> item.dayIndex?.let { index ->
            stringResource(
                if (index < ScheduleCycleMode.WEEKLY_LENGTH_DAYS) {
                    R.string.schedule_editor_week_a
                } else {
                    R.string.schedule_editor_week_b
                }
            )
        }
        ScheduleCycleMode.CUSTOM -> {
            val index = item.dayIndex
            val length = item.cycleLengthDays
            if (index != null && length != null) {
                stringResource(R.string.plan_calendar_custom_day, index + 1, length)
            } else {
                null
            }
        }
        null -> null
    }
}

@Composable
private fun weekdayLabel(dayIndex: Int): String {
    val day = when (Math.floorMod(dayIndex, 7)) {
        0 -> DayOfWeek.MONDAY
        1 -> DayOfWeek.TUESDAY
        2 -> DayOfWeek.WEDNESDAY
        3 -> DayOfWeek.THURSDAY
        4 -> DayOfWeek.FRIDAY
        5 -> DayOfWeek.SATURDAY
        else -> DayOfWeek.SUNDAY
    }
    return day.getDisplayName(TextStyle.FULL, AppLocale.UI)
}
