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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.math.BigInteger
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.DoubleAdder

/** Tests how a number becomes a decimal, and what its canonical digits tell about it. */
class DigitsTest {

    @Test
    fun `a big number keeps its value and scale as a decimal`() {
        // given
        val decimal = BigDecimal("1.20")
        val beyondLong = BigInteger.TWO.pow(64)

        // expect
        assertThat(decimal.decimal()).isSameAs(decimal)
        assertThat(beyondLong.decimal()).isEqualTo(BigDecimal("18446744073709551616"))
    }

    @Test
    fun `a floating point number becomes the decimal that its text shows`() {
        // expect: 0.1, and not the exact value of the double, which starts with 0.10000000000000000555
        assertThat(0.1.decimal()).isEqualTo(BigDecimal("0.1"))
        assertThat(0.1f.decimal()).isEqualTo(BigDecimal("0.1"))
        assertThat((-1.5).decimal()).isEqualTo(BigDecimal("-1.5"))
        assertThat(1e30.decimal()).isEqualByComparingTo(BigDecimal("1E+30"))
    }

    @Test
    fun `the smallest and largest floating point numbers become a decimal`() {
        // expect
        assertThat(Double.MIN_VALUE.decimal()).isEqualTo(BigDecimal("4.9E-324"))
        assertThat(Double.MAX_VALUE.decimal()).isEqualTo(BigDecimal("1.7976931348623157E+308"))
        assertThat(Float.MIN_VALUE.decimal()).isEqualTo(BigDecimal("1.4E-45"))
        assertThat(Float.MAX_VALUE.decimal()).isEqualTo(BigDecimal("3.4028235E+38"))
    }

    @Test
    fun `a negative floating point zero has the digits of zero`() {
        // expect
        assertThat((-0.0).decimal()?.let(Digits::of)).isEqualTo(digits("0"))
        assertThat((-0.0f).decimal()?.let(Digits::of)).isEqualTo(digits("0"))
    }

    @TestFactory
    fun `a floating point number that is not finite has no decimal`(): List<DynamicTest> =
        listOf(
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
        ).map { number ->
            dynamicTest("the ${number.javaClass.simpleName} $number has no decimal") {
                assertThat(number.decimal()).isNull()
            }
        }

    @Test
    fun `a whole number of any size becomes a decimal`() {
        // expect
        assertThat(1.toByte().decimal()).isEqualTo(BigDecimal("1"))
        assertThat(2.toShort().decimal()).isEqualTo(BigDecimal("2"))
        assertThat((-3).decimal()).isEqualTo(BigDecimal("-3"))
        assertThat(Long.MIN_VALUE.decimal()).isEqualTo(BigDecimal("-9223372036854775808"))
    }

    @Test
    fun `a number of any other class becomes the decimal that its text shows`() {
        // given
        val adder = DoubleAdder().apply { add(1.5) }

        // expect
        assertThat(AtomicInteger(5).decimal()).isEqualTo(BigDecimal("5"))
        assertThat(AtomicLong(Long.MAX_VALUE).decimal()).isEqualTo(BigDecimal("9223372036854775807"))
        assertThat(adder.decimal()).isEqualTo(BigDecimal("1.5"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["NaN", "Infinity", "-Infinity", "1/3", "0x1p3", "1E+99999999999", ""])
    fun `a number of any other class has no decimal when its text is not a decimal`(text: String) {
        // expect
        assertThat(TextNumber { text }.decimal()).isNull()
    }

    @Test
    fun `a number whose text cannot be read has no decimal`() {
        // given
        val broken = TextNumber { error("no text") }

        // expect
        assertThat(broken.decimal()).isNull()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number  | unscaled | scale",
            "1.20    | 12       | 1",
            "100     | 1        | -2",
            "-1050.0 | -105     | -1",
            "0.005   | 5        | 3",
        ],
    )
    fun `digits have no trailing zeros`(
        number: String,
        unscaled: BigInteger,
        scale: Long,
    ) {
        // expect
        assertThat(parts(number)).isEqualTo(unscaled to scale)
    }

    @Test
    fun `equal numbers have equal digits, however they are written`() {
        // given
        val hundreds = listOf("100", "100.00", "1E+2", "10E+1", "1000E-1")

        // when
        val distinct = hundreds.map(::digits).toSet()

        // then
        assertThat(distinct).hasSize(1)
        assertThat(digits("100")).isNotEqualTo(digits("10"))
        assertThat(digits("100")).isNotEqualTo(digits("-100"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["0", "0.00", "-0.0", "0E+2147483647", "0E-2147483647"])
    fun `zero has the same digits at any scale`(zero: String) {
        // expect
        assertThat(parts(zero)).isEqualTo(BigInteger.ZERO to 0L)
    }

    @Test
    fun `a scale beyond an Int does not overflow`() {
        // expect
        assertThat(parts("100E+2147483647")).isEqualTo(BigInteger.ONE to -2_147_483_649L)
        assertThat(parts("1E-2147483647")).isEqualTo(BigInteger.ONE to 2_147_483_647L)
    }

    @Test
    fun `the smallest scale of a decimal does not overflow`() {
        // given: 1E+2147483648
        val huge = Digits.of(BigDecimal(BigInteger.ONE, Int.MIN_VALUE))

        // expect
        assertThat(huge.scale).isEqualTo(-2_147_483_648L)
        assertThat(huge.fractionDigits).isEqualTo(0L)
        assertThat(huge.wholeDigits).isEqualTo(2_147_483_649L)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number        | count",
            "1.20          | 1",
            "-1.234        | 3",
            "0.005         | 3",
            "1E-2147483647 | 2147483647",
        ],
    )
    fun `fraction digits are counted without trailing zeros`(
        number: String,
        count: Long,
    ) {
        // expect
        assertThat(digits(number).fractionDigits).isEqualTo(count)
    }

    @ParameterizedTest
    @ValueSource(strings = ["0", "7", "7.00", "100"])
    fun `a whole number has no fraction digits`(number: String) {
        // expect
        assertThat(digits(number).fractionDigits).isEqualTo(0L)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number          | count",
            "7               | 1",
            "100             | 3",
            "123.45          | 3",
            "-99.9           | 2",
            "100E+2147483647 | 2147483650",
        ],
    )
    fun `whole digits are counted with trailing zeros and without the sign`(
        number: String,
        count: Long,
    ) {
        // expect
        assertThat(digits(number).wholeDigits).isEqualTo(count)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | count",
            "0      | 0",
            "0.00   | 0",
            "0.5    | 0",
            "0.05   | -1",
            "0.005  | -2",
        ],
    )
    fun `a number below one has no whole digits, and a negative count for zeros after the point`(
        number: String,
        count: Long,
    ) {
        // expect
        assertThat(digits(number).wholeDigits).isEqualTo(count)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | factor | multiple",
            "6      | 3      | true",
            "7      | 3      | false",
            "3      | 6      | false",
            "7      | 1      | true",
        ],
    )
    fun `a multiple of a factor leaves no remainder`(
        number: String,
        factor: String,
        multiple: Boolean,
    ) {
        // expect
        assertThat(isMultiple(number, factor)).isEqualTo(multiple)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | factor | multiple",
            "1      | 0.5    | true",
            "1      | 0.3    | false",
            "1200   | 100    | true",
            "100    | 30     | false",
            "0.35   | 0.1    | false",
            "10     | 100    | false",
        ],
    )
    fun `a multiple is found when the number and the factor have different scales`(
        number: String,
        factor: String,
        multiple: Boolean,
    ) {
        // expect: 0.35 and 10 end at a smaller decimal place than their factor
        assertThat(isMultiple(number, factor)).isEqualTo(multiple)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | factor | multiple",
            "-6     | 3      | true",
            "6      | -3     | true",
            "-6     | -3     | true",
            "-7     | 3      | false",
            "7      | -3     | false",
        ],
    )
    fun `the sign makes no difference for a multiple`(
        number: String,
        factor: String,
        multiple: Boolean,
    ) {
        // expect
        assertThat(isMultiple(number, factor)).isEqualTo(multiple)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | factor | multiple",
            "0      | 3      | true",
            "0.00   | 100    | true",
            "0      | -0.1   | true",
        ],
    )
    fun `zero is a multiple of every factor`(
        number: String,
        factor: String,
        multiple: Boolean,
    ) {
        // expect
        assertThat(isMultiple(number, factor)).isEqualTo(multiple)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | factor | multiple",
            "0      | 0      | true",
            "0.00   | 0      | true",
            "6      | 0      | false",
            "-6     | 0.00   | false",
            "0.5    | 0      | false",
            "100    | 0      | false",
        ],
    )
    fun `only zero is a multiple of zero`(
        number: String,
        factor: String,
        multiple: Boolean,
    ) {
        // expect
        assertThat(isMultiple(number, factor)).isEqualTo(multiple)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number        | factor        | multiple",
            "1E+2147483647 | 5             | true",
            "1E+2147483647 | 3             | false",
            "3E+2147483647 | 3E-2147483647 | true",
            "1E-2147483647 | 5             | false",
        ],
    )
    fun `a multiple is found for a number that is too large to write out`(
        number: String,
        factor: String,
        multiple: Boolean,
    ) {
        // expect
        assertThat(isMultiple(number, factor)).isEqualTo(multiple)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number               | factor               | multiple",
            "55340232221128654848 | 18446744073709551616 | true",
            "55340232221128654849 | 18446744073709551616 | false",
            "18446744073709551616 | 55340232221128654848 | false",
        ],
    )
    fun `a multiple is found when the number and the factor are beyond a Long`(
        number: String,
        factor: String,
        multiple: Boolean,
    ) {
        // expect: 18446744073709551616 is 2^64, and 55340232221128654848 is three times that number
        assertThat(isMultiple(number, factor)).isEqualTo(multiple)
    }

    @Test
    fun `a difference in scale of 2^32 does not become zero`() {
        // given: 1E+2147483649, and factors with the largest scale
        val huge = Digits.of(BigDecimal(BigInteger.TEN, Int.MIN_VALUE))
        val five = Digits.of(BigDecimal(BigInteger("5"), Int.MAX_VALUE))
        val three = Digits.of(BigDecimal(BigInteger("3"), Int.MAX_VALUE))

        // expect
        assertThat(five.scale - huge.scale).isEqualTo(1L shl 32)
        assertThat(huge.isMultipleOf(five)).isTrue()
        assertThat(huge.isMultipleOf(three)).isFalse()
    }

    @Test
    fun `a multiple is what leaves no remainder in a decimal, for any scale and sign`() {
        // given
        val numbers = decimals(unscaled = -50L..50L, scales = -2..3)
        val factors = decimals(unscaled = -12L..12L, scales = -2..2).filter { it.signum() != 0 }

        // when
        val different =
            numbers.flatMap { number ->
                factors.filter { factor ->
                    val multiple = Digits.of(number).isMultipleOf(Digits.of(factor))
                    multiple != (number.remainder(factor).signum() == 0)
                }
            }

        // then
        assertThat(different).isEmpty()
    }

    private fun digits(number: String): Digits = Digits.of(BigDecimal(number))

    private fun parts(number: String): Pair<BigInteger, Long> = digits(number).let { it.unscaled to it.scale }

    private fun decimals(
        unscaled: LongRange,
        scales: IntRange,
    ): List<BigDecimal> = scales.flatMap { scale -> unscaled.map { BigDecimal.valueOf(it, scale) } }

    private fun isMultiple(
        number: String,
        factor: String,
    ): Boolean = digits(number).isMultipleOf(digits(factor))

    /** A number of a class that the JDK does not have, which only its [text] describes. */
    private class TextNumber(
        private val text: () -> String,
    ) : Number() {
        override fun toByte(): Byte = 0

        override fun toShort(): Short = 0

        override fun toInt(): Int = 0

        override fun toLong(): Long = 0

        override fun toFloat(): Float = 0f

        override fun toDouble(): Double = 0.0

        override fun toString(): String = text()
    }
}
