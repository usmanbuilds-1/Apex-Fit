package com.apexfit.app.utils

import androidx.annotation.Keep
import com.apexfit.app.data.ExerciseSet

/** Durable receipt evidence, not a second personal-record calculation engine. */
@Keep
data class ReceiptRepRecord(
    val exerciseId: String,
    val setId: Long,
    val sourceFingerprint: String,
    val basis: String,
    val setup: String,
    val reps: Int,
    val loadGrams: Long,
    val trainingFormat: String,
    val chronologyLimited: Boolean
) {
    val loadKg: Double get() = loadGrams / 1000.0
}

object ReceiptRepRecords {
    fun snapshot(events: List<RepRecordEvent>, sets: List<ExerciseSet>): List<ReceiptRepRecord> {
        val byId = sets.associateBy { it.id }
        return validate(events.mapNotNull { event ->
            val set = byId[event.setId]?.takeIf { it.sessionId == event.sessionId } ?: return@mapNotNull null
            ReceiptRepRecord(set.exerciseId, set.id, LoadConfirmations.fingerprint(set),
                event.key.basis.name, event.key.setup, event.key.reps, event.loadGrams,
                event.key.trainingFormat.name, event.chronologyLimited)
        }, sets)
    }

    /** Old/corrupt or edited facts must never fabricate a verified receipt record. */
    fun validate(records: List<ReceiptRepRecord?>, sets: List<ExerciseSet>): List<ReceiptRepRecord> {
        val byId = sets.associateBy { it.id }
        // Gson can deserialize null elements despite the Kotlin wire type. Conflicting
        // claims for the same set are ambiguous; identical duplicates are harmless.
        return records.filterNotNull().groupBy { it.setId }.values
            .mapNotNull { claims ->
                // Do not hash Gson objects: missing non-null wire fields can make
                // a generated data-class hashCode throw before validation.
                val first = claims.first()
                first.takeIf { runCatching { claims.all { claim -> claim == first } }.getOrDefault(false) }
            }.filter { record ->
            runCatching {
                val set = byId[record.setId] ?: return@runCatching false
                val grams = RepRecords.loadGrams(AdvancedSets.parentKg(set.weight, set.weightUnit))
                    ?: return@runCatching false
                set.id > 0 && TrainingEvidence.isWorkingSet(set) && set.advancedDetails == null &&
                    record.exerciseId == set.exerciseId && record.reps == set.reps &&
                    record.loadGrams == grams &&
                    record.sourceFingerprint == LoadConfirmations.fingerprint(set) &&
                    RecordedLoadBasis.valueOf(record.basis).name == record.basis &&
                    TrainingFormat.valueOf(record.trainingFormat).name == record.trainingFormat &&
                    LoadConfirmations.validSetup(record.setup) &&
                    record.setup == LoadConfirmations.normalizedSetup(record.setup)
            }.getOrDefault(false)
        }
    }
}
