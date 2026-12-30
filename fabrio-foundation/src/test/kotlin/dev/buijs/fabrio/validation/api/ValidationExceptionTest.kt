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
import org.junit.jupiter.api.Test

/** Tests the field errors of a failed value, also from the point of view of the value that holds it. */
class ValidationExceptionTest {
    @Test
    fun `an error of a nested value gets the path of the property that holds it`() {
        // given
        val failure = ValidationException(FieldError("currency", FieldError.PATTERN))

        // when
        val nested = failure.under("price").under("order")

        // then
        assertThat(nested.errors).containsExactly(FieldError(listOf("order", "price", "currency"), FieldError.PATTERN))
    }

    @Test
    fun `a failure keeps its errors when the list it was made with changes`() {
        // given
        val errors = mutableListOf(FieldError("currency", FieldError.PATTERN))
        val failure = ValidationException(errors)

        // when
        errors.clear()

        // then
        assertThat(failure.errors).containsExactly(FieldError("currency", FieldError.PATTERN))
    }

    @Test
    fun `Java code cannot change the errors of a failure`() {
        // given
        val error = FieldError(listOf("address", "zip"), FieldError.REQUIRED)
        val failure = ValidationException(error, FieldError("email", FieldError.PATTERN))

        // expect
        assertThatThrownBy { (failure.errors as MutableList<*>).clear() }
            .isInstanceOf(UnsupportedOperationException::class.java)
        assertThat(failure).hasMessage("Invalid value: address.zip: required, email: pattern")
        assertThat(failure.under("order").errors).containsExactly(
            FieldError(listOf("order", "address", "zip"), FieldError.REQUIRED),
            FieldError(listOf("order", "email"), FieldError.PATTERN),
        )
    }

    @Test
    fun `a failure without a field error cannot be created`() {
        // expect
        assertThatThrownBy { ValidationException(emptyList()) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
