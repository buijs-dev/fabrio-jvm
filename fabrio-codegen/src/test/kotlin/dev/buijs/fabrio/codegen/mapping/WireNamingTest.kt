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

package dev.buijs.fabrio.codegen.mapping

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** Tests the names that the generated wire models give to the values and properties of a schema. */
class WireNamingTest {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "value     | constant",
            "in-review | IN_REVIEW",
            "2nd       | _2ND",
            "''        | _",
        ],
    )
    fun `the constant of an enum value is a name in Kotlin`(
        value: String,
        constant: String,
    ) {
        // expect
        assertThat(WireNaming.enumConstant(value)).isEqualTo(constant)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "json       | property",
            "created_at | createdAt",
            "CreatedAt  | createdAt",
            "2fa        | _2fa",
            "_-         | _",
        ],
    )
    fun `a JSON name is a property in camel case, and one of separators only is _`(
        json: String,
        property: String,
    ) {
        // expect
        assertThat(WireNaming.propertyName(json)).isEqualTo(property)
    }
}
