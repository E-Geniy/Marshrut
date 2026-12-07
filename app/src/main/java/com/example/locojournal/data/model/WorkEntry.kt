package com.example.locojournal.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "work_entries")
data class WorkEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val shiftDate: String,
    val location: String,
    val startTime: Long,
    val endTime: Long = -1L,

    /** Стоянки с заглушённым ДВС через запятую: "0.6,0.3" (>= 20 мин и граничные исключения) */
    val idleTimesOff: String = "",

    /** Стоянки с работающим ДВС через запятую: "0.4" (>= 20 мин и граничные исключения) */
    val idleTimesOn: String = "",

    val isSubPark: Boolean = false,
    val parentEntryId: Long? = null,

    val hasLunch: Boolean = false,

    /** Часы обеденных стоянок с заглушённым ДВС (для оранжевой подсветки) */
    val lunchTimeOff: String = "",

    /** Часы обеденных стоянок с работающим ДВС (для оранжевой подсветки) */
    val lunchTimeOn: String = ""
)
