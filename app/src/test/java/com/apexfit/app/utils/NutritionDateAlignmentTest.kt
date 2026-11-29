package com.apexfit.app.utils

import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.Assert.*
import org.junit.Test

class NutritionDateAlignmentTest {
    private val yesterday = LocalDate.parse("2026-11-29")
    private val today = yesterday.plusDays(1)
    private val rest = TodayWorkoutChoice(today, null, TodayWorkoutKind.REST)
    @Test fun previousDayCompletionCannotBeAppliedToNewWeek() {
        assertFalse(NutritionDateAlignment.aligned(today, rest,
            DatedInput(today, emptyList<Int>()), DatedInput(yesterday, 1), DatedInput(today, null)))
        assertTrue(NutritionDateAlignment.aligned(today, rest,
            DatedInput(today, emptyList<Int>()), DatedInput(today, 0), DatedInput(today, null)))
    }
    @Test fun staleProjectionAndChoiceRejectedEvenWithinSameWeek() {
        val next = today.plusDays(1)
        val projection = WeeklyNutritionProjection(today, setOf(today))
        val nextRest = TodayWorkoutChoice(next, null, TodayWorkoutKind.REST)
        assertFalse(NutritionDateAlignment.aligned(next, nextRest, DatedInput(today, projection)))
        assertFalse(NutritionDateAlignment.aligned(next, rest, DatedInput(next, projection)))
        assertTrue(NutritionDateAlignment.aligned(next, nextRest, DatedInput(next, projection)))
    }
    @Test fun staleMealWindowOrCycleFrequencyCannotProduceNewDateTarget() {
        val nutrition = DatedInput(today, emptyList<com.apexfit.app.data.NutritionEntry>())
        val frequency = DatedInput(today, 4)
        assertFalse(NutritionDateAlignment.aligned(today, rest, nutrition.copy(date = yesterday), frequency))
        assertFalse(NutritionDateAlignment.aligned(today, rest, nutrition, frequency.copy(date = yesterday)))
        assertTrue(NutritionDateAlignment.aligned(today, rest, nutrition, frequency))
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
    @Test fun invalidationCancelsPendingDebouncedTarget() = kotlinx.coroutines.test.runTest {
        val values = kotlinx.coroutines.flow.MutableSharedFlow<Int?>()
        val observed = mutableListOf<Int>()
        val job = launchCollector(values, observed)
        runCurrent()
        values.emit(2400)
        advanceTimeBy(100)
        values.emit(null)
        advanceTimeBy(400)
        runCurrent()
        assertTrue(observed.isEmpty())
        values.emit(2200)
        advanceTimeBy(301)
        runCurrent()
        assertEquals(listOf(2200), observed)
        job.cancel()
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun kotlinx.coroutines.CoroutineScope.launchCollector(
        values: kotlinx.coroutines.flow.Flow<Int?>, observed: MutableList<Int>
    ) = launch { values.debounce(300L).filterNotNull().collect { observed.add(it) } }

    @Test fun explicitTdeeDateIgnoresLaterWeights() {
        val before = com.apexfit.app.data.WeightEntry(date = "2020-01-01", weight = 60.0)
        val after = com.apexfit.app.data.WeightEntry(date = "2020-01-03", weight = 90.0)
        val asOf = LocalDate.parse("2020-01-02")
        val expected = TdeeEngine.calcAdaptiveTDEE(listOf(before), emptyList(), asOf = asOf)
        val actual = TdeeEngine.calcAdaptiveTDEE(listOf(before, after), emptyList(), asOf = asOf)
        assertEquals(expected, actual)
    }
}
