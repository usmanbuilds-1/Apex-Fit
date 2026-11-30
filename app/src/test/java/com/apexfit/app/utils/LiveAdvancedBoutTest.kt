package com.apexfit.app.utils

import org.junit.Assert.*
import org.junit.Test

class LiveAdvancedBoutTest {
    private val initial = LiveAdvancedBout(20.0, 10, AdvancedSetKind.DROP, SetOutcome.UNKNOWN)

    @Test fun unfinishedInitialRoundTripDoesNotInventContinuation() {
        val restored = requireNotNull(LiveAdvancedBout.decode(initial.encode()))
        assertEquals(initial, restored)
        assertTrue(restored.continuations.isEmpty())
        assertEquals(AdvancedSetDetails(AdvancedSetKind.WORKING, SetOutcome.UNKNOWN, emptyList()),
            restored.completedDetails())
    }

    @Test fun sequentialDropsPreserveActualWorkAndRejectIncreasingLoads() {
        val first = requireNotNull(initial.append(SetContinuation(15.0, 6, 0, SetOutcome.NOT_FAILURE)))
        assertNull(first.append(SetContinuation(17.0, 5, 0, SetOutcome.FAILURE)))
        val second = requireNotNull(first.append(SetContinuation(10.0, 5, 4, SetOutcome.FAILURE)))
        assertEquals(second, LiveAdvancedBout.decode(second.encode()))
        assertEquals(2, requireNotNull(second.completedDetails()).continuations.size)
        assertEquals(10, second.parentReps)
        assertEquals(1, first.continuations.size)
    }

    @Test fun restPauseRequiresSameLoadAndExplicitPositiveRest() {
        val pause = initial.copy(kind = AdvancedSetKind.REST_PAUSE)
        assertNull(pause.append(SetContinuation(20.0, 3, 0, SetOutcome.UNKNOWN)))
        assertNull(pause.append(SetContinuation(15.0, 3, 20, SetOutcome.UNKNOWN)))
        val next = requireNotNull(pause.append(SetContinuation(20.0, 3, 20, SetOutcome.UNKNOWN)))
        assertEquals(20, requireNotNull(next.completedDetails()).continuations.single().restSeconds)
    }

    @Test fun rejectsUnknownVersionsAndInvalidObservedFacts() {
        assertNull(LiveAdvancedBout.decode(initial.encode().replace("v1|", "v2|")))
        assertNull(LiveAdvancedBout.decode("v1|NaN|10|DROP|UNKNOWN|"))
        assertNull(LiveAdvancedBout.decode("v1|20|0|DROP|UNKNOWN|"))
        assertNull(LiveAdvancedBout.decode("v1|20|10|WORKING|UNKNOWN|"))
        assertNull(LiveAdvancedBout.decode("v1|20|10|DROP|UNKNOWN|15,0,0,UNKNOWN"))
        assertNull(initial.append(SetContinuation(15.0, 5, -1, SetOutcome.UNKNOWN)))
    }

    @Test fun sessionDraftRoundTripPreservesIdentityWithoutCompletingSet() {
        val target = com.apexfit.app.data.ActiveSet(1, 20.0, 10)
        val session = com.apexfit.app.data.ActiveSession("1", "Upper", exercises = mutableListOf(
            com.apexfit.app.data.ActiveExercise("curl", "Curl", "Biceps", mutableListOf(target))))
        val started = requireNotNull(LiveBoutDrafts.begin(session, "curl", 0, initial))
        val expected = requireNotNull(started.liveBout)
        val updated = requireNotNull(LiveBoutDrafts.append(started, expected,
            SetContinuation(15.0, 6, 0, SetOutcome.UNKNOWN)))
        val restored = ActiveWorkoutCodec.decode(com.google.gson.Gson().toJson(updated)).session
        assertEquals(session.sessionId, restored.sessionId)
        assertEquals(updated.liveBout, restored.liveBout)
        assertEquals(target, restored.exercises.single().sets.single())
        assertNull(LiveBoutDrafts.append(updated, expected, SetContinuation(10.0, 5, 0, SetOutcome.UNKNOWN)))
        assertNull(LiveBoutDrafts.discard(updated, expected))
        assertNull(requireNotNull(LiveBoutDrafts.discard(updated, requireNotNull(updated.liveBout))).liveBout)
        assertNull(LiveBoutDrafts.begin(session, "wrong", 0, initial))
        val invalid = updated.copy(liveBout = requireNotNull(updated.liveBout).copy(setIndex = 9))
        assertTrue(runCatching { ActiveWorkoutCodec.decode(com.google.gson.Gson().toJson(invalid)) }.isFailure)
        val older = session.copy(schemaVersion = 9)
        val migration = ActiveWorkoutCodec.decode(com.google.gson.Gson().toJson(older))
        assertTrue(migration.migrated)
        assertEquals(session.sessionId, migration.session.sessionId)
        assertNull(migration.session.liveBout)
    }

    @Test fun limitsContinuationsWithoutMutatingExistingDraft() {
        var draft = initial
        repeat(10) { draft = requireNotNull(draft.append(SetContinuation(19.0-it, 1, 0, SetOutcome.UNKNOWN))) }
        assertNull(draft.append(SetContinuation(9.0, 1, 0, SetOutcome.UNKNOWN)))
        assertEquals(10, draft.continuations.size)
        assertEquals(draft, LiveAdvancedBout.decode(draft.encode()))
    }
}
