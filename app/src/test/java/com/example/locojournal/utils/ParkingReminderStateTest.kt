package com.example.locojournal.utils

import org.junit.Assert.*
import org.junit.Test

class ParkingReminderStateTest {
    private val start = 1_800_000_000_000L
    private val reminder = ParkingReminderState(7, start, false)
    private val at19 = start + 19 * 60_000

    @Test fun `signal starts at 19 minutes and not a millisecond earlier`() {
        assertFalse(reminder.shouldDeliver(7, start, at19 - 1))
        assertTrue(reminder.shouldDeliver(7, start, at19))
    }

    @Test fun `returning to screen or restoring process does not repeat delivered alarm`() {
        val restored = ParkingReminderState.forSession(reminder.copy(delivered = true),
            7, start, false, at19 + 10_000)
        assertFalse(restored.needsAlarm)
        assertFalse(restored.shouldDeliver(7, start, at19 + 10_000))
    }

    @Test fun `old broadcast cannot fire for new parking session`() {
        val next = ParkingReminderState.forSession(reminder.copy(delivered = true),
            8, start + 30_000, false, at19)
        assertTrue(next.needsAlarm)
        assertFalse(next.shouldDeliver(7, start, at19 + 30_000))
        assertTrue(next.shouldDeliver(8, start + 30_000, at19 + 30_000))
    }

    @Test fun `session identity also checks start time`() {
        assertFalse(reminder.shouldDeliver(7, start - 1, at19))
    }

    @Test fun `lunch cancels signal and ending lunch keeps original deadline`() {
        val lunch = ParkingReminderState.forSession(reminder, 7, start, true, start + 60_000)
        assertFalse(lunch.needsAlarm)
        assertFalse(lunch.shouldDeliver(7, start, at19))
        val resumed = ParkingReminderState.forSession(lunch, 7, start, false, at19 - 1)
        assertEquals(at19, resumed.triggerAt)
        assertTrue(resumed.shouldDeliver(7, start, at19))
    }

    @Test fun `changing lunch after signal does not rearm it`() {
        val lunch = ParkingReminderState.forSession(reminder.copy(delivered = true), 7, start, true, at19)
        val resumed = ParkingReminderState.forSession(lunch, 7, start, false, at19 + 1)
        assertFalse(resumed.needsAlarm)
    }

    @Test fun `undo after deadline does not repeat alarm even when cancellation cleared state`() {
        val undo = ParkingReminderState.forSession(null, 7, start, false, at19, suppressPast = true)
        assertFalse(undo.needsAlarm)
    }

    @Test fun `undo before deadline still schedules original alarm`() {
        val undo = ParkingReminderState.forSession(null, 7, start, false, at19 - 1, suppressPast = true)
        assertTrue(undo.needsAlarm)
        assertEquals(at19, undo.triggerAt)
    }
}
