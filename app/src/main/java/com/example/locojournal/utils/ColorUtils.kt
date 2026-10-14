package com.example.locojournal.utils

import android.graphics.Color

fun parseColorSafe(colorHex: String, fallback: Int = Color.GRAY): Int =
    try { Color.parseColor(colorHex) } catch (e: IllegalArgumentException) { fallback }
