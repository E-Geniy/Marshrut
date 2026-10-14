package com.example.locojournal.data.db

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.example.locojournal.data.model.Route

@Dao
interface RouteDao {

    @Query("SELECT * FROM routes WHERE shiftDate = :date ORDER BY id ASC")
    fun getRoutes(date: String): LiveData<List<Route>>

    @Query("SELECT * FROM routes WHERE shiftDate = :date ORDER BY id ASC")
    suspend fun getRoutesOnce(date: String): List<Route>

    /** Все маршруты — для поиска раздвоенных смен (DiagnosticsRepository). */
    @Query("SELECT * FROM routes")
    suspend fun getAllOnce(): List<Route>

    @Insert
    suspend fun insert(route: Route): Long

    @Update
    suspend fun update(route: Route)

    @Delete
    suspend fun delete(route: Route)

    /** Серии/номера локомотивов из уже сохранённых маршрутов, недавние первые — источник и для автоподсказки, и для «последнего значения». */
    @Query("SELECT DISTINCT locomotiveSeries FROM routes WHERE locomotiveSeries IS NOT NULL AND locomotiveSeries != '' ORDER BY id DESC")
    suspend fun getLocomotiveSeriesSuggestions(): List<String>

    @Query("SELECT DISTINCT locomotiveNumber FROM routes WHERE locomotiveNumber IS NOT NULL AND locomotiveNumber != '' ORDER BY id DESC")
    suspend fun getLocomotiveNumberSuggestions(): List<String>

    @Query("SELECT DISTINCT kpd FROM routes WHERE kpd IS NOT NULL AND kpd != '' ORDER BY id DESC")
    suspend fun getKpdSuggestions(): List<String>

    @Query("SELECT DISTINCT mpme FROM routes WHERE mpme IS NOT NULL AND mpme != '' ORDER BY id DESC")
    suspend fun getMpmeSuggestions(): List<String>
}
