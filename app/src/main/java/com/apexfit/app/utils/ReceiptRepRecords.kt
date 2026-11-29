package com.apexfit.app.utils

import androidx.annotation.Keep
import com.apexfit.app.data.ExerciseSet
import kotlin.math.roundToLong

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
    fun validate(records: List<ReceiptRepRecord>, sets: List<ExerciseSet>): List<ReceiptRepRecord> {
        val byId = sets.associateBy { it.id }
        return records.filter { record ->
            runCatching {
                val set = byId[record.setId] ?: return@runCatching false
                val kg = when (set.weightUnit.trim().lowercase(java.util.Locale.ROOT)) {
                    "kg" -> set.weight
                    "lb", "lbs" -> set.weight / AppConstants.KG_TO_LBS
                    else -> return@runCatching false
                }
                set.id > 0 && TrainingEvidence.isWorkingSet(set) && set.advancedDetails == null &&
                    kg.isFinite() && kg > 0 && kg <= Long.MAX_VALUE / 1000.0 &&
                    record.exerciseId == set.exerciseId && record.reps == set.reps &&
                    record.loadGrams > 0 && record.loadGrams == (kg * 1000.0).roundToLong() &&
                    record.sourceFingerprint == LoadConfirmations.fingerprint(set) &&
                    RecordedLoadBasis.valueOf(record.basis).name == record.basis &&
                    TrainingFormat.valueOf(record.trainingFormat).name == record.trainingFormat &&
                    LoadConfirmations.validSetup(record.setup)
            }.getOrDefault(false)
        }.distinctBy { it.setId }
    }
}
