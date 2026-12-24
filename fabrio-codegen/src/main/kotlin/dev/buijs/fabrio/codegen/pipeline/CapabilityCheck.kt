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
import dev.buijs.rialto.core.capabilities.api.Requirements
import dev.buijs.rialto.core.diagnostics.api.Severity

/**
 * Rejects a contract that uses a capability that Fabrio does not generate (K1.4, `RIALTO-G002`).
 *
 * **Generated profiles.** Fabrio generates each of [profiles] as a whole. A capability of such a profile is rejected
 * when it is not one of [capabilities], such as `mapping.nested.path`.
 *
 * **Other profiles.** Only the capabilities in [unsupported] are rejected, because the passes would miss their meaning.
 * The others are not checked, as [Requirements] of rialto-core prescribes for a generator.
 *
 * **Domain profile.** Slice 1 only generates a part of this profile. What is missing is `RIALTO-G007`.
 *
 * Without `domainPackage` the mapping passes generate nothing, so nothing is checked.
 */
class CapabilityCheck(
    private val options: FabrioOptions,
    private val profiles: Set<String>,
    private val capabilities: Set<String>,
    private val unsupported: Set<String>,
) : Check {
    override val name: String = "pipeline.capabilities"

    override fun check(
        ir: ContractIr,
        reporter: Reporter,
    ) {
        if (options.domainPackage == null) {
            return
        }

        Requirements
            .of(ir.contract)
            // The mapping profile has no strategies (C8.3): a profile with them adds those it generates to capabilities.
            .filter { requirement ->
                when (requirement.profile) {
                    in profiles -> requirement.identifier !in capabilities
                    else -> requirement.identifier in unsupported
                }
            }.forEach { requirement ->
                reporter.report(
                    Severity.ERROR,
                    ID,
                    "Fabrio does not generate the capability ${requirement.identifier} yet",
                    requirement.pointer,
                )
            }
    }

    private companion object {
        const val ID = "RIALTO-G002"
    }
}
