package com.example.locojournal.utils

/** Состояние сигнала хранится отдельно от экрана и переживает уничтожение процесса. */
data class ParkingReminderState(
    val sessionId: Long,
    val startTime: Long,
    val isLunch: Boolean,
    val delivered: Boolean = false
) {
    val triggerAt: Long get() = startTime + DELAY_MS
    val needsAlarm: Boolean get() = !isLunch && !delivered

    fun matches(id: Long, start: Long): Boolean = sessionId == id && startTime == start

    fun shouldDeliver(id: Long, start: Long, now: Long): Boolean =
        matches(id, start) && needsAlarm && now >= triggerAt

    companion object {
        const val DELAY_MS = 19 * 60_000L

        fun forSession(previous: ParkingReminderState?, id: Long, start: Long, lunch: Boolean,
                       now: Long, suppressPast: Boolean = false): ParkingReminderState =
            ParkingReminderState(id, start, lunch,
                previous?.takeIf { it.matches(id, start) }?.delivered == true ||
                    (suppressPast && now >= start + DELAY_MS))
    }
}
