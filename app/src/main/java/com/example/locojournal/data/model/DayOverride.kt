package com.example.locojournal.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Ручное переопределение типа дня (дата "dd.MM.yyyy" -> буква типа) поверх вычисленного по циклу. */
@Entity(tableName = "day_overrides")
data class DayOverride(
    @PrimaryKey val date: String,
    val letter: String
)
