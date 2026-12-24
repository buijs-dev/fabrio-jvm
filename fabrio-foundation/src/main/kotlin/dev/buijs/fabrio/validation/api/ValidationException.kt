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
 * Thrown when a value violates one or more contract constraints or an authored invariant (D3.6, D4.3).
 *
 * Domain classes throw this exception during construction so that invalid instances cannot exist. Each violation is
 * recorded as a [FieldError] in [errors].
 *
 * @throws IllegalArgumentException if [errors] is empty.
 */
public class ValidationException(
    errors: List<FieldError>,
) : RuntimeException(errors.joinToString(prefix = "Invalid value: ")) {
    /**
     * All [FieldError]s that caused this failure, guaranteed to be non-empty.
     *
     * This is a copy that cannot be changed. Changing the list passed to the constructor does not affect it.
     *
     * Java code that tries to change this list gets an [UnsupportedOperationException].
     */
    public val errors: List<FieldError> = java.util.List.copyOf(errors)

    init {
        require(this.errors.isNotEmpty()) {
            "A validation failure has a field error"
        }
    }

    /**
     * Creates a validation exception from one or more [errors].
     *
     * @throws IllegalArgumentException if no [errors] are provided.
     */
    public constructor(vararg errors: FieldError) : this(errors.toList())

    /**
     * Returns a new [ValidationException] with [property] prepended to every error's path.
     *
     * Use this when propagating a nested object's validation failure up to its parent.
     */
    public fun under(property: String): ValidationException = ValidationException(errors.map { it.under(property) })
}
