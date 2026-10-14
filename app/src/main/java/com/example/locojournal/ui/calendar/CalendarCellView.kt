package com.example.locojournal.ui.calendar

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.example.locojournal.R

/**
 * Фон ячейки дня в стиле Obsidian-календаря пользователя (UI_REDESIGN.md, раздел 3):
 * - заливка — цвет типа дня, сильно затемнённый (~25% поверх surface);
 * - рамка 2dp полным цветом типа: сплошная — факт, пунктир — прогноз по циклу;
 * - сегодня — дополнительное внешнее кольцо accentBright с зазором.
 * Цвета вычисляются из цвета типа, поэтому читаемо при любом цвете, выбранном в Настройках.
 *
 * Пунктир рисуется DashPathEffect'ом в программном слое: прежняя попытка через
 * GradientDrawable.setStroke(dash) не рисовалась при аппаратном ускорении (DEVLOG 04.09).
 * Ячеек ~40 по 48dp — программная отрисовка тут ничего не стоит.
 */
class CalendarCellView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val surface = ContextCompat.getColor(context, R.color.ui_surface)

    private var typeColor = 0
    private var dashed = false
    private var today = false

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * dp
    }
    private val todayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * dp
        color = ContextCompat.getColor(context, R.color.ui_accent_bright)
    }
    private val dash = DashPathEffect(floatArrayOf(4 * dp, 3 * dp), 0f)
    private val rect = RectF()
    private val path = Path()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun bind(typeColor: Int, isForecast: Boolean, isToday: Boolean) {
        this.typeColor = typeColor
        dashed = isForecast
        today = isToday
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val ring = 2 * dp       // толщина кольца «сегодня»
        val gap = 2 * dp        // зазор между кольцом и рамкой
        val inset = ring + gap + borderPaint.strokeWidth / 2
        val radius = 10 * dp

        // Заливка: цвет типа ~25% поверх surface — непрозрачная, от фоновой картинки не зависит
        fillPaint.color = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(typeColor, 64), surface)
        rect.set(inset, inset, width - inset, height - inset)
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        borderPaint.color = typeColor
        borderPaint.pathEffect = if (dashed) dash else null
        path.reset()
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        canvas.drawPath(path, borderPaint)

        if (today) {
            val r = ring / 2
            rect.set(r, r, width - r, height - r)
            canvas.drawRoundRect(rect, radius + gap + ring, radius + gap + ring, todayPaint)
        }
    }
}
