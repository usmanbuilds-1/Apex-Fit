package com.apexfit.app.utils

/**
 * Observed work within one unfinished parent bout. No continuation is an
 * independent working set, and no unobserved rest or repetitions are inferred.
 * This is a draft value, not a completed set or a timer checkpoint.
 */
internal data class LiveAdvancedBout(
    val parentKg: Double,
    val parentReps: Int,
    val kind: AdvancedSetKind,
    val outcome: SetOutcome,
    val continuations: List<SetContinuation> = emptyList()
) {
    fun valid(): Boolean {
        if (!parentKg.isFinite() || parentKg < 0 || parentReps !in 1..1000 ||
            kind == AdvancedSetKind.WORKING) return false
        return continuations.isEmpty() ||
            AdvancedSets.valid(parentKg, AdvancedSetDetails(kind, outcome, continuations))
    }

    fun append(segment: SetContinuation): LiveAdvancedBout? {
        if (!valid()) return null
        return copy(continuations = continuations + segment).takeIf { it.valid() }
    }

    /** An initial set without continuations can be explicitly finished as a straight set. */
    fun completedDetails(): AdvancedSetDetails? {
        if (!valid()) return null
        val result = AdvancedSetDetails(
            if (continuations.isEmpty()) AdvancedSetKind.WORKING else kind,
            outcome, continuations.toList())
        return result.takeIf { AdvancedSets.valid(parentKg, it) }
    }

    /** Versioned draft representation, independent of the completed-set payload. */
    fun encode(): String {
        require(valid())
        return listOf("v1", parentKg.toString(), parentReps.toString(), kind.name, outcome.name,
            continuations.joinToString(";") { "${it.kg},${it.reps},${it.restSeconds},${it.outcome.name}" })
            .joinToString("|")
    }

    companion object {
        fun decode(raw: String?): LiveAdvancedBout? = raw?.let {
            runCatching {
                require(it.length <= 4096)
                val parts = it.split('|')
                require(parts.size == 6 && parts[0] == "v1")
                val rows = if (parts[5].isEmpty()) emptyList() else parts[5].split(';').map { row ->
                    val cells = row.split(',')
                    require(cells.size == 4)
                    SetContinuation(cells[0].toDouble(), cells[1].toInt(), cells[2].toInt(),
                        SetOutcome.valueOf(cells[3]))
                }
                LiveAdvancedBout(parts[1].toDouble(), parts[2].toInt(),
                    AdvancedSetKind.valueOf(parts[3]), SetOutcome.valueOf(parts[4]), rows)
                    .also { draft -> require(draft.valid()) }
            }.getOrNull()
        }
    }
}

/** Pure state transitions for the session-local draft. Caller must durably save before publishing. */
internal object LiveBoutDrafts {
    fun valid(session: com.apexfit.app.data.ActiveSession): Boolean {
        val draft = session.liveBout ?: return true
        return runCatching {
            if (CircuitExecution.hasGroups(session) || session.restCheckpoint != null) return false
            val exercise = session.exercises.getOrNull(WorkoutResumeState.cursor(session)) ?: return false
            if (exercise.executionKey != draft.exerciseKey ||
                draft.setIndex != exercise.sets.indexOfFirst { !it.completed && !it.isWarmup }) return false
            val target = exercise.sets.getOrNull(draft.setIndex) ?: return false
            !target.completed && !target.isWarmup && target.advancedDetails == null &&
                target.setObservation == null && LiveAdvancedBout.decode(draft.payload) != null
        }.getOrDefault(false)
    }

    fun begin(session: com.apexfit.app.data.ActiveSession, exerciseKey: String, setIndex: Int,
              initial: LiveAdvancedBout): com.apexfit.app.data.ActiveSession? {
        if (session.liveBout != null || !initial.valid() || initial.continuations.isNotEmpty()) return null
        return session.copy(liveBout = com.apexfit.app.data.ActiveBoutDraft(exerciseKey, setIndex, initial.encode()))
            .takeIf(::valid)
    }

    fun append(session: com.apexfit.app.data.ActiveSession, expected: com.apexfit.app.data.ActiveBoutDraft,
               segment: SetContinuation): com.apexfit.app.data.ActiveSession? {
        if (session.liveBout != expected || !valid(session)) return null
        val next = LiveAdvancedBout.decode(expected.payload)?.append(segment) ?: return null
        return session.copy(liveBout = expected.copy(payload = next.encode())).takeIf(::valid)
    }

    fun discard(session: com.apexfit.app.data.ActiveSession,
                expected: com.apexfit.app.data.ActiveBoutDraft): com.apexfit.app.data.ActiveSession? =
        if (session.liveBout == expected && valid(session)) session.copy(liveBout = null) else null
}
