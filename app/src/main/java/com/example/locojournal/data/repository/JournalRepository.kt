package com.example.locojournal.data.repository

import androidx.lifecycle.LiveData
import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.model.ParkLocation
import com.example.locojournal.data.model.ParkingSession
import com.example.locojournal.data.model.WorkEntry
import com.example.locojournal.utils.TimeUtils

private const val MIN_PARKING_MS = 20 * 60 * 1000L  // 20 минут — минимальная учитываемая стоянка

/**
 * Незакрытая смена продолжается, только если с её начала прошло меньше этого. Смена 12 ч +
 * запас на задержку; защита от того, чтобы забытое «Окончание смены» не утянуло в старую
 * дату следующую смену через сутки-другие.
 */
private const val MAX_OPEN_SHIFT_SPAN_MS = 20 * 60 * 60 * 1000L

class JournalRepository(private val db: AppDatabase) {

    /**
     * Дата смены, в которую должны попадать события в момент now. Дата НЕ снимается один раз
     * при создании экрана: тогда пересоздание экрана после полуночи (поворот, тёмная тема,
     * выгрузка приложения системой) начинало новую смену на новую дату — смена раздваивалась.
     * 1. Есть незакрытая смена, начатая не слишком давно, — продолжаем её, какое бы ни было число.
     * 2. Иначе — по началу смены (TimeUtils.shiftDateString): 00:00–05:59 относится к ночной
     *    смене, начатой вчера в 18:00.
     */
    suspend fun resolveWorkDate(now: Long): String {
        val open = db.workEntryDao().getLatestOpenEntry()
        if (open != null) {
            val firstStart = db.workEntryDao().getEntriesByDateSync(open.shiftDate)
                .firstOrNull()?.startTime ?: open.startTime
            if (now - TimeUtils.shiftStartTimeMsk(firstStart) < MAX_OPEN_SHIFT_SPAN_MS) return open.shiftDate
        }
        return TimeUtils.shiftDateString(now)
    }

    fun getEntriesByDate(date: String): LiveData<List<WorkEntry>> =
        db.workEntryDao().getEntriesByDate(date)

    suspend fun getEntriesByDateSync(date: String): List<WorkEntry> =
        db.workEntryDao().getEntriesByDateSync(date)

    // ---- Смена места работы ----

    /**
     * Первое нажатие «Смена парка» за смену.
     * Создаёт запись начиная с начала смены (06:00/18:00 МСК) и добавляет
     * стоянку от начала смены до сейчас (если она >= 20 мин).
     *
     * @param dieselOff состояние дизеля у границы «сейчас» (на момент нажатия кнопки)
     * @param changeAt  если дизель менял состояние внутри периода — момент смены;
     *                  период до него получает противоположное состояние
     */
    suspend fun startFirstLocation(
        date: String, park: ParkLocation, now: Long, dieselOff: Boolean, changeAt: Long? = null
    ): Long {
        val shiftStart = TimeUtils.shiftStartTimeMsk(now)
        val entryId = db.workEntryDao().insert(
            WorkEntry(shiftDate = date, location = park.name, startTime = now,
                      isSubPark = park.isSubPark)
        )
        // Начальная стоянка — от начала смены до первого отправления
        if (now - shiftStart >= MIN_PARKING_MS) {
            if (changeAt != null && changeAt in (shiftStart + 1) until now) {
                db.parkingSessionDao().insert(
                    ParkingSession(workEntryId = entryId, startTime = shiftStart, endTime = changeAt,
                                   dieselOff = !dieselOff, forceInclude = true)
                )
                db.parkingSessionDao().insert(
                    ParkingSession(workEntryId = entryId, startTime = changeAt, endTime = now,
                                   dieselOff = dieselOff, forceInclude = true)
                )
            } else {
                db.parkingSessionDao().insert(
                    ParkingSession(workEntryId = entryId, startTime = shiftStart, endTime = now,
                                   dieselOff = dieselOff)
                )
            }
            recalculateEntry(db.workEntryDao().getEntryById(entryId)!!, null)
        }
        return entryId
    }

    /**
     * Обычная смена парка (не первая). Три сценария:
     * 1. Подпарк — основной парк не закрывается.
     * 2. Возврат в текущий основной — закрывается только подпарк.
     * 3. Другой основной — закрывается всё.
     */
    suspend fun startNewLocation(date: String, park: ParkLocation, now: Long): Long {
        val openMain = db.workEntryDao().getOpenMainEntry(date)
        val openSub  = db.workEntryDao().getOpenSubEntry(date)

        return when {
            park.isSubPark -> {
                if (openSub != null) closeEntry(openSub, now)
                db.workEntryDao().insert(
                    WorkEntry(shiftDate = date, location = park.name, startTime = now,
                              isSubPark = true, parentEntryId = openMain?.id)
                )
            }
            openMain != null && openMain.location == park.name -> {
                if (openSub != null) closeEntry(openSub, now)
                openMain.id
            }
            else -> {
                if (openSub  != null) closeEntry(openSub, now)
                if (openMain != null) closeEntry(openMain, now)
                db.workEntryDao().insert(
                    WorkEntry(shiftDate = date, location = park.name, startTime = now)
                )
            }
        }
    }

    /**
     * Завершает запись: закрывает открытый сеанс, пересчитывает стоянки.
     */
    suspend fun closeEntry(entry: WorkEntry, endTime: Long) {
        val openSession = db.parkingSessionDao().getOpenSession(entry.id)
        if (openSession != null) {
            db.parkingSessionDao().update(openSession.copy(endTime = endTime))
        }
        recalculateEntry(db.workEntryDao().getEntryById(entry.id) ?: entry, endTime)
    }

    /**
     * Окончание смены:
     * 1. Останавливает активный таймер стоянки (если идёт).
     * 2. Добавляет финальную стоянку от сейчас до конца смены независимо от порога 20 мин.
     * 3. Закрывает все открытые записи временем конца смены.
     *
     * @param dieselOff состояние дизеля у границы «конец смены»
     * @param changeAt  если дизель менял состояние внутри периода — момент смены;
     *                  период до него получает противоположное состояние
     */
    suspend fun finishShift(date: String, now: Long, dieselOff: Boolean, changeAt: Long? = null) {
        val shiftEnd    = TimeUtils.shiftEndTimeMsk(now)
        val openEntries = db.workEntryDao().getAllOpenEntries(date)
        val activeEntry = openEntries.firstOrNull { it.isSubPark } ?: openEntries.firstOrNull()

        if (activeEntry != null) {
            // Останавливаем активный таймер стоянки (если был запущен)
            val openSession = db.parkingSessionDao().getOpenSession(activeEntry.id)
            if (openSession != null) {
                db.parkingSessionDao().update(openSession.copy(endTime = now))
            }
            // Конечная стоянка — от нажатия кнопки до конца смены
            if (shiftEnd > now) {
                if (changeAt != null && changeAt in (now + 1) until shiftEnd) {
                    db.parkingSessionDao().insert(
                        ParkingSession(workEntryId = activeEntry.id, startTime = now, endTime = changeAt,
                                       dieselOff = !dieselOff, forceInclude = true)
                    )
                    db.parkingSessionDao().insert(
                        ParkingSession(workEntryId = activeEntry.id, startTime = changeAt, endTime = shiftEnd,
                                       dieselOff = dieselOff, forceInclude = true)
                    )
                } else {
                    db.parkingSessionDao().insert(
                        ParkingSession(workEntryId = activeEntry.id, startTime = now, endTime = shiftEnd,
                                       dieselOff = dieselOff, forceInclude = true)
                    )
                }
            }
        }

        // Закрываем все открытые записи реальным временем нажатия кнопки
        openEntries.forEach { closeEntry(it, now) }
    }

    // ---- Стоянки ----

    suspend fun getActiveEntry(date: String): WorkEntry? =
        db.workEntryDao().getOpenSubEntry(date) ?: db.workEntryDao().getOpenMainEntry(date)

    suspend fun getOpenMainEntry(date: String): WorkEntry? =
        db.workEntryDao().getOpenMainEntry(date)

    suspend fun getOpenSubEntry(date: String): WorkEntry? =
        db.workEntryDao().getOpenSubEntry(date)

    suspend fun getOpenSession(entryId: Long): ParkingSession? =
        db.parkingSessionDao().getOpenSession(entryId)

    suspend fun startParking(entryId: Long, startTime: Long, dieselOff: Boolean, isLunch: Boolean): Long =
        db.parkingSessionDao().insert(
            ParkingSession(workEntryId = entryId, startTime = startTime,
                           dieselOff = dieselOff, isLunch = isLunch)
        )

    suspend fun stopParking(session: ParkingSession, endTime: Long) {
        db.parkingSessionDao().update(session.copy(endTime = endTime))
        val entry = db.workEntryDao().getEntryById(session.workEntryId) ?: return
        recalculateEntry(entry, null)
    }

    /**
     * «Отменить» после «Окончания стоянки» (случайное нажатие в тряске): стоянка снова открыта,
     * как будто её не останавливали, — отчёт пересчитывается без неё.
     */
    suspend fun reopenParking(session: ParkingSession) {
        db.parkingSessionDao().update(session.copy(endTime = -1L))
        val entry = db.workEntryDao().getEntryById(session.workEntryId) ?: return
        recalculateEntry(entry, null)
    }

    /**
     * Пересчитывает idleTimesOff/idleTimesOn для записи.
     * Учитываются сеансы >= 20 мин, а также граничные сеансы с forceInclude.
     */
    private suspend fun recalculateEntry(entry: WorkEntry, forceEndTime: Long?) {
        val sessions = db.parkingSessionDao().getCompletedSessions(entry.id)

        fun List<ParkingSession>.toTimesString(): String =
            mapNotNull { s ->
                // Секунды отбрасываются у ДЛИТЕЛЬНОСТИ, не у концов: 19:59 на таймере = 19 мин
                val ms = (s.endTime - s.startTime) / 60_000 * 60_000
                // < 20 мин не учитываем, кроме финальной стоянки и фрагментов граничного периода
                if (ms < MIN_PARKING_MS && !s.forceInclude) return@mapNotNull null
                val h = TimeUtils.msToHoursRounded(ms)
                if (h > 0.0) TimeUtils.formatHours(h) else null
            }.joinToString(",")

        val timesOff   = sessions.filter {  it.dieselOff }.toTimesString()
        val timesOn    = sessions.filter { !it.dieselOff }.toTimesString()
        val hasLunch   = sessions.any    {  it.isLunch }
        val lunchOff   = sessions.filter {  it.dieselOff &&  it.isLunch }.toTimesString()
        val lunchOn    = sessions.filter { !it.dieselOff &&  it.isLunch }.toTimesString()

        db.workEntryDao().update(
            entry.copy(
                endTime      = forceEndTime ?: entry.endTime,
                idleTimesOff = timesOff,
                idleTimesOn  = timesOn,
                hasLunch     = hasLunch,
                lunchTimeOff = lunchOff,
                lunchTimeOn  = lunchOn
            )
        )
    }

    suspend fun deleteEntry(entry: WorkEntry) = db.workEntryDao().delete(entry)

    suspend fun updateEntry(entry: WorkEntry) = db.workEntryDao().update(entry)

    suspend fun getShiftDates(): List<String> {
        val raw = db.workEntryDao().getDistinctDates()
        val sdf = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
        return raw.sortedByDescending { runCatching { sdf.parse(it) }.getOrNull() }
    }
}
