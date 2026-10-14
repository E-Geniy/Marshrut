package com.example.locojournal.data.model

/** Начальные данные календаря — сеются один раз, при первом обращении (см. CalendarRepository.ensureSeeded). */
object DefaultCalendarData {

    /**
     * Палитра по Obsidian-календарю пользователя (15.10.2026): день — жёлтый, ночь — фиолетовый,
     * отсыпной — лаванда, выходной — почти белый, подработка — оранжевый (обязательно), инструктор —
     * медь, отпуск — зелёный, больничный — красный. ОВ/БД/К/У в Obsidian не было — подобраны по смыслу
     * и так, чтобы все 12 различались. Уже установленным приложениям цвета меняет MIGRATION_13_14.
     */
    val TYPES = listOf(
        DayType("Д",  "Дневная смена",         "#FACC15", isCycleType = true,  isWorkDay = true),
        DayType("Н",  "Ночная смена",          "#8B5CF6", isCycleType = true,  isWorkDay = true),
        DayType("О",  "Отсыпной",              "#C4B5FD", isCycleType = true),
        DayType("В",  "Выходной",              "#E2E8F0", isCycleType = true),
        DayType("П",  "Подработка",            "#F97316", isCycleType = false, isWorkDay = true),
        DayType("И",  "Инструктор",            "#B87333", isCycleType = false, isWorkDay = true),
        DayType("ОТ", "Отпуск",                "#4ADE80", isCycleType = false),
        DayType("ОВ", "Оплачиваемый выходной", "#2DD4BF", isCycleType = false),
        DayType("Б",  "Больничный",            "#EF4444", isCycleType = false),
        DayType("БД", "Больничный без листка", "#F9A8D4", isCycleType = false),
        DayType("К",  "Командировка",          "#38BDF8", isCycleType = false),
        DayType("У",  "Учебный отпуск",        "#E879F9", isCycleType = false)
    )

    val SETTINGS = CalendarSettings(id = 1, anchorDate = "27.04.2026", cycleLetters = "Д,Н,О,В")

    /** Палитра для выбора цвета типа дня в Настройках: 12 цветов по умолчанию + 4 запасных. */
    val COLOR_PALETTE = listOf(
        "#FACC15", "#8B5CF6", "#C4B5FD", "#E2E8F0",
        "#F97316", "#B87333", "#4ADE80", "#2DD4BF",
        "#EF4444", "#F9A8D4", "#38BDF8", "#E879F9",
        "#A3E635", "#FB923C", "#94A3B8", "#6366F1"
    )
}
