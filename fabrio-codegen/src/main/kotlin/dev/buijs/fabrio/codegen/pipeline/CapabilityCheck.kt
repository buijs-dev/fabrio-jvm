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

import dev.buijs.fabrio.codegen.api.FabrioOptions
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.rialto.core.capabilities.api.Requirements
import dev.buijs.rialto.core.diagnostics.api.Severity

/**
 * Rejects a contract that uses a capability that Fabrio does not generate yet (K1.4, `RIALTO-G002`).
 *
 * A capability is a named part of a Rialto profile, such as `mapping.enum`. Each unsupported capability is reported
 * once, at the first place in the contract that uses it.
 *
 * **Capabilities of [profile].** Everything that is not in [capabilities] is rejected. An example is
 * `mapping.nested.path`, which a contract uses when it maps a property by a path, such as `address.city`. No pass of
 * the mapping profile implements it, so it is not in [capabilities].
 *
 * **Capabilities of other profiles.** Only those in [unsupported] are rejected, because ignoring them would generate
 * wrong code. All other capabilities are ignored without an error.
 *
 * An example of an unsupported one is `lifecycle.reference-or-create`. A contract uses it for a property that refers to
 * another entity, in a command that creates an entity. The caller then sends either the identity of an existing entity,
 * or the data to create a new one. The mappers of Fabrio cannot handle that choice.
 *
 * **No domain.** Nothing is checked without [FabrioOptions.domainPackage], because Fabrio then generates no mappers.
 */
internal class CapabilityCheck(
    private val options: FabrioOptions,
    private val profile: String,
    private val capabilities: Set<String>,
    private val unsupported: Set<String>,
) : Check {

    override val name: String = "$profile.capabilities"

    override fun check(
        ir: ContractIr,
        reporter: Reporter,
    ) {
        if (options.domainPackage == null) {
            return
        }

        Requirements
            .of(ir.contract)
            // The requirements include strategies, so a profile that has them also lists those in capabilities (C8.3).
            .filter { requirement ->
                when (requirement.profile) {
                    profile -> requirement.identifier !in capabilities
                    else -> requirement.identifier in unsupported
                }
            }.forEach { requirement ->
                reporter.report(
                    severity = Severity.ERROR,
                    id = ID,
                    message = "Fabrio does not generate the capability ${requirement.identifier} yet",
                    pointer = requirement.pointer,
                )
            }
    }

    private companion object {
        const val ID = "RIALTO-G002"
    }
}
