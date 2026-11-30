
package com.apexfit.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.apexfit.app.data.NutritionTargets
import com.apexfit.app.data.RichTrainingSession
import com.apexfit.app.ui.models.UiSessionReadiness
import com.apexfit.app.ui.models.UiWeightEntry
import com.apexfit.app.ui.theme.ApexFitTheme
import com.apexfit.app.utils.SessionHeroCategory
import com.apexfit.app.ui.models.toUi
import com.apexfit.app.utils.ReadinessScore
import com.apexfit.app.utils.MuscleReadinessDetail

@PreviewTest
@Preview(widthDp = 390, heightDp = 1086, locale = "en-US")
@Composable
fun TodayScheduledPull() {
    RenderToday(SessionHeroCategory.UPPER_PULL, "Upper Body A")
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US")
@Composable
fun TodayRecoveryWithNoHistory() {
    RenderToday(SessionHeroCategory.RECOVERY)
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US", fontScale = 1.3f)
@Composable
fun TodayResumeWithoutMatchingPhoto() {
    RenderToday(SessionHeroCategory.UPPER_PUSH, "Push", inProgress = true)
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US")
@Composable
fun TodayScheduledLower() {
    RenderToday(SessionHeroCategory.LOWER_QUAD, "Lower Body A")
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US")
@Composable
fun TodayScheduledAccessoryWithoutUnrelatedPhoto() {
    RenderToday(SessionHeroCategory.UPPER_ACCESSORY, "Arms & Shoulders")
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US")
@Composable
fun TodayScheduledPosteriorWithoutUnrelatedPhoto() {
    RenderToday(SessionHeroCategory.LOWER_POSTERIOR, "Posterior Chain")
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US")
@Composable
fun TodayScheduledFullBodyWithoutUnrelatedPhoto() {
    RenderToday(SessionHeroCategory.FULL_BODY, "Full Body")
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US")
@Composable
fun TodayScheduledGenericStrengthWithoutUnrelatedPhoto() {
    RenderToday(SessionHeroCategory.GENERIC_STRENGTH, "Custom Session")
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US", fontScale = 1.3f)
@Composable
fun TodayReadinessExplanation() {
    ApexFitTheme {
        Box(Modifier.fillMaxSize()) {
            TodayReadinessExplanationDialog(
                ReadinessScore(
                    overallPercent = 82, label = "Lower estimated load", colorHex = "#7192D3",
                    recommendation = "Check your energy, soreness and warm-up performance before choosing today's effort.",
                    muscleDetails = listOf(MuscleReadinessDetail("Chest", 75, 4, "limited")),
                    systemicReadiness = 76, nutritionScore = null, sleepScore = null,
                    acrModifier = 1.0, dataConfidence = "limited - some muscles lack history"
                ).toUi()
            ) {}
        }
    }
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US", fontScale = 1.3f)
@Composable
fun TodayReadinessBaselineExplanation() {
    ApexFitTheme {
        Box(Modifier.fillMaxSize()) {
            TodayReadinessExplanationDialog(readiness = null) {}
        }
    }
}

@PreviewTest
@Preview(widthDp = 360, heightDp = 800, locale = "en-US", fontScale = 1.3f)
@Composable
fun TodayAdvancedReadinessUnavailable() {
    ApexFitTheme {
        Box(Modifier.fillMaxSize()) {
            TodayReadinessExplanationDialog(
                ReadinessScore(overallPercent = 90, label = "Readiness estimate unavailable",
                    colorHex = "#7192D3",
                    recommendation = "Recent extended-set workload is not covered by this readiness model. Use soreness, energy and warm-up performance to choose your effort.",
                    muscleDetails = listOf(MuscleReadinessDetail("Chest", 90, 5, "full")),
                    systemicReadiness = 90, nutritionScore = null, sleepScore = null,
                    acrModifier = 1.0, dataConfidence = "limited - advanced workload not modelled",
                    finalScore = null).toUi()
            ) {}
        }
    }
}

@PreviewTest
@Preview(widthDp = 390, heightDp = 844, locale = "en-US", fontScale = 1.3f)
@Composable
fun TodayWorkoutDurationExplanation() {
    ApexFitTheme {
        Box(Modifier.fillMaxSize()) {
            WorkoutDurationExplanationDialog(estimatedMinutes = 54) {}
        }
    }
}

@Composable
private fun RenderToday(
    category: SessionHeroCategory,
    session: String? = null,
    inProgress: Boolean = false
) {
    val hasSchedule = session != null
    val focus = when (category) {
        SessionHeroCategory.UPPER_PULL -> "Chest · Back · Shoulders"
        SessionHeroCategory.UPPER_PUSH -> "Chest · Triceps"
        SessionHeroCategory.UPPER_ACCESSORY -> "Shoulders · Arms"
        SessionHeroCategory.LOWER_QUAD -> "Quads · Glutes"
        SessionHeroCategory.LOWER_POSTERIOR -> "Hamstrings · Glutes"
        SessionHeroCategory.FULL_BODY -> "Full body"
        SessionHeroCategory.GENERIC_STRENGTH -> "Strength"
        else -> ""
    }
    ApexFitTheme {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                TodayContent(
                    heroCategory = category,
                    todayDate = "2025-11-14",
                    sessionLabel = session,
                    sessionFocus = focus,
                    scheduledExerciseCount = if (hasSchedule) 5 else 0,
                    weeklySessionTarget = if (hasSchedule) 4 else 0,
                    hasActiveSession = inProgress,
                    estimatedWorkoutDuration = if (hasSchedule) 54 else 0,
                    readiness = if (hasSchedule) UiSessionReadiness(
                    score = 82, label = "Lower estimated load", colorHex = "#7192D3",
                        prediction = "A training-history estimate, not a measurement of recovery.",
                        recommendation = "Consider your energy, sleep, and soreness when choosing today’s effort."
                    ) else null,
                    loggedCalories = if (hasSchedule) 2140 else 0,
                    loggedProtein = if (hasSchedule) 142 else 0,
                    loggedCarbs = if (hasSchedule) 195 else 0,
                    loggedFat = if (hasSchedule) 52 else 0,
                    macroTargets = if (hasSchedule) NutritionTargets(2450, 180, 250, 70) else null,
                    weightEntries = if (hasSchedule) listOf(
                        UiWeightEntry(weight = 78.7, date = "2025-11-10"),
                        UiWeightEntry(weight = 78.4, date = "2025-11-14")
                    ) else emptyList(),
                    completedSessions = if (hasSchedule) listOf(
                        RichTrainingSession("2025-11-13", "Lower Body B", true, durationMinutes = 48),
                        RichTrainingSession("2025-10-21", "Upper Body B", true, durationMinutes = 45)
                    ) else emptyList(),
                    completedSessionsThisWeek = if (hasSchedule) 1 else 0,
                    onOpenSettings = {},
                    onNutrition = {},
                    onProgress = {},
                    onStartWorkout = {}
                )
            }
            BottomNavBar(activeTab = 0, onTabSelected = {})
        }
    }
}
