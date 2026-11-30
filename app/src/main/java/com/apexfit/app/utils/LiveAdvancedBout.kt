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
