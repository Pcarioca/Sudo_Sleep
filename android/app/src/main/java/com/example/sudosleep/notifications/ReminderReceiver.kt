package com.example.sudosleep.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.sudosleep.MainActivity
import com.example.sudosleep.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        NotificationHelper.ensureChannelsCreated(appContext)

        val isRecurring = intent.getBooleanExtra(EXTRA_IS_RECURRING, false)

        if (NotificationHelper.hasNotificationPermission(appContext)) {
            val notificationManager =
                appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (notificationManager != null) {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Upcoming Class Reminder 📚"
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE) ?: "Starting soon!"
                val isExam = intent.getBooleanExtra(EXTRA_IS_EXAM, false)
                val notificationId = intent.getIntExtra(
                    EXTRA_NOTIFICATION_ID,
                    (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
                )

                val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pendingIntent = PendingIntent.getActivity(
                    appContext,
                    notificationId,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val channelId = if (isExam) {
                    NotificationHelper.CHANNEL_EXAMS
                } else {
                    NotificationHelper.CHANNEL_CLASSES
                }

                val notification = NotificationCompat.Builder(appContext, channelId)
                    .setSmallIcon(R.drawable.ic_notification_reminder)
                    .setContentTitle(title)
                    .setContentText(subtitle)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setShowWhen(true)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)
                    .build()

                runCatching {
                    notificationManager.notify(notificationId, notification)
                }
            }
        }

        // Weekly class reminders are one-shot exact alarms; automatically arm next week's occurrence
        // in the background so reminders keep firing even if the user doesn't reopen the app.
        if (isRecurring) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    NotificationHelper.rescheduleFromStorage(appContext)
                } catch (_: Throwable) {
                    // Best-effort background rescheduling
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_IS_EXAM = "extra_is_exam"
        const val EXTRA_IS_RECURRING = "extra_is_recurring"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
