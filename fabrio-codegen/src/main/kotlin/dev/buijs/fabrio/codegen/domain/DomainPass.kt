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

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.emit.memberName
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.PropertyIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.pipeline.ContributionWriter
import dev.buijs.fabrio.codegen.pipeline.Pass
import dev.buijs.fabrio.codegen.types.HeldTypes
import dev.buijs.rialto.core.model.api.TypeDecl

/**
 * Collects the domain classes of a contract-first build in [DOMAIN_TYPES], with one declaration per type.
 *
 * An entity and a value object check their declarative constraints on construction, and then call their authored
 * invariant. A value that breaks them can therefore not exist (D3.6, D4.3).
 *
 * [DomainSupportCheck] first rejects what Fabrio does not generate yet. [DomainTypes.generates] decides whether a build
 * is contract-first.
 */
internal class DomainPass(
    private val options: FabrioOptions,
) : Pass {
    override val name: String = "domain.types"

    override val capabilities: Set<String> =
        setOf(
            "domain.entity",
            "domain.value-object",
            "domain.projection",
            "domain.union",
            "domain.relationship",
        )

    override fun contribute(
        ir: ContractIr,
        contributions: ContributionWriter,
    ) {
        val packageName = options.domainPackage?.takeIf { DomainTypes.generates(options) }
        if (packageName == null) {
            contributions.put(DOMAIN_TYPES, emptyList())
            return
        }

        val types = DomainTypes(ir, packageName)
        val variants = variants(ir)
        val held = HeldTypes(ir)
        val keys = UniqueKeys(ir, packageName)
        val declarations = ir.types.values.map { type -> Declaration(types, held, keys, type, variants).type() }
        contributions.put(DOMAIN_TYPES, declarations)
    }

    /** Returns the unions of each variant type, with the discriminator value of the variant in each union. */
    private fun variants(ir: ContractIr): Map<String, List<Pair<TypeIr.Union, String>>> =
        ir.types.values
            .filterIsInstance<TypeIr.Union>()
            .flatMap { union -> union.variants.map { (value, variant) -> variant.name to (union to value) } }
            .groupBy({ it.first }, { it.second })

    /** Makes the declaration of one [type]. */
    private class Declaration(
        private val types: DomainTypes,
        held: HeldTypes,
        uniqueKeys: UniqueKeys,
        private val type: TypeIr,
        variants: Map<String, List<Pair<TypeIr.Union, String>>>,
    ) {
        private val unions = variants[type.name].orEmpty()

        /**
         * The properties that the unions of this variant declare, which are their discriminator and an identity they
         * share.
         */
        private val discriminators = held.discriminators(type)
        private val shared = unions.flatMap { (union, _) -> union.properties.keys }.toSet()

        private val constraints = DomainConstraints(types, held, uniqueKeys, type)

        fun type(): DomainType {
            val form =
                when (type) {
                    is TypeIr.Enum -> enum(type)
                    is TypeIr.Union -> union(type)
                    is TypeIr.Projection -> record(invariant = null)
                    is TypeIr.Value -> value(type)
                    is TypeIr.Entity -> record(type.declaration.invariant)
                }

            return DomainType(types.packageName, type.name, type.declaration.description(), form)
        }

        private fun enum(type: TypeIr.Enum) =
            DomainForm.Enum(
                type.members.associateBy(::memberName),
                type.declaration.extensible,
            )

        private fun union(type: TypeIr.Union): DomainForm.Union {
            val identity =
                type.properties.values.map {
                    DomainField(
                        it.name,
                        types.kotlin(type, it.name),
                        it.description(),
                    )
                }

            return DomainForm.Union(listOf(DomainField(type.discriminator, STRING)) + identity)
        }

        private fun value(type: TypeIr.Value): DomainForm {
            val wraps = type.wraps ?: return record(type.declaration.invariant)
            return DomainForm.Wrapper(types.kotlin(wraps), constraints.wrapped(wraps), type.declaration.invariant)
        }

        /**
         * Returns the declaration of an entity, value object or projection.
         *
         * A property of a projection has the name of its key.
         */
        private fun record(invariant: String?): DomainForm.Record {
            val properties = type.properties.filterKeys { it !in discriminators }
            val fields =
                properties.map { (name, property) ->
                    DomainField(
                        name,
                        types.kotlin(type, name),
                        property.description(),
                        override = name in shared,
                    )
                }

            return DomainForm.Record(
                fields = fields,
                supertypes = unions.map { (union, _) -> "${types.packageName}.${union.name}" },
                // A variant of two unions with one discriminator and one value holds it once.
                constants = unions.map { (union, value) -> DomainConstant(union.discriminator, value) }.distinct(),
                checks = properties.flatMap { (name, property) -> constraints.of(name, property) },
                keys =
                    properties.values
                        .mapNotNull(constraints::uniqueKey)
                        .flatMap { it.functions }
                        .distinct(),
                invariant = invariant,
            )
        }

        private fun PropertyIr.description(): String? = declaration.description

        private fun TypeDecl.description(): String? =
            when (this) {
                is TypeDecl.Entity -> description
                is TypeDecl.Value -> description
                is TypeDecl.Enum -> description
                is TypeDecl.Union -> description
                is TypeDecl.Projection -> description
            }
    }

    private companion object {
        const val STRING = "kotlin.String"
    }
}
