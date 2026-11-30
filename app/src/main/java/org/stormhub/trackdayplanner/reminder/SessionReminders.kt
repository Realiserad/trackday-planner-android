package org.stormhub.trackdayplanner.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import org.stormhub.trackdayplanner.data.TrackdayRepository
import org.stormhub.trackdayplanner.model.Trackday
import org.stormhub.trackdayplanner.schedule.Reminders
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Beeps and vibrates before the racer's sessions, if turned on in the settings. Only the next reminder has an
 * alarm; when it goes off, the alarm is set for the one after.
 */
object SessionReminders {
    private const val EXTRA_AT = "at"
    private const val BEEPS = 3
    private const val BEEP_MS = 300
    private const val PAUSE_MS = 200
    private const val SAMPLE_RATE = 44_100
    private const val FREQUENCY_HZ = 2_000.0

    /**
     * Sets the alarm for the first reminder after [after] on [trackdays], or cancels it if reminders are off or
     * there is none. Reads the settings, so don't call it on the main thread.
     */
    fun schedule(context: Context, trackdays: List<Trackday>, after: LocalDateTime = LocalDateTime.now()) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val next = if (TrackdayRepository(context).loadSessionReminders()) Reminders.next(trackdays, after) else null
        if (next == null) {
            alarms.cancel(alarmIntent(context, null))
            return
        }
        val millis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = alarmIntent(context, next)
        if (canScheduleExactAlarms(context)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
        }
    }

    /**
     * Whether the racer allows the app to set exact alarms ("Alarms & reminders" in the phone's settings), so that
     * the reminders go off on time. Always allowed before Android 12.
     */
    fun canScheduleExactAlarms(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Opens the phone's "Alarms & reminders" setting for this app. Only exists from Android 12. */
    fun requestPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))

    /** Sets the alarm again from the saved trackdays, without blocking the receiver's thread. */
    internal fun reschedule(receiver: BroadcastReceiver, context: Context, work: (TrackdayRepository, List<Trackday>) -> LocalDateTime) {
        val result = receiver.goAsync()
        val app = context.applicationContext
        thread {
            try {
                val repository = TrackdayRepository(app)
                val trackdays = repository.load()
                schedule(app, trackdays, work(repository, trackdays))
            } finally {
                result.finish()
            }
        }
    }

    private fun alarmIntent(context: Context, at: LocalDateTime?): PendingIntent {
        val intent = Intent(context, SessionReminderReceiver::class.java)
        at?.let { intent.putExtra(EXTRA_AT, it.toString()) }
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun reminderTime(intent: Intent): LocalDateTime? =
        intent.getStringExtra(EXTRA_AT)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    /**
     * Beeps and vibrates [BEEPS] times, at the same time. Uses the alarm volume, so the beeps are heard even when
     * the phone is on silent. Blocks until the beeps are over.
     */
    internal fun beepAndVibrate(context: Context) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val timings = LongArray(BEEPS * 2) { i -> if (i == 0) 0L else if (i % 2 == 1) BEEP_MS.toLong() else PAUSE_MS.toLong() }
        @Suppress("DEPRECATION")
        vibrator(context).vibrate(VibrationEffect.createWaveform(timings, -1), attributes)

        val samples = beeps()
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
        } catch (e: Exception) {
            null
        }
        try {
            track?.write(samples, 0, samples.size)
            track?.play()
            Thread.sleep(BEEPS * (BEEP_MS + PAUSE_MS).toLong())
        } finally {
            track?.release()
        }
    }

    /** [BEEPS] beeps with pauses between them, faded in and out so they don't click. */
    private fun beeps(): ShortArray {
        val beep = SAMPLE_RATE * BEEP_MS / 1000
        val pause = SAMPLE_RATE * PAUSE_MS / 1000
        val fade = SAMPLE_RATE / 200
        val samples = ShortArray(BEEPS * beep + (BEEPS - 1) * pause)
        repeat(BEEPS) { b ->
            val start = b * (beep + pause)
            for (i in 0 until beep) {
                val envelope = min(1.0, min(i, beep - 1 - i).toDouble() / fade)
                samples[start + i] = (sin(2 * PI * FREQUENCY_HZ * i / SAMPLE_RATE) * envelope * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return samples
    }

    private fun vibrator(context: Context): Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
}

/** Goes off at a reminder: beeps and vibrates, unless the reminder is no longer wanted, and sets the next alarm. */
class SessionReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        SessionReminders.reschedule(this, context) { repository, trackdays ->
            val now = LocalDateTime.now()
            val at = SessionReminders.reminderTime(intent) ?: return@reschedule now
            // The trackday may have been changed or deleted since the alarm was set, or the alarm may be so late
            // that the session has started.
            val wanted = repository.loadSessionReminders() &&
                trackdays.any { at in Reminders.times(it) } &&
                now < at.plusMinutes(Reminders.MINUTES_BEFORE)
            if (wanted) SessionReminders.beepAndVibrate(context.applicationContext)
            maxOf(now, at)
        }
    }
}

/**
 * Alarms are lost when the phone restarts or the app is updated, and go off at the wrong time if the clock changes.
 * When exact alarms are allowed, the inexact one is replaced by an exact one.
 */
class SessionReminderRescheduler : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            -> SessionReminders.reschedule(this, context) { _, _ -> LocalDateTime.now() }
        }
    }
}
