package com.apexfit.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

import androidx.room.withTransaction
import com.apexfit.app.utils.AppConstants

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "apex_fit_preferences")

class DataStoreManager(context: Context) {
    private val context = context.applicationContext

    companion object {
        @Volatile private var instance: DataStoreManager? = null
        fun getInstance(context: Context): DataStoreManager =
            instance ?: synchronized(this) {
                instance ?: DataStoreManager(context.applicationContext).also { instance = it }
            }
        private val SET_LOAD_CONFIRMATIONS_KEY = stringSetPreferencesKey("strength_set_load_confirmations_v1")
        private val CUSTOM_FITNESS_GOALS_KEY = stringSetPreferencesKey("custom_fitness_goals_v1")
        private val MUSCLE_TARGET_HISTORY_KEY = stringSetPreferencesKey("muscle_target_history_v1")
        private val NUTRITION_DAY_CONFIRMATIONS_KEY = stringSetPreferencesKey("nutrition_day_confirmations_v1")
        val ONBOARDED_KEY = booleanPreferencesKey("onboarded")
        val USER_NAME_KEY = stringPreferencesKey("username")
        val GOAL_KEY = stringPreferencesKey("goal")
        val CURRENT_WEIGHT_KEY = doublePreferencesKey("current_weight")
        private val WEIGHT_BASELINE_KEY = doublePreferencesKey("weight_profile_baseline_kg")
        private val WEIGHT_BASELINE_RESOLVED_KEY = booleanPreferencesKey("weight_profile_baseline_resolved_v1")
        val GOAL_WEIGHT_KEY = doublePreferencesKey("goal_weight")
        val UNITS_KEY = stringPreferencesKey("units") // "kg" or "lbs"
        val CALORIE_TARGET_MANUAL_KEY = booleanPreferencesKey("calorie_target_manual")
        val CALORIE_TARGET_VALUE_KEY = intPreferencesKey("calorie_target_value")
        val EQUIPMENT_KEY = stringPreferencesKey("equipment_available") // comma-separated
        val HEIGHT_KEY = doublePreferencesKey("height")
        val AGE_KEY = intPreferencesKey("age")
        val SEX_KEY = stringPreferencesKey("sex")
        val WEEKLY_WORKOUTS_KEY = intPreferencesKey("weekly_workouts")
        val EXPERIENCE_KEY = stringPreferencesKey("training_experience")
        val PROTEIN_PREFERENCE_KEY = stringPreferencesKey("protein_preference")
        val DIETARY_RESTRICTIONS_KEY = stringPreferencesKey("dietary_restrictions")
        val FOOD_BUDGET_KEY = stringPreferencesKey("food_budget")
        val SUPPLEMENTS_KEY = stringPreferencesKey("supplements")
        val EXERCISES_SEEDED_KEY = booleanPreferencesKey("exercises_seeded")
        val ACTIVE_SESSION_JSON_KEY = stringPreferencesKey("active_session_json")
        private val WORKOUT_RECEIPT_ID_KEY = stringPreferencesKey("workout_receipt_id_v1")
        private val WORKOUT_RECEIPT_JSON_KEY = stringPreferencesKey("workout_receipt_json_v1")
        val WEIGHTS_NORMALIZED_KEY = booleanPreferencesKey("weights_normalized_v1")
        val EXERCISE_SEED_VERSION_KEY = intPreferencesKey("exercise_seed_version")
        val EXERCISE_SETS_CANONICALIZED_KEY = booleanPreferencesKey("exercise_sets_canonicalized_v1")
        val PLAN_EXERCISES_CANONICALIZED_KEY = booleanPreferencesKey("plan_exercises_canonicalized_v1")
    }

    internal data class StartupFlags(val seedVersion: Int, val weightsNormalized: Boolean,
                                     val setsCanonicalized: Boolean, val plansCanonicalized: Boolean)

    internal suspend fun startupFlags(): StartupFlags {
        val p = context.dataStore.data.first()
        return StartupFlags(p[EXERCISE_SEED_VERSION_KEY] ?: 0, p[WEIGHTS_NORMALIZED_KEY] ?: false,
            p[EXERCISE_SETS_CANONICALIZED_KEY] ?: false, p[PLAN_EXERCISES_CANONICALIZED_KEY] ?: false)
    }

    val weightsNormalizedFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[WEIGHTS_NORMALIZED_KEY] ?: false
    }.distinctUntilChanged()

    suspend fun markWeightsNormalized() {
        context.dataStore.edit { preferences ->
            preferences[WEIGHTS_NORMALIZED_KEY] = true
        }
    }

    suspend fun normalizeDataStoreWeights() {
        context.dataStore.edit { preferences ->
            val units = preferences[UNITS_KEY] ?: "kg"
            if (units.lowercase() in listOf("lb", "lbs")) {
                val currentW = preferences[CURRENT_WEIGHT_KEY]
                val goalW = preferences[GOAL_WEIGHT_KEY]
                if (currentW != null) preferences[CURRENT_WEIGHT_KEY] = currentW / AppConstants.KG_TO_LBS
                preferences[WEIGHT_BASELINE_KEY]?.let { preferences[WEIGHT_BASELINE_KEY] = it / AppConstants.KG_TO_LBS }
                if (goalW != null) preferences[GOAL_WEIGHT_KEY] = goalW / AppConstants.KG_TO_LBS
            }
            preferences[WEIGHTS_NORMALIZED_KEY] = true
        }
    }

    val isOnboardedFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[ONBOARDED_KEY] ?: false
    }.distinctUntilChanged()

    val experienceFlow = context.dataStore.data.map { it[EXPERIENCE_KEY] ?: "Beginner" }.distinctUntilChanged()
    val nutritionPreferencesFlow = context.dataStore.data.map {
        NutritionPreferences(it[PROTEIN_PREFERENCE_KEY] ?: "No preference",
            it[DIETARY_RESTRICTIONS_KEY] ?: "None", it[FOOD_BUDGET_KEY] ?: "Budget friendly",
            it[SUPPLEMENTS_KEY] ?: "None")
    }.distinctUntilChanged()

    val hasBodyDetailsFlow = context.dataStore.data.map { preferences ->
        preferences.contains(CURRENT_WEIGHT_KEY) && preferences.contains(HEIGHT_KEY) &&
            preferences.contains(AGE_KEY) && preferences.contains(SEX_KEY)
    }.distinctUntilChanged()

    val profileOnlySetupFlow = context.dataStore.data.map {
        it[booleanPreferencesKey("profile_only_setup")] ?: false
    }.distinctUntilChanged()

    suspend fun saveTrainingSetup(profile: OnboardingProfile?) {
        if (profile != null) {
            require(profile.trainingSetupValidationError() == null) { profile.trainingSetupValidationError().orEmpty() }
            require(profile.goal in listOf("Lose Fat", "Recomposition", "Gain Muscle"))
            require(profile.experience in OnboardingProfile.EXPERIENCE_LEVELS)
            require(profile.daysPerWeek in 2..5)
        }
        context.dataStore.edit {
            if (profile != null) {
                it[GOAL_KEY] = profile.goal
                it[EXPERIENCE_KEY] = profile.experience
                it[WEEKLY_WORKOUTS_KEY] = profile.daysPerWeek
                it[USER_NAME_KEY] = profile.name.trim()
                it[CURRENT_WEIGHT_KEY] = profile.weightKg
                it[WEIGHT_BASELINE_KEY] = profile.weightKg
                it[WEIGHT_BASELINE_RESOLVED_KEY] = true
                it[HEIGHT_KEY] = profile.heightCm
                it[AGE_KEY] = profile.age
                it[SEX_KEY] = profile.sex
                it[UNITS_KEY] = profile.units
                it[WEIGHTS_NORMALIZED_KEY] = true
            }
            // Store only supplied details. This flow does not generate a workout plan.
            it[booleanPreferencesKey("profile_only_setup")] = true
            it[ONBOARDED_KEY] = true
        }
    }

    suspend fun saveOnboardingProfile(profile: OnboardingProfile) {
        require(profile.validationError() == null) { profile.validationError().orEmpty() }
        context.dataStore.edit {
            it[USER_NAME_KEY] = profile.name.trim()
            it[GOAL_KEY] = profile.goal
            it[CURRENT_WEIGHT_KEY] = profile.weightKg
                it[WEIGHT_BASELINE_KEY] = profile.weightKg
                it[WEIGHT_BASELINE_RESOLVED_KEY] = true
            val startingGoalWeight = profile.targetWeightKg
            if (startingGoalWeight == null) it.remove(GOAL_WEIGHT_KEY)
            else it[GOAL_WEIGHT_KEY] = startingGoalWeight
            it[HEIGHT_KEY] = profile.heightCm
            it[AGE_KEY] = profile.age
            it[SEX_KEY] = profile.sex
            it[UNITS_KEY] = profile.units
            it[WEEKLY_WORKOUTS_KEY] = profile.daysPerWeek
            it[EXPERIENCE_KEY] = profile.experience
            it[PROTEIN_PREFERENCE_KEY] = profile.proteinPreference
            it[DIETARY_RESTRICTIONS_KEY] = profile.dietaryRestrictions
            it[FOOD_BUDGET_KEY] = profile.foodBudget
            it[SUPPLEMENTS_KEY] = profile.supplements
            // New onboarding already stores kilograms, including imperial-display profiles.
            it[WEIGHTS_NORMALIZED_KEY] = true
            it[ONBOARDED_KEY] = true
        }
    }

    suspend fun saveSettingsProfile(
        name: String, goal: String, units: String, equipment: String,
        height: Double, age: Int, sex: String, currentWeightKg: Double,
        goalWeightKg: Double, manualCalories: Boolean, calories: Int,
        weeklyWorkouts: Int? = null
    ) {
        context.dataStore.edit {
            it[USER_NAME_KEY] = name
            it[GOAL_KEY] = goal
            it[UNITS_KEY] = units
            it[EQUIPMENT_KEY] = equipment
            it[HEIGHT_KEY] = height
            it[AGE_KEY] = age
            it[SEX_KEY] = sex
            // Initialize a profile only if no baseline/preferences have ever been recorded.
            if (!it.contains(CURRENT_WEIGHT_KEY) && it[WEIGHT_BASELINE_RESOLVED_KEY] != true) {
                it[CURRENT_WEIGHT_KEY] = currentWeightKg
                it[WEIGHT_BASELINE_KEY] = currentWeightKg
                it[WEIGHT_BASELINE_RESOLVED_KEY] = true
            }
            it[GOAL_WEIGHT_KEY] = goalWeightKg
            it[CALORIE_TARGET_MANUAL_KEY] = manualCalories
            it[CALORIE_TARGET_VALUE_KEY] = calories
            weeklyWorkouts?.let { sessions -> it[WEEKLY_WORKOUTS_KEY] = sessions }
        }
    }

    val isExercisesSeededFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[EXERCISES_SEEDED_KEY] ?: false
    }.distinctUntilChanged()

    suspend fun setExercisesSeeded(seeded: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[EXERCISES_SEEDED_KEY] = seeded
        }
    }

    val exerciseSeedVersionFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[EXERCISE_SEED_VERSION_KEY] ?: 0
    }.distinctUntilChanged()

    suspend fun setExerciseSeedVersion(version: Int) {
        context.dataStore.edit { preferences ->
            preferences[EXERCISE_SEED_VERSION_KEY] = version
        }
    }

    val usernameFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[USER_NAME_KEY] ?: ""
    }.distinctUntilChanged()

    val goalFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[GOAL_KEY] ?: "Gain Muscle"
    }.distinctUntilChanged()

    val currentWeightFlow: Flow<Double> = context.dataStore.data.map { preferences ->
        preferences[CURRENT_WEIGHT_KEY] ?: com.apexfit.app.UserDefaults.WEIGHT_KG
    }.distinctUntilChanged()

    // Legacy installations may have a cached measurement in current_weight.
    // When history exists, do not promote that cache to an onboarding baseline.
    val weightBaselineFlow: Flow<Double?> = context.dataStore.data.map { prefs ->
        prefs[WEIGHT_BASELINE_KEY] ?: if (prefs[WEIGHT_BASELINE_RESOLVED_KEY] == true) null else prefs[CURRENT_WEIGHT_KEY]
    }.distinctUntilChanged()

    suspend fun resolveWeightBaseline(hasHistory: Boolean) {
        context.dataStore.edit { prefs ->
            if (prefs[WEIGHT_BASELINE_RESOLVED_KEY] != true) {
                if (!hasHistory) prefs[CURRENT_WEIGHT_KEY]?.let { prefs[WEIGHT_BASELINE_KEY] = it }
                prefs[WEIGHT_BASELINE_RESOLVED_KEY] = true
            }
        }
    }

    val explicitGoalWeightFlow: Flow<Double?> = context.dataStore.data.map { preferences ->
        preferences[GOAL_WEIGHT_KEY]
    }.distinctUntilChanged()

    // Legacy/UI convenience flow. Calculation code that needs to distinguish
    // "no target supplied" from an explicit target must use explicitGoalWeightFlow.
    val goalWeightFlow: Flow<Double> = context.dataStore.data.map { preferences ->
        preferences[GOAL_WEIGHT_KEY] ?: com.apexfit.app.UserDefaults.WEIGHT_KG
    }.distinctUntilChanged()

    val unitsFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[UNITS_KEY] ?: "kg"
    }.distinctUntilChanged()

    val heightFlow: Flow<Double> = context.dataStore.data.map { preferences ->
        preferences[HEIGHT_KEY] ?: com.apexfit.app.UserDefaults.HEIGHT_CM
    }.distinctUntilChanged()

    val ageFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[AGE_KEY] ?: com.apexfit.app.UserDefaults.AGE_YEARS
    }.distinctUntilChanged()

    val sexFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[SEX_KEY] ?: "male"
    }.distinctUntilChanged()

    val weeklyWorkoutsFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[WEEKLY_WORKOUTS_KEY] ?: 3
    }.distinctUntilChanged()

    val calorieTargetManualFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[CALORIE_TARGET_MANUAL_KEY] ?: false
    }.distinctUntilChanged()

    val calorieTargetValueFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[CALORIE_TARGET_VALUE_KEY] ?: com.apexfit.app.UserDefaults.CALORIES
    }.distinctUntilChanged()

    val equipmentFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[EQUIPMENT_KEY] ?: com.apexfit.app.UserDefaults.DEFAULT_EQUIPMENT
    }.distinctUntilChanged()

    // Architecture Note (Fix D-L5): ActiveSession is currently persisted as a serialized Gson JSON string
    // in Preferences DataStore (ACTIVE_SESSION_JSON_KEY). While functional for crash recovery, storing
    // structured relational session data in Preferences DataStore is fragile. This should eventually
    // be migrated to a dedicated Room table (or DataStore Proto) with structured schema and type safety.
    val activeSessionJsonFlow: Flow<String?> = context.dataStore.data.map { preferences ->
        preferences[ACTIVE_SESSION_JSON_KEY]
    }.distinctUntilChanged()

    suspend fun saveActiveSessionJson(json: String?) {
        context.dataStore.edit { preferences ->
            if (json == null) {
                preferences.remove(ACTIVE_SESSION_JSON_KEY)
            } else {
                preferences[ACTIVE_SESSION_JSON_KEY] = json
            }
        }
    }

    /** Compare the exact saved draft, so cleanup cannot erase a newer workout. */
    suspend fun clearActiveDraftIfMatches(expectedJson: String): Boolean {
        val result = context.dataStore.edit { preferences ->
            if (preferences[ACTIVE_SESSION_JSON_KEY] == expectedJson) {
                preferences.remove(ACTIVE_SESSION_JSON_KEY)
            }
        }
        return result[ACTIVE_SESSION_JSON_KEY] == null
    }

    /** A staged receipt is visible only if Room confirms the matching workout ID. */
    val workoutReceiptFlow: Flow<Pair<String, String>?> = context.dataStore.data.map { preferences ->
        val id = preferences[WORKOUT_RECEIPT_ID_KEY]
        val json = preferences[WORKOUT_RECEIPT_JSON_KEY]
        if (id != null && json != null) id to json else null
    }.distinctUntilChanged()

    suspend fun stageWorkoutReceipt(sessionId: String, json: String) {
        context.dataStore.edit { preferences ->
            preferences[WORKOUT_RECEIPT_ID_KEY] = sessionId
            preferences[WORKOUT_RECEIPT_JSON_KEY] = json
        }
    }

    suspend fun dismissWorkoutReceipt(sessionId: String) {
        context.dataStore.edit { preferences ->
            if (preferences[WORKOUT_RECEIPT_ID_KEY] == sessionId) {
                preferences.remove(WORKOUT_RECEIPT_ID_KEY)
                preferences.remove(WORKOUT_RECEIPT_JSON_KEY)
            }
        }
    }

    /** Clear only the workout recovery journal before a confirmed full reset. */
    suspend fun clearWorkoutRecoveryData() {
        context.dataStore.edit { preferences ->
            preferences.remove(ACTIVE_SESSION_JSON_KEY)
            preferences.remove(WORKOUT_RECEIPT_ID_KEY)
            preferences.remove(WORKOUT_RECEIPT_JSON_KEY)
        }
    }

    suspend fun beginWorkoutDraft(json: String) {
        context.dataStore.edit { preferences ->
            preferences[ACTIVE_SESSION_JSON_KEY] = json
            preferences.remove(WORKOUT_RECEIPT_ID_KEY)
            preferences.remove(WORKOUT_RECEIPT_JSON_KEY)
        }
    }

    suspend fun saveOnboardingData(
        username: String,
        goal: String,
        currentWeight: Double,
        goalWeight: Double,
        height: Double = com.apexfit.app.UserDefaults.HEIGHT_CM,
        age: Int = com.apexfit.app.UserDefaults.AGE_YEARS,
        sex: String = "male",
        weeklyWorkouts: Int = 3
    ) {
        context.dataStore.edit { preferences ->
            preferences[USER_NAME_KEY] = username
            preferences[GOAL_KEY] = goal
            preferences[CURRENT_WEIGHT_KEY] = currentWeight
            preferences[WEIGHTS_NORMALIZED_KEY] = true
            preferences[WEIGHT_BASELINE_KEY] = currentWeight
            preferences[WEIGHT_BASELINE_RESOLVED_KEY] = true
            preferences[GOAL_WEIGHT_KEY] = goalWeight
             preferences[ONBOARDED_KEY] = true
            preferences[HEIGHT_KEY] = height
            preferences[AGE_KEY] = age
            preferences[SEX_KEY] = sex
            preferences[WEEKLY_WORKOUTS_KEY] = weeklyWorkouts
        }
    }

    suspend fun saveWeeklyWorkouts(workouts: Int) {
        context.dataStore.edit { preferences ->
            preferences[WEEKLY_WORKOUTS_KEY] = workouts
        }
    }

    suspend fun saveBiologicalParameters(height: Double, age: Int, sex: String) {
        context.dataStore.edit { preferences ->
            preferences[HEIGHT_KEY] = height
            preferences[AGE_KEY] = age
            preferences[SEX_KEY] = sex
        }
    }

    suspend fun saveUsername(name: String) {
        context.dataStore.edit { preferences ->
            preferences[USER_NAME_KEY] = name
        }
    }

    suspend fun saveGoal(goal: String) {
        context.dataStore.edit { preferences ->
            preferences[GOAL_KEY] = goal
        }
    }

    suspend fun saveCurrentWeight(current: Double) {
        context.dataStore.edit { preferences ->
            preferences[CURRENT_WEIGHT_KEY] = current
        }
    }

    suspend fun saveGoalWeight(goal: Double) {
        context.dataStore.edit { preferences -> preferences[GOAL_WEIGHT_KEY] = goal }
    }

    suspend fun saveWeight(current: Double, goal: Double) {
        context.dataStore.edit { preferences ->
            preferences[CURRENT_WEIGHT_KEY] = current
            preferences[GOAL_WEIGHT_KEY] = goal
        }
    }

    suspend fun saveUnits(units: String) {
        context.dataStore.edit { preferences ->
            preferences[UNITS_KEY] = units
        }
    }

    suspend fun saveCalorieTargets(manual: Boolean, value: Int) {
        context.dataStore.edit { preferences ->
            preferences[CALORIE_TARGET_MANUAL_KEY] = manual
            preferences[CALORIE_TARGET_VALUE_KEY] = value
        }
    }

    suspend fun saveEquipment(equipment: String) {
        context.dataStore.edit { preferences ->
            preferences[EQUIPMENT_KEY] = equipment
        }
    }

    val nutritionDayConfirmationsFlow: Flow<Map<String, String>> = context.dataStore.data.map { preferences ->
        preferences[NUTRITION_DAY_CONFIRMATIONS_KEY].orEmpty().mapNotNull { value ->
            val parts = value.split(":", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else null
        }.toMap()
    }.distinctUntilChanged()

    suspend fun setNutritionDayConfirmation(date: String, fingerprint: String?) {
        require(java.time.LocalDate.parse(date).isBefore(java.time.LocalDate.now()))
        require(fingerprint == null || fingerprint.matches(Regex("[0-9a-f]{64}")))
        context.dataStore.edit { preferences ->
            val updated = preferences[NUTRITION_DAY_CONFIRMATIONS_KEY].orEmpty()
                .filterNot { it.substringBefore(':') == date }.toMutableSet()
            if (fingerprint != null) updated.add("$date:$fingerprint")
            preferences[NUTRITION_DAY_CONFIRMATIONS_KEY] = updated
        }
    }

    val muscleTargetHistoryFlow: Flow<List<com.apexfit.app.utils.MuscleTargetRevision>> =
        context.dataStore.data.map { preferences ->
            com.apexfit.app.utils.MuscleTargetHistory.decode(preferences[MUSCLE_TARGET_HISTORY_KEY].orEmpty())
        }.distinctUntilChanged()

    suspend fun scheduleMuscleTarget(muscle: String, target: Int?, expectedWeek: java.time.LocalDate) {
        context.dataStore.edit { preferences ->
            val today = java.time.LocalDate.now()
            require(expectedWeek == com.apexfit.app.utils.MuscleTargetHistory.nextWeek(today)) {
                "The calendar week changed. Reopen the target editor."
            }
            val history = com.apexfit.app.utils.MuscleTargetHistory.decode(preferences[MUSCLE_TARGET_HISTORY_KEY].orEmpty())
            preferences[MUSCLE_TARGET_HISTORY_KEY] = com.apexfit.app.utils.MuscleTargetHistory.encode(
                com.apexfit.app.utils.MuscleTargetHistory.schedule(history, muscle, target, today)
            )
        }
    }

    val setLoadConfirmationsFlow: Flow<Map<Long, com.apexfit.app.utils.SetLoadConfirmation>> =
        context.dataStore.data.map {
            com.apexfit.app.utils.LoadConfirmations.decodeAll(it[SET_LOAD_CONFIRMATIONS_KEY].orEmpty())
        }.distinctUntilChanged()

    suspend fun confirmSetLoad(id: Long, confirmation: com.apexfit.app.utils.SetLoadConfirmation?) {
        require(id > 0)
        require(confirmation == null || (confirmation.setId == id &&
            com.apexfit.app.utils.LoadConfirmations.decode(com.apexfit.app.utils.LoadConfirmations.encode(confirmation)) != null))
        context.dataStore.edit { preferences ->
            val next = preferences[SET_LOAD_CONFIRMATIONS_KEY].orEmpty()
                .filterNot { it.substringBefore('|') == id.toString() }.toMutableSet()
            if (confirmation != null) next.add(com.apexfit.app.utils.LoadConfirmations.encode(confirmation))
            preferences[SET_LOAD_CONFIRMATIONS_KEY] = next
        }
    }

    val customFitnessGoalsFlow: Flow<List<com.apexfit.app.utils.FitnessGoal>> =
        context.dataStore.data.map {
            com.apexfit.app.utils.CustomFitnessGoals.decodeAll(it[CUSTOM_FITNESS_GOALS_KEY].orEmpty())
        }.distinctUntilChanged()

    suspend fun insertCustomFitnessGoal(goal: com.apexfit.app.utils.FitnessGoal) {
        require(goal.start == java.time.LocalDate.now().plusDays(1))
        require(com.apexfit.app.utils.CustomFitnessGoals.decode(com.apexfit.app.utils.CustomFitnessGoals.encode(goal)) == goal)
        context.dataStore.edit { preferences ->
            val history = com.apexfit.app.utils.CustomFitnessGoals.decodeAll(preferences[CUSTOM_FITNESS_GOALS_KEY].orEmpty())
            check(history.none { it.id == goal.id })
            preferences[CUSTOM_FITNESS_GOALS_KEY] = (history + goal).map(com.apexfit.app.utils.CustomFitnessGoals::encode).toSet()
        }
    }

    suspend fun archiveCustomFitnessGoal(id: String) {
        context.dataStore.edit { preferences ->
            val history = com.apexfit.app.utils.CustomFitnessGoals.decodeAll(preferences[CUSTOM_FITNESS_GOALS_KEY].orEmpty())
            preferences[CUSTOM_FITNESS_GOALS_KEY] = history.map {
                if (it.id == id && it.archivedOn == null) it.copy(archivedOn = java.time.LocalDate.now()) else it
            }.map(com.apexfit.app.utils.CustomFitnessGoals::encode).toSet()
        }
    }

    suspend fun deleteCustomFitnessGoal(id: String) {
        context.dataStore.edit { preferences ->
            val history = com.apexfit.app.utils.CustomFitnessGoals.decodeAll(preferences[CUSTOM_FITNESS_GOALS_KEY].orEmpty())
            preferences[CUSTOM_FITNESS_GOALS_KEY] = history.filterNot { it.id == id }
                .map(com.apexfit.app.utils.CustomFitnessGoals::encode).toSet()
        }
    }

    suspend fun clearAllData() {
        context.dataStore.edit { preferences ->
            preferences.clear()
        }
    }

    /**
     * AUDIT FIX (BUG-V4-015): one-time canonicalization of exercise_set weights
     * and PR values for users who had lb data written by a pre-v21 build.
     * Runs once per install; kg users are untouched.
     *
     * @param dao FitnessDao to execute the DAO update queries
     * @param isImperial true if the user's preferred unit is lb/lbs
     */
    suspend fun canonicalizeExerciseSetWeightsIfNeeded(
        dao: com.apexfit.app.data.FitnessDao,
        isImperial: Boolean,
        db: com.apexfit.app.data.AppDatabase = com.apexfit.app.data.AppDatabase.getDatabase(context)
    ) {
        val alreadyCanonicalized = context.dataStore.data.map { it[EXERCISE_SETS_CANONICALIZED_KEY] ?: false }.first()
        if (alreadyCanonicalized) return

        val needsCanonicalization = dao.countExerciseSetsWithImperialUnit() > 0
        if (!needsCanonicalization) {
            context.dataStore.edit { it[EXERCISE_SETS_CANONICALIZED_KEY] = true }
            return
        }

        // Convert based on the unit stored on each row, not the user's current
        // display preference. A user can switch back to kg before upgrading.
        db.withTransaction {
            // PR conversion must happen before the set rows are relabelled to kg,
            // because the query scopes PRs to exercises that still have lb rows.
            dao.convertImperialPersonalRecordValuesToKg()
            dao.convertAllExerciseSetWeightsToKg()
        }
        context.dataStore.edit { it[EXERCISE_SETS_CANONICALIZED_KEY] = true }
    }

    suspend fun canonicalizePlanExerciseWeightsIfNeeded(
        dao: com.apexfit.app.data.FitnessDao,
        isImperial: Boolean,
        db: com.apexfit.app.data.AppDatabase = com.apexfit.app.data.AppDatabase.getDatabase(context)
    ) {
        val alreadyCanonicalized = context.dataStore.data.map { it[PLAN_EXERCISES_CANONICALIZED_KEY] ?: false }.first()
        if (alreadyCanonicalized) return

        val needsCanonicalization = dao.countPlanExercisesWithImperialUnit() > 0
        if (!needsCanonicalization) {
            context.dataStore.edit { it[PLAN_EXERCISES_CANONICALIZED_KEY] = true }
            return
        }

        // The row's weight_unit is authoritative; display preference is not.
        db.withTransaction {
            dao.convertAllPlanExerciseWeightsToKg()
        }
        context.dataStore.edit { it[PLAN_EXERCISES_CANONICALIZED_KEY] = true }
    }
}
