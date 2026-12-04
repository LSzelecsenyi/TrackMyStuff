package app.mymusclemap.domain.workout

enum class PlannedLoadKind {
    BODYWEIGHT_ONLY,
    ADDED_WEIGHT,
    ASSISTANCE,
    EXTERNAL_WEIGHT,
    NONE
}

enum class DistanceUnit {
    METERS,
    KILOMETERS
}

enum class SessionStatus {
    IN_PROGRESS,
    COMPLETED,
    ABANDONED
}

enum class SessionSetStatus {
    PENDING,
    COMPLETED,
    SKIPPED
}

enum class BodyWeightSource {
    MEASURED_SAME_DAY,
    NEAREST_PREVIOUS_MEASUREMENT,
    MANUAL,
    UNKNOWN
}

/**
 * Geometry copied onto a schedule revision and onto each activation period.
 * Weekly and A/B lengths are fixed. A custom cycle stores its own length.
 */
enum class ScheduleCycleMode {
    WEEKLY,
    AB,
    CUSTOM;

    fun acceptsLength(days: Int): Boolean {
        return when (this) {
            WEEKLY -> days == WEEKLY_LENGTH_DAYS
            AB -> days == AB_LENGTH_DAYS
            CUSTOM -> days >= 1
        }
    }

    companion object {
        const val WEEKLY_LENGTH_DAYS = 7
        const val AB_LENGTH_DAYS = 14
    }
}

/**
 * Why an activation period stopped. Null while the period is still open.
 * [COMPLETED] is the planned end date passing. It is not a user cancellation
 * and it is not an entitlement loss.
 */
enum class ScheduleStopReason {
    USER,
    ENTITLEMENT,
    SUPERSEDED,
    COMPLETED
}

enum class TemplateFieldError {
    NameBlank,
    NameTooLong,
    NotesTooLong,
    RepsRequired,
    RepsMalformed,
    RepsNotPositive,
    RepsMaxLessThanMin,
    RepsTooLarge,
    LoadIncompatible,
    WeightRequired,
    WeightMalformed,
    WeightNotPositive,
    WeightTooLarge,
    DurationRequired,
    DurationMalformed,
    DurationNotPositive,
    DistanceRequired,
    DistanceMalformed,
    DistanceNotPositive,
    CompletionSingleSet
}
