package com.example.locojournal.data.db

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.locojournal.data.model.Shift
import com.example.locojournal.data.model.ShiftFieldRequirements

@Dao
interface ShiftDao {

    @Query("SELECT * FROM shifts WHERE date = :date LIMIT 1")
    fun getShift(date: String): LiveData<Shift?>

    @Query("SELECT * FROM shifts WHERE date = :date LIMIT 1")
    suspend fun getShiftOnce(date: String): Shift?

    /** Смены за конкретные даты (например, все дни отображаемого месяца) — для месячной сводки. */
    @Query("SELECT * FROM shifts WHERE date IN (:dates)")
    fun getShiftsForDates(dates: List<String>): LiveData<List<Shift>>

    /** Все карточки смен — для поиска раздвоенных смен (DiagnosticsRepository). */
    @Query("SELECT * FROM shifts")
    suspend fun getAllOnce(): List<Shift>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(shift: Shift): Long

    @Update
    suspend fun update(shift: Shift)

    /** Составители из уже сохранённых смен, недавние первые — источник и для автоподсказки, и для «последнего значения». */
    @Query("SELECT DISTINCT composer FROM shifts WHERE composer IS NOT NULL AND composer != '' ORDER BY date DESC")
    suspend fun getComposerSuggestions(): List<String>

    @Query("SELECT * FROM shift_field_requirements WHERE id = 1")
    fun getRequirements(): LiveData<ShiftFieldRequirements?>

    @Query("SELECT * FROM shift_field_requirements WHERE id = 1")
    suspend fun getRequirementsOnce(): ShiftFieldRequirements?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRequirements(requirements: ShiftFieldRequirements)
}
