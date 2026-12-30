package me.colinmarsch.dawn

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import me.colinmarsch.dawn.receiver.AlarmReceiver
import me.colinmarsch.dawn.receiver.UpdateReceiver
import me.colinmarsch.dawn.utils.cancelAlarm
import java.util.Calendar
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Executes against a real Android framework (emulator/device), not a mocked AlarmManager.
 * An instrumentation process remains alive; cold process death and physical audio are
 * intentionally separate release checks.
 */
@RunWith(AndroidJUnit4::class)
class AlarmIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService(AlarmManager::class.java)!!
    private val notifications = context.getSystemService(NotificationManager::class.java)!!
    private val audio = context.getSystemService(AudioManager::class.java)!!
    private val power = context.getSystemService(PowerManager::class.java)!!
    private val prefs = context.getSharedPreferences(RealPreferencesHelper.SHARED_PREFS_FILE, Context.MODE_PRIVATE)

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    private fun await(description: String, timeout: Long = 15_000L, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeout
        do {
            if (condition()) return
            SystemClock.sleep(250)
        } while (SystemClock.elapsedRealtime() < end)
        fail("Timed out: " + description)
    }

    private fun notification(id: Int): Notification? =
        notifications.activeNotifications.firstOrNull { it.id == id }?.notification

    private fun action(id: Int, label: String) {
        await("notification action " + label) {
            notification(id)?.actions?.any { it.title.toString() == label } == true
        }
        notification(id)!!.actions.first { it.title.toString() == label }.actionIntent.send()
    }

    private fun isRinging(): Boolean {
        var ringing = false
        instrumentation.runOnMainSync { ringing = AlarmService.isRinging }
        return ringing
    }

    private fun alarmAudioActive(): Boolean =
        audio.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }

    private fun awaitRinging(timeout: Long) {
        await("foreground alarm service running", timeout) { isRinging() }
        await("ringing notification and stop/snooze controls") {
            notification(NotificationHelper.NOTIF_ID)?.let {
                it.fullScreenIntent != null && it.actions?.size == 2
            } == true
        }
        await("Android reports active alarm audio") { alarmAudioActive() }
        assertEquals("The delivered alarm must be cleared from persistence", 0L, AlarmSchedule.scheduledAt(context))
    }

    private fun resetAlarms() {
        instrumentation.runOnMainSync {
            context.stopService(Intent(context, AlarmService::class.java))
            for (id in listOf(NotificationHelper.ALARM_ID, NotificationHelper.STAY_ALARM_ID,
                NotificationHelper.BREATHER_CANCEL_ID, NotificationHelper.SUCCESS_STREAK_ALARM_ID)) {
                manager.cancelAlarm(context, id)
            }
            AlarmSchedule.clear(context)
            notifications.cancelAll()
        }
        await("alarm service stopped") { !isRinging() }
    }

    @Before fun prepare() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        if (Build.VERSION.SDK_INT >= 33) {
            shell("pm grant " + context.packageName + " " + Manifest.permission.POST_NOTIFICATIONS)
        } else {
            shell("cmd appops set " + context.packageName + " SCHEDULE_EXACT_ALARM allow")
        }
        if (Build.VERSION.SDK_INT >= 34) {
            shell("cmd appops set " + context.packageName + " USE_FULL_SCREEN_INTENT allow")
        }
        resetAlarms()
        prefs.edit().clear()
            .putBoolean(RealPreferencesHelper.PM_CONFIRM_KEY, false)
            .putString(RealPreferencesHelper.SNOOZE_DURATION_KEY, "1")
            .putLong(RealPreferencesHelper.GET_UP_DELAY_KEY, 60_000L)
            .putLong(RealPreferencesHelper.STAY_OFF_KEY, 2_000L)
            .commit()
        assertTrue("Exact alarm access must be available on the test device", manager.canScheduleExactAlarms())
        assertTrue(notifications.areNotificationsEnabled())
    }

    @After fun cleanup() {
        shell("dumpsys deviceidle unforce")
        shell("dumpsys battery reset")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("input keyevent KEYCODE_HOME")
        resetAlarms()
        prefs.edit().clear().commit()
    }

    @Test fun scheduledFromUiRingsWithScreenOffSnoozesAndStops() {
        val selected = Calendar.getInstance().apply {
            add(Calendar.MINUTE, 2)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        prefs.edit()
            .putString(RealPreferencesHelper.RINGTONE_KEY, "content://me.colinmarsch.dawn.missing/unavailable")
            .putInt(RealPreferencesHelper.SAVED_HOUR_KEY, selected.get(Calendar.HOUR_OF_DAY))
            .putInt(RealPreferencesHelper.SAVED_MINUTE_KEY, selected.get(Calendar.MINUTE))
            .commit()
        val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        instrumentation.waitForIdleSync()
        for (id in listOf(R.id.choose_alarm_time_button, R.id.set_getup_delay, R.id.alarm_set_toggle)) {
            await("setup step " + context.resources.getResourceName(id)) {
                var found = false
                instrumentation.runOnMainSync { found = activity.findViewById<View>(id) != null }
                found
            }
            instrumentation.runOnMainSync { assertTrue(activity.findViewById<View>(id).performClick()) }
            instrumentation.waitForIdleSync()
        }
        assertEquals(selected.timeInMillis, AlarmSchedule.scheduledAt(context))
        assertEquals(selected.timeInMillis, manager.nextAlarmClock?.triggerTime)
        await("alarm set notification") { notification(NotificationHelper.TIME_NOTIF_ID) != null }

        val monitor = instrumentation.addMonitor(AlarmActivity::class.java.name, null, false)
        shell("input keyevent KEYCODE_SLEEP")
        await("screen off") { !power.isInteractive }
        awaitRinging(150_000L)
        val alarmScreen = instrumentation.waitForMonitorWithTimeout(monitor, 15_000L)
        assertNotNull("Full-screen alarm activity should launch while the screen is off", alarmScreen)
        instrumentation.runOnMainSync {
            assertTrue(alarmScreen!!.findViewById<View>(R.id.snooze_button).performClick())
        }
        await("snooze stopped playback") { !isRinging() && !alarmAudioActive() }
        val snoozedAt = AlarmSchedule.scheduledAt(context)
        assertTrue("A one-minute snooze must schedule another exact alarm",
            snoozedAt in (System.currentTimeMillis() + 45_000L)..(System.currentTimeMillis() + 60_000L))
        assertEquals(snoozedAt, manager.nextAlarmClock?.triggerTime)
        await("snoozed notification") { notification(NotificationHelper.SNOOZE_NOTIF_ID) != null }
        shell("input keyevent KEYCODE_SLEEP")
        awaitRinging(90_000L)
        action(NotificationHelper.NOTIF_ID, "Stop alarm")
        await("stop releases audio") { !isRinging() && !alarmAudioActive() }
        await("countdown notification created") { notification(NotificationHelper.DELAY_NOTIF_ID) != null }
        assertEquals(0L, AlarmSchedule.scheduledAt(context))
        await("ringing notification removed") { notification(NotificationHelper.NOTIF_ID) == null }
    }

    @Test fun dismissCancelsExactAlarmAndPreventsDelivery() {
        val time = System.currentTimeMillis() + 10_000L
        assertTrue(AlarmSchedule.schedule(context, time))
        // Exercise the same restoration path used after an update, including its
        // actual dismiss PendingIntent, rather than calling cancel directly.
        instrumentation.runOnMainSync {
            UpdateReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        }
        assertEquals(time, manager.nextAlarmClock?.triggerTime)
        action(NotificationHelper.TIME_NOTIF_ID, "Dismiss")
        await("persisted schedule and notification removed") {
            AlarmSchedule.scheduledAt(context) == 0L && notification(NotificationHelper.TIME_NOTIF_ID) == null
        }
        assertNotEquals(time, manager.nextAlarmClock?.triggerTime)
        // A delayed broadcast already in flight must not re-ring a cancelled alarm.
        context.sendBroadcast(Intent(context, AlarmReceiver::class.java)
            .putExtra("CASE", "ALARM").putExtra(AlarmSchedule.SCHEDULED_AT, time))
        SystemClock.sleep((time - System.currentTimeMillis() + 3_000L).coerceAtLeast(0L))
        assertFalse(isRinging())
        assertFalse(alarmAudioActive())
    }

    @Test fun restoreFutureAlarmAndIgnoreExpiredAlarm() {
        val time = System.currentTimeMillis() + 60_000L
        assertTrue(AlarmSchedule.schedule(context, time))
        manager.cancelAlarm(context, NotificationHelper.ALARM_ID)
        assertNotEquals(time, manager.nextAlarmClock?.triggerTime)
        instrumentation.runOnMainSync {
            UpdateReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        }
        assertEquals(time, manager.nextAlarmClock?.triggerTime)
        await("alarm set notification") { notification(NotificationHelper.TIME_NOTIF_ID) != null }
        manager.cancelAlarm(context, NotificationHelper.ALARM_ID)
        prefs.edit().putLong("scheduled_alarm_at", System.currentTimeMillis() - 1000).commit()
        instrumentation.runOnMainSync {
            UpdateReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        }
        assertEquals(0L, AlarmSchedule.scheduledAt(context))
        assertFalse(isRinging())
    }

    @Test fun successfulStreakIsOnlyRecordedOncePerDay() {
        val helper = RealPreferencesHelper(context)
        assertEquals(0, helper.getStreak())
        val success = Intent(context, AlarmReceiver::class.java).putExtra("CASE", "STREAK")
        context.sendBroadcast(success)
        await("first success increments streak") { helper.getStreak() == 1 }
        context.sendBroadcast(success)
        await("duplicate is ignored") { notification(NotificationHelper.NO_IMPACT_NOTIF_ID) != null }
        assertEquals(1, helper.getStreak())
        assertEquals(1, helper.getSuccessfulDays().size)
    }
}
