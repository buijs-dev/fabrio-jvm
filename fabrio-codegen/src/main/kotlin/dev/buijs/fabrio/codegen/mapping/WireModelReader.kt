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

import dev.buijs.fabrio.codegen.types.KotlinType
import dev.buijs.rialto.core.document.api.LocatedDocument
import dev.buijs.rialto.core.sources.api.Schema
import dev.buijs.rialto.core.sources.api.SchemaDialect
import tools.jackson.databind.JsonNode

/**
 * Reads the wire models of an OpenAPI document, with the names that [naming] gives them.
 *
 * A schema that is only a type, such as an array or an alias of `string`, has no class of its own. Its type is used
 * wherever the schema is referenced.
 *
 * Each schema is read through [Schema], as the mapping checks also read it (M2.8). That merges the declarations of a
 * property from its `allOf` and `$ref`s. A nullable reference is the model that it points at, also when OpenAPI 3.0
 * writes it as the only schema of an `allOf`.
 *
 * [dialect] decides whether the keywords next to a `$ref` count.
 */
internal class WireModelReader(
    private val naming: WireNaming,
    private val document: LocatedDocument,
    private val dialect: SchemaDialect,
) {
    private val schemas: Map<String, JsonNode> =
        document.root
            .path("components")
            .path("schemas")
            .let { node -> if (node.isObject) node.properties().associate { it.key to it.value } else emptyMap() }

    /** Reads every schema of `components.schemas` as a model, in the order of the document. */
    fun read(): Map<String, WireModel> =
        schemas.mapValues { (name, schema) -> model(name, Schema(document, dialect, listOf(schema))) }

    private fun model(
        name: String,
        schema: Schema,
    ): WireModel {
        val className = naming.className(name)
        val properties =
            schema.properties.map { (specName, property) ->
                val enumClass = naming.inlineEnumName(className, specName)
                WireProperty(
                    specName = specName,
                    name = WireNaming.propertyName(specName),
                    type = PropertyType(enumClass).of(property),
                    required = specName in schema.required,
                    nullable = property.nullable,
                )
            }

        return WireModel(name, className, properties)
    }

    /** Reads the type of one property, where [enumClass] is the class of an enum that the property declares inline. */
    private inner class PropertyType(
        private val enumClass: String,
    ) {
        fun of(schema: Schema): KotlinType = named(schema) ?: inlineEnum(schema) ?: inlined(schema)

        /**
         * Returns the type of a referenced schema with a class of its own, or `null` for any other schema.
         *
         * Such a schema is a model or an enum of text.
         */
        private fun named(schema: Schema): KotlinType? {
            val named = schema.named ?: return null
            val name = named.reference.substringAfterLast('/')
            val className = naming.className(name)
            return when {
                named.node.isObjectSchema() -> KotlinType.Model(name, className)
                named.node.hasEnum() && schema.isText() -> KotlinType.InlineEnum(className, schema.values())
                else -> null
            }
        }

        private fun inlineEnum(schema: Schema): KotlinType? {
            val values = schema.values()
            return if (values.isNotEmpty() && schema.isText()) KotlinType.InlineEnum(enumClass, values) else null
        }

        private fun inlined(schema: Schema): KotlinType {
            val format = schema.formats.firstOrNull()
            return when (schema.types?.firstOrNull() ?: "object") {
                "array" -> list(schema)
                "string" -> KotlinType.Simple(STRING_FORMATS[format] ?: "kotlin.String")
                // Only `format: int32` is an Int: an integer without a format can hold any value of an int64 (M3.13).
                "integer" -> KotlinType.Simple(if (format == "int32") "kotlin.Int" else "kotlin.Long")
                "number" -> KotlinType.Simple(NUMBER_FORMATS[format] ?: "java.math.BigDecimal")
                "boolean" -> KotlinType.Simple("kotlin.Boolean")
                // An `object`, or a type Fabrio does not know: a map with `additionalProperties`, otherwise any value.
                else -> map(schema)
            }
        }

        /**
         * Returns an array as a list, also when it declares `uniqueItems`, so that validation can reject duplicates
         * (R2.4).
         *
         * The elements are read like a property. They are `kotlin.Any` when the array has no `items`.
         */
        private fun list(schema: Schema): KotlinType =
            KotlinType.ListOf(
                item = schema.items?.let(::of) ?: KotlinType.Simple(ANY),
                unique = schema.nodes.any { it.uniqueItems() },
                nullableItems = schema.items?.nullable == true,
            )

        /**
         * Returns an `object` with `additionalProperties` as a map with text as its keys.
         *
         * The values are read like a property. An object without `additionalProperties` is `kotlin.Any`.
         */
        private fun map(schema: Schema): KotlinType {
            val values = schema.additionalProperties ?: return KotlinType.Simple(ANY)
            return KotlinType.MapOf(KotlinType.Simple("kotlin.String"), of(values), values.nullable)
        }
    }

    private companion object {
        const val ANY = "kotlin.Any"

        /**
         * Returns whether a value of this schema is text.
         *
         * An enum of another type, such as `integer`, maps as that type (M3.13).
         */
        fun Schema.isText(): Boolean = types.orEmpty().all { it == "string" }

        /**
         * Returns the values of the enum without its null.
         *
         * A `const` of OpenAPI 3.1 is an enum with one value.
         */
        fun Schema.values(): List<String> {
            val values = enum ?: nodes.mapNotNull { it.get("const") }
            return values.filter { it.isString }.map { it.asString() }.distinct()
        }

        /** Returns the types of `type`, which can be more than one in OpenAPI 3.1. */
        fun JsonNode.types(): List<String> {
            val type = path("type")
            return if (type.isArray) type.values().map(JsonNode::asString) else listOfNotNull(type.asString(null))
        }

        fun JsonNode.hasEnum(): Boolean = path("enum").let { it.isArray && !it.isEmpty }

        fun JsonNode.uniqueItems(): Boolean = path("uniqueItems").asBoolean(false)

        /**
         * Returns whether this schema has a class of its own.
         *
         * That is a schema with properties, one that is composed of others, or one of type `object`. A map with
         * `additionalProperties` and no properties has no class, because its type is used where it is referenced.
         */
        fun JsonNode.isObjectSchema(): Boolean =
            when {
                !path("properties").isEmpty -> true
                !path("allOf").isEmpty -> true
                !path("oneOf").isEmpty -> true
                path("additionalProperties").isObject -> false
                else -> types().firstOrNull { it != "null" } == "object"
            }
    }
}

/** The Kotlin class of a `string` schema per `format`. A schema with another format is a `kotlin.String`. */
private val STRING_FORMATS = WireFormat.entries.associate { it.format to it.type }

/** The Kotlin class of a `number` schema per `format`. A schema with another format is a `java.math.BigDecimal`. */
private val NUMBER_FORMATS = mapOf("float" to "kotlin.Float", "double" to "kotlin.Double")
