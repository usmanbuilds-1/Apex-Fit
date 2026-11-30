package com.apexfit.app.utils

import org.junit.Assert.*
import org.junit.Test

class ReadinessEngineTest {
    @Test
    fun p90CapacityUsesInterpolationInsteadOfFlooringSmallSamples() {
        val values = listOf(100.0, 110.0, 120.0)
        assertEquals(118.0, interpolatedPercentile(values, 0.90), 0.0001)
        assertEquals(118.0, MuscleReadinessCalculator.userCapacity(values), 0.0001)
    }

    @Test
    fun workloadRatioDoesNotDetermineReadinessScore() {
        fun score(acute: Double) = ReadinessFinal.calculate(
            totalCompletedSessions = 5,
            todaysMuscleGroups = emptyList(),
            muscleFatigueHistory = emptyMap(),
            muscleSessionHistory = emptyMap(),
            systemicHistory = emptyList(),
            systemicCapacity = 1500.0,
            nutritionScore = 80,
            acuteLoad = acute,
            chronicLoad = 100.0
        ).overallPercent
        assertEquals(score(100.0), score(200.0))
    }

    @Test
    fun unusuallyLargeTrainingLoadDoesNotBecomeAnInjuryPrediction() {
        val muscles = listOf("Chest", "Back", "Quads", "Hamstrings", "Glutes", "Shoulders")
        val sessions = muscles.mapIndexed { index, muscle ->
            com.apexfit.app.data.RichTrainingSession(
                date = getDateDaysAgo(index),
                sessionType = "Training",
                completed = true,
                exercises = listOf(
                    com.apexfit.app.data.ExerciseLog(
                        id = "exercise-$index",
                        name = "Exercise $index",
                        muscleGroup = muscle,
                        sets = List(30) {
                            com.apexfit.app.data.ExerciseSet(
                                weight = 1_000.0,
                                reps = 100,
                                rpe = 7,
                                isWarmup = false,
                                completed = true
                            )
                        }
                    )
                )
            )
        }

        assertTrue(AlgorithmEngine.detectTrainingPatternSignals(sessions).isEmpty())
    }


    @Test
    fun readinessMatchesTrainingHistoryAcrossMuscleAliases() {
        val workout = com.apexfit.app.data.RichTrainingSession(
            date = getCurrentDate(), sessionType = "Pull", completed = true,
            exercises = listOf(com.apexfit.app.data.ExerciseLog(
                id = "row", name = "Row", muscleGroup = "Back",
                sets = listOf(com.apexfit.app.data.ExerciseSet(50.0, 10, 8, false, true))
            ))
        )
        fun score(muscle: String) = ReadinessFinal.buildReadinessInputs(
            completedSessions = listOf(workout),
            todayExercises = listOf(com.apexfit.app.data.PlanExercise(
                planSessionId = 1, name = "Row", muscleGroup = muscle,
                sets = 3, repsMin = 8, repsMax = 12, weight = 50.0,
                restSeconds = 120, notes = ""
            )),
            nutritionLog = emptyList(),
            targets = com.apexfit.app.data.NutritionTargets(2000, 120, 200, 60)
        ).muscleDetails.single().readinessPercent

        assertEquals(score("Back"), score("Lats"))
        assertTrue("Training history should reduce estimated readiness", score("Back") < 100)
    }

    @Test
    fun secondaryMusclesBuildTheirOwnCapacityHistory() {
        val sessions = (0..2).map { daysAgo ->
            com.apexfit.app.data.RichTrainingSession(
                date = getDateDaysAgo(daysAgo),
                sessionType = "Push",
                completed = true,
                exercises = listOf(
                    com.apexfit.app.data.ExerciseLog(
                        id = "bench",
                        name = "Bench Press",
                        muscleGroup = "Chest",
                        secondaryMuscles = listOf("Triceps"),
                        sets = listOf(
                            com.apexfit.app.data.ExerciseSet(50.0, 10, 8, false, true)
                        )
                    )
                )
            )
        }

        val result = ReadinessFinal.buildReadinessInputs(
            completedSessions = sessions,
            todayExercises = listOf(
                com.apexfit.app.data.PlanExercise(
                    planSessionId = 1,
                    exerciseId = "triceps-extension",
                    name = "Triceps Extension",
                    muscleGroup = "Triceps",
                    sets = 3,
                    repsMin = 8,
                    repsMax = 12,
                    weight = 10.0,
                    restSeconds = 90,
                    notes = ""
                )
            ),
            nutritionLog = emptyList(),
            targets = com.apexfit.app.data.NutritionTargets(2000, 120, 200, 60)
        )

        val triceps = result.muscleDetails.single()
        assertEquals(3, triceps.dataPoints)
        assertEquals("limited", triceps.confidence)
    }

    @Test
    fun testReadinessFinalCalculate_coldStart() {
        val res = ReadinessFinal.calculate(
            totalCompletedSessions = 2, // Cold start < 3
            todaysMuscleGroups = listOf("chest"),
            muscleFatigueHistory = emptyMap(),
            muscleSessionHistory = emptyMap(),
            systemicHistory = emptyList(),
            systemicCapacity = 1500.0,
            nutritionScore = 80,
            acuteLoad = 0.0,
            chronicLoad = 0.0
        )
        // Check overriding logic for cold start
        assertEquals("Building Baseline", res.label)
        assertEquals("limited - building baseline", res.dataConfidence)
    }

    @Test
    fun testReadinessFinalCalculate_normalCase() {
        val res = ReadinessFinal.calculate(
            totalCompletedSessions = 10,
            todaysMuscleGroups = listOf("chest"),
            muscleFatigueHistory = mapOf("chest" to listOf(MuscleFatigueSnapshot("chest", 1.0, 100.0))),
            muscleSessionHistory = mapOf("chest" to listOf(100.0, 120.0, 110.0)),
            systemicHistory = listOf(SystemicFatigueCalculator.SystemicSnapshot(1.0, 200.0)),
            systemicCapacity = 1500.0,
            nutritionScore = 90,
            acuteLoad = 1.0,
            chronicLoad = 1.0
        )
        assertNotEquals("Building Baseline", res.label)
        assertTrue(res.overallPercent in 0..100)
        assertEquals("limited - some muscles lack history", res.dataConfidence)
    }

    @Test
    fun readinessDoesNotProduceAnEstimateForUntrainedScheduledMuscles() {
        val result = ReadinessFinal.calculate(
            totalCompletedSessions = 10,
            todaysMuscleGroups = listOf("chest"),
            muscleFatigueHistory = emptyMap(),
            muscleSessionHistory = emptyMap(),
            systemicHistory = emptyList(),
            systemicCapacity = 1500.0,
            nutritionScore = 100,
            acuteLoad = 0.0,
            chronicLoad = 0.0
        )
        assertEquals("Building Baseline", result.label)
        assertNull(result.finalScore)
    }

    @Test
    fun testReadinessFinalCalculate_boundary_noFatigue() {
        val res = ReadinessFinal.calculate(
            totalCompletedSessions = 10,
            todaysMuscleGroups = emptyList(),
            muscleFatigueHistory = emptyMap(),
            muscleSessionHistory = emptyMap(),
            systemicHistory = emptyList(),
            systemicCapacity = 1500.0,
            nutritionScore = 100,
            acuteLoad = 0.0,
            chronicLoad = 0.0
        )
        assertNull(res.finalScore)
        assertEquals("Building Baseline", res.label)
    }
    @Test
    fun nutritionLoggingDoesNotDetermineTrainingLoadIndex() {
        fun result(nutrition: Int?) = ReadinessFinal.calculate(
            totalCompletedSessions = 5,
            todaysMuscleGroups = listOf("chest"),
            muscleFatigueHistory = mapOf("chest" to listOf(MuscleFatigueSnapshot("chest", 1.0, 100.0))),
            muscleSessionHistory = mapOf("chest" to listOf(100.0, 120.0, 110.0)),
            systemicHistory = listOf(SystemicFatigueCalculator.SystemicSnapshot(1.0, 200.0)),
            systemicCapacity = 1500.0,
            nutritionScore = nutrition,
            acuteLoad = 0.0, chronicLoad = 0.0
        )
        assertEquals(result(null).finalScore, result(0).finalScore)
        assertEquals(result(null).finalScore, result(100).finalScore)
        assertNotNull(result(null).finalScore)
    }

    @Test
    fun unknownScheduledMuscleDoesNotCreateOptimisticScore() {
        val result = ReadinessFinal.calculate(
            totalCompletedSessions = 5,
            todaysMuscleGroups = listOf("chest", "back"),
            muscleFatigueHistory = mapOf("chest" to listOf(MuscleFatigueSnapshot("chest", 1.0, 100.0))),
            muscleSessionHistory = mapOf("chest" to listOf(100.0, 120.0, 110.0)),
            systemicHistory = listOf(SystemicFatigueCalculator.SystemicSnapshot(1.0, 200.0)),
            systemicCapacity = 1500.0,
            nutritionScore = null, acuteLoad = 0.0, chronicLoad = 0.0
        )
        assertNull(result.finalScore)
    }

    @Test
    fun invalidRecoveryConstantUsesDefault() {
        assertEquals(MuscleRecoveryData.tauFor("Chest"), MuscleRecoveryData.tauFor("Chest", 0.0), 0.0)
        assertEquals(MuscleRecoveryData.tauFor("Chest"), MuscleRecoveryData.tauFor("Chest", Double.NaN), 0.0)
    }


    @Test fun extendedWorkDoesNotProduceUnsupportedRecoveryEstimate() {
        val initial = com.apexfit.app.data.ExerciseSet(weight = 20.0, reps = 10, rpe = 8, completed = true)
        val details = AdvancedSetDetails(AdvancedSetKind.REST_PAUSE, SetOutcome.UNKNOWN,
            listOf(SetContinuation(20.0, 3, 20, SetOutcome.UNKNOWN)))
        val extended = initial.copy(advancedDetails = AdvancedSets.encode(20.0, details))
        val sessions = (0..3).map { day ->
            com.apexfit.app.data.RichTrainingSession(date = getDateDaysAgo(day),
                sessionType = "Upper", completed = true,
                exercises = listOf(com.apexfit.app.data.ExerciseLog("curl", "Curl", "Biceps", listOf(initial))))
        }
        fun score(set: com.apexfit.app.data.ExerciseSet) = ReadinessFinal.buildReadinessInputs(
            completedSessions = sessions + com.apexfit.app.data.RichTrainingSession(date = getCurrentDate(),
                sessionType = "Partial", completed = false, savedPartial = true,
                exercises = listOf(com.apexfit.app.data.ExerciseLog("curl", "Curl", "Biceps", listOf(set)))),
            nutritionLog = emptyList(), bodyWeightKg = 70.0, calorieTarget = 2000)
        assertNotNull(score(initial).finalScore)
        assertNull(score(extended).finalScore)
        assertEquals("limited - advanced workload not modelled", score(extended).dataConfidence)
        assertNull(score(extended.copy(advancedDetails = "invalid")).finalScore)
    }
}
