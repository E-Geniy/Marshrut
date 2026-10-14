package com.example.locojournal.ui.main

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Фон-лабиринт «рельсами» (идея пользователя, 15.10.2026): линия прокладывает случайный лабиринт
 * поиском в глубину с возвратом — две нитки рельсов и шпалы, — держит готовый несколько секунд,
 * гаснет и начинает новый.
 *
 * Экономно: каждый шаг дорисовывается в отдельный Bitmap, а не перерисовывает весь лабиринт;
 * ~10 отрезков в секунду только пока лабиринт растёт; пока View не видна (другая вкладка, экран
 * выключен) — стоит. Если в системе отключены анимации — рисуется сразу целиком и стоит.
 * Показ на «Календаре»/«Настройках» и выключатель в Настройках — MainActivity.updateMaze().
 */
class MazeBackgroundView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val cell = 22 * dp

    private val railPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8EA3BF.toInt(); strokeWidth = 1.3f * dp; strokeCap = Paint.Cap.ROUND
    }
    private val sleeperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5A6B85.toInt(); strokeWidth = 1.8f * dp; strokeCap = Paint.Cap.ROUND
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private var bitmap: Bitmap? = null
    private var canvas: Canvas? = null
    private var cols = 0
    private var rows = 0
    private lateinit var visited: BooleanArray
    private val stack = ArrayDeque<Int>()

    private enum class Phase { DRAW, HOLD, FADE }
    private var phase = Phase.DRAW
    private var phaseUntil = 0L
    /** Общая яркость лабиринта: 0.55 — «заметно» из согласованного превью; при угасании → 0. */
    private var fade = 1f

    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.currentTimeMillis()
            when (phase) {
                Phase.DRAW -> repeat(STEPS_PER_TICK) {
                    if (phase == Phase.DRAW && !step()) { phase = Phase.HOLD; phaseUntil = now + HOLD_MS }
                }
                Phase.HOLD -> if (now >= phaseUntil) phase = Phase.FADE
                Phase.FADE -> { fade -= 0.04f; if (fade <= 0f) restart() }
            }
            if (phase == Phase.HOLD) {
                // Готовый лабиринт стоит — не перерисовываем, просто ждём конца паузы
                invalidate()
                handler.postDelayed(this, (phaseUntil - now).coerceIn(STEP_MS, HOLD_MS))
                return
            }
            invalidate()
            handler.postDelayed(this, STEP_MS)
        }
    }

    private val animationsOff: Boolean
        get() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        bitmap?.recycle()
        bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { canvas = Canvas(it) }
        cols = (w / cell).toInt().coerceAtLeast(1)
        rows = (h / cell).toInt().coerceAtLeast(1)
        restart()
        updateRunning()
    }

    private fun restart() {
        bitmap?.eraseColor(0)
        visited = BooleanArray(cols * rows)
        stack.clear()
        val start = Random.nextInt(cols * rows)
        visited[start] = true
        stack.addLast(start)
        phase = Phase.DRAW
        fade = 1f
        if (animationsOff) { while (step()) Unit; phase = Phase.HOLD; phaseUntil = Long.MAX_VALUE }
    }

    /** Один шаг: в случайного непосещённого соседа, иначе назад. false — лабиринт готов. */
    private fun step(): Boolean {
        while (stack.isNotEmpty()) {
            val cur = stack.last()
            val x = cur % cols
            val y = cur / cols
            val next = listOfNotNull(
                if (x + 1 < cols) cur + 1 else null,
                if (x > 0) cur - 1 else null,
                if (y + 1 < rows) cur + cols else null,
                if (y > 0) cur - cols else null
            ).filter { !visited[it] }
            if (next.isNotEmpty()) {
                val n = next[Random.nextInt(next.size)]
                visited[n] = true
                drawRail(cur, n)
                stack.addLast(n)
                return true
            }
            stack.removeLast()
        }
        return false
    }

    private fun cx(i: Int) = (i % cols + 0.5f) * cell
    private fun cy(i: Int) = (i / cols + 0.5f) * cell

    private fun drawRail(a: Int, b: Int) {
        val c = canvas ?: return
        val x1 = cx(a); val y1 = cy(a); val x2 = cx(b); val y2 = cy(b)
        val dx = x2 - x1; val dy = y2 - y1
        val len = hypot(dx, dy)
        val nx = -dy / len * 3 * dp; val ny = dx / len * 3 * dp
        // Шпалы — поперёк, две на клетку; рельсы — две нитки поверх
        for (t in floatArrayOf(0.25f, 0.75f)) {
            val px = x1 + dx * t; val py = y1 + dy * t
            c.drawLine(px + nx * 1.6f, py + ny * 1.6f, px - nx * 1.6f, py - ny * 1.6f, sleeperPaint)
        }
        for (s in intArrayOf(1, -1)) {
            c.drawLine(x1 + nx * s, y1 + ny * s, x2 + nx * s, y2 + ny * s, railPaint)
        }
    }

    override fun onDraw(c: Canvas) {
        val bmp = bitmap ?: return
        bitmapPaint.alpha = (255 * BRIGHTNESS * fade).toInt().coerceIn(0, 255)
        c.drawBitmap(bmp, 0f, 0f, bitmapPaint)
    }

    // ---- Запуск/остановка по видимости ----

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateRunning()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateRunning()
    }

    override fun onDetachedFromWindow() {
        running = false
        handler.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    private fun updateRunning() {
        val shouldRun = isShown && windowVisibility == VISIBLE && bitmap != null && !animationsOff
        if (shouldRun == running) return
        running = shouldRun
        handler.removeCallbacks(tick)
        if (running) handler.post(tick)
    }

    private companion object {
        // ~10 отрезков в секунду: лабиринт на весь экран рисуется около минуты. Было 40/с (50 мс × 2) —
        // пользователь: «очень быстро рисует» (15.10.2026)
        const val STEP_MS = 100L
        const val STEPS_PER_TICK = 1
        const val HOLD_MS = 4_000L   // готовый лабиринт стоит 4 секунды
        const val BRIGHTNESS = 0.55f
    }
}
