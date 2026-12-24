// A stub of the HTTP problem runtime of Fabrio, for the compile test.
package dev.buijs.fabrio.http.problem

import dev.buijs.fabrio.validation.api.FieldError

enum class Category { VALIDATION, AUTHORIZATION, NOT_FOUND, CONFLICT, TOO_MANY_REQUESTS, UNAVAILABLE }

/** An error code of the contract (`errors.codes`). */
interface ErrorCode {
    val code: String
    val category: Category
    val title: String?
    val status: Int?
}

open class ApplicationProblemException(
    val code: ErrorCode,
    val errors: List<FieldError> = emptyList(),
) : RuntimeException()
