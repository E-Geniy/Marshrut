package com.example.locojournal.data.repository

import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.model.Route
import com.example.locojournal.data.model.Shift
import com.example.locojournal.utils.CycleCalculator
import com.example.locojournal.utils.TimeUtils
import java.time.LocalDate

/**
 * Поиск смен, раздвоенных в полночь до фикса JournalRepository.resolveWorkDate (0.20).
 * ТОЛЬКО показывает — ничего не правит и не удаляет: что склеивать, решает пользователь.
 */
class DiagnosticsRepository(private val db: AppDatabase) {

    /** Человекочитаемые находки, по одной на строку; пусто — всё чисто. */
    suspend fun findSplitShifts(currentWorkDate: String): List<String> {
        val entries = db.workEntryDao().getAllSync()
        val byDate = entries.groupBy { it.shiftDate }
        val shifts = db.shiftDao().getAllOnce()
        val routesByDate = db.routeDao().getAllOnce().groupBy { it.shiftDate }
        val found = mutableListOf<Pair<LocalDate, String>>()

        // 1. Записи журнала, по времени относящиеся к ночной смене ПРЕДЫДУЩЕЙ даты:
        //    нажатие в 00:00–05:59, попавшее в журнал под новым числом.
        byDate.forEach { (date, list) ->
            val misdated = list.filter { TimeUtils.shiftDateString(it.startTime) != date }
            if (misdated.isEmpty()) return@forEach
            val belongsTo = TimeUtils.shiftDateString(misdated.first().startTime)
            val what = misdated.joinToString { "${it.location} ${TimeUtils.formatTime(it.startTime)}" }
            val tail = if (byDate.containsKey(belongsTo)) " — смена раздвоена, у $belongsTo тоже есть журнал"
                       else ""
            found += parse(date) to "Журнал $date: записи после полуночи относятся к ночной смене $belongsTo ($what)$tail"
        }

        // 2. Незакрытые записи в прошлых сменах — «Окончание смены» их уже не закроет.
        byDate.forEach { (date, list) ->
            if (date == currentWorkDate) return@forEach
            val open = list.filter { it.endTime == -1L }
            if (open.isEmpty()) return@forEach
            val what = open.joinToString { "${it.location} с ${TimeUtils.formatTime(it.startTime)}" }
            found += parse(date) to "Журнал $date: смена не закрыта ($what)"
        }

        // 3. Пустые карточки смен на следующий день после ночной смены — их создавала иконка
        //    «Данные смены», когда после полуночи пересоздавался экран.
        shifts.forEach { shift ->
            if (!shift.isEmpty(routesByDate[shift.date].orEmpty()) || byDate.containsKey(shift.date)) return@forEach
            val prev = parse(shift.date).minusDays(1).format(CycleCalculator.DATE_FMT)
            val prevHadNight = byDate[prev].orEmpty().any { hourMsk(it.startTime) >= 18 } ||
                shifts.any { it.date == prev && !it.isEmpty(routesByDate[prev].orEmpty()) }
            if (prevHadNight) {
                found += parse(shift.date) to "Карточка смены ${shift.date} пустая — вероятно, двойник смены $prev"
            }
        }

        return found.sortedBy { it.first }.map { it.second }.distinct()
    }

    private fun Shift.isEmpty(routes: List<Route>): Boolean =
        composer.isNullOrBlank() && receptionEndTime == null && handoverEndTime == null &&
            routes.all {
                it.locomotiveSeries.isNullOrBlank() && it.locomotiveNumber.isNullOrBlank() &&
                    it.kpd.isNullOrBlank() && it.mpme.isNullOrBlank() &&
                    it.fuelReceivedLiters == null && it.fuelReceivedKg == null &&
                    it.fuelServicedLiters == null && it.fuelServicedKg == null &&
                    it.fuelHandedLiters == null && it.fuelHandedKg == null
            }

    private fun parse(date: String): LocalDate = LocalDate.parse(date, CycleCalculator.DATE_FMT)

    private fun hourMsk(ms: Long): Int =
        java.util.Calendar.getInstance(TimeUtils.MSK).apply { timeInMillis = ms }.get(java.util.Calendar.HOUR_OF_DAY)
}
