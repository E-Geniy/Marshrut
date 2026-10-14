package com.example.locojournal.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Единственная строка (id=1): якорная дата цикла и порядок его типов ("Д,Н,О,В"). */
@Entity(tableName = "calendar_settings")
data class CalendarSettings(
    @PrimaryKey val id: Int = 1,
    val anchorDate: String,
    val cycleLetters: String
)
