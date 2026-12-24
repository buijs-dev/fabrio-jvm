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
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.ir.TypeIr
import dev.buijs.fabrio.codegen.pipeline.Check
import dev.buijs.fabrio.codegen.pipeline.Reporter
import dev.buijs.rialto.core.diagnostics.api.Severity

/**
 * Rejects a union of value objects that has no Kotlin type (`RIALTO-G006`).
 *
 * Fabrio stores and maps such a union as a value of a sealed type in the domain. That type is authored in a code-first
 * build and generated in a contract-first build. Without the option `domainPackage` there is no domain, so the union
 * has no type.
 *
 * The mapper pass reports a type that the type index does not have.
 */
internal class UnionTypeCheck(
    private val options: FabrioOptions,
) : Check {
    override val name: String = "domain.union-type"

    override fun check(
        ir: ContractIr,
        reporter: Reporter,
    ) {
        if (options.domainPackage != null) {
            return
        }

        ir.types.values
            .filterIsInstance<TypeIr.Union>()
            .filter { union -> union.variants.values.all { ir.types[it.name] is TypeIr.Value } }
            .forEach { union ->
                reporter.report(
                    Severity.ERROR,
                    ID,
                    "Union ${union.name} has no authored Kotlin type",
                    "/types/${union.name}",
                )
            }
    }

    private companion object {
        const val ID = "RIALTO-G006"
    }
}
