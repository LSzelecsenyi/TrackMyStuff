package app.mymusclemap.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mymusclemap.R
import app.mymusclemap.ui.theme.AppDimens
import app.mymusclemap.ui.theme.AppTypeTokens
import app.mymusclemap.ui.theme.StrictBrand

internal const val PLAN_ROOT = "plan-root"
internal const val PLAN_TAB_CALENDAR = "plan-tab-calendar"
internal const val PLAN_TAB_SCHEDULES = "plan-tab-schedules"
internal const val PLAN_CALENDAR = "plan-calendar"

private enum class PlanTab {
    Calendar,
    Schedules
}

@Composable
fun PlanScreen(
    calendar: @Composable () -> Unit,
    schedules: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    var tabName by rememberSaveable { mutableStateOf(PlanTab.Calendar.name) }
    val tab = runCatching { PlanTab.valueOf(tabName) }.getOrDefault(PlanTab.Calendar)
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag(PLAN_ROOT),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            PlanTabs(
                selected = tab,
                onSelected = { tabName = it.name }
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (tab) {
                    PlanTab.Calendar -> calendar()
                    PlanTab.Schedules -> schedules()
                }
            }
        }
    }
}

@Composable
private fun PlanTabs(
    selected: PlanTab,
    onSelected: (PlanTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppDimens.screenPadding)
    ) {
        PlanTabItem(
            label = stringResource(R.string.calendar_title),
            selected = selected == PlanTab.Calendar,
            testTag = PLAN_TAB_CALENDAR,
            onClick = { onSelected(PlanTab.Calendar) },
            modifier = Modifier.weight(1f)
        )
        PlanTabItem(
            label = stringResource(R.string.schedules_title),
            selected = selected == PlanTab.Schedules,
            testTag = PLAN_TAB_SCHEDULES,
            onClick = { onSelected(PlanTab.Schedules) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PlanTabItem(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color = if (selected) {
        StrictBrand.actionContainer()
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = AppDimens.minTouch)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                this.selected = selected
                role = Role.Tab
            }
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 46.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = AppTypeTokens.sectionTitle,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(if (selected) StrictBrand.actionContainer() else MaterialTheme.colorScheme.background)
        )
    }
}
