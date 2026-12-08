package app.mymusclemap.ui.components

import app.mymusclemap.domain.locale.AppLocale
import app.mymusclemap.domain.units.MeasurementText
import app.mymusclemap.domain.units.UnitSystem
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

object UiFormatters {
    private fun locale(): Locale = AppLocale.UI
    private fun longDateFormatter(): DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale())
    private fun longDateWithWeekdayFormatter(): DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", locale())
    private fun chartDateFormatter(): DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d", locale())
    private fun monthTitleFormatter(): DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMMM yyyy", locale())
    private fun monthAbbrevFormatter(): DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM", locale())

    fun weightKg(value: Double, system: UnitSystem = UnitSystem.METRIC): String {
        return if (system == UnitSystem.METRIC) {
            String.format(locale(), "%.1f kg", value)
        } else {
            MeasurementText.weightLabel(value, system)
        }
    }

    fun weightValue(value: Double): String {
        return String.format(locale(), "%.1f", value)
    }

    fun signedWeightKg(value: Double, system: UnitSystem = UnitSystem.METRIC): String {
        if (system == UnitSystem.IMPERIAL) {
            return MeasurementText.signedWeightLabel(value, system)
        }
        val formatted = String.format(locale(), "%.1f kg", abs(value))
        return when {
            value > 0 -> "+$formatted"
            value < 0 -> "−$formatted"
            else -> formatted
        }
    }

    fun longDate(date: LocalDate): String = date.format(longDateFormatter())

    fun dateTime(value: ZonedDateTime): String {
        return value.format(
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT).withLocale(locale())
        )
    }

    fun longDateWithWeekday(date: LocalDate): String = date.format(longDateWithWeekdayFormatter())

    /**
     * Weekday and date for the day sheet. The year is included only when [date]
     * is outside [today]'s year, using the same locale-ordered pattern as
     * [longDateWithWeekday].
     */
    fun daySheetTitle(date: LocalDate, today: LocalDate): String {
        val pattern = if (date.year == today.year) "EEEE, MMMM d" else "EEEE, MMMM d, yyyy"
        return date.format(DateTimeFormatter.ofPattern(pattern, locale()))
    }

    fun chartDate(date: LocalDate): String = date.format(chartDateFormatter())

    fun compactDate(date: LocalDate): String = date.format(chartDateFormatter())

    fun monthTitle(month: YearMonth): String = month.format(monthTitleFormatter())

    fun inclusiveDateRange(start: LocalDate, end: LocalDate): String {
        if (start.year != end.year) {
            val withYear = DateTimeFormatter.ofPattern("MMM d, yyyy", locale())
            return "${start.format(withYear)}–${end.format(withYear)}"
        }
        return if (start.month == end.month) {
            "${start.format(monthAbbrevFormatter())} ${start.dayOfMonth}–${end.dayOfMonth}"
        } else {
            "${start.format(chartDateFormatter())}–${end.format(chartDateFormatter())}"
        }
    }
}
