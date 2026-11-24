package com.example.sudosleep.ui.timetable

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.sudosleep.data.local.entity.TimetableEntryEntity
import com.example.sudosleep.data.local.pojo.TimetableEntryWithSubject
import com.example.sudosleep.data.repository.OperationResult
import com.example.sudosleep.data.repository.SudoSleepRepository
import com.example.sudosleep.notifications.NotificationHelper
import com.example.sudosleep.ui.subject.parseHexColor
import kotlinx.coroutines.launch

/**
 * Activity Quick-View & Edit Bottom Sheet:
 * - Supports week-specific cancellation for the viewed ISO week with immediate rollback on save failure.
 * - Supports editing day, start hour, duration, week parity, week range, room, instructor, notes, and reminders.
 * - Preserves server-backed fields and keeps the sheet open with an explicit error if saving fails.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimetableEntryDetailDialog(
    item: TimetableEntryWithSubject,
    referenceDate: LocalDate = LocalDate.now(),
    semesterWeeksCount: Int = 14,
    onDismissRequest: () -> Unit,
    onUpdateEntry: suspend (TimetableEntryEntity) -> OperationResult<*>,
    onToggleCanceledThisWeek: suspend (entryId: Long, canceled: Boolean) -> OperationResult<*>,
    onDeleteEntry: suspend (entryId: Long) -> OperationResult<Unit>
) {
    val scope = rememberCoroutineScope()
    val entry = item.entry
    val subject = item.subject
    val req = item.requirement
    val themeColor = parseHexColor(subject.colorHex)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val mondayOfRefWeek = remember(referenceDate) {
        referenceDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val isCurrentWeek = remember(referenceDate) {
        SudoSleepRepository.computeWeekEpochId(referenceDate) == SudoSleepRepository.computeWeekEpochId(LocalDate.now())
    }
    val cancelLabel = remember(isCurrentWeek, mondayOfRefWeek) {
        if (isCurrentWeek) "Canceled this week only"
        else "Canceled for week of ${mondayOfRefWeek.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))}"
    }

    var isEditMode by remember { mutableStateOf(false) }
    var showDangerZone by remember { mutableStateOf(false) }
    var showConfirmDeleteDialog by remember { mutableStateOf(false) }

    var isCanceledForWeek by remember(entry, referenceDate) {
        mutableStateOf(SudoSleepRepository.isCanceledForWeek(entry, referenceDate))
    }
    var day by remember(entry) { mutableIntStateOf(entry.day) }
    var startHour by remember(entry) { mutableIntStateOf(entry.startHour) }
    var duration by remember(entry) { mutableIntStateOf(entry.duration) }
    var weekParity by remember(entry) { mutableStateOf(entry.weekParity.uppercase(Locale.US)) }
    var weekFromText by remember(entry) { mutableStateOf(entry.weekFrom?.toString() ?: "") }
    var weekToText by remember(entry) { mutableStateOf(entry.weekTo?.toString() ?: "") }
    var roomText by remember(entry) { mutableStateOf(entry.room ?: "") }
    var teacherText by remember(entry) { mutableStateOf(entry.teacher ?: "") }
    var notesText by remember(entry) { mutableStateOf(entry.notes ?: "") }
    var notificationsEnabled by remember(entry) { mutableStateOf(entry.notificationsEnabled) }

    val selectedOffsets = remember(entry) {
        mutableStateListOf<Int>().apply { addAll(entry.getReminderOffsetsMinutes()) }
    }

    var dayDropdownExpanded by remember { mutableStateOf(false) }
    var startHourDropdownExpanded by remember { mutableStateOf(false) }

    var isSaving by remember { mutableStateOf(false) }
    var isTogglingCancel by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var deleteError by remember { mutableStateOf<String?>(null) }

    val isBusy = isSaving || isTogglingCancel || isDeleting

    val activityTypeName = req.customTypeName ?: req.activityType
    val dayName = DAYS_OF_WEEK.firstOrNull { it.first == day }?.second ?: "Monday"
    val timeSpanText = String.format(
        Locale.US,
        "%s • %02d:00 - %02d:00 (%dh)",
        dayName,
        startHour,
        startHour + duration,
        duration
    )

    val recurrenceSummary = buildString {
        val parityLabel = when (entry.weekParity.uppercase(Locale.US)) {
            "ODD" -> "Odd weeks"
            "EVEN" -> "Even weeks"
            else -> "Every week"
        }
        append(parityLabel)
        if (entry.weekFrom != null || entry.weekTo != null) {
            append(" • Weeks ${entry.weekFrom ?: 1}–${entry.weekTo ?: semesterWeeksCount}")
        }
    }

    if (showConfirmDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!isDeleting) showConfirmDeleteDialog = false },
            title = { Text("Remove ${subject.name} ($activityTypeName)?") },
            text = {
                Column {
                    Text(
                        "Are you sure you want to permanently remove this class from your weekly timetable? " +
                            "If it was only canceled once, use '$cancelLabel' instead."
                    )
                    if (deleteError != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = deleteError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            isDeleting = true
                            deleteError = null
                            val result = onDeleteEntry(entry.id)
                            isDeleting = false
                            when (result) {
                                is OperationResult.Success -> {
                                    showConfirmDeleteDialog = false
                                    onDismissRequest()
                                }
                                is OperationResult.Failure -> {
                                    deleteError = "Could not remove class: ${result.message}"
                                }
                                is OperationResult.ScheduleConflict -> {
                                    deleteError = result.message
                                }
                            }
                        }
                    },
                    enabled = !isDeleting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Removing...")
                    } else {
                        Text("Remove Permanently")
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        deleteError = null
                        showConfirmDeleteDialog = false
                    },
                    enabled = !isDeleting
                ) {
                    Text("Keep Class")
                }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isBusy) onDismissRequest() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 36.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(themeColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = subject.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = themeColor.copy(alpha = 0.16f),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Text(
                                text = activityTypeName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = themeColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Row {
                    if (isEditMode) {
                        IconButton(onClick = { showDangerZone = !showDangerZone }, enabled = !isBusy) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options")
                        }
                    }
                    IconButton(onClick = onDismissRequest, enabled = !isBusy) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Week-specific cancellation toggle card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isCanceledForWeek) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.EventBusy,
                            contentDescription = null,
                            tint = if (isCanceledForWeek) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = cancelLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isCanceledForWeek) {
                                    "Class is paused & reminders muted for that week 💤"
                                } else {
                                    "Skip this week without deleting from your schedule"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isTogglingCancel) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Switch(
                            checked = isCanceledForWeek,
                            enabled = !isBusy,
                            onCheckedChange = { checked ->
                                val previous = isCanceledForWeek
                                isCanceledForWeek = checked
                                errorMessage = null
                                scope.launch {
                                    isTogglingCancel = true
                                    val result = onToggleCanceledThisWeek(entry.id, checked)
                                    isTogglingCancel = false
                                    if (result !is OperationResult.Success) {
                                        isCanceledForWeek = previous
                                        errorMessage = when (result) {
                                            is OperationResult.Failure -> "Could not update cancellation: ${result.message}"
                                            is OperationResult.ScheduleConflict -> result.message
                                            else -> null
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = errorMessage!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (!isEditMode) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(text = timeSpanText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Repeat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(text = recurrenceSummary, style = MaterialTheme.typography.bodyMedium)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = entry.room?.takeIf { it.isNotBlank() } ?: "No room specified",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = entry.teacher?.takeIf { it.isNotBlank() } ?: "No instructor specified",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            val remLabels = entry.getReminderOffsetsMinutes()
                                .joinToString(", ") { NotificationHelper.formatOffsetLabel(it) }
                                .ifEmpty { "None" }
                            Text(
                                text = if (entry.notificationsEnabled) "Reminders: $remLabels" else "Reminders disabled",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        if (!entry.notes.isNullOrBlank()) {
                            HorizontalDivider()
                            Text(
                                text = "📝 Notes: ${entry.notes}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismissRequest,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Text("Done")
                    }

                    Button(
                        onClick = {
                            errorMessage = null
                            isEditMode = true
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Edit Activity")
                    }
                }
            } else {
                // EDIT MODE
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Day", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        ExposedDropdownMenuBox(
                            expanded = dayDropdownExpanded,
                            onExpandedChange = { if (!isBusy) dayDropdownExpanded = !dayDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = dayName,
                                onValueChange = {},
                                readOnly = true,
                                enabled = !isBusy,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dayDropdownExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(type = MenuAnchorType.PrimaryNotEditable, enabled = true),
                                shape = RoundedCornerShape(14.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = dayDropdownExpanded,
                                onDismissRequest = { dayDropdownExpanded = false }
                            ) {
                                DAYS_OF_WEEK.forEach { (dNum, dLabel) ->
                                    DropdownMenuItem(
                                        text = { Text(dLabel) },
                                        onClick = {
                                            day = dNum
                                            dayDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(0.9f)) {
                        Text("Start Time", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        ExposedDropdownMenuBox(
                            expanded = startHourDropdownExpanded,
                            onExpandedChange = { if (!isBusy) startHourDropdownExpanded = !startHourDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = String.format(Locale.US, "%02d:00", startHour),
                                onValueChange = {},
                                readOnly = true,
                                enabled = !isBusy,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = startHourDropdownExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(type = MenuAnchorType.PrimaryNotEditable, enabled = true),
                                shape = RoundedCornerShape(14.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = startHourDropdownExpanded,
                                onDismissRequest = { startHourDropdownExpanded = false }
                            ) {
                                (8..21).forEach { h ->
                                    DropdownMenuItem(
                                        text = { Text(String.format(Locale.US, "%02d:00", h)) },
                                        onClick = {
                                            startHour = h
                                            if (startHour + duration > 22) {
                                                duration = (22 - startHour).coerceAtLeast(1)
                                            }
                                            startHourDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text("Duration", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 4).forEach { dur ->
                        val allowed = startHour + dur <= 22
                        FilterChip(
                            selected = duration == dur,
                            onClick = { if (allowed) duration = dur },
                            enabled = allowed && !isBusy,
                            label = { Text("${dur}h") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text("Recurrence & Weeks", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ALL" to "All Weeks", "ODD" to "Odd", "EVEN" to "Even").forEach { (code, label) ->
                        FilterChip(
                            selected = weekParity == code,
                            enabled = !isBusy,
                            onClick = { weekParity = code },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = weekFromText,
                        onValueChange = {
                            weekFromText = it.filter { ch -> ch.isDigit() }
                            errorMessage = null
                        },
                        label = { Text("From Week") },
                        placeholder = { Text("1") },
                        singleLine = true,
                        enabled = !isBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = weekToText,
                        onValueChange = {
                            weekToText = it.filter { ch -> ch.isDigit() }
                            errorMessage = null
                        },
                        label = { Text("To Week") },
                        placeholder = { Text("$semesterWeeksCount") },
                        singleLine = true,
                        enabled = !isBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = roomText,
                    onValueChange = { roomText = it },
                    label = { Text("Room / Location") },
                    singleLine = true,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = teacherText,
                    onValueChange = { teacherText = it },
                    label = { Text("Teacher / Instructor") },
                    singleLine = true,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Session Notes") },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Enable Activity Reminders", fontWeight = FontWeight.Bold)
                            Switch(
                                checked = notificationsEnabled,
                                enabled = !isBusy,
                                onCheckedChange = { notificationsEnabled = it }
                            )
                        }
                        AnimatedVisibility(visible = notificationsEnabled) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                NotificationHelper.AVAILABLE_REMINDER_OFFSETS.forEach { (mins, label) ->
                                    val isSel = selectedOffsets.contains(mins)
                                    FilterChip(
                                        selected = isSel,
                                        enabled = !isBusy,
                                        onClick = {
                                            if (isSel) selectedOffsets.remove(mins)
                                            else selectedOffsets.add(mins)
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        val parsedWeekFrom = weekFromText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
                        val parsedWeekTo = weekToText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
                        if (parsedWeekFrom != null && (parsedWeekFrom < 1 || parsedWeekFrom > semesterWeeksCount)) {
                            errorMessage = "From Week must be between 1 and $semesterWeeksCount"
                            return@Button
                        }
                        if (parsedWeekTo != null && (parsedWeekTo < 1 || parsedWeekTo > semesterWeeksCount)) {
                            errorMessage = "To Week must be between 1 and $semesterWeeksCount"
                            return@Button
                        }
                        val effectiveFrom = parsedWeekFrom ?: 1
                        val effectiveTo = parsedWeekTo ?: semesterWeeksCount
                        if (effectiveFrom > effectiveTo) {
                            errorMessage = "From Week cannot be greater than To Week"
                            return@Button
                        }

                        val updated = entry.copy(
                            day = day,
                            startHour = startHour,
                            duration = duration,
                            weekFrom = parsedWeekFrom,
                            weekTo = parsedWeekTo,
                            weekParity = weekParity,
                            room = roomText.trim().ifEmpty { null },
                            teacher = teacherText.trim().ifEmpty { null },
                            notes = notesText.trim().ifEmpty { null },
                            notificationsEnabled = notificationsEnabled,
                            reminderOffsetsCsv = selectedOffsets.sorted().joinToString(",")
                        )
                        scope.launch {
                            isSaving = true
                            errorMessage = null
                            val result = onUpdateEntry(updated)
                            isSaving = false
                            when (result) {
                                is OperationResult.Success -> onDismissRequest()
                                is OperationResult.Failure -> {
                                    errorMessage = "Could not save changes: ${result.message}"
                                }
                                is OperationResult.ScheduleConflict -> {
                                    // Parent displays ConflictWarningDialog while keeping sheet open.
                                }
                            }
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Saving...", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Save Changes ✨", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (!showDangerZone) {
                    TextButton(
                        onClick = { showDangerZone = true },
                        enabled = !isBusy,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            text = "Advanced / Remove from Timetable…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    OutlinedButton(
                        onClick = {
                            deleteError = null
                            showConfirmDeleteDialog = true
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Permanently Remove Activity from Schedule")
                    }
                }
            }
        }
    }
}
