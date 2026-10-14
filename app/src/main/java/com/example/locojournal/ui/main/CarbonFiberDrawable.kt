package com.example.locojournal.ui.main

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable

/**
 * Тайловый паттерн «ячейки карбона» для тёмной темы.
 * Рисует маленький тайл 2×2 ячейки, BitmapShader покрывает им весь экран без лишней нагрузки.
 */
class CarbonFiberDrawable(context: Context) : Drawable() {

    private val dp = context.resources.displayMetrics.density
    private val cellPx = (10 * dp).toInt()   // 10dp на ячейку

    private val paint = Paint().apply {
        isFilterBitmap = false               // чёткий пиксельный тайл, без размытия
        shader = BitmapShader(buildTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private fun buildTile(): Bitmap {
        val size = cellPx * 2
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv  = Canvas(bmp)

        // Базовый цвет — ночной синий из тёмной темы
        cv.drawColor(Color.parseColor("#0D1B2A"))

        // Блик (светлая полоса волокна)
        val light = Paint().apply { color = Color.argb(55, 100, 160, 200) }
        // Тень (тёмная полоса)
        val dark  = Paint().apply { color = Color.argb(65,   0,   0,   0) }
        // Граница ячейки
        val edge  = Paint().apply {
            color       = Color.argb(110, 0, 0, 0)
            style       = Paint.Style.STROKE
            strokeWidth = dp                // 1dp — тонкая линия
        }

        val c    = cellPx.toFloat()
        val half = c / 2f

        // Ячейка (0,0): горизонтальное волокно сверху → верхняя половина светлее
        cv.drawRect(0f,  0f,   c,    half, light)
        cv.drawRect(0f,  half, c,    c,    dark)

        // Ячейка (1,0): вертикальное волокно слева → левая половина светлее
        cv.drawRect(c,        0f, c + half, c, light)
        cv.drawRect(c + half, 0f, c * 2,   c, dark)

        // Ячейка (0,1): вертикальное волокно слева → левая половина светлее
        cv.drawRect(0f,   c, half, c * 2, light)
        cv.drawRect(half, c, c,    c * 2, dark)

        // Ячейка (1,1): горизонтальное волокно сверху → верхняя половина светлее
        cv.drawRect(c, c,        c * 2, c + half, light)
        cv.drawRect(c, c + half, c * 2, c * 2,   dark)

        // Тонкие границы между ячейками
        cv.drawLine(c,   0f,   c,   c * 2, edge)
        cv.drawLine(0f,  c,    c * 2, c,   edge)

        return bmp
    }

    override fun draw(canvas: Canvas) = canvas.drawRect(bounds, paint)
    override fun setAlpha(alpha: Int)           { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}
