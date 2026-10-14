package com.example.locojournal.ui.main

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * «Секундная стрелка» таймера стоянки (UI_REDESIGN.md, раздел 7): тонкая линия, которая за минуту
 * обегает рамку панели таймера по часовой стрелке от середины верхнего края. Панель прямоугольная,
 * поэтому вместо кольца — путь по её скруглённой рамке.
 *
 * Без постоянной анимации: таймер тикает раз в секунду, линия за 250 мс доезжает до новой
 * секунды и стоит — батарея не тратится на перерисовку 60 раз в секунду.
 */
class SecondsTraceView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val cornerRadius = 16 * dp // как у Widget.LocoJournal.Panel

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * dp
        strokeCap = Paint.Cap.ROUND
    }
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val path = Path()
    private val segment = Path()
    private val measure = PathMeasure()
    private val head = FloatArray(2)
    private var length = 0f

    /** 0..1 — доля минуты, нарисованная сейчас. */
    private var shown = 0f
    private var animator: ValueAnimator? = null

    /** fraction — доля текущей минуты (секунды/60); color — цвет линии под состояние таймера. */
    fun setProgress(fraction: Float, color: Int) {
        linePaint.color = color
        headPaint.color = color
        animator?.cancel()
        if (fraction < shown) {
            // Новая минута — линия начинается заново, без «обратной перемотки»
            shown = fraction
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(shown, fraction).apply {
            duration = 250
            interpolator = DecelerateInterpolator()
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun reset() {
        animator?.cancel()
        shown = 0f
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Путь по рамке: от середины верхнего края по часовой стрелке и обратно к ней
        val inset = linePaint.strokeWidth / 2 + 1 * dp
        val r = RectF(inset, inset, w - inset, h - inset)
        val rad = cornerRadius - inset
        path.reset()
        path.moveTo(r.centerX(), r.top)
        path.lineTo(r.right - rad, r.top)
        path.arcTo(RectF(r.right - 2 * rad, r.top, r.right, r.top + 2 * rad), -90f, 90f)
        path.lineTo(r.right, r.bottom - rad)
        path.arcTo(RectF(r.right - 2 * rad, r.bottom - 2 * rad, r.right, r.bottom), 0f, 90f)
        path.lineTo(r.left + rad, r.bottom)
        path.arcTo(RectF(r.left, r.bottom - 2 * rad, r.left + 2 * rad, r.bottom), 90f, 90f)
        path.lineTo(r.left, r.top + rad)
        path.arcTo(RectF(r.left, r.top, r.left + 2 * rad, r.top + 2 * rad), 180f, 90f)
        path.close()
        measure.setPath(path, false)
        length = measure.length
    }

    override fun onDraw(canvas: Canvas) {
        if (shown <= 0f || length == 0f) return
        val end = length * shown
        segment.reset()
        measure.getSegment(0f, end, segment, true)
        canvas.drawPath(segment, linePaint)
        // Яркая «головка» на конце — видно, где сейчас секундная стрелка
        measure.getPosTan(end, head, null)
        canvas.drawCircle(head[0], head[1], 3.5f * dp, headPaint)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
