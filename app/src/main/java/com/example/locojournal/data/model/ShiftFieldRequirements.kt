package com.example.locojournal.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Единственная строка (id=1): какие поля смены обязательны для статуса «полностью заполнено». Настраивается в Настройках. */
@Entity(tableName = "shift_field_requirements")
data class ShiftFieldRequirements(
    @PrimaryKey val id: Int = 1,
    val requireComposer: Boolean = true,
    val requireReceptionTime: Boolean = true,
    val requireHandoverTime: Boolean = true,
    val requireFuelHandedLiters: Boolean = true
)
