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
package dev.buijs.fabrio.codegen.emit

import dev.buijs.fabrio.validation.api.Constraint
import dev.buijs.fabrio.validation.api.Constraints
import dev.buijs.fabrio.validation.api.FieldError
import dev.buijs.fabrio.validation.api.NumberConstraint
import dev.buijs.fabrio.validation.api.ValidationException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory

/**
 * Tests that the names of the runtime are the names of its real classes.
 *
 * The generator has these names as text, so renaming a class or package of the runtime does not change them. Only
 * `fabrio-foundation` is covered, because the other runtime modules do not exist yet.
 */
class RuntimeNamesTest {
    @TestFactory
    fun `a runtime name is the qualified name of its class`(): List<DynamicTest> =
        listOf(
            CONSTRAINTS to Constraints::class,
            FIELD_ERROR to FieldError::class,
            VALIDATION_EXCEPTION to ValidationException::class,
            "$VALIDATION.Constraint" to Constraint::class,
            "$VALIDATION.NumberConstraint" to NumberConstraint::class,
        ).map { (name, type) ->
            dynamicTest(name) { assertThat(name).isEqualTo(type.qualifiedName) }
        }
}
