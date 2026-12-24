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

import dev.buijs.fabrio.validation.Digits
import dev.buijs.fabrio.validation.decimal
import java.math.BigDecimal
import java.nio.ByteBuffer

/**
 * Checks one declarative constraint of the contract on a value of [T].
 *
 * When a value violates the constraint, the code of the [FieldError] is the keyword of the constraint, such as
 * `maxLength`.
 *
 * The class is sealed, because the contract format decides which constraints exist. A rule of your own belongs in an
 * invariant, which can record a failure with [Constraints.fail].
 */
public sealed class Constraint<in T : Any>(
    internal val code: String,
) {
    /** Returns whether [value] satisfies the constraint. */
    internal abstract fun isSatisfiedBy(value: T): Boolean

    /**
     * Checks that a string has at least [bound] Unicode code points.
     *
     * Code points are what JSON Schema counts, rather than UTF-16 code units or visible characters.
     * For example a smiley emoji counts as one, but a country flag counts as two.
     */
    public class MinLength(
        private val bound: Int,
    ) : Constraint<String>(FieldError.MIN_LENGTH) {
        override fun isSatisfiedBy(value: String): Boolean = value.codePoints().count() >= bound
    }

    /**
     * Checks that a string has at most [bound] Unicode code points.
     *
     * Code points are what JSON Schema counts, rather than UTF-16 code units or visible characters.
     * For example a smiley emoji counts as one, but a country flag counts as two.
     */
    public class MaxLength(
        private val bound: Int,
    ) : Constraint<String>(FieldError.MAX_LENGTH) {
        override fun isSatisfiedBy(value: String): Boolean = value.codePoints().count() <= bound
    }

    /**
     * Checks that a string contains a match for [regex].
     *
     * Matching is unanchored by default (matching JSON Schema), so a pattern matches anywhere in the value unless it
     * includes anchors such as `^` and `$`.
     */
    public class Pattern(
        private val regex: Regex,
    ) : Constraint<String>(FieldError.PATTERN) {
        override fun isSatisfiedBy(value: String): Boolean = regex.containsMatchIn(value)
    }

    /** Checks that a collection has at least [bound] elements. */
    public class MinItems(
        private val bound: Int,
    ) : Constraint<Collection<*>>(FieldError.MIN_ITEMS) {
        override fun isSatisfiedBy(value: Collection<*>): Boolean = value.size >= bound
    }

    /** Checks that a collection has at most [bound] elements. */
    public class MaxItems(
        private val bound: Int,
    ) : Constraint<Collection<*>>(FieldError.MAX_ITEMS) {
        override fun isSatisfiedBy(value: Collection<*>): Boolean = value.size <= bound
    }

    /**
     * Checks that a list has no duplicate elements (D3.8).
     *
     * By default, elements are compared directly. Pass [key] when uniqueness depends on specific fields, such as an
     * entity's ID or `listOf(it.amount, it.currency)` for a value object.
     *
     * Keys use JSON equality. Numbers compare by value, byte arrays compare by content, and lists, sets, or maps
     * compare element by element.
     */
    public class UniqueItems<E>(
        private val key: (E) -> Any? = { it },
    ) : Constraint<List<E>>(FieldError.UNIQUE_ITEMS) {

        override fun isSatisfiedBy(value: List<E>): Boolean {
            val keys = value.map { element -> comparable(key(element)) }
            return keys.toSet().size == keys.size
        }

        /**
         * Converts [value] into a form that compares according to JSON equality rules (D3.8).
         *
         * Non-finite numbers such as `NaN` and infinity are kept as-is, so they only equal themselves and never `null`.
         */
        private fun comparable(value: Any?): Any? =
            when (value) {
                is Number -> value.decimal()?.let(Digits::of) ?: value
                // A buffer compares by content as well, but never equals a list.
                is ByteArray -> ByteBuffer.wrap(value)
                is List<*> -> value.map(::comparable)
                is Set<*> -> value.mapTo(mutableSetOf(), ::comparable)
                is Map<*, *> -> value.entries.associate { comparable(it.key) to comparable(it.value) }
                else -> value
            }
    }

    /**
     * Checks that a number fits `decimal(precision, scale)` (K2.2).
     *
     * The number may have at most [scale] digits after the decimal point, and at most [precision] minus [scale] digits
     * before it. For example, `decimal(4,2)` accepts `12.34` but not `1234`, although both have four digits.
     *
     * Trailing fractional zeros are ignored, so `1.20` has one digit after the decimal point.
     */
    public class Precision(
        private val precision: Int,
        private val scale: Int,
    ) : Constraint<BigDecimal>(FieldError.PRECISION) {
        override fun isSatisfiedBy(value: BigDecimal): Boolean {
            val digits = Digits.of(value)
            return digits.fractionDigits <= scale && digits.wholeDigits <= precision - scale
        }
    }
}
