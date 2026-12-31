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
import dev.buijs.fabrio.codegen.emit.constantName
import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.lowerFirst
import dev.buijs.fabrio.codegen.emit.toPascalCase
import dev.buijs.fabrio.codegen.emit.toSnakeCase
import dev.buijs.fabrio.codegen.emit.upperFirst

/**
 * Names the wire models of one OpenAPI source.
 *
 * A class is `<Schema><modelNameSuffix>` in the `modelPackage`, and an inline enum is `<Model>.<Property>Enum`. The option
 * `propertyNaming` decides the name of a property, and `nameMappings` gives one property another name.
 */
internal class WireNaming(
    private val options: ApiOptions,
) {
    /** Returns the qualified class of the model of [schema], such as `com.example.api.MatchV1`. */
    fun className(schema: String): String = "${options.modelPackage}.${schema.toPascalCase()}${options.modelNameSuffix}"

    /**
     * Returns the qualified class of the enum that the model [owner] declares inline for [property].
     *
     * The class is in Pascal case with every strategy, such as `StatusCodeEnum` for `status_code`.
     */
    fun inlineEnumName(
        owner: String,
        property: String,
    ): String = "$owner.${identifier(words(renamed(property)).joinToString("") { it.upperFirst() } + "Enum")}"

    /**
     * Returns the Kotlin property for the JSON property [json], such as `createdAt` for `created_at`.
     *
     * A name that would start with a digit gets a `_` before it, such as `_2fa` for `2fa`. A name of separators only is
     * `_`.
     */
    fun propertyName(json: String): String =
        options.nameMappings[json] ?: when (options.propertyNaming) {
            PropertyNaming.ORIGINAL -> json
            PropertyNaming.CAMEL_CASE -> started(words(json).joinToString("") { it.upperFirst() }.lowerFirst())
            PropertyNaming.SNAKE_CASE -> started(words(json).joinToString("_") { it.toSnakeCase() })
        }

    /** Returns the constant that holds the name of the JSON property [json], such as `CREATED_AT` for `createdAt`. */
    fun propertyConstant(json: String): String = constantName(words(renamed(json)).joinToString("_"))

    private fun renamed(json: String): String = options.nameMappings[json] ?: json

    /** Returns [name] with a `_` before it when it is empty or starts with a digit. */
    private fun started(name: String): String = if (name.isEmpty() || name.first().isDigit()) "_$name" else name

    companion object {
        /** Matches what separates two words of a name: every character that is no letter or digit. */
        private val SEPARATOR = Regex("[^\\p{L}\\p{Nd}]+")

        /**
         * The names of the characters that separate no words, as OpenAPI Generator writes them.
         *
         * They keep `$type` and `type` apart.
         */
        private val CHARACTERS =
            mapOf(
                '$' to "Dollar",
                '€' to "Euro",
                '^' to "Caret",
                '=' to "Equal",
                '*' to "Star",
                '&' to "Ampersand",
                '%' to "Percent",
                '#' to "Hash",
                '@' to "At",
                '!' to "Exclamation",
                '+' to "Plus",
                ';' to "Semicolon",
                '>' to "GreaterThan",
                '<' to "LessThan",
                '?' to "QuestionMark",
                ',' to "Comma",
                '\'' to "Quote",
                '"' to "DoubleQuote",
                '{' to "LeftCurlyBracket",
                '}' to "RightCurlyBracket",
                '~' to "Tilde",
                '`' to "Backtick",
            )

        /** Returns the words of the JSON name [json], such as `first` and `name` for `first-name`. */
        private fun words(json: String): List<String> =
            json
                .map { character -> CHARACTERS[character]?.let { "_${it}_" } ?: character }
                .joinToString("")
                .split(SEPARATOR)
                .filter { it.isNotEmpty() }

        private val NOT_CONSTANT = Regex("[^A-Z0-9_]")

        /**
         * Returns the constant of the enum value [value] in a wire model.
         *
         * The constant is in upper case, with a `_` for every character that is no letter, digit or `_`. A constant
         * that would start with a digit gets a `_` before it. For example, `in-review` gives `IN_REVIEW` and `2nd`
         * gives `_2ND`.
         */
        fun enumConstant(value: String): String {
            val constant = value.uppercase().replace(NOT_CONSTANT, "_")
            return if (constant.isEmpty() || constant.first().isDigit()) "_$constant" else constant
        }
    }
}
