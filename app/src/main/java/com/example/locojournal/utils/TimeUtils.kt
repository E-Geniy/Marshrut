package com.example.locojournal.utils

import android.graphics.Color
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.floor

object TimeUtils {

    val MSK = TimeZone.getTimeZone("Europe/Moscow")

    /** То же для java.time. Всё приложение живёт по МСК, а не по часам телефона (у пользователя МСК+2). */
    val MSK_ZONE: java.time.ZoneId = java.time.ZoneId.of("Europe/Moscow")

    private val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).apply { timeZone = MSK }
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault()).apply { timeZone = MSK }

    fun todayString(): String = dateFormat.format(Date())

    fun formatTime(timestamp: Long): String =
        if (timestamp == -1L) "--:--" else timeFormat.format(Date(timestamp))

    /**
     * Переводит мс в часы, округляя до десятых по правилу «5 и выше — вверх».
     * 21 мин → 0.4, 19 мин → 0.3
     */
    fun msToHoursRounded(ms: Long): Double {
        if (ms <= 0) return 0.0
        val hours = ms / 60_000.0 / 60.0
        return floor(hours * 10 + 0.5) / 10
    }

    // Locale.US обязателен — в русской локали разделитель запятая, что ломает хранение в БД
    fun formatHours(hours: Double): String =
        if (hours == 0.0) "0" else String.format(Locale.US, "%.1f", hours)

    /**
     * Начало текущей смены по МСК.
     * Дневная смена (06:00–18:00 МСК) → 06:00. Ночная (18:00–06:00) → 18:00 текущего или пред. дня.
     */
    fun shiftStartTimeMsk(now: Long): Long {
        val cal = Calendar.getInstance(MSK).apply { timeInMillis = now }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return if (hour in 6..17) {
            cal.apply { set(Calendar.HOUR_OF_DAY, 6); set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        } else {
            // После полуночи (0..5) — смена началась вчера в 18:00
            if (hour < 6) cal.add(Calendar.DAY_OF_MONTH, -1)
            cal.apply { set(Calendar.HOUR_OF_DAY, 18); set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0);  set(Calendar.MILLISECOND, 0) }.timeInMillis
        }
    }

    /**
     * Конец текущей смены по МСК.
     * Дневная → 18:00. Ночная → 06:00 следующего дня.
     */
    fun shiftEndTimeMsk(now: Long): Long {
        val cal = Calendar.getInstance(MSK).apply { timeInMillis = now }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return if (hour in 6..17) {
            cal.apply { set(Calendar.HOUR_OF_DAY, 18); set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0);  set(Calendar.MILLISECOND, 0) }.timeInMillis
        } else {
            // После 18:00 или до 06:00 — смена заканчивается завтра в 06:00
            if (hour >= 18) cal.add(Calendar.DAY_OF_MONTH, 1)
            cal.apply { set(Calendar.HOUR_OF_DAY, 6); set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        }
    }

    /**
     * Дата смены (dd.MM.yyyy), к которой относится момент now, — по НАЧАЛУ смены, а не по
     * календарю: 00:30 — это ещё ночная смена, начатая вчера в 18:00, значит вчерашняя дата.
     */
    fun shiftDateString(now: Long): String = dateFormat.format(Date(shiftStartTimeMsk(now)))

    fun elapsedMs(startMs: Long): Long = System.currentTimeMillis() - startMs

    /** Отбрасывает секунды/миллисекунды: 06:19:50 → 06:19:00. Снимать СРАЗУ при нажатии кнопки, до диалогов. */
    fun truncateToMinute(ms: Long): Long =
        Calendar.getInstance(MSK).apply {
            timeInMillis = ms
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}

// ---- Расширения для строки стоянок "0.6,0.3" ----

fun String.toHoursList(): List<Double> =
    if (isBlank()) emptyList()
    else split(",").mapNotNull { it.trim().toDoubleOrNull() }.filter { it > 0.0 }

fun String.sumHours(): Double = toHoursList().sum()

/** "0.6,0.3" → "0.6  0.3"; пусто → "—" (для экспорта) */
fun String.toDisplayText(): String {
    val list = toHoursList()
    return if (list.isEmpty()) "—" else list.joinToString("  ") { TimeUtils.formatHours(it) }
}

/**
 * Возвращает SpannableString где:
 * - каждое значение >= 0.4 ч (> 20 мин) выделено жирным;
 * - значения из [lunchTimes] дополнительно окрашены оранжевым (обед).
 */
fun String.toDisplaySpan(lunchTimes: String = ""): CharSequence {
    val list = toHoursList()
    if (list.isEmpty()) return "—"
    val lunchSet = lunchTimes.toHoursList().toSet()
    val sb = SpannableStringBuilder()
    list.forEachIndexed { idx, v ->
        val formatted = TimeUtils.formatHours(v)
        val start = sb.length
        sb.append(formatted)
        if (v >= 0.4) {
            sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (v in lunchSet) {
            sb.setSpan(ForegroundColorSpan(Color.parseColor("#FF8C00")),
                start, sb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (idx < list.size - 1) sb.append("  ")
    }
    return sb
}
