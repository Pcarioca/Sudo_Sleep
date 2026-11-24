package com.example.sudosleep.ui.subject

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.sudosleep.data.local.entity.GradeEntity
import com.example.sudosleep.data.repository.OperationResult
import kotlinx.coroutines.launch
import kotlin.math.round

@Composable
fun AddGradeDialog(
    subjectName: String,
    initialGrade: GradeEntity? = null,
    onDismissRequest: () -> Unit,
    onSaveGrade: suspend (value: Double, weight: Double) -> OperationResult<*>
) {
    val scope = rememberCoroutineScope()
    val isEditing = initialGrade != null

    var gradeValueText by remember(initialGrade) {
        mutableStateOf(initialGrade?.value?.toString() ?: "")
    }
    var gradeWeightText by remember(initialGrade) {
        mutableStateOf(initialGrade?.weight?.toString() ?: "1.0")
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismissRequest() },
        title = {
            Text(
                text = if (isEditing) "Edit Grade for $subjectName" else "Add Grade to $subjectName",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = gradeValueText,
                    onValueChange = {
                        gradeValueText = it
                        errorMsg = null
                    },
                    label = { Text("Grade Value (1.00 - 10.00)") },
                    placeholder = { Text("e.g. 9.5") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = gradeWeightText,
                    onValueChange = {
                        gradeWeightText = it
                        errorMsg = null
                    },
                    label = { Text("Weight (0.01 - 999.99)") },
                    placeholder = { Text("1.0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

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
                    val rawValue = gradeValueText.trim().replace(",", ".").toDoubleOrNull()
                    val rawWeight = gradeWeightText.trim().replace(",", ".").toDoubleOrNull()
                    if (rawValue == null || rawValue < 1.0 || rawValue > 10.0) {
                        errorMsg = "Please enter a valid grade between 1.00 and 10.00"
                        return@Button
                    }
                    if (rawWeight == null || rawWeight <= 0.0 || rawWeight > 999.99) {
                        errorMsg = "Please enter a weight between 0.01 and 999.99"
                        return@Button
                    }
                    val roundedValue = round(rawValue * 100.0) / 100.0
                    val roundedWeight = round(rawWeight * 100.0) / 100.0
                    if (roundedWeight <= 0.0) {
                        errorMsg = "Weight must be greater than 0.00"
                        return@Button
                    }

                    scope.launch {
                        isSaving = true
                        errorMsg = null
                        val result = onSaveGrade(roundedValue, roundedWeight)
                        isSaving = false
                        when (result) {
                            is OperationResult.Success -> onDismissRequest()
                            is OperationResult.Failure -> {
                                errorMsg = "Could not save grade: ${result.message}"
                            }
                            is OperationResult.ScheduleConflict -> {
                                errorMsg = result.message
                            }
                        }
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Text(if (isEditing) "Save Changes" else "Add Grade")
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismissRequest,
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}
