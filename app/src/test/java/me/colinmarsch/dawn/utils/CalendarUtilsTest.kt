package me.colinmarsch.dawn.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CalendarUtilsTest {
    private fun at(hour: Int, minute: Int, second: Int = 0): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 31, hour, minute, second)
        }

    @Test fun futureTimeIsToday() {
        assertEquals(at(8, 30), nextAlarmTime(at(7, 0), 8, 30))
    }

    @Test fun pastTimeRollsIntoNextYear() {
        val expected = at(8, 30).apply { add(Calendar.DATE, 1) }
        assertEquals(expected, nextAlarmTime(at(9, 0), 8, 30))
    }

    @Test fun currentMinuteSchedulesTomorrow() {
        val expected = at(8, 30).apply { add(Calendar.DATE, 1) }
        assertEquals(expected, nextAlarmTime(at(8, 30, 25), 8, 30))
    }

    @Test fun millisecondsAreClearedAndInputIsUnchanged() {
        val now = at(7, 0).apply { set(Calendar.MILLISECOND, 500) }
        assertEquals(at(8, 30), nextAlarmTime(now, 8, 30))
        assertEquals(500, now.get(Calendar.MILLISECOND))
    }
}
