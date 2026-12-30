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

import java.util.List.copyOf

/**
 * Describes a single constraint violation on a property (E2.3).
 *
 * [path] locates the failing property from the root object being validated, such as `listOf("address", "zipCode")`.
 * [code] identifies the violated constraint using either a JSON Schema keyword (like `maxLength` or `pattern`) or
 * one of the constants on [FieldError].
 *
 * @throws IllegalArgumentException if [path] is empty.
 */
public class FieldError(
    path: List<String>,
    public val code: String,
) {
    /**
     * The names of the properties that lead to the failing property, guaranteed to be non-empty.
     *
     * This is a copy that cannot be changed. Changing the list passed to the constructor does not affect it.
     *
     * Java code that tries to change this list gets an [UnsupportedOperationException].
     */
    public val path: List<String> = copyOf(path)

    init {
        require(this.path.isNotEmpty()) { "A field error has a path" }
    }

    /** Creates an error for a direct [property] on the validated object with the given constraint [code]. */
    public constructor(property: String, code: String) : this(listOf(property), code)

    /**
     * Returns a copy of this error with [property] prepended to [path].
     *
     * Use this when propagating a nested object's error up to its parent, so `zipCode` becomes `address.zipCode`.
     */
    public fun under(property: String): FieldError =
        FieldError(
            code = code,
            path =
                buildList {
                    add(property)
                    addAll(path)
                },
        )

    override fun equals(other: Any?): Boolean = other is FieldError && path == other.path && code == other.code

    override fun hashCode(): Int = 31 * path.hashCode() + code.hashCode()

    override fun toString(): String = "${path.joinToString(".")}: $code"

    public companion object {
        /** Constraint code used when a required property is missing or `null`. */
        public const val REQUIRED: String = "required"

        /**
         * Constraint code used when a value does not fit `decimal(p, s)` (K2.2).
         *
         * The value has more than `s` digits after the decimal point, or more than `p - s` digits before it.
         */
        public const val PRECISION: String = "precision"

        /** Constraint code used when a value violates an authored domain invariant. */
        public const val INVARIANT: String = "invariant"

        // The JSON Schema keywords that the constraints report as their code.
        internal const val MIN_LENGTH = "minLength"
        internal const val MAX_LENGTH = "maxLength"
        internal const val PATTERN = "pattern"
        internal const val MIN_ITEMS = "minItems"
        internal const val MAX_ITEMS = "maxItems"
        internal const val UNIQUE_ITEMS = "uniqueItems"
        internal const val MINIMUM = "minimum"
        internal const val MAXIMUM = "maximum"
        internal const val EXCLUSIVE_MINIMUM = "exclusiveMinimum"
        internal const val EXCLUSIVE_MAXIMUM = "exclusiveMaximum"
        internal const val MULTIPLE_OF = "multipleOf"
    }
}
