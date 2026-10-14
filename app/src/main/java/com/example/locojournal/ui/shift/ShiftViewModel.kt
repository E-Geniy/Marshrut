package com.example.locojournal.ui.shift

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.switchMap
import androidx.lifecycle.viewModelScope
import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.model.DayType
import com.example.locojournal.data.model.Route
import com.example.locojournal.data.model.fuelConsumptionKg
import com.example.locojournal.data.model.fuelConsumptionLiters
import com.example.locojournal.data.model.Shift
import com.example.locojournal.data.model.ShiftFieldRequirements
import com.example.locojournal.data.model.WorkEntry
import com.example.locojournal.data.repository.CalendarRepository
import com.example.locojournal.data.repository.JournalRepository
import com.example.locojournal.data.repository.ShiftRepository
import com.example.locojournal.utils.CycleCalculator
import com.example.locojournal.utils.sumHours
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class ShiftFillState { EMPTY, PARTIAL, COMPLETE }

data class ShiftReport(
    val idleOffHours: Double,
    val idleOnHours: Double,
    /** null — ни у одного маршрута не заполнена ОБЕ стороны (принято+сдано), нечего показывать. */
    val fuelConsumptionLiters: Double?,
    val fuelConsumptionKg: Double?
)

class ShiftViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ShiftRepository(AppDatabase.getInstance(application))
    private val calendarRepo = CalendarRepository(AppDatabase.getInstance(application))
    private val journalRepo = JournalRepository(AppDatabase.getInstance(application))

    private val _date = MutableLiveData<String>()
    val shift: LiveData<Shift?> = _date.switchMap { repo.getShift(it) }
    val routes: LiveData<List<Route>> = _date.switchMap { repo.getRoutes(it) }
    val requirements: LiveData<ShiftFieldRequirements?> = repo.requirements
    private val workEntries: LiveData<List<WorkEntry>> = _date.switchMap { journalRepo.getEntriesByDate(it) }

    val report = MediatorLiveData<ShiftReport>()

    /** Эффективный тип дня (с учётом переопределения) — для заголовка экрана смены и иконки статуса. */
    val dayType = MediatorLiveData<DayType?>()

    val fillState = MediatorLiveData<ShiftFillState>()

    private val _composerSuggestions = MutableLiveData<List<String>>(emptyList())
    val composerSuggestions: LiveData<List<String>> = _composerSuggestions
    private val _locomotiveSeriesSuggestions = MutableLiveData<List<String>>(emptyList())
    val locomotiveSeriesSuggestions: LiveData<List<String>> = _locomotiveSeriesSuggestions
    private val _locomotiveNumberSuggestions = MutableLiveData<List<String>>(emptyList())
    val locomotiveNumberSuggestions: LiveData<List<String>> = _locomotiveNumberSuggestions
    private val _kpdSuggestions = MutableLiveData<List<String>>(emptyList())
    val kpdSuggestions: LiveData<List<String>> = _kpdSuggestions
    private val _mpmeSuggestions = MutableLiveData<List<String>>(emptyList())
    val mpmeSuggestions: LiveData<List<String>> = _mpmeSuggestions

    init {
        viewModelScope.launch { calendarRepo.ensureSeeded() }
        viewModelScope.launch { repo.ensureRequirementsSeeded() }
        viewModelScope.launch { _composerSuggestions.value = repo.getComposerSuggestions() }
        viewModelScope.launch { _locomotiveSeriesSuggestions.value = repo.getLocomotiveSeriesSuggestions() }
        viewModelScope.launch { _locomotiveNumberSuggestions.value = repo.getLocomotiveNumberSuggestions() }
        viewModelScope.launch { _kpdSuggestions.value = repo.getKpdSuggestions() }
        viewModelScope.launch { _mpmeSuggestions.value = repo.getMpmeSuggestions() }

        dayType.addSource(_date) { recomputeDayType() }
        dayType.addSource(calendarRepo.settings) { recomputeDayType() }
        dayType.addSource(calendarRepo.overrides) { recomputeDayType() }
        dayType.addSource(calendarRepo.dayTypes) { recomputeDayType() }

        fillState.addSource(shift) { recomputeFillState() }
        fillState.addSource(routes) { recomputeFillState() }
        fillState.addSource(requirements) { recomputeFillState() }

        report.addSource(workEntries) { recomputeReport() }
        report.addSource(routes) { recomputeReport() }
    }

    fun setDate(date: String) {
        if (_date.value != date) _date.value = date
    }

    private fun recomputeDayType() {
        val date = _date.value ?: return
        val settings = calendarRepo.settings.value ?: return
        val types = calendarRepo.dayTypes.value ?: return
        val override = (calendarRepo.overrides.value ?: emptyList()).firstOrNull { it.date == date }
        val letter = override?.letter ?: CycleCalculator.letterForDate(LocalDate.parse(date, CycleCalculator.DATE_FMT), settings)
        dayType.value = types.firstOrNull { it.letter == letter }
    }

    private fun recomputeFillState() {
        val shift = shift.value
        val routeList = routes.value ?: emptyList()
        val req = requirements.value ?: ShiftFieldRequirements()

        if (shift == null) {
            fillState.value = ShiftFillState.EMPTY
            return
        }

        val anyFilled = !shift.composer.isNullOrBlank() || shift.receptionEndTime != null || shift.handoverEndTime != null ||
            routeList.any {
                it.locomotiveSeries != null || it.locomotiveNumber != null ||
                    it.fuelReceivedLiters != null || it.fuelReceivedKg != null ||
                    it.fuelServicedLiters != null || it.fuelServicedKg != null ||
                    it.fuelHandedLiters != null || it.fuelHandedKg != null
            }

        val requiredOk = (!req.requireComposer || !shift.composer.isNullOrBlank()) &&
            (!req.requireReceptionTime || shift.receptionEndTime != null) &&
            (!req.requireHandoverTime || shift.handoverEndTime != null) &&
            (!req.requireFuelHandedLiters || (routeList.isNotEmpty() && routeList.all { it.fuelHandedLiters != null }))

        fillState.value = when {
            requiredOk && routeList.isNotEmpty() -> ShiftFillState.COMPLETE
            anyFilled -> ShiftFillState.PARTIAL
            else -> ShiftFillState.EMPTY
        }
    }

    /** Свод по уже введённым данным: стоянки — из событий «Маршрута» за дату, расход — из маршрутов смены. */
    private fun recomputeReport() {
        val entries = workEntries.value ?: emptyList()
        val idleOff = entries.sumOf { it.idleTimesOff.sumHours() }
        val idleOn  = entries.sumOf { it.idleTimesOn.sumHours() }

        var litersConsumed = 0.0
        var hasLiters = false
        var kgConsumed = 0.0
        var hasKg = false
        (routes.value ?: emptyList()).forEach { r ->
            r.fuelConsumptionLiters?.let { litersConsumed += it; hasLiters = true }
            r.fuelConsumptionKg?.let { kgConsumed += it; hasKg = true }
        }

        report.value = ShiftReport(
            idleOffHours = idleOff,
            idleOnHours = idleOn,
            fuelConsumptionLiters = if (hasLiters) litersConsumed else null,
            fuelConsumptionKg = if (hasKg) kgConsumed else null
        )
    }

    fun ensureShift(date: String) = viewModelScope.launch { repo.findOrCreateShift(date) }
    fun updateShift(shift: Shift) = viewModelScope.launch {
        repo.updateShift(shift)
        _composerSuggestions.value = repo.getComposerSuggestions()
    }
    fun insertRoute(route: Route) = viewModelScope.launch {
        repo.insertRoute(route)
        refreshRouteSuggestions()
    }
    fun updateRoute(route: Route) = viewModelScope.launch {
        repo.updateRoute(route)
        refreshRouteSuggestions()
    }
    private suspend fun refreshRouteSuggestions() {
        _locomotiveSeriesSuggestions.value = repo.getLocomotiveSeriesSuggestions()
        _locomotiveNumberSuggestions.value = repo.getLocomotiveNumberSuggestions()
        _kpdSuggestions.value = repo.getKpdSuggestions()
        _mpmeSuggestions.value = repo.getMpmeSuggestions()
    }
    fun deleteRoute(route: Route) = viewModelScope.launch { repo.deleteRoute(route) }
}
