package com.example.locojournal.data.repository

import androidx.lifecycle.LiveData
import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.model.CalendarSettings
import com.example.locojournal.data.model.DayOverride
import com.example.locojournal.data.model.DayType
import com.example.locojournal.data.model.DefaultCalendarData

class CalendarRepository(db: AppDatabase) {
    private val dao = db.calendarDao()

    val dayTypes: LiveData<List<DayType>> = dao.getAllTypes()
    val settings: LiveData<CalendarSettings?> = dao.getSettings()
    val overrides: LiveData<List<DayOverride>> = dao.getAllOverrides()

    /** Сеет справочник типов и настройки цикла по умолчанию, если их ещё нет (первый запуск/свежая установка). */
    suspend fun ensureSeeded() {
        if (dao.getAllTypesOnce().isEmpty()) {
            DefaultCalendarData.TYPES.forEach { dao.upsertType(it) }
        }
        if (dao.getSettingsOnce() == null) {
            dao.upsertSettings(DefaultCalendarData.SETTINGS)
        }
    }

    suspend fun setOverride(date: String, letter: String) = dao.upsertOverride(DayOverride(date, letter))
    suspend fun clearOverride(date: String) = dao.deleteOverride(date)
    suspend fun saveType(type: DayType) = dao.upsertType(type)
    suspend fun saveSettings(settings: CalendarSettings) = dao.upsertSettings(settings)
}
