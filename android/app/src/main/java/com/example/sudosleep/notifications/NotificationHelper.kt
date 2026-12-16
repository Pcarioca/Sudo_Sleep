package com.example.sudosleep.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.sudosleep.data.local.AppDatabase
import com.example.sudosleep.data.local.entity.AcademicEventEntity
import com.example.sudosleep.data.local.entity.TimetableEntryEntity
import com.example.sudosleep.data.local.pojo.AcademicEventWithSubject
import com.example.sudosleep.data.local.pojo.TimetableEntryWithSubject
import com.example.sudosleep.data.preferences.AppSessionMode
import com.example.sudosleep.data.preferences.UserPreferencesManager
import com.example.sudosleep.data.repository.SudoSleepRepository
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class ScheduledAlarmSummary(
    val armedCount: Int = 0,
    val nextTriggerMillis: Long? = null,
    val nextTitle: String? = null
) {
    fun formatNextTrigger(): String? {
        val millis = nextTriggerMillis ?: return null
        val dt = Instant.ofEpochMilli(millis)
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
        return dt.format(DateTimeFormatter.ofPattern("EEE, MMM d 'at' HH:mm", Locale.US))
    }
}

object NotificationHelper {

    private const val LEGACY_CHANNEL_CLASSES = "sudo_sleep_class_reminders"
    private const val LEGACY_CHANNEL_EXAMS = "sudo_sleep_exam_reminders"

    const val CHANNEL_CLASSES = "sudo_sleep_class_reminders_v2"
    const val CHANNEL_EXAMS = "sudo_sleep_exam_reminders_v2"

    private const val PREFS_ALARM_REGISTRY = "sudo_sleep_alarm_registry"
    private const val KEY_ACTIVE_REQUEST_CODES = "active_request_codes"
    private const val KEY_ARMED_COUNT = "armed_count"
    private const val KEY_NEXT_TRIGGER_MILLIS = "next_trigger_millis"
    private const val KEY_NEXT_TITLE = "next_title"
    private const val KEY_HAS_PROMPTED_NOTIF_PERM = "has_prompted_notif_perm"

    private const val TEST_ALARM_REQUEST_CODE = 999_992
    private const val MAX_WEEKS_LOOKAHEAD = 52
    private const val MIN_FUTURE_LEAD_SECONDS = 5L

    val AVAILABLE_REMINDER_OFFSETS = listOf(
        5 to "5 min before",
        10 to "10 min before",
        15 to "15 min before",
        30 to "30 min before",
        60 to "1 hour before",
        120 to "2 hours before",
        1440 to "1 day before"
    )

    fun formatOffsetLabel(minutes: Int): String {
        return when {
            minutes < 60 -> "${minutes}m before"
            minutes == 60 -> "1h before"
            minutes < 1440 && minutes % 60 == 0 -> "${minutes / 60}h before"
            minutes == 1440 -> "1 day before"
            minutes % 1440 == 0 -> "${minutes / 1440} days before"
            else -> "${minutes}m before"
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val runtimeGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val appEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
        return runtimeGranted && appEnabled
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun hasPromptedNotificationPermission(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_ALARM_REGISTRY, Context.MODE_PRIVATE)
            .getBoolean(KEY_HAS_PROMPTED_NOTIF_PERM, false)
    }

    fun markNotificationPermissionPrompted(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_ALARM_REGISTRY, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAS_PROMPTED_NOTIF_PERM, true)
            .apply()
    }

    fun getScheduledAlarmSummary(context: Context): ScheduledAlarmSummary {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_ALARM_REGISTRY, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_ARMED_COUNT, 0)
        val nextMillis = prefs.getLong(KEY_NEXT_TRIGGER_MILLIS, -1L).takeIf { it > 0L }
        val nextTitle = prefs.getString(KEY_NEXT_TITLE, null)
        return ScheduledAlarmSummary(
            armedCount = count,
            nextTriggerMillis = nextMillis,
            nextTitle = nextTitle
        )
    }

    fun ensureChannelsCreated(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        // Remove legacy v1 channels that were created without vibration/lockscreen visibility
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_CLASSES) }
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_EXAMS) }

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val classChannel = NotificationChannel(
            CHANNEL_CLASSES,
            "Class & Activity Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Timely alerts before your lectures, labs, and seminars begin."
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 250L, 150L, 250L)
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(defaultSound, audioAttrs)
        }

        val examChannel = NotificationChannel(
            CHANNEL_EXAMS,
            "Exam & Deadline Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Important countdown alerts for upcoming exams, midterms, and deadlines."
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 300L, 150L, 300L)
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(defaultSound, audioAttrs)
        }

        manager.createNotificationChannel(classChannel)
        manager.createNotificationChannel(examChannel)
    }

    /**
     * Triggers an immediate test notification so the user can preview how reminders look and feel.
     */
    fun sendInstantTestNotification(context: Context) {
        ensureChannelsCreated(context)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TITLE, "✨ Sudo Sleep Reminder Test!")
            putExtra(
                ReminderReceiver.EXTRA_SUBTITLE,
                "Your class & exam notifications are active! Next up: Mobile Systems in Hall A101 🎓"
            )
            putExtra(ReminderReceiver.EXTRA_IS_EXAM, false)
            putExtra(ReminderReceiver.EXTRA_IS_RECURRING, false)
            putExtra(ReminderReceiver.EXTRA_NOTIFICATION_ID, 999991)
        }
        context.sendBroadcast(intent)
    }

    /**
     * Schedules a real exact AlarmManager test reminder [delaySeconds] from now so users can verify
     * scheduled background delivery even when the app is closed or the screen is off.
     */
    fun scheduleDelayedTestAlarm(context: Context, delaySeconds: Int = 10): Long {
        val appContext = context.applicationContext
        ensureChannelsCreated(appContext)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return 0L
        val triggerAtMillis = System.currentTimeMillis() + (delaySeconds.coerceAtLeast(3) * 1000L)
        scheduleAlarm(
            context = appContext,
            alarmManager = alarmManager,
            requestCode = TEST_ALARM_REQUEST_CODE,
            triggerAtMillis = triggerAtMillis,
            title = "⏰ Scheduled Reminder Verified!",
            subtitle = "Background exact alarms are working on your phone. Your class & exam reminders will arrive on time.",
            isExam = false,
            isRecurring = false
        )
        return triggerAtMillis
    }

    /**
     * Cancels every tracked AlarmManager reminder plus any alarms matching the supplied entries/events,
     * and clears any posted notifications from the notification tray (used on Logout / Account Switch).
     */
    fun cancelAllAlarms(
        context: Context,
        entries: List<TimetableEntryWithSubject> = emptyList(),
        events: List<AcademicEventWithSubject> = emptyList()
    ) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        if (alarmManager != null) {
            cancelTrackedRequestCodes(appContext, alarmManager)
            entries.forEach { item ->
                (AVAILABLE_REMINDER_OFFSETS.map { it.first } + item.entry.getReminderOffsetsMinutes())
                    .distinct()
                    .forEach { offsetMin ->
                        cancelAlarm(appContext, alarmManager, buildEntryRequestCode(item.entry.id, offsetMin))
                    }
            }
            events.forEach { item ->
                (AVAILABLE_REMINDER_OFFSETS.map { it.first } + item.event.getReminderOffsetsMinutes())
                    .distinct()
                    .forEach { offsetMin ->
                        cancelAlarm(appContext, alarmManager, buildEventRequestCode(item.event.id, offsetMin))
                    }
            }
        }
        saveAlarmRegistry(appContext, emptySet(), 0, null, null)

        val notificationManager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        notificationManager?.cancelAll()
    }

    /**
     * Loads the active mode's Room cache/database and re-synchronizes all AlarmManager reminders.
     * Used after reboot, clock/timezone change, app upgrade, and after a recurring class reminder fires.
     */
    suspend fun rescheduleFromStorage(context: Context) {
        val appContext = context.applicationContext
        val prefs = UserPreferencesManager(appContext).state.value
        if (!prefs.isInApp) {
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            if (alarmManager != null) {
                cancelTrackedRequestCodes(appContext, alarmManager)
            }
            saveAlarmRegistry(appContext, emptySet(), 0, null, null)
            return
        }

        val db = when (prefs.sessionMode) {
            AppSessionMode.SIGNED_IN -> AppDatabase.getAccountCacheInstance(appContext)
            AppSessionMode.LOCAL_ONLY -> AppDatabase.getLocalInstance(appContext)
            AppSessionMode.SIGNED_OUT -> return
        }

        val entries = db.timetableDao().getAllEntriesWithSubjectFlow().first()
        val events = db.academicEventDao().getAllEventsWithSubjectFlow().first()
        syncAllAlarms(
            context = appContext,
            globalEnabled = prefs.globalNotificationsEnabled,
            entries = entries,
            events = events
        )
    }

    /**
     * Synchronizes all scheduled AlarmManager reminders for weekly classes and date-specific exams.
     * - Cancels ALL previously registered alarms first (including deleted items & changed offsets).
     * - Evaluates each reminder offset independently so imminent classes still schedule valid offsets
     *   today and roll missed offsets to next week.
     * - Skips canceled ISO weeks (including consecutive canceled weeks).
     */
    fun syncAllAlarms(
        context: Context,
        globalEnabled: Boolean,
        entries: List<TimetableEntryWithSubject>,
        events: List<AcademicEventWithSubject>
    ) {
        val appContext = context.applicationContext
        ensureChannelsCreated(appContext)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        // Cancel every previously tracked alarm cleanly (prevents orphan alarms for deleted items)
        cancelTrackedRequestCodes(appContext, alarmManager)

        // Also cancel any legacy/current deterministic codes from before the registry existed
        entries.forEach { item ->
            (AVAILABLE_REMINDER_OFFSETS.map { it.first } + item.entry.getReminderOffsetsMinutes())
                .distinct()
                .forEach { offsetMin ->
                    cancelAlarm(appContext, alarmManager, buildEntryRequestCode(item.entry.id, offsetMin))
                    cancelAlarm(appContext, alarmManager, buildLegacyEntryRequestCode(item.entry.id, offsetMin))
                }
        }
        events.forEach { item ->
            (AVAILABLE_REMINDER_OFFSETS.map { it.first } + item.event.getReminderOffsetsMinutes())
                .distinct()
                .forEach { offsetMin ->
                    cancelAlarm(appContext, alarmManager, buildEventRequestCode(item.event.id, offsetMin))
                    cancelAlarm(appContext, alarmManager, buildLegacyEventRequestCode(item.event.id, offsetMin))
                }
        }

        if (!globalEnabled) {
            saveAlarmRegistry(appContext, emptySet(), 0, null, null)
            return
        }

        val now = LocalDateTime.now()
        val zoneId = ZoneId.systemDefault()
        val activeRequestCodes = mutableSetOf<String>()
        var earliestMillis: Long? = null
        var earliestTitle: String? = null

        // 1. Schedule next occurrence for each weekly TimetableEntry & offset independently
        entries.forEach { item ->
            val entry = item.entry
            if (!entry.notificationsEnabled) return@forEach

            val offsets = entry.getReminderOffsetsMinutes()
            if (offsets.isEmpty()) return@forEach

            val activityName = item.requirement.customTypeName ?: item.requirement.activityType
            val roomSuffix = entry.room?.takeIf { it.isNotBlank() }?.let { " • Room $it" } ?: ""

            offsets.forEach { offsetMinutes ->
                val (_, triggerTime) = computeNextClassReminderTrigger(
                    entry = entry,
                    offsetMinutes = offsetMinutes,
                    now = now
                ) ?: return@forEach

                val triggerMillis = triggerTime.atZone(zoneId).toInstant().toEpochMilli()
                val reqCode = buildEntryRequestCode(entry.id, offsetMinutes)
                val title = "📚 ${item.subject.name} ($activityName)"
                val subtitle = "Starts in ${formatOffsetLabel(offsetMinutes).removeSuffix(" before")} at ${
                    String.format(Locale.US, "%02d:00", entry.startHour)
                }$roomSuffix"

                scheduleAlarm(
                    context = appContext,
                    alarmManager = alarmManager,
                    requestCode = reqCode,
                    triggerAtMillis = triggerMillis,
                    title = title,
                    subtitle = subtitle,
                    isExam = false,
                    isRecurring = true
                )
                activeRequestCodes.add(reqCode.toString())
                if (earliestMillis == null || triggerMillis < earliestMillis!!) {
                    earliestMillis = triggerMillis
                    earliestTitle = title
                }
            }
        }

        // 2. Schedule date-specific Exams & Deadlines
        val dateFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
        events.forEach { item ->
            val event = item.event
            if (!event.notificationsEnabled) return@forEach

            val offsets = event.getReminderOffsetsMinutes()
            if (offsets.isEmpty()) return@forEach

            val eventDate = LocalDate.ofEpochDay(event.dateEpochDay)
            val roomSuffix = event.room?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""

            offsets.forEach { offsetMinutes ->
                val triggerTime = computeEventReminderTrigger(
                    event = event,
                    offsetMinutes = offsetMinutes,
                    now = now
                ) ?: return@forEach

                val triggerMillis = triggerTime.atZone(zoneId).toInstant().toEpochMilli()
                val reqCode = buildEventRequestCode(event.id, offsetMinutes)
                val title = "🎯 ${event.eventType}: ${event.title}"
                val subtitle = "Scheduled for ${eventDate.format(dateFormatter)} at ${
                    String.format(Locale.US, "%02d:00", event.startHour)
                }$roomSuffix (${formatOffsetLabel(offsetMinutes)})"

                scheduleAlarm(
                    context = appContext,
                    alarmManager = alarmManager,
                    requestCode = reqCode,
                    triggerAtMillis = triggerMillis,
                    title = title,
                    subtitle = subtitle,
                    isExam = true,
                    isRecurring = false
                )
                activeRequestCodes.add(reqCode.toString())
                if (earliestMillis == null || triggerMillis < earliestMillis!!) {
                    earliestMillis = triggerMillis
                    earliestTitle = title
                }
            }
        }

        saveAlarmRegistry(
            context = appContext,
            requestCodes = activeRequestCodes,
            armedCount = activeRequestCodes.size,
            nextTriggerMillis = earliestMillis,
            nextTitle = earliestTitle
        )
    }

    /**
     * Pure helper for computing the next valid trigger LocalDateTime for a weekly class and offset.
     * Independently rolls forward week-by-week if the offset trigger time already passed or if the
     * candidate ISO week is canceled.
     */
    internal fun computeNextClassReminderTrigger(
        entry: TimetableEntryEntity,
        offsetMinutes: Int,
        now: LocalDateTime,
        minLeadSeconds: Long = MIN_FUTURE_LEAD_SECONDS
    ): Pair<LocalDate, LocalDateTime>? {
        val targetDayOfWeek = DayOfWeek.of(entry.day.coerceIn(1, 7))
        val safeStartHour = entry.startHour.coerceIn(0, 23)
        val safeOffset = offsetMinutes.coerceAtLeast(0).toLong()
        val threshold = now.plusSeconds(minLeadSeconds.coerceAtLeast(0L))

        var candidateDate = now.toLocalDate().with(TemporalAdjusters.nextOrSame(targetDayOfWeek))
        repeat(MAX_WEEKS_LOOKAHEAD) {
            val candidateClassStart = candidateDate.atTime(safeStartHour, 0)
            val triggerTime = candidateClassStart.minusMinutes(safeOffset)
            val isCanceled = SudoSleepRepository.isCanceledForWeek(entry, candidateDate)
            if (!isCanceled && triggerTime.isAfter(threshold)) {
                return candidateDate to triggerTime
            }
            candidateDate = candidateDate.plusWeeks(1)
        }
        return null
    }

    /**
     * Pure helper for computing the trigger LocalDateTime for a one-time AcademicEventEntity.
     */
    internal fun computeEventReminderTrigger(
        event: AcademicEventEntity,
        offsetMinutes: Int,
        now: LocalDateTime,
        minLeadSeconds: Long = MIN_FUTURE_LEAD_SECONDS
    ): LocalDateTime? {
        val eventDate = LocalDate.ofEpochDay(event.dateEpochDay)
        val eventStart = eventDate.atTime(event.startHour.coerceIn(0, 23), 0)
        val triggerTime = eventStart.minusMinutes(offsetMinutes.coerceAtLeast(0).toLong())
        val threshold = now.plusSeconds(minLeadSeconds.coerceAtLeast(0L))
        return triggerTime.takeIf { it.isAfter(threshold) }
    }

    /**
     * Collision-free request codes for TimetableEntry reminders (strictly positive, disjoint from events).
     * Supports up to 65,535 distinct entry IDs and offsets up to 16,383 minutes (~11.3 days).
     */
    internal fun buildEntryRequestCode(entryId: Long, offsetMinutes: Int): Int {
        val idBucket = (entryId and 0xFFFFL).toInt().coerceAtLeast(1)
        val offsetBucket = offsetMinutes.coerceIn(0, 0x3FFF)
        return (idBucket shl 14) or offsetBucket
    }

    /**
     * Collision-free request codes for AcademicEvent reminders (disjoint from entries via bit 30).
     */
    internal fun buildEventRequestCode(eventId: Long, offsetMinutes: Int): Int {
        val idBucket = (eventId and 0xFFFFL).toInt().coerceAtLeast(1)
        val offsetBucket = offsetMinutes.coerceIn(0, 0x3FFF)
        return 0x4000_0000 or ((idBucket shl 14) or offsetBucket)
    }

    private fun buildLegacyEntryRequestCode(entryId: Long, offsetMinutes: Int): Int {
        return 100_000 + (entryId.toInt() * 31) + offsetMinutes
    }

    private fun buildLegacyEventRequestCode(eventId: Long, offsetMinutes: Int): Int {
        return 500_000 + (eventId.toInt() * 31) + offsetMinutes
    }

    private fun cancelTrackedRequestCodes(context: Context, alarmManager: AlarmManager) {
        val prefs = context.getSharedPreferences(PREFS_ALARM_REGISTRY, Context.MODE_PRIVATE)
        val stored = prefs.getStringSet(KEY_ACTIVE_REQUEST_CODES, emptySet()).orEmpty()
        stored.mapNotNull { it.toIntOrNull() }.forEach { reqCode ->
            cancelAlarm(context, alarmManager, reqCode)
        }
    }

    private fun saveAlarmRegistry(
        context: Context,
        requestCodes: Set<String>,
        armedCount: Int,
        nextTriggerMillis: Long?,
        nextTitle: String?
    ) {
        context.getSharedPreferences(PREFS_ALARM_REGISTRY, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_ACTIVE_REQUEST_CODES, requestCodes.toSet())
            .putInt(KEY_ARMED_COUNT, armedCount)
            .apply {
                if (nextTriggerMillis != null) {
                    putLong(KEY_NEXT_TRIGGER_MILLIS, nextTriggerMillis)
                } else {
                    remove(KEY_NEXT_TRIGGER_MILLIS)
                }
                if (nextTitle != null) {
                    putString(KEY_NEXT_TITLE, nextTitle)
                } else {
                    remove(KEY_NEXT_TITLE)
                }
            }
            .apply()
    }

    private fun cancelAlarm(context: Context, alarmManager: AlarmManager, requestCode: Int) {
        val intent = Intent(context, ReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    private fun scheduleAlarm(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        triggerAtMillis: Long,
        title: String,
        subtitle: String,
        isExam: Boolean,
        isRecurring: Boolean
    ) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TITLE, title)
            putExtra(ReminderReceiver.EXTRA_SUBTITLE, subtitle)
            putExtra(ReminderReceiver.EXTRA_IS_EXAM, isExam)
            putExtra(ReminderReceiver.EXTRA_IS_RECURRING, isRecurring)
            putExtra(ReminderReceiver.EXTRA_NOTIFICATION_ID, requestCode)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        pendingIntent
                    )
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }
}
