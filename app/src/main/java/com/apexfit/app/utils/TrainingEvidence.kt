package com.apexfit.app.utils

import com.apexfit.app.data.ExerciseSet
import com.apexfit.app.data.RichTrainingSession
import java.time.LocalDate

/** Shared eligibility for logged working-set analytics, not physiological stimulus. */
object TrainingEvidence {
    fun isWorkingSet(set: ExerciseSet): Boolean =
        isWorkingSet(set.completed, set.isWarmup, set.reps, set.weight, set.weightUnit, set.advancedDetails)

    internal fun isWorkingSet(completed: Boolean, warmup: Boolean, reps: Int, weight: Double,
                              unit: String, advancedDetails: String?): Boolean =
        completed && !warmup && reps > 0 && weight.isFinite() && weight >= 0.0 &&
            (advancedDetails == null || AdvancedSets.details(weight, unit, advancedDetails) != null)

    fun sessions(
        sessions: List<RichTrainingSession>,
        start: LocalDate,
        end: LocalDate,
        includeSavedPartial: Boolean = false
    ): List<RichTrainingSession> = sessions.filter { session ->
        val date = runCatching { LocalDate.parse(session.date) }.getOrNull()
        (session.completed || (includeSavedPartial && session.savedPartial)) && date != null && date in start..end &&
            (session.completedAt ?: session.startedAt ?: 0L) <= System.currentTimeMillis()
    }
}
