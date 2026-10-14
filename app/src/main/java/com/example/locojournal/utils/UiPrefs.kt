package com.example.locojournal.utils

import android.content.Context

/** Настройки оформления этого устройства (не данные учёта — поэтому SharedPreferences, а не Room). */
object UiPrefs {

    private const val PREFS = "ui"
    private const val KEY_MAZE = "maze_enabled"

    /** Фон-лабиринт на «Календаре»/«Настройках». По умолчанию включён. */
    fun isMazeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_MAZE, true)

    fun setMazeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_MAZE, enabled).apply()
    }
}
