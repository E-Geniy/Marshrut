package com.example.locojournal.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Смена — контейнер, привязан к дате 1:1 (см. правило «найди-или-создай» в ShiftRepository). */
@Entity(tableName = "shifts")
data class Shift(
    @PrimaryKey val date: String,
    val composer: String? = null,
    val receptionEndTime: Long? = null,
    val handoverEndTime: Long? = null
)
