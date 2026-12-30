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
import dev.buijs.fabrio.codegen.ir.TypeKind
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.fabrio.codegen.pipeline.Check
import dev.buijs.fabrio.codegen.pipeline.Reporter
import dev.buijs.fabrio.codegen.types.DomainNames
import dev.buijs.fabrio.codegen.types.HeldTypes
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.model.api.Property
import dev.buijs.rialto.core.model.api.PropertyRelation
import dev.buijs.rialto.core.model.api.TypeDecl

/**
 * Rejects what Fabrio does not generate into the domain classes of a contract-first build yet (`RIALTO-G007`).
 *
 * Without this check, Fabrio would generate a class that does not keep its contract (C4.1, M1.2).
 * [DomainTypes.generates] decides whether a build is contract-first.
 *
 * **Properties.** These properties are rejected:
 * - A property with `format`, `default`, `maxSize`, `mediaTypes`, `requiredWhen`, `absentWhen`, `minimumOf` or
 *   `maximumOf`.
 * - A property with a `pattern` that does not translate to Java ([EcmaPattern]).
 * - A collection or map of `decimal(p,s)`, because its elements would not be checked.
 * - A list with `uniqueItems` whose elements hold a union with a `decimal`, `bytes` or `json`.
 * - A `relation: reference` to an entity whose identity is not one property.
 *
 * **Types.** These types are rejected:
 * - An enum whose members do not give distinct Kotlin names, or an extensible enum with a member `Other`.
 * - A variant of two unions that have the same discriminator but give it another value.
 * - A type with an `invariant` that is no name of a Kotlin function, such as `com.example.Check`.
 */
internal class DomainSupportCheck(
    private val options: FabrioOptions,
) : Check {
    override val name: String = "domain.support"

    override fun check(
        ir: ContractIr,
        reporter: Reporter,
    ) {
        if (!DomainTypes.generates(options)) {
            return
        }

        val held = HeldTypes(ir)
        val keys = UniqueKeys(ir, "")
        ir.types.values.forEach { type ->
            val pointer = "/types/${type.name}"
            if (type !is TypeIr.Projection) {
                type.properties.values.forEach { property ->
                    property(held, keys, property).forEach {
                        reporter.reject("${type.name}.${property.name}: $it", "$pointer/properties/${property.name}")
                    }
                }
            }

            when (type) {
                is TypeIr.Enum -> enum(type)?.let { reporter.reject("Enum ${type.name}: $it", pointer) }
                else -> variant(ir, type)?.let { reporter.reject("${type.name}: $it", pointer) }
            }

            invariant(type)?.let { reporter.reject("${type.name}: $it", "$pointer/invariant") }
        }
    }

    /** Returns every reason why [property] is not generated yet, which is empty when it is. */
    private fun property(
        held: HeldTypes,
        keys: UniqueKeys,
        property: PropertyIr,
    ): List<String> {
        val declaration = property.declaration
        val unsupported = UNSUPPORTED.filter { (_, present) -> present(declaration) }.keys
        val pattern = declaration.pattern
        return listOfNotNull(
            "${unsupported.joinToString { "`$it`" }} is not generated yet".takeIf { unsupported.isNotEmpty() },
            "the pattern '$pattern' has no faithful Java translation (K2.6)"
                .takeIf { pattern != null && EcmaPattern.toJava(pattern) == null },
            "a collection or map of decimal(p,s) is not generated yet".takeIf { property.type.hasDecimalElements() },
            "a reference to an entity whose identity is not one property is not generated yet"
                .takeIf { hasNoSingleIdentity(held, property) },
            "`uniqueItems` on elements that hold a union with a decimal, bytes or json is not generated yet (D3.8)"
                .takeIf { hasUniqueUnionsComparedAsJson(keys, property) },
        )
    }

    /**
     * Returns whether [property] is a list with `uniqueItems` whose elements hold a union that needs a key.
     *
     * Such a key would need a `when` over the variants ([UniqueKeys]).
     */
    private fun hasUniqueUnionsComparedAsJson(
        keys: UniqueKeys,
        property: PropertyIr,
    ): Boolean {
        val list = property.type as? TypeRef.ListOf
        if (list == null || !property.declaration.uniqueItems) {
            return false
        }

        return keys.holdsUnionComparedAsJson(list.element)
    }

    /** Returns whether [property] refers to an entity, or a union of entities, without a single identity property. */
    private fun hasNoSingleIdentity(
        held: HeldTypes,
        property: PropertyIr,
    ): Boolean {
        if (property.declaration.relation != PropertyRelation.REFERENCE) {
            return false
        }

        // A reference names an entity, a union of entities or the identity type of one (D3.9, `RIALTO-P049`).
        val named = property.type.innermost as TypeRef.Named
        return named.kind in REFERABLE && held.identified(named) == null
    }

    /** Returns why the authored invariant of [type] cannot be called, or `null` when its name is that of a function. */
    private fun invariant(type: TypeIr): String? {
        val invariant =
            when (val declaration = type.declaration) {
                is TypeDecl.Entity -> declaration.invariant
                is TypeDecl.Value -> declaration.invariant
                else -> null
            }

        return invariant?.takeUnless(IDENTIFIER::matches)?.let { "the invariant '$it' is no name of a Kotlin function" }
    }

    private fun enum(type: TypeIr.Enum): String? {
        val constants = type.members.map(::memberName)
        val invalid = constants.filterNot { IDENTIFIER.matches(it) }
        return when {
            invalid.isNotEmpty() -> {
                "the members ${invalid.joinToString()} give no Kotlin name"
            }
            constants.toSet().size < constants.size -> {
                "two members give the same Kotlin name"
            }
            type.declaration.extensible && DomainNames.OTHER in constants -> {
                "an extensible enum holds another value in `${DomainNames.OTHER}`, so no member is named so"
            }
            COMPANION in constants -> {
                "an enum has `of(wire)` in its companion object, so no member is named `$COMPANION`"
            }
            else -> {
                null
            }
        }
    }

    private fun variant(
        ir: ContractIr,
        type: TypeIr,
    ): String? {
        val values =
            ir.types.values
                .filterIsInstance<TypeIr.Union>()
                .flatMap { union ->
                    union.variants.filterValues { it.name == type.name }.keys.map {
                        union.discriminator to
                            it
                    }
                }

        val conflicting = values.groupBy({ it.first }, { it.second }).filterValues { it.toSet().size > 1 }.keys
        return conflicting.firstOrNull()?.let { "a variant of unions with another value of `$it`" }
    }

    private fun Reporter.reject(
        message: String,
        pointer: String,
    ) = report(Severity.ERROR, ID, "$message in contract-first", pointer)

    private fun TypeRef.hasDecimalElements(): Boolean = (content as? TypeRef.Scalar)?.precision != null

    private companion object {
        const val ID = "RIALTO-G007"
    }
}

private val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")

/**
 * The name of the companion object of a generated enum.
 *
 * No member can have this name, because the companion object holds `of(wire)`.
 */
private const val COMPANION = "Companion"
private val REFERABLE = setOf(TypeKind.ENTITY, TypeKind.UNION)

private val UNSUPPORTED: Map<String, (Property) -> Boolean> =
    mapOf(
        "format" to { it.format != null },
        "default" to { it.default != null },
        "maxSize" to { it.maxSize != null },
        "mediaTypes" to { it.mediaTypes.isNotEmpty() },
        "requiredWhen" to { it.requiredWhen.isNotEmpty() },
        "absentWhen" to { it.absentWhen.isNotEmpty() },
        "minimumOf" to { it.minimumOf != null },
        "maximumOf" to { it.maximumOf != null },
    )
