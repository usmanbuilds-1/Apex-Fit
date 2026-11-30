package com.apexfit.app.utils

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import com.apexfit.app.MainActivity
import com.apexfit.app.R
import java.text.SimpleDateFormat
import java.util.Locale

class RestTimerAlarmReceiver : BroadcastReceiver() {

    companion object {
        const val CHANNEL_ID = "rest_timer_channel"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_EXERCISE_NAME = "exercise_name"
        private const val TAG = "RestTimerAlarm"

        /**
         * Schedule a one-time alarm for the rest timer completion.
         * Falls back to inexact alarm if SCHEDULE_EXACT_ALARM permission
         * is not granted (Android 12+). Android may delay or suppress background alerts;
         * the persisted monotonic checkpoint remains the countdown authority.
         */
        fun scheduleAlarm(context: Context, triggerAtMillis: Long, exerciseName: String, elapsedRealtime: Boolean = false) {
            val clockType = if (elapsedRealtime) AlarmManager.ELAPSED_REALTIME_WAKEUP else AlarmManager.RTC_WAKEUP
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

            val intent = Intent(context, RestTimerAlarmReceiver::class.java).apply {
                putExtra(EXTRA_EXERCISE_NAME, exerciseName)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Special access is optional; it can be revoked between checking and scheduling.
            val canUseExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (canUseExact) {
                try {
                    alarmManager.setExactAndAllowWhileIdle(clockType, triggerAtMillis, pendingIntent)
                    return
                } catch (_: SecurityException) {
                    // Permission was revoked. Preserve the in-app monotonic countdown.
                }
            }
            alarmManager.setAndAllowWhileIdle(clockType, triggerAtMillis, pendingIntent)
            Log.w(TAG, "Background rest alert may be delayed without exact alarm access")
        }

        fun cancelAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, RestTimerAlarmReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(pendingIntent)
            Log.i(TAG, "Cancelled pending rest timer alarm")
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        Log.i(TAG, "Rest timer alarm received — posting notification")
        val exerciseName = intent.getStringExtra(EXTRA_EXERCISE_NAME) ?: "Rest"

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("destination", "train")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Rest Complete")
            .setContentText("$exerciseName — back to it")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, notification)

        // Vibrate — keep this; vibration is short and safe in onReceive
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(
                    android.content.Context.VIBRATOR_MANAGER_SERVICE
                ) as android.os.VibratorManager
                vibratorManager.defaultVibrator.vibrate(
                    VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(500)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Vibration failed", e)
        }

        // NOTE: Do NOT call AudioService.playRestTimerComplete here.
        // The sound is configured on the notification channel itself (see createNotificationChannels in Application),
        // which Android plays reliably without needing the process to stay alive.
    }
}
