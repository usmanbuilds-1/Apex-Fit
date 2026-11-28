package com.apexfit.app.utils

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serialize in-process sensitive snapshots, deletion and scheduled data processing. */
internal object LocalDataGate {
    private val mutex = Mutex()
    suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

    /** Capture at the action boundary, not when the queued coroutine eventually runs. */
    suspend fun <T> mutate(generation: Long, block: suspend () -> T): T = exclusive {
        check(permitsMutation(generation, LocalResetCoordinator.currentGeneration(), LocalResetCoordinator.access.value)) { "Local data changed; retry the action" }
        block()
    }

    internal fun permitsMutation(expected: Long, current: Long, access: ResetAccess): Boolean =
        expected == current && access == ResetAccess.READY

}
