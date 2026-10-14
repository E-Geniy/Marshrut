package com.example.locojournal.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.viewModelScope
import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.model.CalendarSettings
import com.example.locojournal.data.model.DayType
import com.example.locojournal.data.model.ShiftFieldRequirements
import com.example.locojournal.data.repository.CalendarRepository
import com.example.locojournal.data.repository.ShiftRepository
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = CalendarRepository(AppDatabase.getInstance(application))
    private val shiftRepo = ShiftRepository(AppDatabase.getInstance(application))

    val dayTypes: LiveData<List<DayType>> = repo.dayTypes
    val settings: LiveData<CalendarSettings?> = repo.settings
    val shiftRequirements: LiveData<ShiftFieldRequirements?> = shiftRepo.requirements

    init {
        viewModelScope.launch { repo.ensureSeeded() }
        viewModelScope.launch { shiftRepo.ensureRequirementsSeeded() }
    }

    fun saveShiftRequirements(requirements: ShiftFieldRequirements) =
        viewModelScope.launch { shiftRepo.saveRequirements(requirements) }

    fun saveType(type: DayType) = viewModelScope.launch { repo.saveType(type) }

    fun saveCycle(cycleLetters: List<String>) = viewModelScope.launch {
        val current = settings.value ?: return@launch
        repo.saveSettings(current.copy(cycleLetters = cycleLetters.joinToString(",")))
    }

    fun saveAnchorDate(anchorDate: String) = viewModelScope.launch {
        val current = settings.value ?: return@launch
        repo.saveSettings(current.copy(anchorDate = anchorDate))
    }
}
