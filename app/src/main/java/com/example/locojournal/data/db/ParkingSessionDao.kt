package com.example.locojournal.data.db

import androidx.room.*
import com.example.locojournal.data.model.ParkingSession

@Dao
interface ParkingSessionDao {

    @Insert
    suspend fun insert(session: ParkingSession): Long

    @Update
    suspend fun update(session: ParkingSession)

    /** Незавершённый сеанс стоянки (endTime == -1) для данной записи */
    @Query("SELECT * FROM parking_sessions WHERE workEntryId = :entryId AND endTime = -1 LIMIT 1")
    suspend fun getOpenSession(entryId: Long): ParkingSession?

    /** Любой незавершённый сеанс — для восстановления после перезапуска приложения */
    @Query("SELECT * FROM parking_sessions WHERE endTime = -1 LIMIT 1")
    suspend fun getAnyOpenSession(): ParkingSession?

    /** Все завершённые сеансы стоянки для данной записи */
    @Query("SELECT * FROM parking_sessions WHERE workEntryId = :entryId AND endTime != -1")
    suspend fun getCompletedSessions(entryId: Long): List<ParkingSession>
}
