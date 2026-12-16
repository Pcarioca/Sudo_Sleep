package com.example.sudosleep.ui.semester

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.sudosleep.data.remote.dto.SemesterResponseDto
import com.example.sudosleep.data.repository.OperationResult
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SemesterManagerDialog(
    semesters: List<SemesterResponseDto>,
    activeSemesterId: Long?,
    onDismiss: () -> Unit,
    onSelectSemester: suspend (Long) -> OperationResult<SemesterResponseDto>,
    onCreateSemester: suspend (name: String, startDate: String, weeksCount: Int) -> OperationResult<SemesterResponseDto>,
    onUpdateSemester: suspend (id: Long, name: String, startDate: String, weeksCount: Int) -> OperationResult<SemesterResponseDto>,
    onDeleteSemester: suspend (Long) -> OperationResult<Unit>
) {
    val scope = rememberCoroutineScope()
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var editingSemester by remember { mutableStateOf<SemesterResponseDto?>(null) }
    var isCreating by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<SemesterResponseDto?>(null) }

    if (isCreating || editingSemester != null) {
        SemesterEditorDialog(
            initialSemester = editingSemester,
            onDismiss = {
                isCreating = false
                editingSemester = null
            },
            onSave = { name, startDate, weeks ->
                val result = if (editingSemester == null) {
                    onCreateSemester(name, startDate, weeks)
                } else {
                    onUpdateSemester(editingSemester!!.id, name, startDate, weeks)
                }
                if (result is OperationResult.Success) {
                    isCreating = false
                    editingSemester = null
                }
                result
            }
        )
        return
    }

    if (pendingDelete != null) {
        val target = pendingDelete!!
        AlertDialog(
            onDismissRequest = { if (!isBusy) pendingDelete = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Delete \"${target.name}\"?") },
            text = {
                Text(
                    "This permanently deletes the semester and all its subjects, grades, timetable classes, and academic events on the server."
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }, enabled = !isBusy) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        scope.launch {
                            isBusy = true
                            errorMessage = null
                            val res = onDeleteSemester(target.id)
                            isBusy = false
                            when (res) {
                                is OperationResult.Success -> pendingDelete = null
                                is OperationResult.Failure -> {
                                    pendingDelete = null
                                    errorMessage = res.message
                                }
                                is OperationResult.ScheduleConflict -> {
                                    pendingDelete = null
                                    errorMessage = res.message
                                }
                            }
                        }
                    }
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Delete")
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        shape = RoundedCornerShape(28.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(text = "Semesters", fontWeight = FontWeight.ExtraBold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Select the active semester or create a new term. Semesters are stored on your account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                AnimatedVisibility(visible = errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                if (semesters.isEmpty()) {
                    Text(
                        text = "No semesters loaded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    semesters.forEach { sem ->
                        val isActive = sem.id == activeSemesterId
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                width = if (isActive) 2.dp else 1.dp,
                                color = if (isActive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isBusy && !isActive) {
                                    scope.launch {
                                        isBusy = true
                                        errorMessage = null
                                        val res = onSelectSemester(sem.id)
                                        isBusy = false
                                        when (res) {
                                            is OperationResult.Success -> onDismiss()
                                            is OperationResult.Failure -> errorMessage = res.message
                                            is OperationResult.ScheduleConflict -> errorMessage = res.message
                                        }
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = sem.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (isActive) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "Active",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    val weekInfo = sem.currentWeek?.let { " • Week $it/${sem.weeksCount}" }
                                        ?: " • ${sem.weeksCount} weeks"
                                    Text(
                                        text = "Starts ${sem.startDate}$weekInfo",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    enabled = !isBusy,
                                    onClick = { editingSemester = sem }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit semester",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    enabled = !isBusy,
                                    onClick = { pendingDelete = sem }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete semester",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                OutlinedButton(
                    enabled = !isBusy,
                    onClick = { isCreating = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Semester")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("Close")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SemesterEditorDialog(
    initialSemester: SemesterResponseDto?,
    onDismiss: () -> Unit,
    onSave: suspend (name: String, startDate: String, weeksCount: Int) -> OperationResult<SemesterResponseDto>
) {
    val scope = rememberCoroutineScope()
    val defaultMonday = remember {
        LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }

    var name by remember { mutableStateOf(initialSemester?.name ?: "") }
    var selectedDate by remember {
        mutableStateOf(
            initialSemester?.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: defaultMonday
        )
    }
    var weeksText by remember { mutableStateOf((initialSemester?.weeksCount ?: 14).toString()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    if (showDatePicker) {
        val initialMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            selectedDate = picked.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                            errorMessage = null
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = if (initialSemester == null) "Create Semester" else "Edit Semester",
                fontWeight = FontWeight.ExtraBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    label = { Text("Semester Name") },
                    placeholder = { Text("e.g. 2026 Fall Semester") },
                    singleLine = true,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = { showDatePicker = true },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Start Monday: $selectedDate")
                }
                Text(
                    text = "Start date is aligned to Monday (Week 1) as required by the server.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = weeksText,
                    onValueChange = {
                        weeksText = it.filter { ch -> ch.isDigit() }
                        errorMessage = null
                    },
                    label = { Text("Duration (1–52 weeks)") },
                    singleLine = true,
                    enabled = !isSaving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                AnimatedVisibility(visible = errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                shape = RoundedCornerShape(14.dp),
                onClick = {
                    val trimmed = name.trim()
                    val weeks = weeksText.toIntOrNull()
                    if (trimmed.isEmpty() || trimmed.length > 100) {
                        errorMessage = "Please enter a semester name (1–100 characters)."
                        return@Button
                    }
                    if (weeks == null || weeks !in 1..52) {
                        errorMessage = "Weeks count must be between 1 and 52."
                        return@Button
                    }
                    val monday = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    scope.launch {
                        isSaving = true
                        errorMessage = null
                        val res = onSave(trimmed, monday.toString(), weeks)
                        isSaving = false
                        when (res) {
                            is OperationResult.Success -> Unit
                            is OperationResult.Failure -> errorMessage = res.message
                            is OperationResult.ScheduleConflict -> errorMessage = res.message
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }
    )
}
