/**
 * Copyright (c) 2021 - 2026 Buijs Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on
 * an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations under the License.
 */

package dev.buijs.fabrio.validation.api

/**
 * Validates declarative property constraints on a domain object and collects a [FieldError] for each violation.
 *
 * Generated domain classes chain these checks in `init` and finish with [throwIfFailed]:
 *
 * ```kotlin
 * init {
 *     Constraints()
 *         .check("note", this.note, NOTE_MAX_LENGTH)
 *         .check("code", this.code, CODE_PATTERN)
 *         .throwIfFailed()
 * }
 *
 * private companion object {
 *     val NOTE_MAX_LENGTH = Constraint.MaxLength(280)
 *     val CODE_PATTERN = Constraint.Pattern(Regex("^[A-Z]+\\z"))
 * }
 * ```
 *
 * The companion object makes each constraint once, instead of once for every object.
 *
 * `null` values always pass, because nullability is already enforced by Kotlin's type system.
 */
public class Constraints {
    private val failures = mutableListOf<FieldError>()

    /** The [FieldError]s recorded so far, in the order the checks ran. */
    public val errors: List<FieldError>
        get() = failures.toList()

    /** Records a [FieldError] indicating that [property] violated the constraint [code]. */
    public fun fail(
        property: String,
        code: String,
    ): Constraints {
        failures += FieldError(property, code)
        return this
    }

    /** Records a failure if [constraint] does not admit [value], the value of [property]. */
    public fun <T : Any> check(
        property: String,
        value: T?,
        constraint: Constraint<T>,
    ): Constraints =
        when {
            value == null -> this
            constraint.isSatisfiedBy(value) -> this
            else -> fail(property, constraint.code)
        }

    /**
     * Throws if any check recorded a failure.
     *
     * @throws ValidationException containing every collected [FieldError], in the order the checks ran.
     */
    public fun throwIfFailed() {
        if (failures.isNotEmpty()) {
            throw ValidationException(errors)
        }
    }
}
