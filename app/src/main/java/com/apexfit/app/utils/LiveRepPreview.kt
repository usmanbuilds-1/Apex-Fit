package com.apexfit.app.utils

import com.apexfit.app.data.ActiveSession
import java.time.LocalDate
import java.util.Locale

/** A provisional comparison, never a persisted record or a progression signal. */
internal object LiveRepPreview {
    enum class Status { FIRST_COMPARABLE, POTENTIAL_RECORD }

    data class Request(
        val sessionId: String, val exerciseId: String, val occurrenceKey: String,
        val setIndex: Int, val date: LocalDate, val key: RepRecordKey,
        val candidateGrams: Long, val draftBestGrams: Long
    )

    fun request(session: ActiveSession?, occurrenceKey: String, setIndex: Int,
                weight: Double, reps: Int, basis: RecordedLoadBasis?, setup: String): Request? {
        val active = session ?: return null
        val confirmedBasis = basis ?: return null
        if (!LoadConfirmations.validSetup(setup) || reps <= 0) return null
        val date = runCatching { LocalDate.parse(active.startedLocalDate ?: return null) }.getOrNull()
            ?: return null
        val index = active.exercises.indexOfFirst { it.executionKey == occurrenceKey }
        if (index < 0 || WorkoutResumeState.cursor(active) != index || active.restCheckpoint != null) return null
        val exercise = active.exercises[index]
        val target = exercise.sets.getOrNull(setIndex) ?: return null
        if (target.completed || target.isWarmup || target.advancedDetails != null) return null
        if (setIndex != exercise.sets.indexOfFirst { !it.completed && !it.isWarmup }) return null
        if (target.weightUnit.trim().lowercase(Locale.ROOT) !in setOf("kg", "lb", "lbs")) return null
        val grams = RepRecords.loadGrams(weight.fromDisplayWeightToKg(target.weightUnit)) ?: return null
        val format = if (CircuitExecution.hasGroups(active)) TrainingFormat.GROUPED else TrainingFormat.SEQUENTIAL
        val key = RepRecords.comparisonKey(confirmedBasis, setup, reps, format)
        val draftBest = active.exercises.asSequence().filter { it.exerciseId == exercise.exerciseId }
            .flatMap { it.sets.asSequence() }.mapNotNull { set ->
                if (!set.completed || set.isWarmup || set.advancedDetails != null ||
                    set.weightUnit.trim().lowercase(Locale.ROOT) !in setOf("kg", "lb", "lbs")) return@mapNotNull null
                val kg = set.weight.fromDisplayWeightToKg(set.weightUnit)
                val observation = SetObservationCodec.match(set.setObservation, kg, set.reps) ?: return@mapNotNull null
                val recordedBasis = observation.basis ?: return@mapNotNull null
                if (RepRecords.comparisonKey(recordedBasis, observation.setup, set.reps, format) != key)
                    return@mapNotNull null
                RepRecords.loadGrams(kg)
            }.maxOrNull() ?: 0L
        return Request(active.sessionId, exercise.exerciseId, occurrenceKey, setIndex, date, key, grams, draftBest)
    }

    fun evaluate(request: Request, points: List<StrengthSessionPoint>,
                 confirmations: Map<Long, SetLoadConfirmation>): Status? {
        if (points.any { it.sessionId == request.sessionId }) return null
        val savedBest = RepRecords.calculate(points.filter { it.date <= request.date }, confirmations)
            .best.firstOrNull { it.key == request.key }?.loadGrams ?: 0L
        val baseline = maxOf(savedBest, request.draftBestGrams)
        return when {
            request.candidateGrams <= baseline -> null
            baseline == 0L -> Status.FIRST_COMPARABLE
            else -> Status.POTENTIAL_RECORD
        }
    }
}
