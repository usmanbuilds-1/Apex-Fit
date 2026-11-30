package com.apexfit.app.utils

import com.apexfit.app.data.ActiveExercise
import com.apexfit.app.data.ActiveSession
import com.apexfit.app.data.ActiveSet
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class LiveRepPreviewTest {
    private val date = LocalDate.of(2026, 11, 30)
    private fun active(vararg sets: ActiveSet) = ActiveSession("1", "Upper",
        exercises = mutableListOf(ActiveExercise("bench", "Bench", "Chest", sets.toMutableList())),
        sessionId = "draft", startedLocalDate = date.toString(), cursorIndex = 0)
    private fun pending() = ActiveSet(1, 20.0, 8)
    private fun request(kg: Double = 20.0, reps: Int = 8, setup: String = "Rack A") =
        requireNotNull(LiveRepPreview.request(active(pending()), "bench", 0, kg, reps, RecordedLoadBasis.TOTAL, setup))
    private fun history(kg: Double = 19.0, reps: Int = 8, format: TrainingFormat = TrainingFormat.SEQUENTIAL) =
        StrengthSessionPoint("saved", date.minusDays(1), false,
            listOf(StrengthObservation(1, kg, reps, "fp", 1000)), format)
    private fun confirmed(basis: RecordedLoadBasis = RecordedLoadBasis.TOTAL, setup: String = "rack a") =
        mapOf(1L to SetLoadConfirmation(1, "fp", basis, setup))

    @Test fun matchesOnlySameConfirmedKeyAndStrictGramImprovement() {
        assertEquals(LiveRepPreview.Status.POTENTIAL_RECORD,
            LiveRepPreview.evaluate(request(), listOf(history()), confirmed()))
        assertNull(LiveRepPreview.evaluate(request(), listOf(history(20.0001)), confirmed()))
        assertEquals(LiveRepPreview.Status.FIRST_COMPARABLE,
            LiveRepPreview.evaluate(request(), listOf(history(50.0)), confirmed(RecordedLoadBasis.PER_HAND)))
        assertEquals(LiveRepPreview.Status.FIRST_COMPARABLE,
            LiveRepPreview.evaluate(request(), listOf(history(50.0, reps = 5)), confirmed()))
        assertEquals(LiveRepPreview.Status.FIRST_COMPARABLE,
            LiveRepPreview.evaluate(request(), listOf(history(50.0, format = TrainingFormat.GROUPED)), confirmed()))
        assertEquals(LiveRepPreview.Status.FIRST_COMPARABLE,
            LiveRepPreview.evaluate(request(), listOf(history(50.0)), confirmed(setup = "Rack B")))
        assertEquals(LiveRepPreview.Status.FIRST_COMPARABLE,
            LiveRepPreview.evaluate(request(), listOf(history(50.0)), emptyMap()))
    }

    @Test fun completedComparableDraftSetPreventsDuplicateCandidate() {
        val observation = SetObservation(20.0, 8, 2, RecordedLoadBasis.TOTAL, "Rack A")
        val done = pending().copy(completed = true, rpe = 8, setObservation = SetObservationCodec.encode(observation))
        val req = requireNotNull(LiveRepPreview.request(active(done, pending().copy(setNumber = 2)),
            "bench", 1, 20.0, 8, RecordedLoadBasis.TOTAL, "rack a"))
        assertEquals(20_000L, req.draftBestGrams)
        assertNull(LiveRepPreview.evaluate(req, listOf(history()), confirmed()))
    }

    @Test fun rejectsUnknownSetupWarmupsInvalidLoadAndStaleTarget() {
        assertNull(LiveRepPreview.request(active(pending()), "bench", 0, 20.0, 8, null, ""))
        assertNull(LiveRepPreview.request(active(pending()), "bench", 0, 20.0, 8, RecordedLoadBasis.TOTAL, ""))
        assertNull(LiveRepPreview.request(active(pending()), "bench", 0, Double.NaN, 8, RecordedLoadBasis.TOTAL, "A"))
        assertNull(LiveRepPreview.request(active(pending().copy(isWarmup = true)), "bench", 0, 20.0, 8, RecordedLoadBasis.TOTAL, "A"))
        assertNull(LiveRepPreview.request(active(pending()), "wrong", 0, 20.0, 8, RecordedLoadBasis.TOTAL, "A"))
        assertNull(LiveRepPreview.evaluate(request(), listOf(history().copy(sessionId = "draft")), confirmed()))
    }

    @Test fun poundsAndKilogramsShareTheSameGramComparison() {
        val kg = 20.0
        val pounds = kg * AppConstants.KG_TO_LBS
        val req = requireNotNull(LiveRepPreview.request(active(pending().copy(weightUnit = "lbs")),
            "bench", 0, pounds, 8, RecordedLoadBasis.TOTAL, "Rack A"))
        assertEquals(request().candidateGrams, req.candidateGrams)
        assertNull(LiveRepPreview.evaluate(req, listOf(history(kg)), confirmed()))
        assertEquals(LiveRepPreview.Status.POTENTIAL_RECORD,
            LiveRepPreview.evaluate(req, listOf(history(19.0)), confirmed()))
    }

    @Test fun sameDayHistoryUsesBestAndFutureDatedHistoryIsExcluded() {
        val sameDay = history(25.0).copy(date = date)
        assertNull(LiveRepPreview.evaluate(request(), listOf(sameDay), confirmed()))
        assertEquals(LiveRepPreview.Status.FIRST_COMPARABLE,
            LiveRepPreview.evaluate(request(), listOf(sameDay.copy(date = date.plusDays(1))), confirmed()))
    }

    @Test fun repeatedExerciseOccurrencesCompareOnlySameCatalogAndSetup() {
        val done = pending().copy(completed = true, weight = 25.0,
            setObservation = SetObservationCodec.encode(SetObservation(25.0, 8, null, RecordedLoadBasis.TOTAL, "Rack A")))
        val session = active(pending()).copy(cursorIndex = 1, exercises = mutableListOf(
            ActiveExercise("bench", "Bench", "Chest", mutableListOf(done), occurrenceKey = "bench-1"),
            ActiveExercise("bench", "Bench", "Chest", mutableListOf(pending()), occurrenceKey = "bench-2")))
        val req = requireNotNull(LiveRepPreview.request(session, "bench-2", 0, 20.0, 8, RecordedLoadBasis.TOTAL, "Rack A"))
        assertEquals(25_000L, req.draftBestGrams)
        assertNull(LiveRepPreview.evaluate(req, emptyList(), emptyMap()))
        val differentSetup = requireNotNull(LiveRepPreview.request(session, "bench-2", 0, 20.0, 8, RecordedLoadBasis.TOTAL, "Rack B"))
        assertEquals(0L, differentSetup.draftBestGrams)
    }

    @Test fun unknownLegacyDateAndOpenRestDoNotProducePreview() {
        val session = active(pending())
        assertNull(LiveRepPreview.request(session.copy(startedLocalDate = null), "bench", 0, 20.0, 8, RecordedLoadBasis.TOTAL, "A"))
        val rest = com.apexfit.app.data.ActiveRestCheckpoint("bench", 0, 1000, 61000, 1, 60)
        assertNull(LiveRepPreview.request(session.copy(restCheckpoint = rest), "bench", 0, 20.0, 8, RecordedLoadBasis.TOTAL, "A"))
    }
}
