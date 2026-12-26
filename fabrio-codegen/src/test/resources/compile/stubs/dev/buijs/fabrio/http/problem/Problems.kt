// A stub of the HTTP problem runtime of Fabrio, for the compile test.
package dev.buijs.fabrio.http.problem

enum class Category { VALIDATION, AUTHORIZATION, NOT_FOUND, CONFLICT, TOO_MANY_REQUESTS, UNAVAILABLE }

/** An error code of the contract (`errors.codes`). */
interface ErrorCode {
    val code: String
    val category: Category
    val title: String?
    val status: Int?
}

/** A failed constraint at the JSON pointer [pointer]. */
data class FieldError(
    val pointer: String,
    val code: String,
) {
    companion object {
        fun body(
            path: List<String>,
            code: ErrorCode,
        ): FieldError = FieldError(path.joinToString("/", prefix = "#/"), code.code)
    }
}

class ValidationException(
    val errors: List<FieldError>,
) : RuntimeException()

open class ApplicationProblemException(
    val code: ErrorCode,
    val errors: List<FieldError> = emptyList(),
) : RuntimeException()
