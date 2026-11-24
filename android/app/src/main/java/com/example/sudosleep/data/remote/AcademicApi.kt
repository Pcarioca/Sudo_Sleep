package com.example.sudosleep.data.remote

import com.example.sudosleep.data.remote.dto.AcademicEventRequestDto
import com.example.sudosleep.data.remote.dto.AcademicEventResponseDto
import com.example.sudosleep.data.remote.dto.ActivityRequirementRequestDto
import com.example.sudosleep.data.remote.dto.ActivityRequirementResponseDto
import com.example.sudosleep.data.remote.dto.GradeRequestDto
import com.example.sudosleep.data.remote.dto.GradeResponseDto
import com.example.sudosleep.data.remote.dto.GradeSummaryResponseDto
import com.example.sudosleep.data.remote.dto.SemesterGpaResponseDto
import com.example.sudosleep.data.remote.dto.SemesterRequestDto
import com.example.sudosleep.data.remote.dto.SemesterResponseDto
import com.example.sudosleep.data.remote.dto.SubjectRequestDto
import com.example.sudosleep.data.remote.dto.SubjectResponseDto
import com.example.sudosleep.data.remote.dto.SubjectUpdateRequestDto
import com.example.sudosleep.data.remote.dto.TimetableEntryRequestDto
import com.example.sudosleep.data.remote.dto.TimetableEntryResponseDto
import com.example.sudosleep.data.remote.dto.UnscheduledRequirementResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface AcademicApi {

    // ---- Semesters ----
    @GET("api/semesters")
    suspend fun getMySemesters(): List<SemesterResponseDto>

    @POST("api/semesters")
    suspend fun createMySemester(@Body request: SemesterRequestDto): SemesterResponseDto

    @GET("api/semesters/{id}")
    suspend fun getSemester(@Path("id") id: Long): SemesterResponseDto

    @PUT("api/semesters/{id}")
    suspend fun updateSemester(
        @Path("id") id: Long,
        @Body request: SemesterRequestDto
    ): SemesterResponseDto

    @DELETE("api/semesters/{id}")
    suspend fun deleteSemester(@Path("id") id: Long): Response<Unit>

    @GET("api/semesters/{id}/gpa")
    suspend fun getSemesterGpa(@Path("id") id: Long): SemesterGpaResponseDto

    // ---- Subjects ----
    @GET("api/semesters/{semesterId}/subjects")
    suspend fun getSubjects(@Path("semesterId") semesterId: Long): List<SubjectResponseDto>

    @POST("api/semesters/{semesterId}/subjects")
    suspend fun createSubject(
        @Path("semesterId") semesterId: Long,
        @Body request: SubjectRequestDto
    ): SubjectResponseDto

    @GET("api/subjects/{id}")
    suspend fun getSubject(@Path("id") id: Long): SubjectResponseDto

    @PUT("api/subjects/{id}")
    suspend fun updateSubject(
        @Path("id") id: Long,
        @Body request: SubjectUpdateRequestDto
    ): SubjectResponseDto

    @DELETE("api/subjects/{id}")
    suspend fun deleteSubject(@Path("id") id: Long): Response<Unit>

    // ---- Activity Requirements ----
    @GET("api/subjects/{subjectId}/requirements")
    suspend fun getRequirements(@Path("subjectId") subjectId: Long): List<ActivityRequirementResponseDto>

    @POST("api/subjects/{subjectId}/requirements")
    suspend fun addRequirement(
        @Path("subjectId") subjectId: Long,
        @Body request: ActivityRequirementRequestDto
    ): ActivityRequirementResponseDto

    @PUT("api/requirements/{id}")
    suspend fun updateRequirement(
        @Path("id") id: Long,
        @Body request: ActivityRequirementRequestDto
    ): ActivityRequirementResponseDto

    @DELETE("api/requirements/{id}")
    suspend fun deleteRequirement(@Path("id") id: Long): Response<Unit>

    @GET("api/semesters/{semesterId}/requirements/unscheduled")
    suspend fun getUnscheduledRequirements(
        @Path("semesterId") semesterId: Long
    ): List<UnscheduledRequirementResponseDto>

    // ---- Timetable & Per-Week Cancellations ----
    @GET("api/semesters/{semesterId}/timetable")
    suspend fun getTimetable(
        @Path("semesterId") semesterId: Long,
        @Query("week") week: Int? = null
    ): List<TimetableEntryResponseDto>

    @POST("api/semesters/{semesterId}/timetable/conflicts")
    suspend fun checkTimetableConflicts(
        @Path("semesterId") semesterId: Long,
        @Body request: TimetableEntryRequestDto,
        @Query("excludeEntryId") excludeEntryId: Long? = null,
        @Query("isoYearWeek") isoYearWeek: Int? = null
    ): List<TimetableEntryResponseDto>

    @POST("api/requirements/{requirementId}/timetable-entries")
    suspend fun createTimetableEntry(
        @Path("requirementId") requirementId: Long,
        @Query("force") force: Boolean = false,
        @Body request: TimetableEntryRequestDto
    ): TimetableEntryResponseDto

    @GET("api/timetable-entries/{id}")
    suspend fun getTimetableEntry(@Path("id") id: Long): TimetableEntryResponseDto

    @PUT("api/timetable-entries/{id}")
    suspend fun updateTimetableEntry(
        @Path("id") id: Long,
        @Query("force") force: Boolean = false,
        @Body request: TimetableEntryRequestDto
    ): TimetableEntryResponseDto

    @DELETE("api/timetable-entries/{id}")
    suspend fun deleteTimetableEntry(@Path("id") id: Long): Response<Unit>

    @PUT("api/timetable-entries/{id}/cancellations/{isoYearWeek}")
    suspend fun cancelTimetableEntryForWeek(
        @Path("id") id: Long,
        @Path("isoYearWeek") isoYearWeek: Int
    ): TimetableEntryResponseDto

    @DELETE("api/timetable-entries/{id}/cancellations/{isoYearWeek}")
    suspend fun uncancelTimetableEntryForWeek(
        @Path("id") id: Long,
        @Path("isoYearWeek") isoYearWeek: Int
    ): TimetableEntryResponseDto

    // ---- Grades ----
    @GET("api/subjects/{subjectId}/grades")
    suspend fun getGrades(@Path("subjectId") subjectId: Long): List<GradeResponseDto>

    @POST("api/subjects/{subjectId}/grades")
    suspend fun addGrade(
        @Path("subjectId") subjectId: Long,
        @Body request: GradeRequestDto
    ): GradeResponseDto

    @PUT("api/grades/{id}")
    suspend fun updateGrade(
        @Path("id") id: Long,
        @Body request: GradeRequestDto
    ): GradeResponseDto

    @DELETE("api/grades/{id}")
    suspend fun deleteGrade(@Path("id") id: Long): Response<Unit>

    @GET("api/subjects/{subjectId}/grades/summary")
    suspend fun getGradeSummary(@Path("subjectId") subjectId: Long): GradeSummaryResponseDto

    // ---- Academic Events (Exams, Midterms, Deadlines) ----
    @GET("api/semesters/{semesterId}/events")
    suspend fun getEvents(
        @Path("semesterId") semesterId: Long,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null
    ): List<AcademicEventResponseDto>

    @GET("api/events/{id}")
    suspend fun getEvent(@Path("id") id: Long): AcademicEventResponseDto

    @POST("api/semesters/{semesterId}/events")
    suspend fun createEvent(
        @Path("semesterId") semesterId: Long,
        @Body request: AcademicEventRequestDto
    ): AcademicEventResponseDto

    @PUT("api/events/{id}")
    suspend fun updateEvent(
        @Path("id") id: Long,
        @Body request: AcademicEventRequestDto
    ): AcademicEventResponseDto

    @DELETE("api/events/{id}")
    suspend fun deleteEvent(@Path("id") id: Long): Response<Unit>
}
