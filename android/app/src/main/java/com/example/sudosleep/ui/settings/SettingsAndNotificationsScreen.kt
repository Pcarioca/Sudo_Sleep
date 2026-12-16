package com.example.sudosleep.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.sudosleep.data.auth.AuthManager
import com.example.sudosleep.data.preferences.AppColorTheme
import com.example.sudosleep.data.preferences.DarkModeConfig
import com.example.sudosleep.data.preferences.UserPreferencesManager
import com.example.sudosleep.notifications.NotificationHelper
import kotlinx.coroutines.launch

private enum class PendingNotificationAction {
    NONE,
    INSTANT_TEST,
    SCHEDULED_TEST,
    ENABLE_REMINDERS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAndNotificationsScreen(
    preferencesManager: UserPreferencesManager,
    authManager: AuthManager,
    onReplayTutorial: () -> Unit,
    onSwitchToSignIn: () -> Unit = {},
    onAccountDeleted: () -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    val prefs by preferencesManager.state.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val selectedOffsets = prefs.getDefaultReminderOffsets()

    var isSavingReminders by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }
    var statusRefreshTick by remember { mutableIntStateOf(0) }
    var pendingAction by remember { mutableStateOf(PendingNotificationAction.NONE) }

    // Refresh permission & scheduled alarm status whenever the user returns from system Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                statusRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasNotificationPermission = remember(statusRefreshTick) {
        NotificationHelper.hasNotificationPermission(context)
    }
    val canScheduleExactAlarms = remember(statusRefreshTick) {
        NotificationHelper.canScheduleExactAlarms(context)
    }
    val alarmSummary = remember(statusRefreshTick, prefs.globalNotificationsEnabled, prefs.sessionMode) {
        NotificationHelper.getScheduledAlarmSummary(context)
    }

    val openAppNotificationSettings: () -> Unit = {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { context.startActivity(fallback) }
        }
    }

    val openExactAlarmSettings: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        statusRefreshTick++
        val actionToRun = pendingAction
        pendingAction = PendingNotificationAction.NONE

        if (granted) {
            scope.launch {
                NotificationHelper.rescheduleFromStorage(context)
                statusRefreshTick++
            }
            when (actionToRun) {
                PendingNotificationAction.INSTANT_TEST -> {
                    NotificationHelper.sendInstantTestNotification(context)
                    Toast.makeText(context, "Test notification sent! 🎉", Toast.LENGTH_SHORT).show()
                }
                PendingNotificationAction.SCHEDULED_TEST -> {
                    NotificationHelper.scheduleDelayedTestAlarm(context, delaySeconds = 10)
                    Toast.makeText(
                        context,
                        "Scheduled reminder armed for 10 seconds from now! ⏰",
                        Toast.LENGTH_LONG
                    ).show()
                }
                PendingNotificationAction.ENABLE_REMINDERS -> {
                    preferencesManager.setGlobalNotificationsEnabled(true)
                    Toast.makeText(context, "Reminders enabled! 🔔", Toast.LENGTH_SHORT).show()
                }
                PendingNotificationAction.NONE -> Unit
            }
        } else {
            Toast.makeText(
                context,
                "Notification permission denied. Tap 'Open Notification Settings' to enable alerts.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val ensurePermissionAndRun: (PendingNotificationAction, () -> Unit) -> Unit = { action, block ->
        if (NotificationHelper.hasNotificationPermission(context)) {
            block()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingAction = action
            NotificationHelper.markNotificationPermissionPrompted(context)
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppNotificationSettings()
        }
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { if (!isDeletingAccount) showDeleteAccountDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Delete Account Permanently?") },
            text = {
                Text(
                    "This permanently deletes your Sudo Sleep account (${prefs.userEmail}) and all semesters, subjects, timetable classes, grades, and events stored on the server. Local-only device data is not affected."
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAccountDialog = false },
                    enabled = !isDeletingAccount
                ) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDeletingAccount,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        scope.launch {
                            isDeletingAccount = true
                            val result = authManager.deleteAccount()
                            isDeletingAccount = false
                            if (result.success) {
                                showDeleteAccountDialog = false
                                onAccountDeleted()
                            } else {
                                showDeleteAccountDialog = false
                                onShowMessage(result.errorMessage ?: "Could not delete account.")
                            }
                        }
                    }
                ) {
                    if (isDeletingAccount) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Delete Account")
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(4.dp))

            // 0. Mode & Account Status Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (prefs.isLocalOnly) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    }
                )
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (prefs.isLocalOnly) Icons.Default.PhoneAndroid else Icons.Default.CloudDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (prefs.isLocalOnly) "Local-Only Mode" else "Signed-In Account",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (prefs.isLocalOnly) {
                                    "Your data stays on this device and is not synced to the server."
                                } else {
                                    "${prefs.userDisplayName} • ${prefs.userEmail}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (prefs.isLocalOnly) {
                        Button(
                            onClick = onSwitchToSignIn,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sign In or Create Account")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { showDeleteAccountDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Delete Account Permanently")
                        }
                    }
                }
            }
        }

        item {
            // 1. Notifications & Smart Reminders Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Activity & Exam Reminders",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Automatically notify before classes & exams start (device-side)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Switch(
                            checked = prefs.globalNotificationsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && !NotificationHelper.hasNotificationPermission(context)) {
                                    ensurePermissionAndRun(PendingNotificationAction.ENABLE_REMINDERS) {
                                        preferencesManager.setGlobalNotificationsEnabled(true)
                                    }
                                } else {
                                    preferencesManager.setGlobalNotificationsEnabled(enabled)
                                    statusRefreshTick++
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Live device notification & exact-alarm health status
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (hasNotificationPermission && canScheduleExactAlarms) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (hasNotificationPermission && canScheduleExactAlarms) {
                                        Icons.Default.CheckCircle
                                    } else {
                                        Icons.Default.WarningAmber
                                    },
                                    contentDescription = null,
                                    tint = if (hasNotificationPermission && canScheduleExactAlarms) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        !hasNotificationPermission -> "Notifications are blocked on this phone"
                                        !canScheduleExactAlarms -> "Exact alarm permission needed for on-time alerts"
                                        !prefs.globalNotificationsEnabled -> "Reminders are paused in app settings"
                                        alarmSummary.armedCount > 0 -> "${alarmSummary.armedCount} upcoming reminders armed"
                                        else -> "Notifications ready (no upcoming reminders yet)"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            val nextTriggerText = alarmSummary.formatNextTrigger()
                            if (prefs.globalNotificationsEnabled && nextTriggerText != null && alarmSummary.armedCount > 0) {
                                Text(
                                    text = "Next alert: $nextTriggerText" +
                                        (alarmSummary.nextTitle?.let { " • $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (!hasNotificationPermission) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        Button(
                                            onClick = {
                                                pendingAction = PendingNotificationAction.ENABLE_REMINDERS
                                                NotificationHelper.markNotificationPermissionPrompted(context)
                                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Allow Notifications")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = openAppNotificationSettings,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("System Settings")
                                    }
                                }
                            } else if (!canScheduleExactAlarms) {
                                Button(
                                    onClick = openExactAlarmSettings,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Allow Exact Alarms")
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Default Reminder Timings (Multiple Allowed)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (prefs.isLoggedIn) {
                            "Synced with your account and pre-selected for new classes & exams:"
                        } else {
                            "New classes & exams will pre-select these reminder intervals:"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NotificationHelper.AVAILABLE_REMINDER_OFFSETS.forEach { (minutes, label) ->
                            val isSelected = selectedOffsets.contains(minutes)
                            FilterChip(
                                selected = isSelected,
                                enabled = !isSavingReminders,
                                onClick = {
                                    val updated = if (isSelected) {
                                        selectedOffsets - minutes
                                    } else {
                                        selectedOffsets + minutes
                                    }
                                    val updatedCsv = updated.distinct().sorted().joinToString(",")
                                    if (prefs.isLoggedIn) {
                                        scope.launch {
                                            isSavingReminders = true
                                            val result = authManager.syncProfilePreferences(
                                                defaultReminderOffsetsCsv = updatedCsv
                                            )
                                            isSavingReminders = false
                                            if (!result.success) {
                                                onShowMessage(
                                                    "Could not save default reminders: ${result.errorMessage ?: "Server error"}"
                                                )
                                            }
                                        }
                                    } else {
                                        preferencesManager.setDefaultReminderOffsets(updated)
                                    }
                                },
                                label = { Text(label) },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            ensurePermissionAndRun(PendingNotificationAction.INSTANT_TEST) {
                                NotificationHelper.sendInstantTestNotification(context)
                                Toast.makeText(context, "Test notification sent! 🎉", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Send Test Notification Now")
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = {
                            ensurePermissionAndRun(PendingNotificationAction.SCHEDULED_TEST) {
                                NotificationHelper.scheduleDelayedTestAlarm(context, delaySeconds = 10)
                                Toast.makeText(
                                    context,
                                    "Scheduled reminder armed for 10 seconds from now! ⏰",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Test Scheduled Reminder (in 10s)")
                    }
                }
            }
        }

        // 2. Cute Color Themes Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Cute Color Themes",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Pick a vibe that makes checking your schedule a joy",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppColorTheme.entries.forEach { themeOption ->
                            val isSelected = prefs.colorTheme == themeOption
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { preferencesManager.setColorTheme(themeOption) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = themeOption.emoji,
                                            style = MaterialTheme.typography.headlineSmall
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = themeOption.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = themeOption.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Dark Mode & Interactive Tutorial Replay
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.DarkMode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Appearance Mode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DarkModeConfig.entries.forEach { mode ->
                            val selected = prefs.darkModeConfig == mode
                            FilterChip(
                                selected = selected,
                                onClick = { preferencesManager.setDarkModeConfig(mode) },
                                label = { Text(mode.displayName) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedButton(
                        onClick = onReplayTutorial,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Replay Interactive App Tutorial")
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}
