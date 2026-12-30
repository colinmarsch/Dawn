package me.colinmarsch.dawn

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.PowerManager

private fun alarmSoundCandidates(context: Context): List<Uri> = listOfNotNull(
    RealPreferencesHelper(context).getRingtonePath()?.let(Uri::parse),
    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
    Uri.parse("android.resource://" + context.packageName + "/" + R.raw.dawn_alarm_fallback)
).distinct()

internal class AlarmPlayback(private val context: Context) {
    private var player: MediaPlayer? = null
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousVolume: Int? = null
    private var appliedVolume: Int? = null

    fun start(loop: Boolean) {
        stop()
        val prefs = RealPreferencesHelper(context)
        val candidates = alarmSoundCandidates(context)
        val volume = prefs.getVolume().coerceIn(1, 7) / 7f
        val stream = AudioManager.STREAM_ALARM
        val targetVolume = (audioManager.getStreamMaxVolume(stream) * volume).toInt().coerceAtLeast(1)
        try {
            previousVolume = audioManager.getStreamVolume(stream)
            audioManager.setStreamVolume(stream, targetVolume, 0)
            appliedVolume = audioManager.getStreamVolume(stream)
        } catch (_: SecurityException) {
            previousVolume = null
            appliedVolume = null
        }
        fun tryUri(index: Int): Boolean {
            if (index >= candidates.size) return false
            val uri = candidates[index]
            val candidate = MediaPlayer()
            return try {
                candidate.setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                candidate.setDataSource(context, uri)
                candidate.isLooping = loop
                candidate.setVolume(1f, 1f)
                if (loop) candidate.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                candidate.setOnPreparedListener { if (player === it) it.start() }
                candidate.setOnErrorListener { mp, _, _ ->
                    if (player === mp) {
                        mp.release()
                        player = null
                        if (!tryUri(index + 1)) stop()
                    }
                    true
                }
                player = candidate
                candidate.prepareAsync()
                true
            } catch (_: Exception) {
                candidate.release()
                if (player === candidate) player = null
                tryUri(index + 1)
            }
        }
        if (!tryUri(0)) stop()
    }

    fun stop() {
        player?.release()
        player = null
        val previous = previousVolume
        if (previous != null && audioManager.getStreamVolume(AudioManager.STREAM_ALARM) == appliedVolume) {
            try {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, previous, 0)
            } catch (_: SecurityException) {
                // Do not crash if system audio policy prevents restoring the volume.
            }
        }
        previousVolume = null
        appliedVolume = null
    }
}

object MediaHandler {
    private var preview: AlarmPlayback? = null

    fun startAlarm(context: Context) {
        stopAlarm(context)
        preview = AlarmPlayback(context.applicationContext).also { it.start(loop = false) }
    }

    fun stopAlarm(context: Context) {
        preview?.stop()
        preview = null
    }

    fun validRingtoneSet(context: Context): Boolean {
        return alarmSoundCandidates(context).any { uri ->
            val player = MediaPlayer()
            try {
                player.setDataSource(context, uri)
                true
            } catch (_: Exception) {
                false
            } finally {
                player.release()
            }
        }
    }
}
