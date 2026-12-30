package me.colinmarsch.dawn.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import me.colinmarsch.dawn.receiver.AlarmReceiver

fun AlarmManager.canSchedulePrecisely(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || canScheduleExactAlarms()

fun AlarmManager.cancelAlarm(context: Context, requestCode: Int) {
    val intent = Intent(context, AlarmReceiver::class.java)
    val pending = PendingIntent.getBroadcast(
        context, requestCode, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
    ) ?: return
    cancel(pending)
    pending.cancel()
}

// If special access on Android 12 was revoked, routine reminders can be inexact.
fun AlarmManager.scheduleRoutine(time: Long, pendingIntent: PendingIntent) {
    try {
        if (canSchedulePrecisely()) {
            setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pendingIntent)
            return
        }
    } catch (_: SecurityException) {
        // Access may have been revoked since the check.
    }
    setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pendingIntent)
}
