package me.colinmarsch.dawn

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import me.colinmarsch.dawn.receiver.AlarmReceiver

class AlarmService : Service() {
    private var playback: AlarmPlayback? = null

    companion object {
        var isRinging = false
            private set
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationHelper.createNotificationChannel(this, NotificationHelper.Companion.Channel.RINGING)
        val show = PendingIntent.getActivity(this, 0,
            Intent(this, AlarmActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getBroadcast(this, 100,
            Intent(this, AlarmReceiver::class.java).putExtra("CASE", "STOP"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val snooze = PendingIntent.getBroadcast(this, 101,
            Intent(this, AlarmReceiver::class.java).putExtra("CASE", "SNOOZE"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, NotificationHelper.RINGING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Good Morning!")
            .setContentText("Tap to stop or snooze the alarm")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setContentIntent(show)
            .setFullScreenIntent(show, true)
            .addAction(R.drawable.ic_launcher_foreground, "Stop alarm", stop)
            .addAction(R.drawable.ic_launcher_foreground, "Snooze", snooze)
            .build()
        startForeground(NotificationHelper.NOTIF_ID, notification)
        isRinging = true
        if (playback == null) playback = AlarmPlayback(this).also { it.start(loop = true) }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRinging = false
        playback?.stop()
        playback = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
