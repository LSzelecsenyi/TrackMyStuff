package app.mymusclemap.domain.schedule

import app.mymusclemap.domain.entitlement.AppFeature
import app.mymusclemap.domain.entitlement.FeatureEntitlements
import app.mymusclemap.domain.workout.ScheduleCycleMode
import java.util.Locale

enum class ScheduleNameError {
    Blank,
    TooLong
}

data class ScheduleCycleSummary(
    val mode: ScheduleCycleMode,
    val lengthDays: Int
)

data class ScheduleSummary(
    val id: Long,
    val name: String,
    val active: Boolean,
    val cycle: ScheduleCycleSummary?,
    val phase: SchedulePhase = if (active) SchedulePhase.ACTIVE else SchedulePhase.INACTIVE
)

sealed interface ScheduleMutation {
    data class Saved(val id: Long) : ScheduleMutation
    data class Invalid(val error: ScheduleNameError) : ScheduleMutation
    data object NotFound : ScheduleMutation
    data object ReadOnly : ScheduleMutation
}

sealed interface ScheduleDeleteResult {
    data object Deleted : ScheduleDeleteResult
    data object NotFound : ScheduleDeleteResult
    data object Active : ScheduleDeleteResult
    data object ReadOnly : ScheduleDeleteResult
}

object ScheduleNaming {
    const val NAME_MAX_LENGTH = 80

    fun displayName(raw: String): String {
        return raw.trim().replace(WHITESPACE, " ")
    }

    fun validate(displayName: String): ScheduleNameError? {
        return when {
            displayName.isBlank() -> ScheduleNameError.Blank
            displayName.length > NAME_MAX_LENGTH -> ScheduleNameError.TooLong
            else -> null
        }
    }

    private val WHITESPACE = Regex("\\s+")
}

object ScheduleCatalogAccess {
    /** Create, rename, duplicate, and delete follow the scheduling edit capability. */
    fun canManage(entitlements: FeatureEntitlements): Boolean {
        return entitlements.hasAccess(AppFeature.AdvancedPlanning)
    }
}

fun scheduleCycle(mode: String, lengthDays: Int): ScheduleCycleSummary? {
    val parsed = ScheduleCycleMode.entries.firstOrNull { it.name == mode.uppercase(Locale.ROOT) }
        ?: return null
    if (!parsed.acceptsLength(lengthDays)) {
        return null
    }
    return ScheduleCycleSummary(parsed, lengthDays)
}
