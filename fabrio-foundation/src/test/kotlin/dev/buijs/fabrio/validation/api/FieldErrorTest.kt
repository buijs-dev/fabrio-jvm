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

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Tests a single field error directly, without the [ValidationException] that carries it. */
class FieldErrorTest {

    @Test
    fun `an error of a direct property has a path of only that property`() {
        // when
        val error = FieldError("name", FieldError.MAX_LENGTH)

        // then
        assertThat(error.path).containsExactly("name")
        assertThat(error.code).isEqualTo(FieldError.MAX_LENGTH)
    }

    @Test
    fun `an error of a nested property keeps the order of its path`() {
        // when
        val error = FieldError(listOf("order", "address", "zipCode"), FieldError.PATTERN)

        // then
        assertThat(error.path).containsExactly("order", "address", "zipCode")
        assertThat(error.code).isEqualTo(FieldError.PATTERN)
    }

    @Test
    fun `an error without a path cannot be created`() {
        // expect
        assertThatThrownBy { FieldError(emptyList(), FieldError.REQUIRED) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("A field error has a path")
    }

    @Test
    fun `an error keeps its path when the list it was made with changes`() {
        // given
        val path = mutableListOf("address", "zipCode")
        val error = FieldError(path, FieldError.REQUIRED)

        // when
        path.clear()

        // then
        assertThat(error.path).containsExactly("address", "zipCode")
    }

    @Test
    fun `Java code cannot change the path of an error`() {
        // given
        val error = FieldError(listOf("address", "zipCode"), FieldError.REQUIRED)

        // expect
        assertThatThrownBy { (error.path as MutableList<*>).clear() }
            .isInstanceOf(UnsupportedOperationException::class.java)
        assertThat(error.path).containsExactly("address", "zipCode")
    }

    @Test
    fun `under puts the property that holds the value in front of the path`() {
        // given
        val error = FieldError("zipCode", FieldError.PATTERN)

        // when
        val nested = error.under("address").under("order")

        // then
        assertThat(nested.path).containsExactly("order", "address", "zipCode")
        assertThat(nested.code).isEqualTo(FieldError.PATTERN)
    }

    @Test
    fun `under does not change the error it is called on`() {
        // given
        val error = FieldError("zipCode", FieldError.PATTERN)

        // when
        error.under("address")

        // then
        assertThat(error.path).containsExactly("zipCode")
    }

    @Test
    fun `two errors with the same path and code are equal`() {
        // given
        val error = FieldError("name", FieldError.REQUIRED)
        val same = FieldError(listOf("name"), FieldError.REQUIRED)

        // expect
        assertThat(error).isEqualTo(same)
        assertThat(error).hasSameHashCodeAs(same)
    }

    @TestFactory
    fun `an error is not equal to anything with another path, code or type`(): List<DynamicTest> =
        listOf(
            differenceTest("another property", FieldError(listOf("address", "city"), FieldError.REQUIRED)),
            differenceTest("another code", FieldError(listOf("address", "zipCode"), FieldError.PATTERN)),
            differenceTest("a shorter path", FieldError("zipCode", FieldError.REQUIRED)),
            differenceTest("the path in reverse order", FieldError(listOf("zipCode", "address"), FieldError.REQUIRED)),
            differenceTest("one property with a dot in its name", FieldError("address.zipCode", FieldError.REQUIRED)),
            differenceTest("its own text", "address.zipCode: required"),
            differenceTest("null", null),
        )

    @TestFactory
    fun `the text of an error is its path with dots, followed by its code`(): List<DynamicTest> =
        listOf(
            textTest(FieldError("name", FieldError.REQUIRED), "name: required"),
            textTest(FieldError(listOf("address", "zipCode"), FieldError.PATTERN), "address.zipCode: pattern"),
        )

    @Test
    fun `the codes that are not a JSON Schema constraint have a fixed value`() {
        // expect
        assertThat(FieldError.REQUIRED).isEqualTo("required")
        assertThat(FieldError.PRECISION).isEqualTo("precision")
        assertThat(FieldError.INVARIANT).isEqualTo("invariant")
    }

    private fun differenceTest(
        name: String,
        other: Any?,
    ): DynamicTest =
        dynamicTest(name) {
            assertThat(FieldError(listOf("address", "zipCode"), FieldError.REQUIRED)).isNotEqualTo(other)
        }

    private fun textTest(
        error: FieldError,
        text: String,
    ): DynamicTest =
        dynamicTest(text) {
            assertThat(error.toString()).isEqualTo(text)
        }
}
