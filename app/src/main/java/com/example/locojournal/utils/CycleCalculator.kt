package com.example.locojournal.utils

import com.example.locojournal.data.model.CalendarSettings
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

object CycleCalculator {

    val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /** Тип дня по циклу (без учёта ручных переопределений). Работает на любую дату, вперёд и назад. */
    fun letterForDate(date: LocalDate, settings: CalendarSettings): String {
        val cycle = settings.cycleLetters.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (cycle.isEmpty()) return ""
        val anchor = LocalDate.parse(settings.anchorDate, DATE_FMT)
        val diff = ChronoUnit.DAYS.between(anchor, date)
        val size = cycle.size.toLong()
        val idx = (((diff % size) + size) % size).toInt()
        return cycle[idx]
    }
}
