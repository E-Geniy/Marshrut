package com.example.locojournal.ui.calendar

/** dayOfMonth == 0 — пустая ячейка перед 1-м числом месяца (для выравнивания сетки по дням недели). */
data class CalendarDayCell(
    val date: String,
    val dayOfMonth: Int,
    val letter: String,
    val colorHex: String,
    val isToday: Boolean,
    val isFuture: Boolean,
    val isOverridden: Boolean,
    /** Сплошная рамка (отработано) vs пунктир (прогноз). Правило — CalendarViewModel.recomputeCells. */
    val isFact: Boolean = false
) {
    val isBlank get() = dayOfMonth == 0
}
