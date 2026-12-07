package com.example.locojournal.data.repository

import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.db.ParkingSessionDao
import com.example.locojournal.data.db.WorkEntryDao
import com.example.locojournal.data.model.ParkingSession
import com.example.locojournal.data.model.WorkEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.Instant

class JournalRepositoryTest {
    @Test
    fun finalFourMinutesWithRunningDieselAreIncluded() = runBlocking {
        val f = Fixture()
        f.repo.finishShift(DATE, at("14:56"), dieselOff = false)

        assertEquals("0.1", f.entry().idleTimesOn)
        assertEquals("", f.entry().idleTimesOff)
        assertEquals(at("14:56"), f.entry().endTime)
    }

    @Test
    fun finalFourMinutesWithStoppedDieselAreIncluded() = runBlocking {
        val f = Fixture()
        f.repo.finishShift(DATE, at("14:56"), dieselOff = true)

        assertEquals("0.1", f.entry().idleTimesOff)
        assertEquals("", f.entry().idleTimesOn)
    }

    @Test
    fun ordinaryParkingBelowTwentyMinutesIsStillExcluded() = runBlocking {
        val f = Fixture()
        val start = at("13:00")
        val id = f.repo.startParking(1, start, dieselOff = false, isLunch = false)
        f.repo.stopParking(f.sessions.getValue(id), start + 19 * 60_000 + 59_000)

        assertEquals("", f.entry().idleTimesOn)
    }

    @Test
    fun ordinaryParkingAtTwentyMinutesIsIncluded() = runBlocking {
        val f = Fixture()
        val start = at("13:00")
        val id = f.repo.startParking(1, start, dieselOff = false, isLunch = false)
        f.repo.stopParking(f.sessions.getValue(id), start + 20 * 60_000)

        assertEquals("0.3", f.entry().idleTimesOn)
    }

    @Test
    fun shortFinalParkingSplitByDieselStateIncludesBothParts() = runBlocking {
        val f = Fixture()
        f.repo.finishShift(DATE, at("14:50"), dieselOff = true, changeAt = at("14:54"))

        assertEquals("0.1", f.entry().idleTimesOn)
        assertEquals("0.1", f.entry().idleTimesOff)
    }

    @Test
    fun finalParkingBelongsToActiveSubParkWithoutDuplicatingInMainPark() = runBlocking {
        val f = Fixture()
        f.entries[2] = WorkEntry(
            id = 2, shiftDate = DATE, location = "Полимер (Подача)",
            startTime = at("14:30"), isSubPark = true, parentEntryId = 1
        )
        f.repo.finishShift(DATE, at("14:56"), dieselOff = false)

        assertEquals("", f.entry().idleTimesOn)
        assertEquals("0.1", f.entry(2).idleTimesOn)
        assertEquals(at("14:56"), f.entry(2).endTime)
    }

    @Test
    fun finalFourMinutesOfNightShiftStayOnPreviousShiftDate() = runBlocking {
        val f = Fixture()
        f.entries[1] = f.entry().copy(startTime = at("15:00"))
        val now = Instant.parse("2026-12-08T02:56:00Z").toEpochMilli()
        f.repo.finishShift(DATE, now, dieselOff = false)

        assertEquals("0.1", f.entry().idleTimesOn)
        assertEquals(DATE, f.entry().shiftDate)
        assertEquals(now, f.entry().endTime)
    }

    /** In-memory DAO state keeps the repository's full insert/close/recalculation flow real. */
    private class Fixture {
        val entries = linkedMapOf(1L to WorkEntry(
            id = 1, shiftDate = DATE, location = "Южная", startTime = at("03:00")
        ))
        val sessions = linkedMapOf<Long, ParkingSession>()

        private val workDao = object : WorkEntryDao by mock(WorkEntryDao::class.java) {
            override suspend fun getAllOpenEntries(date: String) =
                entries.values.filter { it.shiftDate == date && it.endTime == -1L }

            override suspend fun getEntryById(id: Long) = entries[id]

            override suspend fun update(entry: WorkEntry) {
                entries[entry.id] = entry
            }
        }

        private val parkingDao = object : ParkingSessionDao by mock(ParkingSessionDao::class.java) {
            override suspend fun insert(session: ParkingSession): Long {
                val id = (sessions.keys.maxOrNull() ?: 0L) + 1
                sessions[id] = session.copy(id = id)
                return id
            }

            override suspend fun update(session: ParkingSession) {
                sessions[session.id] = session
            }

            override suspend fun getOpenSession(entryId: Long) =
                sessions.values.firstOrNull { it.workEntryId == entryId && it.endTime == -1L }

            override suspend fun getCompletedSessions(entryId: Long) =
                sessions.values.filter { it.workEntryId == entryId && it.endTime != -1L }
        }

        private val db = mock(AppDatabase::class.java).also {
            `when`(it.workEntryDao()).thenReturn(workDao)
            `when`(it.parkingSessionDao()).thenReturn(parkingDao)
        }
        val repo = JournalRepository(db)

        fun entry(id: Long = 1) = entries.getValue(id)
    }

    companion object {
        private const val DATE = "07.12.2026"

        // UTC; the repository uses Moscow time (UTC+3).
        private fun at(time: String) = Instant.parse("2026-12-07T$time:00Z").toEpochMilli()
    }
}
