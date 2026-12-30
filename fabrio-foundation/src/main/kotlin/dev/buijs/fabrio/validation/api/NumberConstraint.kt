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

/**
 * Checks a constraint on a number of any class.
 *
 * Numbers compare by mathematical value rather than representation, so `1` and `1.0` are equal. A bound is the text of
 * a number, as the contract writes it. Non-finite numbers such as `NaN` or infinity always fail.
 *
 * A constraint reads its bound once, when it is created. An invalid bound therefore fails there and never during a
 * check.
 */
public sealed class NumberConstraint(
    code: String,
) : Constraint<Number>(code) {
    final override fun isSatisfiedBy(value: Number): Boolean = value.decimal()?.let(::holds) == true

    /** Returns whether the decimal [value] satisfies the constraint. */
    internal abstract fun holds(value: BigDecimal): Boolean

    /**
     * Checks that a number is greater than or equal to [bound].
     *
     * @throws IllegalArgumentException when [bound] is not a decimal
     */
    public class Minimum(
        bound: String,
    ) : NumberConstraint(FieldError.MINIMUM) {
        private val limit = decimalOf(code, bound)

        override fun holds(value: BigDecimal): Boolean = value >= limit
    }

    /**
     * Checks that a number is less than or equal to [bound].
     *
     * @throws IllegalArgumentException when [bound] is not a decimal
     */
    public class Maximum(
        bound: String,
    ) : NumberConstraint(FieldError.MAXIMUM) {
        private val limit = decimalOf(code, bound)

        override fun holds(value: BigDecimal): Boolean = value <= limit
    }

    /**
     * Checks that a number is greater than [bound].
     *
     * @throws IllegalArgumentException when [bound] is not a decimal
     */
    public class ExclusiveMinimum(
        bound: String,
    ) : NumberConstraint(FieldError.EXCLUSIVE_MINIMUM) {
        private val limit = decimalOf(code, bound)

        override fun holds(value: BigDecimal): Boolean = value > limit
    }

    /**
     * Checks that a number is less than [bound].
     *
     * @throws IllegalArgumentException when [bound] is not a decimal
     */
    public class ExclusiveMaximum(
        bound: String,
    ) : NumberConstraint(FieldError.EXCLUSIVE_MAXIMUM) {
        private val limit = decimalOf(code, bound)

        override fun holds(value: BigDecimal): Boolean = value < limit
    }

    /**
     * Checks that a number is an exact integer multiple of [factor].
     *
     * @throws IllegalArgumentException when [factor] is not a decimal greater than `0`
     */
    public class MultipleOf(
        factor: String,
    ) : NumberConstraint(FieldError.MULTIPLE_OF) {
        private val digits = Digits.of(decimalOf(code, factor))

        init {
            require(digits.unscaled.signum() > 0) {
                "The value of $code must be greater than 0, but was '$factor'"
            }
        }

        override fun holds(value: BigDecimal): Boolean = Digits.of(value).isMultipleOf(digits)
    }
}

private fun decimalOf(
    code: String,
    text: String,
): BigDecimal =
    requireNotNull(text.toBigDecimalOrNull()) {
        "The value of $code must be a decimal, but was '$text'"
    }
