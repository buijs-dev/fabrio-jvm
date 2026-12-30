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

/**
 * Translates a `pattern` of the contract to `java.util.regex` (K2.6).
 *
 * A pattern is an ECMA-262 regular expression, as in JSON Schema. Most syntax means the same in both languages.
 *
 * **Translated.** These parts mean something else in Java:
 * - `$` only matches the end of the input in ECMA-262. Java also matches it before a final line break, so it becomes
 *   `\z`.
 * - `.` and `\s` match other characters in Java. They become the classes of ECMA-262, and `\S` becomes the negation of
 *   `\s`.
 * - `\v` is only the vertical tab in ECMA-262. Java matches every vertical white space.
 * - The letter of a control character such as `\cj` has no case in ECMA-262. Java needs it in upper case.
 * - `[` and `&` are literal inside a class in ECMA-262. Java reads a nested class or an intersection, so they are
 *   escaped.
 *
 * **Rejected.** These parts have no faithful translation:
 * - `\S` inside a class.
 * - `\p` and `\P`, whose meaning in ECMA-262 depends on the `u` flag.
 * - A group `(?` that ECMA-262 does not have, such as the inline flags `(?i)`.
 * - The empty classes `[]` and `[^]`.
 * - `\c` without a letter.
 *
 * A translation that is no regular expression in Java is rejected too, such as a class that is not closed.
 */
internal object EcmaPattern {
    /** The characters that `\s` matches in ECMA-262, which are white space and line terminators. */
    private const val SPACE =
        "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

    /** The character that `\v` matches in ECMA-262. */
    private const val VERTICAL_TAB = "\\x0B"

    /** The line terminators, which `.` does not match in ECMA-262. */
    private const val LINE_TERMINATORS = "\\n\\r\\u2028\\u2029"

    /** What can follow `(?` in ECMA-262, for a group without capture, a lookaround or a named group. */
    private val GROUPS = setOf(":", "=", "!", "<")

    /** Returns [pattern] for `java.util.regex`, or `null` when it has no faithful translation. */
    fun toJava(pattern: String): String? =
        Translation(pattern).run()?.takeIf { java -> runCatching { Regex(java) }.isSuccess }

    /**
     * Returns [pattern] for `java.util.regex`.
     *
     * @throws IllegalArgumentException if [pattern] has no faithful translation, for which [toJava] returns `null`
     */
    fun translate(pattern: String): String =
        requireNotNull(toJava(pattern)) { "The pattern '$pattern' has no faithful Java translation" }

    private class Translation(
        private val pattern: String,
    ) {
        private val java = StringBuilder()
        private var index = 0

        /**
         * The index in [java] where the members of the current class start, or `-1` outside a class.
         *
         * The members start after `[` or `[^`.
         */
        private var classStart = -1

        fun run(): String? {
            while (index < pattern.length) {
                val translated = next() ?: return null
                java.append(translated)
            }

            return java.toString()
        }

        /** Returns the translation of the character or escape at [index], or `null` when it has none. */
        private fun next(): String? {
            val char = pattern[index++]
            return when {
                char == '\\' -> escape(pattern.getOrNull(index++))
                classStart >= 0 -> inClass(char)
                else -> outsideClass(char)
            }
        }

        private fun escape(escaped: Char?): String? =
            when (escaped) {
                null, 'p', 'P' -> null
                's' -> if (classStart >= 0) SPACE else "[$SPACE]"
                'S' -> if (classStart >= 0) null else "[^$SPACE]"
                'v' -> VERTICAL_TAB
                'c' -> control(pattern.getOrNull(index++))
                else -> "\\$escaped"
            }

        /**
         * Returns the control character `\c` with [letter], or `null` when [letter] is no letter.
         *
         * Java only reads the letter in upper case.
         */
        private fun control(letter: Char?): String? =
            letter?.takeIf { it.uppercaseChar() in 'A'..'Z' }?.let { "\\c${it.uppercase()}" }

        private fun inClass(char: Char): String? =
            when (char) {
                ']' -> {
                    val empty = java.length == classStart
                    classStart = -1
                    if (empty) {
                        null
                    } else {
                        "]"
                    }
                }
                '[', '&' -> {
                    "\\$char"
                }
                else -> {
                    char.toString()
                }
            }

        private fun outsideClass(char: Char): String? =
            when (char) {
                '$' -> {
                    "\\z"
                }
                '.' -> {
                    "[^$LINE_TERMINATORS]"
                }
                '[' -> {
                    val negated = pattern.startsWith("^", index)
                    if (negated) {
                        index++
                    }

                    classStart = java.length + if (negated) 2 else 1
                    if (negated) {
                        "[^"
                    } else {
                        "["
                    }
                }
                '(' -> {
                    // The two characters after `(`, such as `?:`; fewer at the end of the pattern.
                    val next = pattern.substring(index).take(2)
                    val group = !next.startsWith("?") || next.drop(1) in GROUPS
                    if (group) {
                        "("
                    } else {
                        null
                    }
                }
                else -> {
                    char.toString()
                }
            }
    }
}
