package com.example.sudosleep.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.sudosleep.data.local.entity.ActivityRequirementEntity
import com.example.sudosleep.data.local.entity.GradeEntity
import com.example.sudosleep.data.local.entity.SubjectEntity
import com.example.sudosleep.data.local.pojo.SubjectWithDetails
import com.example.sudosleep.data.remote.dto.SemesterGpaResponseDto
import com.example.sudosleep.data.remote.dto.SemesterResponseDto
import com.example.sudosleep.data.repository.OperationResult
import com.example.sudosleep.data.repository.SubjectGradeSummary
import com.example.sudosleep.data.repository.SudoSleepRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class SubjectViewModel(private val repository: SudoSleepRepository) : ViewModel() {

    val allSubjectsWithDetails: StateFlow<List<SubjectWithDetails>> =
        repository.allSubjectsWithDetails.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val serverSemesterGpa: StateFlow<SemesterGpaResponseDto?> = repository.serverSemesterGpa
    val serverSubjectSummaries: StateFlow<Map<Long, SubjectGradeSummary>> = repository.serverSubjectSummaries
    val activeSemester: StateFlow<SemesterResponseDto?> = repository.activeSemester
    val isSyncing: StateFlow<Boolean> = repository.isSyncing
    val lastSyncError: StateFlow<String?> = repository.lastSyncError

    suspend fun addSubject(
        name: String,
        colorHex: String,
        requirements: List<Pair<String, String?>>
    ): OperationResult<Long> {
        return repository.addSubjectWithRequirements(name, colorHex, requirements)
    }

    suspend fun updateSubject(subject: SubjectEntity): OperationResult<SubjectEntity> {
        return repository.updateSubject(subject)
    }

    suspend fun deleteSubject(subjectId: Long): OperationResult<Unit> {
        val result = repository.deleteSubject(subjectId)
        if (result is OperationResult.Failure) {
            repository.emitNotice("Failed to delete subject: ${result.message}")
        }
        return result
    }

    suspend fun addRequirement(
        subjectId: Long,
        activityType: String,
        customTypeName: String? = null
    ): OperationResult<Long> {
        return repository.addRequirement(subjectId, activityType, customTypeName)
    }

    suspend fun updateRequirement(
        requirementId: Long,
        activityType: String,
        customTypeName: String? = null
    ): OperationResult<ActivityRequirementEntity> {
        return repository.updateRequirement(requirementId, activityType, customTypeName)
    }

    suspend fun deleteRequirement(requirementId: Long): OperationResult<Unit> {
        val result = repository.deleteRequirement(requirementId)
        if (result is OperationResult.Failure) {
            repository.emitNotice("Failed to delete activity: ${result.message}")
        }
        return result
    }

    suspend fun addGrade(subjectId: Long, value: Double, weight: Double): OperationResult<Long> {
        return repository.addGrade(subjectId, value, weight)
    }

    suspend fun updateGrade(
        gradeId: Long,
        subjectId: Long,
        value: Double,
        weight: Double
    ): OperationResult<GradeEntity> {
        return repository.updateGrade(gradeId, subjectId, value, weight)
    }

    suspend fun deleteGrade(gradeId: Long, subjectId: Long? = null): OperationResult<Unit> {
        val result = repository.deleteGrade(gradeId, subjectId)
        if (result is OperationResult.Failure) {
            repository.emitNotice("Failed to delete grade: ${result.message}")
        }
        return result
    }

    fun calculateAverage(subjectId: Long, grades: List<GradeEntity>): Double {
        if (repository.isSignedInMode()) {
            val serverAvg = serverSubjectSummaries.value[subjectId]?.weightedAverage
            if (serverAvg != null) return serverAvg
        }
        return repository.calculateAverage(grades)
    }

    fun calculateAverage(grades: List<GradeEntity>): Double {
        return repository.calculateAverage(grades)
    }

    fun calculateArithmeticAverage(subjectId: Long, grades: List<GradeEntity>): Double {
        if (repository.isSignedInMode()) {
            val serverAvg = serverSubjectSummaries.value[subjectId]?.arithmeticAverage
            if (serverAvg != null) return serverAvg
        }
        return repository.calculateArithmeticAverage(grades)
    }

    fun calculateOverallGpa(): Double {
        return repository.calculateOverallGpa(allSubjectsWithDetails.value)
    }

    fun emitNotice(message: String) {
        repository.emitNotice(message)
    }

    class Factory(private val repository: SudoSleepRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(SubjectViewModel::class.java)) {
                return SubjectViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
