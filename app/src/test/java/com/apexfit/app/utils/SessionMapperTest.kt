package com.apexfit.app.utils

import com.apexfit.app.data.ExerciseSet
import com.apexfit.app.data.TrainingSession
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SessionMapperTest {
    @Test
    fun storedSetsAndSecondaryAttributionReachAnalyticsWithoutLosingIdentity() {
        val date = LocalDate.parse("2026-11-16")
        val session = TrainingSession("s1", date.toString(), "Pull", true, 30, 3)
        val saved = ExerciseSet(id = 42L, sessionId = "s1", exerciseId = "row",
            exerciseName = "Row", muscleGroup = "Back", weight = 25.0, reps = 8,
            rpe = 8, isWarmup = false, completed = true, occurrenceIndex = 1, setNumber = 2)
        val rich = SessionMapper.buildRichSessions(listOf(session), listOf(saved, saved),
            mapOf("row" to listOf("Biceps")))
        assertEquals(saved, rich.single().exercises.single().sets.first())
        val rows = MuscleVolumeSummary.calculate(rich, date, MuscleVolumePeriod.WEEK)
        assertEquals(1, rows.first { it.muscle == "back" }.directSets)
        assertEquals(1, rows.first { it.muscle == "biceps" }.secondarySets)
    }

    @Test
    fun recordedPrimaryMuscleIsNotOverwrittenByAnotherOccurrence() {
        val date = "2026-11-16"
        val session = TrainingSession("s1", date, "Mixed", true, 30, 3)
        val saved = ExerciseSet(id = 42L, sessionId = "s1", exerciseId = "row",
            exerciseName = "Row", muscleGroup = "Back", weight = 25.0, reps = 8,
            rpe = 8, isWarmup = false, completed = true)
        val rows = SessionMapper.buildRichSessions(listOf(session), listOf(saved,
            saved.copy(id = 43L, muscleGroup = "Shoulders")))
        assertEquals(2, rows.single().exercises.size)
    }

    @Test fun partialWorkoutRemainsIncompleteButContributesActualWorkingExposure() {
        val date = LocalDate.parse("2026-11-16")
        val partial = TrainingSession("partial", date.toString(), "Pull", false, 15, 3, status = "partial")
        val abandoned = partial.copy(id = "abandoned", status = "abandoned")
        val row = ExerciseSet(id = 42, sessionId = partial.id, exerciseId = "row",
            exerciseName = "Row", muscleGroup = "Back", weight = 25.0, reps = 8,
            rpe = 8, isWarmup = false, completed = true)
        val rich = SessionMapper.buildRichSessions(listOf(partial, abandoned), listOf(row,
            row.copy(id = 43, completed = false), row.copy(id = 44, sessionId = abandoned.id)))
        assertFalse(rich.first().completed)
        assertTrue(rich.first().savedPartial)
        assertFalse(rich.last().savedPartial)
        assertTrue(TrainingEvidence.sessions(rich, date, date).isEmpty())
        assertEquals(1, TrainingEvidence.sessions(rich, date, date, includeSavedPartial = true).size)
        assertEquals(1, MuscleVolumeSummary.calculateWindow(rich, date, date).single().directSets)
    }

    @Test fun readinessDoseUsesStoredUnitsAndRejectsCorruptAdvancedData() {
        val set = ExerciseSet(weight = 20.0, reps = 8, rpe = 8, completed = true)
        val lbs = set.copy(weight = 20.0 * AppConstants.KG_TO_LBS, weightUnit = "lbs")
        assertEquals(FatigueDoseCalculator.doseForSet(set), FatigueDoseCalculator.doseForSet(lbs), 1e-8)
        assertEquals(0.0, FatigueDoseCalculator.doseForSet(set.copy(advancedDetails = "corrupt")), 0.0)
        assertEquals(0.0, SystemicFatigueCalculator.doseForSet(set.copy(advancedDetails = "corrupt"), "row"), 0.0)
    }
}
