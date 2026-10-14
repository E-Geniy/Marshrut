package com.example.locojournal.data.db

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.locojournal.data.model.CalendarSettings
import com.example.locojournal.data.model.DayOverride
import com.example.locojournal.data.model.DayType

@Dao
interface CalendarDao {

    @Query("SELECT * FROM day_types ORDER BY rowid ASC")
    fun getAllTypes(): LiveData<List<DayType>>

    @Query("SELECT * FROM day_types ORDER BY rowid ASC")
    suspend fun getAllTypesOnce(): List<DayType>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertType(type: DayType)

    @Query("SELECT * FROM calendar_settings WHERE id = 1")
    fun getSettings(): LiveData<CalendarSettings?>

    @Query("SELECT * FROM calendar_settings WHERE id = 1")
    suspend fun getSettingsOnce(): CalendarSettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: CalendarSettings)

    @Query("SELECT * FROM day_overrides")
    fun getAllOverrides(): LiveData<List<DayOverride>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(override: DayOverride)

    @Query("DELETE FROM day_overrides WHERE date = :date")
    suspend fun deleteOverride(date: String)
}
