package com.example.locojournal.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Тип дня в календаре: буква-метка + название + цвет. Д/Н/О/В ставятся из цикла автоматически, остальные — вручную. */
@Entity(tableName = "day_types")
data class DayType(
    @PrimaryKey val letter: String,
    val fullName: String,
    val colorHex: String,
    val isCycleType: Boolean,
    /** Подразумевает маршрут/выход на линию (Д, Н, П, И) — от этого зависит поведение тапа по дню в календаре. */
    val isWorkDay: Boolean = false
)
