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

import dev.buijs.fabrio.codegen.api.ApiOptions
import dev.buijs.fabrio.codegen.api.PropertyNaming
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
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
            "json         | camel       | snake        | original",
            "created_at   | createdAt   | created_at   | created_at",
            "CreatedAt    | createdAt   | created_at   | CreatedAt",
            "first-name   | firstName   | first_name   | first-name",
            "address.city | addressCity | address_city | address.city",
            "a/b c        | aBC         | a_b_c        | a/b c",
            "\$type       | dollarType  | dollar_type  | \$type",
            "@id          | atId        | at_id        | @id",
            "2fa          | _2fa        | _2fa         | 2fa",
            "_-           | _           | _            | _-",
            "é            | é           | é            | é",
        ],
    )
    fun `the option propertyNaming decides the name of a property`(
        json: String,
        camel: String,
        snake: String,
        original: String,
    ) {
        // when
        val names = PropertyNaming.entries.map { naming(it).propertyName(json) }

        // then
        assertThat(names).containsExactly(camel, snake, original)
    }

    @Test
    fun `a name mapping wins over every strategy, also for the enum and the constant of the property`() {
        PropertyNaming.entries.forEach { strategy ->
            // given
            val naming = naming(strategy, mapOf("\$type" to "kind"))

            // expect
            assertThat(naming.propertyName("\$type")).isEqualTo("kind")
            assertThat(naming.inlineEnumName("m.Doc", "\$type")).isEqualTo("m.Doc.KindEnum")
            assertThat(naming.propertyConstant("\$type")).isEqualTo("KIND")
        }
    }

    private fun naming(
        strategy: PropertyNaming,
        names: Map<String, String> = emptyMap(),
    ): WireNaming = WireNaming(ApiOptions("a", "m", propertyNaming = strategy, nameMappings = names))
}
