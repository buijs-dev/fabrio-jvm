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

import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.SourceIr
import dev.buijs.fabrio.codegen.pipeline.ContributionWriter
import dev.buijs.fabrio.codegen.pipeline.FabrioOptions
import dev.buijs.fabrio.codegen.pipeline.Pass
import dev.buijs.fabrio.codegen.types.DomainNames
import dev.buijs.fabrio.codegen.types.KotlinTypes
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.model.api.SourceKind

/**
 * Collects [MAPPERS], which hold how each mapped schema of an OpenAPI source maps to its domain class (M1–M4).
 *
 * **Names.** The pass needs the names of the domain classes ([DomainNames]). Without [FabrioOptions.domainPackage]
 * there is nothing to map to.
 *
 * **Directions.** Fabrio maps a request to a command, never to an entity. An entity, or a union with an entity variant,
 * therefore only maps to the wire model. A value object and a projection map in the direction of their mapping.
 *
 * **Rejections.** The pass rejects what the emitters cannot write:
 * - `RIALTO-G006` is a class that the type index of a code-first build does not have.
 * - `RIALTO-G008` is a pair that is mapped twice.
 * - `RIALTO-G009` is a field without a value, or a rule that the mapper cannot apply.
 * - `RIALTO-G010` is a nested model without a mapper.
 * - `RIALTO-G011` is a group of models that hold each other while one takes custom mappings.
 * - `RIALTO-G013` is a union with variants that a mapper cannot tell apart.
 */
internal class MapperPass(
    private val options: FabrioOptions,
) : Pass {
    override val name: String = "mapping.mappers"

    override val capabilities: Set<String> =
        setOf(
            "mapping.direction.reverse",
            "mapping.partial",
            "mapping.nested",
            "mapping.collection",
            "mapping.collection.set",
            "mapping.enum",
            "mapping.union",
            "mapping.wrapper",
            "mapping.converter.external",
            "mapping.custom",
        )

    override fun contribute(
        ir: ContractIr,
        contributions: ContributionWriter,
    ) {
        val names = DomainNames.of(options)
        if (names == null) {
            contributions.put(MAPPERS, emptyList())
            return
        }

        val types = KotlinTypes(ir, names)
        val builders =
            ir.sources.values
                .filterIsInstance<SourceIr.Document>()
                .filter { it.kind == SourceKind.OPENAPI }
                .map { MapperBuilder(ir, it, options.api(it.name), types) }
        val indexes = builders.map { MappingIndex(it.build()) }

        repeated(builders, contributions)
        unsupported(ir, indexes, contributions)
        unmapped(indexes, contributions)
        cyclic(indexes, contributions)
        conflicting(indexes, contributions)
        types.unnamed.forEach { (pointer, message) -> contributions.reject(UNNAMED, message, pointer) }

        contributions.put(MAPPERS, indexes)
    }

    private fun repeated(
        builders: List<MapperBuilder>,
        contributions: ContributionWriter,
    ) = builders.flatMap { it.repeated.entries }.forEach { (pointer, pair) ->
        val message =
            "'${pair.schema}' and '${pair.contract}' are mapped already: one mapping maps a pair, in one or both " +
                "directions"
        contributions.reject(REPEATED, message, pointer)
    }

    private fun unsupported(
        ir: ContractIr,
        indexes: List<MappingIndex>,
        contributions: ContributionWriter,
    ) = indexes.flatMap { it.mappings }.forEach { mapping ->
        val declared = ir.mappings[mapping.pointer.substringAfterLast('/').toInt()]
        val target = mapping.domainClass.substringAfterLast('.')
        val subject = "Mapping ${declared.source.text} to ${declared.target.text}"
        val missing =
            mapping.missing.map { (field, reason) -> "gives `$field` of $target no value: $reason" }
        val unscoped =
            mapping.unscoped.map { (field, reason) ->
                "converts `$field` per element, but $reason: only `scope: whole` converts it (M3.9)"
            }

        val misread =
            mapping.misread.flatMap { (field, members) ->
                members.map { (member, other) ->
                    "keeps the member `$member` of `$field` as its text, which `members` reads as `$other`: name " +
                        "`$member` in `members` too (M3.3, M3.5)"
                }
            }

        val problems = missing + unscoped + misread + mapping.misformatted
        problems.forEach { contributions.reject(UNSUPPORTED, "$subject $it", mapping.pointer) }
    }

    private fun unmapped(
        indexes: List<MappingIndex>,
        contributions: ContributionWriter,
    ) = indexes.flatMap { it.unmapped }.forEach { (model, parent) ->
        val side = if (model.toDto) "wire" else "domain"
        val message =
            "${model.located} holds the model ${model.schema}, which Fabrio does not map with ${model.domainClass} " +
                "toward the $side yet"
        contributions.reject(UNMAPPED, message, parent.pointer)
    }

    private fun cyclic(
        indexes: List<MappingIndex>,
        contributions: ContributionWriter,
    ) = indexes.flatMap { it.cycles }.forEach { group ->
        val schemas = group.map { it.schema }.distinct()
        val message =
            "The mappings of ${schemas.dropLast(1).joinToString()} and ${schemas.last()} hold each other, and one of " +
                "them takes a mapping of its own (`custom`, a replace or a list of identities): Fabrio does not " +
                "generate that yet"
        contributions.reject(CYCLIC, message, group.first().pointer)
    }

    private fun conflicting(
        indexes: List<MappingIndex>,
        contributions: ContributionWriter,
    ) = indexes.flatMap { UnionConflicts.of(it.source) }.forEach { (pointer, message) ->
        contributions.reject(CONFLICTING, message, pointer)
    }

    private fun ContributionWriter.reject(
        id: String,
        message: String,
        pointer: String,
    ) = report(Severity.ERROR, id, message, pointer)

    private companion object {
        /** A type, shape or enum member that has no class in the type index. */
        const val UNNAMED = "RIALTO-G006"

        /** A pair that an earlier mapping already maps. */
        const val REPEATED = "RIALTO-G008"

        /**
         * A mapping that Fabrio cannot generate.
         *
         * - It leaves a field without a value.
         * - It converts elements that a side does not have.
         * - It does not bring back a member of an enum.
         * - It declares a text for an enum or discriminator that does not fit the `format` of the schema.
         */
        const val UNSUPPORTED = "RIALTO-G009"

        /**
         * A nested model whose own mapping Fabrio does not generate in a direction that its parent maps.
         *
         * This is an entity toward the domain. In either direction it is an entity of which the domain only holds the
         * identity. Rialto itself rejects a nested model without a mapping of its own (M4.1).
         */
        const val UNMAPPED = "RIALTO-G010"

        /** Models that hold each other while one of them takes custom mappings. */
        const val CYCLIC = "RIALTO-G011"

        /** Variants of a union that a mapper cannot tell apart ([UnionConflicts]). */
        const val CONFLICTING = "RIALTO-G013"
    }
}
