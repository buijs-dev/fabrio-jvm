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

private val WORD_START = Regex("(?<!^)(?=[A-Z])")
private val NOT_IDENTIFIER = Regex("[^A-Za-z0-9]+")

/**
 * Returns this name in snake case, such as `display_name` for `displayName`.
 *
 * Every capital but the first gets an underscore before it.
 */
internal fun String.toSnakeCase(): String = replace(WORD_START, "_").lowercase()

/**
 * Returns this name in Pascal case, such as `CreatePlayset` for `create_playset` and `OrderItem` for `order-item`.
 *
 * A `_`, `-`, `.` or space separates two segments, and each segment starts with a capital.
 */
internal fun String.toPascalCase(): String = split('_', '-', ' ', '.').joinToString("") { it.upperFirst() }

/** Returns this text with its first character in upper case, such as `Order` for `order`. */
internal fun String.upperFirst(): String = take(1).uppercase() + drop(1)

/** Returns this text with its first character in lower case, such as `order` for `Order`. */
internal fun String.lowerFirst(): String = take(1).lowercase() + drop(1)

/**
 * Returns the constant for [name], such as `DISPLAY_NAME` for `displayName` and `display_name`.
 *
 * Every run of other characters becomes one `_`. A constant that would be empty or start with a digit gets a `_` before
 * it.
 */
internal fun constantName(name: String): String {
    val constant =
        name
            .toSnakeCase()
            .replace(NOT_IDENTIFIER, "_")
            .trim('_')
            .uppercase()
    val startsWithLetter = constant.firstOrNull()?.isDigit() == false
    return if (startsWithLetter) constant else "_$constant"
}

/** The hard keywords of Kotlin, which can only be a name between backticks. */
private val KEYWORDS =
    setOf(
        "as",
        "break",
        "class",
        "continue",
        "do",
        "else",
        "false",
        "for",
        "fun",
        "if",
        "in",
        "interface",
        "is",
        "null",
        "object",
        "package",
        "return",
        "super",
        "this",
        "throw",
        "true",
        "try",
        "typealias",
        "typeof",
        "val",
        "var",
        "when",
        "while",
    )

/**
 * Returns whether [name] is a name in Kotlin without backticks.
 *
 * Such a name has only letters, digits and `_`, and does not start with a digit. Kotlin reserves a name of `_` alone.
 */
internal fun isName(name: String): Boolean = NAME.matches(name) && name.any { it != '_' }

private val NAME = Regex("[_\\p{L}][_\\p{L}\\p{Nd}]*")

/**
 * Matches what can never be a name on the JVM, also not between backticks.
 *
 * That is a blank name, or a name with one of these characters.
 */
private val ILLEGAL = Regex("^\\s*$|[.;:/<>\\[\\]\\\\`\\r\\n]")

/**
 * Returns whether [name] can be the name of a property, function or class, between backticks if needed.
 *
 * [identifier] adds the backticks.
 */
internal fun isIdentifier(name: String): Boolean = !ILLEGAL.containsMatchIn(name)

/**
 * Returns [name] as a Kotlin identifier, between backticks when it is no name without them.
 *
 * That is a hard keyword such as `object`, a name with other characters such as `$schema`, or a reserved name such as
 * `_`.
 */
internal fun identifier(name: String): String = if (name in KEYWORDS || !isName(name)) "`$name`" else name

/**
 * Returns [text] as the content of a KDoc comment.
 *
 * The marks that end a comment or open a nested one get their slash as an entity. KDoc shows that entity as the
 * character itself.
 */
internal fun kdocText(text: String): String = text.replace("*/", "*&#47;").replace("/*", "&#47;*")

/**
 * Returns [text] as a Kotlin string literal.
 *
 * A `\`, `"` or `$` is escaped, and so is a line break, tab or other control character. Any text of the contract or the
 * spec therefore stays one literal.
 */
internal fun kotlinString(text: String): String =
    text.asIterable().joinToString("", "\"", "\"") { char ->
        when (char) {
            '\\' -> "\\\\"
            '"' -> "\\\""
            '$' -> "\\$"
            '\n' -> "\\n"
            '\r' -> "\\r"
            '\t' -> "\\t"
            else -> if (char < ' ') "\\u%04x".format(char.code) else char.toString()
        }
    }

private val SEPARATORS = Regex("[^A-Za-z0-9]+")

/**
 * Returns the constant of the enum member [member] in a domain class, such as `InTransit` for `in-transit`.
 *
 * The constant is in Pascal case, where every run of characters other than letters and digits separates two words.
 */
internal fun memberName(member: String): String =
    member.split(SEPARATORS).joinToString("") { word -> word.upperFirst() }
