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

import dev.buijs.rialto.core.contract.api.ContractValidator
import dev.buijs.rialto.core.contract.api.ValidContract
import dev.buijs.rialto.core.diagnostics.api.Outcome
import dev.buijs.rialto.core.sources.api.RemoteMode
import java.nio.file.Path

/**
 * Validates the contract at [file], as the Rialto tooling does before it runs Fabrio.
 *
 * Remote sources are read from the cache only, so a test never uses the network.
 *
 * @throws IllegalStateException if the contract is not valid, because the test then has a mistake in its contract
 */
internal fun validContract(file: Path): ValidContract =
    when (val validation = ContractValidator.validate(file, RemoteMode.OFFLINE)) {
        is Outcome.Nok -> {
            error("Contract $file is not valid:\n${validation.diagnostics.joinToString("\n")}")
        }
        is Outcome.Ok -> {
            validation.value
        }
    }
