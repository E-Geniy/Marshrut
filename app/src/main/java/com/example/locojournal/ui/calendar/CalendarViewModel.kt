package com.example.locojournal.ui.calendar

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.map
import androidx.lifecycle.switchMap
import androidx.lifecycle.viewModelScope
import com.example.locojournal.data.db.AppDatabase
import com.example.locojournal.data.model.DayType
import com.example.locojournal.data.model.Shift
import com.example.locojournal.data.repository.CalendarRepository
import com.example.locojournal.data.repository.ShiftRepository
import com.example.locojournal.utils.CycleCalculator
import com.example.locojournal.utils.TimeUtils
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class MonthSummary(
    val counts: List<Pair<DayType, Int>>,
    /**
     * Месячный учёт — это НЕ сумма реальных отрезков сдача−приёмка (те со своими минутами и
     * секундами — внутренний расчёт конкретной смены, см. ShiftFragment). Каждая ЗАВЕРШЁННАЯ
     * смена (заполнены и приёмка, и сдача) в месячном учёте считается ровно за 11 часов, без
     * долей. Плюс каждый прошедший день с отметкой «И» (инструктор) — 8 часов, без смены.
     * ОВ и т.п. — отдельный будущий расчёт, здесь не учтены.
     */
    val accountedHours: Int
)

class CalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = CalendarRepository(AppDatabase.getInstance(application))
    private val shiftRepo = ShiftRepository(AppDatabase.getInstance(application))

    val dayTypes: LiveData<List<DayType>> = repo.dayTypes

    private val _displayedMonth = MediatorLiveData<YearMonth>().apply { value = YearMonth.now(TimeUtils.MSK_ZONE) }
    val displayedMonth: LiveData<YearMonth> = _displayedMonth

    /** Даты всех дней отображаемого месяца в формате хранения (dd.MM.yyyy) — для запроса смен месяца. */
    private val monthDates: LiveData<List<String>> = _displayedMonth.map { month ->
        (1..month.lengthOfMonth()).map { d -> month.atDay(d).format(CycleCalculator.DATE_FMT) }
    }

    /** Смены (с приёмкой/сдачей), реально сохранённые за отображаемый месяц — источник факта для сводки. */
    private val shiftsInMonth: LiveData<List<Shift>> = monthDates.switchMap { shiftRepo.getShiftsForDates(it) }

    /** Даты месяца, по которым есть записи журнала на «Маршруте». */
    private val journalDatesInMonth: LiveData<List<String>> =
        monthDates.switchMap { AppDatabase.getInstance(application).workEntryDao().getDatesWithEntries(it) }

    val cells = MediatorLiveData<List<CalendarDayCell>>()
    val summary = MediatorLiveData<MonthSummary>()

    init {
        viewModelScope.launch { repo.ensureSeeded() }

        cells.addSource(_displayedMonth) { recomputeCells() }
        cells.addSource(repo.settings) { recomputeCells() }
        cells.addSource(repo.overrides) { recomputeCells() }
        cells.addSource(repo.dayTypes) { recomputeCells() }
        cells.addSource(shiftsInMonth) { recomputeCells() }
        cells.addSource(journalDatesInMonth) { recomputeCells() }

        summary.addSource(cells) { recomputeSummary() }
        summary.addSource(repo.dayTypes) { recomputeSummary() }
        summary.addSource(shiftsInMonth) { recomputeSummary() }
    }

    private fun recomputeCells() {
        val month = _displayedMonth.value ?: return
        val settings = repo.settings.value ?: return
        val overridesMap = (repo.overrides.value ?: emptyList()).associateBy { it.date }
        val types = (repo.dayTypes.value ?: emptyList()).associateBy { it.letter }
        // «Сегодня» по МСК, как на «Маршруте»: по часам телефона (МСК+2) Календарь с 22:00 МСК
        // уже жил следующими сутками — кольцо «сегодня», факт/прогноз и тап по завтрашнему дню
        val today = LocalDate.now(TimeUtils.MSK_ZONE)

        // Рабочий день «отработан», если смена реально была: есть журнал на «Маршруте» или заполнены
        // приёмка/сдача. Составитель не в счёт — он подставляется сам при простом открытии карточки.
        val workedDates = (journalDatesInMonth.value ?: emptyList()).toSet() +
            (shiftsInMonth.value ?: emptyList())
                .filter { it.receptionEndTime != null || it.handoverEndTime != null }
                .map { it.date }

        val firstOfMonth = month.atDay(1)
        val leadingBlanks = firstOfMonth.dayOfWeek.value - 1 // Пн=1..Вс=7 -> 0..6 пустых ячеек перед 1-м числом

        val list = mutableListOf<CalendarDayCell>()
        for (i in 0 until leadingBlanks) {
            list.add(CalendarDayCell("blank$i", 0, "", "", isToday = false, isFuture = false, isOverridden = false))
        }
        for (d in 1..month.lengthOfMonth()) {
            val date = month.atDay(d)
            val dateStr = date.format(CycleCalculator.DATE_FMT)
            val override = overridesMap[dateStr]
            val letter = override?.letter ?: CycleCalculator.letterForDate(date, settings)
            val isFuture = date.isAfter(today)
            // Факт (сплошная рамка), решение пользователя 15.10.2026:
            // - будущее — всегда прогноз;
            // - день с ручной отметкой (И, ОТ, Б, П…) — факт: пользователь сам его отметил;
            // - рабочий по графику (Д/Н) — факт, только если смена реально была (workedDates);
            //   незаполненная/пропущенная остаётся пунктиром и бросается в глаза;
            // - нерабочий по графику (О/В) — факт, как только прошёл: заполнять там нечего.
            val isFact = when {
                isFuture -> false
                override != null -> true
                types[letter]?.isWorkDay == true -> dateStr in workedDates
                else -> true
            }
            list.add(
                CalendarDayCell(
                    date = dateStr,
                    dayOfMonth = d,
                    letter = letter,
                    colorHex = types[letter]?.colorHex ?: "#9E9E9E",
                    isToday = date == today,
                    isFuture = isFuture,
                    isOverridden = override != null,
                    isFact = isFact
                )
            )
        }
        cells.value = list
    }

    private fun recomputeSummary() {
        val list = cells.value ?: return
        val types = repo.dayTypes.value ?: emptyList()
        val counts = list.filter { !it.isBlank }.groupingBy { it.letter }.eachCount()

        // Инструкторские дни считаются по одной отметке «И» в календаре (приёмки/сдачи у них
        // не бывает — это пятидневка 08:00–17:00 с часом обеда = 8 ч). Будущие отметки — ещё план.
        val instructorDates = list
            .filter { !it.isBlank && !it.isFuture && it.letter == INSTRUCTOR_LETTER }
            .map { it.date }.toSet()

        // Факт месяца — количество ЗАВЕРШЁННЫХ смен (не количество дней Д/Н по календарю: смена
        // могла не состояться или, наоборот, случиться вне плана). Завершена — значит заполнены
        // и приёмка, и сдача. Каждая такая смена = ровно 11 часов, без долей (см. MonthSummary).
        // Смена на инструкторский день не считается повторно — он уже учтён по отметке.
        val completedShifts = (shiftsInMonth.value ?: emptyList()).count { shift ->
            val reception = shift.receptionEndTime
            val handover = shift.handoverEndTime
            shift.date !in instructorDates && reception != null && handover != null && handover > reception
        }

        summary.value = MonthSummary(
            counts = types.mapNotNull { t -> counts[t.letter]?.let { t to it } },
            accountedHours = completedShifts * FLAT_SHIFT_HOURS + instructorDates.size * INSTRUCTOR_DAY_HOURS
        )
    }

    fun nextMonth() { _displayedMonth.value = _displayedMonth.value?.plusMonths(1) }
    fun prevMonth() { _displayedMonth.value = _displayedMonth.value?.minusMonths(1) }

    fun setOverride(date: String, letter: String) = viewModelScope.launch { repo.setOverride(date, letter) }
    fun clearOverride(date: String) = viewModelScope.launch { repo.clearOverride(date) }

    companion object {
        /** Месячный учёт: 1 завершённая смена = ровно столько часов, без долей (см. MonthSummary). */
        private const val FLAT_SHIFT_HOURS = 11
        /** Инструкторский день: 08:00–17:00 минус час обеда, засчитывается по отметке типа дня. */
        private const val INSTRUCTOR_LETTER = "И"
        private const val INSTRUCTOR_DAY_HOURS = 8
    }
}
