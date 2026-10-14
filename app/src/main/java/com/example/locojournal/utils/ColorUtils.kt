package com.example.locojournal.utils

import android.graphics.Color

fun parseColorSafe(colorHex: String, fallback: Int = Color.GRAY): Int =
    try { Color.parseColor(colorHex) } catch (e: IllegalArgumentException) { fallback }

/** Тот же цвет с заданной альфой (0..255) — для мягкой заливки фона. */
fun withAlpha(colorHex: String, alpha: Int): Int {
    val c = parseColorSafe(colorHex)
    return Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
}

/** Тот же цвет, но темнее (factor < 1) — для рамки, заметной поверх сплошной заливки того же оттенка. */
fun darkerColor(colorHex: String, factor: Float = 0.65f): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(parseColorSafe(colorHex), hsv)
    hsv[2] *= factor
    return Color.HSVToColor(hsv)
}
