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

import dev.buijs.fabrio.validation.api.Constraint.MaxItems
import dev.buijs.fabrio.validation.api.Constraint.MaxLength
import dev.buijs.fabrio.validation.api.Constraint.MinItems
import dev.buijs.fabrio.validation.api.Constraint.MinLength
import dev.buijs.fabrio.validation.api.Constraint.Pattern
import dev.buijs.fabrio.validation.api.Constraint.Precision
import dev.buijs.fabrio.validation.api.Constraint.UniqueItems
import org.assertj.core.api.Assertions.assertThat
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

/**
 * Tests the constraints on strings, collections and decimals directly, without the [Constraints] that collect their
 * failures.
 */
class ConstraintTest {
    @Test
    fun `the code of a constraint is its keyword in the contract`() {
        // given
        val constraints =
            listOf(
                MinLength(1),
                MaxLength(1),
                Pattern(Regex("a")),
                MinItems(1),
                MaxItems(1),
                UniqueItems<String>(),
                Precision(1, 0),
            )

        // expect
        assertThat(constraints.map { it.code })
            .containsExactly("minLength", "maxLength", "pattern", "minItems", "maxItems", "uniqueItems", "precision")
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "text | accepted",
            "''   | false",
            "a    | false",
            "ab   | true",
            "abc  | true",
        ],
    )
    fun `minLength accepts a string of exactly the bound and longer`(
        text: String,
        accepted: Boolean,
    ) {
        // expect
        assertThat(MinLength(2).isSatisfiedBy(text)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "text | accepted",
            "''   | true",
            "a    | true",
            "ab   | true",
            "abc  | false",
        ],
    )
    fun `maxLength accepts a string of exactly the bound and shorter`(
        text: String,
        accepted: Boolean,
    ) {
        // expect
        assertThat(MaxLength(2).isSatisfiedBy(text)).isEqualTo(accepted)
    }

    @Test
    fun `a length of zero is a valid bound`() {
        // expect
        assertThat(MinLength(0).isSatisfiedBy("")).isTrue()
        assertThat(MaxLength(0).isSatisfiedBy("")).isTrue()
        assertThat(MaxLength(0).isSatisfiedBy("a")).isFalse()
    }

    @Test
    fun `the largest length is a valid bound`() {
        // expect
        assertThat(MinLength(Int.MAX_VALUE).isSatisfiedBy("a")).isFalse()
        assertThat(MaxLength(Int.MAX_VALUE).isSatisfiedBy("a")).isTrue()
    }

    @TestFactory
    fun `a length counts code points, not UTF-16 code units or visible characters`(): List<DynamicTest> =
        listOf(
            lengthTest("an emoji of two code units", "😀", 1),
            lengthTest("a flag", "🇳🇱", 2),
            lengthTest("a family of three, joined by two zero width joiners", FAMILY, 5),
            lengthTest("an e with a combining accent", E_WITH_COMBINING_ACCENT, 2),
            lengthTest("the same letter as one code point", E_ACUTE, 1),
        )

    @TestFactory
    fun `a surrogate without its other half counts as one code point`(): List<DynamicTest> =
        listOf(
            lengthTest("a high surrogate", textOf(0xD83D), 1),
            lengthTest("a low surrogate", textOf(0xDE00), 1),
            lengthTest("two surrogates in the wrong order", textOf(0xDE00, 0xD83D), 2),
        )

    @TestFactory
    fun `a length counts white space and invisible characters`(): List<DynamicTest> =
        listOf(
            lengthTest("only spaces", "   ", 3),
            lengthTest("spaces around a letter", " a ", 3),
            lengthTest("a line break of two characters", "\r\n", 2),
            lengthTest("a null character", textOf(0), 1),
            lengthTest("a zero width space", textOf(0x200B), 1),
        )

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "text | accepted",
            "AB   | true",
            "ABxx | true",
            "xABx | true",
            "xxAB | true",
            "AxB  | false",
            "ab   | false",
            "''   | false",
        ],
    )
    fun `a pattern without anchors matches at any place`(
        text: String,
        accepted: Boolean,
    ) {
        // expect
        assertThat(Pattern(Regex("[A-Z]{2}")).isSatisfiedBy(text)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "regex | text | accepted",
            "^AB   | AB   | true",
            "^AB   | ABx  | true",
            "^AB   | xAB  | false",
            "AB\\z  | AB   | true",
            "AB\\z  | ABx  | false",
            "AB\\z  | xAB  | true",
            "^AB\\z | AB   | true",
            "^AB\\z | ABx  | false",
            "^AB\\z | xAB  | false",
        ],
    )
    fun `an anchor ties a pattern to its own side only`(
        regex: String,
        text: String,
        accepted: Boolean,
    ) {
        // expect
        assertThat(Pattern(Regex(regex)).isSatisfiedBy(text)).isEqualTo(accepted)
    }

    @Test
    fun `a final line break passes a dollar sign, but not the end of the input`() {
        // expect: a dollar sign in Java also matches before a final line break, so generated code uses \z
        assertThat(Pattern(Regex("^[A-Z]+$")).isSatisfiedBy("AB\n")).isTrue()
        assertThat(Pattern(Regex("^[A-Z]+\\z")).isSatisfiedBy("AB\n")).isFalse()
    }

    @Test
    fun `an empty string matches only a pattern that admits it`() {
        // expect
        assertThat(Pattern(Regex("")).isSatisfiedBy("")).isTrue()
        assertThat(Pattern(Regex("a*")).isSatisfiedBy("")).isTrue()
        assertThat(Pattern(Regex("^\\z")).isSatisfiedBy("")).isTrue()
        assertThat(Pattern(Regex("a+")).isSatisfiedBy("")).isFalse()
        assertThat(Pattern(Regex(".")).isSatisfiedBy("")).isFalse()
    }

    @Test
    fun `an empty pattern matches every string`() {
        // expect
        assertThat(Pattern(Regex("")).isSatisfiedBy("anything")).isTrue()
    }

    @Test
    fun `a pattern keeps the options of its regex`() {
        // expect
        assertThat(Pattern(Regex("^ab\\z")).isSatisfiedBy("AB")).isFalse()
        assertThat(Pattern(Regex("^ab\\z", RegexOption.IGNORE_CASE)).isSatisfiedBy("AB")).isTrue()
        assertThat(Pattern(Regex("^b")).isSatisfiedBy("a\nb")).isFalse()
        assertThat(Pattern(Regex("^b", RegexOption.MULTILINE)).isSatisfiedBy("a\nb")).isTrue()
    }

    @Test
    fun `a pattern matches code points, as a length counts them`() {
        // expect
        assertThat(Pattern(Regex("^.\\z")).isSatisfiedBy("😀")).isTrue()
        assertThat(Pattern(Regex("^.\\z")).isSatisfiedBy("🇳🇱")).isFalse()
        assertThat(Pattern(Regex("^.{2}\\z")).isSatisfiedBy("🇳🇱")).isTrue()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "size | accepted",
            "0    | false",
            "1    | false",
            "2    | true",
            "3    | true",
        ],
    )
    fun `minItems accepts a collection of exactly the bound and larger`(
        size: Int,
        accepted: Boolean,
    ) {
        // given
        val items = List(size) { it }

        // expect
        assertThat(MinItems(2).isSatisfiedBy(items)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "size | accepted",
            "0    | true",
            "1    | true",
            "2    | true",
            "3    | false",
        ],
    )
    fun `maxItems accepts a collection of exactly the bound and smaller`(
        size: Int,
        accepted: Boolean,
    ) {
        // given
        val items = List(size) { it }

        // expect
        assertThat(MaxItems(2).isSatisfiedBy(items)).isEqualTo(accepted)
    }

    @Test
    fun `a size of zero is a valid bound`() {
        // expect
        assertThat(MinItems(0).isSatisfiedBy(emptyList<Int>())).isTrue()
        assertThat(MaxItems(0).isSatisfiedBy(emptyList<Int>())).isTrue()
        assertThat(MaxItems(0).isSatisfiedBy(listOf(1))).isFalse()
    }

    @Test
    fun `the largest size is a valid bound`() {
        // expect
        assertThat(MinItems(Int.MAX_VALUE).isSatisfiedBy(listOf(1))).isFalse()
        assertThat(MaxItems(Int.MAX_VALUE).isSatisfiedBy(listOf(1))).isTrue()
    }

    @Test
    fun `a size counts null and equal elements`() {
        // given
        val nulls = listOf(null, null)
        val equal = listOf("a", "a")

        // expect
        assertThat(MinItems(2).isSatisfiedBy(nulls)).isTrue()
        assertThat(MaxItems(1).isSatisfiedBy(nulls)).isFalse()
        assertThat(MinItems(2).isSatisfiedBy(equal)).isTrue()
        assertThat(MaxItems(1).isSatisfiedBy(equal)).isFalse()
    }

    @Test
    fun `a size counts the elements of a set`() {
        // given
        val one = setOf("a")
        val two = setOf("a", "b")

        // expect
        assertThat(MinItems(2).isSatisfiedBy(two)).isTrue()
        assertThat(MinItems(2).isSatisfiedBy(one)).isFalse()
        assertThat(MaxItems(1).isSatisfiedBy(two)).isFalse()
        assertThat(MaxItems(1).isSatisfiedBy(one)).isTrue()
    }

    @Test
    fun `a list of no or one element has unique items`() {
        // expect
        assertThat(unique()).isTrue()
        assertThat(unique("a")).isTrue()
        assertThat(unique(null)).isTrue()
    }

    @Test
    fun `equal elements are not unique at any place in the list`() {
        // expect
        assertThat(unique("a", "b", "c")).isTrue()
        assertThat(unique("a", "a", "b")).isFalse()
        assertThat(unique("a", "b", "b")).isFalse()
        assertThat(unique("a", "b", "a")).isFalse()
        assertThat(unique("a", "a", "a")).isFalse()
    }

    @Test
    fun `null equals only null`() {
        // expect
        assertThat(unique(null, null)).isFalse()
        assertThat(unique(null, "null", "", 0, false, emptyList<Int>())).isTrue()
    }

    @Test
    fun `strings are equal only when all their code points are`() {
        // expect
        assertThat(unique("a", "A")).isTrue()
        assertThat(unique("a", "a ")).isTrue()
        // The same visible letter in two forms.
        assertThat(unique(E_ACUTE, E_WITH_COMBINING_ACCENT)).isTrue()
    }

    @Test
    fun `different elements with the same hash code are unique`() {
        // given
        val first = "Aa"
        val second = "BB"

        // expect
        assertThat(first).hasSameHashCodeAs(second)
        assertThat(unique(first, second)).isTrue()
    }

    @Test
    fun `values of different JSON types are unique`() {
        // expect
        assertThat(unique(1, "1", true, "true", listOf(1), mapOf("1" to 1))).isTrue()
    }

    @TestFactory
    fun `a number equals the same value of any other number class`(): List<DynamicTest> =
        listOf<Number>(
            1,
            1L,
            1.toShort(),
            1.toByte(),
            1.0,
            1.0f,
            BigInteger.ONE,
            BigDecimal("1.00"),
            AtomicInteger(1),
        ).map { one ->
            dynamicTest("the ${one.javaClass.simpleName} $one equals a decimal of 1") {
                assertThat(unique(BigDecimal.ONE, one)).isFalse()
            }
        }

    @Test
    fun `a number is compared by its value, however it is written`() {
        // expect
        assertThat(unique(100, BigDecimal("1E+2"))).isFalse()
        assertThat(unique(0.1, 0.1f)).isFalse()
        assertThat(unique(0.1, BigDecimal("0.10"))).isFalse()
        assertThat(unique(0.0, -0.0)).isFalse()
        assertThat(unique(1, -1)).isTrue()
        assertThat(unique(1, 10, 100)).isTrue()
    }

    @Test
    fun `large numbers that differ by one are unique`() {
        // given
        val large = BigDecimal("1E+30")

        // expect: a double cannot hold the difference
        assertThat(unique(Long.MAX_VALUE, Long.MAX_VALUE - 1)).isTrue()
        assertThat(unique(large, large.add(BigDecimal.ONE))).isTrue()
    }

    @Test
    fun `a number whose scale without trailing zeros is outside an Int is compared by its value`() {
        // given: 1E+2147483649
        val huge = BigDecimal("100E+2147483647")

        // expect
        assertThat(unique(huge, BigDecimal("1000E+2147483646"))).isFalse()
        assertThat(unique(huge, BigDecimal("10E+2147483647"))).isTrue()
        assertThat(unique(BigDecimal("0E+2147483647"), 0)).isFalse()
    }

    @Test
    fun `a number that is not finite equals only itself`() {
        // expect
        assertThat(unique(Double.NaN, Double.NaN)).isFalse()
        assertThat(unique(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY)).isFalse()
        assertThat(unique(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, null, 0, "NaN")).isTrue()
    }

    @Test
    fun `byte arrays are compared by their content`() {
        // expect
        assertThat(unique(byteArrayOf(1, 2), byteArrayOf(1, 2))).isFalse()
        assertThat(unique(byteArrayOf(), byteArrayOf())).isFalse()
        assertThat(unique(byteArrayOf(1, 2), byteArrayOf(2, 1))).isTrue()
        assertThat(unique(byteArrayOf(1), byteArrayOf(1, 0), byteArrayOf())).isTrue()
    }

    @Test
    fun `a byte array never equals a list`() {
        // expect: bytes are a string in JSON, also when there are none
        assertThat(unique(byteArrayOf(), emptyList<Int>())).isTrue()
        assertThat(unique(byteArrayOf(1), listOf(1))).isTrue()
        assertThat(unique(listOf(byteArrayOf()), listOf(emptyList<Int>()))).isTrue()
    }

    @Test
    fun `lists are compared by their elements in order`() {
        // expect
        assertThat(unique(listOf(1, 2), listOf(1.0, 2L))).isFalse()
        assertThat(unique(emptyList<Int>(), emptyList<Int>())).isFalse()
        assertThat(unique(listOf(1, 2), listOf(2, 1))).isTrue()
        assertThat(unique(listOf(1), listOf(1, 1), listOf(1, null), emptyList<Int>())).isTrue()
    }

    @Test
    fun `sets are compared by their elements in any order`() {
        // expect
        assertThat(unique(setOf(1, 2), setOf(2.0, 1L))).isFalse()
        assertThat(unique(emptySet<Int>(), emptySet<Int>())).isFalse()
        assertThat(unique(setOf(byteArrayOf(1)), setOf(byteArrayOf(1)))).isFalse()
        assertThat(unique(setOf(1, 2), setOf(1, 3), setOf(1))).isTrue()
    }

    @Test
    fun `maps are compared by their entries in any order`() {
        // expect
        assertThat(unique(mapOf("a" to 1, "b" to 2), mapOf("b" to 2.0, "a" to 1L))).isFalse()
        assertThat(unique(emptyMap<String, Int>(), emptyMap<String, Int>())).isFalse()
        assertThat(unique(mapOf(1 to "a"), mapOf(BigDecimal("1.0") to "a"))).isFalse()
        assertThat(unique(mapOf("a" to 1), mapOf("b" to 1), mapOf("a" to 2), mapOf("a" to 1, "b" to 1))).isTrue()
    }

    @Test
    fun `a map with a null value differs from a map without the entry`() {
        // expect
        assertThat(unique(mapOf("a" to null), emptyMap<String, Int>())).isTrue()
        assertThat(unique(mapOf("a" to null), mapOf("a" to null))).isFalse()
    }

    @Test
    fun `nested values are compared at every depth`() {
        // given
        fun nested(
            number: Number,
            bytes: ByteArray,
        ) = mapOf("list" to listOf(setOf(number), mapOf("bytes" to bytes)))

        // expect
        assertThat(unique(nested(1, byteArrayOf(1)), nested(BigDecimal("1.0"), byteArrayOf(1)))).isFalse()
        assertThat(unique(nested(1, byteArrayOf(1)), nested(2, byteArrayOf(1)))).isTrue()
        assertThat(unique(nested(1, byteArrayOf(1)), nested(1, byteArrayOf(2)))).isTrue()
        assertThat(unique(nested(Double.NaN, byteArrayOf()), nested(Double.NaN, byteArrayOf()))).isFalse()
    }

    @Test
    fun `an object without a key is compared by its own equality`() {
        // given
        val one = Price(BigDecimal("1"), "EUR")

        // expect
        assertThat(unique(one, one.copy())).isFalse()
        // The equals of a BigDecimal includes its scale, so a class with a decimal needs a key.
        assertThat(unique(one, Price(BigDecimal("1.0"), "EUR"))).isTrue()
        assertThat(unique(Any(), Any())).isTrue()
    }

    @Test
    fun `a key of fields compares an object by the JSON value of those fields`() {
        // given
        val constraint = UniqueItems<Price> { listOf(it.amount, it.currency) }
        val one = Price(BigDecimal("1"), "EUR")

        // expect
        assertThat(constraint.isSatisfiedBy(emptyList())).isTrue()
        assertThat(constraint.isSatisfiedBy(listOf(one, Price(BigDecimal("1.0"), "EUR")))).isFalse()
        assertThat(constraint.isSatisfiedBy(listOf(one, Price(BigDecimal("1"), "USD")))).isTrue()
        assertThat(constraint.isSatisfiedBy(listOf(one, Price(BigDecimal("2"), "EUR")))).isTrue()
    }

    @Test
    fun `a key decides alone whether two elements are equal`() {
        // given
        val prices = listOf(Price(BigDecimal("1"), "EUR"), Price(BigDecimal("2"), "EUR"))

        // expect
        assertThat(UniqueItems<Price> { it.amount }.isSatisfiedBy(prices)).isTrue()
        assertThat(UniqueItems<Price> { it.currency }.isSatisfiedBy(prices)).isFalse()
        // Two keys that are null are equal as well.
        assertThat(UniqueItems<Price> { null }.isSatisfiedBy(prices)).isFalse()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | accepted",
            "0.01   | true",
            "12.34  | true",
            "99.99  | true",
            "0.001  | false",
            "12.345 | false",
            "100    | false",
            "1234   | false",
        ],
    )
    fun `precision limits the digits on each side of the point`(
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect: 1234 and 100 have too many digits before the point, also without a fraction
        assertThat(Precision(4, 2).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | accepted",
            "1.50   | true",
            "1.5    | true",
            "9.9    | true",
            "12     | false",
            "1.55   | false",
        ],
    )
    fun `precision judges a number as if it is written with the full scale`(
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect: the examples of K2.2, where 12 becomes 12.0 and has three digits
        assertThat(Precision(2, 1).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | accepted",
            "-99.99 | true",
            "-0.01  | true",
            "-100   | false",
            "-0.001 | false",
        ],
    )
    fun `precision ignores the sign`(
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(Precision(4, 2).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | accepted",
            "1.2000 | true",
            "012.3  | true",
            "10.0   | true",
            "1E+1   | true",
            "100    | false",
            "1.02   | false",
            "1E+2   | false",
        ],
    )
    fun `precision ignores only zeros that do not change the value`(
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(Precision(3, 1).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | accepted",
            "0      | true",
            "999    | true",
            "1.0    | true",
            "1E+2   | true",
            "1.5    | false",
            "0.1    | false",
            "1000   | false",
            "1E+3   | false",
        ],
    )
    fun `precision without a scale accepts whole numbers only`(
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(Precision(3, 0).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "number | accepted",
            "0.99   | true",
            "-0.99  | true",
            "0.05   | true",
            "1      | false",
            "-1     | false",
            "0.005  | false",
        ],
    )
    fun `precision with an equal scale accepts only numbers between minus one and one`(
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect
        assertThat(Precision(2, 2).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @ParameterizedTest
    @ValueSource(strings = ["0", "0.000", "-0", "0E+2147483647", "0E-2147483647"])
    fun `precision accepts zero at any scale`(zero: BigDecimal) {
        // expect
        assertThat(Precision(1, 0).isSatisfiedBy(zero)).isTrue()
        assertThat(Precision(1, 1).isSatisfiedBy(zero)).isTrue()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "scale | number                                   | accepted",
            "0     | 99999999999999999999999999999999999999   | true",
            "0     | 999999999999999999999999999999999999990  | false",
            "0     | 1E+37                                    | true",
            "0     | 1E+38                                    | false",
            "38    | 0.99999999999999999999999999999999999999 | true",
            "38    | 1E-38                                    | true",
            "38    | 1E-39                                    | false",
            "38    | 1                                        | false",
        ],
    )
    fun `precision holds exactly for the largest decimal of the contract`(
        scale: Int,
        number: BigDecimal,
        accepted: Boolean,
    ) {
        // expect: a decimal of the contract has at most 38 digits
        assertThat(Precision(38, scale).isSatisfiedBy(number)).isEqualTo(accepted)
    }

    @Test
    fun `precision judges a number whose scale without trailing zeros is outside an Int as any other`() {
        // expect: the number is 1E+2147483649
        assertThat(Precision(10, 2).isSatisfiedBy(BigDecimal("100E+2147483647"))).isFalse()
    }

    @ParameterizedTest
    @ValueSource(strings = ["1E+2147483647", "1E-2147483647"])
    @Timeout(2)
    fun `precision judges a number with an extreme exponent without writing it out`(number: BigDecimal) {
        // expect
        assertThat(Precision(10, 2).isSatisfiedBy(number)).isFalse()
    }

    /** Tests that both length constraints count exactly [length] code points in [text], which [name] describes. */
    private fun lengthTest(
        name: String,
        text: String,
        length: Int,
    ): DynamicTest =
        dynamicTest("$name: $length") {
            assertThat(MinLength(length).isSatisfiedBy(text)).isTrue()
            assertThat(MinLength(length + 1).isSatisfiedBy(text)).isFalse()
            assertThat(MaxLength(length).isSatisfiedBy(text)).isTrue()
            assertThat(MaxLength(length - 1).isSatisfiedBy(text)).isFalse()
        }

    private fun unique(vararg elements: Any?): Boolean = UniqueItems<Any?>().isSatisfiedBy(elements.toList())

    private data class Price(
        val amount: BigDecimal,
        val currency: String,
    )

    private companion object {
        val E_ACUTE = textOf(0xE9)
        val E_WITH_COMBINING_ACCENT = textOf(0x65, 0x301)
        val FAMILY = textOf(0x1F468, 0x200D, 0x1F469, 0x200D, 0x1F467)

        fun textOf(vararg codePoints: Int): String = String(codePoints, 0, codePoints.size)
    }
}
