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

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.DeclarationRef
import dev.buijs.fabrio.codegen.ir.MappingIr
import dev.buijs.fabrio.codegen.ir.MappingSide
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.ir.TypeRef
import dev.buijs.fabrio.codegen.pipeline.Check
import dev.buijs.fabrio.codegen.pipeline.Reporter
import dev.buijs.rialto.core.diagnostics.api.Severity
import dev.buijs.rialto.core.model.api.SourceKind
import dev.buijs.rialto.core.model.api.TypeExpression

/**
 * Rejects a mapping of an OpenAPI schema for which Fabrio does not generate a mapper yet (`RIALTO-G009`).
 *
 * These mappings are rejected:
 * - A mapping to another schema, also of another source. Fabrio maps a schema to a contract type or shape.
 * - A mapping of a type or shape with a `binary` property, which has no Kotlin type in Fabrio yet.
 * - A mapping of a value object with `wraps`. Fabrio only maps such an object as the value of a property.
 *
 * An OpenAPI side is always one of `components.schemas` (K1.13).
 *
 * **Not checked.** A mapping without an OpenAPI schema, such as one of an AsyncAPI message, is ignored. Fabrio
 * generates no mapper for it and reports no error. Without `domainPackage` Fabrio generates no mappers at all,
 * so nothing is checked.
 */
internal class MappingSupportCheck(
    private val options: FabrioOptions,
) : Check {
    override val name: String = "mapping.support"

    override fun check(
        ir: ContractIr,
        reporter: Reporter,
    ) {
        if (options.domainPackage == null) {
            return
        }

        ir.mappings.forEachIndexed { index, mapping ->
            val elements = listOf(mapping.source, mapping.target).filterIsInstance<MappingSide.Element>()
            if (elements.none { ir.sources.getValue(it.reference.source).kind == SourceKind.OPENAPI }) {
                return@forEachIndexed
            }

            val reason =
                if (elements.size == 2) {
                    "maps two schemas: Fabrio maps a schema only to a contract type or shape yet"
                } else {
                    contractSide(ir, mapping)
                }

            reason?.let {
                val message = "Mapping ${mapping.source.text} to ${mapping.target.text} $it"
                reporter.report(Severity.ERROR, ID, message, "/mappings/$index")
            }
        }
    }

    /** Returns why the contract type or shape of [mapping] does not map yet, or `null` when it does. */
    private fun contractSide(
        ir: ContractIr,
        mapping: MappingIr,
    ): String? {
        val side = listOf(mapping.source, mapping.target).filterIsInstance<MappingSide.Contract>().first()
        val declaration = side.declaration
        // A shape selects properties of its type: a shape of a type with a binary property is rejected as well.
        val type =
            if (declaration is DeclarationRef.ShapeOf) {
                ir.shapes
                    .getValue(
                        declaration.name,
                    ).source.name
            } else {
                declaration.name
            }

        val declared = ir.types.getValue(type)
        if (declared is TypeIr.Value && declared.wraps != null) {
            return "maps $type, which wraps a scalar, to a schema: Fabrio maps it only as the value of a property yet"
        }

        return declared.properties.values
            .firstOrNull { it.type == TypeRef.Scalar(TypeExpression.Scalar.BINARY) }
            ?.let { "maps the binary property $type.${it.name}: Fabrio has no Kotlin type for a binary yet" }
    }

    private companion object {
        const val ID = "RIALTO-G009"
    }
}
