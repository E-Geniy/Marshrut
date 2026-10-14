package com.example.locojournal.utils

import android.graphics.Color

fun parseColorSafe(colorHex: String, fallback: Int = Color.GRAY): Int =
    try { Color.parseColor(colorHex) } catch (e: IllegalArgumentException) { fallback }

/** Тот же цвет с заданной альфой (0..255) — для мягкой заливки фона. */
fun withAlpha(colorHex: String, alpha: Int): Int {
    val c = parseColorSafe(colorHex)
    return Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
}
