package com.example.sudosleep.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.sudosleep.data.local.entity.AcademicEventEntity
import com.example.sudosleep.data.local.entity.SubjectEntity
import com.example.sudosleep.data.local.entity.TimetableEntryEntity
import com.example.sudosleep.data.local.pojo.AcademicEventWithSubject
import com.example.sudosleep.data.local.pojo.TimetableEntryWithSubject
import com.example.sudosleep.data.local.pojo.UnscheduledRequirementWithSubject
import com.example.sudosleep.data.remote.dto.SemesterResponseDto
import com.example.sudosleep.data.repository.OperationResult
import com.example.sudosleep.data.repository.SudoSleepRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class CalendarViewMode(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month")
}

class TimetableViewModel(private val repository: SudoSleepRepository) : ViewModel() {

    val selectedDay = MutableStateFlow(LocalDate.now().dayOfWeek.value) // 1 = Monday ... 7 = Sunday

    private val _viewMode = MutableStateFlow(CalendarViewMode.DAY)
    val viewMode: StateFlow<CalendarViewMode> = _viewMode.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val entriesForSelectedDay: StateFlow<List<TimetableEntryWithSubject>> =
        selectedDay.flatMapLatest { day ->
            repository.getTimetableEntriesForDay(day)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val allTimetableEntries: StateFlow<List<TimetableEntryWithSubject>> =
        repository.allTimetableEntries.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val allAcademicEvents: StateFlow<List<AcademicEventWithSubject>> =
        repository.allAcademicEvents.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val allSubjects: StateFlow<List<SubjectEntity>> =
        repository.allSubjects.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val unscheduledRequirements: StateFlow<List<UnscheduledRequirementWithSubject>> =
        repository.unscheduledRequirements.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val semesters: StateFlow<List<SemesterResponseDto>> = repository.semesters
    val activeSemester: StateFlow<SemesterResponseDto?> = repository.activeSemester
    val isSyncing: StateFlow<Boolean> = repository.isSyncing
    val hasSyncedOnce: StateFlow<Boolean> = repository.hasSyncedOnce
    val lastSyncError: StateFlow<String?> = repository.lastSyncError
    val syncMessages = repository.syncMessages

    fun refreshFromBackend(
        showSuccessMessage: Boolean = false,
        minIntervalMillis: Long = 0L
    ) {
        viewModelScope.launch {
            repository.syncFromBackend(
                showSuccessMessage = showSuccessMessage,
                minIntervalMillis = minIntervalMillis
            )
        }
    }

    suspend fun selectSemester(semesterId: Long): OperationResult<SemesterResponseDto> {
        return repository.selectSemester(semesterId)
    }

    suspend fun createSemester(
        name: String,
        startDate: String,
        weeksCount: Int
    ): OperationResult<SemesterResponseDto> {
        return repository.createSemester(name, startDate, weeksCount)
    }

    suspend fun updateSemester(
        semesterId: Long,
        name: String,
        startDate: String,
        weeksCount: Int
    ): OperationResult<SemesterResponseDto> {
        return repository.updateSemester(semesterId, name, startDate, weeksCount)
    }

    suspend fun deleteSemester(semesterId: Long): OperationResult<Unit> {
        return repository.deleteSemester(semesterId)
    }

    fun setSelectedDay(day: Int) {
        selectedDay.value = day.coerceIn(1, 7)
    }

    fun setViewMode(mode: CalendarViewMode) {
        _viewMode.value = mode
    }

    suspend fun scheduleRequirement(
        requirement: UnscheduledRequirementWithSubject,
        day: Int,
        startHour: Int,
        duration: Int,
        room: String?,
        teacher: String?,
        notes: String? = null,
        notificationsEnabled: Boolean = true,
        reminderOffsetsCsv: String = "15",
        weekFrom: Int? = null,
        weekTo: Int? = null,
        weekParity: String = "ALL",
        force: Boolean = false
    ): OperationResult<Long> {
        return repository.scheduleRequirement(
            requirementId = requirement.requirement.id,
            subjectId = requirement.subject.id,
            day = day,
            startHour = startHour,
            duration = duration,
            room = room,
            teacher = teacher,
            notes = notes,
            notificationsEnabled = notificationsEnabled,
            reminderOffsetsCsv = reminderOffsetsCsv,
            weekFrom = weekFrom,
            weekTo = weekTo,
            weekParity = weekParity,
            force = force
        )
    }

    suspend fun scheduleQuickActivity(
        existingSubjectId: Long?,
        newSubjectName: String?,
        newSubjectColorHex: String,
        activityType: String,
        customTypeName: String?,
        day: Int,
        startHour: Int,
        duration: Int,
        room: String?,
        teacher: String?,
        notes: String?,
        notificationsEnabled: Boolean,
        reminderOffsetsCsv: String,
        weekFrom: Int? = null,
        weekTo: Int? = null,
        weekParity: String = "ALL",
        force: Boolean = false
    ): OperationResult<Long> {
        return repository.scheduleQuickActivity(
            existingSubjectId = existingSubjectId,
            newSubjectName = newSubjectName,
            newSubjectColorHex = newSubjectColorHex,
            activityType = activityType,
            customTypeName = customTypeName,
            day = day,
            startHour = startHour,
            duration = duration,
            room = room,
            teacher = teacher,
            notes = notes,
            notificationsEnabled = notificationsEnabled,
            reminderOffsetsCsv = reminderOffsetsCsv,
            weekFrom = weekFrom,
            weekTo = weekTo,
            weekParity = weekParity,
            force = force
        )
    }

    suspend fun updateEntry(
        entry: TimetableEntryEntity,
        force: Boolean = false
    ): OperationResult<TimetableEntryEntity> {
        return repository.updateTimetableEntry(entry, force = force)
    }

    suspend fun setEntryCanceledForWeek(
        entryId: Long,
        canceled: Boolean,
        referenceDate: LocalDate = LocalDate.now()
    ): OperationResult<TimetableEntryEntity> {
        val result = repository.setEntryCanceledThisWeek(entryId, canceled, referenceDate)
        if (result is OperationResult.Failure) {
            repository.emitNotice("Could not update weekly cancellation: ${result.message}")
        }
        return result
    }

    suspend fun deleteEntry(entryId: Long): OperationResult<Unit> {
        val result = repository.deleteTimetableEntry(entryId)
        if (result is OperationResult.Failure) {
            repository.emitNotice("Could not remove class: ${result.message}")
        }
        return result
    }

    suspend fun addAcademicEvent(event: AcademicEventEntity): OperationResult<Long> {
        return repository.addAcademicEvent(event)
    }

    suspend fun updateAcademicEvent(event: AcademicEventEntity): OperationResult<AcademicEventEntity> {
        return repository.updateAcademicEvent(event)
    }

    suspend fun deleteAcademicEvent(eventId: Long): OperationResult<Unit> {
        val result = repository.deleteAcademicEvent(eventId)
        if (result is OperationResult.Failure) {
            repository.emitNotice("Could not delete event: ${result.message}")
        }
        return result
    }

    fun emitNotice(message: String) {
        repository.emitNotice(message)
    }

    class Factory(private val repository: SudoSleepRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TimetableViewModel::class.java)) {
                return TimetableViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
