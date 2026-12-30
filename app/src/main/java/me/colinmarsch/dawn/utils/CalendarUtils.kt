package me.colinmarsch.dawn.utils

import me.colinmarsch.dawn.PreferencesHelper
import java.util.*

fun Calendar.hourText() =
    if (get(Calendar.HOUR_OF_DAY) == 12 || get(Calendar.HOUR_OF_DAY) == 0) {
        "12"
    } else {
        (get(Calendar.HOUR_OF_DAY) % 12).toString()
    }

fun Calendar.minuteText(): String {
    val minuteNum = get(Calendar.MINUTE)
    return if (minuteNum < 10) {
        "0$minuteNum"
    } else {
        minuteNum.toString()
    }
}

fun Calendar.setSavedTime(prefsHelper: PreferencesHelper) {
    set(
        Calendar.HOUR_OF_DAY,
        prefsHelper.getSavedHour()
    )
    set(
        Calendar.MINUTE,
        prefsHelper.getSavedMinute()
    )
}

/** A one-shot alarm at the next occurrence of the chosen local time. */
fun nextAlarmTime(now: Calendar, hour: Int, minute: Int): Calendar =
    (now.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= now.timeInMillis) add(Calendar.DATE, 1)
    }
