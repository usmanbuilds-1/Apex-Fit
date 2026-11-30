package com.apexfit.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import kotlinx.coroutines.delay
import com.apexfit.app.data.ActiveBoutDraft
import com.apexfit.app.data.ActiveSet
import com.apexfit.app.utils.*

private fun displayLoad(kg: Double, unit: String): Double =
    if (unit.lowercase(java.util.Locale.ROOT) in setOf("lb", "lbs")) kg * AppConstants.KG_TO_LBS else kg

@Composable
internal fun LiveBoutStartDialog(set: ActiveSet, saving: Boolean, error: String?,
    onDismiss: () -> Unit, onStart: (LiveAdvancedBout) -> Unit) {
    var kind by remember { mutableStateOf(AdvancedSetKind.DROP) }
    var load by remember { mutableStateOf(set.weight.toString()) }
    var reps by remember { mutableStateOf(set.reps.toString()) }
    var outcome by remember { mutableStateOf(SetOutcome.UNKNOWN) }
    val initial = load.toDoubleOrNull()?.let { AdvancedSets.parentKg(it, set.weightUnit) }?.let { kg ->
        reps.toIntOrNull()?.let { LiveAdvancedBout(kg, it, kind, outcome) }
    }?.takeIf { it.valid() }
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Record initial segment") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter the work you just completed. Your bout stays open for continuations.")
                Row {
                    FilterChip(selected = kind == AdvancedSetKind.DROP, onClick = { kind = AdvancedSetKind.DROP },
                        label = { Text("Drop set") }, enabled = !saving)
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = kind == AdvancedSetKind.REST_PAUSE, onClick = { kind = AdvancedSetKind.REST_PAUSE },
                        label = { Text("Rest-pause") }, enabled = !saving)
                }
                OutlinedTextField(load, { load = it.take(20) }, label = { Text("Actual load (${set.weightUnit})") }, enabled = !saving, singleLine = true)
                OutlinedTextField(reps, { reps = it.take(4) }, label = { Text("Completed reps") }, enabled = !saving, singleLine = true)
                LiveOutcomeChoices(outcome, !saving) { outcome = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = {
            TextButton(enabled = initial != null && !saving, onClick = { initial?.let(onStart) }) {
                Text(if (saving) "Saving…" else "Save initial segment")
            }
        }, dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun LiveBoutProgressDialog(draft: ActiveBoutDraft, unit: String, saving: Boolean, error: String?,
    onAppend: (SetContinuation) -> Unit, onFinish: () -> Unit, onDiscard: () -> Unit) {
    val bout = remember(draft.payload) { LiveAdvancedBout.decode(draft.payload) } ?: return
    var load by remember(draft.payload) {
        mutableStateOf(if (bout.kind == AdvancedSetKind.REST_PAUSE) displayLoad(bout.parentKg, unit).toString() else "")
    }
    var reps by remember(draft.payload) { mutableStateOf("") }
    var rest by remember(draft.payload) { mutableStateOf("") }
    // Deliberately not saveable: after process/activity loss, rest is unknown.
    var restStart by remember(draft.payload) { mutableStateOf<Long?>(null) }
    var restNow by remember(draft.payload) { mutableLongStateOf(0L) }
    var restClockError by remember(draft.payload) { mutableStateOf(false) }
    LaunchedEffect(restStart) {
        while (restStart != null) {
            restNow = SystemClock.elapsedRealtime()
            delay(200)
        }
    }
    val running = restStart != null
    val observed = restStart?.let { ContinuationRestClock.elapsedSeconds(it, restNow) }
    var outcome by remember(draft.payload) { mutableStateOf(SetOutcome.UNKNOWN) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val kg = load.toDoubleOrNull()?.let { AdvancedSets.parentKg(it, unit) }
    val segment = if (!running && kg != null && reps.toIntOrNull() != null && rest.toIntOrNull() != null)
        SetContinuation(kg, reps.toInt(), rest.toInt(), outcome).takeIf { bout.append(it) != null } else null
    AlertDialog(onDismissRequest = {}, title = { Text(if (bout.kind == AdvancedSetKind.DROP) "Drop set in progress" else "Rest-pause in progress") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saved segments · ${1 + bout.continuations.size}")
                Text("Initial: ${displayLoad(bout.parentKg, unit)} $unit × ${bout.parentReps}")
                bout.continuations.forEachIndexed { index, item ->
                    Text("${index + 1}. ${displayLoad(item.kg, unit)} $unit × ${item.reps} · ${item.restSeconds}s rest")
                }
                HorizontalDivider()
                if (bout.continuations.size < 10) {
                    Text("Rest between segments", style = MaterialTheme.typography.titleSmall)
                    if (running) {
                        val elapsed = observed
                        Text(if (elapsed == null) "Rest exceeds supported interval" else
                            "${elapsed / 60}:${(elapsed % 60).toString().padStart(2, '0')}",
                            style = MaterialTheme.typography.headlineMedium)
                        Button(enabled = !saving, onClick = {
                            val seconds = restStart?.let { ContinuationRestClock.elapsedSeconds(it, SystemClock.elapsedRealtime()) }
                            restStart = null
                            rest = seconds?.toString().orEmpty()
                            restClockError = seconds == null
                        }) { Text("Stop rest · start lifting") }
                    } else {
                        OutlinedButton(enabled = !saving, onClick = {
                            rest = ""
                            restClockError = false
                            val now = SystemClock.elapsedRealtime()
                            restNow = now
                            restStart = now
                        }) { Text("Start rest timer") }
                    }
                    Text("Start after completing a segment and stop before lifting. If interrupted, enter actual rest manually.",
                        style = MaterialTheme.typography.bodySmall)
                    if (restClockError) Text("Rest could not be measured. Enter actual seconds.",
                        color = MaterialTheme.colorScheme.error)
                    Text("Record next completed continuation")
                    OutlinedTextField(load, { load = it.take(20) }, label = { Text("Actual load ($unit)") }, enabled = !saving, singleLine = true)
                    OutlinedTextField(reps, { reps = it.take(4) }, label = { Text("Completed reps") }, enabled = !saving, singleLine = true)
                    OutlinedTextField(rest, { rest = it.take(4) }, label = { Text("Actual preceding rest (seconds)") }, enabled = !saving && !running, singleLine = true)
                    LiveOutcomeChoices(outcome, !saving) { outcome = it }
                    Text(if (bout.kind == AdvancedSetKind.DROP) "Use a lower load than the preceding segment." else "Use the same load and record positive rest.")
                    Button(enabled = segment != null && !saving, onClick = { segment?.let(onAppend) }) { Text("Save continuation") }
                }
                Text("Finish records one working set. Unsaved input will not be counted.", style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(enabled = !saving, onClick = { confirmDiscard = true }) { Text("Discard unfinished bout") }
            }
        }, confirmButton = {
            TextButton(enabled = !saving && !running, onClick = onFinish) { Text(if (saving) "Saving…" else "Finish bout") }
        })
    if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false },
        title = { Text("Discard recorded segments?") },
        text = { Text("This removes this unfinished bout only. It will not count toward your workout.") },
        confirmButton = { TextButton(enabled = !saving, onClick = { confirmDiscard = false; onDiscard() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep bout") } })
}

@Composable
private fun LiveOutcomeChoices(value: SetOutcome, enabled: Boolean, onChange: (SetOutcome) -> Unit) {
    SetOutcome.entries.forEach { option ->
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            RadioButton(selected = value == option, onClick = { onChange(option) }, enabled = enabled)
            Text(when (option) {
                SetOutcome.FAILURE -> "Reached failure"
                SetOutcome.NOT_FAILURE -> "Stopped before failure"
                SetOutcome.UNKNOWN -> "Failure status unknown"
            })
        }
    }
}
