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
import dev.buijs.rialto.core.diagnostics.Diagnostic
import dev.buijs.rialto.core.diagnostics.Outcome
import dev.buijs.rialto.core.diagnostics.Severity
import dev.buijs.rialto.core.document.LocatedDocument
import dev.buijs.rialto.core.model.Contract
import dev.buijs.rialto.core.sources.RemoteMode
import dev.buijs.rialto.core.sources.Sources
import dev.buijs.rialto.core.validation.ContractValidator
import java.nio.file.Path

/** A contract that cannot be read into the IR, because rialto-core found it invalid. */
class ContractLoadException(
    message: String,
    /** The errors of validation. */
    val diagnostics: List<Diagnostic>,
) : IllegalArgumentException(message)

/**
 * The frontend of the pipeline: a Rialto contract to a [ContractIr]. It validates the contract with
 * rialto-core, loads its sources and resolves every reference; it reads no generated or authored
 * source text.
 *
 * The lookups are in [ContractResolver], which also looks up the sources. Every other section is built by an
 * extension of it in the frontend file named after the file of its IR: the [dev.buijs.fabrio.codegen.ir.TypeIr]s
 * in `TypeIrs.kt`, the auth in `AuthIrs.kt`, and so on.
 */
object ContractFrontend {
    /**
     * Validates the contract at [file] (with its fragments and sources) and builds its IR, with the warnings of
     * validation.
     *
     * Remote sources are read [RemoteMode.OFFLINE] by default: generating is part of a build, which should
     * neither reach the network nor write the lock of the contract. They come from the cache, which `rialto
     * validate` or the `rialtoValidate` task fills in [RemoteMode.LOCKED]; a remote source that is not cached
     * fails validation (`RIALTO-S003`). Pass [RemoteMode.LOCKED] to fetch it here.
     */
    fun load(
        file: Path,
        remote: RemoteMode = RemoteMode.OFFLINE,
    ): ContractIr =
        when (val validation = ContractValidator.validate(file, remote)) {
            is Outcome.Nok -> {
                val errors = validation.diagnostics.filter { it.severity == Severity.ERROR }
                val message = errors.joinToString("\n") { "${it.id} ${it.message} (${it.location})" }
                throw ContractLoadException("Contract $file is not valid:\n$message", errors)
            }
            is Outcome.Ok -> {
                val valid = validation.value
                build(valid.contract, valid.document, valid.sources, validation.diagnostics)
            }
        }

    /**
     * The IR of a valid [contract], read from [document], with its loaded [sources] and the [warnings] of
     * validation.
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
