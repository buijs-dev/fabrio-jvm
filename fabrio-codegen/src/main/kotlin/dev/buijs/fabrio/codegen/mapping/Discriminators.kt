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

import tools.jackson.databind.JsonNode

/**
 * Finds the values that union variants write to their discriminators on the wire (M3.10).
 *
 * A variant maps through one mapper, which does not know for which union it is called. The application may also call
 * the mapper itself. The mapper therefore writes one value, whatever the direction of its unions.
 *
 * The first of these sources that has a value decides:
 * - the [unions] that map toward the wire
 * - the unions that map toward the domain
 * - the document, whose union [schemas] name their variants
 *
 * A variant writes nothing when its model in [models] does not have the discriminator.
 */
internal class Discriminators(
    private val unions: List<UnionMapping>,
    private val schemas: JsonNode,
    private val models: Map<String, WireModel>,
) {
    /**
     * Returns the values for each discriminator of the schema of [target].
     *
     * There is more than one value when nothing says which value to write.
     */
    fun of(target: TargetMapping): Map<String, List<String>> {
        val given = given(target)
        val properties = models.getValue(target.schema).properties.map { it.specName }
        val values = declared(target.schema).filterKeys { it !in given } + mapped(target)
        return values.filterKeys { it in properties }
    }

    /**
     * Returns the wire properties that get a value from the domain.
     *
     * A discriminator that only the document declares does not replace such a value.
     */
    private fun given(target: TargetMapping): Set<String> {
        val linked = target.links.map { it.field }.toSet()
        val own = target.fields.filterValues { !it.constant }.keys
        return own - linked + target.links.map { it.wire } + target.customs.keys
    }

    /**
     * Returns the values that the mappings of the unions give.
     *
     * [UnionConflicts] rejects two different values that map toward the wire.
     */
    private fun mapped(target: TargetMapping): Map<String, List<String>> =
        unions
            .flatMap { union -> union.variants.filter { it.maps(target) }.map { union to it.apiValue } }
            .groupBy { (union, _) -> union.discriminator }
            .mapValues { (_, uses) ->
                val written = uses.firstOrNull { (union, _) -> union.toDto }
                written?.let { listOf(it.second) } ?: uses.map { it.second }.distinct()
            }

    private fun UnionVariant.maps(target: TargetMapping): Boolean =
        apiSchema == target.schema && variantClass == target.className

    /** Returns the values that the unions of the document give the schema [variant]. */
    private fun declared(variant: String): Map<String, List<String>> =
        schemas
            .properties()
            .groupBy { (_, union) -> union.path(DISCRIMINATOR).path("propertyName").asString("") }
            .mapValues { (_, unions) -> unions.flatMap { (name, union) -> values(name, union, variant) }.distinct() }
            .filterValues { it.isNotEmpty() }

    /**
     * Returns the values of the schema [variant] in the [union] with the given [name].
     *
     * These are the values under which the `mapping` of the union names the schema. Without them the value is the name
     * of the schema, when the union points at it or its `allOf` leads to the union.
     */
    private fun values(
        name: String,
        union: JsonNode,
        variant: String,
    ): List<String> {
        val discriminator = union.path(DISCRIMINATOR)
        val named = discriminator.path("mapping").properties().filter { (_, schema) -> nameOf(schema) == variant }
        val pointed = listOf("oneOf", "anyOf").any { variant in references(union, it) }
        val isVariant = discriminator.isObject && (pointed || name in bases(variant))
        return named.map { it.key }.ifEmpty { listOf(variant).filter { isVariant } }
    }

    /** Returns the schemas that the `allOf` of [variant] leads to. */
    private fun bases(variant: String): Set<String> {
        val found = mutableSetOf(variant)
        var next = listOf(variant)
        while (next.isNotEmpty()) {
            next = next.flatMap { references(schemas.path(it), "allOf") }.filter(found::add)
        }

        return found - variant
    }

    private fun references(
        schema: JsonNode,
        keyword: String,
    ): List<String> = schema.path(keyword).values().map { nameOf(it.path("\$ref")) }

    /** Returns the name of the schema that [reference] points at, or the name that it is itself. */
    private fun nameOf(reference: JsonNode): String = reference.asString("").substringAfterLast('/')

    private companion object {
        const val DISCRIMINATOR = "discriminator"
    }
}
