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

import dev.buijs.fabrio.codegen.ir.closure

/**
 * The mapper of a model ([Mapping]) or of a union ([UnionMapper]) in one source.
 *
 * The functions of a mapper take the interface [mappingInterface] when the mapper needs custom mappings. That is also
 * the case when a mapper that it calls needs them ([MappingIndex.needsMapping]).
 */
internal sealed interface Mapper {
    /** The schema of the wire model. */
    val schema: String

    /** The class of the domain that the schema maps to. */
    val domainClass: String

    /** The JSON Pointer of the mapping in the contract. */
    val pointer: String

    /** The class of the wire model. */
    val dto: String

    /** The first part of the name of the file, and of the interface that ends in `Mapping`. */
    val baseName: String

    val mappingInterface: String

    /** Whether the mapper has custom mappings of its own. */
    val hasCustom: Boolean

    /** The values that map through another mapper, also when Fabrio does not generate that mapper yet. */
    val nested: List<NestedModel>

    /** Returns whether the mapper has a function toward the wire when [toDto] is set, or else toward the domain. */
    fun maps(toDto: Boolean): Boolean

    /** Returns the name of the function toward the wire when [toDto] is set, or else toward the domain. */
    fun function(toDto: Boolean): String = "to" + (if (toDto) dto else domainClass).substringAfterLast('.')
}

/**
 * A wire model of [schema] that another model or union holds, where the domain holds [domainClass].
 *
 * The model maps toward the wire when [toDto] is set, or else toward the domain. [located] describes its place for a
 * message.
 */
internal data class NestedModel(
    val schema: String,
    val domainClass: String,
    val toDto: Boolean,
    val located: String,
)

/** The mappers of [source], and how they call each other. */
internal class MappingIndex(
    val source: SourceMappers,
) {
    /**
     * The number of mappers for each schema.
     *
     * A mapper is also named after its domain class when its schema has more than one mapper.
     */
    private val mappersOf =
        (source.targets.map { it.schema } + source.unions.map { it.schema }).groupingBy { it }.eachCount()

    val mappings: List<Mapping> =
        source.targets.map { Mapping(source, it, baseName(it.schema, it.className)) }

    val unions: List<UnionMapper> =
        source.unions.map { UnionMapper(source, it, baseName(it.schema, it.unionClass)) }

    private val mappers: List<Mapper> = mappings + unions

    private val byPair = mappers.associateBy { it.schema to it.domainClass }

    private val nested: Map<Mapper, Set<Mapper>> =
        mappers.associateWith { mapper ->
            mapper.nested
                .filter(::isMapped)
                .map(::mapper)
                .toSet()
        }

    private val needing: Set<Mapper> =
        mappers.filter { mapper -> closure(listOf(mapper), nested::getValue).any { it.hasCustom } }.toSet()

    /**
     * The nested models that Fabrio does not map in a direction of their parent, each with that parent.
     *
     * This is an entity toward the domain (M4.1). It is also an entity of which the domain only holds the identity
     * through `relation: reference`, because an identity gives no entity (M3.13). Rialto itself rejects any other model
     * without a mapping.
     */
    val unmapped: List<Pair<NestedModel, Mapper>> =
        mappers.flatMap { mapper -> mapper.nested.filterNot(::isMapped).map { it to mapper } }

    /**
     * The groups of mappers that hold each other and take a mapping, in the order of the contract.
     *
     * The interfaces of such a group would have to extend each other. A single mapper that holds itself is no group.
     */
    val cycles: List<List<Mapper>> =
        mappers
            .filter { it in needing }
            .map { mapper -> closure(listOf(mapper), nested::getValue).filter { mapper in reachable(it) } }
            .filter { it.size > 1 }
            .map { group -> group.sortedBy { it.pointer.substringAfterLast('/').toInt() } }
            .distinct()

    /** Returns the mapper for [model], which must not be one of [unmapped]. */
    fun mapper(model: NestedModel): Mapper = byPair.getValue(model.schema to model.domainClass)

    /**
     * Returns whether the functions of [mapper] take its interface.
     *
     * They do when the mapper has custom mappings, or when a mapper that it calls has them.
     */
    fun needsMapping(mapper: Mapper): Boolean = mapper in needing

    /**
     * Returns the interfaces that the interface of [mapper] extends.
     *
     * These are the interfaces of the other mappers that it calls, as far as those take one.
     */
    fun supertypes(mapper: Mapper): List<String> =
        nested.getValue(mapper).filter { it != mapper && it in needing }.map { it.mappingInterface }

    /** Returns the interface of each mapper that takes one. */
    fun interfaces(): List<Pair<Mapper, MappingInterface>> =
        mappers.filter { it in needing }.map { mapper ->
            val functions = (mapper as? Mapping)?.functions.orEmpty()
            mapper to MappingInterface(mapper.mappingInterface, supertypes(mapper), functions)
        }

    private fun isMapped(model: NestedModel): Boolean =
        byPair[model.schema to model.domainClass]?.maps(model.toDto) == true

    /**
     * Returns the mappers that [mapper] calls, directly or through others.
     *
     * The result includes [mapper] itself when one of those calls it again.
     */
    private fun reachable(mapper: Mapper): Set<Mapper> = closure(nested.getValue(mapper), nested::getValue)

    private fun baseName(
        schema: String,
        domainClass: String,
    ): String {
        val dtoName = source.models.getValue(schema).simpleName
        return if (mappersOf.getValue(schema) > 1) "${dtoName}To${domainClass.substringAfterLast('.')}" else dtoName
    }
}

/** One function `name(source: sourceType): returnType` of a mapping interface, which [custom] implements. */
internal data class MappingFunction(
    val name: String,
    val sourceType: String,
    val returnType: String,
    val custom: CustomMapping,
    /**
     * The value that the function maps.
     *
     * It is `null` for a field without a property on the wire, and for a property without a field.
     */
    val value: MappedValue?,
)

/** The interface [name] of a [Mapper], with its functions and the interfaces that it extends. */
internal data class MappingInterface(
    val name: String,
    val supertypes: List<String>,
    val functions: List<MappingFunction>,
) {
    val simpleName: String
        get() = name.substringAfterLast('.')
}
