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
import dev.buijs.fabrio.validation.api.NumberConstraint.ExclusiveMaximum
import dev.buijs.fabrio.validation.api.NumberConstraint.ExclusiveMinimum
import dev.buijs.fabrio.validation.api.NumberConstraint.Maximum
import dev.buijs.fabrio.validation.api.NumberConstraint.Minimum
import dev.buijs.fabrio.validation.api.NumberConstraint.MultipleOf
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.math.BigDecimal

/** Tests how the checks of a domain class collect their failures and throw them together. */
class ConstraintsTest {

    @Test
    fun `a failed check is recorded with its property and code, in the order of the checks`() {
        // when
        val errors =
            errors {
                check("name", "abc", MaxLength(2))
                check("count", 1, Minimum("1"))
                check("amount", BigDecimal("1.234"), Precision(10, 2))
                check("name", "abc", Pattern(Regex("x")))
            }

        // then
        assertThat(errors).containsExactly(
            FieldError("name", FieldError.MAX_LENGTH),
            FieldError("amount", FieldError.PRECISION),
            FieldError("name", FieldError.PATTERN),
        )
    }

    @Test
    fun `the errors that were read do not change when a later check fails`() {
        // given
        val constraints = Constraints().fail("name", FieldError.REQUIRED)
        val errors = constraints.errors

        // when
        constraints.fail("code", FieldError.REQUIRED)

        // then
        assertThat(errors).containsExactly(FieldError("name", FieldError.REQUIRED))
        assertThat(constraints.errors).hasSize(2)
    }

    @Test
    fun `a null passes every check`() {
        // expect
        assertThat(
            errors {
                check("p", null, MinLength(1))
                check("p", null, MaxLength(1))
                check("p", null, Pattern(Regex("x")))
                check("p", null, Minimum("1"))
                check("p", null, Maximum("1"))
                check("p", null, ExclusiveMinimum("1"))
                check("p", null, ExclusiveMaximum("1"))
                check("p", null, MultipleOf("1"))
                check("p", null, Precision(1, 0))
                check("p", null, MinItems(1))
                check("p", null, MaxItems(1))
                check("p", null, UniqueItems<String>())
            },
        ).isEmpty()
    }

    @Test
    fun `the checks throw every failure at once`() {
        // expect
        assertThatThrownBy {
            Constraints()
                .check("name", "abc", MaxLength(2))
                .fail("code", FieldError.REQUIRED)
                .throwIfFailed()
        }.isInstanceOfSatisfying(ValidationException::class.java) { failure ->
            assertThat(failure.errors).containsExactly(
                FieldError("name", FieldError.MAX_LENGTH),
                FieldError("code", FieldError.REQUIRED),
            )
            assertThat(failure.message).isEqualTo("Invalid value: name: maxLength, code: required")
        }
    }

    @Test
    fun `a value that fails no check passes`() {
        // expect
        Constraints().check("name", "ab", MaxLength(2)).throwIfFailed()
    }

    private fun errors(checks: Constraints.() -> Unit): List<FieldError> = Constraints().apply(checks).errors
}
