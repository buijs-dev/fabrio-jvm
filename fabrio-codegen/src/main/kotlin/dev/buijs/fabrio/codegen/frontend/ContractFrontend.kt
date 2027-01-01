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
package dev.buijs.fabrio.codegen.frontend

import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.rialto.core.contract.api.ValidContract
import dev.buijs.rialto.core.document.api.LocatedDocument
import dev.buijs.rialto.core.model.api.Contract
import dev.buijs.rialto.core.sources.api.Sources

/**
 * Turns a valid Rialto contract into a [ContractIr], as the first step of the pipeline.
 *
 * The frontend resolves every reference of the contract. It does not validate the contract, because rialto-core did
 * that before the run. It reads no generated or authored source code.
 *
 * [ContractResolver] looks up the references and the sources. An extension of it builds each section of the IR, in a
 * file that is named after the file of that section. For example, `TypeIrs.kt` builds each
 * [dev.buijs.fabrio.codegen.ir.TypeIr].
 */
internal object ContractFrontend {
    /** Returns the IR of [valid], with the sources that the validation loaded. */
    fun build(valid: ValidContract): ContractIr = build(valid.contract, valid.document, valid.sources)

    /**
     * Returns the IR of [contract], which was read from [document] and refers to [sources].
     *
     * Only rialto-core can create a [ValidContract]. The tests of the frontend call this function, because they use
     * contracts that the validation rejects.
     */
    fun build(
        contract: Contract,
        document: LocatedDocument,
        sources: Sources,
    ): ContractIr {
        val resolver = ContractResolver(contract, document.file, sources)
        val types = resolver.types()
        return ContractIr(
            contract = contract,
            document = document,
            sources = contract.sources.mapValues { (name, _) -> resolver.source(name) },
            types = types,
            shapes = resolver.shapes(types),
            operations = resolver.operations(),
            mappings = resolver.mappings(),
            storage = resolver.storage(),
            events = resolver.events(),
            streams = resolver.streams(),
            subscriptions = resolver.subscriptions(),
            presentation = resolver.presentation(),
            auth = resolver.auth(),
        )
    }
}
