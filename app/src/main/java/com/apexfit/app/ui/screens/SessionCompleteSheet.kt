package com.apexfit.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.apexfit.app.FitnessViewModel
import com.apexfit.app.SessionCommitResult
import com.apexfit.app.WorkoutExecutionViewModel
import com.apexfit.app.utils.RecordedLoadBasis
import com.apexfit.app.utils.TrainingFormat
import com.apexfit.app.ui.models.UiExerciseSet
import com.apexfit.app.ui.theme.ApexIcons
import com.apexfit.app.ui.theme.ApexColors
import com.apexfit.app.ui.theme.ApexTextStyles
import com.apexfit.app.utils.toDisplayWeight
import java.text.NumberFormat

@Composable
internal fun SessionCompleteSheet(
    receipt: SessionCommitResult,
    sessionSets: List<UiExerciseSet>,
    units: String,
    onDismiss: () -> Unit,
    initiallyShowDetails: Boolean = false
) {
    val workingSets = remember(sessionSets) { sessionSets.filter(::isReceiptWorkingSet) }
    val excludedWorkingSets = sessionSets.count { it.completed && !it.isWarmup && !isReceiptWorkingSet(it) }
    val names = remember(workingSets) { workingSets.associate { it.exerciseId to it.exerciseName } }
    val exerciseSummaries = remember(sessionSets) { summarizeCompletedExercises(sessionSets) }
    val totalRestSeconds = remember(sessionSets) { totalActualRestSeconds(sessionSets) }
    val verifiedRecords = receipt.verifiedRepRecords.orEmpty()
    val preview = LocalInspectionMode.current
    var reveal by rememberSaveable(receipt.sessionId) { mutableStateOf(preview && verifiedRecords.isNotEmpty()) }
    var showDetails by rememberSaveable(receipt.sessionId) { mutableStateOf(initiallyShowDetails) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(receipt.sessionId) {
        if (!preview && !reveal && verifiedRecords.isNotEmpty()) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            reveal = true
        }
    }
    val numberFormat = remember { NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 } }
    BackHandler(enabled = showDetails && !preview) { showDetails = false }
    Column(Modifier.fillMaxSize().background(ApexColors.Canvas).safeDrawingPadding().padding(20.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val title = if (showDetails) "Workout details" else if (receipt.isPartial) "Workout saved" else receipt.sessionType.takeIf { it.isNotBlank() }
                ?.let { "$it complete" } ?: "Workout complete"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconButton(
                    onClick = { if (showDetails) showDetails = false else onDismiss() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(painterResource(ApexIcons.ArrowLeft), contentDescription = "Back",
                        tint = ApexColors.TextPrimary)
                }
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineLarge,
                    color = ApexColors.TextPrimary
                )
            }
            val duration = if (receipt.durationMinutes > 0) "${receipt.durationMinutes} min · " else ""
            Text("$duration${receipt.setsCompleted} working sets · ${receiptWorkingReps(sessionSets)} working reps", color = ApexColors.TextSecondary)
            Text("Recorded rest ${formatReceiptDuration(totalRestSeconds)}", color = ApexColors.TextSecondary)
            if (excludedWorkingSets > 0) Text("$excludedWorkingSets completed set(s) excluded from working totals; review workout details.",
                style = MaterialTheme.typography.bodySmall, color = ApexColors.TextSecondary)
            if (receipt.reservedOccurrenceId != null) {
                val original = receipt.reservedOccurrenceId.split(':').getOrNull(1)
                val date = original?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
                val label = date?.let { com.apexfit.app.utils.DateTimeUtils.formatDateForDisplay(it) } ?: "original date"
                Text(when (receipt.reservationCredited) {
                    true -> if (receipt.isPartial) "Partial workout credited to $label." else "Scheduled workout credited to $label."
                    false -> "Workout saved. No reservation credit for $label. Review the Training calendar."
                    null -> "Workout saved. Reservation credit could not be confirmed. Review the Training calendar."
                }, color = ApexColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider(color = ApexColors.BorderSubtle)
            if (showDetails) {
                sessionSets.filter { it.completed }.groupBy { set ->
                    set.occurrenceIndex?.let { "occurrence:$it" } ?: "catalog:${set.exerciseId}"
                }.values.forEach { sets ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(sets.first().exerciseName, style = MaterialTheme.typography.titleMedium)
                        sets.forEach { set ->
                            val load = receiptLoadLabel(set, units, numberFormat)
                            val effort = if (set.rpe > 0) " · RPE ${set.rpe}" else ""
                            val warmup = if (set.isWarmup) " · Warm-up" else ""
                            val rest = " · Rest ${formatReceiptDuration(set.restTaken.toLong())}"
                            Text("$load × ${set.reps}$effort$warmup$rest", color = ApexColors.TextSecondary)
                            ReceiptContinuations(set, units, numberFormat)
                        }
                    }
                }
                if (sessionSets.none { it.completed }) Text("No completed sets to show.", color = ApexColors.TextSecondary)
            } else {
                AnimatedVisibility(visible = reveal, enter = fadeIn(tween(180))) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        val recordHeading = if (verifiedRecords.size == 1) "1 confirmed rep record" else "${verifiedRecords.size} confirmed rep records"
                        Text(recordHeading, style = MaterialTheme.typography.headlineMedium)
                        verifiedRecords.forEach { record ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(names[record.exerciseId]?.takeIf(String::isNotBlank) ?: "Exercise",
                                        style = MaterialTheme.typography.titleMedium)
                                    val basis = runCatching { RecordedLoadBasis.valueOf(record.basis).label }.getOrDefault("Load convention unknown")
                                    val format = runCatching { TrainingFormat.valueOf(record.trainingFormat).label }.getOrDefault("Format unknown")
                                    Text("$basis · ${record.setup} · $format", color = ApexColors.TextSecondary,
                                        style = MaterialTheme.typography.bodySmall)
                                    if (record.chronologyLimited) Text("Within-day order unknown",
                                        color = ApexColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("${numberFormat.format(record.loadKg.toDisplayWeight(units))} $units × ${record.reps}",
                                    style = ApexTextStyles.dataMedium)
                            }
                            HorizontalDivider(color = ApexColors.BorderSubtle)
                        }
                    }
                }
                if (receipt.verifiedRepRecords == null) {
                    Text("Record verification was unavailable for this saved workout.", color = ApexColors.TextSecondary)
                } else if (verifiedRecords.isEmpty()) {
                    Text("No confirmed rep records for this workout.", color = ApexColors.TextSecondary)
                }
                ExerciseReceiptSection(
                    summaries = exerciseSummaries,
                    units = units,
                    numberFormat = numberFormat
                )
            }
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(8.dp)) { Text("Done") }
        if (!showDetails) {
            OutlinedButton(onClick = { showDetails = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp),
                shape = RoundedCornerShape(8.dp)) { Text("View workout") }
        }
    }
}

@Composable
private fun ExerciseReceiptSection(
    summaries: List<ExerciseReceiptSummary>,
    units: String,
    numberFormat: NumberFormat
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Exercise summary", style = MaterialTheme.typography.titleLarge, color = ApexColors.TextPrimary)
        if (summaries.isEmpty()) {
            Text("No completed exercises to summarize.", color = ApexColors.TextSecondary)
            return@Column
        }

        summaries.forEachIndexed { exerciseIndex, summary ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        summary.exerciseName,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        color = ApexColors.TextPrimary
                    )
                    val setCount = summary.workingSets.size
                    val setLabel = when {
                        setCount == 1 -> "1 working set"
                        setCount > 1 -> "$setCount working sets"
                        else -> "Warm-up only"
                    }
                    Text(setLabel, color = ApexColors.TextSecondary)
                }

                if (summary.workingSets.isNotEmpty()) {
                    ReceiptSetLines(summary.workingSets, units, numberFormat, prefix = "Set")
                }

                if (summary.warmupSets.isNotEmpty()) {
                    Text(
                        "${summary.warmupSets.size} warm-up ${if (summary.warmupSets.size == 1) "set" else "sets"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ApexColors.TextTertiary
                    )
                    ReceiptSetLines(summary.warmupSets, units, numberFormat, prefix = "Warm-up")
                }

                Text(
                    "Rest ${formatReceiptDuration(summary.actualRestSeconds)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ApexColors.TextSecondary
                )
            }
            if (exerciseIndex < summaries.lastIndex) HorizontalDivider(color = ApexColors.BorderSubtle)
        }
    }
}

@Composable
private fun ReceiptSetLines(
    sets: List<UiExerciseSet>,
    units: String,
    numberFormat: NumberFormat,
    prefix: String
) {
    val firstWeight = sets.firstOrNull()?.let { com.apexfit.app.utils.AdvancedSets.parentKg(it.weight, it.weightUnit) } ?: 0.0
    val sameLoggedLoad = firstWeight > 0.0 && sets.all {
        it.advancedDetails == null && com.apexfit.app.utils.AdvancedSets.parentKg(it.weight, it.weightUnit)
            ?.let { kg -> kotlin.math.abs(kg - firstWeight) < 0.001 } == true
    }
    if (sameLoggedLoad) {
        val load = numberFormat.format(firstWeight.toDisplayWeight(units))
        Text(
            "$load $units × ${sets.joinToString(", ") { it.reps.toString() }} reps",
            color = ApexColors.TextSecondary
        )
    } else {
        sets.forEachIndexed { index, set ->
            val loadAndReps = if (set.weight > 0.0) {
                "${receiptLoadLabel(set, units, numberFormat)} × ${set.reps} reps"
            } else {
                "${set.reps} reps · load not logged"
            }
            Text("$prefix ${index + 1} · $loadAndReps", color = ApexColors.TextSecondary)
            ReceiptContinuations(set, units, numberFormat)
        }
    }
}

private fun receiptLoadLabel(set: UiExerciseSet, units: String, format: NumberFormat): String {
    val kg = com.apexfit.app.utils.AdvancedSets.parentKg(set.weight, set.weightUnit)
    return if (kg == null) "Load unavailable" else "${format.format(kg.toDisplayWeight(units))} $units"
}

@Composable
private fun ReceiptContinuations(set: UiExerciseSet, units: String, format: NumberFormat) {
    if (set.advancedDetails == null) return
    val details = com.apexfit.app.utils.AdvancedSets.details(set.weight, set.weightUnit, set.advancedDetails)
    if (details == null) {
        Text("Continuation details unavailable", color = ApexColors.TextSecondary)
        return
    }
    Text("${details.kind.name.replace('_', ' ')} · initial outcome ${details.outcome.name.lowercase()}",
        style = MaterialTheme.typography.bodySmall, color = ApexColors.TextSecondary)
    details.continuations.forEachIndexed { index, segment ->
        Text("Continuation ${index + 1} · ${format.format(segment.kg.toDisplayWeight(units))} $units × ${segment.reps} · ${segment.restSeconds}s preceding rest",
            style = MaterialTheme.typography.bodySmall, color = ApexColors.TextSecondary)
    }
}

@Composable
fun SessionCompleteOverlay(fitnessViewModel: FitnessViewModel, workoutExecutionViewModel: WorkoutExecutionViewModel) {
    val receipt by workoutExecutionViewModel.completedReceipt.collectAsStateWithLifecycle()
    val sessionSets by workoutExecutionViewModel.lastCompletedSessionSets.collectAsStateWithLifecycle()
    val units by fitnessViewModel.units.collectAsStateWithLifecycle()
    val result = receipt ?: return
    SessionCompleteSheet(result, sessionSets, units, onDismiss = workoutExecutionViewModel::dismissSessionComplete)
}
