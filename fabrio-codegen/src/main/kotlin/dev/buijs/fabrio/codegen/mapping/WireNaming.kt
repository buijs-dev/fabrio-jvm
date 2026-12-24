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

import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.lowerFirst
import dev.buijs.fabrio.codegen.emit.toPascalCase
import dev.buijs.fabrio.codegen.emit.upperFirst

/**
 * Names the wire models of one OpenAPI source.
 *
 * A class is `<Schema><modelNameSuffix>` in [modelPackage], an inline enum is `<Model>.<Property>Enum`, and a property
 * is in camel case.
 */
class WireNaming(
    private val modelPackage: String,
    private val modelNameSuffix: String,
) {
    /** Returns the qualified class of the model of [schema], such as `com.example.api.MatchV1`. */
    fun className(schema: String): String = "$modelPackage.${schema.toPascalCase()}$modelNameSuffix"

    /**
     * Returns the qualified class of the enum that the model [owner] declares inline for [property].
     *
     * The name of the class goes between backticks when it is no name in Kotlin, such as `` `$typeEnum` `` for
     * the property `$type`.
     */
    fun inlineEnumName(
        owner: String,
        property: String,
    ): String = "$owner.${identifier(property.toPascalCase() + "Enum")}"

    companion object {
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

        const val PRESENCE = "dev.buijs.fabrio.http.wire.Presence"
        const val PRESENCE_NON_NULL = "$PRESENCE.NonNull"

        /**
         * Returns the Kotlin property for the JSON property [json], such as `createdAt` for `created_at` and `_2fa` for
         * `2fa`.
         */
        fun propertyName(json: String): String {
            val parts = json.split('_', '-', ' ', '.').filter { it.isNotEmpty() }
            if (parts.isEmpty()) {
                return "_"
            }

            val name = parts.first().lowerFirst() + parts.drop(1).joinToString("") { it.upperFirst() }
            return if (name.first().isDigit()) "_$name" else name
        }
    }
}
