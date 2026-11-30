package com.apexfit.app.utils

import java.time.LocalDate

/** Distinguish a known empty projection for this date from a stale projection for another date. */
internal data class DatedInput<T>(val date: LocalDate, val value: T)

internal object NutritionDateAlignment {
    fun aligned(date: LocalDate, choice: TodayWorkoutChoice, vararg inputs: DatedInput<*>): Boolean =
        choice.date == date && inputs.all { it.date == date }
}
