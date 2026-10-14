package com.example.locojournal.ui.main

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import com.example.locojournal.R

/**
 * Линия маршрута слева от строки таблицы (UI_REDESIGN.md, 2.4): вертикальная линия через все
 * строки и кружок на каждой. Цвет кружка — только по состоянию: текущая строка крупнее и
 * accentBright, завершённые приглушённые. Рисуется на Canvas — дёшево, без лишних View.
 */
class RouteLineView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var isFirst = false
        set(v) { field = v; invalidate() }
    var isLast = false
        set(v) { field = v; invalidate() }
    var isCurrent = false
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.ui_outline)
        strokeWidth = 2 * dp
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * dp
        color = ContextCompat.getColor(context, R.color.ui_accent_bright)
    }
    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * dp
        color = ContextCompat.getColor(context, R.color.ui_accent_bright)
    }
    /** 0..1 — расходящееся кольцо вокруг точки новой записи; null — вспышки нет. */
    private var flashProgress: Float? = null

    /** Одна вспышка точки — когда строка только что добавлена (смена парка сработала). */
    fun flash() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 700
            interpolator = DecelerateInterpolator()
            addUpdateListener { flashProgress = it.animatedValue as Float; invalidate() }
            doOnEnd { flashProgress = null; invalidate() }
            start()
        }
    }

    private val mutedColor = ContextCompat.getColor(context, R.color.ui_on_surface_muted)
    private val currentColor = ContextCompat.getColor(context, R.color.ui_accent_bright)
    private val holeColor = ContextCompat.getColor(context, R.color.ui_surface)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        if (!isFirst) canvas.drawLine(cx, 0f, cx, cy, linePaint)
        if (!isLast) canvas.drawLine(cx, cy, cx, height.toFloat(), linePaint)

        if (isCurrent) {
            // Крупное кольцо с яркой серединой — заметно при беглом взгляде
            dotPaint.color = holeColor
            canvas.drawCircle(cx, cy, 7 * dp, dotPaint)
            canvas.drawCircle(cx, cy, 7 * dp, ringPaint)
            dotPaint.color = currentColor
            canvas.drawCircle(cx, cy, 3.5f * dp, dotPaint)
        } else {
            dotPaint.color = mutedColor
            canvas.drawCircle(cx, cy, 4 * dp, dotPaint)
        }

        flashProgress?.let { p ->
            flashPaint.alpha = ((1 - p) * 255).toInt()
            canvas.drawCircle(cx, cy, (7 + 9 * p) * dp, flashPaint)
        }
    }
}
