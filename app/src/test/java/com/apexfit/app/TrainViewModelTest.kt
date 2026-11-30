package com.apexfit.app

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.apexfit.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrainViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private var testDb: AppDatabase? = null
    private var testScope: kotlinx.coroutines.CoroutineScope? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val application = ApplicationProvider.getApplicationContext<Application>()
        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher + kotlinx.coroutines.SupervisorJob())
        testScope = scope
        kotlinx.coroutines.runBlocking {
            DataStoreManager.getInstance(application).saveActiveSessionJson(null)
        }
        val db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        testDb = db
        AppDatabase.setTestDatabase(db)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        testScope?.cancel()
        testScope = null
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        Dispatchers.resetMain()
        testDb?.close()
        testDb = null
        AppDatabase.setTestDatabase(null)
        kotlinx.coroutines.runBlocking {
            DataStoreManager.getInstance(application).saveActiveSessionJson(null)
        }
    }

    @Test
    fun addCustomExercise_insertsExerciseRowWhenNameIsNew() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()

        dao.insertWorkoutPlan(
            WorkoutPlan(
                id = 1L,
                name = "Test Plan",
                goal = "General",
                isActive = true,
                createdAt = System.currentTimeMillis()
            )
        )
        
        val dataStore = DataStoreManager.getInstance(application)
        val repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, dataStore)
        val viewModel = PlanBuilderViewModel(application, repository, dataStore, dao)
        testScheduler.advanceUntilIdle()

        val planExercise = PlanExercise(
            id = 9999L,
            planSessionId = 1L,
            name = "Custom Super Press",
            muscleGroup = "Chest",
            sets = 3,
            repsMin = 8,
            repsMax = 12,
            weight = 0.0,
            restSeconds = 90,
            notes = "Test custom exercise insertion"
        )
        
        val job = viewModel.addCustomExercise(planExercise)
        job.join()
        testScheduler.advanceUntilIdle()

        val inserted = dao.getExerciseById("custom-super-press")
        assertNotNull("Exercise should be inserted into DB", inserted)
        assertEquals("Custom Super Press", inserted?.name)
        assertEquals("User Created", inserted?.category)
        assertEquals("Chest", inserted?.primaryMuscle)
        
        val metadata = dao.getMetadataForExercise("custom-super-press")
        assertNotNull("ExerciseMetadata should also be inserted", metadata)

        viewModel.viewModelScope.coroutineContext[Job]?.cancelChildren()
    }

    @Test
    fun completingSetKeepsSelectedRpeAndMovesToNextExercise() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()
        val store = DataStoreManager.getInstance(application)
        val repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, store)
        val manager = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        val viewModel = WorkoutExecutionViewModel(application, repository, store, dao, manager)
        val first = PlanExercise(planSessionId = 1, exerciseId = "bench", name = "Bench", muscleGroup = "Chest",
            sets = 1, repsMin = 8, repsMax = 12, weight = 10.0, restSeconds = 120, notes = "")
        val second = first.copy(id = 2, exerciseId = "row", name = "Row", muscleGroup = "Back")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Upper"),
            listOf(first, second), 70.0, 175.0, "kg")
        var restCalls = 0
        viewModel.completeSetWithRpe("bench", "Bench", "Chest", 0, 10.0, 10, 1, 9) { restCalls++ }?.join()
        assertEquals(9, manager.activeSession.value!!.exercises[0].sets[0].rpe)
        assertEquals(1, viewModel.currentExerciseIdx.value)
        assertEquals(1, restCalls)
        val active = manager.activeSession.value!!
        assertTrue(manager.closeRestCheckpoint(active.sessionId, active.restCheckpoint!!, 60))
        viewModel.completeSetWithRpe("row", "Row", "Back", 0, 10.0, 10, 1, 8) { restCalls++ }?.join()
        assertEquals("Final set should not start another timer", 1, restCalls)
        assertTrue(manager.activeSession.value!!.exercises[1].sets[0].completed)
        assertNull(manager.activeSession.value!!.restCheckpoint)
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
        viewModel.viewModelScope.coroutineContext[Job]?.cancelChildren()
    }

    @Test
    fun concurrentSetCompletionAndFinalSaveRemainIdempotentAcrossManagerRestoration() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()
        // This integration test writes actual sets and PRs; their catalog foreign keys must exist.
        dao.insertExercise(Exercise(id = "bench", name = "Bench", category = "Barbell",
            primaryMuscle = "Chest", equipmentRequired = "Barbell"))
        dao.insertExercise(Exercise(id = "row", name = "Row", category = "Barbell",
            primaryMuscle = "Back", equipmentRequired = "Barbell"))
        val store = DataStoreManager.getInstance(application)
        val repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, store)
        val manager = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        val first = PlanExercise(planSessionId = 1, exerciseId = "bench", name = "Bench", muscleGroup = "Chest",
            sets = 1, repsMin = 8, repsMax = 12, weight = 10.0, restSeconds = 120, notes = "")
        val second = first.copy(id = 2, exerciseId = "row", name = "Row", muscleGroup = "Back")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Upper"),
            listOf(first, second), 70.0, 175.0, "kg")
        val id = requireNotNull(manager.activeSession.value).sessionId
        val observation = com.apexfit.app.utils.SetObservation(10.0, 10, 2,
            com.apexfit.app.utils.RecordedLoadBasis.TOTAL, "Rack A")
        val completion = listOf(
            async { manager.updateSetDurably(id, "bench", 0, 10.0, 10, 8, 0, true, 2, true, observation = observation) },
            async { manager.updateSetDurably(id, "bench", 0, 10.0, 10, 8, 0, true, 2, true, observation = observation) }
        ).awaitAll()
        assertEquals(1, completion.count { it })
        val saved = requireNotNull(manager.activeSession.value)
        val rest = requireNotNull(saved.restCheckpoint)
        assertEquals(1, saved.cursorIndex)
        assertEquals(1, saved.exercises.flatMap { it.sets }.count { it.completed })
        assertFalse(manager.updateSetDurably("stale-session", "row", 0, 10.0, 10, 8, 0, true, 2, true))

        // Recreate the manager over the same persisted draft; do not re-start a workout.
        testScope?.cancel()
        testScope = kotlinx.coroutines.CoroutineScope(testDispatcher + kotlinx.coroutines.SupervisorJob())
        val restoredManager = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        restoredManager.awaitRestoration()
        val restored = requireNotNull(restoredManager.activeSession.value)
        assertEquals(id, restored.sessionId)
        assertEquals(saved.cursorIndex, restored.cursorIndex)
        assertEquals(rest, restored.restCheckpoint)
        assertEquals(saved.exercises[0].sets[0], restored.exercises[0].sets[0])
        assertTrue(restoredManager.closeRestCheckpoint(id, rest, 60))
        assertFalse(restoredManager.closeRestCheckpoint(id, rest, 61))
        assertEquals(60, restoredManager.activeSession.value!!.exercises[0].sets[0].restTakenSeconds)
        assertTrue(restoredManager.updateSetDurably(id, "row", 0, 10.0, 10, 8, 0, true, 2, true))
        assertNull(restoredManager.activeSession.value!!.restCheckpoint)

        val receipts = listOf(
            async { restoredManager.commitToDatabase(4, expectedSessionId = id) },
            async { restoredManager.commitToDatabase(4, expectedSessionId = id) }
        ).awaitAll()
        assertEquals(listOf(id, id), receipts.map { it.sessionId })
        assertEquals(listOf(2, 2), receipts.map { it.setsCompleted })
        assertEquals(1, dao.getTrainingSessionsStartedAt(saved.startTime).size)
        assertEquals(2, dao.getSetsForSession(id).size)
        assertNull(restoredManager.activeSession.value)
        val verified = requireNotNull(receipts.first().verifiedRepRecords)
        assertEquals(1, verified.size)
        assertEquals("bench", verified.single().exerciseId)
        assertEquals(10, verified.single().reps)
        assertEquals(10_000L, verified.single().loadGrams)
        assertTrue(dao.getPRsForExercise("bench").isEmpty())
        assertTrue(dao.getPRsForExercise("row").isEmpty())
        assertEquals(verified, receipts.last().verifiedRepRecords)
        // Recovery must read the original source-linked snapshot, not the legacy PR cache.
        testScope?.cancel()
        testScope = kotlinx.coroutines.CoroutineScope(testDispatcher + kotlinx.coroutines.SupervisorJob())
        val recoveryManager = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        recoveryManager.awaitRestoration()
        assertEquals(verified, recoveryManager.recoveredReceipt.value?.verifiedRepRecords)
        assertNull(recoveryManager.activeSession.value)
        recoveryManager.dismissReceipt(id)
    }

    @Test
    fun liveBoutSurvivesRestorationAndFinalizesExactlyOnce() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()
        val store = DataStoreManager.getInstance(application)
        val repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, store)
        val manager = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench", name = "Bench",
            muscleGroup = "Chest", sets = 2, repsMin = 8, repsMax = 12, weight = 20.0, restSeconds = 120, notes = "")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Upper"),
            listOf(exercise), 70.0, 175.0, "kg")
        val id = requireNotNull(manager.activeSession.value).sessionId
        val initial = com.apexfit.app.utils.LiveAdvancedBout(20.0, 8,
            com.apexfit.app.utils.AdvancedSetKind.DROP, com.apexfit.app.utils.SetOutcome.UNKNOWN)
        assertTrue(manager.beginLiveBoutDurably(id, "bench", 0, initial))
        val original = requireNotNull(manager.activeSession.value!!.liveBout)
        val segment = com.apexfit.app.utils.SetContinuation(15.0, 6, 0, com.apexfit.app.utils.SetOutcome.UNKNOWN)
        assertTrue(manager.appendLiveBoutDurably(id, original, segment))
        val draft = requireNotNull(manager.activeSession.value!!.liveBout)
        assertFalse(manager.appendLiveBoutDurably(id, original, segment))
        assertFalse(manager.advanceCursorDurably(id, 0, true))
        assertFalse(manager.updateSetDurably(id, "bench", 0, 20.0, 8, 8, 0, true, advanceAfterCompletion = true))
        assertTrue(runCatching { manager.commitToDatabase(4, expectedSessionId = id) }.isFailure)
        assertFalse(manager.activeSession.value!!.exercises[0].sets[0].completed)
        testScope?.cancel()
        testScope = kotlinx.coroutines.CoroutineScope(testDispatcher + kotlinx.coroutines.SupervisorJob())
        val restored = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        restored.awaitRestoration()
        assertEquals(draft, restored.activeSession.value!!.liveBout)
        assertNull(restored.activeSession.value!!.restCheckpoint)
        val attempts = listOf(async { restored.finishLiveBoutDurably(id, draft) },
            async { restored.finishLiveBoutDurably(id, draft) }).awaitAll()
        assertEquals(1, attempts.count { it })
        val completed = requireNotNull(restored.activeSession.value)
        assertNull(completed.liveBout)
        assertNotNull(completed.restCheckpoint)
        val parent = completed.exercises[0].sets[0]
        assertTrue(parent.completed)
        assertEquals(8, parent.reps)
        assertEquals(listOf(segment), com.apexfit.app.utils.AdvancedSets.decode(20.0, parent.advancedDetails)?.continuations)
        assertFalse(completed.exercises[0].sets[1].completed)
    }

    @Test
    fun advancedCorrectionPreservesRestAndCursorAndRejectsStaleEditor() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()
        val store = DataStoreManager.getInstance(application)
        val repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, store)
        val manager = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        val exercise = PlanExercise(planSessionId = 1, exerciseId = "bench", name = "Bench",
            muscleGroup = "Chest", sets = 2, repsMin = 8, repsMax = 12,
            weight = 20.0, restSeconds = 120, notes = "")
        manager.startSession(PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Upper"),
            listOf(exercise), 70.0, 175.0, "kg")
        val id = requireNotNull(manager.activeSession.value).sessionId
        val initial = com.apexfit.app.utils.AdvancedSetDetails(
            com.apexfit.app.utils.AdvancedSetKind.DROP, com.apexfit.app.utils.SetOutcome.FAILURE,
            listOf(com.apexfit.app.utils.SetContinuation(15.0, 6, 0, com.apexfit.app.utils.SetOutcome.FAILURE)))
        assertTrue(manager.updateSetDurably(id, "bench", 0, 20.0, 8, 0, 0, true,
            advanceAfterCompletion = true, advanced = initial))
        val before = requireNotNull(manager.activeSession.value)
        val original = before.exercises[0].sets[0]
        val raw = requireNotNull(original.advancedDetails)
        val rest = requireNotNull(before.restCheckpoint)
        val changed = initial.copy(continuations = listOf(initial.continuations.single().copy(reps = 7)))
        assertFalse(manager.correctAdvancedBoutDurably(id, "bench", 0, 20.0, 8, raw, 10.0, 9, changed))
        assertEquals(before, manager.activeSession.value)
        val vm = WorkoutExecutionViewModel(application, repository, store, dao, manager)
        var acknowledged = false
        requireNotNull(vm.correctAdvancedBout(id, "bench", 0, original, 22.0, 9, changed) { acknowledged = true }).join()
        assertTrue(acknowledged)
        assertNull(vm.setSaveError.value)
        val after = requireNotNull(manager.activeSession.value)
        val corrected = after.exercises[0].sets[0]
        assertEquals(before.cursorIndex, after.cursorIndex)
        assertEquals(rest, after.restCheckpoint)
        assertEquals(original.completedAt, corrected.completedAt)
        assertEquals(22.0, corrected.weight, 0.0)
        assertEquals(9, corrected.reps)
        assertEquals(changed, com.apexfit.app.utils.AdvancedSets.decode(22.0, corrected.advancedDetails))
        var staleAcknowledged = false
        requireNotNull(vm.correctAdvancedBout(id, "bench", 0, original, 25.0, 10, changed) { staleAcknowledged = true }).join()
        assertFalse(staleAcknowledged)
        assertNotNull(vm.setSaveError.value)
        assertFalse(vm.isSavingSet.value)
        assertEquals(corrected, manager.activeSession.value!!.exercises[0].sets[0])
        vm.viewModelScope.coroutineContext[Job]?.cancelChildren()
        assertFalse(manager.correctAdvancedBoutDurably("stale", "bench", 0, 22.0, 9,
            requireNotNull(corrected.advancedDetails), 25.0, 10, changed))
        testScope?.cancel()
        testScope = kotlinx.coroutines.CoroutineScope(testDispatcher + kotlinx.coroutines.SupervisorJob())
        val restoredManager = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        restoredManager.awaitRestoration()
        val restored = requireNotNull(restoredManager.activeSession.value)
        assertEquals(corrected, restored.exercises[0].sets[0])
        assertEquals(rest, restored.restCheckpoint)
        assertTrue(restoredManager.closeRestCheckpoint(id, rest, 60))
        val closed = requireNotNull(restoredManager.activeSession.value).exercises[0].sets[0]
        assertEquals(60, closed.restTakenSeconds)
        assertEquals(corrected.advancedDetails, closed.advancedDetails)
    }

    @Test
    fun rirConfirmationLogsSelectedEffortAndStartsRestWithSetContext() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()
        val store = DataStoreManager.getInstance(application)
        val repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, store)
        val manager = WorkoutSessionManager(repository, store, testScope!!, dao, application)
        val viewModel = WorkoutExecutionViewModel(application, repository, store, dao, manager)
        val exercise = PlanExercise(
            planSessionId = 1,
            exerciseId = "bench",
            name = "Bench Press",
            muscleGroup = "Chest",
            sets = 2,
            repsMin = 8,
            repsMax = 12,
            weight = 60.0,
            restSeconds = 90,
            notes = ""
        )
        manager.startSession(
            PlanSession(id = 1, planId = 1, label = "Upper", day = "Monday", focus = "Upper"),
            listOf(exercise), 70.0, 175.0, "kg"
        )

        viewModel.openRirSelector("bench", "Bench Press", "Chest", 0, 60.0, 10, 2)
        viewModel.selectRirOption(3)
        var callback: List<Any>? = null
        viewModel.confirmRirAndNextSet { rpe, name, muscle, weight, reps, setIndex, totalSets ->
            callback = listOf(rpe, name, muscle, weight, reps, setIndex, totalSets)
        }?.join()

        val loggedSet = manager.activeSession.value!!.exercises.single().sets.first()
        assertTrue("RIR confirmation should complete the set", loggedSet.completed)
        assertEquals(3, loggedSet.repsInReserve)
        assertEquals(7, loggedSet.rpe)
        assertEquals(listOf(7, "Bench Press", "Chest", 60.0, 10, 0, 2), callback)
        assertTrue("The combined RIR/rest screen stays visible while resting", viewModel.rirOverlayState.value.isVisible)
        assertTrue(viewModel.rirOverlayState.value.hasLoggedSet)
        viewModel.selectRirOption(1)?.join()
        val adjustedSet = manager.activeSession.value!!.exercises.single().sets.first()
        assertEquals(1, adjustedSet.repsInReserve)
        assertEquals(9, adjustedSet.rpe)
        viewModel.closeRirSelector()
        assertTrue(manager.discardDraftDurably(manager.activeSession.value!!.sessionId))
        viewModel.viewModelScope.coroutineContext[Job]?.cancelChildren()
    }

    @Test
    fun activatePlan_updatesActiveStatus() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()

        // Clear existing plans
        dao.deactivateAllPlans()

        val plan1 = WorkoutPlan(
            id = 1010L,
            name = "Test Plan 1",
            goal = "Strength",
            isActive = true,
            createdAt = System.currentTimeMillis()
        )
        val plan2 = WorkoutPlan(
            id = 2020L,
            name = "Test Plan 2",
            goal = "Hypertrophy",
            isActive = false,
            createdAt = System.currentTimeMillis()
        )

        dao.insertWorkoutPlan(plan1)
        dao.insertWorkoutPlan(plan2)

        val dataStore = DataStoreManager.getInstance(application)
        val repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, dataStore)
        val viewModel = PlanBuilderViewModel(application, repository, dataStore, dao)
        testScheduler.advanceUntilIdle()

        viewModel.activatePlan(2020L).join()
        testScheduler.advanceUntilIdle()
        val plans = dao.getAllPlans()

        assertTrue("Plan 2020 should be active", plans.find { it.id == 2020L }?.isActive == true)
        assertFalse("Plan 1010 should be inactive", plans.find { it.id == 1010L }?.isActive ?: true)

        viewModel.viewModelScope.coroutineContext[Job]?.cancelChildren()
    }

    @Test
    fun substituteScheduledExercisePersistsReplacementAndKeepsRepPrescription() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()
        val originalExercise = Exercise(
            id = "dumbbell-lateral-raise", name = "Dumbbell Lateral Raise", category = "Dumbbell",
            primaryMuscle = "Shoulders", equipmentRequired = "Dumbbell"
        )
        val replacementExercise = Exercise(
            id = "cable-lateral-raise", name = "Cable Lateral Raise", category = "Cable",
            primaryMuscle = "Shoulders", equipmentRequired = "Cable"
        )
        dao.insertExercises(listOf(originalExercise, replacementExercise))
        dao.insertExerciseMetadata(ExerciseMetadata(exerciseId = replacementExercise.id, defaultRestSeconds = 75))
        val planId = dao.insertWorkoutPlan(WorkoutPlan(name = "Test Plan", goal = "Gain Muscle", isActive = true))
        val sessionId = dao.insertPlanSession(PlanSession(
            planId = planId, label = "Upper A", day = "Monday", focus = "Shoulders"
        ))
        dao.insertPlanExercise(PlanExercise(
            planSessionId = sessionId,
            exerciseId = originalExercise.id,
            name = originalExercise.name,
            muscleGroup = originalExercise.primaryMuscle,
            sets = 4,
            repsMin = 8,
            repsMax = 12,
            weight = 22.5,
            restSeconds = 120,
            notes = "Use controlled reps."
        ))
        val originalRow = dao.getExercisesForSession(sessionId).single()
        val store = DataStoreManager.getInstance(application)
        val repository = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, store)
        val viewModel = PlanBuilderViewModel(application, repository, store, dao)
        testScheduler.advanceUntilIdle()

        assertTrue(viewModel.substituteScheduledExercise(originalRow, replacementExercise))
        val saved = dao.getExercisesForSession(sessionId).single()
        assertEquals(replacementExercise.id, saved.exerciseId)
        assertEquals(replacementExercise.name, saved.name)
        assertEquals(replacementExercise.primaryMuscle, saved.muscleGroup)
        assertEquals(4, saved.sets)
        assertEquals(8, saved.repsMin)
        assertEquals(12, saved.repsMax)
        assertEquals(0.0, saved.weight, 0.0)
        assertEquals(75, saved.restSeconds)
        assertEquals("", saved.notes)
        viewModel.viewModelScope.coroutineContext[Job]?.cancelChildren()
    }

    @Test
    fun defaultPlanDoesNotReplaceExistingPlan() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()
        val existingId = dao.insertWorkoutPlan(WorkoutPlan(
            name = "My plan", goal = "General", isActive = true, createdAt = 1L
        ))
        val store = DataStoreManager.getInstance(application)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, store)
        val viewModel = PlanBuilderViewModel(application, repo, store, dao)

        viewModel.seedDefaultWorkoutPlan()

        val plans = dao.getAllPlans()
        assertEquals(1, plans.size)
        assertEquals(existingId, plans.single().id)
        assertEquals("My plan", plans.single().name)
        assertTrue(plans.single().isActive)
        viewModel.viewModelScope.coroutineContext[Job]?.cancelChildren()
    }

    @Test
    fun defaultPlanIsSeededOnceWithNoFixedLoads() = runTest(testDispatcher) {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val dao = testDb!!.fitnessDao()
        val store = DataStoreManager.getInstance(application)
        val repo = com.apexfit.app.data.repository.FitnessRepositoryImpl(testDb!!, dao, store)
        val viewModel = PlanBuilderViewModel(application, repo, store, dao)

        viewModel.seedDefaultWorkoutPlan()
        viewModel.seedDefaultWorkoutPlan()

        val plan = dao.getAllPlans().single()
        assertEquals("Scientific Hypertrophy Split", plan.name)
        assertTrue(plan.isActive)
        val sessions = dao.getSessionsForPlan(plan.id)
        assertEquals(4, sessions.size)
        val exercises = sessions.flatMap { dao.getExercisesForSession(it.id) }
        assertEquals(20, exercises.size)
        assertTrue(exercises.all { it.weight == 0.0 })
        viewModel.viewModelScope.coroutineContext[Job]?.cancelChildren()
    }

}
