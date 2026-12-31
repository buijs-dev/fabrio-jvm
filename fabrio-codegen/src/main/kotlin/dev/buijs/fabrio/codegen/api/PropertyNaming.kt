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
package dev.buijs.fabrio.codegen.api

/**
 * How a property of an OpenAPI schema gets its name in Kotlin.
 *
 * [option] is the value of the option `propertyNaming`. A name in `nameMappings` wins over every strategy.
 */
public enum class PropertyNaming(
    public val option: String,
) {
    /**
     * Camel case, such as `firstName` for `first-name` and `addressCity` for `address.city`. This is the default.
     *
     * A character that separates no words gives its name, so `$type` is `dollarType` and `@id` is `atId`.
     */
    CAMEL_CASE("camelCase"),

    /** Snake case, such as `first_name` for `first-name` and `firstName`. */
    SNAKE_CASE("snake_case"),

    /** The name as the schema has it, between backticks when Kotlin needs them. */
    ORIGINAL("original"),
}
