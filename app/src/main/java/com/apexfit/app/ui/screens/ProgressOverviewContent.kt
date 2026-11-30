package com.apexfit.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexfit.app.data.MuscleRecoveryStatus
import com.apexfit.app.data.RichTrainingSession
import com.apexfit.app.ui.models.UiState
import com.apexfit.app.ui.models.UiWeightEntry
import com.apexfit.app.ui.theme.ApexColors
import com.apexfit.app.ui.theme.ApexIcons
import com.apexfit.app.ui.theme.ApexTextStyles
import com.apexfit.app.utils.BodyWeightHistory
import com.apexfit.app.utils.DateTimeUtils
import com.apexfit.app.utils.toDisplayWeight
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

internal val ProgressOverviewInset = 20.dp

@Composable
internal fun ProgressOverviewHeader(onOpenGoals: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(ApexColors.Canvas)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = ProgressOverviewInset).padding(top = 8.dp, bottom = 4.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Progress", Modifier.weight(1f).semantics { heading() },
                color = ApexColors.TextPrimary, style = MaterialTheme.typography.headlineMedium
            )
            onOpenGoals?.let { ProgressTextAction("Goals", it, primary = false) }
        }
        HorizontalDivider(color = ApexColors.BorderSubtle)
    }
}

@Composable
internal fun ProgressOverviewContent(
    weights: UiState<List<UiWeightEntry>>,
    sessions: List<RichTrainingSession>?,
    today: LocalDate,
    goal: String,
    units: String,
    weeklyTarget: Int,
    recovery: UiState<List<MuscleRecoveryStatus>>,
    onLogWeight: () -> Unit,
    onOpenRecords: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenMeasurements: () -> Unit,
    onOpenVolume: () -> Unit,
    onOpenRecovery: () -> Unit,
    onOpenFatigue: () -> Unit,
    onOpenStrength: (() -> Unit)? = null,
    onOpenCalendar: (() -> Unit)? = null,
    onOpenPhotos: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val rawHistory = (weights as? UiState.Success)?.data.orEmpty()
    val latest = remember(rawHistory) { rawHistory.maxWithOrNull(BodyWeightHistory.uiChronological) }
    val history = remember(rawHistory) {
        BodyWeightHistory.dailyUi(rawHistory).map { LocalDate.parse(it.date) to it.weight }
    }
    val week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val count = remember(sessions, week, today) {
        sessions?.count { it.completed && runCatching { LocalDate.parse(it.date) in week..today }.getOrDefault(false) }
    }
    val target = weeklyTarget.coerceIn(1, 6)
    val latestTraining = remember(recovery) {
        (recovery as? UiState.Success)?.data.orEmpty().mapNotNull { status ->
            runCatching { LocalDate.parse(status.lastTrainedDate) to status }.getOrNull()
        }.maxByOrNull { it.first }?.second
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.SpaceBetween) {
        Column {
            ProgressSectionHeading("Body", divided = false)
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val stateLabel = when {
                    weights is UiState.Loading -> "Loading weigh-ins…"
                    weights is UiState.Error -> "Weigh-ins couldn’t load."
                    history.isEmpty() -> "Log your first weight to start tracking."
                    else -> null
                }
                if (stateLabel != null) {
                    Text(
                        stateLabel, Modifier.weight(1f),
                        color = if (weights is UiState.Error) ApexColors.Alert else ApexColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        buildAnnotatedString {
                            append(String.format(Locale.getDefault(), "%.1f",
                                (latest?.weight ?: history.last().second).toDisplayWeight(units)))
                            withStyle(SpanStyle(color = ApexColors.TextSecondary, fontSize = 16.sp,
                                fontWeight = FontWeight.Medium)) { append(" $units") }
                        },
                        Modifier.weight(1f), color = ApexColors.TextPrimary, style = ApexTextStyles.dataXL
                    )
                }
                ProgressTextAction("Log weight", onLogWeight)
            }
            if (history.size >= 2) {
                val delta = history.last().second - history.first().second
                val days = ChronoUnit.DAYS.between(history.first().first, history.last().first).coerceAtLeast(1)
                val weeklyRate = (delta * 7.0 / days).toDisplayWeight(units)
                val rate = String.format(Locale.getDefault(), "%+.1f %s per week", weeklyRate, units)
                    .replace('-', '−')
                val goalLabel = goal.takeIf { it.isNotBlank() }?.let { " · Goal: ${it.lowercase(Locale.getDefault())}" }.orEmpty()
                Text(rate + goalLabel, color = ApexColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            if (history.size >= 3) {
                ProgressWeightChart(history, units)
            } else if (history.isNotEmpty()) {
                Text(
                    "Your chart appears after three dated weigh-ins.",
                    Modifier.padding(top = 8.dp, bottom = 10.dp),
                    color = ApexColors.TextSecondary, style = MaterialTheme.typography.bodyMedium
                )
            }
            HorizontalDivider(color = ApexColors.BorderSubtle)
            ProgressOverviewRow("Weight history & measurements", onOpenMeasurements)
            onOpenPhotos?.let { ProgressOverviewRow("Private progress photos", it) }
        }
        Column {
            ProgressSectionHeading("Strength")
            onOpenStrength?.let {
                ProgressOverviewRow(
                    "Records & trends",
                    it,
                    "Compare confirmed records by exercise, rep count and equipment setup."
                )
            }
            ProgressOverviewRow("Legacy record archive", onOpenRecords)
        }
        Column {
            ProgressSectionHeading("Training")
            ProgressOverviewRow("Workout history", onOpenHistory) {
                val label = when {
                    count == null -> "Loading workout history…"
                    sessions.isNullOrEmpty() -> "No completed workouts yet"
                    else -> "$count of $target sessions this week"
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label, Modifier.weight(1f, fill = false),
                        color = ApexColors.TextSecondary, style = MaterialTheme.typography.bodySmall
                    )
                    if (!sessions.isNullOrEmpty() && count != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(target) { index ->
                                Box(Modifier.size(6.dp).background(
                                    if (index < count) ApexColors.Primary else ApexColors.BorderSubtle, CircleShape
                                ))
                            }
                        }
                    }
                }
            }
            onOpenCalendar?.let { ProgressOverviewRow("Training calendar", it, "Weekly & monthly reports") }
            ProgressOverviewRow("Muscle volume", onOpenVolume)
            val muscleLabel = when (recovery) {
                UiState.Loading -> "Loading muscle training history…"
                is UiState.Error -> "Muscle training history couldn’t load."
                is UiState.Success -> latestTraining?.let {
                    "${it.muscleGroup} · last trained ${DateTimeUtils.formatDateForDisplay(it.lastTrainedDate)}"
                } ?: "No muscle training history yet"
            }
            ProgressOverviewRow("Muscle recovery", onOpenRecovery, muscleLabel)
            ProgressOverviewRow("Fatigue & deload", onOpenFatigue)
        }
    }
}

@Composable
private fun ProgressSectionHeading(label: String, divided: Boolean = true) {
    Text(
        label, Modifier.padding(bottom = 5.dp).semantics { heading() },
        color = ApexColors.TextPrimary, style = MaterialTheme.typography.titleLarge
    )
    if (divided) HorizontalDivider(color = ApexColors.BorderSubtle)
}

@Composable
private fun ProgressTextAction(label: String, onClick: () -> Unit, primary: Boolean = true) {
    Box(
        Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterEnd
    ) {
        Text(label, color = if (primary) ApexColors.Primary else ApexColors.TextSecondary,
            style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ProgressOverviewRow(label: String, onClick: () -> Unit, detail: String? = null) {
    ProgressOverviewRow(label, onClick) {
        if (detail != null) Text(detail, color = ApexColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ProgressOverviewRow(label: String, onClick: () -> Unit, detail: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = ApexColors.TextPrimary,
                fontWeight = FontWeight.SemiBold)
            detail()
        }
        Icon(painterResource(ApexIcons.ChevronRight), null, Modifier.size(18.dp), tint = ApexColors.TextSecondary)
    }
    HorizontalDivider(color = ApexColors.BorderSubtle)
}

@Composable
private fun ProgressWeightChart(history: List<Pair<LocalDate, Double>>, units: String) {
    val values = remember(history, units) { history.map { it.first to it.second.toDisplayWeight(units) } }
    val low = values.minOf { it.second }
    val high = values.maxOf { it.second }
    val minimum = floor(low * 2.0) / 2.0
    val step = (ceil((high - minimum) * 2.0) / 4.0).coerceAtLeast(0.5)
    val maximum = minimum + 2 * step
    val days = ChronoUnit.DAYS.between(values.first().first, values.last().first).coerceAtLeast(1)
    val delta = values.last().second - values.first().second
    val description = String.format(Locale.getDefault(),
        "Daily average weight: %+.1f %s across %d days", delta, units, days)
    val number = remember {
        NumberFormat.getNumberInstance().apply { minimumFractionDigits = 1; maximumFractionDigits = 2 }
    }
    val dateFormat = remember(values.first().first.year, values.last().first.year) {
        DateTimeFormatter.ofPattern(
            if (values.first().first.year == values.last().first.year) "MMM d" else "MMM yy", Locale.getDefault()
        )
    }
    val labelStyle = MaterialTheme.typography.labelSmall
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp)) {
        Text("Daily average · $units", color = ApexColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Column(Modifier.padding(end = 8.dp)) {
                Column(Modifier.height(160.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    listOf(maximum, minimum + step, minimum).forEach { value ->
                        Text(number.format(value), color = ApexColors.TextSecondary, style = labelStyle)
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Canvas(Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = description }) {
                    val inset = 7.dp.toPx()
                    val plotHeight = size.height - 2 * inset
                    fun y(fraction: Double) = inset + (plotHeight * fraction).toFloat()
                    repeat(3) { index ->
                        drawLine(ApexColors.BorderSubtle, Offset(0f, y(index / 2.0)), Offset(size.width, y(index / 2.0)))
                    }
                    var previous: Offset? = null
                    for ((date, value) in values) {
                        val x = ChronoUnit.DAYS.between(values.first().first, date).toFloat() / days
                        val point = Offset(x * size.width, y((maximum - value) / (maximum - minimum)))
                        previous?.let { drawLine(ApexColors.Primary, it, point, strokeWidth = 2.dp.toPx()) }
                        previous = point
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    val start = values.first().first
                    val end = values.last().first
                    val labels = if (days >= 6 && start.year == end.year) listOf(start, start.plusDays(days / 2), end)
                        else listOf(start, end)
                    labels.forEach { date ->
                        Text(date.format(dateFormat), color = ApexColors.TextSecondary, style = labelStyle)
                    }
                }
            }
        }
    }
}
