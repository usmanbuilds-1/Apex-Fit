@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package com.apexfit.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.apexfit.app.data.*
import com.apexfit.app.domain.repository.FitnessRepository
import com.apexfit.app.ui.models.*
import com.apexfit.app.utils.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class NutritionViewModel @Inject constructor(
    application: Application,
    private val repository: FitnessRepository,
    private val dataStore: DataStoreManager,
    private val dao: FitnessDao
) : AndroidViewModel(application) {

    private val _isLoggingNutrition = java.util.concurrent.atomic.AtomicBoolean(false)

    private val _selectedNutritionDate = MutableStateFlow(getTodayDateString())
    val selectedNutritionDate: StateFlow<String> = _selectedNutritionDate.asStateFlow()

    val loggedMeals: StateFlow<UiState<List<UiNutritionEntry>>> = _selectedNutritionDate.flatMapLatest { date ->
        repository.getNutritionEntries(date).map { list -> list.map { it.toUi() } }
    }
    .map { UiState.Success(it) as UiState<List<UiNutritionEntry>> }
    .catch { emit(UiState.Error(it.localizedMessage ?: "Unknown error")) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    data class DayConfirmation(val date: String, val fingerprint: String?, val confirmed: Boolean)

    val dayConfirmation: StateFlow<DayConfirmation?> = _selectedNutritionDate.flatMapLatest { date ->
        combine(dao.getNutritionForDateFlow(date), dataStore.nutritionDayConfirmationsFlow) { entries, saved ->
            val fingerprint = NutritionDayEvidence.snapshots(entries)[date]
            DayConfirmation(date, fingerprint, fingerprint != null && saved[date] == fingerprint)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _confirmationError = MutableStateFlow<String?>(null)
    val confirmationError = _confirmationError.asStateFlow()

    fun toggleDayConfirmation(expected: DayConfirmation) {
        val generation = LocalResetCoordinator.currentGeneration()
        viewModelScope.launch {
            _confirmationError.value = null
            try {
                LocalDataGate.mutate(generation) {
                if (expected.date != _selectedNutritionDate.value ||
                    expected.date >= getTodayDateString()) return@mutate
                val actual = NutritionDayEvidence.snapshots(dao.getNutritionForDate(expected.date))[expected.date]
                if (actual == null || actual != expected.fingerprint) {
                    _confirmationError.value = "Meals changed. Review them before confirming."
                    return@mutate
                }
                dataStore.setNutritionDayConfirmation(expected.date, if (expected.confirmed) null else actual)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _confirmationError.value = "Could not update day confirmation. Try again."
            }
        }
    }

    // Log meal and delete meal
    fun logNutrition(
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        date: String = getTodayDateString(),
        name: String = "Logged Meal"
    ) {
        if (!protein.isFinite() || !carbs.isFinite() || !fat.isFinite() ||
            runCatching { java.time.LocalDate.parse(date) <= java.time.LocalDate.now() }.getOrDefault(false).not()) return
        if (!_isLoggingNutrition.compareAndSet(false, true)) return
        val generation = LocalResetCoordinator.currentGeneration()
        val safeCalories = calories.coerceIn(0, 5000)
        val safeProtein  = protein.coerceIn(0.0, 500.0)
        val safeCarbs    = carbs.coerceIn(0.0, 1000.0)
        val safeFat      = fat.coerceIn(0.0, 500.0)
        val safeName     = name.trim().take(100).ifEmpty { "Logged Meal" }
        viewModelScope.launch {
            try {
                val newEntry = com.apexfit.app.data.NutritionEntry(
                    date = date,
                    name = safeName,
                    time = getCurrentLocalTimeString(),
                    calories = safeCalories,
                    protein = safeProtein,
                    carbs = safeCarbs,
                    fat = safeFat
                )
                LocalDataGate.mutate(generation) { dao.insertNutritionEntry(newEntry) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _confirmationError.value = "Meal could not be saved. Retry."
            } finally {
                _isLoggingNutrition.set(false)
            }
        }
    }

    fun deleteNutritionEntryById(id: Long) {
        val generation = LocalResetCoordinator.currentGeneration()
        viewModelScope.launch {
            try { LocalDataGate.mutate(generation) { dao.deleteNutritionEntryById(id) } }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { _confirmationError.value = "Meal could not be deleted. Retry." }
        }
    }

    fun changeNutritionDate(offsetDays: Int) {
        val today = java.time.LocalDate.now()
        val newDate = java.time.LocalDate.parse(_selectedNutritionDate.value).plusDays(offsetDays.toLong())
        val finalDate = if (newDate.isAfter(today)) today else newDate
        _selectedNutritionDate.value = finalDate.toString()
    }



    private fun getTodayDateString(): String {
        return com.apexfit.app.utils.DateTimeUtils.todayDateString()
    }

    private fun getCurrentLocalTimeString(): String =
        java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))

    public override fun onCleared() {
        super.onCleared()
        viewModelScope.cancel()
    }
}