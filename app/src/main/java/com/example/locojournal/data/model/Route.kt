package com.example.locojournal.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Маршрут принадлежит смене; своё «железо» — локомотив + топливо.
 * Обычно один на смену; при замене локомотива добавляется второй (тот же shiftDate).
 * Литры — независимая ячейка от кг (плотность не считаем); пусто ≠ ноль — оба Double? нужны для этого.
 */
@Entity(tableName = "routes")
data class Route(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shiftDate: String,
    val locomotiveSeries: String? = null,
    val locomotiveNumber: String? = null,
    /** Номер кассеты/блока КПД — привязан к конкретному локомотиву, как и mpme. */
    val kpd: String? = null,
    val mpme: String? = null,
    val fuelReceivedLiters: Double? = null,
    val fuelReceivedKg: Double? = null,
    /** Экипировка — дозаправка в течение смены (не обязательна). */
    val fuelServicedLiters: Double? = null,
    val fuelServicedKg: Double? = null,
    val fuelHandedLiters: Double? = null,
    val fuelHandedKg: Double? = null
)

/** Расход = принято + экипировано (0, если не было) − сдано. null — нет данных хотя бы с одной стороны (принято/сдано). */
val Route.fuelConsumptionLiters: Double?
    get() = if (fuelReceivedLiters != null && fuelHandedLiters != null)
        fuelReceivedLiters + (fuelServicedLiters ?: 0.0) - fuelHandedLiters
    else null

val Route.fuelConsumptionKg: Double?
    get() = if (fuelReceivedKg != null && fuelHandedKg != null)
        fuelReceivedKg + (fuelServicedKg ?: 0.0) - fuelHandedKg
    else null
