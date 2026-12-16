package com.example.sudosleep.data.repository

import androidx.room.withTransaction
import com.example.sudosleep.data.auth.SessionTokenStore
import com.example.sudosleep.data.local.AppDatabase
import com.example.sudosleep.data.local.entity.AcademicEventEntity
import com.example.sudosleep.data.local.entity.ActivityRequirementEntity
import com.example.sudosleep.data.local.entity.GradeEntity
import com.example.sudosleep.data.local.entity.SubjectEntity
import com.example.sudosleep.data.local.entity.TimetableEntryEntity
import com.example.sudosleep.data.local.pojo.AcademicEventWithSubject
import com.example.sudosleep.data.local.pojo.SubjectWithDetails
import com.example.sudosleep.data.local.pojo.TimetableEntryWithSubject
import com.example.sudosleep.data.local.pojo.UnscheduledRequirementWithSubject
import com.example.sudosleep.data.preferences.AppSessionMode
import com.example.sudosleep.data.remote.AcademicApi
import com.example.sudosleep.data.remote.AcademicMappers
import com.example.sudosleep.data.remote.AcademicMappers.toDisplayWithSubject
import com.example.sudosleep.data.remote.AcademicMappers.toEntity
import com.example.sudosleep.data.remote.ApiErrorParser
import com.example.sudosleep.data.remote.dto.GradeRequestDto
import com.example.sudosleep.data.remote.dto.SemesterGpaResponseDto
import com.example.sudosleep.data.remote.dto.SemesterRequestDto
import com.example.sudosleep.data.remote.dto.SemesterResponseDto
import com.example.sudosleep.data.remote.dto.SubjectRequestDto
import com.example.sudosleep.data.remote.dto.SubjectUpdateRequestDto
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import kotlin.math.round

data class SubjectGradeSummary(
    val gradeCount: Int,
    val arithmeticAverage: Double?,
    val weightedAverage: Double?
)

sealed class OperationResult<out T> {
    data class Success<T>(val data: T) : OperationResult<T>()
    data class ScheduleConflict(
        val conflicts: List<TimetableEntryWithSubject>,
        val message: String
    ) : OperationResult<Nothing>()
    data class Failure(
        val message: String,
        val isNetworkError: Boolean = false
    ) : OperationResult<Nothing>()
}

/**
 * Dual-mode academic data repository:
 * - SIGNED_IN mode (default): The deployed Sudo Sleep backend is the source of truth.
 *   All mutations go to the server first and fail explicitly if they cannot be saved.
 *   Server snapshots are cached in a dedicated isolated account-cache Room DB.
 * - LOCAL_ONLY mode ("Continue without an account"): All reads and writes stay on the
 *   device in the preserved local Room DB ("sudosleep_database") with zero network calls.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SudoSleepRepository(
    private val localDatabase: AppDatabase,
    private val accountCacheDatabase: AppDatabase = localDatabase,
    private val sessionModeFlow: StateFlow<AppSessionMode> = MutableStateFlow(AppSessionMode.LOCAL_ONLY),
    private val academicApi: AcademicApi? = null,
    private val tokenStore: SessionTokenStore? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val syncMutex = Mutex()
    @Volatile
    private var lastSuccessfulSyncMillis: Long = 0L

    private val _hasSyncedOnce = MutableStateFlow(false)
    val hasSyncedOnce: StateFlow<Boolean> = _hasSyncedOnce.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _semesters = MutableStateFlow<List<SemesterResponseDto>>(emptyList())
    val semesters: StateFlow<List<SemesterResponseDto>> = _semesters.asStateFlow()

    private val _activeSemester = MutableStateFlow<SemesterResponseDto?>(null)
    val activeSemester: StateFlow<SemesterResponseDto?> = _activeSemester.asStateFlow()

    private val _serverSemesterGpa = MutableStateFlow<SemesterGpaResponseDto?>(null)
    val serverSemesterGpa: StateFlow<SemesterGpaResponseDto?> = _serverSemesterGpa.asStateFlow()

    private val _serverSubjectSummaries = MutableStateFlow<Map<Long, SubjectGradeSummary>>(emptyMap())
    val serverSubjectSummaries: StateFlow<Map<Long, SubjectGradeSummary>> = _serverSubjectSummaries.asStateFlow()

    private val _syncMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val syncMessages: SharedFlow<String> = _syncMessages.asSharedFlow()

    val allSubjects: Flow<List<SubjectEntity>> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(emptyList())
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.subjectDao().getAllSubjectsFlow()
            AppSessionMode.LOCAL_ONLY -> localDatabase.subjectDao().getAllSubjectsFlow()
        }
    }

    val allSubjectsWithDetails: Flow<List<SubjectWithDetails>> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(emptyList())
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.subjectDao().getAllSubjectsWithDetailsFlow()
            AppSessionMode.LOCAL_ONLY -> localDatabase.subjectDao().getAllSubjectsWithDetailsFlow()
        }
    }

    val allTimetableEntries: Flow<List<TimetableEntryWithSubject>> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(emptyList())
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.timetableDao().getAllEntriesWithSubjectFlow()
            AppSessionMode.LOCAL_ONLY -> localDatabase.timetableDao().getAllEntriesWithSubjectFlow()
        }
    }

    val unscheduledRequirements: Flow<List<UnscheduledRequirementWithSubject>> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(emptyList())
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.requirementDao().getUnscheduledRequirementsWithSubjectFlow()
            AppSessionMode.LOCAL_ONLY -> localDatabase.requirementDao().getUnscheduledRequirementsWithSubjectFlow()
        }
    }

    val allAcademicEvents: Flow<List<AcademicEventWithSubject>> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(emptyList())
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.academicEventDao().getAllEventsWithSubjectFlow()
            AppSessionMode.LOCAL_ONLY -> localDatabase.academicEventDao().getAllEventsWithSubjectFlow()
        }
    }

    fun getSubjectByIdFlow(id: Long): Flow<SubjectEntity?> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(null)
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.subjectDao().getSubjectByIdFlow(id)
            AppSessionMode.LOCAL_ONLY -> localDatabase.subjectDao().getSubjectByIdFlow(id)
        }
    }

    fun getSubjectWithDetailsByIdFlow(id: Long): Flow<SubjectWithDetails?> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(null)
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.subjectDao().getSubjectWithDetailsByIdFlow(id)
            AppSessionMode.LOCAL_ONLY -> localDatabase.subjectDao().getSubjectWithDetailsByIdFlow(id)
        }
    }

    fun getTimetableEntriesForDay(day: Int): Flow<List<TimetableEntryWithSubject>> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(emptyList())
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.timetableDao().getEntriesForDayWithSubjectFlow(day)
            AppSessionMode.LOCAL_ONLY -> localDatabase.timetableDao().getEntriesForDayWithSubjectFlow(day)
        }
    }

    fun getGradesForSubjectFlow(subjectId: Long): Flow<List<GradeEntity>> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(emptyList())
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.gradeDao().getGradesForSubjectFlow(subjectId)
            AppSessionMode.LOCAL_ONLY -> localDatabase.gradeDao().getGradesForSubjectFlow(subjectId)
        }
    }

    fun getAcademicEventsForDateFlow(epochDay: Long): Flow<List<AcademicEventWithSubject>> = sessionModeFlow.flatMapLatest { mode ->
        when (mode) {
            AppSessionMode.SIGNED_OUT -> flowOf(emptyList())
            AppSessionMode.SIGNED_IN -> accountCacheDatabase.academicEventDao().getEventsForDateFlow(epochDay)
            AppSessionMode.LOCAL_ONLY -> localDatabase.academicEventDao().getEventsForDateFlow(epochDay)
        }
    }

    companion object {
        fun computeWeekEpochId(date: LocalDate = LocalDate.now()): Int {
            val weekFields = WeekFields.ISO
            val year = date.get(weekFields.weekBasedYear())
            val week = date.get(weekFields.weekOfWeekBasedYear())
            return year * 100 + week
        }

        fun isCanceledForWeek(
            entry: TimetableEntryEntity,
            referenceDate: LocalDate = LocalDate.now()
        ): Boolean {
            val targetIsoWeek = computeWeekEpochId(referenceDate)
            return entry.isCanceledForIsoWeek(targetIsoWeek)
        }

        fun roundTwoDecimals(value: Double): Double = round(value * 100.0) / 100.0
    }

    fun isSignedInMode(): Boolean = sessionModeFlow.value == AppSessionMode.SIGNED_IN

    fun isLocalOnlyMode(): Boolean = sessionModeFlow.value == AppSessionMode.LOCAL_ONLY

    private fun requireSignedInApi(): Pair<AcademicApi, SessionTokenStore>? {
        if (!isSignedInMode()) return null
        val api = academicApi ?: return null
        val store = tokenStore ?: return null
        if (!store.hasSession()) return null
        return api to store
    }

    // ---- Full Backend Sync & Semesters ----

    suspend fun syncFromBackend(
        showSuccessMessage: Boolean = false,
        minIntervalMillis: Long = 0L
    ): OperationResult<Unit> {
        val (api, store) = requireSignedInApi()
            ?: return OperationResult.Failure("You must be signed in to sync with the server.")

        if (minIntervalMillis > 0L && lastSuccessfulSyncMillis > 0L) {
            val elapsed = System.currentTimeMillis() - lastSuccessfulSyncMillis
            if (elapsed in 0 until minIntervalMillis) {
                return OperationResult.Success(Unit)
            }
        }

        if (!syncMutex.tryLock()) {
            return OperationResult.Success(Unit)
        }

        return withContext(ioDispatcher) {
            _isSyncing.value = true
            try {
                val semester = resolveAndSyncSemesters(api, store)
                pullSemesterSnapshot(api, semester.id)
                _lastSyncError.value = null
                _hasSyncedOnce.value = true
                lastSuccessfulSyncMillis = System.currentTimeMillis()
                if (showSuccessMessage) {
                    _syncMessages.tryEmit("Schedule synced with server ✨")
                }
                OperationResult.Success(Unit)
            } catch (ex: HttpException) {
                if (ex.code() == 404) {
                    try {
                        val freshSemester = fetchOrCreateDefaultSemester(api, store)
                        pullSemesterSnapshot(api, freshSemester.id)
                        _lastSyncError.value = null
                        _hasSyncedOnce.value = true
                        lastSuccessfulSyncMillis = System.currentTimeMillis()
                        if (showSuccessMessage) {
                            _syncMessages.tryEmit("Schedule synced with server ✨")
                        }
                        return@withContext OperationResult.Success(Unit)
                    } catch (retryEx: Throwable) {
                        val parsed = ApiErrorParser.parseDetailed(retryEx)
                        if (!parsed.isUnauthorized) {
                            _lastSyncError.value = parsed.message
                            _syncMessages.tryEmit("Sync failed: ${parsed.message}")
                        }
                        return@withContext OperationResult.Failure(parsed.message, parsed.isNetworkError)
                    }
                }
                val parsed = ApiErrorParser.parseDetailed(ex)
                if (!parsed.isUnauthorized) {
                    _lastSyncError.value = parsed.message
                    _syncMessages.tryEmit("Sync failed: ${parsed.message}")
                }
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                if (!parsed.isUnauthorized) {
                    _lastSyncError.value = parsed.message
                    _syncMessages.tryEmit("Could not reach server: ${parsed.message}")
                }
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            } finally {
                _isSyncing.value = false
                syncMutex.unlock()
            }
        }
    }

    suspend fun selectSemester(semesterId: Long): OperationResult<SemesterResponseDto> {
        val (api, store) = requireSignedInApi()
            ?: return OperationResult.Failure("Semesters require a signed-in account.")

        return withContext(ioDispatcher) {
            _isSyncing.value = true
            try {
                val semester = api.getSemester(semesterId)
                store.updateActiveSemesterId(semester.id)
                _activeSemester.value = semester
                // Clear previous semester cache before loading new semester to avoid stale flash
                accountCacheDatabase.clearAllTables()
                pullSemesterSnapshot(api, semester.id)
                val all = runCatching { api.getMySemesters() }.getOrNull()
                if (all != null) _semesters.value = all
                _lastSyncError.value = null
                _hasSyncedOnce.value = true
                _syncMessages.tryEmit("Switched to ${semester.name}")
                OperationResult.Success(semester)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                if (!parsed.isUnauthorized) {
                    _syncMessages.tryEmit("Could not switch semester: ${parsed.message}")
                }
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    suspend fun createSemester(
        name: String,
        startDate: String,
        weeksCount: Int
    ): OperationResult<SemesterResponseDto> {
        val (api, store) = requireSignedInApi()
            ?: return OperationResult.Failure("Semesters require a signed-in account.")

        return withContext(ioDispatcher) {
            try {
                val created = api.createMySemester(
                    SemesterRequestDto(
                        name = name.trim(),
                        startDate = startDate.trim(),
                        weeksCount = weeksCount
                    )
                )
                store.updateActiveSemesterId(created.id)
                _activeSemester.value = created
                _semesters.value = runCatching { api.getMySemesters() }.getOrDefault(listOf(created))
                accountCacheDatabase.clearAllTables()
                pullSemesterSnapshot(api, created.id)
                _lastSyncError.value = null
                _hasSyncedOnce.value = true
                _syncMessages.tryEmit("Created semester \"${created.name}\"")
                OperationResult.Success(created)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }
    }

    suspend fun updateSemester(
        semesterId: Long,
        name: String,
        startDate: String,
        weeksCount: Int
    ): OperationResult<SemesterResponseDto> {
        val (api, _) = requireSignedInApi()
            ?: return OperationResult.Failure("Semesters require a signed-in account.")

        return withContext(ioDispatcher) {
            try {
                val updated = api.updateSemester(
                    id = semesterId,
                    request = SemesterRequestDto(
                        name = name.trim(),
                        startDate = startDate.trim(),
                        weeksCount = weeksCount
                    )
                )
                if (_activeSemester.value?.id == updated.id) {
                    _activeSemester.value = updated
                }
                _semesters.value = runCatching { api.getMySemesters() }
                    .getOrDefault(_semesters.value.map { if (it.id == updated.id) updated else it })
                _syncMessages.tryEmit("Updated semester \"${updated.name}\"")
                OperationResult.Success(updated)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }
    }

    suspend fun deleteSemester(semesterId: Long): OperationResult<Unit> {
        val (api, store) = requireSignedInApi()
            ?: return OperationResult.Failure("Semesters require a signed-in account.")

        return withContext(ioDispatcher) {
            try {
                val response = api.deleteSemester(semesterId)
                if (!response.isSuccessful && response.code() != 404) {
                    return@withContext OperationResult.Failure(
                        "Failed to delete semester (HTTP ${response.code()})."
                    )
                }
                val wasActive = _activeSemester.value?.id == semesterId || store.getActiveSemesterId() == semesterId
                val remaining = api.getMySemesters()
                if (wasActive) {
                    val nextSemester = remaining.firstOrNull() ?: createDefaultSemesterOnServer(api)
                    store.updateActiveSemesterId(nextSemester.id)
                    _activeSemester.value = nextSemester
                    _semesters.value = if (remaining.isEmpty()) listOf(nextSemester) else remaining
                    accountCacheDatabase.clearAllTables()
                    pullSemesterSnapshot(api, nextSemester.id)
                } else {
                    _semesters.value = remaining
                }
                _syncMessages.tryEmit("Semester deleted")
                OperationResult.Success(Unit)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }
    }

    private suspend fun resolveAndSyncSemesters(
        api: AcademicApi,
        store: SessionTokenStore
    ): SemesterResponseDto {
        val existing = api.getMySemesters()
        if (existing.isEmpty()) {
            val created = createDefaultSemesterOnServer(api)
            store.updateActiveSemesterId(created.id)
            _semesters.value = listOf(created)
            _activeSemester.value = created
            return created
        }
        val storedId = store.getActiveSemesterId()
        val chosen = existing.firstOrNull { it.id == storedId } ?: existing.first()
        store.updateActiveSemesterId(chosen.id)
        _semesters.value = existing
        _activeSemester.value = chosen
        return chosen
    }

    private suspend fun fetchOrCreateDefaultSemester(
        api: AcademicApi,
        store: SessionTokenStore
    ): SemesterResponseDto {
        val existing = api.getMySemesters()
        val chosen = existing.firstOrNull() ?: createDefaultSemesterOnServer(api)
        store.updateActiveSemesterId(chosen.id)
        _semesters.value = if (existing.isEmpty()) listOf(chosen) else existing
        _activeSemester.value = chosen
        return chosen
    }

    private suspend fun createDefaultSemesterOnServer(api: AcademicApi): SemesterResponseDto {
        val today = LocalDate.now()
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return api.createMySemester(
            SemesterRequestDto(
                name = "${today.year} Semester",
                startDate = monday.toString(),
                weeksCount = 14
            )
        )
    }

    private suspend fun resolveActiveSemesterId(api: AcademicApi, store: SessionTokenStore): Long {
        val cached = store.getActiveSemesterId()
        if (cached != null && cached > 0L) return cached
        return resolveAndSyncSemesters(api, store).id
    }

    private suspend fun pullSemesterSnapshot(api: AcademicApi, semesterId: Long) {
        val currentIsoWeek = computeWeekEpochId()
        val (remoteSubjects, remoteTimetable, remoteEvents, remoteGpa) = coroutineScope {
            val subjectsDeferred = async { api.getSubjects(semesterId) }
            val timetableDeferred = async { api.getTimetable(semesterId) }
            val eventsDeferred = async { api.getEvents(semesterId) }
            val gpaDeferred = async { runCatching { api.getSemesterGpa(semesterId) }.getOrNull() }
            Quadruple(
                subjectsDeferred.await(),
                timetableDeferred.await(),
                eventsDeferred.await(),
                gpaDeferred.await()
            )
        }

        val remoteGrades = coroutineScope {
            remoteSubjects
                .filter { it.gradeCount > 0 }
                .map { subject -> async { api.getGrades(subject.id) } }
                .awaitAll()
                .flatten()
        }

        val subjectEntities = remoteSubjects.map { it.toEntity() }
        val requirementEntities = remoteSubjects.flatMap { subject ->
            subject.requirements.map { it.toEntity() }
        }
        val gradeEntities = remoteGrades.map { it.toEntity() }
        val timetableEntities = remoteTimetable.map { it.toEntity(currentIsoWeek) }
        val eventEntities = remoteEvents.map { it.toEntity() }

        val summaryMap = remoteSubjects.associate { subject ->
            subject.id to SubjectGradeSummary(
                gradeCount = subject.gradeCount,
                arithmeticAverage = subject.arithmeticAverage,
                weightedAverage = subject.weightedAverage
            )
        }

        accountCacheDatabase.withTransaction {
            accountCacheDatabase.academicEventDao().deleteAll()
            accountCacheDatabase.timetableDao().deleteAll()
            accountCacheDatabase.gradeDao().deleteAll()
            accountCacheDatabase.requirementDao().deleteAll()
            accountCacheDatabase.subjectDao().deleteAll()

            if (subjectEntities.isNotEmpty()) accountCacheDatabase.subjectDao().insertAll(subjectEntities)
            if (requirementEntities.isNotEmpty()) accountCacheDatabase.requirementDao().insertAll(requirementEntities)
            if (gradeEntities.isNotEmpty()) accountCacheDatabase.gradeDao().insertAll(gradeEntities)
            if (timetableEntities.isNotEmpty()) accountCacheDatabase.timetableDao().insertAll(timetableEntities)
            if (eventEntities.isNotEmpty()) accountCacheDatabase.academicEventDao().insertAll(eventEntities)
        }

        _serverSubjectSummaries.value = summaryMap
        _serverSemesterGpa.value = remoteGpa
    }

    private suspend fun refreshGradeSummariesFromServer(api: AcademicApi, store: SessionTokenStore, subjectId: Long) {
        val summary = runCatching { api.getGradeSummary(subjectId) }.getOrNull()
        if (summary != null) {
            _serverSubjectSummaries.value = _serverSubjectSummaries.value.toMutableMap().apply {
                put(
                    subjectId,
                    SubjectGradeSummary(
                        gradeCount = summary.gradeCount,
                        arithmeticAverage = summary.arithmeticAverage,
                        weightedAverage = summary.weightedAverage
                    )
                )
            }
        }
        val semesterId = store.getActiveSemesterId()
        if (semesterId != null && semesterId > 0L) {
            runCatching { api.getSemesterGpa(semesterId) }.getOrNull()?.let {
                _serverSemesterGpa.value = it
            }
        }
    }

    // ---- Subjects ----

    suspend fun addSubjectWithRequirements(
        name: String,
        colorHex: String,
        requirements: List<Pair<String, String?>>
    ): OperationResult<Long> = withContext(ioDispatcher) {
        val trimmedName = name.trim()
        val normalizedColor = AcademicMappers.normalizeColorHex(colorHex)

        if (isSignedInMode()) {
            val (api, store) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val semesterId = resolveActiveSemesterId(api, store)
                val reqDtos = requirements.map { (type, customName) ->
                    AcademicMappers.toBackendActivityRequirement(type, customName)
                }
                val created = api.createSubject(
                    semesterId = semesterId,
                    request = SubjectRequestDto(
                        name = trimmedName,
                        colorHex = normalizedColor,
                        requirements = reqDtos
                    )
                )
                accountCacheDatabase.withTransaction {
                    accountCacheDatabase.subjectDao().insertSubject(created.toEntity())
                    if (created.requirements.isNotEmpty()) {
                        accountCacheDatabase.requirementDao().insertAll(created.requirements.map { it.toEntity() })
                    }
                }
                _serverSubjectSummaries.value = _serverSubjectSummaries.value + (
                    created.id to SubjectGradeSummary(
                        gradeCount = created.gradeCount,
                        arithmeticAverage = created.arithmeticAverage,
                        weightedAverage = created.weightedAverage
                    )
                )
                OperationResult.Success(created.id)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        // Local-Only mode
        val subjectId = localDatabase.subjectDao().insertSubject(
            SubjectEntity(name = trimmedName, colorHex = normalizedColor)
        )
        for ((type, customName) in requirements) {
            localDatabase.requirementDao().insertRequirement(
                ActivityRequirementEntity(
                    subjectId = subjectId,
                    activityType = type,
                    customTypeName = customName,
                    isScheduled = false
                )
            )
        }
        OperationResult.Success(subjectId)
    }

    suspend fun updateSubject(subject: SubjectEntity): OperationResult<SubjectEntity> = withContext(ioDispatcher) {
        val normalized = subject.copy(
            name = subject.name.trim(),
            colorHex = AcademicMappers.normalizeColorHex(subject.colorHex)
        )

        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val updated = api.updateSubject(
                    id = normalized.id,
                    request = SubjectUpdateRequestDto(
                        name = normalized.name,
                        colorHex = normalized.colorHex
                    )
                )
                val entity = updated.toEntity()
                accountCacheDatabase.subjectDao().insertSubject(entity)
                OperationResult.Success(entity)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        localDatabase.subjectDao().updateSubject(normalized)
        OperationResult.Success(normalized)
    }

    suspend fun deleteSubject(subjectId: Long): OperationResult<Unit> = withContext(ioDispatcher) {
        if (isSignedInMode()) {
            val (api, store) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val response = api.deleteSubject(subjectId)
                if (!response.isSuccessful && response.code() != 404) {
                    return@withContext OperationResult.Failure(
                        "Failed to delete subject on server (HTTP ${response.code()})."
                    )
                }
                accountCacheDatabase.subjectDao().deleteSubjectById(subjectId)
                _serverSubjectSummaries.value = _serverSubjectSummaries.value - subjectId
                store.getActiveSemesterId()?.let { semId ->
                    runCatching { api.getSemesterGpa(semId) }.getOrNull()?.let {
                        _serverSemesterGpa.value = it
                    }
                }
                OperationResult.Success(Unit)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        localDatabase.subjectDao().deleteSubjectById(subjectId)
        OperationResult.Success(Unit)
    }

    // ---- Activity Requirements ----

    suspend fun addRequirement(
        subjectId: Long,
        activityType: String,
        customTypeName: String? = null
    ): OperationResult<Long> = withContext(ioDispatcher) {
        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val created = api.addRequirement(
                    subjectId = subjectId,
                    request = AcademicMappers.toBackendActivityRequirement(activityType, customTypeName)
                )
                accountCacheDatabase.requirementDao().insertRequirement(created.toEntity())
                OperationResult.Success(created.id)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        val id = localDatabase.requirementDao().insertRequirement(
            ActivityRequirementEntity(
                subjectId = subjectId,
                activityType = activityType,
                customTypeName = customTypeName,
                isScheduled = false
            )
        )
        OperationResult.Success(id)
    }

    suspend fun updateRequirement(
        requirementId: Long,
        activityType: String,
        customTypeName: String? = null
    ): OperationResult<ActivityRequirementEntity> = withContext(ioDispatcher) {
        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val updated = api.updateRequirement(
                    id = requirementId,
                    request = AcademicMappers.toBackendActivityRequirement(activityType, customTypeName)
                )
                val entity = updated.toEntity()
                accountCacheDatabase.requirementDao().insertRequirement(entity)
                OperationResult.Success(entity)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        val existing = localDatabase.requirementDao().getRequirementById(requirementId)
            ?: return@withContext OperationResult.Failure("Activity requirement not found.")
        val updated = existing.copy(
            activityType = activityType,
            customTypeName = customTypeName
        )
        localDatabase.requirementDao().updateRequirement(updated)
        OperationResult.Success(updated)
    }

    suspend fun deleteRequirement(requirementId: Long): OperationResult<Unit> = withContext(ioDispatcher) {
        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val response = api.deleteRequirement(requirementId)
                if (!response.isSuccessful && response.code() != 404) {
                    return@withContext OperationResult.Failure(
                        "Failed to delete activity on server (HTTP ${response.code()})."
                    )
                }
                accountCacheDatabase.requirementDao().getRequirementById(requirementId)?.let {
                    accountCacheDatabase.requirementDao().deleteRequirement(it)
                }
                OperationResult.Success(Unit)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        localDatabase.requirementDao().getRequirementById(requirementId)?.let {
            localDatabase.requirementDao().deleteRequirement(it)
        }
        OperationResult.Success(Unit)
    }

    // ---- Timetable Entries, Conflict Preview & Per-Week Cancellations ----

    suspend fun checkTimetableConflicts(
        day: Int,
        startHour: Int,
        duration: Int,
        weekFrom: Int? = null,
        weekTo: Int? = null,
        weekParity: String = "ALL",
        ignoreEntryId: Long? = null,
        referenceDate: LocalDate = LocalDate.now()
    ): OperationResult<List<TimetableEntryWithSubject>> = withContext(ioDispatcher) {
        val currentIsoWeek = computeWeekEpochId(referenceDate)

        if (isSignedInMode()) {
            val (api, store) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val semesterId = resolveActiveSemesterId(api, store)
                val conflicts = api.checkTimetableConflicts(
                    semesterId = semesterId,
                    request = AcademicMappers.toBackendTimetableRequest(
                        day = day,
                        startHour = startHour,
                        duration = duration,
                        room = null,
                        teacher = null,
                        notes = null,
                        notificationsEnabled = true,
                        reminderOffsetsCsv = "15",
                        weekFrom = weekFrom,
                        weekTo = weekTo,
                        weekParity = weekParity
                    ),
                    excludeEntryId = ignoreEntryId?.takeIf { it > 0L },
                    isoYearWeek = currentIsoWeek
                )
                OperationResult.Success(conflicts.map { it.toDisplayWithSubject(currentIsoWeek) })
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        // Local-Only mode overlap detection (week-range & parity aware)
        val entries = localDatabase.timetableDao().getEntriesForDayWithSubjectFlow(day).first()
        val newStart = startHour
        val newEnd = startHour + duration
        val resolvedFrom = weekFrom ?: 1
        val resolvedTo = weekTo ?: 14
        val normalizedParity = AcademicMappers.normalizeWeekParity(weekParity)

        val overlapping = entries.filter { item ->
            if (ignoreEntryId != null && item.entry.id == ignoreEntryId) return@filter false
            if (item.entry.isCanceledForIsoWeek(currentIsoWeek)) return@filter false
            val existingStart = item.entry.startHour
            val existingEnd = item.entry.startHour + item.entry.duration
            val timeOverlap = newStart < existingEnd && newEnd > existingStart
            if (!timeOverlap) return@filter false

            val existingFrom = item.entry.weekFrom ?: 1
            val existingTo = item.entry.weekTo ?: 14
            val existingParity = AcademicMappers.normalizeWeekParity(item.entry.weekParity)
            weeksOverlap(resolvedFrom, resolvedTo, normalizedParity, existingFrom, existingTo, existingParity)
        }
        OperationResult.Success(overlapping)
    }

    suspend fun checkOverlapConflict(
        day: Int,
        startHour: Int,
        duration: Int,
        ignoreEntryId: Long = 0L
    ): TimetableEntryWithSubject? {
        return when (
            val result = checkTimetableConflicts(
                day = day,
                startHour = startHour,
                duration = duration,
                ignoreEntryId = ignoreEntryId.takeIf { it > 0L }
            )
        ) {
            is OperationResult.Success -> result.data.firstOrNull()
            else -> null
        }
    }

    suspend fun scheduleRequirement(
        requirementId: Long,
        subjectId: Long,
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
    ): OperationResult<Long> = withContext(ioDispatcher) {
        val currentIsoWeek = computeWeekEpochId()

        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val created = api.createTimetableEntry(
                    requirementId = requirementId,
                    force = force,
                    request = AcademicMappers.toBackendTimetableRequest(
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
                        weekParity = weekParity
                    )
                )
                accountCacheDatabase.withTransaction {
                    accountCacheDatabase.timetableDao().insertEntry(created.toEntity(currentIsoWeek))
                    accountCacheDatabase.requirementDao().updateScheduledStatus(requirementId, true)
                }
                OperationResult.Success(created.id)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                if (parsed.statusCode == 409 && parsed.conflicts.isNotEmpty()) {
                    OperationResult.ScheduleConflict(
                        conflicts = parsed.conflicts.map { it.toDisplayWithSubject(currentIsoWeek) },
                        message = parsed.message
                    )
                } else {
                    OperationResult.Failure(parsed.message, parsed.isNetworkError)
                }
            }
        }

        // Local-Only mode
        if (!force) {
            val conflictsRes = checkTimetableConflicts(
                day = day,
                startHour = startHour,
                duration = duration,
                weekFrom = weekFrom,
                weekTo = weekTo,
                weekParity = weekParity
            )
            if (conflictsRes is OperationResult.Success && conflictsRes.data.isNotEmpty()) {
                return@withContext OperationResult.ScheduleConflict(
                    conflicts = conflictsRes.data,
                    message = "This activity overlaps with an existing class."
                )
            }
        }

        val entry = TimetableEntryEntity(
            subjectId = subjectId,
            requirementId = requirementId,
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
            weekParity = AcademicMappers.normalizeWeekParity(weekParity)
        )
        val entryId = localDatabase.timetableDao().insertEntry(entry)
        localDatabase.requirementDao().updateScheduledStatus(requirementId, true)
        OperationResult.Success(entryId)
    }

    /**
     * Direct Tap-to-Add quick scheduling:
     * In signed-in mode, previews conflicts BEFORE creating any subject/requirement so a
     * cancelled conflict never leaves orphan records on the server.
     */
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
    ): OperationResult<Long> = withContext(ioDispatcher) {
        val resolvedName = newSubjectName?.trim()?.takeIf { it.isNotEmpty() } ?: "Quick Activity"
        val normalizedColor = AcademicMappers.normalizeColorHex(newSubjectColorHex)
        val currentIsoWeek = computeWeekEpochId()

        if (!force) {
            when (
                val preview = checkTimetableConflicts(
                    day = day,
                    startHour = startHour,
                    duration = duration,
                    weekFrom = weekFrom,
                    weekTo = weekTo,
                    weekParity = weekParity
                )
            ) {
                is OperationResult.Failure -> return@withContext preview
                is OperationResult.Success -> {
                    if (preview.data.isNotEmpty()) {
                        return@withContext OperationResult.ScheduleConflict(
                            conflicts = preview.data,
                            message = "This activity overlaps with an existing class."
                        )
                    }
                }
                is OperationResult.ScheduleConflict -> return@withContext preview
            }
        }

        if (isSignedInMode()) {
            val (api, store) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")

            val matchedExistingSubjectId = existingSubjectId
                ?: accountCacheDatabase.subjectDao().getAllSubjectsFlow().first()
                    .firstOrNull { it.name.equals(resolvedName, ignoreCase = true) }
                    ?.id

            var createdNewSubjectId: Long? = null
            var createdNewReqId: Long? = null

            return@withContext try {
                val reqDto = AcademicMappers.toBackendActivityRequirement(activityType, customTypeName)
                val targetRequirementId: Long

                if (matchedExistingSubjectId == null) {
                    val semesterId = resolveActiveSemesterId(api, store)
                    val createdSubject = api.createSubject(
                        semesterId = semesterId,
                        request = SubjectRequestDto(
                            name = resolvedName,
                            colorHex = normalizedColor,
                            requirements = listOf(reqDto)
                        )
                    )
                    createdNewSubjectId = createdSubject.id
                    targetRequirementId = createdSubject.requirements.first().id
                    accountCacheDatabase.withTransaction {
                        accountCacheDatabase.subjectDao().insertSubject(createdSubject.toEntity())
                        if (createdSubject.requirements.isNotEmpty()) {
                            accountCacheDatabase.requirementDao().insertAll(createdSubject.requirements.map { it.toEntity() })
                        }
                    }
                } else {
                    val createdReq = api.addRequirement(matchedExistingSubjectId, reqDto)
                    createdNewReqId = createdReq.id
                    accountCacheDatabase.requirementDao().insertRequirement(createdReq.toEntity())
                    targetRequirementId = createdReq.id
                }

                val createdEntry = api.createTimetableEntry(
                    requirementId = targetRequirementId,
                    force = force,
                    request = AcademicMappers.toBackendTimetableRequest(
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
                        weekParity = weekParity
                    )
                )
                accountCacheDatabase.withTransaction {
                    accountCacheDatabase.timetableDao().insertEntry(createdEntry.toEntity(currentIsoWeek))
                    accountCacheDatabase.requirementDao().updateScheduledStatus(targetRequirementId, true)
                }
                OperationResult.Success(createdEntry.id)
            } catch (ex: Throwable) {
                // Clean up newly created parent if timetable entry creation itself failed (e.g., 409 race)
                if (createdNewSubjectId != null) {
                    runCatching {
                        api.deleteSubject(createdNewSubjectId)
                        accountCacheDatabase.subjectDao().deleteSubjectById(createdNewSubjectId)
                    }
                } else if (createdNewReqId != null) {
                    runCatching {
                        api.deleteRequirement(createdNewReqId)
                        accountCacheDatabase.requirementDao().getRequirementById(createdNewReqId)?.let {
                            accountCacheDatabase.requirementDao().deleteRequirement(it)
                        }
                    }
                }

                val parsed = ApiErrorParser.parseDetailed(ex)
                if (parsed.statusCode == 409 && parsed.conflicts.isNotEmpty()) {
                    OperationResult.ScheduleConflict(
                        conflicts = parsed.conflicts.map { it.toDisplayWithSubject(currentIsoWeek) },
                        message = parsed.message
                    )
                } else {
                    OperationResult.Failure(parsed.message, parsed.isNetworkError)
                }
            }
        }

        // Local-Only mode
        val matchedExistingSubjectId = existingSubjectId
            ?: localDatabase.subjectDao().getAllSubjectsFlow().first()
                .firstOrNull { it.name.equals(resolvedName, ignoreCase = true) }
                ?.id

        val targetSubjectId = matchedExistingSubjectId ?: localDatabase.subjectDao().insertSubject(
            SubjectEntity(
                name = resolvedName,
                colorHex = normalizedColor
            )
        )
        val reqId = localDatabase.requirementDao().insertRequirement(
            ActivityRequirementEntity(
                subjectId = targetSubjectId,
                activityType = activityType,
                customTypeName = customTypeName,
                isScheduled = true
            )
        )
        val entryId = localDatabase.timetableDao().insertEntry(
            TimetableEntryEntity(
                subjectId = targetSubjectId,
                requirementId = reqId,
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
                weekParity = AcademicMappers.normalizeWeekParity(weekParity)
            )
        )
        OperationResult.Success(entryId)
    }

    suspend fun updateTimetableEntry(
        entry: TimetableEntryEntity,
        force: Boolean = false
    ): OperationResult<TimetableEntryEntity> = withContext(ioDispatcher) {
        val currentIsoWeek = computeWeekEpochId()

        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val updated = api.updateTimetableEntry(
                    id = entry.id,
                    force = force,
                    request = AcademicMappers.toBackendTimetableRequest(
                        day = entry.day,
                        startHour = entry.startHour,
                        duration = entry.duration,
                        room = entry.room,
                        teacher = entry.teacher,
                        notes = entry.notes,
                        notificationsEnabled = entry.notificationsEnabled,
                        reminderOffsetsCsv = entry.reminderOffsetsCsv,
                        weekFrom = entry.weekFrom,
                        weekTo = entry.weekTo,
                        weekParity = entry.weekParity
                    )
                )
                val entity = updated.toEntity(currentIsoWeek)
                accountCacheDatabase.timetableDao().insertEntry(entity)
                OperationResult.Success(entity)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                if (parsed.statusCode == 409 && parsed.conflicts.isNotEmpty()) {
                    OperationResult.ScheduleConflict(
                        conflicts = parsed.conflicts.map { it.toDisplayWithSubject(currentIsoWeek) },
                        message = parsed.message
                    )
                } else {
                    OperationResult.Failure(parsed.message, parsed.isNetworkError)
                }
            }
        }

        // Local-Only mode
        if (!force) {
            val conflictsRes = checkTimetableConflicts(
                day = entry.day,
                startHour = entry.startHour,
                duration = entry.duration,
                weekFrom = entry.weekFrom,
                weekTo = entry.weekTo,
                weekParity = entry.weekParity,
                ignoreEntryId = entry.id
            )
            if (conflictsRes is OperationResult.Success && conflictsRes.data.isNotEmpty()) {
                return@withContext OperationResult.ScheduleConflict(
                    conflicts = conflictsRes.data,
                    message = "This activity overlaps with an existing class."
                )
            }
        }
        localDatabase.timetableDao().updateEntry(entry)
        OperationResult.Success(entry)
    }

    suspend fun setEntryCanceledThisWeek(
        entryId: Long,
        canceled: Boolean,
        referenceDate: LocalDate = LocalDate.now()
    ): OperationResult<TimetableEntryEntity> = withContext(ioDispatcher) {
        val isoYearWeek = computeWeekEpochId(referenceDate)

        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val updated = if (canceled) {
                    api.cancelTimetableEntryForWeek(entryId, isoYearWeek)
                } else {
                    api.uncancelTimetableEntryForWeek(entryId, isoYearWeek)
                }
                val entity = updated.toEntity(computeWeekEpochId())
                accountCacheDatabase.timetableDao().insertEntry(entity)
                OperationResult.Success(entity)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        val entry = localDatabase.timetableDao().getEntryById(entryId)
            ?: return@withContext OperationResult.Failure("Timetable entry not found.")
        val updated = entry.withCanceledIsoWeek(isoYearWeek, canceled)
        localDatabase.timetableDao().updateEntry(updated)
        OperationResult.Success(updated)
    }

    suspend fun deleteTimetableEntry(entryId: Long): OperationResult<Unit> = withContext(ioDispatcher) {
        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val response = api.deleteTimetableEntry(entryId)
                if (!response.isSuccessful && response.code() != 404) {
                    return@withContext OperationResult.Failure(
                        "Failed to delete class on server (HTTP ${response.code()})."
                    )
                }
                val entry = accountCacheDatabase.timetableDao().getEntryById(entryId)
                if (entry != null) {
                    accountCacheDatabase.timetableDao().deleteEntry(entry)
                    val remaining = accountCacheDatabase.timetableDao().getEntriesForRequirement(entry.requirementId)
                    if (remaining.isEmpty()) {
                        accountCacheDatabase.requirementDao().updateScheduledStatus(entry.requirementId, false)
                    }
                }
                OperationResult.Success(Unit)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        val entry = localDatabase.timetableDao().getEntryById(entryId)
        if (entry != null) {
            localDatabase.timetableDao().deleteEntry(entry)
            val remaining = localDatabase.timetableDao().getEntriesForRequirement(entry.requirementId)
            if (remaining.isEmpty()) {
                localDatabase.requirementDao().updateScheduledStatus(entry.requirementId, false)
            }
        }
        OperationResult.Success(Unit)
    }

    // ---- Academic Events (Exams, Midterms, Deadlines) ----

    suspend fun addAcademicEvent(event: AcademicEventEntity): OperationResult<Long> = withContext(ioDispatcher) {
        if (isSignedInMode()) {
            val (api, store) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val semesterId = resolveActiveSemesterId(api, store)
                val created = api.createEvent(
                    semesterId = semesterId,
                    request = AcademicMappers.toBackendEventRequest(event)
                )
                accountCacheDatabase.academicEventDao().insertEvent(created.toEntity())
                OperationResult.Success(created.id)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        val id = localDatabase.academicEventDao().insertEvent(event)
        OperationResult.Success(id)
    }

    suspend fun updateAcademicEvent(event: AcademicEventEntity): OperationResult<AcademicEventEntity> =
        withContext(ioDispatcher) {
            if (isSignedInMode()) {
                val (api, _) = requireSignedInApi()
                    ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
                return@withContext try {
                    val updated = api.updateEvent(
                        id = event.id,
                        request = AcademicMappers.toBackendEventRequest(event)
                    )
                    val entity = updated.toEntity()
                    accountCacheDatabase.academicEventDao().insertEvent(entity)
                    OperationResult.Success(entity)
                } catch (ex: Throwable) {
                    val parsed = ApiErrorParser.parseDetailed(ex)
                    OperationResult.Failure(parsed.message, parsed.isNetworkError)
                }
            }

            localDatabase.academicEventDao().updateEvent(event)
            OperationResult.Success(event)
        }

    suspend fun deleteAcademicEvent(eventId: Long): OperationResult<Unit> = withContext(ioDispatcher) {
        if (isSignedInMode()) {
            val (api, _) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                val response = api.deleteEvent(eventId)
                if (!response.isSuccessful && response.code() != 404) {
                    return@withContext OperationResult.Failure(
                        "Failed to delete event on server (HTTP ${response.code()})."
                    )
                }
                accountCacheDatabase.academicEventDao().deleteEventById(eventId)
                OperationResult.Success(Unit)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        localDatabase.academicEventDao().deleteEventById(eventId)
        OperationResult.Success(Unit)
    }

    // ---- Grades & Averages ----

    suspend fun addGrade(subjectId: Long, value: Double, weight: Double): OperationResult<Long> =
        withContext(ioDispatcher) {
            val safeScore = roundTwoDecimals(value.coerceIn(1.0, 10.0))
            val safeWeight = roundTwoDecimals(if (weight > 0.0) weight.coerceAtMost(999.99) else 1.0)

            if (isSignedInMode()) {
                val (api, store) = requireSignedInApi()
                    ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
                return@withContext try {
                    val created = api.addGrade(
                        subjectId = subjectId,
                        request = GradeRequestDto(score = safeScore, weight = safeWeight)
                    )
                    accountCacheDatabase.gradeDao().insertGrade(created.toEntity())
                    refreshGradeSummariesFromServer(api, store, subjectId)
                    OperationResult.Success(created.id)
                } catch (ex: Throwable) {
                    val parsed = ApiErrorParser.parseDetailed(ex)
                    OperationResult.Failure(parsed.message, parsed.isNetworkError)
                }
            }

            val id = localDatabase.gradeDao().insertGrade(
                GradeEntity(
                    subjectId = subjectId,
                    value = safeScore,
                    weight = safeWeight
                )
            )
            OperationResult.Success(id)
        }

    suspend fun updateGrade(
        gradeId: Long,
        subjectId: Long,
        value: Double,
        weight: Double
    ): OperationResult<GradeEntity> = withContext(ioDispatcher) {
        val safeScore = roundTwoDecimals(value.coerceIn(1.0, 10.0))
        val safeWeight = roundTwoDecimals(if (weight > 0.0) weight.coerceAtMost(999.99) else 1.0)

        if (isSignedInMode()) {
            val (api, store) = requireSignedInApi()
                ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
            return@withContext try {
                // Always send both score and weight so backend does not reset weight to 1.00
                val updated = api.updateGrade(
                    id = gradeId,
                    request = GradeRequestDto(score = safeScore, weight = safeWeight)
                )
                val entity = updated.toEntity()
                accountCacheDatabase.gradeDao().insertGrade(entity)
                refreshGradeSummariesFromServer(api, store, subjectId)
                OperationResult.Success(entity)
            } catch (ex: Throwable) {
                val parsed = ApiErrorParser.parseDetailed(ex)
                OperationResult.Failure(parsed.message, parsed.isNetworkError)
            }
        }

        val updated = GradeEntity(
            id = gradeId,
            subjectId = subjectId,
            value = safeScore,
            weight = safeWeight
        )
        localDatabase.gradeDao().updateGrade(updated)
        OperationResult.Success(updated)
    }

    suspend fun deleteGrade(gradeId: Long, subjectId: Long? = null): OperationResult<Unit> =
        withContext(ioDispatcher) {
            if (isSignedInMode()) {
                val (api, store) = requireSignedInApi()
                    ?: return@withContext OperationResult.Failure("Your session is not active. Please sign in again.")
                val resolvedSubjectId = subjectId ?: accountCacheDatabase.gradeDao().getGradeById(gradeId)?.subjectId
                return@withContext try {
                    val response = api.deleteGrade(gradeId)
                    if (!response.isSuccessful && response.code() != 404) {
                        return@withContext OperationResult.Failure(
                            "Failed to delete grade on server (HTTP ${response.code()})."
                        )
                    }
                    accountCacheDatabase.gradeDao().deleteGradeById(gradeId)
                    if (resolvedSubjectId != null) {
                        refreshGradeSummariesFromServer(api, store, resolvedSubjectId)
                    }
                    OperationResult.Success(Unit)
                } catch (ex: Throwable) {
                    val parsed = ApiErrorParser.parseDetailed(ex)
                    OperationResult.Failure(parsed.message, parsed.isNetworkError)
                }
            }

            localDatabase.gradeDao().deleteGradeById(gradeId)
            OperationResult.Success(Unit)
        }

    fun calculateAverage(grades: List<GradeEntity>): Double {
        if (grades.isEmpty()) return 0.0
        val totalWeight = grades.sumOf { it.weight }
        return if (totalWeight > 0.0) {
            grades.sumOf { it.value * it.weight } / totalWeight
        } else {
            grades.sumOf { it.value } / grades.size
        }
    }

    fun calculateArithmeticAverage(grades: List<GradeEntity>): Double {
        if (grades.isEmpty()) return 0.0
        return grades.sumOf { it.value } / grades.size
    }

    fun calculateOverallGpa(subjects: List<SubjectWithDetails>): Double {
        if (isSignedInMode()) {
            _serverSemesterGpa.value?.gpa?.let { return it }
        }
        val subjectsWithGrades = subjects.filter { it.grades.isNotEmpty() }
        if (subjectsWithGrades.isEmpty()) return 0.0
        return subjectsWithGrades.map { calculateAverage(it.grades) }.average()
    }

    /**
     * Clears ONLY the signed-in account cache database and in-memory server metadata.
     * Local-only data in "sudosleep_database" is NEVER touched.
     */
    suspend fun clearAccountCache() {
        withContext(ioDispatcher) {
            if (accountCacheDatabase !== localDatabase) {
                accountCacheDatabase.clearAllTables()
            }
            _semesters.value = emptyList()
            _activeSemester.value = null
            _serverSemesterGpa.value = null
            _serverSubjectSummaries.value = emptyMap()
            _lastSyncError.value = null
            _hasSyncedOnce.value = false
            lastSuccessfulSyncMillis = 0L
        }
    }

    fun emitNotice(message: String) {
        _syncMessages.tryEmit(message)
    }

    private fun weeksOverlap(
        fromA: Int,
        toA: Int,
        parityA: String,
        fromB: Int,
        toB: Int,
        parityB: String
    ): Boolean {
        val start = maxOf(fromA, fromB)
        val end = minOf(toA, toB)
        if (start > end) return false
        for (week in start..end) {
            val matchesA = parityA == "ALL" || (parityA == "ODD" && week % 2 == 1) || (parityA == "EVEN" && week % 2 == 0)
            val matchesB = parityB == "ALL" || (parityB == "ODD" && week % 2 == 1) || (parityB == "EVEN" && week % 2 == 0)
            if (matchesA && matchesB) return true
        }
        return false
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
