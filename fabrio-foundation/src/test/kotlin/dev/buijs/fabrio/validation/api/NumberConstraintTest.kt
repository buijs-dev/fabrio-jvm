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

import dev.buijs.fabrio.validation.api.NumberConstraint.ExclusiveMaximum
import dev.buijs.fabrio.validation.api.NumberConstraint.ExclusiveMinimum
import dev.buijs.fabrio.validation.api.NumberConstraint.Maximum
import dev.buijs.fabrio.validation.api.NumberConstraint.Minimum
import dev.buijs.fabrio.validation.api.NumberConstraint.MultipleOf
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.math.BigInteger
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.DoubleAdder
import kotlin.random.Random

/** Tests the bounds and factors of numbers directly, without the [Constraints] that collect their failures. */
class NumberConstraintTest {
    @Test
    fun `the code of a number constraint is its keyword in the contract`() {
        // expect
        assertThat(everyConstraint("1").map { it.code })
            .containsExactly("minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf")
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "bound | number | accepted",
            "1.5   | -2     | false",
            "1.5   | 1.49   | false",
            "1.5   | 1.5    | true",
            "1.5   | 1.51   | true",
            "-1.5  | -2     | false",
            "-1.5  | -1.5   | true",
            "-1.5  | -1.49  | true",
            "-1.5  | 0      | true",
        ],
    )
    fun `minimum accepts the bound and every number above it`(
        bound: String,
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(Minimum(bound).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "bound | number | accepted",
            "1.5   | -2     | true",
            "1.5   | 1.49   | true",
            "1.5   | 1.5    | true",
            "1.5   | 1.51   | false",
            "-1.5  | -2     | true",
            "-1.5  | -1.5   | true",
            "-1.5  | -1.49  | false",
            "-1.5  | 0      | false",
        ],
    )
    fun `maximum accepts the bound and every number below it`(
        bound: String,
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(Maximum(bound).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "bound | number | accepted",
            "1.5   | -2     | false",
            "1.5   | 1.49   | false",
            "1.5   | 1.5    | false",
            "1.5   | 1.51   | true",
            "-1.5  | -2     | false",
            "-1.5  | -1.5   | false",
            "-1.5  | -1.49  | true",
            "-1.5  | 0      | true",
        ],
    )
    fun `exclusiveMinimum accepts every number above the bound, but not the bound`(
        bound: String,
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(ExclusiveMinimum(bound).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "bound | number | accepted",
            "1.5   | -2     | true",
            "1.5   | 1.49   | true",
            "1.5   | 1.5    | false",
            "1.5   | 1.51   | false",
            "-1.5  | -2     | true",
            "-1.5  | -1.5   | false",
            "-1.5  | -1.49  | false",
            "-1.5  | 0      | false",
        ],
    )
    fun `exclusiveMaximum accepts every number below the bound, but not the bound`(
        bound: String,
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(ExclusiveMaximum(bound).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @ValueSource(strings = ["100", "100.00", "+100", "100.", "1E2", "1e+2", "1000E-1"])
    fun `a bound equals the same value in any notation`(bound: String) {
        // given
        val hundred = BigDecimal("100")
        val below = BigDecimal("99.99")
        val above = BigDecimal("100.01")

        // expect
        assertThat(Minimum(bound).isSatisfiedBy(hundred)).isTrue()
        assertThat(Minimum(bound).isSatisfiedBy(below)).isFalse()
        assertThat(Maximum(bound).isSatisfiedBy(hundred)).isTrue()
        assertThat(Maximum(bound).isSatisfiedBy(above)).isFalse()
        assertThat(ExclusiveMinimum(bound).isSatisfiedBy(hundred)).isFalse()
        assertThat(ExclusiveMinimum(bound).isSatisfiedBy(above)).isTrue()
        assertThat(ExclusiveMaximum(bound).isSatisfiedBy(hundred)).isFalse()
        assertThat(ExclusiveMaximum(bound).isSatisfiedBy(below)).isTrue()
        assertThat(MultipleOf(bound).isSatisfiedBy(BigDecimal("3E+2"))).isTrue()
        assertThat(MultipleOf(bound).isSatisfiedBy(BigDecimal("50"))).isFalse()
    }

    @TestFactory
    fun `a negative zero equals zero`(): List<DynamicTest> =
        listOf<Number>(-0.0, -0.0f, BigDecimal("-0.00")).map { zero ->
            dynamicTest("the ${zero.javaClass.simpleName} $zero equals 0") {
                assertThat(Minimum("0").isSatisfiedBy(zero)).isTrue()
                assertThat(Maximum("0").isSatisfiedBy(zero)).isTrue()
                assertThat(ExclusiveMinimum("0").isSatisfiedBy(zero)).isFalse()
                assertThat(ExclusiveMaximum("0").isSatisfiedBy(zero)).isFalse()
            }
        }

    @Test
    fun `a bound of negative zero equals zero`() {
        // expect
        assertThat(Minimum("-0").isSatisfiedBy(0)).isTrue()
        assertThat(ExclusiveMinimum("-0.0").isSatisfiedBy(0)).isFalse()
    }

    @TestFactory
    fun `a number of any class is compared by its value`(): List<DynamicTest> =
        listOf<Number>(
            2.toByte(),
            2.toShort(),
            2,
            2L,
            2.0f,
            2.0,
            BigInteger.TWO,
            BigDecimal("2.00"),
            AtomicInteger(2),
        ).map { two ->
            dynamicTest("the ${two.javaClass.simpleName} $two has the value 2") {
                assertThat(Minimum("2").isSatisfiedBy(two)).isTrue()
                assertThat(Minimum("2.1").isSatisfiedBy(two)).isFalse()
                assertThat(Maximum("2").isSatisfiedBy(two)).isTrue()
                assertThat(Maximum("1.9").isSatisfiedBy(two)).isFalse()
                assertThat(ExclusiveMinimum("2").isSatisfiedBy(two)).isFalse()
                assertThat(ExclusiveMaximum("2").isSatisfiedBy(two)).isFalse()
                assertThat(MultipleOf("0.5").isSatisfiedBy(two)).isTrue()
                assertThat(MultipleOf("3").isSatisfiedBy(two)).isFalse()
            }
        }

    @Test
    fun `a number of an unknown class keeps its fraction`() {
        // given
        val adder = DoubleAdder().apply { add(1.5) }

        // expect
        assertThat(Maximum("1").isSatisfiedBy(adder)).isFalse()
        assertThat(ExclusiveMinimum("1").isSatisfiedBy(adder)).isTrue()
        assertThat(MultipleOf("1").isSatisfiedBy(adder)).isFalse()
    }

    @Test
    fun `a floating point number has the value that its text shows`() {
        // expect: 0.1 as a binary fraction is a little more than 0.1
        assertThat(Maximum("0.1").isSatisfiedBy(0.1)).isTrue()
        assertThat(Maximum("0.1").isSatisfiedBy(0.1f)).isTrue()
        assertThat(MultipleOf("0.1").isSatisfiedBy(0.7)).isTrue()
        assertThat(MultipleOf("0.01").isSatisfiedBy(1.15f)).isTrue()
        // The sum shows as 0.30000000000000004.
        assertThat(Maximum("0.3").isSatisfiedBy(0.1 + 0.2)).isFalse()
        assertThat(MultipleOf("0.1").isSatisfiedBy(0.1 + 0.2)).isFalse()
    }

    @Test
    fun `a number beyond the exact range of a double is compared exactly`() {
        // given
        val beyondLong = BigInteger.TWO.pow(64)

        // expect
        assertThat(ExclusiveMaximum("9223372036854775807").isSatisfiedBy(Long.MAX_VALUE - 1)).isTrue()
        assertThat(Maximum("9223372036854775806").isSatisfiedBy(Long.MAX_VALUE)).isFalse()
        assertThat(Minimum("-9223372036854775807").isSatisfiedBy(Long.MIN_VALUE)).isFalse()
        assertThat(MultipleOf("2").isSatisfiedBy(Long.MAX_VALUE)).isFalse()
        assertThat(Minimum("18446744073709551616").isSatisfiedBy(beyondLong)).isTrue()
        assertThat(Minimum("18446744073709551617").isSatisfiedBy(beyondLong)).isFalse()
    }

    @Test
    fun `the smallest double is above zero`() {
        // expect
        assertThat(ExclusiveMinimum("0").isSatisfiedBy(Double.MIN_VALUE)).isTrue()
        assertThat(Maximum("0").isSatisfiedBy(Double.MIN_VALUE)).isFalse()
        assertThat(ExclusiveMaximum("0").isSatisfiedBy(-Double.MIN_VALUE)).isTrue()
    }

    @TestFactory
    fun `a number that is not finite fails every constraint`(): List<DynamicTest> =
        listOf(
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
        ).flatMap { number ->
            everyConstraint("1").map { constraint ->
                dynamicTest("the ${number.javaClass.simpleName} $number fails ${constraint.code}") {
                    assertThat(constraint.isSatisfiedBy(number)).isFalse()
                }
            }
        }

    @Test
    fun `an extreme exponent is compared by its value`() {
        // given
        val huge = BigDecimal("1E+2147483647")
        val tiny = BigDecimal("1E-2147483647")

        // expect
        assertThat(ExclusiveMinimum("1E+2147483646").isSatisfiedBy(huge)).isTrue()
        assertThat(Minimum("1.5E+2147483647").isSatisfiedBy(huge)).isFalse()
        assertThat(ExclusiveMaximum("0").isSatisfiedBy(huge.negate())).isTrue()
        assertThat(ExclusiveMinimum("0").isSatisfiedBy(tiny)).isTrue()
        assertThat(ExclusiveMaximum("1E-2147483646").isSatisfiedBy(tiny)).isTrue()
        assertThat(MultipleOf("1E-2147483647").isSatisfiedBy(huge)).isTrue()
        assertThat(MultipleOf("1E+2147483647").isSatisfiedBy(tiny)).isFalse()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "factor | number | accepted",
            "3      | -6     | true",
            "3      | -4     | false",
            "3      | -3     | true",
            "3      | 1      | false",
            "3      | 3      | true",
            "3      | 4      | false",
            "3      | 6.0    | true",
            "3      | 6.3    | false",
            "3      | 9      | true",
        ],
    )
    fun `multipleOf accepts whole multiples of either sign`(
        factor: String,
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(MultipleOf(factor).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @ValueSource(strings = ["0.001", "1", "7", "1E+30"])
    fun `zero is a multiple of every factor`(factor: String) {
        // expect
        assertThat(MultipleOf(factor).isSatisfiedBy(0)).isTrue()
        assertThat(MultipleOf(factor).isSatisfiedBy(-0.0)).isTrue()
        assertThat(MultipleOf(factor).isSatisfiedBy(BigDecimal("0.000"))).isTrue()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "factor | number | accepted",
            "2.5    | 0.5    | false",
            "2.5    | 1.25   | false",
            "2.5    | 2.5    | true",
            "2.5    | 2.50   | true",
        ],
    )
    fun `a number is a multiple of itself, but not of a larger number`(
        factor: String,
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(MultipleOf(factor).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "factor | number | accepted",
            "0.01   | 1      | true",
            "0.01   | 1.1    | true",
            "0.01   | 1.15   | true",
            "0.01   | 1.155  | false",
            "0.25   | 0.1    | false",
            "0.25   | 0.5    | true",
            "0.25   | 0.75   | true",
            "0.25   | 1      | true",
            "0.25   | 1.3    | false",
            "1.5    | 1      | false",
            "1.5    | 2      | false",
            "1.5    | 3      | true",
            "1.5    | 4.5    | true",
        ],
    )
    fun `a fractional factor accepts numbers that divide without a remainder`(
        factor: String,
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(MultipleOf(factor).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @TestFactory
    fun `a bound that is not a decimal fails when the constraint is created`(): List<DynamicTest> =
        FACTORIES.flatMap { (code, create) ->
            NOT_A_DECIMAL.map { bound ->
                dynamicTest("$code of '$bound' fails") {
                    assertThatThrownBy { create(bound) }
                        .isInstanceOf(IllegalArgumentException::class.java)
                        .hasMessage("The value of $code must be a decimal, but was '$bound'")
                }
            }
        }

    @ParameterizedTest
    @ValueSource(strings = ["0", "0.00", "-0", "0E+5", "-0.1", "-2"])
    fun `a factor must be above zero`(factor: String) {
        // expect
        assertThatThrownBy { MultipleOf(factor) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("The value of multipleOf must be greater than 0, but was '$factor'")
    }

    @Test
    fun `a number whose scale without trailing zeros is outside an Int is checked as any other`() {
        // given: 1E+2147483649
        val huge = BigDecimal("100E+2147483647")

        // expect
        assertThat(Minimum("100").isSatisfiedBy(huge)).isTrue()
        assertThat(Maximum("100").isSatisfiedBy(huge)).isFalse()
        assertThat(MultipleOf("5").isSatisfiedBy(huge)).isTrue()
        assertThat(MultipleOf("3").isSatisfiedBy(huge)).isFalse()
    }

    @Test
    @Timeout(2)
    fun `a number of millions of digits is checked without writing it out`() {
        // given
        val huge = BigDecimal("1E+10000000")

        // expect
        assertThat(MultipleOf("0.5").isSatisfiedBy(huge)).isTrue()
        assertThat(MultipleOf("3").isSatisfiedBy(huge)).isFalse()
        assertThat(MultipleOf("3").isSatisfiedBy(BigDecimal("1E-10000000"))).isFalse()
    }

    @Test
    fun `a multiple of a factor is one without a remainder, for any scale and sign`() {
        // given
        val random = Random(1)
        val pairs =
            List(20_000) {
                val value = BigDecimal(BigInteger.valueOf(random.nextLong(-5000, 5000)), random.nextInt(-3, 5))
                val factor = BigDecimal(BigInteger.valueOf(random.nextLong(1, 60)), random.nextInt(-2, 4))
                value to factor
            }

        // when
        val different =
            pairs.filter { (value, factor) ->
                val multiple = MultipleOf(factor.toString()).isSatisfiedBy(value)
                multiple != (value.remainder(factor).signum() == 0)
            }

        // then
        assertThat(different).isEmpty()
    }

    private fun everyConstraint(bound: String): List<NumberConstraint> = FACTORIES.values.map { it(bound) }

    private companion object {
        /** The constructors of the constraints with a bound, by the code of each constraint. */
        val FACTORIES =
            mapOf<String, (String) -> NumberConstraint>(
                FieldError.MINIMUM to ::Minimum,
                FieldError.MAXIMUM to ::Maximum,
                FieldError.EXCLUSIVE_MINIMUM to ::ExclusiveMinimum,
                FieldError.EXCLUSIVE_MAXIMUM to ::ExclusiveMaximum,
                FieldError.MULTIPLE_OF to ::MultipleOf,
            )

        /** Texts that are no decimal. The exponent of the last one is beyond an [Int]. */
        val NOT_A_DECIMAL =
            listOf(
                "",
                " 1",
                "1 ",
                "abc",
                "1,5",
                "1_000",
                "--1",
                ".",
                "1E",
                "1f",
                "0x1p3",
                "NaN",
                "Infinity",
                "1E+99999999999",
            )
    }
}
