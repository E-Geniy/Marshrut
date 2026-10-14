package com.example.locojournal.data.model

data class ParkLocation(
    val name: String,
    val isSubPark: Boolean = false,
    val parentName: String? = null,

    /** Непусто — при выборе показываем диалог выбора пути/функции (СНЭ). */
    val paths: List<String> = emptyList(),

    /** true — можно отметить оба пути сразу (парная работа): СНЭ на Южной и пути 106/107 Парка C. */
    val allowMultiPath: Boolean = false,

    /**
     * Как записать выбранные пути в журнал. null — по-СНЭшному: «СНЭ-4 п.13 (Вывод)».
     * Задано — «<pathLabel> <пути> (функция)»: «Путь 106, 107 (Вывод)».
     */
    val pathLabel: String? = null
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
    // Один пункт с диалогом пути/функции, как у СНЭ на Южной (БАГ-4 из багрепорта v3, решение пользователя 15.10)
    ParkLocation("Пути 106/107", isSubPark = true, parentName = "Парк C", paths = listOf("106", "107"),
                 allowMultiPath = true, pathLabel = "Путь"),
    ParkLocation("Склад п.103", isSubPark = true, parentName = "Парк C"),

    ParkLocation("Южная"),
    ParkLocation("СНЭ-3", isSubPark = true, parentName = "Южная", paths = listOf("6", "7"),   allowMultiPath = true),
    ParkLocation("СНЭ-4", isSubPark = true, parentName = "Южная", paths = listOf("13", "14"), allowMultiPath = true),
    ParkLocation("СНЭ-5", isSubPark = true, parentName = "Южная", paths = listOf("8", "9"),   allowMultiPath = true),
    ParkLocation("СНЭ-6", isSubPark = true, parentName = "Южная", paths = listOf("16", "18"), allowMultiPath = true),
    ParkLocation("СНЭ-7", isSubPark = true, parentName = "Южная", paths = listOf("1", "2"),   allowMultiPath = true),
    ParkLocation("СНЭ-9", isSubPark = true, parentName = "Южная", paths = listOf("1", "2"),   allowMultiPath = true),
    ParkLocation("Стройбаза", isSubPark = true, parentName = "Южная"),
    ParkLocation("ОКТ",       isSubPark = true, parentName = "Южная"),

    ParkLocation("Межпарк")
)
