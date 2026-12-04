package app.mymusclemap.ui.pro

import app.mymusclemap.R
import app.mymusclemap.domain.entitlement.AppFeature

data class ProInfoCopy(
    val titleRes: Int,
    val bodyRes: Int,
    val bodyArgRes: Int? = null,
    val highlights: List<Int> = emptyList()
)

fun AppFeature.titleRes(): Int {
    return when (this) {
        AppFeature.AdvancedStatistics -> R.string.pro_feature_advanced_statistics
        AppFeature.AdvancedReports -> R.string.pro_feature_advanced_reports
        AppFeature.AdvancedMuscleAnalytics -> R.string.pro_feature_advanced_muscle_analytics
        AppFeature.UnlimitedWorkoutPlans -> R.string.pro_feature_unlimited_workout_plans
        AppFeature.AdvancedPlanning -> R.string.pro_feature_advanced_planning
        AppFeature.AdvancedBodyMeasurements -> R.string.pro_feature_advanced_body_measurements
        AppFeature.ProgressPhotos -> R.string.pro_feature_progress_photos
        AppFeature.UnlimitedCustomExercises -> R.string.pro_feature_unlimited_custom_exercises
        AppFeature.ExternalWorkoutImport -> R.string.pro_feature_external_workouts
        AppFeature.WorkoutTimers -> R.string.pro_feature_workout_timers
    }
}

fun AppFeature?.proInfoCopy(): ProInfoCopy {
    return when (this) {
        AppFeature.AdvancedStatistics -> ProInfoCopy(
            titleRes = R.string.pro_info_statistics_title,
            bodyRes = R.string.pro_info_statistics_body,
            highlights = listOf(
                R.string.pro_info_statistics_range_3m,
                R.string.pro_info_statistics_range_6m,
                R.string.pro_info_statistics_range_1y,
                R.string.pro_info_statistics_range_all
            )
        )
        AppFeature.AdvancedReports -> ProInfoCopy(
            titleRes = R.string.pro_info_reports_title,
            bodyRes = R.string.pro_info_reports_body,
            highlights = listOf(
                R.string.pro_info_reports_quarterly,
                R.string.pro_info_reports_half_year,
                R.string.pro_info_reports_yearly
            )
        )
        AppFeature.UnlimitedWorkoutPlans -> ProInfoCopy(
            titleRes = R.string.pro_info_plans_title,
            bodyRes = R.string.pro_info_plans_body,
            highlights = listOf(
                R.string.pro_info_plans_free_limit,
                R.string.pro_info_plans_existing_stay,
                R.string.pro_info_plans_unlimited
            )
        )
        AppFeature.AdvancedBodyMeasurements -> ProInfoCopy(
            titleRes = R.string.pro_info_body_measurements_title,
            bodyRes = R.string.pro_info_body_measurements_body,
            highlights = listOf(
                R.string.pro_info_body_measurements_fat,
                R.string.pro_info_body_measurements_circumferences,
                R.string.pro_info_body_measurements_existing_stay
            )
        )
        AppFeature.ProgressPhotos -> ProInfoCopy(
            titleRes = R.string.pro_info_progress_photos_title,
            bodyRes = R.string.pro_info_progress_photos_body,
            highlights = listOf(
                R.string.pro_info_progress_photos_compare,
                R.string.pro_info_progress_photos_private,
                R.string.pro_info_progress_photos_existing_stay
            )
        )
        AppFeature.UnlimitedCustomExercises -> ProInfoCopy(
            titleRes = R.string.pro_info_custom_exercises_title,
            bodyRes = R.string.pro_info_custom_exercises_body,
            highlights = listOf(
                R.string.pro_info_custom_exercises_limit,
                R.string.pro_info_custom_exercises_existing,
                R.string.pro_info_custom_exercises_unlimited
            )
        )
        AppFeature.ExternalWorkoutImport -> ProInfoCopy(
            titleRes = R.string.pro_info_external_workouts_title,
            bodyRes = R.string.pro_info_external_workouts_body,
            highlights = listOf(
                R.string.pro_info_external_workouts_steps,
                R.string.pro_info_external_workouts_import,
                R.string.pro_info_external_workouts_existing
            )
        )
        AppFeature.WorkoutTimers -> ProInfoCopy(
            titleRes = R.string.pro_info_timers_title,
            bodyRes = R.string.pro_info_timers_body,
            highlights = listOf(
                R.string.pro_info_timers_rest,
                R.string.pro_info_timers_work,
                R.string.pro_info_timers_history_stays
            )
        )
        AppFeature.AdvancedPlanning -> ProInfoCopy(
            titleRes = R.string.pro_info_scheduling_title,
            bodyRes = R.string.pro_info_scheduling_body,
            highlights = listOf(
                R.string.pro_info_scheduling_recurring,
                R.string.pro_info_scheduling_cycles,
                R.string.pro_info_scheduling_multiple,
                R.string.pro_info_scheduling_adjust,
                R.string.pro_info_scheduling_calendar,
                R.string.pro_info_scheduling_adherence
            )
        )
        null -> ProInfoCopy(
            titleRes = R.string.pro_info_title,
            bodyRes = R.string.pro_info_body
        )
        else -> ProInfoCopy(
            titleRes = R.string.pro_info_title,
            bodyRes = R.string.pro_info_feature_body,
            bodyArgRes = titleRes()
        )
    }
}
