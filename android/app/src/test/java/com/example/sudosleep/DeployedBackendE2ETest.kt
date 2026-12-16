package com.example.sudosleep

import com.example.sudosleep.data.auth.SessionTokenStore
import com.example.sudosleep.data.local.entity.AcademicEventEntity
import com.example.sudosleep.data.remote.AcademicMappers
import com.example.sudosleep.data.remote.AcademicMappers.toEntity
import com.example.sudosleep.data.remote.ApiClient
import com.example.sudosleep.data.remote.ApiErrorParser
import com.example.sudosleep.data.remote.dto.ActivityRequirementRequestDto
import com.example.sudosleep.data.remote.dto.GradeRequestDto
import com.example.sudosleep.data.remote.dto.LoginRequestDto
import com.example.sudosleep.data.remote.dto.RefreshTokenRequestDto
import com.example.sudosleep.data.remote.dto.RegisterRequestDto
import com.example.sudosleep.data.remote.dto.SemesterRequestDto
import com.example.sudosleep.data.remote.dto.SubjectRequestDto
import com.example.sudosleep.data.remote.dto.SubjectUpdateRequestDto
import com.example.sudosleep.data.remote.dto.UserProfileUpdateRequestDto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import retrofit2.HttpException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.UUID

/**
 * Live end-to-end integration test against the deployed Sudo Sleep HTTPS backend.
 * Skipped by default during offline unit test runs; enable via RUN_LIVE_API_TESTS=true.
 * Creates a unique disposable test user and always deletes it via DELETE /api/users/me in finally.
 */
class DeployedBackendE2ETest {

    private class InMemoryTokenStore : SessionTokenStore {
        private var access: String? = null
        private var refresh: String? = null
        private var uid: Long? = null
        private var semId: Long? = null

        override fun getAccessToken(): String? = access
        override fun getRefreshToken(): String? = refresh
        override fun getUserId(): Long? = uid
        override fun getActiveSemesterId(): Long? = semId

        override fun saveSession(
            accessToken: String,
            refreshToken: String,
            userId: Long,
            activeSemesterId: Long?
        ) {
            access = accessToken
            refresh = refreshToken
            uid = userId
            if (activeSemesterId != null) semId = activeSemesterId
        }

        override fun updateActiveSemesterId(semesterId: Long) {
            semId = semesterId
        }

        override fun clear() {
            access = null
            refresh = null
            uid = null
            semId = null
        }
    }

    @Test
    fun fullEndToEndLifecycleAgainstDeployedBackend() {
        val enabled = "true".equals(System.getenv("RUN_LIVE_API_TESTS"), ignoreCase = true) ||
            "true".equals(System.getProperty("runLiveApiTests"), ignoreCase = true)
        Assume.assumeTrue("Set RUN_LIVE_API_TESTS=true to run against deployed backend", enabled)

        runBlocking {
            val tokenStore = InMemoryTokenStore()
            val apiClient = ApiClient(tokenStore = tokenStore, baseUrl = BuildConfig.API_BASE_URL)
            val authApi = apiClient.authApi
            val academicApi = apiClient.academicApi

            val uniqueEmail = "e2e_${UUID.randomUUID().toString().take(12)}@sudosleep-test.example"
            val password = "TestPassword!2026"
            var registered = false

            try {
                // 1. Register a brand new account
                val regResp = authApi.register(
                    RegisterRequestDto(
                        email = uniqueEmail,
                        password = password,
                        displayName = "E2E Tester"
                    )
                )
                registered = true
                tokenStore.saveSession(
                    accessToken = regResp.accessToken,
                    refreshToken = regResp.refreshToken,
                    userId = regResp.user.id,
                    activeSemesterId = regResp.activeSemesterId
                )
                assertEquals("E2E Tester", regResp.user.displayName)
                assertNotNull(regResp.activeSemesterId)

                // 2. Profile GET & PUT (displayName, onboarding, defaultReminderOffsetsCsv)
                val me = authApi.getMe()
                assertEquals(uniqueEmail, me.email)
                val updatedMe = authApi.updateMe(
                    UserProfileUpdateRequestDto(
                        displayName = "E2E Scholar",
                        hasCompletedOnboarding = true,
                        defaultReminderOffsetsCsv = "15,60,1440"
                    )
                )
                assertEquals("E2E Scholar", updatedMe.displayName)
                assertTrue(updatedMe.hasCompletedOnboarding)
                assertEquals("15,60,1440", updatedMe.defaultReminderOffsetsCsv)

                // 3. Token refresh
                val refreshed = authApi.refresh(RefreshTokenRequestDto(tokenStore.getRefreshToken()!!))
                tokenStore.saveSession(
                    accessToken = refreshed.accessToken,
                    refreshToken = refreshed.refreshToken,
                    userId = refreshed.user.id,
                    activeSemesterId = refreshed.activeSemesterId
                )
                assertTrue(refreshed.accessToken.isNotBlank())

                // 4. Semesters: list, create Monday-aligned semester, update
                val initialSemesters = academicApi.getMySemesters()
                assertTrue(initialSemesters.isNotEmpty())
                val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val createdSem = academicApi.createMySemester(
                    SemesterRequestDto(
                        name = "E2E Semester 2026",
                        startDate = monday.toString(),
                        weeksCount = 14
                    )
                )
                assertEquals("E2E Semester 2026", createdSem.name)
                val updatedSem = academicApi.updateSemester(
                    id = createdSem.id,
                    request = SemesterRequestDto(
                        name = "E2E Semester Updated",
                        startDate = monday.toString(),
                        weeksCount = 16
                    )
                )
                assertEquals(16, updatedSem.weeksCount)
                val semId = updatedSem.id

                // 5. Subjects & Requirements CRUD + Unscheduled
                val createdSubject = academicApi.createSubject(
                    semesterId = semId,
                    request = SubjectRequestDto(
                        name = "Distributed Systems",
                        colorHex = "#0288D1",
                        requirements = listOf(
                            ActivityRequirementRequestDto("LECTURE", null),
                            ActivityRequirementRequestDto("LABORATORY", null)
                        )
                    )
                )
                assertEquals(2, createdSubject.requirements.size)

                val updatedSubject = academicApi.updateSubject(
                    id = createdSubject.id,
                    request = SubjectUpdateRequestDto(name = "Distributed Systems II", colorHex = "#00897B")
                )
                assertEquals("Distributed Systems II", updatedSubject.name)

                val addedReq = academicApi.addRequirement(
                    subjectId = createdSubject.id,
                    request = ActivityRequirementRequestDto("CUSTOM", "Workshop")
                )
                val updatedReq = academicApi.updateRequirement(
                    id = addedReq.id,
                    request = ActivityRequirementRequestDto("CUSTOM", "Design Workshop")
                )
                assertEquals("Design Workshop", updatedReq.customTypeName)

                val unscheduled = academicApi.getUnscheduledRequirements(semId)
                assertEquals(3, unscheduled.size)

                // 6. Timetable scheduling, real 409 conflict + force=true override, edit, week cancellation
                val req1 = createdSubject.requirements[0]
                val req2 = createdSubject.requirements[1]
                val entry1Req = AcademicMappers.toBackendTimetableRequest(
                    day = 1,
                    startHour = 10,
                    duration = 2,
                    room = "EC105",
                    teacher = "Prof. Alpha",
                    notes = "Bring laptop",
                    notificationsEnabled = true,
                    reminderOffsetsCsv = "15,60",
                    weekFrom = 1,
                    weekTo = 14,
                    weekParity = "ALL"
                )
                val entry1 = academicApi.createTimetableEntry(
                    requirementId = req1.id,
                    force = false,
                    request = entry1Req
                )
                assertEquals("10:00", entry1.startTime.take(5))

                // Preview conflicts endpoint
                val previewConflicts = academicApi.checkTimetableConflicts(
                    semesterId = semId,
                    request = entry1Req
                )
                assertEquals(1, previewConflicts.size)

                // Trigger actual 409 conflict with force=false
                val overlappingReq = AcademicMappers.toBackendTimetableRequest(
                    day = 1,
                    startHour = 11,
                    duration = 2,
                    room = "Lab 2",
                    teacher = "TA Beta",
                    notes = null,
                    notificationsEnabled = true,
                    reminderOffsetsCsv = "15",
                    weekFrom = 1,
                    weekTo = 14,
                    weekParity = "ALL"
                )
                var conflictCaught = false
                try {
                    academicApi.createTimetableEntry(
                        requirementId = req2.id,
                        force = false,
                        request = overlappingReq
                    )
                } catch (e: HttpException) {
                    assertEquals(409, e.code())
                    val parsed = ApiErrorParser.parseDetailed(e)
                    assertTrue("Expected conflict payload in 409 ProblemDetail", parsed.conflicts.isNotEmpty())
                    assertEquals(entry1.id, parsed.conflicts.first().id)
                    conflictCaught = true
                }
                assertTrue("Expected 409 Conflict for overlapping timetable slot", conflictCaught)

                // Retry with force=true
                val entry2 = academicApi.createTimetableEntry(
                    requirementId = req2.id,
                    force = true,
                    request = overlappingReq
                )
                assertEquals("11:00", entry2.startTime.take(5))

                // Update entry1 recurrence & room
                val updatedEntry1 = academicApi.updateTimetableEntry(
                    id = entry1.id,
                    force = true,
                    request = entry1Req.copy(room = "EC200", weekParity = "ODD")
                )
                assertEquals("EC200", updatedEntry1.room)
                assertEquals("ODD", updatedEntry1.weekParity)

                // Week-specific cancellation PUT & DELETE
                val isoWeek = 202648
                val canceledEntry1 = academicApi.cancelTimetableEntryForWeek(entry1.id, isoWeek)
                assertTrue(canceledEntry1.canceledIsoWeeks.contains(isoWeek))
                val restoredEntry1 = academicApi.uncancelTimetableEntryForWeek(entry1.id, isoWeek)
                assertFalse(restoredEntry1.canceledIsoWeeks.contains(isoWeek))
                // Re-cancel so we verify persistence across re-login
                academicApi.cancelTimetableEntryForWeek(entry1.id, isoWeek)

                // 7. Grades CRUD (including weight preservation on PUT) + summary + semester GPA
                val grade1 = academicApi.addGrade(createdSubject.id, GradeRequestDto(score = 8.0, weight = 1.0))
                val grade2 = academicApi.addGrade(createdSubject.id, GradeRequestDto(score = 9.5, weight = 3.0))
                val editedGrade2 = academicApi.updateGrade(grade2.id, GradeRequestDto(score = 10.0, weight = 3.0))
                assertEquals(10.0, editedGrade2.score, 0.001)
                assertEquals(3.0, editedGrade2.weight, 0.001)

                val summary = academicApi.getGradeSummary(createdSubject.id)
                assertEquals(2, summary.gradeCount)
                assertEquals(9.0, summary.arithmeticAverage!!, 0.01)
                assertEquals(9.5, summary.weightedAverage!!, 0.01)

                val semGpa = academicApi.getSemesterGpa(semId)
                assertEquals(1, semGpa.subjectsWithGrades)
                assertEquals(9.5, semGpa.gpa!!, 0.01)

                // 8. Academic Events CRUD
                val eventDate = LocalDate.now().plusDays(10)
                val createdEvent = academicApi.createEvent(
                    semesterId = semId,
                    request = AcademicMappers.toBackendEventRequest(
                        AcademicEventEntity(
                            subjectId = createdSubject.id,
                            title = "Distributed Systems Midterm",
                            eventType = "Midterm",
                            dateEpochDay = eventDate.toEpochDay(),
                            startHour = 14,
                            duration = 2,
                            room = "Aula Magna",
                            notes = "Ch 1-4",
                            colorHex = "#D81B60",
                            notificationsEnabled = true,
                            reminderOffsetsCsv = "60,1440"
                        )
                    )
                )
                assertEquals("Distributed Systems Midterm", createdEvent.title)
                val updatedEvent = academicApi.updateEvent(
                    id = createdEvent.id,
                    request = AcademicMappers.toBackendEventRequest(
                        createdEvent.toEntity().copy(title = "Distributed Systems Final")
                    )
                )
                assertEquals("Distributed Systems Final", updatedEvent.title)

                // 9. Simulate sign-out + fresh restart / second device sign-in & verify all data persists!
                tokenStore.clear()

                val freshTokenStore = InMemoryTokenStore()
                val freshClient = ApiClient(tokenStore = freshTokenStore, baseUrl = BuildConfig.API_BASE_URL)
                val loginResp = freshClient.authApi.login(LoginRequestDto(email = uniqueEmail, password = password))
                freshTokenStore.saveSession(
                    accessToken = loginResp.accessToken,
                    refreshToken = loginResp.refreshToken,
                    userId = loginResp.user.id,
                    activeSemesterId = loginResp.activeSemesterId
                )

                // Keep outer tokenStore updated so finally block can delete account
                tokenStore.saveSession(
                    accessToken = loginResp.accessToken,
                    refreshToken = loginResp.refreshToken,
                    userId = loginResp.user.id,
                    activeSemesterId = loginResp.activeSemesterId
                )

                val reloadedMe = freshClient.authApi.getMe()
                assertEquals("E2E Scholar", reloadedMe.displayName)
                assertTrue(reloadedMe.hasCompletedOnboarding)
                assertEquals("15,60,1440", reloadedMe.defaultReminderOffsetsCsv)

                val reloadedSemesters = freshClient.academicApi.getMySemesters()
                assertTrue(reloadedSemesters.any { it.id == semId && it.name == "E2E Semester Updated" })

                val reloadedSubjects = freshClient.academicApi.getSubjects(semId)
                assertEquals(1, reloadedSubjects.size)
                assertEquals("Distributed Systems II", reloadedSubjects.first().name)
                assertEquals(3, reloadedSubjects.first().requirements.size)

                val reloadedTimetable = freshClient.academicApi.getTimetable(semId)
                assertEquals(2, reloadedTimetable.size)
                val reloadedEntry1 = reloadedTimetable.first { it.id == entry1.id }
                assertEquals("EC200", reloadedEntry1.room)
                assertEquals("ODD", reloadedEntry1.weekParity)
                assertTrue(reloadedEntry1.canceledIsoWeeks.contains(isoWeek))

                val reloadedGrades = freshClient.academicApi.getGrades(createdSubject.id)
                assertEquals(2, reloadedGrades.size)

                val reloadedEvents = freshClient.academicApi.getEvents(semId)
                assertEquals(1, reloadedEvents.size)
                assertEquals("Distributed Systems Final", reloadedEvents.first().title)

                // 10. Clean delete of individual resources (grade, event, entry, requirement, subject, semester)
                freshClient.academicApi.deleteGrade(grade1.id)
                freshClient.academicApi.deleteEvent(createdEvent.id)
                freshClient.academicApi.deleteTimetableEntry(entry2.id)
                freshClient.academicApi.deleteRequirement(addedReq.id)
                freshClient.academicApi.deleteSubject(createdSubject.id)
                freshClient.academicApi.deleteSemester(semId)
            } finally {
                if (registered && !tokenStore.getAccessToken().isNullOrBlank()) {
                    runCatching { authApi.deleteMe() }
                }
            }
        }
    }
}
