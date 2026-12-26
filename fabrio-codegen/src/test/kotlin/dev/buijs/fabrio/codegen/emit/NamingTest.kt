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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** Tests the names of generated declarations. */
class NamingTest {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "name         | constant",
            "displayName  | DISPLAY_NAME",
            "display_name | DISPLAY_NAME",
            "id           | ID",
            "URL          | U_R_L",
            "content-type | CONTENT_TYPE",
            "_links       | LINKS",
            "2fa          | _2FA",
            "''           | _",
        ],
    )
    fun `a constant name is the name in snake case and upper case, never starting with a digit`(
        name: String,
        constant: String,
    ) {
        // expect
        assertThat(constantName(name)).isEqualTo(constant)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "name           | className",
            "order_line     | OrderLine",
            "order-item     | OrderItem",
            "v1.shipment    | V1Shipment",
            "Shipment       | Shipment",
            "create playset | CreatePlayset",
            "order__line    | OrderLine",
        ],
    )
    fun `a class name capitalizes every segment`(
        name: String,
        className: String,
    ) {
        // expect
        assertThat(name.toPascalCase()).isEqualTo(className)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "name      | upper     | lower",
            "order     | Order     | order",
            "Order     | Order     | order",
            "OrderLine | OrderLine | orderLine",
            "''        | ''        | ''",
        ],
    )
    fun `the first character changes case, and an empty name stays empty`(
        name: String,
        upper: String,
        lower: String,
    ) {
        // expect
        assertThat(name.upperFirst()).isEqualTo(upper)
        assertThat(name.lowerFirst()).isEqualTo(lower)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "packageName     | simpleName | path",
            "com.example.api | Order      | com/example/api/Order.kt",
            "''              | Order      | Order.kt",
        ],
    )
    fun `a Kotlin file is in the directory of its package`(
        packageName: String,
        simpleName: String,
        path: String,
    ) {
        // expect
        assertThat(kotlinPath(packageName, simpleName)).isEqualTo(path)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "name   | written",
            "object | `object`",
            "in     | `in`",
            "value  | value",
            "data   | data",
        ],
    )
    fun `a hard keyword is an identifier between backticks, a soft one and another name as it is`(
        name: String,
        written: String,
    ) {
        // expect
        assertThat(identifier(name)).isEqualTo(written)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "name | written",
            "_    | `_`",
            "__   | `__`",
            "_a   | _a",
            "_1   | _1",
        ],
    )
    fun `a name of underscores alone, which Kotlin reserves, is between backticks`(
        name: String,
        written: String,
    ) {
        // expect
        assertThat(identifier(name)).isEqualTo(written)
    }

    @TestFactory
    fun `a Kotlin string literal escapes what would end or interpolate it, and every control character`(): List<DynamicTest> =
        listOf(
            Triple("a plain text", "plain", "\"plain\""),
            Triple("a backslash, a quote and a dollar", "a\\b\"c\$d", "\"a\\\\b\\\"c\\\$d\""),
            Triple("a line break, a carriage return and a tab", "a\nb\rc\td", "\"a\\nb\\rc\\td\""),
            Triple("another control character", "a\u0001b", "\"a\\u0001b\""),
        ).map { (name, text, literal) ->
            dynamicTest(name) {
                assertThat(kotlinString(text)).isEqualTo(literal)
            }
        }
}
