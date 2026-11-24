package com.example.sudosleep

import com.example.sudosleep.data.auth.AuthManager
import com.example.sudosleep.data.remote.ApiErrorParser
import com.example.sudosleep.ui.auth.LOCAL_ONLY_WARNING_MESSAGE
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.net.ConnectException

class AuthErrorAndValidationTest {

    @Test
    fun emailValidationAcceptsStandardEmailsAndRejectsInvalidOnes() {
        assertTrue(AuthManager.isValidEmail("alex.rivera@university.edu"))
        assertTrue(AuthManager.isValidEmail("student+1@uni.ro"))
        assertFalse(AuthManager.isValidEmail(""))
        assertFalse(AuthManager.isValidEmail("justusername"))
        assertFalse(AuthManager.isValidEmail("missing@domain"))
        assertFalse(AuthManager.isValidEmail("spaces in@email.com"))
    }

    @Test
    fun apiErrorParserExtractsRfc9457DetailAndFieldErrors() {
        val problemJson = """
            {"type":"about:blank","title":"Unauthorized","status":401,"detail":"Invalid email or password"}
        """.trimIndent()
        val http401 = HttpException(
            Response.error<Any>(401, problemJson.toResponseBody("application/problem+json".toMediaType()))
        )
        assertEquals("Invalid email or password", ApiErrorParser.parse(http401))
        assertTrue(ApiErrorParser.isUnauthorized(http401))

        val validationJson = """
            {"type":"about:blank","title":"Bad Request","status":400,"errors":{"password":"size must be between 8 and 128"}}
        """.trimIndent()
        val http400 = HttpException(
            Response.error<Any>(400, validationJson.toResponseBody("application/problem+json".toMediaType()))
        )
        assertEquals("Password: size must be between 8 and 128", ApiErrorParser.parse(http400))
        assertFalse(ApiErrorParser.isUnauthorized(http400))
    }

    @Test
    fun apiErrorParserDetailedExtractsTimetableConflictsFrom409Payload() {
        val conflictJson = """
            {
              "type":"about:blank",
              "title":"Schedule Conflict",
              "status":409,
              "detail":"Timetable entry overlaps with existing class(es)",
              "conflicts":[
                {
                  "id":99,
                  "requirementId":12,
                  "subjectId":4,
                  "subjectName":"Operating Systems",
                  "colorHex":"#1E88E5",
                  "activityType":"LECTURE",
                  "customTypeName":null,
                  "dayOfWeek":1,
                  "startTime":"10:00:00",
                  "endTime":"12:00:00",
                  "weekFrom":1,
                  "weekTo":14,
                  "weekParity":"ALL",
                  "room":"EC105",
                  "teacher":"Prof. Popescu",
                  "notes":null,
                  "notificationsEnabled":true,
                  "reminderOffsetsCsv":"15",
                  "canceledIsoWeeks":[]
                }
              ]
            }
        """.trimIndent()
        val http409 = HttpException(
            Response.error<Any>(409, conflictJson.toResponseBody("application/problem+json".toMediaType()))
        )

        val parsed = ApiErrorParser.parseDetailed(http409)
        assertEquals(409, parsed.statusCode)
        assertFalse(parsed.isNetworkError)
        assertEquals("Timetable entry overlaps with existing class(es)", parsed.message)
        assertEquals(1, parsed.conflicts.size)
        assertEquals("Operating Systems", parsed.conflicts.first().subjectName)
        assertEquals(99L, parsed.conflicts.first().id)
    }

    @Test
    fun apiErrorParserHandlesGenericNonAuth409WithoutAssumingEmailConflict() {
        val http409 = HttpException(
            Response.error<Any>(409, "".toResponseBody("application/problem+json".toMediaType()))
        )
        val parsed = ApiErrorParser.parseDetailed(http409)
        assertEquals(409, parsed.statusCode)
        assertFalse(parsed.message.contains("email", ignoreCase = true))
    }

    @Test
    fun apiErrorParserFormatsNetworkConnectionErrorsClearly() {
        val parsed = ApiErrorParser.parseDetailed(ConnectException("Failed to connect"))
        assertTrue(parsed.isNetworkError)
        assertTrue(parsed.message.contains("Cannot reach the Sudo Sleep server"))
    }

    @Test
    fun localOnlyWarningMatchesRequiredVerbatimText() {
        assertEquals(
            "Your data stays on this device. It won’t be backed up or synced, and it may be lost if you uninstall the app, clear its data, or lose the device.",
            LOCAL_ONLY_WARNING_MESSAGE
        )
    }
}
