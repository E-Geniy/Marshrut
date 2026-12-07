package com.example.locojournal.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Один сеанс стоянки (один цикл Начало → Окончание стоянки).
 */
@Entity(tableName = "parking_sessions")
data class ParkingSession(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val workEntryId: Long,
    val startTime: Long,
    val endTime: Long = -1L,

    /** true — двигатель заглушён */
    val dieselOff: Boolean,

    /** true — стоянка обеда (не краснеет таймер, визуально обведена овалом) */
    val isLunch: Boolean = false,

    /**
     * true — не применять минимальный порог MIN_PARKING_MS при подсчёте.
     * Нужно для финальной стоянки любой длительности и сеансов, на которые разбит граничный период смены (начало/конец)
     * из-за смены состояния дизеля внутри него — каждая половина сама по себе
     * может быть короче 20 мин, но обе должны попасть в отчёт.
     */
    val forceInclude: Boolean = false
)
