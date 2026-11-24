package com.example.sudosleep.data.remote

import com.example.sudosleep.data.remote.dto.ProblemDetailDto
import com.example.sudosleep.data.remote.dto.TimetableEntryResponseDto
import com.squareup.moshi.Moshi
import retrofit2.HttpException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class ParsedApiError(
    val message: String,
    val statusCode: Int? = null,
    val isNetworkError: Boolean = false,
    val isUnauthorized: Boolean = false,
    val conflicts: List<TimetableEntryResponseDto> = emptyList()
)

object ApiErrorParser {

    private val moshi: Moshi = Moshi.Builder().build()
    private val problemAdapter = moshi.adapter(ProblemDetailDto::class.java)

    fun parseDetailed(throwable: Throwable): ParsedApiError {
        return when (throwable) {
            is HttpException -> parseHttpExceptionDetailed(throwable)
            is ConnectException, is UnknownHostException -> ParsedApiError(
                message = "Cannot reach the Sudo Sleep server. Please check your internet connection and try again.",
                isNetworkError = true
            )
            is SocketTimeoutException -> ParsedApiError(
                message = "The server took too long to respond. Please try again in a moment.",
                isNetworkError = true
            )
            is IOException -> ParsedApiError(
                message = "Network error while contacting the server. Please check your connection.",
                isNetworkError = true
            )
            else -> ParsedApiError(
                message = throwable.message?.takeIf { it.isNotBlank() }
                    ?: "Something went wrong. Please try again."
            )
        }
    }

    fun parse(throwable: Throwable): String = parseDetailed(throwable).message

    fun isUnauthorized(throwable: Throwable): Boolean {
        return throwable is HttpException && throwable.code() == 401
    }

    fun isNetworkError(throwable: Throwable): Boolean {
        return throwable is IOException
    }

    private fun parseHttpExceptionDetailed(ex: HttpException): ParsedApiError {
        val rawBody = runCatching { ex.response()?.errorBody()?.string() }.getOrNull()
        val problem = rawBody?.takeIf { it.isNotBlank() }?.let { json ->
            runCatching { problemAdapter.fromJson(json) }.getOrNull()
        }

        val conflicts = problem?.conflicts.orEmpty()
        val message = resolveProblemMessage(ex.code(), problem)

        return ParsedApiError(
            message = message,
            statusCode = ex.code(),
            isNetworkError = false,
            isUnauthorized = ex.code() == 401,
            conflicts = conflicts
        )
    }

    private fun resolveProblemMessage(code: Int, problem: ProblemDetailDto?): String {
        val fieldErrors = problem?.errors
        if (!fieldErrors.isNullOrEmpty()) {
            return fieldErrors.entries.joinToString("\n") { (field, msg) ->
                "${formatFieldName(field)}: $msg"
            }
        }
        val detail = problem?.detail?.trim()
        if (!detail.isNullOrEmpty()) {
            return detail
        }
        val title = problem?.title?.trim()
        if (!title.isNullOrEmpty() && !title.equals("Bad Request", ignoreCase = true)) {
            return title
        }

        return when (code) {
            400 -> "Please check your input and try again."
            401 -> "Invalid credentials or expired session. Please log in again."
            403 -> "You do not have permission to perform this action."
            404 -> "Requested resource was not found."
            409 -> "This conflicts with existing data on the server. Please review and try again."
            in 500..599 -> "Server error ($code). Please try again shortly."
            else -> "Request failed (HTTP $code)."
        }
    }

    private fun formatFieldName(field: String): String {
        return when (field) {
            "displayName" -> "Full Name"
            "newPassword" -> "New Password"
            "email" -> "Email"
            "password" -> "Password"
            "code" -> "Reset Code"
            "startDate" -> "Start Date"
            "weeksCount" -> "Weeks Count"
            "colorHex" -> "Color"
            "customTypeName" -> "Custom Activity Name"
            "dayOfWeek" -> "Day"
            "startTime" -> "Start Time"
            "endTime" -> "End Time"
            "weekFrom" -> "Start Week"
            "weekTo" -> "End Week"
            "weekParity" -> "Week Parity"
            "eventDate" -> "Event Date"
            "eventType" -> "Event Type"
            "score" -> "Grade"
            "weight" -> "Weight"
            else -> field.replaceFirstChar { it.uppercase() }
        }
    }
}
