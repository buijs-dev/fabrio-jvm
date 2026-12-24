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
import dev.buijs.rialto.core.contract.api.ContractValidator
import dev.buijs.rialto.core.diagnostics.api.Diagnostic
import dev.buijs.rialto.core.diagnostics.api.Outcome
import dev.buijs.rialto.core.document.api.LocatedDocument
import dev.buijs.rialto.core.model.api.Contract
import dev.buijs.rialto.core.sources.api.RemoteMode
import dev.buijs.rialto.core.sources.api.Sources
import java.nio.file.Path

/** Reports that a contract cannot be read into the IR, because rialto-core found it invalid. */
class ContractLoadException(
    message: String,
    /** The errors of the validation, and the warnings that come with them. */
    val diagnostics: List<Diagnostic>,
) : IllegalArgumentException(message)

/**
 * Reads a Rialto contract into a [ContractIr], as the first step of the pipeline.
 *
 * The frontend validates the contract with rialto-core, loads its sources and resolves every reference. It reads no
 * generated or authored source code.
 *
 * [ContractResolver] looks up the references and the sources. An extension of it builds each section of the IR, in a
 * file that is named after the file of that section. For example, `TypeIrs.kt` builds each
 * [dev.buijs.fabrio.codegen.ir.TypeIr].
 */
object ContractFrontend {
    /**
     * Validates the contract at [file] with its fragments and sources, and returns its IR with the warnings.
     *
     * **Remote sources.** These are read [RemoteMode.OFFLINE] by default. Generating is part of a build, which should
     * not use the network or write the lock of the contract.
     *
     * The sources then come from the cache, which `rialto validate` or the task `rialtoValidate` fills in
     * [RemoteMode.LOCKED]. A remote source that is not cached fails validation (`RIALTO-S003`). Pass
     * [RemoteMode.LOCKED] to fetch it here.
     *
     * @throws ContractLoadException if the contract is not valid
     */
    fun load(
        file: Path,
        remote: RemoteMode = RemoteMode.OFFLINE,
    ): ContractIr =
        when (val validation = ContractValidator.validate(file, remote)) {
            is Outcome.Nok -> {
                val diagnostics = validation.diagnostics
                val message = diagnostics.joinToString("\n") { "${it.id} ${it.message} (${it.location})" }
                throw ContractLoadException("Contract $file is not valid:\n$message", diagnostics)
            }
            is Outcome.Ok -> {
                val valid = validation.value
                build(valid.contract, valid.document, valid.sources, validation.diagnostics)
            }
        }

    /**
     * Returns the IR of a valid [contract] that was read from [document].
     *
     * [sources] are its loaded sources, and [warnings] are those of the validation.
     */
    fun build(
        contract: Contract,
        document: LocatedDocument,
        sources: Sources,
        warnings: List<Diagnostic> = emptyList(),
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
            warnings = warnings,
        )
    }
}
