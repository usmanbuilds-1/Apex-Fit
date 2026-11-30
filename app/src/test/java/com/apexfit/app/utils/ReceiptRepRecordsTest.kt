package com.apexfit.app.utils

import com.apexfit.app.data.ExerciseSet
import com.google.gson.Gson
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ReceiptRepRecordsTest {
    private val set = ExerciseSet(id = 42, sessionId = "saved", exerciseId = "press",
        weight = 20.0, reps = 8, rpe = 8, completed = true, isWarmup = false,
        weightUnit = "kg")
    private val event = RepRecordEvent(
        RepRecordKey(RecordedLoadBasis.TOTAL, "rack a", 8, TrainingFormat.SEQUENTIAL),
        "saved", LocalDate.of(2026, 11, 30), 42, 20_000, false)
    private val record = ReceiptRepRecords.snapshot(listOf(event), listOf(set)).single()

    @Test fun snapshotUsesSavedSetAndCanonicalLoad() {
        assertEquals(LoadConfirmations.fingerprint(set), record.sourceFingerprint)
        assertEquals("press", record.exerciseId)
        assertEquals(20_000L, record.loadGrams)
        assertEquals(8, record.reps)
        assertEquals(20.0, record.loadKg, 0.0)
        assertEquals(emptyList<ReceiptRepRecord>(),
            ReceiptRepRecords.snapshot(listOf(event.copy(sessionId = "other")), listOf(set)))
        val pounds = set.copy(weight = 20.0 * AppConstants.KG_TO_LBS, weightUnit = "lbs")
        assertEquals(20_000L, ReceiptRepRecords.snapshot(listOf(event), listOf(pounds)).single().loadGrams)
    }

    @Test fun alteredOrIneligibleSavedFactsInvalidateOriginalReceipt() {
        val altered = listOf(set.copy(weight = 21.0), set.copy(reps = 9),
            set.copy(sessionId = "other"), set.copy(exerciseId = "row"),
            set.copy(completed = false), set.copy(isWarmup = true),
            set.copy(weightUnit = "unknown"), set.copy(advancedDetails = "v1|WORKING|UNKNOWN|"))
        altered.forEach { assertTrue(ReceiptRepRecords.validate(listOf(record), listOf(it)).isEmpty()) }
        assertTrue(ReceiptRepRecords.validate(listOf(record), emptyList()).isEmpty())
    }

    @Test fun conflictingClaimsFailClosedAndIdenticalDuplicatesAreDeduplicated() {
        assertEquals(listOf(record), ReceiptRepRecords.validate(listOf(record, null, record), listOf(set)))
        assertTrue(ReceiptRepRecords.validate(
            listOf(record, record.copy(basis = "PER_HAND")), listOf(set)).isEmpty())
        assertTrue(ReceiptRepRecords.validate(
            listOf(record, record.copy(setup = "rack b")), listOf(set)).isEmpty())
        assertTrue(ReceiptRepRecords.validate(
            listOf(record.copy(setup = " Rack A ")), listOf(set)).isEmpty())
    }

    @Test fun malformedGsonClaimDoesNotDiscardOtherValidEvidence() {
        val broken = Gson().fromJson("""{"setId":99,"loadGrams":20000}""", ReceiptRepRecord::class.java)
        val other = set.copy(id = 99)
        assertEquals(listOf(record), ReceiptRepRecords.validate(listOf(broken, null, record), listOf(set, other)))
        val sameIdBroken = Gson().fromJson("""{"setId":42,"loadGrams":20000}""", ReceiptRepRecord::class.java)
        assertTrue(ReceiptRepRecords.validate(listOf(record, sameIdBroken), listOf(set)).isEmpty())
    }
}
