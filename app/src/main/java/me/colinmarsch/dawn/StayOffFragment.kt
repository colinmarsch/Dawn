package me.colinmarsch.dawn

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import me.colinmarsch.dawn.utils.canSchedulePrecisely
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants.CLOCK_TICK
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.NumberPicker
import androidx.core.app.ActivityCompat.finishAffinity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import me.colinmarsch.dawn.NotificationHelper.Companion.ALARM_CHANNEL_ID
import me.colinmarsch.dawn.NotificationHelper.Companion.Channel.ALARM
import me.colinmarsch.dawn.receiver.AlarmReceiver
import me.colinmarsch.dawn.utils.hourText
import me.colinmarsch.dawn.utils.minuteText
import me.colinmarsch.dawn.utils.nextAlarmTime
import java.util.*

class StayOffFragment : Fragment() {
    private lateinit var alarmManager: AlarmManager
    private lateinit var stayOffTimePicker: NumberPicker
    private lateinit var toggleButton: Button
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && isAdded) onSetAlarmClicked()
        else if (isAdded) AlertDialog.Builder(requireContext()).setMessage(R.string.notifications_required)
            .setPositiveButton(R.string.open_settings) { _, _ -> openNotificationSettings() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private lateinit var prefsHelper: PreferencesHelper

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.stayoff_layout, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().title = getString(R.string.app_name)

        toggleButton = view.findViewById(R.id.alarm_set_toggle)
        toggleButton.setOnClickListener {
            onSetAlarmClicked()
        }
        ViewCompat.setTransitionName(toggleButton, "set_alarm_button")

        alarmManager = view.context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        prefsHelper = RealPreferencesHelper(view.context)

        stayOffTimePicker = view.findViewById(R.id.stayOffTimePicker)
        stayOffTimePicker.maxValue = 60
        stayOffTimePicker.minValue = 1
        val stayOffMinutes = (prefsHelper.getStayOffTime() / 60000L).toInt()
        stayOffTimePicker.value = stayOffMinutes
        stayOffTimePicker.setOnValueChangedListener { picker, _, _ ->
            picker.performHapticFeedback(CLOCK_TICK)
        }
    }

    private fun onSetAlarmClicked(skipFullScreenCheck: Boolean = false) {
        val context = requireContext()
        val notifications = context.getSystemService(NotificationManager::class.java) ?: return
        if (!alarmManager.canSchedulePrecisely()) {
            AlertDialog.Builder(context)
                .setMessage(R.string.exact_alarm_required)
                .setPositiveButton(R.string.open_settings) { _, _ ->
                    if (Build.VERSION.SDK_INT >= 31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                AlertDialog.Builder(context).setMessage(R.string.notifications_required)
                    .setPositiveButton(R.string.open_settings) { _, _ -> openNotificationSettings() }
                    .setNegativeButton(android.R.string.cancel, null).show()
            } else {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            return
        }
        NotificationHelper.createNotificationChannel(context, NotificationHelper.Companion.Channel.RINGING)
        val ringingBlocked = Build.VERSION.SDK_INT >= 26 &&
            notifications.getNotificationChannel(NotificationHelper.RINGING_CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled() || ringingBlocked) {
            AlertDialog.Builder(context).setMessage(R.string.notifications_required)
                .setPositiveButton(R.string.open_settings) { _, _ -> openNotificationSettings() }
                .setNegativeButton(android.R.string.cancel, null).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 34 && !notifications.canUseFullScreenIntent() && !skipFullScreenCheck) {
            AlertDialog.Builder(context).setMessage(R.string.fullscreen_alarm_explanation)
                .setPositiveButton(R.string.open_settings) { _, _ ->
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")))
                }
                .setNeutralButton(R.string.continue_without_fullscreen) { _, _ -> onSetAlarmClicked(true) }
                .setNegativeButton(android.R.string.cancel, null).show()
            return
        }
        val mainIntent = Intent(context, MainActivity::class.java)
        val calendar = nextAlarmTime(Calendar.getInstance(), prefsHelper.getSavedHour(), prefsHelper.getSavedMinute())
        setStayOffTime()
        if (!AlarmSchedule.schedule(context, calendar.timeInMillis)) {
            Toast.makeText(context, R.string.exact_alarm_required, Toast.LENGTH_LONG).show()
            return
        }
        val hour = calendar.hourText()
        val minute = calendar.minuteText()
        val amPM = calendar.get(Calendar.AM_PM) == Calendar.AM
        val contentText = if (amPM) {
            "Alarm set for $hour:$minute AM"
        } else {
            "Alarm set for $hour:$minute PM"
        }

        val alarmDismissIntent = Intent(context, AlarmReceiver::class.java).also {
            it.putExtra("CASE", "DISMISS")
        }
        val pendingDismissIntent = PendingIntent.getBroadcast(
            context,
            NotificationHelper.DISMISS_ALARM_ID,
            alarmDismissIntent,
            PendingIntent.FLAG_IMMUTABLE
        )

        val pendingMainIntent =
            PendingIntent.getActivity(context, NotificationHelper.TIME_NOTIF_ID, mainIntent, PendingIntent.FLAG_IMMUTABLE)
        NotificationHelper.createNotificationChannel(requireContext(), ALARM)
        val builder = NotificationCompat.Builder(requireContext(), ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(Color.argb(1, 221, 182, 57))
            .setContentTitle("Alarm Set")
            .setContentText(contentText)
            .setContentIntent(pendingMainIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOngoing(true)
            // TODO(colinmarsch) need a real dismiss icon here
            .addAction(R.drawable.ic_launcher_foreground, "Dismiss", pendingDismissIntent)

        with(NotificationManagerCompat.from(requireContext())) {
            NotificationHelper.post(requireContext(), NotificationHelper.TIME_NOTIF_ID, builder.build())
        }

        finishAffinity(requireActivity())
    }

    private fun openNotificationSettings() {
        val context = requireContext()
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }
        startActivity(intent)
    }

    private fun setStayOffTime() = prefsHelper.setStayOffTime(stayOffTimePicker.value * 60000L)

    companion object {
        const val TAG = "STAY_OFF_FRAGMENT_TAG"
    }
}