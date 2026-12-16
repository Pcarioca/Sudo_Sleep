package com.example.sudosleep.notifications

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores all scheduled class and exam reminders after device reboot, app update,
 * clock/timezone changes, or exact-alarm permission changes.
 */
class AlarmRescheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isExactAlarmPermChange =
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        val supported = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            isExactAlarmPermChange
        if (!supported) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NotificationHelper.rescheduleFromStorage(appContext)
            } catch (_: Throwable) {
                // Ignore if storage is unavailable (e.g. before first unlock)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
