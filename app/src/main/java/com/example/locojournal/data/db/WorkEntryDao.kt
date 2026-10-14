package com.example.locojournal.data.db

import androidx.lifecycle.LiveData
import androidx.room.*
import com.example.locojournal.data.model.WorkEntry

@Dao
interface WorkEntryDao {

    @Query("SELECT * FROM work_entries WHERE shiftDate = :date ORDER BY startTime ASC")
    fun getEntriesByDate(date: String): LiveData<List<WorkEntry>>

    @Query("SELECT * FROM work_entries WHERE shiftDate = :date ORDER BY startTime ASC")
    suspend fun getEntriesByDateSync(date: String): List<WorkEntry>

    @Insert
    suspend fun insert(entry: WorkEntry): Long

    @Update
    suspend fun update(entry: WorkEntry)

    @Delete
    suspend fun delete(entry: WorkEntry)

    /** Все незавершённые записи смены (может быть 2: основной парк + подпарк) */
    @Query("SELECT * FROM work_entries WHERE shiftDate = :date AND endTime = -1 ORDER BY startTime ASC")
    suspend fun getAllOpenEntries(date: String): List<WorkEntry>

    /** Незавершённая запись основного парка (isSubPark = false) */
    @Query("SELECT * FROM work_entries WHERE shiftDate = :date AND endTime = -1 AND isSubPark = 0 LIMIT 1")
    suspend fun getOpenMainEntry(date: String): WorkEntry?

    /** Незавершённая запись подпарка (isSubPark = true) */
    @Query("SELECT * FROM work_entries WHERE shiftDate = :date AND endTime = -1 AND isSubPark = 1 LIMIT 1")
    suspend fun getOpenSubEntry(date: String): WorkEntry?

    /** Самая поздняя незакрытая запись по всем датам — признак идущей смены (см. JournalRepository.resolveWorkDate). */
    @Query("SELECT * FROM work_entries WHERE endTime = -1 ORDER BY startTime DESC LIMIT 1")
    suspend fun getLatestOpenEntry(): WorkEntry?

    /** Весь журнал — для поиска раздвоенных смен (DiagnosticsRepository). */
    @Query("SELECT * FROM work_entries ORDER BY startTime ASC")
    suspend fun getAllSync(): List<WorkEntry>

    @Query("SELECT * FROM work_entries WHERE id = :id LIMIT 1")
    suspend fun getEntryById(id: Long): WorkEntry?

    /** Даты из списка, по которым на «Маршруте» есть хоть одна запись — признак отработанной смены в календаре. */
    @Query("SELECT DISTINCT shiftDate FROM work_entries WHERE shiftDate IN (:dates)")
    fun getDatesWithEntries(dates: List<String>): LiveData<List<String>>

    /** Все даты смен, в которых есть хоть одна запись (для архива) */
    @Query("SELECT DISTINCT shiftDate FROM work_entries")
    suspend fun getDistinctDates(): List<String>
}
