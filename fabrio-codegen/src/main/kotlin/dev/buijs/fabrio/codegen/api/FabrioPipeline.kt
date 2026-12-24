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
package dev.buijs.fabrio.codegen.api

import dev.buijs.fabrio.codegen.domain.domainFeature
import dev.buijs.fabrio.codegen.ir.ContractIr
import dev.buijs.fabrio.codegen.mapping.mappingFeature
import dev.buijs.fabrio.codegen.pipeline.OptionsCheck
import dev.buijs.fabrio.codegen.pipeline.Pipeline
import dev.buijs.rialto.core.contract.api.ValidContract

/**
 * Generates the code of Fabrio for a Rialto contract, with the [FabrioOptions] of the build.
 *
 * The pipeline has one feature for each Rialto profile that Fabrio generates. See `docs/architecture.md`.
 */
public class FabrioPipeline(
    options: FabrioOptions,
) {
    internal val pipeline: Pipeline =
        Pipeline(
            checks = listOf(OptionsCheck(options)),
            features = listOf(domainFeature(options), mappingFeature(options)),
        )

    /**
     * Generates the code for [contract], which rialto-core has already validated.
     *
     * The caller validates the contract and reports the findings of that validation. Fabrio only checks whether it can
     * generate the contract.
     *
     * The run writes no files. The [PipelineResult] holds them, or the errors when Fabrio cannot generate the contract.
     * A mistake in the options that only shows with the contract is such an error too.
     *
     * An exception always means a bug in Fabrio or rialto-core, and never a mistake in the contract or the options. An
     * example is an [IllegalStateException] because two emitters write the same file.
     */
    public fun run(contract: ValidContract): PipelineResult = pipeline.run(contract)

    internal fun run(ir: ContractIr): PipelineResult = pipeline.run(ir)
}
