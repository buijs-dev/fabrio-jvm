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

package dev.buijs.fabrio.validation

import java.math.BigDecimal
import java.math.BigInteger

/**
 * Converts this number to a [BigDecimal], or returns `null` when it has no decimal value.
 *
 * Non-finite values such as `NaN` and infinity have no decimal value.
 *
 * [Number] is an open class, so any library can add its own numbers. The value of such a number is read from its text,
 * because a conversion to [Long] would silently drop the fraction. The result is `null` when the text is not a decimal,
 * or when the number fails to give its text.
 */
internal fun Number.decimal(): BigDecimal? =
    when (this) {
        is BigDecimal -> this
        is BigInteger -> BigDecimal(this)
        is Double -> takeIf { it.isFinite() }?.let { BigDecimal(it.toString()) }
        is Float -> takeIf { it.isFinite() }?.let { BigDecimal(it.toString()) }
        is Byte, is Short, is Int, is Long -> BigDecimal.valueOf(toLong())
        else -> textOrNull()?.toBigDecimalOrNull()
    }

/** Returns the text of this number, or `null` when its class throws, so that a check does not throw either. */
private fun Number.textOrNull(): String? =
    try {
        toString()
    } catch (_: Exception) {
        null
    }

/**
 * Canonical decimal representation of a number with trailing zeros removed, so equal numbers always compare equal.
 *
 * [scale] is stored as a [Long] instead of relying on [BigDecimal.stripTrailingZeros] directly, because extreme
 * exponents like `100E+2147483647` overflow an [Int] scale.
 *
 * Only [of] makes an instance, because [isMultipleOf] and the equality of two numbers rely on the removed zeros.
 */
@ConsistentCopyVisibility
internal data class Digits private constructor(
    val unscaled: BigInteger,
    val scale: Long,
) {
    /**
     * Number of digits after the decimal point, without trailing zeros.
     *
     * For example, `1.20` has one such digit. Whole numbers return `0`, even when [scale] is negative. The number `100`
     * has a scale of `-2`, because it is stored as the digit `1` followed by two zeros.
     */
    val fractionDigits: Long
        get() = scale.coerceAtLeast(0)

    /**
     * Number of digits before the decimal point.
     *
     * Returns `0` for zero (unlike [BigDecimal.precision], which returns `1`), and a negative count when there are
     * leading zeros after the decimal point (for example, `-2` for `0.005`).
     */
    val wholeDigits: Long
        get() = if (unscaled.signum() == 0) 0 else BigDecimal(unscaled).precision() - scale

    /**
     * Returns whether this number is an exact integer multiple of [factor].
     *
     * Zero is a multiple of every factor, and the only multiple of a factor of zero.
     *
     * Uses modular exponentiation on the unscaled digits and scales instead of expanding the number, so extreme values
     * like `1E+10000000` do not allocate millions of digits.
     */
    fun isMultipleOf(factor: Digits): Boolean {
        val shift = factor.scale - scale
        return when {
            unscaled.signum() == 0 -> {
                true
            }
            // A modulus of zero would throw.
            factor.unscaled.signum() == 0 -> {
                false
            }
            // More digits after the point than the factor has.
            shift < 0 -> {
                false
            }
            else -> {
                val modulus = factor.unscaled.abs()
                val power = BigInteger.TEN.modPow(BigInteger.valueOf(shift), modulus)
                (unscaled * power).mod(modulus).signum() == 0
            }
        }
    }

    companion object {
        /** Returns the digits of [number] without its trailing zeros. */
        fun of(number: BigDecimal): Digits {
            // Without its own scale the digits lose their zeros within an Int.
            val digits = BigDecimal(number.unscaledValue()).stripTrailingZeros()
            val scale = if (digits.signum() == 0) 0 else number.scale().toLong() + digits.scale()
            return Digits(digits.unscaledValue(), scale)
        }
    }
}
