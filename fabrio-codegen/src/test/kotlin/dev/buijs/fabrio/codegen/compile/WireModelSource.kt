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
package dev.buijs.fabrio.codegen.compile

import dev.buijs.fabrio.codegen.api.ApiOptions
import dev.buijs.fabrio.codegen.emit.identifier
import dev.buijs.fabrio.codegen.emit.kotlinString
import dev.buijs.fabrio.codegen.ir.SourceIr
import dev.buijs.fabrio.codegen.mapping.WireModel
import dev.buijs.fabrio.codegen.mapping.WireModelReader
import dev.buijs.fabrio.codegen.mapping.WireNaming
import dev.buijs.rialto.core.sources.api.SchemaDialect
import tools.jackson.databind.JsonNode

/**
 * Writes the wire models of an OpenAPI [source] as Kotlin source, because Fabrio does not generate them yet.
 *
 * The models have the form of the reference:
 * - A schema is a `data class` whose properties are all optional.
 * - A union is a `sealed interface`.
 * - An enum has constants whose name is not the value, such as `IN_REVIEW("in-review")`.
 */
internal class WireModelSource(
    private val source: SourceIr.Document,
    private val options: ApiOptions,
) {
    private val naming = WireNaming(options)

    private val schemas =
        source.document.root
            .path("components")
            .path("schemas")

    /** The unions that name each schema as a variant. */
    private val unions: Map<String, List<String>> =
        schemas
            .properties()
            .flatMap { (union, node) -> variants(node).map { it to union } }
            .groupBy({ it.first }, { it.second })

    fun render(): String {
        val dialect = SchemaDialect.of(source.kind, source.document.root)
        val models = WireModelReader(naming, source.document, dialect).read().values
        return "package ${options.modelPackage}\n\nimport $PRESENCE\n\n" +
            models.joinToString("\n") { declaration(it, schemas.path(it.schema)) }
    }

    private fun declaration(
        model: WireModel,
        schema: JsonNode,
    ): String =
        when {
            !schema.path("oneOf").isEmpty -> "sealed interface ${model.simpleName}\n"
            !schema.path("enum").isEmpty -> enum(model.simpleName, schema)
            model.properties.isNotEmpty() -> dataClass(model, schema)
            schema.path("type").asString("") == "object" -> "class ${model.simpleName}${supertypes(model)}\n"
            else -> ""
        }

    private fun dataClass(
        model: WireModel,
        schema: JsonNode,
    ): String {
        val properties =
            model.properties.map { property ->
                val type = property.type.source
                val declared =
                    if (property.presence == null) "$type? = null" else "$PRESENCE<$type?> = Presence.absent()"
                "    val ${identifier(property.name)}: $declared,\n"
            }

        val enums =
            model.properties.mapNotNull { property ->
                val node = schema.path("properties").path(property.specName)
                val name = naming.inlineEnumName("", property.specName).removePrefix(".")
                generateSequence(node, ::elements).firstOrNull { !it.path("enum").isEmpty }?.let { enum(name, it) }
            }

        return "data class ${model.simpleName}(\n${properties.joinToString("")})${supertypes(model)} {\n" +
            enums.joinToString("") + "}\n"
    }

    /** Returns the schema of the elements of an array or the values of a map, or `null` for another [schema]. */
    private fun elements(schema: JsonNode): JsonNode? =
        listOf("items", "additionalProperties").map(schema::path).firstOrNull { it.isObject }

    private fun supertypes(model: WireModel): String {
        val parents = unions[model.schema].orEmpty().map(naming::className)
        return if (parents.isEmpty()) "" else " : ${parents.joinToString()}"
    }

    /** Returns the schemas that the union [schema] names as its variants, which are none for another schema. */
    private fun variants(schema: JsonNode): List<String> =
        schema.path("oneOf").values().map { it.path("\$ref").asString("").substringAfterLast('/') }

    /** Returns an enum with a constant for each value, named by the rule of the wire models of the reference. */
    private fun enum(
        name: String,
        schema: JsonNode,
    ): String {
        val constants =
            schema.path("enum").values().filterNot { it.isNull }.joinToString { value ->
                val text = value.asString("")
                "${identifier(WireNaming.enumConstant(text))}(${kotlinString(text)})"
            }

        return "enum class $name(val value: kotlin.String) { $constants }\n"
    }

    private companion object {
        const val PRESENCE = "dev.buijs.fabrio.http.wire.Presence"
    }
}
