package app.mymusclemap.ui.workout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import android.content.Context
import android.provider.Settings
import app.mymusclemap.ui.theme.StrictBrand
import kotlin.math.pow

internal const val WORKOUT_COMPLETE_MARK = "workout-complete-mark"

internal fun systemReducedMotion(context: Context): Boolean {
    val scale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
    }.getOrDefault(1f)
    return scale <= 0f
}

internal object WorkoutCompletionMarkTimeline {
    const val CheckDurationMs = 300
    const val CircleDurationMs = 450
    const val SettleDurationMs = 250
    const val PeakScale = 1.12f
    val TotalDurationMs = CheckDurationMs + CircleDurationMs + SettleDurationMs

    fun at(elapsedMs: Long, reducedMotion: Boolean): WorkoutCompletionMarkProgress {
        if (reducedMotion || elapsedMs >= TotalDurationMs) {
            return WorkoutCompletionMarkProgress(1f, 1f, 1f)
        }
        val elapsed = elapsedMs.coerceAtLeast(0L)
        val check = easeOutCubic((elapsed.toFloat() / CheckDurationMs).coerceIn(0f, 1f))
        val afterCheck = (elapsed - CheckDurationMs).coerceAtLeast(0L)
        val circleLinear = (afterCheck.toFloat() / CircleDurationMs).coerceIn(0f, 1f)
        val circle = if (afterCheck <= 0L) 0f else easeOutCubic(circleLinear)
        val scale = when {
            afterCheck <= 0L -> 1f
            afterCheck < CircleDurationMs -> lerp(1f, PeakScale, circleLinear)
            else -> {
                val settle = ((afterCheck - CircleDurationMs).toFloat() / SettleDurationMs).coerceIn(0f, 1f)
                lerp(PeakScale, 1f, easeOutCubic(settle))
            }
        }
        return WorkoutCompletionMarkProgress(
            checkFraction = if (elapsed <= 0L) 0f else check,
            circleFraction = circle,
            scale = scale
        )
    }

    private fun lerp(start: Float, stop: Float, fraction: Float): Float {
        return start + (stop - start) * fraction
    }

    private fun easeOutCubic(t: Float): Float {
        return 1f - (1f - t).pow(3)
    }
}

internal data class WorkoutCompletionMarkProgress(
    val checkFraction: Float,
    val circleFraction: Float,
    val scale: Float
)

@Composable
internal fun WorkoutCompletionMark(
    contentDescription: String,
    modifier: Modifier = Modifier,
    playAnimation: Boolean = true
) {
    val context = LocalContext.current
    val animatorOff = remember { systemReducedMotion(context) }
    var settled by rememberSaveable { mutableStateOf(false) }
    val reducedMotion = !playAnimation || animatorOff || settled
    val elapsed = remember { Animatable(if (reducedMotion) WorkoutCompletionMarkTimeline.TotalDurationMs.toFloat() else 0f) }
    LaunchedEffect(playAnimation, animatorOff) {
        if (!playAnimation || animatorOff || settled) {
            elapsed.snapTo(WorkoutCompletionMarkTimeline.TotalDurationMs.toFloat())
            settled = true
            return@LaunchedEffect
        }
        elapsed.snapTo(0f)
        elapsed.animateTo(
            WorkoutCompletionMarkTimeline.TotalDurationMs.toFloat(),
            tween(WorkoutCompletionMarkTimeline.TotalDurationMs, easing = LinearEasing)
        )
        settled = true
    }
    val progress = WorkoutCompletionMarkTimeline.at(
        elapsed.value.toLong(),
        reducedMotion
    )
    val fade = when {
        reducedMotion || progress.circleFraction > 0f -> 1f
        else -> progress.checkFraction
    }
    Canvas(
        modifier = modifier
            .size(36.dp)
            .graphicsLayer {
                alpha = fade
                scaleX = progress.scale
                scaleY = progress.scale
            }
            .semantics { this.contentDescription = contentDescription }
            .testTag(WORKOUT_COMPLETE_MARK)
    ) {
        val stroke = Stroke(
            width = 2.25.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        drawCircle(color = StrictBrand.lime, radius = size.minDimension / 2f)
        val inset = size.minDimension * 0.22f
        val bounds = Rect(inset, inset, size.width - inset, size.height - inset)
        drawPath(checkPath(bounds), color = StrictBrand.dark, style = stroke)
    }
}

internal fun checkPath(bounds: Rect): Path {
    val w = bounds.width
    val h = bounds.height
    return Path().apply {
        moveTo(bounds.left + w * 0.28f, bounds.top + h * 0.52f)
        lineTo(bounds.left + w * 0.42f, bounds.top + h * 0.68f)
        lineTo(bounds.left + w * 0.74f, bounds.top + h * 0.36f)
    }
}
