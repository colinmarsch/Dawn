package me.colinmarsch.dawn

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import me.colinmarsch.dawn.receiver.AlarmReceiver
import me.colinmarsch.dawn.utils.canSchedulePrecisely

internal object AlarmSchedule {
    const val SCHEDULED_AT = "SCHEDULED_AT"
    private const val TIME_KEY = "scheduled_alarm_at"

    private fun prefs(context: Context) =
        context.getSharedPreferences(RealPreferencesHelper.SHARED_PREFS_FILE, Context.MODE_PRIVATE)

    fun scheduledAt(context: Context): Long = prefs(context).getLong(TIME_KEY, 0L)

    fun clear(context: Context) {
        prefs(context).edit().remove(TIME_KEY).apply()
    }

    fun schedule(context: Context, at: Long): Boolean {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        if (!manager.canSchedulePrecisely()) return false
        val alarm = PendingIntent.getBroadcast(context, NotificationHelper.ALARM_ID,
            Intent(context, AlarmReceiver::class.java).putExtra("CASE", "ALARM").putExtra(SCHEDULED_AT, at),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val show = PendingIntent.getActivity(context, NotificationHelper.TIME_NOTIF_ID,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return try {
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), alarm)
            prefs(context).edit().putLong(TIME_KEY, at).apply()
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
