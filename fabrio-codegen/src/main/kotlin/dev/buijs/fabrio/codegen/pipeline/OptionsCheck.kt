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
package dev.buijs.fabrio.codegen.pipeline

import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.rialto.core.model.api.SourceKind

/**
 * Fails when the [options] name an API source that the contract does not have, such as `shipmnt.modelPackage`.
 *
 * Otherwise the source that was meant would silently get the options for every source. The mistake is in the build and
 * not in the contract, so it is no diagnostic.
 */
internal class OptionsCheck(
    private val options: FabrioOptions,
) : Check {
    override val name: String = "options"

    override fun check(
        ir: ContractIr,
        reporter: Reporter,
    ) {
        val sources =
            ir.sources.values
                .filter { it.kind in API_KINDS }
                .map { it.name }
                .sorted()
        val unknown =
            options.apis.keys
                .filterNot { it in sources }
                .sorted()
        require(unknown.isEmpty()) {
            val known = sources.joinToString().ifEmpty { "none" }
            "Options for ${unknown.joinToString()}, which the contract has no API source for; its API sources: $known"
        }
    }

    private companion object {
        val API_KINDS = setOf(SourceKind.OPENAPI, SourceKind.ASYNCAPI)
    }
}
