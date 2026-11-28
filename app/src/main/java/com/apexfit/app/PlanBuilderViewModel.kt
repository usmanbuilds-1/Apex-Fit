@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package com.apexfit.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.apexfit.app.data.*
import com.apexfit.app.domain.repository.FitnessRepository
import com.apexfit.app.ui.models.UiState
import com.apexfit.app.utils.ExerciseCatalogFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlanBuilderViewModel @Inject constructor(
    application: Application,
    private val repository: FitnessRepository,
    private val dataStore: DataStoreManager,
    private val dao: FitnessDao
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(
            com.apexfit.app.data.AppDatabase.getDatabase(application),
            com.apexfit.app.data.AppDatabase.getDatabase(application).fitnessDao(),
            com.apexfit.app.data.DataStoreManager.getInstance(application)
        ),
        dataStore = com.apexfit.app.data.DataStoreManager.getInstance(application),
        dao = com.apexfit.app.data.AppDatabase.getDatabase(application).fitnessDao()
    )

    private val db: AppDatabase get() = AppDatabase.getDatabase(getApplication())

    private val sessionIdCounter = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())

    private fun nextSessionId(): Long = sessionIdCounter.incrementAndGet()

    fun generateNewSessionId(): Long = nextSessionId()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existing = dao.getAllPlans()
                if (existing.isEmpty() && dataStore.isOnboardedFlow.first() && !dataStore.profileOnlySetupFlow.first()) {
                    seedDefaultWorkoutPlan()
                }
            } catch (e: Exception) {
                android.util.Log.e("PlanBuilderViewModel", "Failed to seed default plan: ${e.message}", e)
            }
        }
    }

    val units = dataStore.unitsFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "kg")
    val equipmentAvailable = dataStore.equipmentFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "Barbell,Dumbbell,Cable,Machine")

    val exerciseLibrary: StateFlow<UiState<List<Exercise>>> = dao.getAllExercisesFlow()
        .map { UiState.Success(it) as UiState<List<Exercise>> }
        .catch { emit(UiState.Error(it.localizedMessage ?: "Unknown error")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    // Training State (Plans, Sessions)
    val workoutPlans = repository.getWorkoutPlans().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    // Fix D-L7: Cached single-subscription flow at ViewModel level
    private val cachedActivePlan: StateFlow<WorkoutPlan?> = repository.getActivePlan()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val calendarDate = com.apexfit.app.utils.DateTimeUtils.todayDateFlow()
        .map { java.time.LocalDate.parse(it) }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), java.time.LocalDate.now())
    private val allCycleSessions: StateFlow<List<PlanSession>> = cachedActivePlan.flatMapLatest { plan ->
        if (plan != null) dao.getSessionsForPlanFlow(plan.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val cachedActivePlanSessions: StateFlow<List<PlanSession>> = combine(cachedActivePlan, allCycleSessions, calendarDate) { plan, sessions, date ->
        if (plan == null) emptyList() else com.apexfit.app.utils.WorkoutSchedule.weekSessions(plan, sessions.filter { it.planId == plan.id }, date)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val activeCycleWeek = combine(cachedActivePlan, calendarDate) { plan, date ->
        plan?.let { com.apexfit.app.utils.WorkoutSchedule.cycleWeek(it, date) } ?: 1
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1)
    val activeScheduleDate = calendarDate
    val activeAllCycleSessions = combine(cachedActivePlan, allCycleSessions) { plan, sessions ->
        UiState.Success(if (plan == null) emptyList() else sessions.filter { it.planId == plan.id }) as UiState<List<PlanSession>>
    }.catch { emit(UiState.Error(it.localizedMessage ?: "Unknown error")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    val activePlan: StateFlow<UiState<WorkoutPlan?>> = cachedActivePlan
        .map { UiState.Success(it) as UiState<WorkoutPlan?> }
        .catch { emit(UiState.Error(it.localizedMessage ?: "Unknown error")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    val activePlanSessions: StateFlow<UiState<List<PlanSession>>> = cachedActivePlanSessions
        .map { UiState.Success(it) as UiState<List<PlanSession>> }
        .catch { emit(UiState.Error(it.localizedMessage ?: "Unknown error")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    // Plan Builder Editing State
    val planBuilderSessions = MutableStateFlow<List<PlanSession>>(emptyList())
    val planBuilderExercises = MutableStateFlow<List<PlanExercise>>(emptyList())
    private val _isInitialized = java.util.concurrent.atomic.AtomicBoolean(false)
    val isInitialized: Boolean get() = _isInitialized.get()

    fun initializePlanBuilder(plan: WorkoutPlan?, sessions: List<PlanSession>, exercises: List<PlanExercise>) {
        if (!_isInitialized.compareAndSet(false, true)) return
        planBuilderSessions.value = sessions
        planBuilderExercises.value = exercises
    }

    fun resetPlanBuilder() {
        _isInitialized.set(false)
        planBuilderSessions.value = emptyList()
        planBuilderExercises.value = emptyList()
    }

    fun addSession(session: PlanSession) {
        planBuilderSessions.value = planBuilderSessions.value + session
    }

    fun updateSession(session: PlanSession) {
        planBuilderSessions.value = planBuilderSessions.value.map { if (it.id == session.id) session else it }
    }

    fun deleteSession(sessionId: Long) {
        planBuilderSessions.value = planBuilderSessions.value.filter { it.id != sessionId }
        planBuilderExercises.value = planBuilderExercises.value.filter { it.planSessionId != sessionId }
    }

    fun addExercise(exercise: PlanExercise) {
        planBuilderExercises.value = planBuilderExercises.value + exercise
    }

    fun addCustomExercise(planExercise: PlanExercise): kotlinx.coroutines.Job {
        val generation = com.apexfit.app.utils.LocalResetCoordinator.currentGeneration()
        return viewModelScope.launch {
            try { com.apexfit.app.utils.LocalDataGate.mutate(generation) { db.withTransaction {
        val slug = com.apexfit.app.utils.exerciseNameToSlug(planExercise.name)
        val existing = dao.getExerciseById(slug)
        if (existing == null) {
            dao.insertExercises(listOf(
                Exercise(
                    id = slug,
                    name = planExercise.name,
                    category = "User Created",
                    primaryMuscle = planExercise.muscleGroup,
                    secondaryMuscles = emptyList(),
                    equipmentRequired = "Unknown",
                    isBilateral = 1,
                    isUserCreated = 1,
                    isDeleted = 0,
                    createdAt = System.currentTimeMillis()
                )
            ))
            dao.insertExerciseMetadata(ExerciseMetadata(exerciseId = slug))
        }
        addExercise(planExercise)
            } } } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { android.util.Log.w("PlanBuilderViewModel", "Custom exercise save rejected") }
        }
    }

    fun updateExercise(exercise: PlanExercise) {
        planBuilderExercises.value = planBuilderExercises.value.map { if (it.id == exercise.id) exercise else it }
    }

    suspend fun substituteScheduledExercise(original: PlanExercise, replacement: Exercise): Boolean {
        val generation = com.apexfit.app.utils.LocalResetCoordinator.currentGeneration()
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            try {
                com.apexfit.app.utils.LocalDataGate.mutate(generation) { db.withTransaction {
                    val current = dao.getExercisesForSession(original.planSessionId)
                        .firstOrNull { it.id == original.id && it.exerciseId == original.exerciseId }
                        ?: return@withTransaction false
                    val target = dao.getExerciseById(replacement.id)?.takeIf { it.isDeleted == 0 }
                        ?: return@withTransaction false
                    val rest = dao.getMetadataForExercise(target.id)?.defaultRestSeconds
                        ?.takeIf { it > 0 } ?: current.restSeconds
                    dao.updatePlanExercise(current.copy(
                        exerciseId = target.id, name = target.name, muscleGroup = target.primaryMuscle,
                        weight = 0.0, restSeconds = rest, notes = ""
                    ))
                    val session = selectedDaySession.value?.takeIf { it.id == current.planSessionId }
                    if (session != null) {
                        val focus = dao.getExercisesForSession(session.id)
                            .map { it.muscleGroup }.distinct().joinToString(", ")
                        dao.updatePlanSession(session.copy(focus = focus))
                    }
                    true
                } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("PlanBuilderViewModel", "Unable to substitute exercise", e)
                false
            }
        }

    }

    fun configurePermanentGroup(sessionId: Long, expectedIds: List<Long>, key: String,
                                memberIds: List<Long>, transition: Int, round: Int): Boolean {
        val before = planBuilderExercises.value
        val after = com.apexfit.app.utils.PermanentWorkoutGroups.configure(
            before, sessionId, expectedIds, key, memberIds, transition, round) ?: return false
        return planBuilderExercises.compareAndSet(before, after)
    }

    fun removePermanentGroup(sessionId: Long, key: String) {
        val before = planBuilderExercises.value
        planBuilderExercises.compareAndSet(before,
            com.apexfit.app.utils.PermanentWorkoutGroups.remove(before, sessionId, key))
    }

    fun deleteExercise(exerciseId: Long) {
        val before = planBuilderExercises.value
        planBuilderExercises.compareAndSet(before,
            com.apexfit.app.utils.PermanentWorkoutGroups.deleteOccurrence(before, exerciseId))
    }

    fun getSessionById(id: Long): PlanSession? {
        return planBuilderSessions.value.find { it.id == id }
    }

    fun getExerciseById(id: Long): PlanExercise? {
        return planBuilderExercises.value.find { it.id == id }
    }

    fun reorderSession(index: Int, moveUp: Boolean) {
        val list = planBuilderSessions.value.toMutableList()
        val swapIndex = if (moveUp) index - 1 else index + 1
        if (swapIndex in list.indices) {
            val temp = list[index]
            list[index] = list[swapIndex]
            list[swapIndex] = temp
            planBuilderSessions.value = list
        }
    }

    private val _selectedDayOfWeek = MutableStateFlow(java.time.LocalDate.now().dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH))
    val selectedDayOfWeek: StateFlow<String> = _selectedDayOfWeek.asStateFlow()

    val allPlanExercises = dao.getAllPlanExercisesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedDaySession = combine(cachedActivePlanSessions, _selectedDayOfWeek) { sessions, day ->
        sessions.firstOrNull { it.day.equals(day, ignoreCase = true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val selectedDayExercises = selectedDaySession.flatMapLatest { session ->
        if (session != null) repository.getExercisesForSession(session.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayExercises: StateFlow<UiState<List<PlanExercise>>> = repository.todayExercisesFlow
        .map { UiState.Success(it) as UiState<List<PlanExercise>> }
        .catch { emit(UiState.Error(it.localizedMessage ?: "Unknown error")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    fun selectDay(day: String) {
        _selectedDayOfWeek.value = day
        _activeSubstIndex.value = -1
        _substitutionList.value = emptyList()
    }

    // Hoisted TrainScreen UI state
    private val _activeSubstIndex = MutableStateFlow<Int?>(-1)
    val activeSubstIndex: StateFlow<Int?> = _activeSubstIndex.asStateFlow()

    private val _substitutionList = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val substitutionList: StateFlow<List<Pair<String, String>>> = _substitutionList.asStateFlow()

    fun selectSubstIndex(index: Int?) {
        _activeSubstIndex.value = index
    }

    fun setSubstitutionList(list: List<Pair<String, String>>) {
        _substitutionList.value = list
    }

    suspend fun exerciseDefaultRestSeconds(exerciseId: String): Int? =
        dao.getMetadataForExercise(exerciseId)?.defaultRestSeconds?.takeIf { it > 0 }

    fun loadSubstitutionSuggestions(muscleGroup: String, exerciseName: String) {
        viewModelScope.launch {
            _substitutionList.value = getSubstitutionSuggestions(muscleGroup, exerciseName)
        }
    }

    suspend fun getSubstitutionSuggestions(pattern: String, currentEx: String): List<Pair<String, String>> {
        val muscleGroup = pattern
        val exerciseName = currentEx
        val exercises = (exerciseLibrary.value as? UiState.Success)?.data ?: return emptyList()
        val equipment = equipmentAvailable.value
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        return ExerciseCatalogFilter.filter(
            exercises = exercises,
            equipment = equipment,
            muscle = muscleGroup,
            includeSecondaryMuscleMatches = false
        )
            .asSequence()
            .map { it.exercise }
            .filterNot { it.name == exerciseName }
            .take(5)
            .map { it.name to "Alternative targeting ${it.primaryMuscle} (${it.equipmentRequired})." }
            .toList()
    }

    suspend fun loadPlanForEditing(id: Long): Triple<WorkoutPlan, List<PlanSession>, List<PlanExercise>> {
        val plan = requireNotNull(dao.getAllPlans().firstOrNull { it.id == id }) { "Plan not found" }
        val sessions = dao.getSessionsForPlan(id)
        val exercises = sessions.flatMap { dao.getExercisesForSession(it.id) }
        return Triple(plan, sessions, exercises)
    }

    suspend fun updateWorkoutPlan(
        plan: WorkoutPlan,
        sessions: List<PlanSession>,
        exercises: List<PlanExercise>
    ) = com.apexfit.app.utils.LocalDataGate.mutate(com.apexfit.app.utils.LocalResetCoordinator.currentGeneration()) {
        repository.updateWorkoutPlan(plan, sessions, exercises)
    }

    fun activatePlan(planId: Long): kotlinx.coroutines.Job {
        val generation = com.apexfit.app.utils.LocalResetCoordinator.currentGeneration()
        return viewModelScope.launch {
        try { com.apexfit.app.utils.LocalDataGate.mutate(generation) {
        // AUDIT FIX (BUG-V4-009): wrap in a transaction so deactivate + activate
        // are atomic — a crash between the two calls cannot leave all plans inactive.
        db.withTransaction {
            if (dao.getAllPlans().none { it.id == planId }) return@withTransaction
            dao.deactivateAllPlans()
            dao.initializeCycleAnchor(planId, com.apexfit.app.utils.WorkoutSchedule.monday(java.time.LocalDate.now()).toString())
            dao.activatePlan(planId)
            com.apexfit.app.utils.ScheduleLedger.capture(db)
        }
    }

        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { android.util.Log.w("PlanBuilderViewModel", "Plan activation rejected") }
        }
    }

    suspend fun seedDefaultWorkoutPlan() {
        if (dao.getAllPlans().isNotEmpty()) return
        // The application seeds asynchronously; a plan must not reference exercises
        // until the library is present. Seed is safe to repeat and preserves custom entries.
        com.apexfit.app.utils.SeedService.seed(getApplication())
        db.withTransaction {
        if (dao.getAllPlans().isNotEmpty()) return@withTransaction
        val plan = WorkoutPlan(
            id = 0,
            name = "Scientific Hypertrophy Split",
            goal = "Gain Muscle",
            isActive = true,
            createdAt = System.currentTimeMillis()
        )

        val generatedPlanId = dao.insertWorkoutPlan(plan)
        
        val sessions = listOf(
            PlanSession(id = 0, planId = generatedPlanId, label = "Upper A", day = "Monday", focus = "Chest, Back, Arms"),
            PlanSession(id = 0, planId = generatedPlanId, label = "Lower A", day = "Tuesday", focus = "Quads, Hamstrings, Calves"),
            PlanSession(id = 0, planId = generatedPlanId, label = "Upper B", day = "Thursday", focus = "Shoulders, Chest, Back"),
            PlanSession(id = 0, planId = generatedPlanId, label = "Lower B", day = "Friday", focus = "Hamstrings, Glutes, Quads")
        )

        val sessionIds = dao.insertPlanSessions(sessions)
        val upperASessionId = sessionIds[0]
        val lowerASessionId = sessionIds[1]
        val upperBSessionId = sessionIds[2]
        val lowerBSessionId = sessionIds[3]

        val exercises = listOf(
            // Monday - Upper A
            PlanExercise(id = 0, planSessionId = upperASessionId, name = "Incline Barbell Bench Press", muscleGroup = "Chest", sets = 4, repsMin = 6, repsMax = 10, weight = 0.0, restSeconds = 120, notes = "Focus on the deep stretch at chest level."),
            PlanExercise(id = 0, planSessionId = upperASessionId, name = "Weighted Pull-Up", muscleGroup = "Back", sets = 4, repsMin = 6, repsMax = 10, weight = 0.0, restSeconds = 120, notes = "Control the eccentric descent."),
            PlanExercise(id = 0, planSessionId = upperASessionId, name = "Dumbbell Lateral Raise", muscleGroup = "Shoulders", sets = 3, repsMin = 10, repsMax = 15, weight = 0.0, restSeconds = 90, notes = "Slight torso lean forward."),
            PlanExercise(id = 0, planSessionId = upperASessionId, name = "Incline Dumbbell Bicep Curl", muscleGroup = "Biceps", sets = 3, repsMin = 8, repsMax = 12, weight = 0.0, restSeconds = 90, notes = "Biceps fully stretched at bottom."),
            PlanExercise(id = 0, planSessionId = upperASessionId, name = "Dual Rope Tricep Pushdown", muscleGroup = "Triceps", sets = 3, repsMin = 10, repsMax = 15, weight = 0.0, restSeconds = 90, notes = "Flare ropes outward at end of range."),

            // Tuesday - Lower A
            PlanExercise(id = 0, planSessionId = lowerASessionId, name = "Barbell Back Squat", muscleGroup = "Quads", sets = 4, repsMin = 6, repsMax = 8, weight = 0.0, restSeconds = 180, notes = "Keep knees tracking over toes."),
            PlanExercise(id = 0, planSessionId = lowerASessionId, name = "Romanian Deadlift", muscleGroup = "Hamstrings", sets = 4, repsMin = 8, repsMax = 12, weight = 0.0, restSeconds = 120, notes = "Hinge at hips, keep back flat."),
            PlanExercise(id = 0, planSessionId = lowerASessionId, name = "Leg Press (High & Wide)", muscleGroup = "Quads", sets = 3, repsMin = 10, repsMax = 12, weight = 0.0, restSeconds = 120, notes = "Aesthetic emphasis on quad sweep."),
            PlanExercise(id = 0, planSessionId = lowerASessionId, name = "Seated Leg Curl", muscleGroup = "Hamstrings", sets = 3, repsMin = 10, repsMax = 15, weight = 0.0, restSeconds = 90, notes = "Hard squeeze at full flexion."),
            PlanExercise(id = 0, planSessionId = lowerASessionId, name = "Standing Calf Raise", muscleGroup = "Calves", sets = 4, repsMin = 12, repsMax = 15, weight = 0.0, restSeconds = 60, notes = "2-second pause at full stretch."),

            // Thursday - Upper B
            PlanExercise(id = 0, planSessionId = upperBSessionId, name = "Standing Overhead Press", muscleGroup = "Shoulders", sets = 4, repsMin = 6, repsMax = 10, weight = 0.0, restSeconds = 120, notes = "Press overhead in a straight line."),
            PlanExercise(id = 0, planSessionId = upperBSessionId, name = "Chest-Supported Dumbbell Row", muscleGroup = "Back", sets = 4, repsMin = 8, repsMax = 12, weight = 0.0, restSeconds = 120, notes = "Squeeze shoulder blades together."),
            PlanExercise(id = 0, planSessionId = upperBSessionId, name = "Flat Dumbbell Press", muscleGroup = "Chest", sets = 3, repsMin = 8, repsMax = 12, weight = 0.0, restSeconds = 120, notes = "Drive dumbbells toward center on press."),
            PlanExercise(id = 0, planSessionId = upperBSessionId, name = "Lat Pulldown (Neutral Grip)", muscleGroup = "Back", sets = 3, repsMin = 8, repsMax = 12, weight = 0.0, restSeconds = 90, notes = "Pull down to upper collarbone."),
            PlanExercise(id = 0, planSessionId = upperBSessionId, name = "Hammer Bicep Curl", muscleGroup = "Biceps", sets = 3, repsMin = 10, repsMax = 15, weight = 0.0, restSeconds = 90, notes = "Focus on brachialis and forearm development."),

            // Friday - Lower B
            PlanExercise(id = 0, planSessionId = lowerBSessionId, name = "Conventional Deadlift", muscleGroup = "Hamstrings", sets = 3, repsMin = 5, repsMax = 8, weight = 0.0, restSeconds = 180, notes = "Pull slack out of the bar before initiating lift."),
            PlanExercise(id = 0, planSessionId = lowerBSessionId, name = "Bulgarian Split Squat", muscleGroup = "Quads", sets = 3, repsMin = 8, repsMax = 12, weight = 0.0, restSeconds = 120, notes = "Slight forward torso lean for glutes & quads."),
            PlanExercise(id = 0, planSessionId = lowerBSessionId, name = "Barbell Hip Thrust", muscleGroup = "Glutes", sets = 4, repsMin = 8, repsMax = 12, weight = 0.0, restSeconds = 120, notes = "1-second pause at peak glute contraction."),
            PlanExercise(id = 0, planSessionId = lowerBSessionId, name = "Lying Leg Curl", muscleGroup = "Hamstrings", sets = 3, repsMin = 10, repsMax = 15, weight = 0.0, restSeconds = 90, notes = "Keep hips pressed firmly into pad."),
            PlanExercise(id = 0, planSessionId = lowerBSessionId, name = "Seated Calf Raise", muscleGroup = "Calves", sets = 4, repsMin = 12, repsMax = 20, weight = 0.0, restSeconds = 60, notes = "Targets soleus muscle.")
        )

        val resolvedExercises = exercises.map { exercise ->
            val exerciseId = dao.getExerciseByName(exercise.name)?.id
                ?: com.apexfit.app.utils.exerciseNameToSlug(exercise.name)
            exercise.copy(exerciseId = exerciseId)
        }

        dao.insertPlanExercises(resolvedExercises)
        com.apexfit.app.utils.ScheduleLedger.capture(db)
        }
    }
}