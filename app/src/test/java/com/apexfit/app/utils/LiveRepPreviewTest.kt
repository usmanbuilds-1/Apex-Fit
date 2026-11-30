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
}
