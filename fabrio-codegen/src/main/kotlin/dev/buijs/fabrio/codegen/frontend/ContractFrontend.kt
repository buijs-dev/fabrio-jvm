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
import dev.buijs.rialto.core.model.Contract
import dev.buijs.rialto.core.sources.RemoteMode
import dev.buijs.rialto.core.sources.Sources
import dev.buijs.rialto.core.validation.ContractValidator
import java.nio.file.Path

/** A contract that cannot be read into the IR: it is invalid, or a reference does not resolve. */
class ContractLoadException(
    message: String,
    /** The errors of validation; empty when the IR itself could not be built. */
    val diagnostics: List<Diagnostic> = emptyList(),
) : IllegalArgumentException(message)

/**
 * The frontend of the pipeline: a Rialto contract to a [ContractIr]. It validates the contract with
 * rialto-core, loads its sources and resolves every reference; it reads no generated or authored
 * source text.
 */
object ContractFrontend {
    /** Validates the contract at [file] (with its fragments and sources) and builds its IR. */
    fun load(
        file: Path,
        remote: RemoteMode = RemoteMode.OFFLINE,
    ): ContractIr {
        val valid =
            when (val validation = ContractValidator.validate(file, remote)) {
                is Outcome.Nok -> {
                    val errors = validation.diagnostics.filter { it.severity == Severity.ERROR }
                    throw ContractLoadException(
                        "Contract $file is not valid:\n" +
                            errors.joinToString("\n") { "${it.id} ${it.message} (${it.location})" },
                        errors,
                    )
                }
                is Outcome.Ok -> {
                    validation.value
                }
            }

        return build(valid.contract, file, valid.sources)
    }

    /** The IR of a valid [contract] read from [file], with its loaded [sources]. */
    fun build(
        contract: Contract,
        file: Path,
        sources: Sources,
    ): ContractIr = IrBuilder(contract, file, sources).build()
}
