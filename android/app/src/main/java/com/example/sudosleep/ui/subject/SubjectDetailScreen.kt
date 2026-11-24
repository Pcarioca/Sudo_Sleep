package com.example.sudosleep.ui.subject

import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sudosleep.data.local.entity.ActivityRequirementEntity
import com.example.sudosleep.data.local.entity.GradeEntity
import com.example.sudosleep.data.local.entity.SubjectEntity
import com.example.sudosleep.data.local.pojo.SubjectWithDetails
import com.example.sudosleep.data.repository.OperationResult
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubjectDetailScreen(
    subjectWithDetails: SubjectWithDetails,
    calculatedAverage: Double,
    arithmeticAverage: Double = calculatedAverage,
    onBack: () -> Unit,
    onUpdateSubject: suspend (SubjectEntity) -> OperationResult<SubjectEntity>,
    onDeleteSubject: suspend (subjectId: Long) -> OperationResult<Unit>,
    onAddRequirement: suspend (activityType: String, customTypeName: String?) -> OperationResult<Long>,
    onUpdateRequirement: suspend (requirementId: Long, activityType: String, customTypeName: String?) -> OperationResult<*>,
    onDeleteRequirement: suspend (requirementId: Long) -> OperationResult<Unit>,
    onAddGrade: suspend (value: Double, weight: Double) -> OperationResult<Long>,
    onUpdateGrade: suspend (gradeId: Long, value: Double, weight: Double) -> OperationResult<*>,
    onDeleteGrade: suspend (gradeId: Long) -> OperationResult<Unit>
) {
    val scope = rememberCoroutineScope()
    val subject = subjectWithDetails.subject
    val requirements = subjectWithDetails.requirements
    val grades = subjectWithDetails.grades
    val themeColor = parseHexColor(subject.colorHex)

    var showAddGradeDialog by remember { mutableStateOf(false) }
    var editingGrade by remember { mutableStateOf<GradeEntity?>(null) }
    var showEditSubjectDialog by remember { mutableStateOf(false) }
    var showAddRequirementDialog by remember { mutableStateOf(false) }
    var editingRequirement by remember { mutableStateOf<ActivityRequirementEntity?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var deleteSubjectError by remember { mutableStateOf<String?>(null) }
    var isDeletingSubject by remember { mutableStateOf(false) }

    var gradePendingDelete by remember { mutableStateOf<GradeEntity?>(null) }
    var deleteGradeError by remember { mutableStateOf<String?>(null) }
    var isDeletingGrade by remember { mutableStateOf(false) }

    if (showAddGradeDialog || editingGrade != null) {
        val target = editingGrade
        AddGradeDialog(
            subjectName = subject.name,
            initialGrade = target,
            onDismissRequest = {
                showAddGradeDialog = false
                editingGrade = null
            },
            onSaveGrade = { gradeVal, weightVal ->
                if (target == null) {
                    onAddGrade(gradeVal, weightVal)
                } else {
                    onUpdateGrade(target.id, gradeVal, weightVal)
                }
            }
        )
    }

    if (showEditSubjectDialog) {
        EditSubjectDialog(
            subject = subject,
            onDismiss = { showEditSubjectDialog = false },
            onSave = { updated -> onUpdateSubject(updated) }
        )
    }

    if (showAddRequirementDialog || editingRequirement != null) {
        RequirementEditorDialog(
            initialRequirement = editingRequirement,
            onDismiss = {
                showAddRequirementDialog = false
                editingRequirement = null
            },
            onSave = { activityType, customName ->
                val target = editingRequirement
                if (target == null) {
                    onAddRequirement(activityType, customName)
                } else {
                    onUpdateRequirement(target.id, activityType, customName)
                }
            },
            onDelete = editingRequirement?.let { req ->
                { onDeleteRequirement(req.id) }
            }
        )
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { if (!isDeletingSubject) showDeleteConfirmDialog = false },
            title = { Text("Delete ${subject.name}?") },
            text = {
                Column {
                    Text(
                        "Are you sure you want to permanently delete this subject, all of its recorded grades, " +
                            "and its scheduled timetable classes? This action cannot be undone."
                    )
                    if (deleteSubjectError != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = deleteSubjectError!!,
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
                            isDeletingSubject = true
                            deleteSubjectError = null
                            val result = onDeleteSubject(subject.id)
                            isDeletingSubject = false
                            when (result) {
                                is OperationResult.Success -> {
                                    showDeleteConfirmDialog = false
                                    onBack()
                                }
                                is OperationResult.Failure -> {
                                    deleteSubjectError = "Could not delete subject: ${result.message}"
                                }
                                is OperationResult.ScheduleConflict -> {
                                    deleteSubjectError = result.message
                                }
                            }
                        }
                    },
                    enabled = !isDeletingSubject,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    if (isDeletingSubject) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Deleting...")
                    } else {
                        Text("Delete Permanently")
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        deleteSubjectError = null
                        showDeleteConfirmDialog = false
                    },
                    enabled = !isDeletingSubject
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (gradePendingDelete != null) {
        val g = gradePendingDelete!!
        AlertDialog(
            onDismissRequest = { if (!isDeletingGrade) gradePendingDelete = null },
            title = { Text("Remove Grade (${g.value})?") },
            text = {
                Column {
                    Text("This grade entry (weight ${g.weight}) will be removed from ${subject.name}.")
                    if (deleteGradeError != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = deleteGradeError!!,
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
                            isDeletingGrade = true
                            deleteGradeError = null
                            val result = onDeleteGrade(g.id)
                            isDeletingGrade = false
                            when (result) {
                                is OperationResult.Success -> gradePendingDelete = null
                                is OperationResult.Failure -> {
                                    deleteGradeError = "Could not delete grade: ${result.message}"
                                }
                                is OperationResult.ScheduleConflict -> {
                                    deleteGradeError = result.message
                                }
                            }
                        }
                    },
                    enabled = !isDeletingGrade,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    if (isDeletingGrade) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Removing...")
                    } else {
                        Text("Remove Grade")
                    }
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        deleteGradeError = null
                        gradePendingDelete = null
                    },
                    enabled = !isDeletingGrade
                ) {
                    Text("Keep Grade")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(themeColor)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = subject.name,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Subject Options"
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Edit Subject…") },
                                leadingIcon = {
                                    Icon(Icons.Default.Edit, contentDescription = null)
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showEditSubjectDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Delete Subject…",
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.DeleteForever,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    deleteSubjectError = null
                                    showDeleteConfirmDialog = true
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = themeColor.copy(alpha = 0.15f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Weighted Grade Average",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (grades.isEmpty()) "No grades yet" else String.format(Locale.US, "%.2f", calculatedAverage),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = themeColor
                            )
                            if (grades.isNotEmpty()) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Arithmetic: %.2f • %d grade(s)",
                                        arithmeticAverage,
                                        grades.size
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    text = "0 grade entries recorded",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Button(
                            onClick = { showAddGradeDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = themeColor
                            )
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Grade")
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Required Components",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tap a component to edit or remove it",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { showAddRequirementDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    requirements.forEach { req ->
                        val label = req.customTypeName ?: req.activityType
                        val isScheduled = req.isScheduled

                        SuggestionChip(
                            onClick = { editingRequirement = req },
                            label = { Text(label) },
                            icon = {
                                if (isScheduled) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "Scheduled",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = "Unscheduled",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            colors = SuggestionChipDefaults.suggestionChipColors(
                                containerColor = if (isScheduled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                            )
                        )
                    }

                    if (requirements.isEmpty()) {
                        AssistChip(
                            onClick = { showAddRequirementDialog = true },
                            label = { Text("Add first component") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }

            item {
                Text(
                    text = "Gradebook History",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            if (grades.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No grades added yet. Tap 'Add Grade' to start tracking!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(grades, key = { it.id }) { grade ->
                    var gradeMenuExpanded by remember { mutableStateOf(false) }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = String.format(Locale.US, "Grade: %.2f", grade.value),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = String.format(Locale.US, "Weight: %.2f", grade.weight),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box {
                                IconButton(onClick = { gradeMenuExpanded = true }) {
                                    Icon(
                                        Icons.Default.MoreVert,
                                        contentDescription = "Grade Options",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                DropdownMenu(
                                    expanded = gradeMenuExpanded,
                                    onDismissRequest = { gradeMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Edit Grade…") },
                                        leadingIcon = {
                                            Icon(Icons.Default.Edit, contentDescription = null)
                                        },
                                        onClick = {
                                            gradeMenuExpanded = false
                                            editingGrade = grade
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Remove Grade…",
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.DeleteForever,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            gradeMenuExpanded = false
                                            deleteGradeError = null
                                            gradePendingDelete = grade
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun EditSubjectDialog(
    subject: SubjectEntity,
    onDismiss: () -> Unit,
    onSave: suspend (SubjectEntity) -> OperationResult<SubjectEntity>
) {
    val scope = rememberCoroutineScope()
    var name by remember(subject) { mutableStateOf(subject.name) }
    var colorHex by remember(subject) { mutableStateOf(subject.colorHex) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Edit Subject", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMsg = null
                    },
                    label = { Text("Subject Name") },
                    singleLine = true,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))
                Text("Color", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(SUBJECT_COLOR_OPTIONS) { option ->
                        val isSelected = option.hex.equals(colorHex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(option.color)
                                .border(
                                    width = if (isSelected) 3.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable(enabled = !isSaving) { colorHex = option.hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (errorMsg != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) {
                        errorMsg = "Subject name cannot be empty"
                        return@Button
                    }
                    scope.launch {
                        isSaving = true
                        errorMsg = null
                        val result = onSave(subject.copy(name = trimmed, colorHex = colorHex))
                        isSaving = false
                        when (result) {
                            is OperationResult.Success -> onDismiss()
                            is OperationResult.Failure -> errorMsg = "Could not update subject: ${result.message}"
                            is OperationResult.ScheduleConflict -> errorMsg = result.message
                        }
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isSaving, shape = RoundedCornerShape(12.dp)) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequirementEditorDialog(
    initialRequirement: ActivityRequirementEntity?,
    onDismiss: () -> Unit,
    onSave: suspend (activityType: String, customTypeName: String?) -> OperationResult<*>,
    onDelete: (suspend () -> OperationResult<Unit>)? = null
) {
    val scope = rememberCoroutineScope()
    val standardTypes = listOf("Lecture", "Seminar", "Laboratory", "Practical Work", "Custom")
    val isEditing = initialRequirement != null

    var selectedType by remember(initialRequirement) {
        mutableStateOf(
            when {
                initialRequirement == null -> "Lecture"
                initialRequirement.customTypeName != null ||
                    initialRequirement.activityType.equals("Custom", ignoreCase = true) -> "Custom"
                else -> standardTypes.firstOrNull {
                    it.equals(initialRequirement.activityType, ignoreCase = true)
                } ?: "Custom"
            }
        )
    }
    var customName by remember(initialRequirement) {
        mutableStateOf(
            initialRequirement?.customTypeName
                ?: if (initialRequirement != null && standardTypes.none { it.equals(initialRequirement.activityType, ignoreCase = true) }) {
                    initialRequirement.activityType
                } else ""
        )
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = if (isEditing) "Edit Required Component" else "Add Required Component",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    standardTypes.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            enabled = !isBusy,
                            onClick = {
                                selectedType = type
                                errorMsg = null
                            },
                            label = { Text(type) }
                        )
                    }
                }

                if (selectedType == "Custom") {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = customName,
                        onValueChange = {
                            customName = it
                            errorMsg = null
                        },
                        label = { Text("Custom Activity Name") },
                        placeholder = { Text("e.g. Project / Workshop") },
                        singleLine = true,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (initialRequirement != null && initialRequirement.isScheduled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "This component is currently scheduled on your timetable. Deleting it will also remove its scheduled class.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (errorMsg != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (onDelete != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(
                        onClick = {
                            scope.launch {
                                isBusy = true
                                errorMsg = null
                                val result = onDelete()
                                isBusy = false
                                when (result) {
                                    is OperationResult.Success -> onDismiss()
                                    is OperationResult.Failure -> errorMsg = "Could not delete component: ${result.message}"
                                    is OperationResult.ScheduleConflict -> errorMsg = result.message
                                }
                            }
                        },
                        enabled = !isBusy
                    ) {
                        Icon(
                            Icons.Default.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete Component", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedCustom = if (selectedType == "Custom") customName.trim() else null
                    if (selectedType == "Custom" && trimmedCustom.isNullOrEmpty()) {
                        errorMsg = "Please enter a custom activity name"
                        return@Button
                    }
                    scope.launch {
                        isBusy = true
                        errorMsg = null
                        val result = onSave(selectedType, trimmedCustom)
                        isBusy = false
                        when (result) {
                            is OperationResult.Success -> onDismiss()
                            is OperationResult.Failure -> errorMsg = "Could not save component: ${result.message}"
                            is OperationResult.ScheduleConflict -> errorMsg = result.message
                        }
                    }
                },
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Text(if (isEditing) "Save" else "Add")
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isBusy, shape = RoundedCornerShape(12.dp)) {
                Text("Cancel")
            }
        }
    )
}
