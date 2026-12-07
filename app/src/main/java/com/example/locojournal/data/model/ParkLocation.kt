package com.example.locojournal.data.model

data class ParkLocation(
    val name: String,
    val isSubPark: Boolean = false,
    val parentName: String? = null,

    /** Доступные пути; у мест без нумерованных путей список пуст. */
    val paths: List<String> = emptyList(),

    /** true — можно отметить несколько путей сразу (парная работа): СНЭ на Южной, пути 106+107 Парка C. */
    val allowMultiPath: Boolean = false,

    /** Пути, которые отмечаются только по одному: выбор такого снимает остальные (путь 103 Парка C). */
    val soloPaths: Set<String> = emptySet(),

    /**
     * Как записать выбранные пути в журнал. null — по-СНЭшному: «СНЭ-4 п.13 (Вывод)».
     * Задано — «<pathLabel> <пути> (функция)»: «Путь 106, 107 (Вывод)».
     */
    val pathLabel: String? = null,

    /** Выбор Вывод/Подача/оба, в том числе без номера пути (Полимер). */
    val requiresFunction: Boolean = paths.isNotEmpty()
)

/**
 * Полный список мест работы. Подпарки идут сразу после своего родителя и
 * видны в выборе только когда родитель — текущий открытый основной парк.
 */
val PARK_LIST: List<ParkLocation> = listOf(
    ParkLocation("Промбаза"),

    ParkLocation("Парк A"),

    ParkLocation("Северная"),
    ParkLocation("СНЭ-1", isSubPark = true, parentName = "Северная", paths = listOf("1", "2")),
    ParkLocation("СНЭ-2", isSubPark = true, parentName = "Северная", paths = listOf("4", "5")),
    ParkLocation("СНЭ-8", isSubPark = true, parentName = "Северная", paths = listOf("8", "9")),

    ParkLocation("Парк B"),
    ParkLocation("ЭТПГ", isSubPark = true, parentName = "Парк B"),

    ParkLocation("Парк C"),
    // Один пункт с диалогом пути/функции (БАГ-4, решение пользователя 15.10): 106 и 107 можно
    // вместе или по отдельности, 103 — только отдельно (его выбор снимает 106/107 и наоборот)
    ParkLocation("Пути 106, 107, 103", isSubPark = true, parentName = "Парк C", paths = listOf("106", "107", "103"),
                 allowMultiPath = true, soloPaths = setOf("103"), pathLabel = "Путь"),

    ParkLocation("Южная"),
    ParkLocation("СНЭ-3", isSubPark = true, parentName = "Южная", paths = listOf("6", "7"),   allowMultiPath = true),
    ParkLocation("СНЭ-4", isSubPark = true, parentName = "Южная", paths = listOf("13", "14"), allowMultiPath = true),
    ParkLocation("СНЭ-5", isSubPark = true, parentName = "Южная", paths = listOf("8", "9"),   allowMultiPath = true),
    ParkLocation("СНЭ-6", isSubPark = true, parentName = "Южная", paths = listOf("16", "18"), allowMultiPath = true),
    ParkLocation("СНЭ-7", isSubPark = true, parentName = "Южная", paths = listOf("1", "2"),   allowMultiPath = true),
    ParkLocation("СНЭ-9", isSubPark = true, parentName = "Южная", paths = listOf("1", "2"),   allowMultiPath = true),
    ParkLocation("Полимер", isSubPark = true, parentName = "Южная", requiresFunction = true),
    ParkLocation("Стройбаза", isSubPark = true, parentName = "Южная"),
    ParkLocation("ОКТ",       isSubPark = true, parentName = "Южная"),

    ParkLocation("Межпарк")
)
