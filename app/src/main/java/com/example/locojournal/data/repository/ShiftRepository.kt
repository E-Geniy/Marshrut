package com.example.locojournal.data.repository

import androidx.lifecycle.LiveData
import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.model.Route
import com.example.locojournal.data.model.Shift
import com.example.locojournal.data.model.ShiftFieldRequirements

class ShiftRepository(private val db: AppDatabase) {

    fun getShift(date: String): LiveData<Shift?> = db.shiftDao().getShift(date)
    fun getShiftsForDates(dates: List<String>): LiveData<List<Shift>> = db.shiftDao().getShiftsForDates(dates)
    fun getRoutes(date: String): LiveData<List<Route>> = db.routeDao().getRoutes(date)
    val requirements: LiveData<ShiftFieldRequirements?> = db.shiftDao().getRequirements()

    /**
     * Правило «найди-или-создай»: смена на дату всегда одна. Составитель новой смены — по умолчанию
     * последний использованный. Заодно гарантирует, что у смены есть хотя бы один маршрут —
     * обычно он один, поэтому поля локомотива/топлива видны сразу, без отдельного шага «добавить».
     */
    suspend fun findOrCreateShift(date: String): Shift {
        if (db.shiftDao().getShiftOnce(date) == null) {
            val lastComposer = db.shiftDao().getComposerSuggestions().firstOrNull()
            db.shiftDao().insert(Shift(date = date, composer = lastComposer))
        }
        if (db.routeDao().getRoutesOnce(date).isEmpty()) {
            db.routeDao().insert(Route(shiftDate = date))
        }
        return db.shiftDao().getShiftOnce(date)!!
    }

    suspend fun updateShift(shift: Shift) = db.shiftDao().update(shift)
    suspend fun insertRoute(route: Route) = db.routeDao().insert(route)
    suspend fun updateRoute(route: Route) = db.routeDao().update(route)
    suspend fun deleteRoute(route: Route) = db.routeDao().delete(route)

    suspend fun getComposerSuggestions(): List<String> = db.shiftDao().getComposerSuggestions()
    suspend fun getLocomotiveSeriesSuggestions(): List<String> = db.routeDao().getLocomotiveSeriesSuggestions()
    suspend fun getLocomotiveNumberSuggestions(): List<String> = db.routeDao().getLocomotiveNumberSuggestions()
    suspend fun getKpdSuggestions(): List<String> = db.routeDao().getKpdSuggestions()
    suspend fun getMpmeSuggestions(): List<String> = db.routeDao().getMpmeSuggestions()

    suspend fun ensureRequirementsSeeded() {
        if (db.shiftDao().getRequirementsOnce() == null) {
            db.shiftDao().upsertRequirements(ShiftFieldRequirements())
        }
    }

    suspend fun saveRequirements(requirements: ShiftFieldRequirements) = db.shiftDao().upsertRequirements(requirements)
}
