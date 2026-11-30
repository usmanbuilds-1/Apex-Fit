package com.apexfit.app.utils

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundMutationGateTest {
    @Test fun oldGenerationNeverBecomesValidAgainAfterReset() {
        assertTrue(LocalDataGate.permitsMutation(0, 0, ResetAccess.READY))
        assertFalse(LocalDataGate.permitsMutation(0, 1, ResetAccess.READY))
        assertTrue(LocalDataGate.permitsMutation(1, 1, ResetAccess.READY))
        for (state in listOf(ResetAccess.CHECKING, ResetAccess.RESETTING, ResetAccess.FAILED)) {
            assertFalse(LocalDataGate.permitsMutation(1, 1, state))
        }
    }

    @Test fun queuedMutationCannotExecuteAcrossGenerationChange() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var generation = 0L
        var oldActionRan = false
        var newActionRan = false
        val reset = launch {
            LocalDataGate.exclusive {
                entered.complete(Unit)
                release.await()
                generation++
            }
        }
        entered.await()
        val captured = generation
        val queued = launch {
            LocalDataGate.exclusive {
                if (LocalDataGate.permitsMutation(captured, generation, ResetAccess.READY)) oldActionRan = true
            }
        }
        runCurrent()
        assertFalse(oldActionRan)
        release.complete(Unit)
        reset.join()
        queued.join()
        assertFalse(oldActionRan)
        LocalDataGate.exclusive {
            if (LocalDataGate.permitsMutation(generation, generation, ResetAccess.READY)) newActionRan = true
        }
        assertTrue(newActionRan)
    }

    @Test fun productionMutationRejectsMismatchedGenerationWithoutRunningBlock() = runTest {
        var ran = false
        val stale = LocalResetCoordinator.currentGeneration() - 1
        val result = runCatching { LocalDataGate.mutate(stale) { ran = true } }
        assertTrue(result.isFailure)
        assertFalse(ran)
    }
}
