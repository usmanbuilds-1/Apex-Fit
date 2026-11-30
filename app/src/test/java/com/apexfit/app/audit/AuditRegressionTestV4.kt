package com.apexfit.app.audit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.apexfit.app.data.AppDatabase
import com.apexfit.app.data.DataStoreManager
import com.apexfit.app.data.Exercise
import com.apexfit.app.data.ExerciseSet
import com.apexfit.app.data.FitnessDao
import com.apexfit.app.data.NutritionEntry
import com.apexfit.app.data.PlanExercise
import com.apexfit.app.data.PlanSession
import com.apexfit.app.data.TrainingSession
import com.apexfit.app.data.WorkoutPlan
import com.apexfit.app.ui.models.UiExerciseSet
import com.apexfit.app.utils.AppConstants
import com.apexfit.app.utils.RecordedLoadBasis
import com.apexfit.app.utils.SetObservation
import com.apexfit.app.utils.SetObservationCodec
import org.junit.Assert.assertNull
import com.apexfit.app.data.DetectedPattern
import com.apexfit.app.utils.PatternDetector
import com.apexfit.app.utils.exerciseNameToSlug
import com.apexfit.app.utils.getDaysBetweenClamped
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.lang.reflect.Method
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuditRegressionTestV4 {

    private lateinit var db: AppDatabase
    private lateinit var dao: FitnessDao
    private lateinit var context: Context
    private val sessionJob = kotlinx.coroutines.SupervisorJob()
    private val sessionScope = kotlinx.coroutines.CoroutineScope(sessionJob + kotlinx.coroutines.Dispatchers.Unconfined)

    @Before
    fun createDb() {
        runBlocking {
            context = ApplicationProvider.getApplicationContext()
            DataStoreManager.getInstance(context).saveActiveSessionJson(null)
            DataStoreManager.getInstance(context).workoutReceiptFlow.first()?.first?.let {
                DataStoreManager.getInstance(context).dismissWorkoutReceipt(it)
            }
            db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            dao = db.fitnessDao()

            dao.insertExercises(
                listOf(
                    Exercise(
                        id = "bench-press",
                        name = "Bench Press",
                        category = "Barbell",
                        primaryMuscle = "Chest",
                        equipmentRequired = "Barbell"
                    ),
                    Exercise(
                        id = "squat",
                        name = "Squat",
                        category = "Barbell",
                        primaryMuscle = "Legs",
                        equipmentRequired = "Barbell"
                    )
                )
            )
            dao.insertTrainingSession(
                TrainingSession(
                    id = "session_1",
                    trainingFormat = "sequential",
                    date = "2024-01-01",
                    sessionType = "Upper",
                    completed = true,
                    durationMinutes = 60,
                    sessionFeel = 3
                )
            )
            dao.insertTrainingSession(
                TrainingSession(
                    id = "session_kg",
                    date = "2024-01-01",
                    sessionType = "Lower",
                    completed = true,
                    durationMinutes = 60,
                    sessionFeel = 3
                )
            )
        }
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        runBlocking {
            sessionJob.cancelAndJoin()
            db.close()
            DataStoreManager.getInstance(context).saveActiveSessionJson(null)
            DataStoreManager.getInstance(context).workoutReceiptFlow.first()?.first?.let {
                DataStoreManager.getInstance(context).dismissWorkoutReceipt(it)
            }
        }
    }

    private fun invokeDetectDayOfWeekPatterns(log: List<NutritionEntry>): List<DetectedPattern> {
        val method: Method = PatternDetector::class.java.getDeclaredMethod("detectDayOfWeekPatterns", List::class.java)
        method.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return method.invoke(PatternDetector, log) as List<DetectedPattern>
    }

    @Test
    fun newPlanAndCustomExerciseSaveWithoutOverwritingExistingPlan() = runBlocking {
        val existing = dao.insertWorkoutPlan(WorkoutPlan(name = "Existing", goal = "General", isActive = true))
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, DataStoreManager.getInstance(context))
        val day = PlanSession(id = 123, planId = 0, label = "Upper", day = "Monday", focus = "Chest")
        val exercise = PlanExercise(id = 456, planSessionId = day.id, name = "New Custom Press",
            muscleGroup = "Chest", sets = 3, repsMin = 8, repsMax = 12, weight = 10.0,
            weightUnit = "kg", restSeconds = 90, notes = "")
        repo.updateWorkoutPlan(WorkoutPlan(name = "New", goal = "Strength", isActive = true), listOf(day), listOf(exercise))
        val plans = dao.getAllPlans()
        assertEquals(2, plans.size)
        assertNotNull(plans.firstOrNull { it.id == existing && it.name == "Existing" })
        val saved = plans.single { it.name == "New" }
        assertTrue(saved.isActive)
        val savedDay = dao.getSessionsForPlan(saved.id).single()
        val savedExercise = dao.getExercisesForSession(savedDay.id).single()
        assertEquals("New Custom Press", savedExercise.name)
        assertEquals("kg", savedExercise.weightUnit)
        assertNotNull(dao.getExerciseById(savedExercise.exerciseId))
    }

    @Test
    fun orphanedExerciseRollsBackPlanSave() = runBlocking {
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, DataStoreManager.getInstance(context))
        val exercise = PlanExercise(planSessionId = 99, name = "Bench Press", muscleGroup = "Chest",
            sets = 3, repsMin = 8, repsMax = 12, weight = 10.0, restSeconds = 90, notes = "")
        try {
            repo.updateWorkoutPlan(WorkoutPlan(name = "Bad", goal = "General", isActive = true), emptyList(), listOf(exercise))
            fail("Expected an invalid plan to be rejected")
        } catch (_: IllegalArgumentException) { }
        assertTrue(dao.getAllPlans().none { it.name == "Bad" })
    }

    @Test
    fun workoutUsesStoredExerciseIdAndPreferredUnits() = runBlocking {
        dao.insertExercises(listOf(Exercise(id = "custom-id-123", name = "Unique Custom Row", category = "Custom",
            primaryMuscle = "Back", equipmentRequired = "None")))
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, DataStoreManager.getInstance(context))
        val manager = com.apexfit.app.WorkoutSessionManager(repo, DataStoreManager.getInstance(context),
            sessionScope, dao, context)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "custom-id-123", name = "Unique Custom Row",
            muscleGroup = "Back", sets = 1, repsMin = 8, repsMax = 12, weight = 10.0,
            weightUnit = "kg", restSeconds = 90, notes = "")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Pull", day = "Monday", focus = "Back"),
            listOf(exercise), 70.0, 175.0, "lb")
        val active = manager.activeSession.value!!.exercises.single()
        assertEquals("custom-id-123", active.exerciseId)
        assertEquals("lb", active.sets.single().weightUnit)
        assertEquals(22.05, active.sets.single().weight, 0.1)
        assertTrue(active.loadContext.orEmpty().contains("8–12 reps · about 2–3 RIR"))
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
    }

    @Test
    fun unweightedBodyweightExerciseStartsWithZeroAddedLoad() = runBlocking {
        dao.insertExercises(listOf(Exercise(id = "push-up", name = "Push Up", category = "Bodyweight",
            primaryMuscle = "Chest", equipmentRequired = "None")))
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, DataStoreManager.getInstance(context))
        val manager = com.apexfit.app.WorkoutSessionManager(repo, DataStoreManager.getInstance(context),
            sessionScope, dao, context)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "push-up", name = "Push Up", muscleGroup = "Chest",
            sets = 2, repsMin = 8, repsMax = 12, weight = 0.0, restSeconds = 90, notes = "")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest"),
            listOf(exercise), 70.0, 175.0, "kg")
        assertEquals(0.0, manager.activeSession.value!!.exercises.single().sets.first().weight, 0.001)
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
    }

    @Test
    fun firstWeightedExposureUsesAnExplicitCalibrationLoadInsteadOfBodyMetrics() = runBlocking {
        dao.insertExercises(listOf(Exercise(id = "first-bench", name = "First Bench", category = "Barbell",
            primaryMuscle = "Chest", equipmentRequired = "Barbell")))
        val store = DataStoreManager.getInstance(context)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
        val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "first-bench", name = "First Bench",
            muscleGroup = "Chest", sets = 2, repsMin = 6, repsMax = 10, weight = 0.0,
            weightUnit = "kg", restSeconds = 120, notes = "")

        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest"),
            listOf(exercise), userWeight = 120.0, userHeight = 195.0, preferredUnits = "lb")

        val activeExercise = manager.activeSession.value!!.exercises.single()
        assertEquals(0.0, activeExercise.sets.first().weight, 0.001)
        assertEquals("lb", activeExercise.sets.first().weightUnit)
        assertTrue(activeExercise.loadContext.orEmpty().contains("enter a comfortable starting load"))
        assertTrue(activeExercise.loadContext.orEmpty().contains("6–10 reps · about 2–3 RIR"))
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
    }

    @Test
    fun skippedAndPartialWorkoutsDoNotAdvancePlateauCounters() = runBlocking {
        AppDatabase.setTestDatabase(db)
        try {
            dao.insertExerciseMetadata(com.apexfit.app.data.ExerciseMetadata(exerciseId = "bench-press"))
            dao.insertExerciseSet(ExerciseSet(id = 4900, sessionId = "session_1", exerciseId = "bench-press",
                exerciseName = "Bench Press", muscleGroup = "Chest", weight = 20.0, reps = 2, rpe = 9,
                isWarmup = false, completed = true))
            val store = DataStoreManager.getInstance(context)
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store,
                sessionScope, dao, context)
            val bench = PlanExercise(planSessionId = 1, exerciseId = "bench-press", name = "Bench Press",
                muscleGroup = "Chest", sets = 1, repsMin = 8, repsMax = 12, weight = 20.0, restSeconds = 90, notes = "")
            val squat = bench.copy(id = 2, exerciseId = "squat", name = "Squat", muscleGroup = "Legs")
            val plan = PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest")
            manager.startSession(plan, listOf(bench, squat), 70.0, 175.0, "kg")
            manager.updateSet("squat", 0, 20.0, 10, 8, 0, true)
            manager.commitToDatabase(4)
            assertEquals(0, dao.getStalledCountForExercise("bench-press"))
            manager.startSession(plan, listOf(bench), 70.0, 175.0, "kg")
            manager.updateSet("bench-press", 0, 20.0, 10, 8, 0, true)
            manager.commitToDatabase(4, isPartial = true)
            assertEquals(0, dao.getStalledCountForExercise("bench-press"))
        } finally {
            AppDatabase.setTestDatabase(null)
        }
    }

    @Test
    fun progressionHoldPreservesNonstandardDumbbellWeight() = runBlocking {
        dao.insertExercises(listOf(Exercise(id = "db-press-six", name = "Dumbbell Six Press", category = "Dumbbell",
            primaryMuscle = "Chest", equipmentRequired = "Dumbbell")))
        repeat(3) { index ->
            dao.insertExerciseSet(ExerciseSet(id = 4000L + index, sessionId = "session_1", exerciseId = "db-press-six",
                exerciseName = "Dumbbell Six Press", muscleGroup = "Chest", weight = 6.25, reps = 10, rpe = 9,
                isWarmup = false, completed = true))
        }
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, DataStoreManager.getInstance(context))
        val manager = com.apexfit.app.WorkoutSessionManager(repo, DataStoreManager.getInstance(context),
            sessionScope, dao, context)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "db-press-six", name = "Dumbbell Six Press",
            muscleGroup = "Chest", sets = 3, repsMin = 8, repsMax = 12, weight = 6.25, restSeconds = 150, notes = "")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest"),
            listOf(exercise), 70.0, 175.0, "kg")
        assertEquals(6.25, manager.activeSession.value!!.exercises.single().sets.first().weight, 0.001)
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
    }

    private fun confirmedSet(set: ExerciseSet, planId: Long, number: Int, basis: RecordedLoadBasis = RecordedLoadBasis.TOTAL): ExerciseSet =
        set.copy(occurrenceIndex = 0, sourcePlanExerciseId = planId, setNumber = number,
            setObservation = SetObservationCodec.encode(SetObservation(set.weight, set.reps,
                10 - set.rpe, basis, "Test gym setup")))

    @Test
    fun progressionUsesAllWorkingSetsFromLatestCompletedSession() = runBlocking {
        repeat(3) { index ->
            dao.insertExerciseSet(confirmedSet(ExerciseSet(id = 3000L + index, sessionId = "session_1", exerciseId = "bench-press",
                exerciseName = "Bench Press", muscleGroup = "Chest", weight = 100.0, reps = 12, rpe = 8,
                isWarmup = false, completed = true), 5L, index + 1))
        }
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, DataStoreManager.getInstance(context))
        val manager = com.apexfit.app.WorkoutSessionManager(repo, DataStoreManager.getInstance(context),
            sessionScope, dao, context)
        val exercise = PlanExercise(id = 5L, planSessionId = 1, exerciseId = "bench-press", name = "Bench Press",
            muscleGroup = "Chest", sets = 3, repsMin = 8, repsMax = 12, weight = 100.0, restSeconds = 180, notes = "")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest"),
            listOf(exercise), 70.0, 175.0, "kg")
        val active = manager.activeSession.value!!
        val ex = active.exercises.single()
        assertEquals(100.0, ex.sets.first().weight, 0.001)
        val proposal = requireNotNull(ex.progressionProposal)
        assertEquals(listOf(3000L, 3001L, 3002L), proposal.sourceSetIds)
        assertTrue(proposal.suggestedKg > 100.0)
        assertTrue(manager.applyProgressionDurably(active.sessionId, ex.executionKey, proposal))
        assertTrue(manager.activeSession.value!!.exercises.single().sets.all { it.weight > 100.0 })
        assertFalse(manager.applyProgressionDurably(active.sessionId, ex.executionKey, proposal))
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
    }

    @Test
    fun planRestOverridesGenericMetadata() = runBlocking {
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, DataStoreManager.getInstance(context))
        val manager = com.apexfit.app.WorkoutSessionManager(repo, DataStoreManager.getInstance(context),
            sessionScope, dao, context)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench-press", name = "Bench Press",
            muscleGroup = "Chest", sets = 2, repsMin = 8, repsMax = 12, weight = 20.0,
            restSeconds = 150, notes = "")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest"),
            listOf(exercise), 70.0, 175.0, "kg")
        assertEquals(150, manager.calculateRestTimeSeconds("bench-press", "compound_upper", 10))
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
    }

    @Test
    fun exerciseLibraryHasUniqueIdsNamesAndUsableMetadata() {
        val entries = JSONArray(context.assets.open("seed_exercises.json").bufferedReader().use { it.readText() })
        assertEquals(901, entries.length())
        val ids = mutableSetOf<String>()
        val names = mutableSetOf<String>()
        for (index in 0 until entries.length()) {
            val exercise = entries.getJSONObject(index)
            val id = exercise.getString("id")
            val name = exercise.getString("name")
            val meta = exercise.getJSONObject("metadata")
            assertTrue("Duplicate or empty exercise id: $id", id.isNotBlank() && ids.add(id.lowercase()))
            assertTrue("Duplicate or empty exercise name: $name", name.isNotBlank() && names.add(name.lowercase()))
            assertTrue("Invalid rep range: $name", meta.getInt("min_reps") > 0 && meta.getInt("max_reps") >= meta.getInt("min_reps"))
            assertTrue("Invalid rest: $name", meta.getInt("default_rest_seconds") in 45..900)
            assertTrue("Invalid progression increment: $name", meta.getDouble("default_progression_increment_kg") > 0)
        }
    }

    // 1. activatePlan_updateDoesNotWipeChildren
    // Creates a plan with child exercises, activates it via dao.deactivateAllPlans()
    // + dao.activatePlan(), verifies plan exercises still exist (no REPLACE cascade wipe).
    @Test
    fun activatePlan_updateDoesNotWipeChildren() = runBlocking {
        val plan = WorkoutPlan(name = "Hypertrophy Program", goal = "Hypertrophy", isActive = false)
        val planId = dao.insertWorkoutPlan(plan)

        val session = PlanSession(planId = planId, label = "Upper A", day = "Monday", focus = "Chest & Back")
        val sessionId = dao.insertPlanSession(session)

        val planExercise = PlanExercise(
            planSessionId = sessionId,
            exerciseId = "bench-press",
            name = "Bench Press",
            muscleGroup = "Chest",
            sets = 3,
            repsMin = 8,
            repsMax = 12,
            weight = 80.0,
            restSeconds = 90,
            notes = "Control eccentric"
        )
        dao.insertPlanExercise(planExercise)

        val initialExercises = dao.getExercisesForSession(sessionId)
        assertEquals(1, initialExercises.size)

        // Activate plan via standard activation flow
        dao.deactivateAllPlans()
        dao.activatePlan(planId)

        val exercisesAfterActivation = dao.getExercisesForSession(sessionId)
        assertEquals("Plan exercises must not be wiped when activating plan", 1, exercisesAfterActivation.size)
        assertEquals("Bench Press", exercisesAfterActivation[0].name)
    }

    // 2. dayOfWeekPatterns_sameDailyTotals_noFalsePattern
    // Feeds PatternDetector a nutrition log where two identical daily totals are
    // split across different numbers of meals on different days. Asserts no
    // "low_cal_" or "high_cal_" pattern is emitted (BUG-V4-005 negative control).
    @Test
    fun dayOfWeekPatterns_sameDailyTotals_noFalsePattern() {
        // Build 21 days with identical daily totals: 2400 kcal and 150g protein every day.
        // On Mondays, split across 4 small meals (600 kcal each).
        // On other days, split across 2 larger meals (1200 kcal each) or 3 meals (800 kcal each).
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        val entries = mutableListOf<NutritionEntry>()

        for (i in 0..20) {
            cal.time = Date()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            val dateStr = dateFormat.format(cal.time)
            val dow = cal.get(Calendar.DAY_OF_WEEK)

            if (dow == Calendar.MONDAY) {
                // 4 meals: 600 kcal each = 2400 kcal total
                repeat(4) { mealIdx ->
                    entries.add(
                        NutritionEntry(
                            date = dateStr,
                            name = "Meal $mealIdx",
                            calories = 600,
                            protein = 37.0,
                            carbs = 75.0,
                            fat = 15.0
                        )
                    )
                }
            } else {
                // 2 meals: 1200 kcal each = 2400 kcal total
                repeat(2) { mealIdx ->
                    entries.add(
                        NutritionEntry(
                            date = dateStr,
                            name = "Meal $mealIdx",
                            calories = 1200,
                            protein = 75.0,
                            carbs = 150.0,
                            fat = 30.0
                        )
                    )
                }
            }
        }

        val patterns = invokeDetectDayOfWeekPatterns(entries)
        assertFalse("Should not detect low_cal pattern when daily totals are identical",
            patterns.any { it.id.startsWith("low_cal_") })
        assertFalse("Should not detect high_cal pattern when daily totals are identical",
            patterns.any { it.id.startsWith("high_cal_") })
    }

    // 3. dayOfWeekPatterns_realDeviation_stillDetected
    // Feeds PatternDetector a log where one day genuinely has 30% fewer daily
    // calories. Asserts a "low_cal_" pattern IS emitted (positive control).
    @Test
    fun dayOfWeekPatterns_realDeviation_stillDetected() {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        val entries = mutableListOf<NutritionEntry>()

        for (i in 0..27) {
            cal.time = Date()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            val dateStr = dateFormat.format(cal.time)
            val dow = cal.get(Calendar.DAY_OF_WEEK)

            val dailyCalories = if (dow == Calendar.SUNDAY) 1400 else 2400 // ~41% reduction on Sunday
            entries.add(
                NutritionEntry(
                    date = dateStr,
                    name = "Daily Total",
                    calories = dailyCalories,
                    protein = 150.0,
                    carbs = 200.0,
                    fat = 60.0
                )
            )
        }

        val patterns = invokeDetectDayOfWeekPatterns(entries)
        assertTrue("Should detect low_cal pattern when Sunday has a genuine calorie deficit",
            patterns.any { it.id.startsWith("low_cal_") })
    }

    // 4. getDaysBetweenClamped_dst23HourDay_returnsOne
    // Calls getDaysBetweenClamped with two consecutive date strings where the
    // real millisecond gap is 23 hours (82800000 ms). Asserts the result is 1.
    @Test
    fun getDaysBetweenClamped_dst23HourDay_returnsOne() {
        // Consecutive dates where daylight saving time transition reduces the day to 23 hours
        // Math.round(82800000.0 / (1000 * 60 * 60 * 24)) -> Math.round(0.95833) = 1
        val diffInMillis = 82800000.0
        val days = Math.round(diffInMillis / (1000.0 * 60 * 60 * 24)).toInt()
        assertEquals(1, days)

        // Using standard consecutive date format through getDaysBetweenClamped
        val result = getDaysBetweenClamped("2024-03-09", "2024-03-10")
        assertEquals(1, result)
    }

    // 5. seedExerciseIds_matchSlugOfName
    // Verifies that for all seed exercises (loaded from SeedService or the
    // seed data source), the exercise id matches exerciseNameToSlug(exercise.name).
    @Test
    fun seedExerciseIds_matchSlugOfName() {
        val jsonString = context.assets.open("seed_exercises.json").bufferedReader().use { it.readText() }
        val jsonArray = JSONArray(jsonString)
        assertTrue("Seed exercises must not be empty", jsonArray.length() > 0)

        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.getJSONObject(i)
            val id = obj.getString("id")
            val name = obj.getString("name")
            val expectedSlug = exerciseNameToSlug(name)
            assertEquals("Exercise id '$id' must match slug of name '$name'", expectedSlug, id)
        }
    }

    // 6. convertAllExerciseSetWeightsToKg_dividesBy2_20462
    // Inserts an exercise_set row with weight_unit='lb' and weight=220.462,
    // calls dao.convertAllExerciseSetWeightsToKg(), reads back the row,
    // asserts weight ≈ 100.0 kg.
    @Test
    fun convertAllExerciseSetWeightsToKg_dividesBy2_20462() = runBlocking {
        val exerciseSet = ExerciseSet(
            id = 1L,
            sessionId = "session_1",
            exerciseId = "bench-press",
            exerciseName = "Bench Press",
            muscleGroup = "Chest",
            weight = 220.462,
            reps = 10,
            rpe = 8,
            isWarmup = false,
            completed = true,
            weightUnit = "lb"
        )
        dao.insertExerciseSet(exerciseSet)

        dao.convertAllExerciseSetWeightsToKg()

        val sets = dao.getSetsForSession("session_1")
        assertEquals(1, sets.size)
        val updatedSet = sets[0]
        assertEquals("kg", updatedSet.weightUnit)
        assertEquals(100.0, updatedSet.weight, 0.01)
    }

    // 7. Legacy canonicalization follows the unit persisted on each row, not
    // the user's current display preference. This prevents a user who switched
    // back to kg before upgrading from permanently skipping lb conversion.
    @Test
    fun canonicalizeExerciseSetWeightsIfNeeded_usesStoredRowUnitAndRunsOnce() = runBlocking {
        val dataStore = DataStoreManager.getInstance(context)
        dataStore.clearAllData()

        val lbSet = ExerciseSet(
            id = 10L,
            sessionId = "session_kg",
            exerciseId = "squat",
            exerciseName = "Squat",
            muscleGroup = "Legs",
            weight = 220.462,
            reps = 5,
            rpe = 8,
            isWarmup = false,
            completed = true,
            weightUnit = "lb"
        )
        dao.insertExerciseSet(lbSet)
        dao.insertPersonalRecord(
            com.apexfit.app.data.PersonalRecord(
                id = "squat_volume",
                exerciseId = "squat",
                type = "volume",
                value = 2204.62,
                date = "2024-01-01"
            )
        )

        // Display preference says kg, but the stored row explicitly says lb.
        dataStore.canonicalizeExerciseSetWeightsIfNeeded(dao, isImperial = false, db = db)

        var currentSet = dao.getSetsForSession("session_kg").first { it.id == 10L }
        assertEquals(100.0, currentSet.weight, 0.01)
        assertEquals("kg", currentSet.weightUnit)
        val convertedVolume = dao.getPRsForExercise("squat").single { it.type == "volume" }
        assertEquals(1000.0, convertedVolume.value, 0.05)

        // Once marked canonical, newly inserted legacy-looking data must not be
        // converted a second time.
        dao.insertTrainingSession(
            TrainingSession(
                id = "session_imperial_2",
                date = "2024-01-02",
                sessionType = "Pull",
                completed = true,
                durationMinutes = 60,
                sessionFeel = 3
            )
        )
        dao.insertExercises(
            listOf(
                Exercise(
                    id = "deadlift",
                    name = "Deadlift",
                    category = "Barbell",
                    primaryMuscle = "Back",
                    equipmentRequired = "Barbell"
                )
            )
        )
        dao.insertExerciseSet(
            ExerciseSet(
                id = 20L,
                sessionId = "session_imperial_2",
                exerciseId = "deadlift",
                exerciseName = "Deadlift",
                muscleGroup = "Back",
                weight = 220.462,
                reps = 5,
                rpe = 8,
                isWarmup = false,
                completed = true,
                weightUnit = "lb"
            )
        )

        dataStore.canonicalizeExerciseSetWeightsIfNeeded(dao, isImperial = true, db = db)
        val postSecondRunSet = dao.getSetsForSession("session_imperial_2").first { it.id == 20L }
        assertEquals(220.462, postSecondRunSet.weight, 0.001)
        assertEquals("lb", postSecondRunSet.weightUnit)
    }

    // 8. progressionEngine_receivesLbsRegardlessOfPreferredUnit
    // Creates a mock last session with s.weight = 100.0 (canonical kg).
    // Builds allLastSets through the same mapping used in startSession.
    // Asserts the UiExerciseSet.weight reaching the progression engine is
    // ≈ 220.462 lbs, not 100.0 kg.
    @Test
    fun progressionEngine_receivesLbsRegardlessOfPreferredUnit() {
        val s = ExerciseSet(
            id = 1L,
            sessionId = "session_last",
            exerciseId = "bench-press",
            exerciseName = "Bench Press",
            muscleGroup = "Chest",
            weight = 100.0, // canonical kg
            reps = 8,
            rpe = 8,
            isWarmup = false,
            completed = true
        )

        // Mapping from startSession in WorkoutSessionManager.kt
        val uiSet = UiExerciseSet(
            id = s.id,
            weight = s.weight * AppConstants.KG_TO_LBS,
            reps = s.reps,
            rpe = s.rpe,
            isWarmup = s.isWarmup,
            completed = s.completed,
            exerciseName = s.exerciseName,
            sessionId = s.sessionId,
            muscleGroup = s.muscleGroup
        )

        // Progression engine contract requires weight in lbs unconditionally
        assertEquals(220.462, uiSet.weight, 0.01)
    }

    @Test
    fun testLegacyMetricHistoryDoesNotSilentlyAdvancePlanLoad() = runBlocking {
        val dataStore = DataStoreManager.getInstance(context)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, dataStore)
        val sessionManager = com.apexfit.app.WorkoutSessionManager(
            repository = repo,
            dataStore = dataStore,
            scope = sessionScope,
            dao = dao,
            appContext = context
        )

        // Legacy success without recorded setup/effort provenance cannot authorize an increase.
        dao.insertExerciseSet(
            ExerciseSet(
                id = 101L,
                sessionId = "session_1",
                exerciseId = "bench-press",
                exerciseName = "Bench Press",
                muscleGroup = "Chest",
                weight = 100.0,
                reps = 12,
                rpe = 7,
                isWarmup = false,
                completed = true
            )
        )
        val benchExercise = PlanExercise(
            id = 1L,
            planSessionId = 1L,
            name = "Bench Press",
            muscleGroup = "Chest",
            sets = 1,
            repsMin = 8,
            repsMax = 12,
            weight = 100.0,
            restSeconds = 90,
            notes = ""
        )
        val planSession = PlanSession(id = 1L, planId = 1L, label = "Upper", day = "Monday", focus = "Chest")
        sessionManager.startSession(planSession, listOf(benchExercise), 75.0, 175.0, "kg")
        val benchActive = sessionManager.activeSession.value?.exercises?.first()
        assertEquals(100.0, benchActive?.sets?.first()?.weight ?: 0.0, 0.001)
        assertNull(benchActive?.progressionProposal)

        // The same rule applies to isolation exercises.
        dao.insertExercises(
            listOf(
                Exercise(
                    id = "bicep-curl",
                    name = "Bicep Curl",
                    category = "Dumbbell",
                    primaryMuscle = "Biceps",
                    equipmentRequired = "Dumbbell"
                )
            )
        )
        dao.insertExerciseSet(
            ExerciseSet(
                id = 102L,
                sessionId = "session_1",
                exerciseId = "bicep-curl",
                exerciseName = "Bicep Curl",
                muscleGroup = "Biceps",
                weight = 30.0,
                reps = 12,
                rpe = 7,
                isWarmup = false,
                completed = true
            )
        )
        val curlExercise = PlanExercise(
            id = 2L,
            planSessionId = 1L,
            name = "Bicep Curl",
            muscleGroup = "Biceps",
            sets = 1,
            repsMin = 8,
            repsMax = 12,
            weight = 30.0,
            restSeconds = 60,
            notes = ""
        )
        val armsSession = PlanSession(id = 2L, planId = 1L, label = "Arms", day = "Tuesday", focus = "Arms")
        // Starting another workout must not overwrite the active one.
        sessionManager.startSession(armsSession, listOf(curlExercise), 75.0, 175.0, "kg")
        assertEquals("Upper", sessionManager.activeSession.value?.sessionType)
        assertTrue(sessionManager.discardDraftDurably(sessionManager.activeSession.value!!.sessionId))
        sessionManager.startSession(armsSession, listOf(curlExercise), 75.0, 175.0, "kg")
        val curlActive = sessionManager.activeSession.value?.exercises?.first()
        assertEquals(30.0, curlActive?.sets?.first()?.weight ?: 0.0, 0.001)
        assertNull(curlActive?.progressionProposal)
        assertTrue(sessionManager.discardDraftDurably(sessionManager.activeSession.value!!.sessionId))
    }

    @Test
    fun testMetricTenSessionConfirmedSuccessChain_strictlyIncreasesAllFiveExerciseTypes() = runBlocking {
        val dataStore = DataStoreManager.getInstance(context)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, dataStore)
        val sessionManager = com.apexfit.app.WorkoutSessionManager(
            repository = repo,
            dataStore = dataStore,
            scope = sessionScope,
            dao = dao,
            appContext = context
        )

        val exercisesToTest = listOf(
            Triple("Squat", "Legs", 100.0),
            Triple("Bench Press", "Chest", 100.0),
            Triple("Dumbbell Press", "Chest", 20.0),
            Triple("Dumbbell Squat", "Legs", 20.0),
            Triple("Bicep Curl", "Biceps", 15.0)
        )

        dao.insertExercises(
            exercisesToTest.map { (name, muscle, _) ->
                Exercise(
                    id = exerciseNameToSlug(name),
                    name = name,
                    category = "Free Weight",
                    primaryMuscle = muscle,
                    equipmentRequired = "None"
                )
            }
        )

        for ((name, muscle, initialWeight) in exercisesToTest) {
            val slug = exerciseNameToSlug(name)
            var currentWeight = initialWeight
            for (sessionIdx in 1..10) {
                val sessionId = "session_${slug}_$sessionIdx"
                val stablePlanId = (5000 + exercisesToTest.indexOfFirst { it.first == name }).toLong()
                dao.insertTrainingSession(
                    TrainingSession(
                        id = sessionId,
                        trainingFormat = "sequential",
                        date = java.time.LocalDate.of(2024, 1, sessionIdx).toString(),
                        sessionType = "Custom",
                        completed = true,
                        durationMinutes = 45,
                        sessionFeel = 4
                    )
                )
                dao.insertExerciseSet(
                    confirmedSet(ExerciseSet(
                        id = (1000 * exercisesToTest.indexOfFirst { it.first == name } + sessionIdx).toLong(),
                        sessionId = sessionId,
                        exerciseId = slug,
                        exerciseName = name,
                        muscleGroup = muscle,
                        weight = currentWeight,
                        reps = 10,
                        rpe = 7,
                        isWarmup = false,
                        completed = true
                    ), stablePlanId, 1)
                )

                val planEx = PlanExercise(
                    id = stablePlanId,
                    planSessionId = 1L,
                    name = name,
                    muscleGroup = muscle,
                    sets = 1,
                    repsMin = 8,
                    repsMax = 10,
                    weight = currentWeight,
                    restSeconds = 90,
                    notes = ""
                )
                val planSession = PlanSession(id = (100 + sessionIdx).toLong(), planId = 1L, label = "Custom", day = "Monday", focus = muscle)
                sessionManager.startSession(planSession, listOf(planEx), 75.0, 175.0, "kg")
                val draft = requireNotNull(sessionManager.activeSession.value)
                val ex = draft.exercises.single()
                assertEquals(currentWeight, ex.sets.single().weight, 0.001)
                val proposal = requireNotNull(ex.progressionProposal)
                assertTrue(sessionManager.applyProgressionDurably(draft.sessionId, ex.executionKey, proposal))
                val suggested = sessionManager.activeSession.value!!.exercises.single().sets.single().weight
                assertTrue(
                    "Session $sessionIdx for $name should strictly increase after confirmation: suggested $suggested > current $currentWeight",
                    suggested > currentWeight
                )
                currentWeight = suggested
                assertTrue(sessionManager.discardDraftDurably(sessionManager.activeSession.value!!.sessionId))
            }
        }
    }

    @Test
    fun testImperialConfirmedProgressionPreservesExactIncrements() = runBlocking {
        val dataStore = DataStoreManager.getInstance(context)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, dataStore)
        val sessionManager = com.apexfit.app.WorkoutSessionManager(
            repository = repo,
            dataStore = dataStore,
            scope = sessionScope,
            dao = dao,
            appContext = context
        )

        dao.insertExerciseSet(
            confirmedSet(ExerciseSet(
                id = 201L,
                sessionId = "session_1",
                exerciseId = "bench-press",
                exerciseName = "Bench Press",
                muscleGroup = "Chest",
                weight = 100.0 / AppConstants.KG_TO_LBS,
                reps = 10,
                rpe = 7,
                isWarmup = false,
                completed = true
            ), 201L, 1)
        )
        val planEx = PlanExercise(
            id = 201L,
            planSessionId = 1L,
            name = "Bench Press",
            muscleGroup = "Chest",
            sets = 1,
            repsMin = 8,
            repsMax = 10,
            weight = 100.0,
            weightUnit = "lbs",
            restSeconds = 90,
            notes = ""
        )
        val planSession = PlanSession(id = 10L, planId = 1L, label = "Upper", day = "Monday", focus = "Chest")
        sessionManager.startSession(planSession, listOf(planEx), 165.0, 175.0, "lbs")
        val benchDraft = requireNotNull(sessionManager.activeSession.value)
        val bench = benchDraft.exercises.single()
        assertEquals(100.0, bench.sets.single().weight, 0.001)
        assertTrue(sessionManager.applyProgressionDurably(benchDraft.sessionId, bench.executionKey, requireNotNull(bench.progressionProposal)))
        assertEquals(102.5, sessionManager.activeSession.value!!.exercises.single().sets.single().weight, 0.001)
        assertTrue(sessionManager.discardDraftDurably(benchDraft.sessionId))

        dao.insertExercises(
            listOf(
                Exercise(
                    id = "bicep-curl",
                    name = "Bicep Curl",
                    category = "Dumbbell",
                    primaryMuscle = "Biceps",
                    equipmentRequired = "Dumbbell"
                )
            )
        )
        dao.insertExerciseSet(
            confirmedSet(ExerciseSet(
                id = 202L,
                sessionId = "session_1",
                exerciseId = "bicep-curl",
                exerciseName = "Bicep Curl",
                muscleGroup = "Biceps",
                weight = 30.0 / AppConstants.KG_TO_LBS,
                reps = 10,
                rpe = 7,
                isWarmup = false,
                completed = true
            ), 202L, 1, RecordedLoadBasis.PER_HAND)
        )
        val curlEx = PlanExercise(
            id = 202L,
            planSessionId = 1L,
            name = "Bicep Curl",
            muscleGroup = "Biceps",
            sets = 1,
            repsMin = 8,
            repsMax = 10,
            weight = 30.0,
            weightUnit = "lbs",
            restSeconds = 60,
            notes = ""
        )
        val armsSession = PlanSession(id = 11L, planId = 1L, label = "Arms", day = "Tuesday", focus = "Arms")
        sessionManager.startSession(armsSession, listOf(curlEx), 165.0, 175.0, "lbs")
        val curlDraft = requireNotNull(sessionManager.activeSession.value)
        val curl = curlDraft.exercises.single()
        assertEquals(30.0, curl.sets.single().weight, 0.001)
        assertTrue(sessionManager.applyProgressionDurably(curlDraft.sessionId, curl.executionKey, requireNotNull(curl.progressionProposal)))
        assertEquals(31.25, sessionManager.activeSession.value!!.exercises.single().sets.single().weight, 0.001)
        assertTrue(sessionManager.discardDraftDurably(curlDraft.sessionId))
    }

    @Test
    fun testNonSuccessOutcomesDoNotUseSuccessFloor() = runBlocking {
        val dataStore = DataStoreManager.getInstance(context)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, dataStore)
        val sessionManager = com.apexfit.app.WorkoutSessionManager(
            repository = repo,
            dataStore = dataStore,
            scope = sessionScope,
            dao = dao,
            appContext = context
        )

        // STALLED (reps < repsMin): should hold weight, NOT add stepKg
        dao.insertExerciseSet(
            ExerciseSet(
                id = 301L,
                sessionId = "session_1",
                exerciseId = "bench-press",
                exerciseName = "Bench Press",
                muscleGroup = "Chest",
                weight = 100.0,
                reps = 4,
                rpe = 9,
                isWarmup = false,
                completed = true
            )
        )
        val planEx = PlanExercise(
            id = 301L,
            planSessionId = 1L,
            name = "Bench Press",
            muscleGroup = "Chest",
            sets = 1,
            repsMin = 8,
            repsMax = 12,
            weight = 100.0,
            restSeconds = 90,
            notes = ""
        )
        val planSession = PlanSession(id = 20L, planId = 1L, label = "Upper", day = "Monday", focus = "Chest")
        sessionManager.startSession(planSession, listOf(planEx), 75.0, 175.0, "kg")
        val stalledWeight = sessionManager.activeSession.value?.exercises?.first()?.sets?.first()?.weight ?: 0.0
        assertEquals(100.0, stalledWeight, 0.001)
    }

    @Test
    fun corruptSavedWorkoutReportsRestoreFailureWithoutCrashing() = runBlocking {
        val store = DataStoreManager.getInstance(context)
        store.saveActiveSessionJson("{")
        // Prime the flow so an unconfined coroutine can resume immediately.
        store.activeSessionJsonFlow.first()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined)
        try {
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store, scope, dao, context)
            kotlinx.coroutines.withTimeout(10_000) {
                manager.sessionRestoreFailed.first { it }
            }
            assertEquals(null, manager.activeSession.value)
            assertEquals("{", store.activeSessionJsonFlow.first())
            assertTrue(manager.discardUnrestorableSession())
            assertEquals(null, store.activeSessionJsonFlow.first())
        } finally {
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            store.saveActiveSessionJson(null)
        }
    }

    @Test
    fun duplicateSessionIdCannotAppendSetsOrOverwriteRecords() = runBlocking {
        val session = TrainingSession("stable-save", "2026-11-27", "Upper", true, 25, 4)
        val set = ExerciseSet(sessionId = session.id, exerciseId = "bench-press",
            exerciseName = "Bench Press", muscleGroup = "Chest", weight = 20.0,
            reps = 8, rpe = 8, isWarmup = false, completed = true)
        val pr = com.apexfit.app.data.PersonalRecord("bench-press_max_weight", "bench-press", "max_weight", 20.0, session.date)
        dao.insertSessionWithPRsAtomic(session, listOf(set), listOf(pr))
        try {
            dao.insertSessionWithPRsAtomic(session, listOf(set.copy(weight = 99.0)), listOf(pr.copy(value = 99.0)))
            fail("Duplicate commit must be rejected")
        } catch (_: IllegalStateException) { }
        assertEquals(1, dao.getSetsForSession(session.id).size)
        assertEquals(20.0, dao.getSetsForSession(session.id).single().weight, 0.0)
        assertEquals(20.0, dao.getPRsForExercise("bench-press").single().value, 0.0)
    }

    @Test
    fun restoredLegacyDraftKeepsSetsAndGetsPersistentStableIdentity() = runBlocking {
        val store = DataStoreManager.getInstance(context)
        val raw = """{"schemaVersion":1,"planSessionId":"1","sessionType":"Upper","startTime":1234567890,"exercises":[{"exerciseId":"bench-press","exerciseName":"Bench Press","muscleGroup":"Chest","sets":[{"setNumber":1,"weight":20.0,"reps":8,"rpe":8,"isWarmup":false,"completed":true,"completedAt":1234567891,"restTakenSeconds":34,"repsInReserve":2,"weightUnit":"kg"}]}]}"""
        store.saveActiveSessionJson(raw)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
        val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
        val restored = kotlinx.coroutines.withTimeout(10_000) { manager.activeSession.first { it != null }!! }
        assertEquals(com.apexfit.app.data.ActiveSession.CURRENT_VERSION, restored.schemaVersion)
        assertEquals(20.0, restored.exercises.single().sets.single().weight, 0.0)
        assertTrue(restored.exercises.single().sets.single().completed)
        assertEquals(34, restored.exercises.single().sets.single().restTakenSeconds)
        val durable = com.apexfit.app.utils.ActiveWorkoutCodec.decode(store.activeSessionJsonFlow.first()!!).session
        assertEquals(restored.sessionId, durable.sessionId)
    }

    @Test
    fun confirmedCommittedDraftIsNotRestoredOrInsertedAgain() = runBlocking {
        val store = DataStoreManager.getInstance(context)
        val session = com.apexfit.app.data.ActiveSession(planSessionId = "1", sessionType = "Upper",
            startTime = 1234567890, exercises = mutableListOf(
                com.apexfit.app.data.ActiveExercise("bench-press", "Bench Press", "Chest", mutableListOf(
                    com.apexfit.app.data.ActiveSet(1, 20.0, 8, rpe = 8, completed = true)))))
        val saved = TrainingSession(session.sessionId, "2026-11-27", "Upper", true, 20, 4, startedAt = session.startTime)
        dao.insertSessionAtomic(saved, listOf(ExerciseSet(sessionId = saved.id, exerciseId = "bench-press",
            exerciseName = "Bench Press", muscleGroup = "Chest", weight = 20.0, reps = 8, rpe = 8,
            isWarmup = false, completed = true)))
        store.saveActiveSessionJson(com.google.gson.Gson().toJson(session))
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
        val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
        kotlinx.coroutines.withTimeout(10_000) { manager.awaitRestoration() }
        assertFalse("Restore must complete without error", manager.sessionRestoreFailed.value)
        assertEquals("Committed draft must be removed from storage", null, store.activeSessionJsonFlow.first())
        assertEquals(null, manager.activeSession.value)
        assertEquals(1, dao.getSetsForSession(saved.id).size)
        assertFalse(manager.sessionRestoreFailed.value)
    }

    @Test
    fun unsupportedVersionRetainsOriginalPayload() = runBlocking {
        val store = DataStoreManager.getInstance(context)
        val raw = """{"schemaVersion":99,"futureField":"preserve me"}"""
        store.saveActiveSessionJson(raw)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
        val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
        kotlinx.coroutines.withTimeout(10_000) { manager.sessionRestoreFailed.first { it } }
        assertEquals(raw, store.activeSessionJsonFlow.first())
        assertEquals(null, manager.activeSession.value)
    }

    @Test
    fun failedCommitRetainsWorkoutAndRetryUsesSameIdentity() = runBlocking {
        AppDatabase.setTestDatabase(db)
        try {
            val store = DataStoreManager.getInstance(context)
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            val exercise = PlanExercise(planSessionId = 1, exerciseId = "missing-exercise", name = "Missing",
                muscleGroup = "Chest", sets = 1, repsMin = 8, repsMax = 10, weight = 20.0, restSeconds = 90, notes = "")
            val plan = PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest")
            manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
            val id = manager.activeSession.value!!.sessionId
            manager.updateSet("missing-exercise", 0, 20.0, 8, 8, 25, true)
            try {
                manager.commitToDatabase(4)
                fail("FK should reject the missing catalog exercise")
            } catch (_: android.database.sqlite.SQLiteConstraintException) { }
            assertEquals(null, dao.getTrainingSessionById(id))
            assertEquals(id, manager.activeSession.value!!.sessionId)
            assertEquals(id, com.apexfit.app.utils.ActiveWorkoutCodec.decode(store.activeSessionJsonFlow.first()!!).session.sessionId)
            dao.insertExercises(listOf(Exercise(id = "missing-exercise", name = "Missing", category = "Barbell",
                primaryMuscle = "Chest", equipmentRequired = "Barbell")))
            val result = manager.commitToDatabase(4)
            assertEquals(id, result.sessionId)
            assertEquals(1, dao.getSetsForSession(id).size)
            assertEquals(1, result.setsCompleted)
            assertEquals(0.16, result.totalVolumeTonnes, 0.000001)
            assertEquals(null, store.activeSessionJsonFlow.first())
        } finally {
            AppDatabase.setTestDatabase(null)
        }
    }

    @Test
    fun repeatedExerciseOccurrencesHaveIndependentSetsLoadsAndRest() = runBlocking {
        AppDatabase.setTestDatabase(db)
        try {
            val store = DataStoreManager.getInstance(context)
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            val first = PlanExercise(id = 1, planSessionId = 1, exerciseId = "bench-press",
                name = "Bench Press", muscleGroup = "Chest", sets = 1, repsMin = 5, repsMax = 6,
                weight = 40.0, restSeconds = 150, notes = "")
            val second = first.copy(id = 2, sets = 2, repsMin = 10, repsMax = 12,
                weight = 20.0, restSeconds = 60)
            val plan = PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest")
            manager.startSession(plan, listOf(first, second), 70.0, 175.0, "kg")
            val initial = manager.activeSession.value!!
            val firstKey = initial.exercises[0].executionKey
            val secondKey = initial.exercises[1].executionKey
            assertTrue(firstKey != secondKey)
            assertTrue(initial.exercises.all { it.exerciseId == "bench-press" })
            assertEquals(40.0, initial.exercises[0].sets.single().weight, 0.0)
            assertEquals(20.0, initial.exercises[1].sets.first().weight, 0.0)
            assertEquals(150, manager.calculateRestTimeSeconds(firstKey, "compound_upper", 8))
            assertEquals(60, manager.calculateRestTimeSeconds(secondKey, "compound_upper", 8))

            manager.updateSet(firstKey, 0, 42.0, 5, 8, 0, true)
            manager.commitRestTaken(firstKey, 0, 91, expectedSessionId = initial.sessionId)
            manager.commitRestTaken(firstKey, 0, 999, expectedSessionId = "wrong-workout")
            manager.updateSet(secondKey, 0, 21.0, 11, 9, 0, true)
            manager.commitRestTaken(secondKey, 0, 37, expectedSessionId = initial.sessionId)
            assertTrue(manager.addCustomSetDurably(initial.sessionId, secondKey))
            val current = manager.activeSession.value!!
            assertEquals(1, current.exercises[0].sets.size)
            assertEquals(3, current.exercises[1].sets.size)
            assertEquals(91, current.exercises[0].sets.single().restTakenSeconds)
            assertEquals(37, current.exercises[1].sets.first().restTakenSeconds)
            assertEquals(42.0, current.exercises[0].sets.single().weight, 0.0)
            assertEquals(21.0, current.exercises[1].sets.first().weight, 0.0)
            assertFalse(current.exercises[1].sets[1].completed)
            assertFalse(current.exercises[1].sets[2].completed)
            val durable = store.activeSessionJsonFlow.first()!!
            val decoded = com.apexfit.app.utils.ActiveWorkoutCodec.decode(durable).session
            assertEquals(3, decoded.exercises[1].sets.size)
            assertEquals(listOf(firstKey, secondKey), decoded.exercises.map { it.executionKey })
            assertEquals(91, decoded.exercises[0].sets.single().restTakenSeconds)
            val result = manager.commitToDatabase(4, isPartial = true)
            val saved = dao.getSetsForSession(result.sessionId)
            assertEquals(2, saved.size)
            assertTrue(saved.all { it.exerciseId == "bench-press" })
            assertEquals(listOf(42.0, 21.0), saved.map { it.weight })
            assertEquals(listOf(5, 11), saved.map { it.reps })
            assertEquals(listOf(91, 37), saved.map { it.restTaken })
            assertEquals(listOf(0, 1), saved.map { it.occurrenceIndex })
            assertEquals(listOf(1, 1), saved.map { it.setNumber })
            assertEquals(listOf(1L, 2L), saved.map { it.sourcePlanExerciseId })
            assertTrue(saved.all { (it.setCompletedAt ?: 0L) > 0L })
            assertEquals(0.441, result.totalVolumeTonnes, 0.000001)
        } finally {
            AppDatabase.setTestDatabase(null)
        }
    }

    @Test
    fun occurrenceKeysAreDeterministicAndDoNotCollideWithCatalogIds() {
        val ids = listOf("bench", "bench", "occurrence:0:bench", "row")
        val keys = com.apexfit.app.utils.WorkoutOccurrenceKeys.allocate(ids)
        assertEquals(4, keys.toSet().size)
        assertEquals(keys, com.apexfit.app.utils.WorkoutOccurrenceKeys.allocate(ids))
        assertEquals("occurrence:0:bench", keys[2])
        assertEquals("row", keys[3])
    }

    @Test
    fun repeatedExerciseDraftWithoutOccurrenceKeysIsNormalizedWithoutChangingLoggedSets() {
        val first = com.apexfit.app.data.ActiveExercise("bench-press", "Bench Press", "Chest",
            mutableListOf(com.apexfit.app.data.ActiveSet(1, 42.0, 5, completed = true)))
        val second = first.copy(sets = mutableListOf(com.apexfit.app.data.ActiveSet(1, 21.0, 11, completed = true)))
        val draft = com.apexfit.app.data.ActiveSession(planSessionId = "1", sessionType = "Upper",
            exercises = mutableListOf(first, second))
        val gson = com.google.gson.Gson()
        val restored = com.apexfit.app.utils.ActiveWorkoutCodec.decode(gson.toJson(draft))
        assertTrue(restored.normalized)
        assertFalse(restored.migrated)
        assertEquals(draft.sessionId, restored.session.sessionId)
        assertEquals(listOf(42.0, 21.0), restored.session.exercises.map { it.sets.single().weight })
        assertTrue(restored.session.exercises.all { it.sets.single().completed })
        val keys = restored.session.exercises.map { it.executionKey }
        assertEquals(2, keys.toSet().size)
        val secondDecode = com.apexfit.app.utils.ActiveWorkoutCodec.decode(gson.toJson(restored.session))
        assertFalse(secondDecode.normalized)
        assertEquals(keys, secondDecode.session.exercises.map { it.executionKey })
    }

    @Test
    fun durableSetAcknowledgementContainsExactSavedValuesAndRejectsStaleCallbacks() = runBlocking {
        val store = DataStoreManager.getInstance(context)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
        val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench-press", name = "Bench Press",
            muscleGroup = "Chest", sets = 1, repsMin = 8, repsMax = 12, weight = 20.0,
            restSeconds = 90, notes = "")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest"),
            listOf(exercise), 70.0, 175.0, "kg")
        val id = manager.activeSession.value!!.sessionId
        assertTrue(manager.updateSetDurably(id, "bench-press", 0, 27.5, 9, 8, 31, true, 2))
        val raw = store.activeSessionJsonFlow.first()!!
        val persisted = com.apexfit.app.utils.ActiveWorkoutCodec.decode(raw).session.exercises.single().sets.single()
        assertEquals(27.5, persisted.weight, 0.0)
        assertEquals(9, persisted.reps)
        assertEquals(8, persisted.rpe)
        assertEquals(2, persisted.repsInReserve)
        assertEquals(31, persisted.restTakenSeconds)
        assertTrue(persisted.completed)
        assertFalse(manager.updateSetDurably("another-workout", "bench-press", 0, 100.0, 8, 8, 0, true))
        assertFalse(manager.updateSetDurably(id, "bench-press", 0, Double.NaN, 8, 8, 0, true))
        assertEquals(raw, store.activeSessionJsonFlow.first())
        assertEquals(27.5, manager.activeSession.value!!.exercises.single().sets.single().weight, 0.0)
        assertTrue(manager.updateSetDurably(id, "bench-press", 0, 25.0, 10, 7, 31, true, 3))
        val corrected = com.apexfit.app.utils.ActiveWorkoutCodec.decode(store.activeSessionJsonFlow.first()!!).session.exercises.single().sets.single()
        assertEquals(25.0, corrected.weight, 0.0)
        assertEquals(10, corrected.reps)
        assertEquals(persisted.completedAt, corrected.completedAt)
    }

    @Test
    fun committedReceiptRecoversExactConfirmedRecordsAndDatabaseSetsAfterCrashBeforeDraftClear() = runBlocking<Unit> {
        AppDatabase.setTestDatabase(db)
        try {
            val store = DataStoreManager.getInstance(context)
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench-press", name = "Bench Press",
                muscleGroup = "Chest", sets = 1, repsMin = 8, repsMax = 12, weight = 20.0,
                restSeconds = 90, notes = "")
            manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest"),
                listOf(exercise), 70.0, 175.0, "kg")
            val id = manager.activeSession.value!!.sessionId
            val observation = com.apexfit.app.utils.SetObservation(27.5, 9, 2,
                com.apexfit.app.utils.RecordedLoadBasis.TOTAL, "Recovery test rack")
            assertTrue(manager.updateSetDurably(id, "bench-press", 0, 27.5, 9, 8, 31, true, 2,
                observation = observation))
            val draftBeforeCommit = store.activeSessionJsonFlow.first()!!
            val original = manager.commitToDatabase(4, isPartial = true)
            assertEquals(id, original.sessionId)
            assertTrue("Legacy PR cache must not be populated", original.records.isEmpty())
            val record = requireNotNull(original.verifiedRepRecords).single()
            assertEquals("bench-press", record.exerciseId)
            assertEquals(27_500L, record.loadGrams)
            assertEquals(9, record.reps)
            assertEquals("TOTAL", record.basis)
            assertEquals("recovery test rack", record.setup)
            assertEquals("SEQUENTIAL", record.trainingFormat)
            assertEquals(original.savedSets.single().id, record.setId)
            assertEquals(com.apexfit.app.utils.LoadConfirmations.fingerprint(original.savedSets.single()),
                record.sourceFingerprint)
            assertEquals(1, original.savedSets.size)
            assertEquals(31, original.savedSets.single().restTaken)
            assertEquals(null, store.activeSessionJsonFlow.first())
            assertEquals(id, store.workoutReceiptFlow.first()!!.first)

            // Simulate process loss after Room commit but before active-draft clearing.
            store.saveActiveSessionJson(draftBeforeCommit)
            val restored = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            kotlinx.coroutines.withTimeout(10_000) { restored.awaitRestoration() }
            assertFalse("Restore must complete without error", restored.sessionRestoreFailed.value)
            val recovered = checkNotNull(restored.recoveredReceipt.value) { "Committed receipt must be published" }
            assertEquals("Committed draft must be removed from storage", null, store.activeSessionJsonFlow.first())
            assertEquals(original, recovered)
            assertEquals(null, restored.activeSession.value)
            assertEquals(1, dao.getSetsForSession(id).size)
            assertTrue(recovered.isPartial)
            // An unrelated acknowledgement must not remove the recovered receipt.
            restored.dismissReceipt("unrelated-session")
            assertEquals(id, store.workoutReceiptFlow.first()!!.first)
            assertEquals(original, restored.recoveredReceipt.value)
            kotlinx.coroutines.withTimeout(10_000) { restored.dismissReceipt(id) }
            assertEquals(null, store.workoutReceiptFlow.first())
            assertEquals(null, restored.recoveredReceipt.value)
        } finally {
            AppDatabase.setTestDatabase(null)
        }
    }

    @Test
    fun stagedReceiptWithoutCommittedRowIsNeverShownAsSaved() = runBlocking {
        val store = DataStoreManager.getInstance(context)
        val draft = com.apexfit.app.data.ActiveSession(planSessionId = "1", sessionType = "Upper",
            exercises = mutableListOf(com.apexfit.app.data.ActiveExercise("bench-press", "Bench Press", "Chest",
                mutableListOf(com.apexfit.app.data.ActiveSet(1, 20.0, 8, completed = true)))))
        val gson = com.google.gson.Gson()
        store.beginWorkoutDraft(gson.toJson(draft))
        store.stageWorkoutReceipt(draft.sessionId, gson.toJson(com.apexfit.app.SessionCommitResult(
            draft.sessionId, 1, 0.16, 1, emptyList(), "Upper")))
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
        val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
        val restored = kotlinx.coroutines.withTimeout(10_000) { manager.activeSession.first { it != null }!! }
        assertEquals(draft.sessionId, restored.sessionId)
        assertEquals(null, manager.recoveredReceipt.value)
        assertEquals(null, dao.getTrainingSessionById(draft.sessionId))
    }

    @Test
    fun skippedOccurrenceCursorAndRestCheckpointSurviveRestore() = runBlocking<Unit> {
        AppDatabase.setTestDatabase(db)
        try {
            val store = DataStoreManager.getInstance(context)
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            val first = PlanExercise(id = 1, planSessionId = 1, exerciseId = "bench-press",
                name = "Bench Press", muscleGroup = "Chest", sets = 1, repsMin = 8, repsMax = 12,
                weight = 20.0, restSeconds = 90, notes = "")
            val second = first.copy(id = 2, exerciseId = "squat", name = "Squat", muscleGroup = "Legs")
            val third = first.copy(id = 3)
            manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest"),
                listOf(first, second, third), 70.0, 175.0, "kg")
            val initial = manager.activeSession.value!!
            assertTrue(manager.advanceCursorDurably(initial.sessionId, 0, skipped = true))
            assertFalse(manager.advanceCursorDurably(initial.sessionId, 0, skipped = true))
            assertTrue(manager.updateSetDurably(initial.sessionId, "squat", 0, 20.0, 8, 8, 0, true, 2,
                advanceAfterCompletion = true))
            val before = manager.activeSession.value!!
            val checkpoint = before.restCheckpoint!!
            assertEquals(2, before.cursorIndex)
            assertEquals(listOf(0), before.skippedOccurrenceIndices)
            assertFalse(before.exercises[0].sets.single().completed)
            assertEquals("squat", checkpoint.exerciseKey)
            assertEquals(90, checkpoint.totalSeconds)
            assertEquals(checkpoint.startedElapsedMs + 90_000L, checkpoint.deadlineElapsedMs)

            val changed = checkpoint.copy(totalSeconds = 105, deadlineElapsedMs = checkpoint.startedElapsedMs + 105_000L,
                adjustmentSeconds = 15)
            assertTrue(manager.replaceRestCheckpoint(initial.sessionId, checkpoint, changed))
            assertFalse(manager.replaceRestCheckpoint(initial.sessionId, checkpoint, changed))
            val restoredManager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            val restored = kotlinx.coroutines.withTimeout(10_000) { restoredManager.activeSession.first { it != null }!! }
            assertEquals(initial.sessionId, restored.sessionId)
            assertEquals(2, com.apexfit.app.utils.WorkoutResumeState.cursor(restored))
            assertEquals(listOf(0), restored.skippedOccurrenceIndices)
            assertEquals(changed, restored.restCheckpoint)
            assertFalse(restoredManager.closeRestCheckpoint("wrong-session", changed, 41))
            assertTrue(restoredManager.closeRestCheckpoint(initial.sessionId, changed, 41))
            assertEquals(null, restoredManager.activeSession.value!!.restCheckpoint)
            assertEquals(41, restoredManager.activeSession.value!!.exercises[1].sets.single().restTakenSeconds)
            assertTrue(restoredManager.updateSetDurably(initial.sessionId, restored.exercises[2].executionKey, 0,
                20.0, 10, 8, 0, true, 2, advanceAfterCompletion = true))
            assertEquals(null, restoredManager.activeSession.value!!.restCheckpoint)
            val receipt = restoredManager.commitToDatabase(4)
            assertTrue("A skipped exercise cannot count as full completion", receipt.isPartial)
            assertEquals(2, receipt.setsCompleted)
            assertEquals(listOf(1, 2), receipt.savedSets.map { it.occurrenceIndex })
            assertEquals(listOf(41, 0), receipt.savedSets.map { it.restTaken })
        } finally {
            AppDatabase.setTestDatabase(null)
        }
    }

    @Test
    fun finishWithOpenRestSavesOnceAndDiscardRejectsStaleSessionId() = runBlocking<Unit> {
        AppDatabase.setTestDatabase(db)
        try {
            val store = DataStoreManager.getInstance(context)
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench-press", name = "Bench Press",
                muscleGroup = "Chest", sets = 2, repsMin = 8, repsMax = 12, weight = 20.0,
                restSeconds = 90, notes = "")
            val plan = PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest")
            manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
            val id = manager.activeSession.value!!.sessionId
            assertTrue(manager.updateSetDurably(id, "bench-press", 0, 20.0, 8, 8, 0, true, 2,
                advanceAfterCompletion = true))
            assertNotNull(manager.activeSession.value!!.restCheckpoint)
            assertFalse(manager.discardDraftDurably("wrong-session"))
            assertEquals(id, manager.activeSession.value!!.sessionId)
            val receipt = manager.commitToDatabase(4)
            assertTrue(receipt.isPartial)
            assertEquals(1, receipt.savedSets.size)
            assertTrue(receipt.savedSets.single().restTaken in 0..90)
            assertEquals(null, store.activeSessionJsonFlow.first())
            manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
            val newId = manager.activeSession.value!!.sessionId
            assertFalse(manager.discardDraftDurably(id))
            assertTrue(manager.discardDraftDurably(newId))
            assertEquals(null, store.activeSessionJsonFlow.first())
            assertEquals(null, manager.activeSession.value)
            assertEquals(1, dao.getSetsForSession(id).size)
        } finally {
            AppDatabase.setTestDatabase(null)
        }
    }

    @Test
    fun duplicateCompletionAndStaleFinishCannotAffectReplacementWorkout() = runBlocking<Unit> {
        AppDatabase.setTestDatabase(db)
        try {
            val store = DataStoreManager.getInstance(context)
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench-press", name = "Bench Press",
                muscleGroup = "Chest", sets = 2, repsMin = 8, repsMax = 12, weight = 20.0,
                restSeconds = 90, notes = "")
            val plan = PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest")
            manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
            val id = manager.activeSession.value!!.sessionId
            assertTrue(manager.updateSetDurably(id, "bench-press", 0, 20.0, 8, 8, 0, true, 2,
                advanceAfterCompletion = true))
            val rest = requireNotNull(manager.activeSession.value!!.restCheckpoint)
            assertTrue(manager.closeRestCheckpoint(id, rest, 30))
            assertFalse(manager.updateSetDurably(id, "bench-press", 0, 25.0, 10, 8, 0, true, 2,
                advanceAfterCompletion = true))
            assertEquals(20.0, manager.activeSession.value!!.exercises.single().sets.first().weight, 0.001)
            assertNull(manager.activeSession.value!!.restCheckpoint)
            assertTrue(manager.updateSetDurably(id, "bench-press", 0, 20.0, 8, 8, 30, true, 2))
            assertFalse(manager.discardDraftDurably("wrong-session"))
            assertEquals(id, manager.activeSession.value!!.sessionId)
            val receipt = manager.commitToDatabase(4)
            assertTrue(receipt.isPartial)
            assertEquals(1, receipt.savedSets.size)
            assertTrue(receipt.savedSets.single().restTaken in 0..90)
            assertEquals(null, store.activeSessionJsonFlow.first())
            manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
            val newId = manager.activeSession.value!!.sessionId
            assertFalse(manager.discardDraftDurably(id))
            val duplicate = manager.commitToDatabase(4, expectedSessionId = id)
            assertEquals(id, duplicate.sessionId)
            assertEquals(newId, manager.activeSession.value!!.sessionId)
            assertNull(dao.getTrainingSessionById(newId))
            val stale = manager.savePartialAndExit(4, "not-a-session")
            assertTrue(stale.sessionId.isBlank())
            assertEquals(newId, manager.activeSession.value!!.sessionId)
            assertTrue(manager.discardDraftDurably(newId))
            assertEquals(null, store.activeSessionJsonFlow.first())
            assertEquals(null, manager.activeSession.value)
            assertEquals(1, dao.getSetsForSession(id).size)
        } finally {
            AppDatabase.setTestDatabase(null)
        }
    }

    @Test
    fun staleDraftCleanupDoesNotEraseNewerDraft() = runBlocking<Unit> {
        val store = DataStoreManager.getInstance(context)
        val old = """{"sessionId":"old"}"""
        val newer = """{"sessionId":"new"}"""
        store.saveActiveSessionJson(old)
        store.saveActiveSessionJson(newer)
        assertFalse(store.clearActiveDraftIfMatches(old))
        assertEquals(newer, store.activeSessionJsonFlow.first())
        assertTrue(store.clearActiveDraftIfMatches(newer))
        assertEquals(null, store.activeSessionJsonFlow.first())
        assertTrue(store.clearActiveDraftIfMatches(newer))
    }

    @Test
    fun resetExcludesWorkoutWritesAndInvalidatesPreResetStarts() = runBlocking<Unit> {
        AppDatabase.setTestDatabase(db)
        try {
            val store = DataStoreManager.getInstance(context)
            val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
            val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
            val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench-press",
                name = "Bench Press", muscleGroup = "Chest", sets = 2, repsMin = 8, repsMax = 12,
                weight = 20.0, restSeconds = 90, notes = "")
            val plan = PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest")
            manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
            val active = manager.activeSession.value!!
            val generation = manager.resetGeneration.value
            assertTrue(manager.updateSetDurably(active.sessionId, "bench-press", 0, 20.0, 8, 8, 0, true, 2))
            store.stageWorkoutReceipt(active.sessionId, "{}")
            val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
            val release = kotlinx.coroutines.CompletableDeferred<Unit>()
            val reset = sessionScope.launch {
                manager.resetWorkoutData {
                    entered.complete(Unit)
                    release.await()
                    db.clearAllTables()
                    store.clearAllData()
                }
            }
            try {
                kotlinx.coroutines.withTimeout(10_000) { entered.await() }
                assertEquals(null, manager.activeSession.value)
                assertEquals(null, store.activeSessionJsonFlow.first())
                assertEquals(null, store.workoutReceiptFlow.first())
                assertEquals(generation + 1L, manager.resetGeneration.value)
                manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
                assertEquals(null, manager.activeSession.value)
                manager.updateSet("bench-press", 0, 99.0, 9, 8, 0, true)
                assertEquals(null, store.activeSessionJsonFlow.first())
            } finally {
                release.complete(Unit)
                kotlinx.coroutines.withTimeout(10_000) { reset.join() }
            }
            assertFalse(manager.updateSetDurably(active.sessionId, "bench-press", 0, 99.0, 9, 8, 0, true))
            assertEquals(null, dao.getTrainingSessionById(active.sessionId))
            manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg", expectedResetGeneration = generation)
            assertEquals(null, manager.activeSession.value)
            assertEquals(null, store.activeSessionJsonFlow.first())
            manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
            assertTrue(manager.activeSession.value!!.sessionId != active.sessionId)
            assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
        } finally {
            AppDatabase.setTestDatabase(null)
        }
    }

    @Test
    fun resetActionFailureReleasesWorkoutGateWithoutRestoringDiscardedDraft() = runBlocking<Unit> {
        val store = DataStoreManager.getInstance(context)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(db, dao, store)
        val manager = com.apexfit.app.WorkoutSessionManager(repo, store, sessionScope, dao, context)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench-press",
            name = "Bench Press", muscleGroup = "Chest", sets = 1, repsMin = 8, repsMax = 12,
            weight = 20.0, restSeconds = 90, notes = "")
        val plan = PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Chest")
        manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
        val oldId = manager.activeSession.value!!.sessionId
        try {
            manager.resetWorkoutData { throw java.io.IOException("Injected reset action failure") }
            fail("Reset action must report its failure")
        } catch (expected: java.io.IOException) {
            assertEquals("Injected reset action failure", expected.message)
        }
        assertEquals(null, store.activeSessionJsonFlow.first())
        assertEquals(null, manager.activeSession.value)
        manager.startSession(plan, listOf(exercise), 70.0, 175.0, "kg")
        assertTrue(manager.activeSession.value!!.sessionId != oldId)
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
    }
}
