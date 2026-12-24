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

package dev.buijs.fabrio.codegen.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/** Tests the translation of a `pattern`, an ECMA-262 regular expression, to `java.util.regex` (K2.6). */
class EcmaPatternTest {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        quoteCharacter = '`',
        useHeadersInDisplayName = true,
        value = [
            "ecma|java",
            // What means the same stays.
            "^[A-Z]{3}(?:-[0-9]+)?(?=x)(?!y)(?<=a)(?<!b)(?<name>c)\\d\\w\\.|^[A-Z]{3}(?:-[0-9]+)?(?=x)(?!y)(?<=a)(?<!b)(?<name>c)\\d\\w\\.",
            // The end of the input, not before a final line break.
            "^a$|^a\\z",
            // A literal $ and one in a class.
            "\\$[$]|\\$[$]",
            // The line terminators of ECMA-262 for `.`, also in a negated class.
            "a.b[^.]|a[^\\n\\r\\u2028\\u2029]b[^.]",
            // [ and & are literal in a class.
            "[a[&]|[a\\[\\&]",
            // A ] right after [ ends nothing in Java; after other members it ends the class.
            "[a]]|[a]]",
            // One vertical tab, not every vertical white space, and a control character in either case.
            "\\v[\\v]\\cj[\\cJ]|\\x0B[\\x0B]\\cJ[\\cJ]",
        ],
    )
    fun `a pattern keeps its meaning in Java`(
        ecma: String,
        java: String,
    ) {
        // expect
        assertThat(EcmaPattern.toJava(ecma)).isEqualTo(java)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        useHeadersInDisplayName = true,
        value = [
            "ecma|java",
            "\\s|[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]",
            "[\\s-]|[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF-]",
            "\\S|[^\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]",
        ],
    )
    fun `white space is that of ECMA-262`(
        ecma: String,
        java: String,
    ) {
        // expect
        assertThat(EcmaPattern.toJava(ecma)).isEqualTo(java)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "[\\S]",
            "\\p{L}",
            "\\P{L}",
            "(?i)a",
            "a(?",
            "[]",
            "[^]",
            "a\\",
            "\\c1",
            "[\\c]",
            "\\c",
            "a[b",
            "a[",
            "a(",
        ],
    )
    fun `a pattern without a faithful translation is rejected`(ecma: String) {
        // expect
        assertThat(EcmaPattern.toJava(ecma)).isNull()
        assertThatThrownBy { EcmaPattern.translate(ecma) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("The pattern '$ecma' has no faithful Java translation")
    }

    @TestFactory
    fun `a control character matches as in ECMA-262`(): List<DynamicTest> =
        listOf(
            Triple("^\\cj$", '\n', true),
            Triple("^\\cj$", '*', false),
            Triple("^\\cj$", 'J', false),
            Triple("^[\\v]$", Char(11), true),
            Triple("^[\\v]$", '\n', false),
            Triple("^[\\v]$", 'v', false),
        ).map { (ecma, character, matches) ->
            dynamicTest("$ecma on character ${character.code}: $matches") {
                val regex = Regex(EcmaPattern.translate(ecma))
                assertThat(regex.matches(character.toString())).isEqualTo(matches)
            }
        }
}
