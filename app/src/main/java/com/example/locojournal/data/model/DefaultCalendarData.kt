package com.example.locojournal.data.model

/** Начальные данные календаря — сеются один раз, при первом обращении (см. CalendarRepository.ensureSeeded). */
object DefaultCalendarData {

    val TYPES = listOf(
        DayType("Д",  "Дневная смена",        "#4FC3F7", isCycleType = true,  isWorkDay = true),
        DayType("Н",  "Ночная смена",          "#7986CB", isCycleType = true,  isWorkDay = true),
        DayType("О",  "Отсыпной",              "#4DB6AC", isCycleType = true),
        DayType("В",  "Выходной",              "#9E9E9E", isCycleType = true),
        DayType("П",  "Подработка",            "#FF9800", isCycleType = false, isWorkDay = true),
        DayType("И",  "Инструктор",            "#FFCA28", isCycleType = false, isWorkDay = true),
        DayType("ОТ", "Отпуск",                "#66BB6A", isCycleType = false),
        DayType("ОВ", "Оплачиваемый выходной", "#4DD0E1", isCycleType = false),
        DayType("Б",  "Больничный",            "#EF5350", isCycleType = false),
        DayType("БД", "Больничный без листка", "#E57373", isCycleType = false),
        DayType("К",  "Командировка",          "#BA68C8", isCycleType = false),
        DayType("У",  "Учебный отпуск",        "#FFEE58", isCycleType = false)
    )

    val SETTINGS = CalendarSettings(id = 1, anchorDate = "27.04.2026", cycleLetters = "Д,Н,О,В")

    /** Палитра для выбора цвета типа дня в Настройках. */
    val COLOR_PALETTE = listOf(
        "#4FC3F7", "#7986CB", "#4DB6AC", "#9E9E9E",
        "#FF9800", "#FFCA28", "#66BB6A", "#4DD0E1",
        "#EF5350", "#E57373", "#BA68C8", "#FFEE58",
        "#90A4AE", "#A1887F", "#F06292", "#8D6E63"
    )
}
